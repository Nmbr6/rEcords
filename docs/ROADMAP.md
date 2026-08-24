# Development roadmap

## Phase 0 — hardware and protocol feasibility

Goal: prove the two-payload concept before building around it.

- Identify the exact BB and BW SKUs/revisions and capture front/back labels.
- [x] Record factory tag technologies, UID, NDEF capacity/writability, and records.
- Confirm the official app can update a 200 x 200 test image on each unit.
- [x] Confirm SDK model type `8`. The physical tag reports UID text `FSTN11m`, while
  the fork recognizes `FSTN10m`; support both until model detection is stronger.
- [x] Back up the factory AAR.
- [x] Replace it with a Spotify HTTPS URI and test normal scanning without
  requiring rEcords to handle the tap.
- [x] Test link-then-image; test image-then-link and determine whether either operation
  destroys the other payload.
- Test foreground reader mode and repeated writes on the target Android phones.
- Resolve the Waveshare SDK license and decide whether the JAR can be committed.

Exit: one documented phone/tag combination reliably preserves a readable HTTPS
NDEF record and a correct display image after the same programming session.

## Phase 1 — Spotify share vertical slice

- Finish cold-start and warm-start `ACTION_SEND text/plain` handling.
- [x] Accept manually pasted Spotify album and playlist URLs.
- [x] Resolve `spotify.link` and `open.spotify.com/s` shares and revalidate the
  final album or playlist URL.
- [x] Add the Spotify oEmbed client and explicit network errors.
- [x] Display title, entity type, cover, and canonical URL.
- Add parser, redirect, and metadata fixture tests.

Exit: current Spotify Android shares for an album and playlist produce the
correct metadata preview without Spotify credentials.

## Phase 2 — e-paper image pipeline

- Fetch and cache cover bytes only for the active programming session.
- [x] Add aspect-preserving fit, exact 200 x 200 scaling, and monochrome dithering.
- [x] Center-crop non-square sources and allow a session image to be selected
  from the phone.
- Add palette validation and golden-image tests.
- Compare monochrome and red-aware conversions on physical displays.
- Provide orientation/hold guidance using the real antenna position.

Exit: deterministic test fixtures match golden outputs and are legible on both
physical case variants.

## Phase 3 — transactional NFC programming

- [x] Implement reader-mode lifecycle and tag capability inspection.
- [x] Integrate the local Waveshare SDK behind `EpaperDisplayWriter`.
- [x] Implement image-first/link-last ordering, progress, cancellation while
  waiting, and NDEF read-back verification.
- Add partial-success recovery and bounded retries for `TagLostException`,
  timeout, and NFC service failures.
- Ensure only one write session can run at a time.

Exit: the complete share-to-program flow passes the hardware matrix and a tag
opens the expected Spotify page without rEcords installed.

## Phase 4 — reliability and release readiness

- Accessibility, localization readiness, privacy disclosure, and offline states.
- Broaden the phone matrix, especially brands Waveshare lists as unsupported.
- Add instrumentation tests and a manual release checklist.
- Choose the project license, final application ID, icon, and store identity.
- Review Spotify terms/branding and Waveshare SDK redistribution terms.
- Configure signing outside Git and produce an internal APK/AAB.

Exit: release candidate, reproducible CI build, signed artifact, and documented
supported-device matrix.

## Backlog after MVP

- Optional red-channel image rendering.
- Tracks, artists, podcasts, and other music services.
- Multiple display sizes and automatic model detection.
- Manual crop/contrast controls and reusable cover history.
- QR fallback embedded in the e-paper image.
