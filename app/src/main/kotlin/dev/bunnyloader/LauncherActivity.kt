package dev.bunnyloader

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.bunnyloader.compile.CompileActivity
import dev.bunnyloader.game.AotImages
import dev.bunnyloader.game.Eligibility
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.AppSplash
import dev.bunnyloader.ui.GameBlockedDialog
import dev.bunnyloader.ui.LanguageConfirmDialog
import dev.bunnyloader.ui.components.LocalRemoteFiles
import dev.bunnyloader.ui.components.LocalRemoteMedia
import dev.bunnyloader.ui.explore.ExploreTab
import dev.bunnyloader.ui.home.HomeTab
import dev.bunnyloader.ui.imports.ImportDialogs
import dev.bunnyloader.ui.imports.ImportOverlay
import dev.bunnyloader.ui.modpage.ModBackdrop
import dev.bunnyloader.ui.modpage.ModDetail
import dev.bunnyloader.ui.packages.PackagesTab
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelDisk
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.scenery.Scenery
import dev.bunnyloader.ui.settings.SettingsTab
import dev.bunnyloader.ui.steam.SteamDetail
import dev.bunnyloader.ui.store.ModUpdatesDialog
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.util.Prefs
import dev.bunnyloader.work.WorkNotice

class LauncherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UiLocalization.initialize(this)
        val model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == LauncherState::class.java)
                return modelClass.cast(LauncherState(Shell.obtain(applicationContext)))
            }
        })[LauncherState::class.java]
        window.setBackgroundDrawableResource(R.color.splash_background)
        setContent {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                var intro by rememberSaveable { mutableStateOf(savedInstanceState == null) }
                LauncherScreen(model.shell, showDialogs = !intro)
                if (intro) AppSplash({ !model.shell.refreshingPackages }) { intro = false }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        WorkNotice.onAppVisible(this, true)
    }

    override fun onStop() {
        WorkNotice.onAppVisible(this, false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        AotImages.requestSync(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideNavigationBar()
    }

    private fun hideNavigationBar() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.navigationBars())
        }
    }
}

private class LauncherState(val shell: Shell) : ViewModel() {
    override fun onCleared() { shell.close() }
}

private enum class Tab(val icon: Int, val label: String) {
    INICIO(R.drawable.ic_tab_inicio, "Home"),
    EXPLORAR(R.drawable.ic_tab_explorar, "Explore"),
    PACOTES(R.drawable.ic_tab_pacotes, "Packages"),
    CONFIG(R.drawable.ic_config, "Settings"),
}

@Composable
private fun LauncherScreen(shell: Shell, showDialogs: Boolean) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var tab by rememberSaveable { mutableStateOf(Tab.INICIO) }
    var blocked by remember { mutableStateOf<Eligibility.Status?>(null) }
    var askLanguage by remember { mutableStateOf(!prefs.launchedBefore) }
    var openMod by rememberSaveable { mutableStateOf<String?>(null) }
    val tabState = rememberSaveableStateHolder()
    val visited = remember { mutableStateListOf(tab) }
    val focus = LocalFocusManager.current

    LaunchedEffect(tab) {
        if (tab == Tab.INICIO || tab == Tab.EXPLORAR) shell.refreshRemote()
    }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(shell.noticing) {
        // refused: it downloads all the same, just w/o the notification
        if (shell.noticing && Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BackHandler(enabled = openMod != null) { openMod = null }
    BackHandler(enabled = openMod == null && shell.steamOpen != null) { shell.steamOpen = null }
    // else the search keyboard covers the page and eats the first back
    LaunchedEffect(openMod, shell.steamOpen) {
        if (openMod != null || shell.steamOpen != null) focus.clearFocus()
    }

    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        var paused = false
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) paused = true
            if (paused && event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                paused = false
                shell.rescan()
                shell.refreshRemote()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val requestFiles = remember(shell) { shell::requestRemoteFiles }
    val mediaEntry = remember(shell) { shell::mediaEntry }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalRemoteFiles provides requestFiles,
        LocalRemoteMedia provides mediaEntry,
    ) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bl.BackdropTop, Bl.BackdropBottom)))) {
            Scenery(covered = NavBarHeight, Modifier.fillMaxSize())
            val detail = openMod?.let { shell.entry(it) }
            val steam = shell.steamOpen.takeIf { detail == null }
            detail?.let { entry ->
                androidx.compose.runtime.key(entry.uid) { ModBackdrop(entry, shell.catalog, Modifier.fillMaxSize()) }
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
                        if (steam != null) SteamDetail(steam, shell) { shell.steamOpen = null }
                    }
                }
                NavBar(
                    current = tab,
                    onSelect = {
                        focus.clearFocus()
                        if (it !in visited) visited.add(it)
                        tab = it
                        openMod = null
                        shell.steamOpen = null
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
            if (showDialogs) ImportDialogs(shell)
            if (showDialogs) ImportOverlay(
                shell,
                Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 124.dp),
            )
        }
    }
}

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
        androidx.compose.runtime.CompositionLocalProvider(LocalTabVisible provides visible) {
            PauseListAnimations({ !visible }) {
                when (tab) {
                    Tab.INICIO -> HomeTab(shell, onOpen)
                    Tab.EXPLORAR -> ExploreTab(shell, onOpen)
                    Tab.PACOTES -> PackagesTab(shell, onOpen)
                    Tab.CONFIG -> SettingsTab(shell)
                }
            }
        }
    }
}

private val NavBarHeight = 88.dp

@Composable
private fun NavBar(current: Tab, onSelect: (Tab) -> Unit, onStart: () -> Unit) {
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
private fun PlayButton(onStart: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = if (pressed) Bl.ButtonPressed else Bl.TitleFill
    val disk = remember(fill, pressed) {
        pixelDisk(
            43, outline = if (pressed) Bl.PressedBorder else Bl.Outline, fill = fill,
            light = fill.mix(Color.White, 0.3f), dark = fill.mix(Bl.Night, 0.45f),
        )
    }
    Box(
        modifier.size(86.dp)
            .clip(CircleShape)
            .clickable(interaction, indication = null, onClick = onStart),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(disk, tr("Play"), Modifier.size(86.dp),
            filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
        PixelIcon(R.drawable.ic_start, 44.dp, Modifier.offset(x = 3.dp, y = if (pressed) 3.dp else 1.dp))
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
