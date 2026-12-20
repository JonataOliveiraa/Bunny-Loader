package dev.bunnyloader.game

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Docs

internal object TerrariaSaves {
    private const val AUTHORITY = GameInstall.PACKAGE + ".documents"
    private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION

    fun folder(context: Context): Uri? = context.contentResolver.persistedUriPermissions
        .firstOrNull { it.isReadPermission && it.uri.authority == AUTHORITY && Docs.isTreeUri(it.uri) }?.uri

    fun forget(context: Context, uri: Uri) {
        context.contentResolver.releasePersistableUriPermission(uri, READ)
    }

    private class Entry(val id: String, val name: String, val directory: Boolean)

    fun copy(context: Context, tree: Uri): List<Result<String?>>? {
        if (tree.authority != AUTHORITY || !Docs.isTreeUri(tree)) return null
        val resolver = context.contentResolver
        fun children(id: String): List<Entry> {
            val uri = Docs.buildChildDocumentsUriUsingTree(tree, id)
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
        fun picked(file: Entry) = SaveFiles.Picked(file.name) {
            resolver.openInputStream(Docs.buildDocumentUriUsingTree(tree, file.id))
        }
        val root = children(Docs.getTreeDocumentId(tree))
        val folders = root.filter { it.directory }.associateBy { it.name }
        if (SaveFiles.Kind.values().none { it.dir in folders }) return emptyList()
        runCatching { resolver.takePersistableUriPermission(tree, READ) }
        val base = checkNotNull(context.getExternalFilesDir(null)?.parentFile)
        val results = mutableListOf<Result<String?>>()
        for (kind in SaveFiles.Kind.values()) {
            val folder = folders[kind.dir] ?: continue
            val files = children(folder.id)
            val dirs = files.filter { it.directory }.associateBy { it.name }
            for (file in files) {
                if (file.directory || !file.name.endsWith(kind.ext, true)) continue
                results += runCatching {
                    val maps = if (kind == SaveFiles.Kind.PLAYER) dirs[file.name.dropLast(kind.ext.length)] else null
                    val extras = maps?.let { children(it.id) }.orEmpty()
                        .filter { !it.directory && it.name.endsWith(".map", true) }
                    SaveFiles.copyFromGame(base, kind, picked(file), extras.map(::picked))
                }
            }
        }
        return results
    }
}
