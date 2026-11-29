package dev.theaddonn.goodpuppy.ui

import android.app.Application
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.bundleOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.GpJson
import dev.theaddonn.goodpuppy.data.InviteLabels
import dev.theaddonn.goodpuppy.data.Inviter
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.graph
import dev.theaddonn.goodpuppy.i18n.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The website's routes. */
@Serializable
sealed interface Route {
    @Serializable data object Splash : Route
    @Serializable data class Lang(val next: Route?) : Route
    @Serializable data object Welcome : Route
    @Serializable data object Profile : Route
    @Serializable data object Account : Route
    @Serializable data class Join(val code: String) : Route
    @Serializable data object PairUp : Route
    @Serializable data class Invite(val add: Boolean = false, val fresh: Boolean = false) : Route
    @Serializable data object Login : Route
    @Serializable data class Main(val tab: String = "home") : Route
}

/** What has been filled in so far while signing up. */
@Serializable
data class Onboarding(
    val joining: Boolean = false,
    val name: String = "",
    val avatar: String = "p1",
    val role: String = ROLE_PUPPY,
    val code: String = "",
    val inviter: Inviter? = null,
    val labels: InviteLabels? = null,
)

/** Sign-up progress, as the website keeps it in the browser's session storage. */
@Serializable
private data class Progress(val stack: List<Route>, val draft: Onboarding)

class AppViewModel(application: Application, saved: SavedStateHandle) : AndroidViewModel(application) {
    val graph = application.graph

    private val stack = mutableStateListOf<Route>(Route.Splash)
    val route: Route get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1 || route.let { it is Route.Main && it.tab != "home" }

    var draft by mutableStateOf(Onboarding())
    var toast by mutableStateOf("")
        private set
    private var toastJob: Job? = null

    /** Where to land once the splash screen has checked the session. */
    private var wantedTab: String? = null

    init {
        // Android may kill the app while someone is off reading the terms or fetching a password.
        // Signed in, the splash screen finds the right place by itself.
        val progress = saved.get<Bundle>(KEY_PROGRESS)?.getString(KEY_PROGRESS)
            ?.let { runCatching { GpJson.decodeFromString<Progress>(it) }.getOrNull() }
        if (progress != null && progress.stack.isNotEmpty() && graph.prefs.session.value == null) {
            stack.clear()
            stack.addAll(progress.stack)
            draft = progress.draft
        }
        saved.setSavedStateProvider(KEY_PROGRESS) {
            bundleOf(KEY_PROGRESS to GpJson.encodeToString(Progress.serializer(), Progress(stack.toList(), draft)))
        }
    }

    val strings: Strings
        get() = Strings(graph.prefs.settings.value.lang, graph.engine.data.value?.state?.pair)

    // ---- navigation ----

    fun push(next: Route) {
        if (route != next) stack.add(next)
    }

    fun replace(next: Route) {
        stack[stack.lastIndex] = next
    }

    /** Forget the history, e.g. after signing in or out. */
    fun reset(next: Route) {
        stack.clear()
        stack.add(next)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else replace(Route.Main())
    }

    /** Tabs don't pile up: back from any of them goes home, then leaves the app. */
    fun selectTab(tab: String) = reset(Route.Main(tab))

    fun openTab(tab: String) {
        if (tab !in setOf("home", "ledger", "shop", "puppies", "settings")) return
        // "Invite someone" is a page on top of the tabs, so it can be left for one.
        val current = route
        if (current is Route.Main || current is Route.Invite && current.add) selectTab(tab) else wantedTab = tab
    }

    fun takeWantedTab(): String = (wantedTab ?: "home").also { wantedTab = null }

    fun openJoin(code: String) {
        reset(Route.Splash)
        replace(Route.Join(code))
    }

    // ---- feedback ----

    fun showToast(message: String) {
        toast = message
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(3500)
            toast = ""
        }
    }

    /**
     * Runs a request that may outlive the screen that started it; failures become a toast unless
     * [onError] handles them.
     */
    fun request(onError: ((ApiException) -> Unit)? = null, block: suspend CoroutineScope.() -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: ApiException) {
                if (onError != null) onError(e) else showToast(strings.serverError(e.status, e.serverMessage))
            }
        }
    }

    fun chooseLanguage(lang: String) {
        graph.prefs.updateSettings { it.copy(lang = lang, langChosen = true) }
        graph.notifier.createChannels(graph.engine.data.value?.state)
        val session = graph.prefs.session.value ?: return
        // The account remembers the language too; not worth bothering anyone if this fails.
        request(onError = {}) { graph.api.updateLang(session.user.id, lang) }
    }

    private companion object {
        const val KEY_PROGRESS = "progress"
    }
}
