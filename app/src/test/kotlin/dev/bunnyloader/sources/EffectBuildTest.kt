package dev.bunnyloader.sources

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EffectBuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val past = System.currentTimeMillis() - 60_000

    private fun mod(stamp: String = "bl-fx 1\nok 00\n11 Effects/Wave.fx\n22 Effects/Shared/Noise.fxh\n"): File {
        val dir = folder.newFolder("mod")
        fun file(path: String, text: String) = File(dir, path).apply { parentFile!!.mkdirs(); writeText(text) }.setLastModified(past)
        file("Effects/Wave.fx", "technique")
        file("Effects/Shared/Noise.fxh", "float")
        file("bin/fx/Effects/Wave.fxc", "bytes")
        file("bin/fx/Effects/Wave.fxc.build", stamp)
        return dir
    }

    private fun current(dir: File, strict: Boolean = true) = EffectBuild("Mod", dir.path, strict).looksCurrent()

    @Test
    fun aCompiledEffectIsCurrent() = assertTrue(current(mod()))

    @Test
    fun aModWithoutEffectsIsCurrent() = assertTrue(current(folder.newFolder("empty")))

    @Test
    fun aNewEffectIsNotCurrent() {
        val dir = mod()
        File(dir, "Effects/New.fx").writeText("technique")
        assertFalse(current(dir))
    }

    @Test
    fun aCompiledFileNextToItWins() {
        val dir = mod()
        File(dir, "Effects/New.fx").writeText("technique")
        File(dir, "Effects/New.fxc").writeText("bytes")
        assertTrue(current(dir))
    }

    @Test
    fun anEditedIncludeIsNotCurrent() {
        val dir = mod()
        File(dir, "Effects/Shared/Noise.fxh").setLastModified(past + 5000)
        assertFalse(current(dir))
    }

    @Test
    fun anotherCompilerIsNotCurrent() = assertFalse(current(mod("bl-fx 0\nok 00\n11 Effects/Wave.fx\n")))

    @Test
    fun aFailureIsRetriedOnlyInAModWithSources() {
        val dir = mod("bl-fx 1\nfailed\n11 Effects/Wave.fx\n")
        assertFalse(current(dir))
        assertTrue(current(dir, strict = false))
    }

    @Test
    fun aFileThatOthersIncludeIsCurrent() = assertTrue(current(mod("bl-fx 1\nnone\n11 Effects/Wave.fx\n")))

    @Test
    fun aMissingIncludeThatArrivedIsNotCurrent() {
        val dir = mod("bl-fx 1\nfailed\n11 Effects/Wave.fx\n- Effects/Later.fxh\n")
        assertTrue(current(dir, strict = false))
        File(dir, "Effects/Later.fxh").writeText("float")
        assertFalse(current(dir, strict = false))
    }

    @Test
    fun theIntentFormKeepsEverything() {
        val build = EffectBuild("Mod", "/mods/a", true)
        assertEquals(build, EffectBuild.decode(build.encode()))
    }
}
