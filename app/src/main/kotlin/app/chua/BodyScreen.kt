package app.chua

import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.min

fun Tint.color() = when (this) { Tint.LIME -> Lime; Tint.CYAN -> Cyan; Tint.RED -> Color(0xFFFF4D4D); Tint.AMBER -> Color(0xFFFFC23D); Tint.GREEN -> Color(0xFF3BE37A); Tint.WHITE -> Color.White }

/** Texto que salta no lugar do toque: "+8". */
private class Pop(val at: Pt, val text: String, val color: Color, val born: Long, /** Rendeu pontos: ganha um anel na cor do ganho. */ val good: Boolean = text.startsWith("+"), val life: Int = 900)

/** Um jogador na frente da câmera: o rastreador, as regras e o que desenhar. */
private class Seat(val drill: Drill, val player: Player, val coach: Coach, val cheer: Cheer?, val left: Boolean) {
    val leaps = Leaps(); private var lap: app.chua.core.Lap? = null; private var goodAt = 0L
    var game: MoveGame? = null; var body by mutableStateOf<Body?>(null); var ratio = 9f / 16
    val pops = ArrayList<Pop>(); var banner = ""; var bannerAt = 0L; var lostAt = 0L
    fun feed(b: Body?, t: Long, now: Long, voice: Boolean) {
        val g = game ?: return; g.ratio = ratio
        if (b != null) lostAt = 0L else if (lostAt == 0L) lostAt = now
        val ps = b?.pose(ratio); if (BuildConfig.TEST && drill.mode == Mode.SHOW && ps != null) android.util.Log.d("Rastro", "P $t ${if (b.ball) 1 else 0} " + (0..32).mapNotNull { i -> ps[i]?.let { q -> "$i:%.4f:%.4f".format(java.util.Locale.US, q.x, q.y) } }.joinToString(" "))
        val before = g.hits; val events = g.step(t, ps, b?.ball == true); val reps = counts(g.current); val new = g.lap !== lap; if (new) { lap = g.lap; leaps.set(0f); cheer?.start(now) }
        // Repetição: um salto por movimento certo. Nos de pontos, o ganho sai de onde foi feito.
        if (reps && g.hits > before && !(g.current == Mode.PLANK && g.lap.hits % 2 == 1)) leaps.add(if (g.current == Mode.PLANK) "+1 s" else "+${g.hits - before}", (g.hits - before).toFloat(), if (cheer == null) Offset(if (left) .25f else .75f, .3f) else null, now)
        val w = ratio * (if (cheer == null) 2 else 1); val dx = if (cheer == null && !left) .5f else 0f
        if (g.hits > before) cheer?.good(now, null) else if (events.none { it is Ev.Miss || it is Ev.Bad }) cheer?.idle(now, g.fix)
        for (e in events) when (e) {
            is Ev.Hit -> if (drill.mode == Mode.SHOW) { pops += Pop(e.at, if (e.name.isEmpty()) "+${e.points}" else "${e.name.uppercase()} +${e.points}", e.tint.color(), now, true, if (e.name.isEmpty()) 450 else 900); if (e.name.isNotEmpty()) coach.hit(e.tint == Tint.CYAN) }
                else { if (!reps) leaps.add("+${e.points}", e.points.toFloat(), Offset((e.at.x / w + dx).coerceIn(.12f, .88f), e.at.y.coerceIn(.12f, .85f)), now); coach.hit(e.points >= 8) }
            is Ev.Miss -> { if (BuildConfig.TEST) android.util.Log.d("Rastro", "E $t ${e.fix}"); coach.bad(); cheer?.bad(now, e.fix) }
            is Ev.Bad -> { cheer?.bad(now, null); pops += Pop(e.at, if (e.points == 0) "não valeu" else "${e.points}", Color(0xFFFF7B72), now); coach.bad() }
            is Ev.Gone -> pops += Pop(e.at, if (g.targets.any { it.moving } || drill.group == Group.FALL) "Caiu" else "Tarde", Soft, now)
            is Ev.Bounce -> Unit
            is Ev.Level -> { show(if (drill.mode == Mode.SHOW) "×${e.n}" else "Nível ${e.n}", now); coach.level() }
            is Ev.Jump -> { show("%.0f cm".format(e.cm), now); coach.make(); if (voice) coach.say("%.0f centímetros".format(e.cm)) }
            is Ev.Cue -> if (voice && cheer?.busy(now) != true) coach.say(e.text)
            is Ev.Say -> { if (drill.mode != Mode.SPELL) show(e.text, now); if (voice) { coach.say(e.text); cheer?.hold(e.text, now) } }
        }
        pops.removeAll { now - it.born > 900 }
    }
    fun settle(now: Long) { val g = game ?: return; leaps.tick(now, if (g.mode == Mode.SHOW || g.mode == Mode.JUMP) g.score else total(drill, g)) }
    private fun show(s: String, now: Long) { banner = s; bannerAt = now }
}

private fun needs(d: Drill) = d.mode in MoveGame.FEET && d.mode != Mode.JACKS && d.mode != Mode.KNEES
private fun need(d: Drill) = if (needs(d)) Moves.Body.FEET else Moves.Body.KNEES
/** Exercícios feitos no lugar: em pé, o celular pega o corpo todo de bem mais perto. */
val STILL = setOf(Mode.JACKS, Mode.KNEES, Mode.QUICK, Mode.SQUATJUMP, Mode.BURPEE, Mode.STARTER, Mode.JUMP, Mode.RHYTHM, Mode.HEIGHTS, Mode.LEVELS, Mode.SHOW)
/** O número grande é a contagem de movimentos certos; nos outros, são os pontos. */
private fun counts(m: Mode?) = m in REPS || m in setOf(Mode.RHYTHM, Mode.HEIGHTS, Mode.SLIDE, Mode.PLANK, Mode.PUSHUP)
/** O total do exercício de agora: num circuito, recomeça em cada um. */
private fun total(d: Drill, g: MoveGame) = if (counts(g.current)) g.lap.hits.toFloat() else g.score

