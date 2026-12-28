package dev.bunnyloader.sources

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import dev.bunnyloader.EditorBridgeActivity

object EditorLauncher {
    const val ACTION_OPEN_PROJECT = "com.bunnyloader.editor.action.OPEN_PROJECT"
    const val META_LOADER = "dev.bunnyloader.editor.LOADER"

    fun find(context: Context): ComponentName? {
        val manager = context.packageManager
        @Suppress("DEPRECATION")
        val handlers = manager.queryIntentActivities(Intent(ACTION_OPEN_PROJECT), PackageManager.GET_META_DATA)
        return handlers.map { it.activityInfo }.firstOrNull { info ->
            info.metaData?.getString(META_LOADER) == context.packageName &&
                manager.checkSignatures(context.packageName, info.packageName) == PackageManager.SIGNATURE_MATCH
        }?.let { ComponentName(it.packageName, it.name) }
    }

    fun open(context: Context, tree: Uri, project: String): Boolean {
        val editor = find(context) ?: return false
        val intent = Intent(ACTION_OPEN_PROJECT)
            .setComponent(editor)
            .putExtra(EditorBridgeActivity.EXTRA_LOCATION, tree.toString())
            .putExtra(EditorBridgeActivity.EXTRA_PROJECT, project)
            .addFlags(EditorBridgeActivity.GRANT_TREE or Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.clipData = ClipData.newRawUri("ModSources", tree)
        context.startActivity(intent)
        return true
    }
}
