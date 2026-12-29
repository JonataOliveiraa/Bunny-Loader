package dev.bunnyloader.store

import kotlinx.serialization.Serializable

@Serializable
data class RemoteFeatured(
    val format: Int = 1,
    val mods: List<String> = emptyList(),
)
