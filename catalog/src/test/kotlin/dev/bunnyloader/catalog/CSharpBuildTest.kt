package dev.bunnyloader.catalog

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class CSharpBuildTest {
    @get:Rule val temp = TemporaryFolder()

    private val manifest = """{"uid":"12345678-1234-1234-1234-123456789abc","id":"Test","version":"1.0.0","name":"Test","blVersion":3}"""
    private val compiledDll = byteArrayOf(77, 90, 1, 2)
    private val seen = mutableListOf<Set<String>>()

    private fun pack(vararg entries: Pair<String, String>): File {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, text) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return File(temp.root, "Test.bl").apply { writeBytes(out.toByteArray()) }
    }

    private fun builder(report: CompilerRuntime.Report = report("compiled")) = CSharpBuild({ entry ->
        val root = entry.parentFile
        seen += root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.toSet()
        if (report.success) File(root, "bin/Test.dll").apply { parentFile.mkdirs() }.writeBytes(compiledDll)
        report
    }, temp.newFolder("work"))

    private fun report(status: String, errors: List<String> = emptyList()) =
        CompilerRuntime.Report(status, "no stamp", 5, 2, 10, errors, emptyList())

    private fun names(file: File) = ZipFile(file).use { zip -> zip.entries().asSequence().map { it.name }.toSet() }

    @Test
    fun sourcePackageShipsOnlyTheDll() {
        val file = pack(
            "manifest.json" to manifest,
            "Test.cs" to "public class Test : Mod {}",
            "Items/Sword.cs" to "class Sword {}",
            "Images/Sword.png" to "png",
            "bin/Test.dll" to "old",
            "bin/Test.build.json" to "{}",
            "obj/cache" to "x",
            "Test.csproj" to "<Project/>",
            ".gitignore" to "bin/",
        )
        val outcome = builder().prepare(file) {}

        assertEquals(setOf("manifest.json", "Test.cs", "Items/Sword.cs", "Images/Sword.png"), seen.single())
        assertEquals(setOf("manifest.json", "Images/Sword.png", "Test.dll"), names(file))
        ZipFile(file).use { zip -> assertArrayEquals(compiledDll, zip.getInputStream(zip.getEntry("Test.dll")).readBytes()) }
        assertEquals("Test.dll", outcome.info!!["dll"].toString().trim('"'))
    }

    @Test
    fun compiledPackageStaysTheSame() {
        val file = pack("manifest.json" to manifest, "Test.dll" to "dll", "icon.png" to "png")
        val before = file.readBytes()
        val outcome = builder().prepare(file) {}

        assertNull(outcome.info)
        assertTrue(seen.isEmpty())
        assertArrayEquals(before, file.readBytes())
    }

    @Test
    fun leftoversGoEvenWithoutSources() {
        val file = pack("manifest.json" to manifest, "Test.dll" to "dll", "bin/Test.dll" to "old", ".DS_Store" to "x", "port.json" to "{}")
        val outcome = builder().prepare(file) {}

        assertNull(outcome.info)
        assertTrue(seen.isEmpty())
        assertEquals(setOf("manifest.json", "Test.dll"), names(file))
    }

    @Test
    fun compileErrorKeepsThePackage() {
        val file = pack("manifest.json" to manifest, "Test.cs" to "class Test {")
        val before = file.readBytes()
        try {
            builder(report("failed", listOf("Test.cs(1,13): error CS1513: } expected"))).prepare(file) {}
            fail("deveria recusar")
        } catch (e: Fail) {
            assertTrue(e.message, "CS1513" in e.message.orEmpty())
        }
        assertArrayEquals(before, file.readBytes())
    }
}
