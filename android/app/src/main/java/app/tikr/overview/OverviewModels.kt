package app.tikr.overview

import kotlinx.serialization.Serializable

/** Zugang zur Projektübersicht (#57). Die Adresse ist die Basis; tikr hängt /projects und /events an. */
@Serializable
data class OverviewConfig(
    val url: String = "",
    val token: String = "",
    /** Kennung der Person in jedem Ereignis (#58), z. B. der Nextcloud-Benutzername. */
    val person: String = "",
)

/** Antwort von GET /projects. Unbekannte Felder werden überlesen. */
@Serializable
data class OverviewList(
    /** Pflicht: Sonst gälte eine Fehlermeldung mit Status 200 als leere Liste und archivierte alle Projekte. */
    val projects: List<OverviewProject>,
    /** Arten der Zeit (#60). */
    val types: List<OverviewType> = emptyList(),
    val defaultType: String? = null,
    /** Tage ohne Soll für diese Person (#64), ISO-Datum, ohne Grund. */
    val daysOff: List<String> = emptyList(),
) {
    fun project(number: String) = projects.firstOrNull { it.number == number }
    fun type(id: String) = types.firstOrNull { it.id == id }
}

@Serializable
data class OverviewProject(
    val number: String,
    val name: String,
    val client: String? = null,
    val active: Boolean = true,
    /** Auftragspositionen (#59). */
    val lines: List<OverviewLine> = emptyList(),
    /** Abweichende Voreinstellung der Art für dieses Projekt (#60). */
    val defaultType: String? = null,
)

@Serializable
data class OverviewLine(val id: String, val name: String, val active: Boolean = true)

@Serializable
data class OverviewType(
    val id: String,
    /** Anzeigename je Sprache, z. B. {"de":"Kunde","en":"Customer"}. */
    val labels: Map<String, String> = emptyMap(),
    /** Auch ohne Projekt wählbar (z. B. „intern“). */
    val withoutProject: Boolean = false,
) {
    /** Name in der Sprache [language], sonst Englisch, sonst die Kennung. */
    fun label(language: String) = labels[language] ?: labels["en"] ?: id
}

/** Kennzeichen geteilter Projekte in der externen Kennung. */
const val OVERVIEW_REF = "overview:"

fun overviewNumber(externalRef: String?): String? =
    externalRef?.trim()?.takeIf { it.startsWith(OVERVIEW_REF) }?.removePrefix(OVERVIEW_REF)

/**
 * Position und Art eines Eintrags passend zu seinem Projekt machen.
 * @param number Nummer des geteilten Projekts; null = eigenes Projekt
 * @return Position und Art
 */
fun overviewFields(list: OverviewList, hasProject: Boolean, number: String?, line: String?, type: String?): Pair<String?, String?> {
    if (number != null) {
        val project = list.project(number)
        val lines = project?.lines.orEmpty()
        val keep = line?.takeIf { l -> lines.any { it.id == l } }
        val chosen = keep ?: lines.filter { it.active }.singleOrNull()?.id
        return chosen to (type ?: project?.defaultType ?: list.defaultType)
    }
    // Eigene und private Projekte werden nie übertragen. Ohne Projekt nur Arten, die das erlauben;
    // eine inzwischen entfernte Art bleibt an alten Einträgen stehen.
    if (hasProject) return null to null
    return null to type?.takeIf { list.type(it)?.withoutProject != false }
}
