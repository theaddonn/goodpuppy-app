package dev.theaddonn.goodpuppy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.theaddonn.goodpuppy.notify.RealtimeService
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Root

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels {
        viewModelFactory { initializer { AppViewModel(graph, createSavedStateHandle()) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent { Root(viewModel) }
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
