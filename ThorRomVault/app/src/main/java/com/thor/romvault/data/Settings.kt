package com.thor.romvault.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

data class AppSettings(
    val romTreeUri: Uri? = null,
    val wifiOnly: Boolean = true,
    val extractArchives: Boolean = true,
    val useSecondScreen: Boolean = true,
    /** N'afficher que les versions européennes ou en français. */
    val euFrOnly: Boolean = true,
    /** Regrouper les versions d'un même jeu (régions, révisions) sous une seule carte. */
    val oneVersionPerGame: Boolean = true,
    /** Plateforme -> chemin relatif au dossier ROMs (ex. "ps2" -> "Sony/PS2"). Absent = dossier ES-DE par défaut. */
    val platformFolders: Map<String, String> = emptyMap(),
) {
    /** Dossier de rangement (relatif au dossier ROMs) d'une plateforme. */
    fun folderFor(platform: String): String = platformFolders[platform] ?: platform
}

/** Réglages simples persistés dans SharedPreferences et exposés en StateFlow. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val mapSer = MapSerializer(String.serializer(), String.serializer())
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val current: AppSettings get() = _state.value

    private fun read() = AppSettings(
        romTreeUri = prefs.getString("romTree", null)?.let(Uri::parse),
        wifiOnly = prefs.getBoolean("wifiOnly", true),
        extractArchives = prefs.getBoolean("extract", true),
        useSecondScreen = prefs.getBoolean("secondScreen", true),
        euFrOnly = prefs.getBoolean("euFrOnly", true),
        oneVersionPerGame = prefs.getBoolean("oneVersion", true),
        platformFolders = prefs.getString("platformFolders", null)
            ?.let { runCatching { Json.decodeFromString(mapSer, it) }.getOrNull() }
            .orEmpty(),
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        prefs.edit {
            putString("romTree", next.romTreeUri?.toString())
            putBoolean("wifiOnly", next.wifiOnly)
            putBoolean("extract", next.extractArchives)
            putBoolean("secondScreen", next.useSecondScreen)
            putBoolean("euFrOnly", next.euFrOnly)
            putBoolean("oneVersion", next.oneVersionPerGame)
            putString("platformFolders", Json.encodeToString(mapSer, next.platformFolders))
        }
        _state.value = next
    }

    /** [path] null ou vide = revenir au dossier par défaut de la plateforme. */
    fun setPlatformFolder(platform: String, path: String?) = update { s ->
        val clean = path?.trim('/')?.takeIf { it.isNotBlank() }
        s.copy(platformFolders = if (clean == null) s.platformFolders - platform else s.platformFolders + (platform to clean))
    }
}
