package dev.bunnyloader.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

// same numbers as the PC menu (Main.DrawMenu, 1.4.6.2), one step per 1/60 s
internal class LogoSway {
    var rotation by mutableFloatStateOf(0f)
        private set
    var scale by mutableFloatStateOf(MIN_SCALE)
        private set
    private var turnSpeed = 1f
    private var turnDirection = -1f
    private var growSpeed = 1f
    private var growDirection = 1f
    private var pending = 0L

    fun advance(nanos: Long) {
        pending += nanos.coerceIn(0L, MAX_CATCH_UP)
        while (pending >= STEP) {
            pending -= STEP
            step()
        }
    }

    fun step() {
        rotation += turnSpeed * 4e-6f
        if (rotation > MAX_TURN) turnDirection = -1f else if (rotation < -MAX_TURN) turnDirection = 1f
        turnSpeed = (turnSpeed + turnDirection).coerceIn(-20f, 20f)
        scale += growSpeed * 9e-6f
        if (scale > MAX_SCALE) growDirection = -1f else if (scale < MIN_SCALE) growDirection = 1f
        growSpeed = (growSpeed + growDirection).coerceIn(-50f, 50f)
    }

    companion object {
        const val MAX_TURN = 0.08f
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 1.35f
        const val STEP = 1_000_000_000L / 60
        private const val MAX_CATCH_UP = STEP * 6
    }
}
