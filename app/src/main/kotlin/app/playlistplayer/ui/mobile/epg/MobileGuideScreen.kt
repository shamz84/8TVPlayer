package app.playlistplayer.ui.mobile.epg

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.playlistplayer.R
import app.playlistplayer.feature.epg.AiringChoice
import app.playlistplayer.feature.epg.EpgCell
import app.playlistplayer.feature.epg.EpgEvent
import app.playlistplayer.feature.epg.EpgGridUiState
import app.playlistplayer.feature.epg.EpgGridViewModel
import app.playlistplayer.feature.epg.EpgRow
import app.playlistplayer.feature.epg.FocusedProgramme
import app.playlistplayer.feature.epg.ProgrammeDetails
import app.playlistplayer.feature.epg.ProgrammeTiming
import app.playlistplayer.feature.live.CatchupRequest
import app.playlistplayer.feature.live.LiveChannel
import app.playlistplayer.ui.common.GuideRuler
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.rememberGuideDateFormatter
import app.playlistplayer.ui.mobile.MobileDimens
import app.playlistplayer.ui.mobile.MobileEmpty
import app.playlistplayer.ui.mobile.MobileError
import app.playlistplayer.ui.mobile.MobileLoading
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import java.time.format.DateTimeFormatter
import java.util.Locale
import app.playlistplayer.ui.common.rememberTimeFormatter

object MobileGuideTags {
    const val ROOT = "mobile.guide"
    const val GROUP_BUTTON = "mobile.guide.group"
    const val DAYS = "mobile.guide.days"
    const val GRID = "mobile.guide.grid"
    const val NOW_LINE = "mobile.guide.nowLine"
    const val NOW_PILL = "mobile.guide.nowPill"
    const val DAY_TICK = "mobile.guide.dayTick"
    const val EARLIER = "mobile.guide.earlier"
    const val LATER = "mobile.guide.later"
    const val STRIP = "mobile.guide.strip"
}

/** Playlist and group of the shown grid; tapping it opens the group list (phone Live TV). */
@Composable
internal fun GroupButton(label: Pair<String, String>?, onClick: () -> Unit) {
    val (section, group) = label ?: ("" to "")
    val description = stringResource(R.string.mobile_guide_group_button_description, section, group)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = MobileDimens.MinTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)
            .testTag(MobileGuideTags.GROUP_BUTTON)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(section, style = MaterialTheme.typography.labelMedium, color = UiTokens.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(group, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("▾", style = MaterialTheme.typography.titleMedium, color = UiTokens.OnSurfaceMuted)
    }
}

/**
 * The touch grid for one group: day chips (Now, −archive days … +2), Earlier / Later paging, then
 * channels as rows with a sticky channel column and time scrolling horizontally (30-minute slots,
 * now-line). Taps route exactly as OK on TV through the shared ViewModel: an eligible past programme
 * plays from the archive, an eligible airing one offers Watch live / Restart, other airing
 * programmes play live, and anything else shows details;
 * long press shows details; a "No guide data" row or a channel name plays the channel live.
 */
