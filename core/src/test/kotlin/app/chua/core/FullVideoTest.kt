package app.chua.core
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Vídeo inteiro, com o aro marcado num quadro e a câmera girando. Linha: arquivo larg alt quadroDaMarca aroX aroY aroLarg esperado */
class FullVideoTest {
    @Test fun full() {
        val dir = System.getenv("CHUA_FULL").orEmpty(); assumeTrue(dir.isNotEmpty())
        val verbose = !System.getenv("CHUA_LOG").isNullOrEmpty()
        for (skip in System.getenv("CHUA_FPS")?.split(",")?.map { it.toFloat() } ?: listOf(30f, 20f, 15f, 12f)) for (l in File(dir, "taps.txt").readLines().filter { it.isNotBlank() }) {
            val c = l.split(" "); val w = c[1].toInt(); val h = c[2].toInt(); val src = FilmedTest.load(dir, c[0], w, h)
            val mark = c[3].toInt().takeIf { System.getenv("CHUA_INICIO") == "1" }
            val e = ShotEngine(Hoop(c[4].toFloat(), c[5].toFloat(), c[6].toFloat()), mark?.let { Frame(w, h, src[it][0], src[it][1], src[it][2], 0) }) { if (verbose) println("   $it") }
            var got = ""; var found = 0; var ns = 0L; var n = 0; var longest = 0; var k = if (mark != null) 0f else c[3].toInt().toFloat(); val track = StringBuilder()
            while (k < src.size) { val i = k.toInt(); val p = src[i]; val t = System.nanoTime()
                val st = e.process(Frame(w, h, p[0], p[1], p[2], i * 1000L / 30)); ns += System.nanoTime() - t; if (st.hoopSeen) found++; longest = maxOf(longest, st.trail.size)
                if (verbose) println("  q$i aro %.1f,%.1f %.1f %b bola=${st.ball?.let { "%.0f,%.0f".format(it.x, it.y) }} rastro=${st.trail.size} voo=${st.inFlight}".format(st.hoop.cx, st.hoop.cy, st.hoop.w, st.hoopSeen))
                st.finished?.let { got += "${if (it.result == ShotResult.MAKE) "A" else "E"}@%.1fs(arco ${it.arc.size}, %.0f%%) ".format(i / 30f, 100f * (it.arc.last().tMs - it.arc.first().tMs) / (it.endMs - it.startMs)) }; n++; k += 30f / skip }
            println("@@ %2.0f q/s %-8s esperado=%-3s obtido=%-40s rastro=%d %.1f ms/q aro visto %d%%".format(skip, c[0], c[7], got, longest, ns / 1e6 / n, 100 * found / n))
        }
    }
}
