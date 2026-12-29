package dev.bunnyloader.store

sealed interface RemoteStatus {
    data object Idle : RemoteStatus
    data object Loading : RemoteStatus
    data object Ready : RemoteStatus
    data class Failed(val message: String) : RemoteStatus
}
