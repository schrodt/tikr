package app.tikr.integration

import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.TimeEntryEntity
import app.tikr.tmetric.TMetricConfig
import kotlinx.serialization.Serializable

/**
 * Welche Projekte an eine Verbindung gehen (#55). Ohne Angaben geht alles an sie.
 * Bei TMetric stehen die abgewählten Projekte und „ohne Projekt“ weiterhin in [TMetricConfig].
 */
@Serializable
data class ProjectRules(
    /** Vorgabe für Projekte ohne eigene Wahl, also vor allem für neu angelegte. */
    val newProjects: Boolean = true,
    /** Einträge ohne Projekt übertragen (bei TMetric ungenutzt). */
    val withoutProject: Boolean = true,
    /** Ausdrückliche Wahl je Projekt-ID. */
    val choices: Map<String, Boolean> = emptyMap(),
)

/** Ziel-Regeln je Verbindung. Ohne Android, damit sie sich testen lassen. */
object Targets {
    fun rules(c: ConnectorEntity): ProjectRules =
        c.projectRules?.let { runCatching { PayloadJson.decodeFromString(ProjectRules.serializer(), it) }.getOrNull() }
            ?: ProjectRules()

    private fun tmetric(c: ConnectorEntity): TMetricConfig? =
        if (c.type != ConnectorType.TMETRIC.name) null
        else runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), c.configJson) }.getOrDefault(TMetricConfig())

    fun withRules(c: ConnectorEntity, rules: ProjectRules) =
        c.copy(projectRules = PayloadJson.encodeToString(ProjectRules.serializer(), rules))

    private fun withTMetric(c: ConnectorEntity, config: TMetricConfig) =
        c.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), config))

    /** Vorgabe der Verbindung für ein Projekt (null = ohne Projekt). */
    fun includesProject(c: ConnectorEntity, projectId: String?): Boolean {
        val rules = rules(c)
        val tm = tmetric(c)
        return when {
            tm != null && projectId == null -> tm.sendWithoutProject
            tm != null -> projectId !in tm.excludedProjects &&
                (rules.newProjects || rules.choices[projectId] == true || projectId in tm.projectMap)
            projectId == null -> rules.withoutProject
            else -> rules.choices[projectId] ?: rules.newProjects
        }
    }

    /** Ob dieser Eintrag an die Verbindung geht: eigene Wahl des Eintrags, sonst die Vorgabe seines Projekts. */
    fun sends(c: ConnectorEntity, entry: TimeEntryEntity): Boolean {
        val override = if (c.type == ConnectorType.TMETRIC.name) entry.sendToTMetric else entry.targetOverrides[c.id]
        return override ?: includesProject(c, entry.projectId)
    }

    /** Verbindung mit geänderter Wahl für ein Projekt (null = ohne Projekt). */
    fun withProject(c: ConnectorEntity, projectId: String?, on: Boolean): ConnectorEntity {
        if (includesProject(c, projectId) == on) return c
        val rules = rules(c)
        val tm = tmetric(c)
        if (tm != null && projectId == null) return withTMetric(c, tm.copy(sendWithoutProject = on))
        if (projectId == null) return withRules(c, rules.copy(withoutProject = on))
        val next = withRules(c, rules.copy(choices = rules.choices + (projectId to on)))
        return if (tm == null) next
        else withTMetric(next, tm.copy(excludedProjects = if (on) tm.excludedProjects - projectId else tm.excludedProjects + projectId))
    }

    /**
     * Haken eines TMetric-Projekts ohne Gegenstück, wenn solche sonst nicht übertragen werden: merkt sich,
     * dass es trotzdem gesendet werden soll. Andere Verbindungen bleiben unverändert.
     */
    fun withoutCounterpart(c: ConnectorEntity, projectId: String, on: Boolean): ConnectorEntity {
        val tm = tmetric(c) ?: return c
        val next = if (on) tm.includedUnmatched + projectId else tm.includedUnmatched - projectId
        return if (next == tm.includedUnmatched) c else withTMetric(c, tm.copy(includedUnmatched = next))
    }

    /** Projekte, die durch die Änderung trotz fehlendem Gegenstück neu übertragen werden. */
    fun newlyForced(old: ConnectorEntity, next: ConnectorEntity): Set<String> {
        val after = tmetric(next)?.takeIf { !it.sendUnmatched } ?: return emptySet()
        return after.includedUnmatched - tmetric(old)?.includedUnmatched.orEmpty()
    }

    /** Ändert die Vorgabe für neue Projekte; vorhandene ([existing]) behalten ihren Stand. */
    fun withNewProjects(c: ConnectorEntity, on: Boolean, existing: Collection<String>): ConnectorEntity {
        val rules = rules(c)
        if (rules.newProjects == on) return c
        return withRules(c, rules.copy(newProjects = on, choices = rules.choices + existing.associateWith { includesProject(c, it) }))
    }

    /** Wurde im TMetric-Bildschirm „nicht übertragen“ aufgehoben, gilt das Projekt wieder als gewählt. */
    fun reconcile(old: ConnectorEntity, next: ConnectorEntity): ConnectorEntity {
        val before = tmetric(old) ?: return next
        val after = tmetric(next) ?: return next
        val restored = before.excludedProjects - after.excludedProjects
        if (restored.isEmpty()) return next
        val rules = rules(next)
        return withRules(next, rules.copy(choices = rules.choices + restored.associateWith { true }))
    }
}

/** Rückfrage, wenn sich durch eine Änderung ändert, was eine Verbindung bekommt. */
data class TargetStep(
    val connectorId: String,
    val connectorName: String,
    val remove: Boolean,
    val entryIds: List<String>,
    /** Beginn des ältesten betroffenen Eintrags. */
    val sinceMs: Long,
    /** Nur Meldung möglich (Webhook, Broadcast): dort lässt sich nichts löschen. */
    val reportOnly: Boolean = false,
    /** Die Verbindung hat „gelöscht“ abbestellt; Entfernen ist nicht möglich. */
    val canRemove: Boolean = true,
)
