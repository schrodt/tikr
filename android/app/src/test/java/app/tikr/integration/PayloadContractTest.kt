package app.tikr.integration

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Hält das Ereignisformat stabil. Schreibt außerdem Beispiel-Ereignisse nach build/contract/,
 * die der Server-Test (server/tests/test_contract.py) gegen seine API prüfen kann.
 */
// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class PayloadContractTest {
    @Test
    fun fieldNamesMatchDocumentedSchema() {
        val json = Json.parseToJsonElement(PayloadJson.encodeToString(EventDto.serializer(), Fixtures.event())).jsonObject
        assertEquals(
            setOf("schema_version", "event_id", "event", "occurred_at", "device_id", "app_version", "entry"),
            json.keys,
        )
        assertEquals(
            setOf(
                "id", "start", "end", "timezone", "local_date", "break_seconds", "duration_seconds", "running", "paused",
                "billable", "note", "tags", "project", "created_at", "updated_at", "send_to_tmetric", "breaks",
            ),
            json["entry"]!!.jsonObject.keys,
        )
        assertEquals(
            setOf("id", "name", "color", "client", "hourly_rate", "external_ref"),
            json["entry"]!!.jsonObject["project"]!!.jsonObject.keys,
        )
    }

    @Test
    fun writeSamplesForServer() {
        val dir = File(System.getProperty("contract.dir") ?: "build/contract").apply { mkdirs() }
        File(dir, "entry_created.json").writeText(PayloadJson.encodeToString(EventDto.serializer(), Fixtures.event()))
        File(dir, "timer_started.json").writeText(
            PayloadJson.encodeToString(
                EventDto.serializer(),
                Fixtures.event(EventType.TIMER_STARTED, Fixtures.entry(end = null, duration = null)).copy(eventId = "ev2"),
            ),
        )
    }
}
