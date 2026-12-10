package com.peppeosmio.lockate.ui.screens.map

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.peppeosmio.lockate.R

/** A confirmation whose action can't be undone, so the action is in the error colour */
@Composable
private fun DestructiveDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        title = { Text(title) },
        text = { Text(text) },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors =
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(confirm)
            }
        },
        onDismissRequest = onDismiss,
    )
}

@Composable
fun LeaveGroupDialog(groupName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DestructiveDialog(
        title = stringResource(R.string.map_leave_title, groupName),
        text = stringResource(R.string.map_leave_text, groupName),
        confirm = stringResource(R.string.map_leave_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
fun DeleteGroupDialog(
    groupName: String,
    membersCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    DestructiveDialog(
        title = stringResource(R.string.map_delete_title, groupName),
        text =
            if (membersCount == 1) stringResource(R.string.map_delete_text_alone, groupName)
            else
                pluralStringResource(
                    R.plurals.map_delete_text_members,
                    membersCount,
                    groupName,
                    membersCount,
                ),
        confirm = stringResource(R.string.common_delete),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
fun MakeAdminDialog(memberName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        title = { Text(stringResource(R.string.map_make_admin_title, memberName)) },
        text = {
            Text(stringResource(R.string.map_make_admin_text))
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.map_make_admin)) }
        },
        onDismissRequest = onDismiss,
    )
}
