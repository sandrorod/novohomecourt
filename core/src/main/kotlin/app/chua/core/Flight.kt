package app.chua.core

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Voo livre visto por uma câmera qualquer, em larguras de aro a partir do aro (y cresce para baixo) e segundos desde [t0]:
 * x = (p0 + p1·t) / (1 + q·t) e y = (r0 + r1·t + r2·t²) / (1 + q·t). O [q] é a perspectiva: a bola que se afasta da câmera encolhe.
 */
class Flight(val t0: Long, private val p0: Double, private val p1: Double, private val r0: Double, private val r1: Double, private val r2: Double, private val q: Double) {
    private fun s(t: Long) = (t - t0) / 1000.0
    private fun d(t: Long) = (1 + q * s(t)).coerceAtLeast(.2)
    fun x(t: Long) = ((p0 + p1 * s(t)) / d(t)).toFloat()
    fun y(t: Long): Float { val z = s(t); return ((r0 + r1 * z + r2 * z * z) / d(t)).toFloat() }
    fun off(p: ArcPoint) = hypot(x(p.tMs) - p.x, y(p.tMs) - p.y)

    companion object {
        /** Ajuste por mínimos quadrados. Com [flat], sem perspectiva. */
        fun fit(p: List<ArcPoint>, flat: Boolean = false): Flight? {
            val n = if (flat) 5 else 6; if (p.size < 4) return null; val t0 = p.first().tMs; if (p.last().tMs - t0 < 120) return null
            val m = Array(n) { DoubleArray(n + 1) }
            fun add(c: DoubleArray, v: Double) { for (i in 0 until n) { for (j in 0 until n) m[i][j] += c[i] * c[j]; m[i][n] += c[i] * v } }
            for (a in p) { val t = (a.tMs - t0) / 1000.0; val x = a.x.toDouble(); val y = a.y.toDouble()
                add(doubleArrayOf(1.0, t, 0.0, 0.0, 0.0, -t * x).copyOf(n), x); add(doubleArrayOf(0.0, 0.0, 1.0, t, t * t, -t * y).copyOf(n), y) }
            if (!flat) m[5][5] += .04 * p.size // sem curvatura para medir a perspectiva, fica perto de nenhuma
            for (i in 0 until n) { val k = (i until n).maxBy { abs(m[it][i]) }; if (abs(m[k][i]) < 1e-9) return null; val z = m[i]; m[i] = m[k]; m[k] = z
                for (r in 0 until n) if (r != i) { val f = m[r][i] / m[i][i]; for (c in i..n) m[r][c] -= f * m[i][c] } }
            val v = DoubleArray(n) { m[it][n] / m[it][it] }; val q = if (flat) 0.0 else v[5]; val end = (p.last().tMs - t0) / 1000.0
            if (1 + q * end < .25 || 1 + q * end > 6) return if (flat) null else fit(p, true)
            return Flight(t0, v[0], v[1], v[2], v[3], v[4], q)
        }

        /** Passa por três pontos, sem perspectiva. */
        private fun through(a: ArcPoint, b: ArcPoint, c: ArcPoint): Flight? {
            val u = (b.tMs - a.tMs) / 1000.0; val v = (c.tMs - a.tMs) / 1000.0; if (u < .05 || v - u < .05) return null
            val r2 = ((c.y - a.y) / v - (b.y - a.y) / u) / (v - u); return Flight(a.tMs, a.x.toDouble(), (c.x - a.x) / v, a.y.toDouble(), (b.y - a.y) / u - r2 * u, r2, 0.0)
        }
        private const val G = 9.81 / .457 / 2 // metade da gravidade, em larguras de aro

        /**
         * O arco de um arremesso decidido, da saída da mão até o aro, ou vazio se não dá para saber qual foi.
         * [pts]: tudo o que pode ser a bola, com drible, passe e mão no meio. [rim]: instante em que chegou à altura do aro.
         * [held]: última vez em que a bola foi vista com alguém antes do alto da curva.
         */
        fun trace(pts: List<ArcPoint>, rim: Long, held: ArcPoint?): List<ArcPoint> {
            val l = pts.filter { it.tMs in rim - 2000..rim + 90 && (held == null || it.tMs > held.tMs) }.sortedBy { it.tMs }
            var best: Flight? = null; var score = 0.0
            if (l.size >= 5) {
                val step = (l.size + 33) / 34; val c = l.filterIndexed { i, _ -> i % step == 0 || i == l.lastIndex }
                for (i in c.indices) for (j in i + 1 until c.size) for (k in j + 1 until c.size) {
                    val f = through(c[i], c[j], c[k]) ?: continue; if (f.r2 !in .3 * G..7 * G) continue
                    // Precisa chegar ao aro, caindo.
                    if (abs(f.x(rim)) > 2.6f || f.y(rim) !in -2.2f..2.2f || f.r1 + 2 * f.r2 * f.s(rim) < 0) continue
                    var s = 0.0; for (p in c) { val e = f.off(p); if (e < TOL) s += 1 - .6 * e / TOL }
                    if (s > score) { score = s; best = f } }
            }
            var f = best ?: return emptyList(); var mine = l.filter { f.off(it) < TOL * 1.4f }
            repeat(4) { val n = fit(mine) ?: return@repeat; val z = l.filter { n.off(it) < TOL }; if (z.size + 1 >= mine.size || z.size >= 6) { f = n; mine = z } }
            // De trás para a frente: o voo acaba (na mão) quando a bola deixa de seguir a curva.
            val run = ArrayDeque<ArcPoint>(); var lost = 0; var lostAt = 0L
            for (p in l.reversed()) { if (f.off(p) < TOL) { run.addFirst(p); lost = 0 } else if (run.isNotEmpty()) { if (lost++ == 0) lostAt = p.tMs; if (lost >= 3 && lostAt - p.tMs >= 60) break } }
            if (run.size < 4) return emptyList(); fit(run.toList())?.let { if (run.count { p -> it.off(p) < TOL } >= run.size * .8) f = it }
            var a = run.first().tMs
            // Notada tarde, ou saiu por cima da imagem: a curva volta até a mão em que a bola foi vista por último.
            if (held != null && a - held.tMs in 90..1200) {
                val g = fit(List(1 + run.size / 5) { ArcPoint(held.x, held.y, held.tMs + 50 + it) } + run)?.takeIf { n -> run.count { n.off(it) < TOL } >= run.size * .8 && n.r2 > 0 }
                if (g != null) { f = g; a = held.tMs + 60 } else while (a - 30 > held.tMs + 60 && f.y(a - 30) < held.y - .2f && f.y(a - 30) > f.y(a) - .02f) a -= 30 }
            // Até a altura do aro, ou até onde a bola foi vista (bateu na tabela antes).
            val end = run.last().tMs; var b = run.minBy { f.y(it.tMs) }.tMs; while (b < end + 180 && b < rim + 250 && f.y(b) < -.05f) b += 10
            // Só a descida não é um arco: melhor não desenhar do que deixar um risco.
            val l2 = draw(f, a, b); return if (l2.isEmpty() || l2.first().y - l2.minOf { it.y } < .2f) emptyList() else l2
        }

        /**
         * A bola quase não foi vista no ar (saiu por cima da imagem, passou na frente das árvores): liga a mão ao aro pelos
         * poucos pontos que há. [made]: entrou, então passou pelo centro do aro em [rim].
         */
        fun bridge(pts: List<ArcPoint>, held: ArcPoint, rim: Long, made: Boolean): List<ArcPoint> {
            if (rim - held.tMs !in 450..1900) return emptyList()
            var mid = pts.filter { it.tMs in held.tMs + 90..rim - 40 }; val a = List(2) { ArcPoint(held.x, held.y, held.tMs + 50 + it) }; val b = if (made) List(2) { ArcPoint(0f, -.05f, rim - it) }.reversed() else emptyList()
            while (mid.size >= 2 || made && mid.isNotEmpty()) { val f = fit(a + mid + b, true) ?: return emptyList(); val w = mid.maxBy { f.off(it) }
                if (f.off(w) < .45f && f.off(a[0]) < .6f && (b.isEmpty() || f.off(b[0]) < .5f)) return if (f.r2 in .25 * G..6 * G && abs(f.x(rim)) < 1.8f && abs(f.y(rim)) < 1.2f) draw(f, held.tMs + 60, rim) else emptyList()
                mid = mid - w }
            return emptyList()
        }

        /**
         * A bola nunca foi vista na mão, mas sabe-se onde o arremessador estava: ([x], [y]) é o alto da cabeça dele.
         * Procura a hora da saída que melhor explica a bola vista no ar. Precisa de dois pontos ou mais concordando, e da
         * maioria deles; senão fica vazio, porque um arco inventado é pior do que nenhum.
         */
        fun fromBody(pts: List<ArcPoint>, x: Float, y: Float, to: ArcPoint, air: Long?): List<ArcPoint> {
            var best = emptyList<ArcPoint>(); var score = 0f
            for (d in 500L..1700L step 50) {
                if (air != null && abs(d - air) > 350) continue
                val t = to.tMs - d; val seen = pts.filter { it.tMs in t + 80..to.tMs - 30 && it.y < y + .5f }; if (seen.size < 2) continue
                val l = pitch(seen, ArcPoint(x, y, t), to); if (l.isEmpty() || l.minOf { it.y } > -.4f) continue
                val off = seen.map { q -> val c = l.minBy { abs(it.tMs - q.tMs) }; hypot(c.x - q.x, c.y - q.y) }; val ok = off.filter { it < .8f }
                if (ok.size < 2 || ok.size < seen.size * .6f) continue
                val v = ok.size - ok.average().toFloat(); if (v > score) { score = v; best = l } }
            return best
        }

        /**
         * Da mão [hand] até o ponto [to] do aro, pela gravidade: serve quando a câmera viu pouco do voo (a bola passou do
         * alto da imagem, ou só a descida foi vista). A curvatura vem dos pontos vistos que concordam com ela; sem nenhum, a da gravidade.
         */
        fun pitch(pts: List<ArcPoint>, hand: ArcPoint, to: ArcPoint): List<ArcPoint> {
            val T = (to.tMs - hand.tMs) / 1000.0; if (T !in .4..2.2) return emptyList()
            // Cada eixo: reta da mão ao aro mais uma curvatura (gravidade em y; em x, a perspectiva da bola que se afasta).
            var use = pts.filter { it.tMs in hand.tMs + 80..to.tMs - 20 }; var g = G; var c = 0.0
            fun at(t: Double) = ArcPoint((hand.x + (to.x - hand.x) * t / T + c * (t * t - T * t)).toFloat(), (hand.y + (to.y - hand.y) * t / T + g * (t * t - T * t)).toFloat(), hand.tMs + (t * 1000).toLong())
            repeat(3) { if (use.size < 2) return@repeat; var ny = 0.0; var nx = 0.0; var den = 0.0
                for (p in use) { val t = (p.tMs - hand.tMs) / 1000.0; val a = t * t - T * t
                    ny += (p.y - hand.y - (to.y - hand.y) * t / T) * a; nx += (p.x - hand.x - (to.x - hand.x) * t / T) * a; den += a * a }
                if (den > 1e-9) { g = (ny / den).coerceIn(.35 * G, 3.5 * G); c = (nx / den).coerceIn(-3.0, 3.0) }
                use = use.filter { p -> val q = at((p.tMs - hand.tMs) / 1000.0); hypot(q.x - p.x, q.y - p.y) < TOL * 1.8f } }
            val n = ((to.tMs - hand.tMs) / 30).toInt().coerceIn(8, 60); val l = List(n + 1) { at(T * it / n) }
            // A bola sobe antes de descer: sem ganho de altura não é um arremesso.
            return l.takeIf { hand.y - l.minOf { it.y } > .5f } ?: emptyList()
        }

        /**
         * Puxa a curva [arc] para cima dos pontos em que a bola foi mesmo vista. A parábola erra um pouco quando a câmera anda
         * ou a lente deforma; a diferença, alisada no tempo, corrige isso sem perder a forma de um voo só.
         */
        fun snap(arc: List<ArcPoint>, pts: List<ArcPoint>): List<ArcPoint> {
            if (arc.size < 4) return arc
            fun at(t: Long): Pair<Float, Float> { val k = arc.indexOfLast { it.tMs <= t }.coerceIn(0, arc.size - 2); val a = arc[k]; val b = arc[k + 1]; val u = (t - a.tMs).toFloat() / (b.tMs - a.tMs).coerceAtLeast(1); return a.x + (b.x - a.x) * u to a.y + (b.y - a.y) * u }
            class Gap(val t: Long, val x: Float, val y: Float)
            val near = pts.filter { it.tMs in arc.first().tMs..arc.last().tMs }.map { p -> val (x, y) = at(p.tMs); Gap(p.tMs, p.x - x, p.y - y) }.filter { hypot(it.x, it.y) < 2.4f }
            // Só vale o que os vizinhos confirmam: um ponto sozinho fora da curva é outra coisa que parecia bola.
            val sure = near.filter { g -> val by = near.filter { it !== g && abs(it.t - g.t) < 220 }; hypot(g.x, g.y) < .25f || by.count { hypot(it.x - g.x, it.y - g.y) < .5f + abs(it.t - g.t) / 160f } * 2 > by.size && by.isNotEmpty() }
            if (sure.size < 3) return arc
            for (k in listOf(1f, .6f, .3f)) {
                val l = arc.map { a -> var sx = 0f; var sy = 0f; var sw = .15f
                    for (g in sure) { val d = (g.t - a.tMs) / 90f; val e = kotlin.math.exp(-d * d / 2); sx += e * g.x; sy += e * g.y; sw += e }
                    ArcPoint(a.x + k * sx / sw, a.y + k * sy / sw, a.tMs) }
                val top = l.indices.minBy { l[it].y }
                if ((1..top).none { l[it].y > l[it - 1].y + .06f } && (top + 1 until l.size).none { l[it].y < l[it - 1].y - .06f }) return l }
            return arc
        }

        /** Parte da bola vista durante o arco que está mesmo perto dele: abaixo da metade, a curva é outra coisa. */
        fun match(arc: List<ArcPoint>, pts: List<ArcPoint>): Float { if (arc.isEmpty()) return 0f
            val l = pts.filter { it.tMs in arc.first().tMs + 30..arc.last().tMs - 30 }; if (l.size < 3) return 1f
            return l.count { q -> val c = arc.minBy { abs(it.tMs - q.tMs) }; hypot(c.x - q.x, c.y - q.y) < 1.6f }.toFloat() / l.size }

        /** Começo do arco que ficou de fora: a bola vista subindo logo antes dele, até a mão. */
        fun grow(arc: List<ArcPoint>, pts: List<ArcPoint>, from: Long): List<ArcPoint> {
            if (arc.size < 4) return arc; val l = ArrayDeque(arc)
            for (p in pts.filter { it.tMs in from..arc.first().tMs - 20 }.sortedByDescending { it.tMs }) { val a = l.first(); val dt = a.tMs - p.tMs; if (dt > 260) break
                if (p.y < a.y + .05f || hypot(p.x - a.x, p.y - a.y) > .5f + dt / 45f || abs(p.x - a.x) > .4f + dt / 60f) continue; l.addFirst(p) }
            return l.toList()
        }

        /** O que já se sabe do arco com a bola ainda no ar: só o trecho que segue a mesma curva até agora. */
        fun rising(pts: List<ArcPoint>, held: ArcPoint?): List<ArcPoint> {
            val l = pts.filter { held == null || it.tMs > held.tMs }; if (l.size < 5) return emptyList()
            var n = 5; var f = fit(l.takeLast(n), true) ?: return emptyList(); var lost = 0
            while (n < l.size) { val p = l[l.size - n - 1]; if (l[l.size - n].tMs - p.tMs > 900) break
                if (f.off(p) < TOL) { lost = 0; n++; if (n < 12 || n % 4 == 0) f = fit(l.takeLast(n), n < 12) ?: f } else { lost++; if (lost >= 2) break; n++ } }
            val run = l.takeLast(n - lost); if (run.last().tMs - run.first().tMs < 130 || f.r2 < .2 * G) return emptyList()
            val g = fit(run, run.size < 12) ?: f
            // Bola notada depois de sair da mão: a curva começa na mão, se passar por ela.
            if (held != null && run.first().tMs - held.tMs in 90..1200 && hypot(g.x(run.first().tMs) - held.x, g.y(run.first().tMs) - held.y) > .8f) {
                val h = fit(List(1 + run.size / 5) { ArcPoint(held.x, held.y, held.tMs + 50 + it) } + run, true)
                if (h != null && h.r2 > .2 * G && run.count { h.off(it) < TOL } >= run.size * .8) return draw(h, held.tMs + 60, run.last().tMs) }
            return draw(g, run.first().tMs, run.last().tMs)
        }

        private fun draw(f: Flight, a: Long, b: Long): List<ArcPoint> { if (b - a < 100) return emptyList(); val n = ((b - a) / 30).toInt().coerceIn(6, 48)
            val l = List(n + 1) { i -> val t = a + (b - a) * i / n; ArcPoint(f.x(t), f.y(t), t) }
            // Um voo sobe uma vez e desce uma vez: qualquer outra forma não é um arremesso.
            val top = l.indices.minBy { l[it].y }; if ((1..top).any { l[it].y > l[it - 1].y + .05f } || (top + 1 until l.size).any { l[it].y < l[it - 1].y - .05f }) return emptyList()
            return l }
        /** Distância, em larguras de aro, até onde um ponto ainda é da curva. */ private const val TOL = .34f
    }
}
