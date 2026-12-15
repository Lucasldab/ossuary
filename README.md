# Ossuary

An Android app for a Magic: The Gathering collection kept on a home server. Point the
camera at a card: its name is read on the phone (ML Kit text recognition, no network),
matched against the card name list, and added with a price in EUR and SEK. Changes made
offline wait in an outbox and reach the server once it is reachable; the server applies
each change at most once.

The server side is `cards serve` (a small Python API over the collection database); the
app talks to nothing else. The Google transport that ML Kit bundles is removed at build
time and a release check fails if it comes back (`scripts/check-no-sender`).

## Search

The Collection's box takes a name or search terms, in any mix: `t:creature` (a word of the
type line), `id<=ub` (fits a Blue-Black commander), `c:r`, `s:spm`, `r:mythic`, and `-` in
front of a term to leave those Cards out. A term it does not know is shown under the box and
ignored. The Colour chips write the `id` term for you (fits, exactly or includes), the sort
menu orders the rows by Price, name, newest scanned or Set and number, and a commander's
"Fits this commander" fills the box with its colour identity. Search runs on the phone over
the synced Collection, so it works offline; Cards hearth has not described yet are counted
as waiting for colours.

Settings' `digital printings: off` (the default) keeps Magic Online and Arena-only printings and
Alchemy cards out of every list of printings and out of name search.

A long press on a Collection row selects it; drag without lifting to select every row up to the finger
(hold near the top or bottom edge and the list scrolls on).
Taps then add or remove rows, and `move ›` puts all their Cards in one Location, with Undo.

## Decks

A Deck comes from an Archidekt link (or deck id) or from a pasted list in the usual
`1x Name (SET) 123` shapes, with `Commander` and `Sideboard` headings. Its screen shows
what is Missing with the cheapest prices, what is Owned and in which Location, and what is
Shared with other Decks; basic lands are left out unless the Deck counts them. The server
re-reads Archidekt Decks once a day with the prices, and Find in Collection searches the
Collection for the commander's colour identity. Decks travel with the Collection, so they
work offline; deleting one can be undone for a few seconds (an Archidekt Deck is then read
again).

`build ›` gives a Deck a box, and each line then reads `built`, `in Binder`, `in Deck: Zevlor`
or `missing`. Tapping an `in …` line moves one Card into the box (from another Deck's box it
asks first) and `build all ›` moves them all but never from another Deck, with Undo.
Cards the list no longer wants show under `out`, each with `take out ›`.
Tapping any other line you own lists its copies, each with `use` or `keep out` (on an `in …` line:
a long press). A kept-out Card is never counted or moved by any Deck; its own detail has the same choice.

## Cost

A Card can carry what it cost. Scan has an optional `paid ›` line (a bare number is kr; `€6,50`
and `R$ 40` work too, converted at that day's ECB rate), and a Card's detail can set it later.
For boosters and bundles, open a Lot from Scan's `lot ›` line (`Play Booster, 65 kr`): Cards scanned
while it is open belong to it, and closing it shares the price over them by each Card's Price that
day (closing can be undone for a few seconds). A Card got in a Trade costs its share of what was
given. Mark Gone takes an optional sale price, and `loc: Sold` lists what was sold and the gain.
The Collection header adds up Cost, today's value and the difference.

Once a day the server pushes one notification for owned Cards whose Price moved at least 25 % and
€1 over the week, and for bought Cards that are now worth twice what they cost. The thresholds are
in `~/.config/cards/movers.toml` on the server.

## Images

Collection, Decks and Trades each have a `list ▾` chip: `list` is the plain list, `rows` adds a
small card image to each row, `grid` shows three cards a row with `N× Name` and the price under each.
Each kind of list remembers its own choice. In an open Trade's grid, a long press on a card removes it
from that side (with Undo). Images come through the server and stay cached on the phone.

A Card's detail shows how its Price moved: `30d ▁▂▃▅▇ +42%`. Tap it for 90 days and a year; with
less kept history it reads `since 5 Dec`. Scan's `lot` toggle hides the `lot ›` line when you don't
buy boosters; an open Lot always shows it.

Foil Cards carry a rainbow ✦ after their name, etched ones a silver ✧.

## Trades

The Trades tab keeps a Trade as two sides: Cards you give from the Collection and Cards
you get (scanned straight onto the Get side), with cash in SEK on either side and the
difference shown as it changes. Until it completes, tapping a line changes its quantity
or Printing (and, on the Get side, its Finish and condition) or removes it. An open Trade lives only on
the phone; the server learns just which Cards are on a Give side, so a public page can mark them
reserved. The list shows how long a Trade has been open, highlighted from two weeks. Complete sends it
to the server as one change: the Give side becomes Gone, the Get side joins the
Collection, and each side's value is frozen at that day's prices. If the server refuses
it (a Card already gone, say), the Trade reopens with the reason. Undo is possible on the
day a Trade completed.

`scan list ›` reads the QR code of a Pick list: the Cards a visitor chose on your public page. It
becomes an open Trade with those Cards on the Give side and their total, at your own Prices, as cash
on the Get side. Sharing a message with the list's link to Ossuary does the same. Cards that are
gone, in a Deck or on another Trade are left out and named. The code is read on the phone (ZXing)
and works offline.

The Give side also says what its Cards cost you: each line reads `cost 14 kr, −11 kr`, and the line under
the title adds them up (Cards without a Cost or a Price are counted apart). Tapping a line shows what to
sell it for: today's Price, never raised to the Cost, and what you gain or lose at it. These amounts are
only in the app; the public page never shows them.

## Build

    ./gradlew :app:testDebugUnitTest :app:assembleRelease

Release signing reads `OSSUARY_KEYSTORE`, `OSSUARY_KEYSTORE_PASSWORD`, `OSSUARY_KEY_ALIAS`
and `OSSUARY_KEY_PASSWORD`. The debug build is a side-by-side `.verify` app for testing
against a local server on 127.0.0.1:18105.

## Install

Releases are on GitHub; install and update with Obtainium. In Settings, enter your
hearth's address, e.g. http://hearth:8105, and its token. Until then the app says
"Set hearth's address in Settings" and sends nothing.
