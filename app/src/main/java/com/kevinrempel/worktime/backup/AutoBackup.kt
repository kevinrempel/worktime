package com.kevinrempel.worktime.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BackupException
import com.kevinrempel.worktime.repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Backup files chosen by hand: save one anywhere, or read one to restore. */
object BackupFiles {
    private const val MAX_BYTES = 50L * 1024 * 1024
    private val nameFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    const val PREFIX = "worktime-backup-"

    /** e.g. "worktime-backup-2026-12-19_173012.json". Sorting by name sorts by time. */
    fun fileName(millis: Long): String =
        PREFIX + nameFmt.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())) + ".json"

    fun appVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    suspend fun encodeCurrent(context: Context): String =
        BackupCodec.encode(context.repo.exportBackup(appVersion(context)))

    /** Writes a backup of the current data to [uri] (from the system "save as" screen). */
    suspend fun writeTo(context: Context, uri: Uri) {
        val json = encodeCurrent(context)
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri, "w")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: throw BackupException("could not open the file")
        }
    }

    /** Reads and checks the backup at [uri]. Nothing is changed yet. */
    suspend fun read(context: Context, uri: Uri): BackupData = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = input.readNBytesCompat(MAX_BYTES + 1)
            if (buf.size > MAX_BYTES) throw BackupException("file too large")
            buf
        } ?: throw BackupException("could not open the file")
        BackupCodec.decode(bytes.toString(Charsets.UTF_8))
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (total < limit) {
            val n = read(buf, 0, minOf(buf.size.toLong(), limit - total).toInt())
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }
}

/**
 * Automatic backups into a folder the user picked with the system folder picker.
 *
 * WorkTime has no internet permission. The folder can belong to any app that offers its storage
 * to Android: the Seafile or Nextcloud app (which upload straight to the server), a DAVx⁵ WebDAV
 * mount, or a local folder that a sync app (Syncthing, FolderSync) uploads.
 *
 * When: about a minute after a change, once you are signed out (while signed in at most every
 * [WHILE_SIGNED_IN_MS]), and at least once a day when the app runs. Each run writes a new
 * timestamped file, never overwrites one, and keeps the newest [KEEP] files.
 */
object AutoBackup {
    const val KEEP = 30
    private const val DEBOUNCE_MS = 60_000L
    private const val WHILE_SIGNED_IN_MS = 6 * 3_600_000L
    private const val DAILY_MS = 24 * 3_600_000L
    private const val WARN_AFTER_MS = 3 * DAILY_MS
    private val OPEN_RETRY_DELAYS_MS = longArrayOf(1_000, 5_000, 15_000)

    private const val KEY_FOLDER = "folder"
    private const val KEY_FOLDER_NAME = "folder_name"
    private const val KEY_LAST_SUCCESS = "last_success"
    private const val KEY_LAST_FILE = "last_file"
    private const val KEY_ERROR = "error"
    private const val KEY_ERROR_AT = "error_at"
    private const val KEY_DIRTY = "dirty"

    data class Status(
        val folder: Uri? = null,
        val folderName: String? = null,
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var pending: Job? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)

    private fun folder(context: Context): Uri? = prefs(context).getString(KEY_FOLDER, null)?.let(Uri::parse)

    private fun refresh(context: Context, running: Boolean = false) {
        val p = prefs(context)
        _status.value = Status(
            folder = folder(context),
            folderName = p.getString(KEY_FOLDER_NAME, null),
            lastSuccess = p.getLong(KEY_LAST_SUCCESS, 0),
            lastFile = p.getString(KEY_LAST_FILE, null),
            error = p.getString(KEY_ERROR, null),
            errorAt = p.getLong(KEY_ERROR_AT, 0),
            running = running,
        )
    }

    /** Called when the app process starts (also after a reboot or an update). */
    fun onAppStart(context: Context) {
        val app = context.applicationContext
        refresh(app)
        if (folder(app) == null) return
        scope.launch { maybeRun(app) }
    }

    /**
     * Called when the app comes to the screen: catches up on a backup that is due or failed.
     * In the background Android may block the network for the storage app (Seafile then reports
     * "Network error"), so this is the moment when a retry is most likely to work.
     *
     * Returns the error to tell the user about, or null. A failure is only worth a message when all
     * tries failed and there has been no backup for [WARN_AFTER_MS]; Settings always shows it.
     */
    suspend fun retryOnOpen(context: Context): String? {
        val app = context.applicationContext
        if (folder(app) == null) return null
        // In our own scope: closing the screen must not cut off a file that is being written.
        return scope.async {
            for (wait in OPEN_RETRY_DELAYS_MS) {
                delay(wait)
                if (maybeRun(app)) return@async null
            }
            val s = _status.value
            s.error?.takeIf { System.currentTimeMillis() - s.lastSuccess >= WARN_AFTER_MS }
        }.await()
    }

