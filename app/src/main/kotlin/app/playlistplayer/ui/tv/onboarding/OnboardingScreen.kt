package app.playlistplayer.ui.tv.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import app.playlistplayer.R
import app.playlistplayer.feature.onboarding.ConnectionUsage
import app.playlistplayer.feature.onboarding.DriveIdValidation
import app.playlistplayer.feature.onboarding.OnboardingError
import app.playlistplayer.feature.onboarding.OnboardingPhase
import app.playlistplayer.feature.onboarding.OnboardingStage
import app.playlistplayer.feature.onboarding.OnboardingText
import app.playlistplayer.feature.onboarding.OnboardingUiState
import app.playlistplayer.feature.onboarding.OnboardingViewModel
import app.playlistplayer.feature.onboarding.SourceType
import app.playlistplayer.feature.onboarding.StageStatus
import app.playlistplayer.feature.onboarding.XtreamLinkResult
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.tv.components.TvButton
import app.playlistplayer.ui.tv.components.TvTextField
import app.playlistplayer.ui.tv.theme.TvDensity
import app.playlistplayer.ui.tv.theme.TvDimens

/** Test tags used by UI tests. */
object OnboardingTags {
    const val NAME = "onboarding.name"
    const val SOURCE_SWITCH = "onboarding.source"
    const val SOURCE_FIELD = "onboarding.field"
    const val XTREAM_TOGGLE = "onboarding.xtream"
    const val EPG_TOGGLE = "onboarding.epg"
    const val CONTINUE = "onboarding.continue"
    const val ID_READBACK = "onboarding.readback"
    const val START_WATCHING = "onboarding.startWatching"
    const val XTREAM_LINK = "onboarding.xtreamLink"
    const val XTREAM_SERVER = "onboarding.xtreamServer"
    const val XTREAM_USERNAME = "onboarding.xtreamUsername"
    const val XTREAM_PASSWORD = "onboarding.xtreamPassword"
    const val XTREAM_PASSWORD_TOGGLE = "onboarding.xtreamPasswordToggle"
    const val ERROR_CARD = "onboarding.errorCard"
    const val ERROR_DISMISS = "onboarding.errorDismiss"
    const val ADD_ANOTHER = "onboarding.addAnother"
}

/** Callbacks of the onboarding UI, so [OnboardingContent] stays stateless. */
data class OnboardingActions(
    val onNameChanged: (String) -> Unit,
    val onSourceTypeChanged: (SourceType) -> Unit,
    val onDriveTextChanged: (String) -> Unit,
    val onM3uTextChanged: (String) -> Unit,
    val onXtreamToggled: (Boolean) -> Unit,
    val onSubmit: () -> Unit,
    val onContinue: () -> Unit,
    val onCancelProgress: () -> Unit,
    val onCuratedEpgToggled: (Boolean) -> Unit = {},
    val onXtreamLinkChanged: (String) -> Unit = {},
    val onXtreamServerChanged: (String) -> Unit = {},
    val onXtreamUsernameChanged: (String) -> Unit = {},
    val onXtreamPasswordChanged: (String) -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onAddAnother: () -> Unit = {},
)

/**
 * Onboarding / "Add playlist" screen (R1, R23, R24).
 *
 * @param isFirstRun shows the welcome title; Back on the form is left to the host (the activity
 *   exits on first run).
 * @param onCancel when set (Add playlist from Settings), Back on the form calls it.
 * @param onFinished called once the user continues into the app.
 */
