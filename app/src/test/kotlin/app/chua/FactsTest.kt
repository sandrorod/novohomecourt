package app.chua

import org.junit.Assert.*
import org.junit.Test

class FactsTest {
    private val all = Warms.all + Controls.all + Drills.shooting + Drills.body
    private fun of(id: String) = all.first { it.id == id }.facts()

    /** Exercício por tempo com um trecho só: o tempo aparece uma vez. */
    @Test fun timeIsSaidOnce() {
        assertEquals(listOf("30 s" to "Duração", "Intermediário" to "Nível"), of("cb_lateral"))
        for (d in all) { val f = d.facts(); assertEquals(d.id, f.size, f.map { it.second }.distinct().size); assertEquals(d.id, f.size, f.map { it.first }.distinct().size); assertTrue(d.id, f.size in 1..3) }
    }
    @Test fun workHasItsOwnName() {
        assertEquals("20 s" to "Cada sentido", of("cb_cintura")[1]); assertEquals("2 × 20 s" to "Séries", of("aq_lateral")[1])
        assertEquals("12" to "Repetições", of("aq_agachamento")[0]); assertEquals("2 × 10" to "Repetições", of("aq_ombros")[0]); assertEquals("4" to "Percursos", of("cb_ziguezague")[0])
    }
    @Test fun print() = all.forEach { println("${it.id}: ${it.facts()}") }
}
