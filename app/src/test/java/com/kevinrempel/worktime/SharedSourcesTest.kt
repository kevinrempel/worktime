package com.kevinrempel.worktime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * shared/ is also built for the desktop (plain JVM), where Android classes don't exist.
 * Only Room's annotations (room-common) are allowed there.
 */
class SharedSourcesTest {
    private val allowed = setOf(
        "Dao", "Delete", "Entity", "ForeignKey", "Index", "Insert", "OnConflictStrategy", "PrimaryKey",
        "Query", "Transaction", "Update", "Upsert",
    ).map { "androidx.room.$it" }.toSet()

    @Test
    fun sharedCodeUsesNoAndroidClasses() {
        // Unit tests run in app/.
        val root = File("../shared/src/main/kotlin")
        val files = root.walk().filter { it.extension == "kt" }.toList()
        assertTrue("no sources found in $root", files.isNotEmpty())
        val bad = files.flatMap { f ->
            f.readLines()
                .map { it.trim().removePrefix("import ").trim() }
                .filter { (it.startsWith("android.") || it.startsWith("androidx.")) && it !in allowed }
                .map { "${f.name}: $it" }
        }
        assertEquals(emptyList<String>(), bad)
    }
}
