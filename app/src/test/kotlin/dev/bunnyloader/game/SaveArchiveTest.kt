package dev.bunnyloader.game

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SaveArchiveTest {
    private fun inTemp(test: (File) -> Unit) {
        val dir = Files.createTempDirectory("save-transfer").toFile()
        try {
            test(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun renamesMapsAndSidecarsAlongWithThePlayer() = inTemp { dir ->
        val player = File(dir, "Luá.plr").apply { writeText("player") }
        File(dir, "Luá.plr.bl.json").writeText("side")
        val maps = File(dir, "Luá").apply { mkdir() }
        File(maps, "81.map").writeText("map")
        File(maps, "unrelated").writeText("skip")
        val bytes = ByteArrayOutputStream()
        SaveArchive.write(player, bytes)
        val temp = File(dir, "temp").apply { mkdir() }
        val main = SaveArchive.unpack(bytes.toByteArray().inputStream(), temp, ".plr")
        SaveArchive.install(main, dir, ".plr")
        assertArrayEquals(player.readBytes(), File(dir, "Luá_2.plr").readBytes())
        assertEquals("map", File(dir, "Luá_2/81.map").readText())
        assertEquals("side", File(dir, "Luá_2.plr.bl.json").readText())
        assertFalse(File(dir, "Luá_2/unrelated").exists())
    }

    @Test fun acceptsWorldInFolderAndPreservesTileData() = inTemp { dir ->
        val files = zip("Worlds/Home.wld", "Worlds/Home.wld.tiles.bl")
        val temp = File(dir, "temp").apply { mkdir() }
        val main = SaveArchive.unpack(files.inputStream(), temp, ".wld")
        SaveArchive.install(main, dir, ".wld")
        assertTrue(File(dir, "Home.wld").exists())
        assertTrue(File(dir, "Home.wld.tiles.bl").exists())
    }

    @Test fun rejectsEscapesConflictingNamesAndUnrelatedFiles() = inTemp { dir ->
        val cases = listOf(
            zip("../escape.wld"), zip("/escape.wld"), zip("..\\escape.wld"),
            zip("a.plr", "A.plr"), zip("a.plr", "b/1.map"), zip("a.plr", "lib.so"),
        )
        for ((i, data) in cases.withIndex()) {
            val temp = File(dir, "$i").apply { mkdir() }
            val ext = if (i < 3) ".wld" else ".plr"
            assertTrue(runCatching { SaveArchive.unpack(data.inputStream(), temp, ext) }.isFailure)
        }
        assertFalse(File(dir, "escape.wld").exists())
    }

    @Test fun invalidSaveDoesNotReplaceTheOriginal() = inTemp { dir ->
        val worlds = File(dir, "Worlds").apply { mkdir() }
        val original = File(worlds, "a.wld").apply { writeText("original") }
        val picked = SaveFiles.Picked("a.zip") { zip("a.wld").inputStream() }
        assertTrue(SaveFiles.importAt(dir, SaveFiles.Kind.WORLD, listOf(picked)).single().isFailure)
        assertEquals("original", original.readText())
        assertEquals(listOf("a.wld"), worlds.list()!!.toList())
    }

    @Test fun repeatedCopiesCompareMapsAndKeepExistingPlayers() = inTemp { dir ->
        val temp = File(dir, "temp").apply { mkdir() }
        val player = File(temp, "Hero.plr").apply { writeText("character") }
        File(dir, "Hero.plr").writeText("other")
        SaveArchive.stageMaps(player, listOf(SaveFiles.Picked("a.map") { "new".byteInputStream() }))
        assertFalse(SaveArchive.alreadyCopied(player, dir, ".plr"))
        File(dir, "Hero_2.plr").writeText("character")
        val maps = File(dir, "Hero_2").apply { mkdir() }
        val map = File(maps, "a.map").apply { writeText("old") }
        assertFalse(SaveArchive.alreadyCopied(player, dir, ".plr"))
        map.writeText("new")
        assertTrue(SaveArchive.alreadyCopied(player, dir, ".plr"))
        assertEquals("other", File(dir, "Hero.plr").readText())
    }

    @Test fun refusesMapPathsOutsideThePlayerFolder() = inTemp { dir ->
        val player = File(dir, "Player.plr").apply { writeText("character") }
        val bad = SaveFiles.Picked("../bad.map") { "bad".byteInputStream() }
        assertTrue(runCatching { SaveArchive.stageMaps(player, listOf(bad)) }.isFailure)
        assertFalse(File(dir, "bad.map").exists())
    }

    private fun zip(vararg names: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(1)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
