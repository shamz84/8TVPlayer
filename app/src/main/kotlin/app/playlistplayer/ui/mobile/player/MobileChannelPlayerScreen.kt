package app.playlistplayer.ui.mobile.player

import app.playlistplayer.ui.common.ScreenWakePolicy
import app.playlistplayer.ui.common.KeepScreenOn
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import app.playlistplayer.R
import app.playlistplayer.core.player.ConfiguredPlayer
import app.playlistplayer.feature.live.CatchupRequest
import app.playlistplayer.feature.live.LivePlayerEvent
import app.playlistplayer.feature.live.LivePlayerUiState
import app.playlistplayer.feature.live.LiveChannel
import app.playlistplayer.feature.live.LivePlayerViewModel
import app.playlistplayer.feature.live.LiveStartError
import app.playlistplayer.ui.tv.player.indicatorText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.playlistplayer.feature.live.ChannelRef
import app.playlistplayer.ui.common.RecentChannelLogo
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.programmeBlurb
import app.playlistplayer.ui.common.liveVideoInfoLabel
import app.playlistplayer.ui.common.formatClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.common.Media3Tracks

object MobileChannelPlayerTags {
    const val ROOT = "mobile.channelPlayer"
    const val CONTROLS = "mobile.channelPlayer.controls"
    const val LAST_CHANNEL = "mobile.channelPlayer.lastChannel"
    const val BLURB = "mobile.channelPlayer.blurb"
    const val CORNER_INDICATOR = "mobile.channelPlayer.cornerIndicator"
}

/**
 * Fullscreen landscape live player driven by the shared U9 [LivePlayerViewModel] (used when the
 * guide dependencies are wired): now/next with progress, quality badge, previous / next channel
 * within the group, "Restart programme" when the airing programme is on catch-up (→ [onStartCatchup]),
 * and the U6 status / error panels. Tap toggles the overlay (no double tap on live).
 *
 * One options bar (clock, Channels, Other versions, Picture, Audio and subtitles, Picture in
 * picture, Close) opens right-hand panels; the open panel's button is highlighted. Channels need
 * [groupChannels] (the channels of the tuned channel's group); the settings shortcut of the
 * "Account expired" panel needs [onOpenSettings].
 *
 * [onChannelChanged] reports the tuned channel's ordinal so the host can keep its back-stack entry
 * current (a later re-creation then re-tunes the channel the user was watching).
 */
