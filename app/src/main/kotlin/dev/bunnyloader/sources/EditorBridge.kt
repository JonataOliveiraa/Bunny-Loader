package dev.bunnyloader.sources

import android.content.Context
import android.net.Uri
import android.util.Log
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.mods.PackageInstaller
import dev.bunnyloader.util.Prefs
import java.io.File
import java.util.UUID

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
            PackageInstaller(context, repo).import(output).getOrThrow()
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
