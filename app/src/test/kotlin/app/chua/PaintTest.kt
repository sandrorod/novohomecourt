package app.chua

import org.junit.Assert.*
import org.junit.Test

class PaintTest {
    @Test fun `cor criada fica legivel e as prontas nao mudam`() {
        assertEquals(Paints.size, PaintNames.size); assertEquals(Courts, Paints.take(Courts.size))
        for (c in Paints) { val rgb = (Math.round(c.red * 255) shl 16) or (Math.round(c.green * 255) shl 8) or Math.round(c.blue * 255); assertEquals("%06X".format(rgb), "%06X".format(readable(rgb))) }
        for (rgb in listOf(0xFFFFFF, 0xFFFF00, 0x00FF00, 0xC6FF3D, 0xFF6A1A, 0)) { val c = readable(rgb); assertEquals(c, readable(c)); assertTrue(c in 0..0xFFFFFF) }
        assertEquals(0, readable(0)); assertTrue(readable(0xFFFFFF) < 0x808080)
        assertNotNull(paintOf(MADE or 0x123456)); assertNull(paintOf(99)); assertNull(paintOf(1 shl 25)); assertNull(paintOf(-1)); assertNull(paintOf(null))
    }
}
