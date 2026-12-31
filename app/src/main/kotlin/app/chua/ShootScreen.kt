package app.chua

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import app.chua.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot

enum class Stage { SETUP, MARK, COUNT, LIVE }

/** Placar de um treino de arremesso. Grava cada arremesso na hora. */
class ShootGame(val drill: Drill, private val players: List<Player>, private val store: Store, private val coach: Coach, /** Jogador do aparelho: é dele o resultado que abre no fim. */ private val mine: Int = 0) {
    // O jogador do aparelho primeiro: se o desafio faz parte de um treino dele, é na sessão dele que isso fica anotado.
    private val ids = LongArray(players.size).also { store.forgetGuests(); for (i in players.indices.sortedByDescending { it == mine }) it[i] = store.startSession(players[i].id, drill.id) }
    data class Entry(val shot: SavedShot, val session: Long, val who: Int, /** Lugar escolhido por quem treina ou pela sequência do treino: o reconhecimento não troca. */ val fixed: Boolean,
        /** 1 contra 1: distância de quem marcava, em metros. */ val gap: Float? = null, /** Quem joga corrigiu quanto a cesta valia. */ val two: Boolean? = null) {
        /** De fora do arco vale 2. Sem saber o lugar, vale 1. */ val far get() = two ?: (shot.x != null && shot.y != null && Spot.at(Pt(shot.x, shot.y)).points == 3)
        val worth get() = if (!shot.made) 0 else if (far) 2 else 1
        val open get() = gap?.let { it >= Versus.OPEN } }
    /** Pontos do 1 contra 1. */ fun pts(i: Int) = of(i).sumOf { it.worth }
    /** Livre e marcado de um jogador: cestas e arremessos. */ fun guarded(i: Int, open: Boolean) = of(i).filter { it.open == open }.let { l -> l.count { it.shot.made } to l.size }
    var shots by mutableStateOf(listOf<Entry>()); private set
    var spot by mutableStateOf(drill.route.firstOrNull()); private set
    var finished by mutableStateOf(false); private set
    private val start = SystemClock.elapsedRealtime()
    val made get() = shots.count { it.shot.made }
    /** Pontos do Desafio de 3 pontos. */ val points get() = Contest.score(shots.map { it.shot.made })
    val missed get() = shots.size - made
    val run get() = if (drill.both) maxOf(run(0), run(1)) else shots.takeLastWhile { it.shot.made }.size
    /** Cestas seguidas de um dos jogadores. */ fun run(i: Int) = of(i).takeLastWhile { it.shot.made }.size
    val turn get() = if (players.size > 1) shots.size % players.size else 0
    val firstSession get() = ids[mine]; val me get() = mine
    fun sessionOf(shot: Long) = shots.firstOrNull { it.shot.id == shot }?.session ?: firstSession
    fun of(i: Int) = shots.filter { it.who == i }
    /** Acabou e não recebe mais arremessos. No 1 contra 1 corrigido para menos de 11, ainda dá para lançar o que faltou. */
    val closed get() = finished && !(drill.versus && drill.target != null && maxOf(pts(0), pts(1)) < drill.target)
    fun name(i: Int) = players[i].name
    val seconds get() = ((SystemClock.elapsedRealtime() - start) / 1000).toInt()

    fun pick(s: Spot?) { spot = s }
    fun add(made: Boolean, auto: Shot? = null, arc: List<Pair<Float, Float>> = emptyList(), by: Int = -1, /** Lugar já conhecido: no 1 contra 1 a cesta que decide pode valer 2. */ at: Pt? = null): Long? {
        if (closed) return null
        if (shots.isEmpty()) store.spend(drill.id) // o plano grátis gasta a vez aqui, não no fim
        val who = if (by >= 0) by else turn; val ok = store.sideView
        var s = SavedShot(0, seconds * 1000L, made, spot, auto?.releaseAngle?.takeIf { ok }, auto?.entryAngle?.takeIf { ok }, auto?.peakAboveRimM, arc)
        if (finished && of(who).isEmpty()) ids[who] = store.startSession(players[who].id, drill.id)
        val id = store.addShot(ids[who], s); if (at != null) { val z = spot ?: Spot.at(at); store.setPlace(id, z, at.x, at.y); s = s.copy(spot = z, x = at.x, y = at.y) }
        shots = shots + Entry(s.copy(id = id), ids[who], who, spot != null, auto?.gap)
        ring(made, arc, who); advance(); if (finished) check(); return id
    }
    /** Lugar da quadra descoberto pelas linhas, às vezes só depois de alguns arremessos. */
    fun place(id: Long, p: Pt) { shots = shots.map { e -> if (e.shot.id != id) e else { val z = if (e.fixed) e.shot.spot else Spot.at(p); store.setPlace(id, z, p.x, p.y); e.copy(shot = e.shot.copy(spot = z, x = p.x, y = p.y)) } }; if (drill.versus) check() }
    fun flipLast() { val e = shots.lastOrNull() ?: return; store.setMade(e.shot.id, !e.shot.made); shots = shots.dropLast(1) + e.copy(shot = e.shot.copy(made = !e.shot.made)); check() }
    /** A última cesta valia 1, não 2, ou o contrário. */
    fun worthLast() { val e = shots.lastOrNull() ?: return; shots = shots.dropLast(1) + e.copy(two = !e.far); check() }
    /** O último arremesso era do outro jogador. */
    fun swapLast() { val e = shots.lastOrNull() ?: return; val w = 1 - e.who; store.deleteShot(e.shot.id)
        // Quem não tinha arremessado não ficou com treino guardado: abre um agora.
        if (finished && of(w).isEmpty()) ids[w] = store.startSession(players[w].id, drill.id)
        val id = store.addShot(ids[w], e.shot); if (e.shot.x != null && e.shot.y != null) store.setPlace(id, e.shot.spot, e.shot.x, e.shot.y)
        moved.entries.forEach { if (it.value == e.shot.id) it.setValue(id) }; moved[e.shot.id] = id
        shots = shots.dropLast(1) + e.copy(shot = e.shot.copy(id = id), session = ids[w], who = w); check() }
    /** Arremesso que trocou de dono: número antigo e novo, para o lugar descoberto depois achar o certo. */ private val moved = HashMap<Long, Long>()
    fun now(shot: Long) = moved[shot] ?: shot
    fun dropLast() { val e = shots.lastOrNull() ?: return; store.deleteShot(e.shot.id); shots = shots.dropLast(1); route(); if (drill.versus) check() }

    /** O som diz o que aconteceu: rede, ferro, bola que passou longe, fogo que acende ou apaga. Nada de voz para acerto e erro. */
    private fun ring(m: Boolean, arc: List<Pair<Float, Float>>, who: Int) {
        val before = shots.dropLast(1).filter { !drill.both || it.who == who }.takeLastWhile { it.shot.made }.size
        // Chegou à altura do aro sem passar perto dele: nem ferro deu.
        val far = !m && arc.size > 3 && arc.last().second > -.15f && arc.minOf { hypot(it.first, it.second) } > 1f
        if (m) coach.net((if (drill.both) run(who) else run) == Fire.STREAK, drill.contest && Contest.gold(shots.size - 1)) else coach.iron(far, before >= Fire.STREAK)
        // No 1 contra 1 a voz comenta a marcação; sem saber a distância, diz quem fez.
        if (drill.versus) { val n = shots.size; when (shots.last().open) { true -> if (m) coach.say(TALK[n % 2]); false -> coach.say(if (m) TALK[2] else TALK[3]); null -> if (m) coach.say(name(who)) } }
        else if (drill.both) { if (m) coach.say(name(who)) }
        else if (drill.duel && shots.size < (drill.shots ?: 0)) coach.say("Vez de ${name(turn)}")
    }
    private fun advance() { val b = spot; route(); check(); if (!finished && spot != b) { coach.move(); coach.say(spot!!.label) } }
    private fun route() { if (drill.route.isNotEmpty()) spot = drill.route[(shots.size / drill.perSpot).coerceAtMost(drill.route.lastIndex)] }
    private fun check() {
        val d = drill; if (d.target != null) { val won = maxOf(pts(0), pts(1)) >= d.target
            // Corrigido depois do fim: se ninguém chegou lá, o jogo continua; senão, o resultado guardado é refeito.
            if (finished) { if (decided && again && !won) { finished = false; decided = false } else save() } else if (won) { decided = true; finish() }
            return }
        if (d.versus && finished) { save(); return } // por tempo ou por vídeo: corrigir depois do fim refaz o resultado guardado
        if ((d.shots != null && shots.size >= d.shots) || (d.makes != null && made >= d.makes) || (d.endOnMiss && missed > 0)) finish()
    }
    fun finish() {
        if (finished) return
        finished = true; took = seconds; save(); if (!drill.versus) store.forgetGuests()
        if (shots.isNotEmpty()) { coach.horn(); if (drill.duel) coach.say(result()) }
    }
    private var took = 0; /** Acabou porque alguém chegou aos pontos, não porque encerraram. */ private var decided = false
    /** Com a câmera ligada, uma correção pode reabrir o jogo; num vídeo da galeria, não. */ var again = false
    private fun save() = ids.forEachIndexed { i, id -> store.endSession(id, took, if (drill.contest && shots.isNotEmpty()) points.toFloat() else null, if (drill.versus) tale(i) else "") }
    private fun tale(i: Int) = buildList { add("placar|${pts(i)} a ${pts(1 - i)}"); add("seus erros|${missed(i)}"); add("erros de ${name(1 - i).replace(Regex("[;|]"), " ")}|${missed(1 - i)}"); for ((n, o) in listOf("livre" to true, "marcado" to false)) { val (m, t) = guarded(i, o); if (t > 0) add("$n|$m de $t") } }.joinToString(";")
    /** Arremessos errados de um jogador. */ fun missed(i: Int) = of(i).count { !it.shot.made }
    /** Número grande de cada um: pontos no 1 contra 1, cestas nos outros. */ fun tally(i: Int) = if (drill.versus) pts(i) else of(i).count { it.shot.made }
    companion object { /** Comentários do 1 contra 1, gravados na voz do app. */ val TALK = listOf("Estava livre. Marque mais perto.", "Livre demais. Chegue junto.", "Marcado e entrou.", "Boa marcação.") }
    fun result(): String { val a = tally(0); val b = tally(1); return if (a == b) "Empate, $a a $b" else "${name(if (a > b) 0 else 1)} venceu por ${maxOf(a, b)} a ${minOf(a, b)}" }
}

