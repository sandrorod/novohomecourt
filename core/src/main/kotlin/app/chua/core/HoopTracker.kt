package app.chua.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Mantém o aro no lugar certo quando a câmera mexe. De um quadro para o outro compara um recorte
 * da tabela pixel a pixel, o que é exato. De tempos em tempos, e sempre que o aro se perde, quem
 * decide é a aparência marcada pela pessoa ([HoopLook]), que nunca é trocada: assim o erro não
 * acumula e o aro é reencontrado depois de um giro, de um zoom ou de um corte do vídeo.
 */
class HoopTracker(private var x: Float, private var y: Float, private val marked: Float, /** O modelo de visão aponta o aro de tempos em tempos. */ private val guided: Boolean = false) {
    private val global = CameraMotion()
    private var look: HoopLook? = null
    /** Tamanho do aro agora em relação ao marcado. */
    var scale = 1f; private set
    private var flip = false
    private var w = marked
    /** Largura do aro no quadro em que a aparência foi aprendida. */
    private var base = marked
    private var left = 0; private var up = 0; private var down = 0; private var step = 1; private var pw = 0; private var ph = 0
    private var ref: IntArray? = null
    private var refX = 0f
    private var refY = 0f
    private var lost = 0; private var age = 0
    /** Falso quando a tabela não foi reconhecida no último quadro. */
    var locked = true
        private set
    /** Salto ao reencontrar o aro num lugar diferente do previsto; zero no caso normal. */
    var jumpX = 0f; private set
    var jumpY = 0f; private set
    /** O salto deste quadro veio de reconhecer a tabela na imagem, e não de uma correção do modelo. */
    var found = false; private set

    /** Aprende a tabela num quadro qualquer, mesmo que não seja o primeiro que vai chegar. */
    fun learn(f: Frame) { look = HoopLook(f, x, y, marked); grab(f); first = State() }
    fun moveTo(nx: Float, ny: Float) { x = nx; y = ny; ref = null; look = null; scale = 1f; w = marked; flip = false }
    fun resetMotion() = global.reset()

    // ---- aro apontado pelo modelo de visão
    private class Past(val t: Long, val x: Float, val y: Float, val cx: Float, val cy: Float, val locked: Boolean)
    private val past = ArrayDeque<Past>(); private var cumX = 0f; private var cumY = 0f
    /** Giro acumulado da câmera, em pixels, sem contar as correções do aro. */
    val panX get() = cumX; val panY get() = cumY
    /** Motivo da última mudança de lugar, para os testes. */
    var why = ""; private set
    private var strikes = 0; private var blind = 0; private var agreed = 0
    private var pendX = 0f; private var pendY = 0f
    /**
     * [h] = aro que o modelo viu no quadro [f], que pode ter passado há alguns décimos de segundo; nulo se não viu.
     * Acerta a posição aos poucos se for quase a mesma e muda de vez se o aro estiver em outro lugar.
     */
    fun hint(f: Frame, h: Hoop?) {
        val p = past.lastOrNull { it.t <= f.tMs } ?: return; val sure = p.locked && locked
        if (h == null) { if (++blind >= 5 && locked) { locked = false; lost = 1 }; return }
        blind = 0
        val dx = h.cx - p.x; val dy = h.cy - p.y; val size = h.w / w
        if (sure && abs(dx) < .6f * w && abs(dy) < .6f * w && size in .75f.. 1.33f) {
            strikes = 0; agreed++
            // Cada caixa treme um ou dois pixels; a média de várias, não.
            val k = 1f / (agreed + 1).coerceAtMost(40); shift(k * dx, k * dy); w += k * (h.w - w); scale = w / marked; return }
        if (sure && ++strikes < 2) return
        strikes = 0; blind = 0; agreed = 1; why = "modelo tam %.0f (era %.0f)".format(h.w, w)
        if (abs(size - 1f) > .12f) { w = h.w; scale = w / marked }
        val nx = h.cx + cumX - p.cx; val ny = h.cy + cumY - p.cy; pendX += nx - x; pendY += ny - y
        // Aprende a tabela no quadro em que ela foi vista e segue a partir da posição de agora.
        x = h.cx; y = h.cy; grab(f); val l = look
        if (l == null || SIZES.none { k -> abs(k * base / h.w - 1f) < .2f && maxOf(l.score(f, x, y, k, false), l.score(f, x, y, k, true)) > .55f }) { look = HoopLook(f, x, y, h.w); base = h.w; flip = false }
        x = nx; y = ny; locked = true; lost = 0
        past.clear(); past.addLast(Past(f.tMs, h.cx, h.cy, p.cx, p.cy, true))
    }
    private fun shift(dx: Float, dy: Float) { x += dx; y += dy; refX += dx; refY += dy; pendX += dx; pendY += dy }

