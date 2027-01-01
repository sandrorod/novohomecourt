package app.chua

import android.app.ActivityManager
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import app.chua.core.Check
import app.chua.core.Feet
import app.chua.core.Form
import app.chua.core.FormReader
import app.chua.core.Phase
import app.chua.core.Pt
import app.chua.core.Seen
import app.chua.core.Shot
import app.chua.core.Sight
import app.chua.core.Stance
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max

/** O jogador recortado de um quadro. (ox, oy) é o canto do recorte e [s] quanto vale um ponto dele, em pixels da imagem inteira, que mede [fw] por [fh]. */
class Snap(val t: Long, val w: Int, val h: Int, val nv: ByteArray, val ox: Float, val oy: Float, val s: Float, val fw: Int, val fh: Int) {
    fun jpeg(q: Int): ByteArray = ByteArrayOutputStream().also { YuvImage(nv, ImageFormat.NV21, w, h, null).compressToJpeg(Rect(0, 0, w, h), q, it) }.toByteArray()
}

/** Um quadro guardado do Raio-X: [t] em ms a partir da soltura e as juntas em pixels da própria foto. */
class XFrame(val t: Int, val w: Int, val h: Int, val p: Map<Int, Pt>) { /** As juntas para desenhar: só as que a imagem mostra. */ val seen by lazy { FormReader.visible(p) } }
/** O Raio-X guardado de um arremesso. */
class XShot(val id: Long, val session: Long, val began: Long, val right: Boolean, val score: Int, private val read: List<Check>, val photos: Map<Phase, XFrame>, val elbow: Map<Phase, Float>, val knee: Map<Phase, Float>, val frames: List<XFrame>,
    /** O instante mais alto do salto. */ val peak: Int? = null, /** Altura da pessoa, em cm. */ val tall: Int = 170, /** Para onde ficava a cesta, em graus a partir da câmera; nulo: não deu para saber. */ var basket: Float? = null,
    /** Só o movimento, sem cesta: de quem é. Nulo: arremesso de um treino do histórico. */ val owner: Long? = null) {
    /** As medidas. Quando só a direção de cada pé deu para ler, a diferença entre eles vem dela: a tabela não pode dizer que falta o que o desenho mostra. */
    val checks by lazy { read + listOfNotNull(aims?.takeIf { read.isNotEmpty() && read.none { it.id == "pes_direcao" } }?.let { FormReader.apartCheck(kotlin.math.abs(it.left - it.right)) }) }
    operator fun get(id: String) = checks.firstOrNull { it.id == id }
    /** As fotos para mostrar, do começo do movimento à queda. */
    val moments by lazy { FormReader.moments(frames.map { it.t }, frames.map { it.p.size >= 10 }, photos[Phase.SET]?.t, photos[Phase.FINISH]?.t) }
    /** Para que lado cada pé apontava na hora de subir, em relação à cesta. */ val aims by lazy { photos[Phase.RELEASE]?.let { z -> FormReader.aims(frames.map { Stance(it.t.toLong(), it.p) }, z.t.toLong(), basket) }?.let { a -> read.firstOrNull { it.id == "pes_direcao" }?.let { a.spread(it.value) } ?: a } }
    /** O joelho em cada quadro da câmera lenta. */ val bends by lazy { FormReader.knees(frames.map { Stance(it.t.toLong(), it.p) }, right) }
}

/** Onde os Raio-X ficam: só neste celular e fora da cópia de segurança do Android, porque são fotos da pessoa. */
object XRays {
    /** Muda quando um Raio-X é guardado ou apagado. */ var version by mutableIntStateOf(0)
    /** Arremessos ainda sendo medidos. */ var busy by mutableIntStateOf(0)
    private const val KEEP = 300; private const val MOVES = 60
    fun root(c: Context) = File(c.noBackupFilesDir, "raiox")
    fun dir(c: Context, id: Long) = File(root(c), "$id")
    fun photo(c: Context, id: Long, p: Phase) = File(dir(c, id), "f${p.ordinal}.jpg")
    fun move(c: Context, id: Long, i: Int) = File(dir(c, id), "m$i.jpg")
    /** Quem está medindo agora: o banco reaproveita o número de um arremesso apagado, e a medida antiga não pode cair no novo. */ @Volatile var forget: ((Long) -> Unit)? = null
    // ---- só o movimento: não é treino com acertos, então não entra no histórico nem nas estatísticas. Fica todo aqui.
    /** O número de um treino do banco é pequeno; o de uma análise só do movimento é a hora em que ela começou. */ fun free(session: Long) = session > 1_000_000_000_000L
    fun moves(c: Context, player: Long): List<Pair<Session, List<Pair<SavedShot, XShot?>>>> = root(c).list().orEmpty().mapNotNull { it.toLongOrNull() }.filter { free(it) }.sorted().mapNotNull { load(c, it) }.filter { it.owner == player }.groupBy { it.session }.map { (s, l) ->
        Session(s, player, "", s, 0, null, 0, l.size) to l.map { SavedShot(it.id, 0, false, null, null, null, null, emptyList()) to it } }.sortedByDescending { it.first.start }
    /** Apaga uma análise só do movimento. */
    fun erase(c: Context, session: Long) { for (id in root(c).list().orEmpty().mapNotNull { it.toLongOrNull() }) if (free(id) && id / 1000 == session) drop(c, id) }
    @Synchronized fun drop(c: Context, id: Long) { forget?.invoke(id); if (dir(c, id).deleteRecursively()) version++ }
    fun wipe(c: Context) { root(c).deleteRecursively(); version++ }

