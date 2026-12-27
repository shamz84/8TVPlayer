package app.playlistplayer.ui.mobile.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.playlistplayer.R
import app.playlistplayer.feature.onboarding.DriveIdValidation
import app.playlistplayer.feature.onboarding.OnboardingError
import app.playlistplayer.feature.onboarding.OnboardingPhase
import app.playlistplayer.feature.onboarding.OnboardingStage
import app.playlistplayer.feature.onboarding.OnboardingText
import app.playlistplayer.feature.onboarding.OnboardingUiState
import app.playlistplayer.feature.onboarding.OnboardingViewModel
import app.playlistplayer.feature.onboarding.SourceType
import app.playlistplayer.feature.onboarding.StageStatus
import app.playlistplayer.feature.onboarding.XtreamAvailability
import app.playlistplayer.feature.onboarding.XtreamLinkResult
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.mobile.MobileDimens
import kotlinx.coroutines.launch

object MobileOnboardingTags {
    const val NAME = "mobile.onboarding.name"
    const val SOURCE = "mobile.onboarding.source"
    const val FIELD = "mobile.onboarding.field"
    const val PASTE = "mobile.onboarding.paste"
    const val XTREAM = "mobile.onboarding.xtream"
    const val EPG = "mobile.onboarding.epg"
    const val CONTINUE = "mobile.onboarding.continue"
    const val READBACK = "mobile.onboarding.readback"
    const val START_WATCHING = "mobile.onboarding.startWatching"
    const val XTREAM_LINK = "mobile.onboarding.xtreamLink"
    const val XTREAM_SERVER = "mobile.onboarding.xtreamServer"
    const val XTREAM_USERNAME = "mobile.onboarding.xtreamUsername"
    const val XTREAM_PASSWORD = "mobile.onboarding.xtreamPassword"
    const val ERROR_CARD = "mobile.onboarding.errorCard"
    const val ERROR_DISMISS = "mobile.onboarding.errorDismiss"
    const val ADD_ANOTHER = "mobile.onboarding.addAnother"
}

/**
 * Phone onboarding / "Add playlist" (R1, R23, R24) over the shared [OnboardingViewModel]: the same
 * form, validation, read-back and progress semantics as TV, with touch input and a Paste button
 * (phones have a clipboard, so a Drive share link or M3U URL can be pasted whole; the view model
 * extracts the file ID from a link).
 *
 * @param onCancel set for "Add playlist" (Back / Cancel on the form closes it); null on first run,
 *   where Back on the form is left to the system (the app closes).
 * @param onAddAnother when set, the finished state offers "Add another" next to "Open Live TV". The
 *   host decides how to start a fresh form (a new [OnboardingViewModel] / the Add playlist route).
 */
@Composable
fun MobileOnboardingScreen(
    viewModel: OnboardingViewModel,
    isFirstRun: Boolean,
    onFinished: (playlistId: Long?) -> Unit,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
    onAddAnother: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = state.phase == OnboardingPhase.Progress) { viewModel.onBack() }
    BackHandler(enabled = state.phase == OnboardingPhase.Form && onCancel != null) { onCancel?.invoke() }
    LaunchedEffect(state.phase) {
        if (state.phase == OnboardingPhase.Finished) onFinished(state.playlistId)
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(UiTokens.Background)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(MobileDimens.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
        ) {
            when (state.phase) {
                OnboardingPhase.Form -> Form(state, isFirstRun, viewModel, onCancel)
                OnboardingPhase.Progress, OnboardingPhase.Finished -> Progress(state, viewModel, onAddAnother)
            }
        }
    }
}

