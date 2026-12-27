package app.playlistplayer.ui.mobile.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import android.view.SurfaceView
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.exoplayer.ExoPlayer
import app.playlistplayer.R
import app.playlistplayer.core.player.PlayerUiState
import app.playlistplayer.feature.settings.VideoScaling
import app.playlistplayer.feature.vod.TrackOption
import app.playlistplayer.ui.common.LocalLiveVideoScaling
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.VideoScalingLabels
import app.playlistplayer.ui.common.rememberTimeFormatter
import kotlinx.coroutines.delay
import app.playlistplayer.ui.mobile.GlyphIcon
import app.playlistplayer.ui.mobile.MobileDimens

/**
 * Fullscreen landscape while the player is shown: sensor landscape orientation, system bars hidden
 * (swipe shows them transiently), screen kept on. Everything is restored when the player leaves.
 *
 * Requirement (wiring unit): rotation must not recreate the activity, or the player screen would
 * be disposed and stop the stream. `MainActivity` declares
 * `configChanges="…orientation|screenLayout|screenSize|smallestScreenSize…"`; keep those, and keep
 * the [ExoPlayer] / controller owned outside the composition (AppContainer or a retained holder).
 */
@Composable
internal fun FullscreenLandscapeEffect() {
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(activity, view) {
        val previousOrientation = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val insets = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        // Screen-on is per playback state (KeepScreenOn in each player), not for the whole screen.
        onDispose {
            insets?.show(WindowInsetsCompat.Type.systemBars())
            if (activity != null && previousOrientation != null) activity.requestedOrientation = previousOrientation
        }
    }
}

/**
 * Video output. SurfaceView (not TextureView): correct HDR output and frame timing, as on TV.
 * The view stays in the same composition slot across rotation, and the player keeps decoding even
 * if the surface is recreated, so rotation never re-prepares the stream.
 */
@Composable
internal fun VideoSurface(exoPlayer: ExoPlayer, modifier: Modifier = Modifier, scaling: app.playlistplayer.feature.settings.VideoScaling = app.playlistplayer.ui.common.LocalLiveVideoScaling.current.scaling) {
    app.playlistplayer.ui.common.ScaledVideoSurface(exoPlayer, modifier, scaling)
}

/** A round control over the video with a glyph and a mandatory content description (≥ 48 dp). */
@Composable
internal fun PlayerIconButton(glyph: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.semantics { contentDescription = description }) {
        GlyphIcon(glyph)
    }
}

