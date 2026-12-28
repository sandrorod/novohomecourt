package app.chua.core

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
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
 * - as linhas da quadra, que só dizem de que lado da cesta a câmera está;
 * - a tabela: a borda dela mais perto da câmera aparece mais alta, e isso dá o ângulo de onde a câmera vê a quadra.
 */
class Placer(/** Vídeo da galeria pode ter sido cortado ou aproximado; a câmera do app tem lente conhecida. */ private val video: Boolean) {
    private class Body(val t: Long, /** Pés abaixo do aro e altura, em larguras de aro. */ val low: Float, val tall: Float)
    private val bodies = ArrayDeque<Body>()
    private val lens = ArrayList<Float>()

    @Synchronized fun see(s: Sight) { if (s.near) return
        val r = s.rim?.hoop() ?: return; if (r.w < 8f) return
        if (looks++ % 4 == 0) board(s.f, r)?.let { yaws.addLast(it); while (yaws.size > 60) yaws.removeFirst() }
        for (p in s.players) if (p.score > .5f && p.y1 < s.f.h - 4 && p.y0 > 3 && p.h / p.w > 1.7f) bodies.addLast(Body(s.f.tMs, (p.y1 - r.cy) / r.w, p.h / r.w))
        while (bodies.size > 160 || bodies.isNotEmpty() && s.f.tMs - bodies.first().t > 25_000) bodies.removeFirst()
    }
    /** Outra cena: a câmera pode estar em outra altura. A lente costuma ser a mesma. */
    @Synchronized fun cut() { bodies.clear(); yaws.clear() }
    private val yaws = ArrayDeque<Float>(); private var looks = 0

    /**
     * Ângulo da tabela (tangente), pelas bordas laterais dela: a mais perto da câmera aparece mais alta.
     * Positivo: borda direita (na imagem) mais alta, câmera à direita. No mapa o x cresce para a esquerda, por isso o sinal troca em [yaw].
     */
    private fun board(f: Frame, r: Hoop): Float? {
        val hw = r.w; val x0 = (r.cx - 5 * hw).toInt().coerceAtLeast(1); val x1 = (r.cx + 5 * hw).toInt().coerceAtMost(f.w - 2)
        val y0 = (r.cy - 4 * hw).toInt().coerceAtLeast(0); val y1 = (r.cy + .5f * hw).toInt().coerceAtMost(f.h); if (x1 - x0 < 10 || y1 - y0 < 10) return null
        fun edge(x: Int, y: Int) = abs((f.y[y * f.w + x + 1].toInt() and 255) - (f.y[y * f.w + x - 1].toInt() and 255)) > 35
        val score = IntArray(x1 - x0) { i -> var n = 0; for (y in y0 until y1) if (edge(x0 + i, y)) n++; n }
        fun side(sgn: Int): Pair<Int, Int>? {
            var best = -1; for (i in score.indices) { val d = (x0 + i - r.cx) * sgn; if (d > 1.2f * hw && d < 4.5f * hw && (best < 0 || score[i] > score[best])) best = i }
            if (best < 0) return null; var top = -1; var low = -1
            for (y in y0 until y1) if ((-1..1).any { k -> val x = x0 + best + k; x in 1 until f.w - 1 && edge(x, y) }) { if (top < 0) top = y; low = y }
            return if (top < 0 || low - top < 1.2f * hw) null else (x0 + best) to (low - top + 1)
        }
        val (xl, hl) = side(-1) ?: return null; val (xr, hr) = side(1) ?: return null
        // A cesta fica no meio da tabela.
        val dl = r.cx - xl; val dr = xr - r.cx; if (abs(dl - dr) / (dl + dr) > .35f) return null
        val rho = hr.toFloat() / hl; val f0 = focal(f.w, f.h, 1f)
        return 2 * f0 * (rho - 1) / ((xr - xl) * (rho + 1))
    }
    /** O ângulo da tabela, se as medidas concordam entre si. */
    private fun yaw(): Float? { if (yaws.size < 12) return null; val l = yaws.sorted(); val q1 = atan(l[l.size / 4]); val q3 = atan(l[l.size * 3 / 4])
        if (q3 - q1 > .22f) return null; val m = -atan(l[l.size / 2]); return m.takeIf { abs(it) > .1f }?.coerceIn(-.75f, .75f) }

    /** Distância focal em pixels. Vídeo 4:5 ou quadrado quase sempre é um 9:16 recortado: a lente continua a do quadro inteiro. */
    private fun focal(w: Int, h: Int, zoom: Float) = (if (lensPx > 0) lensPx * max(w, h) else .8f * if (video) sqrt(max(w, h) * max(max(w, h).toFloat(), min(w, h) * 16f / 9)) else max(w, h).toFloat()) * zoom
    /** Distância focal real da câmera, em fração do lado maior; 0 = desconhecida. */ @Volatile var lensPx = 0f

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
        v.score >= Courts.GOOD && hypot(hypot(v.x, v.y), RIM - v.z) / (focal(w, h, zoom) * WIDE / hoopW) in .75f..1.35f

    /** Melhor palpite do lugar, juntando as linhas da quadra com a geometria. [behind]: câmera atrás de quem arremessa; falso = ao lado da quadra. */
    fun where(q: Feet, w: Int, h: Int, zoom: Float, v: CourtView?, behind: Boolean = true): Pt? {
        val est = locate(q, w, h, zoom, v, behind)
        val c = v?.takeIf { q.h > 0f && trusts(it, q.hoop.w, w, h, zoom) }?.ground(q.x, q.y, q.hoop)?.takeIf { abs(it.x) < 8.2f && it.y in 0f..12f }
            ?.takeIf { est == null || (abs(it.x - est.x) < 2.2f && abs(it.y - est.y) < 2.5f) }
        // As duas medidas concordam: fica no meio delas, o que corta o erro de cada uma.
        return if (c != null && est != null) Pt((c.x + est.x) / 2f, (c.y + est.y) / 2f) else c ?: est
    }

