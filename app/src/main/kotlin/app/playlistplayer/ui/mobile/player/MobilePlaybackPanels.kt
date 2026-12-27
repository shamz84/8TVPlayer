package app.playlistplayer.ui.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.playlistplayer.R
import app.playlistplayer.feature.live.PlaybackErrorPanel
import app.playlistplayer.feature.live.PlaybackStatus

@Composable
internal fun indicatorText(indicator: PlaybackStatus.Indicator): String = when (indicator) {
    PlaybackStatus.Indicator.BUFFERING -> stringResource(R.string.player_buffering)
    PlaybackStatus.Indicator.RECONNECTING -> stringResource(R.string.player_reconnecting)
    PlaybackStatus.Indicator.WAITING_FOR_NETWORK -> stringResource(R.string.player_waiting_for_network)
}

/** Buffering / reconnecting indicator, or the transient "Switched to …" notice (U6 mapping via [PlaybackStatus]). */
@Composable
internal fun PlaybackStatusBanner(status: PlaybackStatus, modifier: Modifier = Modifier) {
    val text = status.switchedTo?.let { stringResource(R.string.player_switched_to, it) }
        ?: status.indicator?.let { indicatorText(it) }
        ?: return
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

/**
 * Persistent error with Retry (connection limit, account expired, all versions failed).
 *
 * With [onClose] set the panel follows the mockup: connection limit -> Retry + Switch channel,
 * account expired -> Open Settings + Close player (Retry when there is no settings callback),
 * all versions failed -> Retry + Other versions; every panel also has Close player. Without
 * [onClose] it is the plain single-Retry panel.
 */
@Composable
internal fun PlaybackErrorPanelView(
    error: PlaybackErrorPanel,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    onSwitchChannel: (() -> Unit)? = null,
    onOtherVersions: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
) {
    val (title, message) = when (error) {
        is PlaybackErrorPanel.ConnectionLimit -> stringResource(R.string.p2_connection_limit_title) to
            if (error.activeConnections != null && error.maxConnections != null) {
                stringResource(R.string.p2_connection_limit_counts, error.activeConnections, error.maxConnections)
            } else {
                stringResource(R.string.p2_connection_limit_unknown)
            }
        PlaybackErrorPanel.AccountExpired ->
            stringResource(R.string.player_account_expired_title) to stringResource(R.string.p2_account_expired_message)
        is PlaybackErrorPanel.Failed -> stringResource(R.string.player_failed_title) to
            if (error.triedVersions > 1) {
                if (error.triedVersions == 2) {
                    stringResource(R.string.p2_failed_tried_one)
                } else {
                    stringResource(R.string.p2_failed_tried_many, error.triedVersions - 1)
                }
            } else {
                stringResource(R.string.player_failed_single, error.label)
            }
    }
    val retry = PanelAction(stringResource(R.string.player_retry), onRetry)
    val actions: List<PanelAction> = if (onClose == null) {
        if (error.canRetry) listOf(retry) else emptyList()
    } else {
        val close = PanelAction(stringResource(R.string.p2_close_player), onClose)
        when (error) {
            is PlaybackErrorPanel.ConnectionLimit ->
                listOfNotNull(retry, onSwitchChannel?.let { PanelAction(stringResource(R.string.p2_switch_channel), it) }, close)
            PlaybackErrorPanel.AccountExpired ->
                listOfNotNull(onOpenSettings?.let { PanelAction(stringResource(R.string.p2_open_settings), it) } ?: retry, close)
            is PlaybackErrorPanel.Failed ->
                listOfNotNull(retry, onOtherVersions?.let { PanelAction(stringResource(R.string.p2_versions_title), it) }, close)
        }
    }
    PlayerMessagePanel(title, message, actions, modifier)
}

/** One button of a [PlayerMessagePanel]; the first is the primary action. */
internal data class PanelAction(val label: String, val onClick: () -> Unit)

/** A centred panel over the video with an optional action. */
@Composable
internal fun PlayerMessagePanel(
    title: String?,
    message: String,
    actionLabel: String?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlayerMessagePanel(title, message, if (actionLabel != null) listOf(PanelAction(actionLabel, onAction)) else emptyList(), modifier)
}

/** A centred panel over the video with a row of actions (first filled, the rest outlined). */
@Composable
internal fun PlayerMessagePanel(
    title: String?,
    message: String,
    actions: List<PanelAction>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .widthIn(max = 560.dp)
            .background(Color(0xE0101010), MaterialTheme.shapes.medium)
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        title?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = Color.White) }
        Text(message, color = Color.White)
        if (actions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEachIndexed { index, action ->
                    if (index == 0) {
                        Button(onClick = action.onClick) { Text(action.label) }
                    } else {
                        OutlinedButton(onClick = action.onClick) { Text(action.label, color = Color.White) }
                    }
                }
            }
        }
    }
}
