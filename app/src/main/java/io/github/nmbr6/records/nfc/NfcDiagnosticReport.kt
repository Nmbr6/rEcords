package io.github.nmbr6.records.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import java.nio.charset.StandardCharsets
import java.time.Instant

data class NdefRecordReport(
    val index: Int,
    val tnf: Short,
    val type: String,
    val payloadText: String?,
    val uri: String?,
    val payloadHex: String,
)

data class NfcDiagnosticReport(
    val capturedAt: Instant,
    val phone: String,
    val androidVersion: String,
    val tagIdHex: String,
    val tagIdText: String?,
    val technologies: List<String>,
    val ndefSupported: Boolean,
    val ndefType: String?,
    val ndefWritable: Boolean?,
    val ndefMaxSizeBytes: Int?,
    val ndefRecords: List<NdefRecordReport>,
    val rawNdefHex: String?,
    val ndefReadError: String?,
) {
    fun asText(): String = buildString {
        appendLine("rEcords NFC diagnostic")
        appendLine("Captured: $capturedAt")
        appendLine("Phone: $phone")
        appendLine("Android: $androidVersion")
        appendLine("Tag ID (hex): $tagIdHex")
        tagIdText?.let { appendLine("Tag ID (text): $it") }
        appendLine("Technologies: ${technologies.joinToString()}")
        appendLine("NDEF supported: $ndefSupported")
        ndefType?.let { appendLine("NDEF type: $it") }
        ndefWritable?.let { appendLine("NDEF writable: $it") }
        ndefMaxSizeBytes?.let { appendLine("NDEF capacity: $it bytes") }
        ndefReadError?.let { appendLine("NDEF read error: $it") }
        appendLine("NDEF records: ${ndefRecords.size}")
        ndefRecords.forEach { record ->
            appendLine("  Record ${record.index + 1}")
            appendLine("    TNF: ${record.tnf}")
            appendLine("    Type: ${record.type}")
            record.uri?.let { appendLine("    URI: $it") }
            record.payloadText?.let { appendLine("    Payload text: $it") }
            appendLine("    Payload hex: ${record.payloadHex}")
        }
        rawNdefHex?.let { appendLine("Raw NDEF: $it") }
    }.trimEnd()
}

sealed interface NfcDiagnosticUiState {
    data object Idle : NfcDiagnosticUiState
    data object Scanning : NfcDiagnosticUiState
    data object NfcUnavailable : NfcDiagnosticUiState
    data object NfcDisabled : NfcDiagnosticUiState
    data class Complete(val report: NfcDiagnosticReport) : NfcDiagnosticUiState
    data class Failed(val message: String) : NfcDiagnosticUiState
}

object NfcTagInspector {
    fun inspect(tag: Tag): NfcDiagnosticReport {
        val technologies = tag.techList.map { it.substringAfterLast('.') }
        val ndef = Ndef.get(tag)
        var ndefType: String? = null
        var writable: Boolean? = null
        var maxSize: Int? = null
        var message: NdefMessage? = null
        var ndefReadError: String? = null

        if (ndef != null) {
            try {
                ndef.connect()
                ndefType = ndef.type
                writable = ndef.isWritable
                maxSize = ndef.maxSize
                message = ndef.ndefMessage ?: ndef.cachedNdefMessage
            } catch (error: Exception) {
                ndefReadError = "${error::class.java.simpleName}: ${error.message.orEmpty()}"
            } finally {
                runCatching { ndef.close() }
            }
        }

        return NfcDiagnosticReport(
            capturedAt = Instant.now(),
            phone = listOf(Build.MANUFACTURER, Build.MODEL)
                .filter(String::isNotBlank)
                .joinToString(" "),
            androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            tagIdHex = tag.id.toHex(),
            tagIdText = tag.id.toPrintableAsciiOrNull(),
            technologies = technologies,
            ndefSupported = ndef != null,
            ndefType = ndefType,
            ndefWritable = writable,
            ndefMaxSizeBytes = maxSize,
            ndefRecords = message?.records?.mapIndexed(::recordReport).orEmpty(),
            rawNdefHex = message?.toByteArray()?.toHex(),
            ndefReadError = ndefReadError,
        )
    }

    private fun recordReport(index: Int, record: NdefRecord): NdefRecordReport =
        NdefRecordReport(
            index = index,
            tnf = record.tnf,
            type = record.type.toPrintableAsciiOrNull() ?: record.type.toHex(),
            payloadText = record.payload.toPrintableAsciiOrNull(),
            uri = runCatching { record.toUri()?.toString() }.getOrNull(),
            payloadHex = record.payload.toHex(),
        )

    private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02X".format(byte) }

    private fun ByteArray.toPrintableAsciiOrNull(): String? {
        if (isEmpty() || any { (it.toInt() and 0xFF) !in 0x20..0x7E }) return null
        return String(this, StandardCharsets.US_ASCII)
    }
}
