package app.chua

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Fix
import app.chua.core.Frame
import app.chua.core.Moves
import app.chua.core.Pt
import kotlin.random.Random

// O que todo exercício com câmera tem igual: o ganho que salta e soma, a voz de apoio, o enquadramento, os botões e o resultado por exercício.

/** O ganho de cada acerto salta grande, voa até o total e só então soma. */
class Leaps {
    private class Leap(val text: String, val value: Float, val from: Offset?, val born: Long, val ms: Int)
    private val list = mutableStateListOf<Leap>()
    /** O total que está na tela: cresce quando o ganho chega nele. */ var shown by mutableFloatStateOf(0f); private set
    private var bumpAt by mutableLongStateOf(-9_999L); private var last = -9_999L
    internal var home by mutableStateOf(Offset.Unspecified)
    /** [from] = onde salta, em fração da tela; nulo = no alto, no meio. Repetição muito rápida salta mais curto, para não embolar. */
    fun add(text: String, value: Float, from: Offset?, now: Long) { list += Leap(text, value, from, now, if (now - last < 420) 380 else 640); last = now }
    fun set(total: Float) { list.clear(); shown = total }
    /** O total verdadeiro é [total]: o que ainda está no ar fica de fora até chegar. */
    fun tick(now: Long, total: Float) { val fell = list.filter { now - it.born >= it.ms }; if (fell.isNotEmpty()) { list.removeAll(fell); bumpAt = now }; val v = total - list.sumOf { it.value.toDouble() }.toFloat(); if (v != shown) shown = v.coerceAtLeast(0f) }
    /** O pulo do total quando recebe o ganho: 0 a 1. */
    internal fun bump(now: Long) = ((now - bumpAt) / 300f).let { if (it in 0f..1f) (1 - it) * (1 - it) else 0f }

    @Composable fun Draw(clock: State<Float>, modifier: Modifier = Modifier) { val m = rememberTextMeasurer(); var root by remember { mutableStateOf(Offset.Zero) }
        Canvas(modifier.fillMaxSize().onGloballyPositioned { root = it.positionInRoot() }) { clock.value; val now = SystemClock.elapsedRealtime(); val goal = if (home == Offset.Unspecified) Offset(size.width * .15f, size.height * .1f) else home - root
            for (l in list.toList()) { val a = ((now - l.born) / l.ms.toFloat()).coerceIn(0f, 1f); val start = l.from?.let { Offset(it.x * size.width, it.y * size.height) } ?: Offset(size.width / 2, size.height * .30f)
                // Salta (passa um pouco do tamanho e volta), segura e voa.
                val pop = (a / .28f).coerceAtMost(1f); val fly = ((a - .46f) / .54f).coerceIn(0f, 1f).let { it * it }; val big = if (l.ms < 500) 62f else 92f
                val grow = if (pop < .7f) pop / .7f * 1.18f else 1.18f - .18f * (pop - .7f) / .3f; val sp = (big + (30f - big) * fly) * grow.coerceAtLeast(.05f)
                val at = start + (goal - start) * fly + Offset(0f, -size.minDimension * .05f * kotlin.math.sin(fly * Math.PI).toFloat())
                val t = m.measure(l.text, TextStyle(fontFamily = Board, fontWeight = FontWeight.Bold, fontSize = sp.sp), softWrap = false, maxLines = 1); val o = at - Offset(t.size.width / 2f, t.size.height / 2f)
                drawText(t, Dark, o, drawStyle = Stroke(sp.sp.toPx() * .13f, join = androidx.compose.ui.graphics.StrokeJoin.Round)); drawText(t, Lime, o, drawStyle = Fill) } } }
}

/** O total no canto: pula e clareia quando o ganho chega. */
@Composable fun TotalBox(l: Leaps, clock: State<Float>, modifier: Modifier = Modifier, goal: Int? = null, under: String? = null, text: (Float) -> String = { "${it.toInt()}" }) = Column(modifier.background(Glass, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp).semantics { contentDescription = "${text(l.shown)}${goal?.let { " de $it" } ?: ""} ${under ?: ""}" }) {
    Row(verticalAlignment = Alignment.Bottom) { Num(text(l.shown), Big.LIVE, Lime, Modifier.onGloballyPositioned { l.home = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }.graphicsLayer { clock.value; val k = 1 + .34f * l.bump(SystemClock.elapsedRealtime()); scaleX = k; scaleY = k })
        if (goal != null) Text(" de $goal", Modifier.padding(bottom = 6.dp), Color.White, fontSize = 17.sp) }
    if (under != null) Text(under, color = Color.White, fontSize = 13.sp) }

