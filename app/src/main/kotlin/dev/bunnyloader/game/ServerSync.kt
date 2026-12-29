package dev.bunnyloader.game

import android.content.Context
import android.content.Intent
import android.os.Process
import android.util.Log
import dev.bunnyloader.GameActivity
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.mods.PackageInstaller
import dev.bunnyloader.store.RemoteCatalog
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object ServerSync {
    private const val TAG = "BunnyLoader"
    private const val SESSION = "server_session.json"

    @Serializable
    data class HostMod(val uid: String, val id: String = "", val name: String = "", val version: String = "")

    @Serializable
    data class Offer(
        val mods: List<HostMod>,
        val address: String,
        val port: Int = 7777,
        val password: String = "",
        val player: String,
        val textures: List<String> = emptyList(),
    )

    @Serializable
    data class Session(
        val mods: List<String>,
        val address: String,
        val port: Int,
        val password: String,
        val player: String,
    )

    @Serializable
    data class State(
        val phase: String = "idle",
        val download: List<String> = emptyList(),
        val enable: List<String> = emptyList(),
        val disable: List<String> = emptyList(),
        val missing: List<String> = emptyList(),
        val current: String = "",
        val step: Int = 0,
        val steps: Int = 0,
        val progress: Float = 0f,
        val message: String = "",
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    @Volatile private var state = State()
    private var offer: Offer? = null
    private var plan: ServerModSync.Plan? = null

    @JvmStatic
    fun offer(text: String) {
        val offer = runCatching { json.decodeFromString<Offer>(text) }.getOrElse {
            Log.e(TAG, "mod sync: unreadable offer", it)
            return
        }
        val context = GameActivity.current?.applicationContext ?: run {
            Log.e(TAG, "mod sync: no game screen")
            return
        }
        synchronized(lock) {
            this.offer = offer
            plan = null
            state = State("checking")
        }
        Thread {
            val result = runCatching { plan(context, offer) }
            synchronized(lock) {
                if (this.offer !== offer) return@Thread
                result.onSuccess {
                    plan = it
                    state = State(
                        phase = if (it.missing.isNotEmpty()) "missing" else "ready",
                        download = it.download.map { (mod, _) -> label(mod) },
                        enable = it.enable.map(::label),
                        disable = it.disable.map { m -> m.name },
                        missing = it.missing,
                    )
                }.onFailure {
                    Log.e(TAG, "mod sync: check failed", it)
                    state = State("error", message = "Não consegui conferir os mods do servidor: ${it.message}")
                }
            }
        }.start()
    }

    @JvmStatic
    fun state(): String = json.encodeToString(state)

    @JvmStatic
    fun apply() {
        val context = GameActivity.current?.applicationContext ?: return
        val (offer, plan) = synchronized(lock) {
            val o = offer ?: return
            val p = plan ?: return
            if (state.phase != "ready") return
            state = state.copy(phase = "applying", steps = p.download.size)
            o to p
        }
        Thread {
            val result = runCatching {
                val repo = ModRepository(context)
                val store = RemoteCatalog(context, Catalog(context))
                plan.download.forEachIndexed { i, (mod, remote) ->
                    update { it.copy(current = label(mod), step = i + 1, progress = 0f) }
                    val file = store.download(remote) { p -> update { it.copy(progress = p) } }
                    try {
                        PackageInstaller(context, repo).import(file) { ServerModSync.requireMatch(mod, it) }.getOrThrow()
                    } finally {
                        file.delete()
                    }
                }
                writeSession(context, repo, offer)
            }
            result.onSuccess { relaunch(context) }.onFailure { e ->
                Log.e(TAG, "mod sync: stopped", e)
                update { State("error", message = "A sincronização parou: ${e.message}") }
            }
        }.start()
    }

    @JvmStatic
    fun cancel() {
        synchronized(lock) {
            offer = null
            plan = null
            state = State()
        }
    }

    fun takeSession(context: Context): Session? {
        val file = File(context.filesDir, SESSION)
        if (!file.isFile) return null
        val session = runCatching { json.decodeFromString<Session>(file.readText()) }.getOrNull()
        file.delete()
        return session
    }

    private fun update(change: (State) -> State) {
        synchronized(lock) { state = change(state) }
    }

    private fun plan(context: Context, offer: Offer): ServerModSync.Plan {
        val repo = ModRepository(context)
        val store = RemoteCatalog(context, Catalog(context))
        val shop = if (!RemoteCatalog.ENABLED) emptyList()
        else runCatching { runBlocking { store.refresh() } }.getOrElse { store.cached() }
            .entries.mapNotNull { it.remote }
        val installed = repo.list()
        return ServerModSync.plan(offer.mods, installed, shop,
            installed.filter { repo.isEnabled(it.uid) }.map { it.uid }.toSet())
    }

    private fun label(mod: HostMod) = ServerModSync.label(mod)

    private fun writeSession(context: Context, repo: ModRepository, offer: Offer) {
        val installed = repo.list()
        val fonts = installed.filter { it.packType == PackType.FONT && !it.isOutdated && repo.isEnabled(it.uid) }.map { it.uid }
        // Sound is local-only, so enabled packs join the session like fonts.
        val sounds = installed.filter {
            !it.isOutdated && repo.isEnabled(it.uid) &&
                (it.packType == PackType.SOUND || repo.nativeEntry(it)?.contains("sound") == true)
        }.map { it.uid }
        val specs = ServerModSync.sessionSpecs(
            offer.mods, installed, offer.textures, fonts, sounds,
            entryOf = { repo.entryName(it.uid) },
            resourceEntryOf = { repo.nativeEntry(it) },
        )
        offer.mods.forEach { require(repo.hasEntry(it.uid)) { "${label(it)} ficou sem o arquivo de entrada" } }
        val session = Session(specs, offer.address, offer.port, offer.password, offer.player)
        File(context.filesDir, SESSION).writeText(json.encodeToString(session))
        Log.i(TAG, "mod sync: session saved (${specs.size} packages, ${offer.address}:${offer.port})")
    }

    private fun relaunch(context: Context) {
        val intent = Intent().apply {
            setClassName(context.packageName, "dev.bunnyloader.RestartActivity")
            putExtra("pid", Process.myPid())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        context.startActivity(intent)
        Process.killProcess(Process.myPid())
    }
}
