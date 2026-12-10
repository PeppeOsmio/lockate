package com.peppeosmio.lockate.ui.screens.map

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup

/**
 * The ⋮ menu of the top bar. A group this phone can no longer use only offers to remove it; leaving
 * and deleting the group are in its settings.
 */
@Composable
fun GroupMenuItems(
    group: AnonymousGroup,
    onInvite: () -> Unit,
    onPlaces: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onRemove: () -> Unit,
) {
    if (!group.isMember || !group.existsRemote) {
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
            text = { Text(stringResource(R.string.map_remove_from_phone)) },
            onClick = onRemove,
        )
        return
    }
    DropdownMenuItem(
        leadingIcon = {
            Icon(painterResource(R.drawable.baseline_person_add_24), contentDescription = null)
        },
        text = { Text(stringResource(R.string.map_menu_invite)) },
        onClick = onInvite,
    )
    DropdownMenuItem(
        leadingIcon = {
            Icon(
                painterResource(R.drawable.baseline_radio_button_checked_24),
                contentDescription = null,
            )
        },
        text = { Text(stringResource(R.string.map_places)) },
        onClick = onPlaces,
    )
    DropdownMenuItem(
        leadingIcon = {
            Icon(painterResource(R.drawable.outline_history_24), contentDescription = null)
        },
        text = { Text(stringResource(R.string.map_history)) },
        onClick = onHistory,
    )
    DropdownMenuItem(
        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
        text = { Text(stringResource(R.string.map_settings)) },
        onClick = onSettings,
    )
}
