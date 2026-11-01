package com.thor.romvault.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Manifeste d'une source : { "name": ..., "downloads": [ ... ] } */
@Serializable
data class ManifestDto(
    val name: String = "Source",
    val downloads: List<ManifestItemDto> = emptyList(),
)

@Serializable
data class ManifestItemDto(
    val title: String,
    val uris: List<String> = emptyList(),
    val uploadDate: String? = null,
    val fileSize: String? = null,
    val platform: String? = null,
    // Champs optionnels (générés par roms_server.py) :
    val fileSizeBytes: Long? = null,
    val sha1: String? = null,
    val cover: String? = null,
    val description: String? = null,
    /** Note 0-5 et nombre de votes (LaunchBox, ajoutés par roms_server.py). */
    val rating: Double? = null,
    val ratingCount: Int? = null,
    val genre: String? = null,
    val year: Int? = null,
)

// ----- Homebrew Hub (https://hh3.gbdev.io/api/search)

@Serializable
data class HhPageDto(
    val results: Int = 0,
    @SerialName("page_total") val pageTotal: Int = 1,
    @SerialName("page_current") val pageCurrent: Int = 1,
    /** Décodées une par une : une entrée mal formée ne doit pas casser toute la page. */
    val entries: List<JsonElement> = emptyList(),
)

@Serializable
data class HhEntryDto(
    val slug: String,
    val title: String = "",
    val platform: String = "",
    val typetag: String? = null,
    val description: String? = null,
    val date: String? = null,
    @SerialName("firstadded_date") val firstAdded: String? = null,
    val basepath: String? = null,
    val screenshots: List<String> = emptyList(),
    val files: List<HhFileDto> = emptyList(),
    /** Chaîne, objet ou liste d'objets selon les entrées. */
    val developer: JsonElement? = null,
) {
    val developerNames: List<String>
        get() = when (val d = developer) {
            is JsonPrimitive -> listOfNotNull(d.contentOrNull)
            is JsonObject -> listOfNotNull((d["name"] as? JsonPrimitive)?.contentOrNull)
            is JsonArray -> d.mapNotNull { e ->
                when (e) {
                    is JsonPrimitive -> e.contentOrNull
                    is JsonObject -> (e["name"] as? JsonPrimitive)?.contentOrNull
                    else -> null
                }
            }
            else -> emptyList()
        }
}

@Serializable
data class HhFileDto(
    val filename: String,
    val default: Boolean = false,
    val playable: Boolean = false,
)

object Net {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    /** Client pour les catalogues (timeouts courts). */
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    /** Client pour les gros fichiers : pas de timeout global, lecture tolérante. */
    val downloadClient: OkHttpClient = client.newBuilder()
        .readTimeout(2, TimeUnit.MINUTES)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    fun getString(url: String): String {
        val req = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} sur $url")
            return resp.body?.string() ?: throw IOException("Réponse vide : $url")
        }
    }
}
