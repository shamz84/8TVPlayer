package app.playlistplayer.ui.tv.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.playlistplayer.ui.tv.components.TvDialog as Dialog
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.feature.settings.SettingsText
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.components.TvButton
import app.playlistplayer.ui.tv.theme.TvDensity
import app.playlistplayer.ui.tv.theme.TvDimens
import kotlinx.coroutines.delay
import android.view.KeyEvent as AndroidKeyEvent

/** Resolves a shared [SettingsText] (nested texts first). */
@Composable
internal fun SettingsText.resolve(): String {
    val resolved = args.map { if (it is SettingsText) it.resolve() else it }
    return stringResource(res, *resolved.toTypedArray())
}

/** Shows a short description toast; Settings provides it so a row's Info key can explain the row. */
internal val LocalSettingInfo = staticCompositionLocalOf<(String) -> Unit> { {} }

/** The remote's Info key on this row (or any of its buttons) shows [text] through [LocalSettingInfo]. */
@Composable
internal fun Modifier.settingInfoKey(text: String): Modifier {
    val show = LocalSettingInfo.current
    return onPreviewKeyEvent { event ->
        if (event.nativeKeyEvent.keyCode != AndroidKeyEvent.KEYCODE_INFO) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) show(text)
        true
    }
}

@Composable
internal fun TvSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = UiTokens.Accent,
        modifier = modifier.padding(top = UiTokens.SpaceM, bottom = UiTokens.SpaceXs).semantics { heading() },
    )
}

@Composable
internal fun TvMutedText(text: String, modifier: Modifier = Modifier, color: Color = UiTokens.OnSurfaceMuted) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)
}

/**
 * A focusable settings row (mockup: 50 dp card, 12 dp radius, label + description left, value right).
 * [chevrons] shows the muted left/right arrows of a value that cycles; [accentValue] tints the value
 * like an action.
 */
@Composable
internal fun TvSettingRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    chevrons: Boolean = false,
    accentValue: Boolean = false,
) {
    val description = listOfNotNull(title, value, supporting).joinToString(". ")
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .settingInfoKey(supporting ?: title)
            .semantics(mergeDescendants = true) { contentDescription = description },
        interactionSource = interaction,
        shape = ClickableSurfaceDefaults.shape(TvDensity.CardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = UiTokens.Surface,
            contentColor = UiTokens.OnBackground,
            focusedContainerColor = UiTokens.SurfaceFocused,
            focusedContentColor = UiTokens.OnBackground,
            pressedContainerColor = UiTokens.SurfaceFocused,
            pressedContentColor = UiTokens.OnBackground,
            disabledContainerColor = UiTokens.Surface,
            disabledContentColor = UiTokens.OnBackground,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(focusedBorder = TvDimens.FocusBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .padding(start = 20.dp, end = 17.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.OnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                supporting?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.5.sp,
                        color = UiTokens.OnSurfaceMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                trailing()
            } else if (value != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (chevrons) Chevron("\u2039", focused)
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (accentValue) UiTokens.Accent else UiTokens.OnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 210.dp),
                    )
                    if (chevrons) Chevron("\u203A", focused)
                }
            }
        }
    }
}

@Composable
private fun Chevron(glyph: String, focused: Boolean) {
    Text(
        text = glyph,
        style = MaterialTheme.typography.labelLarge,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = UiTokens.OnSurfaceMuted,
        modifier = Modifier.alpha(if (focused) 1f else 0.35f),
    )
}

/** Display-only switch (mockup: 42 x 23 dp track, 18 dp white knob). The row is the focus target. */
@Composable
internal fun TvSwitch(checked: Boolean, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val knobOffset by animateDpAsState(if (checked) 19.dp else 0.dp, animationSpec = tween(250), label = "tvSwitchKnob")
    Box(
        modifier = modifier
            .size(width = 42.dp, height = 23.dp)
            .background(
                if (checked) UiTokens.Accent else UiTokens.OnSurfaceMuted.copy(alpha = 0.4f),
                RoundedCornerShape(11.5.dp),
            )
            .padding(2.5.dp),
    ) {
        Box(
            modifier = Modifier
                .offset(x = knobOffset)
                .size(18.dp)
                .background(Color.White.copy(alpha = if (enabled) 1f else 0.7f), CircleShape),
        )
    }
}

