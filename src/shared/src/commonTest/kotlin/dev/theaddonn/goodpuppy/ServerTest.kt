package dev.theaddonn.goodpuppy

import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.Session
import dev.theaddonn.goodpuppy.data.User
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.platform.NoteCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * The real client, sync and notification code against tools/mock-server, over the platform's own
 * HTTP stack. Skipped unless GP_MOCK_URL points at a running mock. Never point it at the real site.
 */
class ServerTest {
    private val url = testEnvironment("GP_MOCK_URL")

    private fun server(block: suspend () -> Unit) = runTest(timeout = 90.seconds) {
        if (url == null) {
            println("GP_MOCK_URL is not set; skipped")
            return@runTest
        }
        check("goodpuppy.app" !in url) { "These tests change data; run them against the mock only." }
        // Real sockets need real time.
        withContext(Dispatchers.Default) {
            client().api.call("POST", "/_mock/reset", buildJsonObject { put("scenario", "default") }, token = null)
            block()
        }
    }

    private class Client(val platform: FakePlatform, val graph: Graph) {
        val api get() = graph.api
        val engine get() = graph.engine
        val notes get() = platform.notifications
        suspend fun sync() = engine.sync()
    }

    private fun client(base: String = url!!): Client {
        val platform = FakePlatform()
        val graph = Graph(platform, base)
        graph.prefs.updateSettings { it.copy(lang = "en", langChosen = true) }
        return Client(platform, graph)
    }

    private suspend fun signedIn(who: String) = client().also { it.api.login("$who@test.local", "password123") }

    private suspend fun Client.requestWalk(): String {
        val reward = sync().rewards.first { it.title == "Extra walk" }
        engine.act { it.action("redemptions/request", buildJsonObject { put("reward_id", reward.id) }) }
        return engine.data.value!!.requests.first { it.rewardTitle == "Extra walk" }.id
    }

    @Test
    fun `reads what the screens show`() = server {
        val owner = signedIn("owner")
        val data = owner.sync()
        assertEquals("owner", data.state.role)
        assertEquals("active", data.state.pair?.status)
        assertEquals(105, data.state.members.first { it.name == "Luna" }.balance)
        assertEquals("Did the dishes", data.ledger.first().reason)
        assertTrue(data.rewards.isNotEmpty())
        assertEquals(listOf("Movie night"), data.requests.map { it.rewardTitle })
        assertTrue(data.missing.isEmpty())
        assertTrue(owner.notes.titles.isEmpty(), "the first sync is never news")
    }

    @Test
    fun `errors keep the server s words and being offline is its own case`() = server {
        val wrong = assertFailsWith<ApiException> { client().api.login("owner@test.local", "not-the-password") }
        assertEquals(400, wrong.status)
        assertEquals("Failed to authenticate.", wrong.serverMessage)
        // Deleting an account with the wrong password is the case the site words itself.
        val owner = signedIn("owner")
        val refused = assertFailsWith<ApiException> {
            owner.api.action("account/delete", buildJsonObject { put("password", "not-the-password") })
        }
        assertEquals("Wrong password.", Strings("en").serverError(refused.status, refused.serverMessage))
        val offline = assertFailsWith<ApiException> { client("http://127.0.0.1:1").api.login("a@b.c", "12345678") }
        assertEquals(0, offline.status)
    }

    @Test
    fun `points notify the puppy and not the owner who gave them`() = server {
        val owner = signedIn("owner")
        val puppy = signedIn("puppy")
        val luna = owner.sync().state.members.first { it.name == "Luna" }
        puppy.sync()
        owner.engine.act(own = { true }) {
            it.action(
                "ledger/add",
                buildJsonObject {
                    put("puppy_id", luna.id)
                    put("amount", 7)
                    put("reason", "Testing")
                },
            )
        }
        assertTrue(owner.notes.titles.isEmpty())
        puppy.sync()
        assertEquals(listOf("You got +7 PuppyPoints"), puppy.notes.titles)
        assertEquals("ledger", puppy.notes.shown.value.values.single().open)
    }

