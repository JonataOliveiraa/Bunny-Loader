package dev.bunnyloader.ui.pictures

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import dev.bunnyloader.mods.Catalog
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val MAX_ZOOM = 6f
private const val DOUBLE_TAP_ZOOM = 2.5f

@Composable
internal fun ZoomablePicture(
    catalog: Catalog,
    path: String,
    version: String,
    active: Boolean,
    onZoomChange: (Boolean) -> Unit,
    onTapOutside: () -> Unit,
) {
    val picture = rememberViewerPicture(catalog, path, version)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val first = picture?.frames?.first()
        if (picture == null || first == null) return@BoxWithConstraints
        val fit = min(boxW / first.width, boxH / first.height)
        val fittedW = first.width * fit
        val fittedH = first.height * fit

        fun clamp(o: Offset, s: Float) = Offset(
            o.x.coerceIn(-max(0f, (fittedW * s - boxW) / 2), max(0f, (fittedW * s - boxW) / 2)),
            o.y.coerceIn(-max(0f, (fittedH * s - boxH) / 2), max(0f, (fittedH * s - boxH) / 2)),
        )

        fun apply(newScale: Float, newOffset: Offset) {
            val wasZoomed = scale > 1f
            scale = newScale
            offset = clamp(newOffset, newScale)
            if (wasZoomed != scale > 1f) onZoomChange(scale > 1f)
        }

        val center = Offset(boxW / 2, boxH / 2)
        val gestures = Modifier
            .pointerInput(fittedW, fittedH) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        if (scale > 1f) {
                            apply(1f, Offset.Zero)
                        } else {
                            val q = tap - center
                            apply(DOUBLE_TAP_ZOOM, q * (1 - DOUBLE_TAP_ZOOM))
                        }
                    },
                    onTap = { tap ->
                        val q = tap - center - offset
                        val outside = abs(q.x) > fittedW * scale / 2 ||
                            abs(q.y) > fittedH * scale / 2
                        if (outside) onTapOutside()
                    },
                )
            }
            .pointerInput(fittedW, fittedH) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val q = event.calculateCentroid(useCurrent = true)
                                .takeIf { it != Offset.Unspecified }?.minus(center) ?: Offset.Zero
                            val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                            val z = newScale / scale
                            apply(newScale, offset * z + q * (1 - z) + pan)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }

        val shownPerPixel = fit * scale
        val filter = if (shownPerPixel >= 1f) FilterQuality.None else FilterQuality.Medium
        Box(Modifier.fillMaxSize().then(gestures), contentAlignment = Alignment.Center) {
            PictureFrames(
                picture,
                Modifier.size(with(density) { fittedW.toDp() }, with(density) { fittedH.toDp() })
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                PictureFit.Fill, filter,
            )
        }
    }
}
