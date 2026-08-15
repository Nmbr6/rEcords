package io.github.nmbr6.records

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.nfc.Tag
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import io.github.nmbr6.records.epaper.Waveshare154BProfile
import io.github.nmbr6.records.epaper.EpaperPreviewRenderer
import io.github.nmbr6.records.epaper.EpaperWriteResult
import io.github.nmbr6.records.epaper.ReflectiveWaveshareEpaperWriter
import io.github.nmbr6.records.nfc.AndroidNdefUriWriter
import io.github.nmbr6.records.nfc.NdefWriteResult
import io.github.nmbr6.records.nfc.NdefVerifyResult
import io.github.nmbr6.records.nfc.NfcDiagnosticReport
import io.github.nmbr6.records.nfc.NfcDiagnosticUiState
import io.github.nmbr6.records.nfc.NfcTagInspector
import io.github.nmbr6.records.spotify.SpotifyContentLink
import io.github.nmbr6.records.spotify.SpotifyLinkParseResult
import io.github.nmbr6.records.spotify.SpotifyOEmbedClient
import io.github.nmbr6.records.spotify.SpotifyPreview
import io.github.nmbr6.records.spotify.SpotifyShareParser
import io.github.nmbr6.records.ui.RecordsTheme
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface PendingNfcOperation {
    data object Diagnostic : PendingNfcOperation
    data class WriteSpotifyLink(val link: SpotifyContentLink) : PendingNfcOperation
    data class WriteEpaperImage(
        val link: SpotifyContentLink,
        val bitmap: Bitmap,
    ) : PendingNfcOperation
}

private sealed interface NdefWriteUiState {
    data object Idle : NdefWriteUiState
    data class WaitingForTag(val link: SpotifyContentLink) : NdefWriteUiState
    data class Success(val link: SpotifyContentLink, val tagIdHex: String) : NdefWriteUiState
    data class Failed(val message: String) : NdefWriteUiState
}

private sealed interface SpotifyPreviewUiState {
    data object Idle : SpotifyPreviewUiState
    data object Loading : SpotifyPreviewUiState
    data class Success(
        val link: SpotifyContentLink,
        val preview: SpotifyPreview,
        val epaperPreview: Bitmap,
    ) : SpotifyPreviewUiState
    data class Failed(val message: String) : SpotifyPreviewUiState
}

private data class EpaperWriteRequest(
    val link: SpotifyContentLink,
    val bitmap: Bitmap,
)

private sealed interface EpaperWriteUiState {
    data object Idle : EpaperWriteUiState
    data object WaitingForTag : EpaperWriteUiState
    data class Writing(val progress: Int) : EpaperWriteUiState
    data object Success : EpaperWriteUiState
    data class PartialSuccess(val message: String) : EpaperWriteUiState
    data class Failed(val message: String) : EpaperWriteUiState
}

