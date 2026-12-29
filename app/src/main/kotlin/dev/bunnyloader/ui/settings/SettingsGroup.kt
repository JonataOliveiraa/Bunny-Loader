package dev.bunnyloader.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.mix

@Composable
internal fun SettingsGroup(vararg rows: @Composable () -> Unit) {
    PixelCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { i, row ->
                if (i > 0) SettingsDivider()
                row()
            }
        }
    }
}

@Composable
internal fun SettingsDivider() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Bl.Panel.mix(Bl.Night, 0.45f)))
        Box(Modifier.fillMaxWidth().height(2.dp).background(Bl.Panel.mix(Color.White, 0.08f)))
    }
}
