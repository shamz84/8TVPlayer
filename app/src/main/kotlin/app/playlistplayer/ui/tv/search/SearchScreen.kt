package app.playlistplayer.ui.tv.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.playlistplayer.R
import app.playlistplayer.feature.search.LiveHit
import app.playlistplayer.feature.search.LiveHitExtra
import app.playlistplayer.feature.search.SearchNotice
import app.playlistplayer.feature.search.extraKey
import app.playlistplayer.feature.search.SearchSection
import app.playlistplayer.feature.search.SearchSectionKind
import app.playlistplayer.feature.search.SearchUiState
import app.playlistplayer.feature.search.SearchViewModel
import app.playlistplayer.feature.search.VodHit
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.components.TvEmptyState
import app.playlistplayer.ui.tv.components.TvErrorState
import app.playlistplayer.ui.tv.components.TvLoadingState
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.playlistplayer.ui.tv.theme.TvDensity
import app.playlistplayer.ui.tv.theme.TvDimens
import kotlinx.coroutines.delay

/**
 * TV global search (U11): a query field (on-screen keyboard) above results that update while
 * typing. Sections Live / Movies / Series; inside each, a row per playlist under its name (R25).
 * Live hits play directly; title hits open the merged title like a browse card.
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onPlayChannel: (LiveHit) -> Unit,
    onOpenTitle: (VodHit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val trending by viewModel.trending.collectAsStateWithLifecycle()
    val extras by viewModel.liveExtras.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val fieldFocus = remember { FocusRequester() }
    var infoToast by remember { mutableStateOf<String?>(null) }

    // Back clears the query first; with nothing typed it falls through to the shell (leave Search).
    BackHandler(enabled = query.isNotEmpty()) {
        viewModel.clear()
        runCatching { fieldFocus.requestFocus() }
    }

    val noticeText = notice?.let { n ->
        stringResource(
            when (n.change) {
                SearchNotice.Change.ADDED -> R.string.search_toast_favourite_added
                SearchNotice.Change.REMOVED -> R.string.search_toast_favourite_removed
                SearchNotice.Change.FAILED -> R.string.search_toast_favourite_failed
            },
            n.channelName,
        )
    }
    val toast = noticeText ?: infoToast
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(TOAST_MILLIS)
            viewModel.dismissNotice()
            infoToast = null
        }
    }

    val playChannel: (LiveHit) -> Unit = { hit ->
        viewModel.recordRecent()
        onPlayChannel(hit)
    }
    val openTitle: (VodHit) -> Unit = { hit ->
        viewModel.recordRecent()
        onOpenTitle(hit)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(vertical = UiTokens.OverscanVertical)) {
            Text(
                text = stringResource(R.string.search_title),
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
                color = UiTokens.OnBackground,
                modifier = Modifier.padding(horizontal = UiTokens.OverscanHorizontal),
            )
            Spacer(modifier = Modifier.height(9.dp))
            SearchField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                label = stringResource(R.string.search_field_label),
                placeholder = stringResource(R.string.search_field_placeholder),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.moveFocus(FocusDirection.Down) }),
                modifier = Modifier
                    .padding(horizontal = UiTokens.OverscanHorizontal)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(),
                focusRequester = fieldFocus,
            )
            (state as? SearchUiState.Results)?.let { results ->
                Text(
                    text = stringResource(R.string.search_count_for, results.sections.sumOf { it.hitCount() }, query.trim()),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp),
                    color = UiTokens.OnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = UiTokens.OverscanHorizontal, end = UiTokens.OverscanHorizontal, top = 9.dp),
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = UiTokens.SpaceM), contentAlignment = Alignment.TopCenter) {
                when (val s = state) {
                    SearchUiState.Idle -> if (recents.isEmpty() && trending.isEmpty()) {
                        TvEmptyState(
                            title = stringResource(R.string.search_idle_title),
                            message = stringResource(R.string.search_idle_message),
                            focusable = false,
                        )
                    } else {
                        SearchIdleContent(
                            recents = recents,
                            trending = trending,
                            onRecent = {
                                viewModel.onQueryChange(it)
                                runCatching { fieldFocus.requestFocus() }
                            },
                            onClearRecents = viewModel::clearRecents,
                            onOpenTitle = onOpenTitle,
                            onInfoTitle = { hit -> infoToast = titleInfo(hit.title, hit.year) },
                        )
                    }
                    is SearchUiState.Searching -> TvLoadingState()
                    is SearchUiState.NoResults -> TvEmptyState(
                        title = stringResource(R.string.search_no_results_title, s.query),
                        message = stringResource(R.string.search_no_results_message),
                        focusable = false,
                    )
                    is SearchUiState.Error -> TvErrorState(message = stringResource(R.string.search_error), onRetry = viewModel::retry)
                    is SearchUiState.Results -> SearchResultsList(
                        sections = s.sections,
                        extras = extras,
                        onPlayChannel = playChannel,
                        onOpenTitle = openTitle,
                        onFavourite = viewModel::toggleFavourite,
                        onInfoChannel = { hit, playlistName ->
                            infoToast = context.getString(R.string.search_toast_info_live, hit.name, hit.groupName, playlistName)
                        },
                        onInfoTitle = { hit, playlistName ->
                            infoToast = context.getString(R.string.search_toast_info_title, titleInfo(hit.title, hit.year), playlistName)
                        },
                    )
                }
            }
            SearchKeyHints(modifier = Modifier.padding(horizontal = UiTokens.OverscanHorizontal, vertical = 6.dp))
        }
        toast?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = UiTokens.Background,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 40.dp)
                    .widthIn(max = 640.dp)
                    .background(UiTokens.OnBackground, RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private const val TOAST_MILLIS = 2_500L

private fun titleInfo(title: String, year: Int?): String =
    if (year != null) "$title ($year)" else title

private fun SearchSection.hitCount(): Int = when (this) {
    is SearchSection.Live -> groups.sumOf { it.hits.size }
    is SearchSection.Titles -> groups.sumOf { it.hits.size }
}

/**
 * Search field styled after the mockup (rounded surface, magnifier, bold query text, accent caret,
 * white focus ring). Same IME wiring and content description as the shared TV text field.
 */
