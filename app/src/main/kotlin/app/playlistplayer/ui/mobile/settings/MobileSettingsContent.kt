package app.playlistplayer.ui.mobile.settings

import android.net.Uri
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import app.playlistplayer.feature.settings.WatchSyncUiState
import app.playlistplayer.core.sync.household.GoogleSession
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.playlistplayer.BuildConfig
import app.playlistplayer.R
import app.playlistplayer.core.player.url.LiveFormatPreference
import app.playlistplayer.feature.settings.AppTheme
import app.playlistplayer.feature.settings.PauseBufferSize
import app.playlistplayer.feature.settings.VideoScaling
import app.playlistplayer.ui.common.paletteFor
import app.playlistplayer.feature.onboarding.SourceInput
import app.playlistplayer.feature.playlists.PlaylistSummary
import app.playlistplayer.feature.playlists.SyncHealth
import app.playlistplayer.feature.settings.GuideUiState
import app.playlistplayer.feature.settings.LanguageCatalog
import app.playlistplayer.feature.settings.OverrideTestState
import app.playlistplayer.feature.settings.ParentalState
import app.playlistplayer.feature.settings.PinFormat
import app.playlistplayer.feature.settings.PinPromptRequest
import app.playlistplayer.feature.settings.QualityPreference
import app.playlistplayer.feature.settings.SettingsDialog
import app.playlistplayer.feature.settings.SettingsText
import app.playlistplayer.feature.settings.SettingsTexts
import app.playlistplayer.feature.settings.SettingsUiState
import app.playlistplayer.feature.settings.SettingsViewModel
import app.playlistplayer.feature.settings.orderedPlaylistIds
import app.playlistplayer.feature.vod.TrackLanguageCatalog
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.mobile.GlyphIcon
import app.playlistplayer.ui.mobile.MobileDimens
import kotlinx.coroutines.delay

@Composable
private fun SettingsText.resolve(): String {
    val resolved = args.map { if (it is SettingsText) it.resolve() else it }
    return stringResource(res, *resolved.toTypedArray())
}

/**
 * Phone Settings (U12, Material 3) over the same [SettingsViewModel] as TV: Playlists, Guide,
 * Playback, Content (languages, quality, PIN, adult-group suggestions, group visibility) and App.
 */
@Composable
fun MobileSettingsScreen(viewModel: SettingsViewModel, onAddPlaylist: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(modifier = modifier.fillMaxSize().testTag(MobileSettingsTags.LIST)) {
        item(key = "messages") { Messages(state, viewModel) }
        header("h-playlists", R.string.settings_section_playlists)
        playlists(state, viewModel, onAddPlaylist)
        header("h-guide", R.string.settings_section_guide)
        guide(state, viewModel)
        header("h-playback", R.string.settings_section_playback)
        playback(state, viewModel)
        header("h-content", R.string.settings_section_content)
        content(state, viewModel)
        header("h-app", R.string.settings_section_app)
        app(state, viewModel)
    }
    Overlays(state, viewModel)
}

private fun LazyListScope.header(key: String, title: Int) {
    item(key = key) {
        HorizontalDivider()
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = UiTokens.Accent,
            modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS).semantics { heading() },
        )
    }
}

@Composable
private fun Muted(text: String, color: Color = UiTokens.OnSurfaceMuted) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
private fun Messages(state: SettingsUiState, viewModel: SettingsViewModel) {
    Column(modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding)) {
        state.message?.let { Banner(SettingsTexts.message(it).resolve(), viewModel::dismissMessage) }
        state.playlists.message?.let { Banner(SettingsTexts.playlistMessage(it).resolve(), viewModel::dismissPlaylistMessage) }
        if (state.parental.resetRequired) Muted(stringResource(R.string.settings_pin_reset_required), UiTokens.Error)
    }
}

@Composable
private fun Banner(text: String, onDismiss: () -> Unit) {
    LaunchedEffect(text) {
        delay(5_000)
        onDismiss()
    }
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = UiTokens.SpaceXs)) {
        Row(modifier = Modifier.padding(UiTokens.SpaceS), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_dismiss)) }
        }
    }
}

@Composable
private fun ClickRow(title: String, onClick: () -> Unit, supporting: String? = null, value: String? = null, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = value?.let { { Text(it, style = MaterialTheme.typography.labelLarge) } },
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = MobileDimens.MinTouchTarget),
    )
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onToggle: (Boolean) -> Unit, supporting: String? = null, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier
            .clickable(enabled = enabled, role = Role.Switch) { onToggle(!checked) }
            .heightIn(min = MobileDimens.MinTouchTarget),
    )
}

@Composable
private fun StepperRow(title: String, value: String, onDecrease: () -> Unit, onIncrease: () -> Unit, supporting: String? = null) {
    val decrease = stringResource(R.string.settings_decrease)
    val increase = stringResource(R.string.settings_increase)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDecrease, modifier = Modifier.semantics { contentDescription = "$decrease $title" }) { Text("−") }
                Text(value, style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = onIncrease, modifier = Modifier.semantics { contentDescription = "$increase $title" }) { Text("+") }
            }
        },
    )
}

