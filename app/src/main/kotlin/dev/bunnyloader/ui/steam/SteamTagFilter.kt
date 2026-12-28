package dev.bunnyloader.ui.steam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.ui.explore.SourceTab
import dev.bunnyloader.ui.theme.EdgePad

@Composable
internal fun SteamTagFilter(selected: Set<SteamTag>, onToggle: (SteamTag?) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = EdgePad),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SourceTab(tr("FilterAll"), selected.isEmpty(), Modifier) { onToggle(null) }
        for (tag in SteamTag.FILTERS) {
            SourceTab(tr(tag.label), tag in selected, Modifier) { onToggle(tag) }
        }
    }
}
