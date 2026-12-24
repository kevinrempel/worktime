package com.kevinrempel.worktime.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.content.edit
import com.kevinrempel.worktime.data.BackupException
import com.kevinrempel.worktime.repo
import com.kevinrempel.worktime.sync.ConflictLog
import com.kevinrempel.worktime.sync.ConflictNote
import com.kevinrempel.worktime.sync.SyncEngine
import com.kevinrempel.worktime.sync.SyncFolder
import com.kevinrempel.worktime.sync.SyncTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/** A folder picked with the system folder picker (e.g. in the Nextcloud or Seafile app), as a sync folder. */
class SafSyncFolder(private val context: Context, private val tree: Uri) : SyncFolder {
    private val cr get() = context.contentResolver
    private val treeId = DocumentsContract.getTreeDocumentId(tree)
    private val dir = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)

    private fun children(): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>() // document id, name
        cr.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c -> while (c.moveToNext()) out += (c.getString(0) ?: continue) to (c.getString(1) ?: continue) }
        return out
    }

    private fun uriOf(name: String): Uri? =
        children().firstOrNull { it.second == name }?.let { DocumentsContract.buildDocumentUriUsingTree(tree, it.first) }

    override fun list(): List<String> = children().map { it.second }

    override fun read(name: String): String {
        val uri = uriOf(name) ?: throw FileNotFoundException(name)
        return cr.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: throw FileNotFoundException(name)
    }

    override fun write(name: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val existing = uriOf(name)
        if (existing != null) {
            // Overwrite in place; providers that can't truncate get the file deleted and made again.
            val ok = runCatching { cr.openOutputStream(existing, "wt")?.use { it.write(bytes) } != null }.getOrDefault(false)
            if (ok) return
            runCatching { DocumentsContract.deleteDocument(cr, existing) }
        }
        val doc = DocumentsContract.createDocument(cr, dir, "application/json", name)
            ?: throw BackupException("the folder can't be written to")
        cr.openOutputStream(doc, "w")?.use { it.write(bytes) } ?: throw BackupException("could not open the sync file")
    }
}

/**
 * Two-way sync with the other devices (e.g. the desktop app) through the automatic backup folder.
 * Runs when the app starts or comes to the front, and half a minute after a change. Never in
 * the background otherwise.
 */
object SyncManager {
    private const val DEBOUNCE_MS = 30_000L
    private const val RESUME_GAP_MS = 10_000L
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_LAST = "last_sync"
    private const val KEY_DEVICES = "devices"
    private const val KEY_ERROR = "error"