/** [presets] plus [current] when it is not one of them, ascending (so a stored non-preset value stays selectable). */
internal fun presetsWith(presets: List<Int>, current: Int): List<Int> = (presets + current).distinct().sorted()

/**
 * A titled single-choice setting shown as a wrapping group of chips (the mockup's control for every
 * pick-one setting). [options] are value/label pairs; the chip equal to [selected] is highlighted.
 * [extra] adds trailing content to the chip group (for example a "More…" chip).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChipChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    extra: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        supporting?.let { Muted(it) }
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs),
        ) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    enabled = enabled,
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UiTokens.Accent,
                        selectedLabelColor = UiTokens.OnAccent,
                    ),
                )
            }
            extra?.invoke()
        }
    }
}

@StringRes
private fun pauseBufferLabel(size: PauseBufferSize): Int = when (size) {
    PauseBufferSize.OFF -> R.string.settings_pause_buffer_off
    PauseBufferSize.SMALL -> R.string.settings_pause_buffer_small
    PauseBufferSize.MEDIUM -> R.string.settings_pause_buffer_medium
    PauseBufferSize.LARGE -> R.string.settings_pause_buffer_large
}

/** Short chip labels for the picture formats (the long ones are used on TV). */
@StringRes
private fun pictureChipLabel(scaling: VideoScaling): Int = when (scaling) {
    VideoScaling.FIT -> R.string.p4_pic_normal
    VideoScaling.ZOOM -> R.string.p4_pic_zoom
    VideoScaling.STRETCH -> R.string.p4_pic_stretch
    VideoScaling.R4_3 -> R.string.video_scaling_4_3
    VideoScaling.R16_9 -> R.string.video_scaling_16_9
    VideoScaling.R2_35 -> R.string.video_scaling_2_35
}

/** Picture-format chips in the mockup's order. */
private val PICTURE_FORMAT_ORDER = listOf(
    VideoScaling.FIT, VideoScaling.ZOOM, VideoScaling.STRETCH, VideoScaling.R4_3, VideoScaling.R16_9, VideoScaling.R2_35,
)

/** Quick language chips for audio / subtitles; the stored value is added when it is not one of these. */
private val QUICK_TRACK_LANGUAGES = listOf("en", "hi", "fr")

// ---- Playlists ----

private fun LazyListScope.playlists(state: SettingsUiState, viewModel: SettingsViewModel, onAddPlaylist: () -> Unit) {
    item(key = "add") {
        ListItem(
            leadingContent = { GlyphIcon("＋") },
            headlineContent = { Text(stringResource(R.string.settings_add_playlist)) },
            supportingContent = { Text(stringResource(R.string.settings_add_playlist_description)) },
            modifier = Modifier.clickable(role = Role.Button, onClick = onAddPlaylist).testTag(MobileSettingsTags.ADD_PLAYLIST),
        )
    }
    if (state.playlists.playlists.isNotEmpty()) {
        item(key = "refresh-all") { ClickRow(stringResource(R.string.settings_playlist_refresh_all), viewModel::refreshAllPlaylists) }
    } else if (state.playlists.isEmpty) {
        item(key = "empty") { Column(Modifier.padding(MobileDimens.ScreenPadding)) { Muted(stringResource(R.string.settings_playlists_empty)) } }
    }
    items(playlistsInOrder(state), key = { "p-${it.id}" }) { PlaylistCard(it, it.id in state.playlists.busy, viewModel) }
    item(key = "playlist-refresh-every") {
        val hours = state.preferences.sync.refreshIntervalHours
        ChipChoiceRow(
            title = stringResource(R.string.p4_playlist_refresh_every),
            options = presetsWith(SettingsTexts.REFRESH_PRESETS_HOURS, hours).map { it to stringResource(R.string.settings_app_hours, it) },
            selected = hours,
            onSelect = viewModel::setRefreshInterval,
        )
    }
}

private fun playlistsInOrder(state: SettingsUiState): List<PlaylistSummary> {
    val byId = state.playlists.playlists.associateBy { it.id }
    return orderedPlaylistIds(byId.keys.toList(), state.preferences.playlistOrder).mapNotNull(byId::get)
}

