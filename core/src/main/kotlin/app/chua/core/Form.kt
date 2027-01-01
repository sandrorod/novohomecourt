package app.chua.core

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** O corpo num instante do arremesso: juntas (números do ML Kit) em pixels da imagem. */
class Stance(val tMs: Long, val p: Map<Int, Pt>) { operator fun get(i: Int) = p[i]
    fun mid(a: Int, b: Int): Pt? { val m = p[a]; val n = p[b]; return if (m != null && n != null) Pt((m.x + n.x) / 2, (m.y + n.y) / 2) else m ?: n } }

/** As três fotos do Raio-X. */
enum class Phase(val title: String) { SET("Preparação"), RELEASE("Soltura"), FINISH("Finalização") }

/** Um instante do arremesso para mostrar em foto. [frame]: qual quadro guardado; [phase]: se é uma das três fotos principais. */
class Moment(val title: String, val frame: Int, val phase: Phase?)

/** Uma medida do arremesso, a faixa boa ([lo] a [hi]) e quanto ela valeu, de 0 a 1. */
class Check(val id: String, val name: String, val value: Float, val unit: String, val lo: Float, val hi: Float, val points: Float, val weight: Int, val tip: String?) {
    val good get() = points >= .8f
    private fun say(v: Float) = if (unit == "s") "%.2f s".format(java.util.Locale("pt", "BR"), v) else if (unit == "x") "${(v * 100).roundToInt()}%" else "${v.roundToInt()}$unit"
    val text get() = say(value)
    /** A faixa boa por extenso. */
    val ideal get() = if (unit == "s" && hi >= 9f) "${say(lo)} ou mais" else if (lo <= 0f) "até ${say(hi)}" else "${say(lo)} a ${say(hi)}"
    /** Quanto faltou (negativo) ou passou (positivo) da faixa boa, contando com o número arredondado que a tela mostra. */
    val gap: Float get() { val k = if (unit == "s") 100f else if (unit == "x") 100f else 1f; val r = { v: Float -> (v * k).roundToInt() }; val v = r(value); return (if (v < r(lo)) v - r(lo) else if (v > r(hi)) v - r(hi) else 0) / k }
    val gapText get() = gap.let { if (it == 0f) "No ideal" else if (it < 0) "${say(-it)} a menos" else "${say(it)} a mais" }
}

/** Raio-X de um arremesso. Tudo é medido na imagem, em duas dimensões: são estimativas, e a posição da câmera pesa. */
class Form(/** Braço que arremessa: direito ou esquerdo do jogador. */ val right: Boolean, val at: Map<Phase, Stance>,
    val elbow: Map<Phase, Float>, val knee: Map<Phase, Float>, val checks: List<Check>, val score: Int, /** Quanto a imagem apontou para o braço direito (positivo) ou para o esquerdo (negativo), sem contar o costume. */ val lean: Float = 0f, /** O instante mais alto do salto. */ val peak: Long? = null) {
    operator fun get(id: String) = checks.firstOrNull { it.id == id }
}

/** Para onde cada pé aponta, em graus, para quem arremessa: 0 é a cesta, negativo é a esquerda dele e positivo, a direita. */
class Aims(val left: Float, val right: Float) {
    enum class Way { STRAIGHT, SAME, APART, FAR }
    val mean get() = (left + right) / 2
    /** O mesmo rumo, com [gap] graus entre um pé e o outro: a tela não pode mostrar uma diferença no desenho e outra no número. */ fun spread(gap: Float) = if (left <= right) Aims(mean - gap / 2, mean + gap / 2) else Aims(mean + gap / 2, mean - gap / 2)
    /** Quanto isso pesa: retos; os dois um pouco para o mesmo lado, que é um jeito comum de arremessar; cada um para um lado; ou os dois virados demais. */
    val way get() = if (abs(left - right) > 30f) Way.APART else if (abs(mean) > 60f /* a medida erra uns 15 graus: só acusa o que passa muito */) Way.FAR else if (abs(left) <= STRAIGHT && abs(right) <= STRAIGHT) Way.STRAIGHT else if (abs(mean) <= STRAIGHT) Way.STRAIGHT else Way.SAME
    companion object { /** Até aqui, na imagem, o pé está reto. */ const val STRAIGHT = 15f
        /** O ponto do pé treme alguns graus: o número vai de 5 em 5. */ fun round(v: Float) = (abs(v) / 5f).roundToInt() * 5 } }

/** Um arremesso na comparação: o primeiro e o último instante guardados e quando cada momento acontece, com a soltura no zero. */
class Track(val first: Int, val last: Int, val marks: Map<Phase, Int>)
/** Põe dois arremessos no mesmo compasso: começam juntos, preparam, soltam e terminam juntos, mesmo que um seja mais rápido. */
class Together(private val l: List<Track>) {
    private val keys = Phase.entries.filter { p -> l.all { p in it.marks } }
    private val own = l.map { t -> keys.map { t.marks.getValue(it) } }
    /** Onde cada momento cai na linha comum: a média dos dois. */
    val marks: Map<Phase, Int> = keys.mapIndexed { i, p -> p to own.map { it[i] }.average().roundToInt() }.toMap()
    private val at = keys.map { marks.getValue(it) }
    /** Só o trecho que os dois têm: ninguém começa antes nem fica rodando sozinho no fim. */
    val from: Int = if (at.isEmpty()) l.maxOf { it.first } else at.first() - l.indices.minOf { own[it].first() - l[it].first }.coerceAtLeast(0)
    val to: Int = if (at.isEmpty()) l.minOf { it.last } else at.last() + l.indices.minOf { l[it].last - own[it].last() }.coerceAtLeast(0)
    /** O instante do arremesso [i] que corresponde a [t] na linha comum. */
    fun own(i: Int, t: Float): Float { if (at.isEmpty()) return t; val o = own[i]; if (t <= at.first()) return o.first() + (t - at.first()); if (t >= at.last()) return o.last() + (t - at.last())
        val k = at.indices.last { at[it] <= t }.coerceAtMost(at.size - 2); return o[k] + (t - at[k]) * (o[k + 1] - o[k]) / (at[k + 1] - at[k]).coerceAtLeast(1) } }

