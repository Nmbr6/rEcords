package io.github.nmbr6.records.epaper

import android.graphics.Bitmap
import android.graphics.Color
import android.nfc.Tag
import android.nfc.tech.NfcA
import android.os.Handler
import android.os.Looper
import java.lang.reflect.InvocationTargetException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads Waveshare's optional local JAR at runtime, keeping vendor symbols out of
 * the rest of the application and allowing normal source builds without it.
 */
class ReflectiveWaveshareEpaperWriter : EpaperDisplayWriter {
    override suspend fun write(
        tag: Tag,
        bitmap: Bitmap,
        profile: EpaperProfile,
        onProgress: (Int) -> Unit,
    ): EpaperWriteResult = withContext(Dispatchers.IO) {
        val tagIdText = tag.id.toPrintableAsciiOrNull()
        if (tagIdText !in profile.knownUidTexts) {
            return@withContext EpaperWriteResult.Failure(
                "This is not a verified ${profile.name} tag; nothing was written.",
            )
        }
        if (bitmap.width != profile.widthPx || bitmap.height != profile.heightPx) {
            return@withContext EpaperWriteResult.Failure(
                "Image must be ${profile.widthPx} × ${profile.heightPx} pixels.",
            )
        }
        if (!bitmap.containsOnlyBlackAndWhite()) {
            return@withContext EpaperWriteResult.Failure(
                "Image contains colors outside the black-and-white test palette.",
            )
        }

        val sdkClass = try {
            Class.forName(SDK_CLASS_NAME)
        } catch (_: ClassNotFoundException) {
            return@withContext EpaperWriteResult.VendorSdkNotInstalled
        }
        val nfcA = NfcA.get(tag)
            ?: return@withContext EpaperWriteResult.Failure("Tag does not expose NFC-A.")
        val mainHandler = Handler(Looper.getMainLooper())
        val pollingDone = AtomicBoolean(false)
        var pollingThread: Thread? = null

        try {
            val sdk = sdkClass.getDeclaredConstructor().newInstance()
            val connectMethod = sdkClass.getMethod("a", NfcA::class.java)
            val progressMethod = sdkClass.getMethod("a")
            val sendMethod = sdkClass.getMethod(
                "a",
                Int::class.javaPrimitiveType,
                Bitmap::class.java,
            )

            val connectionResult = connectMethod.invoke(sdk, nfcA) as Int
            if (connectionResult != 1) {
                return@withContext EpaperWriteResult.Failure("Failed to connect to the display.")
            }
            nfcA.timeout = TRANSCEIVE_TIMEOUT_MS

            pollingThread = thread(name = "waveshare-progress", isDaemon = true) {
                var lastProgress = -1
                while (!pollingDone.get()) {
                    val progress = runCatching { progressMethod.invoke(sdk) as Int }.getOrNull()
                    if (progress != null && progress in 0..100 && progress != lastProgress) {
                        lastProgress = progress
                        mainHandler.post { onProgress(progress) }
                    }
                    Thread.sleep(PROGRESS_INTERVAL_MS)
                }
            }

            when (val result = sendMethod.invoke(sdk, profile.vendorSdkType, bitmap) as Int) {
                1 -> {
                    mainHandler.post { onProgress(100) }
                    EpaperWriteResult.Success
                }
                2 -> EpaperWriteResult.Failure("Waveshare SDK rejected the image resolution.")
                else -> EpaperWriteResult.Failure("Waveshare SDK returned failure code $result.")
            }
        } catch (error: Exception) {
            val cause = (error as? InvocationTargetException)?.targetException ?: error
            EpaperWriteResult.Failure(
                message = cause.message ?: cause::class.java.simpleName,
                cause = cause,
            )
        } finally {
            pollingDone.set(true)
            pollingThread?.join(PROGRESS_THREAD_JOIN_MS)
            runCatching { nfcA.close() }
        }
    }

    private fun Bitmap.containsOnlyBlackAndWhite(): Boolean {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.all { it == Color.BLACK || it == Color.WHITE }
    }

    private fun ByteArray.toPrintableAsciiOrNull(): String? {
        if (isEmpty() || any { (it.toInt() and 0xFF) !in 0x20..0x7E }) return null
        return String(this, StandardCharsets.US_ASCII)
    }

    private companion object {
        const val SDK_CLASS_NAME = "waveshare.feng.nfctag.activity.a"
        const val TRANSCEIVE_TIMEOUT_MS = 1_200
        const val PROGRESS_INTERVAL_MS = 50L
        const val PROGRESS_THREAD_JOIN_MS = 500L
    }
}
