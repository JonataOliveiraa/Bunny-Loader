package dev.bunnyloader.store

import kotlinx.serialization.Serializable

@Serializable
data class RemotePopular(
    val format: Int = 1,
    val updatedAt: String? = null,
    val mods: List<PopularMod> = emptyList(),
)
