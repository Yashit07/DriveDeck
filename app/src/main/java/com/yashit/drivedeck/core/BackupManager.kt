package com.yashit.drivedeck.core

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.yashit.drivedeck.data.PrefsStore
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only backup export/import + scrubbed diagnostics file share. Nothing uploaded.
 */
object BackupManager {

    fun exportSettingsFile(context: Context, prefs: PrefsStore): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = File(dir, "drivedeck_backup_$stamp.json")
        out.writeText(prefs.exportAllAsJson().toString(2))
        return out
    }

    fun exportScrubbedDiagnosticsFile(context: Context, text: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = File(dir, "drivedeck_diagnostics_scrubbed_$stamp.txt")
        out.writeText(text)
        return out
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun importFromJsonText(prefs: PrefsStore, jsonText: String): List<String> {
        return try {
            val root = JSONObject(jsonText)
            prefs.importAllFromJson(root)
        } catch (e: Throwable) {
            listOf("Backup file is invalid JSON: ${e.message}")
        }
    }
}
