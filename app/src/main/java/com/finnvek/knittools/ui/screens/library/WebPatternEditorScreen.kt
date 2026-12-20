package com.finnvek.knittools.ui.screens.library

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.WEB_PATTERN_TEXT_MAX_LENGTH
import com.finnvek.knittools.domain.model.WebPatternDesignerValidation
import com.finnvek.knittools.domain.model.WebPatternTitleValidation
import com.finnvek.knittools.domain.model.WebPatternUrlValidation
import com.finnvek.knittools.domain.model.validateWebPatternUrl
import com.finnvek.knittools.ui.components.CollectWithLifecycleEffect
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.FormSheet
import com.finnvek.knittools.ui.components.FormSheetConfirm
import com.finnvek.knittools.ui.components.LabelWithInfo
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.SegmentedToggleSurface
import com.finnvek.knittools.ui.navigation.PatternShareImportRequest
import com.finnvek.knittools.ui.navigation.WebPatternEditorOrigin

internal const val WEB_PATTERN_TITLE_FIELD_TAG = "web_pattern_title_field"
internal const val WEB_PATTERN_URL_FIELD_TAG = "web_pattern_url_field"
internal const val WEB_PATTERN_DESIGNER_FIELD_TAG = "web_pattern_designer_field"

@Composable
fun WebPatternEditorScreen(
    request: PatternShareImportRequest?,
    onRequestStored: (Long) -> Unit,
    onBack: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onOpenProject: (Long) -> Unit,
    onOpenRavelry: (String) -> Unit,
    viewModelProvider: @Composable () -> WebPatternEditorViewModel = { hiltViewModel() },
    onStartupReady: (Boolean) -> Unit = {},
) {
    val viewModel = viewModelProvider()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val incomingShare = state.pendingIncomingShare
    SideEffect { onStartupReady(request == null && !state.isLoading) }

    val review = state.editReview
    LaunchedEffect(request?.requestId, incomingShare?.requestId, state.isLoading, state.isSaving, review != null) {
        val currentRequest = request ?: return@LaunchedEffect
        if (viewModel.offerSharedRequest(currentRequest) == WebPatternShareAcceptResult.Stored) {
            onRequestStored(currentRequest.requestId)
        }
    }
    CollectWithLifecycleEffect({ viewModel.uiState }) { editorState ->
        val completion = editorState.completion ?: return@CollectWithLifecycleEffect
        viewModel.consumeCompletion(completion.eventId)
        when (completion) {
            is WebPatternEditorCompletion.OpenDetail -> onOpenDetail(completion.patternId)
            is WebPatternEditorCompletion.OpenProject -> onOpenProject(completion.projectId)
            is WebPatternEditorCompletion.OpenRavelry -> onOpenRavelry(completion.url)
        }
    }

    if (review != null) {
        WebPatternEditReviewSheet(
            state = state,
            review = review,
            onChoose = viewModel::chooseEditValue,
            onSave = { viewModel.saveReviewedEdit(review.latest.updatedAt) },
            onDismiss = viewModel::dismissEditReview,
        )
        return
    }
    WebPatternEditorContent(
        state = state,
        onBack = onBack,
        onTitleChange = viewModel::updateTitle,
        onDesignerChange = viewModel::updateDesigner,
        onUrlChange = viewModel::updateUrl,
        onSave = viewModel::save,
        onRetryLoad = viewModel::retryEditLoad,
        onKeepDraft = { incomingShare?.let { viewModel.resolveIncomingShare(it.requestId, useIncoming = false) } },
        onUseSharedLink = { incomingShare?.let { viewModel.resolveIncomingShare(it.requestId, useIncoming = true) } },
        onDismissReplacement = viewModel::dismissReplacement,
        onConfirmReplacement = viewModel::confirmReplacement,
    )
}