    /** Called after every change to the data. */
    fun onDataChanged(context: Context) {
        val app = context.applicationContext
        if (folder(app) == null) return
        prefs(app).edit { putBoolean(KEY_DIRTY, true) }
        pending?.cancel()
        pending = scope.launch {
            delay(DEBOUNCE_MS)
            maybeRun(app)
        }
    }

    /** Uses [tree] (from the system folder picker) from now on and backs up right away. */
    fun setFolder(context: Context, tree: Uri) {
        val app = context.applicationContext
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        app.contentResolver.takePersistableUriPermission(tree, flags)
        val old = folder(app)
        if (old != null && old != tree) runCatching { app.contentResolver.releasePersistableUriPermission(old, flags) }
        prefs(app).edit {
            putString(KEY_FOLDER, tree.toString())
            putString(KEY_FOLDER_NAME, folderLabel(app, tree))
            remove(KEY_ERROR)
            remove(KEY_ERROR_AT)
            putBoolean(KEY_DIRTY, true)
        }
        refresh(app)
        scope.launch { runNow(app) }
    }

    /** Stops automatic backups. Files already written stay where they are. */
    fun turnOff(context: Context) {
        val app = context.applicationContext
        pending?.cancel()
        folder(app)?.let { uri ->
            runCatching {
                app.contentResolver.releasePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        prefs(app).edit { clear() }
        refresh(app)
    }

    /** "Back up now" in Settings. */
    fun runNowAsync(context: Context) {
        val app = context.applicationContext
        scope.launch { runNow(app) }
    }

    /** Backs up if one is due. False only if it was due and failed. */
    private suspend fun maybeRun(context: Context): Boolean = mutex.withLock {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val last = p.getLong(KEY_LAST_SUCCESS, 0)
        val dirty = p.getBoolean(KEY_DIRTY, false)
        if (!dirty && now - last < DAILY_MS) return true
        val signedIn = context.repo.snapshotNow().openSession != null
        if (signedIn && now - last < WHILE_SIGNED_IN_MS) return true // wait for signing out
        runLocked(context)
    }

    private suspend fun runNow(context: Context): Boolean {
        mutex.withLock { return runLocked(context) }
    }

    private suspend fun runLocked(context: Context): Boolean {
        val tree = folder(context) ?: return false
        refresh(context, running = true)
        val p = prefs(context)
        p.edit { putBoolean(KEY_DIRTY, false) } // a change while writing sets it again
        val now = System.currentTimeMillis()
        val name = BackupFiles.fileName(now)
        val result = runCatching {
            val json = BackupFiles.encodeCurrent(context)
            withContext(Dispatchers.IO) {
                writeFile(context, tree, name, json.toByteArray(Charsets.UTF_8))
                runCatching { prune(context, tree) } // old files left over are no reason to report a failure
            }
        }
        p.edit {
            if (result.isSuccess) {
                putLong(KEY_LAST_SUCCESS, now)
                putString(KEY_LAST_FILE, name)
                remove(KEY_ERROR)
                remove(KEY_ERROR_AT)
            } else {
                val e = result.exceptionOrNull()
                putString(KEY_ERROR, e?.message?.takeIf { it.isNotBlank() } ?: e?.javaClass?.simpleName ?: "unknown error")
                putLong(KEY_ERROR_AT, now)
                putBoolean(KEY_DIRTY, true)
            }
        }
        refresh(context)
        return result.isSuccess
    }

    private fun writeFile(context: Context, tree: Uri, name: String, bytes: ByteArray) {
        val cr = context.contentResolver
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val doc = DocumentsContract.createDocument(cr, dir, "application/json", name)
            ?: throw BackupException("the folder can't be written to")
        try {
            cr.openOutputStream(doc, "w")?.use { it.write(bytes) } ?: throw BackupException("could not open the new file")
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(cr, doc) } // don't leave a broken file behind
            throw e
        }
    }

    /** Deletes our own backup files beyond the newest [KEEP]. Other files in the folder are not touched. */
    private fun prune(context: Context, tree: Uri) {
        val cr = context.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val ours = mutableListOf<Pair<String, String>>() // document id, name
        cr.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (name.startsWith(BackupFiles.PREFIX) && name.endsWith(".json")) ours += id to name
            }
        }
        ours.sortedByDescending { it.second }.drop(KEEP).forEach { (id, _) ->
            runCatching { DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
        }
    }

    /** "Nextcloud › WorkTime": the app that owns the folder, and the folder's name. */
    private fun folderLabel(context: Context, tree: Uri): String {
        val folderName = runCatching {
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        val appName = runCatching {
            val pm = context.packageManager
            tree.authority?.let { pm.resolveContentProvider(it, 0)?.loadLabel(pm)?.toString() }
        }.getOrNull()
        return listOfNotNull(appName, folderName).joinToString(" › ").ifEmpty { tree.toString() }
    }
}
