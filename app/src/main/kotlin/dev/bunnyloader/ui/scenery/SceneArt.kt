package dev.bunnyloader.ui.scenery

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class SceneArt(val scene: Scene, val layers: List<ImageBitmap>)

/** Null in a build without the art, which then keeps the plain gradient. */
internal suspend fun loadScene(assets: AssetManager, scene: Scene): SceneArt? = withContext(Dispatchers.IO) {
    runCatching {
        SceneArt(scene, scene.paces.indices.map { index ->
            val image = assets.open("scenery/${scene.folder}/$index.png").use(BitmapFactory::decodeStream)
            checkNotNull(image).asImageBitmap().apply { prepareToDraw() }
        })
    }.getOrNull()
}
