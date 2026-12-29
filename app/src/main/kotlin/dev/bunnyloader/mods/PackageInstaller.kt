package dev.bunnyloader.mods

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.bunnyloader.resourcepacks.ResourcePackConvert
import dev.bunnyloader.resourcepacks.ResourcePackIcon
import dev.bunnyloader.resourcepacks.ResourcePackLayout
import dev.bunnyloader.resourcepacks.ResourcePackSubpacks
import dev.bunnyloader.sources.ModSources
import java.io.File
import java.io.InputStream
import java.util.UUID

/** Brings packages in: reads and checks the file first, installs it once the user has answered. */
class PackageInstaller(private val context: Context, private val repo: ModRepository) {
    fun import(file: File, validate: (ModManifest) -> Unit = {}): Result<ModManifest> =
        stage(file, validate).mapCatching { commitStaged(it) }

    /** No screen to choose on, so every valid subpack goes in; the screens use [stage]. */
    private fun commitStaged(staged: StagedPackage): ModManifest =
        if (staged.choices.isEmpty()) {
            commit(staged).getOrThrow()
        } else {
            commitSubpacks(
                staged,
                staged.choices.filter { it.error == null }.map { it.relPath }.toSet(),
            ).getOrThrow().first()
        }

    fun stage(uri: Uri, onProgress: (Float) -> Unit = {}): Result<StagedPackage> =
        stageFrom(sizeOf(uri), onProgress = onProgress) { context.contentResolver.openInputStream(uri) }

    fun stage(
        file: File,
        validate: (ModManifest) -> Unit = {},
        onProgress: (Float) -> Unit = {},
        steamId: String? = null,
        resourcePackOnly: Boolean = false,
        steamPreview: ByteArray? = null,
    ): Result<StagedPackage> =
        stageFrom(file.length(), validate, onProgress, steamId, resourcePackOnly, steamPreview) {
            file.inputStream()
        }