    @Test
    fun `a request is approved from its notification and reported once`() = server {
        val owner = signedIn("owner")
        val puppy = signedIn("puppy")
        owner.sync()
        val id = puppy.requestWalk()
        owner.sync()
        val asked = owner.notes.shown.value.values.single()
        assertEquals("Luna wants to redeem", asked.title)
        assertEquals(NoteCategory.REQUESTS, asked.category)
        assertEquals(id, asked.decision?.requestId)

        owner.graph.decide(id, "approve")
        assertTrue(owner.notes.titles.isEmpty(), "own decision: ${owner.notes.titles}")
        assertEquals(85, owner.engine.data.value!!.state.members.first { it.name == "Luna" }.balance)
        puppy.sync()
        assertEquals(listOf("Redemption approved"), puppy.notes.titles)
    }

    @Test
    fun `a stale button says so and goes away`() = server {
        val owner = signedIn("owner")
        val puppy = signedIn("puppy")
        owner.sync()
        val id = puppy.requestWalk()
        owner.sync()
        puppy.engine.act {
            it.action(
                "redemptions/decide",
                buildJsonObject {
                    put("id", id)
                    put("action", "cancel")
                },
            )
        }
        owner.graph.decide(id, "approve")
        assertEquals(
            setOf("This redemption was already resolved.", "Luna cancelled a redemption"),
            owner.notes.titles.toSet(),
        )
    }

    @Test
    fun `changes arrive live over the event stream`() = server {
        val owner = signedIn("owner")
        val puppy = signedIn("puppy")
        owner.graph.realtime.acquire()
        try {
            // Connecting syncs once, which sets the baseline.
            withTimeout(15.seconds) { owner.engine.data.first { it != null } }
            puppy.requestWalk()
            withTimeout(15.seconds) { owner.notes.shown.first { notes -> notes.values.any { it.decision != null } } }
        } finally {
            owner.graph.realtime.release()
        }
    }

    @Test
    fun `signing up creates a group the partner can join`() = server {
        val stamp = Clock.System.now().toEpochMilliseconds()
        val first = client()
        first.api.register("new-owner-$stamp@test.local", "password123", "Nora", "p2", "en")
        assertNull(first.sync().state.pair)
        first.engine.act { it.action("pairs/create", buildJsonObject { put("role", "owner") }) }
        val pending = first.engine.data.value!!.state.pair!!
        assertEquals("pending", pending.status)

        val second = client()
        second.api.register("new-puppy-$stamp@test.local", "password123", "Pip", "p3", "en")
        val invite = second.api.invite(pending.inviteCode)
        assertEquals("Nora", invite.inviter.name)
        assertEquals("puppy", invite.freeRole)
        second.engine.act { it.action("pairs/join", buildJsonObject { put("code", pending.inviteCode) }) }
        assertEquals("active", first.sync().state.pair?.status)
        assertEquals("Pip joined the group", first.notes.titles.single())
        second.api.updateLang(second.graph.prefs.session.value!!.user.id, "es")
        second.api.refreshAuth()
        assertNotNull(second.graph.prefs.session.value)
    }

    @Test
    fun `a decision that cannot reach the server says so and keeps nothing hidden`() = server {
        val stranded = client("http://127.0.0.1:1")
        stranded.graph.decide("nothing", "approve")
        assertEquals(1, stranded.notes.titles.size)
    }

    @Test
    fun `a rejected token signs out`() = server {
        val someone = client()
        someone.graph.prefs.setSession(Session("not-a-token", User("nobody")))
        assertEquals(401, assertFailsWith<ApiException> { someone.sync() }.status)
        assertNull(someone.graph.prefs.session.value)
    }

    @Test
    fun `signing out stops background work and clears what was shown`() = server {
        val owner = client()
        owner.graph.start()
        owner.api.login("owner@test.local", "password123")
        owner.sync()
        owner.graph.notifier.showError("something")
        withTimeout(5.seconds) { owner.platform.backgroundWork.first { it.lastOrNull() == (true to false) } }
        owner.graph.signOut()
        withTimeout(5.seconds) { owner.platform.backgroundWork.first { it.last() == (false to false) } }
        withTimeout(5.seconds) { owner.notes.shown.first { it.isEmpty() } }
        assertNull(owner.engine.data.value)
    }
}
