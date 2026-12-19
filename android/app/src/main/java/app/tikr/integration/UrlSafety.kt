package app.tikr.integration

import java.net.URI

/** Hinweise zu unverschlüsselten Adressen (http://) für Schnittstellen und Nextcloud. */
object UrlSafety {

    /** true, wenn die Adresse ausdrücklich mit http:// beginnt. */
    fun isCleartext(url: String): Boolean = url.trim().startsWith("http://", ignoreCase = true)

    /** Host einer Adresse, ohne Platzhalter-Teile; null, wenn nicht lesbar. */
    fun host(url: String): String? {
        val cleaned = url.trim().replace(Regex("\\{\\{[^}]*\\}\\}"), "x")
        return runCatching { URI(cleaned).host }.getOrNull()?.lowercase()?.trim('[', ']')
    }

    /** Liegt der Host im lokalen Netz (private IPs, localhost, .local/.lan/.home.arpa/.internal, Tailscale)? */
    fun isLocal(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (h == "localhost" || '.' !in h && ':' !in h) return true // einfacher Rechnername im Heimnetz
        if (listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localdomain", ".fritz.box", ".ts.net")
                .any { h.endsWith(it) }
        ) return true
        val p = h.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size == 4 && h.count { it == '.' } == 3) {
            return p[0] == 10 || p[0] == 127 ||
                (p[0] == 192 && p[1] == 168) ||
                (p[0] == 172 && p[1] in 16..31) ||
                (p[0] == 169 && p[1] == 254) ||
                (p[0] == 100 && p[1] in 64..127) // Tailscale / CGNAT
        }
        if (':' in h) return h == "::1" || h.startsWith("fd") || h.startsWith("fc") || h.startsWith("fe80")
        return false
    }

    /** Hinweistext für eine http://-Adresse, sonst null. */
    fun cleartextHint(url: String): String? {
        if (!isCleartext(url)) return null
        val host = host(url) ?: return "Unverschlüsselt (http). Token und Zeiten sind mitlesbar."
        return if (isLocal(host)) {
            "Unverschlüsselt (http) – nur im eigenen Netz oder über VPN verwenden."
        } else {
            "Unverschlüsselt (http) über das Internet: Token und Zeiten sind mitlesbar. Besser https:// verwenden."
        }
    }
}
