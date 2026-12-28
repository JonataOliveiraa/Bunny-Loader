package dev.bunnyloader.resourcepacks

import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.xnb.XnbTextureConverter
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Base64
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class TexturePackFilesTest {
    private fun temporary(test: (File) -> Unit) {
        val dir = Files.createTempDirectory("texture-pack").toFile()
        try { test(dir) } finally { dir.deleteRecursively() }
    }

    @Test fun texturesNeedImagesAndNoScript() = temporary { dir ->
        assertFalse(ResourcePackLayout.hasImages(dir))
        File(dir, "Images").mkdirs()
        File(dir, "Images/NPC_125.png").writeBytes(byteArrayOf(1))
        assertTrue(ResourcePackLayout.hasImages(dir))
    }

    @Test fun convertsPcMetadataAndKeepsIdentityAcrossVersions() = temporary { dir ->
        File(dir, "Content/Images").mkdirs()
        File(dir, "Content/Images/NPC_125.png").writeBytes(byteArrayOf(1))
        File(dir, "pack.json").writeText("""{"Name":"Pack","Author":"TdT","Description":"Sprites","Version":{"major":1,"minor":12}}""")
        File(dir, "workshop.json").writeText("""{"SteamEntryId":3798222774}""")
        val m = ResourcePackConvert.convertPcPack(dir)!!
        assertEquals("Pack", m.name)
        assertEquals("TdT", m.author)
        assertEquals("1.12.0", m.version)
        assertEquals(PackType.TEXTURE, m.packType)
        assertTrue(m.hasValidUid)
        assertTrue(File(dir, "Images/NPC_125.png").isFile)
        assertFalse(File(dir, "Content").exists())
        assertEquals(m, Json.decodeFromString<ModManifest>(File(dir, "manifest.json").readText()))
        File(dir, "manifest.json").delete()
        File(dir, "pack.json").writeText("""{"Name":"Renamed","Author":"TdT","Version":{"major":2,"minor":0}}""")
        assertEquals(m.uid, ResourcePackConvert.convertPcPack(dir)!!.uid)
    }

    @Test fun acceptsCurlyQuotesInPackJson() = temporary { dir ->
        File(dir, "Content/Images").mkdirs()
        File(dir, "Content/Images/Item_1.png").writeBytes(byteArrayOf(1))
        File(dir, "pack.json").writeText(
            "{\u201CName\u201D: \u201C[c/ffa311:Staff]\u201D, \u201CAuthor\u201D: \u2018A\u2019,}",
        )
        val m = ResourcePackConvert.convertPcPack(dir)!!
        assertEquals("[c/ffa311:Staff]", m.name)
        assertEquals("A", m.author)
        assertEquals("[c/ffa311:Staff]", ResourcePackSubpacks.discover(dir).single().name)
    }

    @Test fun preservesBunnyManifestAndFindsWrappedRoot() = temporary { dir ->
        val nested = File(dir, "Pack/Inside").apply { mkdirs() }
        File(nested, "manifest.json").writeText("original")
        File(nested, "pack.json").writeText("invalid")
        assertEquals(nested, ResourcePackLayout.importRoot(dir))
        assertNull(ResourcePackConvert.convertPcPack(nested))
        assertEquals("original", File(nested, "manifest.json").readText())
    }

    @Test fun rejectsPcPackWithoutImages() = temporary { dir ->
        File(dir, "pack.json").writeText("""{"Name":"Empty"}""")
        assertThrows(IllegalArgumentException::class.java) { ResourcePackConvert.convertPcPack(dir) }
        assertFalse(File(dir, "manifest.json").exists())
    }

    @Test fun acceptsOriginalPcDescriptionWithLiteralLineBreaks() = temporary { dir ->
        File(dir, "Content/Images").mkdirs()
        File(dir, "Content/Images/Item_1.png").writeBytes(byteArrayOf(1))
        File(dir, "pack.json").writeText("""{"Name":"Pack","Description":"First line
Second line","Version":{"major":1,"minor":12}}""")
        assertEquals("First line\nSecond line", ResourcePackConvert.convertPcPack(dir)!!.description)
    }

    private fun subpack(dir: File, name: String) {
        File(dir, "Content/Images").mkdirs()
        File(dir, "Content/Images/Item_1.png").writeBytes(byteArrayOf(1))
        File(dir, "pack.json").writeText(
            """{"Name":"$name","Author":"TdT","Version":{"major":1,"minor":0}}""",
        )
    }

    @Test fun discoversSubpacksAndSkipsContent() = temporary { dir ->
        subpack(File(dir, "Base"), "Base")
        subpack(File(dir, "Optional/Dark"), "Dark")
        File(dir, "Base/Content/pack.json").writeText("""{"Name":"Fake"}""")
        File(dir, "readme.txt").writeText("oi")
        val found = ResourcePackSubpacks.discover(dir)
        assertEquals(listOf("Base", "Optional/Dark"), found.map { it.relPath })
        assertEquals(listOf("Base", "Dark"), found.map { it.name })
    }

    @Test fun singlePackDiscoveryIsJustItself() = temporary { dir ->
        subpack(dir, "Solo")
        val found = ResourcePackSubpacks.discover(dir)
        assertEquals(listOf("."), found.map { it.relPath })
    }

    @Test fun subpacksOfSameSteamItemGetDistinctStableUids() = temporary { dir ->
        val a = File(dir, "A").also { subpack(it, "A") }
        val b = File(dir, "B").also { subpack(it, "B") }
        val ma = ResourcePackConvert.convertPcPack(a, identitySuffix = "A", steamId = "123")!!
        val mb = ResourcePackConvert.convertPcPack(b, identitySuffix = "B", steamId = "123")!!
        assertTrue(ma.uid != mb.uid)
        assertTrue(File(a, "workshop.json").readText().contains("123"))
        assertTrue(ma.links.single().url.endsWith("id=123"))
        File(a, "manifest.json").delete()
        assertEquals(
            ma.uid,
            ResourcePackConvert.convertPcPack(a, identitySuffix = "A", steamId = "123")!!.uid,
        )
    }

    @Test fun normalizesVariantStructuresAndCase() = temporary { dir ->
        File(dir, "assets/content/images/nested").mkdirs()
        File(dir, "assets/content/images/nested/Item_1.PNG").writeBytes(byteArrayOf(1))
        File(dir, "Pack.JSON").writeText("""{"Name":"Variant","Author":"A"}""")
        val m = ResourcePackConvert.convertPcPack(dir)!!
        assertEquals(PackType.TEXTURE, m.packType)
        assertTrue(File(dir, "Images/nested/Item_1.PNG").isFile)
    }

    @Test fun normalizesLoosePngs() = temporary { dir ->
        File(dir, "sprites").mkdirs()
        File(dir, "sprites/Item_2.png").writeBytes(byteArrayOf(2))
        File(dir, "pack.json").writeText("""{"Name":"Loose"}""")
        assertEquals(PackType.TEXTURE, ResourcePackConvert.convertPcPack(dir)!!.packType)
        assertTrue(File(dir, "Images/sprites/Item_2.png").isFile)
    }

    @Test fun rejectsCodeInsideResourcePack() = temporary { dir ->
        File(dir, "content/images").mkdirs()
        File(dir, "content/images/Item_1.png").writeBytes(byteArrayOf(1))
        File(dir, "evil.cs").writeText("class Evil {}")
        File(dir, "pack.json").writeText("""{"Name":"Evil"}""")
        assertThrows(IllegalArgumentException::class.java) { ResourcePackConvert.convertPcPack(dir) }
        assertFalse(File(dir, "manifest.json").exists())
    }

    @Test fun steamIdMismatchIsRejected() = temporary { dir ->
        subpack(dir, "Pack")
        File(dir, "workshop.json").writeText("""{"SteamEntryId":999}""")
        assertThrows(IllegalArgumentException::class.java) {
            ResourcePackConvert.convertPcPack(dir, steamId = "123")
        }
    }

    private fun soundXnb(): ByteArray {
        // XNB SoundEffect mínimo: PCM 22050Hz mono 16bit, 4 amostras.
        val out = ByteArrayOutputStream()
        fun i32(v: Int) { repeat(4) { out.write(v shr (it * 8)) } }
        fun text(t: String) { out.write(t.length); out.write(t.toByteArray()) }
        out.write("XNBw".toByteArray()); out.write(5); out.write(0); i32(0)
        out.write(1); text("Microsoft.Xna.Framework.Content.SoundEffectReader"); i32(0)
        out.write(0); out.write(1)
        val format = ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(1).putShort(1).putInt(22050).putInt(44100).putShort(2).putShort(16)
            .putShort(0).array()
        i32(format.size); out.write(format)
        val pcm = byteArrayOf(0, 0, 100, 0, 0, 0, -100, -1)
        i32(pcm.size); out.write(pcm)
        i32(0); i32(0); i32(1)
        val bytes = out.toByteArray()
        val size = bytes.size
        repeat(4) { bytes[6 + it] = (size shr (it * 8)).toByte() }
        return bytes
    }

    @Test fun convertsSoundOnlyPackAndXnbToWav() = temporary { dir ->
        File(dir, "Content/Sounds").mkdirs()
        File(dir, "Content/Sounds/Item_1.xnb").writeBytes(soundXnb())
        File(dir, "Content/Music").mkdirs()
        File(dir, "Content/Music/Music_1.ogg").writeBytes(byteArrayOf(1))
        File(dir, "pack.json").writeText("{\"Name\":\"Sons\",\"Author\":\"A\"}")
        val m = ResourcePackConvert.convertPcPack(dir)!!
        assertEquals(PackType.SOUND, m.packType)
        assertEquals("sound", m.type)
        assertTrue(ResourcePackLayout.hasSounds(dir))
        val wav = File(dir, "Sounds/Item_1.wav")
        assertTrue(wav.isFile)
        assertEquals("RIFF", String(wav.readBytes().copyOfRange(0, 4)))
        assertFalse(File(dir, "Sounds/Item_1.xnb").exists())
        assertTrue(File(dir, "Music/Music_1.ogg").isFile)
    }

    @Test fun menuMusicPackWithCoverIsSoundNotTexture() = temporary { dir ->
        File(dir, "Content/Music").mkdirs()
        File(dir, "Content/Music/Music_6.ogg").writeBytes(byteArrayOf(1))
        File(dir, "icon.png").writeBytes(byteArrayOf(2))
        File(dir, "pack.json").writeText("{\"Name\":\"Menu Music\",\"Author\":\"A\"}")
        val m = ResourcePackConvert.convertPcPack(dir)!!
        assertEquals(PackType.SOUND, m.packType)
        assertEquals("sound", m.type)
        assertEquals("Sons", m.category)
        assertFalse(ResourcePackLayout.hasImages(dir))
        assertTrue(File(dir, "icon.png").isFile)
    }

    @Test fun mixedTextureAndSoundPackKeepsBoth() = temporary { dir ->
        File(dir, "content/images").mkdirs()
        File(dir, "content/images/Item_1.png").writeBytes(byteArrayOf(1))
        File(dir, "content/sounds").mkdirs()
        File(dir, "content/sounds/Menu_Tick.wav").writeBytes(byteArrayOf(1))
        File(dir, "pack.json").writeText("{\"Name\":\"Misto\"}")
        val m = ResourcePackConvert.convertPcPack(dir)!!
        assertEquals(PackType.SOUND, m.packType)
        assertEquals("sound+texture", m.type)
        assertEquals(setOf(PackType.SOUND, PackType.TEXTURE), m.packTypes)
        assertTrue(File(dir, "Images/Item_1.png").isFile)
        assertTrue(File(dir, "Sounds/Menu_Tick.wav").isFile)
    }

    @Test fun looseAudioBecomesEffectButMusicStaysMusic() = temporary { dir ->
        File(dir, "extras").mkdirs()
        File(dir, "extras/Grab.ogg").writeBytes(byteArrayOf(1))
        File(dir, "Content/Music").mkdirs()
        File(dir, "Content/Music/Music_3.mp3").writeBytes(byteArrayOf(1))
        File(dir, "pack.json").writeText("{\"Name\":\"Solto\"}")
        val m = ResourcePackConvert.convertPcPack(dir)!!
        assertEquals(PackType.SOUND, m.packType)
        assertTrue(File(dir, "Sounds/extras/Grab.ogg").isFile)
        assertTrue(File(dir, "Music/Music_3.mp3").isFile)
    }

    @Test fun steamPreviewBecomesIconOnlyWhenMissingOrBroken() = temporary { dir ->
        val png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=",
        )
        assertTrue(ResourcePackIcon.installSteamIcon(dir, png))
        assertArrayEquals(png, File(dir, "icon.png").readBytes())
        val other = png.copyOf().also { it[it.lastIndex] = 0 }
        assertFalse(ResourcePackIcon.installSteamIcon(dir, other))
        assertArrayEquals(png, File(dir, "icon.png").readBytes())
        File(dir, "icon.png").writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(ResourcePackIcon.installSteamIcon(dir, png))
        File(dir, "icon.png").delete()
        assertFalse(ResourcePackIcon.installSteamIcon(dir, byteArrayOf(1, 2, 3)))
        assertFalse(File(dir, "icon.png").exists())
    }

    private fun textureXnb(
        format: Int, width: Int, height: Int, pixels: ByteArray, reader: String = "Texture2DReader",
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun i32(v: Int) { repeat(4) { out.write(v shr (it * 8)) } }
        out.write("XNBw".toByteArray()); out.write(5); out.write(0); i32(0)
        val name = "Microsoft.Xna.Framework.Content.$reader"
        out.write(1); out.write(name.length); out.write(name.toByteArray()); i32(0)
        out.write(0); out.write(1)
        i32(format); i32(width); i32(height); i32(1); i32(pixels.size); out.write(pixels)
        val bytes = out.toByteArray()
        repeat(4) { bytes[6 + it] = (bytes.size shr (it * 8)).toByte() }
        return bytes
    }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun readsXnbTextureWithStraightAlpha() {
        val t = XnbTextureConverter.read(textureXnb(0, 3, 1, bytes(
            255, 0, 0, 255, 64, 32, 0, 128, 9, 9, 9, 0,
        )))
        assertEquals(3, t.width)
        assertEquals(0xFFFF0000.toInt(), t.argb(0, 0))
        assertEquals(0x80804000.toInt(), t.argb(1, 0))
        assertEquals(0, t.argb(2, 0))
    }

    @Test fun readsDxt1XnbTexture() {
        // red and blue ends, first row uses indexes 0 1 2 3
        val t = XnbTextureConverter.read(textureXnb(4, 4, 4, bytes(0x00, 0xF8, 0x1F, 0x00, 0xE4, 0, 0, 0)))
        assertEquals(
            listOf(0xFFFF0000, 0xFF0000FF, 0xFFAA0055, 0xFF5500AA).map { it.toInt() },
            (0..3).map { t.argb(it, 0) },
        )
        assertEquals(0xFFFF0000.toInt(), t.argb(3, 3))
    }

    @Test fun refusesXnbThatIsNotATexture() {
        assertThrows(IllegalArgumentException::class.java) {
            XnbTextureConverter.read(textureXnb(0, 1, 1, ByteArray(4), reader = "SoundEffectReader"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            XnbTextureConverter.read(textureXnb(0, 2, 2, ByteArray(4)))
        }
    }

    @Test fun pngWinsOverXnbWithTheSameName() = temporary { dir ->
        File(dir, "Content/Images").mkdirs()
        File(dir, "Content/Images/Item_1.png").writeBytes(byteArrayOf(7))
        File(dir, "Content/Images/Item_1.xnb").writeBytes(textureXnb(0, 1, 1, ByteArray(4)))
        File(dir, "pack.json").writeText("{\"Name\":\"Os dois\"}")
        assertEquals("texture", ResourcePackConvert.convertPcPack(dir)!!.type)
        assertArrayEquals(byteArrayOf(7), File(dir, "Images/Item_1.png").readBytes())
        assertFalse(File(dir, "Images/Item_1.xnb").exists())
    }

    @Test fun brokenXnbTextureExplainsWhyUnlessTheRestInstalls() = temporary { dir ->
        val only = File(dir, "only/Content/Images").apply { mkdirs() }
        File(only, "Item_1.xnb").writeBytes(byteArrayOf(1, 2, 3))
        File(dir, "only/pack.json").writeText("{\"Name\":\"Quebrado\"}")
        val error = assertThrows(IllegalArgumentException::class.java) {
            ResourcePackConvert.convertPcPack(File(dir, "only"))
        }
        assertTrue(error.message, "Item_1.xnb: not an XNB file" in error.message!!)

        File(dir, "mixed/Content/Images").mkdirs()
        File(dir, "mixed/Content/Images/Item_1.xnb").writeBytes(byteArrayOf(1, 2, 3))
        File(dir, "mixed/Content/Music").mkdirs()
        File(dir, "mixed/Content/Music/Music_1.ogg").writeBytes(byteArrayOf(1))
        File(dir, "mixed/pack.json").writeText("{\"Name\":\"Misto\"}")
        assertEquals("sound", ResourcePackConvert.convertPcPack(File(dir, "mixed"))!!.type)
    }
}
