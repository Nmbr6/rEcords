package io.github.nmbr6.records.epaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import io.github.nmbr6.records.image.MonochromeDither

object EpaperPreviewRenderer {
    const val OUTPUT_SIZE_PX = 200

    fun renderMonochrome(source: Bitmap): Bitmap {
        require(source.width > 0 && source.height > 0) { "Cover image is empty" }

        val cropSize = minOf(source.width, source.height)
        val sourceLeft = (source.width - cropSize) / 2
        val sourceTop = (source.height - cropSize) / 2

        val cropped = Bitmap.createBitmap(OUTPUT_SIZE_PX, OUTPUT_SIZE_PX, Bitmap.Config.ARGB_8888)
        Canvas(cropped).apply {
            drawColor(Color.WHITE)
            drawBitmap(
                source,
                Rect(sourceLeft, sourceTop, sourceLeft + cropSize, sourceTop + cropSize),
                Rect(0, 0, OUTPUT_SIZE_PX, OUTPUT_SIZE_PX),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
        }

        val sourcePixels = IntArray(OUTPUT_SIZE_PX * OUTPUT_SIZE_PX)
        cropped.getPixels(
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
        cropped.setPixels(
            outputPixels,
            0,
            OUTPUT_SIZE_PX,
            0,
            0,
            OUTPUT_SIZE_PX,
            OUTPUT_SIZE_PX,
        )
        return cropped
    }
}