class MainActivity : ComponentActivity() {
    private var shareResult by mutableStateOf<SpotifyLinkParseResult?>(null)
    private var manualLinkText by mutableStateOf("")
    private var diagnosticState by mutableStateOf<NfcDiagnosticUiState>(NfcDiagnosticUiState.Idle)
    private var ndefWriteState by mutableStateOf<NdefWriteUiState>(NdefWriteUiState.Idle)
    private var spotifyPreviewState by mutableStateOf<SpotifyPreviewUiState>(SpotifyPreviewUiState.Idle)
    private var showEpaperPreview by mutableStateOf(true)
    private var epaperWriteState by mutableStateOf<EpaperWriteUiState>(EpaperWriteUiState.Idle)
    private var writeConfirmation by mutableStateOf<SpotifyContentLink?>(null)
    private var epaperWriteConfirmation by mutableStateOf<EpaperWriteRequest?>(null)
    private var pendingNfcOperation: PendingNfcOperation? = null
    private val nfcOperationInFlight = AtomicBoolean(false)
    private val ndefWriter = AndroidNdefUriWriter()
    private val epaperWriter = ReflectiveWaveshareEpaperWriter()
    private val spotifyOEmbedClient = SpotifyOEmbedClient()
    private var previewJob: Job? = null
    private val nfcAdapter: NfcAdapter? by lazy {
        getSystemService(NfcManager::class.java)?.defaultAdapter
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)
        setContent {
            RecordsTheme {
                RecordsHome(
                    shareResult = shareResult,
                    manualLinkText = manualLinkText,
                    spotifyPreviewState = spotifyPreviewState,
                    showEpaperPreview = showEpaperPreview,
                    epaperWriteState = epaperWriteState,
                    diagnosticState = diagnosticState,
                    ndefWriteState = ndefWriteState,
                    writeConfirmation = writeConfirmation,
                    epaperWriteConfirmation = epaperWriteConfirmation,
                    onStartScan = ::startDiagnosticScan,
                    onOpenNfcSettings = ::openNfcSettings,
                    onCopyReport = ::copyReport,
                    onManualLinkChanged = { manualLinkText = it },
                    onUseManualLink = ::useManualLink,
                    onPasteFromClipboard = ::pasteFromClipboard,
                    onShowOriginal = { showEpaperPreview = false },
                    onShowEpaperPreview = { showEpaperPreview = true },
                    onRequestEpaperWrite = { link, bitmap ->
                        epaperWriteConfirmation = EpaperWriteRequest(link, bitmap)
                    },
                    onConfirmEpaperWrite = ::startEpaperWrite,
                    onCancelEpaperWrite = { epaperWriteConfirmation = null },
                    onRequestWrite = { link -> writeConfirmation = link },
                    onConfirmWrite = ::startNdefWrite,
                    onCancelWrite = { writeConfirmation = null },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (pendingNfcOperation != null) enableReaderMode()
    }

    override fun onPause() {
        disableReaderMode()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        manualLinkText = sharedText
        acceptSpotifyText(sharedText)
    }

    private fun useManualLink() {
        acceptSpotifyText(manualLinkText)
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val pastedText = clipboard.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
            .orEmpty()
        if (pastedText.isBlank()) {
            Toast.makeText(this, "Clipboard does not contain a link", Toast.LENGTH_SHORT).show()
            return
        }
        manualLinkText = pastedText
        acceptSpotifyText(pastedText)
    }

    private fun acceptSpotifyText(text: String) {
        val parsed = SpotifyShareParser.parse(text)
        shareResult = parsed
        ndefWriteState = NdefWriteUiState.Idle
        epaperWriteState = EpaperWriteUiState.Idle
        writeConfirmation = null
        epaperWriteConfirmation = null
        previewJob?.cancel()
        showEpaperPreview = true
        if (parsed is SpotifyLinkParseResult.Supported) {
            loadSpotifyPreview(parsed.link)
        } else {
            spotifyPreviewState = SpotifyPreviewUiState.Idle
        }
    }

    private fun loadSpotifyPreview(link: SpotifyContentLink) {
        spotifyPreviewState = SpotifyPreviewUiState.Loading
        previewJob = lifecycleScope.launch {
            try {
                val (preview, epaperPreview) = withContext(Dispatchers.IO) {
                    val loadedPreview = spotifyOEmbedClient.fetchPreview(link)
                    loadedPreview to EpaperPreviewRenderer.renderMonochrome(loadedPreview.thumbnail)
                }
                spotifyPreviewState = SpotifyPreviewUiState.Success(link, preview, epaperPreview)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                spotifyPreviewState = SpotifyPreviewUiState.Failed(
                    error.message ?: "Could not load Spotify cover",
                )
            }
        }
    }

    private fun startDiagnosticScan() {
        beginNfcOperation(PendingNfcOperation.Diagnostic)
    }

    private fun startNdefWrite(link: SpotifyContentLink) {
        writeConfirmation = null
        beginNfcOperation(PendingNfcOperation.WriteSpotifyLink(link))
    }

    private fun startEpaperWrite(request: EpaperWriteRequest) {
        epaperWriteConfirmation = null
        beginNfcOperation(PendingNfcOperation.WriteEpaperImage(request.link, request.bitmap))
    }

    private fun beginNfcOperation(operation: PendingNfcOperation) {
        val adapter = nfcAdapter
        when {
            adapter == null -> {
                pendingNfcOperation = null
                when (operation) {
                    PendingNfcOperation.Diagnostic -> {
                        diagnosticState = NfcDiagnosticUiState.NfcUnavailable
                    }

                    is PendingNfcOperation.WriteSpotifyLink -> {
                        ndefWriteState = NdefWriteUiState.Failed("This phone does not report an NFC reader.")
                    }

                    is PendingNfcOperation.WriteEpaperImage -> {
                        epaperWriteState = EpaperWriteUiState.Failed(
                            "This phone does not report an NFC reader.",
                        )
                    }
                }
            }

            !adapter.isEnabled -> {
                pendingNfcOperation = null
                when (operation) {
                    PendingNfcOperation.Diagnostic -> {
                        diagnosticState = NfcDiagnosticUiState.NfcDisabled
                    }

                    is PendingNfcOperation.WriteSpotifyLink -> {
                        ndefWriteState = NdefWriteUiState.Failed("NFC is turned off.")
                    }

                    is PendingNfcOperation.WriteEpaperImage -> {
                        epaperWriteState = EpaperWriteUiState.Failed("NFC is turned off.")
                    }
                }
            }

            else -> {
                pendingNfcOperation = operation
                if (operation is PendingNfcOperation.WriteEpaperImage) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                when (operation) {
                    PendingNfcOperation.Diagnostic -> {
                        diagnosticState = NfcDiagnosticUiState.Scanning
                    }

                    is PendingNfcOperation.WriteSpotifyLink -> {
                        ndefWriteState = NdefWriteUiState.WaitingForTag(operation.link)
                    }

                    is PendingNfcOperation.WriteEpaperImage -> {
                        epaperWriteState = EpaperWriteUiState.WaitingForTag
                    }
                }
                enableReaderMode()
            }
        }
    }

    private fun enableReaderMode() {
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled) {
            val operation = pendingNfcOperation
            pendingNfcOperation = null
            when (operation) {
                PendingNfcOperation.Diagnostic -> diagnosticState = NfcDiagnosticUiState.NfcDisabled
                is PendingNfcOperation.WriteSpotifyLink -> {
                    ndefWriteState = NdefWriteUiState.Failed("NFC is turned off.")
                }
                is PendingNfcOperation.WriteEpaperImage -> {
                    epaperWriteState = EpaperWriteUiState.Failed("NFC is turned off.")
                }
                null -> Unit
            }
            return
        }

        val options = Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
        }
        runCatching {
            adapter.enableReaderMode(
                this,
                ::handleTag,
                NfcAdapter.FLAG_READER_NFC_A,
                options,
            )
        }.onFailure { error ->
            val operation = pendingNfcOperation
            pendingNfcOperation = null
            val message = "Could not start NFC reader: ${error.message.orEmpty()}"
            when (operation) {
                PendingNfcOperation.Diagnostic -> {
                    diagnosticState = NfcDiagnosticUiState.Failed(message)
                }

                is PendingNfcOperation.WriteSpotifyLink -> {
                    ndefWriteState = NdefWriteUiState.Failed(message)
                }
                is PendingNfcOperation.WriteEpaperImage -> {
                    epaperWriteState = EpaperWriteUiState.Failed(message)
                }
                null -> Unit
            }
        }
    }

