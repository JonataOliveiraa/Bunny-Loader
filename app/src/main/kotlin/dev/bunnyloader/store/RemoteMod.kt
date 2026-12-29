package dev.bunnyloader.store

import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModManifest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.serialization.Serializable

const val NEW_MOD_MS = 7L * 24 * 60 * 60 * 1000

@Serializable
data class RemoteMod(
    val uid: String,
    val version: String = "",
    val download: RemoteDownload,
    val files: List<String> = emptyList(),
    val manifest: ModManifest? = null,
    val publishedAt: String? = null,
) {
    fun isNew(now: Long): Boolean {
        val at = publishedMillis ?: return false
        return now - at in 0 until NEW_MOD_MS
    }

    // lazy: parse once; Newest sort reads it per compare
    val publishedMillis: Long? by lazy {
        publishedAt?.let { text ->
            runCatching {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                    .apply { timeZone = TimeZone.getTimeZone("UTC") }
                    .parse(text)?.time
            }.getOrNull()
        }
    }

    val iconFile: String get() = Catalog.ICONS.firstOrNull { it in files } ?: Catalog.ICON

    val bannerFile: String get() = Catalog.BANNERS.firstOrNull { it in files } ?: Catalog.BANNER
}
