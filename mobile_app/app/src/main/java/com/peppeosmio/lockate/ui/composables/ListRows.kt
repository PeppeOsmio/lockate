package com.peppeosmio.lockate.ui.composables

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.domain.UserActivity

/**
 * A member in a list: avatar, name and one line of status ending with the [battery] when known,
 * with an optional [trailing] slot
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
    paused: Boolean = false,
    statusColor: Color? = null,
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
                paused = paused,
            )
        },
        headlineContent = { NameLine(name, nameSuffix) },
        supportingContent = { StatusLine(supporting, statusColor, battery = battery) },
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

/**
 * A line of status, after a dot in [dotColor] when there is one (e.g. how fresh a position is), and
 * ending with the [battery] when known
 */
@Composable
fun StatusLine(
    text: String,
    dotColor: Color?,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    battery: Battery? = null,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (dotColor != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (battery != null) {
            Text(" · ", maxLines = 1)
            BatteryLevel(battery)
        }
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
                supporting = "In a vehicle · 1 min ago",
                activity = UserActivity.InVehicle,
                statusColor = Color(0xFF4CAF50),
                onClick = {},
            )
            MemberRow(
                name = "Sara",
                memberId = "b",
                supporting = "Last location 42 min ago",
                paused = true,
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
