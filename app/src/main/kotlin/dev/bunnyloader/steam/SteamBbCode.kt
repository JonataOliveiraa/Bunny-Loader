package dev.bunnyloader.steam

/** Workshop descriptions use Steam's BBCode; the app's pages render Markdown. */
internal object SteamBbCode {
    private const val MAX_CHARS = 16_000
    private const val ITEM = '\u0001'
    private const val CELL = '\u0002'
    private const val ROW = '\u0003'

    private val TAG = Regex("""\[(/?)(\*|[a-zA-Z]+[1-6]?)(?:=([^\]\n]*))?]""")
    private val URL = Regex("""https?://[^\s\[\]]+""")
    private val KNOWN = setOf(
        "b", "i", "u", "strike", "spoiler", "h1", "h2", "h3", "url", "img", "previewyoutube", "list", "olist", "*",
        "hr", "code", "noparse", "quote", "table", "tr", "td", "th",
    )
    private val RAW = setOf("code", "noparse")
    private val BLOCK_LINE = Regex("""^\s*(?:[-+#>|]|\d{1,9}[.)]|```).*""")

    private class Frame(val tag: String, val arg: String) {
        val text = StringBuilder()
    }

    fun toMarkdown(source: String): String {
        val s = source.take(MAX_CHARS).replace("\r\n", "\n").filter { it == '\n' || it == '\t' || it >= ' ' }
        val stack = ArrayDeque(listOf(Frame("", "")))
        fun close() {
            val frame = stack.removeLast()
            stack.last().text.append(render(frame))
        }
        var at = 0
        while (at < s.length) {
            val m = TAG.find(s, at)
            if (m == null) {
                stack.last().text.append(escape(s.substring(at)))
                break
            }
            stack.last().text.append(escape(s.substring(at, m.range.first)))
            at = m.range.last + 1
            val closing = m.groupValues[1].isNotEmpty()
            val tag = m.groupValues[2].lowercase()
            when {
                tag !in KNOWN -> stack.last().text.append(escape(m.value))
                tag == "*" -> if (!closing) stack.last().text.append(ITEM)
                tag == "hr" -> if (!closing) stack.last().text.append("\n\n---\n\n")
                closing -> if (stack.any { it.tag == tag }) {
                    while (stack.last().tag != tag) close()
                    close()
                }
                tag in RAW -> {
                    val end = s.indexOf("[/$tag]", at, ignoreCase = true).let { if (it < 0) s.length else it }
                    val body = s.substring(at, end)
                    stack.last().text.append(
                        if (tag == "code") "\n\n```\n${body.trim('\n').replace("```", "'''")}\n```\n\n" else escape(body),
                    )
                    at = (end + tag.length + 3).coerceAtMost(s.length)
                }
                else -> stack.addLast(Frame(tag, m.groupValues[3]))
            }
        }
        while (stack.size > 1) close()
        val text = stack.last().text.toString().replace(ITEM.toString(), "\n- ").replace(CELL, ' ').replace(ROW, '\n')
        return hardBreaks(text)
    }

    private fun render(frame: Frame): String {
        val body = frame.text.toString()
        return when (frame.tag) {
            "b" -> wrap(body, "**")
            "i" -> wrap(body, "*")
            "strike" -> wrap(body, "~~")
            "h1", "h2", "h3" -> {
                val title = oneLine(body).removeSurrounding("**")
                if (title.isEmpty()) "" else "\n\n${"#".repeat(frame.tag.last().digitToInt())} $title\n\n"
            }
            "url" -> link(frame.arg, body)
            "img", "previewyoutube" -> ""
            "list", "olist" -> list(body, frame.tag == "olist")
            "quote" -> "\n\n" + body.trim().lines().joinToString("\n") { "> $it" } + "\n\n"
            "td", "th" -> oneLine(body).replace("|", "\\|") + CELL
            "tr" -> body.split(CELL).dropLast(1).joinToString(" | ", "| ", " |") { it.trim() } + ROW
            "table" -> table(body)
            else -> body
        }
    }

    // line by line: the page's parser needs the marks glued to the text
    private fun wrap(body: String, mark: String) = body.split('\n').joinToString("\n") { line ->
        val text = line.trim()
        if (text.isEmpty() || text == "---" || BLOCK_LINE.matches(text) || ITEM in text || ROW in text || CELL in text) line
        else line.substringBefore(text) + mark + text + mark + line.substringAfterLast(text)
    }

    private fun link(arg: String, body: String): String {
        val url = arg.trim().trim('"', '\'')
        val label = oneLine(body)
        if (!url.startsWith("https://") && !url.startsWith("http://") || url.any { it.isWhitespace() }) return body
        val safe = url.replace("(", "%28").replace(")", "%29")
        val plain = label.replace("\\[", "(").replace("\\]", ")").replace("[", "(").replace("]", ")")
        return if (plain.isEmpty() || plain == url) "[${escapeText(url)}]($safe)" else "[$plain]($safe)"
    }

    private fun list(body: String, ordered: Boolean): String {
        val items = body.split(ITEM).drop(1).map { it.trim() }.filter { it.isNotEmpty() }
        if (items.isEmpty()) return body
        return items.withIndex().joinToString("\n", "\n\n", "\n\n") { (i, item) ->
            val marker = if (ordered) "${i + 1}. " else "- "
            marker + item.lines().filter { it.isNotBlank() }.joinToString("\n" + " ".repeat(marker.length))
        }
    }

    private fun table(body: String): String {
        val rows = body.split(ROW).map { it.trim() }.filter { it.startsWith("|") }
        if (rows.isEmpty()) return body
        val columns = Regex("""(?<!\\)\|""").findAll(rows.first()).count() - 1
        return (listOf(rows.first(), "|" + " --- |".repeat(columns.coerceAtLeast(1))) + rows.drop(1))
            .joinToString("\n", "\n\n", "\n\n")
    }

    private fun oneLine(text: String) = text.trim().replace(Regex("""\s+"""), " ")

    private fun escape(text: String): String {
        val out = StringBuilder()
        var at = 0
        for (m in URL.findAll(text)) {
            out.append(escapeText(text.substring(at, m.range.first))).append(m.value)
            at = m.range.last + 1
        }
        return out.append(escapeText(text.substring(at))).toString()
    }

    private fun escapeText(text: String): String {
        val out = StringBuilder()
        for ((i, c) in text.withIndex()) {
            val lineStart = (c == '#' || c == '>' || c == ':') && text.substring(0, i).substringAfterLast('\n').isBlank()
            if (lineStart || c in "\\`*_~=[]<!") out.append('\\')
            out.append(c)
        }
        return out.toString()
    }

    // Steam keeps every line break
    private fun hardBreaks(text: String): String {
        val lines = text.lines().map { it.trimEnd() }
        var code = false
        return lines.withIndex().joinToString("\n") { (i, line) ->
            val fence = line.startsWith("```")
            if (fence) code = !code
            val next = lines.getOrElse(i + 1) { "" }
            if (code || fence || line.isEmpty() || next.isBlank() || BLOCK_LINE.matches(line) || BLOCK_LINE.matches(next)) line
            else "$line  "
        }.replace(Regex("""\n{3,}"""), "\n\n").trim('\n')
    }
}
