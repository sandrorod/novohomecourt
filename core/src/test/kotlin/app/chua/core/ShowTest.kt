package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** Show de drible com uma pessoa simulada, dos pés à cabeça, com o tremor do detector. */
class ShowTest {
    private val ratio = 9f / 16
    /** [bpm] dribles por minuto; [swap] = troca de mão a cada tantos dribles (0 = nunca); [low] = joelhos dobrados; [up] = olhando para a frente. */
    private class Who(val ratio: Float, var bpm: Float = 110f, var swap: Int = 3, var low: Boolean = true, var up: Boolean = true, val feet: Boolean = true, val face: Boolean = true, seed: Int = 3) {
        val r = Random(seed); var phase = 0.0; var hand = Hand.R; var beats = 0; var dip = 0f; var l = Pt(ratio / 2 - .1f, .5f); var rr = Pt(ratio / 2 + .1f, .5f)
        fun pose(dt: Float, dribble: Boolean): Pose { val x = ratio / 2; val before = floor(phase + .5); if (dribble) phase += bpm / 60 * dt
            // A bola atravessa depois da batida: a outra mão recebe embaixo e sobe com ela.
            if (floor(phase + .5) > before) { beats++; if (swap > 0 && beats % swap == 0) hand = hand.other }
            dip += (( if (low) .07f else 0f) - dip) * .2f
            val y = .56f + .035f * sin(2 * PI * phase).toFloat()
            fun go(a: Pt, b: Pt) = Pt(a.x + (b.x - a.x) * .75f, a.y + (b.y - a.y) * .75f)
            val on = dribble; l = go(l, if (on && hand == Hand.L) Pt(x - .1f, y) else Pt(x - .1f, .56f)); rr = go(rr, if (on && hand == Hand.R) Pt(x + .1f, y) else Pt(x + .1f, .56f))
            fun n(px: Float, py: Float, body: Boolean = true) = Pt(px + (r.nextFloat() - .5f) * .006f, py + (if (body) dip else 0f) + (r.nextFloat() - .5f) * .006f)
            val m = hashMapOf(11 to n(x - .05f, .32f), 12 to n(x + .05f, .32f), 13 to n((x - .05f + l.x) / 2, (.32f + l.y) / 2), 14 to n((x + .05f + rr.x) / 2, (.32f + rr.y) / 2), 15 to n(l.x, l.y), 16 to n(rr.x, rr.y), 23 to n(x - .035f, .52f), 24 to n(x + .035f, .52f))
            if (face) { m[0] = n(x, if (up) .225f else .265f); m[7] = n(x - .02f, .22f); m[8] = n(x + .02f, .22f) }
            if (feet) { m[25] = n(x - .04f, .71f); m[26] = n(x + .04f, .71f); m[27] = n(x - .04f, .9f, false); m[28] = n(x + .04f, .9f, false) }
            return Pose(m) } }
    private fun run(who: Who, seconds: Int = 30, fps: Int = 20, change: (Who, Float) -> Boolean = { _, _ -> true }): Show {
        val g = MoveGame(Mode.SHOW, ratio, seed = 5, level = .03f); var t = 1000L; var cues = 0
        // Em pé por um instante, como na contagem.
        val low = who.low; who.low = false; repeat(fps) { g.step(t, who.pose(1f / fps, false), true); t += 1000 / fps }; who.low = low
        val end = t + seconds * 1000; val start = t
        while (t < end) { cues += g.step(t, who.pose(1f / fps, change(who, (t - start) / 1000f)), true).count { it is Ev.Cue }; t += 1000 / fps }
        val s = g.show!!; println("pontos=${s.points} dribles=${s.beats} (feitos ${who.beats}) trocas=${s.swaps} x${s.bestTimes} seguidos=${s.bestChain} pedidos=${s.asked}/${s.done} falas=$cues nota=${s.grade(seconds.toFloat())} " + s.parts(seconds.toFloat()).joinToString { "${it.name}=${it.score}" })
        assertEquals(g.score, s.points.toFloat(), 0f); assertTrue(cues == s.asked); return s }

