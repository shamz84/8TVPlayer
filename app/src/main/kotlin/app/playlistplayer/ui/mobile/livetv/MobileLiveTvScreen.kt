package app.playlistplayer.ui.mobile.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as storedViewModel
import app.playlistplayer.R
import app.playlistplayer.feature.epg.EpgGridViewModel
import app.playlistplayer.feature.live.CatchupRequest
import app.playlistplayer.feature.live.ChannelRef
import app.playlistplayer.feature.live.LiveChannel
import app.playlistplayer.ui.common.GroupKey
import app.playlistplayer.ui.common.PlaylistSection
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.live.ChannelRow
import app.playlistplayer.ui.common.live.LiveBrowseSource
import app.playlistplayer.ui.common.live.LiveTvState
import app.playlistplayer.ui.common.live.LiveTvViewModel
import app.playlistplayer.ui.mobile.MobileDimens
import app.playlistplayer.ui.mobile.MobileUiState
import app.playlistplayer.ui.mobile.epg.GroupButton
import app.playlistplayer.ui.mobile.epg.GuideGeometry
import app.playlistplayer.ui.mobile.epg.MobileGuideDependencies
import app.playlistplayer.ui.mobile.epg.MobileGuideGrid
import app.playlistplayer.ui.mobile.epg.guideGroupLabel
import app.playlistplayer.ui.mobile.live.GroupList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

object MobileLiveTvTags {
    const val ROOT = "mobile.livetv"
    const val GRID_PANE = "mobile.livetv.grid"
    const val TAB_CHANNELS = "mobile.livetv.tab.channels"
    const val TAB_GUIDE = "mobile.livetv.tab.guide"
    const val CHANNELS = "mobile.livetv.channels"
    const val GROUP_BUTTON = "mobile.livetv.group"
    const val FAVOURITES_GROUP = "mobile.livetv.favourites"
    const val FAVOURITES_EMPTY = "mobile.livetv.favourites.empty"
    const val CACHED_BANNER = "mobile.livetv.cachedBanner"
    const val PREVIEW = "mobile.livetv.preview"
    const val DETAILS_SHEET = "mobile.livetv.details"
    const val DETAILS_WATCH = "mobile.livetv.details.watch"
    const val DETAILS_FAVOURITE = "mobile.livetv.details.favourite"
    fun channelRow(playlistId: Long, ordinal: Int) = "mobile.livetv.row.$playlistId.$ordinal"
}

private const val TAB_CHANNELS = 0
private const val TAB_GUIDE = 1

/**
 * Phone Live TV with two sub-tabs (after the mockup): **Channels** (group selector, the now-playing
 * card with Recent channels, and rich channel rows with now / next, progress, favourite heart and
 * play; a row opens the channel details sheet) and **Guide** (the touch guide grid of the selected
 * group, [MobileGuideGrid] over the shared [EpgGridViewModel], one per group kept while the app runs).
 *
 * Without [browseSource] there is no Channels tab: the screen is the guide only (the previous
 * behaviour). [favourites] null hides the hearts; [cachedCopy] non-null shows the "Using cached
 * copy" banner (dismissable); [onPlayRow] opens the full-screen player for a channel row.
 *
 * Guide, compact width: the grid of the selected group with a group button above it; the button
 * opens the group list, and tapping a group shows its grid (Back returns to the grid). Wide windows
 * show the group list beside the grid. Tapping a channel name (or a "No guide data" row) plays the
 * channel live via [onPlayChannel]; programme taps keep the guide's routing. On first open the
 * group of the last channel played is selected.
 */
