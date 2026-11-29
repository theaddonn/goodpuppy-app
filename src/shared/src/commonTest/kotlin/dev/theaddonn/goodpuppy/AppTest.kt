package dev.theaddonn.goodpuppy

import androidx.lifecycle.SavedStateHandle
import dev.theaddonn.goodpuppy.data.Prefs
import dev.theaddonn.goodpuppy.data.Session
import dev.theaddonn.goodpuppy.data.User
import dev.theaddonn.goodpuppy.i18n.Language
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.screens.dayLabel
import dev.theaddonn.goodpuppy.ui.screens.qrModules
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class AppTest {
    private val noon = Instant.parse("2026-11-29T12:00:00Z")

    private fun day(created: String, lang: String = "en", zone: String = "UTC") =
        dayLabel(created, Strings(lang), noon, TimeZone.of(zone))

    @Test
    fun `days are named like on the website`() {
        assertEquals("Today", day("2026-11-29 09:21:40.984Z"))
        assertEquals("Yesterday", day("2026-11-28 23:30:00.000Z"))
        assertEquals("Today", day("2026-11-28 23:30:00.000Z", zone = "UTC+02:00"))
        assertEquals("Nov 26", day("2026-11-26 10:00:00.000Z"))
        assertEquals("26 nov", day("2026-11-26 10:00:00.000Z", "es"))
        assertEquals("1 sept", day("2026-09-01 10:00:00.000Z", "es"))
        assertEquals("26. Nov.", day("2026-11-26 10:00:00.000Z", "de"))
        assertEquals("26 de nov.", day("2026-11-26 10:00:00.000Z", "pt"))
        assertEquals("11月26日", day("2026-11-26 10:00:00.000Z", "ja"))
        assertEquals("", day("soon"))
    }

    @Test
    fun `the app starts in the first of the phone's languages that it speaks`() {
        assertEquals(Language.GERMAN, Language.best(listOf("de-AT", "en-US")))
        assertEquals(Language.PORTUGUESE, Language.best(listOf("sv-SE", "pt_PT")))
        assertEquals(Language.CHINESE, Language.best(listOf("zh-Hans-CN")))
        assertNull(Language.best(listOf("sv-SE")))
        assertNull(Language.best(emptyList()))
    }

    @Test
    fun `the server only ever hears the website's languages`() {
        assertEquals("es", Language.of("es").serverCode)
        assertEquals(setOf("en"), Language.entries.filter { it != Language.SPANISH }.map { it.serverCode }.toSet())
    }

    @Test
    fun `what version 1 stored on Android is still read`() {
        val old = FakePlatform()
        old.store.set(
            "settings",
            """{"lang":"en","langChosen":true,"dark":true,"palette":"menta","instantNotifications":true}""",
        )
        old.secrets.set(
            "session",
            """{"token":"t","user":{"id":"u","name":"Alex","avatar_key":"p2","lang":"en"},"refreshedAt":5}""",
        )
        val prefs = Prefs(old.store, old.secrets)
        assertEquals("menta", prefs.settings.value.palette)
        assertEquals("dark", prefs.settings.value.mode)
        assertTrue(prefs.settings.value.instantNotifications)
        assertEquals("Alex", assertNotNull(prefs.session.value).user.name)
    }

    @Test
    fun `the mode follows the system until one is picked`() {
        val platform = FakePlatform()
        fun stored() = Prefs(platform.store, platform.secrets)
        assertEquals("system", stored().settings.value.mode)

        // Someone who had switched dark mode on, and now goes back to the system's.
        platform.store.set("settings", """{"dark":true}""")
        stored().updateSettings { it.copy(mode = "system") }
        assertEquals("system", stored().settings.value.mode)
    }

    private fun viewModel() = AppViewModel(Graph(FakePlatform(), "http://127.0.0.1:1"), SavedStateHandle())

    @Test
    fun `invitation links open the join screen`() {
        listOf("https://goodpuppy.app/join?c=ABCD-1234", "goodpuppy://join?c=ABCD-1234").forEach { link ->
            val vm = viewModel()
            vm.openLink(link)
            assertEquals(Route.Join("ABCD-1234"), vm.route, link)
        }
    }

    @Test
    fun `tab links wait for the splash screen`() {
        val vm = viewModel()
        vm.openLink("goodpuppy://open/shop")
        assertEquals(Route.Splash, vm.route)
        assertEquals("shop", vm.takeWantedTab())
        vm.openLink("https://goodpuppy.app/app/ledger/")
        assertEquals("ledger", vm.takeWantedTab())
        vm.reset(Route.Main())
        vm.openLink("https://goodpuppy.app/app/settings")
        assertEquals(Route.Main("settings"), vm.route)
    }

    @Test
    fun `other links are ignored`() {
        val vm = viewModel()
        listOf(
            "https://evil.example/join?c=X",
            "https://goodpuppy.app/terms",
            "goodpuppy://open/nowhere",
            "nonsense",
            "",
        )
            .forEach(vm::openLink)
        assertEquals(Route.Splash, vm.route)
        assertEquals("home", vm.takeWantedTab())
    }

    @Test
    fun `sign-up progress survives a restart until someone is signed in`() {
        val first = viewModel()
        first.openLink("goodpuppy://join?c=ABCD-1234")
        first.draft = first.draft.copy(name = "Pip", code = "ABCD-1234")
        val graph = Graph(FakePlatform(), "http://127.0.0.1:1")

        val second = AppViewModel(graph, SavedStateHandle(), first.progress())
        assertEquals(Route.Join("ABCD-1234"), second.route)
        assertEquals("Pip", second.draft.name)

        graph.prefs.setSession(Session("t", User("u")))
        assertEquals(Route.Splash, AppViewModel(graph, SavedStateHandle(), first.progress()).route)
    }

    @Test
    fun `the QR code is a square with its finder patterns`() {
        val modules = qrModules("https://goodpuppy.app/join?c=ABCD2345")
        assertTrue(modules.size >= 25 && (modules.size - 17) % 4 == 0, "size ${modules.size}")
        assertTrue(modules.all { it.size == modules.size })
        assertTrue((0..6).all { modules[0][it] && modules[it][0] && modules[0][modules.size - 1 - it] })
    }
}
