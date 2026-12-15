# Ossuary

Ossuary keeps track of one person's Magic: The Gathering cards: what they own, which
printing each one is, what it is worth, where it is kept, and what they traded away.

## Cards

**Card**:
One physical piece of cardboard you own or once owned. Two copies are two **Cards**.
_Avoid_: copy, item, entry

**Card name**:
The game card a **Card** is, regardless of its **Printing**, e.g. "Dross Harvester".
_Avoid_: oracle card, title

**Printing**:
One release of a **Card name**: a set and collector number, e.g. Dross Harvester, MRD #63.
_Avoid_: edition, version, print

**Set**:
The expansion a **Printing** belongs to, named by its code (MH3).
_Avoid_: edition, expansion code

**Finish**:
Whether a **Card** is non-foil, foil or etched; part of the **Card**, not the **Printing**.
_Avoid_: foiling, treatment

**Colours**:
The colours of a **Card name** itself (its mana cost and colour indicator): white, blue,
black, red, green; none means colourless.
_Avoid_: mana colours

**Colour identity**:
Every colour in a **Card name**'s mana cost and rules text; it decides which Commander
decks may play the card.
_Avoid_: commander colours, deck colours

**Deck**:
A list of **Card names** and quantities to play together, read from Archidekt or pasted;
what is wanted, not what is owned.
_Avoid_: decklist (for the entity), build

**Deck coverage**:
How much of a **Deck** the **Collection** already has, where those **Cards** are, and what
the rest would cost.
_Avoid_: completion, progress

**Cost**:
What was given to get a **Card**: money paid (its share of the postage included), its share of a
**Lot**, or its share of a **Trade**; unknown unless recorded.
_Avoid_: purchase price, cost basis

**Lot**:
Several **Cards** got for one amount, such as an opened booster or a collection bought
whole; the amount is split across them by **Price**.
_Avoid_: batch, bundle

**Gain**:
A **Card**'s **Price** today (or its sale price once **Gone**) minus its **Cost**.
_Avoid_: profit (for a single Card), ROI

## Identifying

**Scan**:
Pointing the camera at a **Card** until its **Card name** is recognised.
_Avoid_: capture, photo

**Suggested printing**:
The **Printing** a **Scan** read from the card's set line, waiting to be **Confirmed**.
_Avoid_: detected printing, guess

**Confirmed**:
A **Card** whose **Printing** you chose or accepted yourself.
_Avoid_: ok, verified, corrected

**Unconfirmed**:
A **Card** whose **Card name** is known but whose **Printing** is not yet **Confirmed**.
_Avoid_: set uncertain, pending

**Unidentified**:
A **Card** with no **Card name** yet; it needs one before anything else.
_Avoid_: review, unknown

**Review**:
The list of **Unconfirmed** and **Unidentified** **Cards**.
_Avoid_: queue, inbox

## Owning

**Collection**:
Every **Card** you currently own.
_Avoid_: inventory, library

**Location**:
A place you keep **Cards**, named by you: a binder, a deck, a box.
_Avoid_: binder, folder, storage

**Gone**:
A **Card** that left the **Collection** (traded, sold or given away); it is kept for history.
_Avoid_: deleted, removed

## Value

**Price**:
A **Printing**'s Cardmarket value in EUR for a given **Finish**, as Scryfall reports it.
_Avoid_: value, market price

**SEK price**:
A **Price** converted at that day's ECB rate; never a Swedish shop's price.
_Avoid_: local price

## Trading

**Trade**:
An exchange of **Cards** with another person.
_Avoid_: deal, swap

**Give side**:
The **Cards** from your **Collection** that leave in a **Trade**.
_Avoid_: my side, outgoing

**Get side**:
The **Cards** you receive in a **Trade**; they join the **Collection** when it completes.
_Avoid_: their side, incoming

**Pick list**:
The **Cards** a visitor chose on the public page, as a QR code or a link. Scanned or shared, it becomes an open **Trade**; on its own it reserves nothing.
_Avoid_: order, cart, basket

**Reserved**:
On the **Give side** of an open **Trade**; the public page shows it as not available.
_Avoid_: held (hearth's name for the same thing), booked

**Trade value**:
A side's total at the **Prices** of the day the **Trade** completed, kept unchanged afterwards.
_Avoid_: trade total, balance

## Selling (later)

**Listing**:
A **Card** offered for sale on a **Marketplace** at an asking price; the **Card** keeps its **Location**.
_Avoid_: sale, offer, ad

**Marketplace**:
Where a **Listing** is offered: Cardmarket, Tradera, Blocket, a store.
_Avoid_: platform, shop, site
