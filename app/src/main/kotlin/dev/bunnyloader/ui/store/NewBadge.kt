package dev.bunnyloader.ui.store

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.pixelImage
import kotlinx.coroutines.delay

private val NEW_BADGE_WIDTH = 30.dp
private const val NEW_BADGE_FADE_MS = 220

@Composable
internal fun NewBadge(uid: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var visible by remember(uid) { mutableStateOf(NewBadgeClock.remainingMs(context, uid) > 0) }
    if (visible) {
        LaunchedEffect(uid) {
            delay(NewBadgeClock.remainingMs(context, uid))
            visible = false
        }
    }
    AnimatedVisibility(
        visible,
        modifier = modifier,
        enter = EnterTransition.None,
        exit = fadeOut(tween(NEW_BADGE_FADE_MS)),
    ) {
        Image(
            bitmap = pixelImage(R.drawable.ic_new),
            contentDescription = tr("New"),
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(NEW_BADGE_WIDTH, NEW_BADGE_WIDTH * 10f / 21f),
        )
    }
}
