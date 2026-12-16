package app.chua.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulatedShotsTest {
    @Test fun acertosEErros() {
        val total = 160; val from = System.getenv("CHUA_SEED")?.toInt() ?: 1; val m = HashMap<String, Int>(); val bad = ArrayList<String>()
        for (seed in from until from + total) {
            val s = Simulator(seed, rate = System.getenv("CHUA_RATE")?.toInt() ?: 0); val e = ShotEngine(s.hoop); var got = ""; val logs = ArrayList<String>()
            val real = s.shoot { f -> e.process(f).finished?.let { got += if (it.result == ShotResult.MAKE) "A" else "E" } }
            val want = if (real == ShotResult.MAKE) "A" else "E"
            val k = "$want->${got.ifEmpty { "nada" }}"; m[k] = (m[k] ?: 0) + 1
            if (got != want) bad += "$seed $k aro=%.0f yaw=%.0f fps=${s.fps}".format(s.rimPx, s.yaw)
        }
        println("simulados: ${m.toSortedMap()}"); bad.forEach { println("  $it") }
        assertTrue("acertou só ${total - bad.size} de $total", bad.size <= total * 0.08)
    }
    @Test fun driblarNaoConta() {
        for (seed in 1..10) { val s = Simulator(seed); val e = ShotEngine(s.hoop); var n = 0
            s.dribble(8) { if (e.process(it).finished != null) n++ }
            assertEquals("drible contou como arremesso (semente $seed)", 0, n) }
    }
}
