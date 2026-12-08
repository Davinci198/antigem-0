package com.example.gemini.data.agent.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The home patch is the layer that applies to every profile, so a leftover `llm-pi-ai` entry there
 * overrides the provider the harness UI writes. The self-heal may remove only the block the app
 * itself wrote: the marker says which one that is, and everything else in the file stays put.
 */
class DshHomePatchTest {

    private val ownedBlock = """
        # antigem:app-owned
        - id: llm-pi-ai
          config:
            providers:
              myproxy:
                apiKeyEnv: MYPROXY_API_KEY
                api: openai-completions
                baseURL: 'http://127.0.0.1:9000/v1'
    """.trimIndent() + "\n"

    private val userBlock = """
        - id: my-own-patch
          config:
            keep: me
    """.trimIndent() + "\n"

    @Test
    fun `removing the owned block keeps every other line`() {
        val text = userBlock + ownedBlock + "- id: another-user-entry\n  config:\n    x: y\n"

        val stripped = DshProfilePatch.removeOwnedHomeBlock(text)

        assertTrue("the user entry above the block stays", stripped!!.contains("- id: my-own-patch"))
        assertTrue("the user entry below the block stays", stripped.contains("- id: another-user-entry"))
        assertFalse("the app block is gone", stripped.contains("llm-pi-ai"))
        assertFalse("the marker is gone", stripped.contains(DshProfilePatch.OWNED_HOME_MARKER))
        assertFalse("no dead provider is left", stripped.contains("myproxy"))
    }

    @Test
    fun `an owned block as the only content becomes an empty string`() {
        // The caller turns this into a top-level `[]`, which is what DSH needs to boot.
        assertEquals("", DshProfilePatch.removeOwnedHomeBlock(ownedBlock)!!.trim())
    }

    @Test
    fun `a file without the marker is not ours to strip`() {
        assertNull(DshProfilePatch.removeOwnedHomeBlock(userBlock))
        assertNull(DshProfilePatch.removeOwnedHomeBlock("[]\n"))
    }

    @Test
    fun `stripping is idempotent`() {
        val first = DshProfilePatch.removeOwnedHomeBlock(ownedBlock + userBlock)
        assertTrue(first!!.contains("- id: my-own-patch"))
        assertNull(DshProfilePatch.removeOwnedHomeBlock(first))
    }

    @Test
    fun `a trailing marker with no entry under it is dropped`() {
        val text = userBlock + "# antigem:app-owned\n"

        val stripped = DshProfilePatch.removeOwnedHomeBlock(text)

        assertFalse(stripped!!.contains(DshProfilePatch.OWNED_HOME_MARKER))
        assertTrue(stripped.contains("- id: my-own-patch"))
    }

    @Test
    fun `a block carrying a name is never treated as ours`() {
        // DSH writes its own entries with `name:`; so does the harness UI. Deleting one would break the boot.
        val dshWritten = """
            - id: llm-pi-ai
              name: "@deepseek-ai/dsh-llm-pi-ai"
              config:
                providers:
                  nvidia:
                    apiKeyEnv: NVIDIA_API_KEY
                    baseURL: 'https://integrate.api.nvidia.com/v1'
        """.trimIndent() + "\n"

        assertFalse(DshProfilePatch.isLegacyAppOwnedHomePatch(dshWritten))
        assertNull(DshProfilePatch.removeOwnedHomeBlock(dshWritten))
    }

    @Test
    fun `the legacy marker-free shape is still cleaned`() {
        // What the build before the marker wrote: the whole file is that one block.
        val legacy = """
            - id: llm-pi-ai
              config:
                providers:
                  myproxy:
                    apiKeyEnv: MYPROXY_API_KEY
                    baseURL: 'http://127.0.0.1:9000/v1'
        """.trimIndent() + "\n"

        assertTrue(DshProfilePatch.isLegacyAppOwnedHomePatch(legacy))
        assertNull("no marker, so the block stripper leaves it alone", DshProfilePatch.removeOwnedHomeBlock(legacy))
    }

    @Test
    fun `blank files and files with no entries are normalised`() {
        assertTrue(DshProfilePatch.isLegacyAppOwnedHomePatch(""))
        assertTrue(DshProfilePatch.isLegacyAppOwnedHomePatch("# only a comment\n"))
        // A real user entry that is not the app's provider is not ours.
        assertFalse(DshProfilePatch.isLegacyAppOwnedHomePatch(userBlock))
    }

    @Test
    fun `the healed home patch keeps user entries and never goes empty`() {
        val header = "# Your patch layer for this dsh profile\n"
        val withUser = header + userBlock + ownedBlock

        assertEquals(header + userBlock.trimEnd(), DshProfilePatch.healedHomePatch(withUser))
        // Only comments left: DSH needs a top-level array, so the header is replaced by `[]`.
        assertEquals("[]", DshProfilePatch.healedHomePatch(header + ownedBlock))
        assertEquals("[]", DshProfilePatch.healedHomePatch(ownedBlock))
        // Already clean.
        assertNull(DshProfilePatch.healedHomePatch("[]\n"))
        // A user-owned file is never rewritten.
        assertNull(DshProfilePatch.healedHomePatch(userBlock))
    }

    @Test
    fun `the legacy whole-file shape still heals to an empty array`() {
        val legacy = """
            - id: llm-pi-ai
              config:
                providers:
                  myproxy:
                    apiKeyEnv: MYPROXY_API_KEY
                    baseURL: 'http://127.0.0.1:9000/v1'
        """.trimIndent() + "\n"

        assertEquals("[]", DshProfilePatch.healedHomePatch(legacy))
    }

    @Test
    fun `a marker above a user entry never deletes that entry`() {
        // A stray marker must not make the next entry ours: that would eat a user's provider.
        val text = "# antigem:app-owned\n" + userBlock

        assertNull("nothing of ours under the marker", DshProfilePatch.removeOwnedHomeBlock(text))
        assertNull("the file is not rewritten either", DshProfilePatch.healedHomePatch(text))
    }

    @Test
    fun `two app-owned blocks are both removed in one pass`() {
        val text = userBlock + ownedBlock + ownedBlock

        val stripped = DshProfilePatch.removeOwnedHomeBlock(text)!!

        assertFalse("no provider survives", stripped.contains("llm-pi-ai"))
        assertFalse("no marker survives", stripped.contains(DshProfilePatch.OWNED_HOME_MARKER))
        assertTrue("the user entry stays", stripped.contains("- id: my-own-patch"))
        assertNull("and a second pass finds nothing", DshProfilePatch.removeOwnedHomeBlock(stripped))
    }

    @Test
    fun `a CRLF file keeps its line endings`() {
        val text = (ownedBlock + userBlock).replace("\n", "\r\n")

        val stripped = DshProfilePatch.removeOwnedHomeBlock(text)!!

        assertFalse(stripped.contains("llm-pi-ai"))
        assertTrue("CRLF is preserved", stripped.contains("\r\n"))
    }

    @Test
    fun `a comment-only home patch still becomes an array`() {
        // DSH aborts at boot on a file with comments and no top-level array.
        assertEquals("[]", DshProfilePatch.healedHomePatch("# only a comment\n"))
        assertEquals("[]", DshProfilePatch.healedHomePatch("# header\n\n"))
        // A comment that merely mentions the entry shape is still a comment, not an entry.
        assertEquals("[]", DshProfilePatch.healedHomePatch("# note: - id: llm-pi-ai\n"))
    }
}
