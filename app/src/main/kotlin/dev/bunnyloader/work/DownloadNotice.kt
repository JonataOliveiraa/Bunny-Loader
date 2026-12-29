package dev.bunnyloader.work

import dev.bunnyloader.localization.tr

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
