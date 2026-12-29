package dev.bunnyloader.game

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.util.Log
import android.view.InputEvent
import android.view.View
import dev.bunnyloader.util.TAG
import dev.bunnyloader.util.describe
import dev.bunnyloader.util.rootCause
import java.lang.reflect.Method
import java.lang.reflect.Proxy

class UnityHost(
    private val activity: Activity,
    private val loader: ClassLoader,
) {
    private lateinit var playerClass: Class<*>
    private lateinit var player: Any
    private val methods = HashMap<String, Method?>()

    var onQuit: (() -> Unit)? = null

    fun playerInstance(): Any? = if (::player.isInitialized) player else null

    fun surfaceView(): android.view.SurfaceView? = runCatching {
        (method("getView")?.invoke(player) as? android.view.ViewGroup)
            ?.let { vg -> (0 until vg.childCount).map { vg.getChildAt(it) } }
            ?.filterIsInstance<android.view.SurfaceView>()?.firstOrNull()
    }.getOrNull()

    fun create(context: Context): View {
        Log.i(TAG, "UnityHost: loading com.unity3d.player.UnityPlayer")
        playerClass = try {
            loader.loadClass("com.unity3d.player.UnityPlayer")
        } catch (t: Throwable) {
            throw IllegalStateException("nao carregou a classe UnityPlayer: ${t.describe()}", t)
        }
        Log.i(TAG, "UnityHost: class ok (super=${playerClass.superclass?.name})")

        player = newPlayer(context)
        Log.i(TAG, "UnityHost: UnityPlayer instantiated")

        val view = runCatching { method("getView")?.invoke(player) as? View }.getOrNull()
            ?: player as? View
            ?: error("UnityPlayer nao e uma View e getView() nao respondeu")
        Log.i(TAG, "UnityHost: got view (${view.javaClass.name})")
        return view
    }

    private fun newPlayer(context: Context): Any {
        val lifecycle = runCatching {
            loader.loadClass("com.unity3d.player.IUnityPlayerLifecycleEvents")
        }.getOrNull()

        try {
            if (lifecycle != null) {
                val proxy = Proxy.newProxyInstance(loader, arrayOf(lifecycle)) { _, m, _ ->
                    Log.i(TAG, "UnityPlayer lifecycle: ${m.name}")
                    if (m.name == "onUnityPlayerQuitted") onQuit?.invoke()
                    null
                }
                Log.i(TAG, "UnityHost: ctor(Context, IUnityPlayerLifecycleEvents)")
                return playerClass.getConstructor(Context::class.java, lifecycle)
                    .newInstance(context, proxy)
            }
            Log.i(TAG, "UnityHost: ctor(Context)")
            return playerClass.getConstructor(Context::class.java).newInstance(context)
        } catch (t: Throwable) {
            throw t.rootCause()
        }
    }

    fun start() = call("onStart")
    fun resume() = call("onResume")
    fun pause() = call("onPause")
    fun stop() = call("onStop")
    fun destroy() = call("destroy")
    fun lowMemory() = call("lowMemory")
    fun windowFocusChanged(focus: Boolean) = call("windowFocusChanged", Boolean::class.java, focus)
    fun configurationChanged(c: Configuration) = call("configurationChanged", Configuration::class.java, c)
    fun newIntent(intent: Intent) = call("newIntent", Intent::class.java, intent)

    fun injectEvent(event: InputEvent): Boolean =
        runCatching {
            method("injectEvent", InputEvent::class.java)?.invoke(player, event) as? Boolean
        }.getOrNull() ?: false

    private fun method(name: String, vararg types: Class<*>): Method? {
        val key = name + types.joinToString(",") { it.name }
        return methods.getOrPut(key) {
            runCatching { playerClass.getMethod(name, *types) }.getOrNull()
        }
    }

    private fun call(name: String) {
        runCatching { method(name)?.invoke(player) }
            .onFailure { Log.w(TAG, "UnityPlayer.$name() failed: ${it.describe()}") }
    }

    private fun <T> call(name: String, type: Class<*>, arg: T) {
        runCatching { method(name, type)?.invoke(player, arg) }
            .onFailure { Log.w(TAG, "UnityPlayer.$name() failed: ${it.describe()}") }
    }
}
