package dev.bunnyloader.ui.store

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelIcon

@Composable
fun StoreLoadingIcon(modifier: Modifier = Modifier) {
    val animation = rememberInfiniteTransition(label = "carregamento da loja")
    val angle by animation.animateFloat(0f, 360f,
        infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
        label = "giro")
    PixelIcon(R.drawable.ic_refresh, 24.dp,
        modifier.graphicsLayer { rotationZ = angle }.semantics { contentDescription = tr("LoadingMods") })
}
