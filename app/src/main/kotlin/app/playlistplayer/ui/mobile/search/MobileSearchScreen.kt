package app.playlistplayer.ui.mobile.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.playlistplayer.R
import app.playlistplayer.feature.search.LiveHit
import app.playlistplayer.feature.search.SearchSection
import app.playlistplayer.feature.search.SearchSectionKind
import app.playlistplayer.feature.search.SearchUiState
import app.playlistplayer.feature.search.SearchViewModel
import app.playlistplayer.feature.search.VodHit
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.mobile.MobileDimens
import app.playlistplayer.ui.mobile.MobileEmpty
import app.playlistplayer.ui.mobile.MobileError
import app.playlistplayer.ui.mobile.MobileLoading
import app.playlistplayer.ui.mobile.vod.LibraryPosterCard
import app.playlistplayer.ui.mobile.vod.quantityString

object MobileSearchTags {
    const val FIELD = "mobile.search.field"
    const val RESULTS = "mobile.search.results"
    const val COUNT = "mobile.search.count"
}

/**
 * Phone global search (U11): the same [SearchViewModel] as TV. A query field with a clear
 * action, an "N results" line, then Live / Movies / TV Shows sections as one flat grid: results of
 * every playlist together, each labelled "· playlist name".
 */
@Composable
fun MobileSearchScreen(
    viewModel: SearchViewModel,
    onPlayChannel: (LiveHit) -> Unit,
    onOpenTitle: (VodHit) -> Unit,
    modifier: Modifier = Modifier,
    /** False when the shell's header hosts the search box (it then drives [SearchViewModel.onQueryChange]). */
    showQueryField: Boolean = true,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val clearLabel = stringResource(R.string.search_clear)
    Column(modifier = modifier.fillMaxSize()) {
        if (showQueryField) OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQueryChange,
            label = { Text(stringResource(R.string.search_field_label)) },
            placeholder = { Text(stringResource(R.string.search_field_placeholder)) },
            singleLine = true,
            trailingIcon = if (query.isNotEmpty()) {
                {
                    TextButton(
                        onClick = viewModel::clear,
                        modifier = Modifier
                            .sizeIn(minHeight = MobileDimens.MinTouchTarget, minWidth = MobileDimens.MinTouchTarget)
                            .semantics { contentDescription = clearLabel },
                    ) {
                        Text("✕")
                    }
                }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(MobileDimens.ScreenPadding)
                .testTag(MobileSearchTags.FIELD),
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when (val s = state) {
                SearchUiState.Idle -> MobileEmpty(
                    title = stringResource(R.string.search_idle_title),
                    message = stringResource(R.string.search_idle_message),
                )
                is SearchUiState.Searching -> MobileLoading()
                is SearchUiState.NoResults -> MobileEmpty(
                    title = stringResource(R.string.search_no_results_title, s.query),
                    message = stringResource(R.string.search_no_results_message),
                )
                is SearchUiState.Error -> MobileError(stringResource(R.string.search_error), onRetry = viewModel::retry)
                is SearchUiState.Results -> MobileResultsList(s.sections, onPlayChannel, onOpenTitle)
            }
        }
    }
}

@Composable
private fun MobileResultsList(sections: List<SearchSection>, onPlayChannel: (LiveHit) -> Unit, onOpenTitle: (VodHit) -> Unit) {
    val total = MobileSearchResults.count(sections)
    val fullWidth: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(MobileDimens.PosterWidth),
        modifier = Modifier.fillMaxSize().testTag(MobileSearchTags.RESULTS),
        contentPadding = PaddingValues(start = MobileDimens.ScreenPadding, end = MobileDimens.ScreenPadding, bottom = UiTokens.SpaceXl),
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
    ) {
        item(key = "count", span = fullWidth) {
            Text(
                text = quantityString(R.plurals.p3_search_results, total),
                style = MaterialTheme.typography.bodyMedium,
                color = UiTokens.OnSurfaceMuted,
                modifier = Modifier.testTag(MobileSearchTags.COUNT).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        for (section in sections) {
            item(key = "section:${section.kind}", span = fullWidth) {
                Text(
                    text = mobileSectionTitle(section.kind),
                    style = MaterialTheme.typography.titleLarge,
                    color = UiTokens.OnBackground,
                    modifier = Modifier.semantics { heading() },
                )
            }
            when (section) {
                is SearchSection.Live -> item(key = "live:row", span = fullWidth) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                        items(MobileSearchResults.live(section), key = { "${it.hit.playlistId}:${it.hit.ordinal}" }) { flat ->
                            MobileChannelCard(
                                name = flat.hit.name,
                                subtitle = MobileSearchResults.liveSubtitle(flat.hit.groupName, flat.playlistName),
                                logo = flat.hit.logo,
                                onClick = { onPlayChannel(flat.hit) },
                            )
                        }
                    }
                }
                is SearchSection.Titles -> items(
                    MobileSearchResults.titles(section),
                    key = { "${section.kind}:${it.hit.playlistId}:${it.hit.titleKey}" },
                ) { flat ->
                    with(MobileSearchResults) {
                        LibraryPosterCard(
                            card = flat.hit.toCard(),
                            onClick = { onOpenTitle(flat.hit) },
                            subtitle = titleSubtitle(flat.hit.year, flat.playlistName),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun mobileSectionTitle(kind: SearchSectionKind): String = stringResource(
    when (kind) {
        SearchSectionKind.LIVE -> R.string.search_section_live
        SearchSectionKind.MOVIES -> R.string.search_section_movies
        SearchSectionKind.SERIES -> R.string.search_section_series
    },
)
