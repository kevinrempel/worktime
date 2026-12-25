package com.kevinrempel.worktime.desktop.data

import java.io.File

/**
 * Where the desktop app keeps its files: $XDG_DATA_HOME/worktime (usually ~/.local/share/worktime).
 * WORKTIME_DATA_DIR (or -Dworktime.dataDir) points it somewhere else (tests, a second profile).
 */
object Paths {
    val dataDir: File by lazy {
        val dir = (System.getProperty("worktime.dataDir") ?: System.getenv("WORKTIME_DATA_DIR"))?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(
                System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.local/share"),
                "worktime",
            )
        dir.apply { mkdirs() }
    }

    val database: File get() = File(dataDir, "worktime.db")
    val settings: File get() = File(dataDir, "settings.json")
    val prefs: File get() = File(dataDir, "desktop.properties")
    val syncMeta: File get() = File(dataDir, "sync_meta.json")
    val syncConflicts: File get() = File(dataDir, "sync_conflicts.json")
    /** What calendar imports made, and what you took over since. */
    val calendarImport: File get() = File(dataDir, "calendar_import.json")
    val lock: File get() = File(dataDir, ".lock")
}

/** Writes [text] to a temporary file first and then renames it, so a crash never leaves half a file. */
fun File.writeAtomically(text: String) {
    parentFile?.mkdirs()
    val tmp = File(parentFile, "$name.part")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) {
        delete()
        if (!tmp.renameTo(this)) throw java.io.IOException("could not write $name")
    }
}
