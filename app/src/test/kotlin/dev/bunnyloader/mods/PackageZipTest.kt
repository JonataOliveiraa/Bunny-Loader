package dev.bunnyloader.mods

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageZipTest {
    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun temporary(test: (File) -> Unit) {
        val dir = Files.createTempDirectory("package-zip").toFile()
        try { test(dir) } finally { dir.deleteRecursively() }
    }

    @Test fun extractsNormalPack() = temporary { dir ->
        val count = PackageZip.extract(
            ByteArrayInputStream(
                zipOf(mapOf("pack.json" to "{}".encodeToByteArray(),
                    "Content/Images/Item_1.png" to byteArrayOf(1, 2, 3))),
            ),
            dir,
        )
        assertEquals(2, count)
        assertTrue(File(dir, "Content/Images/Item_1.png").isFile)
    }

    @Test fun rejectsZipSlipAndAbsolutePaths() = temporary { dir ->
        for (name in listOf("../evil.txt", "a/../../evil.txt", "/tmp/evil.txt",
            "..\\evil.txt", "C:\\evil.txt")) {
            assertThrows(name, IllegalArgumentException::class.java) {
                PackageZip.extract(
                    ByteArrayInputStream(zipOf(mapOf(name to byteArrayOf(1)))),
                    dir,
                )
            }
            assertTrue(!File(dir.parentFile, "evil.txt").exists())
        }
    }

    @Test fun rejectsTooManyEntries() = temporary { dir ->
        val entries = (0..PackageZip.MAX_ENTRIES).associate { "f$it.txt" to byteArrayOf(1) }
        assertThrows(IllegalArgumentException::class.java) {
            PackageZip.extract(ByteArrayInputStream(zipOf(entries)), dir)
        }
    }
}
