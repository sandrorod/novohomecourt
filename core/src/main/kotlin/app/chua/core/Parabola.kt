package app.chua.core

import kotlin.math.abs
import kotlin.math.atan2

/** Ajuste x = x0 + vx·t e y = y0 + vy·t + a·t² (t em segundos desde [t0]; y cresce para baixo). */
class Parabola(val t0: Long, val x0: Float, val vx: Float, val y0: Float, val vy: Float, val a: Float, val error: Float) {
    fun x(t: Long) = x0 + vx * ((t - t0) / 1000f)
    fun y(t: Long): Float { val s = (t - t0) / 1000f; return y0 + vy * s + a * s * s }
    fun speedY(t: Long) = vy + 2 * a * ((t - t0) / 1000f)
    /** Ângulo com a horizontal, em graus. Positivo subindo. */
    fun angle(t: Long) = Math.toDegrees(atan2(-speedY(t), abs(vx)).toDouble()).toFloat()

    companion object {
        fun fit(p: List<ArcPoint>): Parabola? {
            if (p.size < 4) return null
            val t0 = p.first().tMs; val n = p.size
            var s1 = 0.0; var s2 = 0.0; var s3 = 0.0; var s4 = 0.0
            var bx = 0.0; var bx1 = 0.0; var b0 = 0.0; var b1 = 0.0; var b2 = 0.0
            for (q in p) {
                val t = (q.tMs - t0) / 1000.0; val t2 = t * t
                s1 += t; s2 += t2; s3 += t2 * t; s4 += t2 * t2
                bx += q.x; bx1 += q.x * t; b0 += q.y; b1 += q.y * t; b2 += q.y * t2
            }
            val dl = n * s2 - s1 * s1
            if (abs(dl) < 1e-9) return null
            val vx = (n * bx1 - s1 * bx) / dl; val x0 = (bx - vx * s1) / n
            val det = n * (s2 * s4 - s3 * s3) - s1 * (s1 * s4 - s3 * s2) + s2 * (s1 * s3 - s2 * s2)
            if (abs(det) < 1e-12) return null
            val y0 = (b0 * (s2 * s4 - s3 * s3) - s1 * (b1 * s4 - s3 * b2) + s2 * (b1 * s3 - s2 * b2)) / det
            val vy = (n * (b1 * s4 - b2 * s3) - b0 * (s1 * s4 - s3 * s2) + s2 * (s1 * b2 - s2 * b1)) / det
            val a = (n * (s2 * b2 - s3 * b1) - s1 * (s1 * b2 - s2 * b1) + b0 * (s1 * s3 - s2 * s2)) / det
            var e = 0.0
            for (q in p) {
                val t = (q.tMs - t0) / 1000.0
                val dx = q.x - (x0 + vx * t); val dy = q.y - (y0 + vy * t + a * t * t)
                e += dx * dx + dy * dy
            }
            return Parabola(t0, x0.toFloat(), vx.toFloat(), y0.toFloat(), vy.toFloat(), a.toFloat(), Math.sqrt(e / n).toFloat())
        }
    }
}

/** Arco pronto para desenhar: a curva ajustada se ela explica bem os pontos, ou os próprios pontos. */
fun smoothArc(points: List<ArcPoint>, tolerance: Float): List<ArcPoint> {
    if (points.size < 5) return points
    val fit = Parabola.fit(points)
    if (fit == null || fit.error > tolerance || fit.a <= 0f) {
        // Bateu no aro ou a câmera girou: não é uma parábola só. Tira o tremor sem mudar o caminho.
        var p = points
        repeat(3) { p = p.mapIndexed { i, q -> if (i == 0 || i == p.lastIndex) q else ArcPoint((p[i - 1].x + 2 * q.x + p[i + 1].x) / 4, (p[i - 1].y + 2 * q.y + p[i + 1].y) / 4, q.tMs) } }
        return p
    }
    val a = points.first().tMs; val b = points.last().tMs
    return List(33) { i -> val t = a + (b - a) * i / 32; ArcPoint(fit.x(t), fit.y(t), t) }
}
