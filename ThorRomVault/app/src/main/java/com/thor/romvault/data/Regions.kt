package com.thor.romvault.data

import java.util.Locale

/**
 * Lecture des tags No-Intro / Redump d'un titre :
 * « Jeu (USA, Europe) (En,Fr,De) (Rev 1) » -> régions {USA, Europe}, langues {en, fr, de}.
 */
object Regions {
    private val tagGroup = Regex("""\(([^)]*)\)""")
    private val language = Regex("""^[A-Z][a-z](-[A-Za-z]+)?$""")

    private val allRegions = setOf(
        "world", "europe", "usa", "japan", "france", "germany", "spain", "italy", "uk", "united kingdom",
        "netherlands", "belgium", "switzerland", "sweden", "norway", "denmark", "finland", "portugal",
        "austria", "greece", "poland", "russia", "scandinavia", "australia", "new zealand", "canada",
        "brazil", "latin america", "mexico", "argentina", "korea", "china", "taiwan", "hong kong", "asia", "india",
    )

    /** Régions dont les versions sont jouables en France (sortie européenne). */
    private val europeanRegions = setOf("europe", "world", "france", "belgium", "switzerland")

    data class Tags(val regions: Set<String>, val languages: Set<String>)

    fun parse(title: String): Tags {
        val regions = HashSet<String>()
        val languages = HashSet<String>()
        for (m in tagGroup.findAll(title)) {
            val tokens = m.groupValues[1].split(',', '+').map { it.trim() }.filter { it.isNotEmpty() }
            if (tokens.isEmpty()) continue
            when {
                tokens.all { language.matches(it) } -> tokens.mapTo(languages) { it.substringBefore('-').lowercase(Locale.ROOT) }
                tokens.any { it.lowercase(Locale.ROOT) in allRegions } ->
                    tokens.map { it.lowercase(Locale.ROOT) }.filterTo(regions) { it in allRegions }
            }
        }
        return Tags(regions, languages)
    }

    /**
     * Vrai si la ROM est une version européenne ou contient le français.
     * Les titres sans tag de région (homebrews, noms libres) sont conservés.
     */
    fun isEuropeOrFrench(title: String): Boolean {
        val t = parse(title)
        if (t.regions.isEmpty() && t.languages.isEmpty()) return true
        return "fr" in t.languages || t.regions.any { it in europeanRegions }
    }
}
