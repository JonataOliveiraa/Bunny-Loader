package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.markdown.Markdown
import dev.bunnyloader.ui.markdown.MarkdownView
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.markdown.MdStyle
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class LegalText(val title: String, val file: String) {
    LICENSE("License", "LICENSE.md"),
    THIRD_PARTY("ThirdParties", "THIRD_PARTY_NOTICES.md"),
}

@Composable
fun LicensesCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var open by remember { mutableStateOf<LegalText?>(null) }

    PixelCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            PixelText(tr("License"), size = Ts.Item)
            PixelText(
                tr("LicenseSummary"),
                size = Ts.Small, color = Bl.TextFaint,
            )
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (text in LegalText.entries) {
                    PixelButton(tr(text.title), { open = text }, Modifier.weight(1f),
                        fontSize = Ts.Small)
                }
            }
        }
    }

    open?.let { text ->
        val blocks by produceState<List<MdBlock>?>(null, text) {
            value = withContext(Dispatchers.IO) {
                runCatching { ctx.assets.open("legal/${text.file}").bufferedReader().use { it.readText() } }
                    .map(Markdown::parse).getOrDefault(emptyList())
            }
        }
        val md = remember(uriHandler) {
            MdContext(
                style = MdStyle(),
                image = { null },
                sprite = { _, _ -> null },
                openUrl = { url -> runCatching { uriHandler.openUri(url) } },
            )
        }
        PixelDialog(tr(text.title), onDismiss = { open = null }) {
            Box(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                when {
                    blocks == null -> Unit
                    blocks!!.isEmpty() -> PixelText(tr("TextNotInApk"), size = Ts.Small, color = Bl.Bad)
                    else -> MarkdownView(blocks!!, md)
                }
            }
            PixelButton(tr("Close"), { open = null }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }
}