    private fun JSONObject.put(f: XFrame) = apply { put("t", f.t); put("w", f.w); put("h", f.h); put("p", JSONArray().also { a -> for ((k, v) in f.p) { a.put(k); a.put(Math.round(v.x * 10) / 10.0); a.put(Math.round(v.y * 10) / 10.0) } }) }
    private fun frame(o: JSONObject): XFrame { val a = o.getJSONArray("p"); return XFrame(o.getInt("t"), o.getInt("w"), o.getInt("h"), (0 until a.length() step 3).associate { a.getInt(it) to Pt(a.getDouble(it + 1).toFloat(), a.getDouble(it + 2).toFloat()) }) }

    /** Grava num lugar provisório e só então troca: um celular desligado no meio não deixa um Raio-X pela metade. Devolve se guardou; [gone] diz se o arremesso foi apagado enquanto media. */
    @Synchronized fun save(c: Context, x: XShot, photos: Map<Phase, ByteArray>, moves: List<ByteArray>, gone: () -> Boolean): Boolean {
        // Sobras de uma gravação interrompida (celular cheio ou desligado) são fotos da pessoa: não ficam.
        root(c).listFiles { f -> f.name.startsWith("novo_") }?.forEach { it.deleteRecursively() }; if (gone()) return true
        val tmp = File(root(c), "novo_${x.id}"); if (!tmp.mkdirs()) return false
        try { write(c, x, tmp, photos, moves) } catch (_: Exception) { return false } finally { tmp.deleteRecursively() }
        return dir(c, x.id).exists() }
    private fun write(c: Context, x: XShot, tmp: File, photos: Map<Phase, ByteArray>, moves: List<ByteArray>) {
        for ((p, b) in photos) File(tmp, "f${p.ordinal}.jpg").writeBytes(b); moves.forEachIndexed { i, b -> File(tmp, "m$i.jpg").writeBytes(b) }
        fun by(m: Map<Phase, Float>) = JSONObject().also { o -> for ((k, v) in m) o.put(k.name, v.toDouble()) }
        File(tmp, "d.json").writeText(JSONObject().apply { put("sessao", x.session); put("inicio", x.began); put("direita", x.right); put("nota", x.score); put("altura", x.tall); x.peak?.let { put("auge", it) }; x.basket?.let { put("cesta", it.toDouble()) }; x.owner?.let { put("dono", it) }; put("cotovelo", by(x.elbow)); put("joelho", by(x.knee))
            put("medidas", JSONArray().also { a -> for (k in x.checks) a.put(JSONObject().put("id", k.id).put("nome", k.name).put("v", k.value.toDouble()).put("un", k.unit).put("de", k.lo.toDouble()).put("ate", k.hi.toDouble()).put("vale", k.points.toDouble()).put("peso", k.weight).put("dica", k.tip ?: "")) })
            put("fotos", JSONObject().also { o -> for ((p, f) in x.photos) o.put(p.name, JSONObject().put(f)) }); put("quadros", JSONArray().also { a -> for (f in x.frames) a.put(JSONObject().put(f)) }) }.toString())
        val to = dir(c, x.id); to.deleteRecursively(); tmp.renameTo(to)
        // O celular não enche: a câmera lenta fica nos mais novos e as fotos, por mais tempo.
        val all = root(c).listFiles { f -> f.name.toLongOrNull() != null }.orEmpty().sortedByDescending { File(it, "d.json").lastModified() }
        for (d in all.drop(KEEP)) d.deleteRecursively(); for (d in all.drop(MOVES)) { val m = d.listFiles { f -> f.name.startsWith("m") }.orEmpty(); if (m.size <= 8) continue
            // Da câmera lenta antiga ficam só as fotos dos momentos.
            val stay = load(c, d.name.toLong())?.moments.orEmpty().filter { it.phase == null }.map { "m${it.frame}.jpg" }; m.forEach { if (it.name !in stay) it.delete() } }
    }
    fun load(c: Context, id: Long): XShot? = runCatching { val o = JSONObject(File(dir(c, id), "d.json").readText())
        fun by(k: String) = o.getJSONObject(k).let { j -> Phase.entries.filter { j.has(it.name) }.associateWith { j.getDouble(it.name).toFloat() } }
        val f = o.getJSONObject("fotos"); val q = o.getJSONArray("quadros"); val m = o.getJSONArray("medidas")
        val saved = (0 until m.length()).map { m.getJSONObject(it).let { k -> Check(k.getString("id"), if (k.getString("id") == "impulso") "Altura do salto" else k.getString("nome"), k.getDouble("v").toFloat(), k.getString("un"), k.getDouble("de").toFloat(), k.getDouble("ate").toFloat(), k.getDouble("vale").toFloat(), k.getInt("peso"), k.getString("dica").ifEmpty { null }) } }; val photos = Phase.entries.filter { f.has(it.name) }.associateWith { frame(f.getJSONObject(it.name)) }; val frames = (0 until q.length()).map { frame(q.getJSONObject(it)) }
        // Os guardados antes de a direção dos pés existir ganham a medida aqui, pelos pontos que já tinham. A nota deles não muda.
        val feet = if (saved.isEmpty() || saved.any { it.id == "pes_direcao" }) null else photos[Phase.RELEASE]?.let { z -> FormReader.feet(frames.map { Stance(it.t.toLong(), it.p) }, z.t.toLong()) }
        XShot(id, o.getLong("sessao"), o.getLong("inicio"), o.getBoolean("direita"), o.getInt("nota"), saved + listOfNotNull(feet),
            photos, by("cotovelo"), by("joelho"), frames, if (o.has("auge")) o.getInt("auge") else null, o.optInt("altura", 170), if (o.has("cesta")) o.getDouble("cesta").toFloat() else null, if (o.has("dono")) o.getLong("dono") else null) }.getOrNull()
    /** Os Raio-X de um treino, na ordem dos arremessos. O número do arremesso pode ser reaproveitado pelo banco: vale só se for do mesmo treino. */
    fun of(c: Context, s: Session, shots: List<SavedShot>): List<Pair<SavedShot, XShot?>> = shots.map { it to load(c, it.id)?.takeIf { x -> x.session == s.id && x.began == s.start }?.also { x ->
        // Guardado antes de a direção da cesta existir: se a bola subiu quase reta na imagem, a câmera estava atrás, na linha da cesta.
        if (x.basket == null && it.arc.size > 3 && it.arc.maxOf { p -> p.first } - it.arc.minOf { p -> p.first } < 1.5f && it.arc.first().second > 0f) x.basket = 0f } }
    fun any(c: Context) = root(c).list()?.any { it.toLongOrNull() != null } == true
}

