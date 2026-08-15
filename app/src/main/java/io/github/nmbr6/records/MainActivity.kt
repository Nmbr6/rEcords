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
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import io.github.nmbr6.records.epaper.EpaperPreviewRenderer
import io.github.nmbr6.records.epaper.EpaperWriteResult
import io.github.nmbr6.records.epaper.ReflectiveWaveshareEpaperWriter
import io.github.nmbr6.records.epaper.Waveshare154BProfile
import io.github.nmbr6.records.nfc.AndroidNdefUriWriter
import io.github.nmbr6.records.nfc.NdefWriteResult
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

private data class ProgrammingRequest(
    val link: SpotifyContentLink,
    val bitmap: Bitmap,
)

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

private sealed interface ProgrammingUiState {
    data object Idle : ProgrammingUiState
    data object WaitingForTag : ProgrammingUiState
    data class WritingImage(val progress: Int) : ProgrammingUiState
    data object WritingLink : ProgrammingUiState
    data object CompleteWaitingForRemoval : ProgrammingUiState
    data object Success : ProgrammingUiState
    data class Failed(val message: String, val imageWasWritten: Boolean) : ProgrammingUiState
}

class MainActivity : ComponentActivity() {
    private var shareResult by mutableStateOf<SpotifyLinkParseResult?>(null)
    private var manualLinkText by mutableStateOf("")
    private var spotifyPreviewState by mutableStateOf<SpotifyPreviewUiState>(SpotifyPreviewUiState.Idle)
    private var showEpaperPreview by mutableStateOf(true)
    private var programmingState by mutableStateOf<ProgrammingUiState>(ProgrammingUiState.Idle)