    @Test fun contaDriblesETrocas() { for (fps in listOf(30, 20, 15)) { val w = Who(ratio, 110f, 3); val s = run(w, fps = fps); assertEquals("a $fps q/s", w.beats.toFloat(), s.beats.toFloat(), w.beats * .15f); assertEquals("trocas a $fps", w.beats / 3f, s.swaps.toFloat(), w.beats * .1f) } }
    @Test fun melhorVaiMaisLonge() { val a = run(Who(ratio, 80f, 0, low = false, up = false)); val b = run(Who(ratio, 110f, 4)); val c = run(Who(ratio, 160f, 2))
        assertTrue(a.points < b.points && b.points < c.points); val g = listOf(a, b, c).map { it.grade(30f)!! }; assertTrue("$g", g[0] < 4f && g[1] in 5f..9f && g[2] > 7.5f) }
    @Test fun paradoNaoPontua() { val s = run(Who(ratio), change = { _, _ -> false }); assertEquals(0, s.points); assertNull(s.grade(30f)); assertTrue(s.parts(30f).isEmpty()) }
    @Test fun pararDerrubaOMultiplicador() { var peak = 0; var after = 9; val w = Who(ratio, 150f, 2); val g = MoveGame(Mode.SHOW, ratio, seed = 5); var t = 1000L
        repeat(20 * 14) { g.step(t, w.pose(.05f, true), true); t += 50 }; peak = g.show!!.times; repeat(20 * 2) { g.step(t, w.pose(.05f, false), true); t += 50 }; after = g.show!!.times; assertTrue("$peak", peak >= 3); assertEquals(1, after); assertTrue(g.show!!.chain <= 1) }
    @Test fun posturaSeparada() { val p = run(Who(ratio, up = false)).parts(30f); assertTrue(p[2].score!! > 70); assertTrue("${p[3].score}", p[3].score!! < 25); val q = run(Who(ratio, low = false)).parts(30f); assertTrue(q[2].score!! < 15); assertTrue(q[3].score!! > 75) }
    /** O que a câmera não mostrou fica sem nota, em vez de virar zero. */
    @Test fun semRostoFicaSemNota() { val p = run(Who(ratio, face = false)).parts(30f); assertNull(p[3].score); assertNotNull(p[2].score) }
    @Test fun atenderOPedidoDaBonus() { val s = run(Who(ratio, 100f, 0), change = { w, x -> w.swap = if (x > 8f) 2 else 0; true }); assertTrue("${s.asked} ${s.done}", s.asked >= 2 && s.done >= 1) }
    @Test fun semBolaNaoConta() { val g = MoveGame(Mode.SHOW, ratio, seed = 5); val w = Who(ratio); var t = 1000L; repeat(300) { g.step(t, w.pose(.05f, true), false); t += 50 }; assertEquals(0, g.show!!.points) }

