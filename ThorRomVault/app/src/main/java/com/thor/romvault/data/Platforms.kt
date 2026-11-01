package com.thor.romvault.data

import java.util.Locale

/**
 * Plateformes connues et nom du dossier ES-DE / Daijishō correspondant.
 * Les dossiers ES-DE sont la référence ; Daijishō accepte les mêmes noms courts.
 */
data class Platform(
    val folder: String,
    val label: String,
    /** Les archives de ces plateformes sont des ROMs à part entière : ne pas extraire. */
    val keepArchives: Boolean = false,
)

object Platforms {
    val all: List<Platform> = listOf(
        Platform("nes", "NES"),
        Platform("snes", "Super Nintendo"),
        Platform("n64", "Nintendo 64"),
        Platform("gc", "GameCube"),
        Platform("wii", "Wii"),
        Platform("wiiu", "Wii U"),
        Platform("switch", "Switch"),
        Platform("gb", "Game Boy"),
        Platform("gbc", "Game Boy Color"),
        Platform("gba", "Game Boy Advance"),
        Platform("nds", "Nintendo DS"),
        Platform("n3ds", "Nintendo 3DS"),
        Platform("virtualboy", "Virtual Boy"),
        Platform("psx", "PlayStation"),
        Platform("ps2", "PlayStation 2"),
        Platform("ps3", "PlayStation 3"),
        Platform("psp", "PSP"),
        Platform("psvita", "PS Vita"),
        Platform("mastersystem", "Master System"),
        Platform("megadrive", "Mega Drive"),
        Platform("segacd", "Mega-CD"),
        Platform("sega32x", "32X"),
        Platform("saturn", "Saturn"),
        Platform("dreamcast", "Dreamcast"),
        Platform("gamegear", "Game Gear"),
        Platform("pcengine", "PC Engine"),
        Platform("pcenginecd", "PC Engine CD"),
        Platform("neogeo", "Neo Geo", keepArchives = true),
        Platform("ngpc", "Neo Geo Pocket Color"),
        Platform("arcade", "Arcade", keepArchives = true),
        Platform("mame", "MAME", keepArchives = true),
        Platform("fbneo", "FinalBurn Neo", keepArchives = true),
        Platform("atari2600", "Atari 2600"),
        Platform("atari7800", "Atari 7800"),
        Platform("lynx", "Atari Lynx"),
        Platform("wonderswan", "WonderSwan"),
        Platform("wonderswancolor", "WonderSwan Color"),
        Platform("pico8", "PICO-8"),
        Platform("dos", "DOS"),
        Platform("scummvm", "ScummVM"),
    )

    private val byFolder = all.associateBy { it.folder }

    /** Alias fréquents (manifestes, Homebrew Hub, noms de dossiers) -> dossier ES-DE. */
    private val aliases = mapOf(
        "famicom" to "nes", "fc" to "nes",
        "sfc" to "snes", "superfamicom" to "snes", "supernintendo" to "snes",
        "nintendo64" to "n64",
        "gamecube" to "gc", "ngc" to "gc", "dolphin" to "gc",
        "gameboy" to "gb", "dmg" to "gb",
        "gameboycolor" to "gbc", "cgb" to "gbc",
        "gameboyadvance" to "gba", "agb" to "gba",
        "ds" to "nds", "nintendods" to "nds",
        "3ds" to "n3ds",
        "ps1" to "psx", "playstation" to "psx", "psone" to "psx",
        "playstation2" to "ps2",
        "playstation3" to "ps3",
        "playstationportable" to "psp",
        "vita" to "psvita",
        "genesis" to "megadrive", "md" to "megadrive", "segagenesis" to "megadrive",
        "sms" to "mastersystem",
        "megacd" to "segacd", "scd" to "segacd",
        "32x" to "sega32x",
        "dc" to "dreamcast",
        "gg" to "gamegear",
        "tg16" to "pcengine", "turbografx16" to "pcengine", "pce" to "pcengine",
        "tgcd" to "pcenginecd",
        "ws" to "wonderswan", "wsc" to "wonderswancolor",
    )

    /** Normalise n'importe quel identifiant de plateforme vers un dossier ES-DE. */
    fun normalize(raw: String?): String {
        val key = raw.orEmpty().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        if (key.isEmpty()) return "unknown"
        return when {
            byFolder.containsKey(key) -> key
            aliases.containsKey(key) -> aliases.getValue(key)
            else -> key
        }
    }

    fun label(folder: String): String = byFolder[folder]?.label ?: if (folder == "unknown") "Autre" else folder.uppercase(Locale.ROOT)

    /** Vrai pour un dossier de plateforme ES-DE connu (pas « bios », « media », « Nintendo »…). */
    fun isKnown(folder: String): Boolean = byFolder.containsKey(folder)

    fun keepArchives(folder: String): Boolean = byFolder[folder]?.keepArchives == true
}
