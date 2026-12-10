package com.peppeosmio.lockate.domain

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTest {
    private val supported = listOf("en", "it")

    @Test
    fun `the phone's language is the first of its languages the app has`() {
        assertEquals("it", phoneLanguage(listOf(Locale.GERMAN, Locale.ITALY), supported))
        assertEquals("en", phoneLanguage(listOf(Locale.US, Locale.ITALY), supported))
    }

    @Test
    fun `a phone in languages the app doesn't have gets the first the app has`() {
        assertEquals("en", phoneLanguage(listOf(Locale.GERMAN), supported))
    }

    @Test
    fun `languages are named in their own language`() {
        assertEquals("English", languageName("en"))
        assertEquals("Italiano", languageName("it"))
    }
}