/** A row whose click flips a switch (the switch is display-only; the row is the focus target). */
@Composable
internal fun TvToggleRow(
    title: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    val state = stringResource(if (checked) R.string.settings_on else R.string.settings_off)
    TvSettingRow(
        title = title,
        supporting = supporting,
        onClick = { onToggle(!checked) },
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = "$title. $state" },
        trailing = { TvSwitch(checked = checked, enabled = enabled) },
    )
}

/** Value with Decrease / Increase buttons (D-pad left/right moves between them). */
@Composable
internal fun TvStepperRow(
    title: String,
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .settingInfoKey(supporting ?: title)
            .heightIn(min = 50.dp)
            .background(UiTokens.Surface, TvDensity.CardShape)
            .padding(start = 20.dp, end = 17.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = UiTokens.OnBackground)
            supporting?.let { Text(it, style = MaterialTheme.typography.bodySmall, fontSize = 10.5.sp, color = UiTokens.OnSurfaceMuted) }
        }
        TvButton(text = "\u2212", onClick = onDecrease, contentDescription = stringResource(R.string.settings_decrease) + " " + title)
        Text(value, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = UiTokens.OnBackground, modifier = Modifier.widthIn(min = 96.dp))
        TvButton(text = "+", onClick = onIncrease, contentDescription = stringResource(R.string.settings_increase) + " " + title)
    }
}

/** One-shot message with Dismiss; auto-dismisses after a few seconds. */
@Composable
internal fun TvMessageBanner(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(text) {
        delay(MESSAGE_MILLIS)
        onDismiss()
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(UiTokens.SurfaceVariant, TvDensity.CardShape)
            .padding(horizontal = UiTokens.SpaceM, vertical = UiTokens.SpaceS)
            .semantics(mergeDescendants = true) { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = UiTokens.OnBackground, modifier = Modifier.weight(1f))
        TvButton(text = stringResource(R.string.settings_dismiss), onClick = onDismiss)
    }
}

private const val MESSAGE_MILLIS = 5_000L

/** Brief pill at the bottom of the screen (Info descriptions). Auto-dismisses after [TOAST_MILLIS]. */
@Composable
internal fun TvSettingsToast(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(text) {
        delay(TOAST_MILLIS)
        onDismiss()
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = UiTokens.Background,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .widthIn(max = 640.dp)
            .background(UiTokens.OnBackground, RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private const val TOAST_MILLIS = 3_000L

/** Footer key hints: OK Change, Info About, Back Categories. */
@Composable
internal fun TvSettingsKeyHints(modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        KeyHint(stringResource(R.string.settings_hint_key_ok), stringResource(R.string.settings_hint_change))
        KeyHint(stringResource(R.string.settings_hint_key_info), stringResource(R.string.settings_hint_about))
        KeyHint(stringResource(R.string.settings_hint_key_back), stringResource(R.string.settings_hint_back))
    }
}

@Composable
private fun KeyHint(key: String, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text = key, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = UiTokens.OnBackground)
        Text(text = label, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = UiTokens.OnSurfaceMuted)
    }
}

/** Dialog frame with initial focus on the first focusable child that uses [initialFocus]. */
@Composable
internal fun TvSettingsDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable (initialFocus: FocusRequester) -> Unit,
) {
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .background(UiTokens.Surface, RoundedCornerShape(14.dp))
                .padding(UiTokens.SpaceXl),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = UiTokens.OnBackground,
                modifier = Modifier.semantics { heading() },
            )
            content(focus)
        }
    }
    LaunchedEffect(title) { runCatching { focus.requestFocus() } }
}

/** Confirmation with Cancel focused first (destructive actions need a deliberate move). */
@Composable
internal fun TvConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    TvSettingsDialog(title = title, onDismiss = onDismiss) { focus ->
        Text(message, style = MaterialTheme.typography.bodyLarge, color = UiTokens.OnSurfaceMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM)) {
            TvButton(text = stringResource(R.string.settings_cancel), onClick = onDismiss, modifier = Modifier.focusRequester(focus))
            TvButton(text = confirmLabel, onClick = onConfirm)
        }
    }
}
