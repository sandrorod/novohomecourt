package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** Pessoa simulada de corpo inteiro, com velocidade e alcance de gente: corre, agacha e salta para cumprir cada exercício. */
class LegsTest {
    private class Body(val ratio: Float, val noise: Float = .004f) {
        val r = Random(7); val trunk = .2f
        var x = ratio / 2; var squat = 0f; var open = 0f; var arms = 0f; var kneeL = 0f; var kneeR = 0f; var jumpAt = -9f; var lean = 0f; var handL: Pt? = null; var handR: Pt? = null; var t = 0f
        fun lift() = (t - jumpAt).let { if (it in 0f.. .5f) 4 * .12f * it / .5f * (1 - it / .5f) else 0f }
        fun jump() { if (t - jumpAt > .75f) jumpAt = t }
        fun walk(to: Float, v: Float = .95f) { x += (to - x).coerceIn(-v * .05f, v * .05f) }
        fun pose(): Pose { val ground = .9f; val up = lift(); val leg = .36f * (1 - squat); val hip = ground - leg - up; val sh = hip - trunk * (1 - .45f * lean); val w = .05f
            fun n(a: Float, b: Float) = Pt(a + (r.nextFloat() - .5f) * 2 * noise, b + (r.nextFloat() - .5f) * 2 * noise)
            fun arm(s: Float, want: Pt?): Pt { val base = Pt(x + s * w, sh); val p = want ?: Pt(x + s * (.07f + .1f * sin(arms * PI).toFloat()), sh + .22f * cos(arms * PI).toFloat()); val d = base.to(p); return if (d < .27f) p else Pt(base.x + (p.x - base.x) / d * .27f, base.y + (p.y - base.y) / d * .27f) }
            val l = arm(-1f, handL); val q = arm(1f, handR); val f = .05f + .07f * open
            return Pose(mapOf(0 to n(x, sh - .08f), 11 to n(x - w, sh), 12 to n(x + w, sh), 13 to n((x - w + l.x) / 2, (sh + l.y) / 2), 14 to n((x + w + q.x) / 2, (sh + q.y) / 2), 15 to n(l.x, l.y), 16 to n(q.x, q.y), 23 to n(x - .03f, hip), 24 to n(x + .03f, hip),
                25 to n(x - f, hip + leg / 2 - .12f * kneeL), 26 to n(x + f, hip + leg / 2 - .12f * kneeR), 27 to n(x - f, ground - up - .1f * kneeL), 28 to n(x + f, ground - up - .1f * kneeR))) }
    }
    private fun play(m: Mode, sec: Int = 60, ratio: Float = 16f / 9, work: Boolean = true, only: ((Body, Float) -> Unit)? = null): MoveGame {
        val g = MoveGame(m, ratio, seed = 3); val b = Body(ratio); var i = 0
        while (i < sec * 20) { val t = i * .05f; b.t = t; b.handL = null; b.handR = null
            var ball = false
            if (only != null) only(b, t) else if (work && t > .5f) ball = act(g, b, t)
            g.step(1000L + i * 50, b.pose(), ball); i++ }
        println("%-10s %s: pontos=%.0f vezes=%d série=%d nível=%d".format(m, if (only != null) "outro" else if (work) "treina" else "parado", g.score, g.hits, g.best, g.level)); return g
    }
    private fun act(g: MoveGame, b: Body, t: Float): Boolean { val c = g.current; val ph = t % 1f
        fun squat(to: Float) { b.squat += (to - b.squat).coerceIn(-.12f, .12f) }
        fun grab(p: Pt) { if (p.x < b.x) b.handL = p else b.handR = p }
        b.lean = 0f; if (c != Mode.JACKS) { b.open = 0f; b.arms = 0f }; if (c != Mode.KNEES && c != Mode.QUICK && c != Mode.SKATER) { b.kneeL = 0f; b.kneeR = 0f }
        when (c) {
            Mode.JACKS -> { squat(0f); val k = (1 - cos(2 * PI * ph)).toFloat() / 2; b.arms = k; b.open = k }
            Mode.KNEES, Mode.QUICK -> { squat(0f); val q = t % .6f; val k = if (c == Mode.KNEES) 1f else .35f; b.kneeL = k * max(0f, sin(2 * PI * q / .6).toFloat()); b.kneeR = k * max(0f, -sin(2 * PI * q / .6).toFloat()) }
            Mode.SQUATJUMP -> { val q = t % 1.8f; if (q < .8f) squat(.4f) else { squat(0f); if (q < .9f) b.jump() } }
            Mode.BURPEE -> { val q = t % 3.4f; if (q < 1.6f) { squat(.7f); b.lean = 1f; b.handL = Pt(b.x - .06f, .88f); b.handR = Pt(b.x + .06f, .88f) } else { squat(0f); b.arms = 1f; if (q in 2f..2.1f) b.jump() }; if (q > 2.7f) b.arms = 0f }
            Mode.SHUTTLE -> { val a = g.targets.firstOrNull(); if (a != null) { b.walk(a.at.x); if (abs(b.x - a.at.x) < .12f) { squat(.6f); b.lean = 1f; grab(a.at) } else squat(0f) } }
            Mode.CORNERS -> { val a = g.targets.firstOrNull(); if (a != null) { b.walk(a.at.x - .08f * sign(a.at.x - b.ratio / 2)); if (a.at.y > .6f) { squat(.5f); b.lean = .8f } else squat(0f); if (abs(b.x - a.at.x) < .18f) grab(a.at) } }
            Mode.SHADOW -> { squat(.2f); g.guide?.let { b.walk(it, .6f) } }
            Mode.FOUR -> { val q = g.cue; squat(if (q == Cue.DOWN) .4f else 0f); if (q == Cue.UP) b.jump(); b.walk(if (q == Cue.LEFT) b.ratio / 2 - .35f else if (q == Cue.RIGHT) b.ratio / 2 + .35f else b.ratio / 2) }
            Mode.LASER -> { val m = g.beam; squat(if (m?.cue == Cue.DOWN) .35f else 0f); if (m?.cue == Cue.UP && 1f + t > m.fire / 1000f - .2f) b.jump(); if (m?.cue == Cue.LEFT) b.walk(if (m.at > b.ratio / 2) m.at - .3f else m.at + .3f) }
            Mode.SKATER -> { squat(.1f); val k = sin(2 * PI * t / 2).toFloat(); b.x = b.ratio / 2 + .16f * k; val v = cos(2 * PI * t / 2).toFloat(); b.kneeL = if (v > .3f) .4f else 0f; b.kneeR = if (v < -.3f) .4f else 0f }
            Mode.REBOUND -> { squat(0f); val a = g.targets.firstOrNull(); if (a != null) { b.walk(a.at.x); grab(a.at); if (abs(b.x - a.at.x) < .06f) b.jump() } }
            Mode.BURST -> { val a = g.targets.firstOrNull(); if (a != null) b.walk(a.at.x, .7f); b.handR = Pt(b.x + .1f, .56f + .035f * sin(2 * PI * 2.2 * t).toFloat()); return true }
            Mode.LEVELS -> { val low = g.cue == Cue.DOWN; squat(if (low) .28f else 0f); b.handR = Pt(b.x + .1f, (if (low) .64f else .56f) + .035f * sin(2 * PI * 2 * t).toFloat()); return true }
            else -> Unit }
        return false }
    private val all = listOf(Mode.JACKS, Mode.KNEES, Mode.QUICK, Mode.SQUATJUMP, Mode.BURPEE, Mode.SHUTTLE, Mode.CORNERS, Mode.SHADOW, Mode.FOUR, Mode.LASER, Mode.SKATER, Mode.REBOUND, Mode.BURST, Mode.LEVELS)

