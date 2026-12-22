package app.tikr.integration

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.tikr.TikrApp
import app.tikr.data.EntryDraft
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Nimmt Befehle anderer Apps entgegen (Tasker, Automate, MacroDroid, eigene Apps).
 *
 * Aktionen: START_TIMER, STOP_TIMER, TOGGLE_TIMER, ADD_ENTRY (Präfix app.tikr.action.)
 * Extras:   project (Name oder ID; unbekannte Namen werden angelegt), note, tags (kommagetrennt),
 *           billable (true/false), token (falls in den Einstellungen gesetzt),
 *           ADD_ENTRY zusätzlich: start, end (ISO-8601 oder "HH:mm" für heute), break_minutes.
 */
class CommandReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as TikrApp
        val container = app.container
        val expected = container.settings.current.commandToken
        if (container.settings.current.commandTokenMissing) {
            Log.w(TAG, "Befehl ${intent.action} abgelehnt: Token fehlt nach einer Wiederherstellung")
            return
        }
        if (expected.isNotEmpty()) {
            val given = intent.getStringExtra("token").orEmpty()
            if (!MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())) {
                Log.w(TAG, "Befehl ${intent.action} abgelehnt: falsches oder fehlendes Token")
                return
            }
        }
        val pending: PendingResult? = goAsync() // null, wenn direkt (z. B. im Test) aufgerufen
        scope.launch {
            try {
                handle(container.repository, intent)
            } catch (e: Exception) {
                Log.e(TAG, "Befehl ${intent.action} fehlgeschlagen", e)
            } finally {
                pending?.finish()
            }
        }
    }

    private suspend fun handle(repo: app.tikr.data.TimeRepository, intent: Intent) {
        val projectName = intent.getStringExtra("project")?.takeIf { it.isNotBlank() }
        val note = intent.getStringExtra("note").orEmpty()
        val tags = intent.getStringExtra("tags").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        // Tasker sendet Extras meist als Text, adb und eigene Apps oft als Boolean.
        val billable = if (intent.hasExtra("billable")) {
            intent.getStringExtra("billable")?.let { it.equals("true", true) || it == "1" }
                ?: intent.getBooleanExtra("billable", false)
        } else {
            null
        }
        val projectId = projectName?.let { repo.findOrCreateProject(it).id }

        when (intent.action) {
            ACTION_START -> repo.startTimer(projectId, note, tags, billable)
            ACTION_STOP -> repo.stopTimer()
            ACTION_PAUSE -> repo.togglePause()
            ACTION_TOGGLE -> if (!repo.stopTimer()) repo.startTimer(projectId, note, tags, billable)
            ACTION_ADD -> {
                val zone = ZoneId.systemDefault()
                val start = parseTime(intent.getStringExtra("start"), zone)
                    ?: error("Extra 'start' fehlt oder ist ungültig")
                val end = parseTime(intent.getStringExtra("end"), zone)
                    ?: error("Extra 'end' fehlt oder ist ungültig")
                val breakMinutes = intent.getStringExtra("break_minutes")?.toLongOrNull()
                    ?: intent.getIntExtra("break_minutes", 0).toLong()
                repo.saveEntry(
                    EntryDraft(
                        projectId = projectId,
                        startEpochMs = start,
                        endEpochMs = end,
                        breakSeconds = breakMinutes * 60,
                        note = note,
                        tagNames = tags,
                        billable = billable,
                    ),
                )
            }
            else -> Log.w(TAG, "Unbekannte Aktion ${intent.action}")
        }
    }

    companion object {
        private const val TAG = "CommandReceiver"
        const val ACTION_START = "app.tikr.action.START_TIMER"
        const val ACTION_STOP = "app.tikr.action.STOP_TIMER"
        const val ACTION_TOGGLE = "app.tikr.action.TOGGLE_TIMER"
        const val ACTION_ADD = "app.tikr.action.ADD_ENTRY"
        const val ACTION_PAUSE = "app.tikr.action.TOGGLE_PAUSE"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Akzeptiert ISO mit Offset, ISO ohne Offset (lokal), "HH:mm" (heute) und Epoch-Millisekunden. */
        fun parseTime(value: String?, zone: ZoneId, today: LocalDate = LocalDate.now(zone)): Long? {
            val v = value?.trim().orEmpty()
            if (v.isEmpty()) return null
            v.toLongOrNull()?.let { return it }
            runCatching { return OffsetDateTime.parse(v).toInstant().toEpochMilli() }
            runCatching { return LocalDateTime.parse(v).atZone(zone).toInstant().toEpochMilli() }
            runCatching { return LocalTime.parse(v).atDate(today).atZone(zone).toInstant().toEpochMilli() }
            return null
        }
    }
}
