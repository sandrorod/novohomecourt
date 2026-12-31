package app.chua.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ShotResult { MAKE, MISS }

/**
 * Um arremesso reconhecido. [arc] está em pixels do quadro no fim do lance.
 * Ângulos e altura são medidos na imagem: só são fiéis com a câmera de lado para o arremesso.
 */
data class Shot(
    val result: ShotResult,
    val startMs: Long,
    val endMs: Long,
    val arc: List<ArcPoint>,
    val releaseAngle: Float?,
    val entryAngle: Float?,
    val peakAboveRimM: Float?,
    /** De onde saiu, se o modelo de visão viu o arremessador. */ val from: Feet? = null,
    /** Chegada ao aro, para quando não há arco. */ val rimAt: Long? = null,
    /** Com dois jogadores ao mesmo tempo: de quem é (0 ou 1). */ val who: Int = -1,
    /** No 1 contra 1: a que distância, em metros, estava quem marcava. */ val gap: Float? = null,
) {
    /** Quando a bola chegou à altura do aro [h], descendo. */
    fun rimMs(h: Hoop): Long { if (arc.size < 2) return rimAt ?: endMs; val k = arc.indices.minBy { arc[it].y }
        val j = (k + 1 until arc.size).firstOrNull { arc[it].y >= h.cy - .1f * h.w } ?: return arc.last().tMs
        return arc[j].tMs }
}

/** Pés do arremessador e aro no mesmo quadro, em pixels. */
data class Feet(val x: Float, val y: Float, val hoop: Hoop, val tMs: Long, /** Altura do jogador na imagem, em pixels. */ val h: Float = 0f,
    /** Tempo da mão até o aro, se deu para medir. [h] zero = pés fora da imagem. */ val airMs: Long? = null)

/** O que a tela precisa a cada quadro. */
data class EngineState(val hoop: Hoop, val ball: ArcPoint?, val trail: List<ArcPoint>, val inFlight: Boolean, val finished: Shot?,
    /** Falso enquanto a tabela marcada não está na imagem. */ val hoopSeen: Boolean = true,
    /** Bola já no ar indo para a cesta, antes de chegar ao aro: o arco pode ser desenhado desde a mão. */ val flying: Boolean = false,
    /** Quantas vezes a cena mudou (corte do vídeo): o que estava desenhado não vale mais. */ val cuts: Int = 0,
    /** Lance em andamento: vale a pena olhar a bola com o modelo o mais rápido que der. */ val busy: Boolean = false,
    /** Com dois jogadores: o que a outra bola está fazendo no mesmo quadro. */ val mate: EngineState? = null)

/** Quem conta arremessos: um jogador ([ShotEngine]) ou dois ao mesmo tempo ([Duo]). */
interface Counter {
    fun process(f: Frame): EngineState
    fun see(s: Sight)
    /** Num corte do vídeo, de onde o motor busca as olhadas da cena que acabou e que ainda não chegaram. */ fun late(from: () -> List<Sight>) {}
    /** Fim do vídeo ou do treino: fecha o que ainda esperava confirmação. */ fun close(now: Long): List<Shot>
}

/**
 * Conta arremessos a partir dos quadros da câmera.
 *
 * A bola é separada do resto por física, não por modelo: um objeto do tamanho certo cuja
 * trajetória acelera para baixo com a gravidade esperada (a largura do aro, 45,7 cm, dá a
 * escala). Quando ele chega ao aro por cima, o lance fica aberto até a bola aparecer
 * embaixo da rede (acerto) ou fora dela (erro).
 */
