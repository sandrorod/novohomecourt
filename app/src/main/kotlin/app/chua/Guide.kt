package app.chua

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Course
import app.chua.core.Done
import app.chua.core.Frame
import app.chua.core.Pt
import app.chua.core.Step
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Os trechos do aquecimento como o conferidor os recebe. */
fun Warm.course() = parts.mapIndexed { i, p -> Step(p.clip, if (p.rest) 0 else p.reps, if (p.reps > 0 && !p.rest) 0 else p.seconds * 1000L, (p.lap * 1000).toLong(), p.rest, fresh = i == 0 || parts[i - 1].of != p.of) }

/** Como se chama cada trecho no resultado: o exercício, quando há vários, e a parte dele. */
private fun Part.title() = of?.let { "$it: ${name.replaceFirstChar { c -> c.lowercase() }}" } ?: name
private fun Warm.rows(l: List<Done>): List<Row1> { val p = parts.filter { !it.rest }; return l.mapIndexed { i, r -> Row1(p[i].title(), r.good, r.step.reps, r.bad, r.tip?.voice.orEmpty(), app.chua.core.Moves(r.step.rule).unit) } }

/**
 * Aquecimento e controle de bola com a câmera: a pessoa se vê na tela, o personagem ajuda num canto e só o movimento certo conta.
 * [blind] = começar sem câmera (sem permissão ou sem câmera): aí o personagem conduz e nada é conferido.
 */
