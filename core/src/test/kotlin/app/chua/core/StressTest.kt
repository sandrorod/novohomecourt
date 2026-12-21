package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** Todos os exercícios com câmera em condições ruins: gente que some, celular que gira, corpo tremido, juntas que faltam, tempo bem maior que o normal. */
class StressTest {
    private fun body(r: Random, ratio: Float, t: Long, wild: Float, drop: Float): Pose {
        val s = t / 1000f; val x = ratio * (.5f + .38f * sin(s * 1.7f)); val y = .12f * max(0f, sin(s * 2.9f)); val sit = .16f * max(0f, sin(s * 1.1f))
        fun p(px: Float, py: Float) = Pt(px + (r.nextFloat() - .5f) * wild, py + (r.nextFloat() - .5f) * wild)
        val l = Pt(x - .1f - .15f * abs(sin(s * 3)), .5f - .4f * sin(s * 2.3f)); val q = Pt(x + .1f + .15f * abs(cos(s * 3)), .5f - .4f * cos(s * 2.1f))
        val all = mapOf(0 to p(x, .2f - y + sit), 11 to p(x - .05f, .3f - y + sit), 12 to p(x + .05f, .3f - y + sit), 13 to p((x + l.x) / 2, .42f), 14 to p((x + q.x) / 2, .42f), 15 to p(l.x, l.y), 16 to p(q.x, q.y),
            23 to p(x - .035f, .52f - y + sit), 24 to p(x + .035f, .52f - y + sit), 25 to p(x - .04f, .7f - y - .1f * max(0f, sin(s * 9))), 26 to p(x + .04f, .7f - y - .1f * max(0f, -sin(s * 9))), 27 to p(x - .04f - .05f * abs(sin(s * 4)), .9f - y), 28 to p(x + .04f + .05f * abs(sin(s * 4)), .9f - y))
        return Pose(all.filter { r.nextFloat() >= drop }, all.keys.filter { r.nextFloat() >= drop }.toSet())
    }
    @Test fun nenhumExercicioQuebra() { val bad = ArrayList<String>()
        for (m in Mode.entries) for (seed in 1..6) { val r = Random(seed); val wild = listOf(.004f, .02f, .3f)[seed % 3]; val drop = if (seed > 3) .15f else 0f; var ratio = if (seed % 2 == 0) 16f / 9 else 9f / 16
            val g = MoveGame(m, ratio, seed = seed); var t = 5000L; val end = t + 200_000; var says = 0
            try { while (t < end && !g.done) { t += 33 + if (r.nextInt(200) == 0) 2500 else 0
                    if (r.nextInt(1500) == 0) { ratio = if (ratio > 1) 9f / 16 else 16f / 9; g.ratio = ratio }
                    val gone = (t / 1000) % 23 > 20; for (e in g.step(t, if (gone) null else body(r, ratio, t, wild, drop), r.nextInt(4) != 0)) if (e is Ev.Say) says++
                    if (g.score.isNaN() || g.score < 0) { bad += "$m: placar ${g.score}"; break }
                    if (g.targets.size > 40) { bad += "$m: ${g.targets.size} alvos juntos"; break }
                    for (q in g.targets) if (!q.moving && (q.at.x < 0f || q.at.x > ratio || q.at.y < 0f || q.at.y > 1f)) { bad += "$m: alvo fora da tela em ${q.at.x}, ${q.at.y} (proporção $ratio)"; t = end; break } } }
            catch (e: Throwable) { bad += "$m semente $seed: $e em ${e.stackTrace.first()}" } }
        assertTrue(bad.distinct().joinToString("\n"), bad.isEmpty()) }
}
