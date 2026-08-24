# rEcords

An Android app for turning a Spotify album or playlist into a physical,
tap-to-open record on the Waveshare 1.54-inch NFC-powered e-paper display.

The intended experience is:

1. Share an album or playlist from Spotify to rEcords.
2. Preview its 200 x 200 e-paper cover, or choose another image from the phone.
3. Tap **Write rEcord** and hold the phone over the display once. The cover is
   written first and the Spotify link is written last.
4. Later, tap the display with a phone to open the Spotify page. rEcords should
   not need to be installed on the reading phone.

## Current state

This repository contains a configured Android/Compose app, a tested Spotify
album/playlist link parser, cover metadata and rendering, a standard NDEF URI
writer, an isolated Waveshare adapter, CI configuration, and the
product/engineering plan. The complete one-hold flow is verified on a Pixel 9a
and the `FSTN11m` tag: Spotify sharing and pasting, oEmbed cover loading, exact
200 x 200 monochrome conversion, SDK type-8 display transfer, NDEF
write/read-back, and a normal tap that opens the Spotify link. Non-square
sources are center-cropped before conversion so they are not stretched or
letterboxed.

Both full Spotify URLs and Spotify's shorter `spotify.link` / `open.spotify.com/s`
share formats are accepted. Short links are resolved to a stable album or
playlist URL before anything is written to NFC.

The current test build combines those operations into one image-first,
link-last session. It starts without a confirmation dialog, offers **Cancel**
while waiting for the tag, reports image-transfer progress, and keeps NFC
reader mode active after success until the user removes the tag. The vendor
binary remains local and gitignored while its redistribution terms are
unresolved.

Start with:

- [Development roadmap](docs/ROADMAP.md)
- [Product brief](docs/PRODUCT_BRIEF.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Hardware validation plan](docs/HARDWARE_VALIDATION.md)
- [Pixel 9a diagnostic test](docs/PIXEL_9A_TEST.md)
- [Reference index](docs/REFERENCES.md)
- [Open questions](docs/OPEN_QUESTIONS.md)

## Development setup

Requirements:

- Android Studio with JDK 17
- Android SDK 36
- An NFC-capable Android phone (a physical device is required for NFC work)
- At least one Waveshare 1.54-inch NFC-powered e-paper test unit

Open the repository in Android Studio and let Gradle sync, or run:

```text
./gradlew test lintDebug assembleDebug
```

On Windows, use `gradlew.bat` instead. The pure Kotlin parser tests can be run
without an Android device:

```text
./gradlew :core:test
```

Do not add `local.properties`, signing keys, Spotify secrets, or an unlicensed
vendor JAR to Git. See [the vendor SDK note](app/libs/waveshare-nfc/README.md).

## Repository layout

```text
app/                         Android UI, NFC, image, and hardware adapters
core/                        Pure Kotlin Spotify/domain logic and unit tests
docs/                        Product, architecture, roadmap, and test plans
gradle/                      Version catalog and Gradle wrapper
.github/workflows/           Continuous integration
```

The temporary application ID is `io.github.nmbr6.records`, inferred from the
repository owner and name. Confirm it before the first published build.

## Important hardware note

Waveshare's BB and BW names appear to distinguish black and white **cases**.
The current product page lists both as the same 200 x 200 red/black/white
display. If the target hardware is actually a monochrome revision, capture the
exact SKU and label before image conversion or SDK integration is finalized.

## License

No project license has been selected yet. Choose one before accepting external
contributions or publishing binaries. Third-party code and vendor SDK licensing
must be reviewed independently.