@Composable
private fun PlaylistCard(summary: PlaylistSummary, busy: Boolean, viewModel: SettingsViewModel) {
    var renaming by rememberSaveable(summary.id) { mutableStateOf(false) }
    var editing by rememberSaveable(summary.id) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)) {
        Column(modifier = Modifier.padding(UiTokens.SpaceM), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(summary.name, style = MaterialTheme.typography.titleMedium)
            val color = when (summary.health) {
                SyncHealth.Ok -> UiTokens.Success
                SyncHealth.NeverSynced -> UiTokens.OnSurfaceMuted
                SyncHealth.UsingCachedCopy -> UiTokens.Warning
                SyncHealth.Failed -> UiTokens.Error
            }
            Muted(SettingsTexts.health(summary).resolve(), color)
            summary.warning?.let { Muted(it, UiTokens.Warning) }
            SettingsTexts.freshness(summary).forEach { Muted(it.resolve()) }
            SettingsTexts.account(summary).forEach { Muted(it.resolve(), if (summary.accountExpired) UiTokens.Error else UiTokens.OnSurfaceMuted) }
            Muted(SettingsTexts.counts(summary).resolve())
            SettingsTexts.household(summary)?.let { Muted(it.resolve()) }
            if (summary.household != null) {
                TextButton(onClick = { viewModel.syncHousehold(summary.id) }) { Text(stringResource(R.string.settings_household_sync_now)) }
            }
            if (busy) Muted(stringResource(R.string.settings_working))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_playlist_xtream), style = MaterialTheme.typography.bodyLarge)
                    Muted(
                        stringResource(
                            if (summary.xtreamAvailable || summary.xtreamEnabled) R.string.settings_playlist_xtream_description else R.string.settings_playlist_xtream_unavailable,
                        ),
                    )
                }
                Switch(
                    checked = summary.xtreamEnabled,
                    onCheckedChange = { viewModel.setXtreamEnabled(summary.id, it) },
                    enabled = !busy && (summary.xtreamAvailable || summary.xtreamEnabled),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                TextButton(onClick = { viewModel.movePlaylist(summary.id, -1) }) { Text(stringResource(R.string.settings_playlist_move_up)) }
                TextButton(onClick = { viewModel.movePlaylist(summary.id, 1) }) { Text(stringResource(R.string.settings_playlist_move_down)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                TextButton(onClick = { viewModel.refreshPlaylist(summary.id) }, enabled = !busy) { Text(stringResource(R.string.settings_playlist_refresh)) }
                TextButton(onClick = { renaming = true }, enabled = !busy) { Text(stringResource(R.string.settings_playlist_rename)) }
                TextButton(onClick = { editing = true }, enabled = !busy) { Text(stringResource(R.string.settings_playlist_edit_source)) }
                TextButton(onClick = { viewModel.requestRemovePlaylist(summary.id) }, enabled = !busy) { Text(stringResource(R.string.settings_playlist_remove)) }
            }
        }
    }
    if (renaming) {
        TextEntryDialog(
            title = stringResource(R.string.settings_playlist_rename),
            label = stringResource(R.string.settings_playlist_name_label),
            initial = summary.name,
            onSave = {
                renaming = false
                viewModel.renamePlaylist(summary.id, it)
            },
            onCancel = { renaming = false },
        )
    }
    if (editing) {
        EditSourceDialog(onSave = {
            editing = false
            viewModel.editPlaylistSource(summary.id, it)
        }, onCancel = { editing = false })
    }
}

@Composable
private fun TextEntryDialog(
    title: String,
    label: String,
    initial: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
    supporting: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    extra: (@Composable (String) -> Unit)? = null,
) {
    var value by rememberSaveable(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier.fillMaxWidth(),
                )
                supporting?.let { Muted(it) }
                extra?.invoke(value)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text(stringResource(R.string.settings_save)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Composable
private fun EditSourceDialog(onSave: (SourceInput) -> Unit, onCancel: () -> Unit) {
    var drive by rememberSaveable { mutableStateOf(true) }
    var value by rememberSaveable { mutableStateOf("") }
    val label = stringResource(if (drive) R.string.settings_playlist_source_drive else R.string.settings_playlist_source_url)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.settings_playlist_edit_source)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                Muted(stringResource(R.string.settings_playlist_source_hint))
                OutlinedButton(onClick = { drive = !drive }) { Text(stringResource(R.string.settings_playlist_source_type) + ": " + label) }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (drive) KeyboardType.Ascii else KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(if (drive) SourceInput.DriveId(value.trim()) else SourceInput.M3uUrl(value.trim())) }, enabled = value.isNotBlank()) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

// ---- Guide ----

private fun LazyListScope.guide(state: SettingsUiState, viewModel: SettingsViewModel) {
    item(key = "guide-intro") {
        Column(Modifier.padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)) { Muted(stringResource(R.string.p4_guide_intro)) }
    }
    items(state.playlists.playlists, key = { "g-${it.id}" }) { summary ->
        GuideRow(summary, state.guide[summary.id] ?: GuideUiState(summary.id), viewModel)
    }
    item(key = "apply-curated") {
        OutlinedButton(
            onClick = viewModel::applyCuratedGuideToAll,
            modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding).heightIn(min = MobileDimens.MinTouchTarget),
        ) { Text(stringResource(R.string.settings_guide_apply_curated)) }
    }
    item(key = "offset") {
        val offset = state.preferences.playback.catchupOffsetHours
        StepperRow(
            title = stringResource(R.string.settings_guide_catchup_offset),
            supporting = stringResource(R.string.settings_guide_catchup_offset_description),
            value = stringResource(R.string.settings_hours_signed, SettingsTexts.signedHours(offset)),
            onDecrease = { viewModel.setCatchupOffsetHours(offset - 1) },
            onIncrease = { viewModel.setCatchupOffsetHours(offset + 1) },
        )
    }
}

