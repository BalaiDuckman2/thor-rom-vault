package com.thor.romvault.data

import okhttp3.HttpUrl

/**
 * Jaquettes automatiques depuis libretro-thumbnails (https://thumbnails.libretro.com),
 * indexées par nom No-Intro / Redump : idéal pour des dumps nommés « Jeu (Europe) (En,Fr).iso ».
 */
object Covers {
    private val systems = mapOf(
        "nes" to "Nintendo - Nintendo Entertainment System",
        "snes" to "Nintendo - Super Nintendo Entertainment System",
        "n64" to "Nintendo - Nintendo 64",
        "gc" to "Nintendo - GameCube",
        "wii" to "Nintendo - Wii",
        "wiiu" to "Nintendo - Wii U",
        "gb" to "Nintendo - Game Boy",
        "gbc" to "Nintendo - Game Boy Color",
        "gba" to "Nintendo - Game Boy Advance",
        "nds" to "Nintendo - Nintendo DS",
        "n3ds" to "Nintendo - Nintendo 3DS",
        "virtualboy" to "Nintendo - Virtual Boy",
        "psx" to "Sony - PlayStation",
        "ps2" to "Sony - PlayStation 2",
        "ps3" to "Sony - PlayStation 3",
        "psp" to "Sony - PlayStation Portable",
        "psvita" to "Sony - PlayStation Vita",
        "mastersystem" to "Sega - Master System - Mark III",
        "megadrive" to "Sega - Mega Drive - Genesis",
        "segacd" to "Sega - Mega-CD - Sega CD",
        "sega32x" to "Sega - 32X",
        "saturn" to "Sega - Saturn",
        "dreamcast" to "Sega - Dreamcast",
        "gamegear" to "Sega - Game Gear",
        "pcengine" to "NEC - PC Engine - TurboGrafx 16",
        "pcenginecd" to "NEC - PC Engine CD - TurboGrafx-CD",
        "neogeo" to "SNK - Neo Geo",
        "ngpc" to "SNK - Neo Geo Pocket Color",
        "arcade" to "MAME",
        "mame" to "MAME",
        "fbneo" to "FBNeo - Arcade Games",
        "atari2600" to "Atari - 2600",
        "atari7800" to "Atari - 7800",
        "lynx" to "Atari - Lynx",
        "wonderswan" to "Bandai - WonderSwan",
        "wonderswancolor" to "Bandai - WonderSwan Color",
        "dos" to "DOS",
        "scummvm" to "ScummVM",
    )

    /** libretro remplace ces caractères par « _ » dans les noms de fichiers. */
    private val forbidden = Regex("""[&*/:`<>?\\|"]""")
    private val discTag = Regex("""\s*\((Disc|Disk|Track) [^)]*\)""", RegexOption.IGNORE_CASE)

    private fun url(system: String, kind: String, name: String): String = HttpUrl.Builder()
        .scheme("https").host("thumbnails.libretro.com")
        .addPathSegment(system).addPathSegment(kind)
        .addPathSegment(forbidden.replace(name, "_") + ".png")
        .build().toString()

    /** URLs à essayer dans l'ordre (vide si la plateforme n'est pas couverte par libretro). */
    fun libretro(platform: String, title: String): List<String> {
        val system = systems[platform] ?: return emptyList()
        val names = listOf(title, discTag.replace(title, "")).distinct()
        return names.map { url(system, "Named_Boxarts", it) } + url(system, "Named_Titles", names.last())
    }

    /** Jaquette du manifeste en priorité, puis libretro. */
    fun candidates(coverUrl: String?, platform: String, title: String): List<String> =
        listOfNotNull(coverUrl) + libretro(platform, title)
}
