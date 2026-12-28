package dev.bunnyloader.mods

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

class RemoteCatalog(private val context: Context, private val catalog: Catalog) {

    private val json = Json { ignoreUnknownKeys = true }
    private val storeDir get() = File(context.cacheDir, "store")
    private val indexFile get() = File(storeDir, INDEX)
    private val etagFile get() = File(storeDir, "$INDEX.etag")
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun cached(): CatalogSnapshot = runCatching {
        snapshotOf(json.decodeFromString<RemoteIndex>(indexFile.readText()),
            cachedText(STATS), cachedText(FEATURED), cachedText(POPULAR))
    }.getOrDefault(CatalogSnapshot())

    suspend fun refresh(onProgress: (CatalogProgress) -> Unit = {}): CatalogSnapshot {
        storeDir.mkdirs()
        val etag = runCatching { etagFile.readText().trim() }.getOrNull()?.takeIf { indexFile.isFile }
        val response = try {
            fetchIfChanged(BASE_URL + INDEX, etag, MAX_INDEX_BYTES)
        } catch (_: MissingFile) {
            CachedResponse(EMPTY_INDEX.encodeToByteArray(), null)
        }
        val raw = response?.body?.decodeToString() ?: indexFile.readText()
        val index = json.decodeFromString<RemoteIndex>(raw)
        require(index.format <= FORMAT) {
            "o catálogo online é de um Bunny Loader mais novo: atualize o app"
        }
        val wanted = index.mods.filter(::isSane).distinctBy { it.uid }
        for (mod in wanted) {
            val dir = File(storeDir, mod.uid)
            if (dir.isDirectory && stampOf(dir) != mod.download.sha256.lowercase()) dir.deleteRecursively()
        }
        val legacy = wanted.filter { it.manifest == null }
        onProgress(CatalogProgress(0, legacy.size))
        if (legacy.isNotEmpty()) {
            val slots = Semaphore(2)
            val completed = AtomicInteger()
            coroutineScope {
                legacy.map { mod ->
                    async(Dispatchers.IO) {
                        slots.withPermit {
                            runCatching { ensureFiles(mod, listOf(Catalog.MANIFESTS.first())) }
                            onProgress(CatalogProgress(completed.incrementAndGet(), legacy.size))
                        }
                    }
                }.awaitAll()
            }
        }
        val keep = wanted.map { it.uid }.toSet()
        storeDir.listFiles().orEmpty()
            .filter { it.isDirectory && it.name !in keep }
            .forEach { it.deleteRecursively() }
        if (response != null) {
            indexFile.writeText(raw)
            if (response.etag != null) etagFile.writeText(response.etag) else etagFile.delete()
        }
        return snapshotOf(index, refreshText(STATS), refreshText(FEATURED), refreshText(POPULAR))
    }

    private fun refreshText(name: String): String? {
        val file = File(storeDir, name)
        val tag = File(storeDir, "$name.etag")
        return try {
            val etag = runCatching { tag.readText().trim() }.getOrNull()?.takeIf { file.isFile }
            val response = fetchIfChanged(BASE_URL + name, etag, MAX_SIDE_BYTES) ?: return file.readText()
            val raw = response.body.decodeToString()
            file.writeText(raw)
            if (response.etag != null) tag.writeText(response.etag) else tag.delete()
            raw
        } catch (_: MissingFile) {
            file.delete()
            tag.delete()
            null
        } catch (_: Exception) {
            cachedText(name)
        }
    }

    private fun cachedText(name: String): String? = runCatching { File(storeDir, name).readText() }.getOrNull()

    private fun downloadsOf(stats: String?, popular: RemotePopular?): Map<String, Long> {
        val counted = stats?.let { runCatching { json.decodeFromString<RemoteStats>(it).downloads }.getOrNull() }
            .orEmpty()
        return (popular?.mods.orEmpty().associate { it.uid to it.downloads } + counted)
            .filter { (uid, count) -> ModManifest.isValidUid(uid) && count >= 0 }
    }

    private inline fun <reified T> decodeSide(raw: String?): T? =
        raw?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    fun ensureFiles(mod: RemoteMod, rels: List<String>): Catalog.Entry? {
        synchronized(locks.getOrPut(mod.uid) { Any() }) {
            val dir = File(storeDir, mod.uid)
            val sha = mod.download.sha256.lowercase()
            if (stampOf(dir) != sha) {
                dir.deleteRecursively()
                dir.mkdirs()
                File(dir, STAMP).writeText(sha)
            }
            val base = BASE_URL + "mods/${mod.uid}/"
            for (rel in rels.distinct()) {
                if (rel !in mod.files) continue
                val out = File(dir, rel)
                if (out.isFile) continue
                out.parentFile?.mkdirs()
                val part = File(out.path + ".part")
                part.writeBytes(fetch(base + rel.split('/').joinToString("/") { encode(it) }, MAX_STORE_FILE_BYTES))
                if (!part.renameTo(out)) {
                    part.copyTo(out, overwrite = true)
                    part.delete()
                }
            }
            return entryOf(mod)
        }
    }

