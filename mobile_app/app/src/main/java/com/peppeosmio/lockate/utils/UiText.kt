package com.peppeosmio.lockate.utils

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources

/**
 * A text for the user, built where there is no [Context] (ViewModels, errors) and turned into a
 * string in the phone's language by the screen. Arguments that are themselves [UiText] are resolved
 * too.
 */
sealed interface UiText {

    /** Text that isn't translated: what the server or an exception said, names, URLs. */
    data class Raw(val value: String) : UiText

    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText {
        constructor(@StringRes id: Int, vararg args: Any) : this(id, args.toList())
    }

    data class Plural(
        @PluralsRes val id: Int,
        val count: Int,
        val args: List<Any> = listOf(count),
    ) : UiText

    fun resolve(context: Context): String = resolve(context.resources)

    fun resolve(resources: Resources): String =
        when (this) {
            is Raw -> value
            is Res -> resources.getString(id, *resolveArgs(args, resources))
            is Plural -> resources.getQuantityString(id, count, *resolveArgs(args, resources))
        }

    @Composable fun asString(): String = resolve(LocalResources.current)

    private fun resolveArgs(args: List<Any>, resources: Resources): Array<Any> =
        args.map { if (it is UiText) it.resolve(resources) else it }.toTypedArray()
}
