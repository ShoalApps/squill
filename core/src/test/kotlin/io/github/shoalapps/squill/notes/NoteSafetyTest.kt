package io.github.shoalapps.squill.notes

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Ways a note could once be lost, hidden or cut off from what links to it. */
class NoteSafetyTest {
    @get:Rule val dir = TemporaryFolder()
    private val vault by lazy { Vault(dir.newFolder("vault")) }

    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() } }
    }.toByteArray()

    @Test fun textBetweenTwoRulesStaysInTheNote() {
        val body = "---\nDear diary, it rained\n---\nand then it stopped"
        val n = vault.create("", "Diary", body)
        assertEquals(body, n.body)
        assertEquals(body, vault.save(n.path, body, false, null).body)
        assertEquals(body, vault.save(n.path, body, true, "blue").body)
        assertEquals(body, vault.save(n.path, body, false, null).body)
        assertEquals("---\n---\n", vault.save(n.path, "---\n---\n", false, null).body)
        assertEquals("plain", vault.save(n.path, "plain", false, null).body)
    }

    @Test fun propertiesTypedIntoTheTextAreNotWrittenTwice() {
        val typed = "---\ntags: boats\n---\nBody"
        vault.create("", "P")
        assertEquals("Body", vault.save("P.md", typed, false, null).body)
        vault.save("P.md", "$typed and more", false, null)
        assertEquals("---\ntags: boats\n---\nBody and more", File(vault.root, "P.md").readText())
        vault.save("P.md", "Body", true, null)
        assertEquals("---\ntags: boats\npinned: true\n---\nBody", File(vault.root, "P.md").readText())
    }

    @Test fun blankLinesInsideAPropertyAreKept() {
        val text = "---\nabout: |\n  one\n\n  two\n---\nBody"
        File(vault.root, "B.md").writeText(text)
        vault.save("B.md", "Body", false, null)
        assertEquals(text, File(vault.root, "B.md").readText())
    }

    @Test fun changingOnlyTheCaseNeverReplacesAnotherNote() {
        vault.create("", "Boats", "capital")
        File(vault.root, "boats.md").writeText("small")
        assumeFalse("This disk ignores case", vault.notes().size == 1)
        vault.move("Boats.md", "", "boats")
        assertEquals(setOf("capital", "small"), vault.notes().map { it.body }.toSet())
    }

    @Test fun aLongNameInAnyAlphabetCanBeSaved() {
        val n = vault.create("", "海".repeat(119) + "🐟", "x")
        assertEquals("y", vault.save(n.path, "y", false, null).body)
        val again = vault.create("", "海".repeat(119) + "🐟", "second")
        assertFalse(n.path == again.path)
    }

    @Test fun aFolderReachedThroughALinkWorks() {
        val real = dir.newFolder("real")
        val link = File(dir.root, "link")
        java.nio.file.Files.createSymbolicLink(link.toPath(), real.toPath())
        val v = Vault(link)
        val n = v.create("Sub", "A", "x")
        assertEquals("Sub/A.md", n.path)
        v.save(n.path, "y", false, null)
        assertEquals("y", v.read(v.move(n.path, "", "B").path).body)
        assertEquals("x", v.history.read("B.md", v.history.list("B.md").single()))
    }

    @Test fun renamingOntoATakenNameKeepsLinksPointingAtTheRightNote() {
        vault.create("", "Boats", "top")
        vault.create("Ideas", "Fish", "fish")
        vault.create("", "Fan", "[[Fish]] [[Boats]]")
        vault.move("Ideas/Fish.md", "Ideas", "Boats")
        assertEquals("[[Ideas/Boats]] [[Boats]]", vault.read("Fan.md").body)
    }

    @Test fun aMovedNoteDoesNotTakeAnotherNotesLinks() {
        vault.create("A", "Boats", "first")
        vault.create("B/C", "Boats", "second")
        vault.create("", "Fan", "[[Boats]]")
        vault.move("B/C/Boats.md", "", "Boats")
        val link = Links.scan(vault.read("Fan.md").body).first.single()
        assertEquals("A/Boats.md", Links.resolve(link, vault.notes().map { it.path }))
    }

    @Test fun ordinaryMarkdownLinksFollowARename() {
        vault.create("", "My Note", "x")
        vault.create("", "Fan", "[one](My%20Note.md) [two](My Note.md#Top) [web](https://a.example/My%20Note.md) `[c](My%20Note.md)`")
        vault.move("My Note.md", "Sub", "New (one)")
        assertEquals("[one](New%20%28one%29.md) [two](New %28one%29.md#Top) [web](https://a.example/My%20Note.md) `[c](My%20Note.md)`", vault.read("Fan.md").body)
        assertEquals(listOf("New (one)", "New (one)#Top"), Links.scan(vault.read("Fan.md").body).first)
    }

    @Test fun picturesFollowTheirFolderAndTheirName() {
        val art = vault.createFile("Trip", "Beach", "ora") { it.write(1) }
        val sketch = vault.createSketch("Trip", "Map")
        vault.createSketch("", "Map 2")
        vault.create("", "Diary", "![[$art]]\n![[$sketch]]\n![[Map 2.svg]]\n`![[$art]]`")
        vault.renameFolder("Trip", "Holiday")
        assertEquals("![[Holiday/Beach.ora]]\n![[Holiday/Map.svg]]\n![[Map 2.svg]]\n`![[$art]]`", vault.read("Diary.md").body)
        vault.moveFile("Holiday/Beach.ora", "Holiday", "Sunset")
        vault.moveSketch("Holiday/Map.svg", "Holiday", "Route")
        assertEquals("![[Holiday/Sunset.ora]]\n![[Holiday/Route.svg]]\n![[Map 2.svg]]\n`![[$art]]`", vault.read("Diary.md").body)
    }

    @Test fun renamingADrawingLeavesItsNamesakeAlone() {
        vault.createSketch("", "Map")
        vault.createSketch("Trip", "Map")
        vault.create("", "Diary", "![[Map.svg]]\n![[Trip/Map.svg]]")
        vault.moveSketch("Trip/Map.svg", "Trip", "Route")
        assertEquals("![[Map.svg]]\n![[Trip/Route.svg]]", vault.read("Diary.md").body)
    }

    @Test fun oneOddNameDoesNotStopABackupComingIn() {
        val bytes = zip("First.md" to "1".toByteArray(), "???.md" to "2".toByteArray(), "#/Third.md" to "3".toByteArray(), "Last.md" to "4".toByteArray())
        assertEquals(4, vault.importZip(ByteArrayInputStream(bytes)))
        assertEquals(setOf("1", "2", "3", "4"), vault.notes().map { it.body }.toSet())
    }

    @Test fun notesSealedUnderAnotherKeyAreNotImportedOverAWorkingVault() {
        val sealed = NoteCipher(ByteArray(32) { 1 }).encode("x".toByteArray())
        assertEquals(1, vault.importZip(ByteArrayInputStream(zip("Sealed.md" to sealed, "Fine.md" to "ok".toByteArray()))))
        assertEquals(listOf("Fine.md"), vault.notes().map { it.path })
    }

    @Test fun oneUnreadableNoteDoesNotStopTheOthersBeingRenamed() {
        File(vault.root, "Damaged.md").writeBytes(NoteCipher(ByteArray(32) { 1 }).encode("x".toByteArray()))
        vault.create("", "A", "a")
        vault.create("", "Fan", "[[A]]")
        vault.move("A.md", "", "B")
        assertEquals("[[B]]", vault.read("Fan.md").body)
        vault.trash("Damaged.md")
        assertEquals(1, vault.trashed().size)
    }

    @Test fun aStrayHiddenFileIsNotANote() {
        File(vault.root, "._Boats.md").writeText("made by a Mac")
        assertTrue(vault.stats().isEmpty())
        assertTrue(vault.notes().isEmpty())
    }

    @Test fun aFailedSaveKeepsTheOldFileAndTidiesUp() {
        val path = vault.createFile("", "Art", "ora") { it.write(byteArrayOf(1, 2, 3)) }
        assertTrue(runCatching { vault.writeFile(path) { it.write(9); throw java.io.IOException("disk full") } }.isFailure)
        assertArrayEquals(byteArrayOf(1, 2, 3), vault.readBytes(path))
        assertEquals(listOf("Art.ora"), vault.root.list()!!.filter { "Art" in it })
    }

    @Test fun checkpointsCarryOnAfterTheClockIsPutRight() {
        var now = 40L * 24 * 60 * 60_000
        val v = Vault(dir.newFolder("clock")) { now }
        v.create("", "A", "one")
        v.save("A.md", "two", false, null)
        now -= 60 * 60_000
        v.save("A.md", "three", false, null)
        assertEquals(setOf("one", "two"), v.history.list("A.md").map { v.history.read("A.md", it) }.toSet())
    }

    @Test fun notionCanBeImportedAgainAfterEncryptionIsTakenOff() {
        val key = File(vault.root, LockedNotes.ALL_NOTES_KEY)
        vault.convert(PasswordKey.create(key, "password"))
        val export = zip("Trip/Page 0123456789abcdef0123456789abcdef.md" to "hello".toByteArray())
        assertEquals(1, NotionImport.import(vault, ByteArrayInputStream(export)).imported)
        vault.convert(null); key.delete()
        assertEquals(NotionImport.Result(0, 1, 0, 0), NotionImport.import(vault, ByteArrayInputStream(export)))
    }

    @Test fun movingRefusesToMixNotesEncryptedWithDifferentPasswords() {
        fun sealed(name: String) = Vault(dir.newFolder(name)).apply {
            create("", name, "from $name")
            convert(PasswordKey.create(File(root, LockedNotes.ALL_NOTES_KEY), name))
        }
        val a = sealed("a"); val b = sealed("b")
        assertTrue(runCatching { VaultMover.move(a.root, b.root) }.exceptionOrNull() is VaultException)
        assertEquals("from a", a.read("a.md").body)
        assertEquals("from b", b.read("b.md").body)
        assertFalse(File(b.root, "a.md").exists())
    }

    @Test fun movingKeepsLockedNotesFromBothPlacesAndDates() {
        val from = dir.newFolder("from"); val to = dir.newFolder("to")
        LockedNotes(from).apply { setUp("one"); save("Mine", "secret") }
        LockedNotes(to).apply { setUp("two"); save("Theirs", "other") }
        File(from, "Old.md").apply { writeText("x"); setLastModified(1_000_000_000_000) }
        VaultMover.move(from, to)
        assertEquals(1_000_000_000_000, File(to, "Old.md").lastModified())
        val locked = LockedNotes(to).apply { unlock("two") }
        assertEquals(1, locked.restoredSets())
        assertEquals(1, locked.mergeRestored("one"))
        assertEquals(setOf("secret", "other"), locked.notes().map { it.body }.toSet())
    }

    @Test fun aTableInsideATableKeepsTheRowsBeforeIt() {
        fun p(t: String) = "<w:p><w:r><w:t>$t</w:t></w:r></w:p>"
        val doc = "<w:document><w:body><w:tbl><w:tr><w:tc>${p("a")}</w:tc><w:tc>${p("b")}</w:tc></w:tr>" +
            "<w:tr><w:tc>${p("c")}<w:tbl><w:tr><w:tc>${p("in")}</w:tc></w:tr></w:tbl>${p("d")}</w:tc><w:tc>${p("e")}</w:tc></w:tr></w:tbl></w:body></w:document>"
        val table = Markdown.parse(Docx.import(ByteArrayInputStream(zip("word/document.xml" to doc.toByteArray())))).single() as Block.Table
        assertEquals(listOf("a", "b"), table.header)
        assertEquals(listOf(listOf("c in d", "e")), table.rows)
    }

    @Test fun aPipeInACellStaysInIt() {
        val table = Markdown.parse("| a \\| b | [[Boats\\|the boats]] |\n|---|---|") .single() as Block.Table
        assertEquals(listOf("a | b", "[[Boats|the boats]]"), table.header)
    }
}
