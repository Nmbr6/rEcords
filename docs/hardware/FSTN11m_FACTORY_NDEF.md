# Factory NDEF backup — FSTN11m

- Captured: 2026-08-15
- Tag UID: `46:53:54:4E:31:31:6D` (`FSTN11m`)
- NDEF message length: 39 bytes
- Record count: 1

## Record

| Field | Value |
| --- | --- |
| TNF | External (`0x04`) |
| Type | `android.com:pkg` |
| Payload | `waveshare.feng.nfctag` |
| Payload length | 21 bytes |

This is an Android Application Record (AAR). Android uses it to open the
Waveshare application or its store listing. rEcords will replace this message
with a standard Spotify HTTPS URI so reading the tag does not require rEcords.

## Raw NDEF message

```text
D4 0F 15 61 6E 64 72 6F 69 64 2E 63 6F 6D 3A 70 6B 67 77 61 76 65 73 68 61 72 65 2E 66 65 6E 67 2E 6E 66 63 74 61 67
```

## NFC Forum Type 2 TLV representation

The logical TLV below contains the NDEF message and terminator. It is recorded
for recovery/reference; restoration should use Android's `Ndef.writeNdefMessage`
rather than raw page writes.

```text
03 27 D4 0F 15 61 6E 64 72 6F 69 64 2E 63 6F 6D 3A 70 6B 67 77 61 76 65 73 68 61 72 65 2E 66 65 6E 67 2E 6E 66 63 74 61 67 FE
```

