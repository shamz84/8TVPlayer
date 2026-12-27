package app.playlistplayer.ui.mobile.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.playlistplayer.R
import app.playlistplayer.feature.vod.VodCard
import app.playlistplayer.feature.vod.VodProgressMath
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.badge
import app.playlistplayer.ui.mobile.MobileDimens

private val OverlayShape = RoundedCornerShape(4.dp)
private val OverlayBackground = Color(0xCC000000)

/**
 * A library poster card with the mockup's states: favourite heart, "Trending" tag, Watched check,
 * a progress bar, and a subtitle "year · genre · N min · N versions" (missing parts omitted).
 * [subtitle] replaces that line (Continue watching shows the episode). [trending] marks cards of
 * the Trending row.
 */
@Composable
internal fun LibraryPosterCard(
    card: VodCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trending: Boolean = false,
) {
    val minutes = card.durationMinutes?.let { stringResource(R.string.vod_minutes, it) }
    val versions = if (card.versionCount > 1) stringResource(R.string.vod_versions_count, card.versionCount) else null
    val line = subtitle ?: MobileVodMeta.cardSubtitle(card, minutes, versions)
    val showTrending = MobileVodMeta.showTrendingTag(trending, card)
    val progress = MobileVodMeta.progressBar(card)
    val favouriteText = stringResource(R.string.p3_card_favourite)
    val watchedText = stringResource(R.string.p3_card_watched)
    val trendingText = stringResource(R.string.p3_card_trending)
    val progressText = progress?.let { stringResource(R.string.home_progress_description, VodProgressMath.percent(it)) }
    val description = MobileVodMeta.join(
        listOf(
            card.title,
            subtitle,
            card.bestQuality?.badge(),
            line.takeIf { subtitle == null },
            if (card.favourite) favouriteText else null,
            if (card.watched) watchedText else null,
            if (showTrending) trendingText else null,
            progressText,
        ),
        separator = ", ",
    )
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = UiTokens.Surface),
        modifier = modifier
            .width(MobileDimens.PosterWidth)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Box {
            Poster(url = card.posterUrl, width = MobileDimens.PosterWidth, badge = card.bestQuality?.badge())
            // Overlays are decorative: the card's merged description already names each state.
            if (card.favourite) {
                OverlayPill("♥", Modifier.align(Alignment.TopStart), color = UiTokens.Accent)
            }
            if (card.watched) {
                OverlayPill("✓", Modifier.align(Alignment.BottomEnd))
            }
            if (showTrending) {
                OverlayPill(trendingText, Modifier.align(Alignment.BottomStart).padding(bottom = if (progress != null) 4.dp else 0.dp))
            }
            if (progress != null) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(UiTokens.SurfaceVariant)) {
                    Box(modifier = Modifier.fillMaxWidth(progress).height(4.dp).background(UiTokens.Accent))
                }
            }
        }
        Column(modifier = Modifier.padding(UiTokens.SpaceS)) {
            Text(card.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            line?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun OverlayPill(text: String, modifier: Modifier, color: Color = Color.White) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .padding(4.dp)
            .background(OverlayBackground, OverlayShape)
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .clearAndSetSemantics { },
    )
}

/** "year · genre · N seasons" header line of a show (parts omitted when unknown). */
@Composable
internal fun seriesHeaderLine(year: Int?, genre: String?, seasonCount: Int): String = MobileVodMeta.join(
    listOf(
        year?.toString(),
        genre,
        if (seasonCount > 0) quantityString(R.plurals.p3_seasons, seasonCount) else null,
    ),
    separator = "  ·  ",
)

/** "1 season" / "3 seasons": a plural resource formatted with its own count. */
@Composable
internal fun quantityString(@androidx.annotation.PluralsRes id: Int, count: Int): String =
    LocalContext.current.resources.getQuantityString(id, count, count)
