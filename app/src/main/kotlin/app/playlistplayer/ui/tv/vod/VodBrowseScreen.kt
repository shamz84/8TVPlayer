package app.playlistplayer.ui.tv.vod

import app.playlistplayer.ui.tv.components.onMenuKey
import app.playlistplayer.ui.tv.components.TvMenuAction
import app.playlistplayer.ui.tv.components.TvActionMenu
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.produceState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import app.playlistplayer.feature.vod.CardDetails
import app.playlistplayer.feature.vod.ContinueCard
import app.playlistplayer.feature.vod.VodProgressMath
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Border
import androidx.compose.foundation.BorderStroke
import app.playlistplayer.ui.common.UiTokens
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Card
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.core.consolidation.VodKind
import app.playlistplayer.feature.vod.PlaylistSection
import app.playlistplayer.feature.vod.VodBrowseViewModel
import app.playlistplayer.feature.vod.VodCard
import app.playlistplayer.feature.vod.VodSort
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.common.continueLabel
import app.playlistplayer.ui.common.sortLabel
import app.playlistplayer.ui.tv.components.TvTextField
import coil3.compose.AsyncImage

/**
 * Movies / TV Shows browse (U18): a section per playlist name with Trending (plus the TMDB
 * credit), Continue watching, Favourites, then every title in a grid with a sort switch and a
 * name search. The grid pages in as its last row comes into view.
 */
@Composable
fun VodBrowseScreen(viewModel: VodBrowseViewModel, onOpen: (VodCard) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when {
        state.loading -> CenteredMessage(stringResource(R.string.vod_loading), modifier)
        state.isEmpty && state.sections.none { it.failed } -> CenteredMessage(
            stringResource(if (viewModel.kind == VodKind.MOVIE) R.string.vod_empty_movies else R.string.vod_empty_series),
            modifier,
        )
        else -> {
            // The info strip at the top follows the focused card (mockup); it falls back to the first title.
            val focused = remember { mutableStateOf<HeroFocus?>(null) }
            val menu = remember { mutableStateOf<MenuTarget?>(null) }
            val firstCard = state.sections.firstNotNullOfOrNull { sec ->
                (sec.trending.firstOrNull() ?: sec.titles.firstOrNull())?.let { HeroFocus(it, sec.playlist.name, null) }
            }
            Column(modifier = modifier.fillMaxSize()) {
                LibraryHero(focus = { focused.value ?: firstCard }, loadDetails = viewModel::cardDetails)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    val columns = ((maxWidth - SIDE_PADDING * 2 + GAP) / (CARD_WIDTH + GAP)).toInt().coerceAtLeast(1)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        for (section in state.sections) {
                            section(section, viewModel, columns, onOpen, focused, menu)
                        }
                    }
                }
            }
            menu.value?.let { target -> CardMenuDialog(target, viewModel, onDismiss = { menu.value = null }) }
        }
    }
}

/** A card the Menu button was pressed on, and where it sits (the Continue row has an extra option). */
private data class MenuTarget(val card: VodCard, val inContinue: Boolean = false, val upNext: Boolean = false)

