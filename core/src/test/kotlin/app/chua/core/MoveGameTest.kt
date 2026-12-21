package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** Jogador simulado: dribla com uma mão, estica a outra até o alvo e treme como o detector real. */
class MoveGameTest {
    private val ratio = 9f / 16
    private class Player(val ratio: Float, val bpm: Float = 110f, val noise: Float = .004f, val ball: Boolean = true) {
        val r = Random(3); var free = Pt(ratio / 2 - .1f, .55f); var other = Pt(ratio / 2 + .1f, .55f); var hand = Hand.R; var x = ratio / 2; var lift = 0f; var low = 0f; var oneFoot = false; var back = 0f
        fun pose(t: Long, reachL: Pt?, reachR: Pt?, speed: Float = .022f): Pose {
            fun go(a: Pt, b: Pt): Pt { val d = a.to(b); return if (d < speed) b else Pt(a.x + (b.x - a.x) / d * speed, a.y + (b.y - a.y) / d * speed) }
            fun dr(s: Float) = Pt(x + s * .1f, .56f + .035f * sin(2 * PI * bpm / 60 * t / 1000).toFloat())
            free = if (hand == Hand.L && ball && reachL == null) dr(-1f) else go(free, reachL ?: Pt(x - .1f, .5f)); other = if (hand == Hand.R && ball && reachR == null) dr(1f) else go(other, reachR ?: Pt(x + .1f, .5f))
            fun n(p: Pt, foot: Boolean = false) = Pt(p.x + (r.nextFloat() - .5f) * noise * 2, p.y + (if (!foot) low - lift * (if (oneFoot) 0f else 1f) + back else 0f) + (r.nextFloat() - .5f) * noise * 2)
            return Pose(mapOf(0 to n(Pt(x, .22f)), 11 to n(Pt(x - .05f, .32f)), 12 to n(Pt(x + .05f, .32f)), 13 to n(Pt((x - .05f + free.x) / 2, (.32f + free.y) / 2)), 14 to n(Pt((x + .05f + other.x) / 2, (.32f + other.y) / 2)), 15 to n(free), 16 to n(other),
                23 to n(Pt(x - .035f, .52f)), 24 to n(Pt(x + .035f, .52f)), 27 to n(Pt(x - .04f, .9f - if (oneFoot) 0f else lift), true), 28 to n(Pt(x + .04f, .9f - lift), true)))
        }
    }
    private fun run(mode: Mode, seconds: Int = 60, fps: Int = 20, bpm: Float = 110f, ball: Boolean = true, touch: Boolean = true, smart: Boolean = true): MoveGame {
        val g = MoveGame(mode, ratio, seed = 5); val p = Player(ratio, bpm, ball = ball); var t = 1000L
        while (t < 1000 + seconds * 1000) {
            val c = g.current
            if (c == Mode.CROSS && g.boost && (t / 600) % 2 == 0L) p.hand = Hand.L else if (c == Mode.CROSS && g.boost) p.hand = Hand.R
            val a = g.targets.filter { t - it.born > 250 && touch && (!smart || it.right) && (c != Mode.HESITATE || it.tint == Tint.GREEN) }
            if (c == Mode.DOUBLE && a.isNotEmpty()) p.hand = a[0].hand!!.other
            if (c == Mode.CONTROL && a.isNotEmpty()) p.hand = if (a[0].at.x > p.x) Hand.L else Hand.R
            var l: Pt? = null; var rr: Pt? = null
            a.firstOrNull()?.let { val at = if (it.tube) Pt(it.at.x, .5f) else it.at; if ((it.hand ?: if (at.x < p.x) Hand.L else Hand.R) == Hand.L) l = at else rr = at }
            g.step(t, p.pose(t, l, rr), ball); t += 1000 / fps
        }
        println("$mode fps=$fps bola=$ball toca=$touch: pontos=${g.score} toques=${g.hits} nivel=${g.level} dribles=${g.dribbles} ritmo=${g.pace} reacao=${g.reaction}")
        return g
    }
    @Test fun contaDribles() { for (f in listOf(30, 20, 15)) for (bpm in listOf(80f, 130f, 170f)) { val g = run(Mode.RHYTHM, 30, f, bpm, touch = false); assertEquals("bpm $bpm a $f q/s", bpm / 2, g.dribbles.toFloat(), bpm * .06f) } }
    @Test fun semBolaNaoConta() = assertEquals(0, run(Mode.RHYTHM, 30, ball = false, touch = false).dribbles)
    @Test fun todosPontuam() { for (m in listOf(Mode.SINGLE, Mode.DOUBLE, Mode.CONTROL, Mode.CROSS, Mode.HESITATE, Mode.MIX, Mode.REACT, Mode.MATH, Mode.SPELL, Mode.PARITY, Mode.COUNT, Mode.SEQUENCE, Mode.STROOP, Mode.MEMORY, Mode.BRAIN, Mode.BASIC)) { val g = run(m); assertTrue("$m só ${g.hits}", g.hits >= 12 && g.score > 40) } }
    @Test fun paradoNaoPontua() { for (m in listOf(Mode.SINGLE, Mode.DOUBLE, Mode.CONTROL, Mode.CROSS, Mode.HESITATE, Mode.REACT, Mode.MATH, Mode.SPELL, Mode.PARITY, Mode.COUNT, Mode.SEQUENCE, Mode.STROOP, Mode.MEMORY)) { val g = run(m, touch = false); assertTrue("$m deu ${g.hits} toques sem tocar", g.hits <= 1) } }
    /** Tocar sempre na resposta errada não pode render pontos. */
    @Test fun errarNaoPontua() { for (m in listOf(Mode.PARITY, Mode.SEQUENCE, Mode.STROOP, Mode.MEMORY)) { val g = run(m, smart = false); val ok = run(m); assertTrue("$m chutando fez ${g.score} contra ${ok.score}", g.score < ok.score * .5f) } }
    /** Sem bola a resposta certa ainda conta, mas vale menos. */
    @Test fun semBolaValeMenos() { for (m in listOf(Mode.PARITY, Mode.SEQUENCE, Mode.STROOP)) assertTrue("$m", run(m, ball = false).score < run(m).score) }
    @Test fun driblarRapidoDaMaisAlvos() = assertTrue(run(Mode.SINGLE, bpm = 160f).hits > run(Mode.SINGLE, bpm = 60f).hits)
    /** Mão que persegue o objeto mais baixo que ainda dá para pegar. */
    private fun chase(mode: Mode, move: Boolean, wrong: Boolean = false, sway: Boolean = false): MoveGame {
        val g = MoveGame(mode, ratio, seed = 5); val p = Player(ratio, ball = mode == Mode.RAIN); var t = 1000L; val bad = setOf(Thing.BOMB, Thing.BLOCK)
        while (t < 61_000 && !g.done) { val a = g.targets.filter { (it.thing !in bad) && it.right && it.at.y > .05f && it.at.y < .8f }.maxByOrNull { it.at.y }
            var l: Pt? = null; var r: Pt? = null
            if (move && a != null) { val left = (a.label == "E" || a.label != "D" && a.at.x < p.x) != wrong; if (mode == Mode.RAIN) p.hand = if (a.at.x < p.x) Hand.R else Hand.L; if (left) l = a.at else r = a.at }
            if (sway) p.x = ratio * (.5f + .3f * sin(t / 700f))
            if (mode == Mode.DODGE && move) { val k = g.targets.firstOrNull { it.thing == Thing.BLOCK && it.at.y < .6f }; if (k != null) p.x += if (k.at.x >= p.x) -.02f else .02f; p.x = p.x.coerceIn(.12f, ratio - .12f) }
            g.step(t, p.pose(t, l, r, .06f), mode == Mode.RAIN); t += 50 }
        println("$mode mexe=$move errada=$wrong anda=$sway: pontos=${g.score} pegos=${g.hits} perdidos=${g.missed} nivel=${g.level} vidas=${g.lives} tempo=${t / 1000}"); return g }
    @Test fun objetosCaindo() {
        for (m in listOf(Mode.CATCH, Mode.SURVIVE, Mode.RAIN, Mode.COLORS, Mode.SLICE, Mode.DODGE, Mode.BOUNCE, Mode.SUMS)) { val g = chase(m, true); assertTrue("$m só ${g.hits}", g.hits >= 10 && g.score > 40) }
        for (m in listOf(Mode.CATCH, Mode.RAIN, Mode.COLORS, Mode.SLICE, Mode.BOUNCE, Mode.SUMS)) assertTrue("$m parado pontuou", chase(m, false).hits <= if (m == Mode.RAIN) 6 else 0)
        assertEquals(0, chase(Mode.SURVIVE, false).lives)
    }
    /** Andar de um lado ao outro com os braços soltos atravessa alvos com o corpo: nada pode contar. */
    @Test fun corpoNaoConta() { for (m in listOf(Mode.CATCH, Mode.COLORS, Mode.SLICE, Mode.BOUNCE, Mode.SUMS, Mode.REACT, Mode.MATH)) { val h = chase(m, false, sway = true).hits; assertTrue("$m contou $h sem a mão", h <= 1) } }
    @Test fun maoTrocada() = assertTrue(chase(Mode.COLORS, true, wrong = true).hits <= 4)
    /** Bolas jogadas de baixo nascem abaixo da borda: nenhuma pode sumir antes de subir. */
    @Test fun cortarNaoSomeAoNascer() {
        val g = MoveGame(Mode.SLICE, ratio, seed = 5); val p = Player(ratio, ball = false); var t = 1000L; var cedo = 0
        while (t < 61_000) { val a = g.targets.filter { it.thing != Thing.BOMB && it.at.y > .05f && it.at.y < .8f }.maxByOrNull { it.at.y }
            var l: Pt? = null; var r: Pt? = null; if (a != null) { if (a.at.x < p.x) l = a.at else r = a.at }
            val antes = g.missed; g.step(t, p.pose(t, l, r, .06f), false)
            // Perdida no mesmo quadro em que a onda nasceu: sumiu sem nunca ter subido.
            if (g.missed > antes && g.targets.any { it.born == t }) cedo++
            t += 50 }
        assertEquals("bolas que sumiram ao nascer", 0, cedo)
        // Toda bola perdida subiu antes de cair: com o jogador alcançando quase todas, quase nenhuma se perde.
        println("cortar: pegos=${g.hits} perdidos=${g.missed} nivel=${g.level}"); assertTrue("nível ${g.level}", g.level >= 2); assertTrue("perdeu ${g.missed} de ${g.hits + g.missed}", g.missed * 4 < g.hits)
    }
    /** Depois de aterrissar um passo atrás, o salto seguinte ainda conta. */
    @Test fun saltoDepoisDeUmPasso() {
        val g = MoveGame(Mode.JUMP, ratio, seed = 1); val p = Player(ratio, ball = false, noise = .001f); var t = 0L; var chao = 0f
        while (t < 20_000) { val k = t % 2500; p.lift = chao + if (k in 1500..1900) .1f * sin(PI.toFloat() * (k - 1500) / 400f) else 0f
            if (t >= 4100L) chao = .06f
            g.step(t, p.pose(t, null, null), false); t += 33 }
        println("saltos ${g.jumps}"); assertTrue("só ${g.jumps.size} saltos", g.jumps.size >= 5)
    }
    /** Recuar levanta os pés na imagem, e a cabeça não: isso não é salto. */
    @Test fun recuarNaoESalto() { val g = MoveGame(Mode.JUMP, ratio, seed = 1); val p = Player(ratio, ball = false, noise = .001f); var t = 0L
        while (t < 20_000) { val k = t % 3000; p.lift = if (k in 1500..2100) .08f * sin(PI.toFloat() * (k - 1500) / 600f) else 0f; p.back = p.lift; g.step(t, p.pose(t, null, null), false); t += 33 }
        assertEquals(0, g.jumps.size) }
    @Test fun pernas() {
        val s = MoveGame(Mode.SLIDE, ratio, seed = 1); val s2 = MoveGame(Mode.SLIDE, ratio, seed = 1); val h1 = MoveGame(Mode.HURDLE, ratio, seed = 1); val h = MoveGame(Mode.HURDLE, ratio, seed = 1); val h2 = MoveGame(Mode.HURDLE, ratio, seed = 1); val sp = MoveGame(Mode.SPLIT, ratio, seed = 1)
        val p = Player(ratio, ball = false); val q = Player(ratio, ball = false); var t = 0L
        while (t < 30000) { p.x = ratio * (.5f + .35f * sin(t / 900f)); p.lift = 0f; p.low = if (t > 500) .07f else 0f; s.step(t, p.pose(t, null, null), false); p.low = 0f; s2.step(t, p.pose(t, null, null), false); h2.step(t, p.pose(t, null, null), false); p.lift = .07f * max(0f, sin(t / 150f)); h.step(t, p.pose(t, null, null), false); p.oneFoot = true; h1.step(t, p.pose(t, null, null), false); p.oneFoot = false; p.lift = 0f
            val goal = if (sp.side == 0) .5f else .5f + .25f * sp.side; q.x += (ratio * goal - q.x).coerceIn(-.02f, .02f); sp.step(t, q.pose(t, null, null), false); t += 50 }
        println("lateral ${s.score} barreiras ${h.score} arrastando ${h2.score} reacao lateral ${sp.score}/${sp.hits}")
        assertEquals("em pé não é base de defesa", 0, s2.hits); assertEquals("uma perna só", 0, h1.hits); assertTrue(s.score in 8f..12f); assertTrue(h.hits > 12); assertEquals(0, h2.hits); assertTrue(sp.hits > 8)
    }
}
