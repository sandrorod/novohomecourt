package app.chua.core

import kotlin.math.abs

/**
 * Estima quanto a imagem andou entre dois quadros (tripé esbarrado, celular na mão).
 * Compara os perfis de brilho por coluna e por linha; é barato e basta para translação.
 */
class CameraMotion(private val maxShift: Int = 24) {
    private var prevCols: FloatArray? = null
    private var prevRows: FloatArray? = null

    fun reset() { prevCols = null; prevRows = null }

    fun update(f: Frame): Pair<Float, Float> {
        val cols = FloatArray(f.w); val rows = FloatArray(f.h)
        // Só a parte de cima: é onde estão parede, tabela e teto, com pouca gente andando.
        val y0 = f.h / 12; val y1 = f.h * 6 / 10
        for (y in y0 until y1 step 2) {
            val o = y * f.w
            for (x in 0 until f.w) cols[x] += (f.y[o + x].toInt() and 255).toFloat()
        }
        for (y in 0 until f.h) {
            var s = 0f; val o = y * f.w
            var x = 0
            while (x < f.w) { s += (f.y[o + x].toInt() and 255); x += 2 }
            rows[y] = s
        }
        val c = gradient(cols); val r = gradient(rows)
        val pc = prevCols; val pr = prevRows
        prevCols = c; prevRows = r
        if (pc == null || pr == null || pc.size != c.size || pr.size != r.size) return 0f to 0f
        return match(pc, c, 0, c.size) to match(pr, r, y0, y1)
    }

    private fun gradient(a: FloatArray) = FloatArray(a.size) { i ->
        if (i == 0 || i == a.size - 1) 0f else a[i + 1] - a[i - 1]
    }

    private fun match(p: FloatArray, c: FloatArray, from: Int, to: Int): Float {
        fun cost(s: Int): Float {
            var sum = 0f; var n = 0
            for (i in (from + maxShift) until (to - maxShift)) { sum += abs(c[i + s] - p[i]); n++ }
            return if (n == 0) Float.MAX_VALUE else sum / n
        }
        var best = 0; var bc = cost(0); val zero = bc
        for (s in -maxShift..maxShift) { val k = cost(s); if (k < bc) { bc = k; best = s } }
        // Câmera parada é o caso normal: só aceita deslocamento se explicar bem melhor a imagem.
        if (best == 0 || bc > zero * 0.85f) return 0f
        if (abs(best) == maxShift) return best.toFloat()
        val l = cost(best - 1); val r = cost(best + 1); val d = l - 2 * bc + r
        return best + if (d > 0f) (0.5f * (l - r) / d).coerceIn(-0.5f, 0.5f) else 0f
    }
}
