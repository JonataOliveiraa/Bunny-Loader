package dev.bunnyloader.work

/** What a notification shows: every package since the last time none was running. Main thread only. */
internal class WorkBatch(private val onChange: (WorkBatch) -> Unit = {}) {
    enum class State(val running: Boolean) {
        WAITING(true), DOWNLOADING(true), IMPORTING(true), INSTALLING(true),
        INSTALLED(false), FAILED(false), ASKING(false),
    }

    class Entry(val title: String, val state: State, val progress: Float, val message: String)

    private val entries = LinkedHashMap<String, Entry>()

    val active: List<Entry> get() = entries.values.filter { it.state.running }
    val finished: List<Entry> get() = entries.values.filterNot { it.state.running }
    val asking: List<Entry> get() = entries.values.filter { it.state == State.ASKING }

    /** Finished ones count as full, so the bar holds when one ends. */
    val progress: Float
        get() = if (entries.isEmpty()) 0f else entries.values.sumOf {
            when (it.state) {
                State.WAITING -> 0.0
                State.DOWNLOADING, State.IMPORTING -> it.progress.coerceIn(0f, 1f).toDouble()
                else -> 1.0
            }
        }.toFloat() / entries.size

    operator fun contains(id: String) = id in entries

    fun update(id: String, title: String, state: State, progress: Float = 0f, message: String = "") {
        if (state.running && active.isEmpty() && asking.isEmpty()) entries.clear()
        entries[id] = Entry(title, state, progress, message)
        onChange(this)
    }

    fun remove(id: String) {
        if (entries.remove(id) != null) onChange(this)
    }

    companion object {
        private const val MIN_BYTES = 5L * 1024 * 1024

        /** Small ones end in seconds: no notification. 0 or less = unknown size. */
        fun worthNotice(bytes: Long) = bytes <= 0 || bytes >= MIN_BYTES
    }
}
