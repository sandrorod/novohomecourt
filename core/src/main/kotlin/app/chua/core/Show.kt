package app.chua.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Quanto o rosto está virado para baixo: o nariz desce em relação às orelhas quando se olha para a bola. */
object Head {
    /** Nariz abaixo das orelhas, em troncos; nulo sem rosto na imagem. */
    fun drop(b: Pose): Float? { if (!b.ok) return null; val n = b[0] ?: return null; val e = b.mid(7, 8) ?: b[7] ?: b[8] ?: return null; return (n.y - e.y) / b.torso }
}

/**
 * Show de drible: drible livre por um tempo escolhido, com nota no fim.
 *
 * Cada drible vale 1. Trocar de mão, acelerar e emendar duas trocas valem mais, e a sequência sem parar multiplica tudo.
 * De tempos em tempos sai um pedido do técnico, escolhido pelo que está faltando; atender dá bônus.
 * Só mede o que a câmera mostra: o que não apareceu fica sem nota.
 */
class Show(/** Rosto de quem olha para a frente, medido na contagem; sem ele, um valor comum. */ private val level: Float? = null, /** Tempo de exercício. */ private val length: Long = LENGTH) {
    enum class Move(val text: String, val points: Int) { PLAIN("", 1), FAST("Rápido", 2), SWAP("Troca", 2), DOUBLE("Dupla", 3) }
    /** O pedido na tela e o que a voz diz. */
    enum class Ask(val text: String, val voice: String) {
        SWAP("TROQUE DE MÃO", "Crossover!"), LOW("DOBRE OS JOELHOS", "dobre os joelhos"), HEAD("LEVANTE A CABEÇA", "levante a cabeça"), FAST("ACELERE", "mais rápido"), DOUBLE("DUAS TROCAS SEGUIDAS", "duas trocas seguidas") }
    class Got(val move: Move, val points: Int)
    class Part(val name: String, /** 0 a 100; nulo = a câmera não mostrou. */ val score: Int?, val tip: String)

    var points = 0; private set
    /** Quanto vale cada movimento agora: 1 a 4. */ var times = 1; private set
    /** Caminho até o próximo multiplicador, de 0 a 1. */ val climb: Float get() = if (times == 4) 1f else (heat - STEPS[times - 1]) / (STEPS[times] - STEPS[times - 1])
    var ask: Ask? = null; private set
    var askAt = 0L; private set
    /** O pedido acabou de ser atendido: quanto rendeu. */ var bonus = 0; private set
    var bonusAt = -9999L; private set
    var asked = 0; private set
    var done = 0; private set
    var beats = 0; private set
    var swaps = 0; private set
    var bestTimes = 1; private set
    /** Dribles sem parar, agora e na melhor sequência. */ var chain = 0; private set
    var bestChain = 0; private set
    /** Agora: joelhos dobrados e cabeça erguida; nulo = não dá para ver. */ var low: Boolean? = null; private set
    var up: Boolean? = null; private set

    private var heat = 0f; private var t0 = -1L; private var now = 0L; private var last: Hand? = null; private var lastAt = -9999L; private var swapAt = -9999L; private var fastRun = 0
    private var lowMs = 0L; private var legMs = 0L; private var upMs = 0L; private var headMs = 0L; private var seenAt = -1L
    private var lowAvg = 1f; private var upAvg = 1f; private var held = 0L; private var paceAt = 0; private var before: Ask? = null; private var restAt = 0L; private var headAvg = Float.NaN

    private val ball = Bounce(); private val times4 = ArrayDeque<Long>(); private val arms = ArrayDeque<Long>()
    /** Contando agora pelo quique da bola, e não pelo braço. */ private var byBall = false; private var lastBall = false; private var owed: Hand? = null; private var owedAt = -9999L
    /** Mão do último drible contado. */ val hand: Hand? get() = last
    /** A bola num instante, achada pelo detector (pode chegar um pouco depois do corpo); [p] nulo = não achou. */
    @Synchronized fun saw(t: Long, p: Pt?) = ball.saw(t, p)
    /** Dribles por minuto nos últimos 4 segundos. */
    @Synchronized fun pace(t: Long): Int { while (times4.isNotEmpty() && t - times4.first() > 4000) times4.removeFirst(); return if (times4.size < 3) 0 else (60_000f * (times4.size - 1) / max(1L, times4.last() - times4.first())).toInt() }

