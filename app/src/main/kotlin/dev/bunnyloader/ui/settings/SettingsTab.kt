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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.BuildConfig
import dev.bunnyloader.R
import dev.bunnyloader.game.BootLog
import dev.bunnyloader.game.BundledRuntime
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.sources.ModSourcesScreen
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.Prefs

@Composable
fun SettingsTab(shell: Shell) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scroll = rememberScrollState()
    var log by remember { mutableStateOf("") }
    val prefs = remember { Prefs(ctx) }
    var enableNewMods by remember { mutableStateOf(prefs.enableOnInstall) }
    var devChannel by remember { mutableStateOf(prefs.devChannel) }
    var errorPanel by remember { mutableStateOf(prefs.errorPanel) }
    var verboseLog by remember { mutableStateOf(prefs.verboseLog) }
    var modMenu by remember { mutableStateOf(prefs.devModMenu) }
    var editor by remember { mutableStateOf(prefs.devEditor) }
    var restart by remember { mutableStateOf(prefs.devRestart) }
    var discordPresence by remember { mutableStateOf(prefs.discordPresence) }
    var sourcesOpen by rememberSaveable { mutableStateOf(false) }
    if (sourcesOpen) {
        ModSourcesScreen(shell) { sourcesOpen = false }
        return
    }

    Box {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = EdgePad)) {
            PixelText(tr("SettingsTitle"), size = Ts.Big, modifier = Modifier.padding(top = 12.dp))
            SectionTitle(tr("Community"))
            SettingsGroup(
                { CommunityLinks() },
                {
                    Setting(
                        tr("DiscordPresence"),
                        tr("DiscordPresenceDescription"),
                        discordPresence,
                    ) { discordPresence = it; prefs.discordPresence = it }
                },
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
                {
                    Setting(
                        tr("EnableOnInstall"),
                        tr("EnableOnInstallDescription"),
                        enableNewMods,
                    ) { enableNewMods = it; prefs.enableOnInstall = it }
                },
                {
                    Setting(
                        tr("ShowErrorsInGame"),
                        tr("ShowErrorsInGameDescription"),
                        errorPanel,
                    ) { errorPanel = it; prefs.errorPanel = it }
                },
                {
                    Setting(
                        tr("DetailedLog"),
                        tr("DetailedLogDescription"),
                        verboseLog,
                    ) { verboseLog = it; prefs.verboseLog = it }
                },
                {
                    Setting(
                        tr("FileCommandChannel"),
                        tr("FileCommandChannelDescription"),
                        devChannel,
                    ) { devChannel = it; prefs.devChannel = it }
                },
            )

            SectionTitle(tr("Developer"))
            PixelButton(tr("ModSources"), { sourcesOpen = true },
                Modifier.fillMaxWidth().padding(bottom = 10.dp), icon = R.drawable.ic_folder)
            SettingsGroup(
                { QuickStartSetting(prefs) },
                {
                    Setting(
                        tr("ModMenu"),
                        tr("ModMenuDescription"),
                        modMenu,
                    ) { modMenu = it; prefs.devModMenu = it }
                },
                {
                    Setting(
                        tr("CSharpEditor"),
                        tr("CSharpEditorDescription"),
                        editor,
                    ) { editor = it; prefs.devEditor = it }
                },
                {
                    Setting(
                        tr("Restart"),
                        tr("RestartDescription"),
                        restart,
                    ) { restart = it; prefs.devRestart = it }
                },
            )

            SectionTitle(tr("Diagnostics"))
            PixelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    PixelText(
                        tr("DiagnosticsDescription"),
                        size = Ts.Small, color = Bl.TextDim,
                    )
                    Row(
                        Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PixelButton(tr("ViewReport"), { log = BootLog.read(ctx) },
                            fontSize = Ts.Small)
                        if (log.isNotEmpty()) {
                            PixelButton(tr("Copy"), {
                                clipboard.setText(AnnotatedString(log))
                            }, fontSize = Ts.Small)
                        }
                    }
                    if (log.isNotEmpty()) {
                        Box(
                            Modifier.fillMaxWidth().padding(top = 10.dp)
                                .pixelPanel(fill = Bl.FrameFill, raised = false).padding(8.dp)
                        ) {
                            Text(log, fontSize = Ts.Tiny.sp, color = Bl.TextDim)
                        }
                    }
                }
            }

            SectionTitle(tr("About"))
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
            LicensesCard(Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(16.dp))
        }
        PixelScrollbar(scroll, Modifier.fillMaxSize())
    }
}
