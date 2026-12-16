package app.chua.core

import kotlin.math.*

/**
 * Câmera em relação à quadra. Origem no chão, embaixo do centro do aro; Y vai para dentro da quadra,
 * Z para cima e X positivo à esquerda de quem olha para a cesta. [f] vale para um aro de [w] pixels.
 */
class CourtView(val x: Float, val y: Float, val z: Float, val f: Float, val w: Float, val tilt: Float, val turn: Float, val roll: Float, val score: Float, val width: Int, val height: Int) {
    /**
     * Ponto do chão que aparece no pixel ([px], [py]) quando o aro está em [h]. A câmera pode ter girado
     * ou dado zoom desde a calibração: só o lugar dela é fixo, e o aro diz para onde está apontada agora.
     */
    fun ground(px: Float, py: Float, h: Hoop): Pt? {
        val ff = f * h.w / w; var a = tilt; var b = turn
        val d = norm(floatArrayOf(-x, -y, Courts.RIM - z)); val r = FloatArray(9)
        fun miss(a: Float, b: Float): Pair<Float, Float> { Courts.axes(a, b, roll, r); val q = FloatArray(3) { i -> r[i * 3] * d[0] + r[i * 3 + 1] * d[1] + r[i * 3 + 2] * d[2] }
            return if (q[2] < .05f) 1e4f to 1e4f else width / 2f + ff * q[0] / q[2] - h.cx to height / 2f + ff * q[1] / q[2] - h.cy }
        repeat(8) { val (u, v) = miss(a, b); val e = .002f; val (u1, v1) = miss(a + e, b); val (u2, v2) = miss(a, b + e)
            val j11 = (u1 - u) / e; val j21 = (v1 - v) / e; val j12 = (u2 - u) / e; val j22 = (v2 - v) / e; val det = j11 * j22 - j12 * j21; if (abs(det) < 1e-3f) return null
            a = (a - ((j22 * u - j12 * v) / det).coerceIn(-.3f, .3f)).coerceIn(-1.2f, 1.2f); b -= ((-j21 * u + j11 * v) / det).coerceIn(-.4f, .4f) }
        if (miss(a, b).let { hypot(it.first, it.second) } > 3f) return null
        Courts.axes(a, b, roll, r); val u = (px - width / 2f) / ff; val v = (py - height / 2f) / ff
        val gx = r[0] * u + r[3] * v + r[6]; val gy = r[1] * u + r[4] * v + r[7]; val gz = r[2] * u + r[5] * v + r[8]
        if (gz > -1e-3f) return null; val t = -z / gz
        return Pt(x + gx * t, y + gy * t).takeIf { abs(it.x) < 9.5f && it.y in -2.5f..16f }
    }
    private fun norm(v: FloatArray): FloatArray { val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); return FloatArray(3) { v[it] / n } }
}

/**
 * Descobre de onde a câmera olha a quadra: desenha em 3D as linhas e a tabela nas medidas oficiais,
 * com o aro preso no lugar em que foi visto, e procura a posição em que o desenho cai sobre as linhas da imagem.
 */
object Courts {
    const val RIM = 3.05f
    /** Nota mínima para confiar; abaixo disso o encaixe costuma ser coincidência. */
    const val GOOD = .7f
    private const val END = -1.575f

