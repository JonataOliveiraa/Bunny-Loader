package dev.bunnyloader.launcher

import android.content.Context
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.mods.PackageInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the parts of the launcher share. */
class LauncherCore(val context: Context) {
    val scope = MainScope()
    val catalog = Catalog(context)
    val repo by lazy { ModRepository(context) }
    val installer by lazy { PackageInstaller(context, repo) }
    private val lock = Mutex()

    /** Off the main thread, one change to the installed packages at a time. */
    suspend fun <T> exclusive(operation: () -> T): T =
        lock.withLock { withContext(Dispatchers.IO) { operation() } }
}