    fun update(f: Frame): Pair<Float, Float> {
        found = false; jumpX = pendX; jumpY = pendY; pendX = 0f; pendY = 0f
        val r = follow(f); past.addLast(Past(f.tMs, r.first, r.second, cumX, cumY, locked)); while (past.size > 90) past.removeFirst()
        return r
    }
    private fun follow(f: Frame): Pair<Float, Float> {
        val (gx, gy) = global.update(f); cumX += gx; cumY += gy
        val r = ref
        val l = look
        if (r == null || l == null) { learn(f); return x to y }
        val still = gx == 0f && gy == 0f
        gain = (1024 * max(1, seenLight) / max(1, light(f))).let { if (it in 1004..1044) 1024 else it.coerceIn(700, 1500) }
        var best = Match(0f, 0f, Float.MAX_VALUE)
        for ((sx, sy) in if (still) listOf(x to y) else listOf(x to y, x + gx to y + gy)) {
            val m = search(f, r, sx, sy, if (still) 4 else 7)
            if (m.cost < best.cost) best = m
        }
        locked = best.cost < 20f && alike(f, r, best.x, best.y) > .42f
        if (locked) {
            lost = 0
            // Tremor menor que um pixel é ruído: com tripé o aro fica cravado.
            if (abs(best.x - x) > 0.6f || abs(best.y - y) > 0.6f) { x = best.x; y = best.y }
            if (guided || ++age % 6 != 0) return x to y
            val s = l.score(f, x, y, scale, flip)
            if (s > .9f) l.complete(f, x, y, scale, flip)
            if (s > .66f) return x to y
            locked = false
        } else { x += gx; y += gy }
        if (lost++ % 2 == 0) relocate(f, l)
        return x to y
    }

    private inner class State { val r = ref; val w = this@HoopTracker.w; val rx = refX; val ry = refY; val sl = seenLight; val st = step; val l = left; val u = up; val d = down; val a = pw; val b = ph }
    private fun restore(s: State) { ref = s.r; w = s.w; refX = s.rx; refY = s.ry; seenLight = s.sl; step = s.st; left = s.l; up = s.u; down = s.d; pw = s.a; ph = s.b }
    private var first: State? = null

    private fun relocate(f: Frame, l: HoopLook) {
        // Um tamanho por vez, para não pesar.
        val turn = lost / 2; val k = SIZES[turn % SIZES.size]
        val hit = listOfNotNull(l.find(f, k, flip), if (turn % 3 == 2) l.find(f, k, !flip)?.takeIf { it.score > .88f } else null).maxByOrNull { it.score } ?: return
        // Na borda só um pedaço da tabela aparece, e um pedaço se parece com muita coisa.
        val size = base * hit.scale; val edge = minOf(hit.x, f.w - hit.x) < 1.3f * size || hit.y < 1.6f * size
        if (hit.score < (if (edge) .91f else if (guided) .86f else .83f)) return
        // Com o modelo por perto, a aparência só antecipa o que ele vai confirmar: tem de ser do tamanho já visto.
        if (guided && size / w !in .8f..1.25f) return
        why = "aparência %.2f tam %.0f".format(hit.score, size)
        found = true; jumpX += hit.x - x; jumpY += hit.y - y; x = hit.x; y = hit.y; flip = hit.flip; if (!guided || abs(size / w - 1f) > .12f) w = size; scale = w / marked
        locked = true; lost = 0; age = 0
        // Se o recorte original ainda encaixa, ele é mais exato que a miniatura.
        if (!guided && !flip && abs(scale - 1f) < .08f) first?.let { o ->
            val back = State(); restore(o); val px = hit.x; val py = hit.y
            gain = (1024 * max(1, seenLight) / max(1, light(f))).coerceIn(700, 1500)
            val m = search(f, ref!!, px, py, 4)
            if (m.cost < 20f && alike(f, ref!!, m.x, m.y) > .5f) { jumpX += m.x - x; jumpY += m.y - y; x = m.x; y = m.y; scale = 1f; return }
            restore(back) }
        grab(f)
    }

    private class Match(val x: Float, val y: Float, val cost: Float)