    private class Lines(val p: FloatArray, val d: FloatArray) { val n = p.size / 3 }
    private fun build(make: (MutableList<FloatArray>) -> Unit): Lines { val l = ArrayList<FloatArray>(); make(l); return Lines(FloatArray(l.size * 3) { l[it / 3][it % 3] }, FloatArray(l.size * 3) { l[it / 3][3 + it % 3] }) }
    private fun MutableList<FloatArray>.seg(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, step: Float) {
        val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0)); val n = max(2, (len / step).toInt())
        for (i in 0 until n) { val t = (i + .5f) / n; add(floatArrayOf(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t, (x1 - x0) / len, (y1 - y0) / len, (z1 - z0) / len)) } }
    private fun MutableList<FloatArray>.arc(cy: Float, r: Float, a0: Float, a1: Float, step: Float) { val n = max(3, (r * abs(a1 - a0) / step).toInt())
        for (i in 0 until n) { val t = a0 + (a1 - a0) * (i + .5f) / n; add(floatArrayOf(r * cos(t), cy + r * sin(t), 0f, -sin(t), cos(t), 0f)) } }
    private val floor = build { l -> val pi = PI.toFloat(); val c = acos(6.6f / 6.75f)
        l.seg(-7.5f, END, 0f, 7.5f, END, 0f, .25f); for (s in intArrayOf(-1, 1)) { l.seg(s * 7.5f, END, 0f, s * 7.5f, 12.4f, 0f, .35f); l.seg(s * 2.45f, END, 0f, s * 2.45f, 4.225f, 0f, .2f); l.seg(s * 6.6f, END, 0f, s * 6.6f, 1.415f, 0f, .25f) }
        l.seg(-2.45f, 4.225f, 0f, 2.45f, 4.225f, 0f, .2f); l.arc(4.225f, 1.8f, 0f, pi, .2f); l.arc(0f, 6.75f, c, pi - c, .25f); l.seg(-7.5f, 12.425f, 0f, 7.5f, 12.425f, 0f, .35f) }
    private val board = build { l -> val y = -.375f
        for (z in floatArrayOf(2.9f, 3.95f)) l.seg(-.9f, y, z, .9f, y, z, .12f); for (x in floatArrayOf(-.9f, .9f)) l.seg(x, y, 2.9f, x, y, 3.95f, .12f)
        l.seg(-.295f, y, 3.5f, .295f, y, 3.5f, .1f); for (x in floatArrayOf(-.295f, .295f)) l.seg(x, y, 3.05f, x, y, 3.5f, .1f) }

    /** Eixos da câmera por linhas: direita, baixo, frente. [turn] 0 = olhando para a linha de fundo. */
    internal fun axes(tilt: Float, turn: Float, roll: Float, o: FloatArray) {
        val st = sin(tilt); val ct = cos(tilt); val sp = sin(turn); val cp = cos(turn); val cr = cos(roll); val sr = sin(roll)
        val fx = sp * ct; val fy = -cp * ct; val rx = -cp; val ry = -sp
        // cima = direita × frente
        val ux = ry * st; val uy = -rx * st; val uz = rx * fy - ry * fx
        o[0] = rx * cr + ux * sr; o[1] = ry * cr + uy * sr; o[2] = uz * sr
        o[3] = -(ux * cr - rx * sr); o[4] = -(uy * cr - ry * sr); o[5] = -uz * cr
        o[6] = fx; o[7] = fy; o[8] = st
    }

    private class Try(val s: Float, val f: Float, val tilt: Float, val turn: Float, val k: Float, val roll: Float)

    private class Picture(fr: Frame, people: List<Seen>, val rim: Hoop) {
        val w = fr.w; val h = fr.h; val ok = BooleanArray(w * h); val gx = Array(3) { FloatArray(w * h) }; val gy = Array(3) { FloatArray(w * h) }
        val body = people.filter { it.y1 < h - 4 && it.y0 > 3 && it.h > .06f * h }
        val r = FloatArray(9); val cam = FloatArray(3); val len = max(w, h)
        init {
            for ((i, src) in listOf(fr.y, fr.u, fr.v).withIndex()) { val k = if (i == 0) .2f else .32f; val b = FloatArray(w * h)
                for (y in 1 until h - 1) for (x in 1 until w - 1) { val o = y * w + x; b[o] = k * ((src[o].toInt() and 255) + (src[o - 1].toInt() and 255) + (src[o + 1].toInt() and 255) + (src[o - w].toInt() and 255) + (src[o + w].toInt() and 255)) }
                for (y in 2 until h - 2) for (x in 2 until w - 2) { val o = y * w + x; gx[i][o] = b[o + 1] - b[o - 1]; gy[i][o] = b[o + w] - b[o - w]; ok[o] = true } }
            for (p in people) for (y in max(0, p.y0.toInt() - 2) until min(h, p.y1.toInt() + 3)) for (x in max(0, p.x0.toInt() - 2) until min(w, p.x1.toInt() + 3)) ok[y * w + x] = false
        }
        private fun edge(x: Float, y: Float, nx: Float, ny: Float): Float { val o = y.roundToInt() * w + x.roundToInt(); var m = 0f
            for (i in 0..2) { val v = abs(gx[i][o] * nx + gy[i][o] * ny); if (v > m) m = v }; return m }
        private var sum = 0f; private var cnt = 0
        /** Quanto as linhas desenhadas caem sobre bordas da imagem, descontando o que há dos lados. */
        private fun lines(l: Lines, f: Float, step: Int) { sum = 0f; cnt = 0; var i = 0
            while (i < l.n) { val j = i * 3; i += step
                val a = l.p[j] - cam[0]; val b = l.p[j + 1] - cam[1]; val c = l.p[j + 2] - cam[2]
                val z = r[6] * a + r[7] * b + r[8] * c; if (z < .6f) continue
                val u = w / 2f + f * (r[0] * a + r[1] * b + r[2] * c) / z; if (u < 7f || u > w - 8f) continue
                val v = h / 2f + f * (r[3] * a + r[4] * b + r[5] * c) / z; if (v < 7f || v > h - 8f) continue
                if (!ok[v.roundToInt() * w + u.roundToInt()]) continue
                val a2 = a + l.d[j] * .05f; val b2 = b + l.d[j + 1] * .05f; val c2 = c + l.d[j + 2] * .05f; val z2 = r[6] * a2 + r[7] * b2 + r[8] * c2; if (z2 < .6f) continue
                val du = w / 2f + f * (r[0] * a2 + r[1] * b2 + r[2] * c2) / z2 - u; val dv = h / 2f + f * (r[3] * a2 + r[4] * b2 + r[5] * c2) / z2 - v; val n = hypot(du, dv) + 1e-6f; val nx = -dv / n; val ny = du / n
                val on = max(edge(u, v, nx, ny), max(edge(u + nx, v + ny, nx, ny), edge(u - nx, v - ny, nx, ny)))
                val off = (edge(u + 4 * nx, v + 4 * ny, nx, ny) + edge(u - 4 * nx, v - 4 * ny, nx, ny) + edge(u + 6 * nx, v + 6 * ny, nx, ny) + edge(u - 6 * nx, v - 6 * ny, nx, ny)) / 4
                sum += min(on, 30f) / 30f - .8f * min(off, 30f) / 30f; cnt++ } }
        /** As pessoas precisam sair com altura de gente: isso amarra a inclinação e a distância. */
        private fun people(f: Float): Float { if (body.isEmpty()) return 0f; val e = FloatArray(body.size)
            for ((i, p) in body.withIndex()) { val u = (p.cx - w / 2f) / f; val v = (p.y1 - h / 2f) / f; val t = (p.y0 - h / 2f) / f
                val dx = r[0] * u + r[3] * v + r[6]; val dy = r[1] * u + r[4] * v + r[7]; val dz = min(-1e-4f, r[2] * u + r[5] * v + r[8]); val k = -cam[2] / dz
                val ux = r[0] * u + r[3] * t + r[6]; val uy = r[1] * u + r[4] * t + r[7]; val uz = r[2] * u + r[5] * t + r[8]
                val tall = cam[2] + uz * k * hypot(dx, dy) / hypot(ux, uy); e[i] = (if (tall < 1.3f) 1.3f - tall else if (tall > 2.1f) tall - 2.1f else 0f) / .3f }
            e.sort(); return min(e[e.size / 2], 1.5f) + .5f * e.sumOf { min(it, 1f).toDouble() }.toFloat() / e.size }
        fun place(f: Float, tilt: Float, turn: Float, k: Float, roll: Float): Boolean { axes(tilt, turn, roll, r); val z = f * .457f / (rim.w * k); val a = (rim.cx - w / 2f) * z / f; val b = (rim.cy - h / 2f) * z / f
            for (i in 0..2) cam[i] = (if (i == 2) RIM else 0f) - (a * r[i] + b * r[3 + i] + z * r[6 + i]); return cam[2] in .3f..9f && cam[1] > 1f && abs(cam[0]) < 22f }
        fun rate(f: Float, tilt: Float, turn: Float, k: Float, roll: Float, step: Int): Float {
            if (!place(f, tilt, turn, k, roll)) return -9f
            lines(floor, f, step); var s = if (cnt * step < 8) -.2f else sum * step / (cnt * step + 25f); lines(board, f, step); if (cnt * step >= 8) s += sum * step / (cnt * step + 8f)
            return s - .6f * people(f) }
    }

    /** [near]: encaixe anterior, para só conferir e afinar em volta dele, o que é bem mais rápido. */
    fun fit(fr: Frame, people: List<Seen>, rim: Hoop, keep: () -> Boolean = { true }): CourtView? {
        val p = Picture(fr, people, rim); val all = ArrayList<Try>(); val rad = (PI / 180).toFloat()
        for (fk in floatArrayOf(.7f, .8f, .95f, 1.1f, 1.3f, 1.6f, 1.9f)) { if (!keep()) return null
            var tilt = -20f; while (tilt <= 20f) { var turn = -100f; while (turn <= 100f) {
                val s = p.rate(fk * p.len, tilt * rad, turn * rad, 1f, 0f, 2)
                // Só vale testar outros tamanhos de aro onde a primeira tentativa já encaixa um pouco.
                if (s > -.1f) { if (s > 0f) all += Try(s, fk, tilt * rad, turn * rad, 1f, 0f); for (k in floatArrayOf(.92f, 1.08f)) { val q = p.rate(fk * p.len, tilt * rad, turn * rad, k, 0f, 2); if (q > 0f) all += Try(q, fk, tilt * rad, turn * rad, k, 0f) } }; turn += 4f }; tilt += 2.5f } }
        all.sortByDescending { it.s }; val seeds = ArrayList<Try>()
        for (t in all) { if (seeds.none { abs(it.turn - t.turn) < .12f && abs(it.tilt - t.tilt) < .06f && abs(it.f - t.f) < .2f }) seeds += t; if (seeds.size >= 16) break }
        val rnd = java.util.Random(1); fun g() = rnd.nextGaussian().toFloat()
        fun refine(t: Try, n: Int, from: Int): Try { var c = Try(p.rate(t.f * p.len, t.tilt, t.turn, t.k, t.roll, 1), t.f, t.tilt, t.turn, t.k, t.roll)
            for (i in from until from + n) { val z = if (i < 150) 1f else if (i < 400) .3f else .12f
                val f = c.f + g() * .06f * z; val a = c.tilt + g() * .03f * z; val b = c.turn + g() * .05f * z; val k = c.k + g() * .04f * z; val q = c.roll + g() * .012f * z
                if (f !in .5f..2.8f || k !in .8f..1.2f || abs(q) > .06f) continue
                val s = p.rate(f * p.len, a, b, k, q, 1); if (s > c.s) c = Try(s, f, a, b, k, q) }
            return c }
        val first = seeds.map { if (!keep()) return null; refine(it, 250, 0) }.sortedByDescending { it.s }.take(4).map { if (!keep()) return null; refine(it, 500, 250) }
        val b = first.maxByOrNull { it.s } ?: return null
        p.place(b.f * p.len, b.tilt, b.turn, b.k, b.roll)
        return CourtView(p.cam[0], p.cam[1], p.cam[2], b.f * p.len, rim.w, b.tilt, b.turn, b.roll, b.s, fr.w, fr.h)
    }
}
