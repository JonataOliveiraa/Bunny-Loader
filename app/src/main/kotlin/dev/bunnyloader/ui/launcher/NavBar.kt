package dev.bunnyloader.ui.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix

internal val NavBarHeight = 88.dp

@Composable
internal fun NavBar(current: Tab, onSelect: (Tab) -> Unit, onStart: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(112.dp)) {
        Row(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(NavBarHeight)
                .drawBehind {
                    val u = 2.dp.toPx()
                    val bar = Bl.GamePanel
                    drawRect(Bl.Outline, size = Size(size.width, u * 2))
                    drawRect(bar, Offset(0f, u * 2), Size(size.width, size.height))
                    drawRect(bar.mix(Color.White, 0.18f), Offset(0f, u * 2), Size(size.width, u))
                    drawRect(bar.mix(Bl.Night, 0.22f), Offset(0f, size.height * 0.62f),
                        Size(size.width, size.height * 0.38f))
                    drawRect(bar.mix(Bl.Night, 0.12f), Offset(0f, size.height * 0.62f - u),
                        Size(size.width, u))
                }
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabButton(Tab.INICIO, current, onSelect)
            TabButton(Tab.EXPLORAR, current, onSelect)
            Spacer(Modifier.width(92.dp))
            TabButton(Tab.PACOTES, current, onSelect)
            TabButton(Tab.CONFIG, current, onSelect)
        }
        PlayButton(onStart, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun TabButton(tab: Tab, current: Tab, onSelect: (Tab) -> Unit) {
    val selected = tab == current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val lift by animateFloatAsState(if (selected) -5f else 0f, tween(180), label = "slot")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(interaction, indication = null) { onSelect(tab) }
            .padding(horizontal = 2.dp),
    ) {
        Box(
            Modifier.offset(y = lift.dp).size(54.dp, 46.dp)
                .pixelPanel(
                    fill = if (selected) Bl.SlotGold else Bl.Select,
                    outline = when {
                        pressed -> Bl.PressedBorder
                        selected -> Bl.SlotGoldOutline
                        else -> Bl.Outline
                    },
                    corner = PixelCorner.LARGE,
                ),
            contentAlignment = Alignment.Center,
        ) {
            PixelIcon(tab.icon, if (selected) 32.dp else 28.dp, alpha = if (selected || pressed) 1f else 0.85f)
        }
        PixelText(
            tr(tab.label),
            size = Ts.Small,
            color = if (selected || pressed) Bl.PressedText else Bl.TextDim,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}
