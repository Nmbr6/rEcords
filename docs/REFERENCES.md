# Reference index

Reviewed 2026-08-14. Prefer official sources for implementation decisions;
community sources are evidence to validate on the actual 1.54-inch hardware.

## Waveshare

- [1.54-inch NFC-Powered e-Paper (BB/BW) wiki](https://www.waveshare.com/wiki/1.54inch_NFC-Powered_e-Paper_%28BB%29) — official 200 x 200 hardware page. It describes BB/BW as black/white cases and lists a red/black/white display.
- [1.54-inch product page](https://www.waveshare.com/product/1.54inch-nfc-powered-e-paper-bw.htm) — official dimensions, palette, refresh time, and phone-brand compatibility table.
- [Android SDK for NFC-Powered e-Paper](https://www.waveshare.com/wiki/Android_SDK_for_NFC-Powered_e-Paper) — official obfuscated JAR API, bitmap requirements, return values, and progress function. Its published type table currently omits the 1.54-inch model.
- [NFC-Powered e-Paper user manual (PDF)](https://files.waveshare.com/upload/d/d7/NFC-Powered%20e-Paper.pdf) — official operation and hold-position guidance; warns about Samsung/Google compatibility.

## Android and Spotify

- [Receive simple data from other apps](https://developer.android.com/training/sharing/receive) — official `ACTION_SEND`/Sharesheet integration.
- [NFC basics](https://developer.android.com/develop/connectivity/nfc/nfc) — official NDEF URI records, tag dispatch, and Android-version behavior for scanned web links.
- [NfcAdapter reader mode](https://developer.android.com/reference/android/nfc/NfcAdapter#enableReaderMode(android.app.Activity,%20android.nfc.NfcAdapter.ReaderCallback,%20int,%20android.os.Bundle)) — official foreground reader/writer API.
- [NdefRecord.createUri](https://developer.android.com/reference/android/nfc/NdefRecord#createUri(java.lang.String)) — official compact well-known URI record API.
- [Spotify oEmbed tutorial](https://developer.spotify.com/documentation/embeds/tutorials/using-the-oembed-api) — official title/thumbnail metadata for `open.spotify.com` and `spotify.link` URLs.
- [Spotify Embeds](https://developer.spotify.com/documentation/embeds) — supported entities and legal link for the oEmbed approach.

- [Spotify oEmbed API reference](https://developer.spotify.com/documentation/embeds/reference/oembed) - official endpoint and response fields used for title and thumbnail previews.

## Reference implementations and research

- [DevPika/nfc-epaper-writer-update](https://github.com/DevPika/nfc-epaper-writer-update/tree/8155aa523a67ab17b70e9dd58b0982ae997a2d93) — MIT-licensed Android reference. This fork adds a 200 x 200 “1.54 v.B” profile, SDK type `8`, provisional UID `FSTN10m`, and red/black/white dithering. The physical tag instead reports `FSTN11m`, so SDK type `8` still requires a write test.
- [Joshua Tzucker's Waveshare NFC notes](https://joshuatz.com/posts/2021/waveshare-passive-nfc-epaper-modules/) — observations from a 2.9-inch unit: NFC-A/Type-2 behavior, writable NDEF area, factory Waveshare AAR, and lower-level image transfer. Useful hypothesis, not proof for the 1.54-inch revision.
- [DPHAD/NFC-e-paper-display](https://github.com/DPHAD/NFC-e-paper-display) — mechanical/CAD reference for the 2.9-inch product only; not an Android or 1.54-inch protocol implementation.

## Build tooling

- [Android Gradle Plugin 8.12 release notes](https://developer.android.com/build/releases/agp-8-12-0-release-notes) — documents API 36, Gradle 8.13, and JDK 17 compatibility.
- [Compose BOM](https://developer.android.com/develop/ui/compose/bom) — official stable Compose version alignment.
- [Gradle checksum reference](https://gradle.org/release-checksums/) — wrapper and distribution integrity values.