/** One playlist's guide, edited inline: URL field, Test, Save, Refresh guide (and "Use provider guide" when an override is set). */
@Composable
private fun GuideRow(summary: PlaylistSummary, guide: GuideUiState, viewModel: SettingsViewModel) {
    LaunchedEffect(summary.id) { viewModel.openGuide(summary.id) }
    // Re-seeded when the stored override loads or changes (save, "use curated on all").
    var url by rememberSaveable(summary.id, guide.overrideLoaded, guide.overrideUrl) { mutableStateOf(guide.overrideUrl.orEmpty()) }
    val lines = SettingsTexts.guideStatus(guide.status).map { it.resolve() }
    val testText = when (val test = guide.test) {
        OverrideTestState.Idle -> null
        OverrideTestState.Running -> stringResource(R.string.settings_guide_testing)
        is OverrideTestState.Done -> SettingsTexts.testResult(test.result).resolve()
    }
    val running = guide.test == OverrideTestState.Running
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)) {
        Column(modifier = Modifier.padding(UiTokens.SpaceM), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(summary.name, style = MaterialTheme.typography.titleMedium)
            lines.forEach { Muted(it) }
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.p4_guide_url_label)) },
                singleLine = true,
                enabled = guide.overrideLoaded,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            testText?.let { Muted(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { viewModel.testOverride(summary.id, url) },
                    enabled = url.isNotBlank() && !running,
                    modifier = Modifier.heightIn(min = MobileDimens.MinTouchTarget),
                ) { Text(stringResource(R.string.settings_guide_test)) }
                Button(
                    onClick = { viewModel.saveOverride(summary.id, url) },
                    enabled = guide.overrideLoaded && !guide.saving && !running,
                    modifier = Modifier.heightIn(min = MobileDimens.MinTouchTarget),
                ) { Text(stringResource(R.string.settings_save)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                TextButton(onClick = { viewModel.refreshGuide(summary.id) }) { Text(stringResource(R.string.settings_guide_refresh)) }
                if (guide.status?.overrideSet == true) {
                    TextButton(onClick = { viewModel.clearOverride(summary.id) }) { Text(stringResource(R.string.settings_guide_clear)) }
                }
            }
        }
    }
}

// ---- Playback ----

