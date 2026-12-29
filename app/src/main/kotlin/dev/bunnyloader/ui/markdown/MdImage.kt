package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import kotlin.math.floor
import kotlinx.coroutines.withContext

@Composable
internal fun MdImage(block: MdBlock.Image, ctx: MdContext, modifier: Modifier = Modifier.fillMaxWidth()) {
    val picture = produceState<IconAnimation?>(null, block.src, ctx) {
        value = withContext(MediaDispatcher) { ctx.image(block.src) }
    }.value
    if (picture == null) {
        if (block.alt.isNotEmpty()) MdText("[${TerrariaTags.plain(block.alt)}]", ctx, color = Bl.TextMuted, modifier = modifier)
        return
    }
    val first = picture.frames.first()
    val density = LocalDensity.current
    val horizontal = when (block.attrs.align ?: if (LocalMdCenter.current) "center" else "left") {
        "center" -> Alignment.CenterHorizontally
        "right" -> Alignment.End
        else -> Alignment.Start
    }
    BoxWithConstraints(modifier) {
        val maxPx = with(density) { (maxWidth - 4.dp).toPx() }.coerceAtLeast(1f)
        fun px(length: ImageLength) =
            if (length.percent) maxPx * length.value / 100f else with(density) { length.value.dp.toPx() }
        val ratio = first.height.toFloat() / first.width.coerceAtLeast(1)
        val attrs = block.attrs
        var wPx: Float
        var hPx: Float
        when {
            attrs.width != null && attrs.height != null -> { wPx = px(attrs.width); hPx = px(attrs.height) }
            attrs.width != null -> { wPx = px(attrs.width); hPx = wPx * ratio }
            attrs.height != null -> { hPx = px(attrs.height); wPx = hPx / ratio }
            else -> {
                val scale = (maxPx / first.width).let { if (it >= 1f) floor(it).coerceAtMost(4f) else it }
                wPx = first.width * scale
                hPx = first.height * scale
            }
        }
        if (wPx > maxPx) { hPx *= maxPx / wPx; wPx = maxPx }
        val w = with(density) { wPx.toDp() }
        val h = with(density) { hPx.toDp() }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = horizontal) {
            PictureFrames(picture, Modifier.size(w + 4.dp, h + 4.dp).framePanel().padding(2.dp),
                filter = if (wPx >= first.width) FilterQuality.None else FilterQuality.Medium)
            if (block.alt.isNotEmpty()) {
                PixelText(block.alt, size = Ts.Tiny, color = Bl.TextMuted,
                    modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
internal fun FloatingImage(image: MdBlock.Image, beside: MdBlock, ctx: MdContext) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val full = maxWidth
        val asked = image.attrs.width?.let { if (it.percent) full * (it.value / 100f) else it.value.dp + 4.dp }
        val cell = (asked ?: full * 0.4f).coerceAtMost(full * 0.6f)
        val inner = if (image.attrs.width == null && image.attrs.height != null) image
            else image.copy(attrs = image.attrs.copy(width = ImageLength(100f, percent = true), align = null))
        val left = image.attrs.float == "left"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (left) MdImage(inner, ctx, Modifier.width(cell))
            Box(Modifier.weight(1f)) { MdBlockView(beside, ctx) }
            if (!left) MdImage(inner, ctx, Modifier.width(cell))
        }
    }
}