/** Buffering / reconnecting indicator and the transient "Switched to …" notice (from [PlayerUiState]). */
@Composable
internal fun PlayerStatus(ui: PlayerUiState, modifier: Modifier = Modifier) {
    val text = listOfNotNull(ui.indicator?.text, ui.notice).joinToString("  ·  ")
    if (text.isEmpty()) return
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
            .background(Scrim, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** Persistent error panel with Retry (connection limit, account expired, all versions failed). */
@Composable
internal fun PlayerErrorPanel(error: PlayerUiState.ErrorPanel, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .background(Color(0xE0000000), MaterialTheme.shapes.medium)
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(error.title, style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text(error.message, color = Color.White)
        if (error.canRetry) Button(onClick = onRetry) { Text(stringResource(R.string.vod_retry_playback)) }
    }
}

/** Audio and subtitle choices as a bottom sheet (R17), shared by the live and VOD players. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TracksSheet(
    audio: List<TrackOption>,
    subtitles: List<TrackOption>,
    onAudio: (String) -> Unit,
    onSubtitle: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            item { SheetHeading(stringResource(R.string.vod_audio)) }
            items(audio, key = { "a:${it.id}" }) { track -> TrackRow(track.label, track.selected) { onAudio(track.id) } }
            item { SheetHeading(stringResource(R.string.vod_subtitles)) }
            item(key = "t:off") { TrackRow(stringResource(R.string.vod_subtitles_off), subtitles.none { it.selected }) { onSubtitle(null) } }
            items(subtitles, key = { "t:${it.id}" }) { track -> TrackRow(track.label, track.selected) { onSubtitle(track.id) } }
        }
    }
}

@Composable
private fun SheetHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding, vertical = 8.dp).semantics { heading() },
    )
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(label) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    )
}

internal val Scrim = Color(0xB0000000)

/**
 * Pause / rewind controls of live TV (R44-R47): back 10 s, pause or resume, forward 30 s and Go live,
 * with how far behind live the picture is. Hidden when the feature is off.
 */
@Composable
internal fun TimeshiftControls(
    ts: app.playlistplayer.core.player.timeshift.TimeshiftState,
    canPause: Boolean,
    paused: Boolean,
    onTogglePause: () -> Unit,
    onSkip: (Long) -> Unit,
    onGoLive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!canPause && !paused) return
    androidx.compose.foundation.layout.Column(modifier, horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        val notice = when {
            ts.skippedAhead -> stringResource(R.string.player_pause_skipped_ahead)
            ts.unavailable == app.playlistplayer.core.player.timeshift.TimeshiftUnavailable.LOW_STORAGE -> stringResource(R.string.player_pause_unavailable_storage)
            ts.unavailable == app.playlistplayer.core.player.timeshift.TimeshiftUnavailable.DISK_ERROR -> stringResource(R.string.player_pause_unavailable_disk)
            else -> null
        }
        val status = listOfNotNull(
            if (paused) stringResource(R.string.player_paused) else null,
            if (ts.isBehindLive) stringResource(R.string.player_behind_live, app.playlistplayer.ui.common.formatBehindLive(ts.behindLiveMs)) else null,
            notice,
        ).joinToString("  ·  ")
        if (status.isNotEmpty()) Text(status, color = Color.White, style = MaterialTheme.typography.bodySmall)
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if (ts.canSkipBack) PlayerIconButton("\u23EA", stringResource(R.string.player_back_10), { onSkip(-10_000L) })
            PlayerIconButton(
                if (paused) "\u25B6" else "\u23F8",
                stringResource(if (paused) R.string.player_resume else R.string.player_pause),
                onTogglePause,
            )
            if (ts.recording && (paused || ts.isBehindLive)) {
                PlayerIconButton("\u23E9", stringResource(R.string.player_forward_30), { onSkip(30_000L) })
                PlayerIconButton("\u25CF", stringResource(R.string.player_go_live), onGoLive)
            }
        }
    }
}

// ---- Options bar and right-hand panels (mockup parity) ----

object PlayerPanelTags {
    const val PANEL = "mobile.player.panel"
    const val STATUS_CHIP = "mobile.player.statusChip"
    const val CLOCK = "mobile.player.clock"
    const val MUTE = "mobile.player.mute"
}

/** The right-hand panels the options bar can open; at most one is open at a time. */
internal enum class PlayerPanel { CHANNELS, VERSIONS, PICTURE, TRACKS }

/** One button of the options bar; [active] highlights it while its panel is open. */
internal data class PlayerTool(val glyph: String, val description: String, val active: Boolean, val onClick: () -> Unit)

/** A round options-bar button; the open panel's button is highlighted. */
@Composable
internal fun PlayerToolButton(tool: PlayerTool, modifier: Modifier = Modifier) {
    IconButton(
        onClick = tool.onClick,
        modifier = modifier
            .clip(CircleShape)
            .background(if (tool.active) Color(0x38FFFFFF) else Color.Transparent, CircleShape)
            .semantics {
                contentDescription = tool.description
                selected = tool.active
            },
    ) {
        GlyphIcon(tool.glyph)
    }
}

@Composable
internal fun PlayerToolRow(tools: List<PlayerTool>, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        tools.forEach { PlayerToolButton(it) }
    }
}

/** Wall-clock time chip for the options bar (device 12/24 h setting), refreshed every 15 s. */
@Composable
internal fun PlayerClockChip(modifier: Modifier = Modifier) {
    val format = rememberTimeFormatter()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000L)
            value = System.currentTimeMillis()
        }
    }
    Text(
        text = format(now),
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        modifier = modifier.padding(horizontal = 8.dp).testTag(PlayerPanelTags.CLOCK),
    )
}

