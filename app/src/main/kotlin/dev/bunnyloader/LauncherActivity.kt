package dev.bunnyloader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.bunnyloader.game.AotImages
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.ui.launcher.AppSplash
import dev.bunnyloader.ui.launcher.LauncherScreen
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
                if (intro) AppSplash({ !model.shell.library.refreshing }) { intro = false }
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