/** Treinos com a câmera da frente. [video] só existe na versão de teste, no lugar da câmera. */
@Composable fun BodyScreen(drill: Drill, player: Player, video: Uri?, store: Store, coach: Coach, autoRec: Boolean = false, again: () -> Unit, past: () -> Unit, story: (Long) -> Unit, done: () -> Unit) {
    val ctx = LocalContext.current; val two = drill.duel; val measure = rememberTextMeasurer()
    var count by remember { mutableIntStateOf(-1) }; var live by remember { mutableStateOf(false) }; var over by remember { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(drill.seconds ?: 0) }; var error by remember { mutableStateOf<String?>(null) }; var record by remember { mutableStateOf(false) }; var saved by remember { mutableStateOf<Long?>(null) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }; var tick by remember { mutableIntStateOf(0) }
    val seats = remember { List(if (two) 2 else 1) { Seat(drill, player, coach, if (two) null else Cheer(store, coach), it == 0) } }
    val clock = rememberClock()
    val rotation = rememberRotation(); KeepScreen(); val wide = wide()
    // Hora do último quadro e quando ele chegou: o relógio da câmera nem sempre é o do sistema.
    val time = remember { LongArray(2) }
    /** Tempo parado na pergunta de sair: não conta para o exercício. */ val held = remember { LongArray(1) }; var quit by remember { mutableStateOf(false) }
    fun now() = time[0] + (SystemClock.elapsedRealtime() - time[1]).coerceIn(0, 400) - held[0]
    /** Show de drible: na contagem a pessoa olha para a tela, e isso vira a referência de cabeça erguida. */ val face = remember { java.util.Collections.synchronizedList(ArrayList<Float>()) }
    val trackers = remember { seats.map { s -> BodyTracker(watchBall = true) { b ->
        s.body = b; if (!live && count > 0 && drill.mode == Mode.SHOW) b?.pose(s.ratio)?.let(Head::drop)?.let { face += it }; if (live && !quit) { s.feed(b, b?.let { it.tMs - held[0] } ?: now(), SystemClock.elapsedRealtime(), store.voice); tick++ } } } }
    DisposableEffect(Unit) { onDispose { trackers.forEach { it.close() } } }
    /** Show de drible: acha a bola perto do corpo, para saber em que mão ela está. Mão livre balançando não é drible. */ val vision = remember { if (drill.mode == Mode.SHOW) BallEye(ctx) else null }
    DisposableEffect(Unit) { onDispose { vision?.close() } }
    fun findBall(f: Frame) { val v = vision ?: return; if (!live || quit) return; val s = seats[0]; v.look(f, s.body, s.ratio) { t, p -> s.game?.show?.saw(t - held[0], p) } }
    val reel = rememberReel(coach, autoRec && video == null)
    fun onFrame(f: Frame) {
        time[0] = f.tMs; time[1] = SystemClock.elapsedRealtime(); reel.film(f, seats[0].game?.let { g -> if (drill.mode == Mode.JUMP) "%.0f".format(g.score) to "cm, o melhor" else "${total(drill, g).toInt()}" to (if (counts(g.current)) g.current.demo().unit else drill.name) })
        // Espelhado: quem está à esquerda na tela está na metade direita da imagem.
        if (two) { val h = f.w / 2; seats[0].ratio = h / f.h.toFloat(); seats[1].ratio = seats[0].ratio; trackers[0].offer(f.part(f.w - h, h)); trackers[1].offer(f.part(0, h)) }
        else { seats[0].ratio = f.w.toFloat() / f.h; trackers[0].offer(f); findBall(f) }
    }
    if (video != null) LaunchedEffect(video) { withContext(Dispatchers.Default) { VideoFrames(ctx, video).read(false, gap = 32) { f -> trackers.forEach { it.rest(2000) }; vision?.let { v -> while (v.busy && isActive) Thread.sleep(5) }; onFrame(f); picture = f.toBitmap(null); isActive && !over }; time[0] = Long.MAX_VALUE / 4 } }
    /** Vídeo de teste: o relógio do exercício é o do vídeo, para o resultado não depender da velocidade do aparelho. */ fun raw() = if (video != null) time[0] else SystemClock.elapsedRealtime()
    fun clock() = raw() - held[0]

    val floor = drill.mode in MoveGame.FLOOR
    fun ready(s: Seat) = if (two || floor) s.body.let { it != null && it.trunk && (!needs(drill) || it.feet) } else Aim.of(s.body, need(drill)) == null
    val seen = seats.all(::ready)
    // Começa sozinho: o jogador está longe do celular e não consegue tocar na tela.
    LaunchedEffect(seen, live, over) {
        if (live || over) return@LaunchedEffect
        if (!seen && !(floor && count > 0)) { delay(350); count = -1; return@LaunchedEffect }
        if (count < 0 && !floor && !two && store.voice) coach.say(Aim.READY)
        if (count < 0) count = if (floor) 8 else 3 // no chão, dá tempo de se deitar
        while (count > 0) { coach.tick(); delay(1000); count-- }
        seats.forEach { it.game = MoveGame(drill.mode!!, it.ratio, player.heightCm, level = synchronized(face) { face.sorted() }.let { l -> if (l.size < 8) null else l[l.size / 2] }, seconds = drill.seconds ?: 30) }
        coach.go(); live = true
    }
    val aim = if (two || floor) null else Aim.of(seats[0].body, need(drill)); val want by rememberUpdatedState(aim)
    LaunchedEffect(live, over) { if (two || floor) return@LaunchedEffect; var was = ""; while (!live && !over) { delay(if (was.isEmpty()) 2_500 else 5_000); want?.let { if (count < 0 && store.voice && (it !== Aim.LOST || was.isEmpty())) { coach.say(it.voice); was = it.voice } } } }
    LaunchedEffect(live) {
        if (!live) return@LaunchedEffect
        val t0 = clock(); val end = t0 + (drill.seconds ?: if (drill.mode == Mode.SURVIVE) 900 else 120) * 1000L; val g = seats[0].game!!; var spent = false; var last = raw()
        while (clock() < end && !g.done && (drill.shots == null || g.jumps.size < drill.shots)) { delay(100); val r = raw(); if (quit && r - last < 5_000) held[0] += r - last; last = r; if (quit) continue; if (!spent && clock() - t0 >= GRACE * 1000L) { spent = true; store.spend(drill.id) }; val was = left; left = ((end - clock() + 999) / 1000).toInt().coerceAtLeast(0)
            if (drill.seconds != null && left != was && left in 1..3) coach.tick() }
        val best = Progress(store, player).best(drill); live = false; over = true; coach.end(); reel.stop()
        val score = g.score; val jump = drill.mode == Mode.JUMP
        record = !two && (drill.chosen == null || drill.mode == Mode.SHOW || drill.chosen <= (Drills.byId(drill.id).seconds ?: Int.MAX_VALUE)) && score > 0 && best != null && score > best
        coach.say(if (two) verdict(seats) else if (jump) "Melhor salto, %.0f centímetros".format(score) else "Fim. ${score.toInt()} pontos${if (record) ". Novo recorde!" else ""}")
        if (score > 0) { val id = store.startSession(player.id, drill.id); store.endSession(id, ((clock().coerceAtMost(end) - t0) / 1000).toInt(), score, (facts(drill, g).map { "${it.first}|${it.second}" } + rows(drill, g).map { it.save() }).joinToString(";")); if (!two) saved = id }
    }
    // Valendo, sair pergunta antes: um toque sem querer não joga o exercício fora.
    fun leave() { if (live) quit = true else done() }
    BackHandler { leave() }
    if (quit) androidx.compose.material3.AlertDialog({ quit = false }, { androidx.compose.material3.TextButton({ quit = false; done() }) { Text("Sair", color = Miss) } }, dismissButton = { androidx.compose.material3.TextButton({ quit = false }) { Text("Continuar") } }, title = { Text("Sair do exercício?") }, text = { Text("Se sair agora, este exercício não entra no histórico." + if (store.counted(drill.id)) USED else "") })
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        Box(Modifier.aspectRatio(picture?.let { it.width.toFloat() / it.height } ?: if (rotation == 0 || rotation == 2) 9f / 16 else if (two) 16f / 9 else 4f / 3)) {
            if (video == null) CameraBox(true, 1f, rotation, {}, { error = it }, body = !two, onFrame = ::onFrame)
            else picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().scale(-1f, 1f), contentScale = ContentScale.FillBounds) }
            Canvas(Modifier.fillMaxSize()) {
                clock.value; tick; val wide = size.width / seats.size; if (live) seats.forEach { it.settle(SystemClock.elapsedRealtime()) }
                seats.forEachIndexed { i, s -> translate(i * wide) {
                    if (store.showSkeleton) s.body?.let { skeleton(it, true, wide) }
                    if (live) s.game?.let { play(it, s, wide, now(), measure) }
                } }
                if (two) drawLine(Color.White, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3.dp.toPx())
            }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp)) {
            if (live) { tick; val g = seats[0].game!!
                if (two) { Row(Modifier.align(Alignment.BottomCenter).background(Glass, RoundedCornerShape(16.dp)).padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Num("${g.score.toInt()}", Big.LIVE, Lime); Num("  |  ", Big.SCORE, Soft); Num("${seats[1].game!!.score.toInt()}", Big.LIVE, Cyan) }
                    ScoreBox("%d:%02d".format(left / 60, left % 60), Modifier.align(Alignment.TopCenter), Color.White, Big.SCORE) }
                else {
                    if (g.show != null) Column(Modifier.align(Alignment.TopStart), Arrangement.spacedBy(8.dp)) { ScoreBox("${g.score.toInt()}", under = "pontos"); Times(g.show!!) }
                    else if (drill.mode == Mode.JUMP) ScoreBox("%.0f".format(g.score), Modifier.align(Alignment.TopStart), under = "cm, o melhor")
                    else Column(Modifier.align(Alignment.TopStart), Arrangement.spacedBy(8.dp)) { val c = counts(g.current); TotalBox(seats[0].leaps, clock, under = if (!c) "pontos, nível ${g.level}" else if (drill.mode == Mode.HEIGHTS) "dribles certos" else if (drill.mode == Mode.SLIDE) "travessias" else g.current.demo().unit, text = { if (g.current == Mode.PLANK) "${it.toInt() / 2}" else "${it.toInt()}" }); if (c || g.lap.faults.isNotEmpty()) WrongBox(g.lap.wrong) }
                    if (g.lives >= 0) Canvas(Modifier.align(Alignment.TopEnd).background(Glass, RoundedCornerShape(16.dp)).padding(14.dp).size(104.dp, 30.dp)) { for (i in 0..2) heartAt(Offset(size.width * (i + .5f) / 3, size.height / 2), size.height * .46f, if (i < g.lives) Color(0xFFFF4D6D) else Color.White.copy(alpha = .22f)) }
                    else if (g.show != null) Column(Modifier.align(Alignment.TopEnd), Arrangement.spacedBy(8.dp), Alignment.End) { ScoreBox("%d:%02d".format(left / 60, left % 60), color = if (left <= 5) Color(0xFFFF7B72) else Color.White, size = Big.SCORE); Posture(g.show!!) }
                    else ScoreBox(if (drill.seconds != null) "%d:%02d".format(left / 60, left % 60) else "${(g.jumps.size + 1).coerceAtMost(drill.shots!!)}/${drill.shots}", Modifier.align(Alignment.TopEnd), if (drill.seconds != null && left <= 5) Color(0xFFFF7B72) else Color.White, Big.SCORE)
                    if (drill.mode in MoveGame.SPAN) Tag(MoveGame.NAMES[g.current].orEmpty(), Modifier.align(Alignment.TopCenter))
                    g.part?.let { p -> ScoreBox("${p.left}", Modifier.align(Alignment.TopCenter), if (p.rest) Cyan else Lime, Big.SCORE, under = if (p.rest) "descanse" else p.name.removePrefix("Mão ").replaceFirstChar { it.uppercase() }) }
                    Row(Modifier.align(Alignment.BottomEnd), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                        if (g.usesBall) ScoreBox("${g.pace}", size = Big.STAT, color = if (g.pace >= 120) Lime else Color.White, under = "dribles/min")
                        val row = if (drill.mode in MoveGame.SPAN) g.lap.run else g.streak; if (row >= 3 && g.show == null) ScoreBox("$row×", size = Big.STAT, color = Ball, under = "seguidos") }
                }
                val lost = seats.firstOrNull { it.lostAt > 0 && SystemClock.elapsedRealtime() - it.lostAt > 1200 }
                if (lost != null) Note(if (!two) "Não estou vendo você" else if (lost === seats[0]) "Não estou vendo ${player.name}" else "Não estou vendo $RIVAL", if (two) "Volte para o meio da sua metade." else "Volte para o meio da imagem.", Modifier.align(HIGH))
                else if (g.show != null) { if (g.dribbles == 0 && (drill.seconds ?: 0) - left > 4) Note("Comece a driblar", "Qualquer mão vale. Os pontos aparecem na bola.", Modifier.align(HIGH)) }
                else if (g.usesBall && g.mode != Mode.RHYTHM && g.mode != Mode.HEIGHTS && g.dribbles == 0 && (drill.seconds ?: 0) - left > 6) Note("Drible!", "Sem driblar, os alvos demoram e valem só 2.", Modifier.align(Alignment.BottomCenter).padding(bottom = 76.dp))
            }
            if (!live && !over && error == null) {
                if (count > 0) Num("$count", Big.COUNT, Lime, Modifier.align(Alignment.Center))
                else Note(if (two) "Um de cada lado" else if (floor) "Fique de lado" else aim?.text ?: Aim.READY,
                    if (two) (if (ready(seats[0]) && !ready(seats[1])) "Falta quem fica à direita. " else if (!ready(seats[0]) && ready(seats[1])) "Falta ${player.name}, à esquerda. " else "${player.name} fica à esquerda e o adversário, à direita. ") + (if (!wide) "Deite o celular para caberem os dois. " else "") + "Começa sozinho." else if (floor) "Deite o celular e apareça da cabeça aos pés, de lado para ele. Depois há 8 segundos para se posicionar." else "Apareça ${need(drill).text}. " + (if (drill.sideways && !wide) "Deitado, o celular pega mais espaço para os lados." else if (!drill.sideways && wide) "Em pé, o celular pega você de mais perto." else "Começa sozinho."), Modifier.align(HIGH))
            }
            if (!over) Column(Modifier.align(Alignment.BottomStart), Arrangement.spacedBy(8.dp)) { if (store.mini && !two && error == null) Mini(seats[0].game?.takeIf { live && drill.mode in MoveGame.SPAN }?.let { g -> tick; remember(g.current) { Drills.all.firstOrNull { it.mode == g.current } } } ?: drill); GlassButton("Sair") { leave() } }
            if (!over && error == null) Column(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(8.dp), Alignment.End) { if (!two) Helpers(store, coach = coach); if (video == null) RecButton(reel.on, if (reel.on) reel.sec else null, click = reel::toggle) }
            error?.let { Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Note("Câmera indisponível", it); BigButton("Voltar", Modifier.padding(top = 14.dp)) { done() } } }
        }
        if (!live && !over && error == null && !two && !floor) Edge(aim == null)
        if (live) seats.forEach { it.leaps.Draw(clock) }
        if (over) Result(drill, seats, record, again, past, saved?.let { id -> { story(id) } }, done)
    }
}

