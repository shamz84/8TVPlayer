package app.playlistplayer.ui.tv.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.theme.TvDensity
import coil3.compose.AsyncImage

// Home-only visuals matching the Fire TV mockup (1080p px / 2 = dp): hero banner, 12 dp cards with
// 2 dp white focus border + scale, bottom scrims, progress bars and status chips.

/** What the hero banner shows; follows whichever card holds focus. */
internal data class HomeHeroInfo(
    val kicker: String,
    val title: String,
    val meta: String? = null,
    val progress: Float? = null,
    /** Short description shown under the meta line (two lines at most). */
    val blurb: String? = null,
    /** Label of the hero's primary button (Resume / Watch / Open); null hides it. */
    val primaryLabel: String? = null,
    /** What the primary button does: the same as pressing OK on the focused card. */
    val onPrimary: (() -> Unit)? = null,
    /** Opens the item's detail page (offered by the Details overlay); null when it has none. */
    val onOpenPage: (() -> Unit)? = null,
)

internal val HomeHorizontalPadding = 29.dp

/** Mockup hero is 470 px = 235 dp; trimmed to leave a full card row visible on the 540 dp screen. */
internal val HomeHeroHeight = 196.dp
private val HomeCardGap = 14.dp

private val CardFocusBorder = Border(
    border = BorderStroke(TvDensity.FocusBorderWidth, UiTokens.FocusBorder),
    shape = TvDensity.CardShape,
)

private val ScrimBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))

/** Mockup: 30 px Space Grotesk 600 row heading = 15 sp. */
@Composable
internal fun HomeRowHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = UiTokens.OnBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = HomeHorizontalPadding, end = HomeHorizontalPadding, bottom = 2.dp).semantics { heading() },
    )
}

@Composable
internal fun HomeCardRow(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = HomeHorizontalPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(HomeCardGap),
        content = content,
    )
}

/** Hero banner (mockup: 1920x470 px): gradient wash, big faded word, kicker, title, meta + bar. */
@Composable
internal fun HomeHero(info: HomeHeroInfo?, onInfo: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HomeHeroHeight)
            .background(Brush.linearGradient(listOf(UiTokens.Accent.copy(alpha = 0.35f), UiTokens.SurfaceVariant, UiTokens.Background))),
    ) {
        if (info == null) return@Box
        Text(
            text = info.title.substringBefore(' '),
            fontSize = 84.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.12f),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 60.dp),
        )
        // Left-to-right and bottom fades into the page background.
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(listOf(UiTokens.Background, UiTokens.Background.copy(alpha = 0.7f), Color.Transparent)),
            ),
        )
        Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, UiTokens.Background))))
        Column(
            modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(0.6f).padding(start = HomeHorizontalPadding, top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = info.kicker,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = UiTokens.OnSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = info.title,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
                color = UiTokens.OnBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (info.meta != null || info.progress != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    info.meta?.let {
                        Text(
                            text = it,
                            fontSize = 11.5.sp,
                            color = UiTokens.OnSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    info.progress?.let { p ->
                        Box(modifier = Modifier.width(130.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
                            Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0f, 1f)).background(UiTokens.Accent))
                        }
                    }
                }
            }
            info.blurb?.let {
                // Mockup: 26 px blurb = 13 sp, two lines, light grey.
                Text(
                    text = it,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFFC9D2DC),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(top = 8.dp)) {
                val primary = info.onPrimary
                if (info.primaryLabel != null && primary != null) {
                    HeroPill(label = info.primaryLabel, primary = true, onClick = primary)
                }
                HeroPill(label = stringResource(R.string.t3a_home_info), primary = false, onClick = onInfo)
            }
        }
    }
}

