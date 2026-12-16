package app.chua.core

import kotlin.math.sqrt

/** Notas de 0 a 100. Null = ainda não há dados suficientes. */
object Ratings {
    /** 70% de aproveitamento vale 100. Com poucos arremessos a nota é puxada para o meio. */
    fun aim(made: Int, total: Int): Int? =
        if (total < 10) null else pct(((made + 4f) / (total + 10f)) / 0.7f)

    /** Desvio do ângulo de saída: até 2° vale 100, 12° ou mais vale 0. */
    fun consistency(angles: List<Float>): Int? {
        if (angles.size < 8) return null
        val m = angles.average(); val sd = sqrt(angles.sumOf { (it - m) * (it - m) } / angles.size)
        return pct(1f - ((sd.toFloat() - 2f) / 10f))
    }
    fun volume(shotsIn7Days: Int): Int? = if (shotsIn7Days == 0) null else pct(shotsIn7Days / 300f)
    fun perMinute(best: Float?, top: Float): Int? = best?.let { pct(it / top) }

    private fun pct(v: Float) = (v * 100).toInt().coerceIn(0, 100)
}
