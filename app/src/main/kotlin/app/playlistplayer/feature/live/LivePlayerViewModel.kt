package app.playlistplayer.feature.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.playlistplayer.core.player.PlaybackState
import app.playlistplayer.core.player.timeshift.TimeshiftState
import app.playlistplayer.core.player.catchup.CatchupDecision
import app.playlistplayer.core.player.catchup.ProgrammeWindow
import app.playlistplayer.core.sync.epg.GuideProgramme
import app.playlistplayer.core.sync.epg.NowNext
import app.playlistplayer.feature.vod.TrackOption
import app.playlistplayer.feature.vod.TrackSelectionModel
import app.playlistplayer.ui.common.live.ChannelNavigator
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.common.live.NumberEntryController

/** Now/next for the overlay; [progress] is the airing programme's elapsed fraction. */
data class NowNextUi(
    val now: GuideProgramme?,
    val next: GuideProgramme?,
    val progress: Float?,
)

/** A version row in the overlay's "Other versions" list. */
data class VersionItem(val version: OtherVersion, val isCurrent: Boolean)

enum class LiveStartError {
    /** The channel is no longer in the playlist. */
    NOT_FOUND,

    /** A header, or no stream id and no URL. */
    NOT_PLAYABLE,

    /** An Xtream entry whose playlist has no stored account. */
    NO_ACCOUNT,
}

data class LivePlayerUiState(
    val loading: Boolean = true,
    /** The channel the user tuned to (number and name in the overlay). */
    val channel: LiveChannel? = null,
    /** 1-based position among the group's playable entries. */
    val number: Int? = null,
    val playableCount: Int = 0,
    val nowNext: NowNextUi? = null,
    val qualityBadge: String? = null,
    /** Label of the version playing (differs from the channel name after a switch or failover). */
    val currentVersionLabel: String? = null,
    val currentVersionId: String? = null,
    /** The channel and its other versions in comparator order (at most six rows). */
    val versions: List<VersionItem> = emptyList(),
    val versionsOpen: Boolean = false,
    val status: PlaybackStatus = PlaybackStatus(),
    val overlayVisible: Boolean = true,
    /** Digits typed so far (number entry), or empty. */
    val numberDigits: String = "",
    /** Typed digits that name no channel in this group (shown briefly). */
    val numberNotFound: String? = null,
    /** The airing programme can be restarted from the archive (R8). */
    val canRestart: Boolean = false,
    val startError: LiveStartError? = null,
    /** Audio and subtitle tracks of the playing stream (fed by the screen from the player). */
    val tracks: TrackSelectionModel = TrackSelectionModel(),
    /**
     * Zapped and the new channel has not rendered its first frame yet: the overlay shows the new
     * channel while the surface keeps the last frame of the previous one (R38).
     */
    val awaitingFirstFrame: Boolean = false,
    /** A previous channel exists: the "Last channel" shortcut is offered (R39). */
    val hasLastChannel: Boolean = false,
    val recentChannels: List<RecentChannel> = emptyList(),
    /** Pause buffer state: [TimeshiftState.enabled] offers Pause; behind-live and rewind reach come from it. */
    val timeshift: TimeshiftState = TimeshiftState(),
    /** The user paused live TV (the stream is being kept). */
    val paused: Boolean = false,
) {
    /** Pause is offered once the channel plays and the feature is on. */
    val canPause: Boolean get() = timeshift.enabled && !loading && startError == null && status.error == null

    val hasOtherVersions: Boolean get() = versions.size > 1

    /**
     * The small corner indicator that replaces the centre spinner (R38): buffering while tuning or
     * before the first frame, otherwise the player's own indicator; nothing behind an error panel.
     */
    val cornerIndicator: PlaybackStatus.Indicator?
        get() = when {
            startError != null || status.error != null -> null
            status.indicator != null -> status.indicator
            loading || awaitingFirstFrame -> PlaybackStatus.Indicator.BUFFERING
            else -> null
        }
}

sealed interface LivePlayerEvent {
    data class StartCatchup(val request: CatchupRequest) : LivePlayerEvent
}

