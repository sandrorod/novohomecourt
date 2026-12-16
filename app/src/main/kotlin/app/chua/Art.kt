package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import app.chua.core.Mode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// Desenhos próprios do app, feitos em código: cada treino mostra na capa o que se faz nele.

fun Group.glow() = when (this) { Group.HARD -> Color(0xFF9E1B1B); Group.FALL -> Color(0xFF8A1F4D); Group.BALL -> Color(0xFFB83A0B); Group.SHOOT -> Color(0xFF0E5F6E); Group.MOVE -> Color(0xFF4A6A0A); Group.MIND -> Color(0xFF5A2E9E) }

fun DrawScope.basketball(c: Offset, r: Float, turn: Float = 0f) {
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9A5A), Color(0xFFF0601E), Color(0xFFA83A0A)), c + Offset(-r * .35f, -r * .4f), r * 1.7f), r, c)
    rotate(turn, c) { clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }) { val s = Stroke(r * .085f); val k = Color(0xFF2A1206)
        drawLine(k, c - Offset(r, 0f), c + Offset(r, 0f), s.width); drawLine(k, c - Offset(0f, r), c + Offset(0f, r), s.width)
        drawCircle(k, r * .95f, c - Offset(r * 1.35f, 0f), style = s); drawCircle(k, r * .95f, c + Offset(r * 1.35f, 0f), style = s) } }
}

fun DrawScope.starAt(c: Offset, r: Float, color: Color = Color(0xFFFFC23D)) { val p = Path()
    for (k in 0 until 10) { val a = PI * (k / 5.0 - .5); val q = if (k % 2 == 0) r else r * .48f; val o = c + Offset((q * kotlin.math.cos(a)).toFloat(), (q * sin(a)).toFloat()); if (k == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }
    p.close(); drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .55f), Color.Transparent), c, r * 1.9f), r * 1.9f, c); drawPath(p, color, style = Stroke(r * .3f, join = StrokeJoin.Round)); drawPath(p, Color(0xFFFFE08A)) }
fun DrawScope.heartAt(c: Offset, r: Float, color: Color) = drawPath(Path().apply { moveTo(c.x, c.y + r); cubicTo(c.x - r * 1.9f, c.y - r * .2f, c.x - r * .9f, c.y - r * 1.5f, c.x, c.y - r * .45f); cubicTo(c.x + r * .9f, c.y - r * 1.5f, c.x + r * 1.9f, c.y - r * .2f, c.x, c.y + r); close() }, color)
fun DrawScope.bombAt(c: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0x99FF4D4D), Color.Transparent), c, r * 1.8f), r * 1.8f, c)
    drawCircle(Color(0xFF15181C), r, c); drawCircle(Color(0xFFFF4D4D), r, c, style = Stroke(r * .16f))
    for (s in intArrayOf(-1, 1)) drawLine(Color(0xFFFF4D4D), c + Offset(-r * .4f, -r * .4f * s), c + Offset(r * .4f, r * .4f * s), r * .22f, StrokeCap.Round) }
fun DrawScope.blockAt(c: Offset, r: Float, hit: Boolean = false) { val s = Size(r * 2, r * 1.5f); val o = c - Offset(r, r * .75f)
    for (k in 1..3) drawRoundRect(Color(0xFFFF4D4D).copy(alpha = .14f), o - Offset(0f, r * .5f * k), s, CornerRadius(r * .25f))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFF7B6B), Color(0xFFC22A2A)), o.y, o.y + s.height), o, s, CornerRadius(r * .25f), alpha = if (hit) .4f else 1f); drawRoundRect(Color.White.copy(alpha = .8f), o, s, CornerRadius(r * .25f), style = Stroke(r * .07f)) }

