package io.github.nmbr6.records.epaper

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build

object SelectedImageDecoder {
    fun decode(contentResolver: ContentResolver, uri: Uri): Bitmap =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri).use { input ->
                checkNotNull(input) { "Could not open the selected image" }
                BitmapFactory.decodeStream(input, null, bounds)
            }
            check(bounds.outWidth > 0 && bounds.outHeight > 0) {
                "The selected file is not a readable image"
            }

            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            contentResolver.openInputStream(uri).use { input ->
                checkNotNull(input) { "Could not reopen the selected image" }
                checkNotNull(BitmapFactory.decodeStream(input, null, options)) {
                    "The selected file is not a readable image"
                }
            }
        }

    private fun sampleSize(width: Int, height: Int): Int {
        check(width > 0 && height > 0) { "The selected image has no dimensions" }
        var sampleSize = 1
        while (maxOf(width, height) / sampleSize > MAX_DECODED_EDGE_PX) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private const val MAX_DECODED_EDGE_PX = 2_048
}