    fun sizeOf(uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    private fun stageFrom(
        size: Long,
        validate: (ModManifest) -> Unit = {},
        onProgress: (Float) -> Unit = {},
        steamId: String? = null,
        resourcePackOnly: Boolean = false,
        steamPreview: ByteArray? = null,
        open: () -> InputStream?,
    ): Result<StagedPackage> = runCatching {
        require(size <= PackageZip.MAX_COMPRESSED_BYTES) {
            "o pacote passa de ${PackageZip.MAX_COMPRESSED_BYTES / (1024 * 1024)} MB"
        }
        // own folder: another package may be waiting for an answer
        val temp = File(stagingDir(), UUID.randomUUID().toString()).apply { mkdirs() }
        try {
            onProgress(0f)
            val entries = open()
                ?.let { raw -> CountingInputStream(raw) { read -> if (size > 0) onProgress(UNZIP_SHARE * read / size) } }
                ?.use { PackageZip.extract(it, temp) }
                ?: error("não consegui abrir o arquivo")
            require(entries > 0) {
                "isto não é um pacote: o arquivo precisa ser um zip (.bl, .bmod ou .zip) com " +
                    "manifest.json e o mod na raiz"
            }
            onProgress(UNZIP_SHARE)

            val root = ResourcePackLayout.importRoot(temp)
            // no manifest: several pack.json = subpacks; just one = a plain pack, even inside a folder
            val subpacks = if (Catalog.MANIFESTS.any { File(root, it).isFile }) {
                emptyList()
            } else {
                ResourcePackSubpacks.discover(root)
            }
            if (subpacks.size > 1) {
                return@runCatching stageSubpacks(
                    root, temp, subpacks, validate, steamId, resourcePackOnly, steamPreview,
                )
            }
            val packRoot = subpacks.singleOrNull()?.dir ?: root
            ResourcePackConvert.convertPcPack(packRoot, steamId = steamId)
            if (steamId != null) ResourcePackIcon.installSteamIcon(packRoot, steamPreview)

            val manifest = repo.readManifest(packRoot)
                ?: error("pacote sem ${Catalog.MANIFESTS.first()}")
            checkManifest(packRoot, manifest, resourcePackOnly)

            validate(manifest)
            val installedDir = repo.dirOf(manifest.uid)
            val installed = installedDir?.let { repo.readManifest(it) }
            // already here: cancelling the update must not lose the icon
            if (steamId != null && installedDir != null) {
                ResourcePackIcon.installSteamIcon(installedDir, steamPreview)
            }
            StagedPackage(manifest, installed, packRoot, temp)
        } catch (e: Throwable) {
            temp.deleteRecursively()
            throw e
        }
    }

    private fun checkManifest(root: File, manifest: ModManifest, resourcePackOnly: Boolean) {
        require(manifest.hasValidUid) {
            if (manifest.uid.isBlank()) {
                "pacote sem uid. Todo mod precisa de um uid emitido pelo site " +
                    "do Bunny Loader — sem ele não dá para saber se isto é uma " +
                    "atualização do seu mod ou o mod de outra pessoa."
            } else {
                "uid inválido: \"${manifest.uid}\". O formato é um UUID " +
                    "minúsculo, como dfac5a5e-dd9a-4e57-a306-4147d34693cd."
            }
        }
        require(manifest.id.isNotBlank()) { "manifesto sem id" }
        require(manifest.blVersion <= ModRepository.BL_VERSION) {
            "o pacote pede o Bunny Loader ${manifest.blVersion}; este é o ${ModRepository.BL_VERSION}"
        }
        require(!manifest.isOutdated) {
            "pacote do formato antigo (blVersion ${manifest.blVersion}). O Bunny Loader ${ModRepository.BL_VERSION} " +
                "pede a classe Mod em <id>.cs (ou <id>.dll) e Assets/, Common/, Content/ na raiz: " +
                "peça ao autor uma versão nova."
        }
        if (resourcePackOnly) {
            require(manifest.packType != PackType.MOD) {
                "isto não é um resource pack de textura/fonte/som; download da Steam " +
                    "não instala mod com código"
            }
        }
        if (manifest.packType == PackType.TEXTURE) {
            require(ResourcePackLayout.hasImages(root)) { "pacote de textura sem PNGs em Images/" }
        } else if (manifest.packType == PackType.FONT) {
            require(ResourcePackLayout.hasFonts(root)) { "pacote de fonte sem .json em Fonts/" }
        } else if (manifest.packType == PackType.SOUND) {
            require(ResourcePackLayout.hasSounds(root)) {
                "pacote de som sem .wav/.ogg/.mp3 em Sounds/ ou Music/"
            }
        } else {
            require(ModSources.ID.matches(manifest.id)) { "o id do mod deve ser um nome de classe C# (${manifest.id})" }
            require(repo.entryOf(root) != null) { "pacote sem ${manifest.id}.cs ou ${manifest.id}.dll na raiz" }
        }
    }

    /** An invalid subpack goes in with the reason; it only fails when none is valid. */
    private fun stageSubpacks(
        root: File,
        temp: File,
        subpacks: List<ResourcePackSubpacks.Subpack>,
        validate: (ModManifest) -> Unit,
        steamId: String?,
        resourcePackOnly: Boolean,
        steamPreview: ByteArray?,
    ): StagedPackage {
        val manifests = mutableMapOf<String, ModManifest>()
        val errors = mutableMapOf<String, String>()
        // deepest first: converting a parent must not touch a child already converted
        for (sub in subpacks.sortedByDescending { it.relPath.count { c -> c == '/' } }) {
            runCatching {
                val manifest = ResourcePackConvert.convertPcPack(
                    sub.dir, identitySuffix = sub.relPath, steamId = steamId,
                ) ?: error("subpack sem pack.json válido")
                if (steamId != null) ResourcePackIcon.installSteamIcon(sub.dir, steamPreview)
                checkManifest(sub.dir, manifest, resourcePackOnly = true)
                validate(manifest)
                manifest
            }.onSuccess { manifests[sub.relPath] = it }
                .onFailure { errors[sub.relPath] = it.message ?: "subpack inválido" }
        }
        val choices = subpacks.map { sub ->
            val manifest = manifests[sub.relPath]
            SubpackChoice(
                relPath = sub.relPath,
                name = manifest?.name ?: sub.name,
                author = manifest?.author ?: sub.author,
                version = manifest?.version ?: sub.version,
                installed = manifest != null && repo.dirOf(manifest.uid) != null,
                error = errors[sub.relPath],
            )
        }
        if (steamId != null) {
            for (manifest in manifests.values) {
                repo.dirOf(manifest.uid)?.let { ResourcePackIcon.installSteamIcon(it, steamPreview) }
            }
        }
        val first = subpacks.firstNotNullOfOrNull { manifests[it.relPath] }
            ?: error(
                "nenhum subpack válido neste pacote: " +
                    choices.joinToString("; ") { "${it.name}: ${it.error}" },
            )
        return StagedPackage(
            manifest = first,
            installed = null,
            root = root,
            temp = temp,
            choices = choices,
            subpackManifests = manifests,
            subpackDirs = subpacks.associate { it.relPath to it.dir },
        )
    }

    fun commit(staged: StagedPackage): Result<ModManifest> = runCatching {
        require(staged.choices.isEmpty()) { "pacote com subpacks pede commitSubpacks" }
        try {
            commitRoot(staged.root, staged.manifest, updateOrder = true)
            staged.manifest
        } finally {
            staged.temp.deleteRecursively()
        }
    }

    /** A reinstalled one keeps its switch and place; new ones go first (first = wins). */
    fun commitSubpacks(
        staged: StagedPackage,
        selected: Set<String>,
    ): Result<List<ModManifest>> = runCatching {
        try {
            val chosen = staged.choices.filter { it.relPath in selected && it.error == null }
            require(chosen.isNotEmpty()) { "nenhum subpack marcado para instalar" }
            val saved = repo.savedOrder()
            // deepest first: a child leaves before its parent moves; the ones not chosen are dropped
            for (choice in chosen.sortedByDescending { it.relPath.count { c -> c == '/' } }) {
                val dir = staged.subpackDirs.getValue(choice.relPath)
                val manifest = staged.subpackManifests.getValue(choice.relPath)
                for ((rel, other) in staged.subpackDirs) {
                    if (rel != choice.relPath && other.exists() &&
                        other.canonicalPath.startsWith(dir.canonicalPath + File.separator)
                    ) {
                        other.deleteRecursively()
                    }
                }
                commitRoot(dir, manifest, updateOrder = false)
            }
            val newUids = chosen.map { staged.subpackManifests.getValue(it.relPath).uid }
                .filter { it !in saved }
            if (newUids.isNotEmpty()) repo.saveOrder(newUids + saved)
            chosen.map { staged.subpackManifests.getValue(it.relPath) }
        } finally {
            staged.temp.deleteRecursively()
        }
    }

    private fun commitRoot(dir: File, manifest: ModManifest, updateOrder: Boolean) {
        val target = File(repo.modsDir, manifest.uid)
        val isNew = !target.exists()
        val old = File(repo.modsDir, ".old-${manifest.uid}")
        old.deleteRecursively()
        if (target.exists() && !target.renameTo(old)) target.deleteRecursively()
        target.parentFile?.mkdirs()
        if (!dir.renameTo(target)) dir.copyRecursively(target, overwrite = true)
        old.deleteRecursively()
        if (updateOrder && isNew) {
            repo.saveOrder(listOf(manifest.uid) + repo.savedOrder().filter { it != manifest.uid })
        }
    }

    fun discard(staged: StagedPackage) {
        staged.temp.deleteRecursively()
    }

    /** What a closed app left behind; the game process may be staging one right now. */
    fun clearStaging() {
        val old = System.currentTimeMillis() - 60 * 60 * 1000L
        stagingDir().listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }
    }

    private fun stagingDir(): File {
        val inside = File(repo.modsDir, ".import")
        return if (repo.modsDir.isDirectory && repo.modsDir.canWrite()) inside else File(context.cacheDir, "import")
    }

    private companion object {
        const val UNZIP_SHARE = 0.95f
    }
}
