package com.peppeosmio.lockate.ui.screens.appearance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.domain.Accent
import com.peppeosmio.lockate.domain.AccentPreset
import com.peppeosmio.lockate.domain.Appearance
import com.peppeosmio.lockate.domain.ThemeMode
import com.peppeosmio.lockate.service.AppearanceService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The custom colour being picked in the dialog; [hexText] is what is typed, maybe not a colour */
data class CustomDraft(val color: CustomColor, val hexText: String) {
    val isHexError: Boolean
        get() = parseHex(hexText) == null
}

data class AppearanceState(
    val appearance: Appearance = Appearance(),
    val customDraft: CustomDraft? = null,
)

class AppearanceViewModel(private val appearanceService: AppearanceService) : ViewModel() {

    private val customDraft = MutableStateFlow<CustomDraft?>(null)

    val state: StateFlow<AppearanceState> =
        combine(appearanceService.appearance, customDraft) { appearance, draft ->
                AppearanceState(appearance, draft)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppearanceState())

    fun onThemeMode(mode: ThemeMode) {
        viewModelScope.launch { appearanceService.setThemeMode(mode) }
    }

    fun onAccent(accent: Accent) {
        viewModelScope.launch { appearanceService.setAccent(accent) }
    }

    fun onIconFollowsAccent(follows: Boolean) {
        viewModelScope.launch { appearanceService.setIconFollowsAccent(follows) }
    }

    /** The dialog opens on the last custom colour, or on orange the first time */
    fun onCustomClicked() {
        viewModelScope.launch {
            val argb = appearanceService.customAccent.first() ?: AccentPreset.Orange.seed.toInt()
            customDraft.value = CustomDraft(CustomColor.of(argb), hexOf(argb))
        }
    }

    fun onHueChanged(hue: Float) = updateColor { it.copy(hue = hue) }

    fun onChromaChanged(chroma: Float) = updateColor { it.copy(chroma = chroma) }

    fun onHexChanged(text: String) {
        customDraft.update { draft ->
            draft ?: return@update null
            val argb = parseHex(text)
            CustomDraft(argb?.let { CustomColor.of(it) } ?: draft.color, text)
        }
    }

    fun onSaveCustom() {
        val draft = customDraft.value ?: return
        customDraft.value = null
        // a typed code is saved as typed: going through HCT and back can move it by one step
        onAccent(Accent.Custom(parseHex(draft.hexText) ?: draft.color.argb))
    }

    fun onDismissCustom() {
        customDraft.value = null
    }

    private fun updateColor(change: (CustomColor) -> CustomColor) {
        customDraft.update { draft ->
            draft ?: return@update null
            val color = change(draft.color)
            CustomDraft(color, hexOf(color.argb))
        }
    }
}
