package com.finnvek.knittools.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.BuildConfig
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.data.datastore.ThemeMode
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.ui.components.CollectWithLifecycleEffect
import com.finnvek.knittools.ui.components.InfoTip
import com.finnvek.knittools.ui.components.LabelWithInfo
import com.finnvek.knittools.ui.components.PrivacyChoiceRow
import com.finnvek.knittools.ui.components.PrivacyPolicyLink
import com.finnvek.knittools.ui.components.SectionLabel
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.SheetTitle
import com.finnvek.knittools.ui.components.rememberExpandedModalSheetState
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.layout.contentWidth
import com.finnvek.knittools.ui.platform.ExternalWebLinkOpenResult
import com.finnvek.knittools.ui.platform.openExternalWebLink
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onUpgradeToPro: () -> Unit,
    onBackup: () -> Unit = {},
    onGuide: () -> Unit = {},
    viewModelProvider: @Composable () -> SettingsViewModel = { hiltViewModel() },
) {
    val viewModel = viewModelProvider()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val privacyChoices by viewModel.privacyChoices.collectAsStateWithLifecycle()
    val proState by viewModel.proState.collectAsStateWithLifecycle()
    val proStateReady by viewModel.proStateReady.collectAsStateWithLifecycle()
    val isRestoring by viewModel.isRestoring.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val showLanguageSheet = rememberSaveable { mutableStateOf(false) }

    CollectWithLifecycleEffect({ viewModel.messages }) { messageRes ->
        val duration =
            when (messageRes) {
                R.string.no_purchases_found,
                R.string.billing_restore_failed,
                R.string.billing_purchase_pending,
                -> Toast.LENGTH_LONG

                else -> Toast.LENGTH_SHORT
            }
        Toast.makeText(context, resources.getString(messageRes), duration).show()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().wrapContentWidth().contentWidth(ContentWidthPolicy.Form),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
        ) {
            // "General": näytön otsikko on jo Settings, joten sama sana osio-otsikkona oli toistoa.
            SettingsSectionLabel(stringResource(R.string.settings_section_general))

            SettingsSelectionRow(
                label = stringResource(R.string.settings_language),
                supportingText = stringResource(R.string.settings_language_change_hint),
                valueText = stringResource(languageLabelResources.getValue(prefs.appLanguage)),
                onClick = { showLanguageSheet.value = true },
            )

            SettingsDivider()

            ThemeSelector(
                selected = prefs.themeMode,
                onSelect = viewModel::setThemeMode,
            )

            SettingsDivider()

            SwitchRow(
                label = stringResource(R.string.haptic_feedback),
                checked = prefs.hapticFeedback,
                onCheckedChange = { viewModel.setHapticFeedback(it) },
            )
            SwitchRow(
                label = stringResource(R.string.keep_screen_awake),
                checked = prefs.keepScreenAwake,
                onCheckedChange = { viewModel.setKeepScreenAwake(it) },
            )
            SwitchRowWithTip(
                label = stringResource(R.string.use_imperial_units),
                checked = prefs.useImperial,
                onCheckedChange = { viewModel.setUseImperial(it) },
                tipTitle = stringResource(R.string.tip_imperial_units_title),
                tipDescription = stringResource(R.string.tip_imperial_units_desc),
            )
            SettingsDivider()
            SettingsSectionLabel(stringResource(R.string.settings_section_pro))

            SettingsSelectionRow(
                label = stringResource(R.string.knittools_pro),
                supportingText = stringResource(R.string.pro_content_stays_available),
                valueText =
                    proState.takeIf { proStateReady || it.status == ProStatus.TRIAL_ACTIVE }?.settingsStatusText(),
                onClick = onUpgradeToPro,
            )
            if (!proState.hasPermanentAccess) {
                SettingsDivider()
                SettingsActionRow(
                    label =
                        stringResource(
                            if (isRestoring) {
                                R.string.restore_purchases_checking
                            } else {
                                R.string.restore_purchases
                            },
                        ),
                    onClick = viewModel::restorePurchases,
                    isInProgress = isRestoring,
                    showChevron = false,
                )
            }

            // Varmuuskopio on omien tietojen hallintaa, ei tietoa sovelluksesta.
            SettingsDivider()
            SettingsSectionLabel(stringResource(R.string.settings_section_data))

            SettingsActionRow(
                label = stringResource(R.string.backup_title),
                onClick = onBackup,
            )

            SettingsDivider()
            SettingsSectionLabel(stringResource(R.string.settings_section_info))

            SettingsActionRow(
                label = stringResource(R.string.guide_entry_settings),
                onClick = onGuide,
            )

            SettingsActionRow(
                label = stringResource(R.string.help_and_guide),
                trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                trailingIconDescription = stringResource(R.string.external_link_description),
                onClick = {
                    val messageRes =
                        when (openExternalWebLink(context, HELP_AND_GUIDE_URL)) {
                            ExternalWebLinkOpenResult.Opened -> null

                            ExternalWebLinkOpenResult.NoBrowser -> R.string.web_pattern_no_browser

                            ExternalWebLinkOpenResult.InvalidUrl,
                            ExternalWebLinkOpenResult.Failed,
                            -> R.string.web_pattern_open_failed
                        }
                    messageRes?.let {
                        Toast.makeText(context, resources.getString(it), Toast.LENGTH_SHORT).show()
                    }
                },
            )

            SettingsDivider()
            SettingsSectionLabel(stringResource(R.string.settings_section_privacy))
            Column(Modifier.fillMaxWidth().padding(horizontal = ComponentDimens.ContentPadding)) {
                val choices = privacyChoices
                if (choices == null) {
                    CircularProgressIndicator(modifier = Modifier.size(ComponentDimens.StandardIconSize))
                } else {
                    PrivacyChoiceRow(
                        label = stringResource(R.string.usage_analytics),
                        description = stringResource(R.string.usage_analytics_description),
                        checked = choices.usage == true,
                        enabled = true,
                        onCheckedChange = viewModel::setUsageAnalyticsEnabled,
                    )
                    HorizontalDivider()
                    PrivacyChoiceRow(
                        label = stringResource(R.string.crash_reports),
                        description = stringResource(R.string.crash_reports_description),
                        checked = choices.crash == true,
                        enabled = true,
                        onCheckedChange = viewModel::setCrashReportsEnabled,
                    )
                    Text(
                        text = stringResource(R.string.crash_reports_setting_note),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                PrivacyPolicyLink()
            }
            SettingsInfoText(text = stringResource(R.string.privacy_summary))
            SettingsDivider()
            SettingsInfoText(
                text = stringResource(R.string.version_format, BuildConfig.VERSION_NAME),
            )
        }
    }

    if (showLanguageSheet.value) {
        LanguagePickerBottomSheet(
            selectedLanguage = prefs.appLanguage,
            onDismiss = { showLanguageSheet.value = false },
            onSelectLanguage = { language ->
                viewModel.setAppLanguage(language)
                showLanguageSheet.value = false
            },
        )
    }
}

@Composable
private fun ProState.settingsStatusText(): String =
    when (status) {
        // Aloittamaton kokeilu kerrotaan toimintona: "Not started" luki oranssina virheenä tai rikkinäisenä linkkinä.
        ProStatus.TRIAL_NOT_STARTED -> {
            stringResource(R.string.pro_start_14_day_trial)
        }

        ProStatus.TRIAL_ACTIVE -> {
            pluralStringResource(
                R.plurals.pro_status_trial_days,
                trialDaysRemaining,
                trialDaysRemaining,
            )
        }

        ProStatus.TRIAL_EXPIRED -> {
            stringResource(R.string.pro_status_trial_ended)
        }

        ProStatus.DEMO -> {
            stringResource(R.string.pro_demo_active)
        }

        ProStatus.PRO_PURCHASED -> {
            stringResource(R.string.pro_status_purchased)
        }
    }

@Composable
private fun SettingsSectionLabel(title: String) {
    SectionLabel(text = title, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
private fun SettingsActionRow(
    label: String,
    onClick: () -> Unit,
    isInProgress: Boolean = false,
    showChevron: Boolean = true,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    trailingIconDescription: String? = null,
) {
    SettingsClickableRow(onClick = onClick, enabled = !isInProgress) {
        if (isInProgress) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = label,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        // Nuoli kertoo, että rivi avaa uuden näkymän; ilman sitä rivi näytti pelkältä tekstiltä.
        if (showChevron) {
            Icon(
                trailingIcon,
                contentDescription = trailingIconDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Sisennetty hiusviiva kuten projektinäkymässä; reunasta reunaan ulottuva viiva oli ainoa poikkeus. */
@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** Teema samalla segmenttivalitsimella kuin muut valinnat, ei kolmella radiorivillä. */
@Composable
private fun ThemeSelector(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
) {
    val modes = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM)
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LabelWithInfo(label = stringResource(R.string.settings_theme), info = null)
        SegmentedToggle(
            options =
                listOf(
                    stringResource(R.string.theme_light),
                    stringResource(R.string.theme_dark),
                    stringResource(R.string.theme_system),
                ),
            selectedIndex = modes.indexOf(selected),
            onSelect = { onSelect(modes[it]) },
        )
    }
}

@Composable
private fun SettingsSelectionRow(
    label: String,
    supportingText: String,
    valueText: String?,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.knitToolsColors.onSurfaceMuted,
            )
        }
        if (valueText == null) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.knitToolsColors.primaryReadable,
            )
        }
    }
}