    private fun handleTag(tag: Tag) {
        val operation = pendingNfcOperation ?: return
        if (!nfcOperationInFlight.compareAndSet(false, true)) return
        when (operation) {
            PendingNfcOperation.Diagnostic -> handleDiagnosticTag(tag)
            is PendingNfcOperation.WriteSpotifyLink -> handleWriteTag(tag, operation.link)
            is PendingNfcOperation.WriteEpaperImage -> {
                handleEpaperWriteTag(tag, operation.link, operation.bitmap)
            }
        }
    }

    private fun handleDiagnosticTag(tag: Tag) {
        val result = runCatching { NfcTagInspector.inspect(tag) }
        result.getOrNull()?.let(::saveReport)
        runOnUiThread {
            finishNfcOperation()
            diagnosticState = result.fold(
                onSuccess = { report -> NfcDiagnosticUiState.Complete(report) },
                onFailure = { error ->
                    NfcDiagnosticUiState.Failed(
                        "${error::class.java.simpleName}: ${error.message.orEmpty()}",
                    )
                },
            )
        }
    }

    private fun handleWriteTag(tag: Tag, link: SpotifyContentLink) {
        val result = ndefWriter.writeAndVerify(
            tag = tag,
            link = link,
            allowedTagIdTexts = Waveshare154BProfile.value.knownUidTexts,
        )
        if (result is NdefWriteResult.Success) saveNdefBackup(result)

        runOnUiThread {
            finishNfcOperation()
            ndefWriteState = result.toUiState(link)
        }
    }

