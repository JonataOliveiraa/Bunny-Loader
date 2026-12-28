package dev.bunnyloader.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoSwayTest {
    @Test fun swaysBothWaysAndBreathesInsideTheVanillaLimits() {
        val sway = LogoSway()
        val turns = mutableListOf<Float>()
        val scales = mutableListOf<Float>()
        repeat(60 * 180) { sway.step(); turns += sway.rotation; scales += sway.scale }
        assertEquals(LogoSway.MAX_TURN, turns.max(), 0.002f)
        assertEquals(-LogoSway.MAX_TURN, turns.min(), 0.002f)
        assertEquals(LogoSway.MAX_SCALE, scales.max(), 0.015f)
        assertEquals(LogoSway.MIN_SCALE, scales.min(), 0.015f)
    }

    @Test fun speedDependsOnTimeAndNotOnTheScreenRate() {
        val slow = LogoSway().apply { repeat(600) { advance(LogoSway.STEP) } }
        val fast = LogoSway().apply { repeat(1200) { advance(LogoSway.STEP / 2) } }
        assertEquals(slow.scale, fast.scale, 1e-4f)
        assertEquals(slow.rotation, fast.rotation, 1e-5f)
        assertTrue(slow.scale > 1f)
    }

    @Test fun aLongPauseDoesNotMakeTheLogoJump() {
        val sway = LogoSway().apply { repeat(600) { step() } }
        val before = sway.scale
        sway.advance(60_000_000_000L)
        assertEquals(before, sway.scale, 0.005f)
    }
}
