package dev.bunnyloader.ui.scenery

import kotlin.math.ceil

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
