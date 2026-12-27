package app.playlistplayer.ui.tv.livetv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as storedViewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.feature.epg.EpgGridViewModel
import app.playlistplayer.feature.epg.EpgRow
import app.playlistplayer.feature.epg.FocusedProgramme
import app.playlistplayer.feature.epg.ProgrammeTiming
import app.playlistplayer.feature.live.CatchupRequest
import app.playlistplayer.feature.live.ChannelRef
import app.playlistplayer.feature.live.LiveChannel
import app.playlistplayer.feature.live.RecentChannel
import app.playlistplayer.ui.common.GuideDependencies
import app.playlistplayer.ui.common.UiState
import app.playlistplayer.ui.common.GuideRuler
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.rememberGuideDateFormatter
import app.playlistplayer.ui.common.live.LiveTvViewModel
import app.playlistplayer.ui.common.live.NumberEntryController
import app.playlistplayer.ui.common.rememberTimeFormatter
import app.playlistplayer.ui.tv.components.TvButton
import app.playlistplayer.ui.tv.components.TvUiState
import app.playlistplayer.ui.tv.epg.EpgDayRow
import app.playlistplayer.ui.tv.epg.EpgGridScreen
import app.playlistplayer.ui.tv.epg.TV_GUIDE_ROW_BLOCK
import app.playlistplayer.ui.tv.live.GroupRail
import app.playlistplayer.ui.tv.live.NumberEntryOverlay
import app.playlistplayer.ui.tv.live.digitFor
import app.playlistplayer.ui.tv.player.ProgressBar
import app.playlistplayer.ui.tv.theme.TvDebugColors
import app.playlistplayer.ui.tv.theme.TvDensity
import app.playlistplayer.ui.tv.theme.debugTint
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

object LiveTvTags {
    const val ROOT = "livetv"
    const val GRID_PANE = "livetv.grid"
    const val DETAILS = "livetv.details"
    const val PREVIEW = "livetv.preview"
    const val GROUPS_PANEL = "livetv.groups"
    const val LAST_CHANNEL = "livetv.lastChannel"
}

