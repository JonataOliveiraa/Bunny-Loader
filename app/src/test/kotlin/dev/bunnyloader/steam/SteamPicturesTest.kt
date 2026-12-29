package dev.bunnyloader.steam

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamPicturesTest {
    private val base = "https://images.steamusercontent.com/ugc"

    private fun preview(order: Long, url: String, type: Long = 0): ByteArray =
        SteamProto.writer().varint(1, 900 + order).varint(2, order).string(3, url).varint(7, type).build()

    private fun item(id: Long, vararg previews: ByteArray): ByteArray {
        val writer = SteamProto.writer().varint(1, 1).varint(2, id).string(16, "Pack")
        for (preview in previews) writer.bytes(51, preview)
        return writer.build()
    }

    @Test fun listsTheImagesOfTheItemInThePostsOrder() {
        val response = SteamProto.writer()
            .bytes(1, item(7, preview(0, "$base/other/")))
            .bytes(1, item(42, preview(2, "$base/c/"), preview(0, "$base/a/"), preview(1, "$base/b/")))
            .build()
        assertEquals(listOf("$base/a/", "$base/b/", "$base/c/"), SteamPictures.parse(response, 42))
        assertEquals(emptyList<String>(), SteamPictures.parse(response, 43))
    }

    @Test fun skipsVideosRepeatsAndForeignHosts() {
        val response = SteamProto.writer().bytes(1, item(
            42, preview(0, "", type = 1), preview(1, "https://example.com/x.png"),
            preview(2, "http://images.steamusercontent.com.evil.test/x/"), preview(3, "$base/a/"), preview(4, "$base/a/"),
        )).build()
        assertEquals(listOf("$base/a/"), SteamPictures.parse(response, 42))
        assertEquals(emptyList<String>(), SteamPictures.parse(SteamProto.writer().bytes(1, item(42)).build(), 42))
    }

    @Test fun cachedFileKeepsTheGifNameAndIsReused() {
        val dir = Files.createTempDirectory("steam-pictures").toFile()
        try {
            val gif = SteamPictures.store(dir, "$base/a/", "GIF89a".encodeToByteArray())
            val png = SteamPictures.store(dir, "$base/b/", byteArrayOf(1, 2, 3, 4))
            assertEquals("gif", gif.extension)
            assertEquals("img", png.extension)
            assertEquals(gif, SteamPictures.file(dir, "$base/a/"))
            assertEquals(2, dir.listFiles()!!.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun pruneDropsTheOldestFirst() {
        val dir = Files.createTempDirectory("steam-pictures").toFile()
        try {
            val files = (1..3).map { n ->
                File(dir, "$n.img").apply { writeBytes(ByteArray(10)); setLastModified(1_000_000L * n) }
            }
            SteamPictures.prune(dir, 20)
            assertFalse(files[0].exists())
            assertTrue(files[1].exists() && files[2].exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