/** Certas e erradas: o que não valeu fica à vista, sem descontar. */
@Composable fun WrongBox(n: Int, modifier: Modifier = Modifier) { if (n > 0) Row(modifier.background(Glass, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Num("$n", Big.ROW, Color(0xFFFF7B72)); Text(if (n == 1) "errada" else "erradas", color = Color.White, fontSize = 13.sp) } }

/**
 * A voz de apoio: incentiva quem acerta, diz o que corrigir a quem erra e chama de volta quem parou.
 * Não repete a mesma frase, não fala por cima de si mesma e fica em silêncio se a pessoa desligar.
 */
class Cheer(private val store: Store, private val coach: Coach, private val rnd: Random = Random.Default) {
    private var at = -9_999L; private var until = 0L; private var gap = 0L; private var goods = 0; private var off = false; private var turn = 0; private var goodAt = 0L; private val used = ArrayDeque<String>()
    /** Falando agora: as ordens de ritmo esperam. */ fun busy(now: Long) = now < until
    /** Outra frase começou (a explicação do trecho): o apoio espera ela acabar. */ fun hold(text: String, now: Long) { until = now + 500 + text.length * 62L; at = until; goodAt = until }
    private fun pick(l: List<String>): String { val open = l.filter { it !in used }.ifEmpty { l }; return open[rnd.nextInt(open.size)].also { used.addLast(it); while (used.size > 5) used.removeFirst() } }
    private fun say(s: String, now: Long) { until = now + 350 + s.length * 62L; at = now; coach.say(s) }
    fun start(now: Long) { goods = 0; off = false; gap = 2_500; at = now; goodAt = now }
    /** Acertou. [left] = quantas faltam, quando há uma meta. */
    fun good(now: Long, left: Int?) { goods++; goodAt = now; if (!store.cheer || busy(now)) return
        val mark = when (left) { 1 -> LAST; 3 -> THREE; 5 -> FIVE; else -> null }
        if (mark != null) say(mark, now) else if (off) { off = false; if (now - at > 900) say(pick(BACK), now) }
        else if (now - at > gap && left != 0) { say(pick(GOOD), now); gap = 3_800L + rnd.nextInt(4_200) } }
    /** Não valeu. A correção e o incentivo se alternam, com folga entre eles. */
    fun bad(now: Long, fix: Fix?) { off = true; if (!store.cheer || busy(now) || now - at < 2_200) return; say(if (fix != null && turn++ % 2 == 0) fix.voice else pick(TRY), now) }
    /** Nada aconteceu: chama de volta. */
    fun idle(now: Long, fix: Fix?) { if (!store.cheer || busy(now) || now - goodAt < 6_000 || now - at < 6_000) return; say(if (fix != null && turn++ % 2 == 0) fix.voice else pick(GO), now) }
    companion object {
        val GOOD = listOf("Isso", "Gostei", "Muito bom", "Não para", "Boa", "Perfeito", "Continua assim", "Mandou bem", "Que ritmo", "Está voando", "Está lindo", "Segue firme")
        val BACK = listOf("Agora sim", "Isso, assim mesmo", "Corrigiu, boa")
        val TRY = listOf("Quase", "Essa não valeu, continua", "Capricha na próxima", "Vai que dá", "Respira e faz de novo", "Não desiste")
        val GO = listOf("Vamos, não para", "Cadê você, bora", "Volta, falta pouco", "Força, mais uma")
        const val LAST = "Só mais uma"; const val THREE = "Faltam três"; const val FIVE = "Faltam cinco"
        val ALL = GOOD + BACK + TRY + GO + listOf(LAST, THREE, FIVE) } }

/** O que falta para a câmera ver o bastante: [text] na tela e [voice] para quem está longe dela. Nulo: está bom. */
class Aim(val text: String, val voice: String) { companion object {
    val LOST = Aim("Não estou vendo você", "Não estou vendo você"); val BACK = Aim("Um passo para trás", "Um passo para trás"); val NEAR = Aim("Pode chegar mais perto", "Pode chegar mais perto")
    val DOWN = Aim("Incline o celular para baixo", "Incline o celular para baixo"); val UP = Aim("Incline o celular para cima", "Incline o celular para cima"); val ALL = listOf(LOST, BACK, NEAR, DOWN, UP)
    const val READY = "Pronto, fique aí"
    fun of(b: Body?, need: Moves.Body): Aim? { if (b == null || b[11] == null && b[12] == null) return LOST
        val head = listOfNotNull(b[0], b[7], b[8]).minOfOrNull { it.second }; val knees = b[25] != null && b[26] != null
        val miss = !b.trunk || need != Moves.Body.HIPS && !knees || need == Moves.Body.FEET && !b.feet
        // Sobra espaço em cima da cabeça: basta inclinar, sem andar para trás.
        if (miss) return if (head != null && head > .24f) DOWN else BACK
        if (head == null || head < .015f) return if ((b[27] ?: b[25] ?: b[23])!!.second < .78f) UP else BACK
        val torso = (b[23]!!.second + b[24]!!.second - b[11]!!.second - b[12]!!.second) / 2; return if (torso < .085f && (b[27]?.second ?: 1f) - head < .42f) NEAR else null } } }

/** A borda da tela: clara enquanto falta algo, verde quando o corpo está bem enquadrado. Dá para ver de longe. */
@Composable fun Edge(ok: Boolean) = Box(Modifier.fillMaxSize().safeDrawingPadding().padding(4.dp).border(if (ok) 6.dp else 3.dp, if (ok) Lime else Color.White.copy(alpha = .6f), RoundedCornerShape(20.dp)))

/** Liga e desliga, sem sair do exercício, o personagem e a voz de apoio. */
@Composable fun Helpers(store: Store, modifier: Modifier = Modifier, coach: Coach) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    Switcher(Ic.BODY, store.mini, "Personagem") { store.mini = !store.mini }
    Switcher(if (store.cheer) Ic.VOICE else Ic.MUTE, store.cheer, "Voz de apoio") { store.cheer = !store.cheer; if (!store.cheer) coach.hush() } }
