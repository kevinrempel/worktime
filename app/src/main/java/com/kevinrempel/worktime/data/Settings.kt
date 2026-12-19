package com.kevinrempel.worktime.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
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
) {
    fun targetMinutesFor(date: LocalDate): Int = dailyTargetMinutes[date.dayOfWeek.value - 1]
    val weeklyTargetMinutes: Int get() = dailyTargetMinutes.sum()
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
            holidaysEnabled = prefs.getBoolean(KEY_HOLIDAYS, true),
            statusNotification = prefs.getBoolean(KEY_STATUS, true),
            samsungPill = prefs.getBoolean(KEY_SAMSUNG_PILL, false),
            vacationCarryOverDays = prefs.getFloat(KEY_VACATION_CARRY, 0f).toDouble(),
        )
    }

    override fun update(transform: (AppSettings) -> AppSettings) {
        val new = transform(_state.value)
        prefs.edit {
            putString(KEY_TARGETS, new.dailyTargetMinutes.joinToString(","))
            putString(KEY_START, new.trackingStart.toString())
            putInt(KEY_BALANCE, new.startingBalanceMinutes)
            putBoolean(KEY_CSV_DE, new.csvGermanFormat)
            putBoolean(KEY_HOLIDAYS, new.holidaysEnabled)
            putBoolean(KEY_STATUS, new.statusNotification)
            putBoolean(KEY_SAMSUNG_PILL, new.samsungPill)
            putFloat(KEY_VACATION_CARRY, new.vacationCarryOverDays.toFloat())
        }
        _state.value = new
    }

    companion object {
        private const val KEY_TARGETS = "daily_targets"
        private const val KEY_START = "tracking_start"
        private const val KEY_BALANCE = "starting_balance"
        private const val KEY_CSV_DE = "csv_german"
        private const val KEY_HOLIDAYS = "holidays_ni"
        private const val KEY_STATUS = "status_notification"
        private const val KEY_SAMSUNG_PILL = "samsung_pill"
        private const val KEY_VACATION_CARRY = "vacation_carry_over"

        /** 6 h Monday to Friday = 30 h/week. */
        val DEFAULT_TARGETS = listOf(360, 360, 360, 360, 360, 0, 0)
    }
}
