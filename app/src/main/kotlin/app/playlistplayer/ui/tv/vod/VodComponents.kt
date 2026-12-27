package app.playlistplayer.ui.tv.vod

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.playlistplayer.ui.tv.components.TvDialog as Dialog
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.core.consolidation.QualityTier
import app.playlistplayer.feature.vod.FilterChipModel
import app.playlistplayer.feature.vod.VersionRow
import app.playlistplayer.feature.vod.UNKNOWN_LANGUAGE
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.languageLabel
import app.playlistplayer.ui.common.qualityLabel
import app.playlistplayer.ui.tv.theme.TvDensity
import androidx.compose.ui.text.TextStyle
import java.util.Locale

/** A labelled row of filter chips; selecting the active chip clears the filter. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ChipRow(
    title: String,
    chips: List<FilterChipModel>,
    label: @Composable (String) -> String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chips.size < 2 && chips.none { it.selected }) return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelLarge, color = UiTokens.OnSurfaceMuted)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp)) {
            items(chips, key = { it.key }) { chip ->
                LibraryChip(label = label(chip.key), selected = chip.selected, onClick = { onSelect(chip.key) })
            }
        }
    }
}

@Composable
internal fun VersionsAndFilters(
    languageChips: List<FilterChipModel>,
    qualityChips: List<FilterChipModel>,
    versions: List<VersionRow>,
    loading: Boolean,
    onLanguage: (String) -> Unit,
    onQuality: (String) -> Unit,
    onVersion: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val buttonFocus = remember { FocusRequester() }
    var restoreFocus by remember { mutableStateOf(false) }
    LaunchedEffect(open, restoreFocus) {
        if (!open && restoreFocus) {
            buttonFocus.requestFocus()
            restoreFocus = false
        }
    }
    LibraryPill(
        label = stringResource(R.string.vod_versions_and_filters),
        onClick = { open = true },
        modifier = Modifier.focusRequester(buttonFocus),
    )
    if (open) {
        val closeFocus = remember { FocusRequester() }
        Dialog(onDismissRequest = { open = false; restoreFocus = true }) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(max = 500.dp)
                    .background(UiTokens.Surface, TvDensity.CardShape).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.vod_versions_and_filters), style = libraryHeadingStyle(17.sp))
                        LibraryPill(
                            label = stringResource(R.string.epg_close),
                            onClick = { open = false; restoreFocus = true },
                            modifier = Modifier.focusRequester(closeFocus),
                        )
                    }
                }
                item { ChipRow(stringResource(R.string.vod_filter_language), languageChips, { languageLabel(it) }, onLanguage) }
                item { ChipRow(stringResource(R.string.vod_filter_quality), qualityChips, { qualityLabel(it) }, onQuality) }
                item { Text(stringResource(R.string.vod_versions), style = libraryHeadingStyle(15.sp)) }
                if (versions.isEmpty()) {
                    item { Text(stringResource(if (loading) R.string.vod_loading else R.string.vod_no_matching_versions), color = UiTokens.OnSurfaceMuted) }
                }
                items(versions, key = { it.id }) { row -> VersionListItem(row, onClick = { onVersion(row.id) }) }
            }
        }
        LaunchedEffect(Unit) { closeFocus.requestFocus() }
    }
}

@Composable
internal fun CenteredMessage(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier = modifier.padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text = text, style = MaterialTheme.typography.titleMedium, color = UiTokens.OnSurfaceMuted)
        action?.invoke()
    }
}

/** Space Grotesk is not bundled: headings use the default family, semi-bold with the mockup's tight tracking. */
@Composable
internal fun libraryHeadingStyle(size: androidx.compose.ui.unit.TextUnit): TextStyle =
    MaterialTheme.typography.titleMedium.copy(
        fontSize = size,
        lineHeight = size * 1.15f,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.02).em,
        color = UiTokens.OnBackground,
    )

/** "1 h 8 min left" / "22 min left" for [minutes] still to watch. */
@Composable
internal fun timeLeftText(minutes: Int): String =
    if (minutes >= 60) {
        stringResource(R.string.t3a_time_left_hm, minutes / 60, minutes % 60)
    } else {
        stringResource(R.string.t3a_time_left_m, minutes)
    }

private val FocusRing = 3.dp

/** Pill chip (mockup 28 dp high): sort, search and season chips. Selected = light fill, focused = accent with a white ring. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LibraryChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    maxLines: Int = 1,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(28.dp).semantics { this.selected = selected },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) UiTokens.OnBackground else UiTokens.Surface,
            contentColor = if (selected) UiTokens.Background else UiTokens.OnSurfaceMuted,
            focusedContainerColor = UiTokens.Accent,
            focusedContentColor = UiTokens.OnAccent,
            pressedContainerColor = UiTokens.Accent,
            pressedContentColor = UiTokens.OnAccent,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(border = BorderStroke(FocusRing, UiTokens.FocusBorder), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = UiTokens.FocusScale),
    ) {
        Box(modifier = Modifier.fillMaxHeight().padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Detail-page action pill (mockup 36 dp high): translucent, accent when focused or [primary]. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LibraryPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) UiTokens.Accent else UiTokens.OnBackground.copy(alpha = 0.14f),
            contentColor = if (primary) UiTokens.OnAccent else UiTokens.OnBackground,
            focusedContainerColor = UiTokens.Accent,
            focusedContentColor = UiTokens.OnAccent,
            pressedContainerColor = UiTokens.Accent,
            pressedContentColor = UiTokens.OnAccent,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(border = BorderStroke(FocusRing, UiTokens.FocusBorder), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = UiTokens.FocusScale),
    ) {
        Box(modifier = Modifier.fillMaxHeight().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
