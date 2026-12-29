package dev.bunnyloader.ui.markdown


data class ImageAttrs(
    val width: ImageLength? = null,
    val height: ImageLength? = null,
    val align: String? = null,
    val float: String? = null,
) {
    companion object {
        private val LENGTH = Regex("^(\\d+(?:\\.\\d+)?)(px|dp|%)?$")
        private val BOTH = Regex("^(\\d*)x(\\d*)$")
        private val SEPARATORS = Regex("[\\s,;]+")

        fun parse(source: String?): ImageAttrs {
            if (source.isNullOrBlank()) return ImageAttrs()
            var attrs = ImageAttrs()
            for (token in source.trim().split(SEPARATORS)) {
                val parts = token.split('=', ':', limit = 2)
                val key = if (parts.size == 2) parts[0].lowercase() else ""
                val value = parts.last().trim('"', '\'').lowercase()
                attrs = when (key) {
                    "width", "w", "largura" -> attrs.copy(width = length(value) ?: attrs.width)
                    "height", "h", "altura" -> attrs.copy(height = length(value) ?: attrs.height)
                    "align", "alinhar" -> attrs.copy(align = side(value, center = true) ?: attrs.align)
                    "float", "flutuar" -> attrs.copy(float = side(value, center = false) ?: attrs.float)
                    "" -> {
                        val both = BOTH.matchEntire(value)
                        val side = side(value, center = true)
                        when {
                            both != null -> attrs.copy(
                                width = both.groupValues[1].toFloatOrNull()?.takeIf { it > 0f }
                                    ?.let { ImageLength(it.coerceAtMost(MAX_DP)) } ?: attrs.width,
                                height = both.groupValues[2].toFloatOrNull()?.takeIf { it > 0f }
                                    ?.let { ImageLength(it.coerceAtMost(MAX_DP)) } ?: attrs.height,
                            )
                            side != null -> attrs.copy(align = side)
                            else -> attrs.copy(width = length(value) ?: attrs.width)
                        }
                    }
                    else -> attrs
                }
            }
            return attrs
        }

        private const val MAX_DP = 2048f

        private fun length(value: String): ImageLength? {
            val m = LENGTH.matchEntire(value) ?: return null
            val n = m.groupValues[1].toFloatOrNull()?.takeIf { it > 0f } ?: return null
            return if (m.groupValues[2] == "%") ImageLength(n.coerceAtMost(100f), percent = true)
            else ImageLength(n.coerceAtMost(MAX_DP))
        }

        private fun side(value: String, center: Boolean): String? = when (value) {
            "left", "esquerda" -> "left"
            "right", "direita" -> "right"
            "center", "centro" -> if (center) "center" else null
            else -> null
        }
    }
}