@Composable
fun MobileLiveTvScreen(
    viewModel: LiveTvViewModel,
    guide: MobileGuideDependencies,
    wide: Boolean,
    onPlayChannel: (LiveChannel) -> Unit,
    onPlayCatchup: (CatchupRequest) -> Unit,
    modifier: Modifier = Modifier,
    browseSource: LiveBrowseSource? = null,
    favourites: MobileLiveFavourites? = null,
    cachedCopy: CachedCopyNotice? = null,
    onPlayRow: (playlistId: Long, ordinal: Int) -> Unit = { _, _ -> },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(TAB_CHANNELS) }
    var collapsed by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }
    val toggleSection: (Long) -> Unit = { id -> collapsed = if (id in collapsed) collapsed - id else collapsed + id }

    Column(modifier = modifier.fillMaxSize().testTag(MobileLiveTvTags.ROOT)) {
        if (cachedCopy != null && !bannerDismissed) {
            CachedCopyBanner(cachedCopy, onDismiss = { bannerDismissed = true })
        }
        if (browseSource != null) LiveTabs(selected = tab, onSelect = { tab = it })
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            MobileUiState(state = state.sections, modifier = Modifier.fillMaxSize()) { sections ->
                if (browseSource != null && tab == TAB_CHANNELS) {
                    ChannelsTab(viewModel, state, sections, guide, browseSource, wide, collapsed.toSet(), toggleSection, favourites, onPlayRow)
                } else {
                    GuideTab(viewModel, guide, wide, sections, state, collapsed.toSet(), toggleSection, onPlayChannel, onPlayCatchup)
                }
            }
        }
    }
}

@Composable
private fun LiveTabs(selected: Int, onSelect: (Int) -> Unit) {
    val description = stringResource(R.string.p1ph_tabs_description)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        FilterChip(
            selected = selected == TAB_CHANNELS,
            onClick = { onSelect(TAB_CHANNELS) },
            label = { Text(stringResource(R.string.p1ph_tab_channels)) },
            modifier = Modifier.testTag(MobileLiveTvTags.TAB_CHANNELS),
        )
        FilterChip(
            selected = selected == TAB_GUIDE,
            onClick = { onSelect(TAB_GUIDE) },
            label = { Text(stringResource(R.string.p1ph_tab_guide)) },
            modifier = Modifier.testTag(MobileLiveTvTags.TAB_GUIDE),
        )
    }
}

// ---- Guide tab (the previous Live TV screen) ----

@Composable
private fun GuideTab(
    viewModel: LiveTvViewModel,
    guide: MobileGuideDependencies,
    wide: Boolean,
    sections: List<PlaylistSection>,
    state: LiveTvState,
    collapsed: Set<Long>,
    onToggleSection: (Long) -> Unit,
    onPlayChannel: (LiveChannel) -> Unit,
    onPlayCatchup: (CatchupRequest) -> Unit,
) {
    var showGroups by rememberSaveable { mutableStateOf(false) }
    var entryReturnPending by remember { mutableStateOf(true) }
    val onGridReady: (EpgGridViewModel) -> Unit = { grid ->
        if (entryReturnPending) {
            entryReturnPending = false
            if (grid.state.value.rows.isNotEmpty()) grid.onReturn()
        }
    }
    val group = state.selectedGroup

    BackHandler(enabled = !wide && showGroups && group != null) { showGroups = false }

    val groups = @Composable { m: Modifier ->
        GroupList(
            sections = sections,
            selected = group,
            collapsed = collapsed,
            onToggleSection = onToggleSection,
            onOpenGroup = { key ->
                viewModel.selectGroup(key)
                showGroups = false
            },
            modifier = m,
        )
    }
    when {
        wide -> Row(modifier = Modifier.fillMaxSize()) {
            groups(Modifier.weight(0.35f).fillMaxHeight())
            VerticalDivider()
            GridPane(viewModel, guide, sections, group, state.restoreChannel, onPlayChannel, onPlayCatchup, onGridReady, onChangeGroup = null, Modifier.weight(0.65f).fillMaxHeight())
        }
        showGroups || group == null -> groups(Modifier.fillMaxSize())
        else -> GridPane(viewModel, guide, sections, group, state.restoreChannel, onPlayChannel, onPlayCatchup, onGridReady, onChangeGroup = { showGroups = true }, Modifier.fillMaxSize())
    }
}

