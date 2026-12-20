package app.tikr.integration

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class TemplateTest {
    @Test
    fun jsonTemplateEscapesAndProducesValidJson() {
        val tpl = """{"note": "{{entry.note}}", "minutes": {{json:entry.duration_minutes}}, "tags": {{json:entry.tags}},
            "project": "{{entry.project.name}}", "client": "{{entry.client_name}}", "end": {{json:entry.end}}, "x": "{{unknown}}"}"""
        val out = Template.render(tpl, Fixtures.event(), Template.Escape.JSON)
        val obj = Json.parseToJsonElement(out).jsonObject
        assertEquals("Konzept \"Startseite\"; Teil 1", obj["note"]!!.jsonPrimitive.content)
        assertEquals(110, obj["minutes"]!!.jsonPrimitive.int)
        assertEquals(2, obj["tags"]!!.jsonArray.size)
        assertEquals("Website", obj["project"]!!.jsonPrimitive.content)
        assertEquals("Kunde A", obj["client"]!!.jsonPrimitive.content)
        assertEquals("", obj["x"]!!.jsonPrimitive.content)
    }

    @Test
    fun runningEntryHasNullEndAndDuration() {
        val out = Template.render(
            """{"end": {{json:entry.end}}, "m": {{json:entry.duration_minutes}}, "t": "{{entry.end_time}}"}""",
            Fixtures.event(EventType.TIMER_STARTED, Fixtures.entry(end = null, duration = null)),
            Template.Escape.JSON,
        )
        assertEquals("""{"end": null, "m": null, "t": ""}""", out)
    }

    @Test
    fun urlEscapingAndDerivedFields() {
        val out = Template.render(
            "https://x.test/e?id={{entry.id}}&note={{entry.note}}&d={{entry.start_date}}&s={{entry.start_time}}&h={{entry.duration_hours}}",
            Fixtures.event(),
            Template.Escape.URL,
        )
        assertEquals(
            "https://x.test/e?id=e1&note=Konzept+%22Startseite%22%3B+Teil+1&d=2026-12-01&s=08%3A00&h=1.83",
            out,
        )
    }

    @Test
    fun payloadPlaceholderEmbedsFullEvent() {
        val out = Template.render("""{"wrapped": {{payload}}}""", Fixtures.event(), Template.Escape.JSON)
        val inner = Json.parseToJsonElement(out).jsonObject["wrapped"]!!.jsonObject
        assertEquals("entry.created", inner["event"]!!.jsonPrimitive.content)
        assertTrue(inner.containsKey("schema_version"))
    }
}
