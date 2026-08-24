# Architecture

## Proposed data flow

```mermaid
flowchart LR
    Spotify["Spotify share"] --> Parser["Allowlist and canonicalize link"]
    Parser --> OEmbed["Spotify oEmbed metadata"]
    OEmbed --> Image["Crop, scale, and dither to 200 x 200"]
    File["Optional image from phone"] --> Image
    Image --> Preview["User preview"]
    Preview --> Session["NFC programming session"]
    Session --> EPD["Waveshare NFC-A image transfer"]
    EPD --> NDEF["Replace NDEF with public HTTPS URI"]
    NDEF --> Verify["Read link back"]
    Verify --> Remove["Keep reader mode active until tag is removed"]
    Remove --> Done["Success or retry guidance"]
```

The NDEF and display writes use the same antenna but different protocols. The
NDEF link uses Android's standard `Ndef` technology. The bitmap uses lower-level
`NfcA` commands hidden behind Waveshare's SDK. They must never hold concurrent
connections to the same `Tag` object.

## Modules

### `core`

Pure Kotlin, Android-free domain logic:

- Spotify share parsing and canonicalization.
- Supported entity models.
- Later: metadata interfaces and image-planning parameters that do not require
  Android graphics types.

Keeping this module platform-free makes URL/security behavior fast to test.

### `app`

- Compose UI and Sharesheet entry point.
- Short-link resolution and Spotify oEmbed client.
- Android bitmap rendering and deterministic dithering.
- NFC reader-mode lifecycle and NDEF writer.
- The `EpaperDisplayWriter` port and Waveshare-specific adapter.

## Boundaries

- Only exact `open.spotify.com`, `www.open.spotify.com`, and `spotify.link`
  hosts are accepted. Tracking parameters are removed from canonical long URLs,
  and `/s/` links are resolved before they enter a programming session.
- Only album and playlist entities reach the programming screen.
- The tag stores one well-known URI NDEF record and no Android Application
  Record. This is what allows a reading phone to use Spotify or the web without
  rEcords.
- Vendor classes are confined to one adapter package. UI and domain code do not
  depend on obfuscated SDK symbols.
- NFC and image transfer run off the main thread. UI state is driven by explicit
  steps such as waiting, writing image, writing link, waiting for removal, and
  retryable failure.

## Programming transaction

The implemented order is:

1. Detect an NFC-A/NDEF tag in foreground reader mode.
2. Check the tag identity and required technologies.
3. Send the bitmap through the display transport and report vendor progress.
4. After the display transfer closes, connect through `Ndef`.
5. Replace the factory NDEF message with the canonical Spotify URI and read it
   back for verification.
6. Keep foreground reader mode active while the tag remains against the phone.
   This prevents Android from immediately dispatching the newly written URI.
7. Ask the user to remove the tag before ending the programming session.

The user may cancel while the app is waiting to detect a tag. Cancellation is
not offered after image transfer starts because removing the tag mid-transfer
can leave a partial e-paper image. A link failure after a successful cover write
is reported as partial completion and can be retried.

## Metadata strategy

Spotify's oEmbed response supplies a title, thumbnail, and canonical embed URL
for supported links and does not require a client secret. This keeps the first
release free of Spotify login and secret management. Short `spotify.link` and
`open.spotify.com/s` URLs are resolved through oEmbed, then the returned entity
is revalidated against the album/playlist allowlist.

## Image strategy

1. Download the highest practical cover returned by the approved metadata flow,
   or decode an image chosen through Android's system file picker.
2. Center-crop non-square sources, then scale the square to exactly 200 x 200.
3. Offer a full-bleed default; do not add text for the MVP.
4. Apply deterministic contrast and Floyd-Steinberg-style dithering.
5. Start with black/white output, which is a safe subset of the listed
   red/black/white palette. Add red only after physical comparison tests.
6. Validate every output pixel before it reaches the vendor adapter.

## Failure model

Failures are categorized, not flattened into “try again”:

- Unsupported or malformed Spotify share.
- Network/metadata/cover failure.
- NFC unavailable or disabled.
- Wrong tag or unsupported technology.
- NDEF read-only, too small, or failed verification.
- Display connection, transfer, tag-lost, timeout, or SDK error.
- Partial completion (link written but image failed, or vice versa).

Partial completion must be shown honestly and be safely retryable.
