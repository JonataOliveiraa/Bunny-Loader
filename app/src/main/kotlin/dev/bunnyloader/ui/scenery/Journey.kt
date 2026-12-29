package dev.bunnyloader.ui.scenery

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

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