@Composable
private fun Form(state: OnboardingUiState, isFirstRun: Boolean, viewModel: OnboardingViewModel, onCancel: (() -> Unit)?) {
    Text(
        text = stringResource(if (isFirstRun) R.string.onboarding_welcome_title else R.string.onboarding_add_title),
        style = MaterialTheme.typography.headlineMedium,
    )
    if (isFirstRun) {
        WelcomeIntro()
    } else {
        Text(text = stringResource(R.string.onboarding_subtitle), style = MaterialTheme.typography.bodyLarge, color = UiTokens.OnSurfaceMuted)
    }

    state.error?.let { ErrorCard(it, viewModel::dismissError) }

    // Order follows the design: source tabs, then the source field, then the name.
    SourceTypeSelector(state.sourceType, viewModel::onSourceTypeChanged)

    when (state.sourceType) {
        SourceType.DriveId -> DriveField(state, viewModel)
        SourceType.M3uUrl -> M3uField(state, viewModel)
        SourceType.Xtream -> XtreamLoginFields(state, viewModel)
    }

    OutlinedTextField(
        value = state.name,
        onValueChange = viewModel::onNameChanged,
        label = { Text(stringResource(R.string.onboarding_name_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.NAME),
    )

    XtreamToggle(state, viewModel::onXtreamToggled)
    CuratedEpgToggle(state, viewModel::onCuratedEpgToggled)

    Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
        val continueDescription = stringResource(
            if (state.canSubmit) R.string.onboarding_continue else R.string.onboarding_continue_disabled_description,
        )
        Button(
            onClick = viewModel::submit,
            enabled = state.canSubmit,
            modifier = Modifier
                .sizeIn(minHeight = MobileDimens.MinTouchTarget)
                .testTag(MobileOnboardingTags.CONTINUE)
                .semantics { contentDescription = continueDescription },
        ) { Text(stringResource(R.string.onboarding_continue)) }
        if (onCancel != null) {
            TextButton(onClick = onCancel, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    }
}

/** First-run welcome copy and the three reassurances. */
@Composable
private fun WelcomeIntro() {
    Text(text = stringResource(R.string.p4_onb_welcome_body), style = MaterialTheme.typography.bodyLarge, color = UiTokens.OnSurfaceMuted)
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
        listOf(R.string.p4_onb_bullet_never_merged, R.string.p4_onb_bullet_manage, R.string.p4_onb_bullet_curated).forEach { bullet ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(UiTokens.Accent))
                Text(stringResource(bullet), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@StringRes
private fun errorTitle(error: OnboardingError): Int = when (error) {
    OnboardingError.NotFoundOrNotShared -> R.string.p4_onb_error_title_not_found_or_not_shared
    OnboardingError.NotShared -> R.string.p4_onb_error_title_not_shared
    OnboardingError.QuotaExceeded -> R.string.p4_onb_error_title_quota_exceeded
    OnboardingError.Network -> R.string.p4_onb_error_title_network
    OnboardingError.InvalidInput -> R.string.p4_onb_error_title_invalid_input
    OnboardingError.AccountExpired -> R.string.p4_onb_error_title_account_expired
    OnboardingError.CredentialsRejected -> R.string.onboarding_error_title_credentials_rejected
    OnboardingError.ConnectionLimit -> R.string.onboarding_error_title_connection_limit
    OnboardingError.Other -> R.string.p4_onb_error_title_other
}

/** Error card: title, explanation and Dismiss (announced when it appears). */
@Composable
private fun ErrorCard(error: OnboardingError, onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = UiTokens.Error.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, UiTokens.Error.copy(alpha = 0.45f), MaterialTheme.shapes.medium)
            .testTag(MobileOnboardingTags.ERROR_CARD)
            .semantics { liveRegion = LiveRegionMode.Assertive },
    ) {
        Column(modifier = Modifier.padding(UiTokens.SpaceM), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(stringResource(errorTitle(error)), style = MaterialTheme.typography.titleMedium, color = UiTokens.Error)
            Text(stringResource(OnboardingText.errorMessage(error)), style = MaterialTheme.typography.bodyMedium)
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileOnboardingTags.ERROR_DISMISS),
            ) { Text(stringResource(R.string.p4_onb_error_dismiss)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceTypeSelector(selected: SourceType, onChange: (SourceType) -> Unit) {
    val options = SourceType.entries.map { it to OnboardingText.sourceLabel(it) }
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
        Text(stringResource(R.string.onboarding_source_label), style = MaterialTheme.typography.titleSmall, color = UiTokens.OnSurfaceMuted)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.SOURCE)) {
            options.forEachIndexed { index, (type, label) ->
                SegmentedButton(
                    selected = selected == type,
                    onClick = { onChange(type) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget),
                ) { Text(stringResource(label)) }
            }
        }
    }
}

/** Reads plain text from the clipboard into [onText]. */
@Composable
private fun PasteButton(onText: (String) -> Unit) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val description = stringResource(R.string.mobile_paste_description)
    TextButton(
        onClick = {
            scope.launch {
                val clip = runCatching { clipboard.getClipEntry()?.clipData }.getOrNull()
                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                if (!text.isNullOrBlank()) onText(text.trim())
            }
        },
        modifier = Modifier
            .sizeIn(minWidth = MobileDimens.MinTouchTarget, minHeight = MobileDimens.MinTouchTarget)
            .testTag(MobileOnboardingTags.PASTE)
            .semantics { contentDescription = description },
    ) { Text(stringResource(R.string.mobile_paste)) }
}

@Composable
private fun DriveField(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val idLength = state.driveId?.length ?: 0
    val hint = if (OnboardingText.driveHintTakesLength(state.driveValidation)) {
        stringResource(OnboardingText.driveHint(state.driveValidation), idLength)
    } else {
        stringResource(OnboardingText.driveHint(state.driveValidation))
    }
    val hintColor = when (state.driveValidation) {
        DriveIdValidation.Valid -> UiTokens.Success
        DriveIdValidation.Empty -> UiTokens.OnSurfaceMuted
        else -> UiTokens.Warning
    }
    OutlinedTextField(
        value = state.driveText,
        onValueChange = viewModel::onDriveTextChanged,
        label = { Text(stringResource(R.string.onboarding_drive_label)) },
        supportingText = { Text(hint, color = hintColor) },
        trailingIcon = { PasteButton(viewModel::onDriveTextChanged) },
        isError = state.driveValidation != DriveIdValidation.Empty && !state.driveValidation.isValid,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.FIELD),
    )
    state.driveIdForDisplay?.let { grouped ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(UiTokens.Surface, MaterialTheme.shapes.medium)
                .padding(UiTokens.SpaceM)
                .testTag(MobileOnboardingTags.READBACK),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs),
        ) {
            Text(stringResource(R.string.onboarding_drive_readback_label), style = MaterialTheme.typography.labelMedium, color = UiTokens.OnSurfaceMuted)
            // Large, unmasked, monospace and grouped so the ID can be checked character by character.
            Text(
                text = grouped,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 22.sp,
                    lineHeight = 30.sp,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            if (state.driveIdFromLink) {
                Text(stringResource(R.string.onboarding_drive_from_link), style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted)
            }
            if (state.hasResourceKey) {
                Text(stringResource(R.string.onboarding_drive_resource_key), style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted)
            }
        }
    }
}

