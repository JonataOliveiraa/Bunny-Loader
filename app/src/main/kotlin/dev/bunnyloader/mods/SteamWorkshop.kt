package dev.bunnyloader.mods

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
)

data class Item(
    val id: String,
    val title: String,
    val fileUrl: String,
    val fileSize: Long,
    val fileName: String,
        val manifestId: Long = 0,
        val previewUrl: String = "",
)

    fun parseId(input: String): String = SteamWorkshopIds.parse(input)

    fun browse(query: String, page: Int): List<Listing> =
        SteamWorkshopBrowse.browse(query, page)

    internal fun parseBrowseIds(html: String): List<String> =
        SteamWorkshopBrowse.parseBrowseIds(html)

    internal fun parseListings(text: String, requested: Set<String>): List<Listing> =
        SteamWorkshopBrowse.parseListings(text, requested)

    internal fun checkedPreviewUrl(raw: String): String =
        SteamWorkshopBrowse.checkedPreviewUrl(raw)

    fun downloadPreview(url: String): ByteArray? =
        SteamWorkshopBrowse.downloadPreview(url)

    fun fetchItem(id: String): Item = SteamWorkshopDetails.fetch(id)

    fun parseDetails(text: String, requestedId: String): Item =
        SteamWorkshopDetails.parse(text, requestedId)

    fun checkedFileUrl(raw: String): String =
        SteamWorkshopDetails.checkedFileUrl(raw)

    fun download(item: Item, dest: File, onProgress: (Float) -> Unit = {}) =
        SteamWorkshopDownload.download(item, dest, onProgress)
}