@Composable
internal fun WebPatternEditReviewSheet(
    state: WebPatternEditorUiState,
    review: WebPatternEditReview,
    onChoose: (WebPatternEditorField, WebPatternValueChoice) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val draftLabel = stringResource(R.string.web_pattern_draft_value)
    val savedLabel = stringResource(R.string.web_pattern_saved_value)
    FormSheet(
        title = stringResource(R.string.web_pattern_review_changes),
        description = stringResource(R.string.web_pattern_review_message),
        confirm = FormSheetConfirm(stringResource(R.string.save), onSave, enabled = review.ready),
        onDismiss = onDismiss,
    ) {
        for (field in WebPatternEditorField.entries) {
            val label =
                when (field) {
                    WebPatternEditorField.Title -> R.string.web_pattern_title_label
                    WebPatternEditorField.Url -> R.string.web_pattern_url_label
                    WebPatternEditorField.Designer -> R.string.web_pattern_designer_label
                }
            LabelWithInfo(label = stringResource(label), info = null)
            val draft = state[field]
            val saved = review.latest[field]
            if (draft == saved) {
                WebPatternReviewValue(field, saved)
            } else {
                WebPatternReviewValue(field, draft, draftLabel)
                WebPatternReviewValue(field, saved, savedLabel)
                SegmentedToggle(
                    options = listOf(draftLabel, savedLabel),
                    selectedIndex = WebPatternValueChoice.entries.indexOf(review.choices[field]),
                    onSelect = { onChoose(field, WebPatternValueChoice.entries[it]) },
                    surface = SegmentedToggleSurface.Dialog,
                )
            }
        }
    }
}

@Composable
private fun WebPatternReviewValue(
    field: WebPatternEditorField,
    value: String,
    label: String? = null,
) {
    val display = value.ifEmpty { stringResource(R.string.web_pattern_empty_value) }
    Text(text = if (label == null) display else "$label\n$display", style = MaterialTheme.typography.bodyLarge)
    if (field == WebPatternEditorField.Url) {
        val url = validateWebPatternUrl(value) as? WebPatternUrlValidation.Valid
        if (url?.value?.isSecure == false) WebPatternHttpWarning()
    }
}