@Composable
fun MobileGuideGrid(
    viewModel: EpgGridViewModel,
    onPlayCatchup: (CatchupRequest) -> Unit,
    onWatchLive: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier,
    resetOnEntry: Boolean = true,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focused by viewModel.focusedProgramme.collectAsStateWithLifecycle()
    val playCatchup by rememberUpdatedState(onPlayCatchup)
    val watchLive by rememberUpdatedState(onWatchLive)
    // The programme chosen by a first tap: it fills the strip above the grid; tapping it again (or Watch) acts.
    var selection by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    val onTap: (GuideTap) -> Unit = { tap ->
        if (tap is GuideTap.Programme && selection != (tap.channelOrdinal to tap.programmeId)) {
            selection = tap.channelOrdinal to tap.programmeId
            viewModel.onFocus(tap.channelOrdinal, tap.programmeId)
        } else {
            viewModel.handle(tap)
        }
    }

    LaunchedEffect(viewModel) {
        if (resetOnEntry && viewModel.state.value.rows.isNotEmpty()) viewModel.onReturn()
        viewModel.events.collect { event ->
            when (event) {
                is EpgEvent.PlayCatchup -> playCatchup(event.request)
                is EpgEvent.WatchLive -> watchLive(event.channel)
            }
        }
    }
    LaunchedEffect(viewModel) {
        while (isActive) {
            delay(TICK_MS)
            viewModel.tick()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        when {
            state.emptyGroup -> MobileEmpty(title = stringResource(R.string.epg_empty_group))
            state.loadFailed && state.rows.isEmpty() -> MobileError(stringResource(R.string.epg_load_failed), onRetry = viewModel::refresh)
            state.rows.isEmpty() -> MobileLoading()
            else -> {
                DayChips(state, onDay = viewModel::jumpToDay, onNow = viewModel::jumpToNow)
                PagingRow(state, onEarlier = viewModel::pageBack, onLater = viewModel::pageForward)
                if (state.loadFailed) {
                    MobileError(stringResource(R.string.epg_load_failed), modifier = Modifier.height(160.dp), onRetry = viewModel::refresh)
                }
                val strip = focused?.takeIf { f ->
                    selection?.let { (channel, programme) -> f.channel.ordinal == channel && f.programmeId == programme } == true
                }
                if (strip != null) {
                    SelectedProgrammeStrip(
                        focused = strip,
                        onWatch = {
                            val id = strip.programmeId
                            if (strip.timing == ProgrammeTiming.AIRING && id != null) {
                                viewModel.handle(GuideTap.Programme(strip.channel.ordinal, id))
                            } else {
                                watchLive(strip.channel)
                            }
                        },
                        onPlayFromStart = strip.programmeId?.takeIf { strip.timing == ProgrammeTiming.PAST && strip.catchup }?.let { id ->
                            { viewModel.handle(GuideTap.Programme(strip.channel.ordinal, id)) }
                        },
                        onDetails = strip.programmeId?.let { id -> { viewModel.handle(GuideTap.Details(strip.channel.ordinal, id)) } },
                    )
                }
                Grid(state, onTap, selection?.second, Modifier.weight(1f))
            }
        }
    }

    state.airingChoice?.let { choice ->
        AiringSheet(choice, onWatchLive = viewModel::chooseWatchLive, onRestart = viewModel::chooseRestart, onDismiss = viewModel::dismissChoice)
    }
    state.details?.let { details ->
        DetailsSheet(details, onPlay = viewModel::playFromDetails, onDismiss = viewModel::dismissDetails)
    }
}

@Composable
private fun DayChips(state: EpgGridUiState, onDay: (Int) -> Unit, onNow: () -> Unit) {
    val formatter = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
    val chips = dayChips(state.days, state.selectedDayOffset)
    val description = stringResource(R.string.mobile_guide_days_description)
    val listState = rememberLazyListState()
    LaunchedEffect(chips.size) {
        val today = chips.indexOfFirst { it.label == DayLabel.TODAY }
        if (today > 0) listState.scrollToItem(today) // Now chip first, then today among the archive days.
    }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UiTokens.SpaceS)
            .testTag(MobileGuideTags.DAYS)
            .semantics { contentDescription = description },
    ) {
        item(key = "now") {
            val pill = GuideRuler.nowPill(state.nowMillis, state.windowStartMillis, state.windowEndMillis)
            val now = stringResource(R.string.epg_now)
            AssistChip(
                onClick = onNow,
                modifier = Modifier.testTag(MobileGuideTags.NOW_PILL),
                label = {
                    Text(
                        when (pill) {
                            GuideRuler.NowPill.EARLIER -> "‹ $now"
                            GuideRuler.NowPill.LATER -> "$now ›"
                            GuideRuler.NowPill.NONE -> now
                        },
                    )
                },
                colors = if (pill == GuideRuler.NowPill.NONE) AssistChipDefaults.assistChipColors()
                else AssistChipDefaults.assistChipColors(containerColor = UiTokens.Error, labelColor = Color.White),
            )
        }
        items(chips, key = { it.offset }) { chip ->
            val label = when (chip.label) {
                DayLabel.TODAY -> stringResource(R.string.epg_today)
                DayLabel.YESTERDAY -> stringResource(R.string.epg_yesterday)
                DayLabel.TOMORROW -> stringResource(R.string.epg_tomorrow)
                DayLabel.DATE -> formatter.format(chip.date)
            }
            FilterChip(selected = chip.selected, onClick = { onDay(chip.offset) }, label = { Text(label) })
        }
    }
}

