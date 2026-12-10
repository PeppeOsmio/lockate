package com.peppeosmio.lockate.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.LanguageChoice
import com.peppeosmio.lockate.domain.languageName
import com.peppeosmio.lockate.service.DEFAULT_GEOCODER_URL
import com.peppeosmio.lockate.ui.composables.FormField
import com.peppeosmio.lockate.ui.composables.InfoCard
import com.peppeosmio.lockate.ui.composables.PreviewSurface
import com.peppeosmio.lockate.ui.composables.SectionTitle
import com.peppeosmio.lockate.ui.composables.ThemePreviews
import com.peppeosmio.lockate.ui.screens.map.DEFAULT_DARK_STYLE_URL
import com.peppeosmio.lockate.ui.screens.map.DEFAULT_LIGHT_STYLE_URL
import com.peppeosmio.lockate.utils.LockatePermission
import com.peppeosmio.lockate.utils.UiText
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsScreen(
    navigateBack: () -> Unit,
    navigateToPermissions: () -> Unit,
    navigateToAppearance: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    SettingsContent(
        state = state,
        onBack = navigateBack,
        onEdit = viewModel::onEdit,
        onPermissions = navigateToPermissions,
        onAppearance = navigateToAppearance,
        onLanguage = viewModel::onLanguageClicked,
        onReset = viewModel::onResetClicked,
    )

    state.language?.let { language ->
        if (state.isLanguageDialogOpen) {
            LanguageDialog(
                language = language,
                onSelect = viewModel::onLanguageSelected,
                onDismiss = viewModel::onLanguageDismissed,
            )
        }
    }

    state.draft?.let { draft ->
        UrlDialog(
            draft = draft,
            onTextChange = viewModel::onDraftChanged,
            onSave = viewModel::onSaveDraft,
            onDismiss = viewModel::onDismissDraft,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    state: SettingsState,
    onBack: () -> Unit,
    onEdit: (SettingsUrl) -> Unit,
    onPermissions: () -> Unit,
    onAppearance: () -> Unit,
    onLanguage: () -> Unit,
    onReset: () -> Unit,
) {
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_navigate_back),
                        )
                    }
                },
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SectionTitle(stringResource(R.string.settings_section_phone))
                ListItem(
                    modifier = Modifier.clickable(onClick = onAppearance),
                    colors = transparent,
                    leadingContent = {
                        Icon(
                            painterResource(R.drawable.outline_palette_24),
                            contentDescription = null,
                        )
                    },
                    headlineContent = { Text(stringResource(R.string.settings_appearance)) },
                    supportingContent = { Text(appearanceSummary(state.appearance).asString()) },
                    trailingContent = {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                )
                state.language?.let { language ->
                    ListItem(
                        modifier = Modifier.clickable(onClick = onLanguage),
                        colors = transparent,
                        leadingContent = {
                            Icon(
                                painterResource(R.drawable.outline_language_24),
                                contentDescription = null,
                            )
                        },
                        headlineContent = { Text(stringResource(R.string.settings_language)) },
                        supportingContent = { Text(languageSummary(language).asString()) },
                    )
                }
                ListItem(
                    modifier = Modifier.clickable(onClick = onPermissions),
                    colors = transparent,
                    leadingContent = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                    headlineContent = { Text(stringResource(R.string.settings_permissions)) },
                    supportingContent = { Text(permissionsSummary(state.permissions).asString()) },
                    trailingContent = {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                SectionTitle(stringResource(R.string.settings_section_map))
                for (url in SettingsUrl.entries) {
                    ListItem(
                        modifier = Modifier.clickable { onEdit(url) },
                        colors = transparent,
                        leadingContent = { Icon(url.icon(), contentDescription = null) },
                        headlineContent = { Text(url.title.asString()) },
                        supportingContent = {
                            Text(
                                urlSummary(url, state.urls[url]).asString(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
                InfoCard(
                    text = stringResource(R.string.settings_map_info),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                TextButton(onClick = onReset, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(stringResource(R.string.settings_reset_map))
                }
            }
        }
    }
}

/** Picking applies at once, so the dialog only has Cancel */
@Composable
private fun LanguageDialog(
    language: LanguageChoice,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language)) },
        text = {
            Column(Modifier.selectableGroup()) {
                Text(
                    stringResource(R.string.settings_language_text),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LanguageOption(
                    title = stringResource(R.string.settings_language_phone),
                    subtitle = languageName(language.phone),
                    selected = language.selected == null,
                    onClick = { onSelect(null) },
                )
                for (tag in language.supported) {
                    LanguageOption(
                        title = languageName(tag),
                        subtitle = null,
                        selected = language.selected == tag,
                        onClick = { onSelect(tag) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
private fun LanguageOption(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // the row takes the click, so the button is only drawn
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UrlDialog(
    draft: UrlDraft,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(draft.url.title.asString()) },
        text = {
            Column {
                Text(
                    draft.url.explanation.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                FormField(
                    value = draft.text,
                    onValueChange = onTextChange,
                    label = stringResource(R.string.settings_url_label),
                    supportingText =
                        stringResource(R.string.settings_url_default, draft.url.default),
                    errorText = if (draft.isError) draft.url.errorText.asString() else null,
                    enabled = !draft.isChecking,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !draft.isChecking) {
                Text(
                    stringResource(
                        if (draft.isChecking) R.string.settings_url_checking
                        else R.string.common_save
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

private val SettingsUrl.title: UiText
    get() =
        UiText.Res(
            when (this) {
                SettingsUrl.LightStyle -> R.string.settings_url_light_style
                SettingsUrl.DarkStyle -> R.string.settings_url_dark_style
                SettingsUrl.PlaceSearch -> R.string.settings_url_place_search
            }
        )

private val SettingsUrl.explanation: UiText
    get() =
        UiText.Res(
            when (this) {
                SettingsUrl.LightStyle,
                SettingsUrl.DarkStyle -> R.string.settings_url_style_explanation
                SettingsUrl.PlaceSearch -> R.string.settings_url_search_explanation
            }
        )

private val SettingsUrl.default: String
    get() =
        when (this) {
            SettingsUrl.LightStyle -> DEFAULT_LIGHT_STYLE_URL
            SettingsUrl.DarkStyle -> DEFAULT_DARK_STYLE_URL
            SettingsUrl.PlaceSearch -> DEFAULT_GEOCODER_URL
        }

private val SettingsUrl.errorText: UiText
    get() =
        UiText.Res(
            when (this) {
                SettingsUrl.PlaceSearch -> R.string.settings_url_search_error
                else -> R.string.settings_url_style_error
            }
        )

@Composable
private fun SettingsUrl.icon(): Painter =
    when (this) {
        SettingsUrl.LightStyle -> painterResource(R.drawable.outline_light_mode_24)
        SettingsUrl.DarkStyle -> painterResource(R.drawable.outline_dark_mode_24)
        SettingsUrl.PlaceSearch -> rememberVectorPainter(Icons.Outlined.Search)
    }

@ThemePreviews
@Composable
private fun SettingsPreview() {
    PreviewSurface {
        SettingsContent(
            state =
                SettingsState(
                    urls =
                        mapOf(SettingsUrl.DarkStyle to "https://tiles.mymaps.example/styles/dark"),
                    permissions =
                        mapOf(
                            LockatePermission.PreciseLocation to true,
                            LockatePermission.LocationAllTheTime to true,
                            LockatePermission.Notifications to true,
                        ),
                    language = LanguageChoice(null, "en", listOf("en", "it")),
                ),
            onBack = {},
            onEdit = {},
            onPermissions = {},
            onAppearance = {},
            onLanguage = {},
            onReset = {},
        )
    }
}