    /** Para onde fica a cesta, para quem está em [q]: em graus a partir da linha que vai da câmera até ele. 0 é bem atrás dele, positivo para a direita da imagem. Nulo quando não dá para saber: pés fora da imagem ou embaixo da cesta. */
    @Synchronized fun aim(q: Feet, w: Int, h: Int, zoom: Float): Float? { if (w <= 0 || q.hoop.w < 5f || q.h < 24f) return null
        val f = focal(w, h, zoom); val c = eye(); val k = scale(); val turn = atan((q.x - w / 2f) / f) - atan((q.hoop.cx - w / 2f) / f); val low = (q.y - q.hoop.cy) - q.hoop.w * (RIM - c) / WIDE
        val a = if (low > 4f) f * c / low else null; val b = f * TALL / q.h; val near = (if (a != null && a / b in .6f..1.7f) sqrt(a * b) else b) * k; val far = f * WIDE / q.hoop.w * k
        val y = far - near * cos(turn); val x = near * sin(turn); if (hypot(x, y) < 1.5f) return null
        return Math.toDegrees((atan2(-x, y) - turn).toDouble()).toFloat() }

    /** [view]: câmera em relação à quadra, se as linhas foram reconhecidas. */
    @Synchronized fun locate(q: Feet, w: Int, h: Int, zoom: Float, view: CourtView?, behind: Boolean = true): Pt? {
        if (w <= 0 || q.hoop.w < 5f) return null
        val f = focal(w, h, zoom); val c = eye()
        val far = f * WIDE / q.hoop.w; val turn = atan((q.x - w / 2f) / f) - atan((q.hoop.cx - w / 2f) / f)
        // Distância do jogador até a câmera: pelos pés no chão e pelo tamanho; vale a média quando as duas existem.
        val near = if (q.h < 24f) null else { val low = (q.y - q.hoop.cy) - q.hoop.w * (RIM - c) / WIDE
            val a = if (low > 4f) f * c / low else null; val b = f * TALL / q.h
            if (a != null && a / b in .6f..1.7f) sqrt(a * b) else b }
        val air = q.airMs?.let { it / 1000f }?.takeIf { it in .45f..1.9f }?.let { (DROP + 4.905f * it * it) / tan(ANGLE) }
        if (near != null && air != null && far - near > .8f) { val l = near * sin(turn); if (air > abs(l) + .5f) lens += (sqrt(air * air - l * l) / (far - near)).coerceIn(.5f, 2.6f) }
        val k = scale(); val dR = far * k
        // Jogador mais longe do que a cesta: a câmera está embaixo dela, filmando de frente.
        if (behind && near != null && near * k * cos(turn) > dR + .4f) { val l = near * k * sin(turn); val y = near * k * cos(turn) - dR
            return settle(l, if (air != null && air > abs(l)) (y + sqrt(air * air - l * l)) / 2 else y) }
        val (a, l) = if (near != null) dR - near * k * cos(turn) to near * sin(turn)
            // Pés fora da imagem: anda na direção em que o jogador aparece até ficar à distância que o voo diz.
            else if (air != null) { val s = air * air - dR * dR * sin(turn) * sin(turn); val d = (dR * cos(turn) - sqrt(max(0f, s))).coerceAtLeast(.5f); dR - d * cos(turn) to d * sin(turn) }
            // Nem o tamanho nem o voo: perto do lance livre, na direção em que a bola subiu.
            else 4.2f to (dR - 4.2f).coerceAtLeast(1f) * sin(turn)
        val t = (view?.takeIf { trusts(it, q.hoop.w, w, h, zoom) }?.let { atan2(it.x, it.y) } ?: yaw()
            // Câmera ao lado: o jogador à direita da cesta diz que ela está do lado direito da quadra, e vice-versa.
            ?: if (behind) 0f else if (l >= 0) SIDE else -SIDE).coerceIn(-SIDE, SIDE)
        // Longe da cesta o tempo de voo também mede a distância: puxa um pouco para ele. Perto, a altura do arco engana.
        val d0 = hypot(a, l); val fix = if (near == null || air == null) 1f else if (air / d0 in .5f..2f) { if (d0 > 2.5f) (air / d0).pow(.4f) else 1f } else (air / d0).pow(.75f)
        val x = (a * sin(t) - l * cos(t)) * fix; val y = (a * cos(t) + l * sin(t)) * fix
        return settle(x, y)
    }
    /** Sempre dentro da quadra: medida exagerada encolhe na mesma direção em vez de sumir do mapa. */
    private fun settle(x: Float, y: Float): Pt { val d = hypot(x, y); val k = if (d > 8.5f) (8.5f + (d - 8.5f) * .2f).coerceAtMost(10f) / d else 1f
        return Pt((x * k).coerceIn(-7.4f, 7.4f), (y * k).coerceAtLeast(-.6f)) }
    private fun scale(): Float { if (lens.isEmpty()) return 1f
        val l = lens.map { ln(it) }.sorted(); val m = l[l.size / 2] / 2 + l[(l.size - 1) / 2] / 2; val n = l.size / .12f
        return exp(m * n / (n + 1f / if (video) .06f else .0064f)) }
    private companion object { const val RIM = 3.05f; const val WIDE = .457f; const val TALL = 1.8f; const val DROP = .85f; val ANGLE = Math.toRadians(52.0).toFloat(); const val SIDE = 1.2f }
}
