package dev.theaddonn.goodpuppy.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.savedstate.SavedState
import androidx.savedstate.read
import androidx.savedstate.savedState
import dev.theaddonn.goodpuppy.Graph
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.GpJson
import dev.theaddonn.goodpuppy.data.InviteLabels
import dev.theaddonn.goodpuppy.data.Inviter
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.i18n.Strings
import io.ktor.http.Url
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

class AppViewModel(
    val graph: Graph,
    saved: SavedStateHandle,
    /** [progress] from an earlier run, where the system keeps no saved state for us (iOS). */
    earlier: String? = null,
) : ViewModel() {
    private val stack = mutableStateListOf<Route>(Route.Splash)
    val route: Route get() = stack.last()
    val canGoBack: Boolean get() = pageBehind || route.let { it is Route.Main && it.tab != "home" }

    /** Whether there is a page under this one, which a tab other than the first doesn't count as. */
    val pageBehind: Boolean get() = stack.size > 1

    /** How the last change of page should move. */
    var direction = Direction.FADE
        private set

    var draft by mutableStateOf(Onboarding())
    var toast by mutableStateOf("")
        private set
    private var toastJob: Job? = null

    /** Whether the loss of the connection has been said and not yet taken back. */
    var saidOffline = false

    /** True from a cold start until its animation is over, which a link to somewhere does without. */
    var launching by mutableStateOf(false)
        private set

    /** Where to land once the splash screen has checked the session. */
    private var wantedTab: String? = null

    init {
        // The system may kill the app while someone is off reading the terms or fetching a password.
        restore(saved.get<SavedState>(KEY_PROGRESS)?.read { getStringOrNull(KEY_PROGRESS) } ?: earlier)
        saved.setSavedStateProvider(KEY_PROGRESS) { savedState { putString(KEY_PROGRESS, progress()) } }
        launching = route == Route.Splash
    }

    /** Where someone is in signing up, to be handed back to the next run. Holds no password. */
    fun progress(): String = GpJson.encodeToString(Progress.serializer(), Progress(stack.toList(), draft))

    // Signed in, the splash screen finds the right place by itself.
    private fun restore(saved: String?) {
        val progress = saved?.let { runCatching { GpJson.decodeFromString<Progress>(it) }.getOrNull() } ?: return
        if (progress.stack.isEmpty() || graph.prefs.session.value != null) return
        stack.clear()
        stack.addAll(progress.stack)
        draft = progress.draft
    }

    val strings: Strings
        get() = Strings(graph.prefs.settings.value.lang, graph.engine.data.value?.state?.pair)

    // ---- navigation ----

    fun push(next: Route) {
        if (route == next) return
        direction = Direction.FORWARD
        stack.add(next)
    }

    fun replace(next: Route) {
        direction = Direction.FADE
        stack[stack.lastIndex] = next
    }

    /** Forget the history, e.g. after signing in or out. */
    fun reset(next: Route) {
        direction = Direction.FADE
        stack.clear()
        stack.add(next)
    }

    fun back() {
        if (stack.size > 1) {
            direction = Direction.BACK
            stack.removeAt(stack.lastIndex)
        } else {
            replace(Route.Main())
        }
    }

    /** Tabs don't pile up: back from any of them goes home, then leaves the app. */
    fun selectTab(tab: String) = reset(Route.Main(tab))

    fun openTab(tab: String) {
        if (tab !in setOf("home", "ledger", "shop", "puppies", "settings")) return
        // "Invite someone" is a page on top of the tabs, so it can be left for one.
        val current = route
        if (current is Route.Main || (current is Route.Invite && current.add)) selectTab(tab) else wantedTab = tab
        // Someone on their way to a place, from a notification say, isn't there to be welcomed.
        launched()
    }

    fun takeWantedTab(): String = (wantedTab ?: "home").also { wantedTab = null }

    fun launched() {
        launching = false
    }

    fun openJoin(code: String) {
        launched()
        reset(Route.Splash)
        replace(Route.Join(code))
    }

    /**
     * Opens a link to the website (`/join?c=…`, `/app/…`) or one of our own `goodpuppy://` links,
     * as used by notifications and, on iOS, by links from other apps.
     */
    fun openLink(link: String) {
        val url = runCatching { Url(link) }.getOrNull() ?: return
        val path = url.encodedPath
        val site = url.protocol.name == "https" && url.host == "goodpuppy.app"
        val own = url.protocol.name == "goodpuppy"
        when {
            (site && path.startsWith("/join")) || (own && url.host == "join") ->
                openJoin(url.parameters["c"].orEmpty())

            (own && url.host == "open") || (site && path.startsWith("/app/")) ->
                openTab(path.trimEnd('/').substringAfterLast('/'))
        }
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

    /** Changes on their way to the server. Kept here: leaving a screen must not allow a second one. */
    private val sending = mutableStateListOf<String>()

    fun isSending(key: String): Boolean = key in sending

    /** [request], unless one with the same [key] is still on its way. */
    fun once(key: String, block: suspend CoroutineScope.() -> Unit) {
        if (key in sending) return
        sending.add(key)
        request {
            try {
                block()
            } finally {
                sending.remove(key)
            }
        }
    }

    fun chooseLanguage(lang: String) {
        graph.prefs.updateSettings { it.copy(lang = lang, langChosen = true) }
        graph.notifier.setUp(graph.engine.data.value?.state)
        val session = graph.prefs.session.value ?: return
        // The account remembers the language too; not worth bothering anyone if this fails.
        request(onError = {}) { graph.api.updateLang(session.user.id, lang) }
    }

    // ---- keys ----

    /** Asked for by a desktop's keys, until the page that can do it has. */
    var command by mutableStateOf<Command?>(null)

    /** Sheets and questions on screen. The keys that get about wait until there are none. */
    var modals by mutableIntStateOf(0)

    private companion object {
        const val KEY_PROGRESS = "progress"
    }
}

/** [NEW] is a new reward in the shop and a new ledger entry elsewhere; [SEARCH] searches the ledger. */
enum class Command { NEW, SEARCH }
