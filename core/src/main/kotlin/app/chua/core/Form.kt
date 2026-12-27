package app.chua.core

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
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
    private fun say(v: Float) = if (unit == "s") "%.2f s".format(java.util.Locale("pt", "BR"), v) else if (unit == "x") "%.1f×".format(java.util.Locale("pt", "BR"), v) else "${v.roundToInt()}$unit"
    val text get() = say(value)
    /** A faixa boa por extenso. */
    val ideal get() = if (unit == "s" && hi >= 9f) "${say(lo)} ou mais" else if (lo <= 0f) "até ${say(hi)}" else "${say(lo)} a ${say(hi)}"
    /** Quanto faltou (negativo) ou passou (positivo) da faixa boa, contando com o número arredondado que a tela mostra. */
    val gap: Float get() { val k = if (unit == "s") 100f else if (unit == "x") 10f else 1f; val r = { v: Float -> (v * k).roundToInt() }; val v = r(value); return (if (v < r(lo)) v - r(lo) else if (v > r(hi)) v - r(hi) else 0) / k }
    val gapText get() = gap.let { if (it == 0f) "No ideal" else if (it < 0) "Faltou ${say(-it)}" else "Passou ${say(it)}" }
}

/** Raio-X de um arremesso. Tudo é medido na imagem, em duas dimensões: são estimativas, e a posição da câmera pesa. */
class Form(/** Braço que arremessa: direito ou esquerdo do jogador. */ val right: Boolean, val at: Map<Phase, Stance>,
    val elbow: Map<Phase, Float>, val knee: Map<Phase, Float>, val checks: List<Check>, val score: Int, /** Quanto a imagem apontou para o braço direito (positivo) ou para o esquerdo (negativo), sem contar o costume. */ val lean: Float = 0f) {
    operator fun get(id: String) = checks.firstOrNull { it.id == id }
}