/** Tela acesa e virando junto com o celular, mesmo com a rotação automática desligada no aparelho. */
@Composable fun KeepScreen() {
    val act = LocalActivity.current ?: return
    DisposableEffect(Unit) { act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); onDispose { act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    DisposableEffect(Unit) { act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR; onDispose { act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
}

/** [video] nulo = câmera ao vivo. */
@Composable fun ShootScreen(drill: Drill, players: List<Player>, video: Uri?, store: Store, coach: Coach, autoRec: Boolean = false, /** Raio-X: mede o corpo a cada arremesso. */ xray: Boolean = false, done: (Long?) -> Unit) {
    val ctx = LocalContext.current; val main = remember { ctx.mainExecutor }
    var stage by remember { mutableStateOf(Stage.SETUP) }
    // Aro em fração da imagem: borda esquerda, borda direita e altura.
    var hl by remember { mutableFloatStateOf(.46f) }; var hr by remember { mutableFloatStateOf(.54f) }; var hy by remember { mutableFloatStateOf(.35f) }
    var zoom by remember { mutableFloatStateOf(1f) }; var zoomMax by remember { mutableFloatStateOf(1f) }
    var error by remember { mutableStateOf<String?>(null) }
    var game by remember { mutableStateOf<ShootGame?>(null) }
    var live by remember { mutableStateOf<EngineState?>(null) }; var dims by remember { mutableStateOf(0 to 0) }
    /** Último arco, em larguras de aro a partir do aro: acompanha a câmera se ela se mexer. */
    /** Onde o aro estava quando os arcos foram fixados, em pixels do quadro: cx, cy, largura. */
    val anchor = remember { FloatArray(3) }
    var lastArc by remember { mutableStateOf<Pair<List<Pair<Float, Float>>, Boolean>?>(null) }
    var last by remember { mutableStateOf<Shot?>(null) }; var flash by remember { mutableStateOf<Boolean?>(null) }
    var body by remember { mutableStateOf<Body?>(null) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    /** Quadro parado em que a pessoa marca o aro; o motor aprende a tabela dele. */
    var still by remember { mutableStateOf<Frame?>(null) }; var stillPic by remember { mutableStateOf<Bitmap?>(null) }
    var length by remember { mutableLongStateOf(0L) }; var at by remember { mutableFloatStateOf(0f) }; var wanted by remember { mutableLongStateOf(0L) }
    var fps by remember { mutableIntStateOf(30) }
    var count by remember { mutableIntStateOf(3) }; var left by remember { mutableIntStateOf(drill.seconds ?: 0) }
    var askEnd by remember { mutableStateOf(false) }
    /** Dois ao mesmo tempo: quem começa à esquerda do aro e quem começa à direita. */
    var swapped by remember { mutableStateOf(false) }; val people = remember { Players(drill.versus) }; /** O pino em cima de cada jogador, nos jogos de dois. */ val pins = remember { if (drill.duel) Pins(store) else null }; val brush = remember { pins?.Brush() }; var tickT by remember { mutableLongStateOf(0L) }; var known by remember { mutableStateOf(false) }; var skip by remember { mutableStateOf(false) }; var final by remember { mutableStateOf(false) }
    val order = if (swapped) players.reversed() else players
    fun counter(h: Hoop, f: Frame?, guided: Boolean): Counter { val log: ((String) -> Unit)? = if (BuildConfig.TEST) { m -> if ("bola?" !in m) android.util.Log.d("Chua", m) } else null
        return if (drill.versus) Versus(h, f, guided, people, log) else if (drill.both) Duo(h, f, guided, people, log) else ShotEngine(h, f, guided, log = log) }
    val rotation = rememberRotation()
    KeepScreen(); val wide = wide()
    /** Sem reconhecer sozinho: a pessoa pediu para marcar, ou o aro não foi achado. */
    var manual by remember { mutableStateOf(false) }; var rimOk by remember { mutableStateOf(false) }; var slow by remember { mutableStateOf(false) }

    // Só carrega o detector de corpo se o esqueleto estiver ligado.
    val tracker = remember { lazy { BodyTracker { if (store.showSkeleton) body = it } } }
    DisposableEffect(Unit) { onDispose { if (tracker.isInitialized()) tracker.value.close(); game?.finish() } }
    LaunchedEffect(store.showSkeleton) { if (!store.showSkeleton) body = null }

    // Roda na thread da câmera ou do vídeo; só ela mexe no motor.
    class Found(val hoop: Hoop, val f: Frame?, val guided: Boolean)
    /** Quadro já analisado, esperando a hora de aparecer. */
    class Ready(val t: Long, val pic: java.util.concurrent.Future<Bitmap>, val st: EngineState?)
    /** Arremesso que a análise já resolveu e que ainda vai aparecer: arco em larguras de aro a partir do aro. */
    class Fly(val shot: Shot, val hoop: Hoop, val arc: List<ArcPoint>, val rim: Long, val cuts: Int, val place: Pt?)
    val reel = remember { object { @Volatile var state: EngineState? = null; val ready = java.util.concurrent.LinkedBlockingQueue<Ready>(); val flies = java.util.concurrent.ConcurrentLinkedQueue<Fly>()
        /** Relógio do aparelho em que o primeiro quadro aparece e a hora desse quadro. */ @Volatile var due = 0L; @Volatile var t0 = -1L; @Volatile var ended = false
        fun lead(t: Long) = due + (t - t0) - SystemClock.elapsedRealtime() } }
    val lens = remember { FloatArray(1) }
    val box = remember { object { /** Quadro em que o jogo acabou. */ var ended = -1L; /** Quadro em que o tempo acabou. */ @Volatile var buzz = -1L; var engine: Counter? = null; var g: ShootGame? = null; @Volatile var found: Found? = null; var w = 0; var h = 0; var zoom = 1f; val feet = LinkedHashMap<Long, Feet>(); var placer = Placer(video != null); var cuts = 0; @Volatile var scene = 0; var eyes: Eyes? = null; @Volatile var newest: Frame? = null; var n = 0; var since = 0L; var over: ((android.graphics.Canvas, Int, Int, Long) -> Unit)? = null; var rec: Recorder? = null; @Volatile var wantRec = false; val born = HashMap<Long, Long>()
        /** Rastro da bola que acabou de cair, até o lance ser decidido: o arco não some no meio. */ var keep: List<ArcPoint>? = null; var keepAt = 0L } }
    var recording by remember { mutableStateOf(false) }; var recNote by remember { mutableStateOf<String?>(null) }; var recSec by remember { mutableIntStateOf(0) }
    /** Fecha o vídeo gravado (na thread dos quadros) e avisa onde ficou. */
    fun stopRec() { val r = box.rec ?: return; box.rec = null; box.wantRec = false
        val ok = r.finish(); main.execute { recording = false; recNote = null; val said = if (ok && r.full) "O espaço do celular acabou. O vídeo até aqui foi salvo: ${r.place}" else if (ok) "Vídeo salvo: ${r.place}" else if (r.cut && !r.failed) "Nenhum arremesso durante a gravação. Nada foi salvo." else "Não deu para gravar o vídeo neste celular."
            android.widget.Toast.makeText(ctx, said, android.widget.Toast.LENGTH_LONG).show() } }
    DisposableEffect(Unit) { coach.tap = { p, at -> box.rec?.sound(p, at) }; onDispose { coach.tap = null; synchronized(box) { stopRec() }; if (drill.versus) store.forgetGuests() } }
    // Treino com gravação ligada: já entra gravando; o botão para só este exercício.
    LaunchedEffect(Unit) { if (autoRec && video == null) { recording = true; box.wantRec = true } }
    fun toggleRec() { recNote = null; recording = !recording; box.wantRec = recording }
    /** Lugar de cada arremesso no mapa. Marcado uma vez, não muda mais: as linhas da quadra podem ser refeitas depois. */
    /** Para onde o arremessador via a cesta, para saber se os pés apontam para ela. */ fun aim(s: Shot) = s.from?.let { box.placer.aim(it, box.w, box.h, box.zoom) }
    fun locate(q: Feet) = box.placer.where(q, box.w, box.h, box.zoom, box.eyes?.court, !store.sideView)
    fun place() { val g = game ?: return
        for ((id, q) in box.feet) { if (g.shots.none { it.shot.id == g.now(id) && it.shot.x == null }) continue; g.place(g.now(id), locate(q) ?: continue) } }
    val eyes = remember { Eyes(ctx) { main.execute { place() } }.also { box.eyes = it } }
    DisposableEffect(Unit) { onDispose { eyes.close() } }
    val xr = remember { if (xray) XRay(ctx, video != null) { eyes.sight }.also { x -> x.show = store.text(XRAY_LIVE) != "0"; box.over = x::paint } else null }; val tags = rememberTextMeasurer(); var shownT by remember { mutableLongStateOf(0L) }
    if (pins != null) { pins.names = order.map { it.name }; pins.turn = game?.takeIf { !drill.both && !it.finished }?.turn; pins.ready = people.ready || drill.both && skip
        remember { val b = pins.Brush(); box.over = { c, w, h, t -> b.paint(c, w, h, 1f, 1f, minOf(w, h) / 360f, t) }; 0 } }
    /** Mais uma olhada do modelo: diz onde está cada jogador. No duelo por vez, o motor de arremesso não cuida disso. */
    fun spotted(s: Sight, h: Hoop?) { if (pins == null) return; if (!drill.both) people.see(s, h); pins.seen(people, s.f) }
    DisposableEffect(Unit) { onDispose { box.over = null; xr?.close() } }
    /** Sem linhas reconhecidas, tenta de novo daqui a pouco (aí já vale a estimativa). */
    fun retry() { android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ place() }, 6500) }
    fun begin() { box.buzz = -1L; live = null; last = null; lastArc = null; game = ShootGame(drill, order, store, coach, order.indexOf(players[0])).also { it.again = video == null }; stage = Stage.LIVE }
    fun look(s: Sight, f: Frame) {
        val h = eyes.hoop(s); if (drill.both) { people.see(s, h?.first ?: s.rim?.hoop()); known = people.ready }; spotted(s, h?.first ?: s.rim?.hoop()); rimOk = h != null || (stage == Stage.SETUP && rimOk && s.rim != null)
        if (h != null && !manual && (box.engine == null || stage != Stage.LIVE) && (video == null || box.found == null)) { box.found = Found(h.first, s.f, true)
            // Aro firme na imagem: começa sozinho.
            if (stage == Stage.SETUP && video == null && h.second >= 1400 && (!drill.both || people.ready || skip)) main.execute { if (stage == Stage.SETUP && !manual) stage = Stage.COUNT } }
    }
    /** Um arremesso decidido pelo motor entra no placar (e no vídeo, se estiver gravando). */
    fun scored(s: Shot, h: Hoop, g: ShootGame, now: Long, spot: Pt? = null, live: Boolean = true) {
        if (BuildConfig.TEST) android.util.Log.d("Chua", "arremesso ${s.result} pés ${s.from}")
        val ok = s.result == ShotResult.MAKE; val arc = tidyArc(cutAtRim(s.arc.map { (it.x - h.cx) / h.w to (it.y - h.cy) / h.w }), ok)
        // No vídeo: de 1 s antes de a bola sair da mão até 1,5 s depois de ela cair (no aro), com folga para o aviso de cesta.
        box.rec?.let { it.last = Triple(arc, ok, SystemClock.elapsedRealtime()); it.shot(minOf(s.startMs, s.arc.firstOrNull()?.tMs ?: s.startMs), maxOf(s.rimMs(h), now - 1200)) }
        main.execute { box.keep = null; last = s; lastArc = arc to ok; flash = ok; val here = spot ?: if (drill.versus && live) s.from?.let(::locate) else null; val id = g.add(ok, s, arc, s.who, here); if (id != null) { xr?.bind(s, id, g.sessionOf(id), store.startOf(g.sessionOf(id))); if (here == null && s.from != null && live) { box.feet[id] = s.from!!; box.born[id] = SystemClock.elapsedRealtime(); place(); retry() } } }
    }
    /** Entrega um quadro ao gravador, com o placar do momento. */
    fun film(w: Int, h: Int, g: ShootGame, give: (Recorder) -> Unit) {
        if (box.wantRec && box.rec == null) box.rec = runCatching { Recorder(ctx, w, h, cut = !store.recAll || TestFlags.cut).also { it.over = box.over } }.getOrElse { box.wantRec = false; main.execute { recording = false; recNote = "Não deu para gravar o vídeo neste celular." }; null }
        box.rec?.let { r -> if (!box.wantRec) stopRec() else { r.made = g.made; r.total = g.shots.size; r.duo = if (drill.both) listOf(0, 1).map { i -> Triple(g.name(i), g.tally(i), if (drill.versus) " ${misses(g.missed(i))}" else "/${g.of(i).size}") } else null; r.fire = (if (drill.versus) (box.engine as? Versus)?.carrier?.let(g::run) ?: 0 else g.run) >= Fire.STREAK; r.goal = drill.shots; r.spot = g.spot?.label
            r.history = if (store.arcHistory) g.shots.drop(box.scene).map { it.shot.arc to it.shot.made } else null; r.dots = g.shots.mapNotNull { e -> mapPoint(e.shot)?.let { Triple(it.first, it.second, e.shot.made) } }
            give(r); if (r.failed) stopRec() else if (r.seconds != recSec) main.execute { recSec = r.seconds } } }
    }
    /** Vídeo da galeria: analisa um quadro que só vai aparecer daqui a alguns instantes. */
    fun ahead(f: Frame, draw: java.util.concurrent.ExecutorService, show: Boolean = true) {
        box.w = f.w; box.h = f.h; box.zoom = 1f; if (reel.t0 < 0) { reel.t0 = f.tMs; pins?.reset() }
        val e = box.engine ?: box.found?.let { a -> counter(a.hoop, a.f, a.guided).also { n -> box.engine = n; n.late { eyes.rest(1500).onEach { box.placer.see(it) } } } } ?: return
        // O que o modelo já viu entra antes de o motor decidir qualquer coisa neste quadro.
        pins?.step(f); eyes.drain { e.see(it); box.placer.see(it); spotted(it, box.found?.hoop) }
        val st = e.process(f); xr?.flying = st.inFlight || st.flying
        if (st.cuts != box.cuts) { if (st.cuts > 0) { eyes.cut(); box.placer.cut(); pins?.cut(f.tMs) }; box.cuts = st.cuts }
        eyes.drain { e.see(it); box.placer.see(it); spotted(it, st.hoop) }
        fun fly(s: Shot, h: Hoop, c: Int) { if (BuildConfig.TEST) android.util.Log.d("Chua", "adiantado ${s.result} aro ${s.rimMs(h)} visto ${f.tMs} folga ${reel.lead(f.tMs)}")
            xr?.take(s, players[0].heightCm, f.w, aim(s)); reel.flies += Fly(s, h, s.arc.map { ArcPoint((it.x - h.cx) / h.w, (it.y - h.cy) / h.w, it.tMs) }, s.rimMs(h), c, s.from?.let { q -> locate(q) }) }
        st.finished?.let { fly(it, st.hoop, st.cuts) }
        if (!show) return
        eyes.offer(f, st.busy, st.hoop.takeIf { st.hoopSeen })
        reel.state = st.copy(finished = null); reel.ready += Ready(f.tMs, draw.submit(java.util.concurrent.Callable { f.toBitmap(null) }), st)
        // Vídeo da galeria: ninguém espera na quadra. A análise espera o modelo em todo quadro que ele olha: o mesmo vídeo dá sempre o mesmo resultado. Num celular lento, o vídeo passa em câmera lenta, mas nenhum quadro fica sem conferir.
        eyes.catchUp(5000)
    }
    /** O que aparece junto do quadro de [t]: o arco do lance, já conferido, crescendo com a bola. */
    fun scene(t: Long, st: EngineState?): EngineState? { if (st == null) return null
        val h = st.hoop; val now = reel.flies.filter { it.arc.size > 2 && t in it.arc.first().tMs..it.rim + 120 }; val fly = now.firstOrNull()
        // Aro fora da imagem: não dá para saber onde desenhar.
        if (!st.hoopSeen) return st.copy(ball = null, trail = emptyList(), inFlight = false, flying = false, finished = null, mate = null)
        // Quase sem folga (celular muito lento): mostra o que o motor sabe agora.
        if (fly == null) return if (reel.lead(reel.ready.lastOrNull()?.t ?: t) < 700 && !reel.ended) st.copy(finished = null) else st.copy(ball = null, trail = emptyList(), inFlight = false, flying = false, finished = null, mate = null)
        fun air(fly: Fly): EngineState {
        val k = fly.arc.indexOfLast { it.tMs <= t }; val a = fly.arc[k]; val b = fly.arc.getOrNull(k + 1)
        val head = if (b == null || b.tMs <= a.tMs) a else { val q = (t - a.tMs).toFloat() / (b.tMs - a.tMs); ArcPoint(a.x + (b.x - a.x) * q, a.y + (b.y - a.y) * q, t) }
        val trail = (fly.arc.take(k + 1) + head).map { ArcPoint(h.cx + it.x * h.w, h.cy + it.y * h.w, it.tMs) }
        return st.copy(ball = trail.last(), trail = trail, inFlight = true, flying = true, finished = null, mate = null) }
        return air(fly).copy(mate = now.getOrNull(1)?.let(::air))
    }
    /** Um lance ao vivo. Bola que só saiu da mão depois do fim do tempo não vale. */
    fun late(s: Shot, h: Hoop, g: ShootGame) { val t = s.arc.firstOrNull()?.tMs ?: s.startMs; if (box.buzz in 0 until t - 250) return
        val n = box.newest ?: return; xr?.take(s, players[0].heightCm, n.w, aim(s)); scored(s, h, g, n.tMs) }
    fun onFrame(f: Frame) = synchronized(box) {
        if (dims.first != f.w || dims.second != f.h) dims = f.w to f.h
        if (box.w != f.w || box.h != f.h || box.zoom != zoom) {
            // Celular girado ou aproximação trocada: procura o aro de novo e segue com o mesmo placar.
            pins?.reset(); if (box.w > 0) { eyes.reset(); box.placer = Placer(video != null).also { it.lensPx = lens[0] }; box.scene = game?.shots?.size ?: 0; box.engine = null; box.found = null; live = null; rimOk = false; if (stage != Stage.MARK) manual = false; main.execute { box.feet.clear(); lastArc = null } }
            box.w = f.w; box.h = f.h; box.zoom = zoom }
        box.newest = f; box.n++; pins?.let { it.step(f); tickT = f.tMs }
        if (f.tMs - box.since !in 0..1500) { if (box.n > 5 && f.tMs - box.since < 4000) fps = (box.n * 1000 / (f.tMs - box.since).coerceAtLeast(1)).toInt(); box.n = 0; box.since = f.tMs }
        if (store.showSkeleton && xr == null) tracker.value.offer(f)
        if (stage != Stage.MARK) eyes.offer(f, live?.busy == true, live?.hoop?.takeIf { live?.hoopSeen == true })
        val g = game; if (g?.finished != true) box.ended = -1L
        // Acabou: a gravação segue mais um pouco, para o placar final aparecer nela.
        if (g != null && g.finished && box.rec != null && box.wantRec) { if (box.ended < 0) box.ended = f.tMs; if (f.tMs - box.ended in 0..1800) { film(f.w, f.h, g) { it.frame(f, null) }; return@synchronized } }
        if (stage != Stage.LIVE || g == null || g.finished) { box.engine = null; stopRec(); eyes.drain { look(it, f) }; return@synchronized }
        val e = box.engine?.takeIf { box.g === g } ?: box.found?.let { a -> counter(a.hoop, a.f, a.guided).also { box.engine = it; box.g = g } }
        if (e == null) { eyes.drain { look(it, f) }; return@synchronized }
        val st = e.process(f); live = st; xr?.flying = st.inFlight || st.flying
        // Corte no vídeo: nada do que foi desenhado na cena anterior vale nesta.
        if (st.cuts != box.cuts) { if (st.cuts > 0) { eyes.cut(); box.placer.cut(); pins?.cut(f.tMs); box.rec?.let { it.last = it.last?.copy(first = emptyList()) }; main.execute { lastArc = null }; box.scene = g.shots.size + if (st.finished != null) 1 else 0 }; box.cuts = st.cuts }
        eyes.drain { e.see(it); box.placer.see(it); spotted(it, st.hoop) }
        st.finished?.let { late(it, st.hoop, g) }
        film(f.w, f.h, g) { it.frame(f, st) }
    }
    fun freeze(f: Frame) { stillPic = f.toBitmap(null); still = f; dims = f.w to f.h }
    /** Toque no aro: para a imagem e põe a mira ali. */
    fun tap(x: Float, y: Float) {
        if (stage == Stage.SETUP) { if (video == null) freeze(box.newest ?: return) else if (still == null) return; manual = true }
        val half = if (stage == Stage.MARK) (hr - hl) / 2 else .035f * maxOf(dims.first, dims.second) / dims.first.coerceAtLeast(1)
        val c = x.coerceIn(half, 1 - half); hl = c - half; hr = c + half; hy = y.coerceIn(.02f, .95f); stage = Stage.MARK
    }

    if (video != null) {
        LaunchedEffect(video) { withContext(Dispatchers.Default) { length = VideoFrames(ctx, video).length } }
        LaunchedEffect(video, manual) { if (stage == Stage.SETUP && !manual) withContext(Dispatchers.Default) {
            try {
                // Passa rápido pelo vídeo até achar o aro e, com dois jogadores, até saber quem é quem; depois a contagem roda desde o começo.
                var foundAt = -1L
                VideoFrames(ctx, video).read(realTime = false, gap = 190) { f -> synchronized(box) { box.w = f.w; box.h = f.h }; dims = f.w to f.h; at = f.tMs.toFloat(); wanted = f.tMs
                    val s = eyes.now(f); freeze(f); s?.let { look(it, f) }; if (foundAt < 0 && box.found != null) foundAt = f.tMs
                    isActive && !eyes.broken && !manual && (box.found == null || drill.duel && !people.ready && f.tMs - foundAt < 15_000) }
                if (isActive && !manual) main.execute { if (box.found != null) stage = Stage.COUNT else { slow = true; manual = true } }
            } catch (c: kotlinx.coroutines.CancellationException) { throw c } catch (t: Throwable) { error = "Não consegui ler este vídeo. Tente um MP4 gravado pela câmera do celular." } } }
        LaunchedEffect(video, wanted, manual) { if (stage == Stage.SETUP && manual) withContext(Dispatchers.Default) {
            try { VideoFrames(ctx, video).at(wanted)?.let { freeze(it) } ?: error("vazio") } catch (c: kotlinx.coroutines.CancellationException) { throw c } catch (t: Throwable) { if (still == null) error = "Não consegui ler este vídeo. Tente um MP4 gravado pela câmera do celular." } } }
        // A análise começa junto com a contagem regressiva e corre na frente do que aparece na tela.
        val rolling = stage == Stage.COUNT || stage == Stage.LIVE
        LaunchedEffect(rolling) { if (rolling) withContext(Dispatchers.Default) {
            reel.due = SystemClock.elapsedRealtime() + Looks.MAX + 150; reel.ended = false
            val draw = java.util.concurrent.Executors.newSingleThreadExecutor()
            if (TestFlags.rec) { box.wantRec = true; main.execute { recording = true } }
            try {
                var end: Frame? = null
                VideoFrames(ctx, video, xr?.let { it::raw }).read(realTime = false) { f ->
                    ahead(f, draw); end = f
                    // Raio-X de vídeo: ninguém espera na quadra. Num celular lento, o vídeo anda mais devagar para o recorte não perder o jogador. A imagem toda é olhada a cada 420 a 600 ms (Looks), então o prazo é maior que isso.
                    if (xr != null) { val stop = SystemClock.elapsedRealtime() + 6000; while (isActive && !eyes.broken && (eyes.sight?.f?.tMs ?: 0L) < f.tMs - 750 && SystemClock.elapsedRealtime() < stop) Thread.sleep(5) }
                    while (isActive && game?.finished != true && (reel.lead(f.tMs) > Looks.MAX || reel.ready.size > 100)) Thread.sleep(5)
                    isActive && game?.finished != true }
                // Vídeo cortado logo depois da cesta: segue parado no último quadro para o lance ser decidido.
                end?.let { f -> for (i in 1..45) if (isActive) ahead(Frame(f.w, f.h, f.y, f.u, f.v, f.tMs + i * 33L), draw, show = false)
                    eyes.drain { box.engine?.see(it) }
                    // O que só o modelo de visão viu no fim do vídeo também conta.
                    box.engine?.let { e -> e.close(f.tMs + 1500).forEach { s -> val h = reel.ready.lastOrNull()?.st?.hoop ?: box.found!!.hoop; xr?.take(s, players[0].heightCm, f.w, aim(s)); reel.flies += Fly(s, h, s.arc.map { ArcPoint((it.x - h.cx) / h.w, (it.y - h.cy) / h.w, it.tMs) }, s.rimMs(h), box.cuts, s.from?.let { q -> locate(q) }) } } }
            } catch (c: kotlinx.coroutines.CancellationException) { throw c } catch (t: Throwable) { if (BuildConfig.TEST) android.util.Log.e("Chua", "vídeo", t); error = "A leitura do vídeo parou no meio. Tente um MP4 gravado pela câmera do celular." }
            finally { reel.ended = true; draw.shutdown() }
        } }
        LaunchedEffect(stage == Stage.LIVE) { if (stage == Stage.LIVE) withContext(Dispatchers.Default) {
            val g = game ?: return@withContext; var cuts = 0; var t = reel.t0
            /** Placar do que já aconteceu até o quadro de [now]: a cesta aparece quando a bola passa, o erro um instante depois. */
            fun settle(now: Long) { for (y in reel.flies) if (now >= y.rim + if (y.shot.result == ShotResult.MAKE) 130 else 330) { reel.flies.remove(y); if (!g.finished) scored(y.shot, y.hoop, g, now, y.place, live = false) } }
            var end = -1L
            while (isActive) {
                // Acabou: segue mais um pouco, para o placar final aparecer na tela e na gravação.
                if (g.finished) { if (end < 0) end = t; if (t - end > 1500) break }
                val q = reel.ready.poll(20, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (q == null) { if (reel.ended && reel.ready.isEmpty()) break; reel.due = maxOf(reel.due, SystemClock.elapsedRealtime() - (t - reel.t0)); continue }
                t = q.t; val pic = q.pic.get(); val wait = reel.lead(t); if (wait > 0) delay(wait)
                val st = scene(t, q.st); dims = pic.width to pic.height
                if (q.st != null && q.st.cuts != cuts) { cuts = q.st.cuts; box.rec?.let { it.last = it.last?.copy(first = emptyList()) }; main.execute { lastArc = null; flash = null }; box.scene = g.shots.size }
                settle(t); synchronized(box) { film(pic.width, pic.height, g) { it.frame(pic, t, st) } }
                // Atrasado e com mais quadros prontos: não desenha este, mas a gravação o recebe.
                if (wait < -70 && reel.ready.size > 1) continue
                live = st; picture = pic; shownT = t
            }
            if (isActive) { settle(Long.MAX_VALUE / 2); // O resultado fica parado no último quadro: na tela e no fim do vídeo gravado.
                val pic = picture; if (drill.both && pic != null && box.wantRec) { delay(150); for (i in 1..45) { if (!isActive) break; synchronized(box) { film(pic.width, pic.height, g) { it.frame(pic, t + i * 33L, null) } }; delay(20) } } else delay(900)
                synchronized(box) { stopRec() }; main.execute { game?.finish() } }
        } }
    }
    LaunchedEffect(stage) {
        // Num treino com relógio dá tempo de chegar ao lugar do primeiro arremesso.
        if (stage == Stage.COUNT) { count = if (drill.seconds != null && video == null) 8 else 3; while (count > 0) { coach.tick(); delay(1000); count-- }; coach.go(); begin() }
        if (stage == Stage.SETUP && video == null) { slow = false; delay(9000); slow = true }
        if (stage == Stage.LIVE && drill.seconds != null && video == null) {
            val end = SystemClock.elapsedRealtime() + drill.seconds * 1000
            while (left > 0 && game?.finished != true) { delay(100); val n = (((end - SystemClock.elapsedRealtime()) + 999) / 1000).toInt().coerceAtLeast(0); if (n != left && n in 1..5) coach.tick(); left = n }
            // A bola que já está no ar quando o tempo acaba ainda vale.
            // O motor também pode estar esperando o modelo confirmar o lance: espera por ele e, por fim, fecha o que ficou.
            box.buzz = box.newest?.tMs ?: -1L
            var wait = 0; while (live?.let { it.inFlight || it.flying || it.busy } == true && game?.finished != true && wait++ < 40) delay(100)
            withContext(Dispatchers.Default) { synchronized(box) { val g = game; val e = box.engine; if (g != null && !g.finished && e != null && box.g === g) { val h = live?.hoop; if (h != null) e.close(box.newest!!.tMs).forEach { late(it, h, g) } } } }
            game?.finish()
        }
    }
    LaunchedEffect(last) { if (last != null) { delay(ARC_MS); lastArc = null; delay(maxOf(0, 1500 - ARC_MS)); flash = null } }
    // Bola subindo de novo: o arco do arremesso anterior sai da tela na hora.
    val flying = live?.let { it.inFlight || it.flying } == true
    LaunchedEffect(flying) { if (flying && !drill.both) { lastArc = null; flash = null } }
    val over = game?.finished == true
    LaunchedEffect(over) { if (!over) final = false; if (over) { delay(900)
        if (video != null && game!!.shots.isEmpty()) { error = "Nenhum arremesso encontrado. Confira se a mira estava bem em cima do aro e se a bola aparece indo até ele."; return@LaunchedEffect }
        if (drill.both && game!!.shots.isNotEmpty()) { final = true; return@LaunchedEffect }
        if (game!!.shots.isEmpty()) android.widget.Toast.makeText(ctx, "Acabou sem nenhum arremesso contado. Confira se o aro aparece inteiro na imagem.", android.widget.Toast.LENGTH_LONG).show()
        done(game!!.takeIf { it.shots.isNotEmpty() }?.firstSession) } }
    // Virou o celular com a foto do aro parada: a marcação não vale mais, procura o aro de novo.
    LaunchedEffect(wide) { if (stage == Stage.MARK && video == null) { manual = false; stage = Stage.SETUP } }
    BackHandler { if (stage == Stage.LIVE && !over) askEnd = true else if (stage == Stage.MARK) { if (video == null) manual = false; stage = Stage.SETUP } else done(null) }

    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        val frozen = stage == Stage.MARK || (video != null && (stage == Stage.SETUP || stage == Stage.COUNT))
        val shown = if (frozen) stillPic else picture
        val ratio = if (video != null) (shown ?: stillPic)?.let { it.width.toFloat() / it.height } ?: (16f / 9) else if (rotation == 0 || rotation == 2) 9f / 16 else 16f / 9
        Box(Modifier.aspectRatio(ratio)) {
            if (video == null) CameraBox(false, zoom, rotation, { zoomMax = it }, { error = it }, { lens[0] = it; box.placer.lensPx = it }, xr?.let { it::raw }, onFrame = ::onFrame)
            if (frozen || video != null) shown?.let { Image(it.asImageBitmap(), "Imagem parada", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
            Canvas(Modifier.fillMaxSize()) {
                // 1 contra 1: a borda acende na cor de quem fez a cesta. De longe, na quadra, é o que se enxerga.
                if (drill.versus && flash == true) game?.shots?.lastOrNull()?.let { drawRect(if (it.who == 0) Lime else Cyan, style = Stroke(16.dp.toPx())) }
                if (store.showSkeleton && xr == null && stage != Stage.MARK) body?.let { skeleton(it) }
                if (xr != null && stage != Stage.MARK && (video == null || stage == Stage.LIVE)) { xr.beat; xr.body(if (video == null) null else shownT)?.let { b -> val at = b.map(size.width, size.height); val arm = upperArm(b); val up = FormReader.raised(at.mapValues { Pt(it.value.x, it.value.y) }, arm); xbody(at, arm, if (up) tags else null, angles = up) } }
                val st = live; val (fw, fh) = dims
                if (video == null && ((stage == Stage.SETUP && !manual) || stage == Stage.COUNT)) eyes.sight?.let { if (it.f.w == fw && it.f.h == fh) found(it) }
                // O pino em cima da cabeça mostra que o app sabe quem é quem.
                if (brush != null && stage != Stage.MARK && fw > 0 && (video == null || stage == Stage.LIVE)) { val t = if (video == null) tickT else shownT
                    drawIntoCanvas { brush.paint(it.nativeCanvas, fw, fh, size.width / fw, size.height / fh, 1.dp.toPx(), t) } }
                if (stage == Stage.LIVE && st != null && fw > 0) {
                    val kx = size.width / fw; val ky = size.height / fh; val h = st.hoop; val hot = game?.let { g -> (if (drill.versus) (box.engine as? Versus)?.carrier?.let(g::run) ?: 0 else if (drill.both) g.run(people.side(-1, h)) else g.run) >= Fire.STREAK } == true
                    // Os arcos ficam parados: só acompanham o aro se a câmera de fato mudou de lugar ou de aproximação.
                    if (anchor[2] == 0f || hypot(h.cx - anchor[0], h.cy - anchor[1]) > .6f * h.w || abs(h.w / anchor[2] - 1f) > .2f) { anchor[0] = h.cx; anchor[1] = h.cy; anchor[2] = h.w }
                    val ax = anchor[0]; val ay = anchor[1]; val aw = anchor[2]
                    if (xr != null && st.hoopSeen) flash?.let { rimFrame(Offset(ax * kx, ay * ky), aw * kx, it) }
                    // Traço proporcional ao aro: com a cesta longe, um traço grosso cobriria o aro.
                    val thick = (aw * kx * .11f).coerceIn(2.dp.toPx(), 4.5.dp.toPx())
                    // Histórico: os últimos arcos do treino, com 85% da largura do arco da bola no ar. Os mais velhos vão se apagando.
                    val past = 5.dp.toPx() * ARC_PAST
                    fun tone(e: ShootGame.Entry) = if (!e.shot.made) Miss else if (drill.both && e.who == 1) Cyan else Lime
                    if (store.arcHistory) game?.shots?.drop(box.scene)?.let { all -> val air = st.inFlight || st.flying
                        for (i in maxOf(0, all.size - ARCS) until all.size) { val e = all[i]; val a = e.shot.arc; if (a.size < 2) continue; val age = all.size - 1 - i
                            val q = a.map { Offset((ax + it.first * aw) * kx, (ay + it.second * aw) * ky) }
                            // Bola no ar: o histórico recua para o arremesso novo aparecer.
                            arcTrail(q, tone(e), past, arcFade(age) * if (air) .45f else 1f, strong = age == 0 && !air, miss = !e.shot.made) } }
                    if (store.showArc) {
                        if (!store.arcHistory && !st.inFlight && !st.flying && st.hoopSeen) lastArc?.let { (p, m) -> val q = p.map { Offset((ax + it.first * aw) * kx, (ay + it.second * aw) * ky) }
                            arcTrail(q, game?.shots?.lastOrNull()?.takeIf { drill.both }?.let(::tone) ?: if (m) Lime else Miss, thick, strong = true, miss = !m) }
                        if (st.trail.size > 2 && (st.inFlight || st.flying)) { box.keep = st.trail; box.keepAt = SystemClock.elapsedRealtime() }
                        else box.keep?.takeIf { lastArc == null && SystemClock.elapsedRealtime() - box.keepAt < 1500 }?.let { k -> val q = k.map { Offset(it.x * kx, it.y * ky) }; line(q, Ball, 14.dp.toPx(), alpha = .22f); line(q, Ball, 5.dp.toPx()) }
                        if (st.trail.size > 2 && (st.inFlight || st.flying)) { val q = st.trail.map { Offset(it.x * kx, it.y * ky) }
                            if (hot) { line(q, Color(0xFFE0381C), 16.dp.toPx(), alpha = .35f); line(q, Color(0xFFFF7A1A), 8.dp.toPx(), alpha = .8f); line(q, Color(0xFFFFE08A), 3.dp.toPx()) }
                            else { line(q, Ball, 14.dp.toPx(), alpha = .25f); line(q, Ball, 5.dp.toPx()) }
                            if (!hot) st.ball?.let { b -> drawCircle(Color.White, h.w * .3f * kx, Offset(b.x * kx, b.y * ky), style = Stroke(2.5.dp.toPx())) } }
                    }
                    // A bola do outro jogador, no mesmo quadro.
                    st.mate?.takeIf { it.inFlight || it.flying }?.let { z -> if (store.showArc && z.trail.size > 2) { val q = z.trail.map { Offset(it.x * kx, it.y * ky) }; line(q, Ball, 14.dp.toPx(), alpha = .25f); line(q, Ball, 5.dp.toPx()) }
                        z.ball?.let { b -> drawCircle(Color.White, h.w * .3f * kx, Offset(b.x * kx, b.y * ky), style = Stroke(2.5.dp.toPx())) } }
                    // Três cestas seguidas: a bola pega fogo até o próximo erro.
                    if (hot && (st.inFlight || st.flying)) st.ball?.let { b -> val t = st.trail; val d = if (t.size > 1) t[t.size - 1].let { a -> t[t.size - 2].let { z -> Offset((a.x - z.x) * kx, (a.y - z.y) * ky) } } else Offset(0f, -1f)
                        onFire(Offset(b.x * kx, b.y * ky), maxOf(h.w * .27f * kx, 7.dp.toPx()), d) }
                }
            }
            if (stage == Stage.SETUP) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { o -> tap(o.x / size.width, o.y / size.height) } })
            if (stage == Stage.MARK) { HoopMarker(hl, hr, hy, ::tap) { a, b, c -> hl = a; hr = b; hy = c } }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp)) {
            when (stage) {
                Stage.SETUP -> if (video != null && still == null) { if (error == null) CircularProgressIndicator(Modifier.align(Alignment.Center)) } else if (error == null) {
                    Column(Modifier.align(Alignment.TopCenter).widthIn(max = if (wide) 460.dp else 400.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                        if (manual) Note("Toque no aro", if (video != null) (if (slow) "Não achei o aro sozinho. " else "") + "Arraste o tempo até o aro aparecer bem e toque nele." else "A imagem para quando você tocar.")
                        else if (eyes.broken) Note("Toque no aro", "Este celular não conseguiu reconhecer a cena sozinho.")
                        else if (video != null && drill.duel && rimOk) Note("Conhecendo os jogadores", "O app decora o uniforme de cada um antes de contar.")
                        else if (drill.both && rimOk && !known) Note("Um de cada lado da cesta", if (slow) "Fiquem separados, um à esquerda e outro à direita do aro, de corpo inteiro na imagem." else "Decorando o uniforme de cada um. Fiquem separados, de corpo inteiro na imagem.")
                        else if (drill.both && rimOk && people.twins) Note("Uniformes parecidos", "Cada um fica do seu lado do aro, senão o app pode trocar os jogadores.")
                        else if (rimOk) Note("Aro encontrado", "Segure firme. A contagem começa sozinha.")
                        else Note("Procurando o aro", if (video != null) "Olhando o vídeo em %d:%02d.".format((at / 60000).toInt(), (at / 1000).toInt() % 60) else if (slow) "Chegue mais perto, use o zoom ou toque no aro para marcar à mão." else (if (wide) "" else "Vire o celular na horizontal: cabe mais da quadra. ") + "Aponte para a tabela, com espaço em cima para o arco.")
                        if (!manual && !eyes.broken) Scene3(eyes.sight, eyes.court != null)
                    }
                    Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (video != null && manual && length > 0) Row(Modifier.background(Glass, Round).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Num("%d:%02d".format((at / 60000).toInt(), (at / 1000).toInt() % 60), 20, Color.White, Modifier.width(48.dp)); Slider(at, { at = it }, Modifier.weight(1f), onValueChangeFinished = { wanted = at.toLong() }, valueRange = 0f..(length - 200f).coerceAtLeast(1f)) }
                        if (video == null && zoomMax > 1f) Row(Modifier.background(Glass, Round).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Num("%.1f×".format(zoom), 20, Color.White, Modifier.width(48.dp)); Slider(zoom, { zoom = it }, Modifier.weight(1f), valueRange = 1f..zoomMax) }
                        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { GlassButton("Cancelar") { done(null) }
                            if (drill.both) GlassButton("Trocar os nomes") { swapped = !swapped }
                            if (drill.both && rimOk && !known && slow && !manual) GlassButton("Começar assim mesmo") { skip = true }
                            if (video != null && !manual) GlassButton("Marcar à mão") { slow = false; manual = true } }
                    }
                }
                Stage.MARK -> {
                    Column(Modifier.align(Alignment.TopStart).padding(end = 144.dp).widthIn(max = 300.dp).background(Glass, Round).padding(16.dp)) {
                        Text("Ajuste a linha ao aro", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                        Text("As pontas da linha vão nas bordas do aro. Confira na lupa.", Modifier.padding(top = 4.dp), color = Color.White, fontSize = 15.sp)
                        if (dims.first > 0 && (hr - hl) * dims.first < 13) Text("Aro pequeno demais. Aproxime o celular ou use o zoom.", Modifier.padding(top = 6.dp), color = Color(0xFFFFC23D), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                    stillPic?.let { Loupe(it, hl, hr, hy, Modifier.align(Alignment.TopEnd)) }
                    Column(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                        GlassButton(if (store.sideView) "Câmera de lado" else "Câmera atrás do arremessador") { store.sideView = !store.sideView }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { BigButton("Outra imagem", strong = false) { if (video == null) manual = false; stage = Stage.SETUP }; BigButton("Começar") { box.found = Found(Hoop((hl + hr) / 2 * dims.first, hy * dims.second, (hr - hl) * dims.first), still, false); stage = Stage.COUNT } }
                    }
                }
                Stage.COUNT -> { Num("$count", Big.COUNT, Lime, Modifier.align(Alignment.Center)); if (!manual && video == null) Scene3(eyes.sight, eyes.court != null, Modifier.align(Alignment.TopCenter)) }
                else -> {}
            }
            // Antes do play o menu já está ali; no treino ele faz parte do placar (Hud).
            if (stage != Stage.LIVE) Box(Modifier.align(Alignment.BottomStart).padding(bottom = if (stage == Stage.SETUP) 72.dp else if (stage == Stage.MARK && !wide) 128.dp else 0.dp)) {
                ShootMenu(store, recording, "Sair", before = true, rec = ::toggleRec, end = { done(null) }) }
            if (video == null && (stage == Stage.LIVE || stage == Stage.SETUP || stage == Stage.COUNT)) RecButton(recording, if (stage == Stage.LIVE) recSec else null, Modifier.align(if (stage == Stage.LIVE && wide) Alignment.BottomCenter else Alignment.CenterEnd), all = store.recAll, swap = { store.recAll = !store.recAll }.takeIf { stage != Stage.LIVE || !recording }, click = ::toggleRec) // deitado e valendo, o mapa da quadra ocupa a direita
            when (stage) {
                Stage.LIVE -> game?.let { g -> if (xr != null) XHud(g, xr, store, drill.shots, wide, recording, live?.let { it.inFlight || it.flying } == true, ::toggleRec) { askEnd = true } else Hud(g, store, drill, video == null, left.takeIf { drill.seconds != null && video == null }, wide, recording, ::toggleRec) { askEnd = true }
                    if (recording && video != null) Row(Modifier.align(if (wide) Alignment.TopCenter else Alignment.BottomCenter).padding(bottom = if (wide) 0.dp else 124.dp).background(Glass, Round).padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(10.dp)) { drawCircle(Color(0xFFFF3B30)) }; Text("Gravando %d:%02d".format(recSec / 60, recSec % 60), Modifier.padding(start = 8.dp), Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    if (live?.hoopSeen != true) Text(if (video != null) "Aro fora da imagem" else "Procurando o aro. Aponte para a tabela.", Modifier.align(if (wide) Alignment.TopCenter else Alignment.BottomCenter).padding(bottom = if (wide) 0.dp else if (store.mini) 190.dp else 120.dp).background(Glass, Round).padding(horizontal = 16.dp, vertical = 9.dp), Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    else if (fps < 18 && video == null) Text("Câmera lenta: $fps quadros por segundo. Mais luz melhora a contagem.", Modifier.align(Alignment.Center).padding(horizontal = 76.dp).background(Glass, Round).padding(12.dp), Color(0xFFFFC23D))
                    // Deitado, no Raio-X, o aviso taparia o aro: quem avisa são os cantos em volta dele e a ficha.
                    flash?.takeIf { xr == null || !wide }?.let { m -> Column(Modifier.align(Alignment.TopCenter).padding(top = if (wide) 14.dp else if (drill.versus) 164.dp else if (drill.both) 150.dp else if (xr != null) 196.dp else 84.dp).background(if (m) Lime else Glass, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val e = g.shots.lastOrNull(); Num(if (!m) "ERROU" else if (drill.versus && e != null) "CESTA +${e.worth}" else "CESTA!", Big.FLASH, if (m) Dark else Color.White)
                        if (drill.versus) e?.open?.let { Text(if (it) "Livre" else "Marcado", color = if (m) Dark else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                        if (drill.both) g.shots.lastOrNull()?.let { Text(g.name(it.who), color = if (m) Dark else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                        g.shots.lastOrNull()?.shot?.let { s -> if (s.x != null && s.y != null && s.spot != null) Text("%s, %.1f m".format(Spot.at(Pt(s.x, s.y)).label, hypot(s.x, s.y)), color = if (m) Dark else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        if (store.sideView) last?.releaseAngle?.let { Text("Saída a %.0f°".format(it), color = if (m) Dark else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } } }
                }
                else -> {}
            }
            if (final) game?.let { g -> DuelEnd(g, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.Center), { done(g.firstSession) }) { done(null) } }
            recNote?.let { Text(it, Modifier.align(Alignment.TopCenter).padding(top = 44.dp).background(Glass, Round).padding(horizontal = 14.dp, vertical = 8.dp), Color.White, fontSize = 14.sp) }
            error?.let { Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Note("Não deu certo", it); BigButton("Voltar", Modifier.padding(top = 14.dp)) { done(null) } } }
        }
    }
    if (askEnd) AlertDialog({ askEnd = false }, { TextButton({ askEnd = false; game?.finish(); if (game?.shots.isNullOrEmpty()) done(null) }) { Text("Encerrar") } },
        dismissButton = { TextButton({ askEnd = false }) { Text("Continuar") } }, title = { Text("Encerrar o treino?") }, text = { Text("O que já foi contado fica salvo no histórico.") })
}

private fun misses(n: Int) = "$n ${if (n == 1) "erro" else "erros"}"

/** Fim do desafio: os dois lado a lado e quem venceu. */
@Composable private fun DuelEnd(g: ShootGame, modifier: Modifier, mine: () -> Unit, close: () -> Unit) = Column(modifier.widthIn(max = 440.dp).background(Color(0xF20D0E10), RoundedCornerShape(20.dp)).padding(horizontal = 24.dp, vertical = if (wide()) 12.dp else 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val m = List(2) { i -> g.of(i).count { it.shot.made } }; val big = List(2) { g.tally(it) }; val vs = g.drill.versus
    Text(if (big[0] == big[1]) "Empate" else "${g.name(if (big[0] > big[1]) 0 else 1)} venceu", color = Color.White, style = MaterialTheme.typography.headlineSmall)
    // Só os números rolam: os botões ficam sempre à vista, também deitado.
    Row(Modifier.weight(1f, fill = false).fillMaxWidth().padding(top = if (wide()) 4.dp else 14.dp, bottom = if (wide()) 12.dp else 18.dp).verticalScroll(rememberScrollState())) { for (i in 0..1) { val l = g.of(i); val c = if (i == 0) Lime else Cyan; var best = 0; var n = 0; for (e in l) { n = if (e.shot.made) n + 1 else 0; best = maxOf(best, n) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(g.name(i), color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1); Num("${big[i]}", Big.COUNT / 2, c)
            if (vs) Text(if (big[i] == 1) "ponto" else "pontos", color = Color.White, fontSize = 14.sp)
            if (vs) Text(misses(g.missed(i)), Modifier.padding(top = 8.dp, bottom = 4.dp), Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("${m[i]} de ${l.size} arremessos", color = Color.White, fontSize = 14.sp); Text(if (l.isEmpty()) "–" else "${pct(m[i], l.size)}% de acerto", color = Color.White, fontSize = 14.sp); if (!vs) Text("melhor sequência: $best", color = Soft, fontSize = 13.sp)
            else { for ((n, o) in listOf("Livre" to true, "Marcado" to false)) g.guarded(i, o).let { (a, t) -> Text("$n: " + if (t == 0) "–" else "$a de $t", color = Soft, fontSize = 14.sp) }
                if (l.any { it.shot.x != null }) Box(Modifier.padding(top = 12.dp)) { MiniCourt(emptyList(), emptyMap(), null, l.map { it.shot }) } } } } }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { BigButton("Fechar", Modifier.weight(1f), strong = false) { close() }; if (g.of(g.me).isNotEmpty()) BigButton("Meus números", Modifier.weight(1.3f)) { mine() } }
}

/** Marca na imagem a bola e os jogadores reconhecidos. O aro não é marcado: basta o aviso de que foi encontrado. */
private fun DrawScope.found(s: Sight) { val kx = size.width / s.f.w; val ky = size.height / s.f.h; val t = 3.dp.toPx()
    for (p in s.players.filter { it.score > .4f }) { val a = Offset(p.x0 * kx, p.y0 * ky); val b = Offset(p.x1 * kx, p.y1 * ky); val l = minOf(b.x - a.x, b.y - a.y) * .28f
        for ((x, dx) in listOf(a.x to 1, b.x to -1)) for ((y, dy) in listOf(a.y to 1, b.y to -1)) { drawLine(Color.White, Offset(x, y), Offset(x + dx * l, y), t, StrokeCap.Round); drawLine(Color.White, Offset(x, y), Offset(x, y + dy * l), t, StrokeCap.Round) } }
    s.ball?.let { b -> drawCircle(Ball, maxOf(b.w * kx * .75f, 9.dp.toPx()), Offset(b.cx * kx, (b.y0 + b.y1) / 2 * ky), style = Stroke(t)) }
}

/** O que a câmera já reconheceu: aceso quando está na imagem. */
@Composable internal fun Scene3(s: Sight?, /** Nulo: a quadra não importa aqui. */ court: Boolean?, modifier: Modifier = Modifier) = Row(modifier.background(Glass, Round).padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(14.dp)) {
    for ((n, on) in listOfNotNull("Aro" to (s?.rim != null), "Bola" to (s?.ball != null), "Jogador" to (s?.players?.isNotEmpty() == true), court?.let { "Quadra" to it })) Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(11.dp)) { if (on) drawCircle(Lime) else drawCircle(Soft, size.width / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx())) }; Text(n, Modifier.padding(start = 6.dp), if (on) Color.White else Soft, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) } }

/** Aro ampliado, com a linha por cima, para acertar a marcação. */
@Composable private fun Loupe(b: Bitmap, l: Float, r: Float, y: Float, modifier: Modifier) { val img = remember(b) { b.asImageBitmap() }
    Canvas(modifier.size(132.dp).clip(Round).background(Color.Black)) {
        val side = ((r - l) * b.width * 2f).coerceIn(24f, minOf(b.width, b.height).toFloat()); val x0 = ((l + r) / 2 * b.width - side / 2).coerceIn(0f, b.width - side); val y0 = (y * b.height - side / 2).coerceIn(0f, b.height - side); val k = size.width / side
        drawImage(img, IntOffset(x0.toInt(), y0.toInt()), IntSize(side.toInt(), side.toInt()), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
        val yy = (y * b.height - y0.toInt()) * k; drawLine(Lime, Offset((l * b.width - x0.toInt()) * k, yy), Offset((r * b.width - x0.toInt()) * k, yy), 2.5.dp.toPx())
        drawRoundRect(Color.White, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()), style = Stroke(3.dp.toPx()))
    } }

/** Alças penduradas abaixo do aro, para o dedo não tapar o que se está mirando. */
@Composable private fun HoopMarker(l: Float, r: Float, y: Float, tap: (Float, Float) -> Unit, set: (Float, Float, Float) -> Unit) {
    val cur by rememberUpdatedState(Triple(l, r, y)); val put by rememberUpdatedState(set); val hit by rememberUpdatedState(tap)
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { o -> hit(o.x / size.width, o.y / size.height) } }.pointerInput(Unit) {
        var grab = 0; val drop = 64.dp.toPx(); val spread = 34.dp.toPx()
        detectDragGestures(onDragStart = { o ->
            val (a, b, c) = cur; val yy = (c * size.height + drop).coerceAtMost(size.height - spread); val m = 24.dp.toPx()
            val da = hypot(o.x - (a * size.width - spread).coerceAtLeast(m), o.y - yy); val db = hypot(o.x - (b * size.width + spread).coerceAtMost(size.width - m), o.y - yy)
            grab = if (minOf(da, db) > 44.dp.toPx()) 0 else if (da < db) 1 else 2
        }) { ch, d ->
            ch.consume(); val (a, b, c) = cur; val dx = d.x / size.width; val ny = (c + d.y / size.height).coerceIn(.02f, .95f)
            when (grab) {
                1 -> put((a + dx).coerceIn(0f, b - .012f), b, ny)
                2 -> put(a, (b + dx).coerceIn(a + .012f, 1f), ny)
                else -> { val m = dx.coerceIn(-a, 1f - b); put(a + m, b + m, ny) }
            }
        }
    }) {
        val drop = 64.dp.toPx(); val spread = 34.dp.toPx(); val yy = y * size.height
        val a = Offset(l * size.width, yy); val b = Offset(r * size.width, yy)
        drawLine(Dark, a, b, 6.dp.toPx()); drawLine(Lime, a, b, 3.dp.toPx())
        for ((p, s) in listOf(a to -1, b to 1)) {
            // Perto da borda da imagem, a alça fica do lado de dentro.
            val k = Offset((p.x + s * spread).coerceIn(24.dp.toPx(), size.width - 24.dp.toPx()), (p.y + drop).coerceAtMost(size.height - spread))
            drawLine(Lime, p, k, 2.dp.toPx()); drawCircle(Lime, 5.dp.toPx(), p, style = Stroke(2.dp.toPx())); drawCircle(Dark, 19.dp.toPx(), k); drawCircle(Lime, 16.dp.toPx(), k)
        }
    }
}

/** Quanto tempo o arco do arremesso decidido fica na tela: só o bastante para ver o resultado. */
/** Quanto o arco fica na tela depois de a bola cair. */
const val ARC_MS = 1000L

/** Arco da mão até passar pelo aro: corta o que vem depois (quique, rebote), em larguras de aro a partir do aro. */
fun cutAtRim(a: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
    if (a.size < 3) return a; val k = a.indices.minBy { a[it].second }
    val j = (k until a.size).firstOrNull { a[it].second > .6f } ?: return a
    return a.take(j + 1)
}

/** Lugar do arremesso na meia quadra do mapa, em frações da largura e da altura (mesmo desenho de CourtMap). */
fun mapPoint(s: SavedShot): Pair<Float, Float>? = if (s.x != null && s.y != null) ((7.5f - s.x) / 15f).coerceIn(.03f, .97f) to ((s.y + 1.575f) / 15f * 1.15f).coerceIn(.04f, .96f)
    else s.spot?.let { it.x to it.y }

/** Placar compacto: acertos sobre o total e, ao lado, a porcentagem e a sequência. */
@Composable private fun Score(made: Int, of: Int, pct: Int?, note: String, hot: Boolean, fire: Boolean, modifier: Modifier = Modifier) =
    Row(modifier.background(Glass, RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.Bottom) { Num("$made", Big.SCORE, Lime); Num("/$of", 20, Color.White.copy(alpha = .72f), Modifier.padding(start = 1.dp, bottom = 3.dp)) }
        Box(Modifier.padding(horizontal = 12.dp).size(1.dp, 30.dp).background(Color.White.copy(alpha = .16f)))
        Column { Text(pct?.let { "$it%" } ?: "–", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(note, color = if (hot) Ball else Soft, fontSize = 12.sp, fontWeight = if (hot) FontWeight.SemiBold else FontWeight.Normal) }
        if (fire) FlameIcon(Modifier.padding(start = 10.dp).size(22.dp, 28.dp))
    }

/** Placar do Desafio de 3 pontos: total e o carrinho da vez, com a bola de ouro no fim. */
@Composable private fun Rack(g: ShootGame, modifier: Modifier) = Column(modifier.background(Glass, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
    Row(verticalAlignment = Alignment.Bottom) { Num("${g.points}", Big.SCORE, Lime); Text(if (g.points == 1) "ponto" else "pontos", Modifier.padding(start = 6.dp, bottom = 5.dp), Color.White, fontSize = 14.sp); if (g.run >= Fire.STREAK) FlameIcon(Modifier.padding(start = 10.dp).size(20.dp, 26.dp)) }
    val from = (if (g.finished || g.shots.size >= Contest.RACKS * Contest.BALLS) (g.shots.size - 1).coerceAtLeast(0) else g.shots.size) / Contest.BALLS * Contest.BALLS
    Canvas(Modifier.padding(top = 6.dp).size(124.dp, 22.dp)) { rackBalls(g.shots.drop(from).map { it.shot.made }, Offset(0f, size.height / 2), size.width / 5) }
}
/** Cinco bolas em fila: cheia e verde = entrou, vazada = errou, cor da bola = ainda por arremessar. */
fun DrawScope.rackBalls(made: List<Boolean>, at: Offset, step: Float) { for (i in 0 until Contest.BALLS) { val c = at + Offset(step * (i + .5f), 0f); val r = step * .38f; val gold = Contest.gold(i)
    if (i < made.size) { if (made[i]) { drawCircle(Make, r, c); if (gold) drawCircle(Gold, r, c, style = Stroke(r * .3f)) } else drawCircle(if (gold) Gold else Miss, r * .8f, c, style = Stroke(r * .3f), alpha = .8f) }
    else { drawCircle(if (gold) Gold else Ball, r, c); drawLine(Dark, c - Offset(r, 0f), c + Offset(r, 0f), r * .14f); drawLine(Dark, c - Offset(0f, r), c + Offset(0f, r), r * .14f) } } }

/** Bola em chamas desenhada em volta de [c], com raio [r], indo na direção [d]. */
fun DrawScope.onFire(c: Offset, r: Float, d: Offset) {
    drawCircle(Color(0xFFFF7A1A), r * 2.3f, c, alpha = .22f); drawCircle(Color(0xFFFFC233), r * 1.5f, c, alpha = .3f)
    for (f in Fire.flames(c.x, c.y, r, d.x, d.y, SystemClock.uptimeMillis())) drawCircle(Color(f.color), f.r, Offset(f.x, f.y), alpha = f.alpha)
    drawCircle(Color(0xFFFFF4B0), r * 1.05f, c, style = Stroke(r * .22f), alpha = .85f)
}

/** Chaminha animada ao lado do placar enquanto a bola está em chamas. */
@Composable private fun FlameIcon(modifier: Modifier) {
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { t = SystemClock.uptimeMillis(); delay(40) } }
    Canvas(modifier) { val r = size.width * .2f; val c = Offset(size.width / 2, size.height * .78f)
        for (f in Fire.flames(c.x, c.y, r, 0f, 1f, t)) drawCircle(Color(f.color), f.r, Offset(f.x, f.y), alpha = f.alpha) }
}

/** Menu do treino: o botão redondo e, aberto, as opções para o lado. Já aparece antes de o treino começar
 * (procurando o aro, ajustando a linha, contagem), para ligar a gravação e o arco antes do primeiro arremesso. */
@Composable fun ShootMenu(store: Store, recording: Boolean, endLabel: String, before: Boolean = false, rec: () -> Unit, end: () -> Unit, more: @Composable RowScope.() -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        MenuButton(open, recording) { open = !open }
        // Os botões ficam guardados e abrem para o lado, deixando a imagem livre.
        AnimatedVisibility(open, enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(), exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut()) {
            Row(Modifier.padding(start = 8.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                GlassButton(endLabel) { end() }
                GlassButton(if (!recording) "Gravar treino" else if (before) "Gravação ligada" else "Parar gravação", on = recording) { rec() }
                more()
                GlassButton("Arco", on = store.showArc) { store.showArc = !store.showArc }
                GlassButton(if (store.arcHistory) "Histórico de arcos: sim" else "Histórico de arcos: não", on = store.arcHistory) { store.arcHistory = !store.arcHistory }
            }
        }
    }
}

/** Gravar à vista: bola vermelha para começar; gravando, quadrado vermelho para parar, com o tempo. [sec] nulo: ainda não começou. */
@Composable fun RecButton(recording: Boolean, sec: Int?, modifier: Modifier = Modifier, /** Vídeo do treino inteiro ou só dos lances; [swap] troca, e só antes de gravar. */ all: Boolean = false, swap: (() -> Unit)? = null, click: () -> Unit) = Column(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
  if (swap != null) Column(Modifier.clip(RoundedCornerShape(12.dp)).background(Glass).clickable(onClickLabel = "Trocar o que fica no vídeo", onClick = swap).widthIn(min = 72.dp).heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.Center, Alignment.CenterHorizontally) { Text("Vídeo", color = Soft, fontSize = 12.sp, lineHeight = 15.sp); Text(if (all) "Inteiro" else "Só lances", color = Color.White, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold) }
  Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Glass)
    .clickable(onClickLabel = if (recording) "Parar a gravação" else "Gravar este exercício") { click() }.padding(horizontal = 10.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val red = Color(0xFFFF3B30)
    Box(Modifier.size(46.dp), Alignment.Center) { Canvas(Modifier.fillMaxSize()) { drawCircle(Color.White, size.minDimension / 2, style = Stroke(3.dp.toPx()))
        if (recording) { val q = size.minDimension * .34f; drawRoundRect(red, Offset(center.x - q / 2, center.y - q / 2), Size(q, q), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())) }
        else drawCircle(red, size.minDimension * .34f) } }
    Text(if (!recording) "Gravar" else if (sec == null) "Ligada" else "%d:%02d".format(sec / 60, sec % 60), Modifier.padding(top = 4.dp), Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    if (recording && sec != null) Text("Parar", color = red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
  } }

/** Botão redondo do menu: três traços fechado, um X aberto; ponto vermelho enquanto grava. */
@Composable private fun MenuButton(open: Boolean, recording: Boolean, click: () -> Unit) = Box(Modifier.size(48.dp).clip(CircleShape).background(if (open) Color.White else Glass).clickable(onClickLabel = if (open) "Fechar menu" else "Abrir menu") { click() }, Alignment.Center) {
    Canvas(Modifier.size(20.dp)) { val c = if (open) Dark else Color.White; val t = 2.2.dp.toPx(); val w = size.width
        if (open) { drawLine(c, Offset(2f, 2f), Offset(w - 2f, w - 2f), t, StrokeCap.Round); drawLine(c, Offset(w - 2f, 2f), Offset(2f, w - 2f), t, StrokeCap.Round) }
        else for (k in 0..2) { val y = w * (.2f + .3f * k); drawLine(c, Offset(1f, y), Offset(w - 1f, y), t, StrokeCap.Round) } }
    if (recording && !open) Canvas(Modifier.align(Alignment.TopEnd).padding(9.dp).size(9.dp)) { drawCircle(Color(0xFFFF3B30)) }
}

@Composable private fun BoxScope.Hud(g: ShootGame, store: Store, drill: Drill, camera: Boolean, left: Int?, wide: Boolean, recording: Boolean, rec: () -> Unit, end: () -> Unit) {
    var fix by remember { mutableStateOf(false) }; var place by remember { mutableStateOf(false) }
    if (drill.both) Row(Modifier.align(Alignment.TopStart).background(Glass, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(if (drill.versus) 34.dp else 20.dp)) { for (i in 0..1) { val l = g.of(i); val m = l.count { it.shot.made }; val c = if (i == 0) Lime else Cyan
        // 1 contra 1: pontos e erros de cada um, os dois legíveis de longe.
        if (drill.versus) Column { Row(verticalAlignment = Alignment.CenterVertically) { Text(g.name(i), Modifier.widthIn(max = 110.dp), c, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); if (g.run(i) >= Fire.STREAK) FlameIcon(Modifier.padding(start = 6.dp).size(12.dp, 16.dp)) }
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(14.dp)) { Column { Num("${g.pts(i)}", Big.SCORE, c); Text(if (g.pts(i) == 1) "ponto" else "pontos", color = Color.White, fontSize = 12.sp) }; Column { Num("${g.missed(i)}", Big.SCORE, Color.White); Text(if (g.missed(i) == 1) "erro" else "erros", color = Color.White, fontSize = 12.sp) } } }
        else Column { Row(verticalAlignment = Alignment.CenterVertically) { Num("${g.tally(i)}", Big.SCORE, c); if (g.run(i) >= Fire.STREAK) FlameIcon(Modifier.padding(start = 6.dp).size(18.dp, 24.dp)) }
            Text(g.name(i), Modifier.widthIn(max = 110.dp), c, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Text(misses(l.size - m) + if (l.isEmpty()) "" else " · ${pct(m, l.size)}%", color = Color.White, fontSize = 12.sp) } } }
    else if (drill.duel) Row(Modifier.align(Alignment.TopStart).background(Glass, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(18.dp)) { for (i in 0..1) { val on = g.turn == i && !g.finished
        Column { Num("${g.of(i).count { it.shot.made }}", Big.STAT, if (on) Lime else Color.White); Text(g.name(i), color = if (on) Lime else Soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) } } }
    else if (drill.contest) Rack(g, Modifier.align(Alignment.TopStart))
    else Score(g.made, drill.shots ?: g.shots.size, if (g.shots.isEmpty()) null else pct(g.made, g.shots.size),
        if (g.run >= Fire.STREAK) "Em chamas · ${g.run}" else if (g.run >= 2) "${g.run} seguidas" else "${g.missed} ${if (g.missed == 1) "erro" else "erros"}", g.run >= 2, g.run >= Fire.STREAK, Modifier.align(Alignment.TopStart))
    Column(Modifier.align(Alignment.TopEnd), Arrangement.spacedBy(8.dp), Alignment.End) {
        if (left != null) ScoreBox("%d:%02d".format(left / 60, left % 60), size = Big.SCORE, color = if (left <= 5) Color(0xFFFF7B72) else Color.White)
        if (drill.route.isNotEmpty()) { val m = g.shots.filter { it.shot.spot != null }.groupBy { it.shot.spot!! }.mapValues { e -> e.value.count { it.shot.made } to e.value.size }
            Column(Modifier.background(Glass, RoundedCornerShape(16.dp)).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) { MiniCourt(drill.route, m, g.spot, g.shots.map { it.shot }); Text(g.spot?.label ?: "", Modifier.padding(top = 4.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) } }
        else if (g.shots.any { it.shot.x != null }) { val s = g.shots.last { it.shot.x != null }.shot
            Column(Modifier.background(Glass, RoundedCornerShape(16.dp)).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) { MiniCourt(emptyList(), emptyMap(), null, g.shots.map { it.shot }); Text("%.1f m".format(hypot(s.x!!, s.y!!)), Modifier.padding(top = 4.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) } }
    }
    var open by remember { mutableStateOf(false) }
    Column(Modifier.align(Alignment.BottomStart), Arrangement.spacedBy(8.dp)) {
        if (camera && store.mini && !drill.duel && !fix) Mini(drill)
        if (fix) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            if (drill.both) { if (!g.closed) for (i in 0..1) { GlassButton("+ Cesta ${g.name(i)}") { g.add(true, by = i) }; GlassButton("+ Erro ${g.name(i)}") { g.add(false, by = i) } }; if (g.shots.isNotEmpty()) GlassButton("Era do outro") { g.swapLast() } }
            else { GlassButton("+ Cesta") { g.add(true) }; GlassButton("+ Erro") { g.add(false) } }
            if (g.shots.isNotEmpty()) { GlassButton("Trocar último") { g.flipLast() }; GlassButton("Apagar último") { g.dropLast() }
                // Por último, porque só existe depois de uma cesta: assim os outros botões não mudam de lugar.
                g.shots.last().takeIf { drill.versus && it.shot.made }?.let { e -> GlassButton(if (e.far) "Valia 1" else "Valia 2") { g.worthLast() } } }
        }
        ShootMenu(store, recording, "Encerrar", rec = rec, end = end) {
            GlassButton("Corrigir", on = fix) { fix = !fix }
            if (drill.route.isEmpty() && !drill.duel) GlassButton(g.spot?.label ?: "Posição") { place = true }
        }
    }
    if (place) AlertDialog({ place = false }, { TextButton({ g.pick(null); place = false }) { Text("Automática") } }, title = { Text("De onde vai arremessar?") }, text = { CourtMap(emptyMap(), g.spot) { g.pick(it); place = false } })
}
