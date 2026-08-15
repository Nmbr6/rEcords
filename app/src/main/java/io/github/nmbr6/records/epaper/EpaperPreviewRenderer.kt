package io.github.nmbr6.records.epaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import io.github.nmbr6.records.image.MonochromeDither
import kotlin.math.roundToInt

object EpaperPreviewRenderer {
    const val OUTPUT_SIZE_PX = 200

    fun renderMonochrome(source: Bitmap): Bitmap {
        require(source.width > 0 && source.height > 0) { "Cover image is empty" }

        val scale = minOf(
            OUTPUT_SIZE_PX.toFloat() / source.width,
            OUTPUT_SIZE_PX.toFloat() / source.height,
        )
        val scaledWidth = (source.width * scale).roundToInt().coerceAtLeast(1)
        val scaledHeight = (source.height * scale).roundToInt().coerceAtLeast(1)
        val destinationLeft = (OUTPUT_SIZE_PX - scaledWidth) / 2
        val destinationTop = (OUTPUT_SIZE_PX - scaledHeight) / 2

        val fitted = Bitmap.createBitmap(OUTPUT_SIZE_PX, OUTPUT_SIZE_PX, Bitmap.Config.ARGB_8888)
        Canvas(fitted).apply {
            drawColor(Color.WHITE)
            drawBitmap(
                source,
                null,
                Rect(
                    destinationLeft,
                    destinationTop,
                    destinationLeft + scaledWidth,
                    destinationTop + scaledHeight,
                ),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
        }

        val sourcePixels = IntArray(OUTPUT_SIZE_PX * OUTPUT_SIZE_PX)
        fitted.getPixels(
            sourcePixels,
            0,
            OUTPUT_SIZE_PX,
            0,
            0,
            OUTPUT_SIZE_PX,
            OUTPUT_SIZE_PX,
        )
        val outputPixels = MonochromeDither.convert(
            OUTPUT_SIZE_PX,
            OUTPUT_SIZE_PX,
            sourcePixels,
        )
        fitted.setPixels(
            outputPixels,
            0,
            OUTPUT_SIZE_PX,
            0,
            0,
            OUTPUT_SIZE_PX,
            OUTPUT_SIZE_PX,
        )
        return fitted
    }
}
