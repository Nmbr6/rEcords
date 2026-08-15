# ADR 0003: Isolate the Waveshare SDK behind an adapter

- Status: accepted
- Date: 2026-08-14

## Decision

All references to the obfuscated vendor SDK will live in one adapter implementing
`EpaperDisplayWriter`. The JAR will not be committed until its provenance and
redistribution terms are documented.

## Rationale

The official JAR exposes short, obfuscated method names and its main class is
package-private. The official model table is also older than the 1.54-inch
hardware. An adapter keeps those unstable details out of product and UI code and
allows a fake implementation for tests.

## Consequences

- The project builds before hardware integration.
- The adapter may need the vendor package name to access package-private APIs.
- SDK upgrades and a future clean-room/protocol implementation affect one edge.

