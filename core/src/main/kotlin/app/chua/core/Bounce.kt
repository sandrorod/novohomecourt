package app.chua.core

import kotlin.math.max
import kotlin.math.min

/**
 * Conta os quiques pela bola de verdade: ela desce, bate no chão, sobe e chega a uma das mãos.
 * As alturas são medidas em troncos a partir do quadril, para agachar, andar ou chegar perto da câmera não mudar a conta.
 */
class Bounce {
    private class At(val t: Long, val y: Float, val near: Hand, val d: Float, /** Diferença entre as duas mãos, em troncos. */ val gap: Float)
    private val poses = ArrayDeque<Pair<Long, Pose>>(); private val looks = ArrayDeque<Pair<Long, Boolean>>(); private val at = ArrayDeque<At>()
    private var top = Float.NaN; private var low = Float.NaN; private var hit = false; private var closest: At? = null
    private val queue = ArrayDeque<Hand>()

    fun body(t: Long, b: Pose) { poses += t to b; while (t - poses.first().first !in 0..1500) poses.removeFirst() }

    /** Uma olhada do detector; [p] nulo = não achou a bola. Pode chegar um pouco depois do corpo do mesmo quadro. */
    fun saw(t: Long, p: Pt?) {
        looks += t to (p != null); while (looks.size > 12) looks.removeFirst()
        val b = poses.minByOrNull { kotlin.math.abs(it.first - t) }?.takeIf { kotlin.math.abs(it.first - t) < 150 }?.second
        if (p == null || b == null || !b.ok) return
        val hip = b.hips ?: return; val k = b.torso; val l = b.hand(Hand.L)?.let { it.to(p) / k }; val r = b.hand(Hand.R)?.let { it.to(p) / k }
        // Bola de outra pessoa, lá longe.
        if (kotlin.math.abs(p.x - hip.x) > 2.8f * k) return
        val near = if (l == null && r == null) return else if (r == null || l != null && l < r) Hand.L else Hand.R
        val a = At(t, (p.y - hip.y) / k, near, min(l ?: 9f, r ?: 9f), if (l == null || r == null) 0f else kotlin.math.abs(l - r))
        if (at.isNotEmpty() && t - at.last().t > 600) reset(); at += a; while (at.size > 30) at.removeFirst()
        if (top.isNaN()) { top = a.y; low = a.y; return }
        if (!hit) { if (a.y < top && low - top < SWING) { top = a.y; low = a.y }; low = max(low, a.y)
            // Bateu no chão e já voltou um pouco.
            if (low - top > SWING && low > FLOOR && a.y < low - RISE) { hit = true; top = a.y; closest = a } }
        if (hit) { top = min(top, a.y); if (a.d < closest!!.d) closest = a
            // Chegou à mão ou já está descendo de novo: agora se sabe quem recebeu.
            if (a.d < HOLD || a.y > top + .10f) { queue += closest!!.near; hit = false; low = a.y; top = min(top, a.y) } } }

    private fun reset() { top = Float.NaN; low = Float.NaN; hit = false; at.clear() }
    /** A mão que acabou de receber a bola depois de um quique. */ fun next(): Hand? = queue.removeFirstOrNull()

    /** A bola está sendo vista muitas vezes por segundo? Só assim cada quique aparece; drible rápido pede olhadas mais juntas. [on] = já estava contando pela bola: só larga dela com folga, para não ficar indo e voltando. */
    fun sharp(t: Long, pace: Int, on: Boolean): Boolean { val l = looks.filter { t - it.first in -100..1500 }; return l.size >= 6 && l.count { it.second } >= (if (on) .5f else .65f) * l.size && l.last().first - l.first().first <= (if (pace < 150) 155L else 115L) * (if (on) 1.15f else 1f) * (l.size - 1) }
    /** Com poucas olhadas: a mão [h] pode estar com a bola? Nulo = não dá para dizer. */
    fun with(h: Hand, t: Long): Boolean? { val l = at.filter { t - it.t in 0..700 && it.gap > .25f }; return if (l.size < 4) null else l.count { it.near == h } * 3 >= l.size }

    private companion object { /** Quanto a bola cai da mão ao chão, no drible mais baixo. */ const val SWING = .28f; const val RISE = .12f; const val FLOOR = .12f; const val HOLD = .42f }
}
