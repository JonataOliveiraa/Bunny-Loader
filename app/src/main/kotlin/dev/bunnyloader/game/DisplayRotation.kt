package dev.bunnyloader.game

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import dev.bunnyloader.nativebridge.NativeBridge

class DisplayRotation(private val activity: Activity) : DisplayManager.DisplayListener {
    private val manager = activity.getSystemService(DisplayManager::class.java)

    fun start() {
        if (!NativeBridge.ensureLoaded()) return
        manager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        send()
    }

    fun stop() = manager.unregisterDisplayListener(this)

    // A 180 degree turn does not call onConfigurationChanged.
    override fun onDisplayChanged(displayId: Int) = send()

    override fun onDisplayAdded(displayId: Int) = Unit

    override fun onDisplayRemoved(displayId: Int) = Unit

    @Suppress("DEPRECATION")
    private fun send() = NativeBridge.setDisplayRotation(activity.windowManager.defaultDisplay.rotation)
}
