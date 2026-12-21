package dev.bunnyloader.game

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Docs

internal object TerrariaSaves {
    private const val AUTHORITY = GameInstall.PACKAGE + ".documents"
    private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION

    fun folders(context: Context): List<Uri> = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && it.uri.authority == AUTHORITY && Docs.isTreeUri(it.uri) }
        .map { it.uri }

    fun kind(tree: Uri) = SaveFiles.Kind.values().firstOrNull {
        Docs.getTreeDocumentId(tree).substringAfterLast(':').trim('/').substringAfterLast('/') == it.dir
    }

    fun initial(kind: SaveFiles.Kind): Uri? =
        if (android.os.Build.VERSION.SDK_INT >= 26) Docs.buildDocumentUri(AUTHORITY, "root:" + kind.dir) else null

    fun forget(context: Context, uri: Uri) {
        context.contentResolver.releasePersistableUriPermission(uri, READ)
    }

    class MapFolder(val parent: Uri, val id: String, val name: String) : Exception(name)

    private class Entry(val id: String, val name: String, val directory: Boolean)

    fun copy(context: Context, tree: Uri, extra: Uri? = null): List<Result<String?>>? {
        if (tree.authority != AUTHORITY || !Docs.isTreeUri(tree)) return null
        val resolver = context.contentResolver
        fun children(id: String, access: Uri = tree): List<Entry> {
            val uri = Docs.buildChildDocumentsUriUsingTree(access, id)
            val columns = arrayOf(Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_DISPLAY_NAME,
                Docs.Document.COLUMN_MIME_TYPE)
            return checkNotNull(resolver.query(uri, columns, null, null, null)).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(Entry(cursor.getString(0), cursor.getString(1),
                            cursor.getString(2) == Docs.Document.MIME_TYPE_DIR))
                    }
                }
            }
        }
        fun picked(file: Entry, access: Uri = tree) = SaveFiles.Picked(file.name) {
            resolver.openInputStream(Docs.buildDocumentUriUsingTree(access, file.id))
        }
        val granted = folders(context).toMutableList()
        if (extra != null && extra.authority == AUTHORITY && Docs.isTreeUri(extra)) granted.add(extra)
        val kind = kind(tree) ?: return null
        val files = children(Docs.getTreeDocumentId(tree))
        val dirs = files.filter { it.directory }.associateBy { it.name }
        val base = checkNotNull(context.getExternalFilesDir(null)?.parentFile)
        val results = mutableListOf<Result<String?>>()
        for (file in files) {
            if (file.directory || !file.name.endsWith(kind.ext, true)) continue
            results += runCatching {
                val maps = if (kind == SaveFiles.Kind.PLAYER) dirs[file.name.dropLast(kind.ext.length)] else null
                val access = granted.firstOrNull { Docs.getTreeDocumentId(it) == maps?.id } ?: tree
                try {
                    val extras = maps?.let { children(it.id, access) }.orEmpty()
                        .filter { !it.directory && it.name.endsWith(".map", true) }
                    val result = SaveFiles.copyFromGame(base, kind, picked(file), extras.map { picked(it, access) })
                    if (access != tree) runCatching { resolver.takePersistableUriPermission(access, READ) }
                    result
                } catch (e: SecurityException) {
                    if (maps != null && access == tree) throw MapFolder(tree, maps.id, maps.name)
                    throw e
                }
            }
        }
        if (results.none { it.exceptionOrNull() is SecurityException }) {
            runCatching { resolver.takePersistableUriPermission(tree, READ) }
        }
        return results
    }
}