@Composable private fun Switcher(i: Ic, on: Boolean, label: String, click: () -> Unit) = Box { IconBtn(i, "$label: ${if (on) "ligado, toque para desligar" else "desligado, toque para ligar"}", color = if (on) Color.White else Color.White.copy(alpha = .45f), fill = Glass, box = 48, click = click)
    if (!on && i != Ic.MUTE) Canvas(Modifier.size(48.dp)) { drawLine(Color.White.copy(alpha = .7f), Offset(size.width * .28f, size.height * .72f), Offset(size.width * .72f, size.height * .28f), 2.dp.toPx(), StrokeCap.Round) } }

/** A bola perto do corpo, pelo modelo de visão. [found] recebe a posição como a pessoa se vê, ou nulo. */
class BallEye(ctx: Context) { private val v = Vision(ctx); private var looked = 0L; val busy get() = v.busy; val works get() = !v.broken
    fun look(f: Frame, b: Body?, ratio: Float, found: (Long, Pt?) -> Unit) { if (b == null || v.busy || f.tMs - looked in 0..44) return
        val x = b.joints.map { it.first * f.w }; val y = b.joints.map { it.second * f.h }; if (x.isEmpty()) return; val tall = (y.max() - y.min()).coerceAtLeast(40f)
        // Corpo com folga para os lados e para o chão, sempre dentro da imagem.
        val w = maxOf(tall * 1.35f, (x.max() - x.min()) * 1.3f).toInt().coerceAtMost(f.w); val h = (tall * 1.35f).toInt().coerceAtMost(f.h)
        val crop = intArrayOf((((x.max() + x.min()) / 2 - w / 2).toInt()).coerceIn(0, f.w - w), ((y.max() + tall * .12f - h).toInt()).coerceIn(0, f.h - h), w, h)
        if (v.offer(f, crop) { r -> val q = r.ball; val p = q?.let { Pt((1 - it.cx / f.w) * ratio, (it.y0 + it.y1) / 2 / f.h) }; found(f.tMs, p)
            if (BuildConfig.TEST) android.util.Log.d("Rastro", "B ${f.tMs} ${p?.let { "%.4f %.4f %.2f".format(java.util.Locale.US, it.x, it.y, q.score) } ?: "-"}") }) looked = f.tMs }
    fun close() = v.close() }