@Composable fun GuideScreen(d: Drill, player: Player, video: Uri?, store: Store, coach: Coach, blind: Boolean = false, autoRec: Boolean = false, again: () -> Unit, done: () -> Unit) {
    var none by remember { mutableStateOf(blind) }; if (none) { WarmScreen(d, player, store, coach, done); return }
    val ctx = LocalContext.current; val warm = d.warm!!; val parts = warm.parts; val ball = warm.set.isNotEmpty(); val needBall = remember { parts.any { it.clip in BALLS } }
    KeepScreen(); val rotation = rememberRotation(); val wide = wide(); val clock = rememberClock(); val measure = rememberTextMeasurer(); val reel = rememberReel(coach, autoRec && video == null)
    val eye = remember { if (needBall) BallEye(ctx) else null }; val course = remember { Course(warm.course(), sight = needBall) }; val leaps = remember { Leaps() }; val cheer = remember { Cheer(store, coach) }
    var body by remember { mutableStateOf<Body?>(null) }; var tick by remember { mutableIntStateOf(0) }; var error by remember { mutableStateOf<String?>(null) }; var picture by remember { mutableStateOf<Bitmap?>(null) }
    /** Enquadrando, contando e valendo. */ var live by remember { mutableStateOf(false) }; var count by remember { mutableIntStateOf(-1) }; var paused by remember { mutableStateOf(false) }; var over by remember { mutableStateOf(false) }; var quit by remember { mutableStateOf(false) }; var saved by remember { mutableStateOf(false) }
    val ratio = remember { floatArrayOf(9f / 16) }; val seen = remember { arrayOfNulls<Pair<Long, Pt>>(1) }; /** Hora do último quadro, para quando ninguém aparece nele. */ val frameT = remember { LongArray(1) }; val at = course.at.coerceAtMost(parts.lastIndex); tick; val part = parts[at]; val said = remember { intArrayOf(-1) }; val bads = remember { intArrayOf(0) }; var spent by remember { mutableStateOf(false) }
    fun speak(i: Int) { if (said[0] == i || i > parts.lastIndex) return; said[0] = i; val s = parts.said(i); coach.say(s); cheer.start(SystemClock.elapsedRealtime()); cheer.hold(s, SystemClock.elapsedRealtime()); bads[0] = 0 }
    fun finish() { if (over) return; over = true; live = false; coach.end(); reel.stop(); val rows = warm.rows(course.done); val right = course.done.sumOf { it.good }; val sec = course.total / 1000f
        saved = right > 0 && sec >= if (ball) 10f else minOf(warm.seconds * .4f, 240f); coach.say(if (ball) "Exercício concluído." else "Aquecimento concluído.")
        if (saved) { val id = store.startSession(player.id, d.id); store.endSession(id, sec.toInt(), sec, ((if (ball) listOf("grupo|${warm.set}", "nível|${warm.rank}") else listOf("etapa|" + (if (warm.stage == 0) "todas" else "${warm.stage}, ${STAGES[warm.stage - 1]}"))) + "certas|$right" + "erradas|${course.done.sumOf { it.bad }}" + rows.map { it.save() }).joinToString(";")) } }
    val tracker = remember { BodyTracker(watchBall = needBall) { b -> body = b; if (live && !paused && !quit && !over) { val now = SystemClock.elapsedRealtime(); val t = b?.tMs ?: frameT[0]
        val was = course.at; val s = course.now; val n = course.step(t, b?.pose(ratio[0]), b?.ball == true, seen[0]?.takeIf { t - it.first in -60..140 }?.second)
        if (course.at != was || course.over) { if (n > 0) coach.hit(true); leaps.set(0f); if (course.over) finish() else { if (!course.now.fresh) coach.move() else coach.level(); speak(course.at) } }
        else if (course.lead == 0L && !s.rest) { val m = course.moves; if (n > 0) { leaps.add("+$n", n.toFloat(), null, now); coach.hit(false); cheer.good(now, if (s.reps > 0) s.reps - m.good else null) }
            if (m.bad > bads[0]) { bads[0] = m.bad; coach.bad(); cheer.bad(now, m.fix) } else if (n == 0 && !course.lost) cheer.idle(now, m.fix) }
        if (!spent && course.total >= GRACE * 1000) { spent = true; store.spend(d.id) }; tick++ } } }
    DisposableEffect(Unit) { onDispose { tracker.close(); eye?.close() } }
    fun onFrame(f: Frame) { ratio[0] = f.w.toFloat() / f.h; frameT[0] = f.tMs; reel.film(f, "${leaps.shown.toInt()}" to parts[course.at.coerceAtMost(parts.lastIndex)].name); tracker.offer(f); if (live) eye?.look(f, body, ratio[0]) { t, p -> if (p != null) seen[0] = t to p } }
    if (video != null) LaunchedEffect(video) { withContext(Dispatchers.Default) { while (isActive && !over) { VideoFrames(ctx, video).read(false, gap = 32) { f -> tracker.rest(2000); eye?.let { v -> while (v.busy && isActive) Thread.sleep(5) }; onFrame(f); picture = f.toBitmap(null); isActive && !over }; if (!over && isActive) { live = false; withContext(Dispatchers.Main) { finish() } } } } }
    val need = remember(at, live) { if (live) course.moves.frame else parts.filter { !it.rest }.maxOf { app.chua.core.Moves(it.clip).frame } }; val aim = Aim.of(body, need)
    // Enquadrou e ficou: conta até valer. Sem enquadrar, diz o que falta a quem está longe da tela.
    LaunchedEffect(aim == null, live, over) { if (live || over) return@LaunchedEffect; if (aim != null) { delay(350); count = -1; return@LaunchedEffect }
        if (count < 0) { count = 3; if (store.voice) coach.say(Aim.READY) }; while (count > 0) { coach.tick(); delay(1000); count-- }; coach.go(); live = true; speak(0) }
    val want by rememberUpdatedState(aim); LaunchedEffect(live, over) { var was = ""; while (!live && !over) { delay(if (was.isEmpty()) 2_500 else 5_000); want?.let { if (count < 0 && store.voice && (it !== Aim.LOST || was.isEmpty())) { coach.say(it.voice); was = it.voice } } } }
    BackHandler { if (over) done() else quit = true }
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        Box(Modifier.aspectRatio(picture?.let { it.width.toFloat() / it.height } ?: if (rotation == 0 || rotation == 2) 9f / 16 else 4f / 3)) {
            if (video == null) CameraBox(true, 1f, rotation, {}, { error = it }, body = true, onFrame = ::onFrame) else picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().scale(-1f, 1f), contentScale = ContentScale.FillBounds) }
            Canvas(Modifier.fillMaxSize()) { clock.value; tick; if (store.showSkeleton) body?.let { skeleton(it, true, size.width) }; leaps.tick(SystemClock.elapsedRealtime(), course.moves.good.toFloat())
                if (live && course.lead == 0L && !course.lost) course.moves.fix?.let { words(measure, it.text, Offset(size.width / 2, size.height * .18f), 34f, Color.White, room = size.width) } }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp)) {
            if (live) { tick; val m = course.moves; val s = course.now; val left = ((s.ms - course.spent + 999) / 1000).toInt().coerceAtLeast(0)
                Column(Modifier.fillMaxWidth()) { Steps(course, parts)
                    Row(Modifier.padding(top = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        if (!s.rest) Column(Modifier, Arrangement.spacedBy(8.dp)) { TotalBox(leaps, clock, goal = s.reps.takeIf { it > 0 }, under = m.unit); WrongBox(m.bad) }
                        Box(Modifier.weight(1f).padding(horizontal = 8.dp), Alignment.TopCenter) { if (course.lead == 0L && !s.rest) Text(part.name, Modifier.background(Glass, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp), Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, textAlign = TextAlign.Center) }; if (s.reps == 0) ScoreBox(clock(left), color = if (s.rest) Cyan else Color.White, size = Big.SCORE, under = if (s.rest) "descanso" else null) } }
                val now = part.of ?: d.name
                if (course.lead > 0 && !course.lost) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Tag(if (part.of != null) "$now: ${part.name}" else part.name); if (s.fresh) Num("${(course.lead + 999) / 1000}", Big.COUNT, Lime) }
                else if (s.rest) Note("Respire", "A próxima série começa sozinha.", Modifier.align(HIGH))
                else if (course.lost) Note("Não estou vendo você", "O tempo está parado. Volte para o meio da imagem.", Modifier.align(HIGH)) }
            if (!live && !over && error == null) { if (count > 0) Num("$count", Big.COUNT, Lime, Modifier.align(Alignment.Center)) else Note(aim?.text ?: Aim.READY, "Apareça ${need.text}." + if (!wide || d.sideways) "" else " Em pé, o celular pega você de mais perto.", Modifier.align(HIGH)) }
            if (!over) { Column(Modifier.align(Alignment.BottomStart), Arrangement.spacedBy(8.dp)) { if (store.mini && error == null) MiniPart(part); GlassButton("Sair") { quit = true } }
                if (error == null) Row(Modifier.align(Alignment.BottomEnd), Arrangement.spacedBy(8.dp), Alignment.Bottom) { if (live) { GlassButton(if (paused) "Continuar" else "Pausar", on = paused) { paused = !paused }; GlassButton("Pular") { course.skip(); leaps.set(0f); if (course.over) finish() else speak(course.at); tick++ } } }
                if (error == null) Column(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(8.dp), Alignment.End) { Helpers(store, coach = coach); if (video == null) RecButton(reel.on, if (reel.on) reel.sec else null, click = reel::toggle) } }
            error?.let { Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Note("Câmera indisponível", it); BigButton("Fazer sem câmera", Modifier.padding(top = 14.dp)) { none = true } } } }
        if (!live && !over && error == null) Edge(aim == null)
        leaps.Draw(clock)
        if (over) GuideResult(d, course, saved, again, done) }
    if (quit) AlertDialog({ quit = false }, { TextButton(done) { Text("Sair", color = Miss) } }, dismissButton = { TextButton({ quit = false }) { Text("Continuar") } }, title = { Text(if (ball) "Sair do exercício?" else "Parar o aquecimento?") }, text = { Text("Se sair agora, esta vez não entra no histórico." + if (store.counted(d.id)) USED else "") })
}
/** Movimentos com bola. */
val BALLS = setOf("pontas", "cintura", "cabeca", "pernas", "oito", "entre_pernas", "drible", "drible_e", "anda_drible", "anda_drible_e", "drible_tras", "drible_lado", "ziguezague", "ritmo_muda", "cone_volta", "cone_volta_e", "duas_juntas", "duas_alternadas")
/** Exercícios que atravessam a imagem: para eles o celular deitado rende mais. */
val Drill.sideways get() = warm?.parts?.any { it.clip in setOf("lateral", "drible_lado", "cone_volta", "cone_volta_e") } ?: (mode !in STILL)

