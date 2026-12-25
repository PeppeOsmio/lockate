package com.peppeosmio.lockate.ui.composables

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class EmphasizeTest {

    private val medium = SpanStyle(fontWeight = FontWeight.Medium)

    @Test
    fun `only the age stands out`() {
        val line = emphasize("Updated 3 h ago", "3 h ago", medium)
        assertEquals("Updated 3 h ago", line.text)
        assertEquals(listOf(AnnotatedString.Range(medium, 8, 15)), line.spanStyles)
    }

    @Test
    fun `wherever the translation puts it`() {
        val line = emphasize("3 h ago updated", "3 h ago", medium)
        assertEquals(listOf(AnnotatedString.Range(medium, 0, 7)), line.spanStyles)
    }
}