    /** A bola simulada: desce da mão, quica e chega à mesma mão ou à outra. */
    private fun Who.ball(): Pt { val f = (phase - floor(phase)); val x = ratio / 2; fun h(q: Hand) = x + (if (q == Hand.L) -.1f else .1f)
        val to = if (f < .5 && swap > 0 && (beats + 1) % swap == 0) hand.other else hand; val from = if (f < .5) hand else if (swap > 0 && beats % swap == 0) hand.other else hand
        val hy = if (hand == Hand.L) l.y else rr.y; return Pt((h(from) + (h(to) - h(from)) * f.toFloat()), .9f - (.9f - hy - .03f) * abs(cos(PI * f)).toFloat().pow(.8f)) }
    /** A bola vista de verdade: conta certo em qualquer ritmo, do lento ao muito rápido, e ignora a mão livre balançando. */
    @Test fun contaPelaBola() { for (bpm in listOf(60f, 110f, 160f, 210f)) for (gap in listOf(66L, 100L)) for (fps in listOf(30, 15)) { val w = Who(ratio, bpm, 3); val g = MoveGame(Mode.SHOW, ratio, seed = 5, level = .03f); var t = 1000L; var look = 0L
        repeat(30 * fps) { val p = w.pose(1f / fps, true); val free = if (w.hand == Hand.L) 16 else 15; val q = HashMap((0..32).mapNotNull { i -> p[i]?.let { i to it } }.toMap()); q[free] = q[free]!!.let { Pt(it.x, it.y + .05f * sin(t / 90f)) }
            g.step(t, Pose(q), true); if (t - look >= gap) { look = t; val b = w.ball(); g.show!!.saw(t, if (w.r.nextFloat() < .08f) null else Pt(b.x + (w.r.nextFloat() - .5f) * .01f, b.y + (w.r.nextFloat() - .5f) * .01f)) }; t += 1000 / fps }
        val s = g.show!!; println("bola $bpm/min, olhada a cada $gap ms, $fps q/s: lances contou ${s.beats} de ${w.beats}, trocas ${s.swaps} de ${w.beats / 3}")
        assertEquals("$bpm $gap $fps", w.beats.toFloat(), s.beats.toFloat(), /* Mais de 3 por segundo com a câmera olhando 7 vezes por segundo: não dá para ver todos. */ w.beats * (if (bpm > 200 && gap == 100L) .32f else .12f) + 1); assertEquals("trocas $bpm $gap $fps", w.beats / 3f, s.swaps.toFloat(), w.beats * .12f + 1.5f) } }
    /** A bola some da imagem de tempos em tempos, ou o celular é lento: a contagem passa da bola para o braço e volta sem dobrar nem perder. */
    @Test fun bolaQueSome() { for ((bpm, gap, gone) in listOf(Triple(80f, 66L, true), Triple(160f, 66L, true), Triple(160f, 100L, false), Triple(160f, 130L, false), Triple(160f, 150L, false), Triple(110f, 165L, false))) { val w = Who(ratio, bpm, 3); val g = MoveGame(Mode.SHOW, ratio, seed = 5, level = .03f); var t = 1000L; var look = 0L; var n = 0; var at = 0L; var close = 0
        repeat(30 * 30) { val p = w.pose(1f / 30, true); g.step(t, p, true); val s = g.show!!; if (s.beats > n) { if (n > 0 && t - at < 60_000 / bpm * .45f) close++; n = s.beats; at = t }
            if (t - look >= gap) { look = t; val b = w.ball(); s.saw(t, if (gone && t % 3000 < 1500 || w.r.nextFloat() < .08f) null else Pt(b.x + (w.r.nextFloat() - .5f) * .01f, b.y + (w.r.nextFloat() - .5f) * .01f)) }; t += 33 }
        println("lances some=$gone $bpm/min olhada $gap ms: contou ${g.show!!.beats} de ${w.beats}, colados $close, trocas ${g.show!!.swaps}")
        assertEquals("$bpm $gap $gone", w.beats.toFloat(), g.show!!.beats.toFloat(), w.beats * .1f + 1); assertTrue("$close", close <= 3) } }
    /** Pessoas de verdade: juntas e bola tiradas de um vídeo, só os números. Os quiques foram contados à mão, quadro a quadro. */
    private fun real(name: String, truth: List<Int>) { val g = MoveGame(Mode.SHOW, 16f / 9, seed = 5, level = null); val got = ArrayList<Long>(); var n = 0
        javaClass.getResource("/$name.txt")!!.readText().lines().filter { it.isNotBlank() }.forEach { l -> val a = l.split(" "); val t = a[1].toLong()
            if (a[0] == "P") { g.step(t, Pose(a.drop(3).associate { q -> q.split(":").let { it[0].toInt() to Pt(it[1].toFloat(), it[2].toFloat()) } }), a[2] == "1"); if (g.show!!.beats > n) { n = g.show!!.beats; got += t } }
            else g.show!!.saw(t, if (a[2] == "-") null else Pt(a[2].toFloat(), a[3].toFloat())) }
        val lost = truth.filter { x -> got.none { it - x in 0..650 } }; println("lances de verdade em $name: ${truth.size}, contou ${got.size} em $got, trocas ${g.show!!.swaps}, perdidos $lost")
        assertTrue("$name: $got", lost.size <= 1 + truth.size / 8 && got.size <= truth.size + 1 + truth.size / 8) }
    @Test fun pessoaDeVerdade() = real("drible1", /* Em 2700 e 6550 também há quique, mas ali o detector perdeu o corpo. */ listOf(700, 1700, 4350, 5080, 5800))
    @Test fun outraPessoaDeVerdade() = real("drible2", listOf(1000, 1950, 2800, 4000, 4800, 5750))
}
