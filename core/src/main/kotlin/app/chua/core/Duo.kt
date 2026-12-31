package app.chua.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A marca de um jogador: as cores da camisa e do calção, separadas. Vive só na memória, durante o treino:
 * não guarda rosto nem imagem, e nada sai do celular.
 */
class Mark private constructor(private val top: FloatArray, private val low: FloatArray) {
    /** 1 = mesmas cores; 0 = nada em comum. A camisa pesa mais: o calção some atrás de gente e de cadeira. */
    fun like(o: Mark) = .62f * same(top, o.top) + .38f * same(low, o.low)
    internal fun mix(o: Mark, k: Float) = Mark(FloatArray(N) { top[it] + k * (o.top[it] - top[it]) }, FloatArray(N) { low[it] + k * (o.low[it] - low[it]) })
    /** Cor que mais aparece na camisa, para a tela: ângulo da cor em graus, ou nulo se for branca, cinza ou preta. */
    val hue: Float? get() { val c = (GREYS until N).maxBy { top[it] }; return if (top[c] < .22f) null else (c - GREYS + .5f) * 360f / HUES }

    companion object {
        private const val GREYS = 5; private const val HUES = 12; private const val N = GREYS + HUES
        private fun same(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in 0 until N) s += sqrt(a[i] * b[i]); return s.coerceIn(0f, 1f) }
        /** Lê a marca de um jogador na imagem; nulo se ele estiver pequeno demais. */
        fun read(f: Frame, p: Seen): Mark? { if (p.w < 8 || p.h < 22 || f.u.isEmpty()) return null
            return Mark(part(f, p, .20f, .46f) ?: return null, part(f, p, .52f, .70f) ?: return null) }
        // Só o miolo da caixa: nas beiradas aparece o fundo. Cada ponto se divide entre as duas faixas vizinhas, para uma sombra não trocar tudo.
        private fun part(f: Frame, p: Seen, a: Float, b: Float): FloatArray? {
            val x0 = max(0, (p.x0 + .3f * p.w).toInt()); val x1 = min(f.w - 1, (p.x1 - .3f * p.w).toInt()); val y0 = max(0, (p.y0 + a * p.h).toInt()); val y1 = min(f.h - 1, (p.y0 + b * p.h).toInt())
            if (x1 <= x0 || y1 <= y0) return null
            val h = FloatArray(N); var n = 0; val dx = max(1, (x1 - x0) / 14); val dy = max(1, (y1 - y0) / 14); var y = y0
            while (y <= y1) { var x = x0; while (x <= x1) { val i = y * f.w + x; val u = (f.u[i].toInt() and 255) - 128f; val v = (f.v[i].toInt() and 255) - 128f; val c = hypot(u, v); n++
                val k = ((c - 7f) / 10f).coerceIn(0f, 1f) // quanto há de cor
                if (k < 1f) { val q = ((f.y[i].toInt() and 255) / 255f * GREYS - .5f).coerceIn(0f, GREYS - 1f); val j = min(q.toInt(), GREYS - 2); h[j] += (1 - k) * (1 - (q - j)); h[j + 1] += (1 - k) * (q - j) }
                if (k > 0f) { val g = ((Math.toDegrees(atan2(v, u).toDouble()).toFloat() + 360f) % 360f) / 360f * HUES - .5f; val j = kotlin.math.floor(g).toInt(); val r = g - j; h[GREYS + (j + HUES) % HUES] += k * (1 - r); h[GREYS + (j + 1) % HUES] += k * r }
                x += dx }; y += dy }
            for (i in 0 until N) h[i] /= n; return h }
    }
}

/**
 * O que parece gente e não é: figura pintada no muro, cartaz, manequim. Fica igual, à mesma distância do aro, o tempo todo,
 * mesmo com o celular na mão. Quem está parado de verdade respira, mexe os braços, muda o peso do corpo.
 */
