package com.peppeosmio.lockate.ui.screens.appearance

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Accent
import com.peppeosmio.lockate.domain.AccentPreset
import com.peppeosmio.lockate.domain.Appearance
import com.peppeosmio.lockate.domain.ThemeMode
import com.peppeosmio.lockate.ui.composables.CheckSwitch
import com.peppeosmio.lockate.ui.composables.FormField
import com.peppeosmio.lockate.ui.composables.InfoCard
import com.peppeosmio.lockate.ui.composables.PreviewSurface
import com.peppeosmio.lockate.ui.composables.SectionTitle
import com.peppeosmio.lockate.ui.composables.ThemePreviews
import com.peppeosmio.lockate.ui.theme.LockateTheme
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AppearanceScreen(navigateBack: () -> Unit, viewModel: AppearanceViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    AppearanceContent(
        appearance = state.appearance,
        onBack = navigateBack,
        onThemeMode = viewModel::onThemeMode,
        onAccent = viewModel::onAccent,
        onCustom = viewModel::onCustomClicked,
        onIconFollowsAccent = viewModel::onIconFollowsAccent,
    )
    state.customDraft?.let { draft ->
        CustomColorDialog(
            draft = draft,
            onHueChange = viewModel::onHueChanged,
            onChromaChange = viewModel::onChromaChanged,
            onHexChange = viewModel::onHexChanged,
            onSave = viewModel::onSaveCustom,
            onDismiss = viewModel::onDismissCustom,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceContent(
    appearance: Appearance,
    onBack: () -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onCustom: () -> Unit,
    onIconFollowsAccent: (Boolean) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_appearance)) },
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
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(4.dp))
            SectionTitle(stringResource(R.string.settings_section_theme))
            ThemeModeButtons(appearance.themeMode, onThemeMode)
            Spacer(Modifier.height(8.dp))
            SectionTitle(stringResource(R.string.settings_section_colour))
            Swatches(appearance.accent, onAccent, onCustom)
            HorizontalDivider(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp))
            AppIconRow(appearance, onIconFollowsAccent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeModeButtons(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        ThemeMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
            ) {
                Text(mode.label().asString())
            }
        }
    }
}

