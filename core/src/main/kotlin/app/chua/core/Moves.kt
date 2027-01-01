package app.chua.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Por que a repetição não valeu: o que aparece na tela e o que a voz diz. */
enum class Fix(val text: String, val voice: String) {
    TILT("INCLINE MAIS", "Incline mais a cabeça"), TURN("GIRE MAIS", "Gire mais a cabeça"), SHRUG("SUBA MAIS OS OMBROS", "Suba mais os ombros"), CALM("CORPO PARADO", "Deixe o corpo parado"),
    ARMS_OUT("ABRA OS BRAÇOS", "Abra os braços"), BIGGER("CÍRCULO MAIOR", "Faça um círculo maior"), SMALLER("CÍRCULO MENOR", "Faça um círculo menor"), ON_SHOULDERS("MÃOS NOS OMBROS", "Mãos nos ombros"), ELBOWS("SUBA OS COTOVELOS", "Suba os cotovelos"),
    ARMS_FRONT("BRAÇOS À FRENTE", "Braços à frente"), WAIST("MÃOS NA CINTURA", "Mãos na cintura"), HIPS("GIRE MAIS O QUADRIL", "Gire mais o quadril"), DEEPER("DESÇA MAIS", "Desça mais"), NO_JUMP("SEM SALTAR", "Sem saltar"), THIGHS("MÃOS NAS COXAS", "Mãos nas coxas"), BEND("DOBRE OS JOELHOS", "dobre os joelhos"),
    RIGHT_FOOT("LEVANTE O PÉ DIREITO", "Levante o pé direito"), LEFT_FOOT("LEVANTE O PÉ ESQUERDO", "Levante o pé esquerdo"), TIPTOE("SUBA MAIS", "Suba mais"), STRAIGHT("PERNAS ESTICADAS", "Pernas esticadas"),
    STEP("MEXA OS PÉS", "Mexa os pés"), SLOWER("MAIS DEVAGAR", "Mais devagar"), FEET_UP("SUBA MAIS OS PÉS", "Suba mais os pés"), FEET_IN("PÉS EMBAIXO DO CORPO", "Pés embaixo do corpo"), FEET_OUT("ABRA MAIS OS PÉS", "Abra mais os pés"), SPOT("FIQUE NO LUGAR", "Fique no lugar"), STAND("FIQUE EM PÉ", "Fique em pé"), FASTER("MAIS RÁPIDO", "Mais rápido"), KNEE_UP("SUBA MAIS O JOELHO", "Suba mais o joelho"), KNEE_LOW("BAIXE O JOELHO", "Joelho baixo, passos curtos"), LOW("FIQUE MAIS BAIXO", "Fique mais baixo"), CROSS("NÃO CRUZE OS PÉS", "Não cruze os pés"), FAR("VÁ MAIS LONGE", "Vá mais longe"),
    BOUNCE("DRIBLE", "Drible a bola"), RIGHT_HAND("MÃO DIREITA", "mão direita"), LEFT_HAND("MÃO ESQUERDA", "mão esquerda"), SWAP("TROQUE DE MÃO", "Troque de mão"), TWO_HANDS("USE AS DUAS MÃOS", "Use as duas mãos"), TOGETHER("AS DUAS JUNTAS", "As duas juntas"), APART("UMA DE CADA VEZ", "Uma de cada vez"), HOLD("BOLA NA MÃO", "Passe a bola de mão em mão"), BALL("MOSTRE A BOLA", "Mostre a bola para a câmera"), HEIGHT("BOLA NA ALTURA CERTA", "Bola na altura certa"),
    STAGGER("UM PÉ À FRENTE", "Ponha um pé à frente do outro"), JUMP("SALTE", "salta"), FLOOR("MÃOS NO CHÃO", "mãos no chão"), RISE("SUBA MAIS", "Suba mais"), LEGS_DOWN("PERNAS NO CHÃO", "Pernas no chão"), SIDE_HOP("SALTE DE LADO", "Salte de um pé para o outro"), LEGS_UP("SUBA AS PERNAS", "Suba as pernas junto"), LINE("CORPO RETO", "corpo reto"),
    LEGS_TOO("ABRA AS PERNAS", "Abra as pernas também"), ARMS_TOO("MÃOS ACIMA DA CABEÇA", "Mãos acima da cabeça"), BOTH("ABRA E FECHE TUDO", "Braços e pernas abrem juntos") }

/** As medidas de um instante, em troncos da própria pessoa. Sem a junta, NaN. */
internal class Snap(val t: Long, val v: FloatArray) { operator fun get(i: Int) = v[i] }

/**
 * Confere um movimento e só conta a repetição completa e certa. Cada movimento tem a sua medida principal (o que vai e volta) e as condições
 * que separam ele dos outros: um joelho alto não vira polichinelo, um agachamento não vira giro de quadril.
 * Não sabe de tela nem de câmera: recebe o corpo e o relógio.
 */
class Moves(/** O movimento do boneco, que dá nome à regra. */ val id: String, /** Duração normal de uma volta, para os de posição. */ private val lapMs: Long = 1200L, /** As pernas já medidas em pé, passadas de um movimento para o outro. */ val legs: Legs = Legs(), /** Há quem ache a bola? Sem isso, a mão decide sozinha. */ private val sight: Boolean = true) {
    /** Certas e erradas até agora. */
    var good = 0; private set
    var bad = 0; private set
    /** O que corrigir agora; nulo quando está certo. */
    var fix: Fix? = null; private set
    /** Cada correção e quantas vezes ela apareceu. */
    val faults = LinkedHashMap<Fix, Int>()
    /** Tempo fazendo o movimento certo. */
    var activeMs = 0L; private set
    /** Entre uma repetição e outra, quanto demorou a última. */
    var lastMs = 0L; private set
    private val rule = RULES.getValue(id)
    val unit get() = rule.unit
    /** Até onde o corpo precisa aparecer. */
    val frame get() = rule.frame
    private val past = ArrayDeque<Snap>(); private var size = 0f; private var wide = 0f
    private var fixAt = -9_000L; private var badAt = -9_000L; private var goodAt = -9_000L; private var t0 = -1L; private var was = -1L
    private var ballAt = -9_000L; private var clock = 0L

    /** Recomeça no meio (perdeu a pessoa, pausa): o que estava pela metade não vale; o que já contou fica. */
    fun half() { past.clear(); track.reset(); legs.reset(keep = true); origin = null; size = 0f; wide = 0f; was = -1L }

