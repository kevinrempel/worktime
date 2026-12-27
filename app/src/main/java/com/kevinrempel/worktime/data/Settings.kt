package com.kevinrempel.worktime.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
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
    /** First day of the job: that year only gets vacation for its full months of work. null = every year counts in full. */
    val jobStart: LocalDate? = null,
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

interface SettingsSource {
    val state: StateFlow<AppSettings>
    fun update(transform: (AppSettings) -> AppSettings)
}

class SettingsStore(context: Context) : SettingsSource {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    override val state: StateFlow<AppSettings> = _state

    private fun load(): AppSettings {
        if (!prefs.contains(KEY_START)) {
            prefs.edit { putString(KEY_START, LocalDate.now().toString()) }
        }
        val targets = prefs.getString(KEY_TARGETS, null)
            ?.split(",")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 7 }
            ?: DEFAULT_TARGETS
        return AppSettings(
            dailyTargetMinutes = targets,
            trackingStart = LocalDate.parse(prefs.getString(KEY_START, null)),
            startingBalanceMinutes = prefs.getInt(KEY_BALANCE, 0),
            csvGermanFormat = prefs.getBoolean(KEY_CSV_DE, true),
            // Before v3.1 there was only an on/off switch for Lower Saxony.
            holidayState = when {
                prefs.contains(KEY_STATE) -> GermanState.entries.firstOrNull { it.name == prefs.getString(KEY_STATE, null) }
                prefs.getBoolean(KEY_HOLIDAYS, true) -> GermanState.NI
                else -> null
            },
            overtimeOffDays = prefs.getBoolean(KEY_OVERTIME_OFF, false),
            companyDaysOff = prefs.getBoolean(KEY_COMPANY_DAYS, false),
            vacationDaysPerYear = prefs.getInt(KEY_VACATION_DAYS, 30),
            jobStart = prefs.getString(KEY_JOB_START, null)?.let(LocalDate::parse),
            vacationCarryOver = prefs.getBoolean(KEY_CARRY_OVER, false),
            vacationCarriedIn = prefs.getInt(KEY_CARRIED_IN, 0),
            vacationCarryExpiry = AppSettings.parseExpiry(prefs.getString(KEY_CARRY_EXPIRY, null)),
            statusNotification = prefs.getBoolean(KEY_STATUS, true),
            samsungPill = prefs.getBoolean(KEY_SAMSUNG_PILL, false),
        )
    }

    override fun update(transform: (AppSettings) -> AppSettings) {
        val new = transform(_state.value)
        prefs.edit {
            putString(KEY_TARGETS, new.dailyTargetMinutes.joinToString(","))
            putString(KEY_START, new.trackingStart.toString())
            putInt(KEY_BALANCE, new.startingBalanceMinutes)
            putBoolean(KEY_CSV_DE, new.csvGermanFormat)
            putString(KEY_STATE, new.holidayState?.name ?: NO_STATE)
            putBoolean(KEY_OVERTIME_OFF, new.overtimeOffDays)
            putBoolean(KEY_COMPANY_DAYS, new.companyDaysOff)
            putInt(KEY_VACATION_DAYS, new.vacationDaysPerYear)
            putString(KEY_JOB_START, new.jobStart?.toString()) // null removes it
            putBoolean(KEY_CARRY_OVER, new.vacationCarryOver)
            putInt(KEY_CARRIED_IN, new.vacationCarriedIn)
            putString(KEY_CARRY_EXPIRY, AppSettings.formatExpiry(new.vacationCarryExpiry))
            putBoolean(KEY_STATUS, new.statusNotification)
            putBoolean(KEY_SAMSUNG_PILL, new.samsungPill)
        }
        _state.value = new
    }

    companion object {
        private const val KEY_TARGETS = "daily_targets"
        private const val KEY_START = "tracking_start"
        private const val KEY_BALANCE = "starting_balance"
        private const val KEY_CSV_DE = "csv_german"
        private const val KEY_HOLIDAYS = "holidays_ni"
        private const val KEY_STATE = "holiday_state"
        private const val NO_STATE = "NONE"
        private const val KEY_OVERTIME_OFF = "overtime_off_days"
        private const val KEY_COMPANY_DAYS = "company_days_off"
        private const val KEY_VACATION_DAYS = "vacation_days"
        private const val KEY_JOB_START = "job_start"
        private const val KEY_CARRY_OVER = "vacation_carry_over"
        private const val KEY_CARRIED_IN = "vacation_carried_in"
        private const val KEY_CARRY_EXPIRY = "vacation_carry_expiry"
        private const val KEY_STATUS = "status_notification"
        private const val KEY_SAMSUNG_PILL = "samsung_pill"

        /** 6 h Monday to Friday = 30 h/week. */
        val DEFAULT_TARGETS = listOf(360, 360, 360, 360, 360, 0, 0)
    }
}