    private fun handleEpaperWriteTag(tag: Tag, link: SpotifyContentLink, bitmap: Bitmap) {
        lifecycleScope.launch {
            val beforeWrite = withContext(Dispatchers.IO) { ndefWriter.verify(tag, link) }
            if (beforeWrite != NdefVerifyResult.Matches) {
                epaperWriteState = EpaperWriteUiState.Failed(beforeWrite.preconditionMessage())
                finishNfcOperation()
                return@launch
            }

            epaperWriteState = EpaperWriteUiState.Writing(0)
            val displayResult = epaperWriter.write(
                tag = tag,
                bitmap = bitmap,
                profile = Waveshare154BProfile.value,
                onProgress = { progress ->
                    epaperWriteState = EpaperWriteUiState.Writing(progress.coerceIn(0, 100))
                },
            )

            epaperWriteState = when (displayResult) {
                EpaperWriteResult.Success -> {
                    when (val afterWrite = withContext(Dispatchers.IO) {
                        ndefWriter.verify(tag, link)
                    }) {
                        NdefVerifyResult.Matches -> EpaperWriteUiState.Success
                        is NdefVerifyResult.Different -> EpaperWriteUiState.PartialSuccess(
                            "The cover was written, but the Spotify link no longer matches. Write the link again.",
                        )
                        NdefVerifyResult.NdefNotSupported -> EpaperWriteUiState.PartialSuccess(
                            "The cover was written, but the NFC link could not be checked.",
                        )
                        is NdefVerifyResult.Failure -> EpaperWriteUiState.PartialSuccess(
                            "The cover was written, but the phone lost the tag before verifying the link. Scan it normally before retrying.",
                        )
                    }
                }
                EpaperWriteResult.VendorSdkNotInstalled -> EpaperWriteUiState.Failed(
                    "The local Waveshare SDK is not included in this build.",
                )
                is EpaperWriteResult.Failure -> EpaperWriteUiState.Failed(displayResult.message)
            }
            finishNfcOperation()
        }
    }

    private fun finishNfcOperation() {
        pendingNfcOperation = null
        nfcOperationInFlight.set(false)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        disableReaderMode()
    }

    private fun NdefVerifyResult.preconditionMessage(): String = when (this) {
        NdefVerifyResult.Matches -> "Spotify link verified."
        is NdefVerifyResult.Different ->
            "This tag does not contain the selected Spotify link. Write the link first; the image was not changed."
        NdefVerifyResult.NdefNotSupported ->
            "This tag does not expose the Spotify NDEF link; the image was not changed."
        is NdefVerifyResult.Failure ->
            "Could not verify the Spotify link: ${cause.message.orEmpty()}. The image was not changed."
    }