    /** Depois de ver a pessoa em pé ([legs] já mediu), começa a valer. */
    fun start() = half()

    /** [beat] = mão que acabou de driblar. [ball] = onde a bola está, quando a câmera a acha. Devolve quantas repetições certas acabaram agora. */
    fun step(t: Long, raw: Pose, beat: Hand? = null, ball: Pt? = null): Int {
        if (!raw.ok) return 0
        if (was >= 0 && t - was > 900) half(); if (t0 < 0) t0 = t
        val dt = if (was < 0) 0L else t - was; was = t; clock = t
        val b = raw.grounded(if (size > 0f) size else raw.torso); legs.step(t, b); val s = snap(t, b, ball); if (ball != null) ballAt = t
        past.addLast(s); while (past.size > 2 && t - past.first().t > 6_000) past.removeFirst()
        val sh = b.shoulders!!; val hp = b.hips!!; val up = hp.y - sh.y > abs(hp.x - sh.x); val n = if (up) rule.step(this, s, beat) else { if (idle(t) > 2_500) wrong(Fix.STAND, false); track.reset(); 0 }; if (n > 0) { good += n; lastMs = t - goodAt; goodAt = t; fix = null }
        if (fix != null && t - fixAt > 1_600) fix = null
        if (t - goodAt < rule.pause && goodAt > 0 || rule.hold && fix == null) activeMs += dt
        return n }
    /** Está fazendo certo agora? */
    val doing get() = goodAt > 0 && clock - goodAt < rule.pause && fix == null
    internal fun ballSeen(t: Long, ms: Long = 1_500) = t - ballAt < ms
    /** Exercício com bola e nenhuma bola à vista. */ internal fun noBall(t: Long) = sight && !ballSeen(t, 3_000)
    private var origin: Pt? = null
    /** Tentou e não valeu. [count] falso: só avisa. */
    internal fun wrong(f: Fix, count: Boolean = true) { fix = f; fixAt = clock; if (count && clock - badAt > 650) { badAt = clock; bad++; faults[f] = (faults[f] ?: 0) + 1 } }
    /** Quanto tempo faz que acertou ou que começou. */
    internal fun idle(t: Long) = t - max(max(goodAt, t0), badAt)
    internal val track = Track()

    /** Menor e maior valor de uma medida desde [from]. Quadros sem a junta não entram; se faltar na maioria, NaN. */
    internal fun low(i: Int, from: Long): Float = fold(i, from) { a, b -> min(a, b) }
    internal fun high(i: Int, from: Long): Float = fold(i, from) { a, b -> max(a, b) }
    /** O segundo maior valor: um quadro sozinho, fora dos outros, é leitura ruim da câmera. [sign] -1 = para o lado negativo. */
    internal fun twice(i: Int, from: Long, sign: Int = 1): Float { var a = -99f; var b = -99f; for (p in past) if (p.t >= from && !p[i].isNaN()) { val x = sign * p[i]; if (x > a) { b = a; a = x } else if (x > b) b = x }; return if (b == -99f) 0f else b }
    /** O quanto a medida andou, sem contar os quadros dos extremos (um em cada doze de cada lado): ali mora o erro do detector. */
    internal fun span(i: Int, from: Long): Float { val l = ArrayList<Float>(); var all = 0; for (p in past) if (p.t >= from) { all++; if (!p[i].isNaN()) l += p[i] }; if (l.isEmpty() || l.size * 2 < all && i < BX) return Float.NaN; l.sort(); val cut = (l.size + 6) / 12; return l[l.size - 1 - cut] - l[cut] }
    /** O quanto os pés abriram além do normal deles, sem olhar qual está de que lado: o detector às vezes troca um pelo outro. */
    internal fun opens(from: Long): Float { val l = past.filter { it.t >= from && !it[SP].isNaN() }.map { abs(it[SP]) }.sorted(); return if (l.size < 4) 0f else l[l.size - 1 - l.size / 12] - l[l.size / 2] }
    /** O mesmo, com os extremos: para separar quem passa depressa por um lugar de quem fica nele. */ internal fun full(i: Int, from: Long) = high(i, from) - low(i, from)
    internal fun mean(i: Int, from: Long): Float { var s = 0f; var n = 0; for (p in past) if (p.t >= from && !p[i].isNaN()) { s += p[i]; n++ }; return if (n == 0) Float.NaN else s / n }
    /** O quanto cada medida balança e se as duas balançam juntas (1), ao contrário (-1) ou sem relação (0). */
    private fun pair(i: Int, j: Int, from: Long): Triple<Float, Float, Float> { val p = past.filter { it.t >= from && !it[i].isNaN() && !it[j].isNaN() }; if (p.size < 5) return Triple(0f, 0f, 0f); val a = p.map { it[i] }.average(); val b = p.map { it[j] }.average()
        var x = 0.0; var y = 0.0; var z = 0.0; for (q in p) { val u = q[i] - a; val w = q[j] - b; x += u * u; y += w * w; z += u * w }; return Triple(sqrt(x / p.size).toFloat(), sqrt(y / p.size).toFloat(), if (x * y == 0.0) 0f else (z / sqrt(x * y)).toFloat()) }
    private inline fun fold(i: Int, from: Long, f: (Float, Float) -> Float): Float { var r = Float.NaN; var n = 0; var all = 0; for (p in past) if (p.t >= from) { all++; val x = p[i]; if (!x.isNaN()) { r = if (r.isNaN()) x else f(r, x); n++ } }; return if (n * 2 < all && i < BX) Float.NaN else r }

