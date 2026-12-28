package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.bunnyloader.BuildConfig
import dev.bunnyloader.R
import dev.bunnyloader.game.BundledRuntime
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.sources.ModSourcesScreen
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.Prefs
import dev.bunnyloader.util.formatCount

@Composable
fun SettingsTab(shell: Shell) {
    val ctx = LocalContext.current
    val scroll = rememberScrollState()
    var log by remember { mutableStateOf("") }
    val prefs = remember { Prefs(ctx) }
    var sourcesOpen by rememberSaveable { mutableStateOf(false) }
    if (sourcesOpen) {
        ModSourcesScreen(shell.sources) { sourcesOpen = false }
        return
    }

    Box {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = EdgePad)) {
            PixelText(tr("SettingsTitle"), size = Ts.Big, modifier = Modifier.padding(top = 12.dp))
            SectionTitle(tr("Community"))
            SettingsGroup(
                { CommunityLinks() },
                { PrefSetting(tr("DiscordPresence"), tr("DiscordPresenceDescription"), prefs::discordPresence) },
            )

            SectionTitle(tr("Collection"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("${shell.library.installed.size}", tr("StatInstalled"), Modifier.weight(1f))
                Stat("${shell.library.enabled.size}", tr("StatEnabled"), Modifier.weight(1f))
                Stat("${shell.catalogEntries.size}", tr("StatInCatalog"), Modifier.weight(1f))
            }

            SectionTitle(tr("WorldsAndCharacters"))
            SavesCard()

            SectionTitle(tr("Appearance"))
            LanguagePicker()

            SectionTitle(tr("Mods"))
            SettingsGroup(
                { PrefSetting(tr("EnableOnInstall"), tr("EnableOnInstallDescription"), prefs::enableOnInstall) },
                { PrefSetting(tr("ShowErrorsInGame"), tr("ShowErrorsInGameDescription"), prefs::errorPanel) },
                { PrefSetting(tr("DetailedLog"), tr("DetailedLogDescription"), prefs::verboseLog) },
                { PrefSetting(tr("FileCommandChannel"), tr("FileCommandChannelDescription"), prefs::devChannel) },
            )

            SectionTitle(tr("Developer"))
            PixelButton(tr("ModSources"), { sourcesOpen = true },
                Modifier.fillMaxWidth().padding(bottom = 10.dp), icon = R.drawable.ic_folder)
            SettingsGroup(
                { QuickStartSetting(prefs) },
                { PrefSetting(tr("ModMenu"), tr("ModMenuDescription"), prefs::devModMenu) },
                { PrefSetting(tr("CSharpEditor"), tr("CSharpEditorDescription"), prefs::devEditor) },
                { PrefSetting(tr("Restart"), tr("RestartDescription"), prefs::devRestart) },
            )

            SectionTitle(tr("Diagnostics"))
            DiagnosticsCard(log) { log = it }

            SectionTitle(tr("About"))
            AboutCard(shell)
            LicensesCard(Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(16.dp))
        }
        PixelScrollbar(scroll, Modifier.fillMaxSize())
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    PixelCard(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PixelText(value, size = Ts.Big, color = Bl.PressedText)
            PixelText(label, size = Ts.Small, color = Bl.TextFaint)
        }
    }
}

/** Versions, credits and the catalog's numbers. */
@Composable
private fun AboutCard(shell: Shell) {
    PixelCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Field("Bunny Loader", "v${BuildConfig.VERSION_NAME}")
                Spacer(Modifier.height(8.dp))
                Field(
                    tr("BundledTerraria"),
                    "${BundledRuntime.VERSION_NAME} (${BundledRuntime.VERSION_CODE})",
                )
                Spacer(Modifier.height(8.dp))
                SceneryCredit()
            }
            SettingsDivider()
            CatalogNumbers(shell, Modifier.padding(vertical = 10.dp))
        }
    }
}

@Composable
private fun Field(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        PixelText(label, size = Ts.Small, color = Bl.TextFaint)
        PixelText(value, size = Ts.Body, color = Bl.Text)
    }
}

@Composable
private fun CatalogNumbers(shell: Shell, modifier: Modifier = Modifier) {
    val total = remember(shell.online.downloadCounts) { shell.online.downloadCounts.values.sum() }
    Row(modifier.fillMaxWidth()) {
        NumberCell("${shell.catalogEntries.size}", tr("StatInCatalog"), Modifier.weight(1f))
        if (total > 0) NumberCell(formatCount(total), tr("StatDownloads"), Modifier.weight(1f))
        NumberCell("${shell.library.installed.size}", tr("StatInstalled"), Modifier.weight(1f))
    }
}

@Composable
private fun NumberCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PixelText(value, size = Ts.Head, color = Bl.PressedText)
        PixelText(label, size = Ts.Small, color = Bl.TextFaint)
    }
}