    private var pendingRequest: ProgrammingRequest? = null
    private val operationInFlight = AtomicBoolean(false)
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
                    programmingState = programmingState,
                    onManualLinkChanged = { manualLinkText = it },
                    onUseManualLink = ::useManualLink,
                    onPasteFromClipboard = ::pasteFromClipboard,
                    onShowOriginal = { showEpaperPreview = false },
                    onShowEpaperPreview = { showEpaperPreview = true },
                    onStartProgramming = ::startProgramming,
                    onCancelWaiting = ::cancelWaiting,
                    onFinishAfterRemoval = ::finishAfterRemoval,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (pendingRequest != null || programmingState == ProgrammingUiState.CompleteWaitingForRemoval) {
            enableReaderMode()
        }
    }

    override fun onPause() {
        disableReaderMode()
        super.onPause()
    }

    override fun onDestroy() {
        previewJob?.cancel()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        if (programmingState.isBusy()) {
            Toast.makeText(this, "Finish or cancel the current write first", Toast.LENGTH_SHORT).show()
            return
        }
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        manualLinkText = sharedText
        acceptSpotifyText(sharedText)
    }

    private fun useManualLink() {
        if (!programmingState.isBusy()) acceptSpotifyText(manualLinkText)
    }

    private fun pasteFromClipboard() {
        if (programmingState.isBusy()) return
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
        programmingState = ProgrammingUiState.Idle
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

    private fun startProgramming(link: SpotifyContentLink, bitmap: Bitmap) {
        val adapter = nfcAdapter
        when {
            adapter == null -> programmingState = ProgrammingUiState.Failed(
                "This phone does not report an NFC reader.",
                imageWasWritten = false,
            )
            !adapter.isEnabled -> programmingState = ProgrammingUiState.Failed(
                "NFC is turned off.",
                imageWasWritten = false,
            )
            else -> {
                pendingRequest = ProgrammingRequest(link, bitmap)
                operationInFlight.set(false)
                programmingState = ProgrammingUiState.WaitingForTag
                enableReaderMode()
            }
        }
    }

    private fun cancelWaiting() {
        if (programmingState != ProgrammingUiState.WaitingForTag) return
        pendingRequest = null
        operationInFlight.set(false)
        programmingState = ProgrammingUiState.Idle
        disableReaderMode()
    }

    private fun enableReaderMode() {
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled) {
            failProgramming("NFC is turned off.", imageWasWritten = false)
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
            failProgramming(
                "Could not start NFC: ${error.message.orEmpty()}",
                imageWasWritten = false,
            )
        }
    }

    private fun disableReaderMode() {
        nfcAdapter?.let { adapter -> runCatching { adapter.disableReaderMode(this) } }
    }

    private fun handleTag(tag: Tag) {
        val request = pendingRequest ?: return
        if (!operationInFlight.compareAndSet(false, true)) return
        runOnUiThread {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            programmingState = ProgrammingUiState.WritingImage(0)
        }

        lifecycleScope.launch {
            programTag(tag, request)
        }
    }

    private suspend fun programTag(tag: Tag, request: ProgrammingRequest) {
        try {
            val displayResult = epaperWriter.write(
                tag = tag,
                bitmap = request.bitmap,
                profile = Waveshare154BProfile.value,
                onProgress = { progress ->
                    programmingState = ProgrammingUiState.WritingImage(progress.coerceIn(0, 100))
                },
            )

            when (displayResult) {
                EpaperWriteResult.Success -> writeLinkLast(tag, request.link)
                EpaperWriteResult.VendorSdkNotInstalled -> failProgramming(
                    "The local Waveshare SDK is not included in this build.",
                    imageWasWritten = false,
                )
                is EpaperWriteResult.Failure -> failProgramming(
                    displayResult.message,
                    imageWasWritten = false,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failProgramming(
                error.message ?: error::class.java.simpleName,
                imageWasWritten = false,
            )
        }
    }

    private suspend fun writeLinkLast(tag: Tag, link: SpotifyContentLink) {
        programmingState = ProgrammingUiState.WritingLink
        val linkResult = withContext(Dispatchers.IO) {
            ndefWriter.writeAndVerify(
                tag = tag,
                link = link,
                allowedTagIdTexts = Waveshare154BProfile.value.knownUidTexts,
            )
        }

        when (linkResult) {
            is NdefWriteResult.Success -> {
                saveNdefBackup(linkResult)
                pendingRequest = null
                operationInFlight.set(false)
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                programmingState = ProgrammingUiState.CompleteWaitingForRemoval
                // Reader mode intentionally remains active so the new link cannot
                // launch Spotify while the tag is still against the phone.
            }
            is NdefWriteResult.UnexpectedTag -> failProgramming(
                "The cover was written, but the tag identity changed before the link write.",
                imageWasWritten = true,
            )
            NdefWriteResult.NdefNotSupported -> failProgramming(
                "The cover was written, but this tag does not support a standard NFC link.",
                imageWasWritten = true,
            )
            NdefWriteResult.TagIsReadOnly -> failProgramming(
                "The cover was written, but the NFC link is read-only.",
                imageWasWritten = true,
            )
            is NdefWriteResult.MessageTooLarge -> failProgramming(
                "The cover was written, but the Spotify link does not fit on the tag.",
                imageWasWritten = true,
            )
            is NdefWriteResult.VerificationFailed -> failProgramming(
                "The cover was written, but the Spotify link could not be verified. Scan before retrying.",
                imageWasWritten = true,
            )
            is NdefWriteResult.Failure -> failProgramming(
                "The cover was written, but the link failed: ${linkResult.cause.message.orEmpty()}",
                imageWasWritten = true,
            )
        }
    }

    private fun failProgramming(message: String, imageWasWritten: Boolean) {
        pendingRequest = null
        operationInFlight.set(false)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        programmingState = ProgrammingUiState.Failed(message, imageWasWritten)
        disableReaderMode()
    }

    private fun finishAfterRemoval() {
        if (programmingState != ProgrammingUiState.CompleteWaitingForRemoval) return
        disableReaderMode()
        programmingState = ProgrammingUiState.Success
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

    private fun ProgrammingUiState.isBusy(): Boolean = when (this) {
        ProgrammingUiState.WaitingForTag,
        is ProgrammingUiState.WritingImage,
        ProgrammingUiState.WritingLink,
        ProgrammingUiState.CompleteWaitingForRemoval,
        -> true
        ProgrammingUiState.Idle,
        ProgrammingUiState.Success,
        is ProgrammingUiState.Failed,
        -> false
    }
}

@Composable
private fun RecordsHome(
    shareResult: SpotifyLinkParseResult?,
    manualLinkText: String,
    spotifyPreviewState: SpotifyPreviewUiState,
    showEpaperPreview: Boolean,
    programmingState: ProgrammingUiState,
    onManualLinkChanged: (String) -> Unit,
    onUseManualLink: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onShowOriginal: () -> Unit,
    onShowEpaperPreview: () -> Unit,
    onStartProgramming: (SpotifyContentLink, Bitmap) -> Unit,
    onCancelWaiting: () -> Unit,
    onFinishAfterRemoval: () -> Unit,
) {
    val link = (shareResult as? SpotifyLinkParseResult.Supported)?.link
    val epaperBitmap = (spotifyPreviewState as? SpotifyPreviewUiState.Success)
        ?.takeIf { it.link == link }
        ?.epaperPreview
    val busy = programmingState.isBusyForUi()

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

            SpotifyLinkCard(
                result = shareResult,
                manualLinkText = manualLinkText,
                previewState = spotifyPreviewState,
                showEpaperPreview = showEpaperPreview,
                enabled = !busy,
                onManualLinkChanged = onManualLinkChanged,
                onUseManualLink = onUseManualLink,
                onPasteFromClipboard = onPasteFromClipboard,
                onShowOriginal = onShowOriginal,
                onShowEpaperPreview = onShowEpaperPreview,
            )

            ProgrammingCard(
                state = programmingState,
                ready = link != null && epaperBitmap != null,
                onStart = {
                    if (link != null && epaperBitmap != null) {
                        onStartProgramming(link, epaperBitmap)
                    }
                },
                onCancelWaiting = onCancelWaiting,
                onFinishAfterRemoval = onFinishAfterRemoval,
            )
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
            -> RecordPlaceholder()
        }
    }
}