/** Metade da imagem, para dois jogadores. */
private fun Frame.part(x: Int, n: Int): Frame { fun cut(a: ByteArray) = ByteArray(n * h).also { for (j in 0 until h) System.arraycopy(a, j * w + x, it, j * n, n) }
    return Frame(n, h, cut(y), cut(u), cut(v), tMs) }

private fun verdict(s: List<Seat>): String { val a = s[0].game!!.score.toInt(); val b = s[1].game!!.score.toInt(); return if (a == b) "Empate" else "Vitória de ${if (a > b) s[0].player.name else RIVAL}" }
/** No duelo de reação, quem está treinando fica à esquerda: é dele o placar guardado. */
private const val RIVAL = "quem está à direita"

private val FALLING = setOf(Mode.CATCH, Mode.SURVIVE, Mode.RAIN, Mode.COLORS, Mode.SLICE, Mode.DODGE, Mode.BOUNCE, Mode.SUMS)

/** Contam movimentos inteiros, não toques. */
private val REPS = setOf(Mode.JACKS, Mode.KNEES, Mode.QUICK, Mode.SQUATJUMP, Mode.BURPEE, Mode.SHUTTLE, Mode.FOUR, Mode.LASER, Mode.SKATER, Mode.REBOUND, Mode.BURST, Mode.CIRCUIT, Mode.SITUP, Mode.BICYCLE, Mode.VUP, Mode.CLIMBER, Mode.CORE, Mode.STARTER)

