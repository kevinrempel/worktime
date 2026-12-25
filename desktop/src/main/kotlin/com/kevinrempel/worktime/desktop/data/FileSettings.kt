package com.kevinrempel.worktime.desktop.data

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.SettingsSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDate

/**
 * The settings in a JSON file, in the backup format (a backup with no data), so every setting
 * the phone has is kept without a list of its own here.
 */
class FileSettings(private val file: File) : SettingsSource {
    private val _state = MutableStateFlow(load())
    override val state: StateFlow<AppSettings> = _state

    private fun load(): AppSettings {
        val saved = runCatching { if (file.exists()) BackupCodec.decode(file.readText()).settings else null }.getOrNull()
        return saved ?: DEFAULTS.copy(trackingStart = LocalDate.now()).also { save(it) }
    }

    @Synchronized
    override fun update(transform: (AppSettings) -> AppSettings) {
        val new = transform(_state.value)
        if (new == _state.value) return
        save(new)
        _state.value = new
    }

    private fun save(s: AppSettings) {
        val d = BackupData(
            createdAt = System.currentTimeMillis(), appVersion = "", settings = s,
            places = emptyList(), tags = emptyList(), sessions = emptyList(), breaks = emptyList(),
            daysOff = emptyList(), tasks = emptyList(), activities = emptyList(), hourChanges = emptyList(),
        )
        file.writeAtomically(BackupCodec.encode(d))
    }

    companion object {
        /** Same as a new phone (SettingsStore): 6 h Monday to Friday, German CSV, holidays of Lower Saxony. */
        val DEFAULTS = AppSettings(
            dailyTargetMinutes = listOf(360, 360, 360, 360, 360, 0, 0),
            trackingStart = LocalDate.now(),
            startingBalanceMinutes = 0,
            csvGermanFormat = true,
        )
    }
}

/** Small desktop-only values (folder, sync on/off, device id) in a properties file. */
class DesktopPrefs(private val file: File) {
    private val props = java.util.Properties().apply {
        if (file.exists()) runCatching { file.reader(Charsets.UTF_8).use { load(it) } }
    }

    @Synchronized operator fun get(key: String): String? = props.getProperty(key)

    /** All keys starting with [prefix]. */
    @Synchronized fun keys(prefix: String): List<String> = props.stringPropertyNames().filter { it.startsWith(prefix) }
    fun long(key: String): Long = get(key)?.toLongOrNull() ?: 0
    fun bool(key: String): Boolean = get(key) == "true"

    @Synchronized
    fun edit(block: MutableMap<String, String?>.() -> Unit) {
        val changes = mutableMapOf<String, String?>().apply(block)
        for ((k, v) in changes) if (v == null) props.remove(k) else props.setProperty(k, v)
        val out = java.io.StringWriter()
        props.store(out, "WorkTime desktop")
        file.writeAtomically(out.toString())
    }
}