@Composable
private fun PagingRow(state: EpgGridUiState, onEarlier: () -> Unit, onLater: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = UiTokens.SpaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onEarlier, enabled = state.canPageBack, modifier = Modifier.testTag(MobileGuideTags.EARLIER)) {
            Text("‹ " + stringResource(R.string.mobile_guide_earlier))
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (state.loading) {
                val updating = stringResource(R.string.mobile_guide_updating)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(0.5f).semantics { contentDescription = updating })
            }
        }
        TextButton(onClick = onLater, enabled = state.canPageForward, modifier = Modifier.testTag(MobileGuideTags.LATER)) {
            Text(stringResource(R.string.mobile_guide_later) + " ›")
        }
    }
}

@Composable
private fun Grid(state: EpgGridUiState, onTap: (GuideTap) -> Unit, selectedProgrammeId: Long?, modifier: Modifier) {
    val time = rememberTimeFormatter()
    val geometry = GuideGeometry.of(state)
    val timelineWidth = geometry.timelineWidthDp.dp
    // One horizontal scroll position shared by the header and every row: the channel column stays put.
    val scroll = rememberScrollState()
    val listState = rememberLazyListState()
    var shownStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var shownResetVersion by remember { mutableStateOf(state.nowResetVersion) }

    LaunchedEffect(state.windowStartMillis, state.nowResetVersion) {
        val windowMillis = state.windowEndMillis - state.windowStartMillis
        val anchor = if (shownResetVersion != state.nowResetVersion) ScrollAnchor.START
            else GuidePaging.anchorAfter(shownStart, state.windowStartMillis, windowMillis)
        when (anchor) {
            ScrollAnchor.KEEP -> Unit
            ScrollAnchor.START -> scroll.scrollTo(0)
            ScrollAnchor.END -> scroll.scrollTo(scroll.maxValue)
        }
        shownStart = state.windowStartMillis
        shownResetVersion = state.nowResetVersion
    }

    val gridDescription = stringResource(R.string.mobile_guide_grid_description)
    val dateFormat = rememberGuideDateFormatter()
    Column(modifier = modifier.fillMaxSize().semantics { contentDescription = gridDescription }) {
        // Slot header: the window's day over the channel column, the date at each midnight.
        Row {
            Box(Modifier.width(CHANNEL_COLUMN).height(HEADER_HEIGHT), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = dateFormat.format(GuideRuler.dateOf(state.windowStartMillis)),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(start = UiTokens.SpaceS),
                )
            }
            TimelineScroller(scroll, Modifier.weight(1f)) {
                Box(Modifier.width(timelineWidth).height(HEADER_HEIGHT)) {
                    geometry.slotXs(state.slots).zip(state.slots).forEach { (x, slot) ->
                        val midnight = GuideRuler.isMidnight(slot)
                        if (midnight && slot > state.windowStartMillis) {
                            Box(Modifier.offset(x = x.dp).width(2.dp).fillMaxHeight().background(UiTokens.Accent).testTag(MobileGuideTags.DAY_TICK))
                        }
                        Text(
                            text = if (midnight) dateFormat.format(GuideRuler.dateOf(slot)) else time(slot),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (midnight) FontWeight.SemiBold else null,
                            color = if (midnight) UiTokens.OnBackground else UiTokens.OnSurfaceMuted,
                            modifier = Modifier.offset(x = x.dp + UiTokens.SpaceXs).align(Alignment.CenterStart),
                        )
                    }
                    geometry.nowLineX(state.nowMillis)?.let { x -> NowLine(x, Modifier.testTag(MobileGuideTags.NOW_LINE)) }
                }
            }
        }
        HorizontalDivider()
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs),
            modifier = Modifier.fillMaxSize().testTag(MobileGuideTags.GRID),
        ) {
            items(state.rows, key = { it.channel.ordinal }) { row ->
                GridRow(row, state, geometry, scroll, time, selectedProgrammeId, onTap = onTap)
            }
        }
    }
}

@Composable
private fun TimelineScroller(scroll: ScrollState, modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier.horizontalScroll(scroll)) { content() }
}

@Composable
private fun NowLine(xDp: Float, modifier: Modifier = Modifier) {
    Box(modifier = modifier.offset(x = xDp.dp).width(2.dp).fillMaxHeight().background(UiTokens.Error))
}

