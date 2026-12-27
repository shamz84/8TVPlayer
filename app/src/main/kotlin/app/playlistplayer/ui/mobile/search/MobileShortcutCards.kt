package app.playlistplayer.ui.mobile.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.playlistplayer.R
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.mobile.MobileDimens
import app.playlistplayer.ui.mobile.livetv.ChannelArt
import app.playlistplayer.ui.mobile.livetv.ThinProgress
import app.playlistplayer.ui.mobile.vod.Poster

// Touch cards shared by the phone search and home screens.

internal val MOBILE_CHANNEL_CARD_WIDTH = 200.dp

@Composable
internal fun MobileRowHeading(text: String, modifier: Modifier = Modifier, large: Boolean = false) {
    Text(
        text = text,
        style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
        color = UiTokens.OnBackground,
        modifier = modifier.padding(horizontal = MobileDimens.ScreenPadding).semantics { heading() },
    )
}

@Composable
internal fun MobileCardRow(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = MobileDimens.ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
        content = content,
    )
}

/**
 * A channel card (min 48 dp touch target): logo over the channel's gradient, name, the group /
 * playlist line, and (when known) what is on now, what is next and a progress bar (0..1).
 */
@Composable
internal fun MobileChannelCard(
    name: String,
    subtitle: String,
    logo: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    nowTitle: String? = null,
    nextTitle: String? = null,
    progress: Float? = null,
) {
    val nextLine = nextTitle?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.p1ph_card_next, it) }
    val nowLine = nowTitle?.takeIf { it.isNotBlank() }
    Card(
        onClick = onClick,
        modifier = modifier
            .width(MOBILE_CHANNEL_CARD_WIDTH)
            .sizeIn(minHeight = MobileDimens.MinTouchTarget)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(name, subtitle, nowLine, nextLine).joinToString(", ") },
        colors = CardDefaults.cardColors(containerColor = UiTokens.Surface),
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(80.dp)) {
                ChannelArt(name, logo, Modifier.fillMaxSize(), shape = RectangleShape)
                if (progress != null) {
                    ThinProgress(
                        fraction = progress,
                        modifier = Modifier.align(Alignment.BottomStart),
                        track = Color.Black.copy(alpha = 0.35f),
                        fill = Color.White,
                    )
                }
            }
            Column(modifier = Modifier.padding(UiTokens.SpaceS), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = nowLine ?: subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (nowLine != null) UiTokens.OnBackground else UiTokens.OnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = nextLine ?: if (nowLine != null) subtitle else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = UiTokens.OnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A poster card with title, optional secondary line and optional progress bar (0..1). */
@Composable
internal fun MobilePosterCard(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    description: String = listOfNotNull(title, subtitle).joinToString(", "),
) {
    Card(
        onClick = onClick,
        modifier = modifier.width(MobileDimens.PosterWidth).semantics(mergeDescendants = true) { contentDescription = description },
        colors = CardDefaults.cardColors(containerColor = UiTokens.Surface),
    ) {
        Column {
            Box {
                Poster(url = posterUrl, width = MobileDimens.PosterWidth)
                if (progress != null) {
                    Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(UiTokens.Surface)) {
                        Box(modifier = Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(UiTokens.Accent))
                    }
                }
            }
            Column(modifier = Modifier.padding(UiTokens.SpaceS)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                subtitle?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
