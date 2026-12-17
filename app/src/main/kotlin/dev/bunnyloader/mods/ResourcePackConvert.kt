package dev.bunnyloader.mods

import android.util.Log
import java.io.File
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object ResourcePackConvert {
    fun convertPcPack(
        root: File,
        identitySuffix: String? = null,
        steamId: String? = null,
    ): ModManifest? {
        if (Catalog.MANIFESTS.any { File(root, it).isFile }) return null
        ResourcePackNormalize.normalize(root)
        val source = File(root, "pack.json").takeIf { it.isFile } ?: return null
        val pc = ResourcePackJson.parse(source.readText())
        fun text(key: String) = (pc[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val name = text("Name")
        val author = text("Author")
        require(name.isNotBlank()) { "pack.json sem Name" }
        val images = ResourcePackLayout.hasImages(root)
        val fonts = convertPcFonts(root)
        val sounds = convertPcSounds(root, images || fonts)
        require(images || fonts || sounds) {
            "resource pack sem PNGs em Content/Images, fontes em Content/Fonts " +
                "nem sons em Content/Sounds ou Content/Music"
        }
        val version = pc["Version"] as? JsonObject
        val major = (version?.get("major") as? JsonPrimitive)?.intOrNull ?: 1
        val minor = (version?.get("minor") as? JsonPrimitive)?.intOrNull ?: 0
        require(major >= 0 && minor >= 0) { "versão inválida em pack.json" }
        val workshopFile = File(root, "workshop.json")
        val declared = workshopFile.takeIf { it.isFile }?.let {
            runCatching { ResourcePackJson.parse(it.readText())["SteamEntryId"]?.jsonPrimitive?.content }
                .getOrNull()?.takeIf { id -> id.isNotEmpty() && id.all(Char::isDigit) }
        }
        if (steamId != null && declared != null) {
            require(declared.trimStart('0') == steamId.trimStart('0')) {
                "o pacote diz ser do item Steam $declared, mas o download foi do item $steamId"
            }
        }
        val workshop = steamId ?: declared
        if (steamId != null && !workshopFile.isFile) {
            workshopFile.writeText("""{"SteamEntryId":$steamId}""")
        }
        val baseIdentity = workshop?.let { "steam-workshop:$it" }
            ?: "pc-resource-pack:$author\n$name"
        val identity = identitySuffix?.let { "$baseIdentity:sub:$it" } ?: baseIdentity
        val uid = UUID.nameUUIDFromBytes(identity.toByteArray(Charsets.UTF_8)).toString()
        val kinds = buildList {
            if (sounds) add("sound")
            if (images) add("texture")
            if (fonts) add("font")
        }
        val primary = kinds.first()
        val manifest = ModManifest(
            uid = uid, id = "$primary-$uid", name = name, version = "$major.$minor.0",
            author = author, type = kinds.joinToString("+"),
            category = when (primary) {
                "texture" -> "Texturas"
                "sound" -> "Sons"
                else -> "Fontes"
            },
            description = text("Description"), blVersion = ModRepository.BL_VERSION,
            links = workshop?.let { listOf(PackLink("Steam Workshop", "https://steamcommunity.com/sharedfiles/filedetails/?id=$it")) }.orEmpty(),
        )
        ResourcePackLayout.childIgnoreCase(root, "Content")?.let { pcContent ->
            for (child in pcContent.listFiles().orEmpty()) {
                if (child.name.lowercase() in setOf("images", "fonts", "sounds", "music")) continue
                val target = File(root, child.name)
                if (!target.exists()) child.renameTo(target)
            }
            pcContent.walkBottomUp().forEach {
                if (it.isDirectory && it.listFiles().isNullOrEmpty()) it.delete()
            }
        }
        File(root, "manifest.json").writeText(ResourcePackLayout.json.encodeToString(manifest))
        return manifest
    }


    private fun convertPcFonts(root: File): Boolean {
        val folder = ResourcePackLayout.fonts(root) ?: return false
        val (converted, failures) = XnbFontConverter.convertFolder(folder)
        failures.forEach { Log.w(ResourcePackLayout.TAG, "resource pack font: $it") }
        if (converted == 0 && failures.isNotEmpty() && !ResourcePackLayout.hasImages(root)) {
            throw IllegalArgumentException("fontes do resource pack não converteram: ${failures.joinToString("; ")}")
        }
        return ResourcePackLayout.hasFonts(root)
    }

    private fun convertPcSounds(root: File, hasOtherKind: Boolean): Boolean {
        var converted = 0
        val failures = mutableListOf<String>()
        for (folder in listOfNotNull(ResourcePackLayout.sounds(root), ResourcePackLayout.music(root))) {
            val (done, failed) = XnbSoundConverter.convertFolder(folder)
            converted += done
            failures += failed
        }
        failures.forEach { Log.w(ResourcePackLayout.TAG, "resource pack sound: $it") }
        if (converted == 0 && failures.isNotEmpty() && !hasOtherKind && !ResourcePackLayout.hasSounds(root)) {
            throw IllegalArgumentException(
                "sons do resource pack não converteram: ${failures.joinToString("; ")}",
            )
        }
        return ResourcePackLayout.hasSounds(root)
    }

    }
