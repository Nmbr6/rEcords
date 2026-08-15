# Product brief

## Problem

Spotify links are convenient but visually forgettable. The Waveshare passive
e-paper tag can act like a tiny physical record: persistent album art on the
front and a tappable Spotify destination in NFC memory, with no battery.

## MVP user story

As a Spotify listener, I can share an album or playlist to rEcords, preview a
recognizable e-paper version of its cover, and program both the cover and a
public Spotify link onto a Waveshare 1.54-inch tag in one guided interaction.
Anyone can later scan the tag and open the Spotify destination without having
rEcords installed.

## MVP scope

- Android app using the system Sharesheet.
- Spotify albums and playlists only.
- `open.spotify.com` HTTPS links on the NFC tag.
- Spotify oEmbed metadata and cover lookup without a Spotify login or client
  secret, subject to confirmation against Spotify's current terms.
- A square, 200 x 200 preview and deterministic e-paper conversion.
- Waveshare 1.54-inch BB/BW units after both are confirmed as one hardware
  profile with different case colors.
- Progress, retry guidance, read-back verification, and actionable failures.

## Not in the first release

- Tracks, artists, podcasts, local audio, or non-Spotify services.
- Playback control inside rEcords.
- A full cover editor or freehand drawing tool.
- iOS writing support.
- Other Waveshare display sizes.
- A backend, account system, or analytics.

## Success criteria

1. Sharing a supported Spotify URL opens rEcords with the correct title and
   cover preview.
2. The generated image is exactly 200 x 200 and contains only colors accepted
   by the validated display profile.
3. A single guided hold writes both payloads with a clear success/failure state.
4. Ten consecutive writes succeed at an agreed target rate on each supported
   phone/tag pair; the threshold is set after the feasibility spike.
5. With rEcords stopped or uninstalled, scanning the tag offers the Spotify URL
   through the phone's normal link handling.
6. The written URL is read back and matches the canonical shared destination.

## Product constraints

- NFC energy and coupling vary significantly by phone. The UI must teach users
  where to hold and when it is safe to move.
- Modern Android versions may show a notification or confirmation before
  opening an NFC web link. “Without the app” is achievable; silent auto-open is
  not guaranteed by the OS.
- Cover art is fetched over the network. A retry and explicit offline state are
  required.