class Statues(private val log: ((String) -> Unit)? = null) {
    /** [box]: em relação ao aro, para o balanço da câmera não contar. */
    private class Still(val box: Seen, val look: IntArray, val from: Long, var last: Long) { var hits = 1; var sure = false }
    private val list = ArrayList<Still>()
    fun reset() = list.clear()
    /** O vídeo voltou ao começo: o que já se sabe que é figura continua sendo. */
    fun rewind() { list.removeAll { !it.sure } }
    /** Tira do que foi visto o que está igual desde antes. [spare]: há gente de sobra na imagem; com só dois, ninguém é tirado. [mine]: já conhecido como jogador, e aí é preciso muito mais certeza. [found]: acabou de descobrir esta. */
    fun drop(f: Frame, l: List<Seen>, hoop: Hoop?, spare: Boolean, mine: (Seen) -> Boolean = { false }, found: (Seen) -> Unit = {}): List<Seen> { val out = ArrayList<Seen>(); val ox = hoop?.cx ?: 0f; val oy = hoop?.cy ?: 0f
        for (p in l) { val r = p.move(-ox, -oy); val k = list.filter { over(it.box, r) > .55f }.maxByOrNull { over(it.box, r) }
            if (k == null) { list += Still(r, read(f, p), f.tMs, f.tMs); out += p; continue }
            val gap = change(k.look, f, k.box.move(ox, oy)); log?.invoke("${f.tMs} x=${p.cx.toInt()} dif=$gap certo=${k.sure}")
            if (gap < if (k.sure) KNOWN else SAME) { if (spare) k.hits++; k.last = f.tMs; val own = !k.sure && mine(p); if (!k.sure && spare && k.hits >= (if (own) 10 else 4) && f.tMs - k.from >= (if (own) 4500 else 1500)) { k.sure = true; found(p) }; if (!k.sure) out += p }
            // Já se sabe que ali há uma figura: quem mudou a imagem foi alguém passando na frente dela.
            else { if (!k.sure) { list -= k; list += Still(r, read(f, p), f.tMs, f.tMs) }; out += p } }
        list.removeAll { !it.sure && f.tMs - it.last > 6000 }; return out }

    private fun Seen.move(x: Float, y: Float) = Seen(kind, score, x0 + x, y0 + y, x1 + x, y1 + y)
    /** A menor diferença entre o que havia e o que há, deslizando a imagem uns poucos pixels: a caixa do aro também treme. */
    private fun change(was: IntArray, f: Frame, p: Seen): Float { val u = max(1f, .02f * p.h); var best = Float.MAX_VALUE; var bx = 0f; var by = 0f
        fun go(cx: Float, cy: Float, q: Float, n: Int) { for (j in -n..n) for (i in -n..n) { val d = diff(was, read(f, p, cx + i * q, cy + j * q)); if (d < best) { best = d; bx = cx + i * q; by = cy + j * q } } }
        go(0f, 0f, 2 * u, 2); go(bx, by, u, 1); if (u >= 2f) go(bx, by, u / 2, 1); return best }
    private fun read(f: Frame, p: Seen, sx: Float = 0f, sy: Float = 0f) = IntArray(COLS * ROWS) { n -> val x = (p.x0 + sx + (n % COLS + .5f) / COLS * p.w).toInt(); val y = (p.y0 + sy + (n / COLS + .5f) / ROWS * p.h).toInt()
        // Média de um quadradinho: o chiado da câmera some, o movimento não.
        var s = 0; var m = 0; for (j in -1..1) for (i in -1..1) { val a = x + i; val b = y + j; if (a in 0 until f.w && b in 0 until f.h) { s += f.y[b * f.w + a].toInt() and 255; m++ } }; if (m == 0) 0 else s / m }
    /** Diferença média, sem contar a mudança geral de luz. */
    private fun diff(a: IntArray, b: IntArray): Float { var s = 0; for (i in a.indices) s += b[i] - a[i]; val lift = s / a.size; var d = 0; for (i in a.indices) d += abs(b[i] - a[i] - lift); return d / a.size.toFloat() }
    companion object { private const val COLS = 9; private const val ROWS = 20; const val SAME = 10f; const val KNOWN = 19f
        internal fun over(a: Seen, b: Seen): Float { val w = min(a.x1, b.x1) - max(a.x0, b.x0); val h = min(a.y1, b.y1) - max(a.y0, b.y0); if (w <= 0 || h <= 0) return 0f; return w * h / (a.w * a.h + b.w * b.h - w * h) } }
}

