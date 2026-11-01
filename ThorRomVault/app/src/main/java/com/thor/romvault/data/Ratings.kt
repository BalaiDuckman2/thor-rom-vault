package com.thor.romvault.data

import android.content.Context
import android.util.Xml
import androidx.core.content.edit
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.text.Normalizer
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Notes de la communauté LaunchBox Games Database (https://gamesdb.launchbox-app.com) :
 * note 0-5, nombre de votes (popularité), genre, année. Base publique, sans compte ni clé.
 */
object LaunchBox {
    const val METADATA_URL = "https://gamesdb.launchbox-app.com/Metadata.zip"

    /** Dossier ES-DE -> plateforme LaunchBox (identique à roms_server.py). */
    val platforms = mapOf(
        "nes" to "Nintendo Entertainment System", "snes" to "Super Nintendo Entertainment System",
        "n64" to "Nintendo 64", "gc" to "Nintendo GameCube", "wii" to "Nintendo Wii", "wiiu" to "Nintendo Wii U",
        "switch" to "Nintendo Switch", "gb" to "Nintendo Game Boy", "gbc" to "Nintendo Game Boy Color",
        "gba" to "Nintendo Game Boy Advance", "nds" to "Nintendo DS", "n3ds" to "Nintendo 3DS",
        "virtualboy" to "Nintendo Virtual Boy", "psx" to "Sony Playstation", "ps2" to "Sony Playstation 2",
        "ps3" to "Sony Playstation 3", "psp" to "Sony PSP", "psvita" to "Sony Playstation Vita",
        "mastersystem" to "Sega Master System", "megadrive" to "Sega Genesis", "segacd" to "Sega CD",
        "sega32x" to "Sega 32X", "saturn" to "Sega Saturn", "dreamcast" to "Sega Dreamcast", "gamegear" to "Sega Game Gear",
        "pcengine" to "NEC TurboGrafx-16", "pcenginecd" to "NEC TurboGrafx-CD", "neogeo" to "SNK Neo Geo AES",
        "ngpc" to "SNK Neo Geo Pocket Color", "arcade" to "Arcade", "mame" to "Arcade", "fbneo" to "Arcade",
        "atari2600" to "Atari 2600", "atari7800" to "Atari 7800", "lynx" to "Atari Lynx",
        "wonderswan" to "WonderSwan", "wonderswancolor" to "WonderSwan Color", "dos" to "MS-DOS", "pico8" to "PICO-8",
    )

    private val tags = Regex("""\s*[(\[][^)\]]*[)\]]""")
    private val articleSuffix = Regex("""^(.*?), (The|A|An|Le|La|Les|L'|Der|Die|Das|El|Il)\b(.*)$""", RegexOption.IGNORE_CASE)
    private val marks = Regex("""\p{M}+""")
    private val leadingArticle = Regex("""^(the|a|an)\s+""")
    private val nonAlnum = Regex("""[^a-z0-9]""")

    /** Clé de comparaison : « Legend of Zelda, The - A Link (Europe) » -> « legendofzeldaalink ». */
    fun titleKey(name: String): String {
        var n = tags.replace(name, "").trim()
        articleSuffix.matchEntire(n)?.let { n = "${it.groupValues[2]} ${it.groupValues[1]}${it.groupValues[3]}" }
        n = marks.replace(Normalizer.normalize(n, Normalizer.Form.NFKD), "").lowercase(Locale.ROOT).replace("&", "and")
        n = leadingArticle.replace(n, "")
        return nonAlnum.replace(n, "")
    }
}

@Entity(tableName = "ratings", primaryKeys = ["lbPlatform", "titleKey"])
data class RatingEntity(
    val lbPlatform: String,
    val titleKey: String,
    val rating: Float,
    val votes: Int,
    val genre: String?,
    val year: Int,
)

@Dao
interface RatingDao {
    @Query("SELECT * FROM ratings")
    suspend fun all(): List<RatingEntity>

    @Query("SELECT COUNT(*) FROM ratings")
    suspend fun count(): Int

    @Query("DELETE FROM ratings")
    suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<RatingEntity>)

    @Transaction
    suspend fun replaceAll(items: List<RatingEntity>) {
        clear()
        items.chunked(1000).forEach { insertAll(it) }
    }
}

sealed interface RatingsState {
    /** [count] titres indexés (0 = jamais téléchargé), [updatedAt] en ms. */
    data class Ready(val count: Int, val updatedAt: Long) : RatingsState
    data class Working(val label: String, val progress: Float?) : RatingsState
    data class Failed(val message: String, val count: Int) : RatingsState
}