    private fun disableReaderMode() {
        nfcAdapter?.let { adapter -> runCatching { adapter.disableReaderMode(this) } }
    }

    private fun openNfcSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
    }

    private fun saveReport(report: NfcDiagnosticReport) {
        runCatching {
            val directory = File(filesDir, "nfc-diagnostics").apply { mkdirs() }
            val filename = "${report.tagIdHex}-${report.capturedAt.toEpochMilli()}.txt"
            File(directory, filename).writeText(report.asText())
        }
    }

    private fun saveNdefBackup(result: NdefWriteResult.Success) {
        val previousNdefHex = result.previousNdefHex ?: return
        runCatching {
            val directory = File(filesDir, "nfc-backups").apply { mkdirs() }
            val filename = "${result.tagIdHex}-${System.currentTimeMillis()}.txt"
            File(directory, filename).writeText(
                buildString {
                    appendLine("rEcords NDEF backup")
                    appendLine("Tag ID (hex): ${result.tagIdHex}")
                    appendLine("Previous raw NDEF: $previousNdefHex")
                    appendLine("Verified replacement NDEF: ${result.verifiedNdefHex}")
                },
            )
        }
    }

    private fun copyReport(report: NfcDiagnosticReport) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("rEcords NFC diagnostic", report.asText()))
        Toast.makeText(this, "Diagnostic copied", Toast.LENGTH_SHORT).show()
    }

    private fun NdefWriteResult.toUiState(link: SpotifyContentLink): NdefWriteUiState =
        when (this) {
            is NdefWriteResult.Success -> NdefWriteUiState.Success(link, tagIdHex)
            is NdefWriteResult.UnexpectedTag -> NdefWriteUiState.Failed(
                "This is not the verified Waveshare tag. Read ${tagIdText ?: tagIdHex}; nothing was changed.",
            )
            NdefWriteResult.NdefNotSupported -> NdefWriteUiState.Failed(
                "This tag does not support standard NDEF writing; nothing was changed.",
            )
            NdefWriteResult.TagIsReadOnly -> NdefWriteUiState.Failed(
                "This tag is read-only; nothing was changed.",
            )
            is NdefWriteResult.MessageTooLarge -> NdefWriteUiState.Failed(
                "The link needs $requiredBytes bytes, but the tag has $availableBytes bytes.",
            )
            is NdefWriteResult.VerificationFailed -> NdefWriteUiState.Failed(
                "The write could not be verified. Move the tag away, run the read-only scan, and do not retry yet.",
            )
            is NdefWriteResult.Failure -> NdefWriteUiState.Failed(
                "${cause::class.java.simpleName}: ${cause.message.orEmpty()}",
            )
        }
}