/**
 * Live player (U9): plays the tuned channel through [driver], with now/next, quality badge,
 * "Other versions" (switch manually; failover uses the same list), playback status from the U6
 * state machine, channel up/down and number entry within the current group, and "Restart
 * programme" when the airing programme is catch-up eligible.
 *
 * The screen calls [start] once it is composed (not from `init`: the previous player screen's
 * dispose stops the shared driver, and must run first). Shown again after a catch-up session used
 * the same driver, [start] resumes live ([resumeLive]). The UI calls [tick] about every 30 s to
 * refresh now/next and the restart offer.
 *
 * Zapping (U22): the overlay shows the new channel and its now/next at once (looked up while the
 * plan is built), [LivePlayerUiState.cornerIndicator] replaces a spinner. Every tune is recorded in
 * the session's [history]; [lastChannel] toggles between the two most recent channels. Started on
 * the channel the shared player is already playing (fullscreen from the Live TV preview), the
 * stream is adopted instead of re-opened, so there is never a second provider connection.
 */
class LivePlayerViewModel(
    private val playlistId: Long,
    private val initialOrdinal: Int,
    private val channels: LiveChannelSource,
    private val coordinator: LivePlaybackCoordinator,
    private val nowNextSource: NowNextSource,
    private val driver: PlayerDriver,
    private val clock: () -> Long = System::currentTimeMillis,
    private val overlayTimeoutMs: Long = DEFAULT_OVERLAY_TIMEOUT_MS,
    private val history: ChannelHistory = ChannelHistory(),
) : ViewModel() {

    private val mutableState = MutableStateFlow(LivePlayerUiState())
    val state: StateFlow<LivePlayerUiState> = mutableState.asStateFlow()

    private val eventChannel = Channel<LivePlayerEvent>(Channel.BUFFERED)
    val events: Flow<LivePlayerEvent> = eventChannel.receiveAsFlow()

    private val numberEntry = NumberEntryController()
    private var group: List<LiveChannel> = emptyList()
    private var navigator = ChannelNavigator(group) { it.isPlayable }
    private var plan: LivePlan? = null
    private var tuneJob: Job? = null
    private var numberJob: Job? = null
    private var overlayJob: Job? = null
    private var notFoundJob: Job? = null

    private var started = false
    private var startJob: Job? = null

    init {
        viewModelScope.launch { driver.state.collect(::onPlaybackState) }
        viewModelScope.launch { driver.timeshift.collect { ts -> mutableState.update { it.copy(timeshift = ts) } } }
        viewModelScope.launch {
            history.state.collect { h ->
                mutableState.update { it.copy(hasLastChannel = h.previous != null, recentChannels = h.recent.filterNot { channel -> channel.ref == h.current }) }
            }
        }
    }

    /**
     * Starts playback of the initial channel. Later calls (the screen is shown again, e.g. back
     * from catch-up) resume live playback of the channel last tuned.
     */
    fun start() {
        if (started) {
            resumeLive()
            return
        }
        started = true
        startJob = viewModelScope.launch { begin() }
    }

    /**
     * Plays the current plan again (the version last playing first), e.g. after a catch-up
     * session shared the driver. Re-tunes when the start had failed; no-op before [start].
     */
    fun resumeLive() {
        if (!started) return
        val current = plan
        val channel = mutableState.value.channel
        when {
            current != null -> {
                val playingId = mutableState.value.currentVersionId
                val ordered = current.sources.sortedBy { if (it.id == playingId) 0 else 1 }
                mutableState.update { it.copy(versionsOpen = false, awaitingFirstFrame = true, paused = false) }
                showOverlay()
                driver.play(ordered)
                viewModelScope.launch { refreshNowNext() }
            }
            channel != null -> tune(channel)
            startJob?.isActive != true -> startJob = viewModelScope.launch { begin() }
        }
    }

    private suspend fun begin() {
        val channel = channels.channel(playlistId, initialOrdinal)
        if (channel == null) {
            mutableState.update { it.copy(loading = false, startError = LiveStartError.NOT_FOUND) }
            return
        }
        loadGroup(channel)
        tune(channel, adopt = true)
    }

    private suspend fun loadGroup(channel: LiveChannel) {
        group = channels.groupChannels(channel.playlistId, channel.groupOrdinal).filter { it.playlistId == channel.playlistId }
        navigator = ChannelNavigator(group) { it.isPlayable }
    }

    // ---- tuning ----

    private fun tune(channel: LiveChannel, adopt: Boolean = false) {
        tuneJob?.cancel()
        plan = null
        history.record(ChannelRef(channel.playlistId, channel.ordinal), channel.name, channel.logoUrl)
        tuneJob = viewModelScope.launch {
            mutableState.update {
                it.copy(
                    loading = true,
                    awaitingFirstFrame = true,
                    channel = channel,
                    number = numberOf(channel),
                    playableCount = group.count { c -> c.isPlayable },
                    nowNext = null,
                    canRestart = false,
                    versionsOpen = false,
                    startError = null,
                    paused = false,
                )
            }
            showOverlay()
            // Now/next fills the overlay while the plan is built (no wait for the stream).
            launch { refreshNowNext() }
            when (val result = coordinator.tune(channel)) {
                is LivePlanResult.Ready -> play(result.plan, adopt)
                LivePlanResult.NoAccount -> fail(LiveStartError.NO_ACCOUNT)
                LivePlanResult.NotPlayable -> fail(LiveStartError.NOT_PLAYABLE)
            }
        }
    }

    /**
     * Plays [newPlan]; with [adopt], a stream of the plan the shared player is already playing
     * (opened from the Live TV preview) is kept instead of re-opened.
     */
    private fun play(newPlan: LivePlan, adopt: Boolean = false) {
        plan = newPlan
        val playing = driver.state.value
        val adopted = playing.source?.takeIf { source -> adopt && playing.isStreamActive() && newPlan.sources.any { it.id == source.id } }
        val current = adopted ?: newPlan.sources.first()
        mutableState.update {
            it.copy(
                loading = false,
                awaitingFirstFrame = if (adopted != null) playing !is PlaybackState.Playing else it.awaitingFirstFrame,
                currentVersionId = current.id,
                currentVersionLabel = current.label,
                qualityBadge = current.versionTier.badge(),
                versions = items(newPlan, current.id),
            )
        }
        if (adopted == null) driver.play(newPlan.sources)
    }

    /** "Last channel" (R39): tunes the previous channel of the session (any group or playlist). */
    fun lastChannel() {
        val target = history.lastChannel ?: return
        tuneRecent(target)
    }

    fun tuneRecent(target: ChannelRef) {
        if (!started) return
        group.firstOrNull { it.playlistId == target.playlistId && it.ordinal == target.ordinal }?.let {
            tune(it)
            return
        }
        tuneJob?.cancel()
        tuneJob = viewModelScope.launch {
            val channel = channels.channel(target.playlistId, target.ordinal)
            if (channel == null) {
                mutableState.update { it.copy(startError = LiveStartError.NOT_FOUND) }
                return@launch
            }
            loadGroup(channel)
            tune(channel)
        }
    }

    private fun fail(error: LiveStartError) {
        plan = null
        driver.stop()
        mutableState.update { it.copy(loading = false, startError = error, versions = emptyList(), qualityBadge = null) }
    }

    private fun items(plan: LivePlan, currentId: String?) = plan.versions.map { VersionItem(it, it.id == currentId) }

    private fun numberOf(channel: LiveChannel): Int? {
        var n = 0
        for (c in group) {
            if (c.isPlayable) n++
            if (c.ordinal == channel.ordinal) return if (c.isPlayable) n else null
        }
        return null
    }

    private fun currentIndex(): Int {
        val ordinal = mutableState.value.channel?.ordinal ?: return -1
        return group.indexOfFirst { it.ordinal == ordinal }
    }

    /** Next playable entry in the group (higher number); stays put at the end. */
    fun channelUp() {
        navigator.channelUp(currentIndex())?.let { tune(group[it]) }
    }

    /** Previous playable entry in the group; stays put at the start. */
    fun channelDown() {
        navigator.channelDown(currentIndex())?.let { tune(group[it]) }
    }

    // ---- number entry ----

    fun onDigit(digit: Int) {
        val count = group.count { it.isPlayable }
        val outcome = numberEntry.onDigit(digit, clock(), count)
        numberJob?.cancel()
        if (outcome != null) {
            handle(outcome)
        } else {
            mutableState.update { it.copy(numberDigits = numberEntry.state.digits) }
            numberJob = viewModelScope.launch {
                delay(numberEntry.timeoutMillis)
                handle(numberEntry.commit(count))
            }
        }
    }

    /** OK while digits are pending commits them; returns false when nothing was pending. */
    fun commitNumber(): Boolean {
        if (!numberEntry.state.isActive) return false
        numberJob?.cancel()
        handle(numberEntry.commit(group.count { it.isPlayable }))
        return true
    }

    fun cancelNumber() {
        numberJob?.cancel()
        numberEntry.cancel()
        mutableState.update { it.copy(numberDigits = "") }
    }

    private fun handle(outcome: NumberEntryController.Outcome?) {
        mutableState.update { it.copy(numberDigits = "") }
        when (outcome) {
            is NumberEntryController.Outcome.Jump -> {
                val target = group.filter { it.isPlayable }.getOrNull(outcome.number - 1)
                if (target != null && target.ordinal != mutableState.value.channel?.ordinal) tune(target)
            }
            is NumberEntryController.Outcome.Ignored -> {
                mutableState.update { it.copy(numberNotFound = outcome.digits) }
                notFoundJob?.cancel()
                notFoundJob = viewModelScope.launch {
                    delay(NOT_FOUND_VISIBLE_MS)
                    mutableState.update { it.copy(numberNotFound = null) }
                }
            }
            null -> Unit
        }
    }

    // ---- other versions ----

    fun openVersions() {
        if (!mutableState.value.hasOtherVersions) return
        overlayJob?.cancel()
        mutableState.update { it.copy(versionsOpen = true, overlayVisible = true) }
    }

    fun closeVersions() {
        mutableState.update { it.copy(versionsOpen = false) }
        showOverlay()
    }

    /** Plays [versionId] (one of [LivePlayerUiState.versions]) with the others as failover. */
    fun switchTo(versionId: String) {
        val current = plan ?: return
        val version = current.versions.firstOrNull { it.id == versionId } ?: return
        mutableState.update { it.copy(versionsOpen = false) }
        if (versionId == mutableState.value.currentVersionId) return
        tuneJob?.cancel()
        tuneJob = viewModelScope.launch {
            when (val result = coordinator.switchTo(current, version)) {
                is LivePlanResult.Ready -> play(result.plan)
                LivePlanResult.NoAccount -> fail(LiveStartError.NO_ACCOUNT)
                LivePlanResult.NotPlayable -> fail(LiveStartError.NOT_PLAYABLE)
            }
        }
    }

    // ---- playback status ----

    private fun onPlaybackState(state: PlaybackState) {
        val status = PlaybackStatus.from(state)
        val source = state.source
        val current = plan
        val firstFrame = state is PlaybackState.Playing && source != null && current != null && current.sources.any { it.id == source.id }
        mutableState.update { s ->
            val awaiting = s.awaitingFirstFrame && !firstFrame
            if (source != null && current != null && current.sources.any { it.id == source.id } && source.id != s.currentVersionId) {
                // Failover moved to another version.
                s.copy(
                    status = status,
                    awaitingFirstFrame = awaiting,
                    currentVersionId = source.id,
                    currentVersionLabel = source.label,
                    qualityBadge = source.versionTier.badge(),
                    versions = items(current, source.id),
                )
            } else {
                s.copy(status = status, awaitingFirstFrame = awaiting)
            }
        }
    }

    fun retry() {
        val s = mutableState.value
        val channel = s.channel
        if (s.startError != null && channel != null) tune(channel) else driver.retry()
    }

    fun stop() = driver.stop()

    // ---- pause and rewind (R44-R47) ----

    /** Pause (keeping the stream) or resume. Pausing needs the feature on; if the stream cannot be kept it keeps playing. */
    fun togglePause() {
        val s = mutableState.value
        when {
            s.paused -> {
                driver.resume()
                mutableState.update { it.copy(paused = false) }
                showOverlay()
            }
            s.canPause && driver.pauseLive() -> {
                overlayJob?.cancel()
                mutableState.update { it.copy(paused = true, overlayVisible = true) }
            }
            else -> showOverlay()
        }
    }

    /** Pause only when playing; for the dedicated Pause key. */
    fun pause() {
        if (!mutableState.value.paused) togglePause()
    }

    /** Resume only when paused; for the dedicated Play key. */
    fun resume() {
        if (mutableState.value.paused) togglePause()
    }

    /** Rewind or fast-forward the picture by [deltaMs] (negative = back) within the kept stream. */
    fun skip(deltaMs: Long) {
        if (!mutableState.value.timeshift.recording) return
        if (driver.skip(deltaMs)) mutableState.update { it.copy(paused = false) }
        showOverlay()
    }

    /** Leaving to a screen that keeps the stream playing (Live TV preview): rejoin live, the preview has no pause controls. */
    fun rejoinLiveForExit() {
        if (mutableState.value.timeshift.recording) goLive()
    }

    /** Rejoin the live edge. */
    fun goLive() {
        if (!mutableState.value.timeshift.recording) return
        driver.goLive()
        mutableState.update { it.copy(paused = false, awaitingFirstFrame = true) }
        showOverlay()
    }

    // ---- audio and subtitle tracks ----

    /** New track list from the player (`Media3Tracks.options`). */
    fun onTracksChanged(tracks: List<TrackOption>) {
        mutableState.update { it.copy(tracks = it.tracks.withTracks(tracks)) }
    }

    fun selectAudio(id: String) = applyTracks(mutableState.value.tracks.selectAudio(id))

    /** [id] null turns subtitles off. */
    fun selectSubtitle(id: String?) = applyTracks(mutableState.value.tracks.selectSubtitle(id))

    private fun applyTracks(next: TrackSelectionModel) {
        if (next == mutableState.value.tracks) return
        mutableState.update { it.copy(tracks = next) }
        driver.applyTracks(next.selectedAudioId, next.selectedSubtitleId)
    }

    // ---- overlay ----

    fun showOverlay() {
        mutableState.update { it.copy(overlayVisible = true) }
        overlayJob?.cancel()
        overlayJob = viewModelScope.launch {
            delay(overlayTimeoutMs)
            if (!mutableState.value.versionsOpen && !mutableState.value.paused) mutableState.update { it.copy(overlayVisible = false) }
        }
    }

    fun hideOverlay() {
        overlayJob?.cancel()
        mutableState.update { it.copy(overlayVisible = false, versionsOpen = false) }
    }

    fun toggleOverlay() {
        if (mutableState.value.overlayVisible) hideOverlay() else showOverlay()
    }

    // ---- now/next and restart ----

    /** Refreshes now/next when the airing programme ended, and the progress and restart offer. */
    fun tick() {
        viewModelScope.launch {
            val now = mutableState.value.nowNext?.now
            if (now == null || clock() >= now.stopMillis) refreshNowNext() else updateGuideDerived()
        }
    }

    private suspend fun refreshNowNext() {
        val channel = mutableState.value.channel ?: return
        if (!channel.isPlayable) return
        val nowNext = try {
            nowNextSource.nowNext(channel.playlistId, channel.ordinal)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            NowNext.NONE
        }
        if (mutableState.value.channel?.ordinal != channel.ordinal) return
        mutableState.update { it.copy(nowNext = NowNextUi(nowNext.now, nowNext.next, null)) }
        updateGuideDerived()
    }

    private fun updateGuideDerived() {
        val s = mutableState.value
        val nowProgramme = s.nowNext?.now
        val channel = s.channel
        val nowMillis = clock()
        val progress = nowProgramme?.let { p ->
            val length = p.stopMillis - p.startMillis
            if (length > 0) ((nowMillis - p.startMillis).toFloat() / length).coerceIn(0f, 1f) else null
        }
        val canRestart = nowProgramme != null && channel != null && nowProgramme.stopMillis > nowProgramme.startMillis &&
            CatchupPlaybackController.decide(channel, otherChannels(), window(nowProgramme), nowMillis) is CatchupDecision.RestartLive
        mutableState.update { it.copy(nowNext = it.nowNext?.copy(progress = progress), canRestart = canRestart) }
    }

    /** "Restart programme": asks the host to open catch-up for the airing programme. */
    fun restart() {
        val s = mutableState.value
        val channel = s.channel ?: return
        val programme = s.nowNext?.now ?: return
        if (!s.canRestart) return
        eventChannel.trySend(
            LivePlayerEvent.StartCatchup(
                CatchupRequest(
                    channel = channel,
                    otherVersions = otherChannels(),
                    programmeStartMillis = programme.startMillis,
                    programmeStopMillis = programme.stopMillis,
                    title = programme.title,
                    programmeId = programme.programmeId,
                    description = programme.description,
                ),
            ),
        )
    }

    private fun otherChannels(): List<LiveChannel> {
        val p = plan ?: return emptyList()
        return p.versions.map { it.channel }.filter { it != p.group }
    }

    private fun window(p: GuideProgramme) = ProgrammeWindow(Instant.ofEpochMilli(p.startMillis), Instant.ofEpochMilli(p.stopMillis))

    companion object {
        const val DEFAULT_OVERLAY_TIMEOUT_MS = 5_000L
        const val NOT_FOUND_VISIBLE_MS = 2_000L
    }
}
