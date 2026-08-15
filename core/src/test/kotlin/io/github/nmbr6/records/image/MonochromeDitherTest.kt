package io.github.nmbr6.records.image

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MonochromeDitherTest {
    @Test
    fun `preserves opaque black and white`() {
        val input = intArrayOf(
            MonochromeDither.BLACK,
            MonochromeDither.WHITE,
            MonochromeDither.WHITE,
            MonochromeDither.BLACK,
        )

        assertContentEquals(input, MonochromeDither.convert(2, 2, input))
    }

    @Test
    fun `composites transparent pixels onto white`() {
        val transparentBlack = 0x00000000

        assertEquals(
            MonochromeDither.WHITE,
            MonochromeDither.convert(1, 1, intArrayOf(transparentBlack)).single(),
        )
    }

    @Test
    fun `mid gray produces both display colors`() {
        val gray = 0xFF808080.toInt()
        val output = MonochromeDither.convert(8, 8, IntArray(64) { gray })

        assertTrue(output.contains(MonochromeDither.BLACK))
        assertTrue(output.contains(MonochromeDither.WHITE))
        assertTrue(output.all { it == MonochromeDither.BLACK || it == MonochromeDither.WHITE })
    }

    @Test
    fun `conversion is deterministic`() {
        val input = IntArray(35) { index -> 0xFF000000.toInt() or (index * 7 shl 16) }

        assertContentEquals(
            MonochromeDither.convert(7, 5, input),
            MonochromeDither.convert(7, 5, input),
        )
    }

    @Test
    fun `rejects a mismatched pixel count`() {
        assertFailsWith<IllegalArgumentException> {
            MonochromeDither.convert(2, 2, IntArray(3))
        }
    }
}
