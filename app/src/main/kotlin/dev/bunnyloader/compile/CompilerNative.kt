package dev.bunnyloader.compile

object CompilerNative {
    init {
        System.loadLibrary("blcompile")
    }

    external fun start(dotnetDir: String, libDir: String): String

    external fun build(entry: String, runtimeDir: String, references: String): ByteArray

    external fun effects(folder: String, strict: Boolean): ByteArray
}