    @Test fun quemTreinaPontua() { for (r in listOf(16f / 9, 9f / 16)) for (m in all) { val g = play(m, ratio = r); assertTrue("$m ${g.hits}", g.hits >= 10 && g.score >= 60) } }
    @Test fun circuito() { val g = play(Mode.CIRCUIT, 90); assertTrue(g.hits > 60) }
    @Test fun paradoNaoPontua() { for (m in all + Mode.CIRCUIT) { val g = play(m, work = false); assertTrue("$m deu ${g.hits}", g.hits == 0) } }
    /** O que o usuário pediu: mexer só os braços não serve para nada nestes exercícios. */
    @Test fun soBracoNaoPontua() { for (m in all.filter { it != Mode.CORNERS } + Mode.CIRCUIT) { val g = play(m) { b, t -> b.handL = Pt(b.x - .12f, .5f + .25f * sin(t * 7)); b.handR = Pt(b.x + .12f, .5f + .25f * cos(t * 6)) }; assertTrue("$m deu ${g.hits} só com os braços", g.hits <= if (m == Mode.BURST || m == Mode.LEVELS) 2 else 0) } }
    @Test fun andarNaoVale() { for (m in listOf(Mode.JACKS, Mode.KNEES, Mode.SQUATJUMP, Mode.BURPEE, Mode.SHUTTLE, Mode.REBOUND)) { val g = play(m) { b, t -> b.x = b.ratio * (.5f + .3f * sin(t * .9f)); b.kneeL = .3f * max(0f, sin(t * 7)); b.kneeR = .3f * max(0f, -sin(t * 7)) }; assertTrue("$m deu ${g.hits} andando", g.hits == 0) } }
}
