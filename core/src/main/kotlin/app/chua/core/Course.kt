package app.chua.core

/** Um trecho de um treino guiado: o movimento, e quantas vezes ou por quanto tempo. [lapMs] = uma volta do boneco. [fresh] = começa outro exercício. */
class Step(val rule: String, val reps: Int, val ms: Long, val lapMs: Long, val rest: Boolean = false, val fresh: Boolean = false)
/** O que foi feito num trecho. */
class Done(val step: Step, val good: Int, val bad: Int, /** Tempo fazendo certo, em ms. */ val activeMs: Long, /** O que mais atrapalhou. */ val tip: Fix?, /** Pulou, ou o tempo acabou antes das repetições. */ val cut: Boolean)

/**
 * Aquecimento e controle de bola com a câmera: confere cada trecho com [Moves] e passa ao próximo.
 * Por repetição, só a repetição certa anda; por tempo, o relógio anda enquanto a pessoa aparece. Quem trava num trecho não fica preso nele.
 */
class Course(val steps: List<Step>, /** A câmera procura a bola? */ private val sight: Boolean = true) {
    private val legs = Legs(); private val drib = DribbleCounter()
    var at = 0; private set
    val now get() = steps[at.coerceAtMost(steps.lastIndex)]
    val over get() = at >= steps.size
    var moves = fresh(); private set
    /** Contagem para começar o trecho, em ms; zero quando já vale. */ var lead = LEAD; private set
    /** Tempo de trecho já feito. */ var spent = 0L; private set
    /** Tempo de exercício somado, sem as contagens e os descansos. */ var total = 0L; private set
    /** Parado porque a pessoa saiu da imagem. */ var lost = false; private set
    val done = ArrayList<Done>()
    private var was = -1L; private var seenAt = -1L
    private fun fresh() = Moves(steps[at.coerceAtMost(steps.lastIndex)].let { if (it.rest) "pescoco_inclina" else it.rule }, now.lapMs, legs, sight)
    /** Quanto tempo se espera pelas repetições antes de seguir. */
    private fun limit(s: Step) = s.reps * s.lapMs * 5 / 2 + 12_000

    /** Devolve quantas repetições certas acabaram agora; -1 quando mudou de trecho. */
    fun step(t: Long, b: Pose?, moved: Boolean, ball: Pt?): Int { if (over) return 0
        val dt = if (was < 0) 0L else (t - was).coerceIn(0, 500); was = t; if (b != null && b.ok) seenAt = t; if (seenAt < 0) seenAt = t; val s = now; lost = !s.rest && t - seenAt > 1_500
        if (lead > 0) { if (!lost) lead = (lead - dt).coerceAtLeast(0); if (b != null && b.ok) legs.step(t, b); if (lead == 0L) moves.start(); return 0 }
        if (!lost) { spent += dt; if (!s.rest) total += dt }
        val n = if (s.rest || b == null) 0 else moves.step(t, b, drib.step(t, b, moved), ball)
        if (if (s.reps > 0) moves.good >= s.reps || spent > limit(s) else spent >= s.ms) { next(s.reps > 0 && moves.good < s.reps); return if (n > 0) n else -1 }
        return n }
    private fun next(cut: Boolean) { val s = now; if (!s.rest) done += Done(s, if (s.reps > 0) moves.good.coerceAtMost(s.reps) else moves.good, moves.bad, moves.activeMs, moves.faults.maxByOrNull { it.value }?.key, cut)
        at++; spent = 0; if (!over) { lead = if (now.fresh) LEAD else SHORT; moves = fresh() } }
    fun skip() { if (!over) next(true) }
    companion object { const val LEAD = 3_000L; const val SHORT = 1_200L }
}
