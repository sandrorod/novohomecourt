package app.chua.core

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Acha cada arremesso só pelo corpo, sem cesta na imagem: as mãos juntas perto do peito ou do rosto e, logo depois, um braço
 * que sobe e estica. Recebe os corpos lidos ao longo do vídeo e devolve o instante em que a bola saiu da mão.
 */
class Motion {
    private val l = ArrayDeque<Stance>(); private val balls = ArrayDeque<Pair<Long, Pt>>(); private var last = -9999L; private var done = -9999L
    /** Um corpo novo. Só decide depois de [TAIL] ms: a análise precisa do braço no alto e da queda. */
    fun see(s: Stance): List<Long> { if (l.isNotEmpty() && s.tMs <= l.last().tMs) return emptyList(); l.addLast(s); while (l.first().tMs < s.tMs - 6000) l.removeFirst(); return look(s.tMs - TAIL) }
    /** Onde a bola apareceu, na mesma escala do corpo. */
    fun ball(t: Long, p: Pt) { balls.addLast(t to p); while (balls.first().first < t - 8000) balls.removeFirst() }
    /** O vídeo acabou: o que ficou sem a queda inteira também conta, se o braço já tinha esticado. */
    fun end(): List<Long> = l.lastOrNull()?.let { look(it.tMs - 200) }.orEmpty()

    private fun look(until: Long): List<Long> { val torso = l.mapNotNull { s -> s.mid(11, 12)?.let { a -> s.mid(23, 24)?.to(a) } }.filter { it > 1f }.sorted().let { if (it.size < 6) return emptyList() else it[it.size / 2] }; val out = ArrayList<Long>()
        for (i in l.indices) { val s = l[i]; if (s.tMs <= done) continue; if (s.tMs > until) break; done = s.tMs
            if (s.tMs - last < 900) continue
            if (listOf(true, false).any { released(i, it, torso) } && !kept(s.tMs, torso)) { last = s.tMs; out += s.tMs } }
        return out }

    private fun hand(s: Stance, right: Boolean) = s[if (right) 16 else 15]
    private fun lift(s: Stance, right: Boolean, torso: Float): Float? { val w = hand(s, right) ?: return null; val h = s[if (right) 12 else 11] ?: return null; return (h.y - w.y) / torso }
    /** A bola segura com as duas mãos, na frente do peito ou do rosto. Braço pendurado ou esticado fica longe do ombro. */
    private fun held(s: Stance, right: Boolean, torso: Float): Boolean { val w = hand(s, right) ?: return false; val h = s[if (right) 12 else 11] ?: return false; val v = hand(s, !right)
        return w.to(h) < .78f * torso && (h.y - w.y) / torso in -.75f..(.7f) && (v == null || v.to(w) < .75f * torso) }
    private fun released(i: Int, right: Boolean, torso: Float): Boolean { val s = l[i]; val up = lift(s, right, torso) ?: return false; val bend = FormReader.elbow(s, right) ?: return false
        if (up < .45f || bend < 138f) return false
        // Primeiro quadro com o braço no alto e esticado: se já estava assim, a soltura foi antes.
        val from = l.filter { it.tMs in maxOf(s.tMs - 1000, last + 250) until s.tMs }; if (from.any { (lift(it, right, torso) ?: -9f) >= .45f && (FormReader.elbow(it, right) ?: 0f) >= 138f && s.tMs - it.tMs < 400 }) return false
        val set = from.filter { held(it, right, torso) }; if (set.size < 2 || set.last().tMs - set.first().tMs < 80 || s.tMs - set.last().tMs > 520) return false
        // O corpo é o mesmo: num corte de cena, o braço "sobe" de um quadro para o outro.
        val a = set.last().mid(23, 24) ?: return false; val b = s.mid(23, 24) ?: return false; if (hypot(a.x - b.x, a.y - b.y) > 1.3f * torso) return false
        // A mão continua no alto ou desce solta; se no quadro seguinte ela já sumiu dali, foi leitura ruim.
        val next = l.getOrNull(i + 1)?.takeIf { it.tMs - s.tMs < 200 }; return next == null || (lift(next, right, torso) ?: 1f) > .15f }
    /** A bola continuou na mão depois de o braço esticar: foi finta ou rebote, não arremesso. */
    private fun kept(t: Long, torso: Float): Boolean { val near = balls.filter { it.first in t + 300..t + 1000 }.mapNotNull { (at, p) -> val s = l.minByOrNull { abs(it.tMs - at) }?.takeIf { abs(it.tMs - at) <= 140 } ?: return@mapNotNull null
            listOfNotNull(s[15], s[16]).minOfOrNull { it.to(p) } }
        return near.isNotEmpty() && near.all { it < .4f * torso } }

    companion object { /** Quanto espera depois da soltura. */ const val TAIL = 1350L }
}
