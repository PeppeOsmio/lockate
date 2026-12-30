package com.peppeosmio.lockate.ui.composables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.domain.UserActivity

/**
 * A member in a list: avatar with the [activity], or faded when their position is old, name with
 * the [battery] at the end of its line, and under it the [place] they are in with the [age] of
 * their position. A null [age] means that there is no position yet.
 */
@Composable
fun MemberRow(
    name: String,
    memberId: String,
    age: String?,
    modifier: Modifier = Modifier,
    place: String? = null,
    nameSuffix: String? = null,
    isMe: Boolean = false,
    activity: UserActivity = UserActivity.Unknown,
    isFaded: Boolean = false,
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
                isFaded = isFaded,
            )
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NameLine(name, nameSuffix, modifier = Modifier.weight(1f))
                if (battery != null) {
                    CompositionLocalProvider(
                        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
                        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                    ) {
                        BatteryLevel(battery, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        supportingContent = {
            if (place != null && age != null) PlaceAndAge(place, age) else Text(updatedText(age))
        },
        trailingContent = trailing,
    )
}

/** A name, with a lighter [suffix] after it such as "You"; a long name is cut, never the suffix */
@Composable
fun NameLine(
    name: String,
    suffix: String?,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    suffixStyle: TextStyle = style,
) {
    Row(modifier = modifier) {
        Text(
            name,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
        )
        if (suffix != null) {
            Text(
                " · $suffix",
                style = suffixStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

/**
 * The place a member is in and how old their position is. A long place is cut, never the age, which
 * goes to the next line when it would leave no room for the place.
 */
@Composable
private fun PlaceAndAge(place: String, age: String) {
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
        // with a weight, FlowRow breaks the line by the minimum width: the longest word of the
        // place
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                place,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(" · ")
        }
        Text(age)
    }
}

@Composable
private fun updatedText(age: String?): String =
    if (age == null) stringResource(R.string.map_no_location_yet)
    else stringResource(R.string.map_updated, age)

/**
 * How old a member's position is and the [battery] that came with it, on the next line if it
 * doesn't fit. A null [age] means that there is no position yet.
 */
@Composable
fun MemberStatusLine(age: String?, battery: Battery?, modifier: Modifier = Modifier) {
    val status = updatedText(age)
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
    ) {
        FlowRow(modifier = modifier, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(if (battery != null) "$status · " else status)
            if (battery != null) BatteryLevel(battery)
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
                name = "Giulia Alessandra Montefiori Bianchi",
                memberId = "me",
                age = "just now",
                place = "Home",
                nameSuffix = "You",
                isMe = true,
                battery = Battery(level = 84, isCharging = true),
            )
            MemberRow(
                name = "Marco",
                memberId = "a",
                age = "1 min ago",
                activity = UserActivity.InVehicle,
                onClick = {},
            )
            MemberRow(
                name = "Sara",
                memberId = "b",
                age = "yesterday",
                place = "Grandparents' house in Castellammare",
                isFaded = true,
                battery = Battery(level = 12, isCharging = false),
            )
            MemberRow(
                name = "Luca",
                memberId = "c",
                age = "3 Nov 2025 at 13:25",
                place = "Home",
                isFaded = true,
                battery = Battery(level = 40, isCharging = false),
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
