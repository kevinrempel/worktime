package com.kevinrempel.worktime.backup

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import com.kevinrempel.worktime.data.BackupException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Lists a folder picked with the system folder picker. */
object SafFolder {
    private const val TIMEOUT_MS = 30_000L
    private const val ASK_AGAIN_MS = 10_000L

    data class Child(val documentId: String, val name: String)

    /**
     * The files in [tree]. Storage apps like Seafile and Nextcloud first answer with an empty or old
     * list marked [DocumentsContract.EXTRA_LOADING] while they ask the server, and report when it is
     * there. This waits for the real list, and throws if it doesn't come: a list that is only
     * half there must never pass as "no such file". Blocking: call from a background thread.
     */
    fun children(context: Context, tree: Uri): List<Child> {
        val cr = context.contentResolver
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        while (true) {
            val cursor = cr.query(uri, columns, null, null, null) ?: throw BackupException("the folder can't be read")
            // The cursor stays open while waiting: closing it can cancel the loading.
            cursor.use { c ->
                c.extras?.getString(DocumentsContract.EXTRA_ERROR)?.let { throw BackupException(it) }
                if (c.extras?.getBoolean(DocumentsContract.EXTRA_LOADING) != true) {
                    val out = mutableListOf<Child>()
                    while (c.moveToNext()) out += Child(c.getString(0) ?: continue, c.getString(1) ?: continue)
                    return out
                }
                val left = deadline - SystemClock.elapsedRealtime()
                if (left <= 0) throw BackupException("the folder didn't load in time")
                val loaded = CountDownLatch(1)
                val observer = object : ContentObserver(null) {
                    override fun onChange(selfChange: Boolean) = loaded.countDown()
                }
                c.registerContentObserver(observer)
                try {
                    loaded.await(minOf(left, ASK_AGAIN_MS), TimeUnit.MILLISECONDS)
                } finally {
                    c.unregisterContentObserver(observer)
                }
            }
            // A failed load is reported at once too; don't ask the server in a tight loop.
            Thread.sleep(300)
        }
    }
}
