package com.kevinrempel.worktime.data

import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

data class AppSettings(
    /**
     * Target minutes per weekday, index 0 = Monday ... 6 = Sunday. Since 3.2 only the starting
     * point for the first contract (and the fallback while there is none); contracts hold the hours.
     */
    val dailyTargetMinutes: List<Int>,
    /** First day that counts towards the overtime balance. */
    val trackingStart: LocalDate,
    /** Overtime carried over from before [trackingStart], in minutes (can be negative). */
    val startingBalanceMinutes: Int,
    /** true: ";" separator and decimal comma (German Excel). false: "," and decimal point. */
    val csvGermanFormat: Boolean,
    /** Add the public holidays of Lower Saxony automatically. */
    val holidaysEnabled: Boolean = true,
    /** Silent notification with the running time while signed in. */
    val statusNotification: Boolean = true,
    /**
     * Samsung extra that makes One UI show the status bar pill (and labels it "Gemini Intelligence").
     * Off by default; only offered and used on Samsung phones.
     */
    val samsungPill: Boolean = false,
    /** Vacation days left over from before the first tracked year (can be negative). */
    val vacationCarryOverDays: Double = 0.0,
    /** About you, for the mails to the secretary. */
    val profile: Profile = Profile(),
    /** The company mail account the app sends from (the password is kept apart, on each device). */
    val mail: MailSettings = MailSettings(),
    /** The sick leave last reported, until the mail about being back at work went out. */
    val sickLeave: SickLeave? = null,
    /** Calendar items changed or removed by hand ("cal:..." sources): the import leaves them alone. */
    val calendarIgnored: List<String> = emptyList(),
) {
    fun targetMinutesFor(date: LocalDate): Int = dailyTargetMinutes[date.dayOfWeek.value - 1]
    val weeklyTargetMinutes: Int get() = dailyTargetMinutes.sum()
}

interface SettingsSource {
    val state: StateFlow<AppSettings>
    fun update(transform: (AppSettings) -> AppSettings)
}

data class Profile(
    val name: String = "",
    /** ISO yyyy-MM-dd, or empty. */
    val birthDate: String = "",
    val insuranceNumber: String = "",
    val secretaryEmail: String = "",
)

/** SMTP account. Only encrypted connections: [security] is "SSL" (usually port 465) or "STARTTLS" (587). */
data class MailSettings(
    val host: String = "",
    val port: Int = 587,
    val security: String = "STARTTLS",
    val user: String = "",
    val from: String = "",
    /** Language of the mails: "de" or "en". */
    val language: String = "de",
    /** Send "back at work" automatically with the first entry after a sick leave. */
    val resumeMail: Boolean = true,
) {
    val configured: Boolean get() = host.isNotBlank() && from.isNotBlank() && port in 1..65535
}

/** Sick from [from] to (expected) [until], both ISO dates; [reportedAt] = when the mail went out. */
data class SickLeave(val from: String, val until: String, val reportedAt: Long)
