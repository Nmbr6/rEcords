# Pixel 9a programming test

Version `0.9.0-dev` combines the verified cover and Spotify-link operations into
one programming session. It writes the e-paper image first and the NDEF link
last so a tag already containing a Spotify link does not open it before the
cover transfer starts.

## Install

1. Copy `app-debug.apk` to the Pixel 9a and open it from Files.
2. If Android blocks the install, tap **Settings**, allow installs from that
   source, go back, and tap **Install**.
3. Open **rEcords** and allow NFC access if Android asks.

The debug APK is for local testing only. It is signed with Android's temporary
debug key and is not a release build.

## Combined programming test

The flow replaces the factory `waveshare.feng.nfctag` app-launch record. Its
raw bytes are already preserved in `docs/hardware/FSTN11m_FACTORY_NDEF.md`, and
the app saves another private backup immediately before writing.

1. Share an album or playlist from Spotify to rEcords.
   Both full links and newer `open.spotify.com/s/...` shares should resolve to
   the canonical album or playlist URL.
2. Confirm the title and use **Original** / **E-paper preview** to compare the
   source cover with its 200 x 200 monochrome rendering.
   Optionally tap **Choose image**, select a wide or tall photo from the phone,
   and confirm the e-paper preview uses a centered square crop without
   stretching or white bars.
3. Tap **Write rEcord**. There is no confirmation dialog.
4. Before presenting the tag, confirm that the button has become **Cancel**.
   Tap it once to test cancellation, then tap **Write rEcord** again.
5. Hold the display still against the upper half of the Pixel's back. Once the
   image transfer starts, do not remove it.
6. Watch the cover percentage reach completion, followed by **Writing and
   verifying Spotify link**.
7. When the app says the rEcord is ready, move the tag away first and then tap
   **Tag removed — Done**.
8. With rEcords no longer programming, scan the tag normally.

The expected result is that Android opens the shared page in Spotify or offers
to open it and the e-paper shows the matching cover.

Instead of sharing, copy an album or playlist URL, open rEcords, and tap
**Paste** inside the link field. The link remains editable before selecting
**Use link**.

An interrupted transfer can leave a noisy or incomplete display image. It should
be recoverable by retrying a complete transfer while keeping the devices still.

## Optional Spotify share check

In Spotify, open an album or playlist, tap **Share**, then **More**, and choose
**rEcords**. The app should load the title and cover and enable **Write rEcord**.

## Stop if

- The phone becomes unusually warm.
- Android shows a write or format confirmation.

None of those events is expected from this build.