    /** Comprimento da coxa, em troncos. */ private var thigh = THIGH
    private val soft = FloatArray(N) { Float.NaN }; private var r1 = FloatArray(N) { Float.NaN }; private var r2 = FloatArray(N) { Float.NaN }
    /** Pernas desta pessoa em relação às de um adulto médio: criança e gente alta abrem e levantam os pés na medida delas. */ private val leg get() = if (legs.seen && legs.size > 0f) (legs.stand / legs.size / LEGS).let { if (it < .52f) 1f /* deitado ou sentado, não é altura de pé */ else it.coerceIn(.55f, 1.25f) } else 1f
    private fun snap(t: Long, b: Pose, ball: Pt?): Snap {
        size = if (size == 0f) b.torso else if (b.torso > size) size + .3f * (b.torso - size) else size - .004f * (size - b.torso); val k = if (legs.seen) legs.size else size
        val s = b.shoulders!!; val h = b.hips!!; val a11 = b[11]!!; val a12 = b[12]!!; val w = a11.to(a12); wide = if (w > wide) wide + .3f * (w - wide) else wide - .003f * (wide - w)
        val o0 = origin ?: h.also { origin = it }; val v = FloatArray(N) { Float.NaN }; fun put(i: Int, x: Float?) { if (x != null && !x.isNaN()) v[i] = x }
        val nose = b[0]; val el = b[7]; val er = b[8]; val ears = if (el != null && er != null) Pt((el.x + er.x) / 2, (el.y + er.y) / 2) else null
        if (el != null && er != null && el.to(er) > .1f * k) put(TILT, (er.y - el.y) / max(wide, .4f * k))
        if (nose != null && ears != null) put(TURN, (nose.x - ears.x) / max(wide, .4f * k))
        val top = ears ?: nose; if (top != null) { put(SHRUG, (top.y - s.y) / k); put(HEAD, (h.y - top.y) / k) }
        // Coxa comprida ou curta muda a altura do joelho: vale a coxa da própria pessoa, medida quando ela está em pé.
        val kl = b[25]; val kr = b[26]; if (kl != null && kr != null && abs(kl.y - kr.y) < .06f * k && (!legs.seen || !legs.flying && legs.depth < .06f)) thigh += .15f * (((kl.y + kr.y) / 2 - h.y) / k - thigh).coerceIn(-.3f, .3f); thigh = thigh.coerceIn(.42f, 1.2f)
        for (q in 0..1) { val sg = if (q == 0) -1 else 1; val sh = b[11 + q]!!; val hp = b[23 + q]
            b[15 + q]?.let { z -> put(WL + q, (sh.y - z.y) / k); put(XL + q, sg * (z.x - sh.x) / k); put(SL + q, z.to(sh) / k); if (hp != null) put(HL + q, z.to(hp) / k); b[25 + q]?.let { g -> put(GL + q, z.to(g) / k * (THIGH / thigh)) } }
            b[13 + q]?.let { e -> put(EL + q, (sh.y - e.y) / k) }
            b[25 + q]?.let { g -> put(KL + q, 1 - (g.y - h.y) / k * (THIGH / thigh)) }; b[31 + q]?.let { z -> put(TL + q, (o0.y - z.y) / k) }
            b[27 + q]?.let { a -> if (legs.seen) put(LL + q, (legs.ground - a.y) / k) } }
        val wl = b[15]; val wr = b[16]; if (wl != null && wr != null) { put(WW, abs(wl.x - wr.x) / k); put(MX, ((wl.x + wr.x) / 2 - h.x) / k); put(MY, (s.y - (wl.y + wr.y) / 2) / k) }
        val al = b[27]; val ar = b[28]; if (al != null && ar != null) { put(HIPX, (h.x - (al.x + ar.x) / 2) / k); put(SP, (ar.x - al.x) / k / leg); put(LEG, (max(al.y, ar.y) - h.y) / k); put(ANK, (o0.y - (al.y + ar.y) / 2) / k); put(FX, ((al.x + ar.x) / 2 - o0.x) / k); put(LD, (al.y - ar.y) / k / leg) }
        if (legs.seen) { put(DEP, legs.depth); put(AIR, if (legs.air) 1f else 0f) }
        put(BODY, (o0.y - h.y) / k); put(HX, (h.x - o0.x) / k); put(LEAN, (s.x - h.x) / k); put(TORSO, b.torso / k)
        if (ball != null) { v[BX] = (ball.x - h.x) / k; v[BY] = (s.y - ball.y) / k; val d = listOfNotNull(b[15], b[16]).minOfOrNull { it.to(ball) }; if (d != null) v[BH] = d / k }
        // O valor do meio entre três quadros: um quadro sozinho, longe dos vizinhos, é leitura ruim.
        val raw = v.copyOf(); for (i in 0 until BX) if (i != AIR && i != DEP && i !in WL..ER && i !in WW..MY /* as mãos são rápidas demais para isto */ && !v[i].isNaN() && !r1[i].isNaN() && !r2[i].isNaN()) v[i] = max(min(v[i], r1[i]), min(max(v[i], r1[i]), r2[i])); r2 = r1; r1 = raw
        // Alisa o tremor do detector sem atrasar o movimento.
        for (i in 0 until BX) { val o = soft[i]; if (v[i].isNaN()) soft[i] = Float.NaN else { v[i] = if (o.isNaN() || i == AIR) v[i] else o + .6f * (v[i] - o); soft[i] = v[i] } }
        return Snap(t, v) }

    /** Estado dos detectores desta regra. */
    internal class Track { val a = Swing(); val c = Swing(); val sides = Sides(); val walk = Walk(); val cross = Cross(); var hold = -1L; var bonus = 0; var aAt = -9_000L; var cAt = -9_000L; var last: Hand? = null; var lastAt = -9_000L; var swaps = 0; var gone = 0L
        fun reset() { a.reset(); c.reset(); sides.reset(); walk.reset(); cross.reset(); hold = -1L; aAt = -9_000L; cAt = -9_000L; last = null; lastAt = -9_000L; gone = 0L; bonus = 0 } }