/** Sabe quem é quem: aprende a marca dos dois jogadores e os reconhece em cada olhada, mesmo que troquem de lado. */
class Players(/** Uma bola só: os dois podem começar do mesmo lado do aro. */ private val free: Boolean = false) {
    private val statues = Statues()
    /** Um jogador reconhecido: 0 = quem começou à esquerda do aro na imagem, 1 = à direita. */
    class Found(val t: Long, val box: Seen, val who: Int, /** Quanto ele se parece mais com um do que com o outro. */ val edge: Float)
    private val marks = arrayOfNulls<Mark>(2); private var looks = 0; private var from = -1L; private val at = arrayOfNulls<Seen>(2); private var atMs = 0L
    private val past = ArrayDeque<Found>(); private val home = arrayOfNulls<Float>(2); private val walked = BooleanArray(2); /** Olhadas seguidas com os dois do mesmo lado do aro. */ private var alone = 0; private var aloneAt = 0L
    /** Quem está na imagem agora. */
    @Volatile var now: List<Found> = emptyList(); private set
    val ready get() = looks >= 5
    /** Diferença entre as marcas dos dois: perto de zero, os uniformes são iguais. */
    val apart: Float get() { val a = marks[0]; val b = marks[1]; return if (a == null || b == null) 0f else 1f - a.like(b) }
    val twins get() = ready && apart < .14f
    fun mark(i: Int) = marks[i]
    fun reset() { marks.fill(null); looks = 0; alone = 0; from = -1L; at.fill(null); past.clear(); now = emptyList(); statues.reset(); home.fill(null); walked.fill(false) }

    fun see(s: Sight, hoop: Hoop?) { if (s.near || s.f.y.isEmpty()) return
        // Vídeo que voltou ao começo depois de os dois serem conhecidos: valem as marcas, não as posições.
        if (s.f.tMs < atMs - 1000) { at.fill(null); atMs = 0; past.clear(); now = emptyList(); alone = 0; statues.rewind() }
        val men = s.players.filter { it.score >= .35f }.let { val h = hoop ?: s.rim?.hoop(); statues.drop(s.f, it, h, it.size > 2, { q -> ready && (0..1).any { i -> at[i]?.let { Statues.over(it, q) > .5f } == true } }) { q -> forget(q) } }; val big = men.maxOfOrNull { it.h } ?: 0f; val l = men.filter { it.h > .4f * big }
        if (!ready) learn(s, l, hoop) else name(s, l); walk(hoop ?: s.rim?.hoop())
        while (past.isNotEmpty() && s.f.tMs - past.first().t > 6000) past.removeFirst() }

    /** Corte no vídeo: onde cada um estava não diz nada sobre a cena nova. Com uniformes iguais, o lugar ainda é a única pista. */
    fun cut() { if (!twins) at.fill(null); alone = 0 }
    /** Uma figura do muro tinha sido tomada por jogador: esquece as marcas e começa de novo. Quem já andou pela quadra é gente. */
    private fun forget(q: Seen) { if (looks > 0 && (0..1).any { i -> !walked[i] && at[i]?.let { Statues.over(it, q) > .5f } == true }) { looks = 0; alone = 0; marks.fill(null); at.fill(null); past.clear(); walked.fill(false); home.fill(null); now = emptyList() } }
    private fun walk(hoop: Hoop?) { val ox = hoop?.cx ?: return; for (i in 0..1) { val p = at[i] ?: continue; val x = p.cx - ox; val h = home[i]; if (h == null) home[i] = x else if (abs(x - h) > .45f * p.h) walked[i] = true } }

