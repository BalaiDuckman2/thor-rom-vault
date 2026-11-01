package com.thor.romvault.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.thor.romvault.util.SafTree
import com.thor.romvault.util.fileNameFromUrl
import com.thor.romvault.util.normalizeTitle
import com.thor.romvault.util.parseIsoDate
import com.thor.romvault.util.parseSize
import com.thor.romvault.util.sanitizeFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.MessageDigest
import java.util.Locale

class SourceRepository(private val db: AppDatabase) {

    companion object {
        const val HOMEBREW_HUB_URL = "https://hh3.gbdev.io/api/search"
        private const val HH_STATIC = "https://hh3.gbdev.io/static"
    }

    val sources = db.sources().observeAll()

    suspend fun ensureBuiltIns() {
        if (db.sources().byUrl(HOMEBREW_HUB_URL) == null) {
            db.sources().insert(
                SourceEntity(name = "Homebrew Hub (gbdev)", url = HOMEBREW_HUB_URL, type = SourceType.HOMEBREW_HUB, builtIn = true)
            )
        }
    }

    /** Ajoute une source de manifeste et la charge. Lève une exception si l'URL est invalide. */
    suspend fun addManifestSource(rawUrl: String): SourceEntity = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        db.sources().byUrl(url)?.let { return@withContext refresh(it) }
        val manifest = fetchManifest(url)
        val id = db.sources().insert(SourceEntity(name = manifest.name, url = url))
        val source = db.sources().get(id)!!
        store(source, manifest)
    }

    suspend fun delete(id: Long) {
        db.games().deleteForSource(id)
        db.sources().delete(id)
    }

    suspend fun setEnabled(source: SourceEntity, enabled: Boolean) {
        db.sources().update(source.copy(enabled = enabled))
        if (!enabled) db.games().deleteForSource(source.id) else refresh(source.copy(enabled = true))
    }

    /** Charge au démarrage les sources vides (jamais chargées ou en erreur) (ex. Homebrew Hub au premier lancement). */
    suspend fun refreshNeverLoaded() {
        // En parallèle : une source lente (Homebrew Hub, ~165 pages) ne retarde pas le NAS.
        coroutineScope {
            db.sources().enabled().filter { it.itemCount == 0 || it.lastRefresh == 0L }
                .forEach { s -> launch { runCatching { refresh(s) } } }
        }
    }

    suspend fun refreshAll(): List<Throwable> = coroutineScope {
        db.sources().enabled().map { s -> async { runCatching { refresh(s) }.exceptionOrNull() } }
            .awaitAll().filterNotNull()
    }

    suspend fun refresh(source: SourceEntity): SourceEntity = withContext(Dispatchers.IO) {
        try {
            when (source.type) {
                SourceType.MANIFEST -> store(source, fetchManifest(source.url))
                SourceType.HOMEBREW_HUB -> storeGames(source, source.name, fetchHomebrewHub(source.id))
            }
        } catch (t: Throwable) {
            db.sources().update(source.copy(lastError = t.message ?: t.javaClass.simpleName, lastRefresh = System.currentTimeMillis()))
            throw t
        }
    }

    // ------------------------------------------------------------ Manifestes

    private fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        val withScheme = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t else "http://$t"
        return withScheme.toHttpUrlOrNull()?.toString() ?: throw IllegalArgumentException("URL invalide : $raw")
    }

    private fun fetchManifest(url: String): ManifestDto = Net.json.decodeFromString(ManifestDto.serializer(), Net.getString(url))

    private suspend fun store(source: SourceEntity, manifest: ManifestDto): SourceEntity {
        val base = source.url.toHttpUrlOrNull()
        val games = manifest.downloads.mapNotNull { item ->
            val uris = item.uris.mapNotNull { resolveUri(base, it) }
            if (uris.isEmpty() || item.title.isBlank()) return@mapNotNull null
            val platform = Platforms.normalize(item.platform)
            val fileName = sanitizeFileName(fileNameFromUrl(uris.first()).ifBlank { item.title })
            GameEntity(
                id = gameId(source.id, platform, item.title, uris.first()),
                sourceId = source.id,
                title = item.title,
                titleKey = normalizeTitle(item.title),
                platform = platform,
                uris = uris,
                fileName = fileName,
                sizeBytes = item.fileSizeBytes ?: parseSize(item.fileSize),
                sizeLabel = item.fileSize,
                uploadDate = parseIsoDate(item.uploadDate),
                sha1 = item.sha1?.lowercase(Locale.ROOT)?.takeIf { it.length == 40 },
                coverUrl = item.cover?.let { resolveUri(base, it) },
                description = item.description,
                rating = item.rating?.toFloat()?.takeIf { it > 0f },
                ratingCount = item.ratingCount ?: 0,
                genre = item.genre?.takeIf { it.isNotBlank() },
                year = item.year ?: 0,
            )
        }
        return storeGames(source, manifest.name, games)
    }

    private suspend fun storeGames(source: SourceEntity, name: String, games: List<GameEntity>): SourceEntity {
        db.games().replaceForSource(source.id, games)
        val updated = source.copy(
            name = if (source.builtIn) source.name else name.ifBlank { source.name },
            itemCount = games.size,
            lastRefresh = System.currentTimeMillis(),
            lastError = null,
        )
        db.sources().update(updated)
        return updated
    }

    /** Résout les URI relatives et corrige les "https:/hote" à un seul slash. */
    private fun resolveUri(base: okhttp3.HttpUrl?, raw: String): String? {
        val fixed = raw.trim().replace(Regex("^(https?):/(?!/)"), "$1://")
        if (fixed.isEmpty()) return null
        fixed.toHttpUrlOrNull()?.let { return it.toString() }
        return base?.resolve(fixed)?.toString()
    }

    private fun gameId(sourceId: Long, platform: String, title: String, uri: String): String {
        val md = MessageDigest.getInstance("MD5").digest("$platform|$title|$uri".toByteArray())
        return "$sourceId:" + md.joinToString("") { "%02x".format(it) }.take(16)
    }

    // ------------------------------------------------------------ Homebrew Hub

    private suspend fun fetchHomebrewHub(sourceId: Long): List<GameEntity> = coroutineScope {
        fun page(n: Int) = Net.json.decodeFromString(HhPageDto.serializer(), Net.getString("$HOMEBREW_HUB_URL?page=$n"))
        val first = page(1)
        val limiter = Semaphore(6)
        val rest = (2..first.pageTotal).map { n ->
            async(Dispatchers.IO) { limiter.withPermit { runCatching { page(n) }.getOrNull() } }
        }.awaitAll().filterNotNull()
        (listOf(first) + rest).flatMap { it.entries }
            .mapNotNull { runCatching { Net.json.decodeFromJsonElement(HhEntryDto.serializer(), it) }.getOrNull() }
            .mapNotNull { hhToGame(sourceId, it) }
            .distinctBy { it.id }
    }

    private val hhRomExtensions = setOf("gb", "gbc", "gba", "nes", "zip", "sgb", "cgb")

    private fun hhToGame(sourceId: Long, e: HhEntryDto): GameEntity? {
        val basepath = e.basepath ?: "database-${e.platform.lowercase(Locale.ROOT)}"
        val file = e.files.firstOrNull { it.default }
            ?: e.files.firstOrNull { it.filename.substringAfterLast('.').lowercase(Locale.ROOT) in hhRomExtensions }
            ?: return null
        val root = "$HH_STATIC/$basepath/entries/${e.slug}/"
        val url = (root.toHttpUrlOrNull() ?: return null).resolve(file.filename)?.toString() ?: return null
        val cover = (e.screenshots.firstOrNull { it.substringAfterLast('/').startsWith("cover") } ?: e.screenshots.firstOrNull())
            ?.let { root.toHttpUrlOrNull()?.resolve(it)?.toString() }
        val platform = Platforms.normalize(e.platform)
        val title = e.title.ifBlank { e.slug }
        val devs = e.developerNames.joinToString().takeIf { it.isNotBlank() }
        val desc = listOfNotNull(devs?.let { "Par $it" }, e.typetag?.let { "Type : $it" }, e.description).joinToString("\n\n")
        return GameEntity(
            id = gameId(sourceId, platform, e.slug, url),
            sourceId = sourceId,
            title = title,
            titleKey = normalizeTitle(title),
            platform = platform,
            uris = listOf(url),
            fileName = sanitizeFileName(file.filename.substringAfterLast('/')),
            sizeBytes = 0,
            sizeLabel = null,
            uploadDate = parseIsoDate(e.firstAdded ?: e.date),
            sha1 = null,
            coverUrl = cover,
            description = desc.ifBlank { null },
        )
    }
}

