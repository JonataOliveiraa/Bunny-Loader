package dev.bunnyloader.work

import dev.bunnyloader.localization.tr

internal sealed interface PackageDownload {
    data object Waiting : PackageDownload
    data class Downloading(val progress: Float) : PackageDownload
    data object Installing : PackageDownload
    data class Finished(val message: String, val ok: Boolean) : PackageDownload
}

internal val PackageDownload?.running: Boolean get() = this != null && this !is PackageDownload.Finished

internal fun PackageDownload.label(): String = when {
    this is PackageDownload.Finished -> message
    this == PackageDownload.Waiting -> tr("DownloadWaiting")
    this is PackageDownload.Downloading && progress < 1f -> tr("DownloadingPercent", (progress * 100).toInt())
    // all here: now the files are put together
    else -> tr("Importing")
}
