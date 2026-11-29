package dev.bunnyloader.mods

import android.content.Context
import android.net.Uri
import android.util.Log
import dev.bunnyloader.ui.Prefs
import java.io.File
import java.util.UUID

/**
 * O "empacotar e instalar" que o BL Editor pede: o mesmo da tela Mod Sources,
 * sempre ligando o mod. Uma instalação por vez — o editor salva seguido, e
 * duas trocando a mesma pasta de pacote ao mesmo tempo se atropelariam.
 */
object EditorBridge {
    private const val TAG = "BunnyLoader"
    private val lock = Any()

    fun locations(context: Context): List<Pair<Uri, String>> = sources(context).editorLocations()

    fun install(context: Context, project: String, location: String = ""): ModManifest = synchronized(lock) {
        val builds = File(context.cacheDir, "ModBuilds").apply { mkdirs() }
        val output = File(builds, "editor-${UUID.randomUUID()}.bl")
        try {
            val manifest = sources(context).buildFolder(location, project, output)
            val repo = ModRepository(context)
            repo.import(output).getOrThrow()
            repo.setEnabled(manifest.uid, true)
            Log.i(TAG, "Editor: installed ${manifest.id} ${manifest.version}")
            manifest
        } finally {
            output.delete()
        }
    }

    private fun sources(context: Context): SourceLocations {
        val local = ModSources(File(context.getExternalFilesDir(null) ?: context.filesDir, "ModSources"))
        return SourceLocations(context.applicationContext, local).apply { trees = Prefs(context).sourceTrees }
    }
}