/** Alvo de toque: miolo aceso e anel branco que se fecha com o tempo. */
fun DrawScope.targetAt(c: Offset, r: Float, color: Color, left: Float = 1f, pop: Float = 1f) {
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .5f), Color.Transparent), c, r * 2.1f), r * 2.1f, c)
    drawCircle(Color.White.copy(alpha = .28f), r * 1.22f * pop, c, style = Stroke(r * .3f))
    drawArc(Color.White, -90f, 360f * left, false, c - Offset(r * 1.22f * pop, r * 1.22f * pop), Size(r * 2.44f * pop, r * 2.44f * pop), style = Stroke(r * .3f, cap = StrokeCap.Round))
    drawCircle(color, r * .86f * pop, c); drawCircle(Color.White.copy(alpha = .35f), r * .42f, c - Offset(r * .2f, r * .24f))
}
fun DrawScope.tubeAt(x: Float, top: Float, bottom: Float, w: Float, color: Color = Cyan, fill: Float = 1f) {
    for (k in 3 downTo 1) drawRoundRect(color.copy(alpha = .12f), Offset(x - w / 2 - k * w * .28f, top - k * w * .28f), Size(w + k * w * .56f, bottom - top + k * w * .56f), CornerRadius(w))
    drawRoundRect(color.copy(alpha = .35f), Offset(x - w / 2, top), Size(w, bottom - top), CornerRadius(w / 2))
    val h = (bottom - top) * fill; drawRoundRect(Brush.verticalGradient(listOf(Color.White, color), bottom - h, bottom), Offset(x - w / 2, bottom - h), Size(w, h), CornerRadius(w / 2))
    drawRoundRect(Color.White, Offset(x - w / 2, top), Size(w, bottom - top), CornerRadius(w / 2), style = Stroke(w * .1f))
}
fun DrawScope.arrowAt(c: Offset, s: Float, dir: Int, color: Color) { val p = Path().apply { moveTo(c.x + dir * s, c.y); lineTo(c.x - dir * s * .1f, c.y - s); lineTo(c.x - dir * s * .1f, c.y - s * .42f); lineTo(c.x - dir * s, c.y - s * .42f); lineTo(c.x - dir * s, c.y + s * .42f); lineTo(c.x - dir * s * .1f, c.y + s * .42f); lineTo(c.x - dir * s * .1f, c.y + s); close() }; drawPath(p, color) }
fun DrawScope.hurdleAt(c: Offset, w: Float, h: Float, color: Color) { val s = h * .16f
    drawLine(color.copy(alpha = .3f), Offset(c.x - w / 2, c.y - h), Offset(c.x + w / 2, c.y - h), s * 2.6f, StrokeCap.Round); drawLine(color, Offset(c.x - w / 2, c.y), Offset(c.x - w / 2, c.y - h), s * .7f, StrokeCap.Round); drawLine(color, Offset(c.x + w / 2, c.y), Offset(c.x + w / 2, c.y - h), s * .7f, StrokeCap.Round); drawLine(Color.White, Offset(c.x - w / 2, c.y - h), Offset(c.x + w / 2, c.y - h), s, StrokeCap.Round) }

fun DrawScope.hoopArt(c: Offset, w: Float) {
    val bw = w * 3.5f; val bh = w * 2.15f; val tl = Offset(c.x - bw / 2, c.y - bh * .86f)
    drawRoundRect(Color.White.copy(alpha = .1f), tl, Size(bw, bh), CornerRadius(w * .06f)); drawRoundRect(Color.White, tl, Size(bw, bh), CornerRadius(w * .06f), style = Stroke(w * .085f))
    drawRect(Color.White, Offset(c.x - w * .62f, c.y - w * .98f), Size(w * 1.24f, w * .94f), style = Stroke(w * .065f))
    val n = 6; val d = w * .85f; val s = w * .035f
    for (i in 0..n) { val a = -1 + 2f * i / n; val b = a * .56f; val m = (if (i < n) -1 + 2f * (i + 1) / n else a) * .78f; val k = (if (i > 0) -1 + 2f * (i - 1) / n else a) * .78f
        for (q in listOf(m, k)) { drawLine(Color.White.copy(alpha = .85f), Offset(c.x + a * w / 2, c.y), Offset(c.x + q * w / 2, c.y + d * .5f), s); drawLine(Color.White.copy(alpha = .85f), Offset(c.x + q * w / 2, c.y + d * .5f), Offset(c.x + b * w / 2, c.y + d), s) } }
    drawOval(Ball, Offset(c.x - w / 2, c.y - w * .12f), Size(w, w * .24f), style = Stroke(w * .1f))
}

private fun DrawScope.floor(y: Float) { drawRect(Color.Black.copy(alpha = .18f), Offset(0f, y), Size(size.width, size.height - y)); drawLine(Color.White.copy(alpha = .08f), Offset(0f, y), Offset(size.width, y), 1f * density) }

