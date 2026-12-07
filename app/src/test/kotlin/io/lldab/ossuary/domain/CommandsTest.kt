package io.lldab.ossuary.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsTest {
    private fun encoded(c: Command): JsonElement = OssuaryJson.encodeToJsonElement(Command.serializer(), c)
    private fun json(s: String): JsonElement = Json.parseToJsonElement(s)

    // The shapes cardslib/ledger.py reads; a null field is left out, not sent as null.
    @Test fun setDigitalWire() {
        val c = Command.SetDigital("dg1", true)
        assertEquals("""{"type":"set_digital","id":"dg1","on":true}""", OssuaryJson.encodeToString(Command.serializer(), c))
    }

    @Test fun holdWire() {
        assertEquals(json("""{"id":"h1","type":"hold","cards":["c1","c2"]}"""), encoded(Command.Hold("h1", listOf("c1", "c2"))))
        assertEquals(json("""{"id":"h2","type":"hold","cards":[]}"""), encoded(Command.Hold("h2", emptyList())))   // an empty list is sent
        assertNull(OssuaryJson.decodeFromString(Snapshot.serializer(), "{}").held)
        assertEquals(listOf("c1"), OssuaryJson.decodeFromString(Snapshot.serializer(), """{"held":["c1"]}""").held)
    }

    @Test fun snapshotDigitalDefaultsOff() {
        assertEquals(false, OssuaryJson.decodeFromString(Snapshot.serializer(), "{}").digital)
        assertEquals(true, OssuaryJson.decodeFromString(Snapshot.serializer(), """{"digital":true}""").digital)
    }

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

    @Test fun setKeepOutWire() {
        val c = Command.SetKeepOut("ko1", "c1", true)
        assertEquals(json("""{"id":"ko1","type":"set_keep_out","card":"c1","keep_out":true}"""), encoded(c))
        assertEquals(json("""{"id":"ko2","type":"set_keep_out","card":"c1","keep_out":false}"""), encoded(Command.SetKeepOut("ko2", "c1", false)))
        assertEquals(c, OssuaryJson.decodeFromString(Command.serializer(), OssuaryJson.encodeToString(Command.serializer(), c)))
        assertEquals("c1", c.cardUuid)
    }

    @Test fun cardKeepOutDefaultsFalse() {
        fun card(extra: String) = OssuaryJson.decodeFromString(Card.serializer(),
            """{"uuid":"c1","status":"confirmed","location":"loc-1","scanned_at":"2026-12-05T13:31:00"$extra}""")
        assertFalse(card("").keepOut)
        assertTrue(card(""","keep_out":true""").keepOut)
        assertFalse(card(""","keep_out":false""").keepOut)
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

    @Test fun completeTradeMatchesHearthsShape() {
        val n = NewCard("n1", "Opt", Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", scryfallId = "s9")
        val c: Command = Command.CompleteTrade("k1", TradeSpec(uuid = "t1", name = "Erik", give = listOf("c1"), get = listOf(n), getCashSek = 50))
        val json = OssuaryJson.encodeToString(Command.serializer(), c)
        assertEquals(
            """{"type":"complete_trade","id":"k1","trade":{"uuid":"t1","name":"Erik","give_cash_sek":0,"get_cash_sek":50,""" +
                """"give":["c1"],"get":[{"uuid":"n1","name":"Opt","status":"unconfirmed","finish":"nonfoil","condition":"NM",""" +
                """"lang":"en","location":"loc-1","scryfall_id":"s9"}]}}""",
            json,
        )
        assertEquals(c, OssuaryJson.decodeFromString(Command.serializer(), json))
        assertNull(c.cardUuid)
    }

    @Test fun undoTradeMatchesHearthsShape() {
        val c: Command = Command.UndoTrade("k2", "t1")
        assertEquals("""{"type":"undo_trade","id":"k2","trade":"t1"}""", OssuaryJson.encodeToString(Command.serializer(), c))
        assertNull(c.cardUuid)
    }

    @Test fun aSnapshotCarriesCompletedTrades() {
        val json = """{"cards":[],"locations":[],"rates":null,"scan_location":null,"trades":[{"uuid":"t1","name":null,
            "note":null,"give_cash_sek":0,"get_cash_sek":50,"completed_at":"2026-12-05T16:02:11","cards":[
            {"card":"c1","side":"give","value_eur":0.5,"value_approx":false},{"card":"n1","side":"get","value_eur":null,"value_approx":false}]}]}"""
        val t = OssuaryJson.decodeFromString(Snapshot.serializer(), json).trades.single()
        assertEquals(50L, t.getCashSek)
        assertEquals(listOf("c1"), t.side(Side.GIVE).map { it.card })
        assertNull(t.side(Side.GET).single().valueEur)
        assertFalse(t.pending)
    }

    @Test fun aCardDraftSurvivesJson() {
        val p = Printing("s1", "Dross Harvester", "mh3", "Modern Horizons 3", "250", prices = Prices(eur = "1.36"))
        val d = CardDraft("Dross Harvester", p, Status.CONFIRMED, Finish.FOIL, Condition.LP, "en", "loc-1")
        assertEquals(d, OssuaryJson.decodeFromString(CardDraft.serializer(), OssuaryJson.encodeToString(CardDraft.serializer(), d)))
    }

    // The shapes cardslib/ledger.py reads for Decks (v0.4).
    @Test fun deckCommands() {
        assertEquals(json("""{"id":"k1","type":"add_deck","deck":{"uuid":"d1","source":"archidekt:28713714","basic_lands":false,"cards":[]}}"""),
            encoded(Command.AddDeck("k1", DeckSpec("d1", source = "archidekt:28713714"))))
        assertEquals(json("""{"id":"k2","type":"add_deck","deck":{"uuid":"d2","name":"Zevlor","source":"pasted","location":"loc-2","basic_lands":true,
                "cards":[{"name":"Sol Ring","quantity":1,"board":"main","known":true},
                         {"name":"Zevlor, Elturel Exile","quantity":1,"board":"commander","known":true}]}}"""),
            encoded(Command.AddDeck("k2", DeckSpec("d2", "Zevlor", Deck.PASTED, "loc-2", true,
                listOf(DeckLine("Sol Ring"), DeckLine("Zevlor, Elturel Exile", board = Board.COMMANDER))))))
        assertEquals(json("""{"id":"k3","type":"refresh_deck","deck":"d1"}"""), encoded(Command.RefreshDeck("k3", "d1")))
        assertEquals(json("""{"id":"k4","type":"set_deck","deck":"d1","name":"Mohiam","basic_lands":true}"""),
            encoded(Command.SetDeck("k4", "d1", "Mohiam", null, true)))
        assertEquals(json("""{"id":"k5","type":"delete_deck","deck":"d1"}"""), encoded(Command.DeleteDeck("k5", "d1")))
        assertNull(Command.DeleteDeck("k", "d1").cardUuid)
    }

    @Test fun snapshotDecodesDecks() {
        val s = OssuaryJson.decodeFromString(Snapshot.serializer(), """
            {"cards":[],"locations":[],"rates":null,"scan_location":null,"trades":[],
             "decks":[{"uuid":"d1","name":"Mind Powers","source":"archidekt:28713714","location":null,"basic_lands":false,
               "color_identity":["U","B"],"read_at":"2026-12-05T17:30:00","read_error":null,
               "cards":[{"name":"Mohiam, Imperial Truthsayer","quantity":1,"board":"commander","known":true,"price_eur":0.4},
                        {"name":"Sol Rnig","quantity":1,"board":"main","known":false,"price_eur":null}]}]}""")
        val d = s.decks.single()
        assertEquals("28713714", d.archidektId)
        assertEquals(listOf("U", "B"), d.colorIdentity)
        assertEquals(DeckLine("Mohiam, Imperial Truthsayer", 1, Board.COMMANDER, true, 0.4), d.cards[0])
        assertFalse(d.cards[1].known)
        assertNull(Deck("d2", "Z", Deck.PASTED).archidektId)
        assertEquals("Archidekt 28713714", deckSourceName("archidekt:28713714"))
        assertEquals("Pasted Deck", deckSourceName(Deck.PASTED))
    }

    // The Cost shapes cardslib/ledger.py reads (v0.5).
    @Test fun costCommands() {
        val paid = Paid(25.0, Currency.SEK, "2026-12-05")
        assertEquals(json("""{"id":"k1","type":"add","card":{"uuid":"c1","name":"Opt","status":"unconfirmed","finish":"nonfoil",
                "condition":"NM","lang":"en","location":"loc-1","cost":{"amount":25.0,"currency":"SEK","on":"2026-12-05"}}}"""),
            encoded(Command.Add("k1", NewCard("c1", "Opt", Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", cost = paid))))
        assertEquals(json("""{"id":"k2","type":"add","card":{"uuid":"c2","name":"Opt","status":"unconfirmed","finish":"nonfoil",
                "condition":"NM","lang":"en","location":"loc-1","lot":"L1"}}"""),
            encoded(Command.Add("k2", NewCard("c2", "Opt", Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", lot = "L1"))))
        assertEquals(json("""{"id":"k3","type":"set_cost","card":"c1","cost":{"amount":25.0,"currency":"SEK","on":"2026-12-05"}}"""),
            encoded(Command.SetCost("k3", "c1", paid)))
        assertEquals(json("""{"id":"k4","type":"set_cost","card":"c1"}"""), encoded(Command.SetCost("k4", "c1")))
        assertEquals(json("""{"id":"k5","type":"gone","card":"c1","sold":{"amount":6.5,"currency":"EUR","on":"2026-12-05"}}"""),
            encoded(Command.Gone("k5", "c1", Paid(6.5, Currency.EUR, "2026-12-05"))))
        assertEquals(json("""{"id":"k6","type":"open_lot","lot":{"uuid":"L1","label":"Play Booster","amount":65.0,"currency":"SEK","on":"2026-12-05"}}"""),
            encoded(Command.OpenLot("k6", LotSpec("L1", "Play Booster", 65.0, Currency.SEK, "2026-12-05"))))
        assertEquals(json("""{"id":"k7","type":"close_lot","lot":"L1"}"""), encoded(Command.CloseLot("k7", "L1")))
        assertEquals("c1", Command.SetCost("k", "c1").cardUuid)
        assertNull(Command.OpenLot("k", LotSpec("L1", "x", 1.0, Currency.EUR, "2026-12-05")).cardUuid)
        assertNull(Command.CloseLot("k", "L1").cardUuid)
    }

    @Test fun snapshotDecodesCostsAndLots() {
        val s = OssuaryJson.decodeFromString(Snapshot.serializer(), """
            {"cards":[{"uuid":"c1","status":"confirmed","name":"Opt","location":"loc-1","scanned_at":"2026-12-05T12:00:00",
               "cost_eur":2.23,"cost_amount":25.0,"cost_currency":"SEK","cost_source":"bought","lot":null,"sold_eur":null}],
             "locations":[],"rates":{"date":"2026-12-04","USD":1.08,"SEK":11.2,"BRL":6.1},"scan_location":null,
             "lots":[{"uuid":"L1","label":"Play Booster","amount":65.0,"currency":"SEK","amount_eur":5.8,
                      "opened_at":"2026-12-05T10:00:00","closed_at":null}]}""")
        val c = s.cards.single()
        assertEquals(CostSource.BOUGHT, c.costSource)
        assertEquals(Currency.SEK, c.costCurrency)
        assertEquals(6.1, s.rates!!.brl!!, 0.0)
        assertTrue(s.lots.single().open)
        val old = OssuaryJson.decodeFromString(Card.serializer(), """{"uuid":"c","status":"confirmed","location":"l","scanned_at":"2026-12-05T12:00:00"}""")
        assertEquals(CostSource.UNKNOWN, old.costSource)
        assertNull(old.costEur)
    }

    @Test fun aDraftSendsItsCostOnlyWithADay() {
        val d = CardDraft("Opt", null, Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", paid = Typed(25.0, Currency.SEK))
        assertEquals(Paid(25.0, Currency.SEK, "2026-12-05"), d.toNewCard("c1", "2026-12-05").cost)
        assertNull(d.toNewCard("c1").cost)   // a Trade's Get side: the Trade sets the Cost
        val inLot = d.copy(lot = "L1").toNewCard("c1", "2026-12-05")
        assertNull(inLot.cost)
        assertEquals("L1", inLot.lot)
    }
}
