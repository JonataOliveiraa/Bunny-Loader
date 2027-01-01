package dev.bunnyloader.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.compareVersions
import dev.bunnyloader.store.RemoteStatus
import dev.bunnyloader.store.UpdateNotice
import dev.bunnyloader.store.dueModUpdates
import dev.bunnyloader.ui.text.TerrariaTags

/** Newer versions of the installed mods, and the notice that offers them. */
class ModUpdates(context: Context, private val library: PackageLibrary, private val online: OnlineCatalog) {
    private val prefs = context.getSharedPreferences("mod_update_notices", Context.MODE_PRIVATE)
    private var announced = prefs.all.mapNotNull { (uid, value) ->
        (value as? String)?.let { uid to UpdateNotice(it, prefs.getLong(uid + SHOWN_AT, 0L)) }
    }.toMap()

    /** On the notice now; empty = no notice. */
    var offered by mutableStateOf(emptyList<Catalog.Entry>())
        private set

    fun available(uid: String): Catalog.Entry? {
        val local = library.versions[uid] ?: return null
        return online.find(uid)?.takeIf { compareVersions(it.manifest.version, local) > 0 }
    }

    /** The version of [entry], or a newer one, is installed. */
    fun isUpdated(entry: Catalog.Entry): Boolean =
        library.versions[entry.uid]?.let { compareVersions(it, entry.manifest.version) >= 0 } == true

    fun onLibraryScanned() {
        offered = offered.filter { it.uid in library.versions }
        if (online.status == RemoteStatus.Ready || online.status is RemoteStatus.Failed) offer()
    }

    fun offer() {
        if (offered.isNotEmpty()) return
        val due = dueModUpdates(library.versions,
            online.entries.associate { it.uid to it.manifest.version }, announced, System.currentTimeMillis())
        offered = online.entries.filter { it.uid in due }
            .sortedBy { TerrariaTags.plain(it.manifest.nameFor(UiLocalization.language)).lowercase() }
    }

    fun markShown() {
        val shown = offered.filterNot(::isUpdated)
        if (shown.isEmpty()) return
        val now = System.currentTimeMillis()
        prefs.edit().apply {
            for (entry in shown) {
                putString(entry.uid, entry.manifest.version)
                putLong(entry.uid + SHOWN_AT, now)
            }
        }.apply()
        announced = announced + shown.associate { it.uid to UpdateNotice(it.manifest.version, now) }
    }

    fun dismiss() {
        offered = emptyList()
    }

    private companion object {
        const val SHOWN_AT = "@shownAt"
    }
}
