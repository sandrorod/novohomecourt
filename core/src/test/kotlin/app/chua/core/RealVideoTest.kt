package app.chua.core

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File

/**
 * Roda o motor em vídeos reais com resultado conhecido.
 * CHUA_VIDEOS aponta para uma pasta com `casos.txt`: arquivo larg alt fps aroX aroY aroLarg esperado
 * e os quadros em yuv444p cru.
 */
class RealVideoTest {
    @Test fun videos() {
        val dir = System.getProperty("chua.videos").orEmpty()
        assumeTrue("sem vídeos", dir.isNotEmpty() && File(dir, "casos.txt").exists())
        var bad = 0
        for (line in File(dir, "casos.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }) {
            val c = line.split(" "); val w = c[1].toInt(); val h = c[2].toInt(); val fps = c[3].toFloat()
            println("== ${c[0]} esperado=${c[7]}")
            val e = ShotEngine(Hoop(c[4].toFloat(), c[5].toFloat(), c[6].toFloat())) { println("   $it") }
            var got = ""; var n = 0; var spent = 0L; var hoop: Hoop? = null
            DataInputStream(File(dir, c[0]).inputStream().buffered(1 shl 20)).use { s ->
                while (true) {
                    val p = Array(3) { ByteArray(w * h) }
                    try { p.forEach { s.readFully(it) } } catch (_: java.io.EOFException) { break }
                    val t0 = System.nanoTime()
                    val st = e.process(Frame(w, h, p[0], p[1], p[2], (n * 1000 / fps).toLong()))
                    spent += System.nanoTime() - t0; hoop = st.hoop
                    st.finished?.let { got += if (it.result == ShotResult.MAKE) "A" else "E"; println("   >>> ${it.result} ${it.startMs}-${it.endMs} pts=${it.arc.size} solta=${it.releaseAngle} entra=${it.entryAngle} alto=${it.peakAboveRimM}") }
                    n++
                }
            }
            println("   resultado=$got quadros=$n ${spent / 1000000.0 / n} ms/quadro aro final=$hoop")
            if (got != c[7]) bad++
        }
        assertEquals("vídeos com resultado errado", 0, bad)
    }
}
