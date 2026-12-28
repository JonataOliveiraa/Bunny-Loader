package dev.bunnyloader.steam

import java.io.File
import java.io.IOException

internal object SteamWorkshop {
    const val TERRARIA_APP_ID = 105600L
    const val MAX_DOWNLOAD_BYTES = 512L shl 20

class SteamException(message: String) : IOException(message)

data class Listing(
    val id: String,
    val title: String,
    val previewUrl: String,
    val fileSize: Long,
    val subscriptions: Long,
    val tags: List<String>,
    val description: String = "",
    val author: String = "",
    val updatedSeconds: Long = 0,
)

enum class Sort(val steamName: String, val label: String) {
    TREND("trend", "SortTrending"),
    POPULAR("totaluniquesubscribers", "SortMostDownloaded"),
    NEWEST("mostrecent", "SortNewest"),
}

data class Search(
    val text: String = "",
    val tags: Set<SteamTag> = emptySet(),
    val sort: Sort = Sort.TREND,
)

data class Page(val items: List<Listing>, val total: Int?, val last: Boolean)

data class Item(
    val id: String,
    val title: String,
    val fileUrl: String,
    val fileSize: Long,
    val fileName: String,
        val manifestId: Long = 0,
        val previewUrl: String = "",
)

    fun browse(search: Search, page: Int): Page =
        SteamWorkshopBrowse.browse(search, page)

    fun downloadPreview(url: String): ByteArray? =
        SteamWorkshopBrowse.downloadPreview(url)

    fun fetchItem(id: String): Item = SteamWorkshopDetails.fetch(id)

    fun download(item: Item, dest: File, onProgress: (Float) -> Unit = {}) =
        SteamWorkshopDownload.download(item, dest, onProgress)
}