/** Télécharge la base LaunchBox, l'indexe dans Room et l'expose en mémoire (clé « plateforme|titre »). */
class RatingsRepository(private val context: Context, private val db: AppDatabase) {
    private val prefs = context.getSharedPreferences("ratings", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private val _state = MutableStateFlow<RatingsState>(RatingsState.Ready(0, prefs.getLong("updatedAt", 0)))
    val state: StateFlow<RatingsState> = _state.asStateFlow()

    private val _index = MutableStateFlow<Map<String, RatingEntity>>(emptyMap())
    val index: StateFlow<Map<String, RatingEntity>> = _index.asStateFlow()

    companion object {
        private const val MAX_AGE_MS = 30L * 24 * 3600 * 1000
        fun key(lbPlatform: String, titleKey: String) = "$lbPlatform|$titleKey"
    }

    /** Charge l'index déjà présent en base (au démarrage). */
    suspend fun load() = withContext(Dispatchers.IO) {
        val rows = db.ratings().all()
        _index.value = rows.associateBy { key(it.lbPlatform, it.titleKey) }
        if (_state.value !is RatingsState.Working) _state.value = RatingsState.Ready(rows.size, prefs.getLong("updatedAt", 0))
    }

    val isStale: Boolean
        get() = _index.value.isNotEmpty() && System.currentTimeMillis() - prefs.getLong("updatedAt", 0) > MAX_AGE_MS

    /** Cherche la note d'un jeu par titre puis par nom de fichier. */
    fun lookup(platform: String, vararg names: String): RatingEntity? {
        val lb = LaunchBox.platforms[platform] ?: return null
        val idx = _index.value
        if (idx.isEmpty()) return null
        return names.firstNotNullOfOrNull { idx[key(lb, LaunchBox.titleKey(it))] }
    }

    /** Télécharge (~110 Mo) et indexe la base. Sans effet si une mise à jour est déjà en cours. */
    suspend fun update() {
        if (!mutex.tryLock()) return
        try {
            withContext(Dispatchers.IO) { doUpdate() }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            _state.value = RatingsState.Failed(t.message ?: t.javaClass.simpleName, _index.value.size)
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun doUpdate() {
        val zip = File(context.cacheDir, "launchbox-metadata.zip")
        try {
            download(zip)
            val rows = parse(zip)
            _state.value = RatingsState.Working("Enregistrement des notes…", null)
            db.ratings().replaceAll(rows)
            val now = System.currentTimeMillis()
            prefs.edit { putLong("updatedAt", now) }
            _index.value = rows.associateBy { key(it.lbPlatform, it.titleKey) }
            _state.value = RatingsState.Ready(rows.size, now)
        } finally {
            zip.delete()
        }
    }

    private suspend fun download(target: File) {
        val req = Request.Builder().url(LaunchBox.METADATA_URL).header("User-Agent", "Mozilla/5.0 (ThorRomVault)").build()
        Net.downloadClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Base LaunchBox indisponible (HTTP ${resp.code})")
            val body = resp.body ?: throw IOException("Réponse vide")
            val total = body.contentLength()
            val free = context.cacheDir.usableSpace
            if (total > 0 && total * 6 > free) throw IOException("Espace insuffisant pour télécharger les notes")
            var done = 0L
            var last = 0L
            target.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 300) {
                            currentCoroutineContext().ensureActive()
                            _state.value = RatingsState.Working("Téléchargement des notes…", if (total > 0) done.toFloat() / total else null)
                            last = now
                        }
                    }
                }
            }
        }
    }

    /** Lecture en flux du XML (~500 Mo) : seules les plateformes connues sont gardées. */
    private suspend fun parse(zipFile: File): List<RatingEntity> {
        val wanted = LaunchBox.platforms.values.toSet()
        val rows = HashMap<String, RatingEntity>(100_000)
        val byId = HashMap<String, RatingEntity>(100_000)
        val alternates = ArrayList<Pair<String, String>>(80_000)

        fun put(e: RatingEntity) {
            if (e.titleKey.isEmpty()) return
            val k = key(e.lbPlatform, e.titleKey)
            val cur = rows[k]
            if (cur == null || e.votes > cur.votes) rows[k] = e // homonymes : le plus voté
        }

        ZipFile(zipFile).use { zip ->
            val entry = zip.getEntry("Metadata.xml") ?: throw IOException("Archive LaunchBox inattendue")
            val total = entry.size
            var read = 0L
            var last = 0L
            val counting = object : FilterInputStream(zip.getInputStream(entry)) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) read += it }
            }
            counting.buffered(1 shl 16).use { input: InputStream ->
                val p = Xml.newPullParser()
                p.setInput(input, "UTF-8")
                val fields = HashMap<String, String>()
                var record: String? = null
                var event = p.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when {
                            p.depth == 2 && (p.name == "Game" || p.name == "GameAlternateName") -> {
                                record = p.name; fields.clear()
                            }
                            p.depth == 3 && record != null -> fields[p.name] = p.nextText()
                        }
                        XmlPullParser.END_TAG -> if (p.depth == 2 && record != null) {
                            if (record == "Game") {
                                val platform = fields["Platform"].orEmpty()
                                if (platform in wanted) {
                                    val year = fields["ReleaseDate"]?.take(4)?.toIntOrNull() ?: 0
                                    val e = RatingEntity(
                                        lbPlatform = platform,
                                        titleKey = LaunchBox.titleKey(fields["Name"].orEmpty()),
                                        rating = fields["CommunityRating"]?.toFloatOrNull() ?: 0f,
                                        votes = fields["CommunityRatingCount"]?.toIntOrNull() ?: 0,
                                        genre = fields["Genres"]?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() },
                                        year = year,
                                    )
                                    fields["DatabaseID"]?.let { byId[it] = e }
                                    put(e)
                                }
                            } else {
                                val id = fields["DatabaseID"]
                                val alt = fields["AlternateName"]
                                if (id != null && alt != null) alternates += id to alt
                            }
                            record = null
                            val now = System.currentTimeMillis()
                            if (now - last > 300) {
                                currentCoroutineContext().ensureActive()
                                _state.value = RatingsState.Working("Indexation des notes…", if (total > 0) read.toFloat() / total else null)
                                last = now
                            }
                        }
                    }
                    event = p.next()
                }
            }
        }
        // Noms alternatifs / régionaux (ex. « Pokemon - Version Rubis »).
        for ((id, alt) in alternates) {
            byId[id]?.let { put(it.copy(titleKey = LaunchBox.titleKey(alt))) }
        }
        return rows.values.filter { it.votes > 0 || it.genre != null }
    }
}
