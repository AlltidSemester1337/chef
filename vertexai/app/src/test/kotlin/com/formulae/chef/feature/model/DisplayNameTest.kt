package com.formulae.chef.feature.model

import com.formulae.chef.feature.model.DisplayName.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayNameTest {

    @Test
    fun `names of 2 to 30 characters are fine`() {
        assertNull(DisplayName.problem("Bo"))
        assertNull(DisplayName.problem("a".repeat(30)))
        assertNull(DisplayName.problem("Åsa Öberg-Lé"))
    }

    @Test
    fun `too short and too long`() {
        assertEquals(Problem.TOO_SHORT, DisplayName.problem(""))
        assertEquals(Problem.TOO_SHORT, DisplayName.problem("a"))
        assertEquals(Problem.TOO_LONG, DisplayName.problem("a".repeat(31)))
    }

    @Test
    fun `length counts an emoji as two, like the rules`() {
        assertNull(DisplayName.problem("🍲".repeat(15)))
        assertEquals(Problem.TOO_LONG, DisplayName.problem("🍲".repeat(16)))
    }

    @Test
    fun `line breaks and control characters are not allowed`() {
        listOf('\n', '\r', '\t', '\u0000', '\u007f', '\u0085', '\u2028', '\u2029').forEach {
            assertEquals(Problem.INVALID_CHARACTERS, DisplayName.problem("An${it}na"))
        }
    }

    @Test
    fun `an email address, or any at sign, is not allowed`() {
        listOf("anna@example.com", "@anna", "@", "a".repeat(30) + "@example.com").forEach {
            assertEquals(Problem.CONTAINS_AT_SIGN, DisplayName.problem(it))
        }
    }

    @Test
    fun `normalize removes spaces around the name but not inside it`() {
        assertEquals("Anna B", DisplayName.normalize("  Anna B \u00a0"))
        assertEquals("", DisplayName.normalize("   "))
    }
}
