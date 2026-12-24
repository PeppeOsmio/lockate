package com.peppeosmio.lockate.ui.composables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.domain.UserActivity

/**
 * A member in a list: avatar with the [activity], name and one line of status, with an optional
 * [trailing] slot. The [battery] shows only when it is low; the member's sheet always has it.
 */
@Composable
fun MemberRow(
    name: String,
    memberId: String,
    supporting: String,
    modifier: Modifier = Modifier,
    nameSuffix: String? = null,
    isMe: Boolean = false,
    activity: UserActivity = UserActivity.Unknown,
    battery: Battery? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = modifier.clickableIf(onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            MemberAvatar(
                name = name,
                memberId = memberId,
                isMe = isMe,
                activity = activity,
            )
        },
        headlineContent = { NameLine(name, nameSuffix) },
        supportingContent = { StatusLine(supporting, battery?.takeIf { it.isLow }) },
        trailingContent = trailing,
    )
}

/** A name, with a lighter [suffix] after it such as "You" */
@Composable
fun NameLine(name: String, suffix: String?, style: TextStyle = LocalTextStyle.current) {
    Text(
        text =
            buildAnnotatedString {
                append(name)
                if (suffix != null) {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        append(" · $suffix")
                    }
                }
            },
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A status ending with the [battery] when given, on the next line if it doesn't fit */
@Composable
private fun StatusLine(text: String, battery: Battery?) {
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
        Text(
            if (battery != null) "$text · " else text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (battery != null) BatteryLevel(battery)
    }
}

/** A place in a list: place icon, name and one line (radius, who is inside) */
@Composable
fun PlaceRow(
    name: String,
    supporting: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = modifier.clickableIf(onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
        headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(supporting, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = trailing,
    )
}

private fun Modifier.clickableIf(onClick: (() -> Unit)?): Modifier =
    if (onClick != null) clickable(onClick = onClick) else this

@ThemePreviews
@Composable
private fun ListRowsPreview() {
    PreviewSurface {
        Column {
            MemberRow(
                name = "Giulia",
                memberId = "me",
                supporting = "At Home",
                nameSuffix = "You",
                isMe = true,
            )
            MemberRow(
                name = "Marco",
                memberId = "a",
                supporting = "Updated 1 min ago",
                activity = UserActivity.InVehicle,
                onClick = {},
            )
            MemberRow(
                name = "Sara",
                memberId = "b",
                supporting = "Updated 42 min ago",
                battery = Battery(level = 12, isCharging = false),
            )
            PlaceRow(
                name = "Home",
                supporting = "250 m · Sara",
                onClick = {},
                trailing = {
                    IconToggleButton(checked = true, onCheckedChange = {}) {
                        Icon(
                            Icons.Filled.Notifications,
                            contentDescription = "Notifications about Home",
                        )
                    }
                },
            )
        }
    }
}
