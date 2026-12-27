package app.playlistplayer.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.playlistplayer.BuildConfig
import app.playlistplayer.R
import app.playlistplayer.core.sync.household.GoogleSession
import app.playlistplayer.feature.settings.PauseBufferSize
import app.playlistplayer.feature.settings.SettingsDialog
import app.playlistplayer.feature.settings.SettingsTexts
import app.playlistplayer.feature.settings.SettingsUiState
import app.playlistplayer.feature.settings.SettingsViewModel
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.theme.TvDensity
import app.playlistplayer.ui.tv.theme.TvDimens
import android.view.KeyEvent as AndroidKeyEvent

/** Settings sections, in rail order. */
enum class SettingsSection(val titleRes: Int, val infoRes: Int) {
    Playlists(R.string.settings_section_playlists, R.string.settings_rail_info_playlists),
    Guide(R.string.settings_section_guide, R.string.settings_rail_info_guide),
    Playback(R.string.settings_section_playback, R.string.settings_rail_info_playback),
    Content(R.string.settings_section_content, R.string.settings_rail_info_content),
    App(R.string.settings_section_app, R.string.settings_rail_info_app),
}

/**
 * TV Settings (U12): a section list on the left and the section on the right, all D-pad
 * reachable. Dialogs: PIN prompt (numeric pad), PIN editor, confirmations, text entry.
 *
 * @param onAddPlaylist opens the onboarding flow ("Add playlist").
 */
@Composable
fun TvSettingsScreen(viewModel: SettingsViewModel, onAddPlaylist: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(SettingsSection.Playlists) }
    var infoToast by remember { mutableStateOf<String?>(null) }
    var contentHasFocus by remember { mutableStateOf(false) }
    val railFocus = remember { FocusRequester() }
    val summaries = railSummaries(state)
    val railInfo = SettingsSection.entries.associateWith { stringResource(it.infoRes) }
    // Back from a row returns to the category list; from the list it leaves Settings (shell).
    BackHandler(enabled = contentHasFocus) { runCatching { railFocus.requestFocus() } }
    CompositionLocalProvider(LocalSettingInfo provides { text -> infoToast = text }) {
        Box(modifier = modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize().padding(TvDimens.ScreenPadding), horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceL)) {
                SettingsSectionRail(
                    section = section,
                    onSelect = { section = it },
                    summaries = summaries,
                    onInfo = { infoToast = railInfo[it] },
                    selectedFocus = railFocus,
                )
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight().onFocusChanged { contentHasFocus = it.hasFocus },
                    verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
                ) {
                    Text(
                        text = stringResource(section.titleRes),
                        style = MaterialTheme.typography.headlineMedium,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UiTokens.OnBackground,
                        modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp).semantics { heading() },
                    )
                    Messages(state, viewModel)
                    LazyColumn(
                        modifier = Modifier.weight(1f).testTag(TvSettingsTags.CONTENT),
                        // Room for the focus border and the 1.02 scale of the rows, which would otherwise clip.
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        when (section) {
                            SettingsSection.Playlists -> playlistsSection(state, viewModel, onAddPlaylist)
                            SettingsSection.Guide -> guideSection(state, viewModel)
                            SettingsSection.Playback -> playbackSection(state, viewModel)
                            SettingsSection.Content -> contentSection(state, viewModel)
                            SettingsSection.App -> appSection(state, viewModel)
                        }
                    }
                    TvSettingsKeyHints(modifier = Modifier.padding(start = 6.dp, top = 2.dp))
                }
            }
            infoToast?.let { text ->
                TvSettingsToast(
                    text = text,
                    onDismiss = { infoToast = null },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
                )
            }
        }
    }
    Overlays(state, viewModel)
}

/** Live one-line summary under each category (mockup: "3 sources · refresh every 6 h"). */
@Composable
private fun railSummaries(state: SettingsUiState): Map<SettingsSection, String> {
    val prefs = state.preferences
    val playlists = state.playlists.playlists
    val refreshHours = prefs.sync.refreshIntervalHours
    val playlistsText = when (playlists.size) {
        0 -> stringResource(R.string.settings_rail_playlists_none)
        1 -> stringResource(R.string.settings_rail_playlists_one, refreshHours)
        else -> stringResource(R.string.settings_rail_playlists_many, playlists.size, refreshHours)
    }
    val guideHours = prefs.sync.guideRefreshHours
    val customGuide = playlists.any { state.guide[it.id]?.status?.overrideSet == true }
    val guideText = stringResource(
        if (customGuide) R.string.settings_rail_guide_custom else R.string.settings_rail_guide_provider,
        guideHours,
    )
    val playback = prefs.playback
    val pause = stringResource(
        when (playback.pauseBuffer) {
            PauseBufferSize.OFF -> R.string.settings_pause_buffer_off
            PauseBufferSize.SMALL -> R.string.settings_pause_buffer_small
            PauseBufferSize.MEDIUM -> R.string.settings_pause_buffer_medium
            PauseBufferSize.LARGE -> R.string.settings_pause_buffer_large
        },
    ).substringBefore(' ').lowercase()
    val playbackText = stringResource(
        R.string.settings_rail_playback,
        stringResource(SettingsTexts.liveFormat(playback.liveFormat)),
        pause,
        stringResource(R.string.settings_hours_signed, SettingsTexts.signedHours(playback.catchupOffsetHours)),
    )
    val languages = prefs.content.languages.size
    val quality = stringResource(SettingsTexts.quality(prefs.content.quality))
    val contentBase = if (languages == 1) {
        stringResource(R.string.settings_rail_content_one, quality)
    } else {
        stringResource(R.string.settings_rail_content_many, languages, quality)
    }
    val contentText = if (state.parental.hasPin) stringResource(R.string.settings_rail_pin_on, contentBase) else contentBase
    val theme = stringResource(SettingsTexts.theme(prefs.theme))
    val appText = when (state.watchSync.account) {
        is GoogleSession.State.SignedIn -> stringResource(R.string.settings_rail_app, theme, stringResource(R.string.settings_rail_sync_on))
        GoogleSession.State.SignedOut -> stringResource(R.string.settings_rail_app, theme, stringResource(R.string.settings_rail_sync_off))
        else -> theme
    }
    return mapOf(
        SettingsSection.Playlists to playlistsText,
        SettingsSection.Guide to guideText,
        SettingsSection.Playback to playbackText,
        SettingsSection.Content to contentText,
        SettingsSection.App to appText,
    )
}

