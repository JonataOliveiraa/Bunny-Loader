package dev.bunnyloader.store

import kotlinx.serialization.Serializable

@Serializable
data class RemoteDownload(
    val url: String,
    val sha256: String,
    val size: Long = 0,
)