@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    isFirstRun: Boolean,
    onFinished: (playlistId: Long?) -> Unit,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = state.phase == OnboardingPhase.Progress) { viewModel.onBack() }
    BackHandler(enabled = state.phase == OnboardingPhase.Form && onCancel != null) { onCancel?.invoke() }
    LaunchedEffect(state.phase) {
        if (state.phase == OnboardingPhase.Finished) onFinished(state.playlistId)
    }
    OnboardingContent(
        state = state,
        isFirstRun = isFirstRun,
        modifier = modifier,
        actions = remember(viewModel) {
            OnboardingActions(
                onNameChanged = viewModel::onNameChanged,
                onSourceTypeChanged = viewModel::onSourceTypeChanged,
                onDriveTextChanged = viewModel::onDriveTextChanged,
                onM3uTextChanged = viewModel::onM3uTextChanged,
                onXtreamToggled = viewModel::onXtreamToggled,
                onSubmit = viewModel::submit,
                onContinue = { viewModel.continueToApp() },
                onCancelProgress = { viewModel.onBack() },
                onCuratedEpgToggled = viewModel::onCuratedEpgToggled,
                onXtreamLinkChanged = viewModel::onXtreamLinkChanged,
                onXtreamServerChanged = viewModel::onXtreamServerChanged,
                onXtreamUsernameChanged = viewModel::onXtreamUsernameChanged,
                onXtreamPasswordChanged = viewModel::onXtreamPasswordChanged,
                onDismissError = viewModel::dismissError,
                onAddAnother = { viewModel.addAnother() },
            )
        },
    )
}

@Composable
fun OnboardingContent(
    state: OnboardingUiState,
    isFirstRun: Boolean,
    actions: OnboardingActions,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxSize().background(UiTokens.Background)) {
        OnboardingBrandPanel(modifier = Modifier.width(BRAND_PANEL_WIDTH).fillMaxHeight())
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(TvDimens.ScreenPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (state.phase) {
                OnboardingPhase.Form -> OnboardingForm(state, isFirstRun, actions)
                OnboardingPhase.Progress, OnboardingPhase.Finished -> OnboardingProgressView(state, actions)
            }
        }
    }
}

private val BRAND_PANEL_WIDTH = 240.dp

/** Left panel (mockup): logo, name, one-line pitch and the three promises. Not focusable. */
@Composable
private fun OnboardingBrandPanel(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(Brush.linearGradient(listOf(UiTokens.SurfaceVariant, UiTokens.Background))),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .size(48.dp)
                    .background(UiTokens.Surface, RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.padding(top = UiTokens.SpaceXs))
            Text(
                text = stringResource(R.string.onboarding_brand_name),
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                color = UiTokens.OnBackground,
            )
            Text(
                text = stringResource(R.string.onboarding_brand_tagline),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 16.sp),
                color = UiTokens.OnSurfaceMuted,
            )
            Spacer(Modifier.padding(top = UiTokens.SpaceS))
            BrandPoint(stringResource(R.string.onboarding_brand_point_never_merged))
            BrandPoint(stringResource(R.string.onboarding_brand_point_manage))
            BrandPoint(stringResource(R.string.onboarding_brand_point_curated_guide))
        }
    }
}

@Composable
private fun BrandPoint(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.size(5.dp).background(UiTokens.Accent, CircleShape))
        Text(text = text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = UiTokens.OnSurfaceMuted)
    }
}

/** Failure card: title, explanation and Dismiss (mockup). */
@Composable
private fun OnboardingErrorCard(
    error: OnboardingError,
    connections: ConnectionUsage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val usage = connections?.takeIf { error == OnboardingError.ConnectionLimit }
    val title = if (usage != null) {
        stringResource(R.string.onboarding_error_title_connection_limit_usage, usage.active, usage.max)
    } else {
        stringResource(OnboardingText.errorTitle(error))
    }
    val body = if (usage != null) {
        stringResource(R.string.onboarding_error_connection_limit_usage, usage.active, usage.max)
    } else {
        stringResource(OnboardingText.errorMessage(error))
    }
    val shape = TvDensity.CardShape
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(UiTokens.Error.copy(alpha = 0.14f), shape)
            .border(1.dp, UiTokens.Error.copy(alpha = 0.45f), shape)
            .padding(12.dp)
            .testTag(OnboardingTags.ERROR_CARD)
            .semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Assertive },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = UiTokens.OnBackground,
            )
            Text(text = body, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted)
        }
        TvButton(
            text = stringResource(R.string.onboarding_error_dismiss),
            onClick = onDismiss,
            modifier = Modifier.testTag(OnboardingTags.ERROR_DISMISS),
        )
    }
}