private fun LazyListScope.playback(state: SettingsUiState, viewModel: SettingsViewModel) {
    val playback = state.preferences.playback
    item(key = "pause-buffer") {
        ChipChoiceRow(
            title = stringResource(R.string.settings_pause_buffer),
            supporting = stringResource(R.string.settings_pause_buffer_description),
            options = PauseBufferSize.entries.map { it to stringResource(pauseBufferLabel(it)) },
            selected = playback.pauseBuffer,
            onSelect = viewModel::setPauseBuffer,
        )
    }
    item(key = "live-picture-format") {
        ChipChoiceRow(
            title = stringResource(R.string.settings_live_picture_format),
            supporting = stringResource(R.string.settings_live_picture_format_description),
            options = PICTURE_FORMAT_ORDER.map { it to stringResource(pictureChipLabel(it)) },
            selected = playback.liveVideoScaling,
            onSelect = viewModel::setLiveVideoScaling,
        )
    }
    item(key = "vod-picture-format") {
        ChipChoiceRow(
            title = stringResource(R.string.settings_vod_picture_format),
            supporting = stringResource(R.string.settings_vod_picture_format_description),
            options = PICTURE_FORMAT_ORDER.map { it to stringResource(pictureChipLabel(it)) },
            selected = playback.videoScaling,
            onSelect = viewModel::setVideoScaling,
        )
    }
    item(key = "format") {
        ChipChoiceRow(
            title = stringResource(R.string.settings_playback_live_format),
            supporting = if (!state.hlsAllowed) stringResource(R.string.settings_playback_hls_unavailable) else null,
            options = LiveFormatPreference.entries.map { it to stringResource(SettingsTexts.liveFormat(it)) },
            selected = playback.liveFormat,
            onSelect = viewModel::setLiveFormat,
        )
    }
    item(key = "mfr") {
        ToggleRow(
            stringResource(R.string.settings_playback_match_frame_rate),
            playback.matchFrameRate,
            viewModel::setMatchFrameRate,
            stringResource(R.string.settings_playback_match_frame_rate_description),
        )
    }
    item(key = "clock") {
        ToggleRow(
            stringResource(R.string.settings_playback_show_clock),
            playback.showClock,
            viewModel::setShowClock,
            stringResource(R.string.settings_playback_show_clock_description),
        )
    }
    item(key = "video-info") {
        ToggleRow(
            stringResource(R.string.settings_playback_show_video_info),
            playback.showVideoInfo,
            viewModel::setShowVideoInfo,
            stringResource(R.string.settings_playback_show_video_info_description),
        )
    }
    item(key = "vod-diagnostics") {
        ToggleRow(
            stringResource(R.string.settings_playback_vod_diagnostics),
            playback.showVodDiagnostics,
            viewModel::setShowVodDiagnostics,
            stringResource(R.string.settings_playback_vod_diagnostics_description),
        )
    }
    item(key = "tunnel") {
        ToggleRow(
            stringResource(R.string.settings_playback_tunneling),
            playback.tunneling,
            viewModel::setTunneling,
            stringResource(R.string.settings_playback_tunneling_description),
        )
    }
    item(key = "audio-language") {
        var picking by rememberSaveable { mutableStateOf(false) }
        val device = stringResource(R.string.settings_playback_audio_device)
        val codes = (QUICK_TRACK_LANGUAGES + listOfNotNull(playback.audioLanguage)).distinct()
        ChipChoiceRow(
            title = stringResource(R.string.settings_playback_audio_language),
            supporting = stringResource(R.string.settings_playback_audio_language_description),
            options = listOf<Pair<String?, String>>(null to device) + codes.map { it to TrackLanguageCatalog.label(it) },
            selected = playback.audioLanguage,
            onSelect = viewModel::setAudioLanguage,
            extra = { MoreChip { picking = true } },
        )
        if (picking) {
            TrackLanguageDialog(
                title = stringResource(R.string.settings_playback_audio_language),
                noneLabel = device,
                selected = playback.audioLanguage,
                onPick = { picking = false; viewModel.setAudioLanguage(it) },
                onCancel = { picking = false },
            )
        }
    }
    item(key = "subtitle-language") {
        var picking by rememberSaveable { mutableStateOf(false) }
        val off = stringResource(R.string.settings_playback_subtitles_off)
        val codes = (QUICK_TRACK_LANGUAGES.take(2) + listOfNotNull(playback.subtitleLanguage)).distinct()
        ChipChoiceRow(
            title = stringResource(R.string.settings_playback_subtitles),
            supporting = stringResource(R.string.settings_playback_subtitles_description),
            options = listOf<Pair<String?, String>>(null to off) + codes.map { it to TrackLanguageCatalog.label(it) },
            selected = playback.subtitleLanguage,
            onSelect = viewModel::setSubtitleLanguage,
            extra = { MoreChip { picking = true } },
        )
        if (picking) {
            TrackLanguageDialog(
                title = stringResource(R.string.settings_playback_subtitles),
                noneLabel = off,
                selected = playback.subtitleLanguage,
                onPick = { picking = false; viewModel.setSubtitleLanguage(it) },
                onCancel = { picking = false },
            )
        }
    }
}

/** The trailing "More…" chip that opens the full language list. */
@Composable
private fun MoreChip(onClick: () -> Unit) {
    FilterChip(selected = false, onClick = onClick, label = { Text(stringResource(R.string.p4_choice_more)) })
}