/** Fundo da cena: liso, com uma luz suave de cima, como num ginásio fotografado. */
fun DrawScope.backdrop(foot: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF1C1F23), Card), 0f, size.height * foot))
    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = .05f), Color.Transparent), Offset(size.width * .5f, 0f), size.maxDimension * .7f))
    floor(size.height * foot)
}

/** Objetos de um treino em volta do atleta; [t] em segundos anima a demonstração. */
fun DrawScope.scene(d: Drill, t: Float, cx: Float = .5f, scale: Float = 1f, foot: Float = .9f, /** Relógio corrido, para o que não acompanha o atleta. */ run: Float = t) {
    val fy = size.height * foot
    if (d.mode == null) return
    val h = size.height * .72f * scale; val base = Offset(size.width * cx, fy); fun at(x: Float, y: Float) = base + Offset(x * h, -y * h)
    val pulse = (sin(t * PI * 2.2).toFloat() + 1) / 2
    val k = .055f * h
    when (d.mode) {
        // Os alvos ficam onde a mão do atleta chega, na hora em que ela chega.
        Mode.SINGLE, Mode.HESITATE -> { val up = t < 1.2f; val q = if (up) t / .55f else (t - 1.2f) / .75f; val c = if (d.mode == Mode.SINGLE || q >= .75f) (if (d.mode == Mode.SINGLE) Lime else Color(0xFF3BE37A)) else if (q < .35f) Color(0xFFFF4D4D) else Color(0xFFFFC23D)
            if (q < 1.35f) targetAt(if (up) at(.38f, .97f) else at(.45f, .28f), k * 1.15f, c, (1 - q * .6f).coerceAtLeast(.1f)) }
        Mode.DOUBLE -> { targetAt(at(-.42f, .72f), k * 1.15f, Cyan, .8f); targetAt(at(.42f, .3f), k * 1.15f, Lime, .5f) }
        Mode.CONTROL -> { val s = sin(t * PI * 1.1).toFloat(); tubeAt(at(-.42f, 0f).x, at(0f, .72f).y, at(0f, .06f).y, k * 1.1f, fill = (.5f - s / 2)); tubeAt(at(.42f, 0f).x, at(0f, .72f).y, at(0f, .06f).y, k * 1.1f, fill = (.5f + s / 2)) }
        Mode.CROSS -> { targetAt(at(-.34f, .74f), k * 1.1f, Cyan, .6f) }
        Mode.MIX -> { tubeAt(at(.42f, 0f).x, at(0f, .7f).y, at(0f, .08f).y, k, fill = pulse); targetAt(at(-.42f, .8f), k * 1.1f, Lime, .7f) }
        Mode.RHYTHM -> Unit
        Mode.REACT, Mode.CORNERS -> { // ordem do atleta: embaixo de um lado, no alto do outro
            for ((i, p) in listOf(Offset(-.34f, .06f), Offset(.38f, 1.04f), Offset(.34f, .06f), Offset(-.38f, 1.04f)).withIndex()) { val due = i * .8f + .08f; val wait = ((due - t) % 3.2f + 3.2f) % 3.2f; if (wait < 1.3f) targetAt(at(p.x, p.y), k * 1.1f, if (i % 2 == 0) Cyan else Lime, 1 - wait / 1.6f) } }
        Mode.SLIDE -> { val s = -kotlin.math.cos(t * 2 * PI / 1.6).toFloat(); for (q in intArrayOf(-1, 1)) { val c = at(q * .44f, .02f); drawPath(Path().apply { moveTo(c.x, c.y - k * 2.6f); lineTo(c.x + k, c.y); lineTo(c.x - k, c.y); close() }, if (s * q > 0) Lime else Color.White.copy(alpha = .5f)) };  }
        Mode.SPLIT -> { val dir = if (t < 1f) 1 else -1; arrowAt(at(dir * .38f, .55f), k * 1.7f, dir, Lime);  }
        Mode.HURDLE -> { hurdleAt(at(0f, 0f), .17f * h, .13f * h, Lime);  }
        Mode.JUMP -> { for (i in 0..5) { val y = at(0f, .9f + i * .04f).y; drawLine(Color.White.copy(alpha = if (i % 5 == 0) .9f else .4f), Offset(at(.3f, 0f).x, y), Offset(at(if (i % 5 == 0) .42f else .37f, 0f).x, y), 2 * density) };  }
        Mode.CATCH, Mode.SURVIVE, Mode.BOUNCE -> { // a bola chega à mão no alto do salto, uma vez de cada lado
            for (q in intArrayOf(1, -1)) { val due = if (q > 0) .62f else 1.82f; val wait = due - t; if (wait in 0f..1.1f) basketball(at(q * .33f, 1.05f + wait * .35f), k * 1.15f, run * 90) else if (wait in -.25f..0f) drawCircle(Lime.copy(alpha = .6f * (1 + wait * 4)), k * (1.2f - wait * 8), at(q * .33f, 1.05f), style = Stroke(k * .25f)) }
            if (d.mode == Mode.SURVIVE) bombAt(at(-.5f, 1.15f - (run * .38f % 1f) * 1.1f), k) else starAt(at(.52f, 1.15f - ((run * .45f + .5f) % 1f) * 1.1f), k * .85f) }
        Mode.RAIN -> for ((q, due) in listOf(Offset(.38f, .97f) to .55f, Offset(.45f, .28f) to 1.95f)) { val wait = due - t; if (wait in 0f..1f) basketball(at(q.x, q.y + wait * .45f), k * 1.1f, run * 90) }
        Mode.SLICE -> { fun up(x: Float, o: Float): Offset { val q = (run * .6f + o) % 1f; return at(x + q * .1f, .1f + 3.6f * q * (1 - q)) }; val q = t % .75f; val s = if (t < .75f) -1 else 1; if (q < .3f) drawLine(Color.White.copy(alpha = .6f - q * 1.8f), at(s * .36f, .9f), at(-s * .1f, .42f), k * .7f, StrokeCap.Round)
            basketball(up(-.5f, .1f), k * 1.1f, run * 120); basketball(up(.36f, .45f), k * 1.05f, -run * 100); bombAt(up(.5f, .75f), k) }
        Mode.COLORS -> { for (q in intArrayOf(1, -1)) { val wait = (if (q > 0) .62f else 1.82f) - t; if (wait in 0f..1.1f) targetAt(at(q * .33f, 1.05f + wait * .3f), k * 1.15f, if (q > 0) Lime else Cyan, .8f) };  }
        Mode.DODGE -> { val q = (t % 1.1f) / 1.1f; val dir = if (t < 1.1f) 1 else -1; blockAt(at(-dir * .1f, 1.25f - q * 1.15f), k * 1.5f) }
        Mode.JACKS, Mode.KNEES, Mode.QUICK, Mode.SQUATJUMP, Mode.BURPEE, Mode.SKATER, Mode.REBOUND, Mode.LEVELS -> Unit
        Mode.SHUTTLE -> for (q in intArrayOf(1, -1)) { val on = if (q > 0) t > 1.36f || t < .16f else t in .16f..1.36f; targetAt(at(q * .42f, .04f), k * 1.05f, if (on) (if (q > 0) Lime else Cyan) else Color.White.copy(alpha = .3f), if (on) .8f else .2f) }
        Mode.BURST -> for (q in intArrayOf(1, -1)) { val on = (q > 0) == (t < 1.2f); tubeAt(at(q * .46f, 0f).x, at(0f, .7f).y, at(0f, .05f).y, k, if (on) Cyan else Color.White.copy(alpha = .3f), if (on) (t % 1.2f) / 1.2f else 0f) }
        Mode.SHADOW -> { val c = at(-.11f * kotlin.math.cos(t * 2 * PI / 1.6).toFloat(), 0f); drawOval(Cyan.copy(alpha = .35f), c - Offset(h * .2f, k * .6f), Size(h * .4f, k * 1.2f)); drawOval(Cyan, c - Offset(h * .2f, k * .6f), Size(h * .4f, k * 1.2f), style = Stroke(k * .18f)) }
        Mode.FOUR -> { val (dx, dy) = if (t < .8f) 0 to 1 else if (t < 1.7f) 0 to -1 else if (t < 2.6f) 1 to 0 else -1 to 0; val c = if (dx != 0) at(dx * .42f, .55f) else at(.42f, .55f); if (dx != 0) arrowAt(c, k * 1.6f, dx, Lime) else rotate(if (dy > 0) -90f else 90f, c) { arrowAt(c, k * 1.6f, 1, Lime) } }
        Mode.LASER -> { val low = t < 1f || t > 2.2f; val y = if (low) .07f else .84f; val hot = if (low) t in .4f.. .66f else t in 1.4f..1.75f; drawLine(Color(0xFFFF4D4D).copy(alpha = .35f), at(-.5f, y), at(.5f, y), k * if (hot) 1.1f else .5f, StrokeCap.Round); drawLine(if (hot) Color.White else Color(0xFFFF4D4D), at(-.5f, y), at(.5f, y), k * .22f, StrokeCap.Round) }
        else -> { for ((p, c) in listOf(Offset(-.46f, .66f) to Cyan, Offset(.46f, .66f) to Lime)) targetAt(at(p.x, p.y), k * 1.2f, c, .8f) }
    }
}