    /** Um de cada lado do aro, separados: é a hora de decorar as cores de cada um. */
    private fun learn(s: Sight, l: List<Seen>, hoop: Hoop?) { val mid = hoop?.cx ?: s.rim?.hoop()?.cx ?: return
        var a = l.filter { it.cx < mid }.maxByOrNull { it.h * it.score }; var b = l.filter { it.cx >= mid }.maxByOrNull { it.h * it.score }
        // O lado do aro diz quem é o primeiro e quem é o segundo. Só depois de esperar por isso vale a ordem na imagem.
        if (a != null && b != null) alone = 0 else if (l.size >= 2) alone++ ; if (alone == 1) aloneAt = s.f.tMs
        if (free && alone > 1 && s.f.tMs - aloneAt > 3500) l.sortedByDescending { it.h * it.score }.take(2).sortedBy { it.cx }.takeIf { it.size == 2 }?.let { a = it[0]; b = it[1] }
        teach(s, a, b) }

    private fun teach(s: Sight, a: Seen?, b: Seen?) {
        if (a == null || b == null || b.x0 < a.x1) { now = listOfNotNull(a, b).map { Found(s.f.tMs, it, if (it === a) 0 else 1, 0f) }; return }
        val ma = Mark.read(s.f, a) ?: return; val mb = Mark.read(s.f, b) ?: return
        // Mudou muito de uma olhada para a outra: alguém passou na frente. Começa de novo.
        if (looks > 0 && (marks[0]!!.like(ma) < .6f || marks[1]!!.like(mb) < .6f)) looks = 0
        if (looks == 0) { from = s.f.tMs; marks[0] = ma; marks[1] = mb } else { marks[0] = marks[0]!!.mix(ma, 1f / (looks + 1)); marks[1] = marks[1]!!.mix(mb, 1f / (looks + 1)) }
        looks++; keep(s.f.tMs, listOf(Found(s.f.tMs, a, 0, .3f), Found(s.f.tMs, b, 1, -.3f))) }

    private fun name(s: Sight, l: List<Seen>) { val t = s.f.tMs; val fresh = t - atMs < 1500
        class C(val p: Seen, val m: Mark?, val v: FloatArray)
        val c = l.map { p -> val m = Mark.read(s.f, p)
            C(p, m, FloatArray(2) { i -> val o = at[i]; val near = if (o == null || !fresh) 0f else (1f - hypot(p.cx - o.cx, p.y1 - o.y1) / (1.2f * o.h)).coerceIn(0f, 1f)
                // Uniformes parecidos: vale mais por onde cada um andou.
                (m?.like(marks[i]!!) ?: .5f) + (if (twins) 1f else .22f) * near }) }.filter { max(it.v[0], it.v[1]) > .6f }
        var best = 0f; var pick: Pair<C?, C?> = null to null
        for (a in c + null) for (b in c + null) { if (a != null && a === b) continue; val v = (a?.v?.get(0) ?: 0f) + (b?.v?.get(1) ?: 0f); if (v > best) { best = v; pick = a to b } }
        val out = ArrayList<Found>()
        for ((i, q) in listOf(pick.first, pick.second).withIndex()) { q ?: continue; val edge = q.v[0] - q.v[1]; out += Found(t, q.p, i, edge); at[i] = q.p
            // A luz muda durante o treino: a marca acompanha devagar, só quando não há dúvida de quem é.
            if (q.m != null && !twins && (if (i == 0) edge else -edge) > .25f && c.none { it !== q && it.p.x0 < q.p.x1 && it.p.x1 > q.p.x0 }) marks[i] = marks[i]!!.mix(q.m, .04f) }
        atMs = t; keep(t, out) }
    private fun keep(t: Long, l: List<Found>) { now = l; past += l; l.forEach { at[it.who] = it.box }; atMs = t }

    /** Quem está agora deste lado do aro. */
    fun side(lane: Int, hoop: Hoop): Int = now.filter { (it.box.cx - hoop.cx) * lane > 0 }.singleOrNull()?.who ?: if (lane < 0) 0 else 1

