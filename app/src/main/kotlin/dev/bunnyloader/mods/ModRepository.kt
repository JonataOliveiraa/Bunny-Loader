package dev.bunnyloader.mods

import android.content.Context
import android.net.Uri
import dev.bunnyloader.resourcepacks.ResourcePackLayout
import dev.bunnyloader.sources.EffectBuild
import dev.bunnyloader.sources.SourceBuild
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ModRepository(private val context: Context) {
    val modsDir: File = packsDir(context).also { migrateFrom(File(context.filesDir, "mods"), it) }
    private val prefs = context.getSharedPreferences("mods", Context.MODE_PRIVATE)
    private val orderPrefs = context.getSharedPreferences("mod_order", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun list(): List<ModManifest> {
        val found = modsDir.listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith('.') }
        .mapNotNull { dir -> readManifest(dir)?.let { dir to it } }
        .filter { (_, m) -> m.hasValidUid }
        .mapNotNull { (dir, m) -> reclassify(dir, m).takeIf { settle(dir, it) } }
        .distinctBy { it.uid }
        val saved = savedOrder()
        val byUid = found.associateBy { it.uid }
        val enabled = enabledUids(found)
        return ModOrder.resolve(found.map { it.uid }, saved, enabled).map { byUid.getValue(it) }
    }

    fun savedOrder(): List<String> = runCatching {
        json.decodeFromString<List<String>>(orderPrefs.getString("uids", "[]") ?: "[]")
    }.getOrDefault(emptyList())

    fun saveOrder(order: List<String>) {
        orderPrefs.edit().putString("uids", json.encodeToString(order)).apply()
    }

    private fun enabledUids(packages: List<ModManifest>): Set<String> =
        packages.filter { !it.isOutdated && isEnabled(it.uid) }.map { it.uid }.toSet()

    private fun settle(dir: File, manifest: ModManifest): Boolean {
        if (dir.name == manifest.uid) return true
        val target = File(modsDir, manifest.uid)
        if (target.exists()) return false
        return dir.renameTo(target)
    }

    /** Gives an old pack the type its folders show, without importing it again; code mods stay as they are. */
    private fun reclassify(dir: File, manifest: ModManifest): ModManifest {
        if (manifest.packType == PackType.MOD) return manifest
        val kinds = ResourcePackLayout.kinds(
            ResourcePackLayout.hasSounds(dir),
            ResourcePackLayout.hasImages(dir),
            ResourcePackLayout.hasFonts(dir),
        )
        if (kinds.isEmpty()) return manifest
        val type = kinds.joinToString("+")
        val category = ResourcePackLayout.category(kinds.first())
        if (manifest.type == type && manifest.category == category) return manifest
        val fixed = manifest.copy(type = type, category = category)
        runCatching {
            val target = Catalog.MANIFESTS.map { File(dir, it) }.firstOrNull { it.isFile }
                ?: File(dir, Catalog.MANIFESTS.first())
            val part = File(dir, ".manifest.json.part")
            part.writeText(json.encodeToString(fixed))
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true); part.delete()
            }
        }
        return fixed
    }

    fun export(uid: String, uri: Uri): Result<Unit> = runCatching {
        val dir = requireNotNull(dirOf(uid)) { "mod $uid não encontrado" }
        require(readManifest(dir)?.uid == uid) { "manifesto inválido de $uid" }
        val base = dir.canonicalFile
        val files = dir.walkTopDown().filter { it.isFile }.sortedBy { it.path }.toList()
        require(files.isNotEmpty()) { "pasta do mod vazia" }
        files.forEach { file ->
            require(file.canonicalPath.startsWith(base.path + File.separator)) {
                "arquivo fora da pasta do mod: ${file.name}"
            }
        }
        val stream = requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) {
            "não consegui criar o arquivo"
        }
        stream.use { output ->
            ZipOutputStream(output).use { zip ->
                files.forEach { file ->
                    val name = dir.toPath().relativize(file.toPath()).toString()
                        .replace(File.separatorChar, '/')
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        prefs.edit().putBoolean(id, enabled).apply()
    }

    fun isEnabled(id: String): Boolean = prefs.getBoolean(id, defaultEnabled)

    private val defaultEnabled: Boolean
        get() = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getBoolean("enableOnInstall", true)

    fun enabledSpecs(): List<String> =
        list().filter { !it.isOutdated && isEnabled(it.uid) }.mapNotNull { m -> nativeEntry(m)?.let { "${m.uid}=$it" } }

    fun enabledSourceBuilds(): List<SourceBuild> {
        val mods = list().filter { !it.isOutdated && isEnabled(it.uid) && it.packType == PackType.MOD }
        val byUid = mods.associateBy { it.uid }
        val order = ModOrder.dependenciesFirst(
            mods.map { it.uid },
            mods.associate { it.uid to it.id },
            mods.associate { it.uid to it.dependencies },
        )
        val outputs = mutableListOf<Pair<ModManifest, String>>()
        val builds = mutableListOf<SourceBuild>()
        for (m in order.map(byUid::getValue)) {
            val dir = dirOf(m.uid) ?: continue
            val entry = entryOf(dir) ?: continue
            val source = entry.extension.equals("cs", ignoreCase = true)
            if (source) {
                val references = outputs.filter { (other, _) -> other.uid in m.dependencies || other.id in m.dependencies }
                    .map { it.second }
                builds += SourceBuild(m.id, entry.path, references)
            }
            outputs += m to if (source) File(dir, "bin/${m.id}.dll").path else entry.path
        }
        return builds
    }

    fun enabledEffectBuilds(): List<EffectBuild> = list()
        .filter { !it.isOutdated && isEnabled(it.uid) && it.packType == PackType.MOD }
        .mapNotNull { m ->
            val dir = dirOf(m.uid) ?: return@mapNotNull null
            EffectBuild(m.id, dir.path, entryOf(dir)?.extension.equals("cs", ignoreCase = true))
        }

    fun modAssemblies(): List<File> = list()
        .filter { !it.isOutdated && it.packType == PackType.MOD }
        .mapNotNull { m ->
            val dir = dirOf(m.uid) ?: return@mapNotNull null
            val entry = entryOf(dir) ?: return@mapNotNull null
            val dll = if (entry.extension.equals("cs", ignoreCase = true)) File(dir, "bin/${m.id}.dll") else entry
            dll.takeIf { it.isFile && it.extension.equals("dll", ignoreCase = true) }
        }

    fun nativeEntry(m: ModManifest): String? {
        if (m.packType == PackType.MOD) return entryName(m.uid)
        val dir = dirOf(m.uid)
        val kinds = ResourcePackLayout.kinds(
            dir != null && ResourcePackLayout.hasSounds(dir),
            dir != null && ResourcePackLayout.hasImages(dir),
            dir != null && ResourcePackLayout.hasFonts(dir),
        ).ifEmpty {
            listOf(when (m.packType) {
                PackType.SOUND -> "sound"
                PackType.FONT -> "font"
                else -> "texture"
            })
        }
        return "@" + kinds.joinToString("+")
    }

    fun entryName(uid: String): String? = dirOf(uid)?.let { entryOf(it)?.name }

    fun hasEntry(uid: String): Boolean = dirOf(uid)?.let { entryOf(it) != null } ?: false

    internal fun entryOf(dir: File): File? {
        val m = readManifest(dir) ?: return null
        if (m.packType == PackType.TEXTURE) return ResourcePackLayout.images(dir)?.takeIf { ResourcePackLayout.hasImages(dir) }
        if (m.packType == PackType.FONT) return ResourcePackLayout.fonts(dir)?.takeIf { ResourcePackLayout.hasFonts(dir) }
        if (m.packType == PackType.SOUND) {
            return (ResourcePackLayout.sounds(dir) ?: ResourcePackLayout.music(dir))
                ?.takeIf { ResourcePackLayout.hasSounds(dir) }
        }
        return m.entryNames.firstNotNullOfOrNull { name ->
            resolvePackagePath(dir.path, true, name)?.let(::File)?.takeIf { it.isFile }
        }
    }

    internal fun readManifest(dir: File): ModManifest? = Catalog.MANIFESTS
        .map { File(dir, it) }
        .firstOrNull { it.isFile }
        ?.let { f -> runCatching { json.decodeFromString<ModManifest>(f.readText()) }.getOrNull() }

    fun dirOf(uid: String): File? = File(modsDir, uid).takeIf { it.isDirectory }

    fun nameOf(uid: String): String? = dirOf(uid)?.let(::readManifest)?.let { it.name.ifBlank { it.id } }

    companion object {
        const val BL_VERSION = 3
        const val MIN_BL_VERSION = 3
        const val PACKS_DIR = "bunny_packs"

        fun packsDir(context: Context): File {
            val base = context.getExternalFilesDir(null)?.parentFile ?: context.filesDir
            return File(base, PACKS_DIR).apply { mkdirs() }
        }

        private fun migrateFrom(old: File, target: File) {
            val children = old.listFiles() ?: return
            for (dir in children) {
                val dest = File(target, dir.name)
                if (!dest.exists() && !dir.renameTo(dest)) {
                    dir.copyRecursively(dest, overwrite = true)
                }
            }
            old.deleteRecursively()
        }
    }
}