    private fun search(f: Frame, r: IntArray, sx: Float, sy: Float, radius: Int): Match {
        val bx = sx.roundToInt(); val by = sy.roundToInt()
        if (bx !in -left..f.w + left || by !in -down..f.h + up) return Match(sx, sy, 1e9f)
        var m = Float.MAX_VALUE; var mx = 0; var my = 0
        // Primeiro com poucos pontos, depois confirma em volta do melhor com todos.
        for (dy in -radius..radius) for (dx in -radius..radius) {
            val c = cost(f, r, bx + dx, by + dy, 3)
            if (c < m) { m = c; mx = dx; my = dy }
        }
        val rx = mx; val ry = my; m = Float.MAX_VALUE
        for (dy in ry - 1..ry + 1) for (dx in rx - 1..rx + 1) {
            val c = cost(f, r, bx + dx, by + dy)
            if (c < m) { m = c; mx = dx; my = dy }
        }
        fun sub(a: Float, b: Float): Float {
            val d = a - 2 * m + b
            return if (d > 0f && a < 1e6f && b < 1e6f) (0.5f * (a - b) / d).coerceIn(-0.5f, 0.5f) else 0f
        }
        val px = bx + mx + sub(cost(f, r, bx + mx - 1, by + my), cost(f, r, bx + mx + 1, by + my))
        val py = by + my + sub(cost(f, r, bx + mx, by + my - 1), cost(f, r, bx + mx, by + my + 1))
        return Match(px + refX, py + refY, m)
    }

    /** Brilho geral do quadro em relação ao do recorte. */
    private var gain = 1024; private var seenLight = 0
    private fun light(f: Frame): Int { var s = 0L; var i = 7; var n = 0; while (i < f.y.size) { s += f.y[i].toInt() and 255; n++; i += 37 }; return (s * 16 / max(1, n)).toInt() }

    private fun cost(f: Frame, r: IntArray, cx: Int, cy: Int, skip: Int = 1): Float {
        var sum = 0; var n = 0
        for (j in 0 until ph step skip) {
            val yy = cy - up + j * step
            if (yy < 0 || yy >= f.h) continue
            for (i in j % skip until pw step skip) {
                val xx = cx - left + i * step
                if (xx < 0 || xx >= f.w) continue
                val v = r[j * pw + i]
                if (v < 0) continue
                // Limite por pixel: a bola passando na frente da tabela quase não pesa.
                sum += min(45, abs(((f.y[yy * f.w + xx].toInt() and 255) * gain shr 10) - v)); n++
            }
        }
        return if (n * skip * skip < pw * ph * 0.35f) 1e9f else sum.toFloat() / n
    }

    /** Correlação do recorte com a imagem nesse lugar (1 = igual), sem ligar para brilho e contraste. */
    private fun alike(f: Frame, r: IntArray, x: Float, y: Float): Float {
        val cx = (x - refX).roundToInt(); val cy = (y - refY).roundToInt(); val c = Corr()
        for (j in 0 until ph) { val yy = cy - up + j * step; if (yy < 0 || yy >= f.h) continue
            for (i in 0 until pw) { val xx = cx - left + i * step; if (xx < 0 || xx >= f.w) continue
                val v = r[j * pw + i]; if (v >= 0) c.add(v, f.y[yy * f.w + xx].toInt() and 255) } }
        return if (c.n < pw * ph * .35f) 0f else c.value()
    }
    private class Corr { var n = 0; private var a = 0L; private var b = 0L; private var aa = 0L; private var bb = 0L; private var ab = 0L
        fun add(p: Int, q: Int) { n++; a += p; b += q; aa += p * p; bb += q * q; ab += p * q }
        fun value(): Float { val va = aa.toDouble() * n - a.toDouble() * a; val vb = bb.toDouble() * n - b.toDouble() * b; return if (va < 1 || vb < 1) 0f else ((ab.toDouble() * n - a.toDouble() * b) / sqrt(va * vb)).toFloat() } }

    private fun grab(f: Frame) {
        left = (2.2f * w).roundToInt(); up = (2.8f * w).roundToInt(); down = (0.9f * w).roundToInt(); step = max(1, (w / 14f).roundToInt()); pw = 2 * left / step + 1; ph = (up + down) / step + 1
        val cx = x.roundToInt(); val cy = y.roundToInt()
        refX = x - cx; refY = y - cy; seenLight = light(f)
        fun at(xx: Int, yy: Int) = if (xx < 0 || yy < 0 || xx >= f.w || yy >= f.h) -1 else f.y[yy * f.w + xx].toInt() and 255
        ref = IntArray(pw * ph) { k -> at(cx - left + (k % pw) * step, cy - up + (k / pw) * step) }
    }
    private companion object { val SIZES = floatArrayOf(1f, .88f, 1.13f, 1f, .78f, 1.28f) }
}