/** Um resultado por exercício, quando se contam movimentos ou quando o treino junta vários. */
private fun rows(d: Drill, g: MoveGame): List<Row1> = if (d.mode !in MoveGame.SPAN && !counts(d.mode)) emptyList() else g.laps.filter { it.ms > 1_500 || it.hits > 0 }.map { l -> val c = counts(l.mode)
    Row1(if (d.mode in MoveGame.SPAN) MoveGame.NAMES[l.mode] ?: d.name else d.name, if (l.mode == Mode.PLANK) l.hits / 2 else if (c) l.hits else l.score.toInt(), 0, l.wrong, l.tip?.voice.orEmpty(), if (c) l.mode.demo().unit else "pontos") }
private fun facts(d: Drill, g: MoveGame): List<Pair<String, String>> = buildList {
    g.show?.let { s -> val sec = (d.seconds ?: 30).toFloat(); s.grade(sec)?.let { add("nota" to "%.1f de 10".format(java.util.Locale("pt", "BR"), it)) }; add("dribles" to "${s.beats}"); add("trocas de mão" to "${s.swaps}"); add("dribles sem parar" to "${s.bestChain}"); add("multiplicador" to "×${s.bestTimes}")
        for (p in s.parts(sec)) p.score?.let { add(p.name.lowercase() to "$it de 100") }; if (s.asked > 0) add("pedidos atendidos" to "${s.done} de ${s.asked}"); return@buildList }
    if (d.mode == Mode.JUMP) { g.jumps.forEachIndexed { i, v -> add("salto ${i + 1}" to "%.0f cm".format(v)) }; return@buildList }
    if (g.usesBall) add("dribles" to "${g.dribbles}")
    if (g.mode in FALLING) { add("pegos com a mão" to "${g.hits}"); if (g.mode != Mode.DODGE && g.mode != Mode.BOUNCE) add("caíram" to "${g.missed}") } else
    if (d.mode == Mode.PLANK) add("tempo firme" to "%d s".format(g.hits / 2)) else if (d.mode != Mode.RHYTHM) add((if (d.mode == Mode.SLIDE) "travessias" else if (d.mode == Mode.HEIGHTS) "na altura certa" else if (g.mode in REPS) "repetições" else if (d.mode == Mode.HURDLE) "barreiras" else if (d.mode == Mode.SPLIT) "arranques" else "toques") to "${g.hits}")
    add("melhor série" to "${g.best}")
    if (g.mode !in FALLING) g.reaction?.let { add("reação" to "%.2f s".format(it / 1000f)) }
    if (d.mode != Mode.SLIDE && d.mode != Mode.RHYTHM && d.mode != Mode.HEIGHTS) add("nível" to "${g.level}")
}