/**
 * Live TV (U9, U21; TiviMate layout): the top ~35 % shows the focused programme (channel logo,
 * number and name, title, time with progress, description, catch-up badge) beside a live preview;
 * below, the dense guide of the selected group ([EpgGridScreen] over the shared
 * [EpgGridViewModel], one per group in the activity store, rows loaded lazily). Groups (sectioned by
 * playlist name, R25) are in a side panel that slides in and pushes the guide to the right.
 *
 * - Preview: [preview] renders the app's single player while [LiveTvViewModel] reports a live
 *   channel playing (it IS the playing stream; nothing opens a second connection); otherwise the
 *   focused channel's logo. Selecting the preview calls [onFullscreen] with the playing channel
 *   (the player adopts the stream); "Last channel" tunes the previous one.
 * - Groups panel: Left on the channel column, Menu, or Back in the guide open it; OK on a group
 *   selects it, closes the panel and focuses the guide; Right or Back hides it.
 * - In the guide, OK on a channel plays it via [onPlayChannel] (the playing one goes fullscreen
 *   without re-tuning); programmes keep the guide's routing.
 * - Digits jump to the Nth channel of the group ([NumberEntryController]).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveTvScreen(
    viewModel: LiveTvViewModel,
    guide: GuideDependencies,
    onPlayChannel: (LiveChannel) -> Unit,
    onPlayCatchup: (CatchupRequest) -> Unit,
    modifier: Modifier = Modifier,
    preview: (@Composable (Modifier) -> Unit)? = null,
    onFullscreen: (ChannelRef) -> Unit = {},
    onReorderPlaylists: (List<Long>) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showOrder by remember { mutableStateOf(false) }
    var showRecent by remember { mutableStateOf(false) }
    val history by guide.history.state.collectAsStateWithLifecycle()
    var contentHasFocus by remember { mutableStateOf(false) }
    /** Starts pending: the grid takes focus once loaded each time the screen is shown. */
    var gridFocusRequest by remember { mutableIntStateOf(1) }
    val numberEntry = remember { NumberEntryController() }
    var entry by remember { mutableStateOf(NumberEntryController.State()) }
    var notFound by remember { mutableStateOf<String?>(null) }
    var entryReturnPending by remember { mutableStateOf(true) }
    var guideToast by remember { mutableStateOf<GuideLimitToast?>(null) }

    val group = state.selectedGroup
    val grid: EpgGridViewModel? = group?.let { key ->
        storedViewModel(key = "tv-livetv-${key.playlistId}-${key.groupOrdinal}") {
            EpgGridViewModel(key, guide.channels, guide.grid, guide.coordinator, guide.clock, guide.zone,
                rowBlock = TV_GUIDE_ROW_BLOCK,
                initialChannelOrdinal = state.restoreChannel ?: state.playing?.takeIf { it.playlistId == key.playlistId }?.ordinal)
        }
    }
    val rowsState = grid?.state?.collectAsStateWithLifecycle()
    val playableCount by remember(rowsState) { derivedStateOf { rowsState?.value?.rows?.size ?: 0 } }
    // Display-only banner / preview data: recompose only when their (value) content changes.
    val recentList = history.recent
    val playingRef = state.playing
    val recentTiles by remember(rowsState, recentList) {
        derivedStateOf { buildRecentTiles(recentList, rowsState?.value?.rows.orEmpty()) }
    }
    val previewCaption by remember(rowsState, playingRef, recentList) {
        derivedStateOf { previewCaptionFor(playingRef, rowsState?.value?.rows.orEmpty(), recentList) }
    }

    LaunchedEffect(grid) {
        if (entryReturnPending && grid != null) {
            entryReturnPending = false
            if (grid.state.value.rows.isNotEmpty()) {
                grid.onReturn(state.playing?.takeIf { it.playlistId == group?.playlistId }?.ordinal)
            }
        }
    }

    // The focused cell of the selected group's guide drives the details area.
    LaunchedEffect(grid) {
        if (grid == null) viewModel.onFocused(null) else grid.focusedProgramme.collect(viewModel::onFocused)
    }
    // First open: focus the last channel played in its restored group.
    LaunchedEffect(grid, state.restoreChannel) {
        val ordinal = state.restoreChannel ?: return@LaunchedEffect
        if (grid == null) return@LaunchedEffect
        grid.onFocus(ordinal, null)
        viewModel.onRestoreHandled()
        gridFocusRequest++
    }

    fun handle(outcome: NumberEntryController.Outcome?) {
        when (outcome) {
            is NumberEntryController.Outcome.Jump -> rowsState?.value?.rows?.firstOrNull { it.number == outcome.number }?.let { row ->
                grid?.onFocus(row.channel.ordinal, null)
                gridFocusRequest++
            }
            is NumberEntryController.Outcome.Ignored -> notFound = outcome.digits
            null -> Unit
        }
        entry = numberEntry.state
    }

    // Commit the pending number 1.5 s after the last digit.
    LaunchedEffect(entry.deadlineMillis) {
        val deadline = entry.deadlineMillis ?: return@LaunchedEffect
        delay((deadline - SystemClock.uptimeMillis()).coerceAtLeast(0))
        handle(numberEntry.onTimeout(SystemClock.uptimeMillis(), playableCount))
    }
    LaunchedEffect(notFound) {
        if (notFound != null) {
            delay(NumberEntryController.DEFAULT_TIMEOUT_MILLIS)
            notFound = null
        }
    }
    LaunchedEffect(guideToast) {
        if (guideToast != null) {
            delay(GUIDE_TOAST_MILLIS)
            guideToast = null
        }
    }

    fun closePanel() {
        viewModel.closeGroupsPanel()
        gridFocusRequest++
    }

    BackHandler(enabled = entry.isActive) {
        numberEntry.cancel()
        entry = numberEntry.state
    }
    BackHandler(enabled = !entry.isActive && state.groupsPanelOpen) { closePanel() }
    // Back in the guide: first back to the current time, then (already at now) the groups panel.
    BackHandler(enabled = !entry.isActive && !state.groupsPanelOpen && contentHasFocus && group != null && !showRecent && !showOrder) {
        if (grid != null && grid.isAwayFromNow()) {
            grid.jumpToNow()
            gridFocusRequest++
        } else {
            viewModel.openGroupsPanel()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(UiTokens.Background)
            .testTag(LiveTvTags.ROOT)
            .onFocusChanged { contentHasFocus = it.hasFocus }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = event.nativeKeyEvent.keyCode
                val digit = digitFor(code)
                when {
                    digit != null && playableCount > 0 -> {
                        notFound = null
                        handle(numberEntry.onDigit(digit, SystemClock.uptimeMillis(), playableCount))
                        true
                    }
                    (code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER) && entry.isActive -> {
                        handle(numberEntry.commit(playableCount))
                        true
                    }
                    code == AndroidKeyEvent.KEYCODE_MENU -> {
                        showRecent = true
                        true
                    }
                    // Mockup: rewind / fast-forward (or page up / down) step the guide a day, play/pause (or Home, N) jump to now.
                    grid != null && contentHasFocus && !state.groupsPanelOpen && dayStepFor(code) != 0 -> {
                        val delta = dayStepFor(code)
                        if (!grid.stepDay(delta)) {
                            val days = grid.state.value.days
                            if (days.isNotEmpty()) {
                                val limit = if (delta < 0) -days.first().offset else days.last().offset
                                guideToast = GuideLimitToast(back = delta < 0, days = limit, at = SystemClock.uptimeMillis())
                            }
                        }
                        true
                    }
                    grid != null && contentHasFocus && !state.groupsPanelOpen && isNowKey(code) -> {
                        grid.jumpToNow()
                        gridFocusRequest++
                        true
                    }
                    code == AndroidKeyEvent.KEYCODE_LAST_CHANNEL && state.lastChannel != null -> {
                        state.lastChannel?.let(onFullscreen)
                        true
                    }
                    else -> false
                }
            },
    ) {
        TvUiState(state = state.sections, modifier = Modifier.fillMaxSize().padding(TvDensity.ScreenPadding)) { sections ->
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
            AnimatedVisibility(
                visible = state.groupsPanelOpen,
                enter = slideInHorizontally { -it } + expandHorizontally(expandFrom = Alignment.Start),
                exit = slideOutHorizontally { -it } + shrinkHorizontally(shrinkTowards = Alignment.Start),
            ) {
            GroupRail(
                sections = sections,
                selected = group,
                onFocusGroup = {},
                onOpenGroup = { key ->
                    viewModel.selectGroup(key)
                    closePanel()
                },
                compact = true,
                focusSelected = state.groupsPanelOpen,
                modifier = Modifier
                    .width(TvDensity.GroupsPanelWidth)
                    .fillMaxHeight()
                    .clip(TvDensity.CardShape)
                    .background(UiTokens.Surface)
                    .debugTint(TvDebugColors.Tree)
                    .padding(horizontal = UiTokens.SpaceXs, vertical = UiTokens.SpaceS)
                    .testTag(LiveTvTags.GROUPS_PANEL)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT) {
                            closePanel()
                            true
                        } else {
                            false
                        }
                    },
            )
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                Row(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(TvDensity.DetailsFraction),
                    horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
                ) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight().debugTint(TvDebugColors.Details), verticalArrangement = Arrangement.SpaceBetween) {
                        DetailsPane(viewModel, guide.clock, Modifier.weight(1f, fill = false))
                        if (grid != null) key(group) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM)) {
                                if (recentTiles.isNotEmpty()) RecentStrip(recentTiles)
                                EpgDayRow(grid, Modifier.weight(1f))
                            }
                        }
                    }
                    PreviewPane(
                        viewModel = viewModel,
                        preview = preview,
                        onFullscreen = onFullscreen,
                        caption = previewCaption,
                        modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true).debugTint(TvDebugColors.Preview),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(TvDensity.CardShape)
                        .background(UiTokens.Surface)
                        .testTag(LiveTvTags.GRID_PANE),
                ) {
                    if (group != null && grid != null) {
                        val section = sections.firstOrNull { it.playlistId == group.playlistId }
                        val groupName = section?.groups?.firstOrNull { it.key == group }?.name
                        // Per-group grid UI state (scroll, handled focus requests).
                        key(group) {
                            EpgGridScreen(
                                viewModel = grid,
                                onPlayCatchup = onPlayCatchup,
                                onWatchLive = onPlayChannel,
                                title = if (section != null && groupName != null) {
                                    stringResource(R.string.tv_guide_group_label, section.name, groupName)
                                } else {
                                    null
                                },
                                autoFocus = !state.groupsPanelOpen,
                                focusRequest = gridFocusRequest,
                                onOpenGroups = viewModel::openGroupsPanel,
                                resetOnEntry = false,
                            )
                        }
                    }
                }
                KeyHints()
            }
            }
        }
        guideToast?.let { toast ->
            val text = when {
                !toast.back -> stringResource(R.string.t1_guide_ahead_limit, toast.days)
                toast.days <= 0 -> stringResource(R.string.t1_guide_history_none)
                else -> stringResource(R.string.t1_guide_history_limit, toast.days)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = UiTokens.Background,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
                    .background(UiTokens.OnBackground, RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        (state.sections as? UiState.Content)?.value?.let { sections ->
            if (showRecent) {
                RecentChannelsDialog(
                    recent = history.recent,
                    onPlay = onFullscreen,
                    onOrderPlaylists = if (sections.size > 1) ({ showOrder = true }) else null,
                    onDismiss = { showRecent = false },
                )
            }
            if (showOrder) {
                PlaylistOrderDialog(
                    playlists = sections.map { OrderablePlaylist(it.playlistId, it.name) },
                    onSave = onReorderPlaylists,
                    onDismiss = { showOrder = false },
                )
            }
        }
        if (state.sections is UiState.Content) {
            NumberEntryOverlay(digits = entry.digits, notFound = notFound, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

/** The focused programme; observes only [LiveTvViewModel.focused], so focus moves recompose this alone. */
@Composable
private fun DetailsPane(viewModel: LiveTvViewModel, clock: () -> Long, modifier: Modifier) {
    val focused by viewModel.focused.collectAsStateWithLifecycle()
    val f = focused ?: return
    val time = rememberTimeFormatter()
    val dateFormat = rememberGuideDateFormatter()
    val start = f.startMillis
    val stop = f.stopMillis
    // Mockup banner: status chip + "Ch N · name · range", large title, progress, blurb.
    val (statusText, statusBg, statusFg) = when (f.timing) {
        ProgrammeTiming.AIRING -> Triple(stringResource(R.string.livetv_status_live), UiTokens.Error, Color.White)
        ProgrammeTiming.PAST -> Triple(stringResource(R.string.livetv_status_earlier), UiTokens.SurfaceVariant, UiTokens.OnSurfaceMuted)
        else -> Triple(stringResource(R.string.livetv_status_next), UiTokens.Accent, UiTokens.OnAccent)
    }
    val range = if (start != null && stop != null) {
        listOfNotNull(GuideRuler.datePrefix(start, clock(), dateFormat), "${time(start)} – ${time(stop)}").joinToString(" · ")
    } else {
        null
    }
    Column(modifier = modifier.testTag(LiveTvTags.DETAILS), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
            if (f.programmeId != null) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = statusFg,
                    modifier = Modifier.background(statusBg, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Logo(f.channel.logoUrl, Modifier.size(TvDensity.LogoSize))
            Text(
                text = listOfNotNull("${f.number}", f.channel.name, range).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = UiTokens.OnSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (f.catchup) {
                Text(
                    text = stringResource(R.string.livetv_catchup_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = UiTokens.OnAccent,
                    modifier = Modifier.background(UiTokens.Accent, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = f.title ?: stringResource(if (f.programmeId == null) R.string.epg_no_guide_data else R.string.epg_untitled),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.SemiBold,
            color = UiTokens.OnBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (f.timing == ProgrammeTiming.AIRING && start != null && stop != null && stop > start) {
            val progress = ((clock() - start).toFloat() / (stop - start)).coerceIn(0f, 1f)
            ProgressBar(progress, Modifier.width(210.dp))
        }
        f.subTitle?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        f.description?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = UiTokens.OnSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

/**
 * The live preview: the shared player's video while a channel plays (selecting it goes fullscreen),
 * else the focused channel's logo. Reads the focused channel through `derivedStateOf`, so only a
 * change of channel (not of programme) recomposes it.
 */
@Composable
private fun PreviewPane(
    viewModel: LiveTvViewModel,
    preview: (@Composable (Modifier) -> Unit)?,
    onFullscreen: (ChannelRef) -> Unit,
    caption: PreviewCaption?,
    modifier: Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusedState = viewModel.focused.collectAsStateWithLifecycle()
    val focusedChannel by remember(focusedState) { derivedStateOf { focusedState.value?.channel } }
    val playing = state.playing
    Box(modifier = modifier.clip(TvDensity.PreviewShape).background(Color.Black).testTag(LiveTvTags.PREVIEW)) {
        if (playing != null && preview != null) {
            val description = stringResource(R.string.livetv_preview_description, focusedChannel?.takeIf { it.ordinal == playing.ordinal }?.name.orEmpty())
            Surface(
                onClick = { onFullscreen(playing) },
                modifier = Modifier.fillMaxSize().semantics { contentDescription = description },
                shape = ClickableSurfaceDefaults.shape(TvDensity.PreviewShape),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color.Black, focusedContainerColor = Color.Black),
                border = ClickableSurfaceDefaults.border(focusedBorder = TvDensity.CellFocusBorder),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            ) {
                preview(Modifier.fillMaxSize())
            }
            // Large faint channel number behind the badge and caption (mockup).
            caption?.number?.let { number ->
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 85.sp, lineHeight = 90.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.2f),
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Text(
                text = stringResource(R.string.livetv_status_live),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .background(UiTokens.Error, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            val captionGradient = Brush.verticalGradient(listOf(Color.Transparent, Color(0xA6000000)))
            if (caption != null) {
                // "Ch N · channel" over the programme now playing, on a gradient (mockup).
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(captionGradient)
                        .padding(start = 11.dp, end = 11.dp, top = 22.dp, bottom = 8.dp),
                ) {
                    Text(
                        text = caption.number?.let { stringResource(R.string.t1_preview_caption, it, caption.name) } ?: caption.name,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 12.sp),
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    caption.title?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                val name = focusedChannel?.takeIf { it.ordinal == playing.ordinal }?.name
                if (name != null) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(captionGradient)
                            .padding(start = 11.dp, end = 11.dp, top = 22.dp, bottom = 8.dp),
                    )
                }
            }
        } else {
            Logo(focusedChannel?.logoUrl, Modifier.fillMaxSize(0.5f).align(Alignment.Center))
            if (focusedChannel?.logoUrl == null) {
                Text(
                    text = focusedChannel?.name ?: stringResource(R.string.livetv_preview_idle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = UiTokens.OnSurfaceMuted,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        state.lastChannel?.let { last ->
            TvButton(
                text = stringResource(R.string.player_last_channel),
                onClick = { onFullscreen(last) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(UiTokens.SpaceXs).testTag(LiveTvTags.LAST_CHANNEL),
            )
        }
    }
}

@Composable
private fun Logo(url: String?, modifier: Modifier) {
    if (url == null) return
    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
}

/** The guide hit the first or last day it can show: [days] is how many days that limit allows. */
private data class GuideLimitToast(val back: Boolean, val days: Int, val at: Long)

private const val GUIDE_TOAST_MILLIS = 2200L

/** -1 / +1 for the keys that step the guide a day back / forward, else 0. */
internal fun dayStepFor(keyCode: Int): Int = when (keyCode) {
    AndroidKeyEvent.KEYCODE_MEDIA_REWIND, AndroidKeyEvent.KEYCODE_PAGE_UP -> -1
    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD, AndroidKeyEvent.KEYCODE_PAGE_DOWN -> 1
    else -> 0
}

/** Keys that jump the guide to now (besides Back). */
internal fun isNowKey(keyCode: Int): Boolean = when (keyCode) {
    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_MEDIA_PLAY, AndroidKeyEvent.KEYCODE_MEDIA_PAUSE,
    AndroidKeyEvent.KEYCODE_MOVE_HOME, AndroidKeyEvent.KEYCODE_N,
    -> true
    else -> false
}

/** One tile of the banner's "Recent" strip: the channel number (or, if unknown, its initial). */
internal data class RecentTile(val label: String, val name: String)

internal fun recentTileLabel(number: Int?, name: String): String =
    number?.toString() ?: name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"

/** Up to [max] tiles, newest first; the number comes from the shown group when the channel is in it. */
internal fun buildRecentTiles(recent: List<RecentChannel>, rows: List<EpgRow>, max: Int = 5): List<RecentTile> =
    recent.take(max).map { r ->
        val number = rows.firstOrNull { it.channel.playlistId == r.ref.playlistId && it.channel.ordinal == r.ref.ordinal }?.number
        RecentTile(recentTileLabel(number, r.name), r.name)
    }

/** What the preview overlay says about the playing channel: number (when in the shown group), name, programme now. */
internal data class PreviewCaption(val number: Int?, val name: String, val title: String?)

internal fun previewCaptionFor(playing: ChannelRef?, rows: List<EpgRow>, recent: List<RecentChannel>): PreviewCaption? {
    if (playing == null) return null
    val row = rows.firstOrNull { it.channel.playlistId == playing.playlistId && it.channel.ordinal == playing.ordinal }
    if (row != null) {
        return PreviewCaption(row.number, row.channel.name, row.cells.firstOrNull { it.timing == ProgrammeTiming.AIRING }?.title)
    }
    val name = recent.firstOrNull { it.ref == playing }?.name ?: return null
    return PreviewCaption(null, name, null)
}

private val RecentTileShape = RoundedCornerShape(7.dp)

/** Display-only "Recent" strip (mockup): numbered tiles, newest ringed in the accent. The Menu key lists them. */
@Composable
private fun RecentStrip(tiles: List<RecentTile>) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.t1_recent_label),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = UiTokens.OnSurfaceMuted,
            maxLines = 1,
        )
        val tileBrush = Brush.linearGradient(listOf(UiTokens.SurfaceFocused, UiTokens.SurfaceVariant))
        tiles.forEachIndexed { index, tile ->
            val description = stringResource(R.string.t1_recent_tile_description, tile.name)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .background(tileBrush, RecentTileShape)
                    .then(if (index == 0) Modifier.border(2.dp, UiTokens.Accent, RecentTileShape) else Modifier)
                    .semantics { contentDescription = description },
            ) {
                Text(
                    text = tile.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    fontWeight = FontWeight.Bold,
                    color = UiTokens.OnBackground.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Key hints along the bottom (mockup): bold key name, muted action. */
@Composable
private fun KeyHints(modifier: Modifier = Modifier) {
    val hints = listOf(
        R.string.t1_hint_ok_key to R.string.t1_hint_ok,
        R.string.t1_hint_back_key to R.string.t1_hint_back,
        R.string.t1_hint_info_key to R.string.t1_hint_info,
        R.string.t1_hint_day_key to R.string.t1_hint_day,
        R.string.t1_hint_now_key to R.string.t1_hint_now,
        R.string.t1_hint_exit_key to R.string.t1_hint_exit,
    )
    val style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 12.sp)
    Row(
        modifier = modifier.fillMaxWidth().padding(start = UiTokens.SpaceXs).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        hints.forEach { (keyName, action) ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text = stringResource(keyName), style = style, fontWeight = FontWeight.Bold, color = UiTokens.OnBackground, maxLines = 1)
                Text(text = stringResource(action), style = style, color = UiTokens.OnSurfaceMuted, maxLines = 1)
            }
        }
    }
}