object FormReader {
    /** Ângulo em [b], em graus, entre os segmentos que vão para [a] e para [c]. */
    fun angle(a: Pt?, b: Pt?, c: Pt?): Float? { if (a == null || b == null || c == null) return null
        val ux = a.x - b.x; val uy = a.y - b.y; val vx = c.x - b.x; val vy = c.y - b.y; val n = sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy)); if (n < 1e-3f) return null
        return Math.toDegrees(acos(((ux * vx + uy * vy) / n).coerceIn(-1f, 1f)).toDouble()).toFloat() }
    /** Menos que isto ninguém dobra: é o braço ou a perna apontando para a câmera, e a medida não vale. */ const val LEAST = 25f
    fun elbow(s: Stance, right: Boolean) = (if (right) angle(s[12], s[14], s[16]) else angle(s[11], s[13], s[15]))?.takeIf { it >= LEAST }
    fun knee(s: Stance, right: Boolean) = (if (right) angle(s[24], s[26], s[28]) else angle(s[23], s[25], s[27]))?.takeIf { it >= LEAST }
    /** O joelho do lado do arremesso ou, sem ele, o outro. */
    fun anyKnee(s: Stance, right: Boolean) = knee(s, right) ?: knee(s, !right)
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
    private fun stand(l: List<Stance>, release: Long) = l.filter { it.tMs in release - 450..release - 80 }

    /** O alinhamento dos pés na base do arremesso, com a bola solta em [release]. Serve também para os arremessos guardados antes de esta medida existir. */
    fun feet(l: List<Stance>, release: Long): Check? { val torso = l.mapNotNull { s -> val a = s.mid(11, 12); val b = s.mid(23, 24); if (a == null || b == null) null else a.to(b) }.filter { it > 1f }.ifEmpty { return null }.let(::median)
        val soles = l.flatMap { s -> listOfNotNull(s[29]?.let { h -> s[31]?.to(h) }, s[30]?.let { h -> s[32]?.to(h) }) }.sorted(); /* O pé tem uns 15% da altura e o tronco, uns 29%. */ val len = maxOf(.5f * torso, soles.getOrNull(soles.size * 9 / 10) ?: 0f)
        // A mediana dos quadros, porque a ponta do pé é o ponto que mais treme.
        val v = median(stand(l, release).mapNotNull { toes(it, len) }.ifEmpty { return null }); val pts = (1f - maxOf(0f, v - 30f) / 50f).coerceIn(0f, 1f)
        return Check("pes_direcao", "Alinhamento dos pés", v, "°", 0f, 30f, pts, 5, if (pts >= .8f) null else "Os pés apontam para lados diferentes. Vire os dois para a cesta.") }

    /** Tira o tremor: cada junta vira a mediana dela com os quadros vizinhos. */
    fun calm(l: List<Stance>): List<Stance> = l.mapIndexed { i, s -> val near = listOfNotNull(l.getOrNull(i - 1), s, l.getOrNull(i + 1)).filter { abs(it.tMs - s.tMs) <= 130 }
        if (near.size < 3) s else Stance(s.tMs, s.p.mapValues { (k, v) -> val q = near.mapNotNull { it[k] }; if (q.size < 3) v else Pt(median(q.map { it.x }), median(q.map { it.y })) }) }

    /** Tira corpos impossíveis (tronco de outro tamanho, pernas encolhidas) e, se a imagem cortou no meio, fica só com o trecho da soltura. */
    fun sane(l: List<Stance>, leave: Long): List<Stance> { fun torso(s: Stance): Float? { val a = s.mid(11, 12); val b = s.mid(23, 24); return if (a == null || b == null) null else a.to(b) }
        val near = l.filter { it.tMs in leave - 500..leave + 300 }.mapNotNull(::torso).ifEmpty { l.mapNotNull(::torso) }.filter { it > 1f }; if (near.isEmpty()) return emptyList(); val m = median(near)
        val ok = l.filter { s -> val t = torso(s) ?: return@filter false; val f = s.mid(27, 28); val h = s.mid(23, 24)!!
            // De cabeça para baixo ou deitado também não vale: ombros acima do quadril e pés abaixo dele.
            t / m in .6f..1.6f && h.y - s.mid(11, 12)!!.y > .4f * t && (f == null || f.to(h) > .6f * t && f.y > h.y) }
        val parts = ArrayList<ArrayList<Stance>>(); for (s in ok) { val p = parts.lastOrNull()?.last(); val far = p != null && p.mid(23, 24)!!.to(s.mid(23, 24)!!) > (.9f + (s.tMs - p.tMs) / 250f) * m; if (p == null || far) parts += arrayListOf(s) else parts.last() += s }
        return parts.maxByOrNull { p -> p.count { it.tMs in leave - 400..leave + 250 } * 100 + p.size }.orEmpty() }

    /** Lê o arremesso. [leave]: quando a bola saiu da mão, segundo o motor (pode errar algumas dezenas de milissegundos). [heightCm]: altura do jogador. [habit]: o braço dos arremessos anteriores da mesma pessoa, positivo para o direito; desempata quando a imagem deixa dúvida. */
    fun read(all: List<Stance>, leave: Long, heightCm: Int = 170, habit: Float = 0f): Form? {
        val l = calm(sane(all.sortedBy { it.tMs }.filter { it.tMs in leave - 1800..leave + 1000 }, leave)); if (l.size < 6) return null
        val torsos = l.mapNotNull { s -> val a = s.mid(11, 12); val b = s.mid(23, 24); if (a == null || b == null) null else a.to(b) }.filter { it > 1f }; if (torsos.size < 4) return null
        val torso = median(torsos)
        val near = l.filter { it.tMs in leave - 600..leave + 300 }
        // O braço do arremesso é o que mais estica com a mão no alto; a outra mão só guia a bola.
        fun reach(r: Boolean): Float { val up = near.filter { (lift(it, r, torso) ?: -9f) > .2f }.mapNotNull { elbow(it, r) }; if (up.isEmpty()) return -1f
            val low = l.filter { it.tMs < leave }.mapNotNull { elbow(it, r) }.minOrNull() ?: 180f; return up.max() + .5f * (up.max() - low) }
        val a = reach(true); val b = reach(false); if (a < 0f && b < 0f) return null
        val lean = (a - b).coerceIn(-60f, 60f); fun peak(r: Boolean) = near.filter { (lift(it, r, torso) ?: -9f) > .2f }.mapNotNull { elbow(it, r) }.maxOrNull() ?: 0f
        val right = if (habit != 0f && peak(habit > 0f) >= 130f) a - b + habit >= 0f else a >= b
        // Soltura: primeiro quadro com a mão acima do ombro e o braço quase no máximo da extensão.
        val up = near.filter { (lift(it, right, torso) ?: -9f) > .2f && elbow(it, right) != null }; val most = up.maxOf { elbow(it, right)!! }
        if (most < 110f) return null // não esticou o braço: não é um arremesso
        val release = up.first { elbow(it, right)!! >= most - 10f }
        // Preparação: o joelho mais dobrado antes da soltura; se as pernas quase não dobram, o cotovelo mais fechado.
        val whole = l.filter { it.tMs in release.tMs - 1300..release.tMs - 60 }; if (whole.isEmpty()) return null
        // Ainda batendo bola (braço esticado e mão lá embaixo) não é preparação: vale o que vem depois do último drible.
        val dribble = whole.indexOfLast { (elbow(it, right) ?: 0f) > 140f && (lift(it, right, torso) ?: 0f) < -.7f }; val before = whole.drop(dribble + 1).takeIf { it.size >= 2 } ?: whole
        val bent = before.filter { anyKnee(it, right) != null }; val span = bent.map { anyKnee(it, right)!! }.let { if (it.isEmpty()) 0f else it.max() - it.min() }
        val set = (if (bent.isNotEmpty() && span >= 10f) bent.minByOrNull { anyKnee(it, right)!! } else before.filter { elbow(it, right) != null }.minByOrNull { elbow(it, right)!! }) ?: before.last()
        // Finalização: o braço que continua no alto depois de a bola sair.
        val after = l.filter { it.tMs > release.tMs }; val high = after.takeWhile { (lift(it, right, torso) ?: .3f) > .1f }
        val finish = high.filter { it.tMs - release.tMs >= 120 && elbow(it, right) != null }.minByOrNull { abs(it.tMs - release.tMs - 330) } ?: high.lastOrNull() ?: after.firstOrNull()
        val at = listOfNotNull(Phase.SET to set, Phase.RELEASE to release, finish?.let { Phase.FINISH to it }).toMap()
        val elbows = at.mapNotNull { (k, s) -> elbow(s, right)?.let { k to it } }.toMap(); val knees = at.mapNotNull { (k, s) -> anyKnee(s, right)?.let { k to it } }.toMap()

        val c = ArrayList<Check>()
        /** [soft]: quanto fora da faixa até a medida não valer nada. */
        fun check(id: String, name: String, v: Float?, unit: String, lo: Float, hi: Float, soft: Float, w: Int, low: String, over: String) { if (v == null) return
            val off = if (v < lo) lo - v else if (v > hi) v - hi else 0f; val pts = (1f - off / soft).coerceIn(0f, 1f); c += Check(id, name, v, unit, lo, hi, pts, w, if (pts >= .8f) null else if (v < lo) low else over) }
        check("joelho", "Joelho na preparação", knees[Phase.SET], "°", 95f, 140f, 30f, 25, "Agachou demais. Desça um pouco menos para subir mais rápido.", "Dobre mais os joelhos: a força do arremesso vem das pernas.")
        check("cotovelo_base", "Cotovelo na preparação", elbows[Phase.SET], "°", 45f, 105f, 35f, 10, "O braço está muito fechado. Deixe a bola um pouco à frente do rosto.", "Traga a bola mais para perto antes de subir, com o cotovelo dobrado.")
        check("cotovelo", "Cotovelo na soltura", elbows[Phase.RELEASE], "°", 155f, 180f, 35f, 25, "Estique mais o braço na hora de soltar a bola.", "")
        val sh = release.mid(11, 12); val hp = release.mid(23, 24)
        check("inclinacao", "Inclinação do tronco", if (sh == null || hp == null) null else abs(Math.toDegrees(atan2((sh.x - hp.x).toDouble(), (hp.y - sh.y).toDouble())).toFloat()), "°", 0f, 10f, 16f, 15, "", "O tronco está inclinando na soltura. Suba reto, com o peito para a cesta.")
        // Da bola na posição mais baixa da subida até sair da mão.
        check("tempo", "Tempo de soltura", (release.tMs - set.tMs) / 1000f, "s", .2f, .75f, .5f, 10, "Saiu apressado. Complete a subida antes de soltar.", "Demorou para soltar. Faça a subida e a soltura num movimento só.")
        // Só vale se a gravação alcança o bastante depois da soltura para saber quando o braço desceu.
        val dropped = after.size > high.size; val hold = (high.lastOrNull()?.tMs ?: release.tMs) - release.tMs
        check("segura", "Braço no alto depois da soltura", if (dropped || hold >= 350) hold / 1000f else null, "s", .35f, 9f, .35f, 15, "Segure o braço no alto até a bola chegar ao aro.", "")
        // A base só dá para medir com o jogador de frente ou de costas: de lado, um pé cobre o outro.
        // Só de frente ou de costas: de lado, os ombros quase somem e a conta não vale.
        val width = stand(l, release.tMs).mapNotNull { s -> val s1 = s[11]; val s2 = s[12]; val f1 = s[27]; val f2 = s[28]; if (s1 == null || s2 == null || f1 == null || f2 == null) null else abs(s1.x - s2.x).takeIf { it >= .42f * torso }?.let { abs(f1.x - f2.x) / it } }
        check("base", "Abertura dos pés", if (width.isEmpty()) null else median(width).takeIf { it >= .2f /* um pé cobrindo o outro: a pessoa está virada */ }, "x", .7f, 1.7f, .7f, 10, "Abra mais os pés, na largura dos ombros.", "Os pés estão abertos demais. Deixe na largura dos ombros.")
        feet(l, release.tMs)?.let { c += it }
        if (c.count { it.id == "joelho" || it.id == "cotovelo" || it.id == "inclinacao" } < 2) return null
        val score = (100f * c.sumOf { (it.points * it.weight).toDouble() } / c.sumOf { it.weight }).toFloat().roundToInt()
        // Impulso: quanto os pés saíram do chão, comparado com a altura da pessoa em pé. Informa, mas não vale nota.
        val stand = l.mapNotNull { s -> val n = s[0]; val f = s.mid(27, 28); if (n == null || f == null) null else f.y - n.y }.maxOrNull(); val floor = before.mapNotNull { it.mid(27, 28)?.y }.let { if (it.size < 3) null else median(it) }
        val air = l.filter { it.tMs in release.tMs - 250..release.tMs + 350 }.mapNotNull { it.mid(27, 28)?.y }.minOrNull()
        if (stand != null && stand > 0 && floor != null && air != null) { val cm = (floor - air) / (stand / .9f) * heightCm; if (cm in 3f..90f) c += Check("impulso", "Impulso", cm, " cm", 0f, 90f, 1f, 0, null) }
        return Form(right, at, elbows, knees, c, score, lean)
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