/** O boneco fazendo o exercício, pequeno, num canto que não cobre quem treina. Liga e desliga em Ajustes, Durante o treino. */
@Composable fun Mini(d: Drill, modifier: Modifier = Modifier) = MiniFrame("Miniatura: ${d.name}", modifier) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .98f, foot = .92f, small = true) }
@Composable fun MiniFrame(says: String, modifier: Modifier = Modifier, scene: @Composable () -> Unit) = Box(modifier.size(92.dp, 112.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, Color.White.copy(alpha = .28f), RoundedCornerShape(16.dp)).semantics { contentDescription = says }) { scene() }

/** Os avisos ficam acima do meio, longe dos botões da direita e do personagem. */
val HIGH = androidx.compose.ui.BiasAlignment(0f, -.45f)
@Composable fun Note(title: String, text: String, modifier: Modifier = Modifier) = Column(modifier.widthIn(max = 400.dp).background(Glass, Round).padding(horizontal = 22.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center); Text(text, Modifier.padding(top = 6.dp), Color.White, textAlign = TextAlign.Center, fontSize = 16.sp)
}

@Composable private fun Result(d: Drill, seats: List<Seat>, record: Boolean, again: () -> Unit, past: () -> Unit, story: (() -> Unit)?, done: () -> Unit) {
    val g = seats[0].game!!; val none = seats.all { it.game!!.score <= 0f }
    Column(Modifier.fillMaxSize().background(Ground.copy(alpha = .93f)).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(d.name.uppercase(), style = MaterialTheme.typography.headlineSmall, color = Soft)
        if (wide() && !none && seats.size == 1) Row(Modifier.padding(top = 10.dp).widthIn(max = 720.dp), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { if (d.stars.isNotEmpty()) Stars(d.starsFor(g.score), 30); Num("%.0f".format(g.score), Big.RESULT, Lime, Modifier.padding(top = 10.dp)); Text(if (d.mode == Mode.JUMP) "centímetros" else "pontos", color = Soft)
                if (record) Text("Novo recorde", Modifier.padding(top = 8.dp).background(Ball, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp), Dark, fontWeight = FontWeight.Bold) else d.stars.firstOrNull { it > g.score }?.let { Text("Próxima estrela: $it", Modifier.padding(top = 8.dp), Soft) } }
            if (g.show != null) ShowCard(g.show!!, d.seconds ?: 30, Modifier.weight(1.2f)) else Facts(facts(d, g), Modifier.weight(1.2f)) }
        else if (none) { Text("Nada foi contado", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            Text("Confira se o corpo aparece na imagem, com luz de frente, e se as mãos e a bola não saem do quadro.", Modifier.padding(top = 10.dp).widthIn(max = 420.dp), Soft, textAlign = TextAlign.Center) }
        else if (seats.size > 1) { Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) { Num("${g.score.toInt()}", Big.RESULT, Lime); Num("  |  ", Big.FLASH, Soft); Num("${seats[1].game!!.score.toInt()}", Big.RESULT, Cyan) }; Text(verdict(seats), style = MaterialTheme.typography.headlineLarge) }
        else {
            if (d.stars.isNotEmpty()) Stars(d.starsFor(g.score), 34, Modifier.padding(top = 22.dp))
            Num("%.0f".format(g.score), Big.RESULT, Lime, Modifier.padding(top = 18.dp)); Text(if (d.mode == Mode.JUMP) "centímetros" else "pontos", color = Soft, fontSize = 16.sp)
            if (record) Text("Novo recorde", Modifier.padding(top = 12.dp).background(Ball, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp), Dark, fontWeight = FontWeight.Bold)
            d.stars.firstOrNull { it > g.score }?.let { Text("Próxima estrela: $it", Modifier.padding(top = 12.dp), Soft) }
            if (g.show != null) ShowCard(g.show!!, d.seconds ?: 30, Modifier.padding(top = 26.dp).widthIn(max = 480.dp)) else Facts(facts(d, g), Modifier.padding(top = 26.dp).widthIn(max = 480.dp))
        }
        if (seats.size == 1) rows(d, g).let { l -> if (l.isNotEmpty()) { Text(if (l.size > 1) "Resultado de cada exercício" else "O que valeu", Modifier.padding(top = 24.dp, bottom = 8.dp), Ink, style = MaterialTheme.typography.titleLarge); Rows(l, Modifier.widthIn(max = 560.dp)) } }
        Row(Modifier.padding(top = if (wide()) 18.dp else 32.dp), Arrangement.spacedBy(12.dp)) { BigButton("Pronto", strong = false, click = done); BigButton("De novo", click = again) }
        if (story != null) GlassButton("Criar story do resultado", Modifier.padding(top = 12.dp), click = story)
        TextButton(past, Modifier.padding(top = 6.dp)) { Text("Ver histórico deste exercício", color = Color.White, fontSize = 15.sp) }
    }
}
/** Quanto vale cada movimento agora e o caminho até o próximo multiplicador. */
@Composable private fun Times(s: Show) = Row(Modifier.background(Glass, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp).semantics { contentDescription = "Multiplicador ${s.times}" }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    val c = if (s.times == 4) Lime else Color.White; Num("×${s.times}", Big.STAT, c)
    Canvas(Modifier.size(64.dp, 8.dp)) { val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2); drawRoundRect(Color.White.copy(alpha = .22f), cornerRadius = r); if (s.climb > .02f) drawRoundRect(c, size = Size((size.width * s.climb).coerceAtLeast(size.height), size.height), cornerRadius = r) } }