@Composable
private fun OnboardingForm(state: OnboardingUiState, isFirstRun: Boolean, actions: OnboardingActions) {
    val focusManager = LocalFocusManager.current
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { nameFocus.requestFocus() } }
    val moveDown = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })

    Column(
        modifier = Modifier
            .widthIn(max = 960.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceL),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
            Text(
                text = stringResource(if (isFirstRun) R.string.onboarding_welcome_title else R.string.onboarding_add_title),
                style = MaterialTheme.typography.headlineLarge,
                color = UiTokens.OnBackground,
            )
            Text(
                text = stringResource(R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = UiTokens.OnSurfaceMuted,
            )
        }

        // 1. Name
        TvTextField(
            value = state.name,
            onValueChange = actions.onNameChanged,
            label = stringResource(R.string.onboarding_name_label),
            modifier = Modifier.focusRequester(nameFocus).testTag(OnboardingTags.NAME),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = moveDown,
        )

        // 2. Source type switch
        SourceTypeSwitch(state.sourceType, actions.onSourceTypeChanged)

        // 3. Source field (Drive ID / share link, or M3U URL)
        when (state.sourceType) {
            SourceType.DriveId -> DriveField(state, actions, moveDown)
            SourceType.M3uUrl -> M3uField(state, actions, moveDown)
            SourceType.Xtream -> XtreamLoginFields(state, actions, moveDown)
        }

        // 4. Xtream toggle
        XtreamToggle(state, actions.onXtreamToggled)
        CuratedEpgToggle(state, actions.onCuratedEpgToggled)

        // Error from the last attempt (the user stays on the form to fix the input).
        state.error?.let { error ->
            OnboardingErrorCard(error, state.errorConnections, actions.onDismissError)
        }

        // 5. Continue
        TvButton(
            text = stringResource(R.string.onboarding_continue),
            onClick = actions.onSubmit,
            enabled = state.canSubmit,
            contentDescription = stringResource(
                if (state.canSubmit) R.string.onboarding_continue else R.string.onboarding_continue_disabled_description,
            ),
            modifier = Modifier.testTag(OnboardingTags.CONTINUE),
        )
        Spacer(Modifier.padding(bottom = UiTokens.SpaceL))
    }
}

@Composable
private fun SourceTypeSwitch(selected: SourceType, onChange: (SourceType) -> Unit) {
    val selectedLabel = stringResource(OnboardingText.sourceLabel(selected))
    val description = stringResource(R.string.onboarding_source_description, selectedLabel)
    // OK moves to the next source type (Drive → M3U URL → Xtream login → Drive);
    // Left/Right move to the previous/next option without wrapping.
    val types = SourceType.entries
    val next = types[(selected.ordinal + 1) % types.size]
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
        Text(stringResource(R.string.onboarding_source_label), style = MaterialTheme.typography.titleSmall, color = UiTokens.OnSurfaceMuted)
        Surface(
            onClick = { onChange(next) },
            modifier = Modifier
                .onPreviewKeyEvent { event ->
                    val step = when (event.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        val target = (selected.ordinal + step).coerceIn(0, types.lastIndex)
                        if (target != selected.ordinal) onChange(types[target])
                    }
                    true
                }
                .testTag(OnboardingTags.SOURCE_SWITCH)
                .semantics(mergeDescendants = true) { contentDescription = description },
            shape = ClickableSurfaceDefaults.shape(TvDimens.Shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = UiTokens.FocusScale),
            border = ClickableSurfaceDefaults.border(focusedBorder = TvDimens.FocusBorder),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = UiTokens.Surface,
                focusedContainerColor = UiTokens.SurfaceFocused,
            ),
        ) {
            Row(
                modifier = Modifier.padding(UiTokens.SpaceS),
                horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
            ) {
                SourceType.entries.forEach { type ->
                    SegmentLabel(stringResource(OnboardingText.sourceLabel(type)), selected == type)
                }
            }
        }
    }
}

