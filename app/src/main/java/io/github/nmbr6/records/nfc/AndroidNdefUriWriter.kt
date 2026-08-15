package io.github.nmbr6.records.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import io.github.nmbr6.records.spotify.SpotifyContentLink
import java.nio.charset.StandardCharsets

sealed interface NdefWriteResult {
    data class Success(
        val tagIdHex: String,
        val previousNdefHex: String?,
        val verifiedNdefHex: String,
    ) : NdefWriteResult

    data class UnexpectedTag(val tagIdHex: String, val tagIdText: String?) : NdefWriteResult
    data object NdefNotSupported : NdefWriteResult
    data object TagIsReadOnly : NdefWriteResult
    data class MessageTooLarge(val requiredBytes: Int, val availableBytes: Int) : NdefWriteResult
    data class VerificationFailed(val expectedHex: String, val actualHex: String?) : NdefWriteResult
    data class Failure(val cause: Throwable) : NdefWriteResult
}

sealed interface NdefVerifyResult {
    data object Matches : NdefVerifyResult
    data class Different(val actualNdefHex: String?) : NdefVerifyResult
    data object NdefNotSupported : NdefVerifyResult
    data class Failure(val cause: Throwable) : NdefVerifyResult
}

/** Writes only the public HTTPS URI, so scanning does not require rEcords to be installed. */
class AndroidNdefUriWriter {
    fun verify(tag: Tag, link: SpotifyContentLink): NdefVerifyResult {
        val ndef = Ndef.get(tag) ?: return NdefVerifyResult.NdefNotSupported
        val expectedBytes = NdefMessage(arrayOf(NdefRecord.createUri(link.canonicalUrl))).toByteArray()
        return try {
            ndef.connect()
            val actualBytes = ndef.ndefMessage?.toByteArray()
            if (actualBytes != null && actualBytes.contentEquals(expectedBytes)) {
                NdefVerifyResult.Matches
            } else {
                NdefVerifyResult.Different(actualBytes?.toHex())
            }
        } catch (error: Exception) {
            NdefVerifyResult.Failure(error)
        } finally {
            runCatching { ndef.close() }
        }
    }

    fun writeAndVerify(
        tag: Tag,
        link: SpotifyContentLink,
        allowedTagIdTexts: Set<String>,
    ): NdefWriteResult {
        val tagIdHex = tag.id.toHex()
        val tagIdText = tag.id.toPrintableAsciiOrNull()
        if (tagIdText !in allowedTagIdTexts) {
            return NdefWriteResult.UnexpectedTag(tagIdHex, tagIdText)
        }

        val ndef = Ndef.get(tag) ?: return NdefWriteResult.NdefNotSupported
        val message = NdefMessage(arrayOf(NdefRecord.createUri(link.canonicalUrl)))

        return try {
            ndef.connect()
            if (!ndef.isWritable) return NdefWriteResult.TagIsReadOnly

            val expectedBytes = message.toByteArray()
            val requiredBytes = expectedBytes.size
            if (requiredBytes > ndef.maxSize) {
                return NdefWriteResult.MessageTooLarge(requiredBytes, ndef.maxSize)
            }

            val previousNdefHex = (ndef.ndefMessage ?: ndef.cachedNdefMessage)
                ?.toByteArray()
                ?.toHex()

            // Replacing the message intentionally removes Waveshare's factory AAR record.
            ndef.writeNdefMessage(message)
            val verifiedBytes = ndef.ndefMessage?.toByteArray()
            if (verifiedBytes == null || !verifiedBytes.contentEquals(expectedBytes)) {
                NdefWriteResult.VerificationFailed(
                    expectedHex = expectedBytes.toHex(),
                    actualHex = verifiedBytes?.toHex(),
                )
            } else {
                NdefWriteResult.Success(
                    tagIdHex = tagIdHex,
                    previousNdefHex = previousNdefHex,
                    verifiedNdefHex = verifiedBytes.toHex(),
                )
            }
        } catch (error: Exception) {
            NdefWriteResult.Failure(error)
        } finally {
            runCatching { ndef.close() }
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02X".format(byte) }

    private fun ByteArray.toPrintableAsciiOrNull(): String? {
        if (isEmpty() || any { (it.toInt() and 0xFF) !in 0x20..0x7E }) return null
        return String(this, StandardCharsets.US_ASCII)
    }
}