    /** Com uma bola só: quem é o jogador que estava em [f]. Nulo na dúvida. */
    fun at(f: Feet): Int? { var v = 0f; for (p in past) if (abs(p.t - f.tMs) <= 450 && abs(p.box.cx - f.x) < .3f * p.box.h) { val k = 1f - abs(p.box.cx - f.x) / (.3f * p.box.h); v += k * if (ready) p.edge else if (p.who == 0) .2f else -.2f }
        return if (abs(v) < .1f) null else if (v > 0) 0 else 1 }

    /** De quem é o arremesso que saiu de [f]; [lane] = lado do aro de onde a bola veio. */
    fun owner(f: Feet?, lane: Int): Int { val side = past.filter { f == null || abs(it.t - f.tMs) < 1500 }
        if (f != null && ready && !twins) { var v = 0f
            for (p in past) if (abs(p.t - f.tMs) <= 450 && abs(p.box.cx - f.x) < .45f * p.box.h) v += p.edge
            if (abs(v) > .12f) return if (v > 0) 0 else 1 }
        // Sem ver quem soltou a bola: quem estava daquele lado do aro.
        if (f != null && !twins) side.filter { (it.box.cx - f.hoop.cx) * lane > .5f * f.hoop.w }.minByOrNull { abs(it.t - f.tMs) }?.let { return it.who }
        return if (lane < 0) 0 else 1 }
}

/**
 * Dois jogadores arremessando ao mesmo tempo na mesma cesta. Um motor segue a bola que vem da esquerda do aro e outro a
 * que vem da direita, no mesmo quadro; [players] diz de quem é cada arremesso.
 */
class Duo(hoop: Hoop, model: Frame? = null, guided: Boolean = false, val players: Players = Players(), private val log: ((String) -> Unit)? = null) : Counter {
    private val a = ShotEngine(hoop, model, guided, lane = -1, log = log?.let { l -> { m -> l("E $m") } })
    private val b = ShotEngine(hoop, model, guided, lane = 1, leader = a, log = log?.let { l -> { m -> l("D $m") } })
    init { a.rival = b; b.rival = a }
    private val queue = ArrayDeque<Shot>(); private val given = ArrayDeque<Shot>(); private var spot = hoop; private var cuts = 0

    override fun process(f: Frame): EngineState { val x = a.process(f); val y = b.process(f); spot = x.hoop; if (x.cuts != cuts) { cuts = x.cuts; players.cut() }
        x.finished?.let { take(it, -1) }; y.finished?.let { take(it, 1) }
        return x.copy(finished = queue.removeFirstOrNull(), mate = y.copy(finished = null), busy = x.busy || y.busy) }
    override fun see(s: Sight) { players.see(s, spot); a.see(s); b.see(s) }
    // Os dois motores fecham a mesma cena, um depois do outro: a olhada buscada pelo primeiro serve para os dois.
    override fun late(from: () -> List<Sight>) { var got = emptyList<Sight>(); a.pending = { from().also { got = it } }; b.pending = { got.also { got = emptyList() } } }
    override fun close(now: Long): List<Shot> { a.flush(now)?.let { take(it, -1) }; b.flush(now)?.let { take(it, 1) }; return queue.toList().also { queue.clear() } }

    private fun take(s: Shot, lane: Int) {
        // Os dois motores viram a mesma bola: vale o que respondeu primeiro.
        if (given.any { same(it, s) }) { log?.invoke("repetido"); return }
        val r = s.copy(who = players.owner(s.from, lane)); given += r; while (given.size > 6) given.removeFirst(); queue += r }
    private fun same(p: Shot, q: Shot): Boolean { if (abs((p.rimAt ?: p.endMs) - (q.rimAt ?: q.endMs)) > 900) return false
        val d = p.arc.mapNotNull { u -> q.arc.minByOrNull { abs(it.tMs - u.tMs) }?.takeIf { abs(it.tMs - u.tMs) < 40 }?.let { hypot(it.x - u.x, it.y - u.y) } }
        return d.size >= 3 && d.sorted()[d.size / 2] < .5f * spot.w }
}
