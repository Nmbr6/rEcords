# ADR 0001: Native Android with Kotlin and Compose

- Status: accepted
- Date: 2026-08-14

## Decision

Build a native Android app in Kotlin with Jetpack Compose. Keep share parsing and
domain rules in a pure Kotlin module; keep NFC and bitmap APIs in the Android app
module.

## Rationale

The core risk is low-level NFC behavior and a vendor JAR that accepts Android
`NfcA` and `Bitmap` objects. Native Android exposes those APIs directly and
matches the available reference implementations. Compose provides a current UI
stack without introducing a cross-platform NFC bridge during the feasibility
stage.

## Consequences

- Android is the only writer platform in the MVP.
- A physical device is required for meaningful integration testing.
- Pure parsing/domain logic remains quick to test outside the Android runtime.

