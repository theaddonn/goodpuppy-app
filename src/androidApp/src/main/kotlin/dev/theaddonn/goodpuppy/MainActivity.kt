package dev.theaddonn.goodpuppy

import android.content.Intent
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.theaddonn.goodpuppy.notify.RealtimeService
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Root
import dev.theaddonn.goodpuppy.ui.SystemSplash
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels {
        viewModelFactory { initializer { AppViewModel(graph, createSavedStateHandle()) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        val splash = takeOverSplash()
        setContent { Root(viewModel, splash) }
    }

    /**
     * Since Android 12 the system shows the paw while the app starts. The launch animation draws it in the
     * same place, so the one gives way to the other at once, without the system's fade.
     */
    private fun takeOverSplash(): SystemSplash {
        if (Build.VERSION.SDK_INT < 31) return SystemSplash()
        if (viewModel.launching) splashScreen.setOnExitAnimationListener { it.remove() }
        val mode = graph.prefs.settings.value.mode
        if (Build.VERSION.SDK_INT < 33) return SystemSplash(paw = true)
        // Light or dark chosen in the app holds for the next start's splash screen too.
        lifecycleScope.launch {
            graph.prefs.settings.map { it.mode }.distinctUntilChanged().collect {
                splashScreen.setSplashScreenTheme(
                    when (it) {
                        "light" -> R.style.Theme_GoodPuppy_Light
                        "dark" -> R.style.Theme_GoodPuppy_Dark
                        else -> Resources.ID_NULL
                    },
                )
            }
        }
        return SystemSplash(paw = true, dark = if (mode == "system") null else mode == "dark")
    }

    override fun onStart() {
        super.onStart()
        RealtimeService.apply(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Links to the website, and taps on our own notifications. */
    private fun handle(intent: Intent?) {
        intent?.dataString?.let(viewModel::openLink)
    }
}