/** Audio / subtitle language picker: [noneLabel] (device language / Off) first, then the catalog. */
@Composable
private fun TrackLanguageDialog(title: String, noneLabel: String, selected: String?, onPick: (String?) -> Unit, onCancel: () -> Unit) {
    val codes = remember(selected) { (listOfNotNull(selected) + TrackLanguageCatalog.codes).distinct() }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                item(key = "none") {
                    ListItem(
                        headlineContent = { Text(noneLabel) },
                        trailingContent = if (selected == null) ({ Text("✓") }) else null,
                        modifier = Modifier.clickable(role = Role.RadioButton) { onPick(null) }.heightIn(min = MobileDimens.MinTouchTarget),
                    )
                }
                items(codes, key = { it }) { code ->
                    ListItem(
                        headlineContent = { Text(TrackLanguageCatalog.label(code)) },
                        trailingContent = { Text(if (code == selected) "✓" else code) },
                        modifier = Modifier.clickable(role = Role.RadioButton) { onPick(code) }.heightIn(min = MobileDimens.MinTouchTarget),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

// ---- Content ----

private fun LazyListScope.content(state: SettingsUiState, viewModel: SettingsViewModel) {
    val languages = state.preferences.content.languages
    item(key = "lang-h") {
        ListItem(
            headlineContent = { Text(stringResource(R.string.settings_content_languages)) },
            supportingContent = { Text(stringResource(R.string.settings_content_languages_description)) },
        )
    }
    itemsIndexed(languages, key = { _, code -> "l-$code" }) { index, code ->
        val up = stringResource(R.string.settings_content_move_up)
        val down = stringResource(R.string.settings_content_move_down)
        val remove = stringResource(R.string.settings_content_remove_language)
        ListItem(
            headlineContent = { Text(stringResource(R.string.settings_content_language_position, index + 1, LanguageCatalog.label(code))) },
            trailingContent = {
                Row {
                    TextButton(onClick = { viewModel.moveLanguageUp(index) }, enabled = index > 0, modifier = Modifier.semantics { contentDescription = up }) { Text("▲") }
                    TextButton(onClick = { viewModel.moveLanguageDown(index) }, enabled = index < languages.lastIndex, modifier = Modifier.semantics { contentDescription = down }) { Text("▼") }
                    TextButton(onClick = { viewModel.removeLanguage(code) }, enabled = languages.size > 1, modifier = Modifier.semantics { contentDescription = remove }) { Text("✕") }
                }
            },
        )
    }
    item(key = "lang-add") {
        var adding by rememberSaveable { mutableStateOf(false) }
        ClickRow(stringResource(R.string.settings_content_add_language), { adding = true })
        if (adding) {
            AddLanguageDialog(languages, onAdd = {
                adding = false
                viewModel.addLanguage(it)
            }, onCancel = { adding = false })
        }
    }
    item(key = "quality") {
        ChipChoiceRow(
            title = stringResource(R.string.settings_content_quality),
            options = QualityPreference.entries.map { it to stringResource(SettingsTexts.quality(it)) },
            selected = state.preferences.content.quality,
            onSelect = viewModel::setQuality,
        )
    }
    item(key = "pin") { PinRow(state, viewModel) }
    if (state.suggestions.isNotEmpty()) {
        item(key = "suggestions") { Suggestions(state, viewModel) }
    }
    groupVisibility(state, viewModel)
}

/**
 * Group visibility, inline: per playlist a "Show groups" row that expands to one switch per group.
 * Each switch goes through [SettingsViewModel.setGroupLocked], which asks for the PIN (the PIN
 * prompt is shown by [Overlays]) when the session is locked.
 */
private fun LazyListScope.groupVisibility(state: SettingsUiState, viewModel: SettingsViewModel) {
    val open = state.groupVisibility
    state.playlists.playlists.forEach { summary ->
        val expanded = open?.playlistId == summary.id
        item(key = "vis-${summary.id}") {
            ClickRow(
                title = stringResource(R.string.settings_content_group_visibility),
                supporting = summary.name,
                value = stringResource(if (expanded) R.string.p4_groups_hide else R.string.p4_groups_show),
                onClick = { if (expanded) viewModel.closeGroupVisibility() else viewModel.openGroupVisibility(summary.id) },
                enabled = !state.parental.resetRequired,
            )
        }
        if (expanded && open != null) {
            when {
                open.loading -> item(key = "vis-${summary.id}-loading") { Column(Modifier.padding(horizontal = MobileDimens.ScreenPadding)) { Muted(stringResource(R.string.common_loading)) } }
                open.rows.isEmpty() -> item(key = "vis-${summary.id}-empty") { Column(Modifier.padding(horizontal = MobileDimens.ScreenPadding)) { Muted(stringResource(R.string.settings_groups_empty)) } }
                else -> {
                    item(key = "vis-${summary.id}-hint") { Column(Modifier.padding(horizontal = MobileDimens.ScreenPadding)) { Muted(stringResource(R.string.p4_groups_hint)) } }
                    items(open.rows, key = { "vis-${summary.id}-${it.group.key}" }) { row ->
                        ListItem(
                            headlineContent = { Text(row.group.name) },
                            supportingContent = { Text(stringResource(SettingsTexts.groupKind(row.group.kind))) },
                            trailingContent = { Switch(checked = row.locked, onCheckedChange = null) },
                            modifier = Modifier.clickable(role = Role.Switch) { viewModel.setGroupLocked(row.group, !row.locked) },
                        )
                    }
                }
            }
        }
    }
}

private enum class PinMode { Set, Change, Remove }

@Composable
private fun PinRow(state: SettingsUiState, viewModel: SettingsViewModel) {
    var mode by rememberSaveable { mutableStateOf<PinMode?>(null) }
    Column(modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS)) {
        Text(stringResource(R.string.settings_content_pin), style = MaterialTheme.typography.bodyLarge)
        Muted(SettingsTexts.parental(state.parental).resolve(), if (state.parental.resetRequired) UiTokens.Error else UiTokens.OnSurfaceMuted)
        if (!state.parental.resetRequired) {
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                if (!state.parental.hasPin) {
                    TextButton(onClick = { mode = PinMode.Set }) { Text(stringResource(R.string.settings_pin_set)) }
                } else {
                    TextButton(onClick = { mode = PinMode.Change }) { Text(stringResource(R.string.settings_pin_change)) }
                    TextButton(onClick = { mode = PinMode.Remove }) { Text(stringResource(R.string.settings_pin_remove)) }
                    if (state.parental.state is ParentalState.Unlocked) {
                        TextButton(onClick = viewModel::lockNow) { Text(stringResource(R.string.settings_pin_lock_now)) }
                    }
                }
            }
        }
    }
    mode?.let { m ->
        PinEditorDialog(m, onDone = { current, new, confirm ->
            mode = null
            when (m) {
                PinMode.Set -> viewModel.setPin(new, confirm)
                PinMode.Change -> viewModel.changePin(current, new, confirm)
                PinMode.Remove -> viewModel.removePin(current)
            }
        }, onCancel = { mode = null })
    }
}

@Composable
private fun PinField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter { it in '0'..'9' }.take(PinFormat.MAX_LENGTH)) },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun PinEditorDialog(mode: PinMode, onDone: (String, String, String) -> Unit, onCancel: () -> Unit) {
    var current by rememberSaveable { mutableStateOf("") }
    var new by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    val ready = when (mode) {
        PinMode.Set -> new.length >= PinFormat.MIN_LENGTH && confirm.isNotEmpty()
        PinMode.Change -> current.isNotEmpty() && new.length >= PinFormat.MIN_LENGTH && confirm.isNotEmpty()
        PinMode.Remove -> current.isNotEmpty()
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                stringResource(
                    when (mode) {
                        PinMode.Set -> R.string.settings_pin_set
                        PinMode.Change -> R.string.settings_pin_change
                        PinMode.Remove -> R.string.settings_pin_remove
                    },
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                if (mode != PinMode.Set) PinField(current, { current = it }, stringResource(R.string.settings_pin_enter_current))
                if (mode != PinMode.Remove) {
                    PinField(new, { new = it }, stringResource(R.string.settings_pin_enter_new))
                    PinField(confirm, { confirm = it }, stringResource(R.string.settings_pin_enter_confirm))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(current, new, confirm) }, enabled = ready) { Text(stringResource(R.string.settings_save)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Composable
private fun Suggestions(state: SettingsUiState, viewModel: SettingsViewModel) {
    val names = state.playlists.playlists.associate { it.id to it.name }
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)) {
        Column(modifier = Modifier.padding(UiTokens.SpaceM), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(stringResource(R.string.settings_suggestions_title), style = MaterialTheme.typography.titleSmall)
            Muted(stringResource(R.string.settings_suggestions_description))
            state.suggestions.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_suggestion_item, names[s.group.playlistId].orEmpty(), s.displayName), modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.confirmSuggestions(setOf(s.group)) }) { Text(stringResource(R.string.settings_suggestion_lock)) }
                }
            }
            Row {
                TextButton(onClick = { viewModel.confirmSuggestions() }) { Text(stringResource(R.string.settings_suggestions_lock_all)) }
                TextButton(onClick = viewModel::dismissSuggestions) { Text(stringResource(R.string.settings_suggestions_dismiss)) }
            }
        }
    }
}