/** Joelhos e cabeça agora: aceso quando está certo, vazio quando não, apagado se a câmera não vê. */
@Composable private fun Posture(s: Show) = Column(Modifier.background(Glass, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
    for ((n, on) in listOf("Joelhos" to s.low, "Cabeça" to s.up)) Row(Modifier.semantics { contentDescription = "$n: ${if (on == null) "não vejo" else if (on) "certo" else "corrigir"}" }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(12.dp)) { if (on == true) drawCircle(Lime) else drawCircle(if (on == null) Soft else Color.White, size.width / 2 - 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())) }
        Text(n, color = if (on == true) Color.White else Soft, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) } }

/** A nota do Show de drible: de onde ela veio e o que treinar primeiro. */
@Composable private fun ShowCard(s: Show, seconds: Int, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().background(Card, Round).padding(20.dp), Arrangement.spacedBy(16.dp)) {
    val parts = s.parts(seconds.toFloat())
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Nota", Modifier.weight(1f), Soft); Num(s.grade(seconds.toFloat())?.let { "%.1f".format(java.util.Locale("pt", "BR"), it) } ?: "–", Big.STAT); Text("de 10", Modifier.padding(start = 6.dp), Soft, fontSize = 14.sp) }
    for (p in parts) Column { Row(verticalAlignment = Alignment.CenterVertically) { Text(p.name, Modifier.weight(1f), Ink); if (p.score == null) Text("não apareceu", color = Soft, fontSize = 14.sp) else Num("${p.score}", Big.ROW) }
        Canvas(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp)) { val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2); drawRoundRect(Raised, cornerRadius = r); p.score?.takeIf { it > 0 }?.let { drawRoundRect(if (it >= 75) Lime else Ball, size = Size((size.width * it / 100f).coerceAtLeast(size.height), size.height), cornerRadius = r) } } }
    Text(parts.filter { it.score != null }.minByOrNull { it.score!! }?.let { if (it.score!! >= 90) "Tudo em dia. Agora, mais rápido e por mais tempo." else it.tip } ?: "Drible por mais tempo para receber a nota.", color = Ink, fontSize = 15.sp)
    Text("${s.beats} dribles, ${s.swaps} ${if (s.swaps == 1) "troca" else "trocas"} de mão, ${s.done} de ${s.asked} pedidos", color = Soft, fontSize = 14.sp) }
@Composable fun Facts(l: List<Pair<String, String>>, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().background(Card, Round).padding(horizontal = 18.dp, vertical = 8.dp)) {
    l.forEach { (n, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(n.replaceFirstChar { it.uppercase() }, Modifier.weight(1f), Soft); Num(v, Big.ROW) } } }

/**
 * O padrão de todo texto que aparece por cima de um exercício, na demonstração e durante o treino: etiqueta escura de cantos redondos e letra do placar.
 * Exercício novo escreve sempre por aqui; só a letra dentro de um alvo usa [inside]. A etiqueta nunca sai da área: encolhe e se afasta da borda.
 * [room] = largura da área; [lit] = quantas letras do começo já foram feitas.
 */
