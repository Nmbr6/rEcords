# Pixel 9a diagnostic test

Version `0.6.0-dev` adds opt-in Spotify NDEF and physical display write tests. The diagnostic scan
remains read-only, and no feature in this build can change the e-paper image.

## Install

1. Copy `app-debug.apk` to the Pixel 9a and open it from Files.
2. If Android blocks the install, tap **Settings**, allow installs from that
   source, go back, and tap **Install**.
3. Open **rEcords** and allow NFC access if Android asks.

The debug APK is for local testing only. It is signed with Android's temporary
debug key and is not a release build.

## Scan

1. Make sure NFC is enabled on the phone.
2. Open rEcords and tap **Scan tag — read only**.
3. Move the e-paper tag slowly around the upper half of the phone's back.
4. When the phone reacts, hold both devices still until **Tag read
   successfully** appears.
5. Tap **Copy diagnostic** and paste the result into the Codex task.

The app also saves the report privately on the phone. No report is uploaded or
sent anywhere.

## Spotify NFC link test

This test replaces the factory `waveshare.feng.nfctag` app-launch record. Its
raw bytes are already preserved in `docs/hardware/FSTN11m_FACTORY_NDEF.md`, and
the app saves another private backup immediately before writing.

1. Share an album or playlist from Spotify to rEcords.
2. Tap **Write Spotify link to NFC** and read the confirmation.
3. Tap **Replace NFC link**, then hold the verified e-paper tag still against
   the upper half of the Pixel's back.
4. Wait for **Spotify link written and read back successfully**.
5. Move the tag away, close rEcords, and scan the tag normally.

The expected result is that Android opens the shared page in Spotify or offers
to open it. The e-paper should continue showing its previous image.

Instead of sharing, copy an album or playlist URL, open rEcords, and tap
**Paste from clipboard**. The link remains editable before selecting
**Use this link**.

After Spotify metadata loads, use **Original** and **E-paper preview** to compare
the source artwork with its exact 200 × 200 black-and-white dithered version.
This is a visual preview only; it does not send image data to the display.

## Physical display test

Only continue after the selected Spotify link has been successfully written to
the tag. Tap **Write cover to e-paper**, read the warning, and confirm. Hold the
Pixel and tag completely still until the app reports completion. rEcords checks
the selected link before the image transfer and verifies it again afterward.

An interrupted transfer can leave a noisy or incomplete display image. It should
be recoverable by retrying a complete transfer while keeping the devices still.

## Optional Spotify share check

In Spotify, open an album or playlist, tap **Share**, then **More**, and choose
**rEcords**. The app should say that the album or playlist is ready and display
the normalized link. This build does not fetch the cover or write the tag yet.

## Stop if

- The phone becomes unusually warm.
- The e-paper image changes unexpectedly.
- Android shows a write or format confirmation.

None of those events is expected from this build.
