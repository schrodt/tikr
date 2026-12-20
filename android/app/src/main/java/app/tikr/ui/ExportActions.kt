package app.tikr.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.tikr.R
import app.tikr.export.ExportFormat
import app.tikr.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ExportActions {

    /** Datei im Cache ablegen und über das Teilen-Menü an eine andere App geben. */
    suspend fun share(context: Context, content: ByteArray, format: ExportFormat, baseName: String) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            File(dir, "$baseName.${format.extension}").apply { writeBytes(content) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, baseName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, tr(R.string.export_share_title)))
    }

    suspend fun save(context: Context, uri: Uri, content: ByteArray) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(content) }
    }
}
