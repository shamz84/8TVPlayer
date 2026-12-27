package app.playlistplayer.ui.tv.home

import app.playlistplayer.ui.tv.components.onMenuKey
import app.playlistplayer.ui.tv.components.TvMenuAction
import app.playlistplayer.ui.tv.components.TvActionMenu
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.playlistplayer.R
import app.playlistplayer.core.consolidation.VodKind
import app.playlistplayer.feature.home.ContinueItem
import app.playlistplayer.feature.home.HomeRow
import app.playlistplayer.feature.home.HomeViewModel
import app.playlistplayer.feature.library.SavedChannel
import app.playlistplayer.feature.live.SavedTitle
import androidx.compose.ui.unit.dp
import app.playlistplayer.feature.vod.VodProgressMath
import app.playlistplayer.ui.common.GroupItem
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.components.TvEmptyState
import app.playlistplayer.ui.tv.components.TvLoadingState
import app.playlistplayer.ui.tv.vod.timeLeftText

/**
 * TV Home (U11, cold-start landing): Continue watching, Favourite channels, Favourite titles,
 * Recently watched, then each playlist's live groups. Empty rows are not shown; with no
 * personal rows yet a first-run hint explains how Home fills up. Continue watching reloads each
 * time Home is shown.
 *
 * The hero follows the focused card and carries a blurb with a primary button (Resume / Watch /
 * Open) and Info. The Info key (or button) opens a Details overlay. A Continue watching card asks
 * Resume / Start over / Cancel first; [onStartOver] clears the title's unfinished progress and
 * opens it (without it, the progress is removed in the background and the title opens at once).
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onResume: (ContinueItem) -> Unit,
    onPlayChannel: (SavedChannel) -> Unit,
    onOpenTitle: (SavedTitle) -> Unit,
    onOpenGroup: (GroupItem) -> Unit,
    modifier: Modifier = Modifier,
    onStartOver: ((ContinueItem) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    when {
        state.loading -> TvLoadingState(modifier.fillMaxSize())
        state.rows.isEmpty() -> TvEmptyState(
            title = stringResource(R.string.home_empty_title),
            message = stringResource(R.string.home_empty_message),
            modifier = modifier.fillMaxSize(),
        )
        else -> {
            val heroState = remember { mutableStateOf<HomeHeroInfo?>(null) }
            var resumeItem by remember { mutableStateOf<ContinueItem?>(null) }
            var infoFor by remember { mutableStateOf<HomeHeroInfo?>(null) }
            val actions = HomeActions(
                activateContinue = { resumeItem = it },
                openContinuePage = onResume,
                playChannel = onPlayChannel,
                openTitle = onOpenTitle,
                openGroup = onOpenGroup,
            )
            val fallbackHero = state.rows.firstOrNull()?.let { heroFor(it, actions) }
            val currentHero = heroState.value ?: fallbackHero
            val setHero: (HomeHeroInfo) -> Unit = { heroState.value = it }
            Box(
                modifier = modifier.fillMaxSize().onPreviewKeyEvent { event ->
                    if (event.isInfoPress() && currentHero != null) {
                        infoFor = currentHero
                        true
                    } else {
                        false
                    }
                },
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    HomeHero(currentHero, onInfo = { currentHero?.let { infoFor = it } })
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(top = UiTokens.SpaceS, bottom = UiTokens.OverscanVertical + 14.dp),
                        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
                    ) {
                        if (state.showFirstRunHint) {
                            item(key = "hint") {
                                TvEmptyState(
                                    title = stringResource(R.string.home_first_run_title),
                                    message = stringResource(R.string.home_first_run_message),
                                    focusable = false,
                                    modifier = Modifier.padding(horizontal = HomeHorizontalPadding),
                                )
                            }
                        }
                        items(state.rows, key = { it.rowKey() }) { row ->
                            HomeRowView(row, actions, onRemoveContinue = viewModel::removeFromContinue, onHero = setHero)
                        }
                    }
                }
                HomeKeyHints(Modifier.align(Alignment.BottomStart).padding(start = HomeHorizontalPadding, bottom = 8.dp))
            }
            resumeItem?.let { item ->
                HomeResumeDialog(
                    title = item.title.title,
                    percent = (item.fraction * 100).toInt(),
                    onResume = { onResume(item) },
                    onStartOver = {
                        if (onStartOver != null) {
                            onStartOver(item)
                        } else {
                            viewModel.removeFromContinue(item)
                            onResume(item)
                        }
                    },
                    onDismiss = { resumeItem = null },
                )
            }
            infoFor?.let { info -> HomeInfoDialog(info, onDismiss = { infoFor = null }) }
        }
    }
}

/** What each kind of Home card does when chosen; shared by the cards and the hero's primary button. */
private class HomeActions(
    val activateContinue: (ContinueItem) -> Unit,
    val openContinuePage: (ContinueItem) -> Unit,
    val playChannel: (SavedChannel) -> Unit,
    val openTitle: (SavedTitle) -> Unit,
    val openGroup: (GroupItem) -> Unit,
)

