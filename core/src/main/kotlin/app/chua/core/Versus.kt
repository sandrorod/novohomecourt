package app.chua.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * 1 contra 1: dois jogadores, uma bola, a mesma cesta. Um motor só segue a bola; [players] diz quem é quem pelo uniforme,
 * mesmo que troquem de lado, e cada arremesso sai com o dono e com a distância de quem marcava.
 */
class Versus(hoop: Hoop, model: Frame? = null, guided: Boolean = false, val players: Players = Players(true), private val log: ((String) -> Unit)? = null) : Counter {
    private val engine = ShotEngine(hoop, model, guided, log = log); private var spot = hoop; private var cuts = 0; private var cutAt = -1L
    private class Look(val t: Long, val a: Seen?, val b: Seen?, val w: Int, val h: Int)
    private val looks = ArrayDeque<Look>(); private val holds = ArrayDeque<Pair<Long, Int>>()
    /** Onde cada um foi visto por último: a bola escondendo o corpo faz a câmera perder alguém por um instante. */ private val latest = arrayOfNulls<Pair<Long, Seen>>(2)
    /** Com quem a bola está agora; nulo no ar, solta ou em dúvida. */ @Volatile var holder: Int? = null; private set

    /** Quem teve a bola por último: é de quem ela é enquanto está no ar. */ @Volatile var carrier: Int? = null; private set

    override fun process(f: Frame): EngineState { val st = engine.process(f); spot = st.hoop
        // Corte no vídeo: quem estava com a bola na cena anterior não diz nada sobre esta. O lance que acabou agora ainda é da anterior.
        if (st.cuts != cuts) { cuts = st.cuts; cutAt = f.tMs; players.cut() }
        return st.finished?.let { st.copy(finished = own(it)) } ?: st }
    override fun see(s: Sight) { players.see(s, spot); note(s); engine.see(s) }
    override fun late(from: () -> List<Sight>) = engine.late(from)
    override fun close(now: Long): List<Shot> = engine.close(now).map(::own)

    private fun note(s: Sight) { if (s.near || s.f.y.isEmpty()) return; val t = s.f.tMs; val now = players.now.filter { it.t == t }
        looks += Look(t, now.firstOrNull { it.who == 0 }?.box, now.firstOrNull { it.who == 1 }?.box, s.f.w, s.f.h)
        while (looks.isNotEmpty() && t - looks.first().t !in 0..9000) looks.removeFirst()
        for (p in now) latest[p.who] = t to p.box; val men = (0..1).mapNotNull { i -> latest[i]?.takeIf { t - it.first in 0..700 }?.let { i to it.second } }
        // Com a bola: ela está no corpo de um e longe do outro. Colados, na dúvida, continua com quem estava.
        val ball = s.ball; val bx = ball?.cx ?: 0f; val by = ball?.let { (it.y0 + it.y1) / 2 } ?: 0f
        val d = if (ball == null) emptyList() else men.map { (i, b) -> i to max(0f, abs(bx - b.cx) - .5f * b.w) / b.h + if (by < b.y0 - .3f * b.h || by > b.y1 + .06f * b.h) 9f else 0f }.sortedBy { it.second }
        val near = d.firstOrNull()?.takeIf { it.second < .16f && (d.size < 2 || d[1].second - it.second > .08f) }
        if (near != null) holds += t to near.first; while (holds.isNotEmpty() && t - holds.first().first !in 0..6000) holds.removeFirst()
        holder = last(t, 900); holder?.let { carrier = it } }
    /** Quem mais esteve com a bola nos [span] ms antes de [t]; o mais recente pesa mais. Nulo se os dois dividiram a bola. */
    private fun last(t: Long, span: Long): Int? { val v = FloatArray(2); for ((q, w) in holds) if (q in t - span..t + 60 && (q >= cutAt) == (t >= cutAt)) v[w] += 1f + (q - t + span) / span.toFloat()
        return if (v.max() < 1f || v.min() > .4f * v.max()) null else if (v[0] > v[1]) 0 else 1 }

