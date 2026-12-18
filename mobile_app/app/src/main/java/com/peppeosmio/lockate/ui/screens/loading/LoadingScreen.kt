package com.peppeosmio.lockate.ui.screens.loading

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LoadingScreen(
    navigateToHome: () -> Unit,
    navigateToOnboarding: () -> Unit,
    viewModel: LoadingViewModel = koinViewModel(),
) {
    val startScreen by viewModel.startScreen.collectAsState()
    LaunchedEffect(startScreen) {
        when (startScreen) {
            StartScreen.Onboarding -> navigateToOnboarding()
            StartScreen.Map -> navigateToHome()
            null -> Unit
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}
