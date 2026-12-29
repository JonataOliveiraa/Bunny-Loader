package dev.bunnyloader.store

import kotlinx.serialization.Serializable

@Serializable
data class RemoteStats(
    val format: Int = 1,
    val updatedAt: String? = null,
    val downloads: Map<String, Long> = emptyMap(),
)