/** Index des ROMs déjà présentes sur la carte SD (pour le badge "installé"). */
class LibraryRepository(private val context: Context, private val db: AppDatabase) {

    val installed = db.installed().observeAll()

    /**
     * Indexe les fichiers présents : chaque sous-dossier de premier niveau est associé à sa plateforme,
     * en tenant compte des dossiers personnalisés ([folders] : plateforme -> chemin relatif).
     */
    suspend fun rescan(treeUri: Uri?, folders: Map<String, String> = emptyMap()): Int = withContext(Dispatchers.IO) {
        if (treeUri == null) {
            db.installed().clear(); return@withContext 0
        }
        val tree = SafTree(context.contentResolver, treeUri)
        val byPath = folders.entries.associate { (platform, path) -> tree.segments(path).joinToString("/").lowercase(Locale.ROOT) to platform }
        // id du dossier -> (plateforme, chemin relatif) : dossiers de 1er niveau + dossiers personnalisés imbriqués.
        val targets = LinkedHashMap<String, Pair<String, String>>()
        for (dir in tree.children().filter { it.isDirectory }) {
            // On ignore les dossiers qui ne sont pas des plateformes (bios, media, conteneurs comme « Nintendo »…).
            val platform = byPath[dir.name.lowercase(Locale.ROOT)] ?: Platforms.normalize(dir.name).takeIf(Platforms::isKnown) ?: continue
            targets[dir.documentId] = platform to dir.name
        }
        for ((platform, path) in folders) {
            tree.findPath(path)?.let { targets[it] = platform to tree.segments(path).joinToString("/") }
        }
        val items = ArrayList<InstalledEntity>()
        for ((dirId, target) in targets) {
            val (platform, folder) = target
            for (child in tree.children(dirId)) {
                if (child.name.startsWith(".")) continue
                items += InstalledEntity(
                    platform = platform,
                    nameKey = normalizeTitle(child.name),
                    displayName = child.name,
                    folder = folder,
                    documentId = child.documentId,
                    sizeBytes = child.size,
                    lastModified = child.lastModified,
                    isDirectory = child.isDirectory,
                )
            }
        }
        db.installed().replaceAll(items)
        items.size
    }

    /** Supprime définitivement le jeu de la carte SD (fichier ou dossier). */
    suspend fun delete(treeUri: Uri, item: InstalledEntity) = withContext(Dispatchers.IO) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, item.documentId)
        if (!DocumentsContract.deleteDocument(context.contentResolver, uri)) error("Suppression impossible : ${item.displayName}")
        db.installed().delete(item.platform, item.nameKey)
    }
}
