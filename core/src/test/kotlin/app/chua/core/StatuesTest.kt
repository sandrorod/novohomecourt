package app.chua.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.random.Random

/** Figuras pintadas no muro não viram jogador, mesmo com o celular balançando na mão. */
class StatuesTest {
    private val w = 640; private val h = 360; private val r = Random(7)
    /** Três figuras brancas, maiores que os jogadores, e dois jogadores do mesmo lado do aro. */
    private fun sight(i: Int, still: Boolean = false, murals: Int = 3): Sight { val sway = (14 * sin(i / 5.0)).toInt(); val y = ByteArray(w * h); val u = ByteArray(w * h) { 118 }; val v = ByteArray(w * h) { 112 }
        for (n in y.indices) y[n] = (90 + r.nextInt(-6, 7)).toByte(); val all = ArrayList<Seen>()
        fun man(cx: Int, top: Int, tall: Int, a: Int, b: Int, cu: Int, phase: Double, who: Kind) { val hw = tall / 6
            for (q in 0 until tall) for (p in -hw..hw) { val f = q / tall.toFloat(); val arm = (hw * .5 * sin(phase + f * 6)).toInt(); if (kotlin.math.abs(p - arm) > hw * (if (f < .15f) .3 else .6)) continue
                val x = cx + p; val z = top + q; if (x !in 0 until w || z !in 0 until h) continue; val k = z * w + x; y[k] = ((if (f < .5f) a else b) + r.nextInt(-6, 7)).coerceIn(0, 255).toByte(); u[k] = cu.toByte(); v[k] = 128.toByte() }
            fun j(): Float { return r.nextDouble(-2.0, 2.0).toFloat() }
            all += Seen(who, .8f, cx - hw + j(), top + j(), cx + hw + j(), top + tall + j()) }
        for (m in 0 until murals) man(460 + m * 65 + sway, 120, 110 + m * 12, 235, 235, 128, m * 1.3, Kind.PLAYER)
        val t = if (still) 0 else i
        man(330 + sway + (25 * sin(t / 3.0)).toInt(), 140, 78, 30, 200, 128, t * .9, Kind.PLAYER); man(405 + sway + (12 * sin(t / 4.0)).toInt(), 128, 76, 130, 30, 150, t * .7, Kind.PLAYER)
        all += Seen(Kind.RIM, .9f, 294f + sway, 65f, 318f + sway, 88f); return Sight(Frame(w, h, y, u, v, i * 300L), all) }

    @Test fun figurasDoMuro() { val p = Players(true); var wrong = 0; var seen = 0
        for (i in 0 until 60) { val s = sight(i); p.see(s, s.rim?.hoop()); if (i > 25) { seen += p.now.size; wrong += p.now.count { it.box.cx > 440 + 14 } } }
        assertTrue(p.ready); assertEquals(0, wrong); assertTrue("vistos $seen", seen >= 60) }

    /** Já conhecidos, os dois param por 3 s e um terceiro aparece ao fundo: ninguém vira figura. */
    @Test fun paradosComMaisGente() { val p = Players(true); var low = 2
        for (i in 0 until 60) { val s = sight(minOf(i, 49), murals = if (i >= 50) 1 else 0).let { q -> Sight(Frame(w, h, q.f.y, q.f.u, q.f.v, i * 300L), q.all) }; p.see(s, s.rim?.hoop()); if (i >= 50) low = minOf(low, p.now.count { it.box.cx < 440 }) }
        assertTrue(p.ready); assertEquals(2, low) }

    /** Os dois esperando, parados, sem mais ninguém: continuam sendo os jogadores. */
    @Test fun paradosSemNinguemMais() { val p = Players(true); for (i in 0 until 60) { val s = sight(i, still = true, murals = 0); p.see(s, s.rim?.hoop()) }; assertTrue(p.ready); assertEquals(2, p.now.size) }
}
