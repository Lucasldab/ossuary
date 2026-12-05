package io.lldab.ossuary.data

import io.lldab.ossuary.domain.CatalogAnswer
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CommandResult
import io.lldab.ossuary.domain.CommandsAnswer
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.OssuaryJson
import io.lldab.ossuary.domain.PriceDay
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Adds `Authorization: Bearer <token>` to requests for the configured server only, so
 * the token never leaves for another host. Shared by HttpHearth and Coil.
 */
class AuthInterceptor(private val settings: () -> AppSettings) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val s = settings()
        if (s.token.isBlank() || !Urls.sameOrigin(req.url, s.serverUrl)) return chain.proceed(req)
        return chain.proceed(req.newBuilder().header("Authorization", "Bearer ${s.token}").build())
    }
}

fun buildHttpClient(settings: () -> AppSettings): OkHttpClient =
    OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(settings))
        .connectTimeout(10, TimeUnit.SECONDS)
        // a Printing lookup may wait on Scryfall (100 ms a request) on hearth
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

class HttpHearth(
    private val http: OkHttpClient,
    private val settings: () -> AppSettings,
) : Hearth {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    override suspend fun collection(): Snapshot = get(url("api", "collection"), Snapshot.serializer())

    override suspend fun send(commands: List<Command>): List<CommandResult> {
        val body = JsonObject(mapOf("commands" to JsonArray(commands.map { OssuaryJson.encodeToJsonElement(Command.serializer(), it) })))
        val req = Request.Builder().url(url("api", "commands")).post(body.toString().toRequestBody(jsonType)).build()
        return call(req, CommandsAnswer.serializer()).results
    }

    override suspend fun catalog(have: String?): CatalogAnswer =
        get(url("api", "catalog") { if (have != null) addQueryParameter("have", have) }, CatalogAnswer.serializer())

    override suspend fun printings(name: String, lang: String): List<Printing> =
        get(url("api", "printings") { addQueryParameter("name", name); addQueryParameter("lang", lang) }, ListSerializer(Printing.serializer()))

    override suspend fun printing(set: String, number: String): Printing? = try {
        get(url("api", "printing", set, number), Printing.serializer())
    } catch (e: HearthException) {
        if (e.code == 404) null else throw e
    }

    override suspend fun prices(scryfallId: String, finish: Finish, days: Int): List<PriceDay> {
        val finishKey = OssuaryJson.encodeToJsonElement(Finish.serializer(), finish).jsonPrimitive.content
        val answer = get(url("api", "prices", scryfallId, finishKey) { addQueryParameter("days", days.toString()) }, PricesAnswer.serializer())
        return answer.days.map { d ->
            PriceDay(d.getOrNull(0)?.jsonPrimitive?.content ?: throw HearthException(null, "hearth answered something unreadable"),
                d.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: throw HearthException(null, "hearth answered something unreadable"))
        }
    }

    private fun url(vararg segments: String, query: HttpUrl.Builder.() -> Unit = {}): HttpUrl {
        val base = settings().serverUrl.trim().trimEnd('/').toHttpUrlOrNull()
            ?: throw HearthException(null, NO_ADDRESS, noAddress = true)
        return base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.apply(query).build()
    }

    private suspend fun <T> get(url: HttpUrl, s: KSerializer<T>): T = call(Request.Builder().url(url).get().build(), s)

    /** Cancelling the caller (a timeout, a screen that goes away) cancels the request itself. */
    private suspend fun <T> call(req: Request, s: KSerializer<T>): T = withContext(Dispatchers.IO) {
        try {
            val (code, text) = fetch(req)
            if (code !in 200..299) throw HearthException(code, errorText(text) ?: "HTTP $code")
            OssuaryJson.decodeFromString(s, text)
        } catch (e: HearthException) {
            throw e
        } catch (e: SerializationException) {
            throw HearthException(null, "hearth answered something unreadable")
        } catch (e: IOException) {
            throw HearthException(null, "hearth unreachable" + (e.message?.let { ": $it" } ?: ""))
        }
    }

    private suspend fun fetch(req: Request): Pair<Int, String> = suspendCancellableCoroutine { cont ->
        val call = http.newCall(req)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val got = try {
                    response.use { it.code to it.body?.string().orEmpty() }
                } catch (e: IOException) {
                    cont.resumeWithException(e)
                    return
                }
                cont.resume(got)
            }
        })
    }

    private fun errorText(body: String): String? =
        runCatching { OssuaryJson.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()

    companion object {
        const val NO_ADDRESS = "Set hearth's address in Settings"
    }
}

/** hearth's `{"days": [["2026-12-05", 2.81], …]}`. */
@Serializable
private class PricesAnswer(val days: List<List<JsonElement>>)
