package family.care

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutIconSizerTest {
    @Test fun fullBleedIconKeepsAllFourEdges() {
        val pixels = IntArray(16) { 0xffffffff.toInt() }
        assertEquals(IconBounds(0, 0, 4, 4), visibleIconBounds(pixels, 4))
    }

    @Test fun paddedIconUsesOnlyTheVisibleSquare() {
        val pixels = IntArray(413 * 413)
        for (y in 36 until 377) pixels.fill(0xff000000.toInt(), y * 413 + 36, y * 413 + 377)
        assertEquals(IconBounds(36, 36, 377, 377), visibleIconBounds(pixels, 413))
    }

    @Test fun offCenterIconIgnoresShadowsAndKeepsItsAspectRatio() {
        val pixels = IntArray(36) { 0x22000000 }
        pixels[1 * 6 + 2] = 0xff00ff00.toInt()
        pixels[2 * 6 + 5] = 0x80ffffff.toInt()
        assertEquals(IconBounds(2, 1, 6, 3), visibleIconBounds(pixels, 6))
    }

    @Test fun transparentIconDoesNotProduceAnEmptyCrop() {
        assertNull(visibleIconBounds(IntArray(16), 4))
    }
}
