# Open questions

These answers improve the plan but do not block work on the app shell. The
initial photos and phone information are sufficient to start.

Known: the primary phone is a Google Pixel 9a. The supplied photos show one
white-case 1.54-inch tag with a blank back and no externally readable revision.

1. What Android version is currently installed on the Pixel 9a? The diagnostic
   build can collect this automatically, so no manual lookup is required.
2. Is at least one tag available for NDEF experiments after its
   factory records are backed up?
3. Should the cover be strictly monochrome, or should the display's red channel
   be used when it improves the art?
4. Is `rEcords` the final user-facing name, and is
   `io.github.nmbr6.records` acceptable as the final application ID?
5. Which open-source license, if any, should the repository use?
6. Is Play Store publication a goal, or is the first deliverable a sideloaded
   APK? This affects signing, policy work, and the supported-device promise.
7. If Spotify is not installed on a scanning phone, is opening the Spotify web
   page the desired fallback? The proposed HTTPS record behaves that way.
