package dev.bunnyloader.mods

import kotlinx.serialization.Serializable

@Serializable
data class PackLink(
    val title: String,
    val url: String,
)