    data class Status(
        val enabled: Boolean = false,
        val lastSync: Long = 0,
        /** The other devices found in the folder at the last sync. */
        val devices: List<String> = emptyList(),
        val error: String? = null,
        val running: Boolean = false,
        /** Changes that were replaced because the same thing was changed on another device too. */
        val conflicts: List<ConflictNote> = emptyList(),
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status

    /** Number of new conflicts found by a sync, for a message while the app is open. */
    private val _newConflicts = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val newConflicts: SharedFlow<Int> = _newConflicts

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var pending: Job? = null
    private var tracker: SyncTracker? = null
    private var conflictLog: ConflictLog? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("sync", Context.MODE_PRIVATE)

    private fun enabled(c: Context) = prefs(c).getBoolean(KEY_ENABLED, false)

    /** This phone's id in the file name, made once. */
    private fun deviceId(c: Context): String {
        val p = prefs(c)
        return p.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().take(8).also { id -> p.edit { putString(KEY_DEVICE_ID, id) } }
    }

    /** What changed when, kept next to the database (never in the shared folder). */
    private fun tracker(c: Context): SyncTracker = tracker ?: run {
        val (load, save) = fileStore(c, "sync_meta.json")
        SyncTracker(load, save).also { tracker = it }
    }

    private fun fileStore(c: Context, name: String): Pair<() -> String?, (String) -> Unit> {
        val file = File(c.applicationContext.filesDir, name)
        return { if (file.exists()) file.readText() else null } to { text: String ->
            val tmp = File(file.parentFile, file.name + ".part")
            tmp.writeText(text)
            tmp.renameTo(file)
        }
    }

    private fun conflicts(c: Context): ConflictLog = conflictLog ?: run {
        val (load, save) = fileStore(c, "sync_conflicts.json")
        ConflictLog(load, save).also { conflictLog = it }
    }

    private fun engine(c: Context) =
        SyncEngine(c.repo, tracker(c), deviceId(c), Build.MODEL ?: "Android", BackupFiles.appVersion(c), conflicts(c))

    /** Puts the replaced version back on this device; it goes to the others with the next sync. */
    suspend fun takeBack(context: Context, note: ConflictNote): Boolean {
        val app = context.applicationContext
        val ok = withContext(Dispatchers.IO) { engine(app).takeBack(note) }
        refresh(app)
        if (ok) syncNow(app)
        return ok
    }

    fun dismiss(context: Context, note: ConflictNote) {
        conflicts(context).remove(note)
        refresh(context)
    }

    fun dismissAll(context: Context) {
        conflicts(context).clear()
        refresh(context)
    }

    fun markConflictsSeen(context: Context) {
        if (conflicts(context).all().any { !it.seen }) conflicts(context).markSeen()
        refresh(context)
    }

    private fun refresh(c: Context, running: Boolean = false) {
        val p = prefs(c)
        _status.value = Status(
            enabled = p.getBoolean(KEY_ENABLED, false),
            lastSync = p.getLong(KEY_LAST, 0),
            devices = p.getString(KEY_DEVICES, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
            error = p.getString(KEY_ERROR, null),
            running = running,
            conflicts = conflicts(c).all(),
        )
    }

    /** From Application.onCreate: notes every change with its time while sync is on, and syncs once. */
    fun onAppStart(context: Context) {
        val app = context.applicationContext
        refresh(app)
        scope.launch {
            app.repo.snapshot.collect {
                if (!enabled(app)) return@collect
                val t = tracker(app)
                val changed = t.locked { meta -> t.stamp(meta, app.repo.exportBackup(""), System.currentTimeMillis()) }
                if (changed) schedule(app)
            }
        }
        if (enabled(app)) scope.launch { syncNow(app) }
    }

    /** The app came to the front: get what the other devices did. */
    fun onResume(context: Context) {
        val app = context.applicationContext
        if (enabled(app) && System.currentTimeMillis() - prefs(app).getLong(KEY_LAST, 0) > RESUME_GAP_MS) scope.launch { syncNow(app) }
    }

    private fun schedule(app: Context) {
        pending?.cancel()
        pending = scope.launch { delay(DEBOUNCE_MS); syncNow(app) }
    }

    fun setEnabled(context: Context, on: Boolean) {
        val app = context.applicationContext
        prefs(app).edit { putBoolean(KEY_ENABLED, on); remove(KEY_ERROR) }
        refresh(app)
        if (on) scope.launch { syncNow(app) }
    }

    fun syncNowAsync(context: Context) {
        val app = context.applicationContext
        scope.launch { syncNow(app) }
    }

    /** Syncs and waits for it (e.g. before a restore, so the restore knows everything to replace). */
    suspend fun syncNow(c: Context) {
        if (!enabled(c)) return
        mutex.withLock {
            refresh(c, running = true)
            val result = runCatching {
                val folder = AutoBackup.status.value.folder ?: throw BackupException("choose a backup folder first")
                withContext(Dispatchers.IO) { engine(c).sync(SafSyncFolder(c, folder)) }
            }
            prefs(c).edit {
                result.onSuccess { r ->
                    putLong(KEY_LAST, System.currentTimeMillis())
                    putString(KEY_DEVICES, r.devices.joinToString("\n"))
                    if (r.unreadable.isEmpty()) remove(KEY_ERROR)
                    else putString(KEY_ERROR, "can't read " + r.unreadable.joinToString(", "))
                }
                result.onFailure { e -> putString(KEY_ERROR, e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName) }
            }
            refresh(c)
            result.getOrNull()?.newConflicts?.takeIf { it > 0 }?.let { _newConflicts.tryEmit(it) }
        }
    }
}
