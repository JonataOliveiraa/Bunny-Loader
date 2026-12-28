package dev.bunnyloader.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.pixelImage
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private class CommunityLink(val name: String, val icon: Int, val url: String)

private val COMMUNITY_LINKS = listOf(
    CommunityLink("YouTube", R.drawable.ic_social_youtube, "https://www.youtube.com/@BunnyLoader"),
    CommunityLink("TikTok", R.drawable.ic_social_tiktok, "https://www.tiktok.com/@bunny_loader"),
    CommunityLink("GitHub", R.drawable.ic_social_github, "https://github.com/JonataOliveiraa/Bunny-Loader"),
    CommunityLink("Discord", R.drawable.ic_social_discord, "https://discord.gg/bunny-loader"),
)

private const val BOB_FRAME_MS = 1000L

@Composable
fun CommunityLinks(modifier: Modifier = Modifier) {
    val visible = LocalTabVisible.current
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(visible) {
        while (visible) {
            delay(BOB_FRAME_MS)
            frame = 1 - frame
        }
    }
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp)) {
        COMMUNITY_LINKS.forEachIndexed { index, link ->
            // neighbours take turns, one art pixel up or none
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                CommunityIcon(link) { (frame + index) % 2 == 0 }
            }
        }
    }
}

@Composable
private fun CommunityIcon(link: CommunityLink, raised: () -> Boolean) {
    val uriHandler = LocalUriHandler.current
    val image = pixelImage(link.icon)
    val density = LocalDensity.current
    // whole screen pixels per art pixel, or the art comes out uneven
    val unit = with(density) { 3.5.dp.toPx() }.roundToInt().coerceAtLeast(1)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Image(
        bitmap = image,
        contentDescription = link.name,
        filterQuality = FilterQuality.None,
        modifier = Modifier
            .clickable(interaction, indication = null) { runCatching { uriHandler.openUri(link.url) } }
            .size(with(density) { (image.width * unit).toDp() }, with(density) { (image.height * unit).toDp() })
            .graphicsLayer { translationY = if (pressed) unit.toFloat() else if (raised()) -unit.toFloat() else 0f },
    )
}
