package dev.bunnyloader.launcher

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.util.networkMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Workshop list, outside its tab: leaving it keeps the results and the scroll. */
class SteamBrowser(private val core: LauncherCore) {
    val listState = LazyListState()
    internal val previews = SteamPreviews(core.context)

    internal var items by mutableStateOf(emptyList<SteamWorkshop.Listing>())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var ended by mutableStateOf(false)
        private set
    var total by mutableStateOf<Int?>(null)
        private set
    internal var tags by mutableStateOf(emptySet<SteamTag>())
        private set
    internal var sort by mutableStateOf(SteamWorkshop.Sort.TREND)

    /** The pack whose page is on screen. */
    internal var open by mutableStateOf<SteamWorkshop.Listing?>(null)

    private var search: SteamWorkshop.Search? = null
    private var page = 0
    private var generation = 0

    // reads the state on tap: two quick taps must not undo each other. null = all
    internal fun toggleTag(tag: SteamTag?) {
        tags = when (tag) {
            null -> emptySet()
            in tags -> tags - tag
            else -> tags + tag
        }
    }

    /** The next page, or the first one of a new search with [reset]. False when there was nothing to load. */
    fun load(query: String, reset: Boolean = false, retry: Boolean = false): Boolean {
        val wanted = SteamWorkshop.Search(query.trim().take(80), tags, sort)
        val changed = search != wanted
        // new search wins over a running one (generation drops the old reply)
        if (loading && !(reset && changed)) return false
        // after an error only the button retries; the scroll would loop
        if (!reset && !retry && error != null) return false
        // the scroll only pages the search on screen
        if (!reset && search != null && changed) return false
        // same search on return: nothing to load again
        if (reset && !changed && items.isNotEmpty() && error == null) return false
        if (reset || changed) {
            search = wanted
            page = 0
            items = emptyList()
            total = null
            ended = false
            generation++
        }
        if (ended) return false
        val current = generation
        val nextPage = page + 1
        loading = true
        error = null
        core.scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { SteamWorkshop.browse(wanted, nextPage) }
            }
            if (current != generation) return@launch
            loading = false
            result.onSuccess { found ->
                page = nextPage
                val known = items.mapTo(HashSet()) { it.id }
                val fresh = found.items.filter { it.id !in known }
                items = items + fresh
                // nothing new = stop, or the paging would loop
                ended = found.last || (found.total == null && fresh.isEmpty())
                total = found.total
            }.onFailure {
                error = networkMessage(it)
            }
        }
        return true
    }
}