@Composable
private fun XtreamLoginFields(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val keyboard = KeyboardOptions(
        capitalization = KeyboardCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = KeyboardType.Uri,
        imeAction = ImeAction.Next,
    )
    var showPassword by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = state.xtreamLinkText,
        onValueChange = viewModel::onXtreamLinkChanged,
        label = { Text(stringResource(R.string.onboarding_xtream_link_label)) },
        supportingText = {
            Text(
                stringResource(OnboardingText.xtreamLinkHint(state.xtreamLinkResult)),
                color = when (state.xtreamLinkResult) {
                    XtreamLinkResult.Filled -> UiTokens.Success
                    XtreamLinkResult.NotRecognised -> UiTokens.Warning
                    XtreamLinkResult.None -> UiTokens.OnSurfaceMuted
                },
            )
        },
        trailingIcon = { PasteButton(viewModel::onXtreamLinkChanged) },
        singleLine = true,
        keyboardOptions = keyboard,
        modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.XTREAM_LINK),
    )
    OutlinedTextField(
        value = state.xtreamServer,
        onValueChange = viewModel::onXtreamServerChanged,
        label = { Text(stringResource(R.string.onboarding_xtream_server_label)) },
        singleLine = true,
        keyboardOptions = keyboard,
        modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.XTREAM_SERVER),
    )
    OutlinedTextField(
        value = state.xtreamUsername,
        onValueChange = viewModel::onXtreamUsernameChanged,
        label = { Text(stringResource(R.string.onboarding_xtream_username_label)) },
        singleLine = true,
        keyboardOptions = keyboard.copy(keyboardType = KeyboardType.Text),
        modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.XTREAM_USERNAME),
    )
    OutlinedTextField(
        value = state.xtreamPassword,
        onValueChange = viewModel::onXtreamPasswordChanged,
        label = { Text(stringResource(R.string.onboarding_xtream_password_label)) },
        supportingText = {
            Text(
                stringResource(OnboardingText.xtreamHint(state.xtreamValidation)),
                color = if (state.xtreamValidation.isValid) UiTokens.Success else UiTokens.OnSurfaceMuted,
            )
        },
        trailingIcon = {
            TextButton(onClick = { showPassword = !showPassword }) {
                Text(stringResource(if (showPassword) R.string.onboarding_xtream_password_hide else R.string.onboarding_xtream_password_show))
            }
        },
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        singleLine = true,
        keyboardOptions = keyboard.copy(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.XTREAM_PASSWORD),
    )
}

