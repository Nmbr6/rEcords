# ADR 0002: Store a public Spotify HTTPS URI as the only NDEF record

- Status: proposed pending hardware validation
- Date: 2026-08-14

## Decision

Replace the factory NDEF message with one well-known URI record containing a
canonical `https://open.spotify.com/album/...` or `/playlist/...` URL. Do not
write an rEcords AAR or app-specific record.

## Rationale

An HTTPS Spotify URL gives the reading phone its normal choice of the installed
Spotify app or web fallback. It does not require rEcords. Removing the factory
Waveshare AAR avoids Android prioritizing the old vendor package or its store
listing.

## Consequences

- The factory AAR must be backed up before experiments.
- Modern Android may require a user tap on an NFC link notification.
- Physical testing must prove that the display write and NDEF message coexist.

