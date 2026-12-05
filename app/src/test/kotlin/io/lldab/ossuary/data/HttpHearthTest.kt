package io.lldab.ossuary.data

import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.NewCard
import io.lldab.ossuary.domain.Status
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class HttpHearthTest {
    private lateinit var server: MockWebServer
    private lateinit var settings: AppSettings
    private lateinit var hearth: HttpHearth

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        settings = AppSettings(serverUrl = server.url("/").toString().trimEnd('/'), token = "tok")
        hearth = HttpHearth(buildHttpClient { settings }) { settings }
    }

    @After fun tearDown() = server.shutdown()

    private fun answer(code: Int, body: String) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    private suspend fun expectFailure(code: Int?, block: suspend () -> Unit): HearthException {
        try {
            block()
        } catch (e: HearthException) {
            assertEquals(code, e.code)
            return e
        }
        fail("expected HearthException($code)")
        throw AssertionError()
    }

    @Test fun collectionReadsSearchTraits() = runTest {
        answer(200, """{"cards":[
            {"uuid":"c1","status":"confirmed","location":"l","scanned_at":"2026-12-05T13:31:00",
             "colors":["U","B"],"color_identity":["U","B"],"rarity":"rare","type_line":"Legendary Creature — Horror","commander":true},
            {"uuid":"c2","status":"unidentified","location":"l","scanned_at":"2026-12-05T13:31:00",
             "colors":null,"color_identity":null,"rarity":null,"type_line":null,"commander":false},
            {"uuid":"c3","status":"confirmed","location":"l","scanned_at":"2026-12-05T13:31:00"}],
            "locations":[],"rates":null,"scan_location":"l"}""")
        val (a, b, c) = hearth.collection().cards
        assertEquals(listOf("U", "B"), a.colorIdentity)
        assertEquals("Legendary Creature — Horror", a.typeLine)
        assertTrue(a.commander)
        assertNull(b.colors)
        assertNull(c.rarity)   // an older hearth without the fields
        assertFalse(c.commander)
    }

    @Test fun emptyColoursAreColourlessNotUnknown() = runTest {
        answer(200, """{"cards":[
            {"uuid":"c1","status":"confirmed","location":"l","scanned_at":"2026-12-05T13:31:00","colors":[],"color_identity":[]}],
            "locations":[],"rates":null,"scan_location":"l"}""")
        val a = hearth.collection().cards.single()
        assertEquals(emptyList<String>(), a.colors)
        assertEquals(emptyList<String>(), a.colorIdentity)
    }

    @Test fun collection() = runTest {
        answer(200, """{"cards":[{"uuid":"c1","status":"confirmed","name":"Dross Harvester","set":"mh3","number":"250",
            "scryfall_id":"s1","lang":"en","finish":"foil","condition":"LP","location":"loc-1","price_eur":3.1,
            "price_approx":false,"priced_at":"2026-12-05T17:30:00","scanned_at":"2026-12-05T13:31:00","gone_at":null,
            "has_crop":false}],"locations":[{"uuid":"loc-1","name":"Trade binder"}],
            "rates":{"date":"2026-12-04","USD":1.0801,"SEK":11.236},"scan_location":"loc-1"}""")
        val s = hearth.collection()
        assertEquals(Finish.FOIL, s.cards.single().finish)
        assertEquals(3.1, s.cards.single().priceEur!!, 0.0)
        val req = server.takeRequest()
        assertEquals("/api/collection", req.path)
        assertEquals("Bearer tok", req.getHeader("Authorization"))
    }

    @Test fun sendPostsTheLedgerShape() = runTest {
        answer(200, """{"results":[{"id":"k1","status":"applied","reason":null},{"id":"k2","status":"refused","reason":"no card c9"}]}""")
        val got = hearth.send(listOf(
            Command.Add("k1", NewCard("c1", "Opt", Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1")),
            Command.Gone("k2", "c9"),
        ))
        assertEquals(listOf("applied", "refused"), got.map { it.status })
        assertEquals("no card c9", got[1].reason)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/commands", req.path)
        assertEquals(
            Json.parseToJsonElement("""{"commands":[{"type":"add","id":"k1","card":{"uuid":"c1","name":"Opt",
                "status":"unconfirmed","finish":"nonfoil","condition":"NM","lang":"en","location":"loc-1"}},
                {"type":"gone","id":"k2","card":"c9"}]}"""),
            Json.parseToJsonElement(req.body.readUtf8()),
        )
    }

    @Test fun unauthorized() = runTest {
        answer(401, """{"error": "unauthorized"}""")
        assertTrue(expectFailure(401) { hearth.collection() }.unauthorized)
    }

    @Test fun badRequestKeepsHearthsError() = runTest {
        answer(400, """{"error": "body must be {\"commands\": [...]}"}""")
        assertEquals("body must be {\"commands\": [...]}", expectFailure(400) { hearth.send(emptyList()) }.message)
    }

    @Test fun printingNotFoundIsNull() = runTest {
        answer(404, """{"error": "no printing"}""")
        assertNull(hearth.printing("mh3", "999"))
        assertEquals("/api/printing/mh3/999", server.takeRequest().path)
    }

    @Test fun printingsQuery() = runTest {
        answer(200, """[{"scryfall_id":"s1","name":"Dross Harvester","set":"mh3","set_name":"Modern Horizons 3",
            "number":"250","lang":"en","released":"2024-06-14","finishes":["nonfoil","foil"],
            "prices":{"eur":"1.36","eur_foil":null,"usd_etched":null}}]""")
        val got = hearth.printings("Dross Harvester", "ja")
        assertEquals("Modern Horizons 3", got.single().setName)
        assertEquals("/api/printings?name=Dross%20Harvester&lang=ja", server.takeRequest().path)
    }

    @Test fun catalogSendsTheVersionItHas() = runTest {
        answer(200, """{"version":"abc"}""")
        assertNull(hearth.catalog("abc").names)
        assertEquals("/api/catalog?have=abc", server.takeRequest().path)
    }

    @Test fun unreadableAnswerIsAFailure() = runTest {
        answer(200, "<html>")
        expectFailure(null) { hearth.collection() }
    }

    @Test fun unreachable() = runTest {
        server.shutdown()
        expectFailure(null) { hearth.collection() }
    }

    // A hung hearth (accepts, never answers): a timeout around a call must stop the request,
    // not wait for OkHttp's 60 s read timeout.
    @Test fun aTimeoutCancelsAHungRequest() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val http = buildHttpClient { settings }
        val hung = HttpHearth(http) { settings }
        val started = System.nanoTime()
        assertNull(withTimeoutOrNull(300) { hung.printing("mh3", "250") })
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("took $tookMs ms", tookMs < 2_000)
        val deadline = System.nanoTime() + 2_000_000_000L
        while (http.dispatcher.runningCallsCount() > 0 && System.nanoTime() < deadline) Thread.sleep(10)
        assertEquals(0, http.dispatcher.runningCallsCount())
    }

    @Test fun noAddressMeansNoRequest() = runTest {
        settings = settings.copy(serverUrl = "")
        assertTrue(expectFailure(null) { hearth.collection() }.noAddress)
        assertEquals(0, server.requestCount)
    }

    @Test fun theTokenGoesOnlyToTheServer() {
        val other = MockWebServer().apply { start() }
        other.enqueue(MockResponse().setBody("x"))
        buildHttpClient { settings }.newCall(Request.Builder().url(other.url("/x")).build()).execute().close()
        assertNull(other.takeRequest().getHeader("Authorization"))
        other.shutdown()
    }

    @Test fun pricesAsksForTheFinishAndDecodesDays() = runTest {
        answer(200, """{"days": [["2026-12-04", 2.0], ["2026-12-05", 2.5]]}""")
        val got = hearth.prices("d1", Finish.FOIL, 365)
        assertEquals("/api/prices/d1/foil?days=365", server.takeRequest().path)
        assertEquals(listOf(io.lldab.ossuary.domain.PriceDay("2026-12-04", 2.0), io.lldab.ossuary.domain.PriceDay("2026-12-05", 2.5)), got)
    }
}