    fun ensureStore(mod: RemoteMod): Catalog.Entry? = ensureFiles(mod, mod.files)

    fun hasStore(mod: RemoteMod): Boolean {
        val dir = File(storeDir, mod.uid)
        return stampOf(dir) == mod.download.sha256.lowercase() && mod.files.all { File(dir, it).isFile }
    }

    fun download(mod: RemoteMod, onProgress: (Float) -> Unit): File {
        val target = File(context.cacheDir, "download/${mod.uid}.bl")
        target.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        val expected = mod.download.size
        try {
            open(mod.download.url).use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_PACKAGE_BYTES || (expected > 0 && total > expected)) {
                            throw IOException("o pacote é maior do que o catálogo diz")
                        }
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        onProgress(if (expected > 0) total.toFloat() / expected else 0f) // also the cancel check
                    }
                }
            }
            val got = digest.digest().joinToString("") { "%02x".format(it) }
            if (got != mod.download.sha256.lowercase()) {
                throw IOException("o arquivo baixado não confere (sha256 diferente do catálogo)")
            }
            return target
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    private fun snapshotOf(index: RemoteIndex, stats: String?, featured: String?, popular: String?): CatalogSnapshot {
        val entries = index.mods.filter(::isSane).distinctBy { it.uid }.mapNotNull(::entryOf)
        val listed = entries.map { it.uid }.toSet()
        val curated = decodeSide<RemoteFeatured>(featured)?.takeIf { it.format <= FORMAT }
        val ranked = decodeSide<RemotePopular>(popular)?.takeIf { it.format <= FORMAT }
        return CatalogSnapshot(
            entries,
            (curated?.mods ?: index.featured).filter(ModManifest::isValidUid).distinct(),
            downloadsOf(stats, ranked).filterKeys { it in listed },
            ranked?.mods.orEmpty().map { it.uid }.filter(ModManifest::isValidUid).distinct(),
        )
    }

    private fun entryOf(mod: RemoteMod): Catalog.Entry? {
        val dir = File(storeDir, mod.uid)
        val fresh = stampOf(dir) == mod.download.sha256.lowercase()
        val manifest = mod.manifest ?: (if (!fresh) null else runCatching {
            json.decodeFromString<ModManifest>(File(dir, Catalog.MANIFESTS.first()).readText())
        }.getOrNull()) ?: return null
        if (manifest.uid != mod.uid) return null
        if (manifest.blVersion !in ModRepository.MIN_BL_VERSION..ModRepository.BL_VERSION) return null
        val base = catalog.fromDisk(manifest, if (fresh) dir else File(storeDir, "${mod.uid}.none"), mod.download.size)
        return base.copy(assetDir = dir.path, sizeBytes = mod.download.size, remote = mod)
    }

    private fun stampOf(dir: File): String? =
        runCatching { File(dir, STAMP).readText().trim() }.getOrNull()

    private fun isSane(mod: RemoteMod): Boolean =
        ModManifest.isValidUid(mod.uid) &&
            SHA256.matches(mod.download.sha256.lowercase()) &&
            ALLOWED_HOSTS.any { mod.download.url.startsWith(it) } &&
            (mod.manifest != null || Catalog.MANIFESTS.first() in mod.files) &&
            mod.files.all { SAFE_PATH.matches(it) && it.split('/').none { s -> s == "." || s == ".." } }

    private class CachedResponse(val body: ByteArray, val etag: String?)

    private class MissingFile(url: String) : IOException("o servidor respondeu 404: $url")

    private fun fetchIfChanged(url: String, etag: String?, limit: Long): CachedResponse? {
        val conn = connect(url)
        if (etag != null) conn.setRequestProperty("If-None-Match", etag)
        val code = conn.responseCode
        if (code == HttpURLConnection.HTTP_NOT_MODIFIED && etag != null) {
            conn.disconnect()
            return null
        }
        if (code == HttpURLConnection.HTTP_NOT_FOUND) {
            conn.disconnect()
            throw MissingFile(url)
        }
        if (code != HttpURLConnection.HTTP_OK) {
            conn.disconnect()
            throw IOException("o servidor respondeu $code")
        }
        val body = conn.inputStream.use { it.readNBytesCompat(limit + 1) }
        if (body.size > limit) throw IOException("arquivo grande demais: $url")
        return CachedResponse(body, conn.getHeaderField("ETag"))
    }

    private fun fetch(url: String, limit: Long): ByteArray = open(url).use { input ->
        val bytes = input.readNBytesCompat(limit + 1)
        if (bytes.size > limit) throw IOException("arquivo grande demais: $url")
        bytes
    }

    private fun connect(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "BunnyLoader")
        return conn
    }

    private fun open(url: String): InputStream {
        val conn = connect(url)
        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            conn.disconnect()
            throw IOException("o servidor respondeu $code")
        }
        return conn.inputStream
    }

    companion object {
        const val ENABLED = true
        const val FORMAT = 1
        const val POPULAR_LIMIT = 10
        private const val INDEX = "index.json"
        private const val STATS = "stats.json"
        private const val FEATURED = "featured.json"
        private const val POPULAR = "popular.json"
        private const val STAMP = ".sha256"
        private const val EMPTY_INDEX = """{"format":1,"mods":[]}"""
        const val BASE_URL =
            "https://raw.githubusercontent.com/JonataOliveiraa/Bunny-Loader-CSharp-Mods/main/store/"

        private val ALLOWED_HOSTS = listOf(
            "https://github.com/JonataOliveiraa/Bunny-Loader-CSharp-Mods/releases/download/",
        )

        private const val MAX_INDEX_BYTES = 8L shl 20
        private const val MAX_SIDE_BYTES = 1L shl 20
        private const val MAX_STORE_FILE_BYTES = 4L shl 20
        private const val MAX_PACKAGE_BYTES = 512L shl 20

        private val SHA256 = Regex("^[0-9a-f]{64}$")
        private val SAFE_PATH = Regex("^[A-Za-z0-9._ -]+(/[A-Za-z0-9._ -]+)*$")

        private fun encode(segment: String) =
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }
}

