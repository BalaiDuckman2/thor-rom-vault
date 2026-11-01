package com.thor.romvault.download

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.thor.romvault.RomVaultApp
import com.thor.romvault.data.DownloadEntity
import com.thor.romvault.data.DownloadStatus
import com.thor.romvault.data.Net
import com.thor.romvault.data.Platforms
import com.thor.romvault.util.Storage
import com.thor.romvault.util.formatSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Interruption volontaire d'un élément (pause / annulation depuis l'UI). */
private class ItemInterrupted(val status: DownloadStatus) : Exception()

/** Erreur définitive : inutile de réessayer. */
private class FatalError(message: String) : Exception(message)

private class HttpError(val code: Int, url: String) : IOException(
    when (code) {
        401, 403 -> "Accès refusé par le serveur (HTTP $code) : ce lien demande une connexion ou n'est pas public. ${hostOf(url)}"
        404, 410 -> "Fichier introuvable sur le serveur (HTTP $code). ${hostOf(url)}"
        429 -> "Trop de requêtes, le serveur limite les téléchargements (HTTP 429). Réessayez plus tard."
        in 500..599 -> "Le serveur est en erreur (HTTP $code). ${hostOf(url)}"
        else -> "HTTP $code ($url)"
    }
)

private fun hostOf(url: String) = url.toHttpUrlOrNull()?.host?.let { "[$it]" }.orEmpty()

