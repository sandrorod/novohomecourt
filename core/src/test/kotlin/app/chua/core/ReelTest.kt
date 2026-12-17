package app.chua.core
import org.junit.Assert.*
import org.junit.Test

class ReelTest {
    private val S = 1_000_000L
    /** Grava [sec] segundos a 30 q/s, quadro-chave a cada segundo; arremessos = (saída da mão, resultado). */
    private fun run(sec: Int, vararg shots: Pair<Double, Double>): Pair<List<Pair<Long, Long>>, Int> {
        val out = ArrayList<Pair<Long, Long>>(); val r = Reel<Long> { d, t -> out += d to t }
        for (i in 0 until sec * 30) { val us = i * S / 30; r.add(us, us, i % 30 == 0); for ((a, b) in shots) if (us >= b * S && us < b * S + S / 30) r.shot((a * S).toLong(), us) }
        return out to r.parts
    }
    @Test fun cortaOVazio() { val (o, n) = run(60, 10.0 to 12.0, 40.0 to 41.5)
        assertEquals(2, n); val a = o.filter { it.first < 20 * S }; val b = o.filter { it.first > 20 * S }
        assertEquals(9.0, a.first().first / 1e6, .05); assertEquals(13.5, a.last().first / 1e6, .05); assertEquals(39.0, b.first().first / 1e6, .05); assertEquals(43.0, b.last().first / 1e6, .05)
        assertTrue(o.zipWithNext().all { (x, y) -> y.second > x.second && y.second - x.second < 40_000 }) }
    @Test fun arremessosSeguidosNaoPicotam() { val (o, n) = run(30, 5.0 to 6.0, 7.5 to 8.5, 10.0 to 11.5)
        assertEquals(1, n); assertTrue(o.zipWithNext().all { (x, y) -> y.first - x.first < 40_000 }); assertEquals(13.0, o.last().first / 1e6, .05) }
    @Test fun arremessoNoComeco() { val (o, _) = run(20, .5 to 2.0); assertEquals(0L, o.first().first); assertEquals(3.5, o.last().first / 1e6, .05) }
    /** O som acompanha: cada instante gravado tem lugar no vídeo, o que ficou de fora não tem. */
    @Test fun lugarDoSom() { val out = ArrayList<Pair<Long, Long>>(); val r = Reel<Long> { d, t -> out += d to t }
        for (i in 0 until 60 * 30) { val us = i * S / 30; r.add(us, us, i % 30 == 0); if (i == 12 * 30) r.shot(10 * S, us); if (i == 41 * 30 + 15) r.shot(40 * S, us) }
        assertNull(r.place(5 * S)); assertNull(r.place(25 * S)); assertEquals(out.first { it.first == 11 * S }.second, r.place(11 * S))
        assertEquals(out.first { it.first == 40 * S }.second, r.place(40 * S)); assertTrue(r.decided > 45 * S) }
    @Test fun semArremessoNaoGrava() = assertEquals(0, run(40).first.size)
    /** Começar num quadro que não é chave deixaria a imagem quebrada. */
    @Test fun trechoComecaEmQuadroChave() { val (o, _) = run(60, 10.3 to 12.1, 33.7 to 35.0); for ((k, v) in o.withIndex()) if (k == 0 || v.first - o[k - 1].first > 40_000) assertEquals(0L, v.first % S) }
}
