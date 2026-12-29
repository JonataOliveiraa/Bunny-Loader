package dev.bunnyloader.work

/** One package on its way in, wherever it comes from. Made anew for each download. */
internal interface PackageSource {
    val id: String
    val title: String

    /** Bytes; 0 or less = unknown. */
    val size: Long

    /** Blocking; [onProgress] throws once cancelled. */
    fun fetch(onProgress: (Float) -> Unit)

    /** [onAsk] = it now waits for the user. Returns the message to show, null if the user gave up. */
    suspend fun install(onAsk: () -> Unit): String?

    /** Drops what [fetch] left on disk. */
    fun discard()
}
