package com.kevinrempel.worktime.export

import android.content.Context
import android.net.Uri

/** Writes a CSV file (see [CsvExport.build]) to a document the user picked. */
fun CsvExport.write(context: Context, uri: Uri, text: String) {
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(fileBytes(text)) } ?: error("Could not open file")
}
