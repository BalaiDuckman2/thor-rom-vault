package com.thor.romvault.data

/**
 * « Un jeu, une ROM » : regroupe les versions d'un même jeu (régions, révisions…)
 * et choisit la meilleure pour un joueur francophone.
 */
object Versions {
    private val tagGroup = Regex("""\s*[(\[][^)\]]*[)\]]""")
    private val discTag = Regex("""\((Disc|Disk|Side|CD)\s*([^)]*)\)""", RegexOption.IGNORE_CASE)
    private val badTag = Regex(
        """[(\[](Beta|Proto|Prototype|Demo|Sample|Kiosk|Pirate|Unl|Hack|Debug|Promo|Bootleg|Aftermarket)\b[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val revTag = Regex("""\(Rev\s*([0-9A-Z.]+)\)""", RegexOption.IGNORE_CASE)
    private val versionTag = Regex("""\(v\s*(\d+(?:\.\d+)*)[^)]*\)""", RegexOption.IGNORE_CASE)

    /** Clé de regroupement : plateforme + titre sans tags (les numéros de disque restent distincts). */
    fun groupKey(platform: String, title: String): String {
        val disc = discTag.find(title)?.let { "#disc" + it.groupValues[2].lowercase().replace(Regex("[^a-z0-9]"), "") }.orEmpty()
        return platform + "|" + LaunchBox.titleKey(title) + disc
    }

    /** Partie « (Europe) (Rev 1) » d'un titre, pour distinguer les versions à l'écran. */
    fun tagsOf(title: String): String =
        tagGroup.findAll(title).joinToString(" ") { it.value.trim() }.ifBlank { "(version de base)" }

    /** Plus c'est haut, mieux c'est : français et Europe d'abord, puis révision la plus récente. */
    fun score(title: String): Double {
        val tags = Regions.parse(title)
        val fr = "fr" in tags.languages || "france" in tags.regions
        val region = when {
            "france" in tags.regions -> 40
            tags.regions.any { it in setOf("europe", "belgium", "switzerland") } -> 30
            "world" in tags.regions -> 25
            "canada" in tags.regions -> 15
            "usa" in tags.regions -> 10
            tags.regions.isEmpty() -> 20
            else -> 0
        }
        var s = (if (fr) 50.0 else 0.0) + region
        if (badTag.containsMatchIn(title)) s -= 200
        revTag.find(title)?.groupValues?.get(1)?.let { r ->
            s += (r.toDoubleOrNull() ?: (r.uppercase().first() - 'A' + 1).toDouble()).coerceIn(0.0, 9.0) * 0.1
        }
        versionTag.find(title)?.groupValues?.get(1)?.split('.')?.let { parts ->
            s += (parts.getOrNull(0)?.toDoubleOrNull() ?: 0.0) * 0.01 + (parts.getOrNull(1)?.toDoubleOrNull() ?: 0.0) * 0.001
        }
        return s
    }
}
