package app.playlistplayer.ui.tv.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.theme.TvDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.feature.vod.PlayError
import app.playlistplayer.feature.vod.PlaybackRequest
import app.playlistplayer.feature.vod.TitleDetailUiState
import app.playlistplayer.feature.vod.TitleDetailViewModel
import app.playlistplayer.feature.vod.VersionRow
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.common.formatClock
import app.playlistplayer.ui.common.languageLabel

/** Movie detail: backdrop, plot, Play / Resume, favourite and a versions panel. */
@Composable
fun TitleDetailScreen(viewModel: TitleDetailViewModel, onPlay: (PlaybackRequest) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    TitleDetailContent(
        state = state,
        onPlay = { resume -> scope.launch { viewModel.playbackRequest(resume)?.let(onPlay) } },
        onFavourite = viewModel::toggleFavourite,
        onRetryDetails = viewModel::retryDetails,
        onLanguage = viewModel::selectLanguage,
        onQuality = viewModel::selectQuality,
        onVersion = viewModel::selectVersion,
        onToggleWatched = viewModel::toggleWatched,
        modifier = modifier,
    )
}

@Composable
internal fun TitleDetailContent(
    state: TitleDetailUiState,
    onPlay: (Boolean) -> Unit,
    onFavourite: () -> Unit,
    onRetryDetails: () -> Unit,
    onLanguage: (String) -> Unit,
    onQuality: (String) -> Unit,
    onVersion: (String) -> Unit,
    modifier: Modifier = Modifier,
    onToggleWatched: () -> Unit = {},
) {
    when {
        state.loading -> CenteredMessage(stringResource(R.string.vod_loading), modifier)
        state.notFound -> CenteredMessage(stringResource(R.string.vod_title_not_found), modifier)
        else -> Box(modifier = modifier.fillMaxSize()) {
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
                        Text(
                            text = listOfNotNull(
                                state.year?.toString(),
                                state.genre,
                                state.durationSecs?.let { stringResource(R.string.vod_minutes, (it / 60).toInt()) },
                                state.rating?.let { String.format(java.util.Locale.ROOT, "%.1f", it) },
                                if (state.watched) stringResource(R.string.vod_watched) else null,
                            ).joinToString("  ·  "),
                            color = UiTokens.OnSurfaceMuted,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        )
                        when {
                            state.plot != null -> Text(text = state.plot.orEmpty(), color = DetailBodyColor(), style = detailBodyStyle(), maxLines = 5, overflow = TextOverflow.Ellipsis)
                            state.detailsFailed -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(stringResource(R.string.vod_details_failed), color = DetailTextColor)
                                LibraryPill(label = stringResource(R.string.vod_retry), onClick = onRetryDetails)
                            }
                        }
                        state.cast?.let { Text(text = it, color = UiTokens.OnSurfaceMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        if (state.resumePositionMs != null) {
                            LibraryPill(
                                label = stringResource(R.string.vod_resume) + "  " + formatClock(state.resumePositionMs),
                                onClick = { onPlay(true) },
                                primary = true,
                            )
                            LibraryPill(label = stringResource(R.string.vod_start_over), onClick = { onPlay(false) })
                        } else {
                            LibraryPill(label = stringResource(R.string.vod_play), onClick = { onPlay(false) }, primary = true)
                        }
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
                item {
                    // Marks the movie watched by hand (it leaves Continue watching), or clears that again.
                    LibraryPill(
                        label = stringResource(if (state.watched) R.string.vod_mark_unwatched else R.string.vod_mark_watched),
                        onClick = onToggleWatched,
                    )
                }
                state.versions.firstOrNull { it.id == state.selectedVersionId }?.let { selected ->
                    item {
                        Text(
                            text = stringResource(R.string.vod_selected_version, selected.label),
                            color = UiTokens.OnSurfaceMuted,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                state.playError?.let { error ->
                    item { Text(text = playErrorText(error), color = MaterialTheme.colorScheme.error) }
                }
            }
            }
        }
    }
}

internal val DetailTextColor = Color.White
internal val DetailBackdropScrim = listOf(Color(0xF0000000), Color(0xE0000000), Color(0xD4000000))

/** Mockup details layout: gradient panel on the left, backdrop (when there is one) under a dark scrim. */
@Composable
internal fun Backdrop(url: String?) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(UiTokens.SurfaceVariant, UiTokens.Background))))
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(DetailBackdropScrim),
                ),
            )
        }
    }
}

/** Poster column of the detail screens; a faint title watermark stands in when there is no poster. */
@Composable
internal fun DetailPoster(url: String?, title: String) {
    Box(
        modifier = Modifier
            .width(DETAIL_POSTER_WIDTH)
            .aspectRatio(2f / 3f)
            .clip(TvDensity.CardShape)
            .background(UiTokens.Surface),
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                text = title,
                style = libraryHeadingStyle(24.sp).copy(fontWeight = FontWeight.Bold),
                color = UiTokens.OnBackground.copy(alpha = 0.22f),
                modifier = Modifier.padding(14.dp),
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val DETAIL_POSTER_WIDTH = 150.dp

@Composable
internal fun detailTitleStyle() = libraryHeadingStyle(34.sp).copy(lineHeight = 36.sp, letterSpacing = (-0.03).em)

@Composable
internal fun detailBodyStyle() = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp, lineHeight = 20.sp)

@Composable
internal fun DetailBodyColor() = UiTokens.OnBackground.copy(alpha = 0.85f)

@Composable
internal fun VersionListItem(row: VersionRow, onClick: () -> Unit) {
    ListItem(
        selected = row.isSelected,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        headlineContent = { Text(text = row.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                text = listOfNotNull(
                    languageLabel(row.language),
                    row.quality.badge(),
                    if (row.hdr) "HDR" else null,
                    if (row.isDefault) stringResource(R.string.vod_version_default) else null,
                ).joinToString("  ·  "),
            )
        },
    )
}

@Composable
internal fun playErrorText(error: PlayError): String = when (error) {
    PlayError.NO_ACCOUNT -> stringResource(R.string.vod_no_account)
    PlayError.INVALID_STREAM -> stringResource(R.string.vod_invalid_stream)
}