/** Arremesso: aro à direita e a bola, depois de sair das mãos do atleta, voando até ele. [from] = ponto de saída na tela; [k] de 0 a 1 = voo. */
private fun DrawScope.shotScene(foot: Float, from: Offset?, k: Float, turn: Float) {
    val w = size.minDimension * .17f; val c = Offset(size.width * .74f, size.height * .4f * foot / .9f); hoopArt(c, w)
    val a = from ?: return; if (k <= 0f) return
    val peak = Offset((a.x + c.x) / 2, minOf(a.y, c.y) - size.height * .2f)
    fun at(q: Float) = Offset((1 - q) * (1 - q) * a.x + 2 * q * (1 - q) * peak.x + q * q * c.x, (1 - q) * (1 - q) * a.y + 2 * q * (1 - q) * peak.y + q * q * c.y)
    val go = k.coerceAtMost(1f); val n = 14
    for (i in 0 until n) { val q = go * i / n; drawCircle(Ball.copy(alpha = .12f + .35f * i / n), w * .07f, at(q)) }
    if (k < 1.5f) basketball(if (k < 1f) at(go) else c + Offset(0f, (k - 1f) * 1.6f * w), w * .27f, turn)
}

/** Relógio das animações; parado, a cena fica num instante bom de mostrar. */
@Composable fun rememberClock(run: Boolean = true, still: Float = .62f): State<Float> { val s = remember { mutableFloatStateOf(still) }
    if (run) LaunchedEffect(Unit) { var z = 0L; while (true) withFrameNanos { if (z == 0L) z = it - (still * 1e9).toLong(); s.floatValue = (it - z) / 1e9f } }
    return s }
