package com.kevinrempel.worktime.mail

import com.kevinrempel.worktime.data.SickProfile
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * The sick leave mails to the secretary. WorkTime only fills them in; your mail program (the
 * phone's mail app, Thunderbird on the desktop) sends them, so WorkTime needs no mail account,
 * no password and no internet.
 */

data class Mail(val to: String, val subject: String, val body: String) {
    /** As a mailto: link (RFC 6068): %20 for spaces, CRLF line ends. */
    fun mailto(): String {
        // The String overload: the Charset one needs Android 13.
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return "mailto:" + to.trim().split(',', ';').filter { it.isNotBlank() }.joinToString(",") { enc(it.trim()).replace("%40", "@") } +
            "?subject=" + enc(subject) + "&body=" + enc(body.replace("\r\n", "\n").replace("\n", "\r\n"))
    }
}

/**
 * Birth date and health insurance number: kept only on each device, encrypted there (Android
 * Keystore on the phone, the GNOME keyring on the desktop). Never in settings, backups or sync files.
 */
interface SecretStore {
    fun get(key: String): String?
    /** null or blank removes it. Throws if it can't be stored safely (then nothing is stored). */
    fun set(key: String, value: String?)

    companion object {
        const val BIRTH_DATE = "birth_date"
        const val INSURANCE = "insurance_number"
    }
}

/** The texts of the mails, in German or English ([SickProfile.language]). */
object MailTexts {
    private fun date(d: LocalDate, lang: String): String =
        if (lang == "de") DateTimeFormatter.ofPattern("dd.MM.yyyy").format(d)
        else DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).format(d)

    /** [birthDate] ISO yyyy-MM-dd and [insurance] from the device's [SecretStore]; missing ones are left out. */
    fun sickLeave(p: SickProfile, birthDate: String?, insurance: String?, from: LocalDate, until: LocalDate): Mail {
        val de = p.language == "de"
        val birth = birthDate?.let { runCatching { date(LocalDate.parse(it), p.language) }.getOrNull() }
        val lines = buildList {
            add("Name: " + p.name.trim())
            birth?.let { add((if (de) "Geburtsdatum: " else "Date of birth: ") + it) }
            insurance?.trim()?.takeIf { it.isNotEmpty() }?.let { add((if (de) "Krankenversicherungsnummer: " else "Health insurance number: ") + it) }
        }.joinToString("\n")
        val range = if (from == until) {
            if (de) "Ich bin am ${date(from, p.language)} arbeitsunfähig." else "I am unable to work on ${date(from, p.language)}."
        } else {
            if (de) "Ich bin ab dem ${date(from, p.language)} voraussichtlich bis einschließlich ${date(until, p.language)} arbeitsunfähig."
            else "I am unable to work from ${date(from, p.language)}, expected up to and including ${date(until, p.language)}."
        }
        return if (de) Mail(
            p.secretaryEmail, "Krankmeldung ${p.name.trim()}",
            "Guten Tag,\n\nhiermit melde ich mich krank. $range\n\n$lines\n\nMit freundlichen Grüßen\n${p.name.trim()}",
        ) else Mail(
            p.secretaryEmail, "Sick leave ${p.name.trim()}",
            "Hello,\n\nI am reporting sick. $range\n\n$lines\n\nKind regards\n${p.name.trim()}",
        )
    }

    fun backAtWork(p: SickProfile, day: LocalDate): Mail = if (p.language == "de") Mail(
        p.secretaryEmail, "Arbeitsaufnahme ${p.name.trim()}",
        "Guten Tag,\n\nich habe am ${date(day, p.language)} meine Arbeit wieder aufgenommen.\n\nMit freundlichen Grüßen\n${p.name.trim()}",
    ) else Mail(
        p.secretaryEmail, "Back at work ${p.name.trim()}",
        "Hello,\n\nI started work again on ${date(day, p.language)}.\n\nKind regards\n${p.name.trim()}",
    )
}