@Composable
fun MobileChannelPlayerScreen(
    viewModel: LivePlayerViewModel,
    player: ConfiguredPlayer,
    onStartCatchup: (CatchupRequest) -> Unit,
    onChannelChanged: (ChannelRef) -> Unit,
    onExit: () -> Unit,
    groupChannels: (suspend (LiveChannel) -> List<LiveChannel>)? = null,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    FullscreenLandscapeEffect()
    val exo = player.exoPlayer
    val state by viewModel.state.collectAsStateWithLifecycle()
    val startCatchup by rememberUpdatedState(onStartCatchup)
    val channelChanged by rememberUpdatedState(onChannelChanged)
    val exit by rememberUpdatedState(onExit)
    var panel by remember { mutableStateOf<PlayerPanel?>(null) }
    var muted by remember(exo) { mutableStateOf(exo.volume == 0f) }
    val activity = LocalActivity.current
    val pipAvailable = remember(activity) { canEnterPictureInPicture(activity) }
    val tracks = state.tracks
    val panelOpen by rememberUpdatedState(panel != null)

    fun closePanel() {
        panel = null
        viewModel.showOverlay()
    }

    fun togglePanel(target: PlayerPanel) {
        if (panel == target) {
            closePanel()
        } else {
            panel = target
            viewModel.showOverlay()
        }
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
    LaunchedEffect(state.channel?.playlistId, state.channel?.ordinal) {
        state.channel?.let { channelChanged(ChannelRef(it.playlistId, it.ordinal)) }
    }

    DisposableEffect(viewModel, exo) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) {
                viewModel.onTracksChanged(Media3Tracks.options(t))
            }
        }
        exo.addListener(listener)
        onDispose {
            exo.removeListener(listener)
            // The shared player outlives this screen: never leave it muted for the next one.
            exo.volume = 1f
            viewModel.stop()
        }
    }

    BackHandler {
        when {
            panel != null -> closePanel()
            state.versionsOpen -> viewModel.closeVersions()
            else -> exit()
        }
    }

    val blocking = state.status.error != null || state.startError != null
    KeepScreenOn(ScreenWakePolicy.isActive(state.status, starting = state.loading, blocked = state.startError != null))

    val channelsDescription = stringResource(R.string.p2_channels)
    val versionsDescription = stringResource(R.string.mobile_other_versions)
    val pictureDescription = stringResource(R.string.p2_picture)
    val tracksDescription = stringResource(R.string.p2_audio_subtitles)
    val pipDescription = stringResource(R.string.p2_pip)
    val tools = buildList {
        if (groupChannels != null) add(PlayerTool("\u2630", channelsDescription, panel == PlayerPanel.CHANNELS) { togglePanel(PlayerPanel.CHANNELS) })
        if (state.hasOtherVersions) add(PlayerTool("\u29C9", versionsDescription, panel == PlayerPanel.VERSIONS) { togglePanel(PlayerPanel.VERSIONS) })
        add(PlayerTool("\u26F6", pictureDescription, panel == PlayerPanel.PICTURE) { togglePanel(PlayerPanel.PICTURE) })
        if (tracks.hasChoices) add(PlayerTool("\uD83D\uDCAC", tracksDescription, panel == PlayerPanel.TRACKS) { togglePanel(PlayerPanel.TRACKS) })
        if (pipAvailable) {
            add(
                PlayerTool("\u25A3", pipDescription, false) {
                    panel = null
                    viewModel.hideOverlay()
                    enterPictureInPicture(activity)
                },
            )
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black).testTag(MobileChannelPlayerTags.ROOT)) {
        VideoSurface(exo, Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(viewModel) {
                    detectTapGestures(
                        onTap = {
                            if (panelOpen) {
                                panel = null
                                viewModel.showOverlay()
                            } else {
                                viewModel.toggleOverlay()
                            }
                        },
                    )
                },
        )

        // "Switched to" only; buffering is a small corner indicator instead of a centre spinner (U22).
        PlaybackStatusBanner(state.status.copy(indicator = null), Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 56.dp))
        state.cornerIndicator?.let { indicator ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .safeDrawingPadding()
                    .padding(end = 16.dp, bottom = if (state.overlayVisible) 120.dp else 16.dp)
                    .background(Scrim, MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag(MobileChannelPlayerTags.CORNER_INDICATOR),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(12.dp), color = Color.White, strokeWidth = 2.dp)
                Text(indicatorText(indicator), color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }

        if (state.overlayVisible || blocking || panel != null) {
            ChannelOverlay(
                state = state,
                tools = tools,
                muted = muted,
                onToggleMute = {
                    muted = !muted
                    exo.volume = if (muted) 0f else 1f
                    viewModel.showOverlay()
                },
                onClose = { exit() },
                onPrevious = {
                    viewModel.channelDown()
                    viewModel.showOverlay()
                },
                onNext = {
                    viewModel.channelUp()
                    viewModel.showOverlay()
                },
                onRestart = viewModel::restart,
                onTogglePause = viewModel::togglePause,
                onSkip = viewModel::skip,
                onGoLive = viewModel::goLive,
                onLastChannel = {
                    viewModel.lastChannel()
                    viewModel.showOverlay()
                },
                onRecentChannel = viewModel::tuneRecent,
                modifier = Modifier.fillMaxSize(),
            )
        }

        panel?.let { open ->
            val panelModifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(top = 56.dp, end = 8.dp, bottom = 8.dp)
            when (open) {
                PlayerPanel.CHANNELS -> {
                    if (groupChannels != null) {
                        ChannelsPanel(
                            current = state.channel,
                            load = groupChannels,
                            onPick = { channel ->
                                viewModel.tuneRecent(ChannelRef(channel.playlistId, channel.ordinal))
                                closePanel()
                            },
                            modifier = panelModifier,
                        )
                    }
                }
                PlayerPanel.VERSIONS -> VersionsPanel(
                    state = state,
                    onPick = { id ->
                        viewModel.switchTo(id)
                        closePanel()
                    },
                    modifier = panelModifier,
                )
                PlayerPanel.PICTURE -> PicturePanel(panelModifier)
                PlayerPanel.TRACKS -> TracksPanel(
                    audio = tracks.audio,
                    subtitles = tracks.subtitles,
                    onAudio = viewModel::selectAudio,
                    onSubtitle = viewModel::selectSubtitle,
                    modifier = panelModifier,
                )
            }
        }

        state.startError?.let { error ->
            val message = stringResource(
                when (error) {
                    LiveStartError.NOT_FOUND -> R.string.player_start_not_found
                    LiveStartError.NOT_PLAYABLE -> R.string.player_start_not_playable
                    LiveStartError.NO_ACCOUNT -> R.string.player_start_no_account
                },
            )
            PlayerMessagePanel(
                title = state.channel?.name,
                message = message,
                actions = if (error == LiveStartError.NOT_FOUND) {
                    listOf(PanelAction(stringResource(R.string.mobile_back)) { exit() })
                } else {
                    listOf(
                        PanelAction(stringResource(R.string.player_retry)) { viewModel.retry() },
                        PanelAction(stringResource(R.string.p2_close_player)) { exit() },
                    )
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (state.startError == null) {
            state.status.error?.let { error ->
                PlaybackErrorPanelView(
                    error = error,
                    onRetry = viewModel::retry,
                    onClose = { exit() },
                    onSwitchChannel = {
                        if (groupChannels != null) {
                            panel = PlayerPanel.CHANNELS
                        } else {
                            viewModel.channelUp()
                        }
                    },
                    onOtherVersions = if (state.hasOtherVersions) {
                        { panel = PlayerPanel.VERSIONS }
                    } else {
                        null
                    },
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
private fun ChannelsPanel(
    current: LiveChannel?,
    load: suspend (LiveChannel) -> List<LiveChannel>,
    onPick: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    var channels by remember(current?.playlistId, current?.groupOrdinal) { mutableStateOf<List<LiveChannel>?>(null) }
    val loader by rememberUpdatedState(load)
    LaunchedEffect(current?.playlistId, current?.groupOrdinal) {
        if (current != null && channels == null) {
            channels = try {
                loader(current).filter { it.isPlayable }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(channels) {
        val index = channels.orEmpty().indexOfFirst { it.ordinal == current?.ordinal }
        if (index > 0) listState.scrollToItem(index)
    }
    PlayerSidePanel(title = stringResource(R.string.p2_channels_title), modifier = modifier, listState = listState) {
        val list = channels
        when {
            list == null -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            list.isEmpty() -> item(key = "empty") {
                Text(stringResource(R.string.p2_no_channels), color = UiTokens.OnSurfaceMuted, modifier = Modifier.padding(16.dp))
            }
            else -> itemsIndexed(list, key = { _, channel -> channel.ordinal }) { index, channel ->
                PanelRow(
                    label = channel.name,
                    supporting = stringResource(R.string.p2_channel_number, index + 1),
                    selected = channel.ordinal == current?.ordinal,
                    onClick = { onPick(channel) },
                    leading = { RecentChannelLogo(channel.name, channel.logoUrl, Modifier.size(40.dp)) },
                )
            }
        }
    }
}

@Composable
private fun VersionsPanel(
    state: LivePlayerUiState,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val catchupLabel = stringResource(R.string.player_version_catchup)
    val playingLabel = stringResource(R.string.p2_version_playing)
    val failoverLabel = stringResource(R.string.p2_version_failover)
    PlayerSidePanel(title = stringResource(R.string.p2_versions_title), modifier = modifier) {
        if (state.versions.isEmpty()) {
            item(key = "empty") {
                Text(stringResource(R.string.mobile_no_other_versions), color = UiTokens.OnSurfaceMuted, modifier = Modifier.padding(16.dp))
            }
        }
        items(state.versions, key = { it.version.id }) { item ->
            val supporting = listOfNotNull(
                item.version.quality.badge(),
                if (item.version.hasArchive) catchupLabel else null,
                if (item.isCurrent) playingLabel else failoverLabel,
            ).joinToString("  \u00B7  ")
            PanelRow(
                label = item.version.label,
                supporting = supporting,
                selected = item.isCurrent,
                onClick = { onPick(item.version.id) },
            )
        }
    }
}

@Composable
private fun ChannelOverlay(
    state: LivePlayerUiState,
    tools: List<PlayerTool>,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onClose: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRestart: () -> Unit,
    onTogglePause: () -> Unit,
    onSkip: (Long) -> Unit,
    onGoLive: () -> Unit,
    onLastChannel: () -> Unit,
    onRecentChannel: (ChannelRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.testTag(MobileChannelPlayerTags.CONTROLS)) {
        Row(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Scrim).safeDrawingPadding().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val ts = state.timeshift
                    if (ts.isBehindLive) {
                        PlayerStatusChip(
                            stringResource(R.string.p2_chip_behind, formatClock(ts.behindLiveMs)),
                            UiTokens.Accent,
                            UiTokens.OnAccent,
                        )
                    } else {
                        PlayerStatusChip(stringResource(R.string.p2_chip_live), LiveChipColor)
                    }
                    Text(
                        text = listOfNotNull(state.number?.toString(), state.channel?.name).joinToString("  "),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    state.qualityBadge?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.background(Color(0x60FFFFFF), MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    liveVideoInfoLabel()?.let {
                        Text(
                            it,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.background(Color(0x40FFFFFF), MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                val versionLabel = state.currentVersionLabel
                if (versionLabel != null && versionLabel != state.channel?.name) {
                    Text(versionLabel, color = Color(0xFFCCCCCC), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PlayerClockChip()
            PlayerToolRow(tools)
            PlayerIconButton("\u2715", stringResource(R.string.mobile_close_player), onClose)
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Scrim).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val nowNext = state.nowNext
            val now = nowNext?.now
            if (nowNext != null) {
                Text(
                    text = now?.let { stringResource(R.string.player_now, it.title ?: stringResource(R.string.player_untitled)) }
                        ?: stringResource(R.string.player_no_guide),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                nowNext.progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                nowNext.next?.let {
                    Text(
                        stringResource(R.string.player_next, it.title ?: stringResource(R.string.player_untitled)),
                        color = Color(0xFFCCCCCC),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                now?.let { programmeBlurb(it.description, it.title) }?.let { blurb ->
                    Text(
                        text = blurb,
                        color = Color(0xFFE0E0E0),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(MobileChannelPlayerTags.BLURB),
                    )
                }
            }
            if (state.recentChannels.isNotEmpty()) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.recentChannels.forEach { recent ->
                        val description = stringResource(R.string.livetv_recent_channel, recent.name)
                        IconButton(
                            onClick = { onRecentChannel(recent.ref) },
                            modifier = Modifier.semantics { contentDescription = description },
                        ) {
                            RecentChannelLogo(recent.name, recent.logoUrl, Modifier.size(36.dp))
                        }
                    }
                }
            }
            TimeshiftControls(state.timeshift, state.canPause, state.paused, onTogglePause, onSkip, onGoLive)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayerIconButton("\u23EE", stringResource(R.string.mobile_previous_channel), onPrevious)
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    if (state.canRestart) {
                        OutlinedButton(onClick = onRestart) { Text("\u21BA  " + stringResource(R.string.player_restart_programme), color = Color.White) }
                    }
                    if (state.hasLastChannel) {
                        OutlinedButton(onClick = onLastChannel, modifier = Modifier.testTag(MobileChannelPlayerTags.LAST_CHANNEL)) {
                            Text(stringResource(R.string.player_last_channel), color = Color.White)
                        }
                    }
                }
                PlayerIconButton(
                    if (muted) "\uD83D\uDD07" else "\uD83D\uDD0A",
                    stringResource(if (muted) R.string.p2_unmute else R.string.p2_mute),
                    onToggleMute,
                    modifier = Modifier.testTag(PlayerPanelTags.MUTE),
                )
                PlayerIconButton("\u23ED", stringResource(R.string.mobile_next_channel), onNext)
            }
        }
    }
}

private const val TICK_MS = 30_000L
