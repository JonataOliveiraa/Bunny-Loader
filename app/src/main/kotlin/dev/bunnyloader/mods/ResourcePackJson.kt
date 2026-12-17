package dev.bunnyloader.mods

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

internal object ResourcePackJson {
    fun parse(text: String): JsonObject {
        val clean = text.removePrefix("\uFEFF")
        return runCatching { ResourcePackLayout.json.parseToJsonElement(clean).jsonObject }
            .getOrElse { ResourcePackLayout.json.parseToJsonElement(repairJson(clean)).jsonObject }
    }

    fun text(pc: JsonObject?, key: String): String =
        (pc?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun version(pc: JsonObject?): Pair<Int, Int> {
        val version = pc?.get("Version") as? JsonObject
        val major = (version?.get("major") as? JsonPrimitive)?.intOrNull ?: 1
        val minor = (version?.get("minor") as? JsonPrimitive)?.intOrNull ?: 0
        return major to minor
    }

    private fun repairJson(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' || c == '\u201C' || c == '\u201D' || c == '\u201E' ||
                    c == '\'' || c == '\u2018' || c == '\u2019' -> {
                    // Aspas duplas (retas ou curvas): barra escapa o próximo
                    // caractere como está. Aspas simples: barra só escapa o
                    // fechamento; o resto é texto comum.
                    val double = c == '"' || c == '\u201C' || c == '\u201D' || c == '\u201E'
                    val close = when {
                        c == '"' -> '"'
                        double -> '\u201D'
                        c == '\'' -> '\''
                        else -> '\u2019'
                    }
                    out.append('"')
                    i++
                    while (i < text.length && text[i] != close) {
                        val ch = text[i]
                        when {
                            ch == '\\' && double && i + 1 < text.length -> {
                                out.append(ch).append(text[i + 1]); i += 2
                            }
                            ch == '\\' && !double && i + 1 < text.length && text[i + 1] == close -> {
                                out.append(close); i += 2
                            }
                            ch == '\\' && double -> i++
                            ch == '"' -> { out.append("\\\""); i++ }
                            ch == '\n' -> { out.append("\\n"); i++ }
                            ch == '\r' -> { out.append("\\r"); i++ }
                            ch == '\t' -> { out.append("\\t"); i++ }
                            else -> { out.append(ch); i++ }
                        }
                    }
                    out.append('"')
                    if (i < text.length) i++
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    while (i < text.length && text[i] != '\n') i++
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < text.length && !(text[i] == '*' && text[i + 1] == '/')) i++
                    i = minOf(i + 2, text.length)
                }
                c == ',' -> {
                    var j = i + 1
                    while (j < text.length && text[j].isWhitespace()) j++
                    if (j >= text.length || text[j] !in "}]") out.append(c)
                    i++
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }
}
