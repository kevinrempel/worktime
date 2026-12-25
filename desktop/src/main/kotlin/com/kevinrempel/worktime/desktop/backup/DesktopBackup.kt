package com.kevinrempel.worktime.desktop.backup

import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BackupException
import com.kevinrempel.worktime.data.BackupFolder
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.desktop.data.DesktopPrefs
import com.kevinrempel.worktime.desktop.data.Paths
import com.kevinrempel.worktime.desktop.data.writeAtomically
import com.kevinrempel.worktime.sync.ConflictLog
import com.kevinrempel.worktime.sync.ConflictNote
import com.kevinrempel.worktime.sync.SyncEngine
import com.kevinrempel.worktime.sync.SyncFolder
import com.kevinrempel.worktime.sync.SyncTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/** A plain folder (e.g. the one the Nextcloud or Seafile desktop client keeps in step) as a sync folder. */
class FileSyncFolder(private val dir: File) : SyncFolder {
    override fun list(): List<String> = dir.list()?.toList() ?: throw BackupException("can't read the folder ${dir.path}")
    override fun read(name: String): String {
        val f = File(dir, name)
        if (!f.isFile) throw FileNotFoundException(name)
        return f.readText(Charsets.UTF_8)
    }
    override fun write(name: String, text: String) = File(dir, name).writeAtomically(text)
}

/** Backup files chosen by hand: save one anywhere, or read one to restore. */
object BackupFiles {
    fun encode(d: BackupData): String = BackupCodec.encode(d)

    fun write(file: File, d: BackupData) = file.writeAtomically(encode(d))

    /** Reads and checks the backup in [file]. Nothing is changed yet. */
    fun read(file: File): BackupData {
        if (!file.isFile) throw BackupException("file not found")
        if (file.length() > BackupFolder.MAX_BYTES) throw BackupException("file too large")
        return BackupCodec.decode(file.readText(Charsets.UTF_8))
    }
}

/**
 * Automatic backups into a folder, the same rules as on the phone ([BackupFolder]); also the
 * folder the sync uses. Desktop values are kept in [prefs] under "backup.*".
 */
class AutoBackup(
    private val repo: WorkRepository,
    private val prefs: DesktopPrefs,
    private val scope: CoroutineScope,
    private val appVersion: String,
) {
    data class Status(
        val folder: File? = null,
        val lastSuccess: Long = 0,
        val lastFile: String? = null,
        val error: String? = null,
        val errorAt: Long = 0,
        val running: Boolean = false,
    ) {
        val enabled: Boolean get() = folder != null
    }

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status
    private val mutex = Mutex()
    private var pending: Job? = null

    val folder: File? get() = prefs[FOLDER]?.let(::File)

    private fun refresh(running: Boolean = false) {
        _status.value = Status(
            folder = folder,
            lastSuccess = prefs.long(LAST),
            lastFile = prefs[LAST_FILE],
            error = prefs[ERROR],
            errorAt = prefs.long(ERROR_AT),
            running = running,
        )
    }

    /** At the start, and once an hour while the app runs: the daily backup. */
    fun start() {
        refresh()
        scope.launch {
            while (isActive) {
                if (folder != null) maybeRun()
                delay(3_600_000L)
            }
        }
    }

    fun onDataChanged() {
        if (folder == null) return
        prefs.edit { put(DIRTY, "true") }
        pending?.cancel()
        pending = scope.launch {
            delay(BackupFolder.DEBOUNCE_MS)
            maybeRun()
        }
    }

    fun setFolder(dir: File) {
        if (!dir.isDirectory) throw BackupException("not a folder")
        if (!dir.canWrite()) throw BackupException("the folder can't be written to")
        prefs.edit { put(FOLDER, dir.absolutePath); put(ERROR, null); put(ERROR_AT, null); put(DIRTY, "true") }
        refresh()
        runNowAsync()
    }

    /** Stops automatic backups (and with them the sync). Files already written stay. */
    fun turnOff() {
        pending?.cancel()
        prefs.edit { for (k in listOf(FOLDER, LAST, LAST_FILE, ERROR, ERROR_AT, DIRTY)) put(k, null) }
        refresh()
    }

    fun runNowAsync() {
        scope.launch { runNow() }
    }

    private suspend fun maybeRun() {
        val signedIn = repo.snapshotNow().openSession != null
        if (BackupFolder.due(prefs.bool(DIRTY), prefs.long(LAST), System.currentTimeMillis(), signedIn)) runNow()
    }

    suspend fun runNow(): Boolean = mutex.withLock {
        val dir = folder ?: return false
        refresh(running = true)
        prefs.edit { put(DIRTY, "false") } // a change while writing sets it again
        val now = System.currentTimeMillis()
        val name = BackupFolder.fileName(now)
        val result = runCatching {
            val json = BackupCodec.encode(repo.exportBackup(appVersion))
            withContext(Dispatchers.IO) {
                if (!dir.isDirectory) throw BackupException("folder not found: ${dir.path}")
                val f = File(dir, name)
                if (f.exists()) throw BackupException("$name exists already")
                f.writeAtomically(json)
                runCatching { BackupFolder.toDelete(dir.list()?.toList().orEmpty()).forEach { File(dir, it).delete() } }
            }
        }
        prefs.edit {
            if (result.isSuccess) {
                put(LAST, now.toString()); put(LAST_FILE, name); put(ERROR, null); put(ERROR_AT, null)
            } else {
                val e = result.exceptionOrNull()
                put(ERROR, e?.message?.takeIf { it.isNotBlank() } ?: e?.javaClass?.simpleName ?: "unknown error")
                put(ERROR_AT, now.toString())
                put(DIRTY, "true")
            }
        }
        refresh()
        result.isSuccess
    }

    private companion object {
        const val FOLDER = "backup.folder"
        const val LAST = "backup.lastSuccess"
        const val LAST_FILE = "backup.lastFile"
        const val ERROR = "backup.error"
        const val ERROR_AT = "backup.errorAt"
        const val DIRTY = "backup.dirty"
    }
}

