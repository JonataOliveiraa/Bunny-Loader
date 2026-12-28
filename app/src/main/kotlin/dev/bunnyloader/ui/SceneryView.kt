package dev.bunnyloader.ui

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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

private const val REVEAL_MILLIS = 450
private const val STILL_MILLIS = 60_000L

// the interface over it is light text on navy; multiplied, so that white clouds don't go gray
private val DayShade = Color(0xFF8A94B8)
private val CaveShade = lerp(Color.White, DayShade, 0.35f)
private const val DAY_MILLIS = 86_400_000L

// smoothstep
private val EdgeStops = arrayOf(0f to 0f, 0.25f to 0.156f, 0.5f to 0.5f, 0.75f to 0.844f, 1f to 1f)
    .map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }.toTypedArray()

private class Frame(val walked: Long, val scale: Int, val top: Int, val minute: Float, val millis: Long)

private class Star(val x: Float, val y: Float, val phase: Float)

private class SkyArt {
    val stars = Random(11).let { r -> List(90) { Star(r.nextFloat(), r.nextFloat() * 0.55f, r.nextFloat() * 6.28f) } }
    val moon: ImageBitmap by lazy {
        val side = MOON_RADIUS * 2 + 1
        Bitmap.createBitmap(moonPixels(moonAge(System.currentTimeMillis())), side, side, Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    }
}

private fun DrawScope.drawScene(art: SceneArt, frame: Frame, day: Daylight, sky: SkyArt) {
    val scene = art.scene
    val light = day.over(scene.painted)
    val outdoors = light.filter()
    val indoors = light.inside().filter()
    // the layer under each of these has the same thing without its light: they breathe
    val glow = day.night * (0.75f + 0.25f * sin((frame.millis % 9_000L) / 9_000f * 2f * PI.toFloat()))
    for (index in art.layers.indices) {
        val filter = if (index >= scene.inside) indoors else outdoors
        // the day seen through the mouth of the cave
        if (index == scene.inside && index > 0) drawShade(DayShade, day.night)
        when {
            index in scene.lights -> if (glow > 0f) drawLayer(art, index, frame, null, glow)
            index > 0 || scene.inside == 0 -> drawLayer(art, index, frame, filter)
            else -> {
                drawLayer(art, index, frame, null)
                drawSky(light)
                if (day.night > 0f && scene.painted != Painted.NIGHT) drawNight(frame, day.night, sky)
            }
        }
    }
    drawShade(if (scene.inside < art.layers.size) CaveShade else DayShade, day.night)
}

private fun DrawScope.drawShade(shade: Color, night: Float) {
    if (night < 1f) drawRect(lerp(shade, Color.White, night), blendMode = BlendMode.Modulate)
}

private fun DrawScope.drawSky(light: Daylight) {
    if (light.cover <= 0f) return
    drawRect(
        Brush.verticalGradient(listOf(light.top, light.bottom), startY = 0f, endY = size.height * 0.5f),
        alpha = light.cover,
    )
}

private fun DrawScope.drawLayer(art: SceneArt, index: Int, frame: Frame, filter: ColorFilter?, alpha: Float = 1f) {
    val target = IntSize(Scene.WIDTH * frame.scale, Scene.HEIGHT * frame.scale)
    var x = -Journey.offset(frame.walked, art.scene, index, frame.scale)
    while (x < size.width) {
        drawImage(
            art.layers[index], dstOffset = IntOffset(x, frame.top), dstSize = target,
            alpha = alpha, colorFilter = filter, filterQuality = FilterQuality.None,
        )
        x += target.width
    }
}

private fun DrawScope.drawNight(frame: Frame, night: Float, sky: SkyArt) {
    val seconds = frame.millis % 600_000L / 1000f
    val pixel = max(2, frame.scale).toFloat()
    for (star in sky.stars) {
        drawRect(
            Color.White, Offset(star.x * size.width, star.y * size.height), Size(pixel, pixel),
            alpha = night * (0.6f + 0.4f * sin(seconds * 1.1f + star.phase)),
        )
    }
    if (frame.minute in Daylight.SUNRISE..Daylight.SUNSET) return
    // up on the left at dusk, down on the right at dawn, behind the land
    val gone = (frame.minute - Daylight.SUNSET).mod(1440f) / (1440f - Daylight.SUNSET + Daylight.SUNRISE)
    val side = sky.moon.width * frame.scale
    val horizon = size.height * 0.40f
    drawImage(
        sky.moon,
        dstOffset = IntOffset(
            (size.width * (-0.08f + 1.16f * gone)).toInt() - side / 2,
            (horizon - sin(PI.toFloat() * gone) * horizon * 0.82f).toInt() - side / 2,
        ),
        dstSize = IntSize(side, side), filterQuality = FilterQuality.None,
    )
}

/** Null in a build without the art, which then keeps the plain gradient. */
private suspend fun loadScene(assets: AssetManager, scene: Scene): SceneArt? = withContext(Dispatchers.IO) {
    runCatching {
        SceneArt(scene, scene.paces.indices.map { index ->
            val image = assets.open("scenery/${scene.folder}/$index.png").use(BitmapFactory::decodeStream)
            checkNotNull(image).asImageBitmap().apply { prepareToDraw() }
        })
    }.getOrNull()
}

private fun movementAllowed(context: Context): Boolean {
    val animations = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return animations > 0f && context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
}

private fun localMillis(): Long {
    val now = System.currentTimeMillis()
    return now + TimeZone.getDefault().getOffset(now)
}