@Composable
private fun Swatches(selected: Accent, onAccent: (Accent) -> Unit, onCustom: () -> Unit) {
    val context = LocalContext.current
    val dark = LockateTheme.isDark
    val system =
        if (dark) dynamicDarkColorScheme(context).primary
        else dynamicLightColorScheme(context).primary
    val swatches =
        listOf(
            SwatchItem(
                stringResource(R.string.settings_swatch_system),
                selected == Accent.System,
                SolidFill(system),
                icon = R.drawable.outline_smartphone_24,
            ) {
                onAccent(Accent.System)
            }
        ) +
            AccentPreset.entries.map { preset ->
                val accent = Accent.Preset(preset)
                SwatchItem(
                    preset.label().asString(),
                    selected == accent,
                    SolidFill(Color(preset.seed)),
                ) {
                    onAccent(accent)
                }
            } +
            SwatchItem(
                stringResource(R.string.settings_swatch_custom),
                selected is Accent.Custom,
                (selected as? Accent.Custom)?.let { SolidFill(Color(it.argb)) } ?: HueWheel,
                onClick = onCustom,
            )
    // rows of equal cells rather than a flow, so the short last row lines up with the first
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (row in swatches.chunked(SWATCHES_PER_ROW)) {
            Row {
                for (item in row) Swatch(item, Modifier.weight(1f))
                repeat(SWATCHES_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private class SwatchItem(
    val label: String,
    val selected: Boolean,
    val fill: SwatchFill,
    @param:DrawableRes val icon: Int? = null,
    val onClick: () -> Unit,
)

private sealed interface SwatchFill

private data class SolidFill(val color: Color) : SwatchFill

/** The custom swatch before a custom colour is in use: every hue, and a + to pick one */
private data object HueWheel : SwatchFill

private const val SWATCHES_PER_ROW = 5

/** Where the vividness track starts: muted but still the hue, so it doesn't read as disabled */
private const val MUTED_CHROMA = 16f

@Composable
private fun Swatch(item: SwatchItem, modifier: Modifier = Modifier) {
    val selected = item.selected
    Column(
        modifier =
            modifier.selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = item.onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // the same 64 dp box either way, so selecting doesn't move anything: a 56 dp disc,
        // and the 2 dp ring of the selected one 2 dp outside it
        val ring =
            if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
            else Modifier
        Box(Modifier.size(64.dp).then(ring).padding(4.dp)) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .clip(CircleShape)
                        .then(
                            when (val fill = item.fill) {
                                is SolidFill -> Modifier.background(fill.color)
                                HueWheel -> Modifier.background(Brush.sweepGradient(hueStops()))
                            }
                        ),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    selected -> SwatchBadge(Icons.Filled.Check)
                    // a thin ring of every hue, so it doesn't outshine the colours themselves
                    item.fill == HueWheel ->
                        Box(
                            modifier =
                                Modifier.size(48.dp)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerHighest,
                                        CircleShape,
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    item.icon != null ->
                        Icon(
                            painterResource(item.icon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.surface,
                        )
                }
            }
        }
        Text(
            item.label,
            style = MaterialTheme.typography.labelMedium,
            color =
                if (selected) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwatchBadge(icon: ImageVector) {
    Box(
        modifier = Modifier.size(24.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun AppIconRow(appearance: Appearance, onIconFollowsAccent: (Boolean) -> Unit) {
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    val icon = @Composable { AppIcon(appearance.iconPreset) }
    when (val accent = appearance.accent) {
        is Accent.Preset ->
            ListItem(
                modifier =
                    Modifier.toggleable(
                        value = appearance.iconFollowsAccent,
                        role = Role.Switch,
                        onValueChange = onIconFollowsAccent,
                    ),
                colors = transparent,
                leadingContent = icon,
                headlineContent = { Text(stringResource(R.string.settings_icon_follows)) },
                supportingContent = {
                    Text(stringResource(R.string.settings_icon_follows_hint))
                },
                trailingContent = {
                    CheckSwitch(checked = appearance.iconFollowsAccent, onCheckedChange = null)
                },
            )
        Accent.System,
        is Accent.Custom -> {
            ListItem(
                colors = transparent,
                leadingContent = icon,
                headlineContent = { Text(stringResource(R.string.settings_icon)) },
                supportingContent = {
                    Text(
                        stringResource(
                            if (accent == Accent.System) R.string.settings_icon_stays_system
                            else R.string.settings_icon_stays_custom
                        )
                    )
                },
            )
            if (accent == Accent.System) {
                InfoCard(
                    text = stringResource(R.string.settings_icon_themed_hint),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

/** The launcher icon as it looks: the white mark on the preset's disc */
@Composable
private fun AppIcon(preset: AccentPreset) {
    Box(
        modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(preset.seed)),
        contentAlignment = Alignment.Center,
    ) {
        // a launcher shows the middle 72 dp of the 108 dp adaptive foreground, so on a 40 dp disc
        // the foreground is 60 dp; requiredSize, because the disc would otherwise shrink it to 40
        Icon(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.requiredSize(60.dp),
        )
    }
}

@Composable
private fun CustomColorDialog(
    draft: CustomDraft,
    onHueChange: (Float) -> Unit,
    onChromaChange: (Float) -> Unit,
    onHexChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val color = draft.color
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_custom_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.settings_custom_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    modifier = Modifier.padding(top = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(56.dp).background(Color(color.argb), CircleShape))
                    Text(
                        stringResource(R.string.settings_custom_icon_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
                SliderLabel(stringResource(R.string.settings_custom_hue), top = 24.dp)
                GradientSlider(
                    value = color.hue,
                    onValueChange = onHueChange,
                    range = 0f..360f,
                    brush = Brush.horizontalGradient(hueStops()),
                )
                SliderLabel(stringResource(R.string.settings_custom_vividness), top = 12.dp)
                GradientSlider(
                    value = color.chroma.coerceAtMost(CustomColor.MAX_CHROMA),
                    onValueChange = onChromaChange,
                    range = 0f..CustomColor.MAX_CHROMA,
                    brush =
                        Brush.horizontalGradient(
                            listOf(
                                Color(color.copy(chroma = MUTED_CHROMA).argb),
                                Color(color.copy(chroma = CustomColor.MAX_CHROMA).argb),
                            )
                        ),
                )
                FormField(
                    value = draft.hexText,
                    onValueChange = onHexChange,
                    label = stringResource(R.string.settings_custom_hex),
                    errorText =
                        if (draft.isHexError) stringResource(R.string.settings_custom_hex_error)
                        else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !draft.isHexError) {
                Text(stringResource(R.string.settings_custom_use))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
private fun SliderLabel(text: String, top: Dp) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = top),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GradientSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    brush: Brush,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = range,
        track = {
            Box(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(brush))
        },
    )
}

/** Every hue at the same tone and chroma, red back to red */
private fun hueStops(): List<Color> =
    (0..360 step 30).map { Color(CustomColor(it.toFloat(), chroma = 60f, tone = 60f).argb) }

@ThemePreviews
@Composable
private fun AppearancePreview() {
    PreviewSurface {
        AppearanceContent(
            appearance = Appearance(),
            onBack = {},
            onThemeMode = {},
            onAccent = {},
            onCustom = {},
            onIconFollowsAccent = {},
        )
    }
}

@ThemePreviews
@Composable
private fun CustomColorDialogPreview() {
    PreviewSurface {
        val color = CustomColor.of(0xFFC2185B.toInt())
        CustomColorDialog(
            draft = CustomDraft(color, "C2185B"),
            onHueChange = {},
            onChromaChange = {},
            onHexChange = {},
            onSave = {},
            onDismiss = {},
        )
    }
}
