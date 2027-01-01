package app.chua.core

import kotlin.math.hypot
import kotlin.math.max

/** Ponto na tela como o jogador se vê no espelho: altura da imagem = 1, x de 0 até largura/altura. */
data class Pt(val x: Float, val y: Float) { fun to(o: Pt) = hypot(x - o.x, y - o.y) }

/** Corpo num instante. Números das juntas iguais aos do ML Kit (11/12 ombros, 15/16 punhos, 23/24 quadris...). */
class Pose(private val p: Map<Int, Pt>, /** Juntas vistas com certeza; nulo = todas. */ private val sure: Set<Int>? = null) {
    operator fun get(i: Int) = p[i]
    fun mid(a: Int, b: Int): Pt? { val m = p[a] ?: return null; val n = p[b] ?: return null; return Pt((m.x + n.x) / 2, (m.y + n.y) / 2) }
    val shoulders = mid(11, 12); val hips = mid(23, 24); val feet = mid(27, 28)
    val torso = if (shoulders != null && hips != null) shoulders.to(hips) else 0f
    val ok get() = torso > .04f
    /** O mesmo corpo com juntas a mais, estimadas. */ internal fun with(more: Map<Int, Pt>) = Pose(p + more, sure)
    /** Centro da mão: entre o punho e os nós dos dedos ou, sem eles, um pouco além do punho na direção do antebraço. */
    fun hand(s: Hand): Pt? { val k = if (s == Hand.L) 0 else 1; val w = p[15 + k] ?: return null; val e = p[13 + k]
        val i = p[19 + k]; val q = p[17 + k]; val f = if (i != null && q != null) Pt((i.x + q.x) / 2, (i.y + q.y) / 2) else i ?: q
        // Dedo longe demais do punho é erro do detector.
        if (f != null && f.to(w) < .45f * torso) return Pt(w.x * .35f + f.x * .65f, w.y * .35f + f.y * .65f)
        return if (e == null) w else Pt(w.x + (w.x - e.x) * .3f, w.y + (w.y - e.y) * .3f) }
    fun elbow(s: Hand) = p[if (s == Hand.L) 13 else 14]
    /** A mão está mesmo à vista? Mão escondida atrás do corpo é só palpite do detector e não pode tocar em nada. */
    fun handSure(s: Hand) = sure == null || (if (s == Hand.L) 15 else 16) in sure
}

/** Mão do jogador. No espelho, a esquerda dele aparece à esquerda da tela. */
enum class Hand { L, R; val other get() = if (this == L) R else L; val sign get() = if (this == L) -1f else 1f }

/**
 * Conta dribles pelo vai e vem da mão que empurra a bola: abaixo do peito, descendo e subindo
 * num ritmo de drible. [ball] diz se algo se mexeu embaixo da mão; sem isso, mão no ar não conta.
 */
class DribbleCounter(/** Até onde a mão pode subir, em troncos abaixo dos ombros. */ private val roof: Float = .45f) {
    private class Side { var y = Float.NaN; var top = 0f; var low = 0f; var down = false; var last = -1000L }
    private val sides = mapOf(Hand.L to Side(), Hand.R to Side())
    private var lastMs = -1000L; private var ballMs = -10_000L
    private val times = ArrayDeque<Long>()
    var total = 0; private set
    /** Mão do último drible. */
    var hand: Hand? = null; private set
    /** Altura mais alta da mão no último drible, em troncos a partir do quadril: negativo é acima dele. */
    var peak = 0f; private set
    fun since(t: Long) = t - lastMs
    /** Dribles por minuto nos últimos 4 segundos. */
    fun pace(t: Long): Int { while (times.isNotEmpty() && t - times.first() > 4000) times.removeFirst(); return if (times.size < 3) 0 else (60_000f * (times.size - 1) / max(1L, times.last() - times.first())).toInt() }

    /** Devolve a mão se um drible acabou de acontecer. */
    fun step(t: Long, b: Pose, ball: Boolean): Hand? {
        if (!b.ok) return null
        if (ball) ballMs = t
        val chest = b.shoulders!!.y + roof * b.torso; var got: Hand? = null
        for ((h, s) in sides) {
            val w = b[if (h == Hand.L) 15 else 16]
            if (w == null || w.y < chest) { s.y = Float.NaN; continue }
            // Medido a partir do quadril, para agachar ou andar não contar.
            val y = (w.y - b.hips!!.y) / b.torso
            if (s.y.isNaN()) { s.y = y; s.top = y; s.low = y; s.down = true; continue }
            s.y = y
            if (s.down) { if (y > s.low) s.low = y
                if (y < s.low - REV) { if (s.low - s.top > SWING && t - s.last > 160 && t - lastMs > 110 && t - ballMs < 450) { s.last = t; if (got == null) { got = h; peak = s.top } }
                    s.down = false; s.top = y } }
            else { if (y < s.top) s.top = y; if (y > s.top + REV) { s.down = true; s.low = y } }
        }
        got?.let { total++; hand = it; lastMs = t; times.addLast(t) }
        return got
    }
    private companion object { const val REV = .05f; const val SWING = .11f }
}