    private fun own(s: Shot): Shot { val f = s.from
        // O arco começa na saída da mão. Os pés podem ter sido vistos bem antes, com os dois ainda correndo.
        val t = s.arc.firstOrNull()?.tMs ?: f?.tMs ?: s.startMs
        // Quem estava com a bola nas mãos. A bola que sai passa por cima de quem marca, e o começo do arco pode parecer dele:
        // o uniforme de quem está embaixo do arco só decide quando ninguém foi visto com a bola. Por último, o lado de onde ela veio.
        var held = last(t, 1600); val seen = f?.let { players.at(it) }
        // Com a bola já no ar, ele continua com uma na mão: é outra bola, e quem arremessou foi o outro.
        held?.let { h -> val z = t + 180..minOf(s.rimAt ?: Long.MAX_VALUE, t + 1000); val n = holds.count { it.first in z && it.second == h && apart(s, it.first, h) }; if (n >= 1 && n * 2 >= looks.count { it.t in z }) if (n >= 2 || seen == 1 - h || nearer(s, t) == 1 - h) held = 1 - h }
        // A bola saiu colada num jogador, com o outro bem longe: não há o que discutir.
        (nearer(s, t, 350, .5f, 1f) ?: f?.takeIf { abs(it.tMs - t) <= 350 }?.let { nearer(s, it.tMs, 200, .2f, 1f, it.x) })?.let { held = it }
        val who = held ?: seen ?: s.arc.firstOrNull()?.let { a -> players.side(if (a.x < spot.cx) -1 else 1, spot) } ?: 0
        val go = holds.lastOrNull { it.second == who && it.first in t - 1600..t + 60 }?.first ?: t; val gap = gap(who, t)
        // Pés de quem arremessou, para o mapa da quadra não receber o lugar do marcador.
        val feet = if (f == null || seen == null || seen == who) f else looks.filter { abs(it.t - go) <= 500 && (if (who == 0) it.a else it.b) != null }.minByOrNull { abs(it.t - go) }?.let { l -> val p = if (who == 0) l.a!! else l.b!!; f.copy(x = p.cx, y = p.y1, h = p.h, tMs = l.t) }
        log?.invoke("1x1 de $who bola=$held uniforme=$seen marcação=$gap"); return s.copy(who = who, gap = gap, from = feet) }

    /** A bola do lance está longe do corpo dele nesta hora: a que ele tem na mão é outra. Numa bandeja, a bola do lance ainda está nele. */
    private fun apart(s: Shot, t: Long, who: Int): Boolean { val p = s.arc.minByOrNull { abs(it.tMs - t) }?.takeIf { abs(it.tMs - t) <= 120 } ?: return true
        val b = looks.minByOrNull { abs(it.t - t) }?.let { if (who == 0) it.a else it.b } ?: return true
        return abs(p.x - b.cx) > .5f * b.w + .16f * b.h || p.y < b.y0 - .3f * b.h }

    /** De quem a bola saiu bem mais perto. */
    private fun nearer(s: Shot, t: Long, span: Long = 700, close: Float = .8f, more: Float = .6f, from: Float? = s.arc.firstOrNull()?.x): Int? { val x = from ?: return null; val l = looks.filter { it.a != null && it.b != null && abs(it.t - t) <= span }.minByOrNull { abs(it.t - t) } ?: return null
        val p = abs(x - l.a!!.cx) / l.a.h; val q = abs(x - l.b!!.cx) / l.b.h; return if (p < close && q > p + more) 0 else if (q < close && p > q + more) 1 else null }

    /** Distância, em metros, de quem marcava até quem arremessou, no momento do arremesso. Nulo quando só um dos dois aparece. */
    private fun gap(who: Int, t: Long): Float? { val l = looks.filter { it.a != null && it.b != null && abs(it.t - t) <= 700 }.minByOrNull { abs(it.t - t) } ?: return null
        // Agachado ou no salto a caixa muda de altura: vale o tamanho de quem está em pé, visto há pouco.
        fun tall(i: Int, now: Seen) = looks.filter { abs(it.t - t) <= 1500 }.mapNotNull { if (i == 0) it.a else it.b }.map { it.h }.sorted().let { max(now.h, it[it.size * 4 / 5]) }
        val f = .8f * max(l.w, l.h); fun at(i: Int): Pair<Float, Float> { val p = if (i == 0) l.a!! else l.b!!; val h = tall(i, p); return (p.cx - l.w / 2f) * TALL / h to f * TALL / h }
        val a = at(who); val b = at(1 - who); val far = max(0f, abs(a.second - b.second) - .07f * a.second)
        return hypot(a.first - b.first, far) }

    companion object { private const val TALL = 1.8f
        /** A partir daqui o arremesso é livre: um passo e o braço esticado já não alcançam a bola. */ const val OPEN = 1.6f }
}