/** Qual movimento capturado o atleta faz em cada treino. */
fun Drill.clip() = when (mode) {
    null -> "arremesso"
    Mode.CONTROL, Mode.CROSS, Mode.DOUBLE -> "crossover"
    Mode.SINGLE, Mode.HESITATE, Mode.RAIN, Mode.MIX -> "toque"
    Mode.RHYTHM -> "drible"
    Mode.SLIDE, Mode.SHADOW -> "defesa"
    Mode.DODGE -> "desvio"
    Mode.SPLIT -> "avanco"
    Mode.JUMP -> "salto"
    Mode.HURDLE -> "barreiras"
    Mode.SLICE -> "corte"
    Mode.REACT, Mode.CORNERS -> "cantos"
    Mode.MATH, Mode.SPELL, Mode.SUMS -> "resposta"
    Mode.CATCH, Mode.SURVIVE, Mode.COLORS, Mode.BOUNCE -> "pegar"
    Mode.JACKS -> "polichinelo"; Mode.KNEES -> "joelhos"; Mode.QUICK -> "pes_rapidos"; Mode.SQUATJUMP -> "agacha_salta"; Mode.BURPEE -> "burpee"; Mode.CIRCUIT -> "patinador"
    Mode.SHUTTLE -> "vai_volta"; Mode.FOUR -> "quatro"; Mode.LASER -> "laser"; Mode.SKATER -> "patinador"; Mode.REBOUND -> "rebote"; Mode.BURST -> "conduz"; Mode.LEVELS -> "niveis"
}
/** Treinos que juntam vários mostram um de cada vez. */
private val TOUR = mapOf(Mode.CIRCUIT to listOf("polichinelo", "patinador", "agacha_salta", "joelhos", "vai_volta", "burpee"), Mode.MIX to listOf("toque", "crossover"))

/**
 * Cena de um treino: boneco em blocos (quadros renderizados em assets/atleta)
 * e, por cima, o que o desafio pede (alvos, bolas caindo, aro).
 */