@Composable
private fun M3uField(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    OutlinedTextField(
        value = state.m3uText,
        onValueChange = viewModel::onM3uTextChanged,
        label = { Text(stringResource(R.string.onboarding_m3u_label)) },
        supportingText = {
            Text(
                stringResource(OnboardingText.m3uHint(state.m3uValidation)),
                color = if (state.m3uValidation.isValid) UiTokens.Success else UiTokens.OnSurfaceMuted,
            )
        },
        trailingIcon = { PasteButton(viewModel::onM3uTextChanged) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        modifier = Modifier.fillMaxWidth().testTag(MobileOnboardingTags.FIELD),
    )
}

@Composable
private fun XtreamToggle(state: OnboardingUiState, onToggle: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.p4_onb_xtream_title)) },
        supportingContent = {
            Text(
                stringResource(
                    if (state.xtreamAvailability == XtreamAvailability.NotXtreamShaped) {
                        OnboardingText.xtreamExplanation(state)
                    } else {
                        R.string.p4_onb_xtream_subtitle
                    },
                ),
            )
        },
        // Display only; the whole row is the toggle target (with switch semantics).
        trailingContent = { Switch(checked = state.xtreamEnabled, onCheckedChange = null, enabled = state.xtreamToggleEnabled) },
        colors = ListItemDefaults.colors(containerColor = UiTokens.Surface),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = state.xtreamEnabled,
                enabled = state.xtreamToggleEnabled,
                role = Role.Switch,
                onValueChange = onToggle,
            )
            .testTag(MobileOnboardingTags.XTREAM),
    )
}

@Composable
private fun CuratedEpgToggle(state: OnboardingUiState, onToggle: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.onboarding_epg_title)) },
        supportingContent = {
            Text(stringResource(if (state.useCuratedEpg) R.string.p4_onb_epg_subtitle else R.string.onboarding_epg_off))
        },
        trailingContent = { Switch(checked = state.useCuratedEpg, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = UiTokens.Surface),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = state.useCuratedEpg, role = Role.Switch, onValueChange = onToggle)
            .testTag(MobileOnboardingTags.EPG),
    )
}

