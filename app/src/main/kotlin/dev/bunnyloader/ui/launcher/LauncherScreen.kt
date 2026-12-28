package dev.bunnyloader.ui.launcher

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.bunnyloader.compile.CompileActivity
import dev.bunnyloader.game.Eligibility
import dev.bunnyloader.launcher.ImportQuestions
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.ui.components.LocalRemoteFiles
import dev.bunnyloader.ui.components.LocalRemoteMedia
import dev.bunnyloader.ui.explore.ExploreTab
import dev.bunnyloader.ui.home.HomeTab
import dev.bunnyloader.ui.imports.ImportOverlay
import dev.bunnyloader.ui.imports.SubpackDialog
import dev.bunnyloader.ui.modpage.ModBackdrop
import dev.bunnyloader.ui.modpage.ModDetail
import dev.bunnyloader.ui.packages.PackagesTab
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.scenery.Scenery
import dev.bunnyloader.ui.settings.SettingsTab
import dev.bunnyloader.ui.steam.SteamDetail
import dev.bunnyloader.ui.store.ModUpdatesDialog
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.util.Prefs

@Composable
internal fun LauncherScreen(shell: Shell, showDialogs: Boolean) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var blocked by remember { mutableStateOf<Eligibility.Status?>(null) }
    var askLanguage by remember { mutableStateOf(!prefs.launchedBefore) }
    var openMod by rememberSaveable { mutableStateOf<String?>(null) }
    val tabState = rememberSaveableStateHolder()
    val visited = remember { mutableStateListOf(tab) }
    val focus = LocalFocusManager.current

    LaunchedEffect(tab) {
        if (tab == Tab.HOME || tab == Tab.EXPLORE) shell.online.refresh()
    }

    AskForNotifications(needed = shell.noticing)
    BackHandler(enabled = openMod != null) { openMod = null }
    BackHandler(enabled = openMod == null && shell.steam.open != null) { shell.steam.open = null }
    // else the search keyboard covers the page and eats the first back
    LaunchedEffect(openMod, shell.steam.open) {
        if (openMod != null || shell.steam.open != null) focus.clearFocus()
    }

    OnReturn {
        shell.library.rescan()
        shell.online.refresh()
    }

    val requestFiles = remember(shell) { shell.online::requestFiles }
    val mediaEntry = remember(shell) { shell.online::withMedia }
    CompositionLocalProvider(
        LocalRemoteFiles provides requestFiles,
        LocalRemoteMedia provides mediaEntry,
    ) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bl.BackdropTop, Bl.BackdropBottom)))) {
            Scenery(covered = NavBarHeight, Modifier.fillMaxSize())
            val detail = openMod?.let { shell.entry(it) }
            val steam = shell.steam.open.takeIf { detail == null }
            detail?.let { entry ->
                key(entry.uid) { ModBackdrop(entry, shell.catalog, Modifier.fillMaxSize()) }
            }
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
                        for (page in visited) {
                            tabState.SaveableStateProvider(page.name) {
                                CachedTab(page, page == tab && detail == null && steam == null, shell) { openMod = it }
                            }
                        }
                        if (detail != null) ModDetail(detail, shell) { openMod = null }
                        if (steam != null) SteamDetail(steam, shell) { shell.steam.open = null }
                    }
                }
                NavBar(
                    current = tab,
                    onSelect = {
                        focus.clearFocus()
                        if (it !in visited) visited.add(it)
                        tab = it
                        openMod = null
                        shell.steam.open = null
                    },
                    onStart = {
                        val status = Eligibility.check(ctx)
                        if (status == Eligibility.Status.OK) ctx.startActivity(CompileActivity.gameIntent(ctx))
                        else blocked = status
                    },
                )
            }
            if (showDialogs) ModUpdatesDialog(shell)
            blocked?.let { GameBlockedDialog(it) { blocked = null } }
            if (showDialogs && askLanguage) LanguageConfirmDialog {
                prefs.launchedBefore = true
                askLanguage = false
            }
            // once here: cached tabs would each show it
            if (showDialogs) ImportDialogs(shell.questions)
            if (showDialogs) ImportOverlay(
                shell.imports, shell.questions,
                Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 124.dp),
            )
        }
    }
}

/** A tab already opened stays built while another is on screen: coming back is instant. */
@Composable
private fun CachedTab(tab: Tab, visible: Boolean, shell: Shell, onOpen: (String) -> Unit) {
    Box(Modifier.layout { child, constraints ->
        if (visible) {
            val page = child.measure(constraints)
            layout(page.width, page.height) { page.placeRelative(0, 0) }
        } else {
            layout(0, 0) {}
        }
    }) {
        CompositionLocalProvider(LocalTabVisible provides visible) {
            PauseListAnimations({ !visible }) {
                when (tab) {
                    Tab.HOME -> HomeTab(shell, onOpen)
                    Tab.EXPLORE -> ExploreTab(shell, onOpen)
                    Tab.PACKAGES -> PackagesTab(shell, onOpen)
                    Tab.SETTINGS -> SettingsTab(shell)
                }
            }
        }
    }
}

@Composable
private fun ImportDialogs(questions: ImportQuestions) {
    questions.subpacks?.let { pkg -> SubpackDialog(pkg, questions.title, questions::answerSubpacks) }
}

/** Only once something running has a notification to show. */
@Composable
private fun AskForNotifications(needed: Boolean) {
    val ctx = LocalContext.current
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(needed) {
        // refused: it downloads all the same, just w/o the notification
        if (needed && Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Runs [action] each time the app comes back to the screen, not on the first time. */
@Composable
private fun OnReturn(action: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var paused = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) paused = true
            if (paused && event == Lifecycle.Event.ON_RESUME) {
                paused = false
                action()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