/**
 * Dépile la file de téléchargement (table "downloads") jusqu'à épuisement.
 * Reprise par HTTP Range, vérification SHA-1, extraction, rangement SAF.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val graph = (context.applicationContext as RomVaultApp).graph
    private val dao = graph.db.downloads()
    private val installer = Installer(context.contentResolver)

    companion object {
        private const val MAX_ATTEMPTS = 5
        const val KEY_TITLE = "title"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground("Téléchargements", "Préparation…", 0, 0)

    private fun foreground(title: String, text: String, done: Long, total: Long) = ForegroundInfo(
        Notifications.ID_PROGRESS,
        Notifications.progress(applicationContext, title, text, done, total),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching { setForeground(getForegroundInfo()) }
        while (true) {
            currentCoroutineContext().ensureActive()
            val item = dao.next() ?: break
            val outcome = process(item)
            if (outcome == Outcome.RETRY_LATER) return@withContext Result.retry()
        }
        Result.success()
    }

    private enum class Outcome { DONE, RETRY_LATER }

    private suspend fun process(item: DownloadEntity): Outcome {
        val part = graph.downloads.partFile(item)
        try {
            dao.update(item.copy(status = DownloadStatus.DOWNLOADING, error = null))
            download(item, part)

            if (item.sha1 != null) {
                setPhase(item, DownloadStatus.VERIFYING, "Vérification SHA-1…")
                val total = part.length().coerceAtLeast(1)
                val actual = installer.sha1(part) { done -> dao.phaseProgress(item.id, done.toFloat() / total) }
                if (!actual.equals(item.sha1, ignoreCase = true)) {
                    part.delete()
                    throw FatalError("SHA-1 incorrect (attendu ${item.sha1.take(8)}…, obtenu ${actual.take(8)}…)")
                }
            }

            val tree = graph.settings.current.romTreeUri ?: throw FatalError("Aucun dossier ROMs configuré")
            val extract = graph.settings.current.extractArchives
            val needed = if (extract && installer.isArchive(item.fileName)) installer.uncompressedSize(part) else part.length()
            Storage.treeFreeBytes(applicationContext, tree)?.let { free ->
                if (needed > free) throw FatalError("Espace insuffisant pour installer : ${formatSize(needed)} requis, ${formatSize(free)} libres")
            }

            setPhase(item, DownloadStatus.EXTRACTING, if (extract && installer.isArchive(item.fileName)) "Extraction…" else "Copie vers la carte SD…")
            val folder = graph.settings.current.folderFor(item.platform)
            val names = installer.install(tree, item.platform, folder, part, item.fileName, extract) { done, total ->
                checkInterrupted(item.id)
                if (total > 0) dao.phaseProgress(item.id, done.toFloat() / total)
                updateNotification(item.title, "Installation… ${formatSize(done)}", done, total)
            }
            part.delete()
            runCatching { graph.library.rescan(tree, graph.settings.current.platformFolders) }
            dao.get(item.id)?.let {
                dao.update(
                    it.copy(
                        status = DownloadStatus.COMPLETED, finishedAt = System.currentTimeMillis(), phaseProgress = 1f,
                        installedPath = "$folder/${names.firstOrNull().orEmpty()}", error = null,
                    )
                )
            }
            Notifications.event(
                applicationContext, item.id.toInt(), "Installé : ${item.title}",
                "Rangé dans $folder/ (${Platforms.label(item.platform)})", error = false,
            )
            return Outcome.DONE
        } catch (e: ItemInterrupted) {
            if (e.status == DownloadStatus.CANCELLED) part.delete()
            return Outcome.DONE
        } catch (e: CancellationException) {
            // Worker arrêté (contrainte réseau perdue, REPLACE…) : l'élément retourne dans la file.
            withContext(NonCancellable) {
                if (dao.status(item.id)?.isActive == true) dao.setStatus(item.id, DownloadStatus.QUEUED)
            }
            throw e
        } catch (e: FatalError) {
            fail(item, e.message ?: "Erreur")
            return Outcome.DONE
        } catch (e: HttpError) {
            fail(item, e.message ?: "Erreur HTTP")
            return Outcome.DONE
        } catch (e: IOException) {
            val attempts = item.attempts + 1
            return if (attempts < MAX_ATTEMPTS) {
                dao.get(item.id)?.let {
                    dao.update(it.copy(status = DownloadStatus.QUEUED, attempts = attempts, error = "Réseau : ${e.message} — nouvel essai ($attempts/$MAX_ATTEMPTS)"))
                }
                Outcome.RETRY_LATER
            } else {
                fail(item, "Réseau : ${e.message}")
                Outcome.DONE
            }
        } catch (e: Exception) {
            fail(item, e.message ?: e.javaClass.simpleName)
            return Outcome.DONE
        }
    }

    private suspend fun fail(item: DownloadEntity, message: String) {
        dao.get(item.id)?.let { dao.update(it.copy(status = DownloadStatus.FAILED, error = message, finishedAt = System.currentTimeMillis())) }
        Notifications.event(applicationContext, item.id.toInt(), "Échec : ${item.title}", message, error = true)
    }

    private suspend fun setPhase(item: DownloadEntity, status: DownloadStatus, text: String) {
        checkInterrupted(item.id)
        dao.setStatus(item.id, status)
        dao.phaseProgress(item.id, 0f)
        updateNotification(item.title, text, 0, 0)
    }

    private suspend fun checkInterrupted(id: Long) {
        when (val s = dao.status(id)) {
            DownloadStatus.PAUSED, DownloadStatus.CANCELLED, null -> throw ItemInterrupted(s ?: DownloadStatus.CANCELLED)
            else -> Unit
        }
    }

    private suspend fun updateNotification(title: String, text: String, done: Long, total: Long) {
        setProgress(workDataOf(KEY_TITLE to title, KEY_DONE to done, KEY_TOTAL to total))
        runCatching { setForeground(foreground(title, text, done, total)) }
    }

    /** Télécharge vers [part] en reprenant là où il s'était arrêté ; essaie les miroirs en cas d'erreur HTTP. */
    private suspend fun download(item: DownloadEntity, part: File) {
        part.parentFile?.mkdirs()
        var lastError: IOException? = null
        for (url in item.urls) {
            try {
                downloadFrom(item, url, part)
                return
            } catch (e: HttpError) {
                lastError = e
                if (e.code == 416) part.delete() // plage invalide : on repartira de zéro au prochain essai
            }
        }
        throw lastError ?: FatalError("Aucune URL de téléchargement")
    }

    private suspend fun downloadFrom(item: DownloadEntity, url: String, part: File) {
        val existing = if (part.exists()) part.length() else 0L
        val req = Request.Builder().url(url).apply {
            if (existing > 0) header("Range", "bytes=$existing-")
        }.build()

        try {
        Net.downloadClient.newCall(req).execute().use { resp ->
            if (resp.code == 416 && existing > 0 && item.totalBytes > 0 && existing >= item.totalBytes) return
            if (!resp.isSuccessful) throw HttpError(resp.code, url)
            val body = resp.body ?: throw IOException("Réponse vide")
            val resumed = resp.code == 206 && existing > 0
            val start = if (resumed) existing else 0L
            val total = when {
                resumed -> resp.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: (start + body.contentLength())
                body.contentLength() > 0 -> body.contentLength()
                else -> item.totalBytes
            }

            val remaining = if (total > 0) total - start else 0
            val free = Storage.freeBytes(part.parentFile!!)
            if (remaining > free) throw FatalError("Espace de transit insuffisant : ${formatSize(remaining)} requis, ${formatSize(free)} libres")

            dao.progress(item.id, start, total)
            var done = start
            var lastTick = 0L
            var lastBytes = start
            var speed = 0.0
            FileOutputStream(part, resumed).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(1 shl 18)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastTick >= 1000) {
                            currentCoroutineContext().ensureActive()
                            checkInterrupted(item.id)
                            if (lastTick > 0) {
                                // Moyenne glissante : affichage stable malgré les à-coups du réseau.
                                val instant = (done - lastBytes) * 1000.0 / (now - lastTick)
                                speed = if (speed == 0.0) instant else speed * 0.7 + instant * 0.3
                                graph.downloads.reportSpeed(item.id, speed.toLong())
                            }
                            lastTick = now; lastBytes = done
                            dao.progress(item.id, done, total)
                            val pct = if (total > 0) " — ${done * 100 / total}%" else ""
                            updateNotification(item.title, "${formatSize(done)} / ${formatSize(total)}$pct · ${formatSize(speed.toLong())}/s", done, total)
                        }
                    }
                }
            }
            dao.progress(item.id, done, if (total > 0) total else done)
            if (total > 0 && done < total) throw IOException("Connexion interrompue à ${formatSize(done)} / ${formatSize(total)}")
        }
        } finally {
            graph.downloads.clearSpeed(item.id)
        }
    }
}
