package dev.bunnyloader

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.annotation.Keep
import androidx.core.app.ServiceCompat

/** Holds the process while [notice] has something running; the work itself lives in the Shell. */
abstract class WorkService internal constructor(private val notice: WorkNotice) : Service() {
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        // the system killed the app and brought only the service back: nothing to hold
        if (!notice.started) return stopSelf()
        awake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bunnyloader:work")
            .apply { acquire(MAX_AWAKE_MS) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!notice.started) return START_NOT_STICKY
        if (intent?.action == ACTION_CANCEL) {
            notice.cancel()
            return START_NOT_STICKY
        }
        // required even when everything ended before it started
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        runCatching { ServiceCompat.startForeground(this, notice.progressId, notice.progress(this), type) }
            .onFailure { Log.w("BunnyLoader", "work: no foreground service", it) }
        // only now: stopped before startForeground, the system closes the app
        if (notice.running) notice.service = this else stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (notice.service === this) notice.service = null
        sleep()
        super.onDestroy()
    }

    // API 35 method, compileSdk is 34: must stop when the daily time runs out
    @Keep
    @Suppress("unused", "UNUSED_PARAMETER")
    fun onTimeout(startId: Int, type: Int) = stopSelf()

    fun sleep() {
        awake?.takeIf { it.isHeld }?.release()
    }

    companion object {
        const val ACTION_CANCEL = "cancel"
        private const val MAX_AWAKE_MS = 60 * 60 * 1000L
    }
}

class DownloadService : WorkService(DownloadNotice)

class ImportService : WorkService(ImportNotice)
