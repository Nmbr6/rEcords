# rEcords

An Android app for turning a Spotify album or playlist into a physical,
tap-to-open record on the Waveshare 1.54-inch NFC-powered e-paper display.

The intended experience is:

1. Share an album or playlist from Spotify to rEcords.
2. Preview its 200 x 200 e-paper cover.
3. Hold the phone over the display once to program the Spotify link and image.
4. Later, tap the display with a phone to open the Spotify page. rEcords should
   not need to be installed on the reading phone.

## Current state

This repository now contains a configured Android/Compose app, a tested
Spotify album/playlist link parser, a standard NDEF URI writer, an isolated
e-paper writer contract, CI configuration, and the product/engineering plan.
The Pixel 9a diagnostic and Spotify share capture are verified on the physical
`FSTN11m` tag. The current test build can also replace the factory NDEF record
with the shared Spotify URL after an explicit confirmation, restricts writing
to the known Waveshare identifiers, backs up the old message, and verifies the
new message by reading it back. Spotify oEmbed supplies the title and unmodified
cover preview without requiring Spotify account login. The Waveshare image
can now be previewed using the exact 200 x 200 monochrome conversion intended
for the display. The first guarded SDK type-8 image transfer has succeeded on
the Pixel 9a and physical `FSTN11m` display. The vendor binary remains local and
gitignored while its redistribution terms are unresolved.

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
