package com.peppeosmio.lockate.domain

enum class ThemeMode {
    System,
    Light,
    Dark;

    fun isDark(systemDark: Boolean): Boolean =
        when (this) {
            System -> systemDark
            Light -> false
            Dark -> true
        }
}

/**
 * The colours the app offers, each a seed the scheme is built from. Each has its own launcher icon,
 * whose disc is the seed: white on it stays above 3:1.
 */
enum class AccentPreset(val seed: Long) {
    Orange(0xFFE07000),
    Red(0xFFD32F2F),
    Pink(0xFFD81B60),
    Purple(0xFF7E57C2),
    Blue(0xFF1E88E5),
    Teal(0xFF00897B),
    Green(0xFF43A047),
}

sealed interface Accent {
    /** How the accent is saved */
    val key: String

    data class Preset(val preset: AccentPreset) : Accent {
        override val key: String
            get() = preset.name
    }

    /** Android's colours: from the wallpaper, or the colour picked in the phone's settings */
    data object System : Accent {
        // the name it was saved under before it was called System
        override val key = "Wallpaper"
    }

    data class Custom(val argb: Int) : Accent {
        override val key: String
            get() = CUSTOM_KEY
    }

    companion object {
        const val CUSTOM_KEY = "Custom"
    }
}

/** A launcher icon: the white mark on a preset's disc, or on Android's own colour */
sealed interface AppIcon {
    /** The name of its launcher entry in the manifest, an activity-alias of MainActivity */
    val launcherName: String

    data class Preset(val preset: AccentPreset) : AppIcon {
        override val launcherName: String
            get() = "Launcher${preset.name}"
    }

    data object System : AppIcon {
        override val launcherName = "LauncherSystem"
    }

    companion object {
        val entries: List<AppIcon> = AccentPreset.entries.map { Preset(it) } + System
    }
}

data class Appearance(
    val themeMode: ThemeMode = ThemeMode.System,
    val accent: Accent = Accent.Preset(AccentPreset.Orange),
    val iconFollowsAccent: Boolean = true,
) {
    /**
     * The launcher icon. Each icon is a launcher entry in the app, so a custom colour has none and
     * keeps the orange one.
     */
    val icon: AppIcon
        get() =
            when {
                !iconFollowsAccent -> AppIcon.Preset(AccentPreset.Orange)
                accent is Accent.Preset -> AppIcon.Preset(accent.preset)
                accent == Accent.System -> AppIcon.System
                else -> AppIcon.Preset(AccentPreset.Orange)
            }
}

/** Reads the saved values; anything missing or unknown is the default */
fun appearanceOf(
    themeMode: String?,
    accent: String?,
    customAccent: Int?,
    iconFollowsAccent: Boolean?,
): Appearance {
    val default = Appearance()
    return Appearance(
        themeMode = ThemeMode.entries.find { it.name == themeMode } ?: default.themeMode,
        accent =
            when (accent) {
                Accent.System.key -> Accent.System
                Accent.CUSTOM_KEY -> customAccent?.let { Accent.Custom(it) }
                else -> AccentPreset.entries.find { it.name == accent }?.let { Accent.Preset(it) }
            } ?: default.accent,
        iconFollowsAccent = iconFollowsAccent ?: default.iconFollowsAccent,
    )
}