@Composable
private fun RecordsHome(
    shareResult: SpotifyLinkParseResult?,
    manualLinkText: String,
    spotifyPreviewState: SpotifyPreviewUiState,
    showEpaperPreview: Boolean,
    epaperWriteState: EpaperWriteUiState,
    diagnosticState: NfcDiagnosticUiState,
    ndefWriteState: NdefWriteUiState,
    writeConfirmation: SpotifyContentLink?,
    epaperWriteConfirmation: EpaperWriteRequest?,
    onStartScan: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    onCopyReport: (NfcDiagnosticReport) -> Unit,
    onManualLinkChanged: (String) -> Unit,
    onUseManualLink: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onShowOriginal: () -> Unit,
    onShowEpaperPreview: () -> Unit,
    onRequestEpaperWrite: (SpotifyContentLink, Bitmap) -> Unit,
    onConfirmEpaperWrite: (EpaperWriteRequest) -> Unit,
    onCancelEpaperWrite: () -> Unit,
    onRequestWrite: (SpotifyContentLink) -> Unit,
    onConfirmWrite: (SpotifyContentLink) -> Unit,
    onCancelWrite: () -> Unit,
) {
    writeConfirmation?.let { link ->
        AlertDialog(
            onDismissRequest = onCancelWrite,
            title = { Text("Replace the NFC link?") },
            text = {
                Text(
                    "This replaces the factory Waveshare app-launch record with the Spotify link. " +
                        "The e-paper image will not change. The old record is backed up.",
                )
            },
            confirmButton = {
                Button(onClick = { onConfirmWrite(link) }) { Text("Replace NFC link") }
            },
            dismissButton = {
                TextButton(onClick = onCancelWrite) { Text("Cancel") }
            },
        )
    }

    epaperWriteConfirmation?.let { request ->
        AlertDialog(
            onDismissRequest = onCancelEpaperWrite,
            title = { Text("Write cover to the display?") },
            text = {
                Text(
                    "Keep the Pixel and tag completely still throughout the transfer. " +
                        "Interrupting power can leave a noisy or incomplete image, but it can be retried. " +
                        "rEcords will verify the Spotify link before and after writing.",
                )
            },
            confirmButton = {
                Button(onClick = { onConfirmEpaperWrite(request) }) { Text("Write cover") }
            },
            dismissButton = {
                TextButton(onClick = onCancelEpaperWrite) { Text("Cancel") }
            },
        )
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = "rEcords",
                fontSize = 38.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Turn a Spotify album or playlist into a tap-to-play e-paper record.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SpotifyCoverPreview(
                state = spotifyPreviewState,
                showEpaperPreview = showEpaperPreview,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            NfcDiagnosticCard(
                state = diagnosticState,
                onStartScan = onStartScan,
                onOpenNfcSettings = onOpenNfcSettings,
                onCopyReport = onCopyReport,
            )
            ShareStatusCard(
                result = shareResult,
                manualLinkText = manualLinkText,
                previewState = spotifyPreviewState,
                showEpaperPreview = showEpaperPreview,
                writeState = ndefWriteState,
                onManualLinkChanged = onManualLinkChanged,
                onUseManualLink = onUseManualLink,
                onPasteFromClipboard = onPasteFromClipboard,
                onShowOriginal = onShowOriginal,
                onShowEpaperPreview = onShowEpaperPreview,
                onRequestWrite = onRequestWrite,
            )
            EpaperWriteCard(
                shareResult = shareResult,
                previewState = spotifyPreviewState,
                state = epaperWriteState,
                onRequestWrite = onRequestEpaperWrite,
            )
            DevelopmentStatusCard()
        }
    }
}

