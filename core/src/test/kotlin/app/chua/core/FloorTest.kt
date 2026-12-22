package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** Gente simulada no chão, de lado para a câmera. [flip] = cabeça do outro lado da imagem. */
class FloorTest {
    private val ratio = 16f / 9; private val d = .22f; private val rnd = Random(5)
    /** [trunk] = ângulo do tronco com o chão; pés e joelhos em troncos a partir do quadril (x para os pés, y para cima). */
    private fun pose(trunk: Float, kl: Pt, kr: Pt, al: Pt, ar: Pt, arm: Pt = Pt(.3f, .5f), hip: Float = 0f, flip: Boolean = false): Pose {
        fun n() = rnd.nextFloat() * .012f - .006f
        val s = if (flip) -1 else 1; val h = Pt(ratio / 2, .8f - hip * d)
        fun at(p: Pt) = Pt(h.x + s * p.x * d + n(), h.y - p.y * d + n())
        val sh = Pt(-cos(trunk), sin(trunk)); val m = HashMap<Int, Pt>()
        for (i in 0..1) { m[11 + i] = at(sh); m[23 + i] = at(Pt(0f, 0f)); m[13 + i] = at(Pt(sh.x + arm.x * .5f, sh.y + arm.y * .5f)); m[15 + i] = at(Pt(sh.x + arm.x, sh.y + arm.y)) }
        m[0] = at(Pt(sh.x * 1.35f, sh.y * 1.35f + .1f)); m[25] = at(kl); m[26] = at(kr); m[27] = at(al); m[28] = at(ar); return Pose(m) }
    private fun run(mode: Mode, secs: Int = 30, f: (Float) -> Pose): MoveGame { val g = MoveGame(mode, ratio, seed = 1); var t = 0L; while (t < secs * 1000) { g.step(t, f(t / 1000f), false); t += 50 }; println("$mode: ${g.score} pontos, ${g.hits}"); return g }
    private fun wave(t: Float, every: Float) = (1 - cos(2 * PI.toFloat() * t / every)) / 2
    private val bent = Pt(.55f, .6f); private val heel = Pt(1f, 0f)
    @Test fun abdominal() { for (f in listOf(false, true)) assertTrue(run(Mode.SITUP) { t -> pose(.1f + 1.2f * wave(t, 2f), bent, bent, heel, heel, flip = f) }.hits in 13..16)
        assertEquals("meia subida", 0, run(Mode.SITUP) { t -> pose(.1f + .45f * wave(t, 2f), bent, bent, heel, heel) }.hits)
        assertEquals("parado", 0, run(Mode.SITUP) { pose(.1f, bent, bent, heel, heel) }.hits)
        // Em pé, inclinando o tronco: não é abdominal.
        assertEquals("em pé", 0, run(Mode.SITUP) { t -> pose(.1f + 1.4f * wave(t, 2f), Pt(0f, -.9f), Pt(0f, -.9f), Pt(0f, -1.8f), Pt(0f, -1.8f), hip = 1.8f) }.hits) }
    @Test fun canivete() { fun p(k: Float, legs: Float) = pose(.1f + .75f * k, Pt(.9f * cos(legs), .9f * sin(legs)), Pt(.9f * cos(legs), .9f * sin(legs)), Pt(1.7f * cos(legs), 1.7f * sin(legs)), Pt(1.7f * cos(legs), 1.7f * sin(legs)))
        assertTrue(run(Mode.VUP) { t -> wave(t, 2f).let { p(it, .75f * it) } }.hits in 13..16); assertEquals("só o tronco", 0, run(Mode.VUP) { t -> p(wave(t, 2f), 0f) }.hits); assertEquals("só as pernas", 0, run(Mode.VUP) { t -> p(0f, .75f * wave(t, 2f)) }.hits) }
    private fun knee(k: Float, y: Float) = Pt(.85f - 1.0f * k, y + .35f * k) to Pt(1.65f - 1.0f * k, y * 1.5f + .1f * k)
    @Test fun bicicleta() { fun p(a: Float, b: Float) = knee(a, .15f).let { l -> knee(b, .15f).let { r -> pose(.5f, l.first, r.first, l.second, r.second) } }
        assertTrue(run(Mode.BICYCLE) { t -> wave(t, 1.2f).let { p(it, 1 - it) } }.hits in 45..52); assertEquals("parado", 0, run(Mode.BICYCLE) { p(0f, 0f) }.hits); assertTrue("uma perna só", run(Mode.BICYCLE) { t -> p(wave(t, 1.2f), 0f) }.hits <= 1) }
    private fun prone(a: Float, b: Float, hip: Float = .55f, sink: Float = 0f) = pose(.28f + sink, Pt(.8f - .9f * a, -.25f), Pt(.8f - .9f * b, -.25f), Pt(1.6f - .9f * a, -hip), Pt(1.6f - .9f * b, -hip), Pt(0f, -.8f), hip)
    @Test fun escalador() { assertTrue(run(Mode.CLIMBER) { t -> wave(t, .8f).let { prone(it, 1 - it) } }.hits > 55); assertEquals("parado", 0, run(Mode.CLIMBER) { prone(0f, 0f) }.hits) }
    @Test fun prancha() { assertTrue(run(Mode.PLANK) { prone(0f, 0f) }.score >= 100); val c = run(Mode.PLANK) { pose(.75f, Pt(.8f, -.02f), Pt(.8f, -.02f), Pt(1.6f, -.05f), Pt(1.6f, -.05f), Pt(0f, -.8f), .1f) }; assertEquals("quadril no chão", 0f, c.score); assertEquals("deitado", 0f, run(Mode.PLANK) { pose(.05f, Pt(.8f, 0f), Pt(.8f, 0f), Pt(1.6f, 0f), Pt(1.6f, 0f), Pt(.3f, 0f)) }.score) }
    /** Flexão de lado: mãos e pés no chão, ombro a [high] troncos do chão; [drop] baixa o quadril para fora da linha do corpo. */
    private fun push(high: Float, drop: Float = 0f, flip: Boolean = false): Pose {
        fun n() = rnd.nextFloat() * .012f - .006f
        val sg = if (flip) -1 else 1; val floor = .85f; val cx = ratio / 2
        fun at(x: Float, y: Float) = Pt(cx + sg * x * d + n(), floor - y * d + n())
        val hy = high * 1.7f / 2.7f - drop; val e = sqrt(max(0f, .25f - high * high / 4)); val m = HashMap<Int, Pt>()
        for (i in 0..1) { m[11 + i] = at(-1f, high); m[23 + i] = at(0f, hy); m[13 + i] = at(-1f + e, high / 2); m[15 + i] = at(-1f, 0f); m[25 + i] = at(.85f, hy / 2); m[27 + i] = at(1.7f, 0f) }
        m[0] = at(-1.35f, high + .1f); return Pose(m) }
    @Test fun flexao() { for (f in listOf(false, true)) assertTrue(run(Mode.PUSHUP) { t -> push(1f - .65f * wave(t, 2f), flip = f) }.hits in 13..16)
        assertEquals("meia descida", 0, run(Mode.PUSHUP) { t -> push(1f - .2f * wave(t, 2f)) }.hits)
        assertEquals("parado", 0, run(Mode.PUSHUP) { push(1f) }.hits)
        assertEquals("quadril caído", 0, run(Mode.PUSHUP) { t -> push(1f - .65f * wave(t, 2f), drop = .5f) }.hits)
        assertEquals("em pé", 0, run(Mode.PUSHUP) { t -> pose(1.4f, Pt(0f, -.9f), Pt(0f, -.9f), Pt(0f, -1.8f), Pt(0f, -1.8f), Pt(.1f, -.4f - .5f * wave(t, 2f)), hip = 1.8f) }.hits) }
    @Test fun circuito() { val g = run(Mode.CORE, 100) { t -> when ((t / 20).toInt()) { 0 -> pose(.1f + 1.2f * wave(t, 2f), bent, bent, heel, heel); 1 -> wave(t, .8f).let { prone(it, 1 - it) }; 2 -> wave(t, 1.2f).let { k -> knee(k, .15f).let { l -> knee(1 - k, .15f).let { r -> pose(.5f, l.first, r.first, l.second, r.second) } } }; 3 -> wave(t, 2f).let { k -> val a = .75f * k; pose(.1f + a, Pt(.9f * cos(a), .9f * sin(a)), Pt(.9f * cos(a), .9f * sin(a)), Pt(1.7f * cos(a), 1.7f * sin(a)), Pt(1.7f * cos(a), 1.7f * sin(a))) }; else -> prone(0f, 0f) } }; assertTrue(g.hits > 100) }
    @Test fun tresPontos() { val all = List(25) { true }; assertEquals(30, Contest.score(all)); assertEquals(Contest.MAX, 30); assertEquals(listOf(6, 6, 6, 6, 6), Contest.racks(all)); assertEquals(5, Contest.score(List(25) { !Contest.gold(it) }.take(6))); assertEquals(2, Contest.score(List(5) { it == 4 })) }
}