@Composable
private fun GridPane(
    viewModel: LiveTvViewModel,
    guide: MobileGuideDependencies,
    sections: List<PlaylistSection>,
    group: GroupKey?,
    restoreChannel: Int?,
    onPlayChannel: (LiveChannel) -> Unit,
    onPlayCatchup: (CatchupRequest) -> Unit,
    onGridReady: (EpgGridViewModel) -> Unit,
    onChangeGroup: (() -> Unit)?,
    modifier: Modifier,
) {
    Column(modifier = modifier.testTag(MobileLiveTvTags.GRID_PANE)) {
        if (group == null) return@Column
        if (onChangeGroup != null) GroupButton(guideGroupLabel(sections, group), onClick = onChangeGroup)
        val grid = storedViewModel(key = "mobile-livetv-${group.playlistId}-${group.groupOrdinal}") {
            EpgGridViewModel(
                group = group,
                channels = guide.channels,
                grid = guide.grid,
                otherVersions = guide.coordinator,
                clock = guide.clock,
                zone = guide.zone,
                windowSlots = GuideGeometry.PHONE_WINDOW_SLOTS,
            )
        }
        LaunchedEffect(grid) { onGridReady(grid) }
        LaunchedEffect(grid, restoreChannel) {
            if (restoreChannel == null) return@LaunchedEffect
            grid.onFocus(restoreChannel, null)
            viewModel.onRestoreHandled()
        }
        // Scroll positions belong to the group: a new group opens at its top and at now.
        key(group) {
            MobileGuideGrid(grid, onPlayCatchup = onPlayCatchup, onWatchLive = onPlayChannel, modifier = Modifier.weight(1f), resetOnEntry = false)
        }
    }
}

// ---- Channels tab ----

