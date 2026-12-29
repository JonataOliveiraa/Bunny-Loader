package dev.bunnyloader.ui.scenery

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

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
