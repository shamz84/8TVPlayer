package app.playlistplayer.ui.tv.vod

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.components.TvButton
import app.playlistplayer.ui.tv.components.TvDialog
import app.playlistplayer.ui.tv.components.TvMenuAction
import app.playlistplayer.ui.tv.theme.TvDimens

/**
 * Options of a library card, opened with the remote's Menu button: [actions] listed top to
 * bottom (the first takes focus) and Cancel. Choosing an action closes the menu first. Vertical,
 * unlike the one-row `TvActionMenu`, because the labels are long.
 */
@Composable
internal fun VodCardMenu(title: String, actions: List<TvMenuAction>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    TvDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp),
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
                Text(
                    text = stringResource(R.string.t3a_menu_options),
                    style = MaterialTheme.typography.labelMedium,
                    color = UiTokens.OnSurfaceMuted,
                )
                actions.forEachIndexed { index, action ->
                    TvButton(
                        text = action.label,
                        onClick = {
                            onDismiss()
                            action.onClick()
                        },
                        modifier = Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier),
                    )
                }
                TvButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().then(if (actions.isEmpty()) Modifier.focusRequester(first) else Modifier),
                )
            }
        }
    }
}