@Composable
private fun ChannelsTab(
    viewModel: LiveTvViewModel,
    state: LiveTvState,
    sections: List<PlaylistSection>,
    guide: MobileGuideDependencies,
    source: LiveBrowseSource,
    wide: Boolean,
    collapsed: Set<Long>,
    onToggleSection: (Long) -> Unit,
    favourites: MobileLiveFavourites?,
    onPlayRow: (Long, Int) -> Unit,
) {
    var favouritesMode by rememberSaveable { mutableStateOf(false) }
    var showGroupSheet by rememberSaveable { mutableStateOf(false) }
    var detail by remember { mutableStateOf<ChannelTarget?>(null) }
    val group = state.selectedGroup
    val section = sections.firstOrNull { it.playlistId == group?.playlistId }
    val groupItem = section?.groups?.firstOrNull { it.key == group }
    val favouritesLabel = stringResource(R.string.p1ph_favourites)

    val openGroup: (GroupKey) -> Unit = { key ->
        viewModel.selectGroup(key)
        favouritesMode = false
        showGroupSheet = false
    }
    val openFavourites: () -> Unit = {
        favouritesMode = true
        showGroupSheet = false
    }

    // The selected group's channels, tagged with the group they were loaded for (a stale list is never shown).
    val loadedFlow = remember(source, group) {
        (group?.let { source.channels(it) } ?: flowOf(emptyList<ChannelRow>()))
            .catch { emit(emptyList()) }
            .map { rows -> group to rows as List<ChannelRow>? }
    }
    val loaded by loadedFlow.collectAsStateWithLifecycle(initialValue = null as Pair<GroupKey?, List<ChannelRow>?>?)
    val favouriteRows by produceState(emptyList<ChannelRow>(), favourites?.channels) {
        val saved = favourites?.channels.orEmpty()
        value = saved.mapIndexed { i, c -> ChannelRow(c.playlistId, c.ordinal, i + 1, c.name, c.logo) }
        value = saved.mapIndexed { i, c ->
            val live = try {
                guide.channels.channel(c.playlistId, c.ordinal)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            ChannelRow(c.playlistId, c.ordinal, i + 1, c.name, c.logo, hasCatchup = (live?.archiveDays ?: 0) > 0)
        }
    }
    val rows: List<ChannelRow>? = if (favouritesMode) favouriteRows else loaded?.takeIf { it.first == group }?.second

    val targetOf: (ChannelRow) -> ChannelTarget = { row ->
        ChannelTarget(
            playlistId = row.playlistId,
            ordinal = row.ordinal,
            groupOrdinal = if (favouritesMode) favourites?.groupOrdinalOf(row.playlistId, row.ordinal) else group?.groupOrdinal,
            number = row.number,
            name = row.name,
            logoUrl = row.logoUrl,
            groupName = if (favouritesMode) favouritesLabel else groupItem?.name,
        )
    }
    val pane = @Composable { m: Modifier ->
        ChannelsPane(
            rows = rows,
            favouritesMode = favouritesMode,
            guide = guide,
            playing = state.playing,
            favourites = favourites,
            onPlayRow = onPlayRow,
            onDetails = { detail = it },
            targetOf = targetOf,
            modifier = m,
        )
    }

    if (wide) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(0.34f).fillMaxHeight()) {
                if (favourites != null) {
                    FavouritesEntry(selected = favouritesMode, count = favourites.channels.size, onClick = openFavourites)
                }
                GroupList(
                    sections = sections,
                    selected = group.takeIf { !favouritesMode },
                    collapsed = collapsed,
                    onToggleSection = onToggleSection,
                    onOpenGroup = openGroup,
                    modifier = Modifier.weight(1f),
                )
            }
            VerticalDivider()
            pane(Modifier.weight(0.66f).fillMaxHeight())
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            ChannelsGroupButton(
                section = if (favouritesMode) "" else section?.name.orEmpty(),
                group = if (favouritesMode) favouritesLabel else groupItem?.name ?: stringResource(R.string.p1ph_no_group),
                count = if (favouritesMode) favourites?.channels?.size ?: 0 else groupItem?.channelCount ?: 0,
                onClick = { showGroupSheet = true },
            )
            pane(Modifier.weight(1f).fillMaxWidth())
        }
    }

    if (showGroupSheet) {
        GroupSheet(
            sections = sections,
            selected = group.takeIf { !favouritesMode },
            favouritesCount = favourites?.channels?.size,
            favouritesSelected = favouritesMode,
            collapsed = collapsed,
            onToggleSection = onToggleSection,
            onFavourites = openFavourites,
            onOpenGroup = openGroup,
            onDismiss = { showGroupSheet = false },
        )
    }
    detail?.let { target ->
        ChannelDetailsSheet(
            target = target,
            guide = guide,
            favourite = favourites?.isFavourite(target.playlistId, target.ordinal) == true,
            onToggleFavourite = favourites?.let { f -> { f.onToggle(target.playlistId, target.ordinal) } },
            onWatch = {
                detail = null
                onPlayRow(target.playlistId, target.ordinal)
            },
            onDismiss = { detail = null },
        )
    }
}

