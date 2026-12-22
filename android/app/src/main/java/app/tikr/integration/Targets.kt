package app.tikr.integration

import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.ProjectEntity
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
    /** Selbst angelegte Projekte ohne eigene Wahl; null = [newProjects]. Nicht bei TMetric. */
    val own: Boolean? = null,
    /** Projekte aus TMetric ohne eigene Wahl; null = [newProjects]. Nicht bei TMetric. */
    val fromTMetric: Boolean? = null,
    /** Geteilte Projekte aus der Projektübersicht ohne eigene Wahl; null = [newProjects]. Nicht bei TMetric. */
    val fromOverview: Boolean? = null,
    /** Private Projekte ohne eigene Wahl; voreingestellt aus. */
    val privateProjects: Boolean = false,
)

/** Woher ein Projekt stammt (#63). */
enum class ProjectOrigin { OWN, TMETRIC, OVERVIEW }

/** Was die Ziel-Regeln über ein Projekt wissen müssen. */
data class ProjectInfo(val isPrivate: Boolean = false, val origin: ProjectOrigin = ProjectOrigin.OWN)

/** Projekt-ID → Angaben. Fehlt ein Projekt, gilt es als selbst angelegt und nicht privat. */
typealias ProjectDirectory = Map<String, ProjectInfo>

/** Ziel-Regeln je Verbindung. Ohne Android, damit sie sich testen lassen. */
object Targets {
    /** Projektverzeichnis aus den Projekten und den Zuordnungen der TMetric-Verbindungen. */
    fun directory(projects: List<ProjectEntity>, connectors: List<ConnectorEntity>): ProjectDirectory {
        val mapped = connectors.flatMap { tmetric(it)?.projectMap?.keys.orEmpty() }.toSet()
        return projects.associate { p ->
            val origin = when {
                app.tikr.overview.overviewNumber(p.externalRef) != null -> ProjectOrigin.OVERVIEW
                p.id in mapped || p.externalRef?.trim()?.startsWith("tmetric:") == true -> ProjectOrigin.TMETRIC
                else -> ProjectOrigin.OWN
            }
            p.id to ProjectInfo(p.isPrivate, origin)
        }
    }

    /** Ziele, an die private Projekte nie gehen. */
    fun neverPrivate(c: ConnectorEntity) = c.type == ConnectorType.TMETRIC.name || isOverview(c)

    /** Die Projektübersicht bekommt nur geteilte Projekte; daran ändert keine Einzelwahl etwas. */
    fun isOverview(c: ConnectorEntity) = c.type == ConnectorType.PROJECT_OVERVIEW.name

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

    /** Regeln einer Verbindung, einmal eingelesen: für Prüfungen über viele Einträge. */
    class Rules(private val c: ConnectorEntity, private val projects: ProjectDirectory) {
        private val rules = rules(c)
        private val tm = tmetric(c)

        /** Vorgabe der Verbindung für ein Projekt (null = ohne Projekt). */
        fun includesProject(projectId: String?): Boolean {
            val info = projectId?.let { projects[it] }
            if (isOverview(c)) return info != null && !info.isPrivate && info.origin == ProjectOrigin.OVERVIEW
            return when {
                info?.isPrivate == true -> !neverPrivate(c) && (rules.choices[projectId] ?: rules.privateProjects)
                tm != null && projectId == null -> tm.sendWithoutProject
                // Geteilte Projekte gehen nur an TMetric, wenn die Person es anhakt, auch bei gleichem Namen.
                tm != null && info?.origin == ProjectOrigin.OVERVIEW -> rules.choices[projectId] == true
                tm != null -> projectId !in tm.excludedProjects &&
                    (rules.newProjects || rules.choices[projectId] == true || projectId in tm.projectMap)
                projectId == null -> rules.withoutProject
                else -> rules.choices[projectId] ?: kindDefault(rules, info?.origin ?: ProjectOrigin.OWN)
            }
        }

        /** Ob dieser Eintrag an die Verbindung geht: eigene Wahl des Eintrags, sonst die Vorgabe seines Projekts. */
        fun sends(entry: TimeEntryEntity): Boolean {
            if (neverPrivate(c) && entry.projectId?.let { projects[it] }?.isPrivate == true) return false
            // Ohne Projekt nur Zeiten, deren Art das erlaubt (nur dann ist eine gesetzt).
            if (isOverview(c)) return if (entry.projectId == null) entry.timeType != null else includesProject(entry.projectId)
            val override = if (c.type == ConnectorType.TMETRIC.name) entry.sendToTMetric else entry.targetOverrides[c.id]
            return override ?: includesProject(entry.projectId)
        }
    }

    fun includesProject(c: ConnectorEntity, projectId: String?, projects: ProjectDirectory = emptyMap()) =
        Rules(c, projects).includesProject(projectId)

    fun sends(c: ConnectorEntity, entry: TimeEntryEntity, projects: ProjectDirectory = emptyMap()) =
        Rules(c, projects).sends(entry)

    /** Vorgabe einer Ablage für eine Projektart. */
    fun kindDefault(rules: ProjectRules, origin: ProjectOrigin): Boolean = when (origin) {
        ProjectOrigin.OWN -> rules.own ?: rules.newProjects
        ProjectOrigin.TMETRIC -> rules.fromTMetric ?: rules.newProjects
        ProjectOrigin.OVERVIEW -> rules.fromOverview ?: rules.newProjects
    }

    /** Vergisst die ausdrückliche Wahl für ein Projekt, z. B. wenn es privat wird. */
    fun withoutChoice(c: ConnectorEntity, projectId: String): ConnectorEntity {
        val rules = rules(c)
        val next = if (projectId in rules.choices) withRules(c, rules.copy(choices = rules.choices - projectId)) else c
        return withoutCounterpart(next, projectId, false)
    }

    /** Verbindung mit geänderter Wahl für ein Projekt (null = ohne Projekt). */
    fun withProject(c: ConnectorEntity, projectId: String?, on: Boolean, projects: ProjectDirectory = emptyMap()): ConnectorEntity {
        if (includesProject(c, projectId, projects) == on) return c
        if (neverPrivate(c) && projectId?.let { projects[it] }?.isPrivate == true) return c
        if (isOverview(c)) return c
        if (c.type == ConnectorType.TMETRIC.name && projectId != null && projects[projectId]?.origin == ProjectOrigin.OVERVIEW) {
            val rules = rules(c)
            return withRules(c, rules.copy(choices = rules.choices + (projectId to on)))
        }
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
    fun withNewProjects(c: ConnectorEntity, on: Boolean, existing: Collection<String>, projects: ProjectDirectory = emptyMap()): ConnectorEntity {
        val rules = rules(c)
        if (rules.newProjects == on) return c
        return withRules(c, rules.copy(newProjects = on, choices = rules.choices + existing.filter { projects[it]?.isPrivate != true }.associateWith { includesProject(c, it, projects) }))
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
