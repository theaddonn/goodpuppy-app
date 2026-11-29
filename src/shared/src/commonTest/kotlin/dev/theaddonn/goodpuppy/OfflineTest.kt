package dev.theaddonn.goodpuppy

import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.Session
import dev.theaddonn.goodpuppy.data.User
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.notify.Outdated
import dev.theaddonn.goodpuppy.ui.screens.timeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Keeping what was read, for when it can't be read again. The tests needing a server use the mock. */
class OfflineTest {
    private val url = testEnvironment("GP_MOCK_URL")

    private fun server(block: suspend (String) -> Unit) = runTest(timeout = 90.seconds) {
        val base = url ?: return@runTest println("GP_MOCK_URL is not set; skipped")
        check("goodpuppy.app" !in base) { "Mock only." }
        withContext(Dispatchers.Default) {
            Graph(FakePlatform(), base).api
                .call("POST", "/_mock/reset", buildJsonObject { put("scenario", "default") }, token = null)
            block(base)
        }
    }

    /** One device: what its first run read, and later runs that share its storage. */
    private suspend fun readOnce(base: String): FakePlatform {
        val platform = FakePlatform()
        val graph = Graph(platform, base)
        graph.api.login("owner@test.local", "password123")
        graph.engine.sync()
        assertNull(graph.engine.outdated.value)
        return platform
    }

    @Test
    fun `a later start without a server shows the copy and says it is old`() = server { base ->
        val platform = readOnce(base)
        val later = Graph(platform, base)
        assertTrue(later.engine.restore(unreachable = true))
        assertEquals("Did the dishes", later.engine.data.value?.ledger?.first()?.reason)
        assertTrue(assertNotNull(later.engine.outdated.value).at > 0)

        later.engine.sync()
        assertNull(later.engine.outdated.value)
    }

    @Test
    fun `the copy is only for the server it came from`() = server { base ->
        val platform = readOnce(base)
        assertFalse(Graph(platform, "http://127.0.0.1:1").engine.restore(unreachable = true))
    }

    @Test
    fun `signing out or switching accounts removes the copy`() = server { base ->
        val platform = readOnce(base)
        Graph(platform, base).signOut()
        assertNull(platform.secrets.get("cache"))

        val other = readOnce(base)
        Graph(other, base).prefs.setSession(Session("t", User("someone else")))
        assertNull(other.secrets.get("cache"))
    }

    @Test
    fun `a sync that reaches nothing marks what is on screen as old`() = server { base ->
        val platform = readOnce(base)
        // The copy as if it had come from a server that has since gone.
        val gone = "http://127.0.0.1:1"
        platform.secrets.set("cache", platform.secrets.get("cache")!!.replace(base, gone))
        val graph = Graph(platform, gone)
        assertTrue(graph.engine.restore(unreachable = false))
        val read = assertNotNull(graph.engine.outdated.value).at

        assertFailsWith<ApiException> { graph.engine.sync() }
        assertEquals(Outdated(read, unreachable = true), graph.engine.outdated.value)
        assertNotNull(graph.engine.data.value)
    }

    @Test
    fun `a rejected token is a sign-out and not old data`() = server { base ->
        val graph = Graph(readOnce(base), base)
        assertTrue(graph.engine.restore(unreachable = false))
        graph.engine.reset()
        graph.prefs.setSession(graph.prefs.session.value!!.copy(token = "stale"))
        assertFailsWith<ApiException> { graph.engine.sync() }
        assertNull(graph.engine.outdated.value)
        assertNull(graph.prefs.session.value)
    }

    @Test
    fun `a group still waiting for its second member is not worth a copy`() = server { base ->
        val graph = Graph(FakePlatform(), base)
        graph.api.login("host@test.local", "password123")
        graph.engine.sync()
        assertFalse(graph.engine.hasCopy())
        assertFalse(graph.engine.restore(unreachable = true))
        assertNull(graph.engine.outdated.value)
    }

    @Test
    fun `what is forgotten cannot come back`() = server { base ->
        val graph = Graph(readOnce(base), base)
        assertTrue(graph.engine.hasCopy())
        graph.engine.forget()
        assertFalse(graph.engine.restore(unreachable = true))
        assertNull(graph.engine.data.value)
    }

    @Test
    fun `the time is the day and the clock`() {
        val noon = Instant.parse("2026-11-29T12:00:00Z")
        fun label(at: String) = timeLabel(Instant.parse(at).toEpochMilliseconds(), Strings("en"), noon, TimeZone.UTC)
        assertEquals("Today 09:05", label("2026-11-29T09:05:00Z"))
        assertEquals("Nov 26 23:30", label("2026-11-26T23:30:00Z"))
    }
}
