package dev.bunnyloader.mods

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.serialization.json.Json
import java.io.File

class Catalog(private val context: Context) {

    data class Entry(
        val manifest: ModManifest,
        val assetDir: String,
        val sizeBytes: Long,
        val previews: List<String>,
        val iconAsset: String?,
        val bannerAsset: String?,
        val onDisk: Boolean = false,
        val remote: RemoteMod? = null,
        val mediaRevision: Int = 0,
    ) {
        val uid get() = manifest.uid
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val repo by lazy { ModRepository(context) }

    val entries: List<Entry> by lazy { scan() }

    private fun scan(): List<Entry> {
        val dirs = runCatching { context.assets.list(ROOT)?.toList() }.getOrNull().orEmpty()
        return dirs.mapNotNull { dir ->
            val base = "$ROOT/$dir"
            val files = runCatching { context.assets.list(base)?.toList() }.getOrNull().orEmpty()
            val manifestName = MANIFESTS.firstOrNull { it in files } ?: return@mapNotNull null
            val manifest = runCatching {
                json.decodeFromString<ModManifest>(read(base, manifestName).decodeToString())
            }.getOrNull() ?: return@mapNotNull null
            if (!manifest.hasValidUid) return@mapNotNull null

            val shots = THUMBS.firstOrNull { it in files }
            val previews = shots?.let {
                runCatching { context.assets.list("$base/$it")?.toList() }.getOrNull().orEmpty()
                    .filter { f -> isImageFile(f) }
                    .sorted()
                    .map { f -> "$base/$it/$f" }
            }.orEmpty()

            Entry(
                manifest = manifest,
                assetDir = base,
                sizeBytes = treeSize(base),
                previews = previews,
                iconAsset = ICONS.firstOrNull { it in files }?.let { "$base/$it" },
                bannerAsset = BANNERS.firstOrNull { it in files }?.let { "$base/$it" },
            )
        }.sortedBy { it.manifest.name }
    }

    private fun treeSize(dir: String): Long {
        val children = runCatching { context.assets.list(dir)?.toList() }.getOrNull().orEmpty()
        if (children.isEmpty()) return 0
        return children.sumOf { child ->
            val path = "$dir/$child"
            val sub = runCatching { context.assets.list(path)?.toList() }.getOrNull().orEmpty()
            if (sub.isEmpty()) assetSize(path)
            else treeSize(path)
        }
    }

    private fun assetSize(path: String): Long = runCatching {
        context.assets.openFd(path).use { it.length }
    }.getOrElse {
        runCatching {
            context.assets.open(path).use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                }
                total
            }
        }.getOrDefault(0L)
    }

    fun isInstalled(uid: String): Boolean = repo.hasEntry(uid)

    fun install(entry: Entry, onProgress: (Float) -> Unit = {}) {
        val target = File(repo.modsDir, entry.uid)
        val staging = File(repo.modsDir, ".catalog-${entry.uid}")
        staging.deleteRecursively()
        check(staging.mkdirs()) { "cannot create ${staging.path}" }
        var copied = 0L
        val total = entry.sizeBytes.coerceAtLeast(1L)
        try {
            copyTree(entry.assetDir, staging) { bytes ->
                copied += bytes
                onProgress((copied.toFloat() / total).coerceAtMost(1f))
            }
            val old = File(repo.modsDir, ".old-${entry.uid}-${System.currentTimeMillis()}")
            check(!target.exists() || target.renameTo(old)) { "cannot replace ${target.path}" }
            if (!staging.renameTo(target)) {
                old.renameTo(target)
                error("cannot move ${staging.path} to ${target.path}")
            }
            old.deleteRecursively()
        } finally {
            staging.deleteRecursively()
        }
    }

    fun uninstall(uid: String) {
        File(repo.modsDir, uid).deleteRecursively()
    }

    fun seedOnFirstRun() {
        val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
        if (prefs.getBoolean(SEEDED, false)) return
        entries.firstOrNull { it.manifest.featured }?.let { install(it) }
        prefs.edit().putBoolean(SEEDED, true).apply()
    }

    fun seedBench() {
        if (!dev.bunnyloader.BuildConfig.BENCH) return
        for (entry in entries) {
            val test = entry.manifest.name.startsWith("Test")
            if (test && !isInstalled(entry.uid)) install(entry)
            if (isInstalled(entry.uid)) repo.setEnabled(entry.uid, test)
        }
        dev.bunnyloader.ui.Prefs(context).errorPanel = false
    }

    fun refreshInstalledOnUpdate() {
        val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
        val stamp = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        if (stamp == 0L || prefs.getLong(APP_STAMP, 0L) == stamp) return
        var allCopied = true
        for (entry in entries) {
            if (!isInstalled(entry.uid)) continue
            runCatching { install(entry) }.onFailure {
                allCopied = false
                Log.w(TAG, "catalog: did not recopy ${entry.manifest.name} (${entry.uid}) on update", it)
            }
        }
        if (allCopied) prefs.edit().putLong(APP_STAMP, stamp).apply()
    }

    fun fromDisk(manifest: ModManifest, dir: File, knownSize: Long? = null): Entry {
        val shots = THUMBS.map { File(dir, it) }.firstOrNull { it.isDirectory }
        return Entry(
            manifest = manifest,
            assetDir = dir.path,
            sizeBytes = knownSize ?: dir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
            previews = shots?.listFiles().orEmpty()
                .filter { isImageFile(it.name) }
                .sortedBy { it.name }
                .map { it.path },
            iconAsset = ICONS.map { File(dir, it) }.firstOrNull { it.isFile }?.path,
            bannerAsset = BANNERS.map { File(dir, it) }.firstOrNull { it.isFile }?.path,
            onDisk = true,
        )
    }

    fun loadBitmap(path: String): ImageBitmap? = loadBitmap(path, 1024)

    fun loadIconBitmap(path: String): ImageBitmap? = loadBitmap(path, 256)

    fun loadAvatarBitmap(path: String): ImageBitmap? = loadBitmap(path, 192)

    fun cachedIconBitmap(path: String): ImageBitmap? =
        lastKeys["256:$path"]?.let { (media.peek(it) as? Still)?.image }

    fun loadBlurredIcon(path: String, icon: ImageBitmap): ImageBitmap? =
        (media.get("blur:${cacheKey(path)}") {
            runCatching {
                val source = icon.asAndroidBitmap()
                val width = BLUR_SIDE
                val height = (BLUR_SIDE * source.height / source.width.coerceAtLeast(1)).coerceAtLeast(1)
                val small = Bitmap.createScaledBitmap(source, width, height, true)
                small.prepareToDraw()
                Still(small.asImageBitmap(), small.allocationByteCount)
            }.getOrNull()
        } as? Still)?.image

    private val lastKeys = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun loadBitmap(path: String, maxSide: Int): ImageBitmap? =
        (media.get("bitmap:$maxSide:${cacheKey(path)}".also { lastKeys["$maxSide:$path"] = it }) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                openImage(path).use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                val bitmap = openImage(path).use { BitmapFactory.decodeStream(it, null, options) }
                    ?: return@runCatching null
                bitmap.prepareToDraw()
                Still(bitmap.asImageBitmap(), bitmap.allocationByteCount)
            }.getOrNull()
        } as? Still)?.image

    private fun openImage(path: String) =
        if (path.startsWith("/")) File(path).inputStream() else context.assets.open(path)

    private sealed interface Media
    private class Still(val image: ImageBitmap, val bytes: Int) : Media
    private class Animated(val animation: IconAnimation) : Media
    private val media = MediaCache<String, Media>(BITMAP_CACHE_BYTES) { value ->
        when (value) {
            is Still -> value.bytes
            is Animated -> value.animation.frames.sumOf { it.width * it.height * 4 }
        }
    }

    fun loadAnimation(path: String, maxSide: Int = 256, maxPixels: Int = 1_000_000): IconAnimation? =
        (media.get("gif:$maxSide:${cacheKey(path)}") {
            val bytes = runCatching {
                openImage(path).use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > 4 * 1024 * 1024) return@use null
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
            }.getOrNull()
                ?: return@get null
            val gif = GifDecoder.decode(bytes, maxOutputSide = maxSide, maxOutputPixels = maxPixels)
                ?: return@get null
            val frames = gif.frames.map {
                Bitmap.createBitmap(it, gif.width, gif.height, Bitmap.Config.ARGB_8888).apply {
                    prepareToDraw()
                }.asImageBitmap()
            }
            Animated(IconAnimation(frames, gif.delaysMs, path.takeIf { gif.cut }))
        } as? Animated)?.animation

    fun loadPicture(path: String): IconAnimation? {
        val gif = path.takeIf { it.endsWith(".gif", ignoreCase = true) }
        if (gif != null && !tooBigForFrames(gif)) {
            loadAnimation(gif, PAGE_GIF_SIDE, PAGE_GIF_PIXELS)?.let { return it }
        }
        return loadBitmap(path)?.let { IconAnimation(listOf(it), intArrayOf(0), gif) }
    }

    // the system plays these from the file; frames kept here would be thrown away
    private fun tooBigForFrames(path: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 28 || !path.startsWith("/")) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return bounds.outWidth.toLong() * bounds.outHeight * 16 > PAGE_GIF_PIXELS
    }

    fun loadViewerPicture(path: String): IconAnimation? {
        if (path.endsWith(".gif", ignoreCase = true)) return loadPicture(path)
        return loadBitmap(path, VIEWER_SIDE)?.let { IconAnimation(listOf(it), intArrayOf(0)) }
    }

    private fun cacheKey(path: String) =
        if (path.startsWith("/")) File(path).let { "$path@${it.lastModified()}:${it.length()}" } else path

    fun resolve(entry: Entry, rel: String): String? {
        return resolvePackagePath(entry.assetDir, entry.onDisk, rel)
    }

    fun exists(entry: Entry, rel: String): Boolean {
        val path = resolve(entry, rel) ?: return false
        return if (path.startsWith("/")) File(path).isFile
        else runCatching { context.assets.open(path).close() }.isSuccess
    }

    fun readText(entry: Entry, rel: String): String? {
        val path = resolve(entry, rel) ?: return null
        return runCatching {
            if (path.startsWith("/")) File(path).readText()
            else context.assets.open(path).use { it.readBytes().decodeToString() }
        }.getOrNull()?.removePrefix("\uFEFF")
    }

    private fun read(dir: String, name: String): ByteArray =
        context.assets.open("$dir/$name").use { it.readBytes() }

    private fun copyTree(assetDir: String, target: File, onBytes: (Long) -> Unit) {
        val children = runCatching { context.assets.list(assetDir)?.toList() }.getOrNull().orEmpty()
        if (children.isEmpty()) return
        for (child in children) {
            val path = "$assetDir/$child"
            val grandChildren = runCatching { context.assets.list(path)?.toList() }
                .getOrNull().orEmpty()
            if (grandChildren.isEmpty()) {
                val bytes = context.assets.open(path).use { input ->
                    File(target, child).outputStream().use { input.copyTo(it) }
                }
                onBytes(bytes)
            } else {
                val sub = File(target, child).apply { mkdirs() }
                copyTree(path, sub, onBytes)
            }
        }
    }

    companion object {
        const val ROOT = "mods"
        private const val TAG = "BunnyLoader"
        private const val SEEDED = "seeded"
        private const val APP_STAMP = "appUpdateTime"
        private const val BITMAP_CACHE_BYTES = 24 * 1024 * 1024

        val MANIFESTS = listOf("manifest.json", "mod.json")
        val THUMBS = listOf("thumbnails", "preview")
        const val ICON = "icon.png"
        const val ICON_GIF = "icon.gif"
        val ICONS = listOf(ICON_GIF, ICON)
        const val BANNER = "banner.png"
        val BANNERS = listOf("banner.gif", BANNER, "banner.webp", "banner.jpg", "banner.jpeg")
        val IMAGE_EXTENSIONS = listOf("png", "gif", "webp", "jpg", "jpeg", "bmp")
        private const val PAGE_GIF_SIDE = 512
        private const val BLUR_SIDE = 12
        private const val VIEWER_SIDE = 2048
        private const val PAGE_GIF_PIXELS = 2_000_000

        fun isImageFile(name: String) = name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
        const val DESCRIPTION = "description.md"
        const val CHANGELOG = "changelog.md"
        const val LICENSE = "license.md"
        const val AUTHORS = "authors"
    }
}

fun formatSize(bytes: Long): String = when {
    bytes < 0 -> "…"
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

fun formatCount(n: Long): String = when {
    n < 1_000 -> "$n"
    n < 10_000 -> oneDecimal(n / 100) + "k"
    n < 1_000_000 -> "${n / 1_000}k"
    n < 10_000_000 -> oneDecimal(n / 100_000) + "M"
    else -> "${n / 1_000_000}M"
}

private fun oneDecimal(tenths: Long): String =
    if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"

fun formatDate(iso: String): String {
    val parts = iso.split("-")
    if (parts.size != 3) return iso
    val months = listOf(
        "jan.", "fev.", "mar.", "abr.", "mai.", "jun.",
        "jul.", "ago.", "set.", "out.", "nov.", "dez.",
    )
    val m = parts[1].toIntOrNull()?.minus(1)?.coerceIn(0, 11) ?: return iso
    return "${parts[2].trimStart('0')} de ${months[m]} de ${parts[0]}"
}

class IconAnimation(
    val frames: List<ImageBitmap>, val delaysMs: IntArray,
    val source: String? = null, // GIF too long to keep in frames; play it from here
)
