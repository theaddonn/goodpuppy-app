package dev.theaddonn.goodpuppy.data

import dev.theaddonn.goodpuppy.i18n.Language
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock

/** The system's own HTTP stack: OkHttp on Android, URLSession on iOS. */
expect fun httpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient

/** [status] is 0 when the server could not be reached at all. */
class ApiException(
    val status: Int,
    val serverMessage: String,
    /** The token the rejected request was sent with. */
    val token: String? = null,
) : Exception(serverMessage) {
    val isAuthFailure get() = status == 401
}

/** The subset of PocketBase (plus GoodPuppy's own /api/gp routes) that the website uses. */
class Api(val baseUrl: String, private val prefs: Prefs, userAgent: String) {
    val http: HttpClient = httpClient {
        install(UserAgent) { agent = userAgent }
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 20_000
            requestTimeoutMillis = 30_000
        }
    }

    // ---- auth ----

    suspend fun login(email: String, password: String) {
        val body = buildJsonObject {
            put("identity", email)
            put("password", password)
        }
        // A stale token must not be sent along with a fresh login.
        store(decode(call("POST", "/api/collections/users/auth-with-password", body, token = null)))
    }

    suspend fun register(email: String, password: String, name: String, avatar: String, lang: String) {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
            put("passwordConfirm", password)
            put("name", name)
            put("avatar_key", avatar)
            put("lang", Language.of(lang).serverCode)
        }
        call("POST", "/api/collections/users/records", body, token = null)
        login(email, password)
    }

    /** Tokens expire; the app outlives browser tabs, so it renews them. */
    suspend fun refreshAuth() {
        val used = prefs.session.value?.token ?: return
        val auth: AuthResponse = decode(call("POST", "/api/collections/users/auth-refresh", EMPTY, token = used))
        // Signing out while this was in flight must stick.
        prefs.replaceSession(used, Session(auth.token, auth.record, Clock.System.now().toEpochMilliseconds()))
    }

    suspend fun updateLang(userId: String, lang: String) {
        call(
            "PATCH",
            "/api/collections/users/records/$userId",
            buildJsonObject {
                put("lang", Language.of(lang).serverCode)
            },
        )
    }

    private fun store(auth: AuthResponse) =
        prefs.setSession(Session(auth.token, auth.record, Clock.System.now().toEpochMilliseconds()))

    // ---- reads ----

    suspend fun state(): GpState = decode(call("GET", "/api/gp/state"))

    suspend fun invite(code: String): Invite =
        decode(call("GET", "/api/gp/invite/" + code.filter { it.isLetterOrDigit() }))

    suspend fun ledger(limit: Int): List<LedgerEntry> =
        list<LedgerEntry>("ledger", page = 1, perPage = limit, sort = "-created")

    suspend fun rewards(): List<Reward> = list<Reward>("rewards", perPage = 500, sort = "cost")

    suspend fun openRequests(): List<Redemption> =
        list<Redemption>("redemptions", perPage = 200, sort = "-created", filter = "status = \"requested\"")

    /** Requests of any status, to find out how a closed one ended. */
    suspend fun recentRequests(): List<Redemption> = list<Redemption>("redemptions", perPage = 200, sort = "-created")

    private suspend inline fun <reified T> list(
        collection: String,
        page: Int = 1,
        perPage: Int,
        sort: String,
        filter: String? = null,
    ): List<T> = decode<Page<T>>(call("GET", listPath(collection, page, perPage, sort, filter))).items

    private fun listPath(collection: String, page: Int, perPage: Int, sort: String, filter: String?): String {
        val url = URLBuilder(baseUrl + "/api/collections/$collection/records")
        url.parameters.append("page", page.toString())
        url.parameters.append("perPage", perPage.toString())
        url.parameters.append("sort", sort)
        if (filter != null) url.parameters.append("filter", filter)
        return url.buildString().removePrefix(baseUrl)
    }

    // ---- GoodPuppy actions ----

    /** The website ignores what actions answer, so any successful response counts. */
    suspend fun action(name: String, body: JsonObject = EMPTY) {
        call("POST", "/api/gp/$name", body, requireJson = false)
    }

    // ---- plumbing ----

    suspend fun call(
        method: String,
        path: String,
        body: JsonObject? = null,
        token: String? = prefs.session.value?.token,
        requireJson: Boolean = true,
    ): JsonElement {
        val status: Int
        val text: String
        val html: Boolean
        try {
            val response = http.request(baseUrl + path) {
                this.method = HttpMethod.parse(method)
                header("Accept-Language", Language.of(prefs.settings.value.lang).serverCode)
                if (token != null) header("Authorization", token)
                if (body != null) setBody(TextContent(body.toString(), ContentType.Application.Json))
            }
            status = response.status.value
            text = response.bodyAsText()
            html = response.contentType()?.match(ContentType.Text.Html) == true
        } catch (e: Throwable) {
            // Our own cancellation must stay a cancellation; anything else means unreachable.
            currentCoroutineContext().ensureActive()
            if (e is Error) throw e
            throw ApiException(0, "")
        }
        val json = runCatching { GpJson.parseToJsonElement(text) }.getOrNull() as? JsonObject
        if (status >= 400) throw ApiException(status, errorMessage(json), token)
        // A redirect that wasn't followed (Ktor only follows them for reads) means nothing happened.
        if (status !in 200..299) throw ApiException(0, "")
        // An HTML page with a success status is a captive portal or a proxy, not the server.
        if (json == null && status != 204 && (requireJson || html)) throw ApiException(0, "")
        return json ?: EMPTY
    }

    /** PocketBase puts field errors under data.<field>.message; those are the specific ones. */
    private fun errorMessage(json: JsonElement?): String {
        val root = json as? JsonObject ?: return ""
        val field = (root["data"] as? JsonObject)?.values?.firstNotNullOfOrNull {
            ((it as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
        }
        return field ?: (root["message"] as? JsonPrimitive)?.contentOrNull ?: ""
    }

    private inline fun <reified T> decode(json: JsonElement): T = try {
        GpJson.decodeFromString<T>(json.jsonObject.toString())
    } catch (e: IllegalArgumentException) {
        throw ApiException(0, "")
    }

    private companion object {
        val EMPTY = JsonObject(emptyMap())
    }
}
