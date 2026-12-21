package app.chua.core

import kotlin.math.abs
import kotlin.math.max

/**
 * Corpo no chão, visto de lado: quanto o tronco subiu, quanto as pernas subiram, qual joelho está perto do peito.
 * As medidas são em troncos da própria pessoa e servem para os dois lados (cabeça à esquerda ou à direita).
 */
class Floor {
    var size = 0f; private set
    /** 0 = tronco deitado; 1 = sentado, tronco em pé. */ var rise = 0f; private set
    /** Tornozelos acima do quadril. */ var legs = 0f; private set
    /** Quadril acima do tornozelo mais baixo: em pé passa de 1,3. */ var tall = 9f; private set
    /** Joelho que está perto do peito: -1 esquerdo, 1 direito, 0 nenhum ou os dois. */ var knee = 0; private set
    /** Mãos ou cotovelos apoiados abaixo dos ombros. */ var propped = false; private set
    /** Do ombro ao tornozelo, na horizontal. */ var long = 0f; private set
    /** Quadril fora da linha entre ombro e tornozelo: positivo = caído, negativo = levantado. */ var sag = 0f; private set
    var seen = false; private set

    fun reset() { size = 0f; seen = false }
    fun step(b: Pose) {
        val s = b.shoulders; val h = b.hips; val l = b[27]; val r = b[28]; val kl = b[25]; val kr = b[26]
        seen = s != null && h != null && l != null && r != null && kl != null && kr != null; if (!seen) return
        s!!; h!!; l!!; r!!; kl!!; kr!!
        // De frente para a câmera o tronco encurta: vale o maior visto há pouco.
        size = if (size == 0f || b.torso > size) b.torso else size - .004f * (size - b.torso)
        rise = (h.y - s.y) / size; val foot = Pt((l.x + r.x) / 2, (l.y + r.y) / 2)
        legs = (h.y - foot.y) / size; tall = (max(l.y, r.y) - h.y) / size; long = abs(s.x - foot.x) / size
        val a = kl.to(s) / size; val c = kr.to(s) / size; // Perto do peito de verdade, com a outra perna esticando: mexer pouco as duas não conta.
        knee = if (a < c - .35f && a < 1.3f) -1 else if (c < a - .35f && c < 1.3f) 1 else 0
        propped = listOf(13, 14, 15, 16).any { i -> b[i]?.let { it.y - s.y > .3f * size } == true }
        val k = if (abs(foot.x - s.x) < .01f) 0f else ((h.x - s.x) / (foot.x - s.x)).coerceIn(0f, 1f); sag = (h.y - (s.y + k * (foot.y - s.y))) / size
    }
    /** No chão, de barriga para cima ou sentado: nada de contar quem se inclina em pé. */
    val down get() = seen && tall < .75f
    /** Apoiado nas mãos ou antebraços, corpo esticado. */
    val plank get() = seen && propped && tall < 1f && rise < .85f && long > 1.1f
}
