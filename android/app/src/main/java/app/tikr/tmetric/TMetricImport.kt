package app.tikr.tmetric

import app.tikr.data.TimeRepository
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.ProjectWithClient
import java.util.UUID

/** Ein TMetric-Projekt in der Übernahme-Auswahl; [existingId] ist das passende tikr-Projekt, falls es eins gibt. */
data class ImportCandidate(val remote: TMetricProject, val existingId: String?)

/** Übernahme von TMetric-Projekten samt Kunden als tikr-Projekte (manuell ausgelöst). */
object TMetricImport {

    private fun same(a: String?, b: String?) = a.orEmpty().trim().equals(b.orEmpty().trim(), ignoreCase = true)

    /**
     * Aktive TMetric-Projekte, sortiert nach Kunde und Name. Als vorhanden gilt ein tikr-Projekt, das explizit
     * zugeordnet ist, oder eines mit gleichem Namen und gleichem Kunden (bzw. ohne Kunden).
     */
    fun candidates(remote: List<TMetricProject>, local: List<ProjectWithClient>, projectMap: Map<String, Long>): List<ImportCandidate> =
        remote.filter { it.active }
            .sortedWith(compareBy<TMetricProject, String>(String.CASE_INSENSITIVE_ORDER) { it.client.orEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            .map { r ->
                val mapped = projectMap.entries.firstOrNull { it.value == r.id }?.key?.takeIf { id -> local.any { it.project.id == id } }
                val byName = local.filter { same(it.project.name, r.name) }
                val existing = mapped
                    ?: byName.firstOrNull { same(it.client?.name, r.client) }?.project?.id
                    ?: byName.firstOrNull { it.client == null }?.project?.id
                ImportCandidate(r, existing)
            }

    /**
     * Legt die gewählten Projekte und fehlende Kunden an. Vorhandene Kunden werden am Namen erkannt.
     * Liefert die Zuordnung neue tikr-Projekt-ID → TMetric-Projekt-ID.
     */
    suspend fun apply(
        repo: TimeRepository,
        selected: List<TMetricProject>,
        existingClients: List<ClientEntity>,
        colors: List<Long>,
        colorOffset: Int = 0,
    ): Map<String, Long> {
        val clients = existingClients.toMutableList()
        val map = LinkedHashMap<String, Long>()
        selected.forEachIndexed { i, r ->
            val clientId = r.client?.takeIf { it.isNotBlank() }?.let { name ->
                (clients.firstOrNull { same(it.name, name) && !it.archived } ?: clients.firstOrNull { same(it.name, name) })?.id
                    ?: ClientEntity(UUID.randomUUID().toString(), name.trim()).also { repo.saveClient(it); clients += it }.id
            }
            val project = ProjectEntity(
                id = UUID.randomUUID().toString(),
                name = r.name.trim(),
                clientId = clientId,
                color = colors[(colorOffset + i) % colors.size],
                billable = r.billable,
            )
            repo.saveProject(project)
            map[project.id] = r.id
        }
        return map
    }
}
