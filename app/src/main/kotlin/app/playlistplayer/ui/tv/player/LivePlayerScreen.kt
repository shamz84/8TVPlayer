package app.playlistplayer.ui.tv.player

import app.playlistplayer.ui.common.ScreenWakePolicy
import app.playlistplayer.ui.common.KeepScreenOn
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import app.playlistplayer.ui.common.LocalLiveVideoScaling
import app.playlistplayer.ui.common.Media3Tracks
import app.playlistplayer.ui.tv.vod.TrackMenuPage
import app.playlistplayer.ui.tv.vod.TrackPanel
import androidx.tv.material3.ListItem
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.core.player.ConfiguredPlayer
import app.playlistplayer.feature.live.CatchupRequest
import app.playlistplayer.feature.live.ChannelRef
import app.playlistplayer.feature.live.LivePlayerEvent
import app.playlistplayer.feature.live.LivePlayerUiState
import app.playlistplayer.feature.live.LivePlayerViewModel
import app.playlistplayer.feature.live.LiveStartError
import app.playlistplayer.feature.live.PlaybackErrorPanel
import app.playlistplayer.core.player.timeshift.TimeshiftUnavailable
import app.playlistplayer.feature.live.VersionItem
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.RecentChannelLogo
import app.playlistplayer.ui.common.liveVideoInfoLabel
import app.playlistplayer.ui.tv.components.TvBadge
import app.playlistplayer.ui.tv.components.TvButton
import app.playlistplayer.ui.tv.theme.TvDimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.common.formatBehindLive
import app.playlistplayer.ui.common.rememberTimeFormatter
import app.playlistplayer.ui.common.programmeBlurb

object LivePlayerTags {
    const val ROOT = "livePlayer.root"
    const val OVERLAY = "livePlayer.overlay"
    const val VERSIONS = "livePlayer.versions"
    const val NUMBER_ENTRY = "livePlayer.numberEntry"
    const val LAST_CHANNEL = "livePlayer.lastChannel"
    const val CORNER_INDICATOR = "livePlayer.cornerIndicator"
    const val PAUSE = "livePlayer.pause"
    const val GO_LIVE = "livePlayer.goLive"
    const val BLURB = "livePlayer.blurb"
    const val OPTIONS = "livePlayer.options"
}

/** Step of the rewind and fast-forward keys and buttons (R46). */
private const val SKIP_BACK_MS = 10_000L
private const val SKIP_FORWARD_MS = 30_000L

/**
 * Live playback (U9): full-screen video with the channel overlay. Remote keys:
 * - OK: show the overlay (long-press: "Other versions"); commits a pending number entry;
 * - Up / Channel+ and Down / Channel−: channel up/down within the current group;
 * - digits: number entry (position within the group);
 * - Menu / Info: "Other versions";
 * - Last channel (KEYCODE_LAST_CHANNEL, or "Last channel" on the overlay): the previous channel;
 * - Back: closes an open panel or number entry; otherwise opens the Live TV guide.
 *
 * Zapping (U22): the overlay shows the new channel at once while the SurfaceView keeps the last
 * frame until the new stream renders; buffering is a small corner indicator, never a centre
 * spinner. With [keepPlayingOnExit] true when leaving (back to Live TV), the stream keeps playing
 * for the Live TV preview.
 *
 * [player] is the controller's [ConfiguredPlayer] (video surface only); the ViewModel drives
 * playback through its `PlayerDriver`.
 */
