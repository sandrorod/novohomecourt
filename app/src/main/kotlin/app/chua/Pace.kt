package app.chua

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** De que treino do técnico um exercício faz parte. [round] junta os exercícios feitos na mesma passada pelo treino. */
data class Work(val plan: Long, val title: String, val total: Int, val round: String)
/** Uma passada por um treino do técnico: quando começou e o que já foi feito nela. */
data class Lap(val id: String, val start: Long, val drills: Set<String>) { val day: LocalDate get() = dayOf(start) }

fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
private val CURTA = DateTimeFormatter.ofPattern("dd/MM")
/** "hoje", "amanhã" ou a data. */
fun LocalDate.near(today: LocalDate = LocalDate.now()): String = when (this) { today -> "hoje"; today.plusDays(1) -> "amanhã"; today.minusDays(1) -> "ontem"; else -> "em " + format(CURTA) }

/** Quantas vezes o treino pode ser feito. 0 = sem limite. */
fun paceText(times: Int, days: Int): String = if (times <= 0 || days <= 0) "Sem limite" else (if (times == 1) "1 vez" else "$times vezes") + when (days) { 1 -> " por dia"; 7 -> " por semana"; 14 -> " a cada 2 semanas"; 30 -> " por mês"; else -> " a cada $days dias" }

/**
 * Em que pé está um treino do técnico para um atleta.
 * [round]: a passada em andamento, ou nula se a próxima vez começa uma nova. [done]: o que já foi feito nela.
 * [next]: o dia em que o treino libera de novo; nulo se pode ser feito agora. [times]: quantas vezes já foi feito.
 */
data class Turn(val round: String?, val done: Set<String>, val next: LocalDate?, val times: Int) {
    /** Este exercício pode começar agora, como parte do treino? */
    fun free(drill: String) = next == null && (round == null || drill !in done) || round != null && drill !in done
}

/**
 * A regra do técnico, em dias do calendário: [times] vezes a cada [days] dias, no máximo uma por dia (a não ser que o prazo seja de um dia).
 * Um treino começado e não terminado pode ser terminado enquanto o prazo dele está correndo. Sem limite, termina no mesmo dia ou começa de novo.
 */
fun turn(drills: List<String>, times: Int, days: Int, rounds: List<Lap>, today: LocalDate = LocalDate.now()): Turn {
    val l = rounds.sortedByDescending { it.start }; val last = l.firstOrNull() ?: return Turn(null, emptySet(), null, 0)
    val open = !last.drills.containsAll(drills)
    if (times <= 0 || days <= 0) return if (last.day == today) Turn(if (open) last.id else null, last.drills, null, l.size) else Turn(null, emptySet(), null, l.size)
    val inside = l.filter { it.day > today.minusDays(days.toLong()) }
    var next = if (inside.size >= times) inside[times - 1].day.plusDays(days.toLong()) else null
    if (days > 1 && last.day >= today) next = maxOf(next ?: today, today.plusDays(1))
    if (next != null && next <= today) next = null
    val going = open && last in inside && (last.day == today || next != null)
    return Turn(if (going) last.id else null, if (going || next != null) last.drills else emptySet(), next, l.size)
}
