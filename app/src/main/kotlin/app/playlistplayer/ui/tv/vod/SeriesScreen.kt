package app.playlistplayer.ui.tv.vod

import app.playlistplayer.ui.tv.components.onMenuKey
import app.playlistplayer.ui.tv.components.TvMenuAction
import app.playlistplayer.ui.tv.components.TvActionMenu
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.feature.vod.EpisodeRow
import app.playlistplayer.feature.vod.EpisodeKey
import app.playlistplayer.feature.vod.PlaybackRequest
import app.playlistplayer.feature.vod.SeriesUiState
import app.playlistplayer.feature.vod.SeriesViewModel
import kotlinx.coroutines.launch
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.common.languageLabel
import app.playlistplayer.ui.common.UiTokens

/** Series detail: season tabs, then the episode list; versions per series source. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SeriesScreen(viewModel: SeriesViewModel, onPlay: (PlaybackRequest) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    SeriesContent(
        state = state,
        onFavourite = viewModel::toggleFavourite,
        onLanguage = viewModel::selectLanguage,
        onQuality = viewModel::selectQuality,
        onVersion = viewModel::selectVersion,
        onSeason = viewModel::selectSeason,
        onRetry = viewModel::retry,
        onEpisode = { key -> scope.launch { viewModel.playbackRequest(key)?.let(onPlay) } },
        onToggleWatched = viewModel::toggleWatched,
        onResetProgress = viewModel::resetProgress,
        modifier = modifier,
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SeriesContent(
    state: SeriesUiState,
    onFavourite: () -> Unit,
    onLanguage: (String) -> Unit,
    onQuality: (String) -> Unit,
    onVersion: (String) -> Unit,
    onSeason: (Int) -> Unit,
    onRetry: () -> Unit,
    onEpisode: (EpisodeKey) -> Unit,
    modifier: Modifier = Modifier,
    onToggleWatched: (EpisodeKey) -> Unit = {},
    onResetProgress: (EpisodeKey) -> Unit = {},
) {
    if (state.notFound) {
        CenteredMessage(stringResource(R.string.vod_title_not_found), modifier)
        return
    }
    // Menu on an episode: mark it watched or unwatched, or reset a started one.
    var menuFor by remember { mutableStateOf<EpisodeRow?>(null) }
    Box(modifier = modifier.fillMaxSize()) {
        Backdrop(state.backdropUrl)
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
        DetailPoster(state.posterUrl, state.title)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = state.title, color = DetailTextColor, style = detailTitleStyle())
                    Text(text = listOfNotNull(state.year?.toString(), state.genre).joinToString("  ·  "), color = UiTokens.OnSurfaceMuted, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp))
                    state.plot?.let { Text(text = it, color = DetailBodyColor(), style = detailBodyStyle(), maxLines = 4, overflow = TextOverflow.Ellipsis) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        LibraryPill(
                            label = stringResource(if (state.isFavourite) R.string.vod_favourite_remove else R.string.vod_favourite_add),
                            onClick = onFavourite,
                        )
                        VersionsAndFilters(
                            state.languageChips, state.qualityChips, state.versions, state.loading,
                            onLanguage, onQuality, onVersion,
                        )
                    }
                }
            }
            state.playError?.let { error -> item { Text(text = playErrorText(error), color = MaterialTheme.colorScheme.error) } }
            when {
                state.loading && state.episodes.isEmpty() -> item { Text(stringResource(R.string.vod_loading)) }
                state.episodesFailed -> item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.vod_episodes_failed))
                        if (state.episodesRetryable) LibraryPill(label = stringResource(R.string.vod_retry), onClick = onRetry, primary = true)
                    }
                }
                else -> {
                    if (state.failedSources > 0) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.vod_sources_failed, state.failedSources))
                                LibraryPill(label = stringResource(R.string.vod_retry), onClick = onRetry)
                            }
                        }
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp)) {
                            items(state.seasons, key = { it.number }) { season ->
                                LibraryChip(
                                    selected = season.selected,
                                    onClick = { onSeason(season.number) },
                                    label = season.name ?: if (season.number == 0) {
                                        stringResource(R.string.vod_specials)
                                    } else {
                                        stringResource(R.string.vod_season, season.number)
                                    },
                                )
                            }
                        }
                    }
                    // Mockup: episodes are a row of tiles under the season chips.
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                            items(state.episodes, key = { "e:${it.key.season}:${it.key.episode}" }) { row ->
                                EpisodeTile(row, onClick = { onEpisode(row.key) }, onMenu = { menuFor = row })
                            }
                        }
                    }
                }
            }
        }
        }
    }
    menuFor?.let { row ->
        val toggleLabel = stringResource(if (row.watched) R.string.vod_mark_unwatched else R.string.vod_mark_watched)
        val resetLabel = stringResource(R.string.vod_reset_progress)
        val actions = buildList {
            add(TvMenuAction(toggleLabel) { onToggleWatched(row.key) })
            if (!row.watched && row.progressFraction != null) add(TvMenuAction(resetLabel) { onResetProgress(row.key) })
        }
        TvActionMenu(
            title = stringResource(R.string.vod_episode, row.key.episode) + (row.title?.let { "  ·  $it" } ?: ""),
            actions = actions,
            onDismiss = { menuFor = null },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeTile(row: EpisodeRow, onClick: () -> Unit, onMenu: () -> Unit) {
    val version = row.versions.firstOrNull { it.id == row.selectedVersionId }
    val shape = RoundedCornerShape(7.dp)
    val meta = listOfNotNull(
        version?.let { languageLabel(it.language) },
        version?.quality?.badge(),
        row.durationSecs?.let { stringResource(R.string.vod_minutes, (it / 60).toInt()) },
        when {
            row.watched -> stringResource(R.string.vod_watched)
            row.progressFraction != null -> "${(row.progressFraction * 100).toInt()}%"
            else -> null
        },
    ).joinToString("  ·  ")
    Surface(
        onClick = onClick,
        modifier = Modifier.width(EPISODE_TILE_WIDTH).height(EPISODE_TILE_HEIGHT).onMenuKey(onMenu),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = UiTokens.SurfaceVariant,
            contentColor = UiTokens.OnBackground,
            focusedContainerColor = UiTokens.Accent,
            focusedContentColor = UiTokens.OnAccent,
            pressedContainerColor = UiTokens.Accent,
            pressedContentColor = UiTokens.OnAccent,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(border = BorderStroke(3.dp, UiTokens.FocusBorder), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = UiTokens.FocusScale),
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 5.dp)) {
            Text(
                text = stringResource(R.string.vod_episode_number, row.key.episode),
                style = libraryHeadingStyle(16.sp).copy(fontWeight = FontWeight.Bold),
                color = UiTokens.OnBackground.copy(alpha = 0.4f),
                modifier = Modifier.align(Alignment.TopStart),
            )
            Column(modifier = Modifier.align(Alignment.BottomStart).padding(bottom = if (row.progressFraction != null && !row.watched) 3.dp else 0.dp)) {
                Text(
                    text = row.title ?: stringResource(R.string.vod_episode, row.key.episode),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotEmpty()) {
                    Text(text = meta, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val progress = row.progressFraction
            if (progress != null && !row.watched) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(UiTokens.OnBackground.copy(alpha = 0.25f))) {
                    Box(modifier = Modifier.fillMaxWidth(progress.toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(UiTokens.OnBackground))
                }
            }
        }
    }
}

private val EPISODE_TILE_WIDTH = 125.dp
private val EPISODE_TILE_HEIGHT = 72.dp
