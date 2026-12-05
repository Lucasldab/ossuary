package io.lldab.ossuary.data

import io.lldab.ossuary.domain.CatalogAnswer
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CommandResult
import io.lldab.ossuary.domain.CommandsAnswer
import io.lldab.ossuary.domain.OssuaryJson
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

    private fun url(vararg segments: String, query: HttpUrl.Builder.() -> Unit = {}): HttpUrl {
        val base = settings().serverUrl.trim().trimEnd('/').toHttpUrlOrNull()
            ?: throw HearthException(null, "bad server address in Settings")
        return base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.apply(query).build()
    }

    private suspend fun <T> get(url: HttpUrl, s: KSerializer<T>): T = call(Request.Builder().url(url).get().build(), s)

    private suspend fun <T> call(req: Request, s: KSerializer<T>): T = withContext(Dispatchers.IO) {
        try {
            http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw HearthException(r.code, errorText(text) ?: "HTTP ${r.code}")
                OssuaryJson.decodeFromString(s, text)
            }
        } catch (e: HearthException) {
            throw e
        } catch (e: SerializationException) {
            throw HearthException(null, "hearth answered something unreadable")
        } catch (e: IOException) {
            throw HearthException(null, e.message ?: "hearth unreachable")
        }
    }

    private fun errorText(body: String): String? =
        runCatching { OssuaryJson.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
}
