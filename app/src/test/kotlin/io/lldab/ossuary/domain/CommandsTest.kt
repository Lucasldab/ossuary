package io.lldab.ossuary.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CommandsTest {
    private fun encoded(c: Command): JsonElement = OssuaryJson.encodeToJsonElement(Command.serializer(), c)
    private fun json(s: String): JsonElement = Json.parseToJsonElement(s)

    // The shapes cardslib/ledger.py reads; a null field is left out, not sent as null.
    @Test fun addWithoutAPrintingCarriesTheSuggestion() = assertEquals(
        json("""{"id":"k1","type":"add","card":{"uuid":"c1","name":"Dross Harvester","status":"unconfirmed",
                "finish":"nonfoil","condition":"NM","lang":"en","location":"loc-1","set":"mh3","number":"250"}}"""),
        encoded(Command.Add("k1", NewCard("c1", "Dross Harvester", Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", set = "mh3", number = "250"))),
    )

    @Test fun everyOtherCommand() {
        assertEquals(json("""{"id":"k2","type":"confirm","card":"c1","scryfall_id":"s1"}"""), encoded(Command.Confirm("k2", "c1", "s1")))
        assertEquals(json("""{"id":"k3","type":"set_finish","card":"c1","finish":"etched"}"""), encoded(Command.SetFinish("k3", "c1", Finish.ETCHED)))
        assertEquals(json("""{"id":"k4","type":"set_condition","card":"c1","condition":"LP"}"""), encoded(Command.SetCondition("k4", "c1", Condition.LP)))
        assertEquals(json("""{"id":"k5","type":"move","card":"c1","location":"loc-2"}"""), encoded(Command.Move("k5", "c1", "loc-2")))
        assertEquals(json("""{"id":"k6","type":"gone","card":"c1"}"""), encoded(Command.Gone("k6", "c1")))
        assertEquals(json("""{"id":"k7","type":"discard","card":"c1"}"""), encoded(Command.Discard("k7", "c1")))
        assertEquals(json("""{"id":"k8","type":"add_location","location":{"uuid":"loc-2","name":"Deck box"}}"""),
            encoded(Command.AddLocation("k8", Location("loc-2", "Deck box"))))
    }

    @Test fun commandsRoundTrip() {
        val c = Command.Move("k5", "c1", "loc-2")
        assertEquals(c, OssuaryJson.decodeFromString(Command.serializer(), OssuaryJson.encodeToString(Command.serializer(), c)))
    }

    @Test fun cardUuid() {
        assertEquals("c1", Command.Gone("k", "c1").cardUuid)
        assertNull(Command.AddLocation("k", Location("l", "x")).cardUuid)
    }

    // The /api/collection shape (serve.card_json), nulls and an unknown key included.
    @Test fun snapshotDecodes() {
        val s = OssuaryJson.decodeFromString(Snapshot.serializer(), """
            {"cards":[{"uuid":"c1","status":"unidentified","name":null,"set":null,"number":null,"scryfall_id":null,
              "lang":"en","finish":"nonfoil","condition":"NM","location":"loc-1","price_eur":null,"price_approx":false,
              "priced_at":null,"scanned_at":"2026-12-05T13:31:00","gone_at":null,"has_crop":true,"new_field":1}],
             "locations":[{"uuid":"loc-1","name":"Trade binder"}],
             "rates":{"date":"2026-12-04","USD":1.0801,"SEK":11.236},"scan_location":"loc-1"}""")
        val c = s.cards.single()
        assertEquals(Status.UNIDENTIFIED, c.status)
        assertNull(c.name)
        assertEquals(true, c.hasCrop)
        assertFalse(c.pending)
        assertEquals(Rates("2026-12-04", 1.0801, 11.236), s.rates)
        assertEquals("loc-1", s.scanLocation)
    }

    @Test fun printingKnowsItsFaces() {
        val p = Printing("s1", "Wandering Archaic // Explore the Vastlands", "stx", number = "6")
        assertEquals(true, p.hasFace("explore the vastlands"))
        assertEquals(false, p.hasFace("Opt"))
    }
}
