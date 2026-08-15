package io.github.nmbr6.records.image

/** Deterministic serpentine Floyd-Steinberg conversion to opaque black/white pixels. */
object MonochromeDither {
    const val BLACK: Int = -0x1000000
    const val WHITE: Int = -0x1

    fun convert(width: Int, height: Int, argbPixels: IntArray): IntArray {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        require(argbPixels.size == width * height) { "Pixel count does not match dimensions" }

        val luminance = FloatArray(argbPixels.size) { index ->
            compositeLuminanceOnWhite(argbPixels[index]).toFloat()
        }
        val output = IntArray(argbPixels.size)

        for (y in 0 until height) {
            val leftToRight = y % 2 == 0
            val xRange = if (leftToRight) 0 until width else (width - 1) downTo 0
            for (x in xRange) {
                val index = y * width + x
                val newValue = if (luminance[index] >= 128f) 255f else 0f
                output[index] = if (newValue == 0f) BLACK else WHITE
                val error = luminance[index] - newValue

                if (leftToRight) {
                    addError(luminance, width, height, x + 1, y, error * 7f / 16f)
                    addError(luminance, width, height, x - 1, y + 1, error * 3f / 16f)
                    addError(luminance, width, height, x, y + 1, error * 5f / 16f)
                    addError(luminance, width, height, x + 1, y + 1, error / 16f)
                } else {
                    addError(luminance, width, height, x - 1, y, error * 7f / 16f)
                    addError(luminance, width, height, x + 1, y + 1, error * 3f / 16f)
                    addError(luminance, width, height, x, y + 1, error * 5f / 16f)
                    addError(luminance, width, height, x - 1, y + 1, error / 16f)
                }
            }
        }

        return output
    }

    private fun addError(
        luminance: FloatArray,
        width: Int,
        height: Int,
        x: Int,
        y: Int,
        error: Float,
    ) {
        if (x in 0 until width && y in 0 until height) {
            val index = y * width + x
            luminance[index] += error
        }
    }

    private fun compositeLuminanceOnWhite(argb: Int): Int {
        val alpha = argb ushr 24 and 0xFF
        val red = compositeChannel(argb ushr 16 and 0xFF, alpha)
        val green = compositeChannel(argb ushr 8 and 0xFF, alpha)
        val blue = compositeChannel(argb and 0xFF, alpha)
        return (299 * red + 587 * green + 114 * blue + 500) / 1000
    }

    private fun compositeChannel(channel: Int, alpha: Int): Int =
        (channel * alpha + 255 * (255 - alpha) + 127) / 255
}
