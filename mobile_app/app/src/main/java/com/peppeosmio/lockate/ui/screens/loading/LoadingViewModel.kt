package com.peppeosmio.lockate.ui.screens.loading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.service.ConnectionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class StartScreen {
    Onboarding,
    Map,
}

/** Where the app opens: the onboarding while this phone has no server, the map otherwise */
class LoadingViewModel(private val connectionService: ConnectionService) : ViewModel() {
    private val _startScreen = MutableStateFlow<StartScreen?>(null)
    val startScreen: StateFlow<StartScreen?> = _startScreen.asStateFlow()

    init {
        viewModelScope.launch {
            _startScreen.value =
                if (connectionService.listConnectionSettings().isEmpty()) StartScreen.Onboarding
                else StartScreen.Map
        }
    }
}
