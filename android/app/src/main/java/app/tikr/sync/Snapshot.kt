package app.tikr.sync

import app.tikr.data.db.ClientEntity
import app.tikr.data.db.DayOffEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.TagEntity
import app.tikr.data.db.TimeEntryEntity
import app.tikr.data.db.TombstoneEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SyncEntry(val entry: TimeEntryEntity, val tagIds: List<String> = emptyList())

/** Kompletter Datenbestand; dient als Backup-Datei und als gemeinsamer Stand für den Gerätesync. */
@Serializable
data class Snapshot(
    val format: Int = FORMAT,
    val exportedAt: Long,
    val deviceId: String,
    val clients: List<ClientEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val entries: List<SyncEntry> = emptyList(),
    val tombstones: List<TombstoneEntity> = emptyList(),
    val daysOff: List<DayOffEntity> = emptyList(),
) {
    companion object {
        const val FORMAT = 1
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }

        fun decode(text: String): Snapshot = json.decodeFromString(serializer(), text)
    }

    fun encode(): String = json.encodeToString(serializer(), this)
}

/**
 * Führt zwei Datenstände zusammen. Pro Datensatz gewinnt der neuere (updatedAt), bei Gleichstand der
 * lokale. Eine Löschung gewinnt, wenn sie nach der letzten Änderung des Datensatzes passiert ist;
 * wurde der Datensatz danach noch geändert, bleibt er erhalten und die Löschung verfällt.
 */
object SyncMerge {

    fun merge(local: Snapshot, remote: Snapshot, now: Long, deviceId: String): Snapshot {
        val tombstones = (local.tombstones + remote.tombstones)
            .groupBy { it.id }
            .mapValues { (_, list) -> list.maxBy { it.deletedAt } }

        fun <T> pick(localItems: List<T>, remoteItems: List<T>, id: (T) -> String, updated: (T) -> Long): List<T> {
            val result = linkedMapOf<String, T>()
            localItems.forEach { result[id(it)] = it }
            remoteItems.forEach { r ->
                val l = result[id(r)]
                if (l == null || updated(r) > updated(l)) result[id(r)] = r
            }
            return result.values.filter { item ->
                val t = tombstones[id(item)]
                t == null || updated(item) > t.deletedAt
            }
        }

        val clients = pick(local.clients, remote.clients, { it.id }, { it.updatedAt })
        val tags = pick(local.tags, remote.tags, { it.id }, { it.updatedAt })
        val clientIds = clients.map { it.id }.toSet()
        val projects = pick(local.projects, remote.projects, { it.id }, { it.updatedAt })
            .map { if (it.clientId != null && it.clientId !in clientIds) it.copy(clientId = null) else it }
        val projectIds = projects.map { it.id }.toSet()
        val tagIds = tags.map { it.id }.toSet()
        val entries = pick(local.entries, remote.entries, { it.entry.id }, { it.entry.updatedAt })
            .map { e ->
                val entry = e.entry.let {
                    if (it.projectId != null && it.projectId !in projectIds) it.copy(projectId = null) else it
                }
                SyncEntry(entry, e.tagIds.filter { it in tagIds })
            }

        val daysOff = (local.daysOff + remote.daysOff)
            .groupBy { it.date }
            .map { (_, list) -> list.maxBy { it.updatedAt } }

        // Nur Löschmarker behalten, die noch etwas bewirken oder weiterzugeben sind.
        val alive = (clients.map { it.id } + tags.map { it.id } + projects.map { it.id } + entries.map { it.entry.id })
            .toSet()
        val keptTombstones = tombstones.values.filter { it.id !in alive }

        return Snapshot(
            exportedAt = now,
            deviceId = deviceId,
            clients = clients.sortedBy { it.id },
            projects = projects.sortedBy { it.id },
            tags = tags.sortedBy { it.id },
            entries = entries.sortedBy { it.entry.startEpochMs },
            tombstones = keptTombstones.sortedBy { it.id },
            daysOff = daysOff.sortedBy { it.date },
        )
    }

    /** Was ist lokal zu tun, um vom Stand [local] zum Stand [merged] zu kommen? */
    data class Plan(
        val upsertClients: List<ClientEntity>,
        val upsertProjects: List<ProjectEntity>,
        val upsertTags: List<TagEntity>,
        val upsertEntries: List<SyncEntry>,
        val deleteClients: List<String>,
        val deleteProjects: List<String>,
        val deleteTags: List<String>,
        val deleteEntries: List<String>,
        val tombstones: List<TombstoneEntity>,
        val upsertDaysOff: List<DayOffEntity> = emptyList(),
    ) {
        val changeCount get() = upsertClients.size + upsertProjects.size + upsertTags.size + upsertEntries.size +
            deleteClients.size + deleteProjects.size + deleteTags.size + deleteEntries.size + upsertDaysOff.size
    }

    fun plan(local: Snapshot, merged: Snapshot): Plan {
        fun <T> changed(old: List<T>, new: List<T>, id: (T) -> String): List<T> {
            val byId = old.associateBy(id)
            return new.filter { byId[id(it)] != it }
        }
        fun <T> removed(old: List<T>, new: List<T>, id: (T) -> String): List<String> {
            val keep = new.map(id).toSet()
            return old.map(id).filter { it !in keep }
        }
        val localEntries = local.entries.map { it.copy(tagIds = it.tagIds.sorted()) }
        val mergedEntries = merged.entries.map { it.copy(tagIds = it.tagIds.sorted()) }
        return Plan(
            upsertClients = changed(local.clients, merged.clients) { it.id },
            upsertProjects = changed(local.projects, merged.projects) { it.id },
            upsertTags = changed(local.tags, merged.tags) { it.id },
            upsertEntries = changed(localEntries, mergedEntries) { it.entry.id },
            deleteClients = removed(local.clients, merged.clients) { it.id },
            deleteProjects = removed(local.projects, merged.projects) { it.id },
            deleteTags = removed(local.tags, merged.tags) { it.id },
            deleteEntries = removed(local.entries, merged.entries) { it.entry.id },
            tombstones = merged.tombstones,
            upsertDaysOff = changed(local.daysOff, merged.daysOff) { it.date },
        )
    }
}