internal fun DrawScope.words(m: TextMeasurer, s: String, c: Offset, sp: Float, color: Color, alpha: Float = 1f, room: Float = size.width, lit: Int = 0) {
    val t = buildAnnotatedString { withStyle(SpanStyle(color = Lime)) { append(s.take(lit)) }; append(s.drop(lit)) }; val edge = 4.dp.toPx()
    fun of(z: Float) = m.measure(t, TextStyle(color = color, fontFamily = Board, fontWeight = FontWeight.Bold, fontSize = z.sp), softWrap = false, maxLines = 1)
    var z = sp; var r = of(z); val most = room - edge * 2; val full = r.size.width + z.sp.toPx() * .8f; if (full > most) { z *= most / full; r = of(z) }
    val em = z.sp.toPx(); val w = r.size.width + em * .8f; val h = em * 1.42f
    val o = Offset((c.x - w / 2).coerceIn(edge, (room - edge - w).coerceAtLeast(edge)), (c.y - h / 2).coerceAtLeast(edge))
    drawRoundRect(Color(0xFF0D0F12), o, Size(w, h), androidx.compose.ui.geometry.CornerRadius(h * .28f), alpha = .8f * alpha)
    drawText(r, topLeft = o + Offset((w - r.size.width) / 2, (h - r.size.height) / 2), alpha = alpha)
}
/** A letra ou o número dentro de um alvo colorido: escura e sem etiqueta, porque o alvo já é o fundo. */
internal fun DrawScope.inside(m: TextMeasurer, s: String, c: Offset, sp: Float, color: Color = Dark, /** Largura do alvo: palavra comprida encolhe até caber. */ most: Float = Float.MAX_VALUE) {
    fun of(z: Float) = m.measure(s, TextStyle(fontFamily = Board, fontWeight = FontWeight.Bold, fontSize = z.sp), softWrap = false, maxLines = 1)
    val full = of(sp); val r = if (full.size.width > most) of(sp * most / full.size.width) else full
    drawText(r, color, c - Offset(r.size.width / 2f, r.size.height / 2f))
}
/** Complemento dos avisos de saída, no plano grátis. */
internal const val USED = " No plano grátis, ele já valeu como o desta semana."
/** As letras durante o treino: a ordem ou a pergunta, e o aviso que passa. */
private const val CALL = 34f
private const val NOTE = 24f

/** Treinos que dizem o que fazer agora, em letras grandes. */
private val CALLS = setOf(Mode.SQUATJUMP, Mode.BURPEE, Mode.SHADOW, Mode.LEVELS, Mode.SLIDE, Mode.BURST, Mode.HEIGHTS) + MoveGame.FLOOR

