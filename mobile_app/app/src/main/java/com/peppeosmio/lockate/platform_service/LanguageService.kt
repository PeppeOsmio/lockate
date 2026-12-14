package com.peppeosmio.lockate.platform_service

import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import com.peppeosmio.lockate.domain.LanguageChoice
import com.peppeosmio.lockate.domain.phoneLanguage

/**
 * The app's own language, kept by Android (the same setting as in the system's app settings).
 * Per-app language came with Android 13, so before it the app only follows the phone.
 */
class LanguageService(private val context: Context) {

    /** Null on Android 12 */
    fun current(): LanguageChoice? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val localeManager = context.getSystemService(LocaleManager::class.java)
        // the languages the build lists for the system (generateLocaleConfig)
        val supported = LocaleConfig(context).supportedLocales?.tags().orEmpty()
        return LanguageChoice(
            selected = localeManager.applicationLocales.tags().firstOrNull(),
            phone = phoneLanguage(localeManager.systemLocales.locales(), supported),
            supported = supported,
        )
    }

    /** [tag] null follows the phone. Android recreates the screens in the new language */
    fun select(tag: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    }
}

private fun LocaleList.locales() = (0 until size()).map { get(it) }

private fun LocaleList.tags() = locales().map { it.language }
