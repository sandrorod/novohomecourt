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

fun Group.glow() = when (this) { Group.FALL -> Color(0xFF8A1F4D); Group.BALL -> Color(0xFFB83A0B); Group.SHOOT -> Color(0xFF0E5F6E); Group.MOVE -> Color(0xFF4A6A0A); Group.MIND -> Color(0xFF5A2E9E) }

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
fun DrawScope.scene(d: Drill, t: Float, cx: Float = .5f, scale: Float = 1f, foot: Float = .9f) {
    val fy = size.height * foot
    if (d.mode == null) return
    val h = size.height * .72f * scale; val base = Offset(size.width * cx, fy); fun at(x: Float, y: Float) = base + Offset(x * h, -y * h)
    val beat = abs(sin(t * PI * 1.8)).toFloat(); val pulse = (sin(t * PI * 2.2).toFloat() + 1) / 2
    val slow = (t / 1.8f) % 1f; val reach = if (slow < .5f) slow * 2 else 2 - slow * 2
    fun lerp(a: Offset, b: Offset, k: Float) = a + (b - a) * k
    val rest = Offset(-.2f, .42f); val k = .055f * h
    when (d.mode) {
        Mode.SINGLE, Mode.HESITATE -> { val tg = Offset(-.33f, .72f); val c = if (d.mode == Mode.SINGLE) Lime else listOf(Color(0xFFFF4D4D), Color(0xFFFFC23D), Color(0xFF3BE37A))[(t / 1.2f).toInt() % 3]
            targetAt(at(tg.x, tg.y), k * 1.25f, c, 1 - slow * .7f) }
        Mode.DOUBLE -> { targetAt(at(-.36f, .62f), k * 1.15f, Cyan, .8f); targetAt(at(.36f, .7f), k * 1.15f, Lime, .5f) }
        Mode.CONTROL -> { val s = sin(t * PI * 1.1).toFloat(); tubeAt(at(-.42f, 0f).x, at(0f, .72f).y, at(0f, .06f).y, k * 1.1f, fill = (.5f - s / 2)); tubeAt(at(.42f, 0f).x, at(0f, .72f).y, at(0f, .06f).y, k * 1.1f, fill = (.5f + s / 2)) }
        Mode.CROSS -> { targetAt(at(-.34f, .74f), k * 1.1f, Cyan, .6f) }
        Mode.MIX -> { tubeAt(at(.42f, 0f).x, at(0f, .7f).y, at(0f, .08f).y, k, fill = pulse); targetAt(at(-.36f, .74f), k * 1.1f, Lime, .7f); targetAt(at(-.4f, .4f), k * .9f, Cyan, .4f) }
        Mode.RHYTHM -> Unit
        Mode.REACT -> { targetAt(at(-.36f, .76f), k * 1.2f, Lime, 1 - slow * .7f); targetAt(at(.38f, .5f), k, Color.White.copy(alpha = .5f), .3f);  }
        Mode.SLIDE -> { val s = sin(t * 1.6f); for (q in intArrayOf(-1, 1)) { val c = at(q * .44f, .02f); drawPath(Path().apply { moveTo(c.x, c.y - k * 2.6f); lineTo(c.x + k, c.y); lineTo(c.x - k, c.y); close() }, if (s * q > 0) Lime else Color.White.copy(alpha = .5f)) };  }
        Mode.SPLIT -> { val dir = if ((t / 1.6f).toInt() % 2 == 0) 1 else -1; arrowAt(at(dir * .38f, .55f), k * 1.7f, dir, Lime);  }
        Mode.HURDLE -> { hurdleAt(at(-.3f, 0f), .16f * h, .15f * h, Lime); hurdleAt(at(.3f, 0f), .16f * h, .15f * h, Lime);  }
        Mode.JUMP -> { for (i in 0..5) { val y = at(0f, .9f + i * .04f).y; drawLine(Color.White.copy(alpha = if (i % 5 == 0) .9f else .4f), Offset(at(.3f, 0f).x, y), Offset(at(if (i % 5 == 0) .42f else .37f, 0f).x, y), 2 * density) };  }
        Mode.CATCH, Mode.SURVIVE, Mode.RAIN, Mode.BOUNCE -> { fun drop(x: Float, s: Float, o: Float) = at(x, 1.15f - ((t * s + o) % 1f) * 1.1f)
            val c = at(-.33f, .78f)
            
            basketball(drop(.4f, .45f, .2f), k * 1.15f, t * 90); if (d.mode == Mode.RAIN) Unit else basketball(drop(.2f, .3f, .75f), k * .95f, -t * 70)
            basketball(c + Offset(0f, (slow - .5f) * h * .5f), k * 1.2f, t * 60); if (d.mode == Mode.SURVIVE) bombAt(drop(-.5f, .38f, .5f), k) else starAt(drop(-.5f, .55f, .5f), k * .85f) }
        Mode.SLICE -> { fun up(x: Float, o: Float): Offset { val q = (t * .6f + o) % 1f; return at(x + q * .1f, .1f + 3.6f * q * (1 - q)) }; val hand = Offset(-.3f + .25f * reach, .82f - .12f * reach); drawLine(Color.White.copy(alpha = .5f), at(-.34f, .84f), at(hand.x, hand.y), k * .7f, StrokeCap.Round)
            basketball(up(-.35f, .1f), k * 1.15f, t * 120); basketball(up(.25f, .45f), k * 1.05f, -t * 100); bombAt(up(.4f, .75f), k) }
        Mode.COLORS -> { targetAt(at(-.34f, 1.05f - slow * .6f), k * 1.2f, Cyan, .7f); targetAt(at(.36f, 1.05f - ((slow + .4f) % 1f) * .6f), k * 1.2f, Lime, .7f);  }
        Mode.DODGE -> { val dir = if ((t / 1.8f).toInt() % 2 == 0) 1 else -1; blockAt(at(-dir * .12f, 1.15f - slow * 1.1f), k * 1.5f); starAt(at(dir * .45f, .95f - slow * .3f), k) }
        else -> { for ((p, c) in listOf(Offset(-.36f, .62f) to Cyan, Offset(0f, 1.0f) to Color.White, Offset(.36f, .62f) to Lime)) targetAt(at(p.x, p.y), k * 1.2f, c, .8f) }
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
    Mode.CONTROL, Mode.CROSS -> "crossover"
    Mode.SINGLE, Mode.DOUBLE, Mode.HESITATE, Mode.MIX, Mode.RHYTHM, Mode.RAIN -> "drible"
    Mode.SLIDE, Mode.DODGE -> "defesa"
    Mode.SPLIT -> "avanco"
    Mode.JUMP, Mode.HURDLE -> "salto"
    else -> "alcance"
}

/**
 * Cena de um treino: boneco em blocos (quadros renderizados em assets/atleta)
 * e, por cima, o que o desafio pede (alvos, bolas caindo, aro).
 */
@Composable fun Scene(d: Drill, modifier: Modifier = Modifier, run: Boolean = false, cx: Float = .5f, scale: Float = 1f, foot: Float = .9f) {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val t = rememberClock(run); val clip = d.clip(); val m = remember(clip) { Athlete.meta(ctx, clip) }
    val shot = d.mode == null; val ax = if (shot) .28f else cx
    // Ciclo: o movimento, uma pausa e de novo. Parado, mostra um quadro que diz o que se faz.
    val cycle = m.n + if (shot) 22 else 6
    val fi = if (run) (t.value * m.fps).toInt() % cycle else m.still
    var px by remember { mutableIntStateOf(0) }
    var img by remember(clip) { mutableStateOf<ImageBitmap?>(null) }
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
        else scene(d, t.value, cx, scale, foot)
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
