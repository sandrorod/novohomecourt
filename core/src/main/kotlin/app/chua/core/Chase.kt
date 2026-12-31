package app.chua.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Onde está a cabeça de cada jogador em cada quadro, para o pino andar colado nele.
 *
 * O modelo só olha a imagem toda a cada meio segundo, e a resposta chega atrasada. Entre uma olhada e outra, um pedaço
 * da imagem (cabeça e ombros) é procurado perto de onde estava. Quando a olhada chega, o caminho já percorrido é corrigido.
 */
class Chase {
    /** Meio da cabeça, alto do corpo e altura dele, em pixels do quadro. */
    class Spot(val t: Long, val x: Float, val y: Float, val h: Float)
    private class Track { val path = ArrayDeque<Spot>(); var look: Look? = null; var seenAt = -1L; var vx = 0f; var vy = 0f }
    /** O pedaço procurado: brilho e cor de uma grade de pontos em volta da cabeça. */
    private class Look(val y: IntArray, val u: IntArray, val v: IntArray)
    private val tracks = Array(2) { Track() }

    /** Hora de cada corte do vídeo. */ private val cuts = ArrayList<Long>()
    private fun part(t: Long) = cuts.count { it <= t }

    @Synchronized fun reset() { for (i in 0..1) tracks[i] = Track(); cuts.clear() }
    /** Corte em [t]: o que veio antes continua guardado, porque a tela ainda vai mostrar; a cena nova começa do zero. */
    @Synchronized fun cut(t: Long) { cuts += t; for (k in tracks) { while (k.path.isNotEmpty() && k.path.last().t >= t) k.path.removeLast(); k.look = null; k.seenAt = -1L; k.vx = 0f; k.vy = 0f } }

    /** Uma olhada do modelo, feita no quadro [f]. */
    @Synchronized fun seen(l: List<Players.Found>, f: Frame) { for (q in l) { val k = tracks[q.who]; if (q.t <= k.seenAt) continue
        val s = Spot(q.t, q.box.cx, q.box.y0, q.box.h); val was = k.at(q.t)
        if (part(q.t) != part(f.tMs)) continue
        if (was == null || k.path.isEmpty() || k.seenAt < 0 || q.t - k.path.last().t > GONE || q.t - k.seenAt > GONE) { while (k.path.isNotEmpty() && k.path.last().t >= q.t) k.path.removeLast(); k.path += s; k.vx = 0f; k.vy = 0f }
        else { val dx = s.x - was.x; val dy = s.y - was.y; val from = k.seenAt
            // Entre a olhada anterior e esta, a correção entra aos poucos; daí em diante, inteira.
            for (i in k.path.indices) { val p = k.path[i]; if (p.t <= from) continue; val z = if (p.t >= q.t) 1f else (p.t - from) / (q.t - from).toFloat(); k.path[i] = Spot(p.t, p.x + dx * z, p.y + dy * z, p.h + (s.h - p.h) * z) }
            if (k.path.last().t < q.t) k.path += s }
        read(f, s.x, s.y, s.h)?.let { k.look = it }; k.seenAt = q.t } }

    /** Um quadro novo: anda com cada jogador. */
    @Synchronized fun step(f: Frame) { for (k in tracks) { val a = k.path.lastOrNull() ?: continue; if (f.tMs <= a.t) continue
        if (f.tMs - k.seenAt > GONE) { k.look = null; continue }
        val look = k.look ?: continue; val dt = (f.tMs - a.t).coerceAtMost(200) / 33f; val gx = a.x + k.vx * dt; val gy = a.y + k.vy * dt
        val r = .10f * a.h * dt.coerceIn(1f, 3f); var best = Float.MAX_VALUE; var bx = gx; var by = gy
        fun search(cx: Float, cy: Float, rx: Float, ry: Float, n: Int, m: Int) { for (i in -n..n) for (j in -m..m) { val x = cx + rx * i / n; val y = cy + ry * j / m
            // Na dúvida, fica com o que está mais perto de onde ele ia.
            val c = cost(f, look, x, y, a.h) + 5f * (abs(x - gx) + abs(y - gy)) / (r + 1f); if (c < best) { best = c; bx = x; by = y } } }
        search(gx, gy, r, r * .6f, 4, 2); val cx = bx; val cy = by; search(cx, cy, r / 5, r / 5, 2, 2)
        // Alguém passou na frente ou a imagem borrou: segue reto, cada vez mais devagar, até a próxima olhada.
        if (best > LOST) { bx = gx; by = gy; k.vx *= .8f; k.vy *= .8f } else { k.vx = .6f * k.vx + .4f * (bx - a.x) / dt; k.vy = .6f * k.vy + .4f * (by - a.y) / dt }
        k.path += Spot(f.tMs, bx.coerceIn(0f, f.w - 1f), by.coerceIn(0f, f.h - 1f), a.h); while (k.path.first().t < f.tMs - KEEP) k.path.removeFirst() } }

