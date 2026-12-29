package dev.bunnyloader.ui.markdown

import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color

object MdInlineParser {
    private val TINT = Regex("^\\[c/([0-9a-fA-F]{6}):")
    private val GRADIENT = Regex("^\\[g/((?:[0-9a-fA-F]{6}/){1,63}[0-9a-fA-F]{6}):")
    private val SPRITE = Regex("^\\[([ib])(?:/[^:\\]]*)?:(\\d{1,5})](?:\\{([^}]*)\\})?")
    private val LINK = Regex("^\\[((?:[^\\[\\]]|\\[[^\\]]*])*)]\\(\\s*([^)\\s]+)(?:\\s+\"[^\"]*\")?\\s*\\)")
    private val IMAGE = Regex("^!\\[([^\\]]*)]\\(\\s*([^)\\s]+)(?:\\s+\"[^\"]*\")?\\s*\\)(?:\\{([^}]*)\\})?")
    private val AUTOLINK = Regex("^<((?:https?://|mailto:)[^>\\s]+)>")
    private const val ESCAPABLE = "\\`*_{}[]()#+-.!|~=<>:"

    fun parse(s: String): List<MdInline> {
        val out = mutableListOf<MdInline>()
        val text = StringBuilder()
        fun flush() { if (text.isNotEmpty()) { out += MdInline.Text(text.toString()); text.clear() } }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val rest = s.substring(i)
            if (c == '\\' && i + 1 < s.length && s[i + 1] in ESCAPABLE) {
                text.append(s[i + 1]); i += 2; continue
            }
            if (rest.startsWith("[n]")) { text.append('\n'); i += 3; continue }
            if (c == '`') {
                val run = rest.takeWhile { it == '`' }.length
                val end = s.indexOf("`".repeat(run), i + run)
                if (end > 0) {
                    flush(); out += MdInline.Code(s.substring(i + run, end).trim()); i = end + run; continue
                }
            }
            if (c == '!') {
                val m = IMAGE.find(rest)
                if (m != null) {
                    flush()
                    out += MdInline.Picture("img:" + m.groupValues[2], m.groupValues[1],
                        ImageAttrs.parse(m.groupValues[3]))
                    i += m.value.length
                    continue
                }
            }
            if (c == '[') {
                val tint = TINT.find(rest)
                val gradient = if (tint == null) GRADIENT.find(rest) else null
                val tag = tint ?: gradient
                val close = if (tag != null) matchingBracket(s, i) else -1
                if (tag != null && close > 0) {
                    flush()
                    val inner = s.substring(i + tag.value.length, close)
                    out += if (tint != null)
                        MdInline.Tint(Color(0xFF000000 or tint.groupValues[1].toLong(16)), parse(inner))
                    else MdInline.Gradient(gradient!!.groupValues[1].split('/').map { it.toLong(16) }, parse(inner))
                    i = close + 1
                    continue
                }
                val sprite = SPRITE.find(rest)
                if (sprite != null) {
                    flush()
                    out += MdInline.Picture("spr:${sprite.groupValues[1]}:${sprite.groupValues[2]}",
                        sprite.value.substringBefore('{'), ImageAttrs.parse(sprite.groupValues[3]))
                    i += sprite.value.length
                    continue
                }
                val link = LINK.find(rest)
                if (link != null) {
                    flush(); out += MdInline.Link(link.groupValues[2], parse(link.groupValues[1]))
                    i += link.value.length
                    continue
                }
            }
            if (c == '<') {
                val m = AUTOLINK.find(rest)
                if (m != null) {
                    flush(); out += MdInline.Link(m.groupValues[1], listOf(MdInline.Text(m.groupValues[1])))
                    i += m.value.length
                    continue
                }
            }
            if ((c == 'h') && (rest.startsWith("https://") || rest.startsWith("http://")) &&
                (i == 0 || !s[i - 1].isLetterOrDigit())) {
                val url = rest.takeWhile { !it.isWhitespace() && it != ')' && it != ']' }
                    .trimEnd('.', ',', ';', ':', '!', '?')
                flush(); out += MdInline.Link(url, listOf(MdInline.Text(url))); i += url.length; continue
            }
            val pair = when {
                rest.startsWith("**") -> "**"
                rest.startsWith("__") -> "__"
                rest.startsWith("~~") -> "~~"
                rest.startsWith("==") -> "=="
                c == '*' -> "*"
                c == '_' && (i == 0 || !s[i - 1].isLetterOrDigit()) -> "_"
                else -> null
            }
            if (pair != null) {
                val close = findClose(s, i + pair.length, pair)
                if (close > 0) {
                    flush()
                    val inner = parse(s.substring(i + pair.length, close))
                    out += when (pair) {
                        "**", "__" -> MdInline.Bold(inner)
                        "~~" -> MdInline.Strike(inner)
                        "==" -> MdInline.Mark(inner)
                        else -> MdInline.Italic(inner)
                    }
                    i = close + pair.length
                    continue
                }
            }
            text.append(c)
            i++
        }
        flush()
        return out
    }

    private fun findClose(s: String, from: Int, pair: String): Int {
        if (from >= s.length || s[from].isWhitespace()) return -1
        var j = from
        while (true) {
            j = s.indexOf(pair, j)
            if (j < 0) return -1
            if (j > from && !s[j - 1].isWhitespace() && s[j - 1] != '\\') {
                if (pair.length == 1 && j + 1 < s.length && s[j + 1] == pair[0]) { j += 2; continue }
                if (pair == "_" && j + 1 < s.length && s[j + 1].isLetterOrDigit()) { j++; continue }
                return j
            }
            j++
        }
    }

    private fun matchingBracket(s: String, open: Int): Int {
        var depth = 0
        for (k in open until s.length) {
            when (s[k]) {
                '[' -> depth++
                ']' -> { depth--; if (depth == 0) return k }
            }
        }
        return -1
    }
}
