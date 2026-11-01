package com.thor.romvault.download

import android.content.ContentResolver
import android.net.Uri
import com.thor.romvault.data.Platforms
import com.thor.romvault.util.SafTree
import com.thor.romvault.util.sanitizeFileName
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

class InstallException(message: String) : Exception(message)

/**
 * Post-traitement d'un fichier téléchargé : SHA-1, extraction .zip/.7z,
 * copie dans <dossier ROMs>/<platform>/ via SAF.
 */
class Installer(private val resolver: ContentResolver) {

    suspend fun sha1(file: File, onProgress: suspend (Long) -> Unit = {}): String {
        val md = MessageDigest.getInstance("SHA-1")
        val buf = ByteArray(1 shl 20)
        var done = 0L
        var lastReport = 0L
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                done += n
                if (done - lastReport > 64L shl 20) {
                    currentCoroutineContext().ensureActive()
                    onProgress(done); lastReport = done
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun isArchive(name: String): Boolean = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("zip", "7z")

    /** Taille décompressée totale (ou -1 si inconnue). */
    fun uncompressedSize(file: File): Long = runCatching {
        when (file.name.substringAfterLast('.').lowercase(Locale.ROOT)) {
            "zip" -> ZipFile.builder().setFile(file).get().use { z ->
                z.entries.asSequence().filter { !it.isDirectory }.sumOf { maxOf(it.size, 0L) }
            }
            "7z" -> SevenZFile.builder().setFile(file).get().use { z ->
                z.entries.filter { !it.isDirectory }.sumOf { maxOf(it.size, 0L) }
            }
            else -> file.length()
        }
    }.getOrDefault(-1L)

    /**
     * Installe [file] dans [folderPath] (relatif au dossier ROMs, ex. "ps2" ou "Sony/PS2").
     * Retourne les noms de premier niveau créés. [displayName] est le nom final quand le fichier n'est pas extrait.
     */
    suspend fun install(
        treeUri: Uri,
        platform: String,
        folderPath: String,
        file: File,
        displayName: String,
        extract: Boolean,
        onProgress: suspend (done: Long, total: Long) -> Unit,
    ): List<String> {
        val tree = SafTree(resolver, treeUri)
        val platformDir = tree.ensurePath(folderPath)
        val shouldExtract = extract && isArchive(displayName) && !Platforms.keepArchives(platform)
        if (!shouldExtract) {
            val (_, out) = tree.createFile(platformDir, displayName)
            out.use { o -> file.inputStream().use { copy(it, o, file.length(), 0, onProgress) } }
            return listOf(displayName)
        }
        val total = uncompressedSize(file).coerceAtLeast(0)
        val dirCache = HashMap<String, String>()
        val topLevel = LinkedHashSet<String>()
        var done = 0L

        suspend fun writeEntry(entryName: String, input: InputStream) {
            val parts = entryName.replace('\\', '/').split('/')
                .filter { it.isNotBlank() && it != "." && it != ".." }
                .map(::sanitizeFileName)
            if (parts.isEmpty()) return
            if (parts.first().startsWith("__MACOSX")) return
            topLevel += parts.first()
            var parent = platformDir
            var path = ""
            for (dir in parts.dropLast(1)) {
                path += "/$dir"
                parent = dirCache.getOrPut(path) { tree.ensureDir(parent, dir) }
            }
            val (_, out) = tree.createFile(parent, parts.last())
            out.use { done = copy(input, it, total, done, onProgress) }
        }

        when (displayName.substringAfterLast('.').lowercase(Locale.ROOT)) {
            "zip" -> ZipFile.builder().setFile(file).get().use { zip ->
                for (entry in zip.entries.asSequence().toList()) {
                    if (entry.isDirectory) continue
                    if (!zip.canReadEntryData(entry)) throw InstallException("Entrée non supportée (chiffrée ?) : ${entry.name}")
                    zip.getInputStream(entry).use { writeEntry(entry.name, it) }
                }
            }
            "7z" -> SevenZFile.builder().setFile(file).get().use { sz ->
                var entry = sz.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.hasStream()) {
                        writeEntry(entry.name, object : InputStream() {
                            override fun read(): Int = sz.read()
                            override fun read(b: ByteArray, off: Int, len: Int): Int = sz.read(b, off, len)
                        })
                    }
                    entry = sz.nextEntry
                }
            }
        }
        if (topLevel.isEmpty()) throw InstallException("Archive vide")
        return topLevel.toList()
    }

    private suspend fun copy(input: InputStream, out: OutputStream, total: Long, start: Long, onProgress: suspend (Long, Long) -> Unit): Long {
        val buf = ByteArray(1 shl 18)
        var done = start
        var last = System.currentTimeMillis()
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            val now = System.currentTimeMillis()
            if (now - last > 750) {
                currentCoroutineContext().ensureActive()
                onProgress(done, total); last = now
            }
        }
        out.flush()
        return done
    }
}
