package app.playlistplayer.ui.mobile.vod

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.Alignment
import app.playlistplayer.feature.vod.SeriesResume
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.playlistplayer.R
import app.playlistplayer.feature.vod.EpisodeKey
import app.playlistplayer.feature.vod.EpisodeRow
import app.playlistplayer.feature.vod.PlaybackRequest
import app.playlistplayer.feature.vod.SeriesUiState
import app.playlistplayer.feature.vod.SeriesViewModel
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.mobile.MobileDimens
import app.playlistplayer.ui.mobile.MobileError
import app.playlistplayer.ui.mobile.MobileLoading
import app.playlistplayer.ui.mobile.MobileUiState
import kotlinx.coroutines.launch
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.common.languageLabel
import app.playlistplayer.ui.common.qualityLabel

object MobileSeriesTags {
    const val SEASONS = "mobile.series.seasons"
    const val EPISODES = "mobile.series.episodes"
    const val PLAY = "mobile.series.play"
    const val START_OVER = "mobile.series.startover"
    const val MARK_WATCHED = "mobile.series.markwatched"
    fun episode(key: EpisodeKey) = "mobile.series.episode.${key.season}.${key.episode}"
}

/**
 * Series on phone (R16) over [SeriesViewModel]: header ("year · genre · N seasons"), Resume / Play,
 * Start over, favourite, mark watched, filter chips, the source "Versions" sheet, season tabs and
 * the episode list. Tapping an episode (or its play button) plays it with the sticky version; an
 * episode with several sources offers its own versions sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileSeriesScreen(viewModel: SeriesViewModel, onPlay: (PlaybackRequest) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var versionsOpen by remember { mutableStateOf(false) }
    var episodeVersions by remember { mutableStateOf<EpisodeKey?>(null) }
    val target by viewModel.resumeTarget.collectAsStateWithLifecycle()

    MobileUiState(state = MobileVodStates.series(state, stringResource(R.string.vod_title_not_found)), modifier = modifier) { s ->
        LazyColumn(
            modifier = modifier.fillMaxSize().testTag(MobileSeriesTags.EPISODES),
            contentPadding = PaddingValues(vertical = MobileDimens.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
        ) {
            item { SeriesHeader(s) }
            item {
                SeriesActions(
                    s = s,
                    target = target,
                    onPlayTarget = { t -> scope.launch { viewModel.playbackRequest(t.key, resume = t.resume)?.let(onPlay) } },
                    onStartOver = { scope.launch { viewModel.startOverRequest()?.let(onPlay) } },
                    onMarkWatched = { t -> viewModel.toggleWatched(t.key) },
                    onToggleFavourite = viewModel::toggleFavourite,
                    onVersions = { versionsOpen = true },
                )
            }
            s.playError?.let { error -> item { PlayErrorText(error) } }
            item { MobileChipRow(stringResource(R.string.vod_filter_language), s.languageChips, { languageLabel(it) }, viewModel::selectLanguage) }
            item { MobileChipRow(stringResource(R.string.vod_filter_quality), s.qualityChips, { qualityLabel(it) }, viewModel::selectQuality) }
            when {
                s.loading && s.episodes.isEmpty() -> item { MobileLoading(Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget * 3)) }
                s.episodesFailed -> item {
                    MobileError(
                        message = stringResource(R.string.vod_episodes_failed),
                        onRetry = if (s.episodesRetryable) viewModel::retry else null,
                        modifier = Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget * 4),
                    )
                }
                else -> {
                    if (s.failedSources > 0) {
                        item {
                            Row(modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding), horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                                Text(stringResource(R.string.vod_sources_failed, s.failedSources), color = UiTokens.Warning, modifier = Modifier.weight(1f))
                                TextButton(onClick = viewModel::retry) { Text(stringResource(R.string.vod_retry)) }
                            }
                        }
                    }
                    if (s.seasons.isNotEmpty()) {
                        item {
                            val selectedIndex = s.seasons.indexOfFirst { it.selected }.coerceAtLeast(0)
                            PrimaryScrollableTabRow(selectedTabIndex = selectedIndex, modifier = Modifier.testTag(MobileSeriesTags.SEASONS)) {
                                s.seasons.forEach { season ->
                                    Tab(
                                        selected = season.selected,
                                        onClick = { viewModel.selectSeason(season.number) },
                                        text = { Text(seasonLabel(season.name, season.number)) },
                                    )
                                }
                            }
                        }
                    }
                    items(s.episodes, key = { "e:${it.key.season}:${it.key.episode}" }) { row ->
                        EpisodeItem(
                            row = row,
                            onPlay = { scope.launch { viewModel.playbackRequest(row.key)?.let(onPlay) } },
                            onVersions = { episodeVersions = row.key },
                            onToggleWatched = { viewModel.toggleWatched(row.key) },
                            onResetProgress = { viewModel.resetProgress(row.key) },
                        )
                    }
                }
            }
        }
        if (versionsOpen) {
            OptionsSheet(
                title = stringResource(R.string.vod_versions),
                options = s.versions.map { it.toSheetOption() },
                onPick = viewModel::selectVersion,
                onDismiss = { versionsOpen = false },
            )
        }
        episodeVersions?.let { key ->
            // The row can vanish after a season switch or refresh; the sheet then simply closes.
            val row = s.episodes.firstOrNull { it.key == key }
            if (row != null) {
                OptionsSheet(
                    title = stringResource(R.string.mobile_episode_versions, key.episode),
                    options = row.versions.map { it.toSheetOption() },
                    onPick = { id -> scope.launch { viewModel.playbackRequest(key, versionId = id)?.let(onPlay) } },
                    onDismiss = { episodeVersions = null },
                )
            }
        }
    }
}

@Composable
private fun seasonLabel(name: String?, number: Int): String {
    val specials = stringResource(R.string.vod_specials)
    val season = stringResource(R.string.vod_season, number)
    return MobileVodStates.seasonLabel(name, number, specials) { season }
}

@Composable
private fun SeriesHeader(s: SeriesUiState) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = MobileDimens.ScreenPadding), horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM)) {
        Poster(url = s.posterUrl, width = MobileDimens.DetailPosterWidth)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(s.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            val meta = seriesHeaderLine(s.year, s.genre, MobileVodMeta.seasonCount(s.seasons))
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = UiTokens.OnSurfaceMuted)
            s.plot?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun EpisodeItem(row: EpisodeRow, onPlay: () -> Unit, onVersions: () -> Unit, onToggleWatched: () -> Unit, onResetProgress: () -> Unit) {
    val version = row.versions.firstOrNull { it.id == row.selectedVersionId }
    val headline = stringResource(R.string.vod_episode, row.key.episode) + (row.title?.let { "  ·  $it" } ?: "")
    val supporting = listOfNotNull(
        version?.let { languageLabel(it.language) },
        version?.quality?.badge(),
        row.durationSecs?.let { stringResource(R.string.vod_minutes, (it / 60).toInt()) },
        when {
            row.watched -> stringResource(R.string.vod_watched)
            row.progressFraction != null -> "${(row.progressFraction * 100).toInt()}%"
            else -> null
        },
    ).joinToString("  ·  ")
    val versionsDescription = stringResource(R.string.mobile_episode_versions, row.key.episode)
    val playDescription = stringResource(R.string.p3_episode_play, row.key.episode)
    ListItem(
        headlineContent = { Text(headline, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(supporting, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val fraction = row.progressFraction
                if (fraction != null && !row.watched) {
                    LinearProgressIndicator(progress = { fraction.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = UiTokens.SpaceXs))
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (row.versions.size > 1) {
                    TextButton(
                        onClick = onVersions,
                        modifier = Modifier
                            .sizeIn(minWidth = MobileDimens.MinTouchTarget, minHeight = MobileDimens.MinTouchTarget)
                            .semantics { contentDescription = versionsDescription },
                    ) { Text(row.versions.size.toString() + " ▾") }
                }
                TextButton(
                    onClick = onPlay,
                    modifier = Modifier
                        .sizeIn(minWidth = MobileDimens.MinTouchTarget, minHeight = MobileDimens.MinTouchTarget)
                        .semantics { contentDescription = playDescription },
                ) { Text("▶") }
                EpisodeMenu(row, onToggleWatched, onResetProgress)
            }
        },
        modifier = Modifier
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.vod_play), onClick = onPlay)
            .testTag(MobileSeriesTags.episode(row.key)),
    )
}

/** Per-episode "⋯" menu: mark watched / unwatched, and reset the saved position of an unfinished one. */
@Composable
private fun EpisodeMenu(row: EpisodeRow, onToggleWatched: () -> Unit, onResetProgress: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val description = stringResource(R.string.p3_episode_actions, row.key.episode)
    Box {
        TextButton(
            onClick = { open = true },
            modifier = Modifier
                .sizeIn(minWidth = MobileDimens.MinTouchTarget, minHeight = MobileDimens.MinTouchTarget)
                .semantics { contentDescription = description },
        ) { Text("⋯") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (row.watched) R.string.p3_episode_mark_unwatched else R.string.p3_episode_mark_watched)) },
                onClick = {
                    open = false
                    onToggleWatched()
                },
            )
            if (!row.watched && row.progressFraction != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.p3_episode_reset_progress)) },
                    onClick = {
                        open = false
                        onResetProgress()
                    },
                )
            }
        }
    }
}

