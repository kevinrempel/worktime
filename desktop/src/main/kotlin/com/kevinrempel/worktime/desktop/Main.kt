package com.kevinrempel.worktime.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.mail.SickLeaveService
import com.kevinrempel.worktime.sync.SyncEngine
import com.kevinrempel.worktime.sync.SyncState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** German if the computer is set to German, English otherwise. */
val GERMAN: Boolean = Locale.getDefault().language == "de"
fun tr(en: String, de: String) = if (GERMAN) de else en

data class SyncStatus(
    val folder: String? = null,
    val lastSync: Long = 0,
    val devices: List<String> = emptyList(),
    val error: String? = null,
    val running: Boolean = false,
)

/** Everything the desktop app runs on: data, saving, sync and mail. */
class DesktopApp {
    val config = DesktopConfig()
    val dao = MemoryDao()
    val settings: DesktopSettings
    val repo: WorkRepository
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val sync = MutableStateFlow(SyncStatus(folder = config["syncFolder"]))
    private val syncMutex = Mutex()
    private var pendingSave: Job? = null
    private var pendingSync: Job? = null

    init {
        val saved: SyncState? = runCatching { loadState() }.getOrElse { e ->
            // Keep the unreadable file for a look later; start with what's in the sync folder.
            Paths.stateFile.renameTo(java.io.File(Paths.dataDir, "state-unreadable-${System.currentTimeMillis()}.json"))
            messages.tryEmit(tr("Saved data couldn't be read: ", "Gespeicherte Daten nicht lesbar: ") + e.message)
            null
        }
        if (saved != null) dao.load(saved)
        settings = DesktopSettings(saved?.data?.settings ?: DEFAULT_SETTINGS)
        repo = WorkRepository(
            dao, settings,
            onChanged = { scheduleSave(); scheduleSync(20_000) },
            onWorkAdded = { day ->
                runCatching { sickService.onWorkAdded(day) }
                    .onSuccess { sent -> if (sent) messages.tryEmit(tr("\"Back at work\" sent to the secretary", "Arbeitsaufnahme an das Sekretariat gemeldet")) }
                    .onFailure { e -> messages.tryEmit(tr("\"Back at work\" not sent: ", "Arbeitsaufnahme nicht gemeldet: ") + e.message) }
            },
        )
        // Sync at the start and then every two minutes.
        scope.launch {
            while (isActive) {
                syncNow()
                delay(120_000)
            }
        }
    }

    val sickService by lazy { SickLeaveService(repo) { config["mailPassword"] } }

    fun message(text: String) { messages.tryEmit(text) }

    private fun scheduleSave() {
        pendingSave?.cancel()
        pendingSave = scope.launch { delay(400); saveNow() }
    }

    suspend fun saveNow() {
        val state = repo.syncState()
        withContext(Dispatchers.IO) { runCatching { saveState(state, config) }.onFailure { message(tr("Saving failed: ", "Speichern fehlgeschlagen: ") + it.message) } }
    }

    fun scheduleSync(afterMs: Long) {
        if (config["syncFolder"] == null) return
        pendingSync?.cancel()
        pendingSync = scope.launch { delay(afterMs); syncNow() }
    }

    fun setSyncFolder(path: String?) {
        config.set("syncFolder", path)
        sync.value = sync.value.copy(folder = path, error = null)
        if (path != null) scope.launch { syncNow() }
    }

    suspend fun syncNow() {
        val folder = config["syncFolder"] ?: return
        syncMutex.withLock {
            sync.value = sync.value.copy(running = true)
            val r = runCatching {
                withContext(Dispatchers.IO) { SyncEngine(repo, config.deviceId, config.deviceName).sync(FileSyncFolder(File(folder))) }
            }
            saveNow()
            sync.value = r.fold(
                { res -> SyncStatus(folder, System.currentTimeMillis(), res.devices, res.unreadable.takeIf { it.isNotEmpty() }?.let { "can't read " + it.joinToString() }, false) },
                { e -> sync.value.copy(error = e.message ?: e.javaClass.simpleName, running = false) },
            )
        }
    }
}

fun main() {
    val app = DesktopApp()
    application {
        Window(
            onCloseRequest = {
                runBlocking { app.saveNow(); runCatching { app.syncNow() } }
                exitApplication()
            },
            title = "WorkTime",
            icon = androidx.compose.ui.res.painterResource("icon.png"),
            state = rememberWindowState(size = DpSize(1100.dp, 780.dp)),
        ) {
            WorkTimeDesktop(app)
        }
    }
}
