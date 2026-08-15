# Hardware validation plan

This is the highest-priority development task. Run it on a tag whose factory
NDEF contents may be replaced. Back up every byte/record first; do not assume
the official app restores the factory Android Application Record.

## Equipment

- One user-supplied white-case 1.54-inch unit has been visually confirmed. Its
  back is blank, so the exact SKU/revision cannot be read from the enclosure.
- Primary development phone: Google Pixel 9a running Android 17 (API 37).
- A black-case unit and a second NFC phone are useful later, but are not needed
  to begin development.
- Current Android version/build and NFC antenna location for each phone.
- Official Waveshare app/APK version and source URL.
- A known 200 x 200 black/white test image and a three-color test image.

## Record for every tag

| Field | Value |
| --- | --- |
| Case / product label | |
| PCB or firmware revision | |
| UID as hex and printable ASCII | |
| `Tag.techList` in returned order | |
| NDEF type | |
| NDEF writable | |
| NDEF max size | |
| Factory NDEF records and raw bytes | |
| Official app model selection | |
| Working vendor SDK type | |

The supplied front photo shows a black/white test image. That confirms normal
monochrome output, but does not establish whether the panel can also render red.

## Observed factory scan

NFC Tools on the Pixel 9a successfully read the tag on 2026-08-15:

| Field | Observed value |
| --- | --- |
| Tag type | ISO 14443-3A / NXP Mifare Ultralight |
| Technologies | `NfcA`, `Ndef` |
| UID | `46:53:54:4E:31:31:6D` (`FSTN11m` as ASCII) |
| ATQA / SAK | `0x0044` / `0x00` |
| Data format | NFC Forum Type 2 |
| NDEF use / capacity | 39 / 2012 bytes |
| Writable | Yes |
| Factory record | External/AAR; type `android.com:pkg`; payload `waveshare.feng.nfctag` |

This confirms that the Pixel 9a can power and read the tag through standard
NFC-A/NDEF. It does not yet prove that the phone can sustain the longer,
vendor-specific e-paper image transfer.

The rEcords diagnostic independently reproduced the same UID, technologies,
NDEF type, writability, 2012-byte capacity, factory AAR payload, and raw NDEF on
2026-08-15. Sharing a Spotify album also produced the expected canonical album
URL in the app.

The first Spotify album NDEF write then passed write/read-back verification,
and a subsequent normal phone tap opened the stored link correctly. The display
image was not part of this test.

The first 200 × 200 black-and-white cover transfer through local SDK type `8`
also completed successfully on the Pixel 9a and visibly updated the `FSTN11m`
display. The tag needed to leave the NFC field briefly between the link and
image operations before Android delivered a new reader callback.

The integrated build now uses image-first/link-last ordering. It retains
foreground reader mode after verifying the new URI and asks the user to remove
the tag before finishing, preventing an immediate normal Android URI dispatch
while the newly programmed tag is still touching the phone. This combined flow
completed successfully on the Pixel 9a and `FSTN11m` tag on 2026-08-15.

The complete logical record and reconstructed raw bytes are preserved in
[the FSTN11m factory NDEF backup](hardware/FSTN11m_FACTORY_NDEF.md).

## Experiments

### H0 — factory inspection

Read only. Capture the table above and confirm whether `NfcA` and `Ndef` are
both exposed. Save the complete factory message, including the
`waveshare.feng.nfctag` AAR if present.

Pass: the tag is identifiable and a restorable backup exists.

### H1 — display baseline

Use the official app to write both test images. Record selected model, transfer
time, phone placement, retries, and result.

Pass: the physical display and phone combination can complete a known-good
write before custom code is involved.

### H2 — standard Spotify-style NDEF

Replace the message with one well-known URI record using a harmless HTTPS test
URL. Close the writer app, then scan from the lock/unlock states and from a
second phone. Do not include any AAR.

Pass: the OS presents or opens the web destination without the writer app.

### H3 — link, then image

Write the NDEF URI, verify it, send the bitmap through SDK type `8`, remove the
phone, then scan the final tag and inspect its NDEF bytes.

Pass: both image and URI survive.

### H4 — image, then link

Restore the factory state, send the bitmap first, then replace/verify NDEF.

Pass: both image and URI survive. Compare reliability with H3.

### H5 — one-hold transaction

Repeat the better order without moving the phone between operations. Close one
technology connection before opening the next. Run ten times per supported
phone/tag pair and record failures by category.

Pass: establishes a realistic reliability baseline and retry policy.

### H6 — recovery

Deliberately remove the phone during each stage. Confirm the app reports which
payload is complete, can retry, and never claims success without URI read-back.

Pass: interrupted writes are recoverable without permanently bricking the tag.

## Compatibility matrix

| Phone / Android | Tag / revision | Link write | Image write | One hold | Notes |
| --- | --- | --- | --- | --- | --- |
| Google Pixel 9a / Android 17 (API 37) | White-case 1.54-inch / `FSTN11m` | Read, write, read-back, and normal-tap open confirmed | 200 × 200 monochrome/type `8` confirmed | Integrated image-first flow confirmed once | Remove tag only after the app reports completion |

Waveshare currently warns that its app does not support some Samsung, Google,
and Sony phones. Treat every new phone model as unverified until it passes H5.
