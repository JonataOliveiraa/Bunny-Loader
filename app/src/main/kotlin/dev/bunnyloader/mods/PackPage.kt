package dev.bunnyloader.mods

import kotlinx.serialization.Serializable

@Serializable
data class PackPage(
    val title: String,
    val file: String,
)