@Composable
fun LivePlayerScreen(
    viewModel: LivePlayerViewModel,
    player: ConfiguredPlayer,
    onStartCatchup: (CatchupRequest) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    keepPlayingOnExit: () -> Boolean = { false },
    /** Opens Settings from the "Account expired" panel; without it only "Dismiss" is offered. */
    onOpenSettings: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val keepPlaying by rememberUpdatedState(keepPlayingOnExit)
    val startCatchup by rememberUpdatedState(onStartCatchup)
    val rootFocus = remember { FocusRequester() }
    val buttonsFocus = remember { FocusRequester() }
    val topBarFocus = remember { FocusRequester() }
    var topBarFocused by remember { mutableStateOf(false) }
    var longPressHandled by remember { mutableStateOf(false) }
    // Options panel (picture, audio, subtitles), shared with the movie player.
    var optionsOpen by remember { mutableStateOf(false) }
    var optionsPage by remember { mutableStateOf<TrackMenuPage?>(null) }
    var optionsFocus by remember { mutableStateOf(TrackMenuPage.PICTURE) }
    val scaling = LocalLiveVideoScaling.current

    DisposableEffect(player) {
        val exo = player.exoPlayer
        val listener = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) {
                viewModel.onTracksChanged(Media3Tracks.options(t))
            }
        }
        exo.addListener(listener)
        viewModel.onTracksChanged(Media3Tracks.options(exo.currentTracks))
        onDispose { exo.removeListener(listener) }
    }

    // Starts (or, shown again after catch-up, resumes) live playback after the previous player's dispose.
    LaunchedEffect(viewModel) { viewModel.start() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LivePlayerEvent.StartCatchup -> startCatchup(event.request)
            }
        }
    }
    LaunchedEffect(viewModel) {
        while (isActive) {
            delay(TICK_MS)
            viewModel.tick()
        }
    }
    DisposableEffect(viewModel) { onDispose { if (!keepPlaying()) viewModel.stop() else viewModel.rejoinLiveForExit() } }

    // "Dismiss" on the account-expired panel hides it until the error clears or changes.
    var dismissedError by remember { mutableStateOf<PlaybackErrorPanel?>(null) }
    LaunchedEffect(state.status.error) { if (state.status.error == null) dismissedError = null }
    val activeError = state.status.error?.takeIf { it != dismissedError }
    val panelOpen = state.versionsOpen || optionsOpen
    val blockingPanel = activeError != null || state.startError != null
    KeepScreenOn(ScreenWakePolicy.isActive(state.status, starting = state.loading, blocked = state.startError != null))
    LaunchedEffect(state.overlayVisible, panelOpen, blockingPanel) {
        if (!panelOpen && !blockingPanel) {
            runCatching { if (state.overlayVisible) buttonsFocus.requestFocus() else rootFocus.requestFocus() }
                .onFailure { runCatching { rootFocus.requestFocus() } }
        }
    }

    BackHandler {
        when {
            optionsOpen && optionsPage != null -> {
                optionsFocus = checkNotNull(optionsPage)
                optionsPage = null
            }
            optionsOpen -> optionsOpen = false
            state.versionsOpen -> viewModel.closeVersions()
            state.numberDigits.isNotEmpty() -> viewModel.cancelNumber()
            else -> onExit()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag(LivePlayerTags.ROOT)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (state.versionsOpen || optionsOpen) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val down = event.type == KeyEventType.KeyDown
                val up = event.type == KeyEventType.KeyUp
                digitOf(native.keyCode)?.let { digit ->
                    if (down && native.repeatCount == 0) viewModel.onDigit(digit)
                    return@onPreviewKeyEvent true
                }
                when (native.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                        // With the overlay up, Up reaches the options bar at the top; otherwise it zaps.
                        if (state.overlayVisible && !blockingPanel) {
                            if (down) {
                                viewModel.showOverlay()
                                if (!topBarFocused) runCatching { topBarFocus.requestFocus() }
                            }
                        } else if (down) {
                            viewModel.channelUp()
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                        // From the options bar, Down returns to the bottom controls.
                        if (topBarFocused) {
                            if (down) runCatching { buttonsFocus.requestFocus() }.onFailure { runCatching { rootFocus.requestFocus() } }
                        } else if (down) {
                            viewModel.channelDown()
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_CHANNEL_UP, AndroidKeyEvent.KEYCODE_PAGE_UP -> {
                        if (down) viewModel.channelUp()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN, AndroidKeyEvent.KEYCODE_PAGE_DOWN -> {
                        if (down) viewModel.channelDown()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_LAST_CHANNEL -> {
                        if (down) viewModel.lastChannel()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MENU, AndroidKeyEvent.KEYCODE_INFO -> {
                        if (up) viewModel.openVersions()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        // With the overlay (or an error panel) showing, OK belongs to the focused button.
                        val pendingNumber = state.numberDigits.isNotEmpty()
                        if (!pendingNumber && (state.overlayVisible || blockingPanel)) return@onPreviewKeyEvent false
                        if (down && native.repeatCount > 0 && !longPressHandled && !pendingNumber) {
                            longPressHandled = true
                            viewModel.openVersions()
                        }
                        if (up) {
                            if (longPressHandled) {
                                longPressHandled = false
                            } else if (!viewModel.commitNumber()) {
                                viewModel.showOverlay()
                            }
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (!state.canPause && !state.paused) return@onPreviewKeyEvent false
                        if (down && native.repeatCount == 0) viewModel.togglePause()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> {
                        if (!state.paused) return@onPreviewKeyEvent false
                        if (down) viewModel.resume()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (!state.canPause && !state.paused) return@onPreviewKeyEvent false
                        if (down && native.repeatCount == 0) viewModel.pause()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND, AndroidKeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD, AndroidKeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> {
                        if (!state.timeshift.recording) return@onPreviewKeyEvent false
                        if (down && native.repeatCount == 0) viewModel.skip(-SKIP_BACK_MS)
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD, AndroidKeyEvent.KEYCODE_MEDIA_SKIP_FORWARD, AndroidKeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> {
                        if (!state.timeshift.recording) return@onPreviewKeyEvent false
                        if (down && native.repeatCount == 0) viewModel.skip(SKIP_FORWARD_MS)
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        // Left/right reveal the overlay; once visible they move between its buttons.
                        if (blockingPanel) return@onPreviewKeyEvent false
                        if (down) viewModel.showOverlay() // also restarts the auto-hide timer
                        !state.overlayVisible
                    }
                    else -> false
                }
            },
    ) {
        PlayerVideoSurface(player.exoPlayer, Modifier.fillMaxSize())

        // Only the transient "Switched to" notice; buffering is the corner indicator.
        StatusBanner(state.status.copy(indicator = null), Modifier.align(Alignment.TopCenter).padding(top = 32.dp))
        state.cornerIndicator?.let { CornerIndicator(it, Modifier.align(Alignment.TopEnd).padding(top = 72.dp, end = 32.dp)) }

        if (state.numberDigits.isNotEmpty() || state.numberNotFound != null) {
            NumberEntryBadge(state.numberDigits, state.numberNotFound, Modifier.align(Alignment.TopEnd).padding(48.dp))
        }

        if (state.overlayVisible && !blockingPanel && !panelOpen) {
            PlayerTopBar(
                state = state,
                firstFocus = topBarFocus,
                onFocusChange = { topBarFocused = it },
                onChannels = onExit,
                onVersions = viewModel::openVersions,
                onPicture = {
                    optionsFocus = TrackMenuPage.PICTURE
                    optionsPage = TrackMenuPage.PICTURE
                    optionsOpen = true
                },
                onAudioSubtitles = {
                    val page = if (state.tracks.audio.size > 1 || state.tracks.subtitles.isEmpty()) TrackMenuPage.AUDIO else TrackMenuPage.SUBTITLES
                    optionsFocus = page
                    optionsPage = page
                    optionsOpen = true
                },
                modifier = Modifier.align(Alignment.TopCenter),
            )
            ChannelOverlay(
                state = state,
                buttonsFocus = buttonsFocus,
                onOtherVersions = viewModel::openVersions,
                onRestart = viewModel::restart,
                onLastChannel = viewModel::lastChannel,
                onRecentChannel = viewModel::tuneRecent,
                onTogglePause = viewModel::togglePause,
                onSkip = viewModel::skip,
                onGoLive = viewModel::goLive,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if (optionsOpen) {
            TrackPanel(
                audio = state.tracks.audio,
                subtitles = state.tracks.subtitles,
                onAudio = viewModel::selectAudio,
                onSubtitle = viewModel::selectSubtitle,
                scaling = scaling,
                page = optionsPage,
                menuFocus = optionsFocus,
                onPage = { optionsPage = it; optionsFocus = it },
                onInteraction = {},
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        if (state.versionsOpen) {
            VersionsPanel(
                versions = state.versions,
                onSelect = viewModel::switchTo,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        state.startError?.let { error ->
            MessagePanel(
                title = state.channel?.name,
                message = stringResource(
                    when (error) {
                        LiveStartError.NOT_FOUND -> R.string.player_start_not_found
                        LiveStartError.NOT_PLAYABLE -> R.string.player_start_not_playable
                        LiveStartError.NO_ACCOUNT -> R.string.player_start_no_account
                    },
                ),
                actionLabel = if (error == LiveStartError.NOT_FOUND) null else stringResource(R.string.player_retry),
                onAction = viewModel::retry,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (state.startError == null) {
            activeError?.let { error ->
                PlayerErrorPanel(
                    error = error,
                    onRetry = viewModel::retry,
                    modifier = Modifier.align(Alignment.Center),
                    onSwitchChannel = onExit,
                    onOpenSettings = onOpenSettings,
                    onDismiss = { dismissedError = error },
                    onOtherVersions = if (state.hasOtherVersions) viewModel::openVersions else null,
                )
            }
        }
    }
}

@Composable
private fun ChannelOverlay(
    state: LivePlayerUiState,
    buttonsFocus: FocusRequester,
    onOtherVersions: () -> Unit,
    onRestart: () -> Unit,
    onLastChannel: () -> Unit,
    onRecentChannel: (ChannelRef) -> Unit,
    onTogglePause: () -> Unit,
    onSkip: (Long) -> Unit,
    onGoLive: () -> Unit,
    modifier: Modifier,
) {
    val time = rememberTimeFormatter()
    val channel = state.channel ?: return
    val ts = state.timeshift
    val showTimeline = ts.recording && (state.paused || ts.isBehindLive)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC7000000))))
            .padding(start = UiTokens.OverscanHorizontal, end = UiTokens.OverscanHorizontal, top = 60.dp, bottom = UiTokens.SpaceL)
            .testTag(LivePlayerTags.OVERLAY),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            ChannelTile(channel.name, state.number, channel.logoUrl)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val nowNext = state.nowNext
                val now = nowNext?.now
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (ts.isBehindLive) {
                        OverlayChip(behindLiveChipText(ts.behindLiveMs), UiTokens.Accent, UiTokens.OnAccent)
                    } else {
                        OverlayChip(stringResource(R.string.player_chip_live), Color(0xFFE5484D), Color.White)
                    }
                    Text(
                        text = state.number?.let { stringResource(R.string.player_channel_line, it, channel.name) } ?: channel.name,
                        fontSize = 12.sp,
                        color = Color(0xD9FFFFFF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    state.qualityBadge?.let { OutlinedQualityBadge(it) }
                    liveVideoInfoLabel()?.let { Text(text = it, color = UiTokens.OnSurfaceMuted, style = MaterialTheme.typography.labelMedium) }
                    if (state.currentVersionLabel != null && state.currentVersionLabel != channel.name) {
                        Text(text = state.currentVersionLabel, color = UiTokens.OnSurfaceMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (now != null) {
                        Text(text = "${time(now.startMillis)} – ${time(now.stopMillis)}", color = UiTokens.OnSurfaceMuted, fontSize = 11.sp, maxLines = 1)
                    }
                }
                if (now != null) {
                    Text(
                        text = now.title ?: stringResource(R.string.player_untitled),
                        fontSize = 27.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    programmeBlurb(now.description, now.title)?.let { blurb ->
                        Text(
                            text = blurb,
                            fontSize = 13.sp,
                            color = Color(0xE0FFFFFF),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.85f).testTag(LivePlayerTags.BLURB),
                        )
                    }
                    nowNext.progress?.let { ProgressBar(it, Modifier.fillMaxWidth().padding(top = 6.dp)) }
                } else if (nowNext != null) {
                    Text(text = stringResource(R.string.player_no_guide), color = UiTokens.OnSurfaceMuted, fontSize = 16.sp)
                }
                nowNext?.next?.let { next ->
                    Text(
                        text = stringResource(R.string.player_next_at, next.title ?: stringResource(R.string.player_untitled), time(next.startMillis)),
                        color = Color(0xCCFFFFFF),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        if (showTimeline) PauseTimeline(state)
        PauseStatusLine(state, includePosition = !showTimeline)
        val pauseButtons = state.canPause || state.paused
        // The Options button (picture, audio, subtitles) is always there.
        if (true) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = UiTokens.SpaceS)) {
                if (pauseButtons) {
                    item {
                        TvButton(
                            text = stringResource(if (state.paused) R.string.player_resume else R.string.player_pause),
                            onClick = onTogglePause,
                            modifier = Modifier.focusRequester(buttonsFocus).testTag(LivePlayerTags.PAUSE),
                        )
                    }
                    if (state.timeshift.canSkipBack) {
                        item { TvButton(text = stringResource(R.string.player_back_10), onClick = { onSkip(-SKIP_BACK_MS) }) }
                    }
                    if (state.timeshift.recording && (state.paused || state.timeshift.isBehindLive)) {
                        item { TvButton(text = stringResource(R.string.player_forward_30), onClick = { onSkip(SKIP_FORWARD_MS) }) }
                        item { TvButton(text = stringResource(R.string.player_go_live), onClick = onGoLive, modifier = Modifier.testTag(LivePlayerTags.GO_LIVE)) }
                    }
                }
                if (state.hasOtherVersions) {
                    item {
                        TvButton(
                            text = stringResource(R.string.player_other_versions_count, state.versions.size - 1),
                            onClick = onOtherVersions,
                            modifier = if (pauseButtons) Modifier else Modifier.focusRequester(buttonsFocus),
                        )
                    }
                }
                if (state.canRestart) {
                    item {
                        TvButton(
                            text = stringResource(R.string.player_restart_programme),
                            onClick = onRestart,
                            modifier = if (state.hasOtherVersions || pauseButtons) Modifier else Modifier.focusRequester(buttonsFocus),
                        )
                    }
                }
                if (state.hasLastChannel) {
                    item {
                        TvButton(
                            text = stringResource(R.string.player_last_channel),
                            onClick = onLastChannel,
                            modifier = if (state.hasOtherVersions || state.canRestart || pauseButtons) {
                                Modifier.testTag(LivePlayerTags.LAST_CHANNEL)
                            } else {
                                Modifier.focusRequester(buttonsFocus).testTag(LivePlayerTags.LAST_CHANNEL)
                            },
                        )
                    }
                }
                itemsIndexed(state.recentChannels, key = { _, recent -> "${recent.ref.playlistId}:${recent.ref.ordinal}" }) { index, recent ->
                    val description = stringResource(R.string.livetv_recent_channel, recent.name)
                    Button(
                        onClick = { onRecentChannel(recent.ref) },
                        modifier = (if (!pauseButtons && !state.hasOtherVersions && !state.canRestart && !state.hasLastChannel && index == 0) Modifier.focusRequester(buttonsFocus) else Modifier)
                            .semantics { contentDescription = description },
                        scale = ButtonDefaults.scale(focusedScale = UiTokens.FocusScale),
                        border = ButtonDefaults.border(focusedBorder = TvDimens.FocusBorder),
                    ) {
                        RecentChannelLogo(recent.name, recent.logoUrl, Modifier.size(36.dp))
                    }
                }
            }
        }
    }
}

/** "Paused", how far behind live, and storage / buffer notices (R44-R47). */
@Composable
private fun PauseStatusLine(state: LivePlayerUiState, includePosition: Boolean = true) {
    val ts = state.timeshift
    val parts = buildList {
        if (includePosition && state.paused) add(stringResource(R.string.player_paused))
        if (includePosition && ts.isBehindLive) add(stringResource(R.string.player_behind_live, formatBehindLive(ts.behindLiveMs)))
        when {
            ts.skippedAhead -> add(stringResource(R.string.player_pause_skipped_ahead))
            ts.unavailable == TimeshiftUnavailable.LOW_STORAGE -> add(stringResource(R.string.player_pause_unavailable_storage))
            ts.unavailable == TimeshiftUnavailable.DISK_ERROR -> add(stringResource(R.string.player_pause_unavailable_disk))
        }
    }
    if (parts.isNotEmpty()) {
        Text(text = parts.joinToString(" · "), color = UiTokens.Accent, style = MaterialTheme.typography.titleMedium)
    }
}

/** Seek bar over the pause buffer: "Paused", "-m:ss", a red live marker and "LIVE" (mockup). */
@Composable
private fun PauseTimeline(state: LivePlayerUiState) {
    val ts = state.timeshift
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    ) {
        if (state.paused) {
            Text(
                text = stringResource(R.string.player_paused),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.background(Color(0x80000000), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(text = behindLiveChipText(ts.behindLiveMs), fontSize = 12.sp, color = Color.White)
        TimelineBar(timeshiftPositionFraction(ts.behindLiveMs, ts.canSkipBackMs), Modifier.weight(1f))
        Text(text = stringResource(R.string.player_timeline_live), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

/** 56 dp rounded channel tile: the logo when there is one, otherwise the number on a gradient. */
@Composable
private fun ChannelTile(name: String, number: Int?, logoUrl: String?) {
    val hue = channelTileHue(name)
    val hasLogo = !logoUrl.isNullOrBlank()
    val background = if (hasLogo) {
        Brush.linearGradient(listOf(Color(0xFF1F2933), Color(0xFF2C3F52)))
    } else {
        Brush.linearGradient(listOf(Color.hsv(hue, 0.6f, 0.5f), Color.hsv((hue + 30f) % 360f, 0.6f, 0.75f)))
    }
    Box(
        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(11.dp)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (hasLogo) {
            RecentChannelLogo(name, logoUrl, Modifier.fillMaxSize().padding(6.dp))
        } else {
            Text(
                text = number?.toString() ?: name.trim().firstOrNull()?.uppercase().orEmpty(),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}

/** Status pill: LIVE (red) or how far behind live (accent). */
@Composable
private fun OverlayChip(text: String, container: Color, content: Color) {
    Text(
        text = text,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp,
        color = content,
        maxLines = 1,
        modifier = Modifier.background(container, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Outlined quality badge (FHD, HD, ...). */
@Composable
private fun OutlinedQualityBadge(text: String) {
    Text(
        text = text,
        fontSize = 9.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        maxLines = 1,
        modifier = Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun VersionsPanel(versions: List<VersionItem>, onSelect: (String) -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    Column(
        modifier = modifier
            .width(440.dp)
            .fillMaxHeight()
            .background(Color(0xE0101010))
            .padding(UiTokens.SpaceL)
            .testTag(LivePlayerTags.VERSIONS),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        Text(text = stringResource(R.string.player_other_versions), style = MaterialTheme.typography.titleLarge, color = Color.White)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            itemsIndexed(versions, key = { _, item -> item.version.id }) { index, item ->
                val focusIndex = versions.indexOfFirst { it.isCurrent }.coerceAtLeast(0)
                ListItem(
                    selected = item.isCurrent,
                    onClick = { onSelect(item.version.id) },
                    modifier = if (index == focusIndex) Modifier.focusRequester(focus) else Modifier,
                    headlineContent = { Text(item.version.label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val parts = listOfNotNull(
                            if (item.isCurrent) stringResource(R.string.player_version_playing) else null,
                            if (item.version.hasArchive) stringResource(R.string.player_version_catchup) else null,
                        )
                        if (parts.isNotEmpty()) Text(parts.joinToString(" · "))
                    },
                    trailingContent = { item.version.quality.badge()?.let { TvBadge(it) } },
                )
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
private fun NumberEntryBadge(digits: String, notFound: String?, modifier: Modifier) {
    Text(
        text = if (digits.isNotEmpty()) digits else stringResource(R.string.player_number_not_found, notFound.orEmpty()),
        style = if (digits.isNotEmpty()) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium,
        color = Color.White,
        modifier = modifier
            .background(Color(0xC0000000), MaterialTheme.shapes.small)
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .testTag(LivePlayerTags.NUMBER_ENTRY)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private fun digitOf(keyCode: Int): Int? = when (keyCode) {
    in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> keyCode - AndroidKeyEvent.KEYCODE_0
    in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> keyCode - AndroidKeyEvent.KEYCODE_NUMPAD_0
    else -> null
}

private const val TICK_MS = 30_000L
