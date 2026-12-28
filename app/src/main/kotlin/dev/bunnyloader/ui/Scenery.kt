package dev.bunnyloader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import dev.bunnyloader.ui.theme.mix
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sqrt

/** The light a scene was painted in. */
internal enum class Painted { DAY, DUSK, NIGHT }

/**
 * The places behind the launcher, made by tools/scenery.py. Each number is a layer's share of
 * the ground's speed, from the sky to the ground; [framing] is where the camera starts.
 * [lights] are the layers that shine in the dark, and the ones from [inside] on are in a cave.
 */
internal enum class Scene(
    val framing: Int,
    vararg val paces: Float,
    val painted: Painted = Painted.DAY,
    val lights: Set<Int> = emptySet(),
    val inside: Int = Int.MAX_VALUE,
) {
    // in the order of a trip: each place looks like it could be next to the one before
    PLAINS(60, 0f, 0.12f, 0.4f, 1f),
    FIELD(0, 0f, 0.12f, 0.2f, 0.4f, 1f),
    TREE(285, 0f, 0.12f, 0.2f, 0.5f, 1f),
    WOODS(60, 0f, 0.12f, 0.4f, 1f),
    HILLS(300, 0f, 0.08f, 0.2f, 0.45f, 1f),
    BURROW(480, 0f, 0.1f, 0.25f, 0.45f, 0.7f, 0.7f, 1f, lights = setOf(5), inside = 1),
    CASCADE(370, 0f, 0.35f, 0.35f, 0.7f, 0.7f, 1f, lights = setOf(2, 4), inside = 1),
    FALLS(300, 0f, 0.1f, 0.67f),
    MOUNTAIN(180, 0f, 0.12f, 0.27f, 0.27f, 1f),
    VALLEY(300, 0f, 0.1f, 0.2f, 0.67f),
    SNOW(230, 0f, 0.08f, 0.25f, 0.45f, 1f),
    ICE(250, 0f, 0.06f, 0.12f, 0.3f, 0.55f, 1f),
    CLOUDS(200, 0f, 0.15f, 0.4f),
    CRAGS(90, 0f, 0.08f, 0.25f, 0.8f),
    BLOSSOM(430, 0.25f, 0.25f, 0.45f, 0.45f, 0.7f, 0.7f, 1f, lights = setOf(1, 3, 5), inside = 0),
    GROTTO(300, 0f, 0.1f, 0.4f, 0.7f, 0.7f, 1f, lights = setOf(4), inside = 2),
    COAST(40, 0f, 0.5f),
    ROCKS(40, 0f, 0.12f, 0.67f),
    TERRACES(80, 0f, 0.1f, 0.3f, 1f),

    EMBER(210, 0f, 0.08f, 0.12f, 0.25f, 0.45f, 1f, painted = Painted.DUSK),
    SUNSET(180, 0f, 0.15f, 0.4f, painted = Painted.DUSK),

    AURORA(20, 0.08f, 0.08f, 0.33f, painted = Painted.NIGHT, lights = setOf(1)),
    TEAL(330, 0.05f, 0.4f, painted = Painted.NIGHT),
    MOONLIT(6000, 0f, 0.05f, 0.1f, 0.18f, 0.4f, painted = Painted.NIGHT);

    val folder = name.lowercase()

    companion object {
        const val WIDTH = 576
        const val HEIGHT = 324
        private const val STAY_MINUTES = 120L
        private const val DAY_MINUTES = 1440L
        private val byLight = entries.groupBy { it.painted }

        private fun pick(painted: Painted, turn: Long): Scene =
            byLight.getValue(painted).let { it[turn.mod(it.size)] }

        /** Only the clock decides, so closing and opening the app never shuffles the place. */
        fun at(localMinutes: Long): Scene {
            val stay = localMinutes.floorDiv(STAY_MINUTES)
            val hour = localMinutes.mod(DAY_MINUTES) / 60
            // a night ends the day after
            val night = (localMinutes - DAY_MINUTES / 2).floorDiv(DAY_MINUTES)
            // from dusk to dawn, every other stay is a scene of that hour, starting later on alternate nights
            if ((stay + night).mod(2L) == 0L) {
                if (hour >= 20 || hour < 4) return pick(Painted.NIGHT, night * 2 + if (hour < 4) 1 else 0)
                if (hour >= 18 || hour < 6) return pick(Painted.DUSK, night.floorDiv(2L))
            }
            return pick(Painted.DAY, stay)
        }

        /** Whole number, so every art pixel stays square. */
        fun scaleFor(visibleHeight: Float): Int = ceil(visibleHeight / HEIGHT).toInt().coerceAtLeast(1)
    }
}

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

internal class SceneArt(val scene: Scene, val layers: List<ImageBitmap>)

/**
 * The camera. It walks to the right one screen pixel of ground at a time, and the next place
 * comes in from that side, stuck to the ground, behind an edge as wide as the screen: nothing
 * on the screen ever changes at once. With nobody looking it just goes there.
 */
internal class Journey {
    var here by mutableStateOf<SceneArt?>(null)
        private set
    var next by mutableStateOf<SceneArt?>(null)
        private set
    var walked by mutableLongStateOf(0L)
        private set
    var width = 0
    var scale = 1
    private var nextFrom = 0L

    val stepMillis: Long get() = 1000L / (GROUND_SPEED * scale)

    /** Where the edge of [next] starts, in screen pixels. */
    val edge: Float get() = width - (walked - nextFrom).toFloat()

    val edgeWidth: Float get() = width * EDGE

    fun show(art: SceneArt) {
        here = art
        next = null
    }

    fun clear() {
        here = null
        next = null
    }

    fun headFor(art: SceneArt) {
        next = art
        nextFrom = walked
    }

    fun step() {
        walked++
        next?.takeIf { width > 0 && edge + edgeWidth <= 0f }?.let(::show)
    }

    companion object {
        /** Art pixels per second. */
        const val GROUND_SPEED = 3
        const val EDGE = 1f

        fun offset(walked: Long, scene: Scene, layer: Int, scale: Int): Int =
            ((walked + scene.framing.toLong() * scale) * scene.paces[layer].toDouble()).toLong()
                .mod(Scene.WIDTH * scale)
    }
}

/** Age of the moon now, 0 = new, 0.5 = full. */
internal fun moonAge(nowMillis: Long): Double {
    val days = (nowMillis - 947_182_440_000L) / 86_400_000.0
    return days.mod(29.530588853) / 29.530588853
}

internal const val MOON_RADIUS = 10

/** ARGB, one int per art pixel: the lit side in cream, the rest barely there. */
internal fun moonPixels(age: Double): IntArray {
    val side = MOON_RADIUS * 2 + 1
    val craters = listOf(Triple(-3.0, -3.0, 2.6), Triple(4.0, 1.0, 2.0), Triple(-1.0, 5.0, 1.6), Triple(3.0, -6.0, 1.2))
    return IntArray(side * side) { index ->
        val x = index % side - MOON_RADIUS
        val y = index / side - MOON_RADIUS
        val inside = MOON_RADIUS * MOON_RADIUS + 3 - x * x - y * y
        if (inside < 0) return@IntArray 0
        val terminator = sqrt(inside.toDouble() + x * x) * cos(2 * PI * age)
        val lit = if (age < 0.5) x >= terminator else -x >= terminator
        val crater = craters.any { (cx, cy, r) -> (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r }
        when {
            !lit -> 0x30A8B4E0
            crater -> 0xFFCCCAB4.toInt()
            else -> 0xFFEEEDD1.toInt()
        }
    }
}
