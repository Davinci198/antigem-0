package com.example.gemini.data.agent.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A rename has two halves: the user's title in the app and the harness's rebuilt cache. The app's
 * value has to win, otherwise the harness overwrites a name the user chose.
 */
class DshTitleTest {

    @Test
    fun `the user title wins over the reported one`() {
        assertEquals("verificare", DshDiskSessions.effectiveTitle("verificare", "salut"))
    }

    @Test
    fun `without a user title the reported one is used`() {
        assertEquals("salut", DshDiskSessions.effectiveTitle(null, "salut"))
    }

    @Test
    fun `blank values count as absent`() {
        assertEquals("salut", DshDiskSessions.effectiveTitle("   ", "salut"))
        assertNull(DshDiskSessions.effectiveTitle("", " "))
        assertNull(DshDiskSessions.effectiveTitle(null, null))
    }
}