/** [model]: quadro em que o aro foi marcado, se não for o primeiro a ser analisado. */
class ShotEngine(hoop: Hoop, model: Frame? = null, private val guided: Boolean = false, /** Com duas bolas ao mesmo tempo, cada motor só cuida da que vem do seu lado do aro na imagem: -1 esquerda, 1 direita, 0 tanto faz. */ private val lane: Int = 0,
    /** Motor que já acompanha a câmera e o aro nos mesmos quadros: este aproveita as contas dele. */ private val leader: ShotEngine? = null,
    private val log: ((String) -> Unit)? = null) : Counter {
    /** O motor da outra bola. */ internal var rival: ShotEngine? = null
    private val marked = hoop.w
    private var w = hoop.w
    private val ballPx get() = w * 0.24f / 0.457f
    private val gravity get() = 9.81f * w / 0.457f
    // Tudo é guardado em coordenadas "da cena": pixel menos o quanto a câmera já andou.
    private var hx = hoop.cx
    private var hy = hoop.cy

    private val tracker: HoopTracker = leader?.tracker ?: HoopTracker(hoop.cx, hoop.cy, hoop.w, guided)
    private var spotted = 0f to 0f
    /** Bolas achadas em cada quadro, para o outro motor não procurar de novo. */ private val shared = LinkedHashMap<Long, List<Blob>>()
    private val blobs = BlobDetector()
    init { if (leader == null) model?.let { tracker.learn(it) } }
    private class Slot(val f: Frame, val cx: Float, val cy: Float)
    private val buffer = ArrayDeque<Slot>()
    private var camX = 0f
    private var camY = 0f

    private class Track(val id: Int) {
        val pts = ArrayList<ArcPoint>()
        var size = 0f; var u = 0f; var v = 0f
        var fit: Parabola? = null
        val last get() = pts.last()
    }
    private var nextId = 1
    private val tracks = ArrayList<Track>()
    private val flights = ArrayList<Track>()

    private class Attempt(var track: Track, var fit: Parabola, val arc: ArrayList<ArcPoint>) {
        var crossMs = 0L; var crossX = 0f
        var mouthMs = -1L; var make = 0; var out = 0
        var touched = false; var deadline = 0L; var seen = 0; var side = 0
        /** A bola inteira já foi vista do lado de fora do aro, abaixo dele, antes de qualquer coisa entrar: bateu e saiu. */
        var gone = false
        /** Último ponto visto acima do aro e onde a bola de fato cruzou a altura dele (em larguras de aro, do centro). */
        var up: Triple<Float, Float, Long>? = null; var crossDx: Float? = null
        /** Última vez que a bola foi vista rente ao aro, por cima ou ao lado: depois da tabela a previsão de onde ela cruzaria já não vale. */ var brim = -1L
        /** Quando encostou no aro pela primeira vez. */ var since = -1L
        /** Pontos da bola descendo perto do aro, para comparar com a queda livre. */
        val above = ArrayList<ArcPoint>(); val below = ArrayList<ArcPoint>()
    }
    private var attempt: Attempt? = null
    private var quietUntil = 0L
    private var done = -1L
    /** Intervalo médio entre quadros, em ms. */
    private var pace = 33f
    /** Tudo que se mexeu nos últimos segundos, para recompor o começo do arco depois. */
    private val seen = ArrayDeque<Pair<Long, List<Blob>>>()

    /** Corrige a posição do aro sem perder o placar (largura diferente pede um motor novo). */
    fun moveHoop(cx: Float, cy: Float) { hx = cx - camX; hy = cy - camY; tracker.moveTo(cx, cy) }

    override fun process(f: Frame): EngineState {
        if (buffer.isNotEmpty()) {
            val p = buffer.last().f
            if (p.w != f.w || p.h != f.h || f.tMs <= p.tMs || f.tMs - p.tMs > 500) {
                buffer.clear(); done = -1L; if (leader == null) tracker.resetMotion(); tracks.clear(); attempt = null; seen.clear(); flow.clear()
            }
        }
        val firm = tracker.locked; val (ix, iy) = leader?.spotted ?: tracker.update(f); spotted = ix to iy
        var early: Shot? = null
        // Corte entre duas cenas da mesma quadra: a tabela estava firme e, no quadro seguinte, reapareceu em outro lugar sem a
        // câmera vir girando. O lance aberto é decidido agora, com o aro da cena em que a bola foi vista.
        val leap = guided && leader == null && firm && hypot(tracker.jumpX, tracker.jumpY) > .45f * w && tracker.found && swing() < .3f
        val was = Hoop(hx + camX, hy + camY, w); if (guided && (leap || changed(f))) early = newScene(f.tMs)
        // Reencontrou o aro fora do lugar previsto: quem errou foi a previsão do aro, não a da bola.
        hx += tracker.jumpX; hy += tracker.jumpY
        if (abs(tracker.jumpX) + abs(tracker.jumpY) > .7f * w) jumpAt = f.tMs
        if (log != null && abs(tracker.jumpX) + abs(tracker.jumpY) > .7f * w) log.invoke("${f.tMs} aro mudou %.0f,%.0f: ${tracker.why}".format(tracker.jumpX, tracker.jumpY))
        // Enquadramento bem diferente: o que se sabia do movimento estava em outra escala.
        val now = marked * tracker.scale
        if (abs(now - w) > .2f * w) { tracks.clear(); flights.clear(); attempt = null; seen.clear() }
        w = now
        camX = ix - hx; camY = iy - hy
        cams.addLast(Cam(f.tMs, camX, camY, w, tracker.locked, hx, hy)); while (cams.size > 150) cams.removeFirst()
        // Parada e, de um quadro para o outro, em outro lugar: é corte no vídeo, ninguém gira a câmera assim.
        if (guided && cams.size > 3) { val c = cams.toList().takeLast(3); fun step(p: Cam, q: Cam) = hypot(q.x - p.x, q.y - p.y) / w
            if (c[2].t - c[1].t < 60 && step(c[1], c[2]) > .45f && step(c[0], c[1]) < .12f) { jumpAt = f.tMs; log?.invoke("${f.tMs} pulo de cena") } }
        // Quadro repetido (vídeo que passou pelo WhatsApp, celular que engasgou): nada se mexe nele, e comparar com ele apagaria a bola.
        if (buffer.isEmpty() || !same(buffer.last().f, f)) buffer.addLast(Slot(f, camX, camY)) else echoes++
        while (buffer.size > 2 && f.tMs - buffer.first().f.tMs > 420) buffer.removeFirst()
        if (buffer.size > 1) pace += .1f * ((f.tMs - buffer[buffer.size - 2].f.tMs).coerceAtMost(150) - pace)
        var shot: Shot? = null
        // Compara cada quadro com um de ~60 ms antes e outro de ~60 ms depois, para a bola já ter
        // saído do lugar. Escolhe pelo relógio: nem todo celular entrega 30 quadros por segundo.
        for (k in 1 until buffer.size - 1) {
            val b = buffer[k]; if (b.f.tMs <= done) continue
            if (buffer.last().f.tMs - b.f.tMs < GAP) break
            val a = (k - 1 downTo 0).firstOrNull { b.f.tMs - buffer[it].f.tMs >= GAP }?.let { buffer[it] } ?: buffer[0]
            val c = (k + 1 until buffer.size).first { buffer[it].f.tMs - b.f.tMs >= GAP }.let { buffer[it] }
            done = b.f.tMs
            val found = leader?.shared?.get(b.f.tMs) ?: blobs.detect(a.f, b.f, c.f, b.cx - a.cx, b.cy - a.cy, c.cx - b.cx, c.cy - b.cy, ballPx)
                .map { it.copy(x = it.x - b.cx, y = it.y - b.cy) }
            if (lane != 0 && leader == null) { shared[b.f.tMs] = found; while (shared.size > 12) shared.remove(shared.keys.first()) }
            seen.addLast(b.f.tMs to found); while (seen.first().first < b.f.tMs - 2600) seen.removeFirst()
            track(found, b.f.tMs)
            judge(found, b.f.tMs)?.let { shot = it }; follow(found, b.f.tMs)
        }
        if (shot != null && guided) { val n = shot!!; val firm = proof
            // Veio outro lance antes de o anterior ser confirmado: o anterior é decidido agora, com o que já se viu dele.
            shot = held?.let { proof = heldProof; settle(it) }
            held = n; heldProof = firm; heldAt = f.tMs; endWas = lastEnd; lastEnd = n.endMs }
        held?.let { h ->
            // Física e modelo já dizem a mesma coisa: não espera mais nada.
            val sure = sightAt > heldSeen && verdict(h.startMs, h.endMs + 600, false).let { it == 2 || it == -1 && h.result == ShotResult.MISS }; heldSeen = sightAt
            if (sure || (sightAt >= h.endMs + 200 || f.tMs - heldAt > 600) && !(onRim() && (f.tMs - h.endMs < 1000 || f.tMs - h.endMs < 1800 && f.tMs - spots.last { abs(it.x - hx) < 3f * w }.t < 600 /* a física adiantou a hora: conta de quando a bola chegou */)) && !(f.tMs - h.endMs < 1600 && coming(f.tMs))) { held = null; proof = heldProof; val old = shot; shot = settle(h); if (old != null) { shot?.let(ready::addLast); shot = old }
                // Não era arremesso. Se há bola no alto chegando ao aro, o verdadeiro vem agora: nada de descanso.
                if (shot == null) { if (spots.lastOrNull()?.let { f.tMs - it.t < 500 && it.y < hy - .1f * w && abs(it.x - hx) < 3f * w } == true) lastEnd = endWas else quietUntil = f.tMs + 300 } } }
        if (shot == null && held == null && guided) shot = ghost(f.tMs)
        if (guided) { shot?.let { s -> wide?.let { if (abs(it.rimMs - (s.rimAt ?: s.endMs)) < 1100) wide = null } }; val far = air(f.tMs); if (shot == null) shot = far else far?.let(ready::addLast) }
        if (shot == null) shot = ready.removeFirstOrNull()
        val at = attempt
        // Antes de o lance abrir no aro: a bola que saiu da mão numa parábola que passa acima do aro, indo para ele.
        val rising = if (at != null) null else tracks.filter { tr -> val f = tr.fit
            f != null && mine(tr) && tr.pts.size >= 5 && apex(f) < hy - .3f * w && tr.last.y < hy + 2.5f * w && f.error < .12f * w + .8f &&
                (abs(hx - tr.last.x) < 1.5f * w || (hx - tr.pts.first().x) * (tr.last.x - tr.pts.first().x) > 0) }.maxByOrNull { it.pts.size }
        val best = at?.track ?: rising ?: tracks.filter { coasting(it) && mine(it) && it.last.y < hy + 2.5f * w }.maxByOrNull { it.pts.size }
        // Só aparece o que já é voo: drible, passe e a bola subindo nas mãos ficam de fora.
        val trail = if (at == null && rising == null) emptyList() else rim(at?.let { a -> path(a).filter { it.tMs <= a.crossMs + 40 } } ?: best!!.pts).let { l -> Flight.rising(l, l.lastOrNull()?.let { held(l, it.tMs) }) }.map { it.toScene().toImage() }
        val high = spots.lastOrNull()?.let { f.tMs - it.t < 900 && it.y < hy - .2f * w && abs(it.x - hx) < 9 * w } == true
        // O arco do lance que o corte fechou foi medido no aro da cena antiga: passa para o desta, que é onde quem desenha se apoia.
        return EngineState(Hoop(hx + camX, hy + camY, w), trail.lastOrNull(), trail, at != null, early?.let { e -> val n = Hoop(hx + camX, hy + camY, w); e.copy(arc = e.arc.map { ArcPoint(n.cx + (it.x - was.cx) / was.w * n.w, n.cy + (it.y - was.cy) / was.w * n.w, it.tMs) }) } ?: shot, tracker.locked, rising != null, cuts, at != null || rising != null || held != null || high)
    }

    private var echoes = 0
    private fun same(a: Frame, b: Frame): Boolean { if (a.y.size != b.y.size) return false; var d = 0; var n = 0; var i = 11; while (i < a.y.size) { d += abs((a.y[i].toInt() and 255) - (b.y[i].toInt() and 255)); n++; i += 53 }; return d * 20 < n }

    // ---------------------------------------------------------------- cortes do vídeo

    private class Thumb(val t: Long, val v: FloatArray, /** Quanto a câmera já andou, em pixels. */ val x: Float, val y: Float)
    private val thumbs = ArrayDeque<Thumb>(); private var cuts = 0; private var cutAt = -10_000L
    private fun thumb(f: Frame): Thumb {
        val v = FloatArray(TW * TH)
        for (j in 0 until TH) for (i in 0 until TW) { var n = 0
            for (b in 0 until 2) for (a in 0 until 2) n += f.y[((j * 2 + b) * f.h / (TH * 2)) * f.w + (i * 2 + a) * f.w / (TW * 2)].toInt() and 255
            v[j * TW + i] = n / 4f }
        return Thumb(f.tMs, v, tracker.panX, tracker.panY)
    }
    /** A imagem inteira virou outra, mesmo descontando o giro da câmera: é um corte, não a mesma cena vista de lado. */
    private fun changed(f: Frame): Boolean {
        val n = thumb(f); thumbs.addLast(n); while (n.t - thumbs.first().t > 450) thumbs.removeFirst()
        if (tracker.locked || f.tMs - cutAt < 700) return false
        val o = thumbs.first(); if (n.t - o.t < 250) return false
        val sx = ((n.x - o.x) * TW / f.w).roundToInt(); val sy = ((n.y - o.y) * TH / f.h).roundToInt()
        // Girou tanto que quase nada da imagem antiga continua visível: não dá para comparar.
        if (abs(sx) > TW * .6f || abs(sy) > TH * .6f) return false
        var best = -1f
        for (ex in -2..2) for (ey in -2..2) best = max(best, alike(o.v, n.v, sx + ex, sy + ey))
        if (log != null && best < .75f) log.invoke("${f.tMs} imagem parecida %.2f giro $sx,$sy".format(best))
        return best < .5f
    }
    private fun alike(a: FloatArray, b: FloatArray, sx: Int, sy: Int): Float {
        var n = 0; var ma = 0f; var mb = 0f; var ab = 0f; var aa = 0f; var bb = 0f
        for (j in max(0, -sy) until min(TH, TH - sy)) for (i in max(0, -sx) until min(TW, TW - sx)) { val p = a[j * TW + i]; val q = b[(j + sy) * TW + i + sx]; n++; ma += p; mb += q; ab += p * q; aa += p * p; bb += q * q }
        if (n < 60) return 1f
        return (ab - ma * mb / n) / sqrt(((aa - ma * ma / n) * (bb - mb * mb / n)).coerceAtLeast(1f))
    }
    override fun late(from: () -> List<Sight>) { pending = from }
    /** Num corte, entrega na hora as olhadas do modelo que ainda não chegaram. */ var pending: (() -> List<Sight>)? = null
    /** O último arremesso seguido pela física: quando e onde chegaria ao aro e a altura em que foi visto por último. */ private var aimed: Triple<Long, Float, Float>? = null
    /** O vídeo cortou no meio do lance: o fim dele não vai mais aparecer. */ private var cutting = false
    /** Do aro, nem caindo solta a bola [p] chegaria tão longe e tão baixo quanto [q]: é outra bola. */
    private fun stray(p: Spot, q: Spot): Boolean { val s = (q.t - p.t) / 1000f; return abs(q.x - p.x) > 2f * w && (q.y - p.y) / w > 9.81f / .457f / 2 * s * s + .8f }

    /**
     * O corte veio antes de a bola chegar à rede: o caminho dela até ali diz por onde passaria pelo aro.
     * Quem edita o vídeo corta depois de ver o resultado, então a bola que vinha para o meio entrou.
     */
    private fun heading(a: Long, b: Long): Boolean {
        val l = spots.filter { it.t in a..b && abs(it.x - hx) < 6f * w /* a bola do canto da quadra não é a do lance */ }
        if (cutting) log?.invoke("corte: mira $aimed em $a..$b")
        aimed?.let { (t, x, y) -> if (t in a..b && abs(x) < (if (y < -3f) .6f else .42f) /* de longe, a conta erra mais */ && y in -5.5f..(if (abs(x) < .25f) .6f else 0f) /* no centro, já dentro do aro, vale ainda mais */ && l.none { it.t > t - 60 && abs(it.x - hx) < 3f * w }) { log?.invoke("cortou com a bola a %.1f do aro, indo para dx=%.2f".format(y, x)); return true } }
        if (l.size < 2) return false
        val k = l.indexOfLast { (it.y - hy) / w in -2.2f..-.1f && abs(it.x - hx) < .6f * w }; if (k < 1 || l.drop(k + 1).any { !stray(l[k], it) }) return false
        // Meio segundo de olhadas sem bola antes do corte: ela já tinha chegado, e o que houve no aro ninguém viu.
        val p = l[k]; if (cutting && sightAt - p.t > 610) return false
        val q = l[k - 1]; if (p.t - q.t > 550 || p.y - q.y < .5f * w) return false
        val x = (p.x + (p.x - q.x) / (p.y - q.y) * (hy - p.y) - hx) / w
        return (abs(x) < .32f).also { log?.invoke("cortou com a bola chegando em dx=%.2f: $it".format(x)) }
    }
    /** O começo não foi visto (o aro estava fora da imagem), mas a bola apareceu dentro da rede e caiu por baixo dela. */
    private fun netted(l: List<Spot>): Triple<Spot, Spot, Spot>? {
        fun dx(s: Spot) = (s.x - hx) / w
        fun dy(s: Spot) = (s.y - hy) / w
        for (k in 1 until l.size) { val q = l[k]; if (dy(q) !in 0f..1.2f || abs(dx(q)) > .4f) continue; val p = l[k - 1]; if (q.t - p.t !in 150..1000 || dy(p) > -1f || abs(dx(p)) > 6f) continue
            val n = l.drop(k + 1).filter { it.t - q.t < 500 }; if (n.size < 2 || dy(n[0]) < dy(q) + .5f || abs(dx(n[0])) > .6f || dy(n[1]) < dy(n[0]) + .5f || abs(dx(n[1])) > .8f) continue
            return Triple(p, q, n[1]) }
        return null }
    /** Hora em que a bola chegou à altura do aro, pelo que o modelo viu entre [a] e [b]; sem o ponto de baixo, pela queda. */
    private fun arrive(a: Long, b: Long): Long? { val l = spots.filter { it.t in a..b && abs(it.x - hx) < 9 * w }; if (l.size < 2) return null; fun dy(s: Spot) = (s.y - hy) / w
        val top = l.indices.minBy { l[it].y }; if (dy(l[top]) > -.4f) return null
        for (k in top + 1 until l.size) { val p = l[k - 1]; val q = l[k]; if (dy(q) < -.15f || q.t - p.t > 650) continue; if (abs(q.x - hx) > 2f * w) return null
            return p.t + ((q.t - p.t) * ((-.1f - dy(p)) / (dy(q) - dy(p)).coerceAtLeast(.1f)).coerceIn(0f, 1f)).toLong() }
        val p = l.last(); val q = l[l.size - 2]; if (l.size - 1 <= top || p.t - q.t > 450 || abs(p.x - hx) > 1.3f * w || dy(p) < -4f) return null
        return p.t + (1000 * fall(-dy(p), ((dy(p) - dy(q)) * 1000 / (p.t - q.t)).coerceIn(0f, 20f))).toLong() }
    /** Quanto a câmera andou no último quadro, em larguras de aro. */
    private fun swing(): Float { if (cams.size < 2) return 0f; val a = cams[cams.size - 2]; val b = cams.last(); return hypot(b.x - a.x, b.y - a.y) / w }
    /** Fecha o que estava em aberto e esquece bola, jogadores e rastros da cena anterior. */
    private fun newScene(t: Long): Shot? {
        // O que o modelo ainda estava olhando da cena que acabou conta para ela.
        pending?.invoke()?.filter { it.f.tMs < t }?.forEach { see(it) }
        cutting = true; val quiet = quietUntil
        wide = null; var open = held?.let { proof = heldProof; settle(it) } ?: attempt?.takeIf { it.touched }?.let { settle(finish(it, if (it.make >= 1 && throughNet(it)) ShotResult.MAKE else ShotResult.MISS, t)) }
        // O que a física seguia não era o arremesso: vale o que o modelo viu.
        if (open == null) { held = null; attempt = null; quietUntil = quiet; open = ghost(t, true) }
        cutting = false
        held = null; attempt = null; tracks.clear(); flights.clear(); flow.clear(); seen.clear(); spots.clear(); seenBalls.clear(); sights.clear(); cams.clear(); thumbs.clear(); buffer.clear(); done = -1L
        strange = 0; cutAt = t; cuts++; quietUntil = t + 200; lastEnd = -10_000L; log?.invoke("$t outra cena"); return open
    }

    // ---------------------------------------------------------------- arco inteiro, da mão ao aro

    private fun cam(t: Long) = cams.minByOrNull { abs(it.t - t) }?.takeIf { abs(it.t - t) < 120 }
    /** Última vez que a bola foi vista com um jogador antes de [t], em coordenadas da cena. */
    private fun hand(t: Long, over: Float = .12f): ArcPoint? = sights.lastOrNull { s -> s.f.tMs in t - 1800..t - 30 && s.holder(over) != null }?.let { s -> val b = s.holder(over)!!.first; cam(s.f.tMs)?.let { c -> ArcPoint(b.cx - c.x, (b.y0 + b.y1) / 2 - c.y, s.f.tMs) } }
    /**
     * Saída da mão: a primeira vez, no lance, em que a bola estava com alguém e logo depois já estava acima da cabeça.
     * Com a câmera atrás do jogador a bola volta a passar na frente dele na descida; por isso vale a primeira, não a última.
     */
    private fun release(t: Long): ArcPoint? {
        val l = sights.filter { it.f.tMs in t - 1800..t }
        for (i in 0 until l.size - 1) { val (b, p) = l[i].holder() ?: continue; val n = l.drop(i + 1).firstOrNull { s -> s.all.any { it.kind == Kind.BALL && it.score >= .3f } } ?: return null
            if (n.f.tMs - l[i].f.tMs > 320) continue
            val up = n.all.filter { it.kind == Kind.BALL && it.score >= .3f }.minByOrNull { hypot(it.cx - b.cx, it.y0 - b.y0) }!!
            if ((up.y0 + up.y1) / 2 > p.y0 - .12f * p.h || abs(up.cx - b.cx) > .9f * p.h || up.y0 > b.y0 - .05f * p.h) continue
            val c = cam(l[i].f.tMs) ?: continue; return ArcPoint(b.cx - c.x, (b.y0 + b.y1) / 2 - c.y, (l[i].f.tMs + n.f.tMs) / 2) }
        return null
    }
    /** [over]: até quanto acima da cabeça, em alturas do jogador, a bola ainda está nas mãos. */
    private fun Sight.holder(over: Float = .12f): Pair<Seen, Seen>? { for (b in all) if (b.kind == Kind.BALL && b.score >= .3f) { val y = (b.y0 + b.y1) / 2
        players.filter { p -> b.cx in p.x0 - .15f * p.w..p.x1 + .15f * p.w && y in p.y0 - over * p.h..p.y0 + .45f * p.h }.maxByOrNull { it.h }?.let { return b to it } }; return null }

    /** Em larguras de aro, a partir do aro, e de volta. */
    private fun rim(l: List<ArcPoint>) = l.map { ArcPoint((it.x - hx) / w, (it.y - hy) / w, it.tMs) }
    /** O mesmo, medido no aro de cada instante: é nele que a tela apoia o arco, quadro a quadro. */
    private fun live(l: List<ArcPoint>) = l.map { p -> val c = cam(p.tMs); ArcPoint((p.x - (c?.hx ?: hx)) / w, (p.y - (c?.hy ?: hy)) / w, p.tMs) }
    private fun ArcPoint.toScene() = ArcPoint(hx + x * w, hy + y * w, tMs)
    /** Última vez que a bola foi vista com alguém antes do alto do arco [l] que chega ao aro em [end]. */
    private fun held(l: List<ArcPoint>, end: Long, over: Float = .26f): ArcPoint? { val top = l.filter { it.tMs in end - 1500..end }.minByOrNull { it.y } ?: return null
        return hand(top.tMs - 60, over)?.let { rim(listOf(it)).first() } }
    /**
     * O arco tem que sair da mão. Se começa longe dela (a bola passou do alto da imagem e só a descida foi vista),
     * ou se nem saiu, liga a mão ao aro pela gravidade.
     */
    private fun sure(arc: List<ArcPoint>, all: List<ArcPoint>, end: Long, made: Boolean): List<ArcPoint> {
        val hand = (release(end)?.let { rim(listOf(it)).first() } ?: held(all, end) ?: held(all, end, .12f)) ?: return arc.also { log?.invoke("sem mão") }
        // A primeira chegada ao aro (a bola pode quicar nele antes de o lance ser decidido).
        val air = all.filter { it.tMs in hand.tMs + 80..end + 60 }; val top = air.minByOrNull { it.y }
        val first = top?.let { t -> air.firstOrNull { it.tMs > t.tMs && it.y > -.7f && abs(it.x) < 1.7f } }
        val near = first ?: all.filter { abs(it.tMs - end) < 150 && abs(it.x) < 2f && abs(it.y) < 1.5f }.minByOrNull { abs(it.tMs - end) }
        val at = first?.tMs ?: end
        val to = if (near == null) ArcPoint(0f, -.05f, at) else if (made) ArcPoint((near.x * .5f).coerceIn(-.4f, .4f), -.05f, at) else ArcPoint(near.x, minOf(near.y, .1f), at)
        // Mão vista muito antes de a bola aparecer no ar (drible, outra pessoa, desenho na parede): não é a saída da mão.
        val rise = air.firstOrNull(); if (rise == null || rise.tMs - hand.tMs > 450) return arc
        val p = Flight.pitch(all, hand, to); if (p.isEmpty()) return arc
        // Todo arremesso passa acima do aro: uma reta da mão até ele não é o voo.
        val fromHand = arc.isNotEmpty() && hypot(arc.first().x - hand.x, arc.first().y - hand.y) < 1.3f && arc.first().tMs - hand.tMs < 400 && arc.minOf { it.y } < -.5f
        // Entre as duas, a que mais concorda com a bola vista no ar.
        val seen = all.filter { it.tMs in hand.tMs + 80..at - 20 }
        fun agree(l: List<ArcPoint>) = if (l.isEmpty() || seen.isEmpty()) 0f else seen.count { q -> val c = l.minBy { abs(it.tMs - q.tMs) }; abs(c.tMs - q.tMs) < 60 && hypot(c.x - q.x, c.y - q.y) < .7f }.toFloat() / seen.size
        log?.invoke("mão %.1f,%.1f@%d alvo %.1f,%.1f@%d arco %.2f (da mão %b) gravidade %.2f".format(hand.x, hand.y, hand.tMs, to.x, to.y, to.tMs, agree(arc), fromHand, agree(p)))
        // Seguida quase desde a mão e sem errar a bola: vale mais do que a curva calculada só pelas pontas.
        if (arc.isNotEmpty() && arc.first().tMs - hand.tMs < 350 && agree(arc) >= .8f && agree(arc) > agree(p) + .08f && arc.minOf { it.y } < -.5f) return arc
        return if (fromHand && agree(arc) >= .3f && agree(arc) + .1f >= agree(p) || agree(p) < .3f && seen.size >= 3) arc else p
    }
    /** O arremesso [s] ficou sem arco: tenta de novo a partir do corpo de quem arremessou. */
    private fun withArc(s: Shot, pts: List<ArcPoint>, end: Long): Shot {
        val b = s.from; if (s.arc.isNotEmpty() || b == null || b.h <= 0f || b.y <= 0f) return s
        val raw = (pts + spots.filter { it.t in end - 2000..end + 90 }.map { ArcPoint(it.x, it.y, it.t) }).sortedBy { it.tMs }.distinctBy { it.tMs }; val all = rim(raw)
        val near = all.filter { abs(it.tMs - end) < 150 && abs(it.x) < 2f && abs(it.y) < 1.5f }.minByOrNull { abs(it.tMs - end) }
        val to = if (s.result == ShotResult.MAKE || near == null) ArcPoint(0f, -.05f, end) else ArcPoint(near.x, minOf(near.y, .1f), end)
        val l = Flight.fromBody(all, (b.x - b.hoop.cx) / b.hoop.w, (b.y - 1.1f * b.h - b.hoop.cy) / b.hoop.w, to, b.airMs).let { val seen = live(raw); if (Flight.match(it, seen) < .5f) emptyList() else Flight.snap(it, seen) }; log?.invoke("arco pelo corpo: ${l.size}")
        return if (l.isEmpty()) s else s.copy(arc = l.map { it.toScene().toImage() })
    }
    /** O arco que a pessoa vê: da saída da mão ao aro, juntando o rastro com a bola que o modelo viu. */
    private fun trace(pts: List<ArcPoint>, end: Long, made: Boolean): List<ArcPoint> {
        val raw = (pts + spots.filter { it.t in end - 2000..end + 90 }.map { ArcPoint(it.x, it.y, it.t) }).sortedBy { it.tMs }.distinctBy { it.tMs }; val all = rim(raw)
        // Com os braços esticados dentro da caixa do jogador, a bola já solta pode parecer ainda na mão: tenta de novo mais justo.
        val arc = Flight.trace(all, end, held(all, end)).ifEmpty { Flight.trace(all, end, held(all, end, .12f)) }.ifEmpty { Flight.trace(all, end, null) }
            .ifEmpty { held(all, end)?.let { Flight.bridge(all, it, end, made) } ?: emptyList() }
            .let { a -> val b = sure(a, all, end, made); val seen = live(raw); if (Flight.match(b, seen) < .5f) emptyList<ArcPoint>().also { log?.invoke("arco contraria a bola vista") } else Flight.grow(Flight.snap(b, seen), seen, (release(end) ?: hand(end - 300))?.tMs ?: Long.MAX_VALUE) }; log?.invoke("voo: ${all.size} pontos, arco de ${arc.size}, ${arc.firstOrNull()?.tMs}..${arc.lastOrNull()?.tMs} aro $end")
        return arc.map { it.toScene().toImage() }
    }

    // ---------------------------------------------------------------- quem arremessou

    private class Cam(val t: Long, val x: Float, val y: Float, val w: Float, /** O aro estava mesmo na imagem. */ val seen: Boolean, /** Onde o aro estava na cena, pelo que se sabia nesta hora. */ val hx: Float, val hy: Float)
    private val cams = ArrayDeque<Cam>()
    private val sights = ArrayDeque<Sight>()
    private var strange = 0

    // ---------------------------------------------------------------- bola vista pelo modelo
    // O modelo de visão vê a bola poucas vezes por segundo, mas com certeza: serve para conferir o veredito da
    // física (que sofre com câmera andando e aro pequeno) e para notar arremessos que o rastreio perdeu.
    private class Spot(val t: Long, val x: Float, val y: Float)
    private val spots = ArrayDeque<Spot>()
    private var sightAt = -1L
    private val seenBalls = ArrayDeque<Spot>()
    /** Última vez que o aro pulou de lugar (corte no vídeo ou câmera virando depressa). */ private var jumpAt = -10_000L
    /** Como a física viu a bola chegar ao aro no último lance: quando, a que distância do centro e com que velocidade (aros/s). */
    private var rim: Triple<Long, Float, Float>? = null
    /** O último lance da física foi visto junto do aro (cruzando a altura dele, na rede ou saindo pelo lado): existiu, mesmo que o modelo não tenha visto. */ private var proof = false
    private var heldProof = false
    /** O último voo foi seguido por tempo bastante, sem falhas, caindo com a gravidade certa: era uma bola, mesmo que o modelo não a tenha visto. */ private var clean = false
    private var counted = -1L
    /** No último lance, a bola inteira foi vista do lado de fora do aro, abaixo dele. */ private var left = false
    /** Lances já decididos que esperam a vez: sai um por quadro. */ private val ready = ArrayDeque<Shot>()
    private var held: Shot? = null; private var heldAt = 0L; private var heldSeen = -1L; private var lastEnd = -10_000L; /** O [lastEnd] de antes do lance em espera. */ private var endWas = -10_000L
    private fun camAt(t: Long) = cam(t)

    /** Bola ao lado do aro, longe da rede: na altura dele ou já caindo fora. */
    private fun side(dx: Float, dy: Float) = dy in -1.5f..3.2f && abs(dx) > (if (dy < .3f) 1.3f else 1.15f) && abs(dx) < 4.5f

    /** +2 entrou com certeza, +1 provavelmente entrou, -1 bateu e saiu, 0 não dá para dizer. */
    private fun verdict(a: Long, b: Long, say: Boolean = true): Int {
        val log = if (say) log else null
        val l = spots.filter { it.t in a..b }.map { Triple(it.t, (it.x - hx) / w, (it.y - hy) / w) }
        log?.invoke("bolas $a..$b: " + l.joinToString(" ") { "%d:%.1f,%.1f".format(it.first, it.second, it.third) })
        val i0 = l.indexOfFirst { it.third in -4.5f..-.15f && abs(it.second) < 1.4f }; if (i0 < 0) return 0
        // Só o que a bola consegue alcançar: de um ponto ao outro ela não anda de lado mais que ~4 m/s depois do aro.
        val after = reach(l, i0)
        val inside = after.any { it.third in -.1f..1.3f && abs(it.second) < .55f }
        val below = after.any { it.third in 1.3f..4.5f && abs(it.second) < 1f }
        // O primeiro lugar marcante depois do aro decide: ao lado dele (espirrou, ou caiu fora depois da tabela) antes de
        // aparecer dentro ou embaixo da rede é erro.
        val first = after.firstOrNull { (it.third in -.1f..4.5f && abs(it.second) < 1f) || side(it.second, it.third) }
        var off = first != null && side(first.second, first.third)
        // Subiu de novo perto do aro: bateu e voltou.
        for (k in 1 until after.size) if (after[k].third < after[k - 1].third - .6f && after[k - 1].third in -1f..1.2f &&
            after.drop(k).none { it.third in 1.3f..4.5f && abs(it.second) < 1f }) off = true
        val deep = after.any { it.third in .65f..1.7f && abs(it.second) < .45f }
        // Onde a bola cruzou a altura do aro: a bola mede ~metade do aro, então só passa limpa com o centro a menos de
        // ~0,25 aro do meio. Bem mais para o lado do que isso ela bateu no aro (ou passou fora) — vale também com a
        // câmera atrás de quem arremessa, quando o rebote de frente cai embaixo do aro e parece cesta.
        // Só a bola do lance: perto do aro na horizontal (outras bolas e coisas paradas na quadra ficam de fora).
        val seq = l.drop(i0).filter { abs(it.second) < 1.6f && it.third < 3.4f }
        val cross = (1 until seq.size).lastOrNull { seq[it - 1].third < 0f && seq[it].third >= 0f && seq[it].first - seq[it - 1].first <= 450 && seq[it - 1].third > -2.5f && seq[it].third < 3.2f }
            ?.let { k -> val a = seq[k - 1]; val b = seq[k]; val f = -a.third / (b.third - a.third); a.second + (b.second - a.second) * f }
        log?.invoke("cruza o aro em dx=${cross?.let { "%.2f".format(it) }}")
        // Na altura da rede, mas fora dela: por dentro a bola não teria como estar ali.
        if (first != null && !deep && first.third in .3f..1.3f && abs(first.second) > .62f) { log?.invoke("caiu fora da rede em ${first.first}"); return -1 }
        // Descendo ao lado da rede, em dois pontos seguidos: ela é estreita demais para a bola estar ali por dentro.
        if (after.zipWithNext().any { (p, q) -> q.first - p.first < 200 && p.third in .3f..1.5f && q.third in p.third + .2f..1.6f && p.second * q.second > 0 && min(abs(p.second), abs(q.second)) > .42f && abs(p.second) + abs(q.second) > 1.1f }) { log?.invoke("desceu ao lado da rede"); return -1 }
        if (cross != null && abs(cross) > .45f && !(abs(cross) < .8f && (inside && below || deep))) return -1
        if (cross != null && abs(cross) < .25f && (inside || below || after.any { it.third in 1.3f..3.2f && abs(it.second) < 1.25f })) return 2
        return when { off && !deep -> -1; inside && below || deep -> 2; below || inside -> 1; off -> -1; else -> 0 }
    }

    /** A bola foi vista pela última vez em cima do aro: ainda não se sabe para que lado caiu. */
    private fun onRim() = spots.lastOrNull { abs(it.x - hx) < 3f * w }?.let { abs(it.x - hx) < .5f * w && (it.y - hy) / w in -1f..-.1f } == true

    /** A bola ainda está acima do aro, caindo em cima dele: a física errou a hora, e fechar agora perderia o lance. */
    private fun coming(t: Long): Boolean { val l = spots.filter { it.t in t - 450..t && abs(it.x - hx) < 1.2f * w }.takeLast(3); if (l.size < 3 || t - l.last().t > 280) return false
        return l.zipWithNext().all { (a, b) -> b.y > a.y + .15f * w } && (l.last().y - hy) / w in -5.5f..-.3f }

    /** Fecha um arremesso da física depois que o modelo já viu o que aconteceu no aro. */
    private fun settle(h: Shot): Shot? {
        fun center() = spots.lastOrNull { it.t in h.startMs..h.endMs + 600 && (it.y - hy) / w in -1.2f..-.15f && abs(it.x - hx) < 1.2f * w }?.let { abs(it.x - hx) < .3f * w } == true
        val v = verdict(h.startMs, h.endMs + 1000)
        log?.invoke("modelo diz $v sobre ${h.result}")
        // Na hora em que a bola deveria estar no aro o modelo a viu longe dele: era outra coisa se mexendo.
        // (objetos parados que parecem bola não contam; com duas bolas em quadra não dá para afirmar nada)
        // Se a física acompanhou a bola até a rede, basta um quarto de segundo parado no chão: tênis, segunda bola, mochila.
        fun still(p: Spot): Boolean { val rest = if (h.result == ShotResult.MAKE && p.y > hy + 3 * w) 240 else 600; return spots.any { q -> abs(q.t - p.t) > rest && hypot(q.x - p.x, q.y - p.y) < .15f * w } }
        val mid = spots.filter { it.t in h.startMs + (h.endMs - h.startMs) * 2 / 5..h.endMs + 300 && !still(it) }
        log?.invoke("meio: " + mid.joinToString(" ") { "%d:%.1f,%.1f".format(it.t, (it.x - hx) / w, (it.y - hy) / w) })
        val far = mid.map { hypot((it.x - hx) / w, (it.y - hy) / w) }
        // Se o modelo viu a bola junto do aro durante o lance, o arremesso existiu mesmo que depois ela tenha ido longe.
        // Com duas bolas, a minha foi seguida quadro a quadro até o aro: o modelo pode ter visto só a outra.
        val atRim = lane != 0 && flow.count { it.tMs in h.startMs..h.endMs && hypot((it.x - hx) / w, (it.y - hy) / w) < 1.1f } >= 2 || spots.any { it.t in h.startMs - 200..h.endMs + 300 && hypot((it.x - hx) / w, (it.y - hy) / w + .3f) < 1.6f }
        if (v == 0 && !atRim && !proof && far.isNotEmpty() && far.all { it > 2.5f } && (far.size >= 2 || far[0] > 12f)) { log?.invoke("descartado: bola longe"); return null }
        // O modelo olhou várias vezes e não viu bola nenhuma: o que se mexeu era outra coisa.
        if (v == 0 && h.result == ShotResult.MISS && spots.none { it.t in h.startMs - 300..min(h.endMs + 600, (h.rimAt ?: h.endMs) + 900) } && sights.count { it.f.tMs in h.startMs - 300..h.endMs + 100 } >= (if (proof && clean) 9 else 3)) { log?.invoke("descartado: nenhuma bola vista"); return null }
        // Durante o lance inteiro a bola esteve longe e baixa (quicando, na mão): não houve arremesso.
        val whole = spots.filter { it.t in h.startMs..h.endMs + 300 && !still(it) }
        if (v == 0 && !atRim && !proof && h.result == ShotResult.MISS && whole.size >= 4 && whole.all { abs(it.x - hx) > 2.5f * w && it.y > hy + w }) { log?.invoke("descartado: bola baixa e longe"); return null }
        // A física viu a bola inteira do lado de fora, abaixo do aro: só vira cesta se o modelo a viu dentro ou embaixo da rede.
        val r = when { v == 2 -> ShotResult.MAKE; v == -1 -> ShotResult.MISS; v == 0 && left && h.result == ShotResult.MISS -> ShotResult.MISS
            v == 0 && (cutting && heading(h.startMs, h.endMs) || netted(spots.filter { it.t in h.startMs - 1200..h.endMs + 600 }) != null) -> ShotResult.MAKE
            v == 0 && (straight(h.startMs, max(h.endMs + 600, (arrive(h.startMs - 300, h.endMs + 500) ?: 0L) + 600)) || through(h) || below(h.startMs - 1500, h.endMs + 900) != null) || v == 1 && (center() || dropped(h.startMs, h.endMs + 1000)) -> ShotResult.MAKE; v == 0 && h.result == ShotResult.MAKE && beside(h) || v < 2 && h.result == ShotResult.MAKE && bounced(h) -> ShotResult.MISS; else -> h.result }.let { if (it == ShotResult.MISS && slid(h)) ShotResult.MAKE else it }
        if (r == ShotResult.MISS && v != -1 && !proof && unseen(h.startMs, h.endMs)) { log?.invoke("descartado: ninguém viu o fim"); return null }
        // A física perdeu a bola e o modelo a viu chegar ao aro em outra hora: a hora e o arco são os que ele viu.
        val due = h.rimAt; val end = arrive(h.startMs - 300, h.endMs + 500); if (due != null && end != null && end > h.startMs /* antes disso era outra bola */ && abs(end - due) > 230) { val pts = spots.filter { it.t in end - 1700..end + 400 }.map { ArcPoint(it.x, it.y, it.t) }
            log?.invoke("chegou ao aro em $end, não em $due"); val redo = trace(pts, end, r == ShotResult.MAKE)
            if (redo.isNotEmpty() || abs(end - due) > 600) return withArc(h.copy(result = r, startMs = pts.first().tMs, arc = redo, releaseAngle = null, entryAngle = null, peakAboveRimM = null, from = shooter(pts, end) ?: h.from, rimAt = end), pts, end) }
        return if (r == h.result) h else h.copy(result = r)
    }

    /** Tempo, em segundos, para a bola solta cair [d] aros a partir da altura do aro, chegando a [v] aros/s. */
    private fun fall(d: Float, v: Float): Float { val a = 9.81f / .457f / 2; return (-v + sqrt(v * v + 4 * a * d)) / (2 * a) }

    /**
     * Entrou e saiu da rede andando de lado. Quem bate no ferro e espirra sobe antes de cair; quem passa na frente ou
     * atrás do aro cai solta. Só a bola que a rede segurou desce atrasada, sem ter subido, a partir do meio do aro.
     */
    private fun slid(h: Shot): Boolean {
        val l = spots.filter { it.t in h.startMs..h.endMs + 1000 }.map { Triple(it.t, (it.x - hx) / w, (it.y - hy) / w) }
        fun exit(t0: Long, x0: Float, wide: Float) = l.firstOrNull { it.first > t0 + 60 && it.first <= t0 + 650 && it.third in .5f..2.4f && abs(it.second) < wide && abs(it.second - x0) < 1.2f }
            ?.takeIf { e -> l.none { it.first in t0 + 34 until e.first && it.third < -.1f && abs(it.second) < 2f } &&
                // Continua caindo dali; parada ou subindo é outra coisa.
                l.none { it.first in e.first + 1..e.first + 350 && abs(it.second - e.second) < 1.2f && it.third < e.third - .2f } }
        rim?.takeIf { it.first in h.startMs..h.endMs && abs(it.second) < .35f }?.let { (t0, x0, v) ->
            exit(t0, x0, 1.2f)?.let { e -> val late = (e.first - t0) / 1000f / fall(e.third, v.coerceIn(3f, 16f))
                log?.invoke("saiu da rede em ${e.first}: %.1f,%.1f atraso %.1fx".format(e.second, e.third, late)); if (late > 1.35f) return true } }
        // Sem a física: vista rente ao ferro de um lado e, bem depois do que levaria solta, dentro da rede do outro.
        val k = l.indexOfLast { it.third in -.4f.. .05f && abs(it.second) < 1.2f }; if (k < 0) return false
        val p = l[k]; val e = exit(p.first, 0f, .55f) ?: return false
        return (e.first - p.first >= 300 && p.second * e.second < 0f && (e.first - p.first) / 1000f > 1.35f * fall(e.third - p.third, 3f)).also { if (it) log?.invoke("segurou na rede de ${p.first} a ${e.first}") }
    }

    /** Tocou o aro e foi vista, quadro a quadro, indo embora por cima dele: bateu no ferro e espirrou. */
    private fun bounced(h: Shot): Boolean {
        val l = spots.filter { it.t in h.startMs..h.endMs + 800 }.map { Triple(it.t, (it.x - hx) / w, (it.y - hy) / w) }
        return l.indices.any { k -> l[k].third in -.4f..0.25f && abs(l[k].second) < .8f && run {
            var i = k; while (i + 1 < l.size && l[i + 1].first - l[i].first <= 150 && l[i + 1].third < -.15f && (l[i + 1].second - l[i].second) * l[k + 1].second > 0 && abs(l[i + 1].second - l[i].second) in .15f..1.2f && l[i + 1].second * l[k + 1].second > 0) i++
            i - k >= 3 && abs(l[i].second) > 1.6f } }.also { if (it) log?.invoke("espirrou do aro") }
    }

    /** Depois de chegar ao aro, reapareceu na altura da rede e fora dela: a bola inteira não cabe ali por dentro. */
    private fun beside(h: Shot): Boolean {
        val l = spots.filter { it.t in h.startMs..h.endMs + 1000 }.map { Triple(it.t, (it.x - hx) / w, (it.y - hy) / w) }
        val k = l.indexOfLast { it.third in -1.5f..-.15f && abs(it.second) < 1.2f }; if (k < 0) return false
        val q = reach(l, k).firstOrNull() ?: return false
        return (q.third in .15f..0.9f && abs(q.second) in .75f..1.6f && abs(q.second) > abs(l[k].second) + .2f).also { if (it) log?.invoke("caiu ao lado da rede em ${q.first}") }
    }

    /** Ninguém viu o fim do lance: o aro não estava na imagem ou o vídeo pulou para outro lugar no meio dele. */
    private fun unseen(a: Long, b: Long): Boolean {
        val c = cams.filter { it.t in a..b }
        return jumpAt in a..b + 300 || c.size >= 4 && c.count { !it.seen } > c.size * .7f
    }

    /** Entrou de lado: bateu na tabela e caiu bem no meio, ou veio na diagonal e foi vista dentro da rede logo depois do aro. */
    private fun dropped(a: Long, b: Long): Boolean {
        val l = spots.filter { it.t in a..b }.map { Triple(it.t, (it.x - hx) / w, (it.y - hy) / w) }
        val k = l.indexOfLast { it.third in -1.2f..-.15f && abs(it.second) < .9f }; if (k < 0) return false
        val p = l[k]; val q = reach(l, k).firstOrNull() ?: return false; val dt = q.first - p.first
        val net = dt <= 150 && q.third in .1f..1f && abs(q.second) < .2f && abs(p.second) < .6f
        val bank = dt in 350..750 && q.third in 1.3f..3.6f && abs(q.second) < .35f
        return (net || bank).also { if (it) log?.invoke("entrou de lado em ${q.first}") }
    }

    /** Os pontos que podem ser da mesma bola depois de [i0]; as outras bolas da quadra ficam de fora. */
    private fun reach(l: List<Triple<Long, Float, Float>>, i0: Int): List<Triple<Long, Float, Float>> {
        val other = ArrayList<Triple<Long, Float, Float>>(); val after = ArrayList<Triple<Long, Float, Float>>(); var prev = l[i0]
        for (p in l.drop(i0 + 1)) { if (p.first - l[i0].first >= 1300) break
            if (other.any { hypot(it.second - p.second, it.third - p.third) < .5f }) continue
            if (abs(p.second - prev.second) <= .6f + 9f * (p.first - prev.first) / 1000f) { after += p; prev = p } else other += p }
        return after
    }

    /** A bola vinha reta para o meio do aro e ninguém a viu sair por fora: entrou (a rede e a cabeça do jogador a escondem). */
    private fun straight(a: Long, b: Long): Boolean {
        val l = spots.filter { it.t in a..b }.map { Triple(it.t, (it.x - hx) / w, (it.y - hy) / w) }
        val k = l.indexOfLast { it.third in -2.6f..-.15f && abs(it.second) < .3f }; if (k < 1) return false
        val u = l[k - 1]; val p = l[k]; if (p.first - u.first > 450 || p.third < u.third + .3f || abs(p.second - u.second) > .5f) return false
        val out = reach(l, k).any { it.third in -3f..4f && abs(it.second) in 1f..4f }
        return !out.also { log?.invoke("reta para o aro em ${p.first}: ${!it}") }
    }

    /**
     * Sumiu na rede e reapareceu logo embaixo dela, caindo. Um rebote sobe antes de descer: em meio segundo não daria tempo de
     * ele já estar mais de um aro abaixo, quase no prumo.
     */
    private fun through(h: Shot): Boolean { val t = h.rimAt ?: return false; val l = spots.filter { it.t in t + 60..t + 900 && abs(it.x - hx) < 2f * w }.map { Triple(it.t, (it.x - hx) / w, (it.y - hy) / w) }; if (l.size < 2) return false
        val (a, b) = l; return (a.first - t < 520 && a.third in 1f..3.2f && abs(a.second) < 1.15f && b.first - a.first < 200 && b.third > a.third + .3f && abs(b.second) < 1.4f).also { if (it) log?.invoke("saiu por baixo da rede em ${a.first}") } }

    /**
     * Aro quase encostado no alto da imagem (câmera embaixo da tabela): a bola entra por fora do quadro e só é vista
     * dentro da rede, caindo. Devolve o último ponto antes de ela sumir por cima e o primeiro dentro da rede.
     */
    private fun below(a: Long, b: Long): Pair<Spot, Spot>? {
        if ((hy + camY) / w > 2.4f) return null
        fun dx(s: Spot) = (s.x - hx) / w
        fun dy(s: Spot) = (s.y - hy) / w
        val l = spots.filter { it.t in a..b }
        for (k in l.indices) { val q = l[k]; if (dy(q) !in .1f..1.5f || abs(dx(q)) > .6f) continue
            val p = l.take(k).lastOrNull { q.t - it.t < 2200 && abs(dx(it)) > .9f && dy(it) < 6f } ?: continue
            if (q.t - p.t < 250) continue
            val n = l.drop(k + 1).filter { it.t - q.t < 700 }
            if (n.any { dy(it) > dy(q) + .5f && abs(dx(it)) < 1.1f } && n.none { dy(it) < dy(q) - .4f }) return p to q }
        return null
    }

    /** Arremesso que só o modelo viu: bola descendo perto do aro sem o rastreio ter aberto um lance. */
    private fun ghost(now: Long, final: Boolean = false): Shot? {
        if (attempt != null) return null
        val l = spots.filter { it.t > lastEnd + 1200 && it.t > quietUntil }
        if (final) log?.invoke("fim: at=${attempt != null} q=$quietUntil " + l.joinToString(" ") { "%d:%.1f,%.1f".format(it.t, (it.x - hx) / w, (it.y - hy) / w) })
        for ((i, p) in l.withIndex()) {
            val pdx = (p.x - hx) / w; val pdy = (p.y - hy) / w
            if (pdy !in -4.5f..-.15f || abs(pdx) > 2.5f) continue
            // A mesma bola: de um ponto ao outro ela não anda de lado mais do que isto (há outras em quadra).
            val q = l.drop(i + 1).firstOrNull { it.t - p.t in 100..650 && abs(it.x - p.x) / w <= .6f + 9f * (it.t - p.t) / 1000f } ?: continue
            val qdx = (q.x - hx) / w; val qdy = (q.y - hy) / w
            val drop = qdy >= pdy + .25f && abs(qdx) <= 1.6f && abs(qdx) <= abs(pdx) + if (qdy > 1f) .65f else .5f
            // Bateu no aro e espirrou para o lado.
            val kick = abs(pdx) < 1.2f && pdy > -1.2f && abs(qdx) in 1.2f..3f && abs(qdx) > abs(pdx) + .5f && qdy > pdy - .1f
            if (!drop && !kick) continue
            // Logo depois a bola aparece muito mais alta do que qualquer rebote: isto ainda era ela na mão, na frente do aro.
            // Só vale a mesma bola: outra parada no canto da quadra não conta.
            // Baixa, mas longe do aro, pode ser a cabeça de alguém que o modelo tomou por bola: não entra na conta.
            val next = l.drop(i + 1).filter { it.t - p.t < 1100 && abs(it.x - hx) < 4 * w }
            if (next.indices.any { a -> (next[a].y - hy) / w > -1.4f && abs(next[a].x - hx) < 2.8f * w && next.drop(a + 1).any { it.y < next[a].y - 2.5f * w && it.y < hy - .8f * w } }) continue
            // Entrou sem dúvida: responde já. Senão espera ver o fim.
            if (!final && sightAt < q.t + 650 && now - q.t < 1200 && verdict(p.t - 1, q.t + 900, false) != 2) return null
            // Ainda pulando em cima do aro ou da tabela: pode cair dentro.
            val hit = (l.firstOrNull { it.t >= q.t && (it.y - hy) / w > -.35f && abs(it.x - hx) < 1.5f * w }?.t ?: q.t).coerceAtMost(q.t + 700) + 900
            val z = spots.last(); if (!final && now - q.t < 2200 && (sightAt - z.t < 250 && abs((z.x - hx) / w) < 1.3f && (z.y - hy) / w in -4f..-.1f || sightAt - z.t < 500 && abs((z.x - hx) / w) < .7f && (z.y - hy) / w in -1f..1.2f && verdict(p.t - 1, hit, false) != 2)) return null
            var v = verdict(p.t - 1, hit); if (v == 0 && (straight(p.t - 400, hit) || cutting && heading(p.t - 400, now))) v = 1
            lastEnd = sightAt; quietUntil = now + 700
            val pts = l.filter { it.t in p.t - 600..q.t + 900 }.map { ArcPoint(it.x, it.y, it.t) }; val end = arrive(p.t - 1, hit) ?: (p.t + ((q.t - p.t) * (-pdy / (qdy - pdy).coerceAtLeast(.2f))).toLong().coerceIn(0, 900)); val arc = trace(pts, end, v > 0)
            if (v == 0 && l.none { it.t > q.t && abs((it.x - hx) / w) < 1.5f && (it.y - hy) / w in -.5f..1.5f }) return null
            if (v <= 0 && unseen(p.t - 100, q.t + 100)) { log?.invoke("descartado: aro fora da imagem em ${p.t}"); return null }
            log?.invoke("arremesso visto só pelo modelo em ${p.t}: $v")
            return withArc(Shot(if (v > 0) ShotResult.MAKE else ShotResult.MISS, p.t, now, arc, null, null, null, shooter(pts, end), end), pts, end)
        }
        // Saiu por cima da imagem (ou sumiu no céu) e reapareceu dentro da rede, caindo: entrou.
        val dx = { s: Spot -> (s.x - hx) / w }
        val dy = { s: Spot -> (s.y - hy) / w }
        val c = l.filter { abs(dx(it)) < 3f }
        for (k in 1 until c.size) { val p = c[k - 1]; val q = c[k]; if (q.t - p.t !in 650..1500) continue
            if (dy(p) !in -6f..-1f || dy(q) !in -.1f..1.3f || abs(dx(q)) > .45f) continue
            val z = c.drop(k + 1).firstOrNull { it.t - q.t < 650 } ?: continue; if (dy(z) < dy(q) + .5f || abs(dx(z)) > .9f) continue
            lastEnd = sightAt; quietUntil = now + 700; log?.invoke("sumiu por cima e caiu na rede em ${q.t}")
            val pts = c.filter { it.t in p.t - 600..z.t }.map { ArcPoint(it.x, it.y, it.t) }
            return Shot(ShotResult.MAKE, p.t, now, trace(pts, q.t - 60, true), null, null, null, shooter(pts, q.t - 60), q.t - 60) }
        netted(l)?.let { (p, q, z) -> lastEnd = sightAt; quietUntil = now + 700; log?.invoke("vista dentro da rede e caindo em ${q.t}")
            val pts = l.filter { it.t in p.t - 900..z.t }.map { ArcPoint(it.x, it.y, it.t) }; val end = q.t - 60
            return withArc(Shot(ShotResult.MAKE, p.t, now, trace(pts, end, true), null, null, null, shooter(pts, end), end), pts, end) }
        below(now - 4000, now)?.let { (p, q) -> if (p.t > lastEnd + 1200 && p.t > quietUntil && (final || sightAt > q.t + 250)) {
            lastEnd = sightAt; quietUntil = now + 700; log?.invoke("câmera embaixo do aro: caiu na rede em ${q.t}")
            val pts = l.filter { it.t in p.t - 600..q.t + 400 }.map { ArcPoint(it.x, it.y, it.t) }
            return Shot(ShotResult.MAKE, p.t, now, trace(pts, q.t - 60, true), null, null, null, shooter(pts, q.t - 60), q.t - 60) } }
        // Veio caindo para o meio do aro e, a um palmo dele, sumiu (rede, tabela ou algo por cima da imagem). Quem erra dali
        // espirra e é visto de novo; sem bola nenhuma por perto logo depois, ela entrou.
        c.lastOrNull { dy(it) in -2.2f..-.1f }?.takeIf { p -> c.none { it.t > p.t && it.t <= p.t + 800 } }?.let { p -> val fell = c.filter { it.t in p.t - 1300..p.t }.takeLast(4)
            if (fell.size == 4 && (final || sightAt > p.t + 1000) && now - p.t < 2500 && fell.zipWithNext().all { (a, b) -> b.y > a.y + .15f * w } && abs(dx(p)) < .4f && heading(p.t - 700, p.t)) {
                lastEnd = sightAt; quietUntil = now + 700; log?.invoke("caiu para o meio do aro e sumiu em ${p.t}")
                val pts = l.filter { it.t in p.t - 1300..p.t }.map { ArcPoint(it.x, it.y, it.t) }; val end = arrive(p.t - 1300, p.t) ?: (p.t + 150)
                return withArc(Shot(ShotResult.MAKE, fell.first().t, now, trace(pts, end, true), null, null, null, shooter(pts, end), end), pts, end) } }
        return null
    }

    // ---------------------------------------------------------------- bola longe do aro

    private class Wide(val shot: Shot, val rimMs: Long, val due: Long)
    /** Saiu da mão para a cesta e não chegou perto do aro: espera um instante, para o caso de o lance ser reconhecido de outro jeito. */ private var wide: Wide? = null
    private val judged = HashSet<Int>()

    /**
     * Arremesso é a bola que saiu da mão, subiu acima da cabeça e foi para a cesta, mesmo curta ou longa demais para passar
     * pelo aro. Passe e drible não sobem; quem devolve a bola joga para longe da cesta; rebote não sai da mão de ninguém.
     */
    private fun air(t: Long): Shot? {
        val few = if (pace > 60f) 5 else 7
        if (attempt == null && held == null && t >= quietUntil) for (tr in tracks) { val f = tr.fit ?: continue; if (tr.id in judged || tr.pts.size < few || f.a <= 0f || !mine(tr)) continue
            val first = tr.pts.first(); val top = apex(f); val peak = f.t0 - (1000 * f.vy / (2 * f.a)).toLong()
            // Já passou do alto e voltou à altura do aro (ou caiu bastante, se nem chegou nela).
            val level = max(hy, top + .8f * w); if (tr.last.tMs != done || tr.last.tMs <= peak || tr.last.y < level || peak - first.tMs < 120) continue
            judged += tr.id; if (judged.size > 400) judged.clear()
            val (ball, tall) = giver(first.tMs + 140) ?: continue; val dx = (tr.last.x - hx) / w; val dx0 = (ball.x - hx) / w
            log?.invoke("$t bola solta da mão: alto %.1f sai de %.1f chega em %.1f, mão %d ms antes".format((top - hy) / w, dx0, dx, first.tMs - ball.tMs))
            if (first.tMs - ball.tMs > 520 || abs(first.x - ball.x) > max(2.5f * w, .8f * tall)) continue
            if (top > hy + 1.2f * w || ball.y - top < max(1.3f * w, .3f * tall)) continue
            if (abs(dx) > 5f || abs(dx) > 1.5f && abs(dx) > .75f * abs(dx0)) continue
            // Na subida a parábola vale para trás até a mão; o arco é o que foi visto, sem ligar ao aro.
            val pts = rewind(tr.pts, tr.u, tr.v); if ((lastEnd > 0 || cutAt > 0) && first.tMs < lastEnd - 900) continue
            wide = Wide(Shot(ShotResult.MISS, pts.first().tMs, t, pts.map { it.toImage() }, null, null, ((hy - top) / w * .457f).takeIf { it > 0 }, shooter(pts, done), done), done, t + 500) }
        val z = wide ?: return null; if (t < z.due) return null
        wide = null; if (attempt != null || held != null || lastEnd > z.shot.startMs + 300) return null
        endWas = lastEnd; lastEnd = z.rimMs; log?.invoke("arremesso longe do aro em ${z.rimMs}"); return z.shot
    }
    /** A última vez, antes de [t], em que a bola foi vista com um jogador, e a altura dele na imagem. */
    private fun giver(t: Long): Pair<ArcPoint, Float>? = sights.lastOrNull { s -> s.f.tMs in t - 1200..t && s.holder(.3f) != null }?.let { s -> val (b, p) = s.holder(.3f)!!; cam(s.f.tMs)?.let { c -> ArcPoint(b.cx - c.x, (b.y0 + b.y1) / 2 - c.y, s.f.tMs) to p.h } }

    /** Fim do vídeo ou do treino: fecha o que ainda esperava confirmação. */
    override fun close(now: Long) = ready.toList().also { ready.clear() } + listOfNotNull(flush(now))
    fun flush(now: Long): Shot? {
        held?.let { held = null; proof = heldProof; return settle(it) }
        return if (guided) ghost(now, final = true) else null
    }

    /** O que o modelo de visão achou num quadro já processado ou prestes a ser. */
    override fun see(s: Sight) {
        // Quadro de antes do corte que só agora ficou pronto.
        if (s.f.tMs < cutAt - 60) return
        sightAt = maxOf(sightAt, s.f.tMs)
        // Entre as bolas vistas, a que está se mexendo: bola parada no canto da quadra não é a do arremesso,
        // mesmo quando o modelo tem mais certeza dela do que da bola em voo (borrada, pequena, contra o céu).
        camAt(s.f.tMs)?.let { c ->
            val l = s.all.filter { b -> b.kind == Kind.BALL && b.score >= .3f && maxOf(b.w, b.h) in .4f * ballPx..2.6f * ballPx }
                .map { b -> Spot(s.f.tMs, b.cx - c.x, (b.y0 + b.y1) / 2 - c.y) to b.score }
            // Parada é a que está sempre ali; a rede também vê uma bola passar no mesmo lugar a cada cesta.
            val looks = sights.count { s.f.tMs - it.f.tMs in 500..3000 }
            fun parked(p: Spot) = seenBalls.count { q -> p.t - q.t in 500..3000 && hypot(q.x - p.x, q.y - p.y) < .3f * w } >= max(2f, .22f * looks)
            // Várias bolas em quadra: entre as que se mexem, a certeza do modelo pesa junto com a distância até o aro.
            val pick = l.filter { !parked(it.first) && own(it.first) }.maxByOrNull { it.second - .05f * min(12f, hypot(it.first.x - hx, it.first.y - hy) / w) }
            if (log != null) log.invoke("modelo ${s.f.tMs}: " + l.joinToString(" ") { "%.1f,%.1f(%.2f%s)".format((it.first.x - hx) / w, (it.first.y - hy) / w, it.second, if (it.first == pick?.first) "*" else if (parked(it.first)) "p" else "") })
            pick?.let { n -> val o = spots.lastOrNull()
                // Imagem repetida (vídeo travado) ou bola quase parada: é o mesmo ponto, só que mais recente.
                if (o != null && n.first.t - o.t in 0..220 && hypot(n.first.x - o.x, n.first.y - o.y) < .12f * w) spots[spots.lastIndex] = Spot(n.first.t, o.x, o.y) else spots.addLast(n.first) }
            l.forEach { seenBalls.addLast(it.first) }
            while (seenBalls.isNotEmpty() && seenBalls.first().t < s.f.tMs - 3000) seenBalls.removeFirst()
        }
        while (spots.isNotEmpty() && spots.first().t < s.f.tMs - 5000) spots.removeFirst()
        val same = s.rimLike(w); val other = if (same == null) s.rim else null
        // Aro de outro tamanho só vale se insistir: pode ser uma tabela ao fundo enquanto a câmera gira.
        strange = if (other != null && other.score > .55f) strange + 1 else 0
        if (guided && leader == null && !s.partial) tracker.hint(s.f, same?.hoop() ?: other?.takeIf { strange >= if (s.f.tMs - cutAt < 2500) 2 else if (!tracker.locked && it.hoop().w > .8f * w) 8 else if (it.hoop().w > w) 5 else 25 }?.hoop()); // Guarda só as caixas: a imagem de cada olhada ocuparia 1 MB à toa.
        sights.addLast(Sight(Frame(s.f.w, s.f.h, NONE, NONE, NONE, s.f.tMs), s.all, s.near)); while (sights.size > 60) sights.removeFirst() }

    private fun shooter(arc: List<ArcPoint>, rimMs: Long): Feet? {
        // Saída da mão: entre a última vez que a bola foi vista com alguém e a primeira em que já estava solta.
        val held = hand(arc.first().tMs + 120)?.tMs
        val free = held?.let { t -> min(arc.firstOrNull { it.tMs > t }?.tMs ?: Long.MAX_VALUE, spots.firstOrNull { it.t > t }?.t ?: Long.MAX_VALUE) }
        val air = release(rimMs)?.let { rimMs - it.tMs - 200 /* a bola ainda fica um instante na mão, acima da cabeça */ } ?: if (held != null && free != null && free - held < 420) rimMs - (held + free) / 2 else null
        val a = arc.first(); val near = sights.filter { it.f.tMs in max(cutAt, a.tMs - 2200)..a.tMs + 700 }
        // Sem ver a bola sair da mão, o voo durou pelo menos o que foi visto dele.
        val least = (rimMs - a.tMs + 120).coerceIn(950, 1700)
        // O arco pode ter começado a ser visto no meio do caminho: volta pela parábola até quem soltou a bola.
        val back = Parabola.fit(arc.takeWhile { it.tMs - a.tMs <= 450 }.filterIndexed { i, _ -> i < 14 })?.takeIf { it.error < .3f * w && 2 * it.a / gravity in .35f..2.2f }
        class Cand(val s: Sight, val p: Seen, val c: Cam, val cost: Float)
        val l = near.mapNotNull { s -> val c = cam(s.f.tMs) ?: return@mapNotNull null
            val ball = s.ball
            s.players.map { p ->
                // A bola sai logo acima da cabeça de quem arremessa.
                fun gap(x: Float, y: Float) = hypot(x + c.x - p.cx, max(0f, abs(y + c.y - p.y0) - .15f * p.h)) / p.h
                // No primeiro ponto visto ela pode ainda estar nas mãos, na altura do peito ou da cintura.
                val up = a.y + c.y - p.y0; var d = hypot(a.x + c.x - p.cx, max(0f, max(-up - .15f * p.h, up - .7f * p.h))) / p.h
                if (back != null && s.f.tMs < a.tMs) d = min(d, .08f + gap(back.x(s.f.tMs), back.y(s.f.tMs)))
                val holds = ball != null && s.f.tMs <= a.tMs && ball.cx in p.x0 - .15f * p.w..p.x1 + .15f * p.w && (ball.y0 + ball.y1) / 2 in p.y0 - .35f * p.h..p.y0 + .6f * p.h
                val late = abs(s.f.tMs - a.tMs)
                // Último a ser visto com a bola na mão, mesmo que o voo só tenha sido notado lá no alto.
                Cand(s, p, c, min(d + late / 3000f - if (holds) .3f else 0f, if (holds && late < 1300) .4f + late / 3000f else 9f)) }.minByOrNull { it.cost } }
        log?.invoke("arco começa em %.0f,%.0f t=%d; candidatos %s".format(a.x, a.y, a.tMs, l.joinToString { "t%d custo %.2f caixa %.0f,%.0f h%.0f cam %.0f,%.0f".format(it.s.f.tMs, it.cost, it.p.cx - it.c.x, it.p.y0 - it.c.y, it.p.h, it.c.x, it.c.y) }))
        // Um jogador só em quadra: foi ele, mesmo que a bola não tenha sido vista na mão.
        val alone = near.all { s -> val m = s.players.maxOfOrNull { it.h } ?: 0f; s.players.count { it.h > .6f * m } <= 1 }
        val best = l.minByOrNull { it.cost }?.takeIf { it.cost < if (alone) 4f else .75f } ?: return cam(a.tMs)?.let { c -> Feet(a.x + c.x, 0f, Hoop(hx + c.x, hy + c.y, c.w), a.tMs, 0f, air ?: least) }
        // Placa, cadeira ou outra pessoa na frente escondem as pernas: vale a caixa mais comprida da mesma pessoa.
        val x = best.p.cx - best.c.x; val top = best.p.y0 - best.c.y
        val same = near.filter { it.f.tMs in best.s.f.tMs - 900..best.s.f.tMs + 500 }.flatMap { s -> val c = cam(s.f.tMs) ?: return@flatMap emptyList()
            s.players.filter { abs(it.cx - c.x - x) < .35f * max(it.h, best.p.h) && abs(it.y0 - c.y - top) < .45f * max(it.h, best.p.h) && it.h in .75f * best.p.h..3f * best.p.h }.map { Triple(it, c, s) } }
        val tall = same.map { it.first.h }.sorted().let { if (it.isEmpty()) best.p.h else it[it.size * 4 / 5] }
        // No salto o pé sai do chão: vale o ponto mais baixo em que ele esteve pouco antes.
        val feet = same.filter { it.first.h in .85f * tall..1.2f * tall && it.first.y1 < it.third.f.h - 3 && it.first.h > 1.7f * it.first.w }
        val (p, c, s) = feet.maxByOrNull { it.first.y1 - it.second.y } ?: run {
            // Pés fora da imagem: o corpo continua para baixo dela. A parte visível e a largura dizem o tamanho da pessoa.
            val b = same.filter { it.first.y1 >= it.third.f.h - 3 }.map { max(it.first.h * 1.08f, it.first.w * 2.3f) }.sorted()
            return Feet(best.p.cx, 0f, Hoop(hx + best.c.x, hy + best.c.y, best.c.w), best.s.f.tMs, if (b.isEmpty()) 0f else b[b.size / 2], air ?: if (b.isEmpty()) least else null) }
        return Feet(p.cx, p.y1 - .02f * p.h, Hoop(hx + c.x, hy + c.y, c.w), s.f.tMs, p.h, air)
    }

    private fun ArcPoint.toImage() = ArcPoint(x + camX, y + camY, tMs)

    // ---------------------------------------------------------------- rastreio

    private fun track(found: List<Blob>, t: Long) {
        val used = BooleanArray(found.size)
        for (tr in tracks.sortedByDescending { it.pts.size + if (it.fit != null) 100 else 0 }) {
            val dt = (t - tr.last.tMs) / 1000f
            val (px, py, gate) = predict(tr, t, dt)
            var bi = -1; var bc = Float.MAX_VALUE
            for ((i, b) in found.withIndex()) {
                if (used[i]) continue
                val d = hypot(b.x - px, b.y - py)
                if (d > gate) continue
                val color = hypot(b.u - tr.u, b.v - tr.v)
                if (color > 38f) continue
                val c = d / gate + 0.5f * abs(ln(b.size / tr.size)) + color / 60f
                if (c < bc) { bc = c; bi = i }
            }
            if (bi < 0) continue
            used[bi] = true
            val b = found[bi]
            tr.pts += ArcPoint(b.x, b.y, t)
            tr.size += 0.25f * (b.size - tr.size); tr.u += 0.25f * (b.u - tr.u); tr.v += 0.25f * (b.v - tr.v)
            flying(tr)
        }
        for ((i, b) in found.withIndex()) if (!used[i]) tracks += Track(nextId++).apply {
            pts += ArcPoint(b.x, b.y, t); size = b.size; u = b.u; v = b.v
        }
        if (guided) sweep(t)
        if (log != null && DIAG) log.invoke("$t manchas " + found.filter { abs(it.x - hx) < 9 * w && it.y < hy + 5 * w }.joinToString(" ") { "%.1f,%.1f(%.0f,%.0f/%.0f)".format((it.x - hx) / w, (it.y - hy) / w, it.size, it.u, it.v) })
        if (log != null && DIAG) for (tr in tracks) if (tr.pts.size >= 3 && tr.last.tMs == t) log.invoke("$t rastro ${tr.id} n=${tr.pts.size} em %.2f,%.2f tam %.1f fit=%s".format((tr.last.x - hx) / w, (tr.last.y - hy) / w, tr.size, tr.fit?.let { "g%.2f e%.2f topo%.1f".format(2 * it.a / gravity, it.error / w, (apex(it) - hy) / w) }))
        val dead = tracks.filter { t - it.last.tMs > if (it.pts.size < 3) max(70L, (2.2f * pace).toLong()) else if (coasting(it)) 1100 else max(260L, (3.5f * pace).toLong()) }
        flights += dead.filter { it.fit != null }
        flights.removeAll { t - it.last.tMs > 2500 }
        tracks.removeAll(dead.toSet())
        if (tracks.size > 60) tracks.sortedBy { it.pts.size }.take(tracks.size - 60).let { tracks.removeAll(it.toSet()) }
    }

    /**
     * Procura, em tudo que se mexeu no último segundo, uma curva que obedeça à gravidade. O rastro quadro a quadro se perde
     * quando a câmera está na mão ou faltam quadros; a curva inteira, não: dois pontos e a gravidade dizem onde todos os
     * outros têm de estar, e o fundo tremendo não cai certinho em cima dela.
     */
    private fun sweep(t: Long) {
        val l = seen.filter { t - it.first <= 1000 }; if (l.size < 5 || l.last().first != t) return
        fun ball(b: Blob) = b.size in .5f * ballPx..1.7f * ballPx && abs(b.x - hx) < 11f * w && b.y < hy + 7f * w
        val known = tracks.filter { it.fit != null && it.last.tMs == t }
        val tips = l.last().second.filter { b -> ball(b) && known.none { hypot(it.last.x - b.x, it.last.y - b.y) < .3f * w } }.sortedByDescending { it.size }.take(6)
        for (b in tips) {
            var best: List<Pair<Long, Blob>> = emptyList(); var cost = 0f
            for (gap in GAPS) { val (ta, back) = l.minBy { abs(t - it.first - gap.toLong()) }; val s = (t - ta) / 1000f; if (s < .2f) continue
                for (a in back) { if (!ball(a) || a.size / b.size !in .5f..2f || hypot(a.u - b.u, a.v - b.v) > 34f) continue
                    val vx = (b.x - a.x) / s; if (abs(vx) > 14f * w / .457f) continue
                    for (gr in PULLS) { val g = gr * gravity / 2; val vy = (b.y - a.y) / s + g * s // velocidade em t
                        if (abs(vy) > 15f * w / .457f) continue
                        val hits = ArrayList<Pair<Long, Blob>>(); var miss = 0; var all = 0; var err = 0f; var gone = t
                        for (i in l.indices.reversed()) { val (q, m) = l[i]; val d = (t - q) / 1000f; val px = b.x - vx * d; val py = b.y - vy * d + g * d * d
                            var near: Blob? = null; var nd = .3f * w
                            for (c in m) { val e = hypot(c.x - px, c.y - py); if (e < nd && c.size / b.size in .45f..2.2f && hypot(c.u - b.u, c.v - b.v) < 36f) { nd = e; near = c } }
                            // No alto do arco a bola quase para e o detector de movimento não a vê: ali a falta não conta contra.
                            if (near == null) { if (gone - q > max(300f, 3.2f * pace)) break; if (hypot(vx, vy - 2 * g * d) * max(pace, 60f) / 1000f > .7f * ballPx) miss++ } else { hits += q to near; err += nd / w; all += miss; miss = 0; gone = q } }
                        val v = hits.size - 1.2f * all - 1.5f * err; if (hits.size >= 5 && v > cost) { cost = v; best = hits } } } }
            val least = if (pace > 60f) 5 else 7; if (best.size !in least..999 || cost < .38f * best.size) continue
            val pts = best.reversed().map { (q, c) -> ArcPoint(c.x, c.y, q) }; if (t - pts.first().tMs < 300) continue
            val fit = Parabola.fit(pts) ?: continue; val moved = hypot(pts.last().x - pts.first().x, pts.maxOf { it.y } - pts.minOf { it.y })
            if (2 * fit.a / gravity !in .5f..1.9f || fit.error > .13f * w + .6f || moved < 1.1f * w) continue
            val sizes = best.map { it.second.size }.sorted(); if (sizes[sizes.size / 2] < .68f * ballPx) continue // número de placar piscando e rede balançando são pedaços menores que a bola
            tracks.removeAll { it.fit == null && it.last.tMs == t && hypot(it.last.x - b.x, it.last.y - b.y) < 1f }
            // O mesmo voo que outro rastro já conhecia e perdeu: continua sendo ele.
            val old = tracks.firstOrNull { o -> o.fit != null && o.last.tMs < t && o.last.tMs >= pts.first().tMs - 200 && hypot(o.last.x - fit.x(o.last.tMs), o.last.y - fit.y(o.last.tMs)) < .5f * w }
            val tr = old ?: Track(nextId++).also { tracks += it }
            if (old != null) { val z = old.last.tMs; tr.pts += pts.filter { it.tMs > z } } else tr.pts += pts
            tr.fit = fit; tr.size = sizes[sizes.size / 2]; tr.u = best.map { it.second.u }.average().toFloat(); tr.v = best.map { it.second.v }.average().toFloat()
            if (log != null && DIAG) log.invoke("$t curva achada: ${pts.size} pontos desde ${pts.first().tMs}")
            return
        }
    }

    /**
     * No topo do arco a bola quase para na imagem e o detector de movimento a perde.
     * Se a subida já definiu bem a parábola, o rastro continua vivo pela previsão.
     */
    private fun coasting(tr: Track): Boolean {
        val f = tr.fit ?: return false
        return tr.pts.size >= 7 && apex(f) < hy - 0.3f * w
    }

    private fun apex(f: Parabola) = if (f.a > 0f) f.y0 - f.vy * f.vy / (4 * f.a) else f.y0

    private fun predict(tr: Track, t: Long, dt: Float): Triple<Float, Float, Float> {
        tr.fit?.let { if (dt < 0.3f || coasting(tr)) return Triple(it.x(t), it.y(t), w * min(1.1f, 0.45f + 3f * dt)) }
        val p = tr.pts
        if (p.size < 2) return Triple(tr.last.x, tr.last.y, w / 0.457f * 13f * dt + 0.2f * w)
        val q = p[max(0, p.size - 3)]; val s = (tr.last.tMs - q.tMs) / 1000f
        val vx = (tr.last.x - q.x) / s; val vy = (tr.last.y - q.y) / s
        return Triple(tr.last.x + vx * dt, tr.last.y + vy * dt + 0.5f * gravity * dt * dt, 0.35f * w + 0.4f * hypot(vx, vy) * dt)
    }

    /** Atualiza [Track.fit] se os últimos pontos caem como um corpo solto no ar. */
    private fun flying(tr: Track) {
        val t = tr.last.tMs
        val recent = tr.pts.takeLastWhile { t - it.tMs <= 480 }
        if (recent.size < if (pace > 60f) 4 else 5) return
        val fit = Parabola.fit(recent) ?: return
        val g = 2 * fit.a / gravity
        val moved = hypot(recent.last().x - recent.first().x, recent.maxOf { it.y } - recent.minOf { it.y })
        val ok = g in 0.35f..2.6f && fit.error < 0.1f * w + 0.8f && moved > 0.9f * w
        if (ok) tr.fit = fit else if (recent.size >= 8) tr.fit = null
    }

    // ---------------------------------------------------------------- duas bolas ao mesmo tempo

    /** Este voo é da bola do meu lado? Quem vai para o aro vindo da esquerda é do jogador da esquerda. */
    private fun mine(tr: Track): Boolean { if (lane == 0) return true; val f = tr.fit ?: return false; val a = tr.pts.first(); val dx = (a.x - hx) / w
        // Rebote da outra bola: nasce em cima do aro logo depois de ela chegar lá.
        if (hypot(dx, (a.y - hy) / w) < 1.7f && rival?.let { it.attempt?.touched == true || a.tMs < it.quietUntil + 500 } == true) return false
        val from = if (abs(dx) > 1.2f) dx else if (abs(f.vx) > .5f * w) -f.vx else dx
        return from * lane > 0f }
    /** O caminho da minha bola quadro a quadro, também depois de bater no aro: é o que separa as duas quando elas se cruzam ali. */
    private val flow = ArrayDeque<ArcPoint>()
    /** Onde a minha bola está (ou deve estar) em [t]. */
    internal fun guess(t: Long): Pair<Float, Float>? { val k = flow.indexOfLast { it.tMs <= t }; if (k < 0) return null; val p = flow[k]; val dt = (t - p.tMs) / 1000f
        if (dt < .012f) return p.x to p.y; flow.getOrNull(k + 1)?.let { n -> val q = (t - p.tMs).toFloat() / (n.tMs - p.tMs); return p.x + q * (n.x - p.x) to p.y + q * (n.y - p.y) }
        attempt?.let { if (!it.touched) return it.fit.x(t) to it.fit.y(t) }; if (dt > .24f) return null
        val o = flow.getOrNull(k - 2) ?: flow.getOrNull(k - 1) ?: return p.x to p.y; val s = (p.tMs - o.tMs) / 1000f
        return p.x + (p.x - o.x) / s * dt to p.y + ((p.y - o.y) / s + gravity * s / 2) * dt + gravity * dt * dt / 2 }
    private fun follow(found: List<Blob>, t: Long) { if (lane == 0) return
        val tr = attempt?.track ?: tracks.filter { it.fit != null && it.last.tMs == t && it.pts.size >= 5 && mine(it) }.maxByOrNull { it.pts.size }
        val b = if (tr != null && tr.last.tMs == t && attempt?.touched != true) tr.last else guess(t)?.let { m -> val c = rival?.guess(t)
            found.filter { it.size in .45f * ballPx..1.9f * ballPx }.map { it to hypot(it.x - m.first, it.y - m.second) }.filter { (q, d) -> d < .75f * w && (c == null || d <= hypot(q.x - c.first, q.y - c.second)) }.minByOrNull { it.second }?.first?.let { ArcPoint(it.x, it.y, t) } }
        if (b != null) flow.addLast(b); while (flow.isNotEmpty() && t - flow.first().tMs > 1600) flow.removeFirst() }
    private fun taken(b: Blob, t: Long): Boolean { val c = rival?.guess(t) ?: return false; val m = guess(t); val d = hypot(b.x - c.first, b.y - c.second)
        return d < .8f * w && (m == null || d < hypot(b.x - m.first, b.y - m.second)) }
    /** Bola vista pelo modelo: a do meu lado, ou a que eu já vinha seguindo quando ela passa para o meio ou para o outro lado. */
    private fun own(p: Spot): Boolean { if (lane == 0) return true; val dx = (p.x - hx) / w * lane
        fun near(l: ArrayDeque<Spot>, max: Long): Float? { val o = l.lastOrNull { it.t < p.t } ?: return null; val dt = p.t - o.t; if (dt > max) return null
            val d = abs(p.x - o.x) / w; return if (d <= .6f + 9f * dt / 1000f) hypot(p.x - o.x, p.y - o.y) / w else null }
        val c = rival?.guess(p.t)?.let { hypot(p.x - it.first, p.y - it.second) / w }; val m = guess(p.t)?.let { hypot(p.x - it.first, p.y - it.second) / w }
        if (c != null && c < .9f && (m == null || c < m)) return false; if (m != null && m < .9f) return true
        val me = near(spots, 700); val other = rival?.let { near(it.spots, 500) }
        if (other != null && other < (me ?: 9f)) return false
        return if (dx > .8f) true else me != null && dx > -4f }

    // ---------------------------------------------------------------- arremesso

    private fun judge(found: List<Blob>, t: Long): Shot? {
        if (attempt == null && t >= quietUntil && tracker.locked) open(t)
        val at = attempt ?: return null
        adopt(at, t)
        val tr = at.track
        // Enquanto a bola não encosta no aro, a trajetória ainda pode ser refinada.
        if (!at.touched && tr.last.tMs == t) {
            if (tr.last !== at.arc.last()) at.arc += tr.last
            val fit = tr.fit
            if (fit != null && tr.last.y < hy - 0.25f * w) { at.fit = fit; crossing(at, t) }
        }
        if (t >= at.crossMs - 40 || hypot(tr.last.x - hx, tr.last.y - hy) < 0.8f * w) { at.touched = true; if (at.since < 0) at.since = t }
        if (!at.touched) {
            if (t > at.deadline) return finish(at, ShotResult.MISS, t)
            return null
        }
        // Seguida sem interrupção numa queda livre que passou por fora do aro e já está abaixo dele: não encostou em nada, errou.
        if (tr.last.tMs == t && at.below.isEmpty() && tr.pts.size >= 7 && (tr.last.y - hy) / w in .5f..3f && abs(tr.last.x - hx) > .95f * w && tr.fit.let { it != null && it.error < .12f * w && it.speedY(t) > 0f && abs(it.x(at.crossMs) - hx) > .8f * w }) {
            at.gone = true; log?.invoke("$t passou por fora do aro"); return finish(at, ShotResult.MISS, t) }
        // Uma bola só por quadro: a maior que pode ser ela. Um pedaço laranja pequeno dentro do aro, quando a bola de
        // verdade está ao lado, é a rede ou o próprio aro (a bola bateu e saiu).
        val ok = found.filter { b -> val dx = (b.x - hx) / w; val dy = (b.y - hy) / w
            abs(dx) <= 2.6f && dy in -2.6f..2.2f && !taken(b, t) && b.size in 0.45f * ballPx..1.9f * ballPx && hypot(b.u - tr.u, b.v - tr.v) <= 26f }
        val big = ok.maxOfOrNull { it.size } ?: 0f
        for (b in ok) {
            val dx = (b.x - hx) / w; val dy = (b.y - hy) / w
            if (b.size < 0.7f * big) continue
            // Só com a bola nítida e sozinha no quadro: com a rede balançando aparecem vários pedaços que confundem.
            if (abs(dx) < 1.5f && ok.count { it.size >= 0.7f * big } == 1 && b.size >= 0.75f * ballPx) { val u = at.up
                if (dy < 0f && dy > -1.5f) at.up = Triple(dx, dy, t)
                else if (u != null && at.crossDx == null && dy < 1.2f && t - u.third <= 120) { at.crossDx = u.first + (dx - u.first) * (-u.second / (dy - u.second)); log?.invoke("$t cruzou em dx=%.2f".format(at.crossDx)) } }
            // Já embaixo da altura do aro e bem para o lado, inteira: não entra mais.
            if (dy in 0.2f..1.6f && abs(dx) > 1.1f && b.size >= 0.8f * ballPx && at.below.isEmpty() && !at.gone) { at.gone = true; log?.invoke("$t saiu pelo lado") }
            log?.invoke("$t bola? dx=%.2f dy=%.2f tam=%.1f/%.1f laranja=%.2f".format(dx, dy, b.size, ballPx, b.orange))
            at.seen++
            if (abs(dx) < 1.2f && dy in -1.6f..-.1f && b.size >= .7f * ballPx) at.brim = t
            when {
                abs(dx) < 0.62f && dy in -1.1f..0.25f -> {
                    at.mouthMs = t; at.deadline = max(at.deadline, t + 800)
                    // Subiu de novo depois de bater no aro: o que foi visto embaixo não valia.
                    if (dy < -0.45f && at.below.isNotEmpty()) { at.below.clear(); at.make = 0; at.side = 0 }
                    // Um ponto por quadro, o mais perto do caminho da bola: a rede e a tabela balançando também se mexem.
                    val ex = at.fit.x(t); val ey = at.fit.y(t); fun off(x: Float, y: Float) = hypot(x - ex, y - ey)
                    val prev = at.above.lastOrNull()
                    if (prev == null || prev.tMs < t) at.above += ArcPoint(b.x, b.y, t)
                    else if (off(b.x, b.y) < off(prev.x, prev.y)) at.above[at.above.lastIndex] = ArcPoint(b.x, b.y, t)
                }
                dy > 0.25f && dy < 1.9f && abs(dx) < 0.62f || at.below.isNotEmpty() && dy > 0.25f && follows(at.below.last(), b, t) -> {
                    if (at.gone) continue
                    val entered = (at.mouthMs in (t - 450)..(t - 1)) || (t >= at.crossMs && abs(at.crossX - hx) < 0.5f * w) ||
                        abs(dx) < .45f && at.brim in t - 600..t - 1
                    // Da boca do aro até aqui a bola não anda a mais de 11 m/s: mais que isso é outra coisa se mexendo.
                    val from = at.above.lastOrNull()
                    if (at.below.isEmpty() && from != null && t - from.tMs in 1..200 && hypot(b.x - from.x, b.y - from.y) > .25f * w + 11f * w / .457f * (t - from.tMs) / 1000f) continue
                    if (entered) {
                        if (abs(dx) < 0.62f) at.make++ else if (dy < 1f) at.side++
                        at.below += ArcPoint(b.x, b.y, t)
                    }
                }
                dy < 1.2f && t > at.crossMs + 60 && abs(dx) > 0.95f -> {
                    at.out++
                    if (dy < 0f) at.deadline = max(at.deadline, t + 450)
                }
            }
        }
        if (at.gone && at.make == 0 && t > max(at.crossMs, at.mouthMs) + 250) return finish(at, ShotResult.MISS, t)
        if (at.make >= 1) {
            val depth = (at.below.maxOf { it.y } - hy) / w
            val since = t - at.below.first().tMs; val lost = t - at.below.last().tMs
            // Espera a bola passar da rede, sumir ou ficar presa nela: quanto mais pontos, mais claro o freio.
            if (depth > 1.35f || (since > 270 && at.make >= 2) || (at.make >= 2 && depth > 0.6f && lost > 130))
                return finish(at, if (throughNet(at)) ShotResult.MAKE else ShotResult.MISS, t)
        }
        // A rede e a tabela balançando não seguram o lance: a bola não fica no aro mais do que isto, e outra pode estar vindo.
        if (at.since >= 0) at.deadline = min(at.deadline, at.since + 2200)
        if (t > at.deadline && at.seen == 0 && t - tr.last.tMs > 1200) {
            attempt = null // a previsão dizia que chegaria ao aro, mas ninguém viu a bola lá
            return null
        }
        if (t > at.deadline) return finish(at, if (at.make >= 1 && at.out < 3 && throughNet(at)) ShotResult.MAKE else ShotResult.MISS, t)
        return null
    }

    /**
     * A bola sumiu (saiu por cima da imagem, passou na frente de algo claro) e reapareceu caindo:
     * segue a trajetória nova, que vale mais que a previsão feita na subida.
     */
    private fun adopt(at: Attempt, t: Long) {
        val old = at.track
        if (old.last.tMs == t || at.below.isNotEmpty()) return
        val o = tracks.filter { it !== old && it.last.tMs == t && it.pts.size >= (if (pace > 60f) 3 else 4) && it.pts.first().tMs > old.last.tMs && hypot(it.u - old.u, it.v - old.v) < 30f && rival?.guess(t)?.let { c -> hypot(it.last.x - c.first, it.last.y - c.second) < .5f * w } != true }
            .filter { n -> val a = n.pts.first(); val b = n.last; b.y > a.y + .4f * w && a.y < hy - .5f * w && b.y < hy + .2f * w }
            .minByOrNull { abs(it.last.x - hx) } ?: return
        val fit = o.fit ?: Parabola.fit(o.pts)?.takeIf { 2 * it.a / gravity in .35f..2.6f } ?: return
        val x0 = at.crossX; val c0 = at.crossMs; val keep = at.fit; val due = at.deadline
        at.fit = fit; at.deadline = 0
        val soon = crossing(at, t) && at.crossMs - t < 1500
        // Chegaria ao aro no passado, ou muito longe dele, e a chegada prevista antes já venceu: é outra coisa caindo.
        if (!soon || t > c0 + 300 && abs(at.crossX - hx) > 2.2f * w) { at.fit = keep; at.crossX = x0; at.crossMs = c0; at.deadline = due; return }
        if (abs(at.crossX - hx) > 2.2f * w) { at.crossX = x0; at.crossMs = c0 }
        at.deadline = max(at.crossMs, t) + 900; at.touched = false
        at.arc += o.pts; at.track = o
        log?.invoke("$t retomou a bola na descida: cruza x=%.2f em %d ms".format((at.crossX - hx) / w, at.crossMs - t))
    }

    /** Arco inteiro do lance: subida, descida e passagem pelo aro. */
    private fun path(at: Attempt): List<ArcPoint> {
        val end = at.arc.last().tMs
        return at.arc + (at.above + at.below).filter { it.tMs > end }.sortedBy { it.tMs }.fold(ArrayList()) { l, p ->
            // Depois do aro a bola só desce: volta para cima é a rede balançando.
            if (l.isEmpty() || p.tMs > l.last().tMs && (p.y > l.last().y - .25f * w)) l += p; l }
    }

    /** Completa o começo do arco com o que foi visto antes de o rastro ser reconhecido. */
    private fun rewind(arc: List<ArcPoint>, u: Float, v: Float): List<ArcPoint> {
        val out = ArrayDeque(arc)
        for ((t, l) in seen.reversed()) {
            val first = out.first(); if (t >= first.tMs) continue
            if (first.tMs - t > max(170f, 3.2f * pace)) break
            val near = out.take(7); if (near.size < 4) break
            val f = Parabola.fit(near) ?: break
            val use = if (2 * f.a / gravity in .4f..2.2f) f else break
            val px = use.x(t); val py = use.y(t)
            val b = l.filter { it.size in .45f * ballPx..1.9f * ballPx && hypot(it.u - u, it.v - v) < 30f }.minByOrNull { hypot(it.x - px, it.y - py) } ?: continue
            if (hypot(b.x - px, b.y - py) < .5f * w) out.addFirst(ArcPoint(b.x, b.y, t))
        }
        return out.toList()
    }

    private fun follows(a: ArcPoint, b: Blob, t: Long): Boolean {
        val dt = (t - a.tMs) / 1000f
        return dt < 0.12f && b.y > a.y && hypot(b.x - a.x, b.y - a.y) < 0.15f * w + 13f * w / 0.457f * 0.6f * dt
    }

    /** O que aconteceu com a bola abaixo do aro. Null = sem pontos para medir. */
    class Net(val lag: Float?, val accel: Float?, val drift: Float?, val off: Float, val depth: Float, val side: Int, val n: Int, /** Onde a bola cruzou a altura do aro, em larguras do centro. */ val cross: Float? = null, /** Onde a parábola do voo dizia que ia cruzar. */ val pred: Float? = null)

    private fun measure(at: Attempt): Net {
        val low = at.below.maxByOrNull { it.y }!!; val depth = (low.y - hy) / w
        val g = at.fit.a
        val p = at.above.filter { at.below.first().tMs - it.tMs in 1..260 && it.y < hy + 0.15f * w }.takeLast(4)
        var lag: Float? = null; var vAbove: Float? = null
        if (p.size >= 2 && p.last().y > p.first().y && at.below.first().tMs - p.last().tMs < 110) {
            val (y0, v, err) = line(p.map { (it.tMs - p.first().tMs) / 1000f }, p.map { q -> val s = (q.tMs - p.first().tMs) / 1000f; q.y - g * s * s })
            val use = if (err > 0.08f * w && p.size > 2) p.takeLast(2) else p
            val t0 = use.first().tMs
            val (yy, vv, _) = if (use === p) Triple(y0, v, 0f) else line(use.map { (it.tMs - t0) / 1000f }, use.map { q -> val s = (q.tMs - t0) / 1000f; q.y - g * s * s })
            val s = (low.tMs - t0) / 1000f
            lag = (yy + vv * s + g * s * s - low.y) / w
            vAbove = line(use.map { (it.tMs - t0) / 1000f }, use.map { it.x }).second / w
        }
        // Dentro da altura da rede: aceleração e movimento lateral.
        val inNet = (p.takeLast(1) + at.below).filter { (it.y - hy) / w in -0.05f..1.0f }
        val acc = if (inNet.size >= 4 && inNet.zipWithNext().all { (a, b) -> b.y > a.y }) Parabola.fit(inNet)?.let { it.a / g } else null
        val vBelow = if (inNet.size >= 3) line(inNet.map { (it.tMs - inNet.first().tMs) / 1000f }, inNet.map { it.x }).second / w else null
        val drift = vBelow?.let { b -> vAbove?.let { a -> if (abs(a) > 1.2f) b / a else null } }
        return Net(lag, acc, drift, abs(low.x - hx) / w, depth, at.side, at.below.size, at.crossDx, (at.crossX - hx) / w)
    }

    private fun line(t: List<Float>, v: List<Float>): Triple<Float, Float, Float> {
        val n = t.size; val mt = t.average().toFloat(); val mv = v.average().toFloat()
        var a = 0f; var b = 0f; for (i in 0 until n) { a += (t[i] - mt) * (v[i] - mv); b += (t[i] - mt) * (t[i] - mt) }
        val k = if (b < 1e-9f) 0f else a / b; val c = mv - k * mt
        return Triple(c, k, (0 until n).maxOf { abs(c + k * t[it] - v[it]) })
    }

    /**
     * A rede freia a bola, tira o movimento lateral e a puxa para o centro. Se ela desceu
     * acelerando como em queda livre, passou na frente ou atrás do aro sem entrar.
     */
    private fun throughNet(at: Attempt): Boolean {
        val m = measure(at)
        log?.invoke("REDE lag=${m.lag} acc=${m.accel} drift=${m.drift} off=${m.off} depth=${m.depth} side=${m.side} n=${m.n} cruza=${m.cross} prev=${m.pred}")
        return netVote(m) > 0f
    }

    /** Limites tirados de 400 arremessos simulados; positivo = entrou. */
    private fun netVote(m: Net): Float {
        if (m.side >= 2) return -1f
        // Não passou da altura da rede nesse tempo todo: ficou presa nela.
        if (m.depth < 1f) return 1f
        var v = 0f
        m.lag?.let { v += ((it - 0.3f) / 0.2f).coerceIn(-1.5f, 1.5f) }
        m.accel?.let { v += ((0.72f - it) / 0.3f).coerceIn(-1f, 1f) }
        m.drift?.let { v += ((0.65f - it) / 0.3f).coerceIn(-1f, 1f) }
        // Onde a bola cruzou a altura do aro (medido com ela inteira) ou, sem isso, onde a parábola do voo dizia que ia cruzar.
        val c = m.cross ?: m.pred
        c?.let { v += .5f * ((.35f - abs(it)) / .15f).coerceIn(-1f, 1f) }
        // Poucos quadros dentro da rede (câmera lenta) e nada medido: vale o cruzamento ou, por último, o ponto mais baixo visto.
        if (v == 0f) v = c?.let { .35f - abs(it) } ?: (0.45f - m.off)
        // A rede puxa a bola para o meio: caiu centrada pesa um pouco a favor.
        v += .25f * ((.4f - m.off) / .2f).coerceIn(-1f, 1f)
        return v
    }

    private fun open(t: Long) {
        for (tr in tracks) {
            val fit = tr.fit ?: continue; if (!mine(tr)) continue
            val seen = tr.last.tMs == t && tr.last.y < hy - 0.15f * w
            if (!seen && !(coasting(tr) && t - tr.last.tMs > 100 && fit.speedY(t) > 0f)) continue
            val at = Attempt(tr, fit, ArrayList(tr.pts))
            if (!crossing(at, t)) continue
            if (abs(at.crossX - hx) > 2.2f * w) continue
            if (at.crossMs - t > 330) continue
            // A bola pode ter saído por cima da imagem: junta a subida com a descida.
            val first = tr.pts.first()
            (flights + tracks.filter { it !== tr && coasting(it) }).filter { it.last.tMs < first.tMs && mine(it) && it.pts.first().tMs > counted /* o voo de um lance já contado não vira começo de outro */ }.maxByOrNull { it.last.tMs }?.let { up ->
                val f = up.fit!!
                if (abs(f.x(first.tMs) - first.x) < 2.5f * w && abs(f.y(first.tMs) - first.y) < 3.5f * w && up.last.y < hy + 2 * w) at.arc.addAll(0, up.pts)
            }
            log?.invoke("$t arremesso aberto: cruza x=%.2f em %d ms, pts=%d".format((at.crossX - hx) / w, at.crossMs - t, tr.pts.size))
            attempt = at
            return
        }
    }

    /** Calcula quando e onde a parábola atual passa pela altura do aro, descendo. */
    private fun crossing(at: Attempt, now: Long): Boolean {
        val f = at.fit
        val d = f.vy * f.vy - 4 * f.a * (f.y0 - hy)
        if (f.a <= 0f || d < 0f) return false
        val s = (-f.vy + sqrt(d)) / (2 * f.a)
        at.crossMs = f.t0 + (s * 1000).toLong(); at.crossX = f.x(at.crossMs)
        at.deadline = at.crossMs + 900
        return at.crossMs >= now - 60
    }

    private fun finish(at: Attempt, outcome: ShotResult, t: Long): Shot {
        attempt = null
        left = at.gone
        counted = t; clean = at.track.pts.let { p -> val g = Parabola.fit(p.filter { it.tMs <= at.crossMs + 60 }); p.size >= 8 && g != null && p.last().tMs - p.first().tMs >= 380 && g.error < .1f * w + .8f && 2 * g.a / gravity in .6f..1.6f }
        proof = at.arc.size >= 6 && (at.crossDx != null || at.gone || at.below.size >= 2 || at.above.size >= 3)
        // Cruzou a altura do aro, ou foi vista tão baixa que já estava entre os ferros.
        rim = (at.crossDx ?: at.up?.takeIf { it.second > -.25f }?.first)?.let { Triple(at.up!!.third, it, at.fit.speedY(at.crossMs) / w) }
        aimed = Triple(at.crossMs, (at.crossX - hx) / w, (at.track.last.y - hy) / w)
        // O centro da bola passou na altura do aro já em cima do ferro: a bola (meio aro de largura) bate e sai.
        val result = if (outcome == ShotResult.MAKE && (at.crossDx?.let { abs(it) > .45f } == true)) ShotResult.MISS else outcome
        quietUntil = t + 700
        val full = rewind(path(at), at.track.u, at.track.v)
        at.arc.clear(); at.arc += full
        tracks.clear(); flights.clear()
        // Para os números do arremesso, usa só o trecho em voo livre.
        val rise = at.arc.filter { it.tMs <= at.crossMs }
        val whole = Parabola.fit(rise)?.takeIf { it.error < 0.35f * w && 2 * it.a / gravity in 0.35f..2.6f }
        val release = whole?.angle(rise.first().tMs)?.takeIf { it > 5f }
        val peak = rise.minOfOrNull { it.y }?.let { y -> min(whole?.let { p -> p.y0 - p.vy * p.vy / (4 * p.a) } ?: y, y) }
        return withArc(Shot(result, at.arc.first().tMs, t, trace(at.arc, at.crossMs, result == ShotResult.MAKE), release,
            (-at.fit.angle(at.crossMs)).takeIf { it > 5f }, peak?.let { (hy - it) / w * 0.457f }, shooter(at.arc, at.crossMs), at.crossMs), at.arc, at.crossMs)
    }
    private companion object { val NONE = ByteArray(0); const val GAP = 48L; val DIAG = System.getenv("CHUA_RASTRO") != null; val GAPS = longArrayOf(260, 430, 620); val PULLS = floatArrayOf(.85f, 1.15f); const val TW = 32; const val TH = 32 }
}
