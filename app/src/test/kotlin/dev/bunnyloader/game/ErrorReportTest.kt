package dev.bunnyloader.game

import bunny.ErrorReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorReportTest {
    private val uid = "a1c94e07-52d3-4f8b-8e16-9b7d3c2f6a40"
    private val installed = mapOf(
        "ExampleMod" to "Example Mod", "Boom" to "Boom Mod", uid to "Boom Mod", "T" to "Letter", "3" to "Three",
    )

    private fun report(vararg lines: String) = ErrorReport(lines.joinToString("\n", postfix = "\n"), installed)

    private fun ErrorReport.has(mods: List<String>, body: String) {
        assertEquals(mods, mods())
        assertEquals(body, body())
    }

    @Test fun loggerErrorNamesTheMod() {
        val report = report("[mod] [Boom] it broke")
        report.has(listOf("Boom Mod"), "it broke")
        assertTrue(report.fromMod())
    }

    @Test fun contentNameNamesTheMod() {
        report("[mod] buff ExampleMod/ExampleBuff: SetStaticDefaults threw: X")
            .has(listOf("Example Mod"), "buff ExampleMod/ExampleBuff: SetStaticDefaults threw: X")
        report("[mod] ExampleMod/ExampleSword.Shoot threw: X").has(
            listOf("Example Mod"), "ExampleMod/ExampleSword.Shoot threw: X")
    }

    @Test fun compileErrorSwapsTheUidForTheName() {
        report("[mod] mod $uid: src/A.cs(3,5): error CS0103", "[mod] mod $uid: Boom did not compile (1 error(s))")
            .has(listOf("Boom Mod"), "src/A.cs(3,5): error CS0103\nBoom did not compile (1 error(s))")
    }

    @Test fun nativeLoadErrorSwapsTheUidToo() {
        val report = report("mod $uid failed to load (/x/Boom.cs)")
        report.has(listOf("Boom Mod"), "failed to load (/x/Boom.cs)")
        assertTrue(report.fromMod())
    }

    @Test fun genericsAndIndexesAreNotMods() {
        val report = report("[mod] hook Item[3].Use: System.Exception: no", "  at Some.Bar[T](T v)", "  at Some.Grid[,].Get()")
        report.has(emptyList(), "hook Item[3].Use: System.Exception: no\n  at Some.Bar[T](T v)\n  at Some.Grid[,].Get()")
        assertFalse(report.fromMod())
    }

    @Test fun stackTraceNamesTheModWhenTheHeaderDoesNot() {
        val trace = arrayOf("[mod] hook Player.Update: System.Exception: no", "  at Terraria.Player.Update()", "  at Boom.Hooks.Update()")
        assertEquals(listOf("Boom Mod"), report(*trace).mods())
        assertEquals(listOf("Example Mod"), report("[mod] [ExampleMod] x", "  at Boom.Hooks.Update()").mods())
    }

    @Test fun everyErrorStaysInTheBody() {
        report("mod items: no item table found", "[mod] mod buffs off", "[mod] [Boom] one", "[mod] [ExampleMod] two", "[mod] [Boom] three")
            .has(listOf("Boom Mod", "Example Mod"),
                "mod items: no item table found\nmod buffs off\nBoom Mod: one\nExample Mod: two\nBoom Mod: three")
    }

    @Test fun loaderErrorsAreNotFromAMod() {
        val report = report("mod items: no item table found (0 of 12)")
        report.has(emptyList(), "mod items: no item table found (0 of 12)")
        assertFalse(report.fromMod())
    }

    @Test fun packFolderNamesTheMod() {
        assertEquals(listOf("Boom Mod"),
            report("mod content: texture does not open: /sdcard/x/bunny_packs/$uid/content/a.png").mods())
    }

    @Test fun unknownModKeepsItsTag() {
        val report = report("[mod] [Ghost] it broke", "[mod] Ghost/Sword.Shoot threw: X")
        report.has(emptyList(), "[Ghost] it broke\nGhost/Sword.Shoot threw: X")
        assertTrue(report.fromMod())
    }

    @Test fun emptyLogIsEmpty() = report("").has(emptyList(), "")
}