@Composable
private fun GridRow(
    row: EpgRow,
    state: EpgGridUiState,
    geometry: GuideGeometry,
    scroll: ScrollState,
    time: (Long) -> String,
    selectedProgrammeId: Long?,
    onTap: (GuideTap) -> Unit,
) {
    val channelDescription = stringResource(R.string.mobile_guide_channel_description, row.number, row.channel.name)
    Row(modifier = Modifier.height(ROW_HEIGHT)) {
        // Sticky channel column (outside the horizontal scroll). Tap watches live.
        Column(
            modifier = Modifier
                .width(CHANNEL_COLUMN)
                .fillMaxHeight()
                .background(UiTokens.Surface)
                .clickable(role = Role.Button) { onTap(guideTapFor(row, cell = null)) }
                .padding(horizontal = UiTokens.SpaceS)
                .semantics(mergeDescendants = true) { contentDescription = channelDescription },
            verticalArrangement = Arrangement.Center,
        ) {
            Text(row.number.toString(), style = MaterialTheme.typography.labelSmall, color = UiTokens.OnSurfaceMuted)
            Text(row.channel.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        TimelineScroller(scroll, Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.width(geometry.timelineWidthDp.dp).fillMaxHeight()) {
                if (row.noGuideData) {
                    val description = stringResource(R.string.mobile_guide_no_data_description, row.channel.name)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 2.dp)
                            .background(UiTokens.Surface, MaterialTheme.shapes.extraSmall)
                            .clickable(role = Role.Button) { onTap(guideTapFor(row, cell = null)) }
                            .semantics(mergeDescendants = true) { contentDescription = description },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            stringResource(R.string.epg_no_guide_data),
                            color = UiTokens.OnSurfaceMuted,
                            // Keep the label on screen whatever the scroll position.
                            modifier = Modifier.offset { IntOffset(scroll.value, 0) }.padding(horizontal = UiTokens.SpaceS),
                        )
                    }
                } else {
                    row.cells.forEach { cell ->
                        GuideCell(
                            cell = cell,
                            geometry = geometry,
                            subtitle = "${time(cell.startMillis)} – ${time(cell.stopMillis)}",
                            selected = cell.programmeId == selectedProgrammeId,
                            onTap ={ onTap(guideTapFor(row, cell)) },
                            onLongPress = { onTap(guideTapFor(row, cell, longPress = true)) },
                        )
                    }
                }
                geometry.nowLineX(state.nowMillis)?.let { x -> NowLine(x) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GuideCell(
    cell: EpgCell,
    geometry: GuideGeometry,
    subtitle: String,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val span = geometry.spanOf(cell)
    val title = cell.title ?: stringResource(R.string.epg_untitled)
    val catchupDescription = stringResource(R.string.epg_catchup_icon_description)
    val container = when (cell.timing) {
        ProgrammeTiming.AIRING -> UiTokens.SurfaceVariant
        ProgrammeTiming.PAST -> UiTokens.GuidePast
        ProgrammeTiming.FUTURE -> UiTokens.Surface
    }
    Column(
        modifier = Modifier
            .offset(x = span.xDp.dp)
            .width(span.widthDp.dp)
            .fillMaxHeight()
            .then(if (GuideRuler.isDimmed(cell.timing, cell.catchup)) Modifier.alpha(0.6f) else Modifier)
            .background(container, MaterialTheme.shapes.extraSmall)
            .then(if (selected) Modifier.border(2.dp, UiTokens.Accent, MaterialTheme.shapes.extraSmall) else Modifier)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.mobile_guide_play_action),
                onLongClickLabel = stringResource(R.string.mobile_guide_details_action),
                onLongClick = onLongPress,
                onClick = onTap,
            )
            .padding(horizontal = UiTokens.SpaceS, vertical = UiTokens.SpaceXs)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(title, subtitle, if (cell.catchup) catchupDescription else null).joinToString(", ")
            },
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            if (cell.catchup) Text(CATCHUP_ICON, color = UiTokens.Accent, style = MaterialTheme.typography.bodyMedium)
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = UiTokens.OnSurfaceMuted, style = MaterialTheme.typography.labelSmall)
    }
}

