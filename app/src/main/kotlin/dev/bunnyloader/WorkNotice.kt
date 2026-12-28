package dev.bunnyloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.Bl
import dev.bunnyloader.ui.WorkBatch

/** Notification of one kind of work, and the service behind it. Main thread only. */
internal abstract class WorkNotice(
    val progressId: Int,
    private val resultId: Int,
    private val channel: String,
    private val holder: Class<out WorkService>,
) {
    protected abstract val channelName: String
    protected abstract val doneTitle: String
    protected abstract val askTitle: String
    protected abstract fun titleFor(active: List<WorkBatch.Entry>): String
    protected abstract fun label(entry: WorkBatch.Entry): String?

    /** Null = can't be cancelled now. */
    protected open fun cancelLabel(active: List<WorkBatch.Entry>): String? = null

    var service: WorkService? = null
    var running = false
        private set
    var started = false // by this process
        private set
    private var batch = WorkBatch()
    private var onCancel: () -> Unit = {}
    private var shown: List<Any> = emptyList()
    private var shownAt = 0L
    private val main = Handler(Looper.getMainLooper())

    fun show(context: Context, batch: WorkBatch, onCancel: () -> Unit = {}) {
        this.batch = batch
        this.onCancel = onCancel
        if (batch.active.isEmpty()) {
            if (running) finish(context)
            return
        }
        if (!running) {
            running = true
            started = true
            manager(context).cancel(resultId)
            // refused while in the background: the work goes on without it
            runCatching { ContextCompat.startForegroundService(context, Intent(context, holder)) }
                .onFailure { Log.w("BunnyLoader", "work: service refused", it) }
            return
        }
        val content = batch.active.map { it.title to it.state }
        val wait = if (content == shown) shownAt + MIN_GAP_MS - SystemClock.elapsedRealtime() else 0L
        main.removeCallbacksAndMessages(null)
        if (wait <= 0) post(context) else main.postDelayed({ post(context) }, wait)
    }

    private fun post(context: Context) {
        if (service == null || !running || batch.active.isEmpty()) return
        shown = batch.active.map { it.title to it.state }
        shownAt = SystemClock.elapsedRealtime()
        manager(context).notify(progressId, progress(context))
    }

    fun cancel() = onCancel()

    private fun onAppShown(context: Context) {
        manager(context).cancel(resultId)
        if (running && batch.active.isEmpty()) stop()
    }

    fun progress(context: Context): Notification {
        val active = batch.active
        val single = active.singleOrNull()
        val builder = builder(context)
            .setContentTitle(titleFor(active))
            .setContentText(if (single != null) label(single) else active.joinToString(", ") { it.title })
            .setProgress(100, (batch.progress * 100).toInt(), active.none { it.state in MEASURED })
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        cancelLabel(active)?.let {
            val cancel = Intent(context, holder).setAction(WorkService.ACTION_CANCEL)
            builder.addAction(0, it, PendingIntent.getService(context, 0, cancel, PendingIntent.FLAG_IMMUTABLE))
        }
        return builder.build()
    }

    private fun stop() {
        running = false
        shown = emptyList()
        service?.stopSelf()
        service = null
    }

    private fun finish(context: Context) {
        val finished = batch.finished
        val asking = batch.asking.isNotEmpty()
        // the service stays: the staged pack is lost if the system closes the app
        val hold = !visible && asking && service != null
        if (hold) service?.sleep() else stop()
        if (visible || finished.isEmpty()) return
        val (installed, failed) = finished.partition { it.state == WorkBatch.State.INSTALLED }
        val text = when {
            asking -> tr("DownloadsNeedAnswer", names(batch.asking))
            finished.size == 1 -> finished[0].message
            // names, not a count: the small ones aren't here
            else -> listOfNotNull(
                failed.takeIf { it.isNotEmpty() }?.let { tr("Failed", names(it)) },
                installed.takeIf { it.isNotEmpty() }?.let(::names),
            ).joinToString("\n")
        }
        val done = builder(context)
            .setContentTitle(if (asking) askTitle else doneTitle)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        manager(context).notify(if (hold) progressId else resultId, done)
    }

    protected fun percent(entry: WorkBatch.Entry) = "${(entry.progress * 100).toInt()}%"

    private fun names(entries: List<WorkBatch.Entry>) = entries.joinToString(", ") { it.title }

    private fun builder(context: Context): NotificationCompat.Builder {
        if (Build.VERSION.SDK_INT >= 26) {
            manager(context).createNotificationChannel(
                NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_LOW),
            )
        }
        // like the home screen icon: brings the task back as it was, game included
        val open = Intent(context, LauncherActivity::class.java)
            .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            // collapsed, Android 12+ hides the app's name
            .setLargeIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setColor(Bl.TitleFill.toArgb())
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    companion object {
        private const val MIN_GAP_MS = 500L // the system drops faster updates
        private val MEASURED = setOf(WorkBatch.State.DOWNLOADING, WorkBatch.State.IMPORTING)
        private var screens = 0
        private val visible get() = screens > 0

        fun onAppVisible(context: Context, visible: Boolean) {
            screens += if (visible) 1 else -1
            if (visible) for (notice in listOf(DownloadNotice, ImportNotice)) notice.onAppShown(context)
        }
    }
}

internal object DownloadNotice : WorkNotice(1, 2, "downloads", DownloadService::class.java) {
    override val channelName get() = tr("Downloads")
    override val doneTitle get() = tr("DownloadsDone")
    override val askTitle get() = doneTitle

    override fun titleFor(active: List<WorkBatch.Entry>): String {
        val single = active.singleOrNull()
        return when {
            single == null -> if (active.any(::stoppable)) tr("DownloadingMany", active.size) else tr("Importing")
            single.state == WorkBatch.State.WAITING -> single.title
            downloading(single) -> tr("DownloadingName", single.title)
            else -> tr("ImportingName", single.title)
        }
    }

    override fun label(entry: WorkBatch.Entry) = when {
        entry.state == WorkBatch.State.WAITING -> tr("DownloadWaiting")
        downloading(entry) -> percent(entry)
        else -> null
    }

    private fun downloading(entry: WorkBatch.Entry) =
        entry.state == WorkBatch.State.DOWNLOADING && entry.progress < 1f

    override fun cancelLabel(active: List<WorkBatch.Entry>) =
        if (active.any(::stoppable)) tr(if (active.size == 1) "Cancel" else "CancelAll") else null

    private fun stoppable(entry: WorkBatch.Entry) = entry.state != WorkBatch.State.INSTALLING
}

internal object ImportNotice : WorkNotice(3, 4, "imports", ImportService::class.java) {
    override val channelName get() = tr("Import")
    override val doneTitle get() = tr("ImportDone")
    override val askTitle get() = tr("ImportingPackage")

    override fun titleFor(active: List<WorkBatch.Entry>) =
        active.singleOrNull()?.let { tr("ImportingName", it.title) } ?: tr("ImportingMany", active.size)

    override fun label(entry: WorkBatch.Entry) =
        if (entry.state == WorkBatch.State.IMPORTING) percent(entry) else null
}
