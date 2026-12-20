package dev.bunnyloader.game

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

internal object SaveExport {
    fun write(context: Context, kind: SaveFiles.Kind, name: String, document: Uri?): Uri {
        val root = checkNotNull(context.getExternalFilesDir(null)?.parentFile)
        val dir = File(root, kind.dir)
        val main = File(dir, name)
        require(main.name == name && name.endsWith(kind.ext) && main.canonicalFile.parentFile == dir.canonicalFile)
        val resolver = context.contentResolver
        fun writeTo(uri: Uri) {
            checkNotNull(resolver.openOutputStream(uri, "w")).use { SaveArchive.write(main, it) }
        }
        if (document != null) {
            writeTo(document)
            return document
        }
        check(Build.VERSION.SDK_INT >= 29)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "$name.zip")
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BunnyLoader/")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            writeTo(uri)
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
            return uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }
}
