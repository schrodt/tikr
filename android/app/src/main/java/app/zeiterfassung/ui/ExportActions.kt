package app.zeiterfassung.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.zeiterfassung.data.TimeRepository
import app.zeiterfassung.export.ExportFormat
import app.zeiterfassung.export.Exporters
import app.zeiterfassung.integration.EventMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ExportActions {

    suspend fun render(repo: TimeRepository, format: ExportFormat, fromMs: Long?, toMs: Long?): String =
        withContext(Dispatchers.IO) {
            val entries = if (fromMs != null && toMs != null) repo.getRange(fromMs, toMs) else repo.getAll()
            Exporters.export(format, entries.map(EventMapper::toEntryDto))
        }

    /** Datei im Cache ablegen und über das Teilen-Menü an eine andere App geben. */
    suspend fun share(context: Context, content: String, format: ExportFormat, baseName: String) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            File(dir, "$baseName.${format.extension}").apply { writeText(content, Charsets.UTF_8) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, baseName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Export teilen"))
    }

    suspend fun save(context: Context, uri: Uri, content: String) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
    }
}