private fun HomeRow.rowKey(): String = when (this) {
    is HomeRow.ContinueWatching -> "continue"
    is HomeRow.FavouriteChannels -> "fav-channels"
    is HomeRow.FavouriteTitles -> "fav-titles"
    is HomeRow.RecentChannels -> "recent"
    is HomeRow.LiveGroups -> "live:${section.playlistId}"
}

@Composable
private fun continueHero(item: ContinueItem, actions: HomeActions): HomeHeroInfo {
    val percent = (item.fraction * 100).toInt()
    val label = item.progress.label.takeIf { it != item.title.title }
    val kind = stringResource(if (item.title.kind == VodKind.SERIES) R.string.t3a_kind_tv_show else R.string.t3a_kind_movie)
    val left = VodProgressMath.minutesLeft(VodProgressMath.wholeMinutes(item.progress.durationMs), item.fraction)
    return HomeHeroInfo(
        kicker = listOfNotNull(stringResource(R.string.home_continue_watching), kind, item.title.year?.toString()).joinToString(" · "),
        title = item.title.title,
        meta = listOfNotNull(label, stringResource(R.string.home_progress_description, percent), left?.let { timeLeftText(it) }).joinToString(" · "),
        progress = item.fraction,
        blurb = stringResource(R.string.t3a_home_blurb_continue, percent),
        primaryLabel = stringResource(R.string.vod_resume),
        onPrimary = { actions.activateContinue(item) },
        onOpenPage = { actions.openContinuePage(item) },
    )
}

@Composable
private fun channelHero(rowTitle: String, channel: SavedChannel, actions: HomeActions) =
    HomeHeroInfo(
        kicker = "$rowTitle · ${channel.groupTitle}",
        title = channel.name,
        blurb = stringResource(R.string.t3a_home_blurb_channel, channel.groupTitle),
        primaryLabel = stringResource(R.string.t3a_home_watch),
        onPrimary = { actions.playChannel(channel) },
    )

@Composable
private fun titleHero(title: SavedTitle, actions: HomeActions): HomeHeroInfo {
    val kind = stringResource(if (title.kind == VodKind.SERIES) R.string.t3a_kind_tv_show else R.string.t3a_kind_movie)
    return HomeHeroInfo(
        kicker = listOfNotNull(stringResource(R.string.home_favourite_titles), kind, title.year?.toString()).joinToString(" · "),
        title = title.title,
        blurb = stringResource(R.string.t3a_home_blurb_title, title.title),
        primaryLabel = stringResource(R.string.t3a_home_open),
        onPrimary = { actions.openTitle(title) },
        onOpenPage = { actions.openTitle(title) },
    )
}

@Composable
private fun groupHero(sectionName: String, group: GroupItem, actions: HomeActions) =
    HomeHeroInfo(
        kicker = stringResource(R.string.home_live_groups, sectionName),
        title = group.name,
        meta = stringResource(R.string.home_group_channels, group.channelCount),
        blurb = stringResource(R.string.t3a_home_blurb_group, group.channelCount),
        primaryLabel = stringResource(R.string.t3a_home_open),
        onPrimary = { actions.openGroup(group) },
    )

