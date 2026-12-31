package dev.bunnyloader.nativebridge

class NativeConfig(
    @JvmField val gameLibDir: String,
    @JvmField val modsDir: String,
    @JvmField val enabledMods: Array<String>,
    @JvmField val logPath: String,
    @JvmField val cmdPath: String,
    @JvmField val showErrors: Boolean,
    @JvmField val modMenu: Boolean,
    @JvmField val verboseLog: Boolean,
    @JvmField val gameVersion: Long,
    @JvmField val fastBoot: Boolean,
    @JvmField val quickPlayer: String,
    @JvmField val quickWorld: String,
    @JvmField val joinAddress: String = "",
    @JvmField val joinPort: Int = 0,
    @JvmField val joinPassword: String = "",
    @JvmField val joinPlayer: String = "",
    @JvmField val dotnetDir: String = "",
    @JvmField val gameTexts: String = "",
)

object NativeBridge {
    @Volatile private var loaded = false

    fun ensureLoaded(): Boolean {
        if (loaded) return true
        return try {
            System.loadLibrary("bunny")
            loaded = true
            true
        } catch (t: Throwable) {
            false
        }
    }

    external fun init(config: NativeConfig): Boolean
    external fun lastError(): String
    external fun setDisplayRotation(rotation: Int)
}
