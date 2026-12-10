package com.peppeosmio.lockate.ui.screens.create_anonymous_group

import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText

data class CreateAnonymousGroupState(
    val showLoadingOverlay: Boolean = false,
    val groupNameText: String = "",
    val groupNameError: UiText? = null,
    val userNameText: String = "",
    val userNameError: UiText? = null,
    val dialogError: SnackbarErrorMessage? = null,
)
