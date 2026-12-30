package com.peppeosmio.lockate.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.peppeosmio.lockate.domain.UserActivity

internal val LightColorScheme =
    lightColorScheme(
        primary = Color(0xFF964900),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDCC7),
        onPrimaryContainer = Color(0xFF723600),
        inversePrimary = Color(0xFFFFB787),
        secondary = Color(0xFF755846),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDCC7),
        onSecondaryContainer = Color(0xFF2B1708),
        tertiary = Color(0xFF606134),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE6E6AD),
        onTertiaryContainer = Color(0xFF48491F),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
        background = Color(0xFFFFF8F5),
        onBackground = Color(0xFF211A14),
        surface = Color(0xFFFFF8F5),
        onSurface = Color(0xFF211A14),
        surfaceVariant = Color(0xFFF3DFD2),
        onSurfaceVariant = Color(0xFF51443A),
        surfaceTint = Color(0xFF964900),
        inverseSurface = Color(0xFF372F28),
        inverseOnSurface = Color(0xFFFDEEE3),
        outline = Color(0xFF84746A),
        outlineVariant = Color(0xFFD6C3B6),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFFF8F5),
        surfaceDim = Color(0xFFE6D7CD),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF1E8),
        surfaceContainer = Color(0xFFFAEBE0),
        surfaceContainerHigh = Color(0xFFF4E5DB),
        surfaceContainerHighest = Color(0xFFEEE0D5),
    )

internal val DarkColorScheme =
    darkColorScheme(
        primary = Color(0xFFFFB787),
        onPrimary = Color(0xFF502400),
        primaryContainer = Color(0xFF723600),
        onPrimaryContainer = Color(0xFFFFDCC7),
        inversePrimary = Color(0xFF964900),
        secondary = Color(0xFFE5BFA8),
        onSecondary = Color(0xFF422B1B),
        secondaryContainer = Color(0xFF5B4130),
        onSecondaryContainer = Color(0xFFFFDCC7),
        tertiary = Color(0xFFC9CA93),
        onTertiary = Color(0xFF31320A),
        tertiaryContainer = Color(0xFF48491F),
        onTertiaryContainer = Color(0xFFE6E6AD),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF19120C),
        onBackground = Color(0xFFEFE0D5),
        surface = Color(0xFF19120C),
        onSurface = Color(0xFFEFE0D5),
        surfaceVariant = Color(0xFF51443A),
        onSurfaceVariant = Color(0xFFD6C3B6),
        surfaceTint = Color(0xFFFFB787),
        inverseSurface = Color(0xFFEFE0D5),
        inverseOnSurface = Color(0xFF372F28),
        outline = Color(0xFF9E8E82),
        outlineVariant = Color(0xFF51443A),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF41372F),
        surfaceDim = Color(0xFF19120C),
        surfaceContainerLowest = Color(0xFF130D07),
        surfaceContainerLow = Color(0xFF221A14),
        surfaceContainer = Color(0xFF261E17),
        surfaceContainerHigh = Color(0xFF31281F),
        surfaceContainerHighest = Color(0xFF3C332A),
    )

/** A colour to fill with and the colour of what sits on it, e.g. an avatar and its initial */
@Immutable data class ColorPair(val color: Color, val onColor: Color)

/**
 * Colours that carry meaning beyond the colour scheme's roles, all derived from the scheme so they
 * follow the accent: the activity of a member and one colour per member.
 */
@Immutable
data class LockateColors(
    val still: Color,
    val onFoot: Color,
    val onBicycle: Color,
    val inVehicle: Color,
    val me: ColorPair,
    val members: List<ColorPair>,
) {
    fun activity(activity: UserActivity): Color =
        when (activity) {
            UserActivity.Unknown,
            UserActivity.Still -> still
            UserActivity.OnFoot -> onFoot
            UserActivity.OnBicycle -> onBicycle
            UserActivity.InVehicle -> inVehicle
        }

    /**
     * The colour of the member in [slot] of their group, see [memberColorSlots]: members never
     * share one until the group has more members than colours. An id that has no slot (a group, not
     * a member) gets one from its hash. This phone's member is always [me].
     */
    fun member(memberId: String, slots: Map<String, Int>, isMe: Boolean = false): ColorPair =
        if (isMe) me
        else
            members[
                slots[memberId]?.rem(members.size)
                    ?: Math.floorMod(memberId.hashCode(), members.size)]
}

/** [primary]'s hue turned by [degrees], at a fixed saturation and lightness */
private fun turnedHue(primary: Color, degrees: Float, saturation: Float, lightness: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(primary.toArgb(), hsl)
    val hue = (hsl[0] + degrees) % 360f
    return Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
}

/**
 * How far each member colour turns the primary's hue, by slot. The first three are a third of the
 * wheel apart, so a group of two or three never gets two colours of the same family; the last two
 * fill the gaps between them.
 */
internal val MEMBER_HUE_TURNS = listOf(180f, 60f, 300f, 120f, 240f)

/**
 * Builds the colours from the scheme. Members: five colours, the primary's hue turned by 60° steps
 * in the order of [MEMBER_HUE_TURNS], muted enough for a filled avatar with a white (light) or dark
 * (dark theme) initial. Activities: the primary's hue turned by 180° (on foot), 90° (bike) and 240°
 * (vehicle), more vivid so a route stands out on the map; with the orange primary they are blue,
 * green and violet. Still is the scheme's outline, the neutral case.
 */
internal fun lockateColors(scheme: ColorScheme, dark: Boolean): LockateColors {
    val primary = scheme.primary
    val memberSaturation = if (dark) 0.6f else 0.45f
    val memberLightness = if (dark) 0.75f else 0.38f
    val routeSaturation = if (dark) 0.75f else 0.65f
    val routeLightness = if (dark) 0.75f else 0.35f
    fun route(degrees: Float) = turnedHue(primary, degrees, routeSaturation, routeLightness)
    return LockateColors(
        still = scheme.outline,
        onFoot = route(180f),
        onBicycle = route(90f),
        inVehicle = route(240f),
        me = ColorPair(primary, scheme.onPrimary),
        members =
            MEMBER_HUE_TURNS.map { degrees ->
                ColorPair(
                    turnedHue(primary, degrees, memberSaturation, memberLightness),
                    if (dark) Color(0xFF1F1F1F) else Color.White,
                )
            },
    )
}

internal val LocalLockateColors = staticCompositionLocalOf {
    lockateColors(LightColorScheme, dark = false)
}
