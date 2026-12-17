package dev.bunnyloader.mods

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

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
        // pack.json dentro de Content não é subpack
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
        // workshop.json gravado com o ID confirmado e link da Steam
        assertTrue(File(a, "workshop.json").readText().contains("123"))
        assertTrue(ma.links.single().url.endsWith("id=123"))
        // reimportar o mesmo subpack mantém o uid (atualiza no lugar)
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
        val out = java.io.ByteArrayOutputStream()
        fun i32(v: Int) { repeat(4) { out.write(v shr (it * 8)) } }
        fun text(t: String) { out.write(t.length); out.write(t.toByteArray()) }
        out.write("XNBw".toByteArray()); out.write(5); out.write(0); i32(0)
        out.write(1); text("Microsoft.Xna.Framework.Content.SoundEffectReader"); i32(0)
        out.write(0); out.write(1)
        val format = java.nio.ByteBuffer.allocate(18).order(java.nio.ByteOrder.LITTLE_ENDIAN)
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
        // Reimport/backfill não sobrescreve ícone válido já presente.
        val other = png.copyOf().also { it[it.lastIndex] = 0 }
        assertFalse(ResourcePackIcon.installSteamIcon(dir, other))
        assertArrayEquals(png, File(dir, "icon.png").readBytes())
        // Ícone quebrado é substituído; preview inválido não instala nada.
        File(dir, "icon.png").writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(ResourcePackIcon.installSteamIcon(dir, png))
        File(dir, "icon.png").delete()
        assertFalse(ResourcePackIcon.installSteamIcon(dir, byteArrayOf(1, 2, 3)))
        assertFalse(File(dir, "icon.png").exists())
    }
}
