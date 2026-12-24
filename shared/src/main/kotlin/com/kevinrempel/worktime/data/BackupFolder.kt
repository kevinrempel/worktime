package com.kevinrempel.worktime.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Rules of the automatic backup folder, the same on the phone and the desktop: file names,
 * how many files are kept, and when a backup is due.
 *
 * When: about a minute after a change, once you are signed out (while signed in at most every
 * [WHILE_SIGNED_IN_MS]), and at least once a day while the app runs. Each run writes a new
 * timestamped file, never overwrites one, and keeps the newest [KEEP] files.
 */
object BackupFolder {
    const val PREFIX = "worktime-backup-"
    const val KEEP = 30
    const val DEBOUNCE_MS = 60_000L
    const val WHILE_SIGNED_IN_MS = 6 * 3_600_000L
    const val DAILY_MS = 24 * 3_600_000L

    /** Backup files larger than this are refused when reading. */
    const val MAX_BYTES = 50L * 1024 * 1024

    private val nameFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    /** e.g. "worktime-backup-2026-12-19_173012.json". Sorting by name sorts by time. */
    fun fileName(millis: Long): String =
        PREFIX + nameFmt.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())) + ".json"

    fun isBackupFile(name: String) = name.startsWith(PREFIX) && name.endsWith(".json")

    /** Our own backup files beyond the newest [KEEP], to delete. Other files are never listed. */
    fun toDelete(names: List<String>): List<String> = names.filter(::isBackupFile).sortedDescending().drop(KEEP)

    /** True if a backup should be written now. [dirty] = changed since the last one. */
    fun due(dirty: Boolean, lastSuccess: Long, now: Long, signedIn: Boolean): Boolean = when {
        !dirty && now - lastSuccess < DAILY_MS -> false
        signedIn && now - lastSuccess < WHILE_SIGNED_IN_MS -> false // wait for signing out
        else -> true
    }
}
