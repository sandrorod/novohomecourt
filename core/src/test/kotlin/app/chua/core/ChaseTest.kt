package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/** O pino em cima da cabeça: entre uma olhada do modelo e outra, ele tem de andar com o jogador certo. */
class ChaseTest {
    private val w = 640; private val h = 360; private val tall = 150f
    /** Corpo com manchas próprias, em cima de um fundo com textura. [bodies]: meio da cabeça, alto do corpo e brilho. */
    private fun frame(t: Long, bodies: List<Triple<Float, Float, Int>>): Frame { val y = ByteArray(w * h); val u = ByteArray(w * h) { -128 }; val v = ByteArray(w * h) { -128 }
        for (j in 0 until h) for (i in 0 until w) y[j * w + i] = (120 + 18 * sin(i * .21) * sin(j * .17) + ((i * 7 + j * 13) % 11)).toInt().toByte()
        for ((cx, top, tone) in bodies) for (j in top.toInt().coerceAtLeast(0) until (top + tall).toInt().coerceAtMost(h)) { val d = j - top; val half = if (d < 22) 10f else 24f
            for (i in (cx - half).toInt().coerceAtLeast(0) until (cx + half).toInt().coerceAtMost(w)) { val a = i - cx; y[j * w + i] = (if (d < 22) 60 + d.toInt() * 2 else tone + (14 * sin(a * .5) * sin(d * .3)).toInt()).toByte()
                if (d >= 22) { u[j * w + i] = (if (tone > 128) 150 else 105).toByte(); v[j * w + i] = (if (tone > 128) 90 else 160).toByte() } } }
        return Frame(w, h, y, u, v, t) }
    private fun found(t: Long, who: Int, p: Triple<Float, Float, Int>) = Players.Found(t, Seen(Kind.PLAYER, .9f, p.first - 30, p.second, p.first + 30, p.second + tall), who, 1f)

    /** Roda [secs] segundos a 30 quadros, com uma olhada a cada 500 ms que só chega 300 ms depois. Devolve o maior erro, em alturas do corpo, visto com 1 s de atraso. */
    private fun run(secs: Int, a: (Float) -> Pair<Float, Float>, b: (Float) -> Pair<Float, Float>): Pair<Float, Float> { val c = Chase(); val late = ArrayDeque<Triple<Long, List<Players.Found>, Frame>>(); var worst = 0f; var sum = 0f; var n = 0
        for (i in 0 until secs * 30) { val t = i * 1000L / 30; val s = t / 1000f; val p = a(s).let { Triple(it.first, it.second, 200) }; val q = b(s).let { Triple(it.first, it.second, 50) }; val f = frame(t, listOf(p, q))
            if (i % 15 == 0) late += Triple(t + 300, listOf(found(t, 0, p), found(t, 1, q)), f)
            while (late.isNotEmpty() && late.first().first <= t) late.removeFirst().let { c.seen(it.second, it.third) }
            c.step(f); val back = t - 1000; if (back < 500) continue
            for ((who, way) in listOf(0 to a, 1 to b)) { val g = way(back / 1000f); val at = c.at(who, back) ?: error("sem pino do jogador $who em $back"); val e = hypot(at.x - g.first, at.y - g.second) / tall; worst = maxOf(worst, e); sum += e; n++ } }
        return worst to sum / n }

    @Test fun andaJuntoDosDoisJogadores() { val (worst, mean) = run(6, { s -> (150 + 90 * sin(s * 2.2)).toFloat() to (120 + 12 * sin(s * 5.0)).toFloat() }, { s -> (470 + 80 * sin(s * 1.7 + 1)).toFloat() to 130f })
        println("pino: pior ${"%.3f".format(worst)}, média ${"%.3f".format(mean)} alturas"); assertTrue("pior erro $worst", worst < .15f); assertTrue("erro médio $mean", mean < .05f) }

    @Test fun naoTrocaDeDonoQuandoUmPassaNaFrenteDoOutro() { val (worst, mean) = run(6, { s -> 100 + 75 * s to 110f }, { s -> 540 - 75 * s to 125f })
        println("cruzando: pior ${"%.3f".format(worst)}, média ${"%.3f".format(mean)} alturas"); assertTrue("pior erro $worst", worst < .35f); assertTrue("erro médio $mean", mean < .08f) }

    /** A análise corre na frente da tela: depois do corte, o que ainda vai aparecer da cena anterior continua com o pino no lugar. */
    @Test fun corteNaoApagaACenaAnterior() { val c = Chase(); val p = Triple(150f, 100f, 200); val q = Triple(500f, 120f, 200); c.seen(listOf(found(0, 0, p)), frame(0, listOf(p)))
        for (i in 1..20) { c.step(frame(i * 33L, listOf(p))) }; val cut = 21 * 33L; c.step(frame(cut, listOf(q))); c.cut(cut); assertNull(c.at(0, cut + 33))
        c.seen(listOf(found(cut + 200, 0, q)), frame(cut + 200, listOf(q))); for (i in 28..40) c.step(frame(i * 33L, listOf(q)))
        assertEquals(150f, c.at(0, 300)!!.x, 6f); assertEquals(150f, c.at(0, cut - 1)!!.x, 6f); assertEquals(500f, c.at(0, cut)!!.x, 6f); assertEquals(500f, c.at(0, 39 * 33L)!!.x, 6f) }

    @Test fun somePoucoDepoisQueOJogadorSai() { val c = Chase(); val p = Triple(300f, 100f, 200); val f = frame(0, listOf(p)); c.seen(listOf(found(0, 0, p)), f); c.step(frame(33, listOf(p))); assertTrue(abs(c.at(0, 33)!!.x - 300) < 4)
        for (i in 2..80) c.step(frame(i * 33L, emptyList())); assertNull(c.at(0, 79 * 33L)); assertNull(c.at(1, 33)); c.reset(); assertNull(c.at(0, 33)) }
}
