package com.kevinrempel.worktime.mail

import com.kevinrempel.worktime.data.MailSettings
import com.kevinrempel.worktime.data.Profile
import com.kevinrempel.worktime.data.SickLeave
import com.kevinrempel.worktime.data.WorkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

class MailException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class Mail(val to: String, val subject: String, val body: String)

/** Sends mail through the company's SMTP server. Always encrypted (SSL or STARTTLS), never plain. Blocks. */
object Mailer {
    fun send(m: MailSettings, password: String?, mail: Mail) {
        if (!m.configured) throw MailException("mail account not set up")
        val auth = m.user.isNotBlank()
        val props = Properties().apply {
            put("mail.smtp.host", m.host.trim())
            put("mail.smtp.port", m.port.toString())
            put("mail.smtp.auth", auth.toString())
            put("mail.smtp.connectiontimeout", "20000")
            put("mail.smtp.timeout", "20000")
            put("mail.smtp.writetimeout", "20000")
            put("mail.smtp.ssl.checkserveridentity", "true")
            if (m.security == "SSL") put("mail.smtp.ssl.enable", "true")
            else { put("mail.smtp.starttls.enable", "true"); put("mail.smtp.starttls.required", "true") }
        }
        val session = Session.getInstance(props, if (!auth) null else object : Authenticator() {
            override fun getPasswordAuthentication() = PasswordAuthentication(m.user.trim(), password.orEmpty())
        })
        try {
            val msg = MimeMessage(session).apply {
                setFrom(InternetAddress(m.from.trim()))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(mail.to.trim()))
                setSubject(mail.subject, "UTF-8")
                setText(mail.body, "UTF-8")
                sentDate = Date()
            }
            Transport.send(msg)
        } catch (e: Exception) {
            throw MailException(e.message?.lineSequence()?.firstOrNull()?.take(200) ?: e.javaClass.simpleName, e)
        }
    }
}

/** The texts of the mails to the secretary, in German or English. */
object MailTexts {
    private fun date(d: LocalDate, lang: String): String =
        if (lang == "de") DateTimeFormatter.ofPattern("dd.MM.yyyy").format(d)
        else DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).format(d)

    fun sickLeave(p: Profile, lang: String, from: LocalDate, until: LocalDate): Mail {
        val birth = p.birthDate.takeIf { it.isNotBlank() }?.let { runCatching { date(LocalDate.parse(it), lang) }.getOrNull() } ?: "–"
        return if (lang == "de") Mail(
            p.secretaryEmail,
            "Krankmeldung ${p.name}",
            """
            |Guten Tag,
            |
            |hiermit melde ich mich krank. Ich bin ab dem ${date(from, lang)} voraussichtlich bis einschließlich ${date(until, lang)} arbeitsunfähig.
            |
            |Name: ${p.name}
            |Geburtsdatum: $birth
            |Krankenversicherungsnummer: ${p.insuranceNumber.ifBlank { "–" }}
            |
            |Mit freundlichen Grüßen
            |${p.name}
            """.trimMargin(),
        ) else Mail(
            p.secretaryEmail,
            "Sick leave ${p.name}",
            """
            |Hello,
            |
            |I am on sick leave from ${date(from, lang)}, expected up to and including ${date(until, lang)}.
            |
            |Name: ${p.name}
            |Date of birth: $birth
            |Health insurance number: ${p.insuranceNumber.ifBlank { "–" }}
            |
            |Kind regards
            |${p.name}
            """.trimMargin(),
        )
    }

    fun backAtWork(p: Profile, lang: String, day: LocalDate): Mail = if (lang == "de") Mail(
        p.secretaryEmail,
        "Arbeitsaufnahme ${p.name}",
        """
        |Guten Tag,
        |
        |ich habe heute, am ${date(day, lang)}, meine Arbeit wieder normal aufgenommen.
        |
        |Mit freundlichen Grüßen
        |${p.name}
        """.trimMargin(),
    ) else Mail(
        p.secretaryEmail,
        "Back at work ${p.name}",
        """
        |Hello,
        |
        |I started work again as normal today, ${date(day, lang)}.
        |
        |Kind regards
        |${p.name}
        """.trimMargin(),
    )

    fun test(p: Profile, lang: String): Mail = if (lang == "de")
        Mail(p.secretaryEmail, "WorkTime: Testnachricht", "Diese Nachricht prüft nur, ob WorkTime Mails senden kann.")
    else Mail(p.secretaryEmail, "WorkTime: test message", "This message only checks that WorkTime can send mail.")
}

/**
 * Reporting sick and being back: sends the mails and marks the days.
 * [password] gives this device's mail password (kept apart from the synced settings).
 */
class SickLeaveService(private val repo: WorkRepository, private val password: () -> String?) {

    /** What is missing before mails can go out, or null when all is set. */
    fun missing(): String? {
        val s = repo.settings.state.value
        return when {
            s.profile.name.isBlank() -> "name"
            s.profile.secretaryEmail.isBlank() -> "secretary"
            !s.mail.configured -> "mail"
            else -> null
        }
    }

    fun preview(from: LocalDate, until: LocalDate): Mail {
        val s = repo.settings.state.value
        return MailTexts.sickLeave(s.profile, s.mail.language, from, until)
    }

    /** Sends the sick note, then marks the working days [from]..[until] as sick. Nothing is marked if sending fails. */
    suspend fun reportSick(from: LocalDate, until: LocalDate, now: Long = System.currentTimeMillis()) {
        missing()?.let { throw MailException("not set up: $it") }
        val s = repo.settings.state.value
        withContext(Dispatchers.IO) { Mailer.send(s.mail, password(), preview(from, until)) }
        repo.markSick(from, until)
        repo.updateSettings { it.copy(sickLeave = SickLeave(from.toString(), until.toString(), now)) }
    }

    suspend fun sendTest() {
        val s = repo.settings.state.value
        if (s.profile.secretaryEmail.isBlank()) throw MailException("not set up: secretary")
        withContext(Dispatchers.IO) { Mailer.send(s.mail, password(), MailTexts.test(s.profile, s.mail.language)) }
    }

    /**
     * Called when work is recorded on [day] on this device. After a reported sick leave the first
     * entry sends "back at work" and frees the sick days still ahead. Returns true if the mail went out;
     * throws if it should have gone out but couldn't (it is tried again with the next entry).
     */
    suspend fun onWorkAdded(day: LocalDate): Boolean {
        val s = repo.settings.state.value
        val leave = s.sickLeave ?: return false
        val from = LocalDate.parse(leave.from)
        if (day.isBefore(from)) return false
        repo.endSickLeave(day, LocalDate.parse(leave.until))
        if (!s.mail.resumeMail) {
            repo.updateSettings { it.copy(sickLeave = null) }
            return false
        }
        missing()?.let { throw MailException("not set up: $it") }
        withContext(Dispatchers.IO) { Mailer.send(s.mail, password(), MailTexts.backAtWork(s.profile, s.mail.language, day)) }
        repo.updateSettings { it.copy(sickLeave = null) }
        return true
    }
}
