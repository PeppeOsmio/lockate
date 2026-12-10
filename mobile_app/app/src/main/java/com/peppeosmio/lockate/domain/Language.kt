package com.peppeosmio.lockate.domain

import java.util.Locale

/**
 * The app's language: [selected] is a language tag, or null when it follows the phone; [phone] is
 * the language it speaks then; [supported] are the tags the app is translated into.
 */
data class LanguageChoice(val selected: String?, val phone: String, val supported: List<String>)

/** The language the app speaks when it follows the phone: the first of the phone's it has */
fun phoneLanguage(phone: List<Locale>, supported: List<String>): String =
    phone.firstNotNullOfOrNull { locale -> supported.firstOrNull { it == locale.language } }
        ?: supported.firstOrNull()
        ?: Locale.ENGLISH.language

/** A language in its own words, so anyone finds theirs: "English", "Italiano" */
fun languageName(tag: String): String {
    val locale = Locale.forLanguageTag(tag)
    return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}