@Composable fun Scene(d: Drill, modifier: Modifier = Modifier, run: Boolean = false, cx: Float = .5f, scale: Float = 1f, foot: Float = .9f) {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val t = rememberClock(run); val tour = if (run) TOUR[d.mode] else null; val clip = tour?.let { it[(t.value / 3.5f).toInt() % it.size] } ?: d.clip(); val m = remember(clip) { Athlete.meta(ctx, clip) }
    val shot = d.mode == null; val ax = if (shot) .28f else cx
    // O movimento se repete sem parar; só o arremesso espera a bola cair. Parado, mostra um quadro que diz o que se faz.
    val cycle = m.n + if (shot) 22 else 0
    val fi = if (run) (t.value * m.fps).toInt() % cycle else if (shot && m.release != null) m.release + 2 else m.still
    var px by remember { mutableIntStateOf(0) }
    var img by remember { mutableStateOf<ImageBitmap?>(null) }
    val idx = fi.coerceAtMost(m.n - 1)
    LaunchedEffect(clip, idx, px) { if (px > 0) img = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Athlete.frame(ctx, clip, idx, px) } ?: img }
    Canvas(modifier) {
        val fy = size.height * foot; backdrop(foot)
        // Escala comum a todos os movimentos: o atleta (1,9 m) ocupa 72% da altura vezes [scale].
        val hh = size.height * .72f * scale * m.ortho / 1.9f; val ww = hh * .8f; val top = fy - hh * m.floor; val left = size.width * ax - ww / 2
        val want = (hh * if (run) 1f else .75f).toInt().coerceIn(120, 900); if (want != px && (px == 0 || abs(want - px) > 60)) px = want
        img?.let { drawImage(it, dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()), dstSize = androidx.compose.ui.unit.IntSize(ww.toInt(), hh.toInt()), filterQuality = FilterQuality.Medium) }
        if (shot) { val from = m.release?.let { Offset(left + m.x * ww, top + m.y * hh) }
            val k = if (m.release != null && fi > m.release) (fi - m.release) / 14f else if (!run) .55f else 0f
            shotScene(foot, from, k, t.value * -160) }
        else if (d.mode == Mode.CIRCUIT) Unit else scene(d, if (run) t.value % (m.n / m.fps.toFloat()) else m.still / m.fps.toFloat(), cx, scale, foot, t.value)
    }
}

/** Quadros do atleta renderizados no computador (ferramentas/boneco) e guardados em assets/atleta. */
object Athlete {
    class Meta(val n: Int, val fps: Int, val floor: Float, val release: Int?, val x: Float, val y: Float, val still: Int, /** Altura da imagem em metros (câmera ortográfica). */ val ortho: Float = 2.75f)
    private val metas = HashMap<String, Meta>()
    private val cache = object : android.util.LruCache<String, ImageBitmap>(20 * 1024 * 1024) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }
    fun meta(ctx: android.content.Context, clip: String): Meta = synchronized(metas) { metas.getOrPut(clip) {
        runCatching { val o = org.json.JSONObject(ctx.assets.open("atleta/$clip/meta.json").bufferedReader().readText()); val n = o.getInt("n")
            Meta(n, o.optInt("fps", 12), o.optDouble("floor", .913).toFloat(), if (o.has("release")) o.getInt("release") else null, o.optDouble("x", .5).toFloat(), o.optDouble("y", .4).toFloat(), o.optInt("still", n / 2), o.optDouble("ortho", 2.75).toFloat()) }
            .getOrElse { Meta(1, 12, .913f, null, .5f, .4f, 0) } } }
    /** Quadro [i] com cerca de [px] de altura (decodificado menor para as miniaturas). */
    fun frame(ctx: android.content.Context, clip: String, i: Int, px: Int): ImageBitmap? {
        val o = android.graphics.BitmapFactory.Options(); o.inSampleSize = if (px < 260) 2 else 1
        val key = "$clip/$i/${o.inSampleSize}"; cache.get(key)?.let { return it }
        return runCatching { ctx.assets.open("atleta/$clip/%02d.webp".format(i)).use { android.graphics.BitmapFactory.decodeStream(it, null, o) }!!.asImageBitmap() }.getOrNull()?.also { cache.put(key, it) }
    }
}
