package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.PixelFont
import dev.bunnyloader.ui.theme.Ts
import kotlinx.coroutines.withContext

private val MD_OUTLINE = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)

@Composable
fun MdText(
    source: String,
    ctx: MdContext,
    modifier: Modifier = Modifier,
    size: Int = Ts.Body,
    color: Color = ctx.style.text,
) {
    val nodes = remember(source) { MdInlineParser.parse(source) }
    val slots = remember(nodes) {
        buildMap {
            fun walk(list: List<MdInline>) {
                for (n in list) when (n) {
                    is MdInline.Picture -> putIfAbsent(n.slot, n)
                    is MdInline.Bold -> walk(n.children)
                    is MdInline.Italic -> walk(n.children)
                    is MdInline.Strike -> walk(n.children)
                    is MdInline.Mark -> walk(n.children)
                    is MdInline.Link -> walk(n.children)
                    is MdInline.Tint -> walk(n.children)
                    is MdInline.Gradient -> walk(n.children)
                    else -> Unit
                }
            }
            walk(nodes)
        }
    }
    val pictures = if (slots.isEmpty()) emptyMap() else {
        produceState<Map<String, IconAnimation>>(emptyMap(), slots, ctx) {
            value = withContext(MediaDispatcher) {
                buildMap {
                    for (key in slots.values.map { it.key }.distinct()) {
                        val picture = if (key.startsWith("img:")) ctx.image(key.removePrefix("img:"))
                        else key.split(':').let { (_, kind, id) -> ctx.sprite(kind[0], id.toInt()) }
                            ?.let { IconAnimation(listOf(it), intArrayOf(0)) }
                        if (picture != null) put(key, picture)
                    }
                }
            }
        }.value
    }
    val st = ctx.style
    val painted = remember(nodes, pictures, color, st, ctx) { render(nodes, pictures, st, color, true, ctx) }
    val outline = remember(nodes, pictures, color, st, ctx) { render(nodes, pictures, st, color, false, ctx) }
    val density = LocalDensity.current
    val inline = remember(slots, pictures, density) { inlineContent(slots, pictures, density, draw = true) }
    val inlineBlank = remember(slots, pictures, density) { inlineContent(slots, pictures, density, draw = false) }
    val align = if (LocalMdCenter.current) TextAlign.Center else TextAlign.Start
    val fill = if (LocalMdCenter.current) Modifier.fillMaxWidth() else Modifier

    Box(modifier.then(fill)) {
        Text(outline, color = Bl.Ink, fontFamily = PixelFont, fontSize = size.sp,
            inlineContent = inlineBlank, textAlign = align,
            modifier = fill.drawWithContent {
                for ((dx, dy) in MD_OUTLINE) {
                    translate(dx.dp.toPx(), dy.dp.toPx()) { this@drawWithContent.drawContent() }
                }
            })
        Text(painted, color = color, fontFamily = PixelFont, fontSize = size.sp,
            inlineContent = inline, textAlign = align, modifier = fill)
    }
}

private fun inlineContent(
    slots: Map<String, MdInline.Picture>,
    pictures: Map<String, IconAnimation>,
    density: Density,
    draw: Boolean,
) = slots.mapNotNull { (slot, node) ->
    val picture = pictures[node.key] ?: return@mapNotNull null
    val first = picture.frames.first()
    val ratio = first.width.toFloat() / first.height.coerceAtLeast(1)
    val w = node.attrs.width?.takeUnless { it.percent }?.value
    val h = node.attrs.height?.takeUnless { it.percent }?.value
    val placeholder = if (w == null && h == null) {
        Placeholder((1.3f * ratio).em, 1.3f.em, PlaceholderVerticalAlign.TextCenter)
    } else with(density) {
        val width = w ?: (h!! * ratio)
        val height = h ?: (w!! / ratio)
        Placeholder(width.dp.toSp(), height.dp.toSp(), PlaceholderVerticalAlign.TextCenter)
    }
    slot to InlineTextContent(placeholder) {
        if (draw) PictureFrames(picture, Modifier.fillMaxSize())
    }
}.toMap()

private fun render(
    nodes: List<MdInline>,
    pictures: Map<String, IconAnimation>,
    st: MdStyle,
    base: Color,
    paint: Boolean,
    ctx: MdContext,
): AnnotatedString = buildAnnotatedString {
    fun AnnotatedString.Builder.emit(list: List<MdInline>) {
        for (n in list) when (n) {
            is MdInline.Text -> append(n.text)
            is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold,
                color = if (paint && base == st.text) st.heading else Color.Unspecified)) { emit(n.children) }
            is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { emit(n.children) }
            is MdInline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough,
                color = if (paint) Bl.TextMuted else Color.Unspecified)) { emit(n.children) }
            is MdInline.Mark -> withStyle(SpanStyle(
                background = if (paint) st.accent.copy(alpha = 0.35f) else Color.Unspecified,
                color = if (paint) Bl.Text else Color.Unspecified)) { emit(n.children) }
            is MdInline.Code -> withStyle(SpanStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 0.85.em,
                background = if (paint) Bl.FrameFill else Color.Unspecified,
                color = if (paint) Bl.TextDim else Color.Unspecified,
            )) { append(" ${n.text} ") }
            is MdInline.Tint -> withStyle(SpanStyle(color = if (paint) n.color else Color.Unspecified)) {
                emit(n.children)
            }
            is MdInline.Gradient -> {
                val flat = buildAnnotatedString { emit(n.children) }
                append(if (paint) TerrariaTags.gradient(flat, n.stops) else flat)
            }
            is MdInline.Link -> {
                val url = n.url
                val safe = url.startsWith("https://") || url.startsWith("http://") || url.startsWith("mailto:")
                if (paint && safe) {
                    withLink(LinkAnnotation.Clickable(url,
                        TextLinkStyles(SpanStyle(color = st.accent, textDecoration = TextDecoration.Underline)),
                    ) { ctx.openUrl(url) }) { emit(n.children) }
                } else if (paint) {
                    withStyle(SpanStyle(color = st.accent)) { emit(n.children) }
                } else {
                    emit(n.children)
                }
            }
            is MdInline.Picture -> {
                if (n.key in pictures) appendInlineContent(n.slot, TerrariaTags.plain(n.alt).ifEmpty { "￼" })
                else append(TerrariaTags.plain(n.alt))
            }
        }
    }
    emit(nodes)
}
