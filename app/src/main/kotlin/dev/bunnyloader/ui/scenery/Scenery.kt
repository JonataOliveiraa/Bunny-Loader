package dev.bunnyloader.ui.scenery

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.bunnyloader.ui.theme.Bl
import java.util.TimeZone
import kotlinx.coroutines.delay

private const val REVEAL_MILLIS = 450
private const val STILL_MILLIS = 60_000L

/** The moving background, see [Journey]. The bottom [covered] is behind the tab bar. */
@Composable
internal fun Scenery(covered: Dp, modifier: Modifier = Modifier, localMillis: () -> Long = ::localMillis) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val journey = remember { Journey() }
    val reveal = remember { Animatable(0f) }
    val sky = remember { SkyArt() }
    val coveredPx = with(LocalDensity.current) { covered.toPx() }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // away until now: straight to the place of this hour
            val scene = Scene.at(localMillis() / 60_000)
            journey.next?.takeIf { it.scene == scene }?.let(journey::show)
            if (journey.here?.scene != scene) {
                journey.clear()
                reveal.snapTo(0f)
                journey.show(loadScene(context.assets, scene) ?: return@repeatOnLifecycle)
            }
            // the light of now, not of when it left the screen
            journey.step()
            reveal.animateTo(1f, tween(REVEAL_MILLIS))
            val moving = movementAllowed(context)
            while (true) {
                delay(if (moving) journey.stepMillis else STILL_MILLIS)
                withFrameNanos { journey.step() }
                if (!moving || journey.next != null) continue
                val wanted = Scene.at(localMillis() / 60_000)
                if (wanted != journey.here?.scene) {
                    journey.headFor(loadScene(context.assets, wanted) ?: return@repeatOnLifecycle)
                }
            }
        }
    }

    // own layer: a step redraws this canvas and not the screen over it
    Canvas(modifier.graphicsLayer { alpha = reveal.value }.onSizeChanged {
        journey.width = it.width
        journey.scale = Scene.scaleFor(it.height - coveredPx)
    }) {
        val here = journey.here ?: return@Canvas
        val millis = localMillis()
        val minute = millis.mod(DAY_MILLIS) / 60_000f
        val day = Daylight.at(minute)
        val scale = Scene.scaleFor(size.height - coveredPx)
        val frame = Frame(journey.walked, scale, (size.height - coveredPx).toInt() - Scene.HEIGHT * scale, minute, millis)

        drawScene(here, frame, day, sky)
        journey.next?.let { next ->
            drawIntoCanvas { it.saveLayer(size.toRect(), Paint()) }
            drawScene(next, frame, day, sky)
            drawRect(
                Brush.horizontalGradient(*EdgeStops, startX = journey.edge, endX = journey.edge + journey.edgeWidth),
                blendMode = BlendMode.DstIn,
            )
            drawIntoCanvas { it.restore() }
        }

        drawRect(Bl.BackdropTop, alpha = 0.16f)
    }
}

private fun movementAllowed(context: Context): Boolean {
    val animations = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return animations > 0f && context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
}

private fun localMillis(): Long {
    val now = System.currentTimeMillis()
    return now + TimeZone.getDefault().getOffset(now)
}
