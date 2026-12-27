package app.playlistplayer.ui.tv.home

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.components.TvButton
import app.playlistplayer.ui.tv.components.TvDialog
import app.playlistplayer.ui.tv.theme.TvDimens
import android.view.KeyEvent as AndroidKeyEvent

/** True for the first press of the remote's Info button (key down, not an auto-repeat). */
internal fun androidx.compose.ui.input.key.KeyEvent.isInfoPress(): Boolean =
    nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_INFO &&
        type == KeyEventType.KeyDown &&
        nativeKeyEvent.repeatCount == 0

/**
 * Continue watching card prompt (mockup): Resume, Start over or Cancel. Resume takes focus; Back
 * closes it like Cancel.
 */
@Composable
internal fun HomeResumeDialog(
    title: String,
    percent: Int,
    onResume: () -> Unit,
    onStartOver: () -> Unit,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    TvDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 450.dp),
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
                    text = stringResource(R.string.t3a_home_resume_body, percent),
                    fontSize = 13.sp,
                    color = UiTokens.OnSurfaceMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM), modifier = Modifier.padding(top = 8.dp)) {
                    TvButton(
                        text = stringResource(R.string.vod_resume),
                        onClick = { onDismiss(); onResume() },
                        modifier = Modifier.focusRequester(first),
                    )
                    TvButton(text = stringResource(R.string.vod_start_over), onClick = { onDismiss(); onStartOver() })
                    TvButton(text = stringResource(R.string.common_cancel), onClick = onDismiss)
                }
            }
        }
    }
}

/**
 * Details overlay opened with the Info key: the focused item's kicker, title, blurb and meta,
 * with a way to its detail page when it has one. Back or Info closes it.
 */
@Composable
internal fun HomeInfoDialog(info: HomeHeroInfo, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    TvDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 490.dp)
                .onPreviewKeyEvent { event ->
                    if (event.isInfoPress()) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
            shape = TvDimens.Shape,
            colors = SurfaceDefaults.colors(containerColor = UiTokens.SurfaceVariant),
        ) {
            Column(modifier = Modifier.padding(UiTokens.SpaceXl), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                Text(text = info.kicker, fontSize = 11.sp, color = UiTokens.OnSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = info.title,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.OnBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                info.blurb?.let { Text(text = it, fontSize = 14.sp, lineHeight = 20.sp, color = UiTokens.OnSurfaceMuted) }
                info.meta?.let { Text(text = it, fontSize = 12.sp, color = UiTokens.OnSurfaceMuted) }
                Text(text = stringResource(R.string.t3a_home_info_close_hint), fontSize = 10.sp, color = UiTokens.OnSurfaceMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM), modifier = Modifier.padding(top = 4.dp)) {
                    TvButton(text = stringResource(R.string.t3a_home_close), onClick = onDismiss, modifier = Modifier.focusRequester(first))
                    info.onOpenPage?.let { open ->
                        TvButton(text = stringResource(R.string.t3a_home_open_page), onClick = { onDismiss(); open() })
                    }
                }
            }
        }
    }
}
