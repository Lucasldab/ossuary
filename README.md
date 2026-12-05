# Ossuary

An Android app for a Magic: The Gathering collection kept on a home server. Point the
camera at a card: its name is read on the phone (ML Kit text recognition, no network),
matched against the card name list, and added with a price in EUR and SEK. Changes made
offline wait in an outbox and reach the server once it is reachable; the server applies
each change at most once.

The server side is `cards serve` (a small Python API over the collection database); the
app talks to nothing else. The Google transport that ML Kit bundles is removed at build
time and a release check fails if it comes back (`scripts/check-no-sender`).

## Build

    ./gradlew :app:testDebugUnitTest :app:assembleRelease

Release signing reads `OSSUARY_KEYSTORE`, `OSSUARY_KEYSTORE_PASSWORD`, `OSSUARY_KEY_ALIAS`
and `OSSUARY_KEY_PASSWORD`. The debug build is a side-by-side `.verify` app for testing
against a local server on 127.0.0.1:18105.

## Install

Releases are on GitHub; install and update with Obtainium. In Settings, enter your
hearth's address, e.g. http://hearth:8105, and its token. Until then the app says
"Set hearth's address in Settings" and sends nothing.
