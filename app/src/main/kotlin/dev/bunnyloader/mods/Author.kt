package dev.bunnyloader.mods

import kotlinx.serialization.Serializable

@Serializable
data class Author(
    val name: String,
    val role: String = "",
    val avatar: String = "",
    val color: String = "",
    val link: String = "",
)
