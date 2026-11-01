package com.thor.romvault.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thor.romvault.RomVaultApp
import com.thor.romvault.data.Covers
import com.thor.romvault.data.DownloadEntity
import com.thor.romvault.data.DownloadStatus
import com.thor.romvault.data.GameEntity
import com.thor.romvault.data.InstalledEntity
import com.thor.romvault.data.LaunchBox
import com.thor.romvault.data.RatingsRepository
import com.thor.romvault.data.RatingsState
import com.thor.romvault.data.Platforms
import com.thor.romvault.data.Regions
import com.thor.romvault.data.SourceEntity
import com.thor.romvault.data.Versions
import com.thor.romvault.download.EnqueueResult
import com.thor.romvault.util.SafTree
import com.thor.romvault.util.normalizeTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val label: String) {
    CATALOG("Catalogue"), LIBRARY("Bibliothèque"), SOURCES("Sources"), QUEUE("Téléchargements"), SETTINGS("Réglages")
}

enum class SortMode(val label: String) {
    NAME("Nom"), RATING("Note"), POPULARITY("Popularité"), SIZE("Taille"), RECENT("Ajoutés récemment")
}

/**
 * Note pondérée (moyenne bayésienne) : un 5/5 avec 2 votes ne passe pas devant un 4,7/5 avec 1 800 votes.
 * Les jeux sans note sont classés en dernier.
 */
fun weightedRating(rating: Float?, votes: Int): Double {
    if (rating == null || votes <= 0) return -1.0
    val m = 25.0 // votes "fictifs" à la moyenne générale
    val c = 3.2  // note moyenne approximative de la base
    return (votes * rating + m * c) / (votes + m)
}

/** Boutons manette hors A/B (A et B sont convertis en Valider / Retour). */
enum class PadButton { X, Y, L1, R1, START, SELECT }

data class CatalogFilter(
    val platform: String? = null,
    val query: String = "",
    val sort: SortMode = SortMode.NAME,
)

data class GameUi(
    val game: GameEntity,
    val installed: Boolean,
    val download: DownloadEntity?,
    /** Dossier de rangement, relatif au dossier ROMs. */
    val folder: String,
    /** Jaquettes à essayer dans l'ordre (manifeste, puis libretro). */
    val covers: List<String>,
    /** Version européenne ou en français (tags No-Intro / Redump). */
    val euFr: Boolean,
    /** Note effective : celle du manifeste, sinon l'index LaunchBox local. */
    val rating: Float? = null,
    val ratingCount: Int = 0,
    val genre: String? = null,
    val year: Int = 0,
    /** Autres versions du même jeu (régions, révisions), de la meilleure à la moins bonne. */
    val variants: List<GameUi> = emptyList(),
) {
    /** Le jeu ou l'une de ses versions est sur la console. */
    val anyInstalled: Boolean get() = installed || variants.any { it.installed }
}

/**
 * Une carte par jeu : la meilleure version (français / Europe / dernière révision) représente le groupe,
 * les autres restent accessibles dans [GameUi.variants].
 */
fun groupVersions(list: List<GameUi>): List<GameUi> =
    list.groupBy { Versions.groupKey(it.game.platform, it.game.title) }.values.map { group ->
        if (group.size == 1) group[0]
        else {
            val sorted = group.sortedWith(
                compareByDescending<GameUi> { Versions.score(it.game.title) }.thenBy { it.game.title.length }.thenBy { it.game.title }
            )
            val best = sorted.first()
            // Les infos de note manquantes sur la meilleure version sont reprises d'une autre (même jeu).
            val rated = sorted.firstOrNull { it.rating != null }
            best.copy(
                variants = sorted.drop(1),
                // libretro n'a souvent la jaquette que d'une région : on essaie aussi celles des autres versions.
                covers = sorted.flatMap { it.covers }.distinct(),
                rating = best.rating ?: rated?.rating,
                ratingCount = if (best.rating != null) best.ratingCount else rated?.ratingCount ?: 0,
                genre = best.genre ?: sorted.firstNotNullOfOrNull { it.genre },
                year = best.year.takeIf { it > 0 } ?: sorted.firstOrNull { it.year > 0 }?.year ?: 0,
            )
        }
    }

