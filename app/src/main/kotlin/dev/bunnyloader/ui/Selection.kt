package dev.bunnyloader.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/** Caixa de marcação pixel da seleção múltipla, compartilhada entre Pacotes e Modpacks. */
@Composable
fun SelectCheckbox(checked: Boolean) {
    Box(
        Modifier.padding(end = 10.dp).size(28.dp)
            .pixelPanel(fill = if (checked) Bl.TitleFill else Bl.FrameFill, raised = checked),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Canvas(Modifier.size(18.dp)) {
                val points = listOf(
                    Offset(size.width * 0.12f, size.height * 0.52f),
                    Offset(size.width * 0.38f, size.height * 0.78f),
                    Offset(size.width * 0.88f, size.height * 0.22f),
                )
                for (i in 0 until points.lastIndex) drawLine(
                    Bl.PressedText, points[i], points[i + 1], strokeWidth = 4f, cap = StrokeCap.Square)
            }
        }
    }
}

/** Tremida do item selecionado, compartilhada entre Pacotes e Modpacks. */
@Composable
fun Modifier.tremble(seed: String): Modifier {
    val transition = rememberInfiniteTransition(label = "tremble")
    val phase = (seed.hashCode() and 0xFF) / 255f
    fun spec(ms: Int) = infiniteRepeatable(tween<Float>(ms, easing = LinearEasing), RepeatMode.Reverse)
    val dx by transition.animateFloat(-1.5f, 1.5f, spec(90 + (phase * 70).toInt()), label = "trembleX")
    val dy by transition.animateFloat(1f, -1f, spec(70 + (phase * 90).toInt()), label = "trembleY")
    return this.offset(x = dx.dp, y = dy.dp)
}
