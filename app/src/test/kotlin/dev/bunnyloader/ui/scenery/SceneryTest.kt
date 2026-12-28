package dev.bunnyloader.ui.scenery

import androidx.compose.ui.graphics.Color
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SceneryTest {
    private fun art(scene: Scene) = SceneArt(scene, emptyList())

    @Test fun thePlaceChangesEveryTwoHoursAndPaintedLightsKeepTheirHour() {
        val start = 20_000L * 1440
        var last: Scene? = null
        val seen = mutableSetOf<Scene>()
        for (stay in 0 until 12 * 60) {
            val minutes = start + stay * 120
            val scene = Scene.at(minutes)
            for (later in listOf(1, 60, 119)) assertEquals(scene, Scene.at(minutes + later))
            assertTrue("$last twice", scene != last)
            val hour = (minutes % 1440) / 60
            when (scene.painted) {
                Painted.DAY -> {}
                Painted.DUSK -> assertTrue("$scene at $hour h", hour == 18L || hour == 4L)
                Painted.NIGHT -> assertTrue("$scene at $hour h", hour >= 20 || hour < 4)
            }
            last = scene
            seen += scene
        }
        assertEquals(Scene.entries.toSet(), seen)
    }

    @Test fun everyNightHasTwoDifferentScenesOfItsOwn() {
        for (day in 20_000L until 20_030L) {
            val night = listOf(20L, 22L, 24L, 26L).map { Scene.at(day * 1440 + it * 60) }
                .filter { it.painted == Painted.NIGHT }
            assertEquals(2, night.toSet().size)
        }
    }

    @Test fun someoneWhoAlwaysOpensAtTheSameHourSeesEveryPlace() {
        for (hour in listOf(8L, 13L, 21L)) {
            val seen = (20_000L until 20_120L).map { Scene.at(it * 1440 + hour * 60) }.toSet()
            assertEquals(Scene.entries.filter { it.painted == Painted.DAY }.toSet(), seen.filter { it.painted == Painted.DAY }.toSet())
        }
    }

    @Test fun aSceneOnlyGetsTheLightItWasNotPaintedWith() {
        val dusk = Daylight.at(1110f)
        assertNotNull(dusk.over(Painted.DAY).filter())
        assertNull(dusk.over(Painted.DUSK).filter())
        assertEquals(0f, dusk.over(Painted.DUSK).cover, 0f)
        val midnight = Daylight.at(0f)
        assertEquals(midnight.light, midnight.over(Painted.DUSK).light)
        assertNull(midnight.over(Painted.NIGHT).filter())
        assertTrue("darker than outside", midnight.inside().light.red > midnight.light.red)
    }

    @Test fun theArtHasTheLayersOfEveryScene() {
        val folder = File("../local/launcher-assets/scenery")
        assumeTrue("the art is not in Git", folder.isDirectory)
        for (scene in Scene.entries) {
            val images = List(scene.paces.size) { "$it.png" }.toSet()
            assertEquals(scene.name, images, File(folder, scene.folder).list().orEmpty().toSet())
            assertTrue(scene.name, scene.lights.all { it in 1 until scene.paces.size })
        }
    }

    @Test fun theLightNeverJumpsAndMiddayIsThePaintedArt() {
        fun parts(minute: Int) = Daylight.at((minute % 1440).toFloat()).let {
            val dusk = it.over(Painted.DUSK)
            listOf(it.cover, it.light.red, it.light.green, it.light.blue, it.top.red, it.bottom.red, it.night, dusk.cover, dusk.light.red)
        }
        for (minute in 0 until 1440) {
            parts(minute).zip(parts(minute + 1)).forEach { (a, b) ->
                assertTrue("jump at $minute: $a to $b", abs(a - b) < 0.05f)
            }
        }
        val noon = Daylight.at(720f)
        assertEquals(0f, noon.cover, 0f)
        assertEquals(0f, noon.night, 0f)
        assertEquals(Color.White, noon.light)
        assertNull(noon.filter())
        val midnight = Daylight.at(0f)
        assertEquals(1f, midnight.night, 0f)
        assertNotNull(midnight.filter())
    }

    @Test fun theArtCoversTheScreenDownToTheTabBar() {
        for (height in listOf(300f, 724f, 1424f, 2136f, 2824f)) {
            val scale = Scene.scaleFor(height)
            assertTrue(Scene.HEIGHT * scale >= height)
            assertTrue(scale == 1 || Scene.HEIGHT * (scale - 1) < height)
        }
        assertEquals(1, Scene.scaleFor(-10f))
    }

    @Test fun everyLayerMovesOnePixelAtMostAndLoops() {
        for (scene in Scene.entries) for (layer in scene.paces.indices) {
            val loop = Scene.WIDTH * 5
            var last = Journey.offset(0, scene, layer, 5)
            for (walked in 1L..(loop * 2L)) {
                val offset = Journey.offset(walked, scene, layer, 5)
                assertTrue(offset in 0 until loop)
                assertTrue((offset - last).mod(loop) <= 1)
                last = offset
            }
        }
        assertEquals(
            Journey.offset(0, Scene.TREE, 4, 5),
            Journey.offset(Scene.WIDTH * 5L, Scene.TREE, 4, 5),
        )
    }

    @Test fun theNextPlaceComesInWithTheGround() {
        val journey = Journey().apply { width = 900; scale = 5; show(art(Scene.TREE)) }
        repeat(40) { journey.step() }
        val next = art(Scene.PLAINS)
        journey.headFor(next)
        assertEquals("starts out of the screen", 900f, journey.edge, 0f)
        repeat(1799) {
            val before = journey.edge
            journey.step()
            assertEquals(before - 1f, journey.edge, 0f)
        }
        assertNotSame(next, journey.here)
        journey.step()
        assertSame(next, journey.here)
        assertNull(journey.next)
        // about two minutes on a phone this size
        assertTrue(1800 * journey.stepMillis in 110_000L..130_000L)
    }

    @Test fun theMoonFollowsTheRealPhase() {
        fun lit(age: Double) = moonPixels(age).count { it ushr 24 == 0xFF }
        // full on 2026-12-24 01:28 UTC, new on 2027-01-07 20:24 UTC
        assertEquals(0.5, moonAge(1_798_075_680_000L), 0.03)
        assertEquals(0.0, moonAge(1_799_353_440_000L).let { if (it > 0.5) it - 1 else it }, 0.03)
        assertTrue(lit(0.5) > lit(0.25) && lit(0.25) > lit(0.02))
        val quarter = moonPixels(0.25)
        val side = MOON_RADIUS * 2 + 1
        assertEquals(0xFF, quarter[MOON_RADIUS * side + side - 1] ushr 24)
        assertFalse(quarter[MOON_RADIUS * side] ushr 24 == 0xFF)
        assertEquals(0, quarter[0])
    }
}
