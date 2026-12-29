package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.markdown.MarkdownView
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.markdown.MdText
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.util.formatDate

private val VERSION_HEAD = Regex(
    "^\\[?v?(\\d+(?:\\.\\d+)+[\\w.+-]*)]?(?:\\s*[-–—(]?\\s*\\(?(\\d{4}-\\d{2}-\\d{2})\\)?)?\\s*[-–—:]?\\s*(.*)$",
    RegexOption.IGNORE_CASE,
)

@Composable
internal fun ChangelogView(blocks: List<MdBlock>, current: String, ctx: MdContext) {
    val intro = mutableListOf<MdBlock>()
    val versions = mutableListOf<Triple<MatchResult, MutableList<MdBlock>, Int>>()
    for (b in blocks) {
        val head = (b as? MdBlock.Heading)?.takeIf { it.level <= 2 }?.let { VERSION_HEAD.matchEntire(it.text.trim()) }
        when {
            head != null -> versions += Triple(head, mutableListOf(), versions.size)
            versions.isEmpty() -> intro += b
            else -> versions.last().second += b
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shownIntro = intro.filterNot { it is MdBlock.Heading && it.level == 1 && versions.isNotEmpty() }
        if (shownIntro.isNotEmpty()) MarkdownView(shownIntro, ctx)
        for ((head, body, index) in versions) {
            VersionCard(head.groupValues[1], head.groupValues[2], head.groupValues[3],
                body, current, index == 0, ctx)
        }
    }
}

@Composable
private fun VersionCard(
    version: String, date: String, title: String,
    body: List<MdBlock>, current: String, openFirst: Boolean, ctx: MdContext,
) {
    val isCurrent = version.removePrefix("v") == current.removePrefix("v")
    var open by rememberSaveable(version) { mutableStateOf(openFirst || isCurrent) }
    val st = ctx.style
    Column(
        Modifier.fillMaxWidth().pixelPanel(
            fill = st.panel.mix(Bl.Night, if (open) 0.15f else 0.3f), raised = !open,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().pixelClickable { open = !open }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelTag("v$version", if (isCurrent) st.accent.mix(Bl.Night, 0.45f) else Bl.TitleFill)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                if (title.isNotBlank()) {
                    MdText(title, ctx, size = Ts.Body, color = st.heading)
                }
                if (date.isNotBlank()) {
                    PixelText(formatDate(date), size = Ts.Tiny, color = Bl.TextMuted)
                }
            }
            if (isCurrent) PixelTag(tr("Current"), st.accent.mix(Bl.Night, 0.45f), Modifier.padding(end = 8.dp))
            PixelText(if (open) "-" else "+", size = Ts.Head, color = st.accent)
        }
        if (open && body.isNotEmpty()) {
            MarkdownView(body, ctx, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
    }
}