@Composable
private fun AddLanguageDialog(existing: List<String>, onAdd: (String) -> Unit, onCancel: () -> Unit) {
    var custom by rememberSaveable { mutableStateOf("") }
    val options = remember(existing) { LanguageCatalog.options.filter { it.code !in existing } }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.settings_content_add_language)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(options, key = { it.code }) { option ->
                        ListItem(
                            headlineContent = { Text(option.label) },
                            trailingContent = { Text(option.code) },
                            modifier = Modifier.clickable(role = Role.Button) { onAdd(option.code) },
                        )
                    }
                }
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    label = { Text(stringResource(R.string.settings_content_language_code)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(custom) }, enabled = custom.isNotBlank()) { Text(stringResource(R.string.settings_content_add_language)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

// ---- App ----

private fun LazyListScope.app(state: SettingsUiState, viewModel: SettingsViewModel) {
    val sync = state.preferences.sync
    item(key = "theme") { ThemeCards(state.preferences.theme, viewModel::setTheme) }
    item(key = "guide-refresh") {
        ChipChoiceRow(
            title = stringResource(R.string.settings_app_guide_refresh_interval),
            options = presetsWith(SettingsTexts.GUIDE_REFRESH_PRESETS_HOURS, sync.guideRefreshHours).map { it to stringResource(R.string.settings_app_hours, it) },
            selected = sync.guideRefreshHours,
            onSelect = viewModel::setGuideRefreshInterval,
        )
    }
    item(key = "stale") {
        ChipChoiceRow(
            title = stringResource(R.string.settings_app_stale_warning),
            options = presetsWith(SettingsTexts.STALE_PRESETS_DAYS, sync.staleWarningDays).map { it to stringResource(R.string.settings_app_days, it) },
            selected = sync.staleWarningDays,
            onSelect = viewModel::setStaleWarningDays,
        )
    }
    item(key = "watch-sync") { WatchSyncCard(state.watchSync, viewModel) }
    item(key = "reset") {
        ClickRow(
            title = stringResource(R.string.settings_app_reset),
            supporting = stringResource(R.string.settings_app_reset_description),
            onClick = viewModel::requestResetApp,
            enabled = !state.resetting,
        )
    }
    item(key = "version") {
        Text(
            text = stringResource(R.string.p4_app_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
            color = UiTokens.OnSurfaceMuted,
            modifier = Modifier.padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceM),
        )
    }
}

/** Theme picker: one swatch card per theme (surface, accent and text colours of that palette). */
@Composable
private fun ThemeCards(selected: AppTheme, onSelect: (AppTheme) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
    ) {
        Text(stringResource(R.string.settings_app_theme), style = MaterialTheme.typography.bodyLarge)
        Row(modifier = Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
            AppTheme.entries.forEach { theme ->
                val palette = paletteFor(theme)
                val shape = RoundedCornerShape(16.dp)
                val on = theme == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(palette.background, shape)
                        .border(2.dp, if (on) palette.accent else Color.Transparent, shape)
                        .clickable(role = Role.RadioButton) { onSelect(theme) }
                        .padding(UiTokens.SpaceS + UiTokens.SpaceXs),
                    verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                        listOf(palette.surface, palette.accent, palette.onBackground).forEach { swatch ->
                            Box(Modifier.size(22.dp).background(swatch, RoundedCornerShape(6.dp)))
                        }
                    }
                    Text(
                        text = stringResource(SettingsTexts.theme(theme)),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.onBackground,
                    )
                }
            }
        }
    }
}

