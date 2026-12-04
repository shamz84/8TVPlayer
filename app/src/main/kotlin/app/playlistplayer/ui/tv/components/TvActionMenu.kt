package app.playlistplayer.ui.tv.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.theme.TvDimens
import android.view.KeyEvent as AndroidKeyEvent

/** One choice in a [TvActionMenu]. */
data class TvMenuAction(val label: String, val onClick: () -> Unit)

/** Calls [onMenu] when the remote's Menu button is released on this element (and swallows it). */
fun Modifier.onMenuKey(onMenu: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.nativeKeyEvent.keyCode != AndroidKeyEvent.KEYCODE_MENU) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyUp) onMenu()
    true
}

/**
 * The menu opened with the remote's Menu button: a title, the [actions] (the first takes focus)
 * and Cancel. Choosing an action dismisses the menu first.
 */
@Composable
fun TvActionMenu(title: String, actions: List<TvMenuAction>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    TvDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 640.dp),
            shape = TvDimens.Shape,
            colors = SurfaceDefaults.colors(containerColor = UiTokens.SurfaceVariant),
        ) {
            Column(modifier = Modifier.padding(UiTokens.SpaceXl), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = UiTokens.OnBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM), modifier = Modifier.padding(top = 8.dp)) {
                    actions.forEachIndexed { index, action ->
                        TvButton(
                            text = action.label,
                            onClick = {
                                onDismiss()
                                action.onClick()
                            },
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                    TvButton(
                        text = stringResource(R.string.common_cancel),
                        onClick = onDismiss,
                        modifier = if (actions.isEmpty()) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        }
    }
}
