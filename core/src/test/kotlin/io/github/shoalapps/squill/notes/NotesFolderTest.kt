package io.github.shoalapps.squill.notes

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NotesFolderTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun aNewSetupUsesTheNewName() = assertEquals(File(dir.root, "CuttleNotes"), NotesFolder.inside(dir.root))

    @Test fun notesFromBeforeTheRenameAreStillFound() {
        val old = dir.newFolder("Squill")
        assertEquals(old, NotesFolder.inside(dir.root))
    }

    @Test fun theNewFolderWinsOnceItExists() {
        dir.newFolder("Squill")
        val new = dir.newFolder("CuttleNotes")
        assertEquals(new, NotesFolder.inside(dir.root))
    }

    @Test fun aFileWithTheOldNameIsNotAFolderOfNotes() {
        dir.newFile("Squill")
        assertEquals(File(dir.root, "CuttleNotes"), NotesFolder.inside(dir.root))
    }
}
