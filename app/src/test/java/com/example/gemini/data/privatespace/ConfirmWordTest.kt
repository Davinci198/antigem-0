package com.example.gemini.data.privatespace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The typed confirmation is the only guard on the vault's destructive actions, and it used to compare
 * raw characters: a keyboard without diacritics, or one that sends a decomposed "I" plus a combining
 * mark, produced a string that never matched. The dialog then looked broken rather than strict.
 */
class ConfirmWordTest {

    @Test
    fun `diacritics do not decide whether the word was typed`() {
        val word = "ÎNLOCUIESTE"
        assertEquals(foldForConfirmation(word), foldForConfirmation("INLOCUIESTE"))
        assertEquals(foldForConfirmation(word), foldForConfirmation("inlocuieste"))
        assertEquals(foldForConfirmation(word), foldForConfirmation("  Înlocuiește  ".uppercase()))
    }

    @Test
    fun `a decomposed letter matches its precomposed form`() {
        // "I" + combining circumflex, which is what some keyboards and clipboards actually send
        val decomposed = "I\u0302NLOCUIESTE"
        assertEquals(foldForConfirmation("ÎNLOCUIESTE"), foldForConfirmation(decomposed))
    }

    @Test
    fun `a different word still fails`() {
        assertNotEquals(foldForConfirmation("ÎNLOCUIESTE"), foldForConfirmation("STERGE"))
        assertNotEquals(foldForConfirmation("ÎNLOCUIESTE"), foldForConfirmation("INLOCUIESC"))
    }

    @Test
    fun `the folded form keeps no marks`() {
        assertEquals("sterge tot", foldForConfirmation("ȘTERGE TOT"))
        assertEquals("tine", foldForConfirmation("ține"))
    }
}
