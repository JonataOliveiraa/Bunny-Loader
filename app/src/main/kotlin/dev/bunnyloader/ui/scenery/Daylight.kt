package dev.bunnyloader.ui.scenery

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp
import dev.bunnyloader.ui.theme.mix

/** The light of a minute of the day: [cover] is how much of the sky gradient hides the painted sky. */
internal class Daylight(
    val top: Color,
    val bottom: Color,
    val cover: Float,
    val light: Color,
    private val saturation: Float,
) {
    /** 0 by day, 1 with the sky full of stars. */
    val night: Float get() = ((0.75f - light.red) / 0.45f).coerceIn(0f, 1f)

    /** What is left to change on a scene that already has the light of some hour. */
    fun over(painted: Painted): Daylight = when (painted) {
        Painted.DAY -> this
        Painted.DUSK -> keys.first().value.faint(night)
        Painted.NIGHT -> faint(0f)
    }

    /** The same hour inside a cave, where the light changes less. */
    fun inside(): Daylight = faint(0.55f)

    private fun faint(f: Float) =
        Daylight(top, bottom, cover * f, lerp(Color.White, light, f), 1f + (saturation - 1f) * f)

    /** Night as in film's "day for night": less color, less light, and blue. */
    fun filter(): ColorFilter? {
        if (saturation > 0.999f && light.red > 0.999f && light.green > 0.999f && light.blue > 0.999f) return null
        val matrix = ColorMatrix().apply { setToSaturation(saturation) }
        for ((row, amount) in listOf(light.red, light.green, light.blue).withIndex()) {
            for (column in 0..2) matrix[row, column] *= amount
        }
        return ColorFilter.colorMatrix(matrix)
    }

    companion object {
        const val SUNRISE = 270f
        const val SUNSET = 1170f

        private class Key(val minute: Float, top: Long, bottom: Long, cover: Float, light: Long, saturation: Float) {
            val value = Daylight(Color(top), Color(bottom), cover, Color(light), saturation)
        }

        // Terraria's day: sun up at 4:30, down at 19:30
        private val keys = listOf(
            night(0f), night(SUNRISE),
            Key(330f, 0xFF34407E, 0xFFE89A6C, 0.70f, 0xFFC8A6A0, 0.95f),
            day(420f), day(1020f),
            Key(1110f, 0xFF39397E, 0xFFEE7A50, 0.70f, 0xFFDDA08A, 0.95f),
            night(1185f), night(1440f),
        )

        private fun day(minute: Float) = Key(minute, 0xFF4A7FE0, 0xFF9CC8FF, 0f, 0xFFFFFFFF, 1f)
        private fun night(minute: Float) = Key(minute, 0xFF070A1C, 0xFF1C2550, 0.80f, 0xFF4A5482, 0.75f)

        fun at(minute: Float): Daylight {
            val index = keys.indexOfLast { it.minute <= minute }.coerceIn(0, keys.size - 2)
            val from = keys[index]
            val to = keys[index + 1]
            val f = ((minute - from.minute) / (to.minute - from.minute)).coerceIn(0f, 1f)
            fun mix(a: Float, b: Float) = a + (b - a) * f
            return Daylight(
                lerp(from.value.top, to.value.top, f),
                lerp(from.value.bottom, to.value.bottom, f),
                mix(from.value.cover, to.value.cover),
                lerp(from.value.light, to.value.light, f),
                mix(from.value.saturation, to.value.saturation),
            )
        }
    }
}