/** Tap on the airing programme: Watch live, or Restart when its archive allows (R8). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiringSheet(choice: AiringChoice, onWatchLive: () -> Unit, onRestart: () -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
        ) {
            Text(
                text = choice.title ?: stringResource(R.string.epg_untitled),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.epg_details_airing), color = UiTokens.OnSurfaceMuted)
            Button(onClick = onWatchLive, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.epg_watch_live))
            }
            if (choice.canRestart) {
                OutlinedButton(onClick = onRestart, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                    Text(CATCHUP_ICON + "  " + stringResource(R.string.epg_restart))
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.epg_close))
            }
        }
    }
}

/** Programme details; "Play from start" only when the programme is on catch-up. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsSheet(details: ProgrammeDetails, onPlay: () -> Unit, onDismiss: () -> Unit) {
    val time = rememberTimeFormatter()
    val dateFormat = rememberGuideDateFormatter()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
        ) {
            Text(
                text = details.title ?: stringResource(R.string.epg_untitled),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            details.subTitle?.let { Text(it) }
            val timing = when (details.timing) {
                ProgrammeTiming.AIRING -> stringResource(R.string.epg_details_airing)
                ProgrammeTiming.FUTURE -> stringResource(R.string.epg_details_upcoming)
                ProgrammeTiming.PAST -> null
            }
            Text(
                text = listOfNotNull(
                    details.channelName,
                    GuideRuler.datePrefix(details.startMillis, System.currentTimeMillis(), dateFormat),
                    "${time(details.startMillis)} – ${time(details.stopMillis)}",
                    details.episodeNum,
                    timing,
                ).joinToString(" · "),
                color = UiTokens.OnSurfaceMuted,
            )
            if (details.categories.isNotEmpty()) Text(details.categories.joinToString(", "), color = UiTokens.OnSurfaceMuted)
            details.description?.let { Text(it, maxLines = 12, overflow = TextOverflow.Ellipsis) }
            if (details.timing == ProgrammeTiming.PAST && !details.catchupAvailable) {
                Text(stringResource(R.string.epg_details_not_available), color = UiTokens.OnSurfaceMuted)
            }
            if (details.catchupAvailable) {
                Button(onClick = onPlay, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                    Text(CATCHUP_ICON + "  " + stringResource(R.string.epg_play_from_start))
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.epg_close))
            }
        }
    }
}

/**
 * The selected programme above the grid (after the mockup): kicker (channel, time, On now / Ended /
 * Catch-up / Upcoming), title, blurb, and Watch / Play from start / Details.
 */
@Composable
private fun SelectedProgrammeStrip(
    focused: FocusedProgramme,
    onWatch: () -> Unit,
    onPlayFromStart: (() -> Unit)?,
    onDetails: (() -> Unit)?,
) {
    val time = rememberTimeFormatter()
    val dateFormat = rememberGuideDateFormatter()
    val status = when (focused.timing) {
        ProgrammeTiming.AIRING -> stringResource(R.string.p1ph_strip_on_now)
        ProgrammeTiming.PAST -> stringResource(if (focused.catchup) R.string.p1ph_strip_catchup else R.string.p1ph_strip_ended)
        ProgrammeTiming.FUTURE -> stringResource(R.string.p1ph_strip_upcoming)
        null -> null
    }
    val start = focused.startMillis
    val stop = focused.stopMillis
    val kicker = listOfNotNull(
        focused.channel.name,
        start?.let { GuideRuler.datePrefix(it, System.currentTimeMillis(), dateFormat) },
        if (start != null && stop != null) "${time(start)} – ${time(stop)}" else null,
        status,
    ).joinToString(" · ")
    val description = stringResource(R.string.p1ph_strip_description)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UiTokens.SpaceS, vertical = UiTokens.SpaceXs)
            .clip(RoundedCornerShape(16.dp))
            .background(UiTokens.Surface)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(MobileGuideTags.STRIP)
            .semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(kicker, style = MaterialTheme.typography.labelMedium, color = UiTokens.OnSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            text = focused.title ?: stringResource(R.string.epg_untitled),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        focused.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS), modifier = Modifier.padding(top = UiTokens.SpaceXs)) {
            val padding = PaddingValues(horizontal = 12.dp)
            Button(onClick = onWatch, contentPadding = padding, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(
                    stringResource(if (focused.timing == ProgrammeTiming.AIRING) R.string.epg_watch_live else R.string.p1ph_strip_watch_channel),
                    maxLines = 1,
                )
            }
            if (onPlayFromStart != null) {
                OutlinedButton(onClick = onPlayFromStart, contentPadding = padding, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                    Text(CATCHUP_ICON + " " + stringResource(R.string.epg_play_from_start), maxLines = 1)
                }
            }
            if (onDetails != null) {
                TextButton(onClick = onDetails, contentPadding = padding, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                    Text(stringResource(R.string.mobile_guide_details_action), maxLines = 1)
                }
            }
        }
    }
}

private val CHANNEL_COLUMN = 112.dp
private val ROW_HEIGHT = 56.dp // denser (U21, R37), still above the 48 dp touch target
private val HEADER_HEIGHT = 28.dp
private const val CATCHUP_ICON = "↺" // same glyph as the TV guide
private const val TICK_MS = 60_000L