@Composable
internal fun SettingsSectionRail(
    section: SettingsSection,
    summaries: Map<SettingsSection, String> = emptyMap(),
    onInfo: (SettingsSection) -> Unit = {},
    selectedFocus: FocusRequester? = null,
    onSelect: (SettingsSection) -> Unit,
) {
    Column(
        modifier = Modifier.width(240.dp).fillMaxHeight().testTag(TvSettingsTags.SECTIONS),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineMedium,
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = UiTokens.OnBackground,
            modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
        )
        SettingsSection.entries.forEach { entry ->
            val selected = entry == section
            val summary = summaries[entry]
            Surface(
                onClick = { onSelect(entry) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (summary != null) 60.dp else 52.dp)
                    .then(if (selected && selectedFocus != null) Modifier.focusRequester(selectedFocus) else Modifier)
                    .onPreviewKeyEvent { event ->
                        if (event.nativeKeyEvent.keyCode != AndroidKeyEvent.KEYCODE_INFO) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyUp) onInfo(entry)
                        true
                    }
                    .onFocusChanged { if (it.isFocused) onSelect(entry) },
                shape = ClickableSurfaceDefaults.shape(TvDensity.CardShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (selected) UiTokens.SurfaceVariant else Color.Transparent,
                    contentColor = UiTokens.OnBackground,
                    focusedContainerColor = UiTokens.SurfaceFocused,
                    focusedContentColor = UiTokens.OnBackground,
                    pressedContainerColor = UiTokens.SurfaceFocused,
                    pressedContentColor = UiTokens.OnBackground,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                border = ClickableSurfaceDefaults.border(focusedBorder = TvDimens.FocusBorder),
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(3.dp)
                            .height(26.dp)
                            .background(UiTokens.Accent, RoundedCornerShape(1.5.dp)),
                    )
                }
                Column(
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stringResource(entry.titleRes),
                        style = MaterialTheme.typography.titleLarge,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UiTokens.OnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (summary != null) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 10.5.sp,
                            color = UiTokens.OnSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.settings_app_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
            color = UiTokens.OnSurfaceMuted,
            modifier = Modifier.padding(horizontal = UiTokens.SpaceM),
        )
    }
}

@Composable
private fun Messages(state: SettingsUiState, viewModel: SettingsViewModel) {
    state.message?.let { TvMessageBanner(SettingsTexts.message(it).resolve(), onDismiss = viewModel::dismissMessage) }
    state.playlists.message?.let { TvMessageBanner(SettingsTexts.playlistMessage(it).resolve(), onDismiss = viewModel::dismissPlaylistMessage) }
    if (state.parental.resetRequired) {
        TvMutedText(stringResource(R.string.settings_pin_reset_required), color = UiTokens.Error)
    }
}

@Composable
private fun Overlays(state: SettingsUiState, viewModel: SettingsViewModel) {
    when (val dialog = state.dialog) {
        is SettingsDialog.ConfirmRemovePlaylist -> TvConfirmDialog(
            title = stringResource(R.string.settings_confirm_remove_title, dialog.name),
            message = stringResource(R.string.settings_confirm_remove_message),
            confirmLabel = stringResource(R.string.settings_remove),
            onConfirm = viewModel::confirmDialog,
            onDismiss = viewModel::dismissDialog,
        )
        SettingsDialog.ConfirmResetApp -> TvConfirmDialog(
            title = stringResource(R.string.settings_confirm_reset_title),
            message = stringResource(R.string.settings_confirm_reset_message),
            confirmLabel = stringResource(R.string.settings_reset),
            onConfirm = viewModel::confirmDialog,
            onDismiss = viewModel::dismissDialog,
        )
        null -> Unit
    }
    state.groupVisibility?.let { visibility ->
        val name = state.playlists.playlists.firstOrNull { it.id == visibility.playlistId }?.name.orEmpty()
        TvGroupVisibilityDialog(name, visibility, onToggle = viewModel::setGroupLocked, onClose = viewModel::closeGroupVisibility)
    }
    // The PIN prompt goes last so it draws above any dialog that triggered it.
    state.pinPrompt?.let { request ->
        TvPinPromptDialog(request, onSubmit = viewModel::submitPin, onCancel = viewModel::cancelPin)
    }
}
