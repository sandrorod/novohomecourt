package app.chua.core

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MotionTest {
    /** Corpo de lado: [arm] é o ângulo do braço (0 pendurado, 90 na horizontal, 180 para cima) e [elbow], o do cotovelo. */
    private fun body(t: Long, elbow: Double, arm: Double, right: Boolean = true, other: Pair<Double, Double> = elbow to arm, x: Double = 100.0): Stance { fun r(d: Double) = Math.toRadians(d)
        val hip = x to 380.0; val sh = x to 300.0
        fun limb(e: Double, a: Double): Pair<Pt, Pt> { val el = sh.first + 40 * sin(r(a)) to sh.second + 40 * cos(r(a)); val b = a + (180 - e); return Pt(el.first.toFloat(), el.second.toFloat()) to Pt((el.first + 40 * sin(r(b))).toFloat(), (el.second + 40 * cos(r(b))).toFloat()) }
        val (e1, w1) = limb(elbow, arm); val (e2, w2) = limb(other.first, other.second)
        fun p(q: Pair<Double, Double>, d: Int = 0) = Pt((q.first + d).toFloat(), q.second.toFloat())
        val (a, b, c, d) = if (right) listOf(14, 16, 13, 15) else listOf(13, 15, 14, 16)
        return Stance(t, mapOf(11 to p(sh, 3), 12 to p(sh), a to e1, b to w1, c to e2, d to w2, 23 to p(hip, 3), 24 to p(hip), 27 to p(x to 500.0, 3), 28 to p(x to 500.0))) }
    /** Um arremesso que solta em [at]; antes, a bola no peito; depois, o braço no alto e a queda. */
    private fun shot(at: Long, right: Boolean = true) = (-900..1100 step 60).map { d -> val t = at + d; when { d < -400 -> body(t, 75.0, 60.0, right); d < 0 -> { val q = (d + 400) / 400.0; body(t, 75 + 95 * q, 60 + 100 * q, right) }; d < 600 -> body(t, 172.0, 165.0, right, 110.0 to 120.0); else -> body(t, 165.0, 10.0, right) } }
    private fun still(from: Long, to: Long) = (from until to step 60).map { body(it, 165.0, 5.0) }
    private fun run(l: List<Stance>, balls: List<Pair<Long, Pt>> = emptyList()): List<Long> { val m = Motion(); val b = ArrayDeque(balls); val out = ArrayList<Long>(); for (s in l) { while (b.isNotEmpty() && b.first().first <= s.tMs) b.removeFirst().let { m.ball(it.first, it.second) }; out += m.see(s) }; return out + m.end() }
    private fun near(at: List<Long>, got: List<Long>) { assertEquals("$got", at.size, got.size); at.zip(got).forEach { (a, b) -> assertTrue("$a $b", abs(a - b) <= 160) } }

    @Test fun achaCadaArremessoSemCesta() { near(listOf(2000L, 6000L, 9500L), run(still(0, 1100) + shot(2000) + still(3160, 5100) + shot(6000) + still(7160, 8600) + shot(9500) + still(10660, 12500))) }
    @Test fun canhotoTambem() { near(listOf(2000L), run(still(0, 1100) + shot(2000, right = false) + still(3160, 5000))) }
    @Test fun videoCortadoLogoDepoisDaSoltura() { near(listOf(2000L), run(still(0, 1100) + shot(2000).filter { it.tMs < 2500 })) }
    @Test fun bracoErguidoSemBolaNaoConta() { // Acenar e defender: o braço sobe esticado, sem passar pelo peito.
        assertEquals(emptyList<Long>(), run(still(0, 1000) + (1000L..1600L step 60).map { body(it, 170.0, 5 + (it - 1000) * .28, other = 170.0 to 5.0) } + (1660L..2600L step 60).map { body(it, 170.0, 172.0, other = 170.0 to 5.0) } + still(2660, 5000))) }
    @Test fun dribleEParadoNaoContam() { assertEquals(emptyList<Long>(), run((0L..8000L step 60).map { body(it, 120 + 40 * sin(it / 90.0), 25.0, other = 160.0 to 5.0) })); assertEquals(emptyList<Long>(), run((0L..6000L step 60).map { body(it, 75.0, 60.0) })) }
    @Test fun fintaComABolaNaMaoNaoConta() { val l = still(0, 1100) + shot(2000) + still(3160, 5000); fun hand(t: Long) = l.minBy { abs(it.tMs - t) }[16]!!
        assertEquals(emptyList<Long>(), run(l, listOf(2350L to hand(2350), 2850L to hand(2850)))); near(listOf(2000L), run(l, listOf(2350L to Pt(400f, 60f), 2850L to Pt(600f, 200f)))) }
    @Test fun corteDeCenaNaoViraArremesso() { assertEquals(emptyList<Long>(), run((0L..1500L step 60).map { body(it, 75.0, 60.0) } + (1560L..4000L step 60).map { body(it, 172.0, 165.0, x = 500.0) })) }
    @Test fun umArremessoComOBracoTremendoEUmSo() { near(listOf(2000L), run(still(0, 1100) + shot(2000).map { if (it.tMs in 2100..2500 && it.tMs / 60 % 3 == 0L) body(it.tMs, 125.0, 165.0) else it } + still(3160, 5000))) }

    /** Relê os corpos ao vivo que o celular leu. CHUA_MOVIMENTO: o registro "Viva" da versão de prova. */
    @Test fun rele() { val f = System.getenv("CHUA_MOVIMENTO")?.let(::File); assumeTrue(f?.exists() == true); val l = ArrayList<Stance>(); val b = ArrayList<Pair<Long, Pt>>()
        for (x in f!!.readLines()) { val v = x.substringAfter("Viva", "").substringAfter(":").trim().split(" "); if (v[0] == "bola") b += v[1].toLong() to Pt(v[2].toFloat(), v[3].toFloat()) else if (v.size > 20) l += Stance(v[0].toLong(), (1 until v.size - 2 step 3).associate { v[it].toInt() to Pt(v[it + 1].toFloat(), v[it + 2].toFloat()) }) }
        println("\n@@ ${l.size} corpos, solturas ${run(l, b)}") }

    /** Relê, com e sem a dobra estimada de frente, os corpos medidos pelo celular (registro "Corpo" em CHUA_CORPO). */
    @Test fun corpos() { val f = System.getenv("CHUA_CORPO")?.let(::File) ?: return; val l = LinkedHashMap<Long, ArrayList<Stance>>()
        for (q in f.readLines()) { val w = q.substringAfter("Corpo", "").substringAfter(": ").trim().split(" "); if (w.size < 5) continue; l.getOrPut(w[0].toLong()) { ArrayList() } += Stance(w[1].toLong(), w.drop(2).chunked(3).filter { it.size == 3 }.associate { it[0].toInt() to Pt(it[1].toFloat(), it[2].toFloat()) }) }
        for ((t, b) in l) for (front in listOf(true, false)) { val r = FormReader.read(b, t, front = front); println("@@ $t frente=$front nota ${r?.score} preparação ${r?.at?.get(Phase.SET)?.tMs?.minus(t)} " + r?.checks?.joinToString { "${it.id}=${it.text}" }) } }
    /** Sem a cesta e de frente para a câmera, a perna que encurta não vira dobra de joelho. */
    @Test fun deFrenteOJoelhoFicaSemMedida() { val l = (0..1900 step 50).map { t -> val up = ((t - 700) / 300f).coerceIn(0f, 1f); val dip = if (t in 400..800) 40f else 0f
            fun arm(x: Float, side: Int) = listOf(Pt(x, 200f + dip), Pt(x + side * 20f * (1 - up), 260f - 110f * up + dip), Pt(x + side * 5f * (1 - up), 215f - 120f * up + dip))
            val a = arm(70f, -1); val b = arm(130f, 1); Stance(t.toLong(), mapOf(0 to Pt(100f, 160f + dip), 11 to a[0], 13 to a[1], 15 to a[2], 12 to b[0], 14 to b[1], 16 to b[2], 23 to Pt(80f, 300f + dip), 24 to Pt(120f, 300f + dip), 25 to Pt(80f, 375f + dip / 2), 26 to Pt(120f, 375f + dip / 2), 27 to Pt(80f, 450f), 28 to Pt(120f, 450f))) }
        assertNotNull(FormReader.read(l, 1000)!!["joelho"]); val r = FormReader.read(l, 1000, front = false)!!; assertNull(r["joelho"]); assertNotNull(r["cotovelo"]) }
}