@Composable
@Suppress("kotlin:S107", "kotlin:S3776") // Editorisisältö pitää kenttäkohtaiset muutokset ja validoinnin näkyvinä.
internal fun WebPatternEditorContent(
    state: WebPatternEditorUiState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onDesignerChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onSave: () -> Unit,
    onKeepDraft: () -> Unit,
    onUseSharedLink: () -> Unit,
    onDismissReplacement: () -> Unit,
    onConfirmReplacement: () -> Unit,
    onRetryLoad: () -> Unit = {},
) {
    val titleFocus = remember { FocusRequester() }
    val urlFocus = remember { FocusRequester() }
    val designerFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var validationAttempted by rememberSaveable { mutableStateOf(false) }
    var initialShareFocusHandled by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.route?.origin, state.title, state.url) {
        if (
            !initialShareFocusHandled &&
            state.route?.origin == WebPatternEditorOrigin.Share &&
            state.title.isBlank() &&
            state.url.isNotBlank()
        ) {
            initialShareFocusHandled = true
            titleFocus.requestFocus()
        }
    }

    fun attemptSave() {
        validationAttempted = true
        when (state.firstInvalidField) {
            WebPatternEditorField.Title -> titleFocus.requestFocus()
            WebPatternEditorField.Url -> urlFocus.requestFocus()
            WebPatternEditorField.Designer -> designerFocus.requestFocus()
            null -> if (state.canSave) onSave()
        }
    }

    // Sama lisäyssheet kuin uudella projektilla ja langalla; reitti on dialogikohde, joten
    // edellinen näkymä näkyy taustalla kuten muissakin sheeteissä.
    FormSheet(
        title = editorTitle(state.route?.origin),
        onDismiss = onBack,
        cancelEnabled = !state.isSaving,
        confirm =
            FormSheetConfirm(
                text = stringResource(R.string.save),
                onClick = { attemptSave() },
                // Harmaa kunnes pakolliset kentät on täytetty, kuten muissa lisäyslomakkeissa.
                // Virheellinen osoite tarkistetaan yhä tallennusyrityksellä, jotta syy näkyy kentän alla.
                enabled = state.canAttemptSave,
                busy = state.isSaving,
            ),
    ) {
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        } else if (state.route?.origin == WebPatternEditorOrigin.Edit &&
            state.expectedUpdatedAt == null && state.error == WebPatternEditorError.PatternUnavailable
        ) {
            Text(editorError(WebPatternEditorError.PatternUnavailable), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetryLoad) { Text(stringResource(R.string.retry)) }
        } else {
            WebPatternEditorFields(
                state = state,
                validationAttempted = validationAttempted,
                focus = WebPatternEditorFocus(titleFocus, urlFocus, designerFocus),
                callbacks =
                    WebPatternEditorFieldCallbacks(
                        onTitleChange = onTitleChange,
                        onUrlChange = onUrlChange,
                        onDesignerChange = onDesignerChange,
                        onDone = {
                            focusManager.clearFocus()
                            attemptSave()
                        },
                    ),
            )
        }
    }

    val replacement = state.pendingReplacement
    if (replacement != null) {
        ConfirmationDialog(
            title = stringResource(R.string.web_pattern_replace_confirm_title),
            message =
                if (state.error == WebPatternEditorError.SaveFailed) {
                    stringResource(R.string.web_pattern_save_failed)
                } else {
                    stringResource(R.string.web_pattern_replace_confirm_message, state.title)
                },
            confirmText = stringResource(R.string.web_pattern_attach),
            isDestructive = true,
            confirmEnabled = !state.isSaving,
            dismissEnabled = !state.isSaving,
            onDismiss = onDismissReplacement,
            onConfirm = onConfirmReplacement,
        )
    } else if (state.pendingIncomingShare != null) {
        ConfirmationDialog(
            title = stringResource(R.string.web_pattern_shared_link),
            message = stringResource(R.string.web_pattern_discard_current_draft),
            confirmText = stringResource(R.string.web_pattern_use_shared_link),
            dismissText = stringResource(R.string.web_pattern_keep_current_draft),
            onDismiss = onKeepDraft,
            onConfirm = onUseSharedLink,
        )
    }
}

private class WebPatternEditorFocus(
    val title: FocusRequester,
    val url: FocusRequester,
    val designer: FocusRequester,
)

private class WebPatternEditorFieldCallbacks(
    val onTitleChange: (String) -> Unit,
    val onUrlChange: (String) -> Unit,
    val onDesignerChange: (String) -> Unit,
    val onDone: () -> Unit,
)

