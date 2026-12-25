package com.kevinrempel.worktime.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/** The Android app's settings, kept in SharedPreferences. */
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
            vacationCarryOver = prefs.getBoolean(KEY_CARRY_OVER, false),
            vacationCarriedIn = prefs.getInt(KEY_CARRIED_IN, 0),
            vacationCarryExpiry = AppSettings.parseExpiry(prefs.getString(KEY_CARRY_EXPIRY, null)),
            statusNotification = prefs.getBoolean(KEY_STATUS, true),
            samsungPill = prefs.getBoolean(KEY_SAMSUNG_PILL, false),
            sickProfile = SickProfile(
                prefs.getString(KEY_SICK_NAME, null).orEmpty(),
                prefs.getString(KEY_SICK_SECRETARY, null).orEmpty(),
                prefs.getString(KEY_SICK_LANGUAGE, null) ?: "de",
            ),
            sickLeave = prefs.getString(KEY_SICK_FROM, null)?.let { from ->
                SickLeave(from, prefs.getString(KEY_SICK_UNTIL, null) ?: from, prefs.getLong(KEY_SICK_REPORTED, 0))
            },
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
            putBoolean(KEY_CARRY_OVER, new.vacationCarryOver)
            putInt(KEY_CARRIED_IN, new.vacationCarriedIn)
            putString(KEY_CARRY_EXPIRY, AppSettings.formatExpiry(new.vacationCarryExpiry))
            putBoolean(KEY_STATUS, new.statusNotification)
            putBoolean(KEY_SAMSUNG_PILL, new.samsungPill)
            putString(KEY_SICK_NAME, new.sickProfile.name)
            putString(KEY_SICK_SECRETARY, new.sickProfile.secretaryEmail)
            putString(KEY_SICK_LANGUAGE, new.sickProfile.language)
            val leave = new.sickLeave
            if (leave == null) { remove(KEY_SICK_FROM); remove(KEY_SICK_UNTIL); remove(KEY_SICK_REPORTED) }
            else { putString(KEY_SICK_FROM, leave.from); putString(KEY_SICK_UNTIL, leave.until); putLong(KEY_SICK_REPORTED, leave.reportedAt) }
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
        private const val KEY_CARRY_OVER = "vacation_carry_over"
        private const val KEY_CARRIED_IN = "vacation_carried_in"
        private const val KEY_CARRY_EXPIRY = "vacation_carry_expiry"
        private const val KEY_STATUS = "status_notification"
        private const val KEY_SAMSUNG_PILL = "samsung_pill"
        private const val KEY_SICK_NAME = "sick_name"
        private const val KEY_SICK_SECRETARY = "sick_secretary"
        private const val KEY_SICK_LANGUAGE = "sick_language"
        private const val KEY_SICK_FROM = "sick_from"
        private const val KEY_SICK_UNTIL = "sick_until"
        private const val KEY_SICK_REPORTED = "sick_reported"

        /** 6 h Monday to Friday = 30 h/week. */
        val DEFAULT_TARGETS = listOf(360, 360, 360, 360, 360, 0, 0)
    }
}