const val NEW_MOD_MS = 7L * 24 * 60 * 60 * 1000

data class CatalogProgress(val completed: Int, val total: Int)

data class CatalogSnapshot(
    val entries: List<Catalog.Entry> = emptyList(),
    val featured: List<String> = emptyList(),
    val downloads: Map<String, Long> = emptyMap(),
    val popular: List<String> = emptyList(),
)

@Serializable
data class RemoteFeatured(
    val format: Int = 1,
    val mods: List<String> = emptyList(),
)

@Serializable
data class RemotePopular(
    val format: Int = 1,
    val updatedAt: String? = null,
    val mods: List<PopularMod> = emptyList(),
)

@Serializable
data class PopularMod(
    val uid: String,
    val downloads: Long = 0,
)

@Serializable
data class RemoteIndex(
    val format: Int = 1,
    val mods: List<RemoteMod> = emptyList(),
    val featured: List<String> = emptyList(),
)

@Serializable
data class RemoteStats(
    val format: Int = 1,
    val updatedAt: String? = null,
    val downloads: Map<String, Long> = emptyMap(),
)

@Serializable
data class RemoteMod(
    val uid: String,
    val version: String = "",
    val download: RemoteDownload,
    val files: List<String> = emptyList(),
    val manifest: ModManifest? = null,
    val publishedAt: String? = null,
) {
    fun isNew(now: Long): Boolean {
        val at = publishedMillis ?: return false
        return now - at in 0 until NEW_MOD_MS
    }

    // lazy: parse once; Newest sort reads it per compare
    val publishedMillis: Long? by lazy {
        publishedAt?.let { text ->
            runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                    .parse(text)?.time
            }.getOrNull()
        }
    }

    val iconFile: String get() = Catalog.ICONS.firstOrNull { it in files } ?: Catalog.ICON

    val bannerFile: String get() = Catalog.BANNERS.firstOrNull { it in files } ?: Catalog.BANNER
}

@Serializable
data class RemoteDownload(
    val url: String,
    val sha256: String,
    val size: Long = 0,
)

fun compareVersions(a: String, b: String): Int {
    val pa = a.removePrefix("v").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
    val pb = b.removePrefix("v").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val c = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return 0
}

fun networkMessage(error: Throwable): String = when (error) {
    is java.net.UnknownHostException, is java.net.ConnectException ->
        "sem conexão com a internet"
    is java.net.SocketTimeoutException -> "a conexão demorou demais; tente de novo"
    is javax.net.ssl.SSLException -> "conexão segura recusada (confira a data do celular)"
    is kotlinx.serialization.SerializationException -> "o catálogo online veio num formato que este app não lê"
    else -> error.message ?: error.javaClass.simpleName
}

private fun InputStream.readNBytesCompat(limit: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0L
    while (total < limit) {
        val n = read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
        if (n < 0) break
        out.write(buffer, 0, n)
        total += n
    }
    return out.toByteArray()
}
