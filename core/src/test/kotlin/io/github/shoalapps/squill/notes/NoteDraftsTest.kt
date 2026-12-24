package io.github.shoalapps.squill.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NoteDraftsTest {
    @get:Rule val dir = TemporaryFolder()
    private lateinit var vault: Vault
    private lateinit var drafts: NoteDrafts

    @Before fun setUp() {
        vault = Vault(dir.newFolder("notes"))
        drafts = NoteDrafts(vault)
        vault.create("", "Boats", "old")
    }

    private fun bodies() = vault.notes().associate { it.title to it.body }

    @Test fun typingIsHeldUntilItsWrittenAndThenForgotten() {
        assertEquals(NoteDrafts.Outcome.Nothing, drafts.write("Boats.md"))
        drafts.put("Boats.md", "old", "new")
        assertEquals("new", drafts.pending("Boats.md"))
        assertTrue(drafts.write("Boats.md") is NoteDrafts.Outcome.Saved)
        assertEquals(mapOf("Boats" to "new"), bodies())
        assertNull(drafts.pending("Boats.md"))
    }

    @Test fun aChangeUnderneathIsKeptBesideInsteadOfOverwritten() {
        // Synced in from the phone, with a pin, while something here was unsaved.
        vault.save("Boats.md", "theirs", true, "green")
        drafts.put("Boats.md", "old", "mine")
        assertTrue(drafts.write("Boats.md") is NoteDrafts.Outcome.KeptBoth)
        assertEquals(mapOf("Boats" to "mine", "Boats (from another device)" to "theirs"), bodies())
        assertTrue(vault.read("Boats.md").pinned)
        assertEquals("green", vault.read("Boats.md").colour)
    }

    @Test fun theSameWordsArrivingTwiceMakeNoCopy() {
        vault.save("Boats.md", "same", false, null)
        drafts.put("Boats.md", "old", "same")
        assertTrue(drafts.write("Boats.md") is NoteDrafts.Outcome.Saved)
        assertEquals(mapOf("Boats" to "same"), bodies())
    }

    @Test fun severalPausesInOneBurstArentTakenForSomeoneElse() {
        drafts.put("Boats.md", "old", "a")
        // The editor thinks "a" is saved already, but the disk is still catching up.
        drafts.put("Boats.md", "a", "ab")
        drafts.write("Boats.md") { drafts.put("Boats.md", "ab", "abc") }
        assertEquals("abc", drafts.pending("Boats.md"))
        drafts.write("Boats.md")
        assertEquals(mapOf("Boats" to "abc"), bodies())
    }

    @Test fun aSaveThatFailsKeepsTheWordsAndWorksLater() {
        val key = PasswordKey.create(File(vault.root, LockedNotes.ALL_NOTES_KEY), "password")
        vault.convert(key)
        vault.cipher = null
        drafts.put("Boats.md", "old", "precious")
        assertTrue(runCatching { drafts.write("Boats.md") }.isFailure)
        assertEquals(setOf("Boats.md"), drafts.waiting())
        vault.cipher = key
        drafts.write("Boats.md")
        assertEquals(mapOf("Boats" to "precious"), bodies())
        assertTrue(drafts.waiting().isEmpty())
        assertFalse(File(vault.root, "Boats.md").readText().contains("precious"))
    }

    @Test fun wordsTypedWhileANoteIsRenamedFollowIt() {
        vault.move("Boats.md", "", "Ships")
        drafts.moved("Boats.md", "Ships.md")
        drafts.put("Boats.md", "old", "new")
        drafts.write("Boats.md")
        assertEquals(mapOf("Ships" to "new"), bodies())
    }

    @Test fun renamingThereAndBackEndsUpWhereItStarted() {
        drafts.moved("A.md", "B.md"); drafts.moved("B.md", "A.md")
        drafts.put("B.md", "", "kept")
        drafts.write("B.md")
        assertTrue(bodies().values.contains("kept"))
    }

    @Test fun aNoteDeletedElsewhereMidSentenceIsRecoveredOnce() {
        vault.trash("Boats.md")
        drafts.put("Boats.md", "old", "half a sen")
        assertTrue(drafts.write("Boats.md") is NoteDrafts.Outcome.Recovered)
        drafts.put("Boats.md", "half a sen", "half a sentence")
        drafts.write("Boats.md")
        assertEquals(mapOf("Boats (recovered)" to "half a sentence"), bodies())
    }

    @Test fun aNoteDeletedHereStaysDeletedUntilThereIsAnother() {
        vault.trash("Boats.md")
        drafts.deleted("Boats.md")
        drafts.put("Boats.md", "old", "last words")
        assertEquals(NoteDrafts.Outcome.Dropped, drafts.write("Boats.md"))
        assertTrue(vault.notes().isEmpty())
        assertTrue(drafts.waiting().isEmpty())
        vault.create("", "Boats", "again")
        drafts.appeared("Boats.md")
        drafts.put("Boats.md", "again", "more")
        drafts.write("Boats.md")
        assertEquals(mapOf("Boats" to "more"), bodies())
    }
}