/** Hero button (mockup: 72 px high pill = 36 dp): translucent, accent when focused and primary. */
@Composable
private fun HeroPill(label: String, primary: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.14f),
            contentColor = UiTokens.OnBackground,
            focusedContainerColor = if (primary) UiTokens.Accent else UiTokens.SurfaceFocused,
            focusedContentColor = if (primary) UiTokens.OnAccent else UiTokens.OnBackground,
            pressedContainerColor = UiTokens.Accent,
            pressedContentColor = UiTokens.OnAccent,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(border = BorderStroke(TvDensity.FocusBorderWidth, UiTokens.FocusBorder), shape = shape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = UiTokens.FocusScale),
    ) {
        Box(modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Footer key hints (mockup): OK Play, Info Details, Back Exit. */
@Composable
internal fun HomeKeyHints(modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .background(UiTokens.Background.copy(alpha = 0.9f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        KeyHint(stringResource(R.string.t3a_home_hint_key_ok), stringResource(R.string.t3a_home_hint_play))
        KeyHint(stringResource(R.string.t3a_home_hint_key_info), stringResource(R.string.t3a_home_hint_details))
        KeyHint(stringResource(R.string.t3a_home_hint_key_back), stringResource(R.string.t3a_home_hint_exit))
    }
}

@Composable
private fun KeyHint(key: String, action: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = key, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = UiTokens.OnBackground)
        Text(text = action, fontSize = 9.5.sp, color = UiTokens.OnSurfaceMuted)
    }
}

@Composable
private fun HomeTile(
    width: Dp,
    height: Dp,
    description: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .width(width)
            .height(height)
            .onFocusChanged { if (it.hasFocus) onFocus() }
            .semantics(mergeDescendants = true) { contentDescription = description },
        shape = ClickableSurfaceDefaults.shape(TvDensity.CardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = UiTokens.SurfaceVariant,
            focusedContainerColor = UiTokens.SurfaceFocused,
            contentColor = UiTokens.OnBackground,
            focusedContentColor = UiTokens.OnBackground,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = CardFocusBorder),
        scale = ClickableSurfaceDefaults.scale(focusedScale = UiTokens.FocusScale),
    ) {
        Box(modifier = Modifier.fillMaxSize().clip(TvDensity.CardShape)) { content() }
    }
}

/** Bottom scrim with a title and optional muted second line (mockup: 24 px / 18 px = 12 sp / 9 sp). */
@Composable
private fun BoxScope.TileCaption(title: String, subtitle: String?, titleLines: Int = 1) {
    Column(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .background(ScrimBrush)
            .padding(start = 9.dp, end = 9.dp, top = 17.dp, bottom = 7.dp),
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BoxScope.TileProgress(progress: Float) {
    Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.5.dp).background(Color.White.copy(alpha = 0.25f))) {
        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Color.White))
    }
}

/** Faded first word of the title in the corner, standing in for artwork (mockup `big`). */
@Composable
private fun BoxScope.TileBigWord(text: String, size: Int) {
    Text(
        text = text,
        fontSize = size.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White.copy(alpha = 0.26f),
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 7.dp, bottom = 4.dp),
    )
}

/** Continue watching: 16:9 card (mockup 400x225 px = 200x112 dp) with progress bar. */
@Composable
internal fun HomeContinueCard(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    progress: Float,
    description: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeTile(width = 200.dp, height = 112.dp, description = description, onClick = onClick, onFocus = onFocus, modifier = modifier) {
        if (!posterUrl.isNullOrBlank()) {
            AsyncImage(model = posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            TileBigWord(title.substringBefore(' '), 30)
        }
        TileCaption(title, subtitle)
        TileProgress(progress)
    }
}

/** Favourite titles: portrait poster with caption overlay, same shape and focus treatment. */
@Composable
internal fun HomePosterCard(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeTile(
        width = 112.dp,
        height = 168.dp,
        description = listOfNotNull(title, subtitle).joinToString(", "),
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    ) {
        if (!posterUrl.isNullOrBlank()) {
            AsyncImage(model = posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            TileBigWord(title.substringBefore(' '), 22)
        }
        TileCaption(title, subtitle, titleLines = 2)
    }
}

/** Channel card: favourites 160x80 dp (with LIVE chip), recents 120x60 dp. */
@Composable
internal fun HomeChannelCard(
    name: String,
    subtitle: String,
    logo: String?,
    large: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeTile(
        width = if (large) 160.dp else 120.dp,
        height = if (large) 80.dp else 60.dp,
        description = "$name, $subtitle",
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    ) {
        if (!logo.isNullOrBlank()) {
            AsyncImage(
                model = logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = if (large) 10.dp else 6.dp, bottom = if (large) 30.dp else 22.dp),
            )
        } else {
            TileBigWord(name.substringBefore(' '), if (large) 22 else 16)
        }
        TileCaption(name, if (large) subtitle else null)
        if (large) {
            Text(
                text = stringResource(R.string.home_chip_live),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = UiTokens.OnError,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(UiTokens.Error, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

/** Live group card (mockup 300x130 px = 150x65 dp) over an accent-tinted gradient. */
@Composable
internal fun HomeGroupCard(
    name: String,
    channelCountText: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeTile(
        width = 150.dp,
        height = 65.dp,
        description = "$name, $channelCountText",
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(UiTokens.Accent.copy(alpha = 0.55f), UiTokens.SurfaceVariant)),
            ),
        )
        TileCaption(name, channelCountText)
    }
}
