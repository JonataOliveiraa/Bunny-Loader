package dev.bunnyloader.ui.pictures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Catalog
import kotlinx.coroutines.withContext

@Composable
fun rememberPackagePicture(catalog: Catalog, path: String?, version: String = ""): IconAnimation? {
    val picture by produceState<IconAnimation?>(null, catalog, path, version) {
        value = null
        if (path != null) value = withContext(MediaDispatcher) { catalog.loadPicture(path) }
    }
    return picture
}