@Composable
private fun SettingsInfoText(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.knitToolsColors.onSurfaceMuted,
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        // CPD-ON
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun SwitchRowWithTip(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tipTitle: String,
    tipDescription: String,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Info nimikkeen vieressä, ei kytkimen vieressä.
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f, fill = false))
            InfoTip(title = tipTitle, description = tipDescription)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsClickableRow(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

private const val HELP_AND_GUIDE_URL = "https://knittoolsapp.com/articles/"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguagePickerBottomSheet(
    selectedLanguage: AppLanguage,
    onDismiss: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
) {
    val sheetState = rememberExpandedModalSheetState()
    val selectedRow = remember { BringIntoViewRequester() }

    ModalBottomSheet(
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            SheetTitle(text = stringResource(R.string.settings_language))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_language_change_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.knitToolsColors.onSurfaceMuted,
            )
            Spacer(modifier = Modifier.height(20.dp))
            LaunchedEffect(selectedLanguage, sheetState.currentValue) {
                if (sheetState.isVisible) selectedRow.bringIntoView()
            }
            Column(Modifier.padding(bottom = 24.dp)) {
                AppLanguage.entries.forEach { language ->
                    LanguageOptionRow(
                        label = stringResource(languageLabelResources.getValue(language)),
                        selected = language == selectedLanguage,
                        onClick = { onSelectLanguage(language) },
                        modifier =
                            if (language == selectedLanguage) {
                                Modifier.bringIntoViewRequester(selectedRow)
                            } else {
                                Modifier
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.knitToolsColors.primaryReadable,
            )
        }
    }
}

private val languageLabelResources =
    mapOf(
        AppLanguage.SYSTEM to R.string.settings_language_system,
        AppLanguage.FINNISH to R.string.settings_language_finnish,
        AppLanguage.ENGLISH to R.string.settings_language_english,
        AppLanguage.SWEDISH to R.string.settings_language_swedish,
        AppLanguage.GERMAN to R.string.settings_language_german,
        AppLanguage.FRENCH to R.string.settings_language_french,
        AppLanguage.SPANISH to R.string.settings_language_spanish,
        AppLanguage.PORTUGUESE to R.string.settings_language_portuguese,
        AppLanguage.BRAZILIAN_PORTUGUESE to R.string.settings_language_brazilian_portuguese,
        AppLanguage.ITALIAN to R.string.settings_language_italian,
        AppLanguage.NORWEGIAN to R.string.settings_language_norwegian,
        AppLanguage.DANISH to R.string.settings_language_danish,
        AppLanguage.DUTCH to R.string.settings_language_dutch,
        AppLanguage.JAPANESE to R.string.settings_language_japanese,
        AppLanguage.KOREAN to R.string.settings_language_korean,
    )
