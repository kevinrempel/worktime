package com.kevinrempel.worktime.desktop

import com.kevinrempel.worktime.data.SickProfile
import com.kevinrempel.worktime.mail.Mail
import com.kevinrempel.worktime.mail.MailTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.net.URLDecoder
import java.time.LocalDate

class SickMailTest {
    private val p = SickProfile("Eve Example", "sekretariat@example.org", "de")
    private val from = LocalDate.of(2026, 12, 14)

    @Test fun sickNoteHasTheDetailsGiven() {
        val m = MailTexts.sickLeave(p, "1990-05-03", "A123456789", from, from.plusDays(2))
        assertEquals("sekretariat@example.org", m.to)
        assertEquals("Krankmeldung Eve Example", m.subject)
        assertTrue(m.body.contains("ab dem 14.12.2026 voraussichtlich bis einschließlich 16.12.2026"))
        assertTrue(m.body.contains("Geburtsdatum: 03.05.1990"))
        assertTrue(m.body.contains("Krankenversicherungsnummer: A123456789"))
        // Not stored on this device: those lines are left out.
        val bare = MailTexts.sickLeave(p.copy(language = "en"), null, " ", from, from)
        assertTrue(bare.body.contains("I am unable to work on 14 December 2026."))
        assertFalse(bare.body.contains("birth"))
        assertFalse(bare.body.contains("insurance"))
        assertEquals("Back at work Eve Example", MailTexts.backAtWork(p.copy(language = "en"), from.plusDays(1)).subject)
    }

    @Test fun mailtoKeepsEverythingIntact() {
        val m = Mail("a.b@example.org", "Krankmeldung Jörg & Co", "Zeile 1\nZeile 2: 50% & mehr?")
        val uri = m.mailto()
        URI(uri) // valid
        assertTrue(uri.startsWith("mailto:a.b@example.org?subject="))
        assertFalse(uri.contains("+"))
        val q = uri.substringAfter('?').split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8) }
        assertEquals("Krankmeldung Jörg & Co", q["subject"])
        assertEquals("Zeile 1\r\nZeile 2: 50% & mehr?", q["body"])
    }
}
