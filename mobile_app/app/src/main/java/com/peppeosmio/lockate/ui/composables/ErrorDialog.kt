package com.peppeosmio.lockate.ui.composables

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.SnackbarErrorMessage

/**
 * Title says what failed ([SnackbarErrorMessage.text]), body says why
 * ([SnackbarErrorMessage.errorInfo]).
 */
@Composable
fun ErrorDialog(error: SnackbarErrorMessage, onDismiss: () -> Unit) {
    AlertDialog(
        title = { Text(error.text.asString()) },
        text =
            error.errorInfo?.let { info ->
                {
                    val title = info.title.asString()
                    val body = info.body.asString()
                    Text(if (title == error.text.asString()) body else "$title\n$body")
                }
            },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_dismiss)) }
        },
        confirmButton = {},
        onDismissRequest = onDismiss,
    )
}
