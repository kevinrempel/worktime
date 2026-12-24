package com.kevinrempel.worktime.data

import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.MonthDay

data class AppSettings(
    /** Target minutes per weekday, index 0 = Monday ... 6 = Sunday. */
    val dailyTargetMinutes: List<Int>,
    /** First day that counts towards the overtime balance. */
    val trackingStart: LocalDate,
    /** Overtime carried over from before [trackingStart], in minutes (can be negative). */
    val startingBalanceMinutes: Int,
    /** true: ";" separator and decimal comma (German Excel). false: "," and decimal point. */
    val csvGermanFormat: Boolean,
    /** Whose public holidays count as days off. null = none. */
    val holidayState: GermanState? = GermanState.NI,
    /** Offer the "Overtime off" day type (a whole day off paid with overtime). */
    val overtimeOffDays: Boolean = false,
    /** Offer "Company day off" and count the recurring company days (e.g. 24 Dec) as days off. */
    val companyDaysOff: Boolean = false,
    /** Vacation allowance per calendar year, in days. */
    val vacationDaysPerYear: Int = 30,
    /** Vacation days left at the end of a year move on to the next year. */
    val vacationCarryOver: Boolean = false,
    /** Days carried into the year of [trackingStart] (negative = overdrawn). Only used with [vacationCarryOver]. */
    val vacationCarriedIn: Int = 0,
    /** Carried days not taken by this day of the next year lapse. null = they never lapse. */
    val vacationCarryExpiry: MonthDay? = DEFAULT_CARRY_EXPIRY,
    /** Silent notification with the running time while signed in. */
    val statusNotification: Boolean = true,
    /**
     * Samsung extra that makes One UI show the status bar pill (and labels it "Gemini Intelligence").
     * Off for new installs; only offered and used on Samsung phones.
     */
    val samsungPill: Boolean = false,
    /** Who you are and where sick notes go. Birth date and insurance number are NOT here: see SecretStore. */
    val sickProfile: SickProfile = SickProfile(),
    /** The sick leave you reported and haven't come back from yet. */
    val sickLeave: SickLeave? = null,
) {
    fun targetMinutesFor(date: LocalDate): Int = dailyTargetMinutes[date.dayOfWeek.value - 1]
    val weeklyTargetMinutes: Int get() = dailyTargetMinutes.sum()

    companion object {
        /** Carried vacation days lapse after 30 September by default. */
        val DEFAULT_CARRY_EXPIRY: MonthDay = MonthDay.of(9, 30)

        /** "--09-30" for a date, "NONE" for no expiry. */
        fun formatExpiry(d: MonthDay?): String = d?.toString() ?: NO_EXPIRY
        fun parseExpiry(s: String?): MonthDay? = when (s) {
            null -> DEFAULT_CARRY_EXPIRY
            NO_EXPIRY -> null
            else -> runCatching { MonthDay.parse(s) }.getOrDefault(DEFAULT_CARRY_EXPIRY)
        }
        private const val NO_EXPIRY = "NONE"
    }
}

/** For the sick leave mails: your name, the secretary's address, the language of the mails ("de"/"en"). */
data class SickProfile(val name: String = "", val secretaryEmail: String = "", val language: String = "de") {
    val ready: Boolean get() = name.isNotBlank() && secretaryEmail.isNotBlank()
}

/** A reported sick leave: from [from], expected up to and including [until] (ISO dates). */
data class SickLeave(val from: String, val until: String, val reportedAt: Long)

interface SettingsSource {
    val state: StateFlow<AppSettings>
    fun update(transform: (AppSettings) -> AppSettings)
}
