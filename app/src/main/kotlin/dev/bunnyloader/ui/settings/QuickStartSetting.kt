package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.bunnyloader.game.SaveFiles
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.PixelSelect
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SwitchSprite
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun QuickStartSetting(prefs: Prefs) {
    val ctx = LocalContext.current
    val visible = LocalTabVisible.current
    val saves by produceState<Pair<List<SaveFiles.Save>, List<SaveFiles.Save>>?>(null, ctx, visible) {
        if (visible) value = withContext(Dispatchers.IO) { SaveFiles.players(ctx) to SaveFiles.worlds(ctx) }
    }
    val players = saves?.first.orEmpty()
    val worlds = saves?.second.orEmpty()
    var on by remember { mutableStateOf(prefs.quickStart) }
    var playerFile by remember { mutableStateOf(prefs.quickPlayer) }
    var worldFile by remember { mutableStateOf(prefs.quickWorld) }

    val player = players.firstOrNull { it.file == playerFile } ?: players.firstOrNull()
    val fitting = worlds.filter { player == null || it.journey == player.journey }
    val worldOptions: List<SaveFiles.Save?> = if (player == null) listOf(null) else fitting + null
    val world = when (worldFile) {
        Prefs.TITLE_ONLY -> null
        else -> fitting.firstOrNull { it.file == worldFile } ?: fitting.firstOrNull()
    }

    LaunchedEffect(on, saves, player?.file, world?.file) {
        if (!on || saves == null) return@LaunchedEffect
        prefs.quickPlayer = player?.file ?: ""
        prefs.quickWorld = world?.file ?: Prefs.TITLE_ONLY
    }

    Column(Modifier.padding(12.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                PixelText(tr("QuickStart"), size = Ts.Item)
                PixelText(
                    tr("QuickStartDescription"),
                    size = Ts.Small, color = Bl.TextFaint,
                )
            }
            SwitchSprite(on) { on = !on; prefs.quickStart = on }
        }
        if (on) {
            if (saves == null) {
                PixelText(tr("LoadingCharactersAndWorlds"), size = Ts.Small,
                    modifier = Modifier.padding(top = 10.dp))
            } else if (player == null) {
                PixelText(
                    tr("NoSavedCharacters"),
                    size = Ts.Small, color = Bl.TextDim, modifier = Modifier.padding(top = 10.dp),
                )
            } else {
                PixelText(tr("Character"), size = Ts.Small, color = Bl.TextFaint,
                    modifier = Modifier.padding(top = 10.dp))
                val pi = players.indexOf(player)
                PixelSelect(
                    saveLabel(player),
                    onPrev = { playerFile = players[(pi - 1).mod(players.size)].file },
                    onNext = { playerFile = players[(pi + 1).mod(players.size)].file },
                    modifier = Modifier.padding(top = 4.dp),
                )
                PixelText(tr("World"), size = Ts.Small, color = Bl.TextFaint,
                    modifier = Modifier.padding(top = 8.dp))
                val wi = worldOptions.indexOf(world)
                val pickWorld = { i: Int ->
                    worldFile = worldOptions[i.mod(worldOptions.size)]?.file ?: Prefs.TITLE_ONLY
                }
                PixelSelect(
                    world?.let { saveLabel(it) } ?: tr("QuickStartNone"),
                    onPrev = { pickWorld(wi - 1) },
                    onNext = { pickWorld(wi + 1) },
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (fitting.isEmpty()) {
                    PixelText(
                        if (player.journey) tr("NoSavedJourneyWorlds") else tr("NoSavedWorlds"),
                        size = Ts.Small, color = Bl.TextDim, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

private fun saveLabel(save: SaveFiles.Save) = if (save.journey) tr("JourneyWorldLabel", save.name) else save.name
