# Contributing

## Before a change

- Read the roadmap and relevant decision records.
- Keep vendor binaries, credentials, signing material, and `local.properties`
  out of Git.
- For NFC changes, state the exact phone, Android build, tag revision, and test
  result in the pull request.

## Checks

Run:

```text
./gradlew test lintDebug assembleDebug
```

Pure domain changes should include unit tests in `core`. Image changes should
include deterministic fixtures/golden tests. NFC behavior that cannot be
automated must update the compatibility matrix or hardware test notes.

## Dependency policy

- Prefer AndroidX, Kotlin, and official platform APIs.
- Record why each new dependency is needed.
- Pin build tooling through the version catalog.
- Do not import code from a differently licensed protocol implementation without
  a license review.