@Composable
private fun SegmentLabel(text: String, selected: Boolean) {
    Box(
        modifier = Modifier
            .background(if (selected) UiTokens.Accent else UiTokens.Surface, TvDimens.Shape)
            .padding(horizontal = UiTokens.SpaceL, vertical = UiTokens.SpaceS),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) UiTokens.OnAccent else UiTokens.OnSurfaceMuted,
        )
    }
}

@Composable
private fun DriveField(state: OnboardingUiState, actions: OnboardingActions, moveDown: KeyboardActions) {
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
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
        TvTextField(
            value = state.driveText,
            onValueChange = actions.onDriveTextChanged,
            label = stringResource(R.string.onboarding_drive_label),
            modifier = Modifier.testTag(OnboardingTags.SOURCE_FIELD),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = moveDown,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            supportingText = hint,
            supportingColor = hintColor,
        )
        state.driveIdForDisplay?.let { grouped ->
            Column(
                modifier = Modifier
                    .background(UiTokens.Surface, TvDimens.Shape)
                    .padding(UiTokens.SpaceM)
                    .testTag(OnboardingTags.ID_READBACK),
                verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs),
            ) {
                Text(
                    text = stringResource(R.string.onboarding_drive_readback_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = UiTokens.OnSurfaceMuted,
                )
                // Large, unmasked, monospace and grouped so the ID can be checked character by character.
                Text(
                    text = grouped,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 32.sp,
                        lineHeight = 42.sp,
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = UiTokens.OnBackground,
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
}

@Composable
private fun M3uField(state: OnboardingUiState, actions: OnboardingActions, moveDown: KeyboardActions) {
    TvTextField(
        value = state.m3uText,
        onValueChange = actions.onM3uTextChanged,
        label = stringResource(R.string.onboarding_m3u_label),
        modifier = Modifier.testTag(OnboardingTags.SOURCE_FIELD),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
        ),
        keyboardActions = moveDown,
        supportingText = stringResource(OnboardingText.m3uHint(state.m3uValidation)),
        supportingColor = if (state.m3uValidation.isValid) UiTokens.Success else UiTokens.OnSurfaceMuted,
    )
}

@Composable
private fun XtreamLoginFields(state: OnboardingUiState, actions: OnboardingActions, moveDown: KeyboardActions) {
    val uriKeyboard = KeyboardOptions(
        capitalization = KeyboardCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = KeyboardType.Uri,
        imeAction = ImeAction.Next,
    )
    val textKeyboard = uriKeyboard.copy(keyboardType = KeyboardType.Text)
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceM)) {
        TvTextField(
            value = state.xtreamLinkText,
            onValueChange = actions.onXtreamLinkChanged,
            label = stringResource(R.string.onboarding_xtream_link_label),
            modifier = Modifier.testTag(OnboardingTags.XTREAM_LINK),
            keyboardOptions = uriKeyboard,
            keyboardActions = moveDown,
            supportingText = stringResource(OnboardingText.xtreamLinkHint(state.xtreamLinkResult)),
            supportingColor = when (state.xtreamLinkResult) {
                XtreamLinkResult.Filled -> UiTokens.Success
                XtreamLinkResult.NotRecognised -> UiTokens.Warning
                XtreamLinkResult.None -> UiTokens.OnSurfaceMuted
            },
        )
        TvTextField(
            value = state.xtreamServer,
            onValueChange = actions.onXtreamServerChanged,
            label = stringResource(R.string.onboarding_xtream_server_label),
            modifier = Modifier.testTag(OnboardingTags.XTREAM_SERVER),
            keyboardOptions = uriKeyboard,
            keyboardActions = moveDown,
        )
        TvTextField(
            value = state.xtreamUsername,
            onValueChange = actions.onXtreamUsernameChanged,
            label = stringResource(R.string.onboarding_xtream_username_label),
            modifier = Modifier.testTag(OnboardingTags.XTREAM_USERNAME),
            keyboardOptions = textKeyboard,
            keyboardActions = moveDown,
        )
        // Shown as typed by default (like the M3U URL field) so it can be checked after D-pad entry;
        // Hide masks it.
        var showPassword by rememberSaveable { mutableStateOf(true) }
        PasswordField(
            value = state.xtreamPassword,
            onValueChange = actions.onXtreamPasswordChanged,
            label = stringResource(R.string.onboarding_xtream_password_label),
            shown = showPassword,
            onToggleShown = { showPassword = !showPassword },
            keyboardOptions = textKeyboard,
            keyboardActions = moveDown,
            supportingText = stringResource(OnboardingText.xtreamHint(state.xtreamValidation)),
            supportingColor = if (state.xtreamValidation.isValid) UiTokens.Success else UiTokens.OnSurfaceMuted,
        )
    }
}

