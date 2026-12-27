package app.playlistplayer.ui.mobile.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.playlistplayer.R
import app.playlistplayer.feature.home.ContinueItem
import app.playlistplayer.feature.home.HomeRow
import app.playlistplayer.feature.home.HomeViewModel
import app.playlistplayer.feature.library.SavedChannel
import app.playlistplayer.feature.live.NowNextSource
import app.playlistplayer.feature.live.SavedTitle
import app.playlistplayer.ui.common.GroupItem
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.mobile.MobileDimens
import app.playlistplayer.ui.mobile.MobileEmpty
import app.playlistplayer.ui.mobile.MobileLoading
import app.playlistplayer.ui.mobile.livetv.ChannelArtPalette
import app.playlistplayer.ui.mobile.livetv.HERO_CYCLE_MILLIS
import app.playlistplayer.ui.mobile.livetv.heroClampIndex
import app.playlistplayer.ui.mobile.livetv.heroNextIndex
import app.playlistplayer.ui.mobile.livetv.rememberNowNext
import app.playlistplayer.ui.mobile.search.MobileCardRow
import app.playlistplayer.ui.mobile.search.MobileChannelCard
import app.playlistplayer.ui.mobile.search.MobilePosterCard
import app.playlistplayer.ui.mobile.search.MobileRowHeading
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

object MobileHomeTags {
    const val LIST = "mobile.home.list"
    const val HINT = "mobile.home.hint"
    const val HERO = "mobile.home.hero"
    const val HERO_RESUME = "mobile.home.hero.resume"
    const val HERO_START_OVER = "mobile.home.hero.startOver"
    const val HERO_REMOVE = "mobile.home.hero.remove"
}

/** Titles in the hero carousel; any more continue as poster cards under it. */
private const val HERO_MAX = 5

/**
 * Phone Home (U11) over the same [HomeViewModel] as TV: a Continue watching hero carousel (auto-cycles
 * every few seconds, pauses while touched; Resume / Start over / Remove), Favourite channels,
 * Favourite titles, Recently watched, then each playlist's live groups as coloured tiles with their
 * channel counts. Channel cards show what is on now and next when [nowNext] is wired. Empty rows are
 * hidden; a first-run hint shows until something is watched or favourited.
 */
@Composable
fun MobileHomeScreen(
    viewModel: HomeViewModel,
    onResume: (ContinueItem) -> Unit,
    onPlayChannel: (SavedChannel) -> Unit,
    onOpenTitle: (SavedTitle) -> Unit,
    onOpenGroup: (GroupItem) -> Unit,
    modifier: Modifier = Modifier,
    nowNext: NowNextSource? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    val onStartOver: (ContinueItem) -> Unit = { item ->
        viewModel.removeFromContinue(item)
        onResume(item)
    }
    when {
        state.loading -> MobileLoading(modifier)
        state.rows.isEmpty() -> MobileEmpty(
            title = stringResource(R.string.home_empty_title),
            message = stringResource(R.string.home_empty_message),
            modifier = modifier.fillMaxSize(),
        )
        else -> LazyColumn(
            modifier = modifier.fillMaxSize().testTag(MobileHomeTags.LIST),
            contentPadding = PaddingValues(vertical = MobileDimens.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceL),
        ) {
            if (state.showFirstRunHint) {
                item(key = "hint") {
                    MobileEmpty(
                        title = stringResource(R.string.home_first_run_title),
                        message = stringResource(R.string.home_first_run_message),
                        modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding).testTag(MobileHomeTags.HINT),
                    )
                }
            }
            items(state.rows, key = { it.key() }) { row ->
                RowView(row, nowNext, onResume, onStartOver, viewModel::removeFromContinue, onPlayChannel, onOpenTitle, onOpenGroup)
            }
        }
    }
}

private fun HomeRow.key(): String = when (this) {
    is HomeRow.ContinueWatching -> "continue"
    is HomeRow.FavouriteChannels -> "fav-channels"
    is HomeRow.FavouriteTitles -> "fav-titles"
    is HomeRow.RecentChannels -> "recent"
    is HomeRow.LiveGroups -> "live:${section.playlistId}"
}

@Composable
private fun RowView(
    row: HomeRow,
    nowNext: NowNextSource?,
    onResume: (ContinueItem) -> Unit,
    onStartOver: (ContinueItem) -> Unit,
    onRemove: (ContinueItem) -> Unit,
    onPlayChannel: (SavedChannel) -> Unit,
    onOpenTitle: (SavedTitle) -> Unit,
    onOpenGroup: (GroupItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
        when (row) {
            is HomeRow.ContinueWatching -> {
                HeroCarousel(row.items.take(HERO_MAX), onResume, onStartOver, onRemove)
                val rest = row.items.drop(HERO_MAX)
                if (rest.isNotEmpty()) {
                    MobileCardRow(modifier = Modifier.padding(top = UiTokens.SpaceS)) {
                        items(rest, key = { "${it.progress.key}" }) { item ->
                            val episode = item.progress.label.takeIf { it != item.title.title }
                            MobilePosterCard(
                                title = item.title.title,
                                subtitle = episode,
                                posterUrl = item.title.posterUrl,
                                progress = item.fraction,
                                description = listOfNotNull(
                                    item.title.title,
                                    episode,
                                    stringResource(R.string.home_progress_description, (item.fraction * 100).toInt()),
                                ).joinToString(", "),
                                onClick = { onResume(item) },
                            )
                        }
                    }
                }
            }
            is HomeRow.FavouriteChannels -> Channels(stringResource(R.string.home_favourite_channels), row.channels, nowNext, onPlayChannel)
            is HomeRow.RecentChannels -> Channels(stringResource(R.string.home_recent_channels), row.channels, nowNext, onPlayChannel)
            is HomeRow.FavouriteTitles -> {
                MobileRowHeading(stringResource(R.string.home_favourite_titles))
                MobileCardRow {
                    items(row.titles, key = { it.titleKey }) { title ->
                        MobilePosterCard(title = title.title, subtitle = title.year?.toString(), posterUrl = title.posterUrl, onClick = { onOpenTitle(title) })
                    }
                }
            }
            is HomeRow.LiveGroups -> {
                MobileRowHeading(stringResource(R.string.home_live_groups, row.section.name))
                MobileCardRow {
                    items(row.section.groups, key = { "${it.playlistId}:${it.ordinal}" }) { group -> GroupCard(group) { onOpenGroup(group) } }
                }
            }
        }
    }
}

