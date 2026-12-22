package dev.bunnyloader.game

import bunny.ErrorReport
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorReportTest {
    private val uid = "a1c94e07-52d3-4f8b-8e16-9b7d3c2f6a40"
    private val installed = mapOf(
        "ExampleMod" to "Example Mod", "Boom" to "Boom Mod", uid to "Boom Mod", "T" to "Letter", "3" to "Three",
    )

    private fun check(fromMod: Boolean, body: String, vararg lines: String) {
        val report = ErrorReport(lines.joinToString("\n", postfix = "\n"), installed)
        assertEquals(body, report.body())
        assertEquals(fromMod, report.fromMod())
    }

    @Test fun loggerErrorNamesTheMod() = check(true, "Boom Mod: it broke", "[mod] [Boom] it broke")

    @Test fun contentNameIsFromAMod() {
        check(true, "buff ExampleMod/ExampleBuff: SetStaticDefaults threw: X",
            "[mod] buff ExampleMod/ExampleBuff: SetStaticDefaults threw: X")
        check(true, "ExampleMod/ExampleSword.Shoot threw: X", "[mod] ExampleMod/ExampleSword.Shoot threw: X")
    }

    @Test fun compileErrorSwapsTheUidForTheName() = check(true,
        "Boom Mod: src/A.cs(3,5): error CS0103\nBoom Mod: Boom did not compile (1 error(s))",
        "[mod] mod $uid: src/A.cs(3,5): error CS0103", "[mod] mod $uid: Boom did not compile (1 error(s))")

    @Test fun nativeLoadErrorSwapsTheUidToo() =
        check(true, "Boom Mod: failed to load (/x/Boom.cs)", "mod $uid failed to load (/x/Boom.cs)")

    @Test fun genericsAndIndexesAreNotMods() = check(false,
        "hook Item[3].Use: System.Exception: no\n  at Some.Bar[T](T v)\n  at Some.Grid[,].Get()",
        "[mod] hook Item[3].Use: System.Exception: no", "  at Some.Bar[T](T v)", "  at Some.Grid[,].Get()")

    @Test fun stackTraceTellsItIsFromAMod() = check(true,
        "hook Player.Update: System.Exception: no\n  at Terraria.Player.Update()\n  at Boom.Hooks.Update()",
        "[mod] hook Player.Update: System.Exception: no", "  at Terraria.Player.Update()", "  at Boom.Hooks.Update()")

    @Test fun everyErrorStaysInTheBody() = check(true,
        "mod items: no item table found\nmod buffs off\nBoom Mod: one\nExample Mod: two\nBoom Mod: three",
        "mod items: no item table found", "[mod] mod buffs off", "[mod] [Boom] one", "[mod] [ExampleMod] two", "[mod] [Boom] three")

    @Test fun loaderErrorsAreNotFromAMod() =
        check(false, "mod items: no item table found (0 of 12)", "mod items: no item table found (0 of 12)")

    @Test fun packFolderIsFromAMod() {
        val line = "mod content: texture does not open: /sdcard/x/bunny_packs/$uid/content/a.png"
        check(true, line, line)
    }

    @Test fun unknownModKeepsItsTag() {
        check(true, "[Ghost] it broke", "[mod] [Ghost] it broke")
        check(false, "Ghost/Sword.Shoot threw: X", "[mod] Ghost/Sword.Shoot threw: X")
    }

    @Test fun emptyLogIsEmpty() = check(false, "", "")
}
