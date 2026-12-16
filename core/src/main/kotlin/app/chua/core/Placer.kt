package app.chua.core

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * De onde saiu cada arremesso, em metros a partir do aro (x para o lado, y para dentro da quadra).
 *
 * Junta três medidas que erram por motivos diferentes:
 * - o chão: a altura da câmera sai da relação entre o tamanho dos jogadores e a altura deles na imagem;
 * - o tempo de voo: da mão ao aro a bola leva mais tempo quanto mais longe, em qualquer quadra e com qualquer lente;
 * - as linhas da quadra, que só dizem de que lado da cesta a câmera está.
 */
class Placer(/** Vídeo da galeria pode ter sido cortado ou aproximado; a câmera do app tem lente conhecida. */ private val video: Boolean) {
    private class Body(val t: Long, /** Pés abaixo do aro e altura, em larguras de aro. */ val low: Float, val tall: Float)
    private val bodies = ArrayDeque<Body>()
    private val lens = ArrayList<Float>()

    @Synchronized fun see(s: Sight) {
        val r = s.rim?.hoop() ?: return; if (r.w < 8f) return
        for (p in s.players) if (p.score > .5f && p.y1 < s.f.h - 4 && p.y0 > 3 && p.h / p.w > 1.7f) bodies.addLast(Body(s.f.tMs, (p.y1 - r.cy) / r.w, p.h / r.w))
        while (bodies.size > 160 || bodies.isNotEmpty() && s.f.tMs - bodies.first().t > 25_000) bodies.removeFirst()
    }
    /** Outra cena: a câmera pode estar em outra altura. A lente costuma ser a mesma. */
    @Synchronized fun cut() = bodies.clear()

    /** Altura da câmera em metros, a que melhor explica o tamanho de todos os jogadores vistos. */
    private fun eye(): Float {
        if (bodies.size < 5) return 1.3f
        var best = Float.MAX_VALUE; var at = 1.3f; var c = .4f
        while (c < 2.9f) {
            val e = bodies.map { b -> val d = b.low - (RIM - c) / WIDE; if (d > .1f) abs(ln(b.tall / (TALL * d / c))) else 2f }.sorted()
            // Na dúvida fica perto da altura de um tripé ou da mão.
            val m = e[e.size / 2] + .03f * abs(ln(c / 1.3f)); if (m < best) { best = m; at = c }; c += .05f
        }
        return at
    }

    /**
     * As linhas reconhecidas só valem se a distância da câmera que elas dão bate com o tamanho do aro. Quadra de
     * condomínio ou de escola, fora da medida oficial, engana o encaixe das linhas.
     */
    fun trusts(v: CourtView, hoopW: Float, w: Int, h: Int, zoom: Float) =
        v.score >= Courts.GOOD && hypot(hypot(v.x, v.y), RIM - v.z) / (.8f * max(w, h) * zoom * WIDE / hoopW) in .75f..1.35f

    /** [view]: câmera em relação à quadra, se as linhas foram reconhecidas. */
    @Synchronized fun locate(q: Feet, w: Int, h: Int, zoom: Float, view: CourtView?): Pt? {
        if (w <= 0 || q.hoop.w < 5f) return null
        val f = .8f * max(w, h) * zoom; val c = eye()
        val far = f * WIDE / q.hoop.w; val turn = atan((q.x - w / 2f) / f) - atan((q.hoop.cx - w / 2f) / f)
        // Distância do jogador até a câmera: pelos pés no chão e pelo tamanho; vale a média quando as duas existem.
        val near = if (q.h < 24f) null else { val low = (q.y - q.hoop.cy) - q.hoop.w * (RIM - c) / WIDE
            val a = if (low > 4f) f * c / low else null; val b = f * TALL / q.h
            if (a != null && a / b in .6f..1.7f) sqrt(a * b) else b }
        val air = q.airMs?.let { it / 1000f }?.takeIf { it in .55f..2.2f }?.let { (DROP + 4.905f * it * it) / tan(ANGLE) }
        if (near != null && air != null && far - near > .8f) { val l = near * sin(turn); if (air > abs(l) + .5f) lens += (sqrt(air * air - l * l) / (far - near)).coerceIn(.5f, 2.6f) }
        val k = scale(); val dR = far * k
        val (a, l) = if (near != null) dR - near * k * cos(turn) to near * sin(turn)
            // Pés fora da imagem: anda na direção em que o jogador aparece até ficar à distância que o voo diz.
            else if (air != null) { val s = air * air - dR * dR * sin(turn) * sin(turn); val d = (dR * cos(turn) - sqrt(max(0f, s))).coerceAtLeast(.5f); dR - d * cos(turn) to d * sin(turn) }
            else return null
        val t = (view?.takeIf { trusts(it, q.hoop.w, w, h, zoom) }?.let { atan2(it.x, it.y) } ?: 0f).coerceIn(-1.2f, 1.2f)
        // Longe da cesta o tempo de voo também mede a distância: puxa um pouco para ele. Perto, a altura do arco engana.
        val d0 = hypot(a, l); val fix = if (near != null && air != null && d0 > 2.5f && air / d0 in .5f..2f) (air / d0).pow(.4f) else 1f
        val x = (a * sin(t) - l * cos(t)) * fix; val y = (a * cos(t) + l * sin(t)) * fix
        return Pt(x, y.coerceAtLeast(-.6f)).takeIf { abs(x) < 9f && y in -2.5f..14f && hypot(x, y) < 14f }
    }
    private fun scale(): Float { if (lens.isEmpty()) return 1f
        val l = lens.map { ln(it) }.sorted(); val m = l[l.size / 2] / 2 + l[(l.size - 1) / 2] / 2; val n = l.size / .12f
        return exp(m * n / (n + 1f / if (video) .06f else .0064f)) }
    private companion object { const val RIM = 3.05f; const val WIDE = .457f; const val TALL = 1.8f; const val DROP = .85f; val ANGLE = Math.toRadians(52.0).toFloat() }
}