@Composable
private fun RecordPlaceholder() {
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

@Composable
private fun SpotifyLinkCard(
    result: SpotifyLinkParseResult?,
    manualLinkText: String,
    previewState: SpotifyPreviewUiState,
    showEpaperPreview: Boolean,
    enabled: Boolean,
    onManualLinkChanged: (String) -> Unit,
    onUseManualLink: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onShowOriginal: () -> Unit,
    onShowEpaperPreview: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Choose Spotify music", style = MaterialTheme.typography.titleLarge)
            Text("Paste an album or playlist link, or share it directly from Spotify.")
            OutlinedTextField(
                value = manualLinkText,
                onValueChange = onManualLinkChanged,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Album or playlist link") },
                placeholder = { Text("https://open.spotify.com/album/…") },
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPasteFromClipboard, enabled = enabled) {
                    Text("Paste")
                }
                Button(
                    onClick = onUseManualLink,
                    enabled = enabled && manualLinkText.isNotBlank(),
                ) {
                    Text("Use link")
                }
            }

            when (result) {
                null -> Text("Or choose rEcords from Spotify's Share menu.")
                SpotifyLinkParseResult.NoSupportedLink -> Text(
                    "Use a Spotify album or playlist link.",
                    color = MaterialTheme.colorScheme.error,
                )
                is SpotifyLinkParseResult.ShortLink -> Text(
                    "This Spotify short link cannot be resolved yet. Copy its full open.spotify.com link.",
                    color = MaterialTheme.colorScheme.error,
                )
                is SpotifyLinkParseResult.Supported -> {
                    Text(
                        "${result.link.entityType.name.lowercase().replaceFirstChar(Char::uppercase)} ready",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    when (previewState) {
                        SpotifyPreviewUiState.Loading -> Text("Loading cover…")
                        is SpotifyPreviewUiState.Success -> {
                            Text(previewState.preview.title, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onShowOriginal,
                                    enabled = enabled && showEpaperPreview,
                                ) {
                                    Text("Original")
                                }
                                OutlinedButton(
                                    onClick = onShowEpaperPreview,
                                    enabled = enabled && !showEpaperPreview,
                                ) {
                                    Text("E-paper")
                                }
                            }
                        }
                        is SpotifyPreviewUiState.Failed -> Text(
                            "Cover failed: ${previewState.message}",
                            color = MaterialTheme.colorScheme.error,
                        )
                        SpotifyPreviewUiState.Idle -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgrammingCard(
    state: ProgrammingUiState,
    ready: Boolean,
    onStart: () -> Unit,
    onCancelWaiting: () -> Unit,
    onFinishAfterRemoval: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Create your rEcord", style = MaterialTheme.typography.titleLarge)
            when (state) {
                ProgrammingUiState.Idle -> {
                    Text("The cover is written first; the Spotify link is written and verified last.")
                    Button(onClick = onStart, enabled = ready) { Text("Write rEcord") }
                }
                ProgrammingUiState.WaitingForTag -> {
                    Text("Waiting for the e-paper tag", fontWeight = FontWeight.Bold)
                    Text("Move the tag away, then bring it to the upper back of the Pixel.")
                    OutlinedButton(onClick = onCancelWaiting) { Text("Cancel") }
                }
                is ProgrammingUiState.WritingImage -> {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 4.dp)
                    Text(
                        "${state.progress}%",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                    )
                    Text("Writing cover. Keep the phone and tag completely still.")
                }
                ProgrammingUiState.WritingLink -> {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 4.dp)
                    Text("Writing and verifying Spotify link…", fontWeight = FontWeight.Bold)
                    Text("Keep the tag in place for one more moment.")
                }
                ProgrammingUiState.CompleteWaitingForRemoval -> {
                    Text(
                        "rEcord complete",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("Move the tag completely away from the phone, then tap Done.")
                    Button(onClick = onFinishAfterRemoval) { Text("Tag removed — Done") }
                }
                ProgrammingUiState.Success -> {
                    Text(
                        "Ready to play",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("Tap the rEcord with this or another phone to open Spotify.")
                    OutlinedButton(onClick = onStart, enabled = ready) { Text("Write again") }
                }
                is ProgrammingUiState.Failed -> {
                    Text(
                        if (state.imageWasWritten) "Cover written; link needs attention" else "Write failed",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(state.message)
                    Button(onClick = onStart, enabled = ready) { Text("Try again") }
                }
            }
        }
    }
}

private fun ProgrammingUiState.isBusyForUi(): Boolean = when (this) {
    ProgrammingUiState.WaitingForTag,
    is ProgrammingUiState.WritingImage,
    ProgrammingUiState.WritingLink,
    ProgrammingUiState.CompleteWaitingForRemoval,
    -> true
    ProgrammingUiState.Idle,
    ProgrammingUiState.Success,
    is ProgrammingUiState.Failed,
    -> false
}
