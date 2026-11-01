package com.thor.romvault.util

import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.roundToLong

private val SIZE_REGEX = Regex("""^\s*([\d.,]+)\s*([kmgt]?i?b?|octets?|o)?\s*$""", RegexOption.IGNORE_CASE)

/** "1.79 GB", "700 MiB", "123456" -> octets. Retourne 0 si illisible. */
fun parseSize(text: String?): Long {
    if (text.isNullOrBlank()) return 0
    val m = SIZE_REGEX.matchEntire(text) ?: return 0
    val value = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return 0
    val unit = m.groupValues[2].lowercase(Locale.ROOT)
    val mult = when (unit.firstOrNull()) {
        'k' -> 1024.0
        'm' -> 1024.0 * 1024
        'g' -> 1024.0 * 1024 * 1024
        't' -> 1024.0 * 1024 * 1024 * 1024
        else -> 1.0
    }
    return (value * mult).roundToLong()
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "—"
    val units = arrayOf("o", "Ko", "Mo", "Go", "To")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) {
        v /= 1024; i++
    }
    return if (i == 0) "$bytes o" else String.format(Locale.FRANCE, "%.2f %s", v, units[i])
}

fun parseIsoDate(text: String?): Long {
    if (text.isNullOrBlank()) return 0
    return runCatching { Instant.parse(text).toEpochMilli() }
        .recoverCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        .recoverCatching { java.time.LocalDate.parse(text.take(10)).toEpochDay() * 86_400_000L }
        .getOrDefault(0)
}

/** Nom de fichier sûr pour SAF / FAT32 / exFAT. */
fun sanitizeFileName(name: String): String =
    name.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_").trim().trimEnd('.').ifBlank { "rom" }

/** Clé de comparaison titre <-> fichier installé. */
fun normalizeTitle(name: String): String =
    name.substringBeforeLast('.', name).lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9]+"""), "")

fun fileNameFromUrl(url: String): String {
    val path = url.substringBefore('?').substringBefore('#').trimEnd('/')
    val raw = path.substringAfterLast('/')
    return runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
}
