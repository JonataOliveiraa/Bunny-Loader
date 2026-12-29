package dev.bunnyloader.ui.pictures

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import dev.bunnyloader.media.MediaDispatcher
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.withContext

@RequiresApi(Build.VERSION_CODES.P)
@Composable
internal fun rememberLongGif(path: String): AnimatedImageDrawable? {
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
internal fun LongGif(gif: AnimatedImageDrawable, paused: Boolean, modifier: Modifier, fit: PictureFit) {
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