@Composable
private fun ChannelsPane(
    rows: List<ChannelRow>?,
    favouritesMode: Boolean,
    guide: MobileGuideDependencies,
    playing: ChannelRef?,
    favourites: MobileLiveFavourites?,
    onPlayRow: (Long, Int) -> Unit,
    onDetails: (ChannelTarget) -> Unit,
    targetOf: (ChannelRow) -> ChannelTarget,
    modifier: Modifier = Modifier,
) {
    val history by guide.history.state.collectAsStateWithLifecycle()
    val currentRef = history.current
    val current by produceState<LiveChannel?>(null, currentRef) {
        value = currentRef?.let { ref ->
            try {
                guide.channels.channel(ref.playlistId, ref.ordinal)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
    val description = stringResource(R.string.live_channels_description)
    LazyColumn(
        modifier = modifier.testTag(MobileLiveTvTags.CHANNELS).semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        current?.let { channel ->
            item(key = "preview", contentType = "preview") {
                val snapshot by rememberNowNext(guide.nowNext, channel.playlistId, channel.ordinal, guide.clock)
                val previous = history.previous
                ChannelPreviewCard(
                    label = stringResource(if (playing != null) R.string.p1ph_preview_now_playing else R.string.p1ph_preview_last_watched),
                    channel = channel,
                    snapshot = snapshot,
                    onFullScreen = { onPlayRow(channel.playlistId, channel.ordinal) },
                    onInfo = {
                        onDetails(ChannelTarget(channel.playlistId, channel.ordinal, channel.groupOrdinal, null, channel.name, channel.logoUrl))
                    },
                    onLastChannel = previous?.let { ref -> { onPlayRow(ref.playlistId, ref.ordinal) } },
                    recents = history.recent,
                    current = currentRef,
                    onRecent = { ref -> onPlayRow(ref.playlistId, ref.ordinal) },
                )
            }
        }
        when {
            rows == null -> item(key = "loading", contentType = "loading") {
                Box(modifier = Modifier.fillMaxWidth().padding(UiTokens.SpaceL), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            rows.isEmpty() -> item(key = "empty", contentType = "empty") {
                Text(
                    text = stringResource(if (favouritesMode) R.string.p1ph_favourites_empty else R.string.live_empty_group),
                    style = MaterialTheme.typography.bodyLarge,
                    color = UiTokens.OnSurfaceMuted,
                    modifier = Modifier.fillMaxWidth().padding(vertical = UiTokens.SpaceL).testTag(MobileLiveTvTags.FAVOURITES_EMPTY),
                )
            }
            else -> itemsIndexed(rows, key = { _, row -> "${row.playlistId}-${row.ordinal}" }, contentType = { _, row -> row.isHeader }) { _, row ->
                if (row.isHeader) {
                    // Separator entries are listed (R11) but are not playable.
                    Text(
                        text = row.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = UiTokens.OnSurfaceMuted,
                        modifier = Modifier.padding(vertical = UiTokens.SpaceS).semantics { heading() },
                    )
                } else {
                    val snapshot by rememberNowNext(guide.nowNext, row.playlistId, row.ordinal, guide.clock)
                    MobileChannelRow(
                        row = row,
                        snapshot = snapshot,
                        favourite = favourites?.isFavourite(row.playlistId, row.ordinal) == true,
                        onToggleFavourite = favourites?.let { f -> { f.onToggle(row.playlistId, row.ordinal) } },
                        onOpen = { onDetails(targetOf(row)) },
                        onPlay = { onPlayRow(row.playlistId, row.ordinal) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelsGroupButton(section: String, group: String, count: Int, onClick: () -> Unit) {
    val description = stringResource(R.string.p1ph_group_button_description, section, group, count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = MobileDimens.MinTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)
            .testTag(MobileLiveTvTags.GROUP_BUTTON)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (section.isNotBlank()) {
                Text(section, style = MaterialTheme.typography.labelMedium, color = UiTokens.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(group, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = UiTokens.OnSurfaceMuted)
        Text("▾", style = MaterialTheme.typography.titleMedium, color = UiTokens.OnSurfaceMuted)
    }
}

/** The synthetic "Favourites" group entry (group sheet and the wide group pane). */
@Composable
private fun FavouritesEntry(selected: Boolean, count: Int, onClick: () -> Unit) {
    val label = stringResource(R.string.p1ph_favourites)
    val description = stringResource(R.string.p1ph_group_count_description, label, count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = MobileDimens.MinTouchTarget)
            .background(if (selected) UiTokens.SurfaceFocused else UiTokens.Background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MobileDimens.ScreenPadding)
            .testTag(MobileLiveTvTags.FAVOURITES_GROUP)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        Text("♥", color = UiTokens.Accent, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = UiTokens.OnSurfaceMuted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupSheet(
    sections: List<PlaylistSection>,
    selected: GroupKey?,
    favouritesCount: Int?,
    favouritesSelected: Boolean,
    collapsed: Set<Long>,
    onToggleSection: (Long) -> Unit,
    onFavourites: () -> Unit,
    onOpenGroup: (GroupKey) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.8f).navigationBarsPadding()) {
            Text(
                text = stringResource(R.string.p1ph_group_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS).semantics { heading() },
            )
            if (favouritesCount != null) FavouritesEntry(selected = favouritesSelected, count = favouritesCount, onClick = onFavourites)
            HorizontalDivider()
            GroupList(
                sections = sections,
                selected = selected,
                collapsed = collapsed,
                onToggleSection = onToggleSection,
                onOpenGroup = onOpenGroup,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
