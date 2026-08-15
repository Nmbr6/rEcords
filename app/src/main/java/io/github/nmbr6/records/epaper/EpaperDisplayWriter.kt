package io.github.nmbr6.records.epaper

import android.graphics.Bitmap
import android.nfc.Tag

enum class DisplayColor {
    BLACK,
    WHITE,
    RED,
}

data class EpaperProfile(
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val colors: Set<DisplayColor>,
    val vendorSdkType: Int,
    val knownUidTexts: Set<String>,
)

object Waveshare154BProfile {
    /**
     * BB and BW identify black/white cases; Waveshare lists both as a 200x200
     * red/black/white display. SDK type 8 and FSTN10m come from the linked
     * DevPika fork. FSTN11m was read from the user's physical white-case tag.
     */
    val value = EpaperProfile(
        name = "Waveshare 1.54-inch B",
        widthPx = 200,
        heightPx = 200,
        colors = setOf(DisplayColor.BLACK, DisplayColor.WHITE, DisplayColor.RED),
        vendorSdkType = 8,
        knownUidTexts = setOf("FSTN10m", "FSTN11m"),
    )
}

sealed interface EpaperWriteResult {
    data object Success : EpaperWriteResult
    data object VendorSdkNotInstalled : EpaperWriteResult
    data class Failure(val message: String, val cause: Throwable? = null) : EpaperWriteResult
}

interface EpaperDisplayWriter {
    suspend fun write(
        tag: Tag,
        bitmap: Bitmap,
        profile: EpaperProfile,
        onProgress: (Int) -> Unit,
    ): EpaperWriteResult
}

/** Keeps the app buildable until the Waveshare JAR license and hardware path are verified. */
class UnconfiguredEpaperDisplayWriter : EpaperDisplayWriter {
    override suspend fun write(
        tag: Tag,
        bitmap: Bitmap,
        profile: EpaperProfile,
        onProgress: (Int) -> Unit,
    ): EpaperWriteResult = EpaperWriteResult.VendorSdkNotInstalled
}
