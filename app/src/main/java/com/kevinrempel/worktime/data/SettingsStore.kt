package com.kevinrempel.worktime.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/** Settings of the Android app, kept in SharedPreferences. */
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
            profile = Profile(
                name = prefs.getString("profile_name", "").orEmpty(),
                birthDate = prefs.getString("profile_birth", "").orEmpty(),
                insuranceNumber = prefs.getString("profile_insurance", "").orEmpty(),
                secretaryEmail = prefs.getString("profile_secretary", "").orEmpty(),
            ),
            mail = MailSettings(
                host = prefs.getString("mail_host", "").orEmpty(),
                port = prefs.getInt("mail_port", 587),
                security = prefs.getString("mail_security", "STARTTLS") ?: "STARTTLS",
                user = prefs.getString("mail_user", "").orEmpty(),
                from = prefs.getString("mail_from", "").orEmpty(),
                language = prefs.getString("mail_language", "de") ?: "de",
                resumeMail = prefs.getBoolean("mail_resume", true),
            ),
            sickLeave = prefs.getString("sick_from", null)?.let { from ->
                SickLeave(from, prefs.getString("sick_until", from) ?: from, prefs.getLong("sick_reported", 0))
            },
            calendarIgnored = prefs.getString("calendar_ignored", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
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
            putString("profile_name", new.profile.name)
            putString("profile_birth", new.profile.birthDate)
            putString("profile_insurance", new.profile.insuranceNumber)
            putString("profile_secretary", new.profile.secretaryEmail)
            putString("mail_host", new.mail.host)
            putInt("mail_port", new.mail.port)
            putString("mail_security", new.mail.security)
            putString("mail_user", new.mail.user)
            putString("mail_from", new.mail.from)
            putString("mail_language", new.mail.language)
            putBoolean("mail_resume", new.mail.resumeMail)
            val leave = new.sickLeave
            if (leave == null) { remove("sick_from"); remove("sick_until"); remove("sick_reported") }
            else { putString("sick_from", leave.from); putString("sick_until", leave.until); putLong("sick_reported", leave.reportedAt) }
            putString("calendar_ignored", new.calendarIgnored.joinToString("\n"))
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