    /** Vai e volta de uma medida: acaba quando ela subiu e já voltou a maior parte do caminho. */
    internal class Swing { private var lo = Float.NaN; private var hi = 0f; private var up = false; private var at = 0L; private var hiAt = 0L; var amp = 0f; private set; var from = 0L; private set; var took = 0L; private set; var peak = 0f; private set; val rising get() = up
        fun reset() { lo = Float.NaN; up = false }
        /** [min] = quanto precisa subir para ser uma tentativa. Verdadeiro quando o vai e volta terminou. */
        fun step(t: Long, v: Float, min: Float): Boolean { if (v.isNaN()) return false; if (lo.isNaN()) { lo = v; at = t; return false }
            if (!up) { if (v < lo) { lo = v; at = t } else lo += .01f * (v - lo); if (v > lo + min) { up = true; hi = v; hiAt = t }; return false }
            if (v > hi) { hi = v; hiAt = t }
            if (t - at > 9_000) { up = false; lo = v; at = t; return false }
            if (v < hi - .62f * (hi - lo)) { amp = hi - lo; peak = hi; from = at; took = t - at; up = false; lo = v; at = t; return true }
            return false } }
    /** Vai para um lado e para o outro do meio: conta quando os dois lados foram visitados e voltou ao meio. */
    internal class Sides { private var first = 0; private var second = false; private var top = 0f; var from = 0L; private set; /** O quanto chegou o lado mais curto da última tentativa. */ var reach = 0f; private set; private var mid = Float.NaN
        fun reset() { first = 0; second = false; top = 0f; mid = Float.NaN }
        fun step(t: Long, v: Float, thr: Float): Boolean { if (v.isNaN()) return false; mid = if (mid.isNaN()) 0f else mid
            val z = if (v > thr) 1 else if (v < -thr) -1 else 0
            if (first == 0) { if (z != 0) { first = z; from = t - 300 }; return false }
            if (!second) { if (z == -first) second = true; return false }
            if (abs(v) < .45f * thr || z == first) { val again = z == first; second = false; first = if (again) z else 0; return true }
            return false } }
    /** Um pé de cada vez. Devolve o lado que acabou de descer. */
    internal class Walk { private var side = 0; private var at = 0L; private var last = 0; /** Altura do joelho no último passo (1 = na linha do quadril; em pé, perto de 0,2) e altura do pé. */ var knee = 0f; private set; var lift = 0f; private set; private var k = 0f; private var l = 0f; var gap = 9_000L; private set; /** Média dos últimos passos. */ var beat = 0f; private set; private var lastAt = -9_000L; private var mid = 0f; /** O quanto esse joelho passou do outro. */ var over = 0f; private set; private var o = 0f; /** O mesmo pé de novo. */ var same = false; private set
        fun reset() { side = 0; last = 0; k = 0f; l = 0f; o = 0f; mid = 0f; beat = 0f; lastAt = -9_000L }
        fun step(t: Long, s: Snap, thr: Float): Int { val raw = s[LD]; if (raw.isNaN()) return 0
            mid = (mid + .02f * (raw - mid)).coerceIn(-.5f * thr, .5f * thr) /* um pé só subindo não pode virar o meio */; val d = raw - mid; val now = if (d > thr) 1 else if (d < -thr) -1 else if (abs(d) > thr * .55f && side != 0 && (d > 0) == (side > 0)) side else 0
            var out = 0
            if (now != side) { if (side != 0 && t - at >= 45) { out = side; knee = k; lift = l; over = o; same = side == last; last = side; gap = t - lastAt; lastAt = t; beat = if (beat == 0f || gap > 1_600) min(gap, 1_600L).toFloat() else beat + .35f * (gap - beat) }; side = now; at = t; k = 0f; l = 0f; o = 0f }
            if (side != 0) { val q = s[if (side < 0) KL else KR]; if (!q.isNaN()) k = max(k, q); val z = s[if (side < 0) KR else KL]; if (!q.isNaN() && !z.isNaN()) o = max(o, q - z); l = max(l, abs(d)) }
            return out } }
    /** Travessia de um lado ao outro, medida no chão. */
    internal class Cross { private var ext = Float.NaN; private var dir = 0; var from = 0L; private set; private var at = 0L
        fun reset() { ext = Float.NaN; dir = 0 }
        fun step(t: Long, x: Float, min: Float): Boolean { if (x.isNaN()) return false; if (ext.isNaN()) { ext = x; at = t; return false }
            if (dir == 0) { if (abs(x - ext) >= min) { dir = if (x > ext) 1 else -1; ext = x; from = at; at = t; return true }; return false }
            if (dir * (x - ext) >= 0) { ext = x; at = t; return false }
            if (dir * (ext - x) >= min) { dir = -dir; ext = x; from = at; at = t; return true }
            return false } }

    internal class Rule(val unit: String, val frame: Body, /** Passado este tempo sem acertar, deixou de estar fazendo. */ val pause: Long = 2_500, val hold: Boolean = false, val step: Moves.(Snap, Hand?) -> Int) { fun step(m: Moves, s: Snap, beat: Hand?) = m.step(s, beat) }
    /** Até onde a câmera precisa ver. */
    enum class Body(val text: String) { HIPS("da cabeça ao quadril"), KNEES("da cabeça aos joelhos"), FEET("da cabeça aos pés") }