/** Options of a card: watched, reset progress, favourite and (Continue row) remove; only those wired and applicable. */
@Composable
private fun CardMenuDialog(target: MenuTarget, viewModel: VodBrowseViewModel, onDismiss: () -> Unit) {
    val card = target.card
    val actions = buildList {
        if (viewModel.canTrackProgress && card.kind == VodKind.MOVIE) {
            add(
                TvMenuAction(stringResource(if (card.watched) R.string.vod_mark_unwatched else R.string.vod_mark_watched)) {
                    viewModel.markWatched(card, !card.watched)
                },
            )
        }
        val hasProgress = card.progressFraction != null || card.watched || (target.inContinue && !target.upNext)
        if (viewModel.canTrackProgress && hasProgress) {
            add(TvMenuAction(stringResource(R.string.vod_reset_progress)) { viewModel.resetProgress(card) })
        }
        if (viewModel.canFavourite) {
            add(
                TvMenuAction(stringResource(if (card.favourite) R.string.vod_favourite_remove else R.string.vod_favourite_add)) {
                    viewModel.toggleFavourite(card)
                },
            )
        }
        if (target.inContinue && !target.upNext && viewModel.canTrackProgress) {
            add(TvMenuAction(stringResource(R.string.vod_remove_from_continue)) { viewModel.removeFromContinue(card.playlistId, card.titleKey) })
        }
    }
    if (actions.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    VodCardMenu(title = card.title, actions = actions, onDismiss = onDismiss)
}

@OptIn(ExperimentalTvMaterial3Api::class)
private fun LazyListScope.section(
    section: PlaylistSection,
    viewModel: VodBrowseViewModel,
    columns: Int,
    onOpen: (VodCard) -> Unit,
    focused: MutableState<HeroFocus?>,
    menu: MutableState<MenuTarget?>,
) {
    val id = section.playlist.id
    item(key = "header:$id") {
        Text(
            text = section.playlist.name,
            style = libraryHeadingStyle(15.sp),
            color = UiTokens.OnSurfaceMuted,
            modifier = Modifier.padding(horizontal = SIDE_PADDING),
        )
    }
    when {
        section.failed -> item(key = "failed:$id") {
            CenteredMessage(stringResource(R.string.vod_section_failed)) {
                LibraryPill(label = stringResource(R.string.vod_retry), onClick = viewModel::refresh)
            }
        }
        section.loading -> item(key = "loading:$id") {
            Box(modifier = Modifier.height(CARD_HEIGHT).padding(horizontal = SIDE_PADDING), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(R.string.vod_loading), color = UiTokens.OnSurfaceMuted)
            }
        }
        else -> {
            // Sort and search sit directly under the info strip (mockup). While a search is active the
            // rows above the full list step aside, so Down from the field lands on the results.
            item(key = "controls:$id") {
                val focus = LocalFocusManager.current
                // The Fire TV keyboard opens whenever a text field takes focus and does not know the text already
                // typed, so the field only exists while the Search button is open; pressing it starts a new search.
                var editing by remember(id) { mutableStateOf(false) }
                var text by remember(id) { mutableStateOf("") }
                val fieldFocus = remember { FocusRequester() }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = SIDE_PADDING, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VodSort.entries.forEach { sort ->
                            LibraryChip(label = sortLabel(sort), selected = section.sort == sort, onClick = { viewModel.setSort(id, sort) })
                        }
                        LibraryChip(
                            label = if (section.searching) {
                                stringResource(R.string.vod_search_active, section.query.trim())
                            } else {
                                stringResource(if (viewModel.kind == VodKind.MOVIE) R.string.vod_search_movies else R.string.vod_search_tv_shows)
                            },
                            onClick = {
                                text = ""
                                viewModel.setQuery(id, "")
                                editing = true
                            },
                            modifier = Modifier.widthIn(max = SEARCH_CHIP_MAX_WIDTH),
                        )
                        if (section.searching) {
                            LibraryChip(label = stringResource(R.string.vod_search_clear), onClick = { viewModel.setQuery(id, "") })
                        }
                    }
                    if (editing) {
                        LaunchedEffect(Unit) { runCatching { fieldFocus.requestFocus() } }
                        var hadFocus by remember { mutableStateOf(false) }
                        TvTextField(
                            value = text,
                            onValueChange = {
                                text = it
                                viewModel.setQuery(id, it)
                            },
                            label = stringResource(if (viewModel.kind == VodKind.MOVIE) R.string.vod_search_movies else R.string.vod_search_tv_shows),
                            emptyPlaceholder = stringResource(R.string.vod_search_placeholder),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focus.moveFocus(FocusDirection.Down) }),
                            modifier = Modifier
                                .padding(horizontal = SIDE_PADDING)
                                .width(SEARCH_WIDTH)
                                .focusRequester(fieldFocus)
                                .onFocusChanged { if (it.hasFocus) hadFocus = true else if (hadFocus) editing = false },
                        )
                    }
                }
            }
            if (!section.searching) {
                if (section.trending.isNotEmpty()) {
                    item(key = "trending:$id") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowHeader(stringResource(R.string.vod_trending))
                            CardRow(section.trending, section.playlist.name, focused, menu, onOpen)
                            Text(
                                text = stringResource(R.string.vod_tmdb_credit),
                                style = MaterialTheme.typography.labelSmall,
                                color = UiTokens.OnSurfaceMuted,
                                modifier = Modifier.padding(horizontal = SIDE_PADDING),
                            )
                        }
                    }
                }
                if (section.continueWatching.isNotEmpty()) {
                    item(key = "continue:$id") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowHeader(stringResource(R.string.vod_continue_watching))
                            LazyRow(contentPadding = PaddingValues(horizontal = SIDE_PADDING, vertical = ROW_VERTICAL_PADDING), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                                items(section.continueWatching, key = { it.card.titleKey }) { c ->
                                    TitleCardView(
                                        c.card,
                                        subtitle = continueLabel(c),
                                        progress = c.fraction,
                                        onClick = { onOpen(c.card) },
                                        onFocus = { focused.value = HeroFocus.of(c, section.playlist.name) },
                                        // An "up next" card is the episode after a finished one: nothing to reset or remove.
                                        onMenu = { menu.value = MenuTarget(c.card, inContinue = true, upNext = c.upNext) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (section.favourites.isNotEmpty()) {
                    item(key = "favourites:$id") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowHeader(stringResource(R.string.vod_favourites))
                            CardRow(section.favourites, section.playlist.name, focused, menu, onOpen)
                        }
                    }
                }
            }
            item(key = "all:$id") {
                RowHeader(stringResource(if (viewModel.kind == VodKind.MOVIE) R.string.vod_all_movies else R.string.vod_all_tv_shows))
            }
            if (section.searching && section.titles.isEmpty()) {
                item(key = "nomatches:$id") {
                    Text(
                        text = stringResource(R.string.vod_search_no_matches, section.query.trim()),
                        style = MaterialTheme.typography.bodyLarge,
                        color = UiTokens.OnSurfaceMuted,
                        modifier = Modifier.padding(horizontal = SIDE_PADDING),
                    )
                }
            }
            val rows = section.titles.chunked(columns)
            rows.forEachIndexed { index, row ->
                item(key = "grid:$id:${section.sort}:$index") {
                    if (index == rows.lastIndex && section.hasMore) {
                        LaunchedEffect(section.titles.size, section.sort, section.query) { viewModel.loadMore(id) }
                    }
                    Row(modifier = Modifier.padding(horizontal = SIDE_PADDING), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        row.forEach { card ->
                            TitleCardView(
                                card,
                                onClick = { onOpen(card) },
                                onFocus = { focused.value = HeroFocus(card, section.playlist.name, null) },
                                onMenu = { menu.value = MenuTarget(card) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowHeader(text: String) {
    Text(text = text, style = libraryHeadingStyle(15.sp), modifier = Modifier.padding(horizontal = SIDE_PADDING))
}

@Composable
private fun CardRow(
    cards: List<VodCard>,
    kicker: String,
    focused: MutableState<HeroFocus?>,
    menu: MutableState<MenuTarget?>,
    onOpen: (VodCard) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = SIDE_PADDING, vertical = ROW_VERTICAL_PADDING),
        horizontalArrangement = Arrangement.spacedBy(GAP),
    ) {
        items(cards, key = { it.titleKey }) { card ->
            TitleCardView(
                card,
                onClick = { onOpen(card) },
                onFocus = { focused.value = HeroFocus(card, kicker, null) },
                onMenu = { menu.value = MenuTarget(card) },
            )
        }
    }
}

/**
 * What the info strip shows: the focused [card], the playlist name as kicker and an optional watch
 * [progress]. A Continue watching card also names its episode ([season], [episode], [upNext]) and
 * the length of what is in progress ([durationMs]).
 */
@Stable
private data class HeroFocus(
    val card: VodCard,
    val kicker: String,
    val progress: Float?,
    val season: Int? = null,
    val episode: Int? = null,
    val upNext: Boolean = false,
    val durationMs: Long? = null,
) {
    companion object {
        fun of(c: ContinueCard, kicker: String) =
            HeroFocus(c.card, kicker, c.fraction, c.season, c.episode, c.upNext, c.durationMs)
    }
}

/**
 * Info strip above the library (mockup: 124 dp): kicker with the genre, 27 sp title, a status line
 * ("42% watched . 1 h 8 min left", "Up next: S2 E3" or year, quality, versions), a resume bar and a
 * two-line blurb. Genre and blurb come from [loadDetails] shortly after focus settles.
 */
@Composable
private fun LibraryHero(focus: () -> HeroFocus?, loadDetails: suspend (VodCard) -> CardDetails?) {
    val current = focus()
    val card = current?.card
    val details by produceState<CardDetails?>(null, card?.playlistId, card?.titleKey) {
        value = null
        if (card != null) {
            delay(DETAILS_DELAY_MS)
            value = loadDetails(card)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT)
            .background(Brush.horizontalGradient(listOf(UiTokens.Surface, UiTokens.Background))),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, UiTokens.Background))),
        )
        if (current != null && card != null) {
            val kind = stringResource(if (card.kind == VodKind.SERIES) R.string.t3a_kind_tv_show else R.string.t3a_kind_movie)
            val kicker = listOfNotNull(current.kicker, kind, details?.genre ?: card.genre).joinToString(" · ")
            val fraction = current.progress ?: card.progressFraction
            val minutes = current.durationMs?.let(VodProgressMath::wholeMinutes) ?: card.durationMinutes
            val left = VodProgressMath.minutesLeft(minutes, fraction)
            val meta = buildList {
                val season = current.season
                val episode = current.episode
                when {
                    current.upNext && season != null && episode != null -> add(stringResource(R.string.t3a_up_next, season, episode))
                    fraction != null -> {
                        if (season != null && episode != null) add(stringResource(R.string.vod_episode_short, season, episode))
                        add(stringResource(R.string.home_progress_description, VodProgressMath.percent(fraction)))
                        left?.let { add(timeLeftText(it)) }
                    }
                    else -> {
                        card.year?.let { add(it.toString()) }
                        card.bestQuality?.badge()?.let { add(it) }
                        if (card.versionCount > 1) add(stringResource(R.string.vod_versions_count, card.versionCount))
                    }
                }
                if (card.watched) add(stringResource(R.string.vod_watched))
            }.joinToString("  ·  ")
            Column(
                modifier = Modifier.padding(start = SIDE_PADDING, end = SIDE_PADDING, top = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(text = kicker, style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium), color = UiTokens.OnSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = card.title,
                    style = libraryHeadingStyle(27.sp).copy(letterSpacing = (-0.03).em),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (meta.isNotEmpty()) Text(text = meta, style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp), color = UiTokens.OnSurfaceMuted, maxLines = 1)
                    fraction?.let { p ->
                        Box(modifier = Modifier.width(110.dp).height(3.5.dp).background(UiTokens.OnBackground.copy(alpha = 0.18f), RoundedCornerShape(2.dp))) {
                            Box(modifier = Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(UiTokens.Accent, RoundedCornerShape(2.dp)))
                        }
                    }
                }
                details?.plot?.let { plot ->
                    // Mockup: 24 px blurb = 12 sp, two lines.
                    Text(
                        text = plot,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Color(0xFFC9D2DC),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(0.75f).padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TitleCardView(
    card: VodCard,
    onClick: () -> Unit,
    subtitle: String? = null,
    progress: Float? = null,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit = {},
    onMenu: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(CARD_RADIUS)
    val detail = subtitle ?: listOfNotNull(card.year?.toString(), card.genre).joinToString(" · ").takeIf { it.isNotEmpty() }
    Card(
        onClick = onClick,
        modifier = modifier
            .then(if (onMenu != null) Modifier.onMenuKey(onMenu) else Modifier)
            .width(CARD_WIDTH)
            .height(CARD_HEIGHT)
            .onFocusChanged { if (it.hasFocus) onFocus() },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = UiTokens.FocusScale),
        border = CardDefaults.border(focusedBorder = Border(border = BorderStroke(3.dp, UiTokens.FocusBorder), shape = shape)),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(UiTokens.SurfaceVariant)) {
            if (card.posterUrl != null) {
                AsyncImage(
                    model = card.posterUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // No poster: the title as a faint watermark, as the mockup's gradient tiles do.
                Text(
                    text = card.title,
                    style = libraryHeadingStyle(15.sp).copy(fontWeight = FontWeight.Bold),
                    color = UiTokens.OnBackground.copy(alpha = 0.3f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(7.dp),
                )
            }
            card.bestQuality?.badge()?.let { badge ->
                CardChip(text = badge, modifier = Modifier.align(Alignment.TopStart).padding(5.dp))
            }
            if (card.watched || card.favourite) {
                // Mockup: a "Watched" chip and a heart at the top right.
                Row(modifier = Modifier.align(Alignment.TopEnd).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (card.watched) CardChip(text = stringResource(R.string.vod_watched))
                    if (card.favourite) {
                        val favouriteLabel = stringResource(R.string.t3a_favourite_badge)
                        CardChip(text = "\u2665", color = Color(0xFFFF8A9A), modifier = Modifier.semantics { contentDescription = favouriteLabel })
                    }
                }
            }
            // Title and detail sit on a bottom scrim inside the poster (mockup), not under it.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                    .padding(start = 7.dp, end = 7.dp, top = 20.dp, bottom = if (progress != null) 10.dp else 7.dp),
            ) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                detail?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (progress != null) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.5.dp).background(Color.White.copy(alpha = 0.25f))) {
                    Box(modifier = Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.5.dp).background(Color.White))
                }
            }
        }
    }
}

/** Small dark chip on a poster corner: quality, Watched, favourite heart. */
@Composable
private fun CardChip(text: String, modifier: Modifier = Modifier, color: Color = Color.White) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold),
        color = color,
        maxLines = 1,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

// Mockup: 200 x 300 px posters on a 228 px pitch (1920 x 1080), halved to dp.
private val CARD_WIDTH = 100.dp
private val CARD_HEIGHT = 150.dp
private val CARD_RADIUS = 8.dp
private val GAP = 14.dp
private val SIDE_PADDING = 28.dp
private val ROW_VERTICAL_PADDING = 8.dp
private val HERO_HEIGHT = 124.dp

/** Focus must rest this long on a card before its genre and blurb are looked up. */
private const val DETAILS_DELAY_MS = 180L
private val SEARCH_WIDTH = 420.dp
private val SEARCH_CHIP_MAX_WIDTH = 260.dp