/** Gravação do exercício: a imagem da câmera com o placar, inteira. */
class Reel(private val ctx: Context, private val coach: Coach, start: Boolean) { var on by mutableStateOf(start); private set; var sec by mutableIntStateOf(0); private set
    @Volatile private var want = start; @Volatile private var r: Recorder? = null; private val main = androidx.core.content.ContextCompat.getMainExecutor(ctx)
    private fun say(s: String) = android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_LONG).show()
    private fun close() { val k = synchronized(this) { r.also { r = null } } ?: return; Thread { val ok = k.finish(); main.execute { say(if (ok) "Vídeo salvo: ${k.place}" else "Não deu para gravar o vídeo neste celular.") } }.start() }
    fun toggle() { on = !on; want = on; if (!on) close() }
    fun stop() { on = false; want = false; close() }
    fun listen() { coach.tap = { p, at -> r?.sound(p, at) } }
    fun leave() { coach.tap = null; stop() }
    fun film(f: Frame, board: Pair<String, String>?) { if (!want) return
        val k = synchronized(this) { r ?: runCatching { Recorder(ctx, f.w, f.h) }.getOrNull().also { r = it } } ?: run { want = false; main.execute { on = false; say("Não deu para gravar o vídeo neste celular.") }; return }
        k.board = board; k.frame(f, null); if (k.failed) { want = false; close(); main.execute { on = false } } else if (k.seconds != sec) main.execute { sec = k.seconds } } }
@Composable fun rememberReel(coach: Coach, start: Boolean): Reel { val ctx = LocalContext.current; val r = remember { Reel(ctx, coach, start) }; DisposableEffect(Unit) { r.listen(); onDispose { r.leave() } }; return r }

/** O resultado de um exercício dentro do treino. */
class Row1(val name: String, val good: Int, /** Quantas eram para fazer; zero quando o trecho é por tempo. */ val goal: Int, val bad: Int, val tip: String, val unit: String) {
    fun save() = listOf("ex", name, "$good", "$goal", "$bad", tip, unit).joinToString("|") { it.replace(";", ",").replace("|", " ") }
    companion object { fun read(detail: String) = detail.split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 7 && it[0] == "ex" }?.let { Row1(it[1], it[2].toIntOrNull() ?: 0, it[3].toIntOrNull() ?: 0, it[4].toIntOrNull() ?: 0, it[5], it[6]) } } } }

/** Um resultado por exercício: certas, erradas e o que corrigir. */
@Composable fun Rows(l: List<Row1>, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().background(Card, Round).padding(horizontal = 16.dp, vertical = 8.dp)) {
    l.forEachIndexed { i, r -> if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.copy(alpha = .08f)))
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(r.name, color = Ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                val note = listOfNotNull(if (r.bad > 0) "${r.bad} ${if (r.bad == 1) "errada" else "erradas"}" else if (r.good > 0) "Nenhuma errada" else "Não foi feito", r.tip.ifEmpty { null }?.let { (if (r.bad > 1) "mais comum: " else "corrigir: ") + it.lowercase() }).joinToString(", "); if (note.isNotEmpty()) Text(note, Modifier.padding(top = 2.dp), if (r.bad > 0) Miss else Soft, fontSize = 14.sp, lineHeight = 18.sp) }
            Column(horizontalAlignment = Alignment.End) { Row(verticalAlignment = Alignment.Bottom) { Num("${r.good}", Big.STAT, if (r.goal == 0 || r.good >= r.goal) Ink else if (r.good + r.bad == 0) Soft else Miss); if (r.goal > 0) Text(" de ${r.goal}", Modifier.padding(bottom = 3.dp), Soft, fontSize = 14.sp) }; Text(r.unit, color = Soft, fontSize = 13.sp) } } } }
