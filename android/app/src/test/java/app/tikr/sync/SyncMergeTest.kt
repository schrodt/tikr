package app.tikr.sync

import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.TimeEntryEntity
import app.tikr.data.db.TombstoneEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class SyncMergeTest {
    private fun entry(id: String, updated: Long, note: String = "", project: String? = null) = SyncEntry(
        TimeEntryEntity(id, project, 1_000, 2_000, note = note, zoneId = "Europe/Berlin", createdAt = 0, updatedAt = updated),
    )
    private fun snap(vararg entries: SyncEntry, tombstones: List<TombstoneEntity> = emptyList(),
                     projects: List<ProjectEntity> = emptyList(), clients: List<ClientEntity> = emptyList()) =
        Snapshot(exportedAt = 0, deviceId = "x", entries = entries.toList(), tombstones = tombstones,
            projects = projects, clients = clients)

    @Test
    fun newerWinsAndUnionOfRecords() {
        val local = snap(entry("a", 10, "lokal"), entry("b", 5))
        val remote = snap(entry("a", 20, "fern"), entry("c", 1))
        val merged = SyncMerge.merge(local, remote, 100, "x")
        assertEquals(listOf("a", "b", "c"), merged.entries.map { it.entry.id }.sorted())
        assertEquals("fern", merged.entries.first { it.entry.id == "a" }.entry.note)
        val plan = SyncMerge.plan(local, merged)
        assertEquals(setOf("a", "c"), plan.upsertEntries.map { it.entry.id }.toSet())
        assertTrue(plan.deleteEntries.isEmpty())
    }

    @Test
    fun deletionWinsUnlessEditedLater() {
        val local = snap(entry("a", 10), entry("b", 50))
        val remote = snap(tombstones = listOf(TombstoneEntity("a", "entry", 20), TombstoneEntity("b", "entry", 30)))
        val merged = SyncMerge.merge(local, remote, 100, "x")
        assertEquals(listOf("b"), merged.entries.map { it.entry.id })
        assertEquals(listOf("a"), merged.tombstones.map { it.id })
        assertEquals(listOf("a"), SyncMerge.plan(local, merged).deleteEntries)
    }

    @Test
    fun danglingReferencesAreCleared() {
        val local = snap(entry("a", 10, project = "p1"),
            projects = listOf(ProjectEntity("p1", "Alt", clientId = "c1", updatedAt = 1)),
            clients = listOf(ClientEntity("c1", "K", updatedAt = 1)))
        val remote = snap(tombstones = listOf(TombstoneEntity("p1", "project", 5), TombstoneEntity("c1", "client", 5)))
        val merged = SyncMerge.merge(local, remote, 100, "x")
        assertTrue(merged.projects.isEmpty())
        assertNull(merged.entries.single().entry.projectId)
    }

    @Test
    fun roundTripJson() {
        val s = snap(entry("a", 10, "Ümlaut \"x\""))
        assertEquals(s, Snapshot.decode(s.encode()))
    }
}
