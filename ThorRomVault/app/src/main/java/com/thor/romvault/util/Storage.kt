package com.thor.romvault.util

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import java.io.File

/**
 * Aides autour du stockage : volume du dossier ROMs (SAF), dossier de transit
 * sur le même volume, espace libre.
 */
object Storage {

    /** "primary" ou l'UUID du volume ("1234-ABCD") d'un URI d'arborescence SAF externalstorage. */
    fun volumeIdOf(treeUri: Uri): String? = runCatching {
        DocumentsContract.getTreeDocumentId(treeUri).substringBefore(':')
    }.getOrNull()

    private fun volumeRoot(volumeId: String): File =
        if (volumeId == "primary") Environment.getExternalStorageDirectory() else File("/storage/$volumeId")

    /**
     * Dossier de transit pour les fichiers .part : sur le même volume que le dossier ROMs
     * si possible (la carte SD de la Thor), sinon le stockage interne de l'app.
     */
    fun stagingDir(context: Context, treeUri: Uri?): File {
        val dirs = context.getExternalFilesDirs(null).filterNotNull()
        val volumeId = treeUri?.let(::volumeIdOf)
        val preferred = volumeId?.let { id ->
            val root = volumeRoot(id).absolutePath
            dirs.firstOrNull { it.absolutePath.startsWith(root) }
        }
        val base = preferred ?: dirs.firstOrNull() ?: context.filesDir
        return File(base, "staging").apply { mkdirs() }
    }

    fun freeBytes(dir: File): Long = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)

    /** Espace libre du volume qui contient le dossier ROMs, ou null si inconnu. */
    fun treeFreeBytes(context: Context, treeUri: Uri): Long? {
        val id = volumeIdOf(treeUri) ?: return null
        val root = volumeRoot(id).absolutePath
        context.getExternalFilesDirs(null).filterNotNull()
            .firstOrNull { it.absolutePath.startsWith(root) }
            ?.let { return freeBytes(it) }
        return runCatching { StatFs(root).availableBytes }.getOrNull()
    }

    fun sameVolume(context: Context, treeUri: Uri, staging: File): Boolean {
        val id = volumeIdOf(treeUri) ?: return false
        return staging.absolutePath.startsWith(volumeRoot(id).absolutePath)
    }
}
