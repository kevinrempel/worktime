package com.kevinrempel.worktime.desktop

import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.Holiday
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringsTest {
    private fun keys(lang: String): Set<String> {
        val f = File("../app/src/main/res/${if (lang == "en") "values" else "values-de"}/strings.xml")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
        val out = mutableSetOf<String>()
        for (tag in listOf("string", "plurals")) {
            val n = doc.getElementsByTagName(tag)
            for (i in 0 until n.length) out += (n.item(i) as org.w3c.dom.Element).getAttribute("name")
        }
        return out
    }

    @Test fun androidEscapes() {
        assertEquals("Today's time", Strings.unescape("Today\\'s time"))
        assertEquals("Tag \"Desk\"", Strings.unescape("Tag \\\"Desk\\\""))
        assertEquals("a\nb", Strings.unescape("a\\nb"))
        assertEquals("one two", Strings.unescape("  one\n    two "))
        assertEquals("  kept  ", Strings.unescape("\"  kept  \""))
    }

    @Test fun formatsLikeAndroid() {
        assertEquals("Week 7", tr("week_n", 7).replace("Woche", "Week"))
        assertTrue(trn("in_days", 1, 1).isNotBlank())
        assertEquals("missing_key_xyz", tr("missing_key_xyz"))
    }

    /** Every key the desktop code asks for exists in English and in German. */
    @Test fun everyUsedKeyExists() {
        val en = keys("en")
        val de = keys("de")
        val used = mutableSetOf<String>()
        val call = Regex("""\btrn?\(\s*"([a-z0-9_]+)"""")
        val pane = Regex("""\("([a-z0-9_]+)", Icons\.""")
        val sortKey = Regex("""\("(dt_[a-z0-9_]+)"\)[,;]""")
        val group = Regex("""group = "([a-z0-9_]+)"""")
        File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val text = f.readText()
            for (r in listOf(call, pane, group, sortKey)) r.findAll(text).forEach { used += it.groupValues[1] }
        }
        // Keys built from enum names in Labels.kt.
        DayType.entries.forEach { used += "daytype_" + it.name.lowercase() }
        Holiday.entries.forEach { used += "hol_" + it.name.lowercase() }
        GermanState.entries.forEach { used += "state_" + it.name.lowercase() }
        used += "state_none"
        com.kevinrempel.worktime.calendar.CalendarRole.entries.forEach { used += "dt_cal_role_" + it.name.lowercase() }
        used.removeAll { it.endsWith("_") } // prefixes completed in Labels.kt, checked above
        val missingEn = used - en
        val missingDe = used - de
        assertTrue("missing in values/strings.xml: $missingEn", missingEn.isEmpty())
        assertTrue("missing in values-de/strings.xml: $missingDe", missingDe.isEmpty())
    }
}
