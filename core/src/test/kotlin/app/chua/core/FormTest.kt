package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FormTest {
    /** Jogador de lado, virado para a direita da imagem: [knee] e [elbow] são os ângulos das juntas, [arm] o ângulo do braço (90 = na horizontal, 180 = para cima). */
    private fun body(t: Long, knee: Double, elbow: Double, arm: Double, lean: Double = 0.0, lift: Double = 0.0, right: Boolean = true, guide: Double = 90.0): Stance {
        fun r(d: Double) = Math.toRadians(d)
        val k = 60.0
        val foot = 500.0 - lift; val half = r((180 - knee) / 2)
        val kn = 100 + k * sin(half) to foot - k * cos(half); val hip = kn.first - k * sin(half) to kn.second - k * cos(half)
        val sh = hip.first + 80 * sin(r(lean)) to hip.second - 80 * cos(r(lean))
        fun arm(e: Double): Pair<Pair<Double, Double>, Pair<Double, Double>> { val el = sh.first + 40 * sin(r(arm)) to sh.second + 40 * cos(r(arm)); val b = arm + (180 - e); return el to (el.first + 40 * sin(r(b)) to el.second + 40 * cos(r(b))) }
        val (e1, w1) = arm(elbow); val (e2, w2) = arm(guide)
        fun p(q: Pair<Double, Double>, d: Int = 0) = Pt((q.first + d).toFloat(), q.second.toFloat())
        val (se, sw, ge, gw) = if (right) listOf(14, 16, 13, 15) else listOf(13, 15, 14, 16)
        return Stance(t, mapOf(0 to Pt(sh.first.toFloat(), (sh.second - 25).toFloat()), 11 to p(sh, 3), 12 to p(sh), se to p(e1), sw to p(w1), ge to p(e2), gw to p(w2), 23 to p(hip, 3), 24 to p(hip), 25 to p(kn, 3), 26 to p(kn), 27 to p(100.0 to foot, 3), 28 to p(100.0 to foot)))
    }
    /** Arremesso completo: desce até [low], sobe e solta em t=1000 com o cotovelo em [ext]; a mão fica no alto por [hold] ms. */
    private fun shot(low: Double = 110.0, ext: Double = 172.0, lean: Double = 3.0, hold: Int = 500, right: Boolean = true): List<Stance> = (0..1900 step 50).map { t ->
        when {
            t <= 550 -> { val q = t / 550.0; body(t.toLong(), 172 - (172 - low) * q, 80.0, 60 + 30 * q, lean, right = right) }
            t <= 1000 -> { val q = (t - 550) / 450.0; body(t.toLong(), low + (174 - low) * q, 80 + (ext - 80) * q * q, 90 + 75 * q, lean, 25 * q, right, 90 + 15 * q) }
            t <= 1000 + hold -> body(t.toLong(), 172.0, ext, 165.0, lean, 10.0, right, 105.0)
            else -> body(t.toLong(), 172.0, 150.0, 30.0, lean, 0.0, right, 150.0)
        } }

    @Test fun achaAsTresFotos() { val f = FormReader.read(shot(), 1000)!!
        assertTrue(f.right); assertEquals(550f, f.at.getValue(Phase.SET).tMs.toFloat(), 60f); assertEquals(1000f, f.at.getValue(Phase.RELEASE).tMs.toFloat(), 60f); assertEquals(1330f, f.at.getValue(Phase.FINISH).tMs.toFloat(), 60f)
        assertEquals(110f, f.knee.getValue(Phase.SET), 6f); assertEquals(172f, f.elbow.getValue(Phase.RELEASE), 10f); assertEquals(3f, f["inclinacao"]!!.value, 1f); assertTrue("nota ${f.score}", f.score >= 90); assertTrue(f.checks.all { it.tip == null }) }
    @Test fun relogioDoMotorPodeErrar() { for (d in listOf(-200L, -100L, 100L, 250L)) { val f = FormReader.read(shot(), 1000 + d)!!; assertEquals("$d", 1000f, f.at.getValue(Phase.RELEASE).tMs.toFloat(), 60f) } }
    @Test fun costumeSoDesempata() { assertTrue(FormReader.read(shot(), 1000, habit = 45f)!!.right); assertFalse(FormReader.read(shot(right = false), 1000, habit = 5f)!!.right); assertTrue(FormReader.read(shot(), 1000)!!.lean > 0f) }
    @Test fun corpoDeCabecaParaBaixoNaoVale() { val l = shot(); val turned = Stance(l[2].tMs, l[2].p.mapValues { Pt(it.value.x, 1000f - it.value.y) }); val got = FormReader.sane(l.take(2) + turned + l.drop(3), 1000); assertEquals(l.size - 1, got.size); assertTrue(got.none { it === turned }) }
    /** Pés vistos de frente ou de lado, com o pé de 100 e cada um virado [l] e [r] graus; a câmera achata a profundidade em [flat]. */
    private fun feet(l: Double, r: Double, flat: Double = .25) = Stance(0, listOf(l to 29, r to 30).flatMap { (d, k) -> val x = if (k == 29) 300f else 200f; val a = Math.toRadians(d); listOf(k to Pt(x, 800f), k + 2 to Pt((x + 100 * Math.sin(a)).toFloat(), (800 + 100 * flat * Math.cos(a)).toFloat())) }.toMap())
    @Test fun pesParalelosEAbertos() { assertEquals(0f, FormReader.toes(feet(0.0, 0.0), 100f)!!, 3f); assertEquals(20f, FormReader.toes(feet(10.0, -10.0), 100f)!!, 3f); assertEquals(80f, FormReader.toes(feet(40.0, -40.0), 100f)!!, 3f); assertEquals(20f, FormReader.toes(feet(170.0, 190.0), 100f)!!, 3f)
        assertEquals("de lado", 0f, FormReader.toes(feet(88.0, 92.0), 100f)!!, 5f); assertEquals("um pé parece vir e o outro, ir", 0f, FormReader.toes(feet(-29.0, -151.0), 100f)!!, 3f); assertNull(FormReader.toes(Stance(0, mapOf(29 to Pt(0f, 0f))), 100f)); assertNull("um para cada lado não existe", FormReader.toes(feet(80.0, -80.0), 100f)) }
    @Test fun direcaoDosPesNosGuardados() { val l = (0..10).map { k -> Stance(k * 50L, feet(40.0, -40.0).p + mapOf(11 to Pt(280f, 300f), 12 to Pt(220f, 300f), 23 to Pt(270f, 500f), 24 to Pt(230f, 500f))) }
        val c = FormReader.feet(l, 500)!!; assertTrue("${c.value}", c.value in 70f..90f); assertNotNull(c.tip); assertNull(FormReader.feet(l, 5000)); assertNull(FormReader.feet(emptyList(), 0)) }
    @Test fun passadaNaoContaComoBase() { // Pés longe um do outro na preparação e juntos na hora de subir: vale a base da subida.
        fun wide(k: Float) = shot().map { s -> val m = s.p.toMutableMap(); val c = (m.getValue(23).x + m.getValue(24).x) / 2; for ((top, to) in listOf(11 to c + 45, 12 to c - 45)) { val d = to - m.getValue(top).x; for (j in listOf(top, top + 2, top + 4)) m[j]?.let { m[j] = Pt(it.x + d, it.y) } }; val w = 45 * if (s.tMs <= 550) 2.5f else k; m[27] = Pt(c + w, m.getValue(27).y); m[28] = Pt(c - w, m.getValue(28).y); Stance(s.tMs, m) }
        assertEquals(1f, FormReader.read(wide(1f), 1000)!!["base"]!!.value, .1f); assertEquals(.5f, FormReader.read(wide(.5f), 1000)!!["base"]!!.value, .1f) }
    @Test fun canhoto() { assertFalse(FormReader.read(shot(right = false), 1000)!!.right) }
    @Test fun apontaCadaDefeito() {
        fun bad(l: List<Stance>) = FormReader.read(l, 1000)!!.checks.filter { it.tip != null }.map { it.id }
        assertTrue("joelho" in bad(shot(low = 160.0))); assertTrue("cotovelo" in bad(shot(ext = 135.0))); assertTrue("inclinacao" in bad(shot(lean = 18.0))); assertTrue("segura" in bad(shot(hold = 100)))
        assertTrue(FormReader.read(shot(low = 160.0, ext = 135.0, lean = 18.0, hold = 100), 1000)!!.score < 50) }
    @Test fun semArremessoNaoInventa() { assertNull(FormReader.read((0..1900 step 50).map { body(it.toLong(), 172.0, 90.0, 40.0) }, 1000)); assertNull(FormReader.read(emptyList(), 1000)); assertNull(FormReader.read(shot().take(4), 1000)) }
    @Test fun juntasFaltandoNaoQuebram() { for (gone in listOf(setOf(26, 28), setOf(25, 26), setOf(27, 28), setOf(0), setOf(11), setOf(23, 24), setOf(16), setOf(14, 13))) FormReader.read(shot().map { s -> Stance(s.tMs, s.p - gone) }, 1000) }
    @Test fun tremorNaoMudaMuito() { val r = java.util.Random(5); val f = FormReader.read(shot().map { s -> Stance(s.tMs, s.p.mapValues { Pt(it.value.x + (r.nextGaussian() * 2).toFloat(), it.value.y + (r.nextGaussian() * 2).toFloat()) }) }, 1000)!!
        assertEquals(110f, f.knee.getValue(Phase.SET), 14f); assertTrue("nota ${f.score}", f.score >= 75) }
    @Test fun corteECorpoImpossivelNaoEntram() {
        // Antes da subida, outra cena com o jogador em outro lugar; no meio, uma leitura absurda.
        val l = shot().map { s -> if (s.tMs < 400) Stance(s.tMs, s.p.mapValues { Pt(it.value.x + 400, it.value.y - 30) }) else if (s.tMs == 700L) Stance(s.tMs, s.p.mapValues { Pt(it.value.x, if (it.key >= 25) 380f else it.value.y) }) else s }
        val f = FormReader.read(l, 1000)!!; assertEquals(110f, f.knee.getValue(Phase.SET), 6f); assertTrue(f.at.getValue(Phase.SET).tMs in 450..650) }
    @Test fun idealEQuantoFaltou() {
        fun c(v: Float, u: String, a: Float, b: Float) = Check("", "", v, u, a, b, 1f, 1, null)
        assertEquals("Passou 16°", c(156f, "°", 95f, 140f).gapText); assertEquals("Faltou 12°", c(83f, "°", 95f, 140f).gapText); assertEquals("No ideal", c(140.4f, "°", 95f, 140f).gapText); assertEquals("95° a 140°", c(1f, "°", 95f, 140f).ideal)
        assertEquals("até 10°", c(3f, "°", 0f, 10f).ideal); assertEquals("0,35 s ou mais", c(.2f, "s", .35f, 9f).ideal); assertEquals("Faltou 0,15 s", c(.2f, "s", .35f, 9f).gapText) }
    @Test fun momentosEmOrdemESemRepetir() {
        val t = (-1200..800 step 50).toList(); val m = FormReader.moments(t, t.map { true }, -500, 330)
        assertEquals(listOf("Início", "Preparação", "Subida", "Armação", "Soltura", "Bola no ar", "Finalização", "Queda"), m.map { it.title }); assertEquals(m.size, m.map { it.frame }.toSet().size); assertEquals(0, t[m.first { it.phase == Phase.RELEASE }.frame])
        // Poucos quadros ou corpo não lido: mostra menos, sem inventar.
        assertEquals(listOf("Preparação", "Soltura", "Finalização"), FormReader.moments(listOf(-500, 0, 330), listOf(true, true, true), -500, 330).map { it.title })
        assertEquals(emptyList<Moment>(), FormReader.moments(t, t.map { false }, -500, 330)) }
    @Test fun regularidade() { fun s(a: Float) = listOf("joelho" to a, "cotovelo" to 170f)
        assertNull(FormReader.steady(listOf(s(1f), s(2f)))); assertEquals(100, FormReader.steady(listOf(s(110f), s(110f), s(110f)))); assertTrue(FormReader.steady(listOf(s(90f), s(120f), s(150f)))!! < 60) }
}
