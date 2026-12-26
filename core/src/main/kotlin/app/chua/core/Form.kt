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

/** Uma medida do arremesso, a faixa boa ([lo] a [hi]) e quanto ela valeu, de 0 a 1. */
class Check(val id: String, val name: String, val value: Float, val unit: String, val lo: Float, val hi: Float, val points: Float, val weight: Int, val tip: String?) {
    val good get() = points >= .8f
    val text get() = if (unit == "s") "%.2f s".format(java.util.Locale("pt", "BR"), value) else if (unit == "x") "%.1f×".format(java.util.Locale("pt", "BR"), value) else "${value.roundToInt()}$unit"
}

/** Raio-X de um arremesso. Tudo é medido na imagem, em duas dimensões: são estimativas, e a posição da câmera pesa. */
class Form(/** Braço que arremessa: direito ou esquerdo do jogador. */ val right: Boolean, val at: Map<Phase, Stance>,
    val elbow: Map<Phase, Float>, val knee: Map<Phase, Float>, val checks: List<Check>, val score: Int) {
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

    /** Tira o tremor: cada junta vira a mediana dela com os quadros vizinhos. */
    fun calm(l: List<Stance>): List<Stance> = l.mapIndexed { i, s -> val near = listOfNotNull(l.getOrNull(i - 1), s, l.getOrNull(i + 1)).filter { abs(it.tMs - s.tMs) <= 130 }
        if (near.size < 3) s else Stance(s.tMs, s.p.mapValues { (k, v) -> val q = near.mapNotNull { it[k] }; if (q.size < 3) v else Pt(median(q.map { it.x }), median(q.map { it.y })) }) }

    /** Tira corpos impossíveis (tronco de outro tamanho, pernas encolhidas) e, se a imagem cortou no meio, fica só com o trecho da soltura. */
    fun sane(l: List<Stance>, leave: Long): List<Stance> { fun torso(s: Stance): Float? { val a = s.mid(11, 12); val b = s.mid(23, 24); return if (a == null || b == null) null else a.to(b) }
        val near = l.filter { it.tMs in leave - 500..leave + 300 }.mapNotNull(::torso).ifEmpty { l.mapNotNull(::torso) }.filter { it > 1f }; if (near.isEmpty()) return emptyList(); val m = median(near)
        val ok = l.filter { s -> val t = torso(s) ?: return@filter false; val f = s.mid(27, 28); t / m in .6f..1.6f && (f == null || f.to(s.mid(23, 24)!!) > .6f * t) }
        val parts = ArrayList<ArrayList<Stance>>(); for (s in ok) { val p = parts.lastOrNull()?.last(); val far = p != null && p.mid(23, 24)!!.to(s.mid(23, 24)!!) > (.9f + (s.tMs - p.tMs) / 250f) * m; if (p == null || far) parts += arrayListOf(s) else parts.last() += s }
        return parts.maxByOrNull { p -> p.count { it.tMs in leave - 400..leave + 250 } * 100 + p.size }.orEmpty() }

    /** Lê o arremesso. [leave]: quando a bola saiu da mão, segundo o motor (pode errar algumas dezenas de milissegundos). [heightCm]: altura do jogador. */
    fun read(all: List<Stance>, leave: Long, heightCm: Int = 170): Form? {
        val l = calm(sane(all.sortedBy { it.tMs }.filter { it.tMs in leave - 1800..leave + 1000 }, leave)); if (l.size < 6) return null
        val torsos = l.mapNotNull { s -> val a = s.mid(11, 12); val b = s.mid(23, 24); if (a == null || b == null) null else a.to(b) }.filter { it > 1f }; if (torsos.size < 4) return null
        val torso = median(torsos)
        val near = l.filter { it.tMs in leave - 600..leave + 300 }
        // O braço do arremesso é o que mais estica com a mão no alto; a outra mão só guia a bola.
        fun reach(r: Boolean): Float { val up = near.filter { (lift(it, r, torso) ?: -9f) > .2f }.mapNotNull { elbow(it, r) }; if (up.isEmpty()) return -1f
            val low = l.filter { it.tMs < leave }.mapNotNull { elbow(it, r) }.minOrNull() ?: 180f; return up.max() + .5f * (up.max() - low) }
        val a = reach(true); val b = reach(false); if (a < 0f && b < 0f) return null; val right = a >= b
        // Soltura: primeiro quadro com a mão acima do ombro e o braço quase no máximo da extensão.
        val up = near.filter { (lift(it, right, torso) ?: -9f) > .2f && elbow(it, right) != null }; val most = up.maxOf { elbow(it, right)!! }
        if (most < 110f) return null // não esticou o braço: não é um arremesso
        val release = up.first { elbow(it, right)!! >= most - 10f }
        // Preparação: o joelho mais dobrado antes da soltura; se as pernas quase não dobram, o cotovelo mais fechado.
        val before = l.filter { it.tMs in release.tMs - 1300..release.tMs - 60 }; if (before.isEmpty()) return null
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
        val s1 = set[11]; val s2 = set[12]; val f1 = set[27]; val f2 = set[28]; val shoulders = if (s1 != null && s2 != null) abs(s1.x - s2.x) else 0f
        check("base", "Abertura dos pés", if (f1 == null || f2 == null || shoulders < .42f * torso) null else abs(f1.x - f2.x) / shoulders, "x", .7f, 1.7f, .7f, 10, "Abra mais os pés, na largura dos ombros.", "Os pés estão abertos demais. Deixe na largura dos ombros.")
        if (c.count { it.id == "joelho" || it.id == "cotovelo" || it.id == "inclinacao" } < 2) return null
        val score = (100f * c.sumOf { (it.points * it.weight).toDouble() } / c.sumOf { it.weight }).toFloat().roundToInt()
        // Impulso: quanto os pés saíram do chão, comparado com a altura da pessoa em pé. Informa, mas não vale nota.
        val stand = l.mapNotNull { s -> val n = s[0]; val f = s.mid(27, 28); if (n == null || f == null) null else f.y - n.y }.maxOrNull(); val floor = before.mapNotNull { it.mid(27, 28)?.y }.let { if (it.size < 3) null else median(it) }
        val air = l.filter { it.tMs in release.tMs - 250..release.tMs + 350 }.mapNotNull { it.mid(27, 28)?.y }.minOrNull()
        if (stand != null && stand > 0 && floor != null && air != null) { val cm = (floor - air) / (stand / .9f) * heightCm; if (cm in 3f..90f) c += Check("impulso", "Impulso", cm, " cm", 0f, 90f, 1f, 0, null) }
        return Form(right, at, elbows, knees, c, score)
    }

    /** Quanto os arremessos se parecem, de 0 a 100: cada grau de variação no cotovelo, no joelho e no tronco tira pontos. Nulo com menos de 3. */
    fun steady(l: List<List<Pair<String, Float>>>): Int? { if (l.size < 3) return null
        val devs = listOf("joelho", "cotovelo", "cotovelo_base", "inclinacao").mapNotNull { id -> val v = l.mapNotNull { s -> s.firstOrNull { it.first == id }?.second }; if (v.size < 3) null else { val m = v.average(); sqrt(v.sumOf { (it - m) * (it - m) } / v.size) } }
        return if (devs.isEmpty()) null else (100 - 4 * devs.average()).roundToInt().coerceIn(0, 100) }
}
