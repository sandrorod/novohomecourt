package app.chua.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File
import kotlin.math.*
import kotlin.random.Random

/** Os mesmos vídeos reais, mas como se um celular na mão filmasse a tela onde eles tocam. */
class FilmedTest {
    class Defect(val name: String, val fps: Float = 30f, val blend: Boolean = false, val shake: Float = 0f, val scale: Float = 1f, val noise: Int = 0, val flicker: Float = 0f, val aim: Float = 0f, val roll: Float = 0f)

    companion object {
        fun load(dir: String, name: String, w: Int, h: Int): List<Array<ByteArray>> = buildList {
            DataInputStream(File(dir, name).inputStream().buffered(1 shl 20)).use { s -> while (true) { val p = Array(3) { ByteArray(w * h) }; try { p.forEach { s.readFully(it) } } catch (_: java.io.EOFException) { break }; add(p) } }
        }
        fun film(src: List<Array<ByteArray>>, w: Int, h: Int, srcFps: Float, d: Defect, hoop: Hoop, seed: Int, sink: (Frame, Hoop) -> Unit) {
            val r = Random(seed); val ph = List(6) { r.nextDouble(0.0, 6.28) }; val lag = r.nextDouble(0.0, 0.03)
            val n = (src.size / srcFps * d.fps).toInt() - 2
            for (k in 0 until n) {
                val t = k / d.fps.toDouble()
                val pos = (t + lag) * srcFps; val i0 = pos.toInt().coerceIn(0, src.size - 1); val i1 = (i0 + 1).coerceAtMost(src.size - 1)
                // Exposição de ~1/60 s: perto da troca de quadro a câmera pega os dois misturados.
                val mix = if (d.blend) ((pos - i0 - .5) * 2).coerceIn(0.0, 1.0).toFloat() else 0f
                val sx = d.shake * (sin(2 * PI * .7 * t + ph[0]) + .5 * sin(2 * PI * 2.3 * t + ph[1]) + .22 * sin(2 * PI * 7.1 * t + ph[2]))
                val sy = d.shake * (sin(2 * PI * .9 * t + ph[3]) + .5 * sin(2 * PI * 2.9 * t + ph[4]) + .22 * sin(2 * PI * 8.3 * t + ph[5]))
                val ang = d.roll * sin(2 * PI * .5 * t + ph[2]); val ca = cos(ang); val sa = sin(ang)
                val z = d.scale * (1 + d.roll * .6 * sin(2 * PI * .4 * t + ph[1]))
                val gain = 1 + d.flicker * sin(2 * PI * 9.7 * t)
                val out = Array(3) { ByteArray(w * h) }
                for (c in 0..2) { val a = src[i0][c]; val b = src[i1][c]; val o = out[c]
                    for (y in 0 until h) for (x in 0 until w) {
                        val px = x - w / 2 - sx; val py = y - h / 2 - sy
                        val u = (px * ca + py * sa) / z + w / 2; val v = (-px * sa + py * ca) / z + h / 2
                        val xi = floor(u).toInt(); val yi = floor(v).toInt()
                        var q = if (c == 0) 18f else 128f
                        if (xi in 0 until w - 1 && yi in 0 until h - 1) { val fx = (u - xi).toFloat(); val fy = (v - yi).toFloat(); val j = yi * w + xi
                            fun g(m: ByteArray) = ((m[j].toInt() and 255) * (1 - fx) + (m[j + 1].toInt() and 255) * fx) * (1 - fy) + ((m[j + w].toInt() and 255) * (1 - fx) + (m[j + w + 1].toInt() and 255) * fx) * fy
                            q = if (mix == 0f) g(a) else if (mix == 1f) g(b) else g(a) * (1 - mix) + g(b) * mix }
                        if (c == 0) q = (q * gain).toFloat() + if (d.noise > 0) r.nextInt(-d.noise, d.noise + 1) else 0
                        o[y * w + x] = q.toInt().coerceIn(0, 255).toByte()
                    } }
                val hx = hoop.cx - w / 2; val hy = hoop.cy - h / 2
                val e = d.aim * hoop.w * d.scale
                sink(Frame(w, h, out[0], out[1], out[2], (t * 1000).toLong()), Hoop((z * (hx * ca - hy * sa) + w / 2 + sx).toFloat() + e * .7f, (z * (hx * sa + hy * ca) + h / 2 + sy).toFloat() - e * .7f, hoop.w * d.scale * (1 + d.aim * .5f)))
            }
        }
    }

    @Test fun filmed() {
        val dir = System.getProperty("chua.videos").orEmpty(); assumeTrue(dir.isNotEmpty() && File(dir, "casos.txt").exists())
        val all = listOf(Defect("quadros repetidos", fps = 29.4f, blend = true), Defect("mao", shake = 3f), Defect("giro/zoom", roll = .012f), Defect("menor .7", scale = .7f), Defect("cintila forte", flicker = .1f, noise = 6), Defect("mira torta", aim = .15f), Defect("tudo leve", 29.4f, true, 1.5f, .8f, 4, .03f, .1f, .005f), Defect("tudo", 29.4f, true, 3f, .7f, 5, .05f, .2f, .01f))
        val cases = File(dir, "casos.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split(" ") }
        val only = System.getenv("CHUA_SO").takeIf { !it.isNullOrEmpty() }
        for (d in all) { if (only != null && d.name != only) continue
            val res = cases.map { c -> val w = c[1].toInt(); val h = c[2].toInt(); val src = load(dir, c[0], w, h)
                (1..2).joinToString("/") { seed -> var e: ShotEngine? = null; var got = ""; var drift = 0f
                    film(src, w, h, c[3].toFloat(), d, Hoop(c[4].toFloat(), c[5].toFloat(), c[6].toFloat()), seed) { f, hp -> val en = e ?: ShotEngine(hp) { if (only != null) println("   $it") }.also { e = it }
                        val st = en.process(f); st.finished?.let { got += if (it.result == ShotResult.MAKE) "A" else "E" }; drift = hypot(st.hoop.cx - hp.cx, st.hoop.cy - hp.cy) / hp.w }
                    "${got.ifEmpty { "-" }}(%.1f)".format(drift) } }
            println("@@ %-18s %s".format(d.name, res.joinToString("  ")))
        }
    }
}