    /** Onde o jogador [who] estava em [t]; nulo se ele não estava na imagem. */
    @Synchronized fun at(who: Int, t: Long): Spot? { val k = tracks[who]; val s = k.at(t) ?: return null; return s.takeIf { abs(t - s.t) <= HOLD } }

    private fun Track.at(t: Long): Spot? { val i = path.indexOfLast { it.t <= t }; val a = path.getOrNull(i)?.takeIf { part(it.t) == part(t) }; val b = path.getOrNull(i + 1)?.takeIf { part(it.t) == part(t) }
        // Começo da cena, ou ele sumiu e voltou: o pino aparece um instante antes de a olhada chegar.
        if (a == null || b != null && b.t - a.t > HOLD && t - a.t > HOLD) return b?.takeIf { it.t - t < 700 }?.let { Spot(t, it.x, it.y, it.h) }
        if (b == null || b.t - a.t > HOLD) return a; val z = (t - a.t) / (b.t - a.t).toFloat(); return Spot(t, a.x + (b.x - a.x) * z, a.y + (b.y - a.y) * z, a.h + (b.h - a.h) * z) }

    private inline fun grid(x: Float, y: Float, h: Float, each: (Int, Int, Int) -> Unit) { var n = 0
        for (j in 0 until ROWS) for (i in 0 until COLS) each(n++, (x + (i - (COLS - 1) / 2f) * .034f * h).roundToInt(), (y + (.02f + .034f * j) * h).roundToInt()) }
    private fun read(f: Frame, x: Float, y: Float, h: Float): Look? { if (f.y.isEmpty() || h < 24f) return null; val a = IntArray(ROWS * COLS); val b = IntArray(ROWS * COLS); val c = IntArray(ROWS * COLS)
        grid(x, y, h) { n, px, py -> val qx = px.coerceIn(0, f.w - 1); val qy = py.coerceIn(0, f.h - 1); val z = qy * f.w + qx; a[n] = f.y[z].toInt() and 255; b[n] = f.u[z].toInt() and 255; c[n] = f.v[z].toInt() and 255 }
        return Look(a, b, c) }
    /** Diferença média por ponto, sem contar a mudança geral de luz. */
    private fun cost(f: Frame, l: Look, x: Float, y: Float, h: Float): Float { var sum = 0; var m = 0
        grid(x, y, h) { n, px, py -> if (px in 0 until f.w && py in 0 until f.h) { sum += (f.y[py * f.w + px].toInt() and 255) - l.y[n]; m++ } }
        if (m < ROWS * COLS / 2) return Float.MAX_VALUE; val lift = sum / m; var d = 0
        grid(x, y, h) { n, px, py -> if (px in 0 until f.w && py in 0 until f.h) { val z = py * f.w + px
            d += abs((f.y[z].toInt() and 255) - l.y[n] - lift) + 2 * abs((f.u[z].toInt() and 255) - l.u[n]) + 2 * abs((f.v[z].toInt() and 255) - l.v[n]) } }
        return d / m.toFloat() + abs(lift) * .2f }

    private companion object { const val COLS = 9; const val ROWS = 11; /** Sem ser visto por mais que isso, o pino some. */ const val GONE = 1800L; const val HOLD = 500L; const val KEEP = 6000L; const val LOST = 46f }
}