/** Same look as [TvTextField], plus a Show / Hide button beside it that unmasks or masks the text. */
@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    shown: Boolean,
    onToggleShown: () -> Unit,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    supportingText: String,
    supportingColor: Color,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val style = MaterialTheme.typography.bodyLarge.copy(color = UiTokens.OnBackground)
    val toggleLabel = stringResource(if (shown) R.string.onboarding_xtream_password_hide else R.string.onboarding_xtream_password_show)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
        Text(text = label, style = MaterialTheme.typography.titleSmall, color = UiTokens.OnSurfaceMuted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .scale(if (focused) 1.02f else 1f)
                    .background(if (focused) UiTokens.SurfaceFocused else UiTokens.Surface, TvDimens.Shape)
                    .border(
                        androidx.compose.foundation.BorderStroke(
                            if (focused) UiTokens.FocusBorderWidth else UiTokens.FocusBorderWidth / 3,
                            if (focused) UiTokens.FocusBorder else UiTokens.SurfaceVariant,
                        ),
                        TvDimens.Shape,
                    )
                    .padding(horizontal = UiTokens.SpaceM, vertical = UiTokens.SpaceM)
                    .testTag(OnboardingTags.XTREAM_PASSWORD)
                    .semantics { contentDescription = label },
                textStyle = style,
                singleLine = true,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                interactionSource = interaction,
                visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                cursorBrush = SolidColor(UiTokens.Accent),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(
                            text = stringResource(R.string.onboarding_field_hint_empty),
                            style = style.copy(color = UiTokens.OnSurfaceMuted),
                        )
                    }
                    inner()
                },
            )
            TvButton(
                text = toggleLabel,
                onClick = onToggleShown,
                contentDescription = "$toggleLabel $label",
                modifier = Modifier.testTag(OnboardingTags.XTREAM_PASSWORD_TOGGLE),
            )
        }
        Text(text = supportingText, style = MaterialTheme.typography.bodySmall, color = supportingColor)
    }
}

@Composable
private fun XtreamToggle(state: OnboardingUiState, onToggle: (Boolean) -> Unit) {
    val title = stringResource(R.string.onboarding_xtream_title)
    val explanation = stringResource(OnboardingText.xtreamExplanation(state))
    Surface(
        onClick = { onToggle(!state.xtreamRequested) },
        enabled = state.xtreamToggleEnabled,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(OnboardingTags.XTREAM_TOGGLE)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title. $explanation"
                stateDescription = if (state.xtreamEnabled) "on" else "off"
            },
        shape = ClickableSurfaceDefaults.shape(TvDimens.Shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(focusedBorder = TvDimens.FocusBorder),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = UiTokens.Surface,
            focusedContainerColor = UiTokens.SurfaceFocused,
            disabledContainerColor = UiTokens.Surface,
        ),
    ) {
        Row(
            modifier = Modifier.padding(UiTokens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = UiTokens.OnBackground)
                Text(explanation, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted)
            }
            // Display only; the whole row is the focus target.
            Switch(checked = state.xtreamEnabled, onCheckedChange = null, enabled = state.xtreamToggleEnabled)
        }
    }
}

