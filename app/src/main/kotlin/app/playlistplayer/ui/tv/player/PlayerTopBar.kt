package app.playlistplayer.ui.tv.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.feature.live.LivePlayerUiState
import app.playlistplayer.ui.common.UiTokens

/**
 * Top bar of the live player (mockup): LIVE chip, channel name and "Now: …" on the left, and the
 * icon options on the right: channels (back to the guide), other versions, picture, audio and
 * subtitles. Reached with D-pad Up from the bottom controls; the system clock sits at the far right.
 */
@Composable
internal fun PlayerTopBar(
    state: LivePlayerUiState,
    firstFocus: FocusRequester,
    onFocusChange: (Boolean) -> Unit,
    onChannels: () -> Unit,
    onVersions: () -> Unit,
    onPicture: () -> Unit,
    onAudioSubtitles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channel = state.channel ?: return
    val now = state.nowNext?.now?.title
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent)))
            .padding(start = UiTokens.OverscanHorizontal, end = 110.dp, top = 14.dp, bottom = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.player_chip_live),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.background(Color(0xFFE5484D), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Text(
                    text = channel.name,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (now != null) {
                Text(
                    text = stringResource(R.string.player_top_now, now),
                    fontSize = 12.sp,
                    color = Color(0xD9FFFFFF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.onFocusChanged { onFocusChange(it.hasFocus) },
        ) {
            TopIconButton(R.drawable.ic_player_channels, stringResource(R.string.player_top_channels), onChannels, Modifier.focusRequester(firstFocus))
            if (state.hasOtherVersions) {
                TopIconButton(R.drawable.ic_player_versions, stringResource(R.string.player_top_versions), onVersions)
            }
            TopIconButton(R.drawable.ic_player_picture, stringResource(R.string.player_top_picture), onPicture, Modifier.testTag(LivePlayerTags.OPTIONS))
            TopIconButton(R.drawable.ic_player_subtitles, stringResource(R.string.player_top_audio_subtitles), onAudioSubtitles)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopIconButton(icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(38.dp).semantics { contentDescription = description },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color(0x33FFFFFF),
            pressedContainerColor = Color(0x55FFFFFF),
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = androidx.tv.material3.Border(border = BorderStroke(2.dp, Color.White), shape = CircleShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.padding(9.dp).size(20.dp),
        )
    }
}