    companion object { private const val THIGH = .86f; private const val LEGS = 1.6f
        internal const val TILT = 0; internal const val TURN = 1; internal const val SHRUG = 2; internal const val HEAD = 3; internal const val WL = 4; internal const val WR = 5; internal const val XL = 6; internal const val XR = 7; internal const val SL = 8; internal const val SR = 9
        internal const val HL = 10; internal const val HR = 11; internal const val GL = 12; internal const val GR = 13; internal const val EL = 14; internal const val ER = 15; internal const val KL = 16; internal const val KR = 17; internal const val LL = 18; internal const val LR = 19
        internal const val WW = 20; internal const val MX = 21; internal const val MY = 22; internal const val HIPX = 23; internal const val SP = 24; internal const val LEG = 25; internal const val ANK = 26; internal const val DEP = 27; internal const val AIR = 28; internal const val BODY = 29
        internal const val HX = 30; internal const val LEAN = 31; internal const val TORSO = 32; internal const val TL = 33; internal const val TR = 34; internal const val FX = 35; internal const val LD = 36; internal const val BX = 37; internal const val BY = 38; /** A bola até a mão mais perto. */ internal const val BH = 39; private const val N = 40
        /** Os joelhos aparecem e os tornozelos não: o pé fica onde a canela o deixaria. */
        internal fun Pose.grounded(size: Float): Pose = if (this[27] != null && this[28] != null) this else { val add = HashMap<Int, Pt>()
            for (q in 0..1) { val k = this[25 + q]; val h = this[23 + q]; if (this[27 + q] == null && k != null && h != null) add[27 + q] = Pt(k.x + (k.x - h.x) * .8f, k.y + .84f * size) }
            if (add.isEmpty()) this else with(add) }

        /** Mede [v], e a cada ida e volta confere [checks]: a primeira que falhar é a correção. */
        private fun swing(unit: String, frame: Body, least: Float, try_: Float, short: Fix, v: (Snap) -> Float, ms: LongRange = 300L..7_000L, pause: Long = 4_000, checks: Moves.(Long, Float) -> Fix?) = Rule(unit, frame, pause) { s, _ ->
            if (!track.a.step(s.t, v(s), try_)) 0 else { val a = track.a; val f = checks(a.from, a.amp); if (a.took !in ms) 0 else if (f != null) { wrong(f); 0 } else if (a.amp < least) { wrong(short); 0 } else 1 } }
        private fun sides(unit: String, frame: Body, thr: Float, try_: Float, short: Fix, i: Int, checks: Moves.(Long) -> Fix?) = Rule(unit, frame, 5_000) { s, _ -> val ok = track.sides.step(s.t, s[i], thr)
            if (track.a.step(s.t, abs(s[i]), try_) && track.a.amp < thr * .9f && track.a.peak < thr) { wrong(checks(track.a.from) ?: short); 0 } else if (!ok) 0 else { val f = checks(track.sides.from); if (f != null) { wrong(f); 0 } else 1 } }
        /** Ficar na posição: uma repetição a cada volta do boneco, só enquanto a posição está certa. */
        private fun hold(unit: String, frame: Body, ok: Moves.(Snap) -> Fix?) = Rule(unit, frame, 2_000, hold = true) { s, _ -> val f = ok(s); val k = track
            if (f != null) { if (k.gone == 0L) k.gone = s.t; if (s.t - k.gone > 500) { k.hold = -1; wrong(f, count = s.t - k.gone > 1_500 && s.t - k.gone < 1_600) }; 0 } else { k.gone = 0L; if (k.hold < 0) { k.hold = s.t; 0 } else if (s.t - k.hold >= lapMs) { k.hold += lapMs; 1 } else 0 } }
        private fun Moves.feetStill(from: Long) = !(opens(from) > (if (max(twice(SP, from), twice(SP, from, -1)) > 1.25f) .25f else .45f)) && !(span(LD, from) > .20f) && !(span(FX, from) > .30f) && !(high(TL, from) - mean(TL, from) > .2f && high(TR, from) - mean(TR, from) > .2f)
        private fun Moves.armsDown(from: Long) = !(max(high(WL, from), high(WR, from)) > -.35f)
        private fun Moves.onWaist(from: Long) = !(max(mean(HL, from), mean(HR, from)) > .62f) && !(min(mean(EL, from), mean(ER, from)) > -.15f)
        /** Passos. [pace] = de quanto em quanto tempo cai um pé; [knees] = até onde o joelho sobe (1 = quadril); [foot] = quanto o pé sai do chão; [base] = pés abertos. */
        private fun steps(unit: String, frame: Body, lift: Float, pace: ClosedFloatingPointRange<Float>, knees: ClosedFloatingPointRange<Float>, foot: Float = 0f, base: ClosedFloatingPointRange<Float> = -9f..9f, still: Float = 99f, extra: Moves.(Snap) -> Fix? = { null }) = Rule(unit, frame, 1_500) { s, _ -> val w = track.walk; val q = w.step(s.t, s, lift)
            if (q == 0) { if (idle(s.t) > 2_500) wrong(Fix.STEP, false); 0 } else { val sp = mean(SP, s.t - 700); val first = w.beat >= 1_500f
                if (w.same) 0 else if (w.knee > knees.endInclusive && w.over > .30f || knees.start < 0f && (w.over > .50f || w.lift > 1f) /* agachado, os dois joelhos ficam perto do quadril */) { wrong(Fix.KNEE_LOW); 0 } else if (w.knee < knees.start || knees.start > 0f && w.over < .25f && w.lift < .36f) { wrong(Fix.KNEE_UP); 0 } else if (sp < base.start) { wrong(Fix.FEET_OUT); 0 } else if (sp > base.endInclusive) { wrong(Fix.FEET_IN); 0 }
                else if (full(FX, s.t - 1_200) > still) { wrong(Fix.SPOT); 0 } else if (w.lift < foot) { wrong(Fix.FEET_UP); 0 } else if (!first && w.beat < pace.start) { wrong(Fix.SLOWER); 0 } else if (w.gap < pace.start * .72f) 0 /* um passo lido duas vezes */ else if (!first && w.beat > pace.endInclusive) { wrong(Fix.FASTER); 0 } else { val f = extra(s); if (f != null) { wrong(f); 0 } else 1 } } }
        /** Dribles de uma mão. */
        private fun dribble(hand: Hand?, extra: Moves.(Snap) -> Fix? = { null }) = Rule("dribles", Body.KNEES, 1_500) { s, beat -> bounce(s, beat, hand) ?: run { val f = extra(s); if (f != null) { wrong(f); 0 } else 1 } }
        /** Nulo quando foi um drible da mão pedida. Com a bola à vista, é ela que diz a mão: a livre balança junto e não dribla. */
        private fun Moves.bounce(s: Snap, beat: Hand?, hand: Hand?, free: Boolean = false): Int? { if (beat == null) { if (idle(s.t) > 2_500) wrong(Fix.BOUNCE, false); return 0 }
            // Quique é bola que sobe e desce. Girando em volta do corpo ou das pernas ela vai de lado a lado, e a mão que passa por baixo parece bater.
            val side = full(BX, s.t - 1_300); val fall = full(BY, s.t - 1_300); if (ballSeen(s.t, 1_300) && !side.isNaN() && side > .5f && side > 2.2f * fall) { if (idle(s.t) > 2_500) wrong(Fix.BOUNCE, false); return 0 }
            if (free) return null
            val x = mean(BX, s.t - 500); val with = if (x.isNaN() || abs(x) < .15f) beat else if (x < 0) Hand.L else Hand.R
            if (beat != with) return if (hand == null) 0 else if (with == hand) 0 else { wrong(if (hand == Hand.R) Fix.RIGHT_HAND else Fix.LEFT_HAND); 0 }
            // Com a bola passando de um lado para o outro, não é drible de uma mão só.
            if (hand != null && low(BX, s.t - 1_200) < -.22f && high(BX, s.t - 1_200) > .22f) { wrong(if (hand == Hand.R) Fix.RIGHT_HAND else Fix.LEFT_HAND); return 0 }
            if (hand != null && with != hand) { wrong(if (hand == Hand.R) Fix.RIGHT_HAND else Fix.LEFT_HAND); return 0 }; return null }
        private fun Moves.walking(s: Snap): Boolean { track.walk.step(s.t, s, .09f).let { if (it != 0 && !track.walk.same) track.cAt = s.t }; return s.t - track.cAt < 1_400 }
        private fun walkDribble(hand: Hand?, free: Boolean = false, extra: Moves.(Snap) -> Fix? = { null }) = Rule("dribles", Body.FEET, 1_500) { s, beat -> val w = walking(s)
            bounce(s, beat, hand, free) ?: if (!w) { wrong(Fix.STEP); 0 } else { val f = extra(s); if (f != null) { wrong(f); 0 } else 1 } }
        /** A bola dá a volta no corpo na altura [band] (em troncos, a partir dos ombros). Pela bola, quando a câmera a vê; senão, pelas mãos, que se abrem duas vezes por volta. */
        private fun orbit(band: ClosedFloatingPointRange<Float>, frame: Body, wide: Float, feet: Float = 9f) = Rule("voltas", frame, 5_000) { s, _ -> val k = track; val near = ballSeen(s.t)
            fun fits(from: Long): Fix? { val y = mean(BY, from).let { if (it.isNaN()) mean(MY, from) else it }; return if (y.isNaN() || y !in band) Fix.HEIGHT else if (span(FX, from) > .35f || span(LD, from) > .30f || full(BODY, from) > .6f) Fix.CALM else null }
            if (noBall(s.t)) { if (idle(s.t) > 2_500) wrong(Fix.BALL, false); return@Rule 0 }; val byBall = near && k.a.step(s.t, s[BX], .35f); val byHands = k.c.step(s.t, s[WW], .18f)
            if (byBall) { if (k.a.took < 500) 0 else { val f = fits(k.a.from); k.lastAt = s.t; if (f != null) { wrong(f); 0 } else if (k.a.amp < wide) { wrong(Fix.BIGGER); 0 } else if (high(BH, k.a.from) > .95f || mean(BH, k.a.from) > .55f) { wrong(Fix.HOLD); 0 } else if (mean(SP, k.a.from) > feet) { wrong(Fix.FEET_IN); 0 } else 1 } }
            else if (byHands && !near) { if (k.c.took < 250 || k.c.amp < .28f) 0 else { val f = fits(k.c.from); if (f != null) { wrong(f); 0 } else { k.swaps++; if (k.swaps % 2 == 0) 1 else 0 } } } else 0 }

        internal val RULES: Map<String, Rule> = HashMap<String, Rule>().apply {
            put("pescoco_inclina", sides("repetições", Body.HIPS, .085f, .045f, Fix.TILT, TILT) { f -> if (!armsDown(f) || !feetStill(f) || span(BODY, f) > .2f || span(LEAN, f) > .25f) Fix.CALM else if (span(TURN, f) > .34f) Fix.TILT else null })
            put("pescoco_gira", sides("repetições", Body.HIPS, .10f, .05f, Fix.TURN, TURN) { f -> if (!armsDown(f) || !feetStill(f) || span(BODY, f) > .2f) Fix.CALM else if (span(TILT, f) > .50f) Fix.TURN else null })
            put("ombros", swing("repetições", Body.HIPS, .085f, .045f, Fix.SHRUG, { it[SHRUG] }, 500L..5_000L) { f, _ -> if (!armsDown(f) || !feetStill(f) || span(BODY, f) > .20f || span(HEAD, f) > .22f || span(TILT, f) > .20f || span(TURN, f) > .22f) Fix.CALM else null })
            fun arms(big: Boolean) = Rule("repetições", Body.HIPS, 4_000) { s, _ -> val a = track.a
                if (!a.step(s.t, (s[WL] + s[WR]) / 2, .07f)) { if (!big && idle(s.t) > 2_500 && min(s[XL], s[XR]) < .6f) wrong(Fix.ARMS_OUT, false); 0 } else if (a.took !in 300L..6_000L) 0
                else if (!feetStill(a.from) || span(DEP, a.from) > .20f || mean(DEP, a.from) > .20f) { wrong(if (min(mean(SL, a.from), mean(SR, a.from)) < .8f) Fix.ARMS_OUT else Fix.CALM); 0 } else if (abs(span(WL, a.from) - span(WR, a.from)) > .5f * a.amp + .12f) { wrong(Fix.ARMS_OUT); 0 }
                else if (big) { if (a.amp < .9f || min(high(WL, a.from), high(WR, a.from)) < .45f) { wrong(Fix.BIGGER); 0 } else 1 }
                else if (min(mean(XL, a.from), mean(XR, a.from)) < .62f || min(mean(WL, a.from), mean(WR, a.from)) < -.35f) { wrong(Fix.ARMS_OUT); 0 } else if (a.amp > .85f) { wrong(Fix.SMALLER); 0 } else if (a.amp < .10f) 0 else 1 }
            put("bracos_pequeno", arms(false)); put("bracos_grande", arms(true))
            put("cotovelos", swing("repetições", Body.HIPS, .28f, .15f, Fix.ELBOWS, { (it[EL] + it[ER]) / 2 }, 400L..6_000L) { f, _ -> if (max(mean(SL, f), mean(SR, f)) > .62f) Fix.ON_SHOULDERS else if (!feetStill(f)) Fix.CALM else if (min(span(EL, f), span(ER, f)) < .14f) Fix.ELBOWS else null })
            // Punho e dedos são pequenos demais para a câmera: ela confere a posição dos braços, e a conta segue o boneco.
            val front: Moves.(Snap) -> Fix? = { s -> val y = min(s[WL], s[WR]); if (s[WL].isNaN() || s[WR].isNaN() || y < -.55f || max(s[WL], s[WR]) > .32f || max(s[XL], s[XR]) > .42f || max(s[EL], s[ER]) > .15f || s[WW] > 1.25f) Fix.ARMS_FRONT else if (max(span(WL, s.t - 1_200), span(WR, s.t - 1_200)) > .28f || span(BODY, s.t - 1_200) > .18f || !feetStill(s.t - 1_200)) Fix.CALM else null }
            put("punhos", hold("repetições", Body.HIPS, front)); put("maos", hold("repetições", Body.HIPS, front))
            val hips = sides("repetições", Body.FEET, .07f, .035f, Fix.HIPS, HIPX) { f -> if (!onWaist(f) || span(WW, f) > .40f || mean(WW, f) > 1.15f) Fix.WAIST else if (span(SP, f) > .38f || span(LD, f) > .42f || span(FX, f) > .45f) Fix.CALM else null }
            put("quadril_frente", hips); put("quadril_lado", hips)
            val dip = swing("repetições", Body.KNEES, .22f, .09f, Fix.DEEPER, { it[DEP] }, 600L..8_000L) { f, _ -> if (span(HX, f) > .9f || span(FX, f) > .45f) Fix.CALM else if (max(high(WL, f), high(WR, f)) > .75f) Fix.ARMS_FRONT else if (span(LD, f) > .3f) Fix.CALM else null }
            val squat = Rule(dip.unit, dip.frame, dip.pause) { s, b -> val k = track; if (k.gone > 0 && high(AIR, k.gone - 100) > .5f) { k.gone = 0; wrong(Fix.NO_JUMP) }; val n = if (k.gone > 0 && s.t - k.gone > 380) { k.gone = 0; 1 } else 0; if (dip.step(this, s, b) == 1) k.gone = s.t; n }
            put("agachamento_lado", squat); put("agachamento_frente", squat)
            val knees = swing("repetições", Body.KNEES, .045f, .03f, Fix.BEND, { -it[LEG] }, 500L..6_000L) { f, _ -> if (max(mean(GL, f), mean(GR, f)) > .72f || max(mean(WL, f), mean(WR, f)) > -.72f || full(WW, f) > .5f) Fix.THIGHS else if (!feetStill(f) || full(BODY, f) > .6f) Fix.CALM else null }
            put("joelhos_frente", knees); put("joelhos_lado", knees)
            fun ankle(right: Boolean) = hold("repetições", Body.FEET) { s -> val f = s.t - 500; val d = (mean(LD, f) + mean(KR, f) - mean(KL, f)) * if (right) 1 else -1
                if (d.isNaN() || d < .06f || full(LD, s.t - 900) > .55f) (if (right) Fix.RIGHT_FOOT else Fix.LEFT_FOOT) else if (!(span(FX, s.t - 900) <= .35f) || span(BODY, s.t - 900) > .2f || max(full(WL, s.t - 900), full(WR, s.t - 900)) > .22f || max(s[WL], s[WR]) > .2f || max(span(KL, s.t - 900), span(KR, s.t - 900)) > .3f) Fix.CALM else null }
            put("tornozelo_d", ankle(true)); put("tornozelo_e", ankle(false))
            put("panturrilha", swing("repetições", Body.FEET, .06f, .035f, Fix.TIPTOE, { it[BODY] }, 600L..7_000L) { f, _ -> if (span(BODY, f) > .42f || min(span(TL, f), span(TR, f)) > .25f) Fix.NO_JUMP else if (span(LEG, f) > .14f || span(DEP, f) > .10f) Fix.STRAIGHT else if (span(ANK, f) < .05f) Fix.TIPTOE else if (span(SP, f) > .2f || span(LD, f) > .16f || span(HX, f) > .3f || max(high(WL, f), high(WR, f)) > .1f || max(span(WL, f), span(WR, f)) > .30f) Fix.CALM else null })
            val still: Moves.(Snap) -> Fix? = { s -> if (max(s[WL], s[WR]) > .6f) Fix.CALM else null }
            put("caminhada", steps("passos", Body.KNEES, .17f, 410f..1_400f, -1f.. .60f, base = -9f..1.25f) { s -> if (track.walk.lift > .55f && track.walk.gap < 520L) Fix.SLOWER else still(s) })
            put("trote", steps("passos", Body.FEET, .24f, 270f..530f, -1f.. .66f, foot = .35f, extra = still))
            put("eleva_joelho", steps("joelhos", Body.KNEES, .14f, 250f..2_400f, .60f..9f, extra = still))
            put("joelhos", steps("joelhos", Body.KNEES, .14f, 200f..620f, .60f..9f, extra = still))
            put("pes_rapidos", steps("passos", Body.FEET, .07f, 90f..340f, -1f.. .66f, base = -9f..1.30f, still = .55f, extra = still))
            put("lateral", Rule("travessias", Body.KNEES, 4_000) { s, _ -> val c = track.cross; if (!c.step(s.t, s[FX], .75f)) { if (idle(s.t) > 3_500) wrong(Fix.FAR, false); 0 } else if (mean(DEP, c.from) < .08f) { wrong(Fix.LOW); 0 } else if (low(SP, c.from) < .35f) { wrong(Fix.CROSS); 0 } else 1 })
            put("defensiva", steps("passos", Body.KNEES, .06f, 90f..620f, -1f.. .80f, base = 1.30f..9f, still = .8f) { s -> if (mean(DEP, s.t - 600) < .08f) Fix.LOW else null })
            put("drible", dribble(Hand.R)); put("drible_e", dribble(Hand.L)); put("anda_drible", walkDribble(Hand.R)); put("anda_drible_e", walkDribble(Hand.L))
            put("drible_tras", walkDribble(null)); put("ritmo_muda", walkDribble(null))
            /* Dando a volta a pessoa fica de costas e os lados se invertem: aqui a mão não é cobrada. */ put("cone_volta", walkDribble(null, free = true)); put("cone_volta_e", walkDribble(null, free = true))
            /* O drible fica guardado até a pessoa atravessar: parado no lugar não vale. */ put("drible_lado", Rule("dribles", Body.KNEES, 2_500) { s, beat -> val k = track; val side = k.cross.step(s.t, s[FX], .6f); if (side) k.cAt = s.t
                val b = bounce(s, beat, null); if (b == null) { if (mean(DEP, s.t - 500) < .06f) wrong(Fix.LOW) else k.bonus++ }
                if (k.cAt > 0 && s.t - k.cAt < 2_500 && k.bonus > 0) { val n = k.bonus; k.bonus = 0; n } else { if (k.bonus > 12) { k.bonus = 0; wrong(Fix.FAR) }; 0 } })
            // Cada troca de mão, andando, é uma mudança de direção; quatro passam pelos cinco cones. Vale em qualquer posição do celular.
            put("ziguezague", Rule("percursos", Body.KNEES, 6_000) { s, beat -> val k = track; val w = walking(s) || s.t - k.cAt < 2_600 && k.cAt > 0; if (beat != null) k.lastAt = s.t
                val x = mean(BX, s.t - 350); val side = if (!x.isNaN()) (if (x > .28f) Hand.R else if (x < -.18f) Hand.L else null) else if (ballSeen(s.t)) null else beat
                if (s.t - max(k.lastAt, t0) > 2_500) { wrong(Fix.BOUNCE, false); 0 } else if (side == null || side == k.last) { if (s.t - max(k.aAt, t0) > 6_000) wrong(Fix.SWAP, false); 0 }
                else { val first = k.last == null; k.last = side; if (first) 0 else if (!w) { wrong(Fix.STEP); 0 } else { k.aAt = s.t; if (++k.swaps % 4 == 0) 1 else 0 } } })
            put("entre_pernas", Rule("passagens", Body.FEET, 3_000) { s, beat -> val k = track; if (noBall(s.t)) { if (idle(s.t) > 2_500) wrong(Fix.BALL, false); return@Rule 0 }
                val pass = if (ballSeen(s.t)) k.cross.step(s.t, s[BX], .55f) else if (beat != null) { val was = k.last; k.last = beat; was != null && was != beat } else false
                if (!pass) { if (idle(s.t) > 3_000) wrong(Fix.SWAP, false); 0 } else if (abs(mean(LD, s.t - 800)) < .18f || span(LD, s.t - 800) > .4f) { wrong(Fix.STAGGER); 0 } else if (mean(BY, s.t - 600) > -.6f) { wrong(Fix.LOW); 0 } else 1 })
            put("pontas", Rule("toques", Body.HIPS, 2_000) { s, _ -> val k = track; val y = s[MY]; val ok = y > -.95f && y < .15f && s[WW] < 1.05f
                if (!ok) { if (idle(s.t) > 1_500) wrong(Fix.HEIGHT, false); 0 } else if (!ballSeen(s.t)) { if (idle(s.t) > 2_000) wrong(Fix.BALL, false); 0 }
                else if (k.cross.step(s.t, s[BX], .10f) && s.t - k.cAt > 110 && s[BY] < .2f && s[BY] > -1.1f && high(BX, s.t - 700) - low(BX, s.t - 700) < .75f) { k.cAt = s.t; 1 } else 0 })
            put("cabeca", orbit(-.20f..1.3f, Body.HIPS, .7f)); put("cintura", orbit(-1.05f..-.28f, Body.HIPS, .7f)); put("pernas", orbit(-2.6f..-1.0f, Body.KNEES, .6f, 1.15f))
            put("oito", Rule("oitos", Body.KNEES, 5_000) { s, _ -> if (noBall(s.t)) { if (idle(s.t) > 2_500) wrong(Fix.BALL, false); return@Rule 0 }; val k = track; val a = k.a; if (!a.step(s.t, if (ballSeen(s.t)) s[BX] else s[MX], .22f)) 0 else if (a.took < 700) 0 else if (mean(MY, a.from) > -.95f && !(mean(BY, a.from) < -1.2f && mean(MY, a.from) < -.72f && mean(BH, a.from) < .6f)) { wrong(Fix.LOW); 0 } else if (mean(SP, a.from) < 1.1f) { wrong(Fix.FEET_OUT); 0 } else if (a.amp < .35f) { wrong(Fix.BIGGER); 0 } else 1 })
            // Mãos juntas: a soma das alturas balança e a diferença não. Alternadas: o contrário. Uma mão só: as duas balançam igual.
            fun two(together: Boolean) = Rule("dribles", Body.KNEES, 2_000) { s, _ -> val k = track; if (noBall(s.t)) { if (idle(s.t) > 2_500) wrong(Fix.BALL, false); return@Rule 0 }
                if (!k.a.step(s.t, if (s[MY] < -.25f) (if (together) s[WL] + s[WR] else s[WL] - s[WR]) else Float.NaN, if (together) .16f else .12f)) { if (idle(s.t) > 2_500) wrong(Fix.BOUNCE, false); 0 } else if (k.a.took !in 150L..1_500L) 0
                else { val (l, r, c) = pair(WL, WR, s.t - 1_500); val both = min(l, r) > .022f && min(l, r) > .38f * max(l, r)
                    if (!both) { wrong(Fix.TWO_HANDS); 0 } else if (abs(mean(LD, s.t - 1_100)) > .15f || full(LD, s.t - 1_100) > .32f || full(WW, s.t - 1_100) > .6f) { wrong(Fix.CALM); 0 } else if (together && c > .35f) 1 else if (!together && c < .05f) 2 else { wrong(if (together) Fix.TOGETHER else Fix.APART); 0 } } }
            put("duas_juntas", two(true)); put("duas_alternadas", two(false))
            // Braços e pernas têm de abrir e fechar juntos. Um sozinho é erro; joelho que sobe também.
            put("polichinelo", Rule("polichinelos", Body.KNEES, 2_500) { s, _ -> val k = track; val hands = k.a.step(s.t, min(s[WL], s[WR]), .45f); val feet = k.c.step(s.t, s[SP], .16f); val w = k.walk.step(s.t, s, .14f)
                if (hands) k.aAt = s.t; if (feet) k.cAt = s.t
                if (w != 0 && k.walk.knee > .48f) { val again = s.t - k.lastAt < 1_200; k.lastAt = s.t; if (again) { k.gone = s.t; wrong(Fix.BOTH); return@Rule 0 } } // um só pode ser a câmera lendo mal uma perna
                val full = k.aAt > 0 && k.cAt > 0 && abs(k.aAt - k.cAt) < 420
                if (full && (hands || feet)) { k.aAt = -9_000; k.cAt = -9_000; val from = min(k.a.from, k.c.from)
                    if (s.t - k.gone < 500) 0 else if (k.a.peak < .42f) { wrong(Fix.ARMS_TOO); 0 } else if (k.c.amp < .30f || k.c.peak < .72f) { wrong(Fix.LEGS_TOO); 0 } else if (full(BODY, from) > .7f) { wrong(Fix.STAND); 0 } else if (abs(twice(KL, from) - twice(KR, from)) > .28f && max(twice(LD, from), twice(LD, from, -1)) > .22f) { wrong(Fix.BOTH); 0 } // joelho alto tira o pé do chão; sem isso é leitura ruim
                    else 1 }
                else { if (k.aAt > 0 && s.t - k.aAt in 430..900) { k.aAt = -9_000; if (k.a.amp > .8f) wrong(Fix.LEGS_TOO) }; if (k.cAt > 0 && s.t - k.cAt in 430..900) { k.cAt = -9_000; if (k.c.amp > .30f) wrong(Fix.ARMS_TOO) }; if (idle(s.t) > 3_000) wrong(Fix.BOTH, false); 0 } })
        }
    }
}