/**
 * Choix du dossier d'une plateforme (navigateur de dossiers).
 * [forDownload] : la demande bloque un téléchargement en attente.
 */
data class FolderPrompt(
    val platform: String,
    val forDownload: Boolean,
    val path: List<String> = emptyList(),
    val folders: List<String> = emptyList(),
    val loading: Boolean = true,
)

data class PlatformCount(val folder: String, val label: String, val count: Int)

/** Jeu présent sur la console (onglet Bibliothèque). */
data class LibraryItem(
    val entity: InstalledEntity,
    val title: String,
    val covers: List<String>,
    val rating: Float? = null,
    val ratingCount: Int = 0,
) {
    val key get() = entity.platform + "|" + entity.nameKey
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as RomVaultApp).graph

    val settings = graph.settings.state
    val sources: StateFlow<List<SourceEntity>> = graph.sources.sources
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val downloads: StateFlow<List<DownloadEntity>> = graph.downloads.downloads
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Débit (octets/s) par id de téléchargement actif. */
    val speeds: StateFlow<Map<Long, Long>> = graph.downloads.speeds

    private val _tab = MutableStateFlow(Tab.CATALOG)
    val tab: StateFlow<Tab> = _tab

    private val _filter = MutableStateFlow(CatalogFilter(sort = SortMode.RATING))
    val filter: StateFlow<CatalogFilter> = _filter

    private val _selection = MutableStateFlow<Set<String>>(emptySet())
    val selection: StateFlow<Set<String>> = _selection

    private val _focused = MutableStateFlow<GameUi?>(null)
    val focused: StateFlow<GameUi?> = _focused

    /** Jeu affiché dans la fenêtre de détails (mode écran unique). */
    private val _detail = MutableStateFlow<GameUi?>(null)
    val detail: StateFlow<GameUi?> = _detail

    /** SELECT : ouvre / ferme la liste de tri de l'écran affiché. */
    private val _sortMenuRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sortMenuRequests = _sortMenuRequests.asSharedFlow()

    private val _libFilter = MutableStateFlow(CatalogFilter(sort = SortMode.RATING))
    val libFilter: StateFlow<CatalogFilter> = _libFilter

    private val _libDetail = MutableStateFlow<LibraryItem?>(null)
    val libDetail: StateFlow<LibraryItem?> = _libDetail

    /** État de l'index des notes LaunchBox (téléchargement, indexation, prêt). */
    val ratingsState: StateFlow<RatingsState> = graph.ratings.state

    fun updateRatings() {
        graph.scope.launch { graph.ratings.update() }
    }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val _folderPrompt = MutableStateFlow<FolderPrompt?>(null)
    val folderPrompt: StateFlow<FolderPrompt?> = _folderPrompt

    /** Téléchargement suspendu en attendant le choix des dossiers manquants. */
    private var pendingGames: List<GameEntity> = emptyList()
    private val pendingPlatforms = ArrayDeque<String>()

    /** Vrai quand la Presentation est affichée sur le 2e écran de la Thor. */
    val secondScreenActive = MutableStateFlow(false)

    private val allGames: StateFlow<List<GameUi>> = combine(
        graph.db.games().observeAll(),
        graph.library.installed,
        graph.downloads.downloads,
        graph.settings.state,
        graph.ratings.index,
    ) { games, installed, dls, settings, ratings ->
        val installedKeys = installed.mapTo(HashSet()) { it.platform + "|" + it.nameKey }
        val dlByGame = dls.filter { it.status != DownloadStatus.CANCELLED }
            .groupBy { it.gameId }.mapValues { (_, v) -> v.maxBy { it.createdAt } }
        games.map { g ->
            val isInstalled = (g.platform + "|" + g.titleKey) in installedKeys ||
                (g.platform + "|" + normalizeTitle(g.fileName)) in installedKeys
            val lb = if (g.rating == null && ratings.isNotEmpty()) LaunchBox.platforms[g.platform] else null
            val r = lb?.let {
                ratings[RatingsRepository.key(it, LaunchBox.titleKey(g.title))]
                    ?: ratings[RatingsRepository.key(it, LaunchBox.titleKey(g.fileName.substringBeforeLast('.')))]
            }
            GameUi(
                g, isInstalled, dlByGame[g.id], settings.folderFor(g.platform),
                Covers.candidates(g.coverUrl, g.platform, g.title), Regions.isEuropeOrFrench(g.title),
                rating = g.rating ?: r?.rating?.takeIf { (r.votes) > 0 },
                ratingCount = if (g.rating != null) g.ratingCount else r?.votes ?: 0,
                genre = g.genre ?: r?.genre,
                year = g.year.takeIf { it > 0 } ?: r?.year ?: 0,
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Catalogue après le filtre Europe / FR (si activé). */
    private val regionGames: StateFlow<List<GameUi>> = combine(allGames, graph.settings.state) { list, s ->
        if (s.euFrOnly) list.filter { it.euFr } else list
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Après le filtre Europe / FR et le regroupement des versions (si activés). */
    private val visibleGames: StateFlow<List<GameUi>> = combine(regionGames, graph.settings.state) { list, s ->
        if (s.oneVersionPerGame) groupVersions(list) else list
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Nombre de jeux masqués par le filtre Europe / FR. */
    val hiddenByRegion: StateFlow<Int> = combine(allGames, regionGames) { all, visible -> all.size - visible.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val platforms: StateFlow<List<PlatformCount>> = visibleGames.map { list ->
        list.groupingBy { it.game.platform }.eachCount()
            .map { (folder, n) -> PlatformCount(folder, Platforms.label(folder), n) }
            .sortedBy { it.label.lowercase() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val catalog: StateFlow<List<GameUi>> = combine(visibleGames, _filter) { list, f ->
        val q = f.query.trim().lowercase()
        list.asSequence()
            .filter { f.platform == null || it.game.platform == f.platform }
            .filter { q.isEmpty() || it.game.title.lowercase().contains(q) }
            .let { seq ->
                when (f.sort) {
                    SortMode.NAME -> seq.sortedBy { it.game.title.lowercase() }
                    SortMode.SIZE -> seq.sortedByDescending { it.game.sizeBytes }
                    SortMode.RECENT -> seq.sortedByDescending { it.game.uploadDate }
                    SortMode.RATING -> seq.sortedWith(
                        compareByDescending<GameUi> { weightedRating(it.rating, it.ratingCount) }.thenBy { it.game.title.lowercase() }
                    )
                    SortMode.POPULARITY -> seq.sortedWith(
                        compareByDescending<GameUi> { it.ratingCount }.thenBy { it.game.title.lowercase() }
                    )
                }
            }
            .toList()
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Tous les jeux installés, avec jaquette (celle du catalogue si le jeu y figure, sinon libretro). */
    private val libraryAll: StateFlow<List<LibraryItem>> = combine(graph.library.installed, allGames) { installed, games ->
        // Correspondance par titre et par nom de fichier (ex. « star-fortress.gba » <-> « Star Fortress »).
        val byKey = HashMap<String, GameUi>()
        for (g in games) {
            byKey[g.game.platform + "|" + normalizeTitle(g.game.fileName)] = g
            byKey[g.game.platform + "|" + g.game.titleKey] = g
        }
        installed.map { e ->
            val title = if (e.isDirectory) e.displayName else e.displayName.substringBeforeLast('.', e.displayName)
            val match = byKey[e.platform + "|" + e.nameKey]
            LibraryItem(
                e, title, match?.covers ?: Covers.libretro(e.platform, title),
                match?.rating, match?.ratingCount ?: 0,
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val libraryPlatforms: StateFlow<List<PlatformCount>> = libraryAll.map { list ->
        list.groupingBy { it.entity.platform }.eachCount()
            .map { (folder, n) -> PlatformCount(folder, Platforms.label(folder), n) }
            .sortedBy { it.label.lowercase() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val library: StateFlow<List<LibraryItem>> = combine(libraryAll, _libFilter) { list, f ->
        val q = f.query.trim().lowercase()
        list.asSequence()
            .filter { f.platform == null || it.entity.platform == f.platform }
            .filter { q.isEmpty() || it.title.lowercase().contains(q) }
            .let { seq ->
                when (f.sort) {
                    SortMode.NAME -> seq.sortedBy { it.title.lowercase() }
                    SortMode.SIZE -> seq.sortedByDescending { it.entity.sizeBytes }
                    SortMode.RECENT -> seq.sortedByDescending { it.entity.lastModified }
                    SortMode.RATING -> seq.sortedWith(
                        compareByDescending<LibraryItem> { weightedRating(it.rating, it.ratingCount) }.thenBy { it.title.lowercase() }
                    )
                    SortMode.POPULARITY -> seq.sortedWith(
                        compareByDescending<LibraryItem> { it.ratingCount }.thenBy { it.title.lowercase() }
                    )
                }
            }
            .toList()
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // Garde le jeu focalisé à jour (statut de téléchargement, badge installé).
        viewModelScope.launch {
            visibleGames.collect { list ->
                _focused.value?.let { f -> _focused.value = list.firstOrNull { it.game.id == f.game.id } ?: f }
                _detail.value?.let { d -> _detail.value = list.firstOrNull { it.game.id == d.game.id } ?: d }
            }
        }
        viewModelScope.launch {
            if (graph.settings.current.romTreeUri != null) runCatching { graph.library.rescan(graph.settings.current.romTreeUri, graph.settings.current.platformFolders) }
        }
    }

    // ------------------------------------------------------------ Navigation

    fun selectTab(t: Tab) { _tab.value = t }

    fun setFocused(g: GameUi) { _focused.value = g }

    fun openDetail(g: GameUi) { _detail.value = g }

    fun closeDetail() { _detail.value = null }

    /** Retour (bouton B). Retourne false si rien à faire (laisse le système gérer). */
    fun back(): Boolean = when {
        _folderPrompt.value != null -> { cancelFolderPrompt(); true }
        _libDetail.value != null -> { _libDetail.value = null; true }
        _detail.value != null -> { closeDetail(); true }
        _selection.value.isNotEmpty() -> { _selection.value = emptySet(); true }
        _tab.value != Tab.CATALOG -> { _tab.value = Tab.CATALOG; true }
        else -> false
    }

    fun onPad(button: PadButton): Boolean {
        when (button) {
            PadButton.START -> selectTab(if (_tab.value == Tab.QUEUE) Tab.CATALOG else Tab.QUEUE)
            PadButton.SELECT -> when (_tab.value) {
                Tab.CATALOG, Tab.LIBRARY -> _sortMenuRequests.tryEmit(Unit)
                else -> return false
            }
            PadButton.L1 -> when (_tab.value) {
                Tab.CATALOG -> shiftPlatform(-1)
                Tab.LIBRARY -> shiftLibPlatform(-1)
                else -> shiftTab(-1)
            }
            PadButton.R1 -> when (_tab.value) {
                Tab.CATALOG -> shiftPlatform(1)
                Tab.LIBRARY -> shiftLibPlatform(1)
                else -> shiftTab(1)
            }
            PadButton.X -> {
                if (_tab.value != Tab.CATALOG) return false
                (_detail.value ?: _focused.value)?.let { toggleSelection(it.game.id) }
            }
            PadButton.Y -> {
                if (_tab.value != Tab.CATALOG) return false
                downloadSelectionOrFocused()
            }
        }
        return true
    }

    private fun shiftTab(delta: Int) {
        val all = Tab.entries
        _tab.value = all[(all.indexOf(_tab.value) + delta).mod(all.size)]
    }

    // ------------------------------------------------------------ Catalogue

    fun setQuery(q: String) = _filter.update { it.copy(query = q) }
    fun setPlatform(p: String?) = _filter.update { it.copy(platform = p) }
    fun setSort(s: SortMode) = _filter.update { it.copy(sort = s) }
    fun cycleSort() = _filter.update { it.copy(sort = SortMode.entries[(it.sort.ordinal + 1) % SortMode.entries.size]) }

    private fun shiftPlatform(delta: Int) {
        val options = listOf<String?>(null) + platforms.value.map { it.folder }
        val i = options.indexOf(_filter.value.platform).coerceAtLeast(0)
        setPlatform(options[(i + delta).mod(options.size)])
    }

    fun toggleSelection(id: String) = _selection.update { if (id in it) it - id else it + id }
    fun clearSelection() { _selection.value = emptySet() }
    fun selectAllVisible() { _selection.value = catalog.value.filter { !it.installed }.mapTo(HashSet()) { it.game.id } }

    fun downloadSelectionOrFocused() {
        val ids = _selection.value.ifEmpty { setOfNotNull((_detail.value ?: _focused.value)?.game?.id) }
        if (ids.isEmpty()) return
        val games = allGames.value.filter { it.game.id in ids }.map { it.game }
        download(games)
    }

    /**
     * Lance le téléchargement. Si le dossier d'une plateforme est introuvable dans le dossier ROMs
     * (et qu'aucun dossier n'a été choisi), demande d'abord où ranger ses jeux.
     */
    fun download(games: List<GameEntity>) = viewModelScope.launch {
        val s = graph.settings.current
        val tree = s.romTreeUri
        if (tree == null || games.isEmpty()) return@launch enqueue(games)
        val missing = withContext(Dispatchers.IO) {
            val saf = runCatching { SafTree(getApplication<Application>().contentResolver, tree) }.getOrNull()
                ?: return@withContext emptyList()
            games.map { it.platform }.distinct()
                .filter { p -> p !in s.platformFolders && runCatching { saf.findPath(p) == null }.getOrDefault(false) }
        }
        if (missing.isEmpty()) return@launch enqueue(games)
        pendingGames = games
        pendingPlatforms.clear()
        pendingPlatforms.addAll(missing)
        openFolderPrompt(pendingPlatforms.removeFirst(), forDownload = true)
    }

    private suspend fun enqueue(games: List<GameEntity>) {
        when (val r = graph.downloads.enqueue(games)) {
            is EnqueueResult.Ok -> {
                _selection.value = emptySet()
                val skipped = if (r.skipped > 0) " (${r.skipped} déjà en file)" else ""
                _messages.emit("${r.added} téléchargement(s) ajouté(s)$skipped")
            }
            is EnqueueResult.NoRomFolder -> { _messages.emit(r.message); _tab.value = Tab.SETTINGS }
            is EnqueueResult.NotEnoughSpace -> _messages.emit(r.message)
        }
    }

    // ------------------------------------------------------------ Bibliothèque

    fun setLibQuery(q: String) = _libFilter.update { it.copy(query = q) }
    fun setLibPlatform(p: String?) = _libFilter.update { it.copy(platform = p) }
    fun setLibSort(s: SortMode) = _libFilter.update { it.copy(sort = s) }
    fun cycleLibSort() = _libFilter.update { it.copy(sort = SortMode.entries[(it.sort.ordinal + 1) % SortMode.entries.size]) }

    private fun shiftLibPlatform(delta: Int) {
        val options = listOf<String?>(null) + libraryPlatforms.value.map { it.folder }
        val i = options.indexOf(_libFilter.value.platform).coerceAtLeast(0)
        setLibPlatform(options[(i + delta).mod(options.size)])
    }

    fun openLibDetail(item: LibraryItem) { _libDetail.value = item }
    fun closeLibDetail() { _libDetail.value = null }

    fun deleteInstalled(item: LibraryItem) = launchBusy {
        val tree = graph.settings.current.romTreeUri ?: error("Aucun dossier ROMs configuré")
        graph.library.delete(tree, item.entity)
        _libDetail.value = null
        _messages.emit("« ${item.title} » supprimé de la console")
    }

    // ------------------------------------------------------------ Dossiers par plateforme

    fun openFolderPrompt(platform: String, forDownload: Boolean = false) {
        _folderPrompt.value = FolderPrompt(platform, forDownload)
        loadFolders(emptyList())
    }

    fun folderPromptEnter(name: String) {
        val p = _folderPrompt.value ?: return
        loadFolders(p.path + name)
    }

    fun folderPromptUp() {
        val p = _folderPrompt.value ?: return
        if (p.path.isNotEmpty()) loadFolders(p.path.dropLast(1))
    }

    private fun loadFolders(path: List<String>) = viewModelScope.launch {
        _folderPrompt.update { it?.copy(path = path, folders = emptyList(), loading = true) }
        val tree = graph.settings.current.romTreeUri
        val list = if (tree == null) emptyList() else withContext(Dispatchers.IO) {
            runCatching { SafTree(getApplication<Application>().contentResolver, tree).childDirs(path.joinToString("/")) }
                .getOrDefault(emptyList())
        }
        _folderPrompt.update { if (it?.path == path) it.copy(folders = list, loading = false) else it }
    }

    /** Mémorise [path] (relatif au dossier ROMs) pour la plateforme en cours, puis reprend le téléchargement. */
    fun chooseFolder(path: String) {
        val p = _folderPrompt.value ?: return
        graph.settings.setPlatformFolder(p.platform, path)
        _folderPrompt.value = null
        if (!p.forDownload) {
            rescanLibrary(); return
        }
        if (pendingPlatforms.isNotEmpty()) {
            openFolderPrompt(pendingPlatforms.removeFirst(), forDownload = true)
        } else {
            val games = pendingGames
            pendingGames = emptyList()
            viewModelScope.launch { enqueue(games) }
        }
    }

    fun cancelFolderPrompt() {
        val p = _folderPrompt.value ?: return
        _folderPrompt.value = null
        if (p.forDownload) {
            pendingGames = emptyList()
            pendingPlatforms.clear()
            _messages.tryEmit("Téléchargement annulé : aucun dossier choisi pour ${Platforms.label(p.platform)}")
        }
    }

    fun resetPlatformFolder(platform: String) {
        graph.settings.setPlatformFolder(platform, null)
        rescanLibrary()
    }

    // ------------------------------------------------------------ File d'attente

    fun pause(id: Long) = viewModelScope.launch { graph.downloads.pause(id) }
    fun resume(id: Long) = viewModelScope.launch { graph.downloads.resume(id) }
    fun cancel(id: Long) = viewModelScope.launch { graph.downloads.cancel(id) }
    fun pauseAll() = viewModelScope.launch { graph.downloads.pauseAll() }
    fun resumeAll() = viewModelScope.launch { graph.downloads.resumeAll() }
    fun clearFinished() = viewModelScope.launch { graph.downloads.clearFinished() }

    // ------------------------------------------------------------ Sources

    fun addSource(url: String) = launchBusy {
        val s = graph.sources.addManifestSource(url)
        _messages.emit("Source « ${s.name} » ajoutée : ${s.itemCount} jeux")
    }

    fun refreshSource(s: SourceEntity) = launchBusy {
        val r = graph.sources.refresh(s)
        _messages.emit("${r.name} : ${r.itemCount} jeux")
    }

    fun refreshAll() = launchBusy {
        val errors = graph.sources.refreshAll()
        _messages.emit(if (errors.isEmpty()) "Catalogues à jour" else "${errors.size} source(s) en erreur")
    }

    fun deleteSource(s: SourceEntity) = viewModelScope.launch { graph.sources.delete(s.id) }

    fun setSourceEnabled(s: SourceEntity, enabled: Boolean) = launchBusy { graph.sources.setEnabled(s, enabled) }

    // ------------------------------------------------------------ Réglages

    fun setRomFolder(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(uri, flags) }
        graph.settings.update { it.copy(romTreeUri = uri) }
        rescanLibrary()
    }

    fun setWifiOnly(v: Boolean) {
        graph.settings.update { it.copy(wifiOnly = v) }
        viewModelScope.launch(Dispatchers.IO) {
            if (graph.db.downloads().next() != null) graph.downloads.kick(replace = true)
        }
    }

    fun setEuFrOnly(v: Boolean) = graph.settings.update { it.copy(euFrOnly = v) }
    fun setOneVersionPerGame(v: Boolean) = graph.settings.update { it.copy(oneVersionPerGame = v) }
    fun setExtract(v: Boolean) = graph.settings.update { it.copy(extractArchives = v) }
    fun setSecondScreen(v: Boolean) = graph.settings.update { it.copy(useSecondScreen = v) }

    fun rescanLibrary() = launchBusy {
        val n = graph.library.rescan(graph.settings.current.romTreeUri, graph.settings.current.platformFolders)
        _messages.emit("$n fichier(s) trouvés dans le dossier ROMs")
    }

    private fun launchBusy(block: suspend () -> Unit) = viewModelScope.launch {
        _busy.value = true
        try {
            block()
        } catch (t: Throwable) {
            _messages.emit("Erreur : ${t.message ?: t.javaClass.simpleName}")
        } finally {
            _busy.value = false
        }
    }
}