@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TvDensity.CardShape
    val queryStyle = MaterialTheme.typography.titleLarge.copy(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        color = UiTokens.OnBackground,
    )
    val muted = UiTokens.OnSurfaceMuted
    Row(
        modifier = modifier
            .height(44.dp)
            .background(UiTokens.Surface, shape)
            .border(
                BorderStroke(
                    if (focused) UiTokens.FocusBorderWidth else 0.dp,
                    if (focused) UiTokens.FocusBorder else Color.Transparent,
                ),
                shape,
            )
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(modifier = Modifier.size(17.dp)) {
            val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
            drawCircle(
                color = muted,
                radius = size.minDimension * 0.29f,
                center = Offset(size.width * 0.46f, size.height * 0.46f),
                style = stroke,
            )
            drawLine(
                color = muted,
                start = Offset(size.width * 0.67f, size.height * 0.67f),
                end = Offset(size.width * 0.83f, size.height * 0.83f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round,
            )
        }
        Spacer(modifier = Modifier.size(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .semantics { contentDescription = label },
            textStyle = queryStyle,
            singleLine = true,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interaction,
            cursorBrush = SolidColor(UiTokens.Accent),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp),
                            color = muted,
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun SearchResultsList(
    sections: List<SearchSection>,
    extras: Map<String, LiveHitExtra>,
    onPlayChannel: (LiveHit) -> Unit,
    onOpenTitle: (VodHit) -> Unit,
    onFavourite: (LiveHit) -> Unit,
    onInfoChannel: (LiveHit, playlistName: String) -> Unit,
    onInfoTitle: (VodHit, playlistName: String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = UiTokens.SpaceXl),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        for (section in sections) {
            item(key = "section:${section.kind}") {
                TvRowHeading(
                    text = stringResource(R.string.search_section_with_count, sectionTitle(section.kind), section.hitCount()),
                    large = true,
                )
            }
            when (section) {
                is SearchSection.Live -> items(section.groups, key = { "live:${it.playlist.id}" }) { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                        TvRowHeading(group.playlist.name, color = UiTokens.OnSurfaceMuted)
                        TvCardRow {
                            items(group.hits, key = { "${it.playlistId}:${it.ordinal}" }) { hit ->
                                val extra = extras[hit.extraKey()]
                                val now = extra?.nowPlaying
                                TvChannelCard(
                                    name = hit.name,
                                    subtitle = if (now != null) stringResource(R.string.search_now_playing, now) else hit.groupName,
                                    logo = hit.logo,
                                    onClick = { onPlayChannel(hit) },
                                    modifier = Modifier.onResultKeys(
                                        onMenu = { onFavourite(hit) },
                                        onInfo = { onInfoChannel(hit, group.playlist.name) },
                                    ),
                                    catchup = extra?.catchup == true,
                                    favourite = extra?.favourite == true,
                                )
                            }
                        }
                    }
                }
                is SearchSection.Titles -> items(section.groups, key = { "${section.kind}:${it.playlist.id}" }) { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                        TvRowHeading(group.playlist.name, color = UiTokens.OnSurfaceMuted)
                        TvCardRow {
                            items(group.hits, key = { it.titleKey }) { hit ->
                                TvPosterCard(
                                    title = hit.title,
                                    subtitle = hit.year?.toString(),
                                    posterUrl = hit.posterUrl,
                                    onClick = { onOpenTitle(hit) },
                                    modifier = Modifier.onResultKeys(onMenu = null, onInfo = { onInfoTitle(hit, group.playlist.name) }),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Idle state: recent searches (with Clear) and the Trending now poster row. */
@Composable
private fun SearchIdleContent(
    recents: List<String>,
    trending: List<VodHit>,
    onRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onOpenTitle: (VodHit) -> Unit,
    onInfoTitle: (VodHit) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = UiTokens.SpaceXl),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        if (recents.isNotEmpty()) {
            item(key = "idle:recents") {
                Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                    TvRowHeading(stringResource(R.string.search_recent_title), large = true)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = UiTokens.OverscanHorizontal, vertical = UiTokens.SpaceS),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(recents, key = { "recent:$it" }) { text ->
                            SearchChip(label = text, onClick = { onRecent(text) })
                        }
                        item(key = "recent:clear") {
                            SearchChip(
                                label = stringResource(R.string.search_recent_clear),
                                description = stringResource(R.string.search_recent_clear_description),
                                muted = true,
                                onClick = onClearRecents,
                            )
                        }
                    }
                }
            }
        }
        if (trending.isNotEmpty()) {
            item(key = "idle:trending") {
                Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                    TvRowHeading(stringResource(R.string.search_trending_title), large = true)
                    TvCardRow {
                        items(trending, key = { "trending:${it.playlistId}:${it.titleKey}" }) { hit ->
                            TvPosterCard(
                                title = hit.title,
                                subtitle = hit.year?.toString(),
                                posterUrl = hit.posterUrl,
                                onClick = { onOpenTitle(hit) },
                                modifier = Modifier.onResultKeys(onMenu = null, onInfo = { onInfoTitle(hit) }),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A focusable pill (recent search or Clear). */
@Composable
private fun SearchChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, description: String = label, muted: Boolean = false) {
    val shape = RoundedCornerShape(17.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp).semantics { contentDescription = description },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = UiTokens.Surface,
            contentColor = if (muted) UiTokens.OnSurfaceMuted else UiTokens.OnBackground,
            focusedContainerColor = UiTokens.SurfaceFocused,
            focusedContentColor = UiTokens.OnBackground,
            pressedContainerColor = UiTokens.SurfaceFocused,
            pressedContentColor = UiTokens.OnBackground,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = UiTokens.FocusScale),
        border = ClickableSurfaceDefaults.border(focusedBorder = TvDimens.FocusBorder),
    ) {
        Box(modifier = Modifier.padding(horizontal = 14.dp).height(34.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Footer: OK Open, Menu Favourite, Info Details, Back Clear / Exit. */
@Composable
private fun SearchKeyHints(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        KeyHint(stringResource(R.string.search_hint_key_ok), stringResource(R.string.search_hint_open))
        KeyHint(stringResource(R.string.search_hint_key_menu), stringResource(R.string.search_hint_favourite))
        KeyHint(stringResource(R.string.search_hint_key_info), stringResource(R.string.search_hint_details))
        KeyHint(stringResource(R.string.search_hint_key_back), stringResource(R.string.search_hint_clear_exit))
    }
}

@Composable
private fun KeyHint(key: String, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text = key, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = UiTokens.OnBackground)
        Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = UiTokens.OnSurfaceMuted)
    }
}

@Composable
internal fun sectionTitle(kind: SearchSectionKind): String = stringResource(
    when (kind) {
        SearchSectionKind.LIVE -> R.string.search_section_live
        SearchSectionKind.MOVIES -> R.string.search_section_movies
        SearchSectionKind.SERIES -> R.string.search_section_series
    },
)