/**
 * Raio-X do arremesso. Guarda os últimos segundos do jogador recortado da imagem inteira e, quando o motor decide um arremesso,
 * mede o corpo em cada quadro, escolhe as fotos e dá a nota. Tudo no celular: nenhuma imagem sai daqui.
 */
class XRay(private val ctx: Context, /** Vídeo da galeria: ninguém está esperando na quadra, então mede todos os quadros. */ private val film: Boolean, private val sight: () -> Sight?) {
    private val main = ctx.mainExecutor
    private val cap = if (ctx.getSystemService(ActivityManager::class.java).memoryClass < 192) 320 else 480
    private val ring = ArrayDeque<Snap>()
    /** Recorte em uso: centro, pés e altura do jogador, em fração da imagem. */ @Volatile private var aim: FloatArray? = null
    private var looked: Sight? = null
    /** Bola no ar: não troca de jogador, senão a foto seria de quem está no rebote. */ @Volatile var flying = false
    @Volatile private var closed = false

    /** Quem arremessa: de preferência com a bola na mão, depois quem já vinha sendo seguido, depois o maior na imagem. */
    private fun choose(s: Sight): Seen? { val l = s.players.filter { it.score > .35f && it.h > .06f * s.f.h }; if (l.isEmpty()) return null
        val a = aim; val big = l.maxOf { it.h }; val b = s.ball
        fun same(p: Seen) = a != null && abs(p.cx / s.f.w - a[0]) * s.f.w < .5f * p.h && abs(p.y1 / s.f.h - a[1]) * s.f.h < .4f * p.h
        if (flying && a != null) return l.filter(::same).maxByOrNull { it.h }
        return l.maxByOrNull { p -> val has = b != null && b.cx in p.x0 - .4f * p.w..p.x1 + .4f * p.w && (b.y0 + b.y1) / 2 in p.y0 - .3f * p.h..p.y1; p.h / big + (if (has) 2f else 0f) + if (same(p)) 1f else 0f } }

