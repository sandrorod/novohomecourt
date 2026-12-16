package app.chua.core

import kotlin.math.max
import kotlin.math.min

/** Quando olhar a cena com o modelo e se basta o recorte em volta do aro, quatro vezes mais rápido que a imagem toda. */
class Looks {
    private var any = -9999L; private var full = -9999L
    val last get() = any
    enum class What { NONE, NEAR, FULL }
    /** Com a bola no ar, quase só o recorte; sem nada acontecendo, a imagem toda duas vezes por segundo (jogadores, bola na mão) e o recorte no meio. */
    fun next(t: Long, busy: Boolean): What {
        if (t < any) reset()
        return if (t - full >= if (busy) 600 else 420) What.FULL else if (t - any >= if (busy) 60 else 120) What.NEAR else What.NONE
    }
    fun did(t: Long, w: What) { any = t; if (w == What.FULL) full = t }
    fun reset() { any = -9999L; full = -9999L }

    companion object {
        /** Vídeo da galeria: quanto a análise pode correr na frente do que se vê. É o tempo da contagem regressiva. */ const val MAX = 3000L
        /** Com menos folga que isto não se espera mais pelo modelo. */ const val MIN = 400L
        /** Recorte em volta do aro: x, y, largura e altura. O aro fica um pouco abaixo do meio, com espaço para o arco. */
        fun around(h: Hoop, w: Int, hh: Int): IntArray {
            val side = min(max(320f, 9 * h.w), max(w, hh).toFloat()).toInt(); val cw = min(side, w); val ch = min(side, hh)
            return intArrayOf((h.cx - cw / 2).toInt().coerceIn(0, w - cw), (h.cy - .62f * ch).toInt().coerceIn(0, hh - ch), cw, ch)
        }
        /** Só o que coube inteiro no recorte; jogador cortado ao meio atrapalha mais do que ajuda. */
        fun keep(b: Seen, c: IntArray, w: Int, h: Int) = b.kind != Kind.PLAYER && (c[0] == 0 || b.x0 >= c[0] + 3) && (c[1] == 0 || b.y0 >= c[1] + 3) && (c[0] + c[2] >= w || b.x1 <= c[0] + c[2] - 3) && (c[1] + c[3] >= h || b.y1 <= c[1] + c[3] - 3)
    }
}