/** Tudo o que flutua sobre a imagem durante a partida. [w] = largura da área deste jogador. */
private fun DrawScope.play(g: MoveGame, s: Seat, w: Float, t: Long, m: TextMeasurer) {
    val h = size.height; fun px(p: Pt) = Offset(p.x * h, p.y * h)
    val wall = SystemClock.elapsedRealtime(); val unit = min(w, h)
    g.show?.let { z -> s.body?.pose(s.ratio)?.let { b -> // as pernas mostram, na hora, se a base está baixa
            val c = if (z.low == true) Lime else Color.White.copy(alpha = .55f); val e = (unit * .012f).coerceAtLeast(3f); for ((i, j) in listOf(23 to 25, 25 to 27, 24 to 26, 26 to 28)) { val a = b[i]; val o = b[j]; if (a != null && o != null) drawLine(c, px(a), px(o), e, androidx.compose.ui.graphics.StrokeCap.Round) }
            for (i in 25..28) b[i]?.let { drawCircle(c, e * 1.5f, px(it)) } }
        z.ask?.let { words(m, it.text, Offset(w / 2, h * .2f), CALL, Color.White, room = w) } }
    if (g.mode == Mode.SLIDE) for (q in intArrayOf(-1, 1)) { val x = if (q < 0) 0f else w * .7f; val on = g.side != q
        drawRect(Brush.horizontalGradient(if (q < 0) listOf(Lime.copy(alpha = if (on) .5f else .1f), Color.Transparent) else listOf(Color.Transparent, Lime.copy(alpha = if (on) .5f else .1f)), x, x + w * .3f), Offset(x, 0f), Size(w * .3f, h))
        val c = Offset(if (q < 0) w * .12f else w * .88f, h * .9f); val k = unit * .06f; drawPath(Path().apply { moveTo(c.x, c.y - k * 2.6f); lineTo(c.x + k, c.y); lineTo(c.x - k, c.y); close() }, if (on) Lime else Color.White.copy(alpha = .5f)) }
    if (g.mode == Mode.SPLIT && g.side != 0) arrowAt(Offset(if (g.side < 0) w * .22f else w * .78f, h * .42f), unit * .15f, g.side, Lime)
    if (g.mode == Mode.HURDLE && g.floor > 0f) for (x in g.hurdles) hurdleAt(Offset(x * h, g.floor * h + unit * .02f), unit * .2f, unit * .16f, Lime)
    for (o in g.targets.toList()) { val a = o.age(t); val pop = min(1f, (t - o.born) / 140f).coerceAtLeast(.2f); val c = px(o.pos(t)); val r = o.r * h; val spin = ((t - o.born) * .12f + o.id * 50) % 360
        if (o.tube) { tubeAt(c.x, h * .2f, h * .86f, r * .85f, fill = 1 - a); words(m, "LV${g.level}", Offset(c.x, h * .9f), 18f, Cyan, room = w) }
        else if (o.thing == Thing.BOMB) bombAt(c, r * .95f) else if (o.thing == Thing.BLOCK) blockAt(c, r) else if (o.thing == Thing.STAR) starAt(c, r * 1.05f)
        else if (o.thing == Thing.BALL) { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .35f), Color.Transparent), c, r * 1.6f), r * 1.6f, c); basketball(c, r, spin) }
        else if (o.moving) { targetAt(c, r * .82f, o.tint.color(), 1f, pop); if (o.label.isNotEmpty()) inside(m, o.label, c, r * 1.05f / density / fontScale, most = r * 1.45f) }
        else { targetAt(c, r * .82f, o.tint.color(), 1 - a, pop); if (o.label.isNotEmpty()) inside(m, o.label, c, r * 1.05f / density / fontScale, most = r * 1.45f) } }
    if (g.current == Mode.MEMORY) { for (p in g.spots) drawCircle(Color.White.copy(alpha = .35f), g.spots.size.let { unit * .055f }, px(p), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx())); g.flash?.let { targetAt(px(it), unit * .07f, Color(0xFFFFC23D), 1f, 1f) } }
    if (g.current in MoveGame.ASK || g.prompt == "CENTRO") if (g.prompt.isNotEmpty()) { val y = h * .1f
        val txt = if (g.prompt == "CENTRO") "VOLTE AO CENTRO" else g.prompt; words(m, txt, Offset(w / 2, y), CALL, g.ink?.color() ?: Color.White, room = w, lit = if (g.mode == Mode.SPELL) g.spelled.coerceAtMost(txt.length) else 0) }
    g.beam?.let { o -> val y = o.at * h; val hot = t >= o.fire - 120; val k = ((t - o.born).toFloat() / (o.fire - o.born)).coerceIn(0f, 1f); val c = if (o.hit == true) Color(0xFFFF4D4D) else if (o.hit == false) Lime else if (hot) Color.White else Color(0xFFFF4D4D); val q = unit * (.012f + .03f * k)
        if (o.cue == Cue.LEFT || o.cue == Cue.RIGHT) { val x = o.at * h; val z = o.wide * h; drawRect(c.copy(alpha = .16f + .3f * k), Offset(x - z, 0f), Size(z * 2, h)); for (s0 in intArrayOf(-1, 1)) drawLine(c, Offset(x + s0 * z, 0f), Offset(x + s0 * z, h), q * .6f) }
        else { drawLine(c.copy(alpha = .3f), Offset(0f, y), Offset(w, y), q * 3.2f); drawLine(c, Offset(0f, y), Offset(w, y), q) }
        if (o.hit == null) words(m, when (o.cue) { Cue.UP -> "SALTE"; Cue.DOWN -> "AGACHE"; else -> "SAIA" }, Offset(w / 2, h * .16f), CALL, Color.White, room = w) }
    g.guide?.let { x -> val c = Offset(x * h, g.legs.ground * h); val rw = unit * .2f; val k = if (g.onGuide) Lime else Cyan
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, k.copy(alpha = .35f)), 0f, c.y), Offset(c.x - rw, h * .25f), Size(rw * 2, c.y - h * .25f)); drawOval(k.copy(alpha = .5f), Offset(c.x - rw, c.y - rw * .2f), Size(rw * 2, rw * .4f)); drawOval(Color.White, Offset(c.x - rw, c.y - rw * .2f), Size(rw * 2, rw * .4f), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx())) }
    if (g.mode == Mode.FOUR) g.cue?.let { q -> val c = Offset(when (q) { Cue.LEFT -> w * .14f; Cue.RIGHT -> w * .86f; else -> w / 2 }, if (q == Cue.DOWN) h * .78f else if (q == Cue.UP) h * .2f else h * .45f); val k = unit * .14f
        if (q == Cue.LEFT || q == Cue.RIGHT) arrowAt(c, k, if (q == Cue.LEFT) -1 else 1, Lime) else rotate(if (q == Cue.UP) -90f else 90f, c) { arrowAt(c, k, 1, Lime) } }
    val fix = g.fix; if (fix != null && wall - s.bannerAt > 700) words(m, fix.text, Offset(w / 2, h * .18f), CALL, Color(0xFFFFB199), room = w)
    else if (g.current in CALLS && g.prompt.isNotEmpty() && g.prompt != "CENTRO" && wall - s.bannerAt > 1000) words(m, g.prompt, Offset(w / 2, h * if (g.mode == Mode.HEIGHTS) .38f else .16f), CALL, if (g.prompt == "SALTE" || g.prompt == "SUBA") Lime else Color.White, room = w)
    if (g.mode == Mode.RHYTHM) words(m, "${g.dribbles}", Offset(w / 2, h * .18f), 64f, Color.White, room = w)
    if (g.boost) { words(m, "TROQUE DE MÃO!", Offset(w / 2, h * .16f), CALL, Cyan, room = w) }
    val b = wall - s.bannerAt; if (b < 1300 && s.banner.isNotEmpty() && !g.boost) words(m, s.banner.uppercase(), Offset(w / 2, h * .3f), CALL, Lime, (1.3f - b / 1000f).coerceIn(0f, 1f), w)
    for (p in s.pops.toList()) { val a = ((wall - p.born) / p.life.toFloat()).coerceIn(0f, 1f); words(m, p.text, px(p.at) - Offset(0f, unit * .12f * a), NOTE, if (p.good && g.show == null) Color.White else p.color, 1 - a * a, w)
        if (p.good) drawCircle(p.color.copy(alpha = .5f * (1 - a)), unit * (.06f + .14f * a), px(p.at), style = androidx.compose.ui.graphics.drawscope.Stroke(unit * .018f * (1 - a) + 1f)) }
}

/** Linhas do corpo. Só aparecem com a opção ligada. */
fun DrawScope.skeleton(b: Body, mirror: Boolean = false, w: Float = size.width) {
    fun o(p: Pair<Float, Float>) = Offset((if (mirror) 1 - p.first else p.first) * w, p.second * size.height)
    for ((a, c) in b.bones) drawLine(Color.White, o(a), o(c), 4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
    for (j in b.joints) drawCircle(Ball, 5.dp.toPx(), o(j))
}