    /** Um quadro com o corpo. [arm] = mão que fez o movimento de drible. Com a bola à vista vale o quique dela, não o braço. */
    @Synchronized fun step(t: Long, b: Pose, arm: Hand?, legs: Legs): Got? {
        ball.body(t, b); val real = ball.next(); val pushed = arm?.takeIf { ball.with(it, t) != false }; if (pushed != null) { arms += t; while (t - arms.first() > 2500) arms.removeFirst() }
        // O braço diz se o ritmo é rápido demais para o que a câmera vê da bola.
        val was = byBall; byBall = ball.sharp(t, if (arms.size < 4) 0 else (60_000L * (arms.size - 1) / max(1L, arms.last() - arms.first())).toInt(), was)
        if (pushed != null) { owed = pushed; owedAt = t }
        // O braço marca o drible quando empurra; a bola, quando volta à mão. Ao passar de um para o outro, o mesmo drible não conta duas vezes nem some.
        val half = pace(t).let { if (it == 0) 300L else (33_000L / it).coerceIn(TWICE, 450) }
        val beat = (if (byBall) real else if (was && t - owedAt < 600 && owedAt - lastAt > half) owed else pushed)?.takeIf { lastBall == byBall || t - lastAt > half }
        if (t0 < 0) { t0 = t; restAt = t + 4500 }; val dt = if (seenAt < 0) 0L else (t - seenAt).coerceIn(0, 250); seenAt = t; now = t
        // Postura: joelhos e cabeça, com um pouco de memória para o tremor do detector não piscar.
        if (legs.seen) { val on = legs.depth > if (low == true) .07f else .10f; low = on; legMs += dt; if (on) lowMs += dt; lowAvg += (dt / 2500f) * ((if (on) 1f else 0f) - lowAvg) } else low = null
        val d = Head.drop(b); if (d != null) { headAvg = if (headAvg.isNaN()) d else headAvg + .35f * (d - headAvg); val on = headAvg < (level ?: LEVEL).coerceIn(-.12f, .16f) + if (up == true) .13f else .10f; up = on; headMs += dt; if (on) upMs += dt; upAvg += (dt / 2500f) * ((if (on) 1f else 0f) - upAvg) } else up = null
        var got: Got? = null
        // Uma bola só: duas mãos quase juntas são a mesma batida, vista na mão que solta e na que recebe.
        if (beat != null && !(beat != last && t - lastAt < TWICE)) { val gap = t - lastAt; if (gap > STOP) { chain = 0; heat = 0f; fastRun = 0 }; beats++; chain++; bestChain = max(bestChain, chain)
            val swap = last != null && beat != last && gap < 1200; fastRun = if (gap < FAST) fastRun + 1 else 0
            val m = if (swap && t - swapAt < 1300) Move.DOUBLE else if (swap) Move.SWAP else if (fastRun >= 2) Move.FAST else Move.PLAIN
            if (swap) { swaps++; swapAt = t }; if (m == Move.DOUBLE && ask == Ask.DOUBLE) paid(t)
            heat = min(heat + when (m) { Move.DOUBLE -> 2.4f; Move.SWAP -> 2f; Move.FAST -> 1.2f; Move.PLAIN -> .5f }, STEPS[3] + 4f); rank()
            got = Got(m, m.points * times); points += got.points; lastBall = byBall; last = beat; lastAt = t; times4 += t }
        // Parou: a sequência acaba e o multiplicador volta ao começo.
        else if (chain > 0 && t - lastAt > STOP) { chain = 0; heat = 0f; fastRun = 0; rank() }
        coach(t, pace(t), legs, dt); return got }

    private fun rank() { times = 1 + (1..3).count { heat >= STEPS[it] }; bestTimes = max(bestTimes, times) }
    private fun paid(t: Long) { bonus = BONUS * times; points += bonus; bonusAt = t; done++; before = ask; ask = null; restAt = t + 4000 }

    private fun coach(t: Long, pace: Int, legs: Legs, dt: Long) {
        val a = ask
        if (a == null) { if (t < restAt || beats < 3 || t - t0 > length - 4500) return
            val need = buildList { if (t - swapAt > 4000) add(Ask.SWAP); if (legs.seen && lowAvg < .35f) add(Ask.LOW); if (up != null && upAvg < .4f) add(Ask.HEAD); if (pace in 1..129) add(Ask.FAST); if (t - swapAt < 4000) add(Ask.DOUBLE) }
            // Nunca o mesmo pedido duas vezes seguidas, a não ser que só ele faça falta.
            val pick = need.firstOrNull { it != before } ?: need.firstOrNull() ?: return
            ask = pick; askAt = t; asked++; held = 0; paceAt = pace; return }
        when (a) { Ask.SWAP -> if (swapAt > askAt) paid(t)
            Ask.LOW -> { held = if (low == true) held + dt else 0; if (held >= 700) paid(t) }
            Ask.HEAD -> { held = if (up == true) held + dt else 0; if (held >= 900) paid(t) }
            Ask.FAST -> if (t - askAt > 900 && (pace >= paceAt + 25 || pace >= 150)) paid(t)
            Ask.DOUBLE -> Unit }
        if (ask != null && t - askAt > PATIENCE) { before = a; ask = null; restAt = t + 2500 } }

    /** As quatro partes da nota. [seconds] = tempo de exercício. */
    fun parts(seconds: Float): List<Part> { fun part(x: Float, a: Float, b: Float) = ((x - a) / (b - a) * 100).roundToInt().coerceIn(0, 100)
        if (beats < 5 || seconds < 3f) return emptyList()
        val rate = beats * 60f / seconds
        return listOf(Part("Ritmo", part(rate, 30f, 185f), "Mais dribles por segundo: empurre a bola com força, na altura do joelho."),
            Part("Troca de mão", part(swaps / beats.toFloat(), 0f, .5f), "Troque de mão a cada dois ou três dribles."),
            Part("Joelhos dobrados", if (legMs < seconds * 350) null else part(lowMs / legMs.toFloat(), 0f, .85f), "Fique com os joelhos dobrados do começo ao fim."),
            Part("Cabeça erguida", if (headMs < seconds * 350) null else part(upMs / headMs.toFloat(), .15f, .9f), "Olhe para a tela, não para a bola.")) }
    /** Nota de 0 a 10, com uma casa: a média do que a câmera viu. */
    fun grade(seconds: Float): Float? = parts(seconds).mapNotNull { it.score }.takeIf { it.size >= 2 }?.let { (it.average() / 10 * 10).roundToInt() / 10f }

    companion object {
        const val LENGTH = 30_000L
        /** Intervalo de um drible rápido, em milissegundos. */ private const val FAST = 390L; private const val STOP = 1500L; private const val TWICE = 170L; private const val PATIENCE = 5000L; private const val BONUS = 5
        private const val LEVEL = .03f
        /** Quanto é preciso acumular para cada multiplicador. */ private val STEPS = floatArrayOf(0f, 10f, 26f, 46f)
    }
}
