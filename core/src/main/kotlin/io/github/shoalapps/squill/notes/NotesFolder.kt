package io.github.shoalapps.squill.notes

import java.io.File

/** The folder notes go in by default. The app used to be called Squill, and a folder from then is still the one to use. */
object NotesFolder {
    const val NAME = "CuttleNotes"
    private const val OLD_NAME = "Squill"

    fun inside(parent: File): File {
        val now = File(parent, NAME)
        val before = File(parent, OLD_NAME)
        return if (!now.isDirectory && before.isDirectory) before else now
    }
}