/** Small filled status chip (LIVE, CATCH-UP, a behind-live offset). */
@Composable
internal fun PlayerStatusChip(text: String, background: Color, contentColor: Color = Color.White, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = contentColor,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        modifier = modifier
            .background(background, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .testTag(PlayerPanelTags.STATUS_CHIP),
    )
}

internal val LiveChipColor = Color(0xFFE5484D)

/** Right-hand panel: a header and scrolling rows. Consumes taps so they do not reach the video. */
@Composable
internal fun PlayerSidePanel(
    title: String,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .width(PANEL_WIDTH)
            .fillMaxHeight()
            .background(UiTokens.Surface.copy(alpha = 0.96f), MaterialTheme.shapes.medium)
            .pointerInput(Unit) { detectTapGestures { } }
            .testTag(PlayerPanelTags.PANEL),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = UiTokens.OnBackground,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { heading() },
        )
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

private val PANEL_WIDTH = 320.dp

@Composable
internal fun PanelHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = UiTokens.OnSurfaceMuted,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
    )
}

/** A selectable panel row: optional [leading] art, label, optional supporting line, a tick when [selected]. */
@Composable
internal fun PanelRow(
    label: String,
    supporting: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(if (selected) Color(0x24FFFFFF) else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = UiTokens.OnBackground, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (supporting != null) {
                Text(supporting, color = UiTokens.OnSurfaceMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) Text("\u2713", color = UiTokens.Accent, style = MaterialTheme.typography.titleMedium)
    }
}

private val PICTURE_ORDER = listOf(
    VideoScaling.FIT, VideoScaling.ZOOM, VideoScaling.STRETCH, VideoScaling.R4_3, VideoScaling.R16_9, VideoScaling.R2_35,
)

/** Picture format panel (Normal / Zoom / Full / 4:3 / 16:9 / 2.35:1) over the live picture setting. */
@Composable
internal fun PicturePanel(modifier: Modifier = Modifier) {
    val control = LocalLiveVideoScaling.current
    PlayerSidePanel(title = stringResource(R.string.p2_picture_title), modifier = modifier) {
        items(PICTURE_ORDER, key = { it.name }) { option ->
            PanelRow(
                label = stringResource(VideoScalingLabels.label(option)),
                supporting = null,
                selected = control.scaling == option,
                onClick = { control.select(option) },
            )
        }
    }
}

/** Audio and subtitle panel; subtitles always offer "Off". */
@Composable
internal fun TracksPanel(
    audio: List<TrackOption>,
    subtitles: List<TrackOption>,
    onAudio: (String) -> Unit,
    onSubtitle: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    PlayerSidePanel(title = stringResource(R.string.p2_audio_subtitles), modifier = modifier) {
        if (audio.isNotEmpty()) {
            item(key = "h:audio") { PanelHeading(stringResource(R.string.vod_audio)) }
            items(audio, key = { "a:${it.id}" }) { track -> PanelRow(track.label, null, track.selected, { onAudio(track.id) }) }
        }
        item(key = "h:subs") { PanelHeading(stringResource(R.string.vod_subtitles)) }
        item(key = "t:off") { PanelRow(stringResource(R.string.vod_subtitles_off), null, subtitles.none { it.selected }, { onSubtitle(null) }) }
        items(subtitles, key = { "t:${it.id}" }) { track -> PanelRow(track.label, null, track.selected, { onSubtitle(track.id) }) }
    }
}

// ---- Picture in picture ----

/** True when the device can show the player in a picture-in-picture window (API 26+ with the system feature). */
internal fun canEnterPictureInPicture(activity: Activity?): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        activity?.packageManager?.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) == true

/** Moves the player to a picture-in-picture window; a no-op where unsupported. */
internal fun enterPictureInPicture(activity: Activity?) {
    if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    if (!canEnterPictureInPicture(activity)) return
    val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
    try {
        activity.enterPictureInPictureMode(params)
    } catch (_: IllegalStateException) {
        // Not allowed right now (activity state, or disabled by the user): stay fullscreen.
    }
}
