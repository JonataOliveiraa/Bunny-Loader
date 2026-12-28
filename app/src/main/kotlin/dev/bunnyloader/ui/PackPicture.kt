package dev.bunnyloader.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

sealed interface PictureFit {
    data object Crop : PictureFit
    data object Fit : PictureFit
    data object Fill : PictureFit
    data class Tile(val pixel: Float) : PictureFit
}

@Composable
fun rememberPackagePicture(catalog: Catalog, path: String?, version: String = ""): IconAnimation? {
    val picture by produceState<IconAnimation?>(null, catalog, path, version) {
        value = null
        if (path != null) value = withContext(MediaDispatcher) { catalog.loadPicture(path) }
    }
    return picture
}

@Composable
fun PictureFrames(
    picture: IconAnimation,
    modifier: Modifier,
    fit: PictureFit = PictureFit.Fill,
    filter: FilterQuality = FilterQuality.None,
    whole: Boolean = true,
) {
    var frame by remember(picture) { mutableIntStateOf(0) }
    val isPaused = LocalAnimationsPaused.current
    val paused by remember(isPaused) { derivedStateOf { isPaused() } }
    if (whole && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && picture.source?.startsWith("/") == true) {
        val gif = rememberLongGif(picture.source)
        if (gif != null) {
            LongGif(gif, paused, modifier, fit)
            return
        }
    }
    if (picture.frames.size > 1) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(picture, lifecycle, paused) {
            if (paused) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(picture.delaysMs[frame].toLong())
                    frame = (frame + 1) % picture.frames.size
                }
            }
        }
    }
    Spacer(modifier.drawBehind { drawPicture(picture.frames[frame], fit, filter) })
}

@RequiresApi(Build.VERSION_CODES.P)
@Composable
private fun rememberLongGif(path: String): AnimatedImageDrawable? {
    val gif by produceState<AnimatedImageDrawable?>(null, path) {
        value = null
        value = withContext(MediaDispatcher) {
            runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(File(path))) as? AnimatedImageDrawable }
                .getOrNull()
        }
    }
    return gif
}

// the system decodes one frame at a time and draws the next by itself
@RequiresApi(Build.VERSION_CODES.P)
@Composable
private fun LongGif(gif: AnimatedImageDrawable, paused: Boolean, modifier: Modifier, fit: PictureFit) {
    var redraw by remember(gif) { mutableIntStateOf(0) }
    var seen by remember(gif) { mutableStateOf(false) }
    val view = LocalView.current
    DisposableEffect(gif) {
        val handler = Handler(Looper.getMainLooper())
        gif.setBounds(0, 0, gif.intrinsicWidth, gif.intrinsicHeight)
        gif.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        gif.callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) { redraw++ }
            override fun scheduleDrawable(who: Drawable, what: Runnable, at: Long) { handler.postAtTime(what, who, at) }
            override fun unscheduleDrawable(who: Drawable, what: Runnable) = handler.removeCallbacks(what, who)
        }
        onDispose {
            gif.stop()
            gif.callback = null
        }
    }
    LaunchedEffect(gif, paused, seen) { if (seen && !paused) gif.start() else gif.stop() }
    Spacer(
        modifier.onGloballyPositioned {
            val area = it.boundsInWindow()
            seen = area.height > 0f && area.width > 0f && area.top < view.height
        }.drawBehind {
            redraw
            val byWidth = size.width / gif.intrinsicWidth
            val byHeight = size.height / gif.intrinsicHeight
            val (sx, sy) = when (fit) {
                PictureFit.Fill -> byWidth to byHeight
                PictureFit.Crop -> max(byWidth, byHeight).let { it to it }
                else -> min(byWidth, byHeight).let { it to it }
            }
            clipRect {
                withTransform({
                    translate((size.width - gif.intrinsicWidth * sx) / 2, (size.height - gif.intrinsicHeight * sy) / 2)
                    scale(sx, sy, Offset.Zero)
                }) { gif.draw(drawContext.canvas.nativeCanvas) }
            }
        },
    )
}

private fun DrawScope.drawPicture(image: ImageBitmap, fit: PictureFit, filter: FilterQuality) {
    if (size.width <= 0f || size.height <= 0f) return
    val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
    when (fit) {
        PictureFit.Fill -> drawImage(image, dstSize = dst, filterQuality = filter)
        PictureFit.Crop -> {
            val scale = max(size.width / image.width, size.height / image.height)
            val sw = (size.width / scale).roundToInt().coerceIn(1, image.width)
            val sh = (size.height / scale).roundToInt().coerceIn(1, image.height)
            drawImage(
                image,
                srcOffset = IntOffset((image.width - sw) / 2, (image.height - sh) / 2),
                srcSize = IntSize(sw, sh),
                dstSize = dst,
                filterQuality = filter,
            )
        }
        PictureFit.Fit -> {
            val scale = min(size.width / image.width, size.height / image.height)
            val w = (image.width * scale).roundToInt()
            val h = (image.height * scale).roundToInt()
            drawImage(
                image,
                dstOffset = IntOffset((dst.width - w) / 2, (dst.height - h) / 2),
                dstSize = IntSize(w, h),
                filterQuality = filter,
            )
        }
        is PictureFit.Tile -> {
            val w = (image.width * fit.pixel).roundToInt().coerceAtLeast(1)
            val h = (image.height * fit.pixel).roundToInt().coerceAtLeast(1)
            clipRect {
                for (y in 0 until ceil(size.height / h).toInt()) {
                    for (x in 0 until ceil(size.width / w).toInt()) {
                        drawImage(image, dstOffset = IntOffset(x * w, y * h), dstSize = IntSize(w, h),
                            filterQuality = filter)
                    }
                }
            }
        }
    }
}
