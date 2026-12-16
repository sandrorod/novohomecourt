package app.chua

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Bola em chamas: três cestas seguidas acendem, um erro apaga. As mesmas chamas servem para a tela e para o vídeo gravado. */
object Fire {
    /** A partir de quantas cestas seguidas a bola pega fogo. */
    const val STREAK = 3
    class Flame(val x: Float, val y: Float, val r: Float, val color: Int, val alpha: Float)

    private fun hash(i: Int, k: Long): Float { var h = (i * 374761393L + k * 668265263L) xor 0x5bd1e995L; h = (h xor (h ushr 13)) * 1274126177L; return ((h ushr 8) and 0xFFFF).toFloat() / 65535f }

    /**
     * Línguas de fogo em volta de uma bola de raio [r] em ([x], [y]) que anda na direção ([dx], [dy]):
     * nascem na borda, sobem e ficam para trás, do amarelo quase branco ao vermelho. Da mais velha para a mais nova.
     */
    fun flames(x: Float, y: Float, r: Float, dx: Float, dy: Float, tMs: Long): List<Flame> {
        val n = hypot(dx, dy); val bx = if (n > 1e-3f) -dx / n else 0f; val by = if (n > 1e-3f) -dy / n else 1f
        val out = ArrayList<Flame>(28)
        for (i in 0 until 26) {
            val period = 380 + (i % 5) * 45; val phase = (i * 0.618f) % 1f; val c = tMs / period.toFloat() + phase
            val life = c % 1f; val cycle = c.toLong()
            val a = hash(i, cycle) * 2 * PI.toFloat(); val spread = .55f + hash(i + 99, cycle) * .6f
            val sx = x + cos(a) * r * .8f; val sy = y + sin(a) * r * .8f
            val reach = r * (1.2f + 2.4f * spread) * life
            val sway = sin((tMs / 90f) + i) * r * .25f * life
            val px = sx + bx * reach - by * sway; val py = sy + by * reach + bx * sway - r * 1.1f * life
            val size = r * (.62f * (1 - life) + .14f) * (.8f + .4f * spread)
            val color = when { life < .22f -> 0xFFFFF4B0.toInt(); life < .45f -> 0xFFFFC233.toInt(); life < .7f -> 0xFFFF7A1A.toInt(); else -> 0xFFE0381C.toInt() }
            out += Flame(px, py, size, color, ((1 - life) * .95f).coerceIn(0f, 1f))
        }
        return out.sortedBy { -it.r }
    }
}
