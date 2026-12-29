package dev.bunnyloader.work

import dev.bunnyloader.localization.tr

internal object ImportNotice : WorkNotice(3, 4, "imports", ImportService::class.java) {
    override val channelName get() = tr("Import")
    override val doneTitle get() = tr("ImportDone")
    override val askTitle get() = tr("ImportingPackage")

    override fun titleFor(active: List<WorkBatch.Entry>) =
        active.singleOrNull()?.let { tr("ImportingName", it.title) } ?: tr("ImportingMany", active.size)

    override fun label(entry: WorkBatch.Entry) =
        if (entry.state == WorkBatch.State.IMPORTING) percent(entry) else null
}
