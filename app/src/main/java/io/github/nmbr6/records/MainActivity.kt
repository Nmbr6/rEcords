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
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.TextButton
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
import io.github.nmbr6.records.epaper.SelectedImageDecoder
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
        val sourceImage: Bitmap,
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
    private var imageSelectionInProgress by mutableStateOf(false)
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
    private val chooseImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) selectCustomImage(uri)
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
                    imageSelectionInProgress = imageSelectionInProgress,
                    programmingState = programmingState,
                    onManualLinkChanged = { manualLinkText = it },
                    onUseManualLink = ::useManualLink,
                    onPasteFromClipboard = ::pasteFromClipboard,
                    onShowOriginal = { showEpaperPreview = false },
                    onShowEpaperPreview = { showEpaperPreview = true },
                    onChooseImage = { chooseImageLauncher.launch("image/*") },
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
        imageSelectionInProgress = false
        showEpaperPreview = true
        when (parsed) {
            is SpotifyLinkParseResult.Supported -> loadSpotifyPreview(parsed.link)
            is SpotifyLinkParseResult.ShortLink -> resolveSpotifyPreview(parsed)
            SpotifyLinkParseResult.NoSupportedLink -> {
                spotifyPreviewState = SpotifyPreviewUiState.Idle
            }
        }
    }

    private fun resolveSpotifyPreview(shortLink: SpotifyLinkParseResult.ShortLink) {
        spotifyPreviewState = SpotifyPreviewUiState.Loading
        previewJob = lifecycleScope.launch {
            try {
                val (resolved, epaperPreview) = withContext(Dispatchers.IO) {
                    val loaded = spotifyOEmbedClient.resolvePreview(shortLink.url)
                    loaded to EpaperPreviewRenderer.renderMonochrome(loaded.preview.thumbnail)
                }
                val currentShortLink = shareResult as? SpotifyLinkParseResult.ShortLink
                if (currentShortLink?.url != shortLink.url) return@launch

                shareResult = SpotifyLinkParseResult.Supported(resolved.link)
                manualLinkText = resolved.link.canonicalUrl
                spotifyPreviewState = SpotifyPreviewUiState.Success(
                    link = resolved.link,
                    preview = resolved.preview,
                    sourceImage = resolved.preview.thumbnail,
                    epaperPreview = epaperPreview,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if ((shareResult as? SpotifyLinkParseResult.ShortLink)?.url == shortLink.url) {
                    spotifyPreviewState = SpotifyPreviewUiState.Failed(
                        error.message ?: "Could not resolve this Spotify link",
                    )
                }
            }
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
                spotifyPreviewState = SpotifyPreviewUiState.Success(
                    link = link,
                    preview = preview,
                    sourceImage = preview.thumbnail,
                    epaperPreview = epaperPreview,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                spotifyPreviewState = SpotifyPreviewUiState.Failed(
                    error.message ?: "Could not load Spotify cover",
                )
            }
        }
    }

    private fun selectCustomImage(uri: android.net.Uri) {
        if (programmingState.isBusy()) return
        val selectedFor = spotifyPreviewState as? SpotifyPreviewUiState.Success ?: return
        previewJob?.cancel()
        imageSelectionInProgress = true
        previewJob = lifecycleScope.launch {
            try {
                val (sourceImage, epaperPreview) = withContext(Dispatchers.IO) {
                    val decoded = SelectedImageDecoder.decode(contentResolver, uri)
                    decoded to EpaperPreviewRenderer.renderMonochrome(decoded)
                }
                val current = spotifyPreviewState as? SpotifyPreviewUiState.Success
                if (current?.link == selectedFor.link) {
                    spotifyPreviewState = current.copy(
                        sourceImage = sourceImage,
                        epaperPreview = epaperPreview,
                    )
                    showEpaperPreview = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    error.message ?: "Could not open that image",
                    Toast.LENGTH_LONG,
                ).show()
            } finally {
                imageSelectionInProgress = false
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
    imageSelectionInProgress: Boolean,
    programmingState: ProgrammingUiState,
    onManualLinkChanged: (String) -> Unit,
    onUseManualLink: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onShowOriginal: () -> Unit,
    onShowEpaperPreview: () -> Unit,
    onChooseImage: () -> Unit,
    onStartProgramming: (SpotifyContentLink, Bitmap) -> Unit,
    onCancelWaiting: () -> Unit,
    onFinishAfterRemoval: () -> Unit,
) {
    val link = (shareResult as? SpotifyLinkParseResult.Supported)?.link
    val epaperBitmap = (spotifyPreviewState as? SpotifyPreviewUiState.Success)
        ?.takeIf { it.link == link }
        ?.takeUnless { imageSelectionInProgress }
        ?.epaperPreview
    val busy = programmingState.isBusyForUi() || imageSelectionInProgress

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
                imageSelectionInProgress = imageSelectionInProgress,
                enabled = !busy,
                onManualLinkChanged = onManualLinkChanged,
                onUseManualLink = onUseManualLink,
                onPasteFromClipboard = onPasteFromClipboard,
                onShowOriginal = onShowOriginal,
                onShowEpaperPreview = onShowEpaperPreview,
                onChooseImage = onChooseImage,
            )

            ProgrammingAction(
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
                    if (showEpaperPreview) state.epaperPreview else state.sourceImage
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
    imageSelectionInProgress: Boolean,
    enabled: Boolean,
    onManualLinkChanged: (String) -> Unit,
    onUseManualLink: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onShowOriginal: () -> Unit,
    onShowEpaperPreview: () -> Unit,
    onChooseImage: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = manualLinkText,
                onValueChange = onManualLinkChanged,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Paste link from Spotify") },
                placeholder = { Text("https://open.spotify.com/album/…") },
                trailingIcon = {
                    TextButton(onClick = onPasteFromClipboard, enabled = enabled) {
                        Text("Paste")
                    }
                },
                singleLine = true,
            )
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Button(
                    onClick = onUseManualLink,
                    enabled = enabled && manualLinkText.isNotBlank(),
                ) {
                    Text("Use link")
                }
            }

            when (result) {
                null -> Unit
                SpotifyLinkParseResult.NoSupportedLink -> Text(
                    "Use a Spotify album or playlist link.",
                    color = MaterialTheme.colorScheme.error,
                )
                is SpotifyLinkParseResult.ShortLink -> when (previewState) {
                    SpotifyPreviewUiState.Loading -> Text("Opening Spotify link…")
                    is SpotifyPreviewUiState.Failed -> Text(
                        previewState.message,
                        color = MaterialTheme.colorScheme.error,
                    )
                    SpotifyPreviewUiState.Idle,
                    is SpotifyPreviewUiState.Success,
                    -> Unit
                }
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onShowOriginal,
                                    enabled = enabled && showEpaperPreview,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Original", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onShowEpaperPreview,
                                    enabled = enabled && !showEpaperPreview,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("E-paper", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onChooseImage,
                                    enabled = enabled,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Choose", maxLines = 1)
                                }
                            }
                            if (imageSelectionInProgress) Text("Preparing image…")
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
private fun ProgrammingAction(
    state: ProgrammingUiState,
    ready: Boolean,
    onStart: () -> Unit,
    onCancelWaiting: () -> Unit,
    onFinishAfterRemoval: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            ProgrammingUiState.Idle -> Button(
                onClick = onStart,
                enabled = ready,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Create your rEcord")
            }
            ProgrammingUiState.WaitingForTag -> {
                Text("Bring the e-paper tag to the back of your phone.")
                OutlinedButton(
                    onClick = onCancelWaiting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel")
                }
            }
            is ProgrammingUiState.WritingImage -> {
                CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 4.dp)
                Text(
                    "Writing cover — ${state.progress}%",
                    fontWeight = FontWeight.Bold,
                )
                Text("Keep the phone and tag completely still.")
            }
            ProgrammingUiState.WritingLink -> {
                CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 4.dp)
                Text("Saving Spotify link…", fontWeight = FontWeight.Bold)
                Text("Keep the tag in place for one more moment.")
            }
            ProgrammingUiState.CompleteWaitingForRemoval -> {
                Text(
                    "rEcord complete",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text("Move the tag away from the phone before finishing.")
                Button(
                    onClick = onFinishAfterRemoval,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Tag removed — Done")
                }
            }
            ProgrammingUiState.Success -> {
                Text(
                    "Ready to play",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text("Tap the rEcord with any phone to open Spotify.")
                OutlinedButton(
                    onClick = onStart,
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Create another rEcord")
                }
            }
            is ProgrammingUiState.Failed -> {
                Text(
                    if (state.imageWasWritten) "Cover written; link needs attention" else "Write failed",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                )
                Text(state.message)
                Button(
                    onClick = onStart,
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Try again")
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
