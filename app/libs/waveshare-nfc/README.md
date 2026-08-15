# Waveshare NFC SDK placement

The app intentionally does not commit the vendor JAR. For local hardware work:

1. Download it from the official [Waveshare Android SDK page](https://www.waveshare.com/wiki/Android_SDK_for_NFC-Powered_e-Paper).
2. Record the source URL, download date, SDK version, license, and SHA-256 below.
3. Confirm that redistribution is permitted. If it is not, keep the JAR local and document the install step.
4. Place it at `app/libs/waveshare-nfc/NFC.jar` and add the local file dependency only in the hardware-integration change.

The local hardware-test build uses the linked DevPika reference's 4,557-byte
`NFC.jar` with SHA-256
`CB1A8D2635A4C46E6D60DB6F7DFC3832DD52C284D0245CB1AE16DF7D6939157F`.
The reference repository is MIT-licensed, but no separate redistribution grant
was found for Waveshare's binary. The JAR therefore remains gitignored and must
not be published with source or release artifacts until that is resolved.

The obfuscated SDK entry class is package-private. The adapter will therefore need
to live in `waveshare.feng.nfctag.activity`, while the rest of the app depends only
on `EpaperDisplayWriter`.