    /** O recorte só anda quando precisa: parado, as fotos da câmera lenta não tremem. */
    private fun off(a: FloatArray, n: FloatArray, fw: Int, fh: Int) = abs(n[0] - a[0]) * fw > .16f * a[2] * fh || abs(n[1] - a[1]) > .12f * a[2] || n[2] / a[2] !in .72f..1.25f
    /** O corpo medido ao vivo é mais novo que a última olhada na cena: o recorte acompanha quem anda. */
    private fun chase(m: Map<Int, Pt>, s: Snap) { val a = aim ?: return; val l = m.filterKeys { it <= 10 || it in 23..32 }.values; val feet = listOfNotNull(m[27], m[28], m[31], m[32]); if (feet.isEmpty() || m[0] == null || m[23] == null) return
        val y1 = feet.maxOf { it.y }; val h = (y1 - l.minOf { it.y }) * 1.12f; val n = floatArrayOf(m[23]!!.x / s.fw, y1 / s.fh, h / s.fh); if (n[2] / a[2] in .6f..1.6f && off(a, floatArrayOf(n[0], n[1], a[2]), s.fw, s.fh)) aim = floatArrayOf(n[0], n[1], a[2]) }
    /** Um quadro da câmera ou do vídeo, ainda no tamanho original. Precisa ser rápido: roda junto da cópia da imagem. */
    fun raw(planes: List<FrameMaker.Plane>, crop: Rect, rot: Int, t: Long) { if (closed) return
        val turn = rot == 90 || rot == 270; val fw = if (turn) crop.height() else crop.width(); val fh = if (turn) crop.width() else crop.height()
        val s = sight(); if (s != null && s !== looked) { looked = s; choose(s)?.let { p -> val n = floatArrayOf(p.cx / s.f.w, p.y1 / s.f.h, p.h / s.f.h); val a = aim
            if (a == null || off(a, n, fw, fh)) aim = n } }
        val a = aim ?: return; val ph = a[2] * fh; val half = .72f * ph
        val x0 = (a[0] * fw - half).toInt().coerceIn(0, fw - 2); val x1 = (a[0] * fw + half).toInt().coerceIn(x0 + 2, fw); val y0 = (a[1] * fh - 1.42f * ph).toInt().coerceIn(0, fh - 2); val y1 = (a[1] * fh + .14f * ph).toInt().coerceIn(y0 + 2, fh)
        if (x1 - x0 < 48 || y1 - y0 < 64) return; full = fw
        // Do recorte em pé para a imagem como o sensor a entrega.
        val cw = crop.width(); val ch = crop.height()
        val r = when (rot) { 90 -> Rect(y0, ch - x1, y1, ch - x0); 180 -> Rect(cw - x1, ch - y1, cw - x0, ch - y0); 270 -> Rect(cw - y1, x0, cw - y0, x1); else -> Rect(x0, y0, x1, y1) }
        r.offset(crop.left, crop.top)
        val f = FrameMaker.from(planes, r, rot, t, cap); val step = max(1, (max(r.width() and 1.inv(), r.height() and 1.inv()) + cap - 1) / cap)
        val snap = Snap(t, f.w - f.w % 4, f.h - f.h % 4, f.toNv21(4), x0.toFloat(), y0.toFloat(), step.toFloat(), fw, fh)
        synchronized(ring) { ring.addLast(snap); while (ring.size > 170 || ring.first().t < t - 5200 || ring.first().t > t) ring.removeFirst() }
        follow(snap)
        // Vídeo da galeria: ninguém espera na quadra, então o corpo é lido a cada ~65 ms do vídeo, sem buracos no desenho.
        if (film && (show || pose != null) && t - walked >= 60) { walked = t; val stop = SystemClock.elapsedRealtime() + 700; while (liveBusy.get() && !closed && SystemClock.elapsedRealtime() < stop) Thread.sleep(3) }
    }
    private var walked = -999L
    /** Só o movimento: recebe cada corpo lido, em pixels da imagem inteira. */ var pose: ((Stance) -> Unit)? = null
    /** Largura da imagem inteira. */ @Volatile var full = 0; private set
    /** Espera a leitura em andamento. */ fun settle(ms: Long) { val end = SystemClock.elapsedRealtime() + ms; while (liveBusy.get() && !closed && SystemClock.elapsedRealtime() < end) Thread.sleep(5) }
    /** Ainda há arremesso sendo medido. */ val measures get() = waiting.get() > 0