@Composable
private fun Progress(state: OnboardingUiState, viewModel: OnboardingViewModel, onAddAnother: (() -> Unit)?) {
    Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM), verticalAlignment = Alignment.CenterVertically) {
        if (!state.allStagesTerminal && state.error == null) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        }
        Text(text = stringResource(R.string.onboarding_progress_title, state.effectiveName), style = MaterialTheme.typography.headlineMedium)
    }
    if (!state.allStagesTerminal && state.error == null) {
        Text(
            text = stringResource(R.string.onboarding_please_wait),
            style = MaterialTheme.typography.bodyLarge,
            color = UiTokens.OnSurfaceMuted,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
        OnboardingStage.entries.forEachIndexed { index, stage -> StageRow(index + 1, stage, state.stages[stage] ?: StageStatus.Pending) }
    }
    if (state.canContinue) {
        Text(stringResource(R.string.onboarding_channels_ready), style = MaterialTheme.typography.bodyLarge)
    }
    if (state.xtreamTurnedOff) {
        Text(stringResource(R.string.onboarding_xtream_turned_off), style = MaterialTheme.typography.bodyLarge, color = UiTokens.Warning)
    }
    state.error?.let { error -> ErrorCard(error, viewModel::dismissError) }
    Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
        Button(
            onClick = { viewModel.continueToApp() },
            enabled = state.canContinue,
            modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileOnboardingTags.START_WATCHING),
        ) { Text(stringResource(R.string.p4_onb_open_live_tv)) }
        if (state.canContinue && onAddAnother != null) {
            OutlinedButton(
                onClick = onAddAnother,
                modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileOnboardingTags.ADD_ANOTHER),
            ) { Text(stringResource(R.string.p4_onb_add_another)) }
        }
        if (!state.canContinue) {
            OutlinedButton(onClick = { viewModel.onBack() }, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    }
}

@StringRes
private fun stageCaption(stage: OnboardingStage): Int = when (stage) {
    OnboardingStage.Playlist -> R.string.p4_onb_stage_playlist_caption
    OnboardingStage.Channels -> R.string.p4_onb_stage_channels_caption
    OnboardingStage.Catalog -> R.string.p4_onb_stage_catalog_caption
    OnboardingStage.Guide -> R.string.p4_onb_stage_guide_caption
}

/** One stage: numbered mark, name, a caption of what it is doing, and a progress bar. */
@Composable
private fun StageRow(number: Int, stage: OnboardingStage, status: StageStatus) {
    val name = stringResource(OnboardingText.stageName(stage))
    val statusText = stringResource(OnboardingText.stageStatus(status))
    val description = stringResource(R.string.onboarding_stage_description, name, statusText)
    val caption = if (status == StageStatus.Running) stringResource(stageCaption(stage)) else statusText
    val (mark, color) = when (status) {
        StageStatus.Pending -> number.toString() to UiTokens.OnSurfaceMuted
        StageStatus.Running -> number.toString() to UiTokens.Accent
        StageStatus.Done -> "✓" to UiTokens.OnAccent
        StageStatus.Skipped -> "–" to UiTokens.OnSurfaceMuted
        StageStatus.Failed -> "✕" to UiTokens.Error
    }
    val markBackground = if (status == StageStatus.Done) UiTokens.Accent else UiTokens.SurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(UiTokens.Surface, MaterialTheme.shapes.large)
            .padding(UiTokens.SpaceM)
            .sizeIn(minHeight = MobileDimens.MinTouchTarget)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(markBackground), contentAlignment = Alignment.Center) {
            Text(mark, style = MaterialTheme.typography.labelLarge, color = color)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = if (status == StageStatus.Failed) UiTokens.Error else UiTokens.OnSurfaceMuted)
            when (status) {
                StageStatus.Running -> LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = UiTokens.Accent,
                    trackColor = UiTokens.SurfaceVariant,
                )
                else -> LinearProgressIndicator(
                    progress = { if (status == StageStatus.Done) 1f else 0f },
                    modifier = Modifier.fillMaxWidth(),
                    color = UiTokens.Accent,
                    trackColor = UiTokens.SurfaceVariant,
                )
            }
        }
    }
}
