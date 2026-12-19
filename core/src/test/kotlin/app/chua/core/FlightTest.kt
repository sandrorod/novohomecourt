package app.chua.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** O arco desenhado: começa quando a bola sai da mão, é uma curva só e termina no aro. */
class FlightTest {
    private val G = 9.81f / .457f
    /** Bola presa nas mãos (subindo e balançando) até [free] e depois em queda livre até o aro, em t = [rim]. */
    private fun shot(free: Long, rim: Long, x0: Float, y0: Float, seed: Int = 1, skip: LongRange = LongRange.EMPTY): List<ArcPoint> {
        val r = Random(seed); val s = (rim - free) / 1000f; val vy = (0 - y0 - .5f * G * s * s) / s
        fun n() = (r.nextFloat() - .5f) * .12f
        val hold = (free - 900 until free step 33).map { t -> val q = (t - free + 900) / 900f; ArcPoint(x0 + .5f * (1 - q) + n(), y0 + 3.2f * abs(1 - q) * (if ((t / 200) % 2 == 0L) 1f else .7f) + n(), t) }
        val fly = (free..rim step 33).map { t -> val q = (t - free) / 1000f; ArcPoint(x0 * (1 - q / s) + n(), y0 + vy * q + .5f * G * q * q + n(), t) }.filter { it.tMs !in skip }
        return hold + fly }
    private fun check(a: List<ArcPoint>, free: Long, rim: Long) { assertTrue("sem arco", a.size > 5); assertTrue("começa em ${a.first().tMs}, soltou em $free", abs(a.first().tMs - free) <= 130); assertTrue("termina em ${a.last().tMs}", abs(a.last().tMs - rim) <= 120)
        val top = a.indices.minBy { a[it].y }; for (i in 1..top) assertTrue(a[i].y <= a[i - 1].y + .06f); for (i in top + 1 until a.size) assertTrue(a[i].y >= a[i - 1].y - .06f); assertTrue(abs(a.last().x) < .6f) }

    @Test fun cutsTheHands() { for (k in 1..20) check(Flight.trace(shot(1000, 2000, -9f, 2f, k), 2000, null), 1000, 2000) }
    @Test fun behindTheShooter() { for (k in 1..20) check(Flight.trace(shot(1000, 1950, -.6f, 2.5f, k), 1950, null), 1000, 1950) }
    @Test fun leavesTheTopOfTheImage() { val held = ArcPoint(-5f, 2.2f, 960); for (k in 1..20) check(Flight.trace(shot(1000, 2100, -5f, 2f, k, skip = 1130L..1800L), 2100, held), 1000, 2100) }
    @Test fun fallAloneIsNotAnArc() { assertEquals(0, Flight.trace(shot(1000, 2000, -6f, 2f).filter { it.tMs > 1600 }, 2000, null).size) }
    /** Sem ver a mão e com poucos pontos, o corpo do arremessador completa o arco; pontos que não são um voo não viram arco. */
    @Test fun fromTheBody() {
        for (k in 1..20) { val l = shot(1000, 2000, -5f, 3f, k).filter { it.tMs in 1150..1990 }.filterIndexed { i, _ -> i % 6 == 0 }; check(Flight.fromBody(l, -5f, 3f, ArcPoint(0f, -.05f, 2000), null), 1000, 2000) }
        val r = Random(3); var bad = 0; repeat(60) { val l = List(5) { ArcPoint(r.nextFloat() * 14 - 7, r.nextFloat() * 8 - 4, 1200L + it * 150) }; if (Flight.fromBody(l, -5f, 3f, ArcPoint(0f, -.05f, 2000), null).isNotEmpty()) bad++ }; assertTrue("inventou $bad", bad <= 3)
    }
    @Test fun nothingWhileDribbling() { val l = List(40) { ArcPoint(-6f + it * .05f, 4f + 2f * abs(((it * 33) % 660) / 330f - 1f), it * 33L) }; assertEquals(0, Flight.trace(l, 1300, null).size) }
    @Test fun liveArcOnlyAfterRelease() { val l = shot(1000, 2000, -9f, 2f); for (t in 1250L..2000L step 50) { val a = Flight.rising(l.filter { it.tMs <= t }, null); if (a.isNotEmpty()) assertTrue("aos $t começa em ${a.first().tMs}", a.first().tMs >= 850) }; assertTrue(Flight.rising(l.filter { it.tMs <= 1500 }, null).size > 4) }
}
