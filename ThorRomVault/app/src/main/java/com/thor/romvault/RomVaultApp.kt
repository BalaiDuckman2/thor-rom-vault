package com.thor.romvault

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.thor.romvault.data.AppDatabase
import com.thor.romvault.data.LibraryRepository
import com.thor.romvault.data.Net
import com.thor.romvault.data.RatingsRepository
import com.thor.romvault.data.SettingsStore
import com.thor.romvault.data.SourceRepository
import com.thor.romvault.download.DownloadController
import com.thor.romvault.download.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Conteneur de dépendances minimal (pas de framework DI). */
class AppGraph(app: Application) {
    val db = AppDatabase.build(app)
    val settings = SettingsStore(app)
    val sources = SourceRepository(db)
    val library = LibraryRepository(app, db)
    val downloads = DownloadController(app, db, settings)
    val ratings = RatingsRepository(app, db)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

class RomVaultApp : Application(), ImageLoaderFactory {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        Notifications.createChannels(this)
        graph.scope.launch {
            graph.sources.ensureBuiltIns()
            graph.ratings.load()
            // Relance la file si des éléments attendaient (redémarrage, mise à jour…).
            if (graph.db.downloads().next() != null) graph.downloads.kick()
            graph.sources.refreshNeverLoaded()
            // Notes LaunchBox : mise à jour mensuelle silencieuse, seulement si déjà téléchargées et en Wi-Fi.
            if (graph.ratings.isStale && isUnmetered()) graph.ratings.update()
        }
    }

    private fun isUnmetered(): Boolean {
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(Net.client)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("covers")).maxSizeBytes(256L shl 20).build() }
        .crossfade(true)
        .build()
}
