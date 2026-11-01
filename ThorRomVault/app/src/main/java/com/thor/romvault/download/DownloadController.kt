package com.thor.romvault.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.thor.romvault.data.AppDatabase
import com.thor.romvault.data.DownloadEntity
import com.thor.romvault.data.DownloadStatus
import com.thor.romvault.data.GameEntity
import com.thor.romvault.data.SettingsStore
import com.thor.romvault.util.Storage
import com.thor.romvault.util.formatSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.TimeUnit

sealed interface EnqueueResult {
    data class Ok(val added: Int, val skipped: Int) : EnqueueResult
    data class NoRomFolder(val message: String = "Choisissez d'abord le dossier ROMs dans Réglages.") : EnqueueResult
    data class NotEnoughSpace(val message: String) : EnqueueResult
}

/**
 * Façade de la file de téléchargement : la file vit dans Room, un unique
 * [DownloadWorker] la dépile élément par élément.
 */
class DownloadController(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsStore,
) {
    private val dao = db.downloads()
    val downloads = dao.observeAll()

    /** Débit instantané (octets/s) des téléchargements actifs, en mémoire uniquement. */
    private val _speeds = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val speeds: StateFlow<Map<Long, Long>> = _speeds.asStateFlow()

    fun reportSpeed(id: Long, bytesPerSecond: Long) = _speeds.update { it + (id to bytesPerSecond) }
    fun clearSpeed(id: Long) = _speeds.update { it - id }

    companion object {
        const val UNIQUE_WORK = "download-queue"
    }

    fun partFile(d: DownloadEntity): File =
        File(Storage.stagingDir(context, settings.current.romTreeUri), "${d.id}_${d.fileName}.part")

    suspend fun enqueue(games: List<GameEntity>): EnqueueResult {
        val tree = settings.current.romTreeUri ?: return EnqueueResult.NoRomFolder()
        val fresh = games.filter { dao.pendingCountFor(it.id) == 0 }
        if (fresh.isEmpty()) return EnqueueResult.Ok(0, games.size)

        // Vérification d'espace : estimation à partir des tailles du manifeste
        // (les tailles inconnues sont revérifiées par le worker via Content-Length).
        val pending = dao.pending()
        val pendingRemaining = pending.sumOf { (it.totalBytes - it.downloadedBytes).coerceAtLeast(0) }
        val newBytes = fresh.sumOf { it.sizeBytes }
        val biggest = (fresh.map { it.sizeBytes } + pending.map { it.totalBytes }).maxOrNull() ?: 0L
        val staging = Storage.stagingDir(context, tree)
        val stagingFree = Storage.freeBytes(staging)
        val treeFree = Storage.treeFreeBytes(context, tree)
        val sameVolume = Storage.sameVolume(context, tree, staging)

        val neededOnTree = newBytes + pendingRemaining + if (sameVolume) biggest else 0
        if (treeFree != null && neededOnTree > treeFree) {
            return EnqueueResult.NotEnoughSpace(
                "Espace insuffisant sur le stockage des ROMs : ${formatSize(neededOnTree)} nécessaires, ${formatSize(treeFree)} libres."
            )
        }
        if (!sameVolume && biggest > stagingFree) {
            return EnqueueResult.NotEnoughSpace(
                "Espace de transit insuffisant : ${formatSize(biggest)} nécessaires, ${formatSize(stagingFree)} libres."
            )
        }

        for (g in fresh) {
            dao.insert(
                DownloadEntity(
                    gameId = g.id, title = g.title, platform = g.platform, urls = g.uris,
                    fileName = g.fileName, sha1 = g.sha1, coverUrl = g.coverUrl, totalBytes = g.sizeBytes,
                )
            )
        }
        kick()
        return EnqueueResult.Ok(fresh.size, games.size - fresh.size)
    }

    suspend fun pause(id: Long) {
        val d = dao.get(id) ?: return
        if (d.status == DownloadStatus.QUEUED || d.status == DownloadStatus.DOWNLOADING) dao.setStatus(id, DownloadStatus.PAUSED)
    }

    suspend fun resume(id: Long) {
        val d = dao.get(id) ?: return
        if (d.status == DownloadStatus.PAUSED || d.status == DownloadStatus.FAILED) {
            dao.update(d.copy(status = DownloadStatus.QUEUED, error = null, attempts = 0))
            kick()
        }
    }

    suspend fun cancel(id: Long) {
        val d = dao.get(id) ?: return
        if (d.status.isFinished && d.status != DownloadStatus.FAILED) return
        dao.setStatus(id, DownloadStatus.CANCELLED)
        // Si l'élément est actif, le worker le détecte et supprime le .part lui-même.
        if (!d.status.isActive) partFile(d).delete()
    }

    suspend fun pauseAll() = dao.pending().filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }
        .forEach { dao.setStatus(it.id, DownloadStatus.PAUSED) }

    suspend fun resumeAll() {
        dao.pending().filter { it.status == DownloadStatus.PAUSED }.forEach { dao.setStatus(it.id, DownloadStatus.QUEUED) }
        kick()
    }

    suspend fun clearFinished() = dao.clearFinished()

    /**
     * Démarre (ou relance) le worker. [replace] = true pour appliquer de nouvelles
     * contraintes réseau (option Wi-Fi uniquement) au worker en cours.
     */
    fun kick(replace: Boolean = false) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.current.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_WORK,
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }
}
