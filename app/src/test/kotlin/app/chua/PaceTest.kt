package app.chua

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PaceTest {
    private val hoje = LocalDate.of(2026, 12, 19); private val ex = listOf("a", "b")
    private fun lap(dias: Int, vararg feito: String) = Lap("r$dias", hoje.minusDays(dias.toLong()).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), feito.toSet())

    @Test fun nuncaFeito() = turn(ex, 1, 2, emptyList(), hoje).let { assertNull(it.next); assertTrue(it.free("a")) }
    @Test fun feitoHojeEsperaDoisDias() { val t = turn(ex, 1, 2, listOf(lap(0, "a", "b")), hoje); assertEquals(hoje.plusDays(2), t.next); assertFalse(t.free("a")); assertFalse(t.free("b")) }
    @Test fun feitoOntemLiberaAmanha() = assertEquals(hoje.plusDays(1), turn(ex, 1, 2, listOf(lap(1, "a", "b")), hoje).next)
    @Test fun feitoAnteontemLiberaHoje() { val t = turn(ex, 1, 2, listOf(lap(2, "a", "b")), hoje); assertNull(t.next); assertNull(t.round); assertTrue(t.free("a")) }
    @Test fun pelaMetadeTerminaMasNaoRepete() { val t = turn(ex, 1, 2, listOf(lap(0, "a")), hoje); assertEquals("r0", t.round); assertTrue(t.free("b")); assertFalse(t.free("a")) }
    @Test fun umaPorSemana() { assertEquals(hoje.plusDays(1), turn(ex, 1, 7, listOf(lap(6, "a", "b")), hoje).next); assertNull(turn(ex, 1, 7, listOf(lap(7, "a", "b")), hoje).next) }
    @Test fun duasPorSemanaNuncaNoMesmoDia() { assertEquals(hoje.plusDays(1), turn(ex, 2, 7, listOf(lap(0, "a", "b")), hoje).next); assertNull(turn(ex, 2, 7, listOf(lap(1, "a", "b")), hoje).next); assertEquals(hoje.plusDays(3), turn(ex, 2, 7, listOf(lap(1, "a", "b"), lap(4, "a", "b")), hoje).next) }
    @Test fun semLimite() { val t = turn(ex, 0, 0, listOf(lap(0, "a", "b")), hoje); assertNull(t.next); assertTrue(t.free("a")) }
    /** Não terminou no dia: no outro dia as marcas zeram, e a tentativa não gasta a vez. */
    @Test fun naoTerminouZeraNoOutroDia() { for ((v, d) in listOf(0 to 0, 1 to 1, 1 to 7, 2 to 7)) { val t = turn(ex, v, d, listOf(lap(1, "a")), hoje); assertNull(t.round); assertTrue(t.done.isEmpty()); assertNull(t.next); assertTrue(t.free("a") && t.free("b")); assertEquals(0, t.times) } }
    @Test fun terminadoContinuaMarcadoHoje() { assertEquals(setOf("a", "b"), turn(ex, 0, 0, listOf(lap(0, "a", "b")), hoje).done); assertEquals(setOf("a", "b"), turn(ex, 1, 1, listOf(lap(0, "a", "b")), hoje).done) }
}