/**
 * Two-way sync with the phone (and other desktops) through the backup folder. The desktop is the
 * main device: it syncs at the start, half a minute after a change, when its window comes to the
 * front, and every [POLL_MS] while it runs (reading a local folder is cheap).
 */
class DesktopSync(
    private val repo: WorkRepository,
    private val prefs: DesktopPrefs,
    private val scope: CoroutineScope,
    private val backup: AutoBackup,
    private val appVersion: String,
) {
    data class Status(
        val enabled: Boolean = false,
        val lastSync: Long = 0,
        val devices: List<String> = emptyList(),
        val error: String? = null,
        val running: Boolean = false,
        val conflicts: List<ConflictNote> = emptyList(),
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status
    private val _newConflicts = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val newConflicts: SharedFlow<Int> = _newConflicts

    private val mutex = Mutex()
    private var pending: Job? = null
    private val tracker = SyncTracker(fileLoad(Paths.syncMeta), fileSave(Paths.syncMeta))
    private val conflicts = ConflictLog(fileLoad(Paths.syncConflicts), fileSave(Paths.syncConflicts))

    private val enabled get() = prefs.bool(ENABLED)

    /** This computer's id in the sync file name, made once. */
    private val deviceId: String by lazy {
        prefs[DEVICE_ID] ?: UUID.randomUUID().toString().take(8).also { id -> prefs.edit { put(DEVICE_ID, id) } }
    }

    private val deviceName: String by lazy {
        val host = runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()
            ?: System.getenv("HOSTNAME")
        "Desktop" + (host?.takeIf { it.isNotBlank() && it != "localhost" }?.let { " ($it)" } ?: "")
    }

    private fun engine() = SyncEngine(repo, tracker, deviceId, deviceName, appVersion, conflicts)

    private fun refresh(running: Boolean = false) {
        _status.value = Status(
            enabled = enabled,
            lastSync = prefs.long(LAST),
            devices = prefs[DEVICES]?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
            error = prefs[ERROR],
            running = running,
            conflicts = conflicts.all(),
        )
    }

    /** Notes every change with its time while sync is on, syncs once, then keeps polling. */
    fun start() {
        refresh()
        scope.launch {
            repo.snapshot.collect {
                if (!enabled) return@collect
                val changed = tracker.locked { meta -> tracker.stamp(meta, repo.exportBackup(""), System.currentTimeMillis()) }
                if (changed) schedule()
            }
        }
        scope.launch {
            while (isActive) {
                if (enabled) syncNow()
                delay(POLL_MS)
            }
        }
    }

    /** The window came to the front: get what the phone did. */
    fun onFocus() {
        if (enabled && System.currentTimeMillis() - prefs.long(LAST) > RESUME_GAP_MS) syncNowAsync()
    }

    private fun schedule() {
        pending?.cancel()
        pending = scope.launch { delay(DEBOUNCE_MS); syncNow() }
    }

    fun setEnabled(on: Boolean) {
        prefs.edit { put(ENABLED, on.toString()); put(ERROR, null) }
        refresh()
        if (on) syncNowAsync()
    }

    fun syncNowAsync() {
        scope.launch { syncNow() }
    }

    /** Syncs and waits for it (e.g. before a restore, so the restore knows everything to replace). */
    suspend fun syncNow() {
        if (!enabled) return
        mutex.withLock {
            refresh(running = true)
            val result = runCatching {
                val dir = backup.folder ?: throw BackupException("choose a backup folder first")
                if (!dir.isDirectory) throw BackupException("folder not found: ${dir.path}")
                withContext(Dispatchers.IO) { engine().sync(FileSyncFolder(dir)) }
            }
            prefs.edit {
                result.onSuccess { r ->
                    put(LAST, System.currentTimeMillis().toString())
                    put(DEVICES, r.devices.joinToString("\n"))
                    put(ERROR, if (r.unreadable.isEmpty()) null else "can't read " + r.unreadable.joinToString(", "))
                }
                result.onFailure { e -> put(ERROR, e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName) }
            }
            refresh()
            result.getOrNull()?.newConflicts?.takeIf { it > 0 }?.let { _newConflicts.tryEmit(it) }
        }
    }

    /** Puts the replaced version back here; it goes to the other devices with the next sync. */
    suspend fun takeBack(note: ConflictNote): Boolean {
        val ok = withContext(Dispatchers.IO) { engine().takeBack(note) }
        refresh()
        if (ok) syncNow()
        return ok
    }

    fun dismiss(note: ConflictNote) { conflicts.remove(note); refresh() }
    fun dismissAll() { conflicts.clear(); refresh() }
    fun markConflictsSeen() {
        if (conflicts.all().any { !it.seen }) conflicts.markSeen()
        refresh()
    }

    private companion object {
        const val DEBOUNCE_MS = 30_000L
        const val RESUME_GAP_MS = 10_000L
        const val POLL_MS = 120_000L
        const val ENABLED = "sync.enabled"
        const val DEVICE_ID = "sync.deviceId"
        const val LAST = "sync.last"
        const val DEVICES = "sync.devices"
        const val ERROR = "sync.error"

        fun fileLoad(f: File): () -> String? = { if (f.exists()) f.readText() else null }
        fun fileSave(f: File): (String) -> Unit = { f.writeAtomically(it) }
    }
}
