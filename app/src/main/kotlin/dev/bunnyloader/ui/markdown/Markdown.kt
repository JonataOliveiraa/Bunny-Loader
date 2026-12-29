package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.Image
import androidx.compose.ui.text.style.TextAlign

object Markdown {
    fun parse(source: String): List<MdBlock> =
        parseBlocks(stripComments(source).replace("\r\n", "\n").replace('\t', ' ').split('\n'))

    private fun stripComments(s: String) = s.replace(Regex("<!--[\\s\\S]*?-->"), "")

    private val HEADING = Regex("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val RULE = Regex("^ {0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val FENCE = Regex("^ {0,3}(`{3,}|~{3,})\\s*([\\w+#.-]*).*$")
    private val LIST = Regex("^( {0,3})([-*+]|\\d{1,9}[.)])( +)(.*)$")
    private val EMPTY_LIST = Regex("^( {0,3})([-*+]|\\d{1,9}[.)])$")
    private val QUOTE = Regex("^ {0,3}> ?(.*)$")
    private val CONTAINER = Regex("^ {0,3}:::+\\s*(\\w+)\\s*(.*)$")
    private val CONTAINER_END = Regex("^ {0,3}:::+\\s*$")
    private val IMAGE_LINE = Regex("^\\s*!\\[([^\\]]*)]\\(\\s*([^)\\s]+)(?:\\s+\"[^\"]*\")?\\s*\\)(?:\\s*\\{([^}]*)\\})?\\s*$")
    private val TABLE_SEP = Regex("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")
    private val CALLOUT = Regex("^\\[!(\\w+)]\\s*(.*)$")
    private val TASK = Regex("^\\[([ xX])]\\s+(.*)$", RegexOption.DOT_MATCHES_ALL)

    private fun isBlank(line: String) = line.isBlank()

    private fun startsBlock(line: String) =
        HEADING.matches(line) || RULE.matches(line) || FENCE.matches(line) ||
            QUOTE.matches(line) || CONTAINER.matches(line) || IMAGE_LINE.matches(line) ||
            LIST.find(line)?.let { !it.groupValues[2].first().isDigit() || it.groupValues[2].startsWith("1") } == true

    private fun parseBlocks(lines: List<String>): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (isBlank(line)) { i++; continue }

            val fenceMatch = FENCE.matchEntire(line)
            if (fenceMatch != null) {
                val fence = fenceMatch.groupValues[1]
                val body = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith(fence)) body += lines[i++]
                i++
                out += MdBlock.Code(fenceMatch.groupValues[2], body.joinToString("\n").trimEnd())
                continue
            }

            val containerMatch = CONTAINER.matchEntire(line)
            if (containerMatch != null) {
                val m = containerMatch
                val body = mutableListOf<String>()
                var depth = 1
                i++
                while (i < lines.size) {
                    val l = lines[i]
                    if (CONTAINER_END.matches(l)) { depth--; if (depth == 0) break }
                    else if (CONTAINER.matches(l)) depth++
                    body += l
                    i++
                }
                i++
                out += MdBlock.Container(m.groupValues[1].lowercase(), m.groupValues[2].trim(), parseBlocks(body))
                continue
            }

            val headingMatch = HEADING.matchEntire(line)
            if (headingMatch != null) {
                out += MdBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2])
                i++
                continue
            }

            if (RULE.matches(line)) { out += MdBlock.Rule; i++; continue }

            if (QUOTE.matches(line)) {
                val body = mutableListOf<String>()
                while (i < lines.size && QUOTE.matches(lines[i])) {
                    body += QUOTE.matchEntire(lines[i])!!.groupValues[1]
                    i++
                }
                val callout = body.firstOrNull()?.let { CALLOUT.matchEntire(it.trim()) }
                out += if (callout != null) {
                    MdBlock.Callout(callout.groupValues[1].lowercase(), callout.groupValues[2],
                        parseBlocks(body.drop(1)))
                } else {
                    MdBlock.Quote(parseBlocks(body))
                }
                continue
            }

            if (LIST.matches(line) || EMPTY_LIST.matches(line)) {
                i = parseList(lines, i, out)
                continue
            }

            if (i + 1 < lines.size && '|' in line && TABLE_SEP.matches(lines[i + 1]) && '-' in lines[i + 1]) {
                val header = cells(line)
                val aligns = cells(lines[i + 1]).map {
                    val l = it.startsWith(":"); val r = it.endsWith(":")
                    when { l && r -> TextAlign.Center; r -> TextAlign.End; else -> TextAlign.Start }
                }
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && '|' in lines[i] && !isBlank(lines[i])) rows += cells(lines[i++])
                out += MdBlock.Table(header, aligns, rows)
                continue
            }

            val imageMatch = IMAGE_LINE.matchEntire(line)
            if (imageMatch != null) {
                out += MdBlock.Image(imageMatch.groupValues[1], imageMatch.groupValues[2],
                    ImageAttrs.parse(imageMatch.groupValues[3]))
                i++
                continue
            }

            val text = StringBuilder()
            while (i < lines.size && !isBlank(lines[i]) && (text.isEmpty() || !startsBlock(lines[i]))) {
                val l = lines[i]
                val hard = l.endsWith("  ") || l.endsWith("\\")
                text.append(l.trim().removeSuffix("\\"))
                text.append(if (hard) "\n" else " ")
                i++
            }
            out += MdBlock.Paragraph(text.toString().trimEnd(' '))
        }
        return out
    }

    private fun parseList(lines: List<String>, from: Int, out: MutableList<MdBlock>): Int {
        var i = from
        val first = LIST.matchEntire(lines[i]) ?: EMPTY_LIST.matchEntire(lines[i])!!
        val ordered = first.groupValues[2].first().isDigit()
        val start = if (ordered) first.groupValues[2].dropLast(1).toIntOrNull() ?: 1 else 1
        val indent = first.groupValues[1].length
        val items = mutableListOf<ListItem>()

        while (i < lines.size) {
            val m = LIST.matchEntire(lines[i]) ?: EMPTY_LIST.matchEntire(lines[i]) ?: break
            if (m.groupValues[1].length != indent) break
            if (m.groupValues[2].first().isDigit() != ordered) break
            val marker = m.groupValues[1].length + m.groupValues[2].length
            val contentIndent = marker + (m.groupValues.getOrNull(3)?.length?.coerceIn(1, 4) ?: 1)
            val body = mutableListOf(m.groupValues.getOrElse(4) { "" })
            i++
            var sawBlank = false
            while (i < lines.size) {
                val l = lines[i]
                if (isBlank(l)) { sawBlank = true; body += ""; i++; continue }
                val lead = l.length - l.trimStart().length
                val next = LIST.matchEntire(l) ?: EMPTY_LIST.matchEntire(l)
                if (next != null && lead <= indent) break
                if (lead >= contentIndent) {
                    body += l.substring(contentIndent.coerceAtMost(lead)); sawBlank = false; i++
                } else if (!sawBlank && lead > indent && LIST.matches(l)) {
                    body += l.substring(lead.coerceAtMost(indent + 2)); i++
                } else if (!sawBlank && !startsBlock(l)) {
                    body += l.trim(); i++
                } else break
            }
            while (body.lastOrNull()?.isBlank() == true) body.removeAt(body.lastIndex)
            val task = TASK.matchEntire(body.firstOrNull().orEmpty())
            val checked = task?.let { it.groupValues[1] != " " }
            if (task != null) body[0] = task.groupValues[2]
            items += ListItem(checked, parseBlocks(body))
            if (sawBlank && i < lines.size && !LIST.matches(lines[i])) break
        }
        out += MdBlock.ListBlock(ordered, start, items)
        return i
    }

    private fun cells(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        return s.split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }
    }
}