@Composable
private fun Channels(title: String, channels: List<SavedChannel>, nowNext: NowNextSource?, onPlayChannel: (SavedChannel) -> Unit) {
    MobileRowHeading(title)
    MobileCardRow {
        items(channels, key = { "${it.playlistId}:${it.streamKey}" }) { channel ->
            val snapshot by rememberNowNext(nowNext, channel.playlistId, channel.ordinal)
            MobileChannelCard(
                name = channel.name,
                subtitle = channel.groupTitle,
                logo = channel.logo,
                onClick = { onPlayChannel(channel) },
                nowTitle = snapshot.nowNext.now?.title,
                nextTitle = snapshot.nowNext.next?.title,
                progress = snapshot.progress.takeIf { snapshot.nowNext.now != null },
            )
        }
    }
}

// ---- Continue watching hero ----

@Composable
private fun HeroCarousel(
    items: List<ContinueItem>,
    onResume: (ContinueItem) -> Unit,
    onStartOver: (ContinueItem) -> Unit,
    onRemove: (ContinueItem) -> Unit,
) {
    if (items.isEmpty()) return
    var index by rememberSaveable { mutableIntStateOf(0) }
    var touching by remember { mutableStateOf(false) }
    val shown = heroClampIndex(index, items.size)
    // Auto-cycle; a manual change restarts the wait and a finger on the card pauses it.
    LaunchedEffect(items.size, touching, shown) {
        if (items.size > 1 && !touching) {
            delay(HERO_CYCLE_MILLIS)
            index = heroNextIndex(shown, items.size)
        }
    }
    Column(
        modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding).testTag(MobileHomeTags.HERO),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(HERO_HEIGHT)
                .clip(RoundedCornerShape(24.dp))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            touching = event.changes.any { it.pressed }
                        }
                    }
                },
        ) {
            Crossfade(targetState = items[shown], animationSpec = tween(durationMillis = 700), label = "hero") { current ->
                HeroSlide(
                    item = current,
                    onResume = { onResume(current) },
                    onStartOver = { onStartOver(current) },
                    onRemove = { onRemove(current) },
                )
            }
        }
        if (items.size > 1) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                items.forEachIndexed { i, _ ->
                    val label = stringResource(R.string.p1ph_hero_dot, i + 1, items.size)
                    Box(
                        modifier = Modifier
                            .size(width = 28.dp, height = MobileDimens.MinTouchTarget)
                            .clickable(role = Role.Button) { index = i }
                            .semantics {
                                contentDescription = label
                                this.selected = i == shown
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (i == shown) 24.dp else 8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (i == shown) UiTokens.Accent else UiTokens.SurfaceVariant),
                        )
                    }
                }
            }
        }
    }
}

private val HERO_HEIGHT = 264.dp

@Composable
private fun HeroSlide(item: ContinueItem, onResume: () -> Unit, onStartOver: () -> Unit, onRemove: () -> Unit) {
    val (c1, c2) = ChannelArtPalette.pairs[ChannelArtPalette.indexOf(item.title.title)]
    val episode = item.progress.label.takeIf { it != item.title.title }
    val percent = stringResource(R.string.home_progress_description, (item.fraction * 100).toInt())
    Box(modifier = Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(c1), Color(c2))))) {
        item.title.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.3f),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(0f to Color(0x9E080A10), 0.85f to Color.Transparent)),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.home_continue_watching).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = item.title.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(episode, percent).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 8.dp)
                    .width(240.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f)),
            ) {
                Box(modifier = Modifier.fillMaxWidth(item.fraction).height(4.dp).background(Color.White))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS), verticalAlignment = Alignment.CenterVertically) {
                val padding = PaddingValues(horizontal = 14.dp)
                Button(
                    onClick = onResume,
                    contentPadding = padding,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF101820)),
                    modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileHomeTags.HERO_RESUME),
                ) { Text("▶  " + stringResource(R.string.p1ph_hero_resume), maxLines = 1) }
                OutlinedButton(
                    onClick = onStartOver,
                    contentPadding = padding,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                    modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileHomeTags.HERO_START_OVER),
                ) { Text(stringResource(R.string.p1ph_hero_start_over), maxLines = 1) }
                TextButton(
                    onClick = onRemove,
                    contentPadding = padding,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileHomeTags.HERO_REMOVE),
                ) { Text(stringResource(R.string.p1ph_hero_remove), maxLines = 1) }
            }
        }
    }
}

// ---- Live group tiles ----

@Composable
private fun GroupCard(group: GroupItem, onClick: () -> Unit) {
    val count = stringResource(R.string.home_group_channels, group.channelCount)
    val (c1, c2) = ChannelArtPalette.pairs[ChannelArtPalette.indexOf(group.name)]
    Box(
        modifier = Modifier
            .width(168.dp)
            .height(104.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(c1), Color(c2))))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${group.name}, $count" },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 24.dp, y = (-24).dp)
                .size(90.dp)
                .background(Color.White.copy(alpha = 0.1f), CircleShape),
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(
                text = group.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = count, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        }
    }
}