@Composable
private fun CuratedEpgToggle(state: OnboardingUiState, onToggle: (Boolean) -> Unit) {
    val title = stringResource(R.string.onboarding_epg_title)
    val explanation = stringResource(if (state.useCuratedEpg) R.string.onboarding_epg_on else R.string.onboarding_epg_off)
    Surface(
        onClick = { onToggle(!state.useCuratedEpg) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(OnboardingTags.EPG_TOGGLE)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title. $explanation"
                stateDescription = if (state.useCuratedEpg) "on" else "off"
            },
        shape = ClickableSurfaceDefaults.shape(TvDimens.Shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(focusedBorder = TvDimens.FocusBorder),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = UiTokens.Surface,
            focusedContainerColor = UiTokens.SurfaceFocused,
        ),
    ) {
        Row(
            modifier = Modifier.padding(UiTokens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceXs)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = UiTokens.OnBackground)
                Text(explanation, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted)
            }
            Switch(checked = state.useCuratedEpg, onCheckedChange = null)
        }
    }
}

@Composable
private fun OnboardingProgressView(state: OnboardingUiState, actions: OnboardingActions) {
    val startFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(state.canContinue) {
        runCatching { if (state.canContinue) startFocus.requestFocus() else cancelFocus.requestFocus() }
    }
    Column(
        modifier = Modifier.widthIn(max = 960.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceL),
    ) {
        Text(
            text = stringResource(R.string.onboarding_progress_title, state.effectiveName),
            style = MaterialTheme.typography.headlineLarge,
            color = UiTokens.OnBackground,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM), verticalAlignment = Alignment.CenterVertically) {
            if (!state.allStagesTerminal && state.error == null) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp), color = UiTokens.Accent, strokeWidth = 3.dp)
                Text(
                    text = stringResource(R.string.onboarding_please_wait),
                    style = MaterialTheme.typography.bodyLarge,
                    color = UiTokens.OnBackground,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceM)) {
            OnboardingStage.entries.forEach { stage ->
                StageRow(stage, state.stages[stage] ?: StageStatus.Pending)
            }
        }
        if (state.canContinue) {
            Text(stringResource(R.string.onboarding_channels_ready), style = MaterialTheme.typography.bodyLarge, color = UiTokens.OnBackground)
        }
        if (state.xtreamTurnedOff) {
            Text(stringResource(R.string.onboarding_xtream_turned_off), style = MaterialTheme.typography.bodyLarge, color = UiTokens.Warning)
        }
        state.error?.let { error ->
            OnboardingErrorCard(error, state.errorConnections, actions.onDismissError)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM)) {
            TvButton(
                text = stringResource(R.string.onboarding_open_live_tv),
                onClick = actions.onContinue,
                enabled = state.canContinue,
                modifier = Modifier.focusRequester(startFocus).testTag(OnboardingTags.START_WATCHING),
            )
            if (state.canContinue && state.allStagesTerminal) {
                TvButton(
                    text = stringResource(R.string.onboarding_add_another),
                    onClick = actions.onAddAnother,
                    modifier = Modifier.testTag(OnboardingTags.ADD_ANOTHER),
                )
            }
            if (!state.canContinue) {
                TvButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = actions.onCancelProgress,
                    modifier = Modifier.focusRequester(cancelFocus),
                )
            }
        }
    }
}

@Composable
private fun StageRow(stage: OnboardingStage, status: StageStatus) {
    val name = stringResource(OnboardingText.stageName(stage))
    val statusText = stringResource(OnboardingText.stageStatus(status))
    val description = stringResource(R.string.onboarding_stage_description, name, statusText)
    val (glyph, color) = when (status) {
        StageStatus.Pending -> "○" to UiTokens.OnSurfaceMuted
        StageStatus.Running -> "◐" to UiTokens.Accent
        StageStatus.Done -> "✓" to UiTokens.Success
        StageStatus.Skipped -> "–" to UiTokens.OnSurfaceMuted
        StageStatus.Failed -> "✕" to UiTokens.Error
    }
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
    ) {
        Text(glyph, style = MaterialTheme.typography.titleLarge, color = color, modifier = Modifier.width(32.dp))
        Text(name, style = MaterialTheme.typography.titleMedium, color = UiTokens.OnBackground, modifier = Modifier.width(320.dp))
        Text(statusText, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}