object FormReader {
    /** A medida que mais separa dois arremessos, ou nenhuma. Um que passou e outro que faltou são movimentos opostos, mesmo com nota parecida. */
    fun apart(a: List<Check>, b: List<Check>): Pair<Check, Check>? { fun far(x: Check, y: Check) = max(abs(x.points - y.points), if (x.gap * y.gap < 0) min(1f, 2 - x.points - y.points) else 0f)
        return a.filter { it.weight > 0 }.mapNotNull { x -> b.firstOrNull { it.id == x.id }?.let { x to it } }.filter { (x, y) -> far(x, y) > .1f }.maxByOrNull { (x, y) -> far(x, y) * sqrt(x.weight.toFloat()) } }
    /** Os dois pés na base: um deles muito acima do outro, ou longe demais dele, é um passo. */
    fun planted(p: Map<Int, Pt>): Boolean { val a = p[27] ?: return true; val b = p[28] ?: return true; val shin = listOf(25 to 27, 26 to 28).mapNotNull { (k, f) -> p[k]?.let { u -> p[f]?.let { v -> hypot(u.x - v.x, u.y - v.y) } } }.maxOrNull() ?: return true; return abs(a.y - b.y) < .5f * shin && a.to(b) < 1.25f * shin /* a base mais aberta fica bem abaixo disto; uma passada passa */ }
    /** O braço [right] tem tamanho de braço? Encolhido na imagem, a leitura se perdeu ou ele aponta para a câmera: não dá para mostrar. */
    fun reaches(p: Map<Int, Pt>, right: Boolean): Boolean { val (s, e, h) = (if (right) listOf(12, 14, 16) else listOf(11, 13, 15)).map { p[it] ?: return false }; val hip = p[if (right) 24 else 23] ?: return true
        return hypot(s.x - e.x, s.y - e.y) + hypot(e.x - h.x, e.y - h.y) > .6f * hypot(s.x - hip.x, s.y - hip.y) }
    /** De costas para a câmera: o ombro esquerdo aparece do lado esquerdo da imagem. */
    fun back(p: Map<Int, Pt>): Boolean { val l = p[11] ?: return false; val r = p[12] ?: return false; return facing(p) && l.x < r.x }
    /** O ângulo do cotovelo [right] vale? Encolhido, não; e, de frente ou de costas com a mão embaixo, a dobra vai para a câmera e a imagem não mostra quanto. */
    fun shows(p: Map<Int, Pt>, right: Boolean) = reaches(p, right) && (!facing(p) || raised(p, right))
    /** Só as juntas que a imagem mostra: de costas, a mão na frente do corpo fica escondida atrás dele, e o modelo a inventa em cima das costas. */
    fun visible(p: Map<Int, Pt>): Map<Int, Pt> { if (!back(p)) return p; val x0 = p[11]!!.x; val x1 = p[12]!!.x; val top = minOf(p[11]!!.y, p[12]!!.y); val hip = p[23] ?: p[24] ?: return p
        fun hid(k: Int): Boolean { val q = p[k] ?: return false; return q.x in x0..x1 && q.y in top..hip.y }
        val out = HashSet<Int>()
        for ((e, h, hand) in listOf(Triple(13, 15, listOf(17, 19, 21)), Triple(14, 16, listOf(18, 20, 22)))) if (hid(h)) { out += h; out += hand; if (hid(e)) out += e } else if (h in p && !reaches(p, e == 14)) { out += e; out += h; out += hand } // encoberto pela cabeça
        return if (out.isEmpty()) p else p - out }
    /** O costume da pessoa, pelos arremessos já lidos ([leans]): com poucos, só desempata; com vários para o mesmo lado, um quadro ruim não troca o braço. */
    fun habit(leans: List<Float>) = if (leans.size < 3) (leans.sum() / 2).coerceIn(-45f, 45f) else (leans.sum() * .8f).coerceIn(-80f, 80f)
    /** Ângulo em [b], em graus, entre os segmentos que vão para [a] e para [c]. */
    fun angle(a: Pt?, b: Pt?, c: Pt?): Float? { if (a == null || b == null || c == null) return null
        val ux = a.x - b.x; val uy = a.y - b.y; val vx = c.x - b.x; val vy = c.y - b.y; val n = sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy)); if (n < 1e-3f) return null
        return Math.toDegrees(acos(((ux * vx + uy * vy) / n).coerceIn(-1f, 1f)).toDouble()).toFloat() }
    /** Menos que isto ninguém dobra: é o braço ou a perna apontando para a câmera, e a medida não vale. */ const val LEAST = 25f
    fun elbow(s: Stance, right: Boolean) = (if (right) angle(s[12], s[14], s[16]) else angle(s[11], s[13], s[15]))?.takeIf { it >= LEAST }
    fun knee(s: Stance, right: Boolean) = (if (right) angle(s[24], s[26], s[28]) else angle(s[23], s[25], s[27]))?.takeIf { it >= LEAST }
    /** O joelho do lado do arremesso ou, sem ele, o outro. */
    fun anyKnee(s: Stance, right: Boolean) = knee(s, right) ?: knee(s, !right)
    /** De frente ou de costas para a câmera: os ombros aparecem abertos. */
    fun facing(p: Map<Int, Pt>): Boolean { val a = p[11] ?: return false; val b = p[12] ?: return false; val c = p[23]; val d = p[24]; val hip = if (c != null && d != null) Pt((c.x + d.x) / 2, (c.y + d.y) / 2) else c ?: d ?: return false; return abs(a.x - b.x) >= .42f * Pt((a.x + b.x) / 2, (a.y + b.y) / 2).to(hip) }
    /** Do quadril ao tornozelo, a perna que aparecer mais comprida. */
    private fun leg(s: Stance): Float? = listOfNotNull(s[23]?.let { h -> s[27]?.to(h) }, s[24]?.let { h -> s[28]?.to(h) }).maxOrNull()
    /**
     * O joelho em cada quadro. De lado, é o ângulo que a imagem mostra. De frente ou de costas, a dobra vai para a câmera e a perna parece reta:
     * aí vale quanto o quadril se aproximou do pé, porque com coxa e canela do mesmo tamanho essa distância diz o ângulo.
     */
    fun knees(l: List<Stance>, right: Boolean): List<Float?> { val size = l.map { s -> s.mid(11, 12)?.let { a -> s.mid(23, 24)?.to(a) } }
        // Medida em troncos, a perna não encolhe quando a pessoa se afasta da câmera. O tronco usado é o dos quadros em volta, que treme menos.
        val trunk = l.indices.map { i -> l.indices.filter { size[it] != null && abs(l[it].tMs - l[i].tMs) <= 220 }.map { size[it]!! }.let { if (it.isEmpty()) null else median(it) } }
        fun leg(i: Int) = leg(l[i])?.let { d -> trunk[i]?.takeIf { it > 1f }?.let { d / it } }
        val whole = l.indices.mapNotNull(::leg).sorted(); val full = whole.getOrNull(whole.size * 9 / 10)
        return l.mapIndexed { i, s -> val flat = anyKnee(s, right); val d = leg(i); if (full == null || full < .8f || d == null || !facing(s.p)) flat else { val deep = Math.toDegrees(2 * kotlin.math.asin((d / full).coerceIn(0f, 1f).toDouble() * SURE)).toFloat(); minOf(deep, flat ?: 180f) } } }
    /** Ninguém fica com a perna em 180°: em pé, o joelho mede uns 172. */ private const val SURE = .9976
    /** Punho acima do ombro, em troncos. */
    private fun lift(s: Stance, right: Boolean, torso: Float): Float? { val w = s[if (right) 16 else 15]; val h = s[if (right) 12 else 11]; return if (w == null || h == null) null else (h.y - w.y) / torso }
    private fun median(l: List<Float>) = l.sorted().let { it[it.size / 2] }

    /** Quantos graus um pé vira para o lado: negativo para a esquerda da imagem. [len]: o tamanho do pé visto de lado, na mesma escala.
     * De frente ou de costas, a câmera achata o pé: por isso vale só quanto ele anda para o lado, comparado com o tamanho dele. */
    private fun toe(s: Stance, right: Boolean, len: Float): Float? { val h = s[if (right) 30 else 29]; val t = s[if (right) 32 else 31]; if (h == null || t == null || h.to(t) < .2f * len) return null
        return Math.toDegrees(kotlin.math.asin(((t.x - h.x) / len).coerceIn(-1f, 1f).toDouble())).toFloat() }
    /** Quanto um pé está virado em relação ao outro; 0 é paralelo. Os dois apontam sempre para o mesmo lado da quadra: com o pé quase deitado na imagem, não dá para saber se vem ou se vai. */
    fun toes(s: Stance, len: Float): Float? { val a = toe(s, false, len); val b = toe(s, true, len); if (a == null || b == null) return null
        // Um pé para cada lado não é jeito de arremessar: a imagem foi mal lida, e é melhor não medir.
        return abs(a - b).takeIf { it <= 110f } }

    /** A base de onde a pessoa sobe: os quadros logo antes da soltura. O joelho mais dobrado pode ser ainda a última passada, com os pés longe um do outro. */
    private fun stand(l: List<Stance>, release: Long) = l.filter { it.tMs in release - 450..release - 80 }.let { z -> z.filter { planted(it.p) }.takeIf { it.size >= 3 && it.size * 2 > z.size /* arremesso no meio da passada: não houve base */ }.orEmpty() }

    private fun sole(l: List<Stance>): Float? { val torso = l.mapNotNull { s -> val a = s.mid(11, 12); val b = s.mid(23, 24); if (a == null || b == null) null else a.to(b) }.filter { it > 1f }.ifEmpty { return null }.let(::median)
        val soles = l.flatMap { s -> listOfNotNull(s[29]?.let { h -> s[31]?.to(h) }, s[30]?.let { h -> s[32]?.to(h) }) }.sorted(); /* O pé tem uns 15% da altura e o tronco, uns 29%. */ return maxOf(.5f * torso, soles.getOrNull(soles.size * 9 / 10) ?: 0f) }
    /**
     * Para que lado cada pé aponta em relação à cesta. [basket]: para onde a cesta fica, em graus a partir da linha que vai da câmera ao jogador; 0 é bem atrás dele, positivo para a direita da imagem.
     * De frente ou de costas para a câmera, o quanto o pé anda para o lado diz o ângulo. De lado, ou com a cesta de lado, a imagem não distingue o pé que vem do que vai: melhor não dizer nada.
     */
    fun aims(l: List<Stance>, release: Long, basket: Float?): Aims? { if (basket == null) return null; val len = sole(l) ?: return null; val z = stand(l, release).filter { facing(it.p) }; if (z.size < 3) return null
        val front = z.count { back(it.p) } * 2 < z.size; fun norm(d: Float) = ((d % 360) + 540) % 360 - 180
        val goal = norm(basket - if (front) 180f else 0f); if (abs(goal) > 55f) return null
        fun way(h: Int, t: Int): Float? { val v = z.mapNotNull { s -> val a = s[h]; val b = s[t]; if (a == null || b == null) null else Math.toDegrees(kotlin.math.asin(((b.x - a.x) / len).coerceIn(-1f, 1f).toDouble())).toFloat() }; if (v.size < 3) return null
            // Medida que pula de um quadro para o outro não vale.
            val q = v.sorted(); if (q[q.size * 3 / 4] - q[q.size / 4] > 25f) return null; val m = median(v); return if (front) norm(-m - goal) else norm(m - goal) }
        return Aims(way(29, 31) ?: return null, way(30, 32) ?: return null) }

    /** O alinhamento dos pés na base do arremesso, com a bola solta em [release]. Serve também para os arremessos guardados antes de esta medida existir. */
    fun feet(l: List<Stance>, release: Long): Check? { val len = sole(l) ?: return null
        // A mediana dos quadros, porque a ponta do pé é o ponto que mais treme.
        val v = median(stand(l, release).mapNotNull { toes(it, len) }.ifEmpty { return null }); return apartCheck(v) }
    /** A diferença entre os dois pés, em graus, como medida. */
    fun apartCheck(v: Float): Check { val pts = (1f - maxOf(0f, v - 30f) / 50f).coerceIn(0f, 1f)
        return Check("pes_direcao", "Alinhamento dos pés", v, "°", 0f, 30f, pts, 5, if (pts >= .8f) null else "Os pés apontam para lados diferentes. Vire os dois para a cesta.") }

    private val PAIRS = listOf(11 to 12, 13 to 14, 15 to 16, 23 to 24, 25 to 26, 27 to 28, 29 to 30, 31 to 32)
    private fun turned(p: Map<Int, Pt>, pairs: List<Pair<Int, Int>>): Map<Int, Pt> { val m = p.toMutableMap(); for ((a, b) in pairs) { val x = p[a]; val y = p[b]; if (y != null) m[a] = y else m.remove(a); if (x != null) m[b] = x else m.remove(b) }; return m }
    /**
     * De costas ou de lado, o modelo às vezes troca a perna ou o braço direito pelo esquerdo num quadro e destroca no seguinte.
     * Braços e pernas são conferidos separados: entre um quadro e o outro, vale a troca que faz as juntas andarem menos. No fim, o lado que apareceu mais vezes fica sendo o certo.
     */
    fun sides(l: List<Stance>): List<Stance> { if (l.size < 3) return l; var out = l
        for (pairs in listOf(PAIRS.take(3), PAIRS.drop(3))) { val flip = BooleanArray(out.size); var prev = out[0].p
            for (i in 1 until out.size) { val now = out[i].p; val alt = turned(now, pairs)
                fun walk(m: Map<Int, Pt>): Pair<Float, Int> { var d = 0f; var n = 0; for ((a, b) in pairs) for (k in listOf(a, b)) { val x = prev[k]; val y = m[k]; if (x != null && y != null) { d += x.to(y); n++ } }; return d to n }
                val a = walk(now); val b = walk(alt); val gap = pairs.mapNotNull { (x, y) -> now[x]?.let { u -> now[y]?.let { v -> u.to(v) } } }.sum() * 2
                // Troca só quando a diferença é clara: com as pernas juntas na imagem, tanto faz.
                flip[i] = if (a.second < 4 || b.second < 4 || out[i].tMs - out[i - 1].tMs > 260) flip[i - 1] else a.first / a.second - b.first / b.second > .25f * gap / a.second
                prev = if (flip[i]) alt else now }
            val most = flip.count { it } * 2 > flip.size; val old = out; out = old.mapIndexed { i, s -> if (flip[i] != most) Stance(s.tMs, turned(s.p, pairs)) else s } }
        return out }

    /**
     * Tira o tremor sem achatar o movimento. Primeiro sai a junta que pula para longe das vizinhas e volta; depois cada uma segue
     * uma curva ajustada aos quadros em volta, que acompanha a subida rápida do braço em vez de atrasá-la.
     */
    fun calm(raw: List<Stance>): List<Stance> { val l = sides(raw); val torso = l.mapNotNull { s -> s.mid(11, 12)?.let { a -> s.mid(23, 24)?.to(a) } }.ifEmpty { return l }.let(::median)
        val clean = l.mapIndexed { i, s -> val a = l.getOrNull(i - 1)?.takeIf { s.tMs - it.tMs <= 130 }; val b = l.getOrNull(i + 1)?.takeIf { it.tMs - s.tMs <= 130 }
            if (a == null || b == null) s else Stance(s.tMs, s.p.mapNotNull { (k, v) -> val x = a[k]; val y = b[k]; if (x == null || y == null) k to v else { val q = (s.tMs - a.tMs).toFloat() / (b.tMs - a.tMs); val m = Pt(x.x + (y.x - x.x) * q, x.y + (y.y - x.y) * q); k to if (m.to(v) > .12f * torso + .8f * x.to(y)) m else v } }.toMap()) }
        return clean.mapIndexed { i, s -> val near = (maxOf(0, i - 3)..minOf(clean.lastIndex, i + 3)).map { clean[it] }.filter { abs(it.tMs - s.tMs) <= 110 }
            if (near.size < 4) s else Stance(s.tMs, s.p.mapValues { (k, v) -> val q = near.filter { it[k] != null }; if (q.size < 4) v else Pt(curve(q.map { (it.tMs - s.tMs) / 100f to it[k]!!.x }, v.x), curve(q.map { (it.tMs - s.tMs) / 100f to it[k]!!.y }, v.y)) }) } }
    /** Valor em zero da parábola que melhor passa pelos pontos, com mais peso para os mais próximos. */
    private fun curve(q: List<Pair<Float, Float>>, own: Float): Float { val m = Array(3) { DoubleArray(4) }
        for ((t, v) in q) { val w = 1.0 / (1 + 2.0 * t * t); val c = doubleArrayOf(1.0, t.toDouble(), t.toDouble() * t); for (a in 0..2) { for (b in 0..2) m[a][b] += w * c[a] * c[b]; m[a][3] += w * c[a] * (v - own) } }
        for (a in 0..2) m[a][a] += 1e-3; for (a in 0..2) { if (abs(m[a][a]) < 1e-9) return own; for (b in 0..2) if (b != a) { val f = m[b][a] / m[a][a]; for (c in a..3) m[b][c] -= f * m[a][c] } }
        return own + (m[0][3] / m[0][0]).toFloat() }

    /** O corpo parece mesmo um corpo em pé? Ao vivo, na dúvida não desenha: melhor nenhum risco do que riscos fora do jogador. */
    fun whole(p: Map<Int, Pt>): Boolean { val s = Stance(0, p); val a = s.mid(11, 12) ?: return false; val b = s.mid(23, 24) ?: return false; val t = a.to(b); if (t < 4f || b.y - a.y < .5f * t) return false
        for ((x, y, z) in listOf(Triple(11, 13, 1.1f), Triple(12, 14, 1.1f), Triple(13, 15, 1.1f), Triple(14, 16, 1.1f), Triple(23, 25, 1.5f), Triple(24, 26, 1.5f), Triple(25, 27, 1.5f), Triple(26, 28, 1.5f))) { val u = p[x] ?: continue; val v = p[y] ?: continue; if (u.to(v) > z * t) return false }
        val f = s.mid(27, 28); return f == null || f.y > b.y + .3f * t }
    /** Com a mão acima do ombro é arremesso (ou quase): só aí os ângulos dizem alguma coisa. No drible e na corrida, não. */
    fun raised(p: Map<Int, Pt>, right: Boolean): Boolean { val w = p[if (right) 16 else 15] ?: return false; val h = p[if (right) 12 else 11] ?: return false; return w.y < h.y }

    /** Tira corpos impossíveis (tronco de outro tamanho, pernas encolhidas) e, se a imagem cortou no meio, fica só com o trecho da soltura. */
    fun sane(l: List<Stance>, leave: Long): List<Stance> { fun torso(s: Stance): Float? { val a = s.mid(11, 12); val b = s.mid(23, 24); return if (a == null || b == null) null else a.to(b) }
        val near = l.filter { it.tMs in leave - 500..leave + 300 }.mapNotNull(::torso).ifEmpty { l.mapNotNull(::torso) }.filter { it > 1f }; if (near.isEmpty()) return emptyList(); val m = median(near)
        val ok = l.filter { s -> val t = torso(s) ?: return@filter false; val f = s.mid(27, 28); val h = s.mid(23, 24)!!
            // De cabeça para baixo ou deitado também não vale: ombros acima do quadril e pés abaixo dele.
            t / m in .6f..1.6f && h.y - s.mid(11, 12)!!.y > .4f * t && (f == null || f.to(h) > .6f * t && f.y > h.y) }
        val parts = ArrayList<ArrayList<Stance>>(); for (s in ok) { val p = parts.lastOrNull()?.last(); val far = p != null && p.mid(23, 24)!!.to(s.mid(23, 24)!!) > (.9f + (s.tMs - p.tMs) / 250f) * m; if (p == null || far) parts += arrayListOf(s) else parts.last() += s }
        return parts.maxByOrNull { p -> p.count { it.tMs in leave - 400..leave + 250 } * 100 + p.size }.orEmpty() }

    /** Lê o arremesso. [leave]: quando a bola saiu da mão, segundo o motor (pode errar algumas dezenas de milissegundos). [heightCm]: altura do jogador. [habit]: o braço dos arremessos anteriores da mesma pessoa, positivo para o direito; desempata quando a imagem deixa dúvida. */
    /** O alto do salto, pelo quadril: só existe se ele sobe e depois volta a descer. Ficar em pé não conta. */
    private fun crest(l: List<Stance>, torso: Float): Long? { val h = l.mapNotNull { s -> s.mid(23, 24)?.let { s.tMs to it.y } }; val m = h.minByOrNull { it.second } ?: return null
        val before = h.filter { it.first < m.first }.maxOfOrNull { it.second } ?: return null; val after = h.filter { it.first in m.first..m.first + 600 }.maxOf { it.second }
        return m.first.takeIf { before - m.second > .3f * torso && after - m.second > .3f * torso } }
    /** O ponto mais baixo do quadril antes de subir, para quando a imagem não mostra a dobra do joelho. */
    private fun squat(l: List<Stance>, torso: Float): Stance? { val h = l.filter { it.mid(23, 24) != null }; if (h.size < 4) return null; val y = h.map { it.mid(23, 24)!!.y }; if (y.max() - y.min() < .2f * torso) return null
        return h.last { it.mid(23, 24)!!.y >= y.max() - .05f * torso } }
    /** [front]: de frente para a câmera, estima a dobra do joelho pelo quanto a perna encurta. Sem a cesta dá para filmar de lado, e quem chega andando de frente parece agachar: aí é falso e o joelho fica sem medida. */
    fun read(all: List<Stance>, leave: Long, heightCm: Int = 170, habit: Float = 0f, front: Boolean = true): Form? {
        val l = calm(sane(all.sortedBy { it.tMs }.filter { it.tMs in leave - 1800..leave + 1300 }, leave)); if (l.size < 6 || l.last().tMs - l.first().tMs < 850 /* só um pedaço do movimento */) return null
        val torsos = l.mapNotNull { s -> val a = s.mid(11, 12); val b = s.mid(23, 24); if (a == null || b == null) null else a.to(b) }.filter { it > 1f }; if (torsos.size < 4) return null
        val torso = median(torsos)
        // O motor às vezes marca a saída cedo demais: se ninguém ergueu o braço ali, vale a subida que vem logo depois.
        val tight = l.filter { it.tMs in leave - 600..leave + 500 }; fun shoots(s: Stance) = listOf(true, false).any { (lift(s, it, torso) ?: -9f) > .3f && (elbow(s, it) ?: 0f) > 120f }
        val near = tight.firstOrNull(::shoots).let { q -> val z = if (q == null) leave + 1000 else maxOf(leave + 500, q.tMs + 450); l.filter { it.tMs in leave - 600..z } }
        // O braço do arremesso é o que mais estica com a mão no alto; a outra mão só guia a bola.
        fun reach(r: Boolean): Float { val up = near.filter { (lift(it, r, torso) ?: -9f) > .2f }.mapNotNull { elbow(it, r) }; if (up.isEmpty()) return -1f
            val low = l.filter { it.tMs < leave }.mapNotNull { elbow(it, r) }.minOrNull() ?: 180f; return up.max() + .5f * (up.max() - low) }
        // E, depois da soltura, é a que fica no alto: a mão que só guiava a bola cai primeiro. De costas, isto vale mais que o ângulo, que a imagem achata.
        val rose = (near.firstOrNull(::shoots) ?: near.lastOrNull() ?: return null).tMs
        fun stay(r: Boolean) = l.filter { it.tMs in rose + 200..rose + 800 }.mapNotNull { lift(it, r, torso)?.coerceIn(-.6f, .8f) }.let { if (it.size < 4) null else it.average().toFloat() }
        val gap = stay(true)?.let { x -> stay(false)?.let { y -> (x - y) * 90f } } ?: 0f
        val a = reach(true).let { if (it < 0f) it else it + maxOf(gap, 0f) }; val b = reach(false).let { if (it < 0f) it else it + maxOf(-gap, 0f) }; if (a < 0f && b < 0f) return null
        val lean = (a - b).coerceIn(-60f, 60f); fun peak(r: Boolean) = near.filter { (lift(it, r, torso) ?: -9f) > .2f }.mapNotNull { elbow(it, r) }.maxOrNull() ?: 0f
        val right = if (habit != 0f && peak(habit > 0f) >= 130f) a - b + habit >= 0f else a >= b
        // Soltura: primeiro quadro com a mão acima do ombro e o braço quase no máximo da extensão.
        // Quem salta solta a bola subindo ou no alto, nunca caindo. De costas, o braço ainda parece subir depois da queda, e sem este limite a soltura saía meio segundo tarde.
        val crest = crest(near, torso); val hands = near.filter { (lift(it, right, torso) ?: -9f) > .2f && elbow(it, right) != null }
        val up = hands.filter { crest == null || it.tMs <= crest + 70 }.takeIf { q -> q.any { elbow(it, right)!! >= 130f } } ?: hands; val top = up.maxOf { elbow(it, right)!! }
        // De costas, o braço parece esticado ainda na frente do corpo: a soltura é quando ele chega lá esticado e com a mão no alto.
        val tall = up.maxOf { lift(it, right, torso)!! }; val first = (up.firstOrNull { elbow(it, right)!! >= top - 25f && lift(it, right, torso)!! >= tall - (if (crest != null) .22f else .15f) } ?: up.first { elbow(it, right)!! >= top - 25f }).tMs
        val rise = up.filter { it.tMs in first..first + 130 }; val most = rise.maxOf { elbow(it, right)!! }
        if (top < 110f) return null // não esticou o braço: não é um arremesso
        val release = rise.first { elbow(it, right)!! >= most - 10f }
        // Preparação: o joelho mais dobrado antes da soltura; se as pernas quase não dobram, o cotovelo mais fechado.
        val whole = l.filter { it.tMs in release.tMs - 1300..release.tMs - 60 }; if (whole.isEmpty()) return null
        // Ainda batendo bola (braço esticado e mão lá embaixo) não é preparação: vale o que vem depois do último drible.
        val dribble = whole.indexOfLast { (elbow(it, right) ?: 0f) > 140f && (lift(it, right, torso) ?: 0f) < -.7f }; val rest = whole.drop(dribble + 1).takeIf { it.size >= 2 } ?: whole
        // Com a mão já acima da cabeça a pessoa está no ar, e a perna que encolhe no salto não é a dobra da preparação.
        val before = rest.filter { (lift(it, right, torso) ?: 0f) < .6f * tall }.takeIf { it.size >= 2 } ?: rest
        val folds = l.map { it.tMs }.zip(knees(l, right)).toMap(); fun fold(s: Stance) = folds[s.tMs]
        val bent = before.filter { fold(it) != null }; val span = bent.map { fold(it)!! }.let { if (it.isEmpty()) 0f else it.max() - it.min() }
        val picked = (if (bent.isNotEmpty() && span >= 10f) bent.minOf { fold(it)!! }.let { m -> /* a última vez embaixo: é dali que ela sobe */ val z = bent.last { fold(it)!! <= m + 10f }.tMs; bent.filter { it.tMs in z - 220..z }.minByOrNull { fold(it)!! } } else squat(before.filter { it.tMs >= release.tMs - 900 }, torso) ?: before.filter { elbow(it, right) != null }.minByOrNull { elbow(it, right)!! }) ?: before.last()
        // De costas, a dobra do joelho treme na imagem. Num arremesso com salto, se o quadril já subiu bastante, a preparação foi antes: vale o ponto mais baixo dele.
        val deep = if (crest != null && facing(picked.p)) squat(before.filter { it.tMs >= release.tMs - 900 }, torso) else null
        // Sem a dobra à vista, a preparação é a mão no ponto mais baixo antes de subir.
        val dip = if (front || !facing(picked.p)) null else before.filter { it.tMs >= release.tMs - 900 && lift(it, right, torso) != null }.let { q -> q.minOfOrNull { lift(it, right, torso)!! }?.let { m -> q.last { lift(it, right, torso)!! <= m + .12f } } }
        val set = dip ?: deep?.takeIf { d -> (picked.mid(23, 24)?.y ?: d.mid(23, 24)!!.y) < d.mid(23, 24)!!.y - .2f * torso && d.tMs < picked.tMs } ?: picked
        // Finalização: o braço que continua no alto depois de a bola sair.
        val after = l.filter { it.tMs > release.tMs }; val high = after.takeWhile { (lift(it, right, torso) ?: .3f) > .1f }
        val finish = high.filter { it.tMs - release.tMs >= 120 && elbow(it, right) != null }.minByOrNull { abs(it.tMs - release.tMs - 330) } ?: high.lastOrNull() ?: after.firstOrNull()
        val at = listOfNotNull(Phase.SET to set, Phase.RELEASE to release, finish?.let { Phase.FINISH to it }).toMap()
        val elbows = at.mapNotNull { (k, s) -> (if (k == Phase.RELEASE) most else elbow(s, right))?.takeIf { shows(s.p, right) }?.let { k to it } }.toMap(); val knees = at.mapNotNull { (k, s) -> fold(s)?.let { k to it } }.toMap()
        // O vídeo começou (ou mudou de cena) com a pessoa já subindo: a preparação não apareceu, e medir ali seria inventar.
        val late = l.first().tMs > release.tMs - 450 && set.tMs - l.first().tMs < 120

        val c = ArrayList<Check>()
        /** [soft]: quanto fora da faixa até a medida não valer nada. */
        fun check(id: String, name: String, v: Float?, unit: String, lo: Float, hi: Float, soft: Float, w: Int, low: String, over: String) { if (v == null) return
            val off = if (v < lo) lo - v else if (v > hi) v - hi else 0f; val pts = (1f - off / soft).coerceIn(0f, 1f); c += Check(id, name, v, unit, lo, hi, pts, w, if (pts >= .8f) null else if (v < lo) low else over) }
        check("joelho", "Joelho na preparação", if (late || !front && facing(set.p) || !planted(set.p) /* no meio de um passo, a perna dobrada é a do ar */) null else knees[Phase.SET], "°", 95f, 140f, 30f, 25, "Agachou demais. Desça um pouco menos para subir mais rápido.", "Dobre mais os joelhos: a força do arremesso vem das pernas.")
        check("cotovelo_base", "Cotovelo na preparação", if (late || facing(set.p) /* a dobra vai para a câmera e a imagem não mostra quanto */) null else elbows[Phase.SET], "°", 45f, 105f, 35f, 10, "O braço está muito fechado. Deixe a bola um pouco à frente do rosto.", "Traga a bola mais para perto antes de subir, com o cotovelo dobrado.")
        check("cotovelo", "Cotovelo na soltura", elbows[Phase.RELEASE], "°", 155f, 180f, 35f, 25, "Estique mais o braço na hora de soltar a bola.", "")
        val sh = release.mid(11, 12); val hp = release.mid(23, 24)
        check("inclinacao", "Inclinação do tronco", if (sh == null || hp == null) null else abs(Math.toDegrees(atan2((sh.x - hp.x).toDouble(), (hp.y - sh.y).toDouble())).toFloat()), "°", 0f, 10f, 16f, 15, "", "O tronco está inclinando na soltura. Suba reto, com o peito para a cesta.")
        // Da bola na posição mais baixa da subida até sair da mão: a última vez em que a mão esteve embaixo.
        val low = rest.filter { it.tMs >= release.tMs - 1000 && lift(it, right, torso) != null }.let { q -> q.minOfOrNull { lift(it, right, torso)!! }?.let { m -> q.last { lift(it, right, torso)!! <= m + .12f } } } ?: set
        check("tempo", "Tempo de soltura", if (late) null else (release.tMs - low.tMs) / 1000f, "s", .2f, .75f, .5f, 10, "Saiu apressado. Complete a subida antes de soltar.", "Demorou para soltar. Faça a subida e a soltura num movimento só.")
        // Só vale se a gravação alcança o bastante depois da soltura para saber quando o braço desceu.
        val dropped = after.size > high.size; val hold = (high.lastOrNull()?.tMs ?: release.tMs) - release.tMs
        check("segura", "Braço no alto depois da soltura", if (dropped || hold >= 350) hold / 1000f else null, "s", .35f, 9f, .35f, 15, "Segure o braço no alto até a bola chegar ao aro.", "")
        // A base só dá para medir com o jogador de frente ou de costas: de lado, um pé cobre o outro.
        // Só de frente ou de costas: de lado, os ombros quase somem e a conta não vale.
        val width = stand(l, release.tMs).mapNotNull { s -> val s1 = s[11]; val s2 = s[12]; val f1 = s[27]; val f2 = s[28]; if (s1 == null || s2 == null || f1 == null || f2 == null) null else abs(s1.x - s2.x).takeIf { it >= .42f * torso }?.let { abs(f1.x - f2.x) / it } }
        check("base", "Abertura dos pés", if (width.isEmpty()) null else median(width).takeIf { it >= .2f /* um pé cobrindo o outro: a pessoa está virada */ }, "x", .7f, 1.7f, .7f, 10, "Abra mais os pés, na largura dos ombros.", "Os pés estão abertos demais. Deixe na largura dos ombros.")
        feet(l, release.tMs)?.let { c += it }
        // De costas, o braço aponta para a câmera e o cotovelo não aparece. Com o salto à vista, três medidas quaisquer já contam a história.
        if (c.count { it.id == "joelho" || it.id == "cotovelo" || it.id == "inclinacao" } < 2 && (crest == null || c.size < 3)) return null
        val score = (100f * c.sumOf { (it.points * it.weight).toDouble() } / c.sumOf { it.weight }).toFloat().roundToInt()
        // Impulso: quanto os pés saíram do chão, comparado com a altura da pessoa em pé. Informa, mas não vale nota.
        // Vale o pé que subiu menos: levantar uma perna não é saltar mais alto.
        val stand = l.mapNotNull { s -> val n = s[0]; val f = s.mid(27, 28); if (n == null || f == null) null else f.y - n.y }.maxOrNull(); val ground = listOf(27, 28).map { k -> before.mapNotNull { it[k]?.y }.let { if (it.size < 3) null else median(it) } }; var peak: Long? = null
        fun rise(s: Stance): Float? { val u = (ground[0] ?: return null) - (s[27]?.y ?: return null); val v = (ground[1] ?: return null) - (s[28]?.y ?: return null); return minOf(u, v) }
        val apex = l.filter { it.tMs in release.tMs - 250..release.tMs + 350 && rise(it) != null }.maxByOrNull { rise(it)!! }
        if (stand != null && stand > 0 && apex != null) { val cm = rise(apex)!! / (stand / .9f) * heightCm
            // Quem salta volta ao chão no tempo da queda. Se os pés continuam no alto, quem se mexeu foi a câmera: melhor não dizer a altura.
            val land = apex.tMs + (1000 * sqrt(2 * cm.coerceAtLeast(0f) / 981f)).toLong() + 120; val back = l.filter { it.tMs in land..land + 400 }.mapNotNull { rise(it) }.let { if (it.size < 3) null else median(it) / (stand / .9f) * heightCm }
            if (cm in -10f..75f && (back == null || back <= maxOf(12f, cm / 2))) { c += Check("impulso", "Altura do salto", cm.coerceAtLeast(0f), " cm", 0f, 90f, 1f, 0, null); peak = apex.tMs } }
        return Form(right, at, elbows, knees, c, score, lean, peak)
    }

    /** Os momentos do arremesso, do começo à queda. [t]: instante de cada quadro, com a soltura no zero; [ok]: se o corpo foi lido nele. Só entra momento com quadro por perto, e nunca o mesmo duas vezes. */
    fun moments(t: List<Int>, ok: List<Boolean>, set: Int?, finish: Int?): List<Moment> { val used = HashSet<Int>(); val out = ArrayList<Moment>()
        fun near(at: Int, reach: Int): Int? = t.indices.filter { ok[it] && it !in used && used.none { u -> abs(t[u] - t[it]) < 30 } }.minByOrNull { abs(t[it] - at) }?.takeIf { abs(t[it] - at) <= reach }
        fun add(title: String, at: Int?, reach: Int, phase: Phase? = null, inside: IntRange = -9999..9999) { val i = near(at ?: return, reach) ?: return; if (t[i] !in inside) return; used += i; out += Moment(title, i, phase) }
        // Primeiro as três principais, para nenhuma outra ficar com o quadro delas.
        add("Preparação", set, 60, Phase.SET); add("Soltura", 0, 60, Phase.RELEASE); add("Finalização", finish, 60, Phase.FINISH)
        val s = set ?: -400; val f = finish ?: 330
        add("Início", s - 350, 200, inside = -9999..s - 60); add("Subida", s * 6 / 10, 110, inside = s + 1..-1); add("Armação", s / 4, 90, inside = s + 1..-1)
        add("Bola no ar", f * 4 / 10, 90, inside = 1..f - 1); add("Queda", f + 280, 200, inside = f + 60..9999)
        return out.sortedBy { t[it.frame] } }

    /** Quanto os arremessos se parecem, de 0 a 100: cada grau de variação no cotovelo, no joelho e no tronco tira pontos. Nulo com menos de 3. */
    fun steady(l: List<List<Pair<String, Float>>>): Int? { if (l.size < 3) return null
        val devs = listOf("joelho", "cotovelo", "cotovelo_base", "inclinacao").mapNotNull { id -> val v = l.mapNotNull { s -> s.firstOrNull { it.first == id }?.second }; if (v.size < 3) null else { val m = v.average(); sqrt(v.sumOf { (it - m) * (it - m) } / v.size) } }
        return if (devs.isEmpty()) null else (100 - 4 * devs.average()).roundToInt().coerceIn(0, 100) }
}