    // ---- corpo ao vivo, para desenhar por cima da imagem
    private val live = lazy { PoseDetection.getClient(PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build()) }
    private val liveBusy = AtomicBoolean(false); private val bodies = ArrayDeque<Body>()
    /** Muda a cada corpo novo, para a tela se redesenhar. */ var beat by mutableIntStateOf(0); private set
    private fun joints(r: Pose, s: Snap, min: Float) = r.allPoseLandmarks.filter { it.inFrameLikelihood > min && it.position.x in -.03f * s.w..1.03f * s.w && it.position.y in -.03f * s.h..1.03f * s.h }.associate { it.landmarkType to Pt(s.ox + it.position.x * s.s, s.oy + it.position.y * s.s) }
    private fun image(s: Snap) = InputImage.fromByteArray(s.nv, s.w, s.h, 0, InputImage.IMAGE_FORMAT_NV21)
    /** Quanto um corpo demora neste celular. Num aparelho lento, desenhar o corpo não pode roubar o tempo de quem conta as cestas: descansa mais do que trabalha. */
    @Volatile private var cost = 0f; @Volatile private var free = 0L; @Volatile private var reads = 0; /** A segunda leitura, já com o modelo carregado. */ @Volatile private var firstMs = 0L
    /** As primeiras leituras carregam o modelo e não dizem nada do celular; depois, um engasgo sozinho pesa pouco. */
    private fun spent(ms: Long) { if (reads == 1) firstMs = ms; if (++reads <= 2) return; cost = if (cost == 0f) minOf(ms.toFloat(), 400f) else cost * .75f + minOf(ms.toFloat(), cost * 2f + 20f) * .25f }
    private val slow get() = cost > 90f
    /** A pessoa quer ver o corpo marcado na câmera. */ @Volatile var show = true
    /** De frente, estima a dobra do joelho. Falso sem a cesta: ver [FormReader.read]. */ @Volatile var front = true
        set(v) { field = v; if (!v) synchronized(bodies) { bodies.clear() } }
    private fun follow(s: Snap) { val t0 = SystemClock.elapsedRealtime(); if ((!film && t0 < free) || (!film && !show && (cost > 120f || (cost == 0f && reads > 0 && firstMs > 400L))) || (!film && cost > 250f && (flying || measuring)) || !liveBusy.compareAndSet(false, true)) return
        try { live.value.process(image(s)).addOnSuccessListener { r -> val m = joints(r, s, .5f); if (BuildConfig.TEST && !film) android.util.Log.d("Chua", "ao vivo ${s.w}x${s.h} juntas ${m.size} em ${SystemClock.elapsedRealtime() - t0} ms, custo ${cost.toInt()}"); if (!closed && m.size >= 12 && FormReader.whole(m)) { pose?.invoke(Stance(s.t, m)); if (!flying && (synchronized(ring) { ring.lastOrNull()?.t } ?: s.t) - s.t < 350 /* leitura velha levaria o recorte para onde a pessoa já não está */) chase(m, s); synchronized(bodies) { if (show) { bodies.addLast(Body(soft(m.mapValues { it.value.x / s.fw to it.value.y / s.fh }, s), m.keys, s.t, false)); while (bodies.size > 260 || bodies.first().tMs < s.t - 7000) bodies.removeFirst() } }; if (show) beat++ } }
                .addOnCompleteListener { val now = SystemClock.elapsedRealtime(); spent(now - t0); free = now + if (cost < 45f) 0L else (cost * if (cost > 250f) 2.5f else if (flying || measuring) 1.2f else .35f).toLong().coerceAtMost(2500L).coerceAtLeast(if (show) 0L else 200L /* só para o recorte seguir o jogador */); liveBusy.set(false) } } catch (_: Throwable) { liveBusy.set(false) } }
    /** Na câmera: parado, tira o tremor das juntas; em movimento rápido, acompanha na hora. */
    private fun soft(m: Map<Int, Pair<Float, Float>>, s: Snap): Map<Int, Pair<Float, Float>> { val b = bodies.lastOrNull()?.takeIf { !film && s.t - it.tMs in 1..450 } ?: return m; val tall = (aim?.get(2) ?: return m).coerceAtLeast(.05f)
        return m.mapValues { (k, v) -> val o = b[k] ?: return@mapValues v; val d = kotlin.math.hypot((v.first - o.first) * s.fw / s.fh, v.second - o.second) / tall; val q = (.4f + d * 14f).coerceAtMost(1f); o.first + (v.first - o.first) * q to o.second + (v.second - o.second) * q } }
    /** O corpo no instante [t] do vídeo ou, sem ele, o mais novo da câmera. Entre dois quadros medidos, o meio do caminho. */
    fun body(t: Long?): Body? = synchronized(bodies) { val z = bodies.lastOrNull() ?: return null
        if (t == null) { val n = synchronized(ring) { ring.lastOrNull()?.t } ?: return z; val age = n - z.tMs; if (age > (cost * 3f + 400).coerceIn(500f, if (flying) 900f else 4500f)) return null
            // A leitura chega um pouco depois da imagem: adianta o corpo pelo caminho que ele vinha fazendo, para o desenho não ficar para trás.
            val y = bodies.getOrNull(bodies.size - 2)?.takeIf { z.tMs - it.tMs in 15..450 } ?: return z; val q = (minOf(age, 150L) * .7f / (z.tMs - y.tMs)).coerceIn(0f, .9f); if (q < .05f) return z
            val m = (0..32).mapNotNull { k -> val a = y[k]; val b = z[k] ?: return@mapNotNull null; k to if (a == null) b else (b.first + (b.first - a.first) * q to b.second + (b.second - a.second) * q) }.toMap(); return Body(m, m.keys, n, false) }
        val b = bodies.firstOrNull { it.tMs >= t }; val a = bodies.lastOrNull { it.tMs <= t }
        // Num corte do vídeo a pessoa aparece em outro lugar: o meio do caminho entre as duas cenas não é corpo nenhum.
        fun hip(z: Body) = z[23] ?: z[24]
        val far = a != null && b != null && a !== b && hip(a)?.let { p -> hip(b)?.let { q -> kotlin.math.hypot(p.first - q.first, p.second - q.second) > .06f + (b.tMs - a.tMs) / 1500f } } == true
        if (a == null || b == null || a === b || far || b.tMs - a.tMs > 420) return listOfNotNull(a, b).minByOrNull { abs(it.tMs - t) }?.takeIf { abs(it.tMs - t) < if (far) 45 else 160 }
        val q = (t - a.tMs).toFloat() / (b.tMs - a.tMs); val m = (0..32).mapNotNull { k -> val x = a[k]; val y = b[k]; if (x == null || y == null) null else k to (x.first + (y.first - x.first) * q to x.second + (y.second - x.second) * q) }.toMap(); Body(m, m.keys, t, false) }

