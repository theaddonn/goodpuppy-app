package dev.theaddonn.goodpuppy.data

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** [status] is 0 when the server could not be reached at all. */
class ApiException(
    val status: Int,
    val serverMessage: String,
    /** The token the rejected request was sent with. */
    val token: String? = null,
) : IOException(serverMessage) {
    val isAuthFailure get() = status == 401
}

/** The subset of PocketBase (plus GoodPuppy's own /api/gp routes) that the website uses. */
class Api(val baseUrl: String, private val prefs: Prefs) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json".toMediaType()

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
            put("lang", lang)
        }
        call("POST", "/api/collections/users/records", body, token = null)
        login(email, password)
    }

    /** Tokens expire; the app outlives browser tabs, so it renews them. */
    suspend fun refreshAuth() {
        val used = prefs.session.value?.token ?: return
        val auth: AuthResponse = decode(call("POST", "/api/collections/users/auth-refresh", EMPTY, token = used))
        // Signing out while this was in flight must stick.
        prefs.replaceSession(used, Session(auth.token, auth.record, System.currentTimeMillis()))
    }

    suspend fun updateLang(userId: String, lang: String) {
        call("PATCH", "/api/collections/users/records/$userId", buildJsonObject { put("lang", lang) })
    }

    private fun store(auth: AuthResponse) =
        prefs.setSession(Session(auth.token, auth.record, System.currentTimeMillis()))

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
    suspend fun recentRequests(): List<Redemption> =
        list<Redemption>("redemptions", perPage = 200, sort = "-created")

    private suspend inline fun <reified T> list(
        collection: String,
        page: Int = 1,
        perPage: Int,
        sort: String,
        filter: String? = null,
    ): List<T> {
        val url = "/api/collections/$collection/records".let { path ->
            (baseUrl + path).toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("perPage", perPage.toString())
                .addQueryParameter("sort", sort)
                .apply { if (filter != null) addQueryParameter("filter", filter) }
                .build()
        }
        return decode<Page<T>>(call("GET", url.toString().removePrefix(baseUrl))).items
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
        val request = Request.Builder()
            .url(baseUrl + path)
            .method(method, body?.toString()?.toRequestBody(jsonType))
            .header("Accept-Language", prefs.settings.value.lang)
            .apply { if (token != null) header("Authorization", token) }
            .build()
        val reply = execute(request)
        val json = runCatching { GpJson.parseToJsonElement(reply.text) }.getOrNull() as? JsonObject
        if (reply.status >= 400) throw ApiException(reply.status, errorMessage(json), token)
        // An HTML page with a success status is a captive portal or a proxy, not the server.
        if (json == null && reply.status != 204 && (requireJson || reply.html)) throw ApiException(0, "")
        return json ?: EMPTY
    }

    private class Reply(val status: Int, val text: String, val html: Boolean)

    private suspend fun execute(request: Request): Reply =
        suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(ApiException(0, ""))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        continuation.resume(
                            response.use {
                                Reply(it.code, it.body.string(), it.header("Content-Type").orEmpty().startsWith("text/html"))
                            },
                        )
                    } catch (e: IOException) {
                        continuation.resumeWithException(ApiException(0, ""))
                    }
                }
            })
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
