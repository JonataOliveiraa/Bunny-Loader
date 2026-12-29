package dev.bunnyloader.store

import kotlinx.serialization.Serializable

@Serializable
data class PopularMod(
    val uid: String,
    val downloads: Long = 0,
)
