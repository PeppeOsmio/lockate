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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.domain.UserActivity

/**
 * A member in a list: avatar with the [activity], or faded when their position is old, name and
 * [MemberStatusLine], with an optional [trailing] slot
 */
@Composable
fun MemberRow(
    name: String,
    memberId: String,
    age: String?,
    modifier: Modifier = Modifier,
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
        headlineContent = { NameLine(name, nameSuffix) },
        supportingContent = { MemberStatusLine(age, battery) },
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
 * How old a member's position is, which stands out, and the [battery] that came with it, on the
 * next line if it doesn't fit. A null [age] means that there is no position yet.
 */
@Composable
fun MemberStatusLine(age: String?, battery: Battery?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val status =
        if (age == null) AnnotatedString(stringResource(R.string.map_no_location_yet))
        else
            emphasize(
                stringResource(R.string.map_updated, age),
                age,
                SpanStyle(color = scheme.onSurface, fontWeight = FontWeight.Medium),
            )
    CompositionLocalProvider(
        LocalContentColor provides scheme.onSurfaceVariant,
        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
    ) {
        FlowRow(modifier = modifier, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(
                buildAnnotatedString {
                    append(status)
                    if (battery != null) append(" · ")
                }
            )
            if (battery != null) BatteryLevel(battery)
        }
    }
}

/** [text] with [part] in [style], wherever the translation puts it */
internal fun emphasize(text: String, part: String, style: SpanStyle): AnnotatedString {
    val start = text.indexOf(part)
    return AnnotatedString(
        text,
        listOf(AnnotatedString.Range(style, start, start + part.length)),
    )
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
                age = "just now",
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
                isFaded = true,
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
