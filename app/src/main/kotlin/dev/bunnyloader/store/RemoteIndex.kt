package dev.bunnyloader.store

import kotlinx.serialization.Serializable

@Serializable
data class RemoteIndex(
    val format: Int = 1,
    val mods: List<RemoteMod> = emptyList(),
    val featured: List<String> = emptyList(),
)