/** Os trechos no alto: feitos, o de agora e os que faltam. */
@Composable private fun Steps(c: Course, parts: List<Part>) = Canvas(Modifier.fillMaxWidth().height(4.dp)) { val g = (if (parts.size > 16) 2 else 3).dp.toPx(); val w = (size.width - g * (parts.size - 1)) / parts.size; val r = CornerRadius(9f)
    parts.indices.forEach { k -> val x = k * (w + g); drawRoundRect(Color.White.copy(alpha = .25f), Offset(x, 0f), Size(w, size.height), r); val s = c.now; val q = if (k < c.at) 1f else if (k > c.at) 0f else if (s.reps > 0) c.moves.good / s.reps.toFloat() else c.spent / s.ms.toFloat(); if (q > 0) drawRoundRect(Ball, Offset(x, 0f), Size(w * q.coerceAtMost(1f), size.height), r) } }

/** O personagem no canto, no movimento de agora. */
@Composable private fun MiniPart(p: Part) { val t = rememberClock(!p.rest, 0f); MiniFrame("Personagem: ${p.name}") { WarmScene(p, { t.value }, Modifier.fillMaxSize(), still = p.rest, scale = .98f, foot = .92f, marks = p.turns) } }

@Composable private fun GuideResult(d: Drill, c: Course, saved: Boolean, again: () -> Unit, done: () -> Unit) { val good = c.done.sumOf { it.good }; val bad = c.done.sumOf { it.bad }; val rows = d.warm!!.rows(c.done)
    Column(Modifier.fillMaxSize().background(Ground.copy(alpha = .95f)).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(d.name, color = Soft, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (good == 0) Text("Nenhuma repetição certa", Modifier.padding(top = 16.dp), Ink, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        else { Num("${Math.round(good * 100f / (good + bad))}%", Big.RESULT, Lime, Modifier.padding(top = 12.dp)); Text("do que você fez estava certo", color = Soft, fontSize = 16.sp) }
        Text("$good certas, $bad ${if (bad == 1) "errada" else "erradas"}, em ${clock((c.total / 1000).toInt())}", Modifier.padding(top = 8.dp), Ink, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (!saved) Text("Foi pouco tempo ou pouca repetição certa, então esta vez não entrou no histórico.", Modifier.padding(top = 8.dp).widthIn(max = 420.dp), Soft, fontSize = 14.sp, textAlign = TextAlign.Center)
        Rows(rows, Modifier.padding(top = 24.dp).widthIn(max = 560.dp))
        if (d.warm.parts.any { it.clip in HELD }) Text("Nos punhos, mãos e tornozelos, a câmera confere a posição. O giro é pequeno demais para ela medir.", Modifier.padding(top = 12.dp).widthIn(max = 480.dp), Soft, fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
        if (d.warm.parts.any { it.back && it.turns }) Text("De frente, a câmera confere o giro, mas não para que lado ele vai.", Modifier.padding(top = 12.dp).widthIn(max = 480.dp), Soft, fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) { BigButton("Pronto", strong = false, click = done); BigButton("De novo", click = again) } } }
/** Giros que vão para um lado e depois para o outro. */ private val Part.turns get() = clip.startsWith("bracos") || clip in setOf("cabeca", "cintura", "pernas")
private val HELD = setOf("punhos", "maos", "tornozelo_d", "tornozelo_e")
