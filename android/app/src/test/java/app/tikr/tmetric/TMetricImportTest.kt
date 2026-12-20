package app.tikr.tmetric

import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.ProjectWithClient
import org.junit.Assert.assertEquals
import org.junit.Test

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class TMetricImportTest {
    private val mueller = ClientEntity("c1", "Müller GmbH")
    private fun local(id: String, name: String, client: ClientEntity? = null) =
        ProjectWithClient(ProjectEntity(id, name, client?.id), client)

    @Test
    fun candidatesRecogniseExistingProjects() {
        val remote = listOf(
            TMetricProject(1, "Website", "müller gmbh"),
            TMetricProject(2, "Website", "Schmidt AG"),
            TMetricProject(3, "Intern", null),
            TMetricProject(4, "Umbenannt", null),
            TMetricProject(5, "Archiv", "Schmidt AG", active = false),
            TMetricProject(6, "App", "Schmidt AG", billable = false),
        )
        val locals = listOf(
            local("a", "Website", mueller),
            local("b", "intern"),
            local("c", "Ganz anders"),
        )
        val result = TMetricImport.candidates(remote, locals, mapOf("c" to 4L))
        // Inaktive fallen weg, sortiert nach Kunde und Name
        assertEquals(listOf(3L, 4L, 1L, 6L, 2L), result.map { it.remote.id })
        val existing = result.associate { it.remote.id to it.existingId }
        assertEquals("a", existing[1]) // gleicher Name und Kunde (Groß-/Kleinschreibung egal)
        assertEquals(null, existing[2]) // gleicher Name, anderer Kunde
        assertEquals("b", existing[3]) // gleicher Name, beide ohne Kunde
        assertEquals("c", existing[4]) // explizit zugeordnet
        assertEquals(null, existing[6])
    }
}