// ---- Overlays ----

@Composable
private fun Overlays(state: SettingsUiState, viewModel: SettingsViewModel) {
    when (val dialog = state.dialog) {
        is SettingsDialog.ConfirmRemovePlaylist -> ConfirmDialog(
            stringResource(R.string.settings_confirm_remove_title, dialog.name),
            stringResource(R.string.settings_confirm_remove_message),
            stringResource(R.string.settings_remove),
            viewModel::confirmDialog,
            viewModel::dismissDialog,
        )
        SettingsDialog.ConfirmResetApp -> ConfirmDialog(
            stringResource(R.string.settings_confirm_reset_title),
            stringResource(R.string.settings_confirm_reset_message),
            stringResource(R.string.settings_reset),
            viewModel::confirmDialog,
            viewModel::dismissDialog,
        )
        null -> Unit
    }
    state.pinPrompt?.let { MobilePinPromptDialog(it, viewModel::submitPin, viewModel::cancelPin) }
}

@Composable
private fun ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = UiTokens.Error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

/** The parental gate prompt (Settings, and the root's global prompt). */
@Composable
internal fun MobilePinPromptDialog(request: PinPromptRequest, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var pin by remember(request.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.settings_pin_prompt_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                Text(stringResource(SettingsTexts.action(request.action)))
                SettingsTexts.authorization(request.reason)?.let { Muted(it.resolve(), UiTokens.Error) }
                PinField(pin, { pin = it }, stringResource(R.string.settings_pin_prompt_title), Modifier.testTag(MobileSettingsTags.PIN_FIELD))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(pin) }, enabled = pin.length >= PinFormat.MIN_LENGTH) { Text(stringResource(R.string.settings_pin_ok)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Composable
private fun WatchSyncCard(watch: WatchSyncUiState, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)) {
        Column(modifier = Modifier.padding(UiTokens.SpaceM), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(stringResource(R.string.settings_watch_sync_title), style = MaterialTheme.typography.titleMedium)
            val signIn = watch.signIn
            when (val account = watch.account) {
                GoogleSession.State.Unavailable -> Muted(stringResource(R.string.settings_watch_sync_unavailable))
                GoogleSession.State.SignedOut -> {
                    Muted(stringResource(R.string.settings_watch_sync_description))
                    if (signIn == null) {
                        OutlinedButton(onClick = viewModel::startWatchSyncSignIn) { Text(stringResource(R.string.settings_watch_sync_set_up)) }
                    }
                }
                is GoogleSession.State.SignedIn -> {
                    Muted(
                        account.email?.let { stringResource(R.string.settings_watch_sync_signed_in, it) }
                            ?: stringResource(R.string.settings_watch_sync_signed_in_unknown),
                        UiTokens.Success,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                        TextButton(onClick = viewModel::syncWatchListsNow, enabled = !watch.syncing) {
                            Text(stringResource(if (watch.syncing) R.string.settings_watch_sync_syncing else R.string.settings_watch_sync_sync_now))
                        }
                        TextButton(onClick = viewModel::signOutWatchSync) { Text(stringResource(R.string.settings_watch_sync_sign_out)) }
                    }
                }
            }
            if (signIn != null) {
                Muted(stringResource(R.string.settings_watch_sync_step, signIn.url))
                Text(signIn.userCode, style = MaterialTheme.typography.headlineMedium)
                Muted(stringResource(R.string.settings_watch_sync_waiting))
                Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(signIn.url))) }
                    }) { Text(stringResource(R.string.settings_watch_sync_open_page)) }
                    TextButton(onClick = viewModel::cancelWatchSyncSignIn) { Text(stringResource(R.string.settings_watch_sync_cancel)) }
                }
            }
        }
    }
}