/**
 * Main actions of a show: Resume / Play of the target episode (the one in progress, else the next
 * unwatched), Start over from the first episode, favourite, mark the target watched, and Versions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesActions(
    s: SeriesUiState,
    target: SeriesResume.Target?,
    onPlayTarget: (SeriesResume.Target) -> Unit,
    onStartOver: () -> Unit,
    onMarkWatched: (SeriesResume.Target) -> Unit,
    onToggleFavourite: () -> Unit,
    onVersions: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        if (target != null) {
            val season = target.key.season
            val episode = target.key.episode
            Button(
                onClick = { onPlayTarget(target) },
                modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileSeriesTags.PLAY),
            ) {
                Text(stringResource(if (target.resume) R.string.p3_series_resume_episode else R.string.p3_series_play_episode, season, episode))
            }
            if (target.startOverUseful) {
                OutlinedButton(
                    onClick = onStartOver,
                    modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileSeriesTags.START_OVER),
                ) { Text(stringResource(R.string.vod_start_over)) }
            }
        }
        FavouriteButton(s.isFavourite, onToggleFavourite)
        if (target != null) {
            OutlinedButton(
                onClick = { onMarkWatched(target) },
                modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileSeriesTags.MARK_WATCHED),
            ) { Text(stringResource(R.string.p3_series_mark_watched, target.key.season, target.key.episode)) }
        }
        if (s.versions.size > 1) {
            OutlinedButton(onClick = onVersions, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.mobile_versions_button, s.versions.size))
            }
        }
    }
}
