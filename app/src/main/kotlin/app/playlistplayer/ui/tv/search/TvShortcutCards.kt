package app.playlistplayer.ui.tv.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.ui.common.UiTokens
import coil3.compose.AsyncImage
import android.view.KeyEvent as AndroidKeyEvent

// Focusable cards shared by the TV search and home screens.

internal val TV_CHANNEL_CARD_WIDTH = 170.dp
internal val TV_CHANNEL_CARD_HEIGHT = 100.dp
internal val TV_POSTER_CARD_WIDTH = 100.dp

/** Mockup tile radius: 16 px at 1080p = 8 dp. */
private val TileShape = RoundedCornerShape(8.dp)

private val TileFocusBorder = Border(
    border = BorderStroke(UiTokens.FocusBorderWidth, UiTokens.FocusBorder),
    shape = TileShape,
)

/** Bottom scrim that keeps tile text readable over any artwork. */
private val ScrimBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))

/** A section or row heading, inset for overscan. */
@Composable
internal fun TvRowHeading(
    text: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    color: Color = UiTokens.OnBackground,
) {
    Text(
        text = text,
        style = if (large) {
            MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        } else {
            MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
        },
        color = color,
        modifier = modifier.padding(horizontal = UiTokens.OverscanHorizontal).semantics { heading() },
    )
}

/** A horizontal row of cards with overscan-safe padding. */
@Composable
internal fun TvCardRow(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = UiTokens.OverscanHorizontal, vertical = UiTokens.SpaceS),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** A channel tile: logo (or initial), LIVE pill, name and a secondary line (group or playlist). */
@Composable
internal fun TvChannelCard(
    name: String,
    subtitle: String,
    logo: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    catchup: Boolean = false,
    favourite: Boolean = false,
) {
    val favouriteWord = stringResource(R.string.search_favourite_description)
    Card(
        onClick = onClick,
        modifier = modifier
            .width(TV_CHANNEL_CARD_WIDTH)
            .height(TV_CHANNEL_CARD_HEIGHT)
            .semantics(mergeDescendants = true) {
                contentDescription = if (favourite) "$name, $subtitle, $favouriteWord" else "$name, $subtitle"
            },
        shape = CardDefaults.shape(TileShape),
        colors = CardDefaults.colors(
            containerColor = UiTokens.SurfaceVariant,
            focusedContainerColor = UiTokens.SurfaceVariant,
        ),
        scale = CardDefaults.scale(focusedScale = UiTokens.FocusScale),
        border = CardDefaults.border(focusedBorder = TileFocusBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(UiTokens.SurfaceVariant, UiTokens.SurfaceFocused, UiTokens.SurfaceVariant))),
        ) {
            if (!logo.isNullOrBlank()) {
                AsyncImage(
                    model = logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.align(Alignment.Center).padding(bottom = 14.dp).size(44.dp),
                )
            } else {
                Text(
                    text = name.trim().take(1).uppercase(),
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center).padding(bottom = 14.dp).alpha(0.3f),
                )
            }
            Text(
                text = stringResource(if (catchup) R.string.search_badge_live_catchup else R.string.search_badge_live),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
                color = UiTokens.OnError,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(UiTokens.Error, RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
            if (favourite) {
                Text(
                    text = "\u2605",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            TileCaption(title = name, subtitle = subtitle, modifier = Modifier.align(Alignment.BottomStart))
        }
    }
}

/**
 * A movie / series poster with title, an optional secondary line and an optional progress bar
 * ([progress] in 0..1, Continue watching).
 */
@Composable
internal fun TvPosterCard(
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
        modifier = modifier.width(TV_POSTER_CARD_WIDTH).semantics(mergeDescendants = true) { contentDescription = description },
        shape = CardDefaults.shape(TileShape),
        colors = CardDefaults.colors(
            containerColor = UiTokens.SurfaceVariant,
            focusedContainerColor = UiTokens.SurfaceVariant,
        ),
        scale = CardDefaults.scale(focusedScale = UiTokens.FocusScale),
        border = CardDefaults.border(focusedBorder = TileFocusBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .background(Brush.linearGradient(listOf(UiTokens.SurfaceVariant, UiTokens.SurfaceFocused, UiTokens.SurfaceVariant))),
        ) {
            if (!posterUrl.isNullOrBlank()) {
                AsyncImage(model = posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopStart).padding(7.dp).alpha(0.3f),
                )
            }
            TileCaption(title = title, subtitle = subtitle, modifier = Modifier.align(Alignment.BottomStart))
            if (progress != null) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(UiTokens.Surface)) {
                    Box(modifier = Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(UiTokens.Accent))
                }
            }
        }
    }
}

/** Title and secondary line over a bottom scrim, shared by both tile kinds. */
@Composable
private fun TileCaption(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ScrimBrush)
            .padding(start = 7.dp, end = 7.dp, top = 20.dp, bottom = 7.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp, lineHeight = 12.sp),
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Menu / Info remote keys on a result card (each consumed only when its handler is given). */
internal fun Modifier.onResultKeys(onMenu: (() -> Unit)?, onInfo: (() -> Unit)?): Modifier = onPreviewKeyEvent { event ->
    val code = event.nativeKeyEvent.keyCode
    val handler = when {
        code == AndroidKeyEvent.KEYCODE_MENU -> onMenu
        code == AndroidKeyEvent.KEYCODE_INFO -> onInfo
        else -> null
    } ?: return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyUp) handler()
    true
}
