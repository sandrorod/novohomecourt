package app.chua

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import app.chua.core.Chase
import app.chua.core.Frame
import app.chua.core.Players
import kotlin.math.abs
import kotlin.math.exp

/** O que vai em cima da cabeça de cada jogador. */
enum class PinStyle(val id: String, val title: String) { NAME("nome", "Nome"), CODE("j", "J1 e J2"), FILL("cor", "Só a cor") }

/** As cores dos dois jogadores, iguais na tela e no vídeo gravado. */
val PIN_COLORS = intArrayOf(0xFF3DD68C.toInt(), 0xFF4FB3FF.toInt())

/** Pino em cima da cabeça de cada jogador, como nos jogos de futebol. O mesmo desenho vai para a tela e para o vídeo. */
class Pins(private val store: Store) {
    private val chase = Chase(); private var last = -1L
    /** Nome de cada um; quem está em chamas; de quem é a vez (nulo: dos dois). */
    @Volatile var names: List<String> = emptyList(); @Volatile var turn: Int? = null; @Volatile var ready = true
    fun step(f: Frame) = chase.step(f)
    /** Depois de uma olhada do modelo no quadro [f]. */
    fun seen(p: Players, f: Frame) { val l = p.now; val t = l.firstOrNull()?.t ?: return; if (t == last || t != f.tMs) return; last = t; chase.seen(l, f) }
    fun reset() { chase.reset(); last = -1L }
    fun cut(t: Long) = chase.cut(t)

    /** Quem desenha guarda onde o pino estava: a correção do caminho entra macia, sem pulo. */
    inner class Brush {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = 0xE60D0E10.toInt() }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.BOLD); color = 0xFF0D0E10.toInt(); textAlign = Paint.Align.CENTER }
        private val at = Array(2) { FloatArray(2) }; private val seenAt = LongArray(2); private val tri = Path()
        private inner class Pin(val who: Int, val x: Float, val y: Float, val s: Float, val label: String, val w: Float) { var lx = x }

        /** [kx], [ky]: do quadro para a tela; [u]: um dp, em pixels do desenho; [t]: hora do quadro. */
        fun paint(c: Canvas, fw: Int, fh: Int, kx: Float, ky: Float, u: Float, t: Long) { if (!ready) return
            val style = store.pin; val now = SystemClock.uptimeMillis(); val l = ArrayList<Pin>(2)
            for (who in 0..1) { val s = chase.at(who, t); if (s == null || s.x < 0 || s.x > fw) { seenAt[who] = 0; continue }
                val x = s.x * kx; val y = s.y * ky; val p = at[who]; val gap = now - seenAt[who]
                if (gap > 400 || abs(p[0] - x) > s.h * kx) { p[0] = x; p[1] = y } else { val k = 1 - exp(-gap / 70f); p[0] += (x - p[0]) * k; p[1] += (y - p[1]) * k }; seenAt[who] = now
                val size = (s.h * ky * .085f).coerceIn(7 * u, 12 * u) * if (style == PinStyle.FILL) 1.35f else 1f
                val label = when (style) { PinStyle.FILL -> ""; PinStyle.CODE -> "J${who + 1}"; PinStyle.NAME -> names.getOrNull(who).orEmpty().let { n -> if (n.length > 14) n.substringBefore(' ').take(14) else n } }
                text.textSize = 13 * u; val room = if (label.isEmpty()) size * 1.4f else size * 1.4f + 22 * u
                // Cabeça no alto da imagem: o pino desce o que for preciso para continuar à vista.
                l += Pin(who, p[0], (p[1] - 6 * u).coerceAtLeast(room + 2 * u), size, label, if (label.isEmpty()) 0f else text.measureText(label) + 16 * u) }
            // Colados na marcação: os nomes se afastam, as pontas ficam em cada um.
            if (l.size == 2 && l[0].w > 0) { val (a, b) = l.sortedBy { it.x }; val lack = (a.w + b.w) / 2 + 4 * u - (b.x - a.x); if (lack > 0 && abs(a.y - b.y) < 26 * u) { a.lx -= lack / 2; b.lx += lack / 2 } }
            for (q in l) { val soft = turn != null && turn != q.who; val color = PIN_COLORS[q.who]; val a = if (soft) 120 else 255
                tri.rewind(); tri.moveTo(q.x, q.y); tri.lineTo(q.x - q.s, q.y - q.s * 1.4f); tri.lineTo(q.x + q.s, q.y - q.s * 1.4f); tri.close()
                edge.strokeWidth = 3 * u; edge.alpha = if (soft) 90 else 230; c.drawPath(tri, edge); fill.color = color; fill.alpha = a; c.drawPath(tri, fill)
                if (q.w > 0) { val half = q.w / 2; val cx = q.lx.coerceIn(half + 2 * u, (fw * kx - half - 2 * u).coerceAtLeast(half + 2 * u)); val low = q.y - q.s * 1.4f - 2 * u; val r = RectF(cx - half, low - 20 * u, cx + half, low)
                    c.drawRoundRect(r, 6 * u, 6 * u, edge); fill.color = color; fill.alpha = a; c.drawRoundRect(r, 6 * u, 6 * u, fill); text.textSize = 13 * u; c.drawText(q.label, cx, low - 5.4f * u, text) } } }
    }
}