/** Hero shown before any card has been focused: the first card of the first row. */
@Composable
private fun heroFor(row: HomeRow, actions: HomeActions): HomeHeroInfo? = when (row) {
    is HomeRow.ContinueWatching -> row.items.firstOrNull()?.let { continueHero(it, actions) }
    is HomeRow.FavouriteChannels -> row.channels.firstOrNull()?.let { channelHero(stringResource(R.string.home_favourite_channels), it, actions) }
    is HomeRow.RecentChannels -> row.channels.firstOrNull()?.let { channelHero(stringResource(R.string.home_recent_channels), it, actions) }
    is HomeRow.FavouriteTitles -> row.titles.firstOrNull()?.let { titleHero(it, actions) }
    is HomeRow.LiveGroups -> row.section.groups.firstOrNull()?.let { groupHero(row.section.name, it, actions) }
}

@Composable
private fun HomeRowView(
    row: HomeRow,
    actions: HomeActions,
    onRemoveContinue: (ContinueItem) -> Unit,
    onHero: (HomeHeroInfo) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
        when (row) {
            is HomeRow.ContinueWatching -> {
                HomeRowHeading(stringResource(R.string.home_continue_watching))
                HomeCardRow {
                    items(row.items, key = { "${it.progress.key}" }) { item ->
                        val percent = (item.fraction * 100).toInt()
                        var menu by remember { mutableStateOf(false) }
                        if (menu) {
                            TvActionMenu(
                                title = item.title.title,
                                actions = listOf(TvMenuAction(stringResource(R.string.vod_remove_from_continue)) { onRemoveContinue(item) }),
                                onDismiss = { menu = false },
                            )
                        }
                        val hero = continueHero(item, actions)
                        HomeContinueCard(
                            modifier = Modifier.onMenuKey { menu = true },
                            title = item.title.title,
                            subtitle = item.progress.label.takeIf { it != item.title.title },
                            posterUrl = item.title.posterUrl,
                            progress = item.fraction,
                            description = listOfNotNull(
                                item.title.title,
                                item.progress.label.takeIf { it != item.title.title },
                                stringResource(R.string.home_progress_description, percent),
                            ).joinToString(", "),
                            onClick = { actions.activateContinue(item) },
                            onFocus = { onHero(hero) },
                        )
                    }
                }
            }
            is HomeRow.FavouriteChannels -> ChannelRow(stringResource(R.string.home_favourite_channels), row.channels, large = true, actions = actions, onHero = onHero)
            is HomeRow.RecentChannels -> ChannelRow(stringResource(R.string.home_recent_channels), row.channels, large = false, actions = actions, onHero = onHero)
            is HomeRow.FavouriteTitles -> {
                HomeRowHeading(stringResource(R.string.home_favourite_titles))
                HomeCardRow {
                    items(row.titles, key = { it.titleKey }) { title ->
                        val hero = titleHero(title, actions)
                        HomePosterCard(
                            title = title.title,
                            subtitle = title.year?.toString(),
                            posterUrl = title.posterUrl,
                            onClick = { actions.openTitle(title) },
                            onFocus = { onHero(hero) },
                        )
                    }
                }
            }
            is HomeRow.LiveGroups -> {
                HomeRowHeading(stringResource(R.string.home_live_groups, row.section.name))
                HomeCardRow {
                    items(row.section.groups, key = { "${it.playlistId}:${it.ordinal}" }) { group ->
                        val hero = groupHero(row.section.name, group, actions)
                        HomeGroupCard(
                            name = group.name,
                            channelCountText = stringResource(R.string.home_group_channels, group.channelCount),
                            onClick = { actions.openGroup(group) },
                            onFocus = { onHero(hero) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(
    title: String,
    channels: List<SavedChannel>,
    large: Boolean,
    actions: HomeActions,
    onHero: (HomeHeroInfo) -> Unit,
) {
    HomeRowHeading(title)
    HomeCardRow {
        items(channels, key = { "${it.playlistId}:${it.streamKey}" }) { channel ->
            val hero = channelHero(title, channel, actions)
            HomeChannelCard(
                name = channel.name,
                subtitle = channel.groupTitle,
                logo = channel.logo,
                large = large,
                onClick = { actions.playChannel(channel) },
                onFocus = { onHero(hero) },
            )
        }
    }
}