@Composable
private fun SpotifyCoverPreview(
    state: SpotifyPreviewUiState,
    showEpaperPreview: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .size(200.dp)
            .clip(shape)
            .background(Color.White, shape),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            SpotifyPreviewUiState.Loading -> CircularProgressIndicator()
            is SpotifyPreviewUiState.Success -> Image(
                bitmap = (
                    if (showEpaperPreview) state.epaperPreview else state.preview.thumbnail
                    ).asImageBitmap(),
                contentDescription = if (showEpaperPreview) {
                    "Black-and-white e-paper preview for ${state.preview.title}"
                } else {
                    "Original Spotify cover for ${state.preview.title}"
                },
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            SpotifyPreviewUiState.Idle,
            is SpotifyPreviewUiState.Failed,
            -> {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .background(Color(0xFF181612), RoundedCornerShape(38.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(Color(0xFFF5F0E8), RoundedCornerShape(9.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun NfcDiagnosticCard(
    state: NfcDiagnosticUiState,
    onStartScan: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    onCopyReport: (NfcDiagnosticReport) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Check your e-paper tag", style = MaterialTheme.typography.titleLarge)
            Text("This scan is read-only. It will not change the image or NFC contents.")

            when (state) {
                NfcDiagnosticUiState.Idle -> Button(onClick = onStartScan) {
                    Text("Scan tag — read only")
                }

                NfcDiagnosticUiState.Scanning -> {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text(
                        "Move the tag slowly across the upper half of the Pixel's back, then hold still when it reacts.",
                    )
                }

                NfcDiagnosticUiState.NfcUnavailable -> Text(
                    "This phone does not report an NFC reader.",
                    color = MaterialTheme.colorScheme.error,
                )

                NfcDiagnosticUiState.NfcDisabled -> {
                    Text("NFC is turned off.", color = MaterialTheme.colorScheme.error)
                    Button(onClick = onOpenNfcSettings) { Text("Open NFC settings") }
                }

                is NfcDiagnosticUiState.Failed -> {
                    Text("The scan did not finish. Move the tag away and try again.")
                    Text(state.message, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = onStartScan) { Text("Try again") }
                }

                is NfcDiagnosticUiState.Complete -> {
                    Text(
                        "Tag read successfully",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    SelectionContainer {
                        Text(
                            text = state.report.asText(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    OutlinedButton(onClick = { onCopyReport(state.report) }) {
                        Text("Copy diagnostic")
                    }
                    Button(onClick = onStartScan) { Text("Scan again") }
                }
            }
        }
    }
}

@Composable
private fun ShareStatusCard(
    result: SpotifyLinkParseResult?,
    manualLinkText: String,
    previewState: SpotifyPreviewUiState,
    showEpaperPreview: Boolean,
    writeState: NdefWriteUiState,
    onManualLinkChanged: (String) -> Unit,
    onUseManualLink: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onShowOriginal: () -> Unit,
    onShowEpaperPreview: () -> Unit,
    onRequestWrite: (SpotifyContentLink) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Spotify link", style = MaterialTheme.typography.titleLarge)
            Text("Paste an album or playlist link, or share it directly from Spotify.")
            OutlinedTextField(
                value = manualLinkText,
                onValueChange = onManualLinkChanged,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Album or playlist link") },
                placeholder = { Text("https://open.spotify.com/album/…") },
                singleLine = true,
            )
            OutlinedButton(onClick = onPasteFromClipboard) {
                Text("Paste from clipboard")
            }
            Button(
                onClick = onUseManualLink,
                enabled = manualLinkText.isNotBlank(),
            ) {
                Text("Use this link")
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            when (result) {
                null -> Text("In Spotify, open an album or playlist, tap Share, then choose rEcords.")
                SpotifyLinkParseResult.NoSupportedLink -> Text(
                    "That share did not contain a supported Spotify album or playlist link.",
                    color = MaterialTheme.colorScheme.error,
                )

                is SpotifyLinkParseResult.ShortLink -> {
                    Text("Short link received. It will be resolved before programming the tag.")
                    Text(result.url, style = MaterialTheme.typography.bodySmall)
                }

                is SpotifyLinkParseResult.Supported -> {
                    Text(
                        "${result.link.entityType.name.lowercase().replaceFirstChar(Char::uppercase)} ready",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(result.link.canonicalUrl, style = MaterialTheme.typography.bodySmall)

                    when (previewState) {
                        SpotifyPreviewUiState.Loading -> Text("Loading cover from Spotify…")
                        is SpotifyPreviewUiState.Success -> {
                            Text(previewState.preview.title, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (showEpaperPreview) {
                                    "200 × 200 black-and-white e-paper preview"
                                } else {
                                    "Original cover loaded from Spotify"
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onShowOriginal,
                                    enabled = showEpaperPreview,
                                ) {
                                    Text("Original")
                                }
                                OutlinedButton(
                                    onClick = onShowEpaperPreview,
                                    enabled = !showEpaperPreview,
                                ) {
                                    Text("E-paper preview")
                                }
                            }
                        }
                        is SpotifyPreviewUiState.Failed -> Text(
                            "Cover preview failed: ${previewState.message}",
                            color = MaterialTheme.colorScheme.error,
                        )
                        SpotifyPreviewUiState.Idle -> Unit
                    }

                    when (writeState) {
                        NdefWriteUiState.Idle -> {
                            Button(onClick = { onRequestWrite(result.link) }) {
                                Text("Write Spotify link to NFC")
                            }
                            Text(
                                "This changes only the NFC link. Cover-image writing is not enabled yet.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        is NdefWriteUiState.WaitingForTag -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                            )
                            Text(
                                "Hold the verified e-paper tag against the upper half of the Pixel's back and keep it still.",
                            )
                        }

                        is NdefWriteUiState.Success -> {
                            Text(
                                "Spotify link written and read back successfully",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Move the tag away, close rEcords, then tap the tag normally to test Spotify.",
                            )
                            OutlinedButton(onClick = { onRequestWrite(result.link) }) {
                                Text("Write again")
                            }
                        }

                        is NdefWriteUiState.Failed -> {
                            Text(writeState.message, color = MaterialTheme.colorScheme.error)
                            Button(onClick = { onRequestWrite(result.link) }) {
                                Text("Try again")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpaperWriteCard(
    shareResult: SpotifyLinkParseResult?,
    previewState: SpotifyPreviewUiState,
    state: EpaperWriteUiState,
    onRequestWrite: (SpotifyContentLink, Bitmap) -> Unit,
) {
    val link = (shareResult as? SpotifyLinkParseResult.Supported)?.link
    val bitmap = (previewState as? SpotifyPreviewUiState.Success)
        ?.takeIf { it.link == link }
        ?.epaperPreview

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("E-paper cover", style = MaterialTheme.typography.titleLarge)
            when (state) {
                EpaperWriteUiState.Idle -> {
                    if (link != null && bitmap != null) {
                        Text("The 200 × 200 black-and-white image is ready for the physical display.")
                        Button(onClick = { onRequestWrite(link, bitmap) }) {
                            Text("Write cover to e-paper")
                        }
                    } else {
                        Text("Choose a Spotify album or playlist and wait for its preview first.")
                    }
                }

                EpaperWriteUiState.WaitingForTag -> {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text(
                        "Place the tag against the upper half of the Pixel's back. When writing starts, do not move either device.",
                    )
                }

                is EpaperWriteUiState.Writing -> {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text("Writing display: ${state.progress}%")
                    Text("Keep the phone and tag completely still.")
                }

                EpaperWriteUiState.Success -> {
                    Text(
                        "Cover written and Spotify link verified",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    if (link != null && bitmap != null) {
                        OutlinedButton(onClick = { onRequestWrite(link, bitmap) }) {
                            Text("Write cover again")
                        }
                    }
                }

                is EpaperWriteUiState.PartialSuccess -> {
                    Text("Cover transfer completed with a warning", fontWeight = FontWeight.Bold)
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                }

                is EpaperWriteUiState.Failed -> {
                    Text("Cover was not written", color = MaterialTheme.colorScheme.error)
                    Text(state.message)
                    if (link != null && bitmap != null) {
                        Button(onClick = { onRequestWrite(link, bitmap) }) {
                            Text("Try again")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DevelopmentStatusCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text("Development status", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            StatusLine("Spotify share capture", "verified on Pixel 9a")
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            StatusLine("Read-only NFC diagnostic", "verified: FSTN11m, 2012 bytes")
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            StatusLine("Spotify NFC link", "write and normal tap verified")
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            StatusLine("Spotify cover preview", "verified")
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            StatusLine("Physical display write", "ready for guarded type-8 hardware test")
        }
    }
}

@Composable
private fun StatusLine(label: String, state: String) {
    Column {
        Text(label, fontWeight = FontWeight.SemiBold)
        Text(state, style = MaterialTheme.typography.bodySmall)
    }
}
