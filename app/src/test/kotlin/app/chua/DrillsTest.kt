package app.chua

import app.chua.core.Mode
import org.junit.Assert.*
import org.junit.Test

/** Confere o cadastro de todos os exercícios: o que a tela diz tem de ser o que o jogo faz. */
class DrillsTest {
    @Test fun todosCompletos() { val bad = ArrayList<String>(); fun no(d: Drill, t: String) { bad += "${d.id}: $t" }
        assertEquals(Drills.all.size, Drills.all.map { it.id }.toSet().size); assertEquals("92 exercícios e o aquecimento completo, que junta os outros", 93, Drills.all.size)
        for (d in Drills.all) {
            runCatching { d.demo() }.onFailure { no(d, "sem demonstração") }; if (d.name.isBlank() || d.about.isBlank()) no(d, "sem texto"); if (d.spoken().length < 40) no(d, "voz curta")
            if (d.stars != d.stars.sorted() || d.stars.isNotEmpty() && d.stars.size != 3) no(d, "estrelas ${d.stars}"); if (d.hard !in 1..3) no(d, "dificuldade")
            if (d.mode != null && d.seconds == null && d.mode != Mode.JUMP && d.mode != Mode.SURVIVE) no(d, "sem tempo"); if (d.mode != null && d.steps.size < 3) no(d, "poucas instruções")
            if (d.shots != null && d.perSpot > 0 && d.route.size * d.perSpot != d.shots) no(d, "bolas não fecham com os lugares")
            d.seconds?.let { s -> Regex("(\\d+) segundos").findAll(d.about + " " + d.steps.joinToString(" ")).map { it.groupValues[1].toInt() }.filter { it > 30 && it != s }.forEach { no(d, "texto diz $it s, dura $s s") } } }
        // Quem junta vários: exercícios x tempo de cada um = tempo total.
        for ((id, n, each) in listOf(Triple("circuito", 6, 15), Triple("circuito_leve", 3, 20), Triple("circuito_abdominal", 5, 20), Triple("misto", 5, 12), Triple("drible_basico", 4, 15), Triple("mente_total", 4, 15))) if (Drills.byId(id).seconds != n * each) no(Drills.byId(id), "$n x $each s")
        assertTrue(bad.joinToString("\n"), bad.isEmpty()) }
    @Test fun outroTempoEmTodos() { for (d in Drills.all) for (s in listOf(10, 25, 60, 300, 3600)) { val n = d.at(s)
            if (!d.timed) { assertEquals(d.id, d.span, n.span); continue }
            if (d.warm != null) { assertTrue("${d.id} $s", n.warm!!.parts.all { it.length > 0 }); assertTrue(n.length.isNotBlank()) } else { assertEquals(d.id, s, n.seconds) }
            assertTrue(d.id, n.stars == n.stars.sorted() && n.stars.all { it >= 1 }) } }
}
