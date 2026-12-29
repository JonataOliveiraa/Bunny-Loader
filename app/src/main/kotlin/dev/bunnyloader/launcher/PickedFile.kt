package dev.bunnyloader.launcher

import android.net.Uri
import java.util.UUID

/** A file the user picked to import. */
internal class PickedFile(val uri: Uri, val name: String, val size: Long) {
    val id = UUID.randomUUID().toString()
}
