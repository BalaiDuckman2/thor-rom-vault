package com.thor.romvault.util

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import java.io.OutputStream
import java.util.Locale

/**
 * Accès direct à une arborescence SAF via DocumentsContract.
 * Bien plus rapide que DocumentFile.listFiles() sur des dossiers de milliers de ROMs.
 */
class SafTree(private val resolver: ContentResolver, private val treeUri: Uri) {

    data class Entry(
        val documentId: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long = 0,
        val lastModified: Long = 0,
    )

    val rootId: String = DocumentsContract.getTreeDocumentId(treeUri)

    fun uriOf(documentId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

    fun children(parentId: String = rootId): List<Entry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
        val out = ArrayList<Entry>()
        resolver.query(uri, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out += Entry(
                    c.getString(0), c.getString(1) ?: "", c.getString(2) == Document.MIME_TYPE_DIR,
                    if (c.isNull(3)) 0 else c.getLong(3), if (c.isNull(4)) 0 else c.getLong(4),
                )
            }
        }
        return out
    }

    fun findChild(parentId: String, name: String): Entry? = children(parentId).firstOrNull { it.name == name }

    /** Retourne l'id du sous-dossier "name" (insensible à la casse), créé si besoin. */
    fun ensureDir(parentId: String, name: String): String {
        children(parentId).firstOrNull { it.isDirectory && it.name.equals(name, ignoreCase = true) }
            ?.let { return it.documentId }
        val created = DocumentsContract.createDocument(resolver, uriOf(parentId), Document.MIME_TYPE_DIR, name)
            ?: error("Impossible de créer le dossier $name")
        return DocumentsContract.getDocumentId(created)
    }

    /** Découpe "Sony/PS2" en segments sûrs. */
    fun segments(path: String): List<String> =
        path.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." && it != ".." }.map(::sanitizeFileName)

    /** Id du dossier au chemin relatif [path] (insensible à la casse), ou null s'il n'existe pas. */
    fun findPath(path: String): String? {
        var id = rootId
        for (seg in segments(path)) {
            id = children(id).firstOrNull { it.isDirectory && it.name.equals(seg, ignoreCase = true) }?.documentId ?: return null
        }
        return id
    }

    /** Id du dossier au chemin relatif [path], créé (récursivement) si besoin. */
    fun ensurePath(path: String): String = segments(path).fold(rootId) { parent, seg -> ensureDir(parent, seg) }

    /** Noms des sous-dossiers de [path] (triés), ou vide si le chemin n'existe pas. */
    fun childDirs(path: String): List<String> {
        val id = findPath(path) ?: return emptyList()
        return children(id).filter { it.isDirectory && !it.name.startsWith(".") }.map { it.name }.sortedBy { it.lowercase(Locale.ROOT) }
    }

    /** Crée (ou remplace) un fichier et ouvre un flux d'écriture. Retourne (uri, flux). */
    fun createFile(parentId: String, name: String): Pair<Uri, OutputStream> {
        findChild(parentId, name)?.let { existing ->
            if (!existing.isDirectory) DocumentsContract.deleteDocument(resolver, uriOf(existing.documentId))
        }
        // MIME générique pour que le fournisseur n'ajoute pas d'extension.
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?.takeIf { ext in setOf("png", "jpg", "txt") } ?: "application/octet-stream"
        val uri = DocumentsContract.createDocument(resolver, uriOf(parentId), mime, name)
            ?: error("Impossible de créer $name")
        val stream = resolver.openOutputStream(uri, "w") ?: error("Écriture impossible : $name")
        return uri to stream
    }

    fun delete(documentId: String) {
        runCatching { DocumentsContract.deleteDocument(resolver, uriOf(documentId)) }
    }
}
