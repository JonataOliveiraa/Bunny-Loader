package dev.bunnyloader.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

// Terraria chat tags in mod names/descriptions: [c/RRGGBB:text], [n] newline,
// plus the Bunny gradient [g/RRGGBB/RRGGBB[/RRGGBB...]:text] (2-64 stops:
// the dev picks how many colors, 64 is only a sanity cap,
// interpolated per visible character; a nested [c/...] wins over the gradient).
// Invalid or unclosed tags stay literal text; parsing never throws.
object TerrariaTags {
    private val COLOR = Regex("^\\[c/([0-9a-fA-F]{6}):")
    private val GRADIENT = Regex("^\\[g/((?:[0-9a-fA-F]{6}/){1,63}[0-9a-fA-F]{6}):")
    private val SPRITE = Regex("^\\[[ib](?:/[^:\\]]*)?:\\d{1,5}]")

    fun hasTags(text: String): Boolean =
        text.contains("[c/") || text.contains("[g/") || text.contains("[n]") ||
            text.contains("[i:") || text.contains("[i/") || text.contains("[b:") || text.contains("[b/")

    fun annotated(text: String): AnnotatedString =
        if (!hasTags(text)) AnnotatedString(text)
        else buildAnnotatedString { appendTagged(text) }

    // Gradient over already-parsed text (Markdown descriptions): nested
    // colors win, the rest interpolates per visible character.
    fun gradient(flat: AnnotatedString, stops: List<Long>): AnnotatedString =
        buildAnnotatedString {
            for (k in flat.text.indices) {
                val own = flat.spanStyles.lastOrNull { k in it.start until it.end }?.item
                val tint = own?.color?.takeIf { it != Color.Unspecified }
                    ?: gradientAt(stops, if (flat.text.length <= 1) 0f else k.toFloat() / (flat.text.length - 1))
                withStyle((own ?: SpanStyle()).copy(color = tint)) { append(flat.text[k]) }
            }
        }

    fun plain(text: String): String =
        if (!hasTags(text)) text else annotated(text).text

    private fun AnnotatedString.Builder.appendTagged(s: String) {
        var i = 0
        while (i < s.length) {
            if (s.startsWith("[n]", i)) { append('\n'); i += 3; continue }
            val sprite = if (s[i] == '[') SPRITE.find(s.substring(i)) else null
            if (sprite != null) { i += sprite.value.length; continue }
            val rest = if (s[i] == '[') s.substring(i) else ""
            val color = COLOR.find(rest)
            val gradient = if (color == null) GRADIENT.find(rest) else null
            val tag = color ?: gradient
            val close = if (tag != null) matchingBracket(s, i) else -1
            if (tag == null || close < 0) { append(s[i]); i++; continue }
            val inner = s.substring(i + tag.value.length, close)
            if (color != null) {
                val tint = Color(0xFF000000 or color.groupValues[1].toLong(16))
                withStyle(SpanStyle(color = tint)) { appendTagged(inner) }
            } else appendGradient(inner, gradient!!.groupValues[1].split('/').map { it.toLong(16) })
            i = close + 1
        }
    }

    // One span per character; characters already colored by a nested tag keep it.
    private fun AnnotatedString.Builder.appendGradient(inner: String, stops: List<Long>) {
        val flat = annotated(inner)
        val n = flat.text.length
        for (k in 0 until n) {
            val own = flat.spanStyles.lastOrNull { k in it.start until it.end }?.item?.color
            val tint = own ?: gradientAt(stops, if (n <= 1) 0f else k.toFloat() / (n - 1))
            withStyle(SpanStyle(color = tint)) { append(flat.text[k]) }
        }
    }

    private fun gradientAt(stops: List<Long>, t: Float): Color {
        val x = t.coerceIn(0f, 1f) * (stops.size - 1)
        val a = stops[x.toInt().coerceAtMost(stops.size - 2)]
        val b = stops[x.toInt().coerceAtMost(stops.size - 2) + 1]
        val f = x - x.toInt().coerceAtMost(stops.size - 2)
        fun mix(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * f).toLong()
        return Color(0xFF000000 or (mix(16) shl 16) or (mix(8) shl 8) or mix(0))
    }

    private fun matchingBracket(s: String, open: Int): Int {
        var depth = 0
        for (k in open until s.length) {
            when (s[k]) {
                '[' -> depth++
                ']' -> if (--depth == 0) return k
            }
        }
        return -1
    }
}
