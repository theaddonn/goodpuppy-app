package dev.theaddonn.goodpuppy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.theaddonn.goodpuppy.notify.RealtimeService
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Root
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent { Root(viewModel) }

        // Live updates for as long as the app is on screen and signed in.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                graph.prefs.session.map { it?.user?.id }.distinctUntilChanged().collectLatest { userId ->
                    if (userId == null) return@collectLatest
                    graph.realtime.acquire()
                    try {
                        awaitCancellation()
                    } finally {
                        graph.realtime.release()
                    }
                }
            }
        }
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
        val data = intent?.data ?: return
        when {
            data.scheme == "https" && data.path?.startsWith("/join") == true ->
                viewModel.openJoin(data.getQueryParameter("c").orEmpty())

            // Our notifications, and the site's /app/... pages. Its other pages just open the app.
            data.scheme == "goodpuppy" && data.host == "open" ||
                data.scheme == "https" && data.path?.startsWith("/app/") == true ->
                viewModel.openTab(data.lastPathSegment.orEmpty())
        }
    }
}