    // ---- a medida de cada arremesso
    private class Job(val height: Int, val basket: Float?) { var id: Long? = null; var owner: Long? = null; var session = 0L; var began = 0L; var out: Triple<Form, List<Pair<Snap, Stance>>, Map<Phase, Snap>>? = null; var done = false; var dead = false; /** Apagado pela pessoa. */ @Volatile var gone = false }
    @Volatile private var measuring = false
    /** De que braço cada pessoa vem arremessando neste treino. */ private val arms = HashMap<Int, ArrayList<Float>>()
    private val worker = Executors.newSingleThreadExecutor { Thread(it).apply { priority = 4 } }
    /** O modelo grande, quadro a quadro. Num celular com pouca memória, o comum. */ private val still = lazy { if (cap > 320) PoseDetection.getClient(AccuratePoseDetectorOptions.Builder().setDetectorMode(AccuratePoseDetectorOptions.SINGLE_IMAGE_MODE).build()) else PoseDetection.getClient(PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE).build()) }
    private val jobs = java.util.IdentityHashMap<Shot, Job>()
    /** Medidas na fila. Cada uma segura as imagens do arremesso, então a fila é curta. */ private val waiting = java.util.concurrent.atomic.AtomicInteger()
    private val bound = java.util.concurrent.ConcurrentHashMap<Long, Job>(); private val forget: (Long) -> Unit = { id -> bound.remove(id)?.gone = true; main.execute { if (bound[id] == null) results.remove(id) } }
    init { XRays.forget = forget
        // Carrega os modelos enquanto a pessoa ainda procura o aro: o corpo já aparece no primeiro segundo do treino.
        worker.execute { val blank = InputImage.fromByteArray(ByteArray(128 * 128 * 3 / 2) { 127 }, 128, 128, 0, InputImage.IMAGE_FORMAT_NV21); for (c in if (!film) listOf(live, still) else listOf(still)) if (!closed) runCatching { Tasks.await(c.value.process(blank), 40, TimeUnit.SECONDS) } } }
    /** O celular não teve espaço para guardar as fotos. */ var noRoom by mutableStateOf(false); private set
    /** Resultado de cada arremesso deste treino; nulo = o corpo não apareceu bem. */ val results = mutableStateMapOf<Long, XShot?>()

    /** Um arremesso foi decidido: separa os quadros dele, antes que saiam da memória, e começa a medir. [fw]: largura do quadro em que o motor viu os pés. */
    fun take(s: Shot, height: Int, fw: Int, /** Para onde fica a cesta (Placer.aim). */ basket: Float? = null) { if (closed) return
        // No vídeo, a leitura espera a fila andar; na câmera, com a fila cheia, este arremesso fica sem medida.
        if (film) { val stop = SystemClock.elapsedRealtime() + 30_000; while (!closed && waiting.get() >= 3 && SystemClock.elapsedRealtime() < stop) Thread.sleep(25) }
        val leave = minOf(s.startMs, s.arc.firstOrNull()?.tMs ?: s.startMs); val span = leave - 1350..leave + 1300
        val job = Job(height, basket); synchronized(jobs) { jobs[s] = job }; if (waiting.get() >= 3) { job.done = true; return }; val first = synchronized(ring) { ring.filter { it.t in span } }; waiting.incrementAndGet(); main.execute { XRays.busy++ }
        fun over() { waiting.decrementAndGet(); main.execute { XRays.busy = (XRays.busy - 1).coerceAtLeast(0) } }
        try { worker.execute { try {
            // O braço no alto depois da soltura ainda pode estar chegando da câmera.
            val end = SystemClock.elapsedRealtime() + 900; while (!closed && SystemClock.elapsedRealtime() < end && (synchronized(ring) { ring.lastOrNull()?.t } ?: 0L) < span.last) Thread.sleep(25)
            val got = first + synchronized(ring) { ring.filter { it.t in span && it.t > (first.lastOrNull()?.t ?: -1L) } }
            // Perto da soltura, quadro a quadro; no resto, um sim e um não.
            var last = -999L; val pick = got.filter { q -> (q.t - last >= (if (slow && !film) 95 else if (q.t in leave - 350..leave + 450) 25 else 58)).also { if (it) last = q.t } }
            val t0 = SystemClock.elapsedRealtime()
            measuring = true
            val seen = pick.mapNotNull { q -> var n = 0; while (slow && flying && !closed && n++ < 60) Thread.sleep(25) // a bola no ar vem primeiro
                val r = runCatching { Tasks.await(still.value.process(image(q)), 4, TimeUnit.SECONDS) }.onFailure { if (BuildConfig.TEST) android.util.Log.d("Chua", "raio-x falha ${q.w}x${q.h} ${generateSequence(it) { e -> e.cause }.last()}") }.getOrNull() ?: return@mapNotNull null; val m = joints(r, q, .45f); if (BuildConfig.TEST) android.util.Log.d("Chua", "raio-x ${q.t} ${q.w}x${q.h} juntas ${r.allPoseLandmarks.size} boas ${m.size} em ${SystemClock.elapsedRealtime() - t0}"); if (m.size < 10) null else q to Stance(q.t, m) }
            if (BuildConfig.TEST) { val good = FormReader.sane(seen.map { it.second }, leave); android.util.Log.d("Chua", "raio-x leitura: ${seen.size} corpos, ${good.size} bons, de ${good.firstOrNull()?.tMs?.minus(leave)} a ${good.lastOrNull()?.tMs?.minus(leave)}, quadris ${good.mapNotNull { it.mid(23, 24)?.x?.toInt() }.let { "${it.minOrNull()}..${it.maxOrNull()}" }}, pés do motor ${s.from?.x?.toInt()} de $fw") }
            // Os pontos de cada quadro, para refinar a leitura no computador (BodyBench).
            if (BuildConfig.TEST) for ((_, z) in seen) android.util.Log.d("Corpo", "$leave ${z.tMs} " + z.p.entries.joinToString(" ") { "${it.key} ${it.value.x.toInt()} ${it.value.y.toInt()}" })
            val form = FormReader.read(seen.map { it.second }, leave, height, FormReader.habit(arms[s.who].orEmpty()), front)?.takeIf { mine(it, s.from, fw, got.firstOrNull()?.fw ?: fw) }?.also { arms.getOrPut(s.who) { ArrayList() } += it.lean }
            if (BuildConfig.TEST) android.util.Log.d("Chua", "raio-x ${pick.size} quadros, ${seen.size} corpos em ${SystemClock.elapsedRealtime() - t0} ms, soltura ${form?.at?.get(Phase.RELEASE)?.tMs?.minus(leave)} nota ${form?.score} cesta ${basket?.toInt()} pés ${FormReader.aims(seen.map { it.second }, form?.at?.get(Phase.RELEASE)?.tMs ?: leave, basket)?.let { "${it.left.toInt()}/${it.right.toInt()} ${it.way}" }} " + form?.checks?.joinToString { "${it.id}=${it.text}" })
            if (form != null) { val calm = FormReader.calm(seen.map { it.second }); val ok = FormReader.sane(seen.map { it.second }, leave).mapTo(HashSet()) { it.tMs }
                // Leitura absurda (um corpo minúsculo na tabela, por exemplo): na câmera lenta fica só a foto.
                job.out = Triple(form, seen.mapIndexed { i, q -> q.first to if (q.first.t in ok) calm[i] else Stance(q.first.t, emptyMap()) }.map { (q, z) -> q to (form.at.values.firstOrNull { it.tMs == z.tMs } ?: z) }, form.at.mapValues { (_, z) -> got.minBy { abs(it.t - z.tMs) } }) }
        } catch (t: Throwable) { if (BuildConfig.TEST) android.util.Log.e("Chua", "raio-x", t) } finally { measuring = false; job.done = true; keep(job); over() } } } catch (_: java.util.concurrent.RejectedExecutionException) { job.done = true; over() } }
    /** O corpo medido é o de quem o motor viu arremessar? Com mais gente na quadra, na dúvida não inventa. */
    private fun mine(f: Form, from: Feet?, fw: Int, full: Int): Boolean { if (from == null || from.h <= 0f || fw <= 0) return true; val feet = f.at[Phase.RELEASE]?.let { it.mid(27, 28) ?: it.mid(23, 24) } ?: return true; val k = full.toFloat() / fw; return abs(feet.x - from.x * k) < .7f * from.h * k }

    /** O arremesso entrou no placar com o número [id]. */
    fun bind(s: Shot, id: Long, session: Long, began: Long, /** Só o movimento: de quem é. */ owner: Long? = null) { val j = synchronized(jobs) { jobs.remove(s) } ?: return; synchronized(j) { j.owner = owner; j.session = session; j.began = began; j.id = id }; bound[id] = j; runCatching { worker.execute { keep(j) } } }
    private fun keep(j: Job) { val id = synchronized(j) { if (!j.done || j.dead) return; val i = j.id ?: return; j.dead = true; i }
        val o = j.out; j.out = null; if (o == null) { main.execute { if (!j.gone) results[id] = null }; return }; val (form, seen, shots) = o; val zero = form.at.getValue(Phase.RELEASE).tMs
        fun f(s: Snap, z: Stance) = XFrame((z.tMs - zero).toInt(), s.w, s.h, z.p.mapValues { Pt((it.value.x - s.ox) / s.s, (it.value.y - s.oy) / s.s) })
        val x = XShot(id, j.session, j.began, form.right, form.score, form.checks, form.at.mapValues { (p, z) -> f(shots.getValue(p), z) }, form.elbow, form.knee, seen.map { (s, z) -> f(s, z) }, form.peak?.let { (it - zero).toInt() }, j.height, j.basket, j.owner)
        val ok = runCatching { XRays.save(ctx, x, shots.mapValues { it.value.jpeg(88) }, seen.map { it.first.jpeg(74) }) { j.gone } }.getOrDefault(false)
        main.execute { if (!j.gone) { noRoom = !ok; results[id] = if (ok) x else null }; XRays.version++ } }

    /** Sai da câmera, mas termina de medir o que já foi arremessado. */
    fun close() { closed = true; synchronized(bodies) { bodies.clear() }; if (live.isInitialized()) live.value.close(); worker.execute { if (still.isInitialized()) still.value.close(); synchronized(ring) { ring.clear() }; if (XRays.forget === forget) XRays.forget = null }; worker.shutdown() }

    // ---- no vídeo gravado
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }; private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    /** O corpo e os ângulos por cima do quadro do vídeo que está sendo gravado. */
    fun paint(c: android.graphics.Canvas, w: Int, h: Int, t: Long) { if (!show) return; val b = body(t) ?: return; fun at(k: Int) = b[k]?.let { it.first * w to it.second * h }
        val a = at(12) ?: at(11) ?: return; val z = at(24) ?: at(23) ?: return; val torso = kotlin.math.hypot(a.first - z.first, a.second - z.second); if (torso < 6) return
        pen.color = android.graphics.Color.WHITE; pen.strokeWidth = (torso * .05f).coerceIn(1.5f, 6f); for ((p, q) in b.bones) c.drawLine(p.first * w, p.second * h, q.first * w, q.second * h, pen)
        val right = (at(16)?.second ?: 9e9f) <= (at(15)?.second ?: 9e9f); if (!FormReader.raised((0..32).mapNotNull { k -> at(k)?.let { k to Pt(it.first, it.second) } }.toMap(), right)) return; val front = FormReader.facing((0..32).mapNotNull { k -> at(k)?.let { k to Pt(it.first, it.second) } }.toMap()) /* de costas, a imagem não mostra a dobra do joelho */; ink.textSize = (torso * .3f).coerceIn(9f, 34f)
        for ((i, j, k) in listOfNotNull(if (right) Triple(12, 14, 16) else Triple(11, 13, 15), (if (right) Triple(24, 26, 28) else Triple(23, 25, 27)).takeIf { !front })) { val p = at(i); val q = at(j); val r = at(k); if (p == null || q == null || r == null) continue
            val deg = FormReader.angle(Pt(p.first, p.second), Pt(q.first, q.second), Pt(r.first, r.second))?.takeIf { it >= FormReader.LEAST } ?: continue; val s = "%.0f°".format(deg); val x = q.first + torso * .55f
            ink.style = Paint.Style.STROKE; ink.strokeWidth = ink.textSize * .16f; ink.color = android.graphics.Color.BLACK; c.drawText(s, x, q.second, ink); ink.style = Paint.Style.FILL; ink.color = 0xFF3DD68C.toInt(); c.drawText(s, x, q.second, ink) } }
}