@Composable
private fun WebPatternEditorFields(
    state: WebPatternEditorUiState,
    validationAttempted: Boolean,
    focus: WebPatternEditorFocus,
    callbacks: WebPatternEditorFieldCallbacks,
) {
    val editable =
        state.route != null && !state.isSaving && !state.didPersist &&
            (state.route.origin != WebPatternEditorOrigin.Edit || state.expectedUpdatedAt != null)
    if (state.route?.origin == WebPatternEditorOrigin.Share) {
        Text(
            text = stringResource(R.string.web_pattern_shared_link),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    LabeledTextField(
        value = state.title,
        onValueChange = callbacks.onTitleChange,
        inputModifier = Modifier.focusRequester(focus.title).testTag(WEB_PATTERN_TITLE_FIELD_TAG),
        enabled = editable,
        label = stringResource(R.string.web_pattern_title_label),
        singleLine = false,
        maxLines = 3,
        errorMessage = titleErrorText(state, validationAttempted),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.url.requestFocus() }),
    )
    LabeledTextField(
        value = state.url,
        onValueChange = callbacks.onUrlChange,
        inputModifier = Modifier.focusRequester(focus.url).testTag(WEB_PATTERN_URL_FIELD_TAG),
        enabled = editable,
        label = stringResource(R.string.web_pattern_url_label),
        singleLine = true,
        errorMessage = urlErrorText(state, validationAttempted),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.designer.requestFocus() }),
    )
    LabeledTextField(
        value = state.designer,
        onValueChange = callbacks.onDesignerChange,
        inputModifier = Modifier.focusRequester(focus.designer).testTag(WEB_PATTERN_DESIGNER_FIELD_TAG),
        enabled = editable,
        label = stringResource(R.string.web_pattern_designer_label),
        singleLine = true,
        errorMessage = designerErrorText(state, validationAttempted),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { callbacks.onDone() }),
    )
    state.sourceHost?.let { host ->
        LabelWithInfo(label = stringResource(R.string.web_pattern_website_label), info = null)
        Text(text = host, style = MaterialTheme.typography.bodyLarge)
    }
    if (state.showsHttpWarning) {
        WebPatternHttpWarning()
    }
    Text(
        text = stringResource(R.string.web_pattern_offline_note),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    state.error?.let { error ->
        Text(
            text = editorError(error),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun WebPatternHttpWarning() {
    Text(
        text = stringResource(R.string.web_pattern_http_warning),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun editorTitle(origin: WebPatternEditorOrigin?): String =
    stringResource(
        when (origin) {
            WebPatternEditorOrigin.Edit -> R.string.web_pattern_edit_title

            WebPatternEditorOrigin.Share -> R.string.web_pattern_confirm_details

            WebPatternEditorOrigin.Manual,
            WebPatternEditorOrigin.Project,
            null,
            -> R.string.web_pattern_add
        },
    )

@Composable
private fun titleErrorText(
    state: WebPatternEditorUiState,
    validationAttempted: Boolean,
): String? =
    if (!validationAttempted || state.titleValidation is WebPatternTitleValidation.Valid) {
        null
    } else {
        stringResource(
            when {
                state.title.isBlank() -> R.string.web_pattern_error_title_required
                state.title.trim().length > WEB_PATTERN_TEXT_MAX_LENGTH -> R.string.web_pattern_error_title_too_long
                else -> R.string.generic_error_unknown
            },
        )
    }

@Composable
private fun urlErrorText(
    state: WebPatternEditorUiState,
    validationAttempted: Boolean,
): String? =
    if (!validationAttempted || state.urlValidation is WebPatternUrlValidation.Valid) {
        null
    } else {
        stringResource(
            when (state.urlValidation) {
                WebPatternUrlValidation.Required -> R.string.web_pattern_error_url_required
                WebPatternUrlValidation.WebOnly -> R.string.web_pattern_error_url_web_only
                WebPatternUrlValidation.Invalid -> R.string.web_pattern_error_url_invalid
                is WebPatternUrlValidation.Valid -> error("Valid URL does not have supporting error text")
            },
        )
    }

@Composable
private fun designerErrorText(
    state: WebPatternEditorUiState,
    validationAttempted: Boolean,
): String? =
    if (!validationAttempted || state.designerValidation is WebPatternDesignerValidation.Valid) {
        null
    } else {
        stringResource(
            if (state.designer.length > WEB_PATTERN_TEXT_MAX_LENGTH) {
                R.string.web_pattern_error_designer_too_long
            } else {
                R.string.generic_error_unknown
            },
        )
    }

@Composable
private fun editorError(error: WebPatternEditorError): String =
    stringResource(
        when (error) {
            WebPatternEditorError.AlreadySaved -> R.string.web_pattern_already_saved

            WebPatternEditorError.SaveFailed -> R.string.web_pattern_save_failed

            WebPatternEditorError.UpdateFailed,
            WebPatternEditorError.StaleAction,
            -> R.string.web_pattern_update_failed

            WebPatternEditorError.ProjectUnavailable -> R.string.web_pattern_project_unavailable

            WebPatternEditorError.PatternUnavailable,
            WebPatternEditorError.NotEditable,
            -> R.string.generic_error_unknown

            WebPatternEditorError.SharedLinkInvalid -> R.string.web_pattern_error_url_invalid

            WebPatternEditorError.SharedLinkAmbiguous -> R.string.web_pattern_share_ambiguous
        },
    )
