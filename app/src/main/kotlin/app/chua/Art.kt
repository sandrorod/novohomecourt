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

fun Group.glow() = when (this) { Group.HARD -> Color(0xFF9E1B1B); Group.DUEL -> Color(0xFFA3420C); Group.FALL -> Color(0xFF8A1F4D); Group.BALL -> Color(0xFFB83A0B); Group.SHOOT -> Color(0xFF0E5F6E); Group.MOVE -> Color(0xFF4A6A0A); Group.MIND -> Color(0xFF5A2E9E); Group.WARM -> Color(0xFF8A5A0A); Group.CONTROL -> Color(0xFF1F4F8A) }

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

/** A cor da quadra onde a cena acontece. Sem cor, é o ginásio escuro de sempre. */
val LocalCourt = staticCompositionLocalOf<Color?> { null }
/** Fundo da cena: liso, com uma luz suave de cima, como num ginásio fotografado. Com [court], parede e piso pintados, com a linha da quadra. */
fun DrawScope.backdrop(foot: Float, court: Color? = null) { val y = size.height * foot
    // Boneco colado no pé da cena (as capas do início): a linha passa sob os pés, rente ao nome. Nas outras, fica um pouco atrás dele.
    if (court != null) { val line = if (foot >= .97f) y else y - size.height * .1f; drawRect(court); drawRect(Color.Black.copy(alpha = .22f), Offset(0f, line), Size(size.width, size.height - line))
        drawLine(Color.White.copy(alpha = .55f), Offset(0f, line), Offset(size.width, line), 2f * density); return }
    drawRect(Brush.verticalGradient(listOf(Color(0xFF1C1F23), Card), 0f, y))
    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = .05f), Color.Transparent), Offset(size.width * .5f, 0f), size.maxDimension * .7f))
    floor(y)
}

/** Relógio das animações; parado, a cena fica num instante bom de mostrar. */
@Composable fun rememberClock(move: Boolean = true, still: Float = .62f): State<Float> { val run = move && !(BuildConfig.TEST && TestFlags.calm); val s = remember { mutableFloatStateOf(still) }
    if (run) LaunchedEffect(Unit) { var z = 0L; while (true) withFrameNanos { if (z == 0L) z = it - (still * 1e9).toLong(); s.floatValue = (it - z) / 1e9f } }
    return s }
/** Quadros do atleta renderizados no computador (ferramentas/boneco) e guardados em assets/atleta. */
object Athlete {
    class Meta(val n: Int, val fps: Int, val floor: Float, val release: Int?, val x: Float, val y: Float, val still: Int, /** Altura da imagem em metros (câmera ortográfica). */ val ortho: Float = 2.75f, /** Largura da imagem em metros, nas imagens largas (percursos). Nula: 4 por 5. */ val span: Float? = null,
        /** Do chão ao ponto mais alto, em metros: em todo o movimento, e no quadro que aparece parado ([wide0]: a largura dele). Vêm de ferramentas/boneco/mede.py. */ val high: Float = 2.6f, val high0: Float = 2.2f, val wide0: Float = 1.2f)
    private val bones = HashMap<String, Map<String, List<Offset>>>()
    /** Onde cada junta aparece em cada quadro, em metros a partir dos pés (só nos aquecimentos). */
    fun joints(ctx: android.content.Context, clip: String): Map<String, List<Offset>> = synchronized(bones) { bones.getOrPut(clip) { runCatching {
        val o = org.json.JSONObject(ctx.assets.open("atleta/$clip/meta.json").bufferedReader().readText()).getJSONObject("joints")
        o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> List(a.length()) { i -> a.getJSONArray(i).let { Offset(it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) } } } } }.getOrDefault(emptyMap()) } }
    private val metas = HashMap<String, Meta>()
    private val cache = object : android.util.LruCache<String, ImageBitmap>(32 * 1024 * 1024) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }
    fun meta(ctx: android.content.Context, clip: String): Meta = synchronized(metas) { metas.getOrPut(clip) {
        runCatching { val o = org.json.JSONObject(ctx.assets.open("atleta/$clip/meta.json").bufferedReader().readText()); val n = o.getInt("n")
            Meta(n, o.optInt("fps", 12), o.optDouble("floor", .913).toFloat(), if (o.has("release")) o.getInt("release") else null, o.optDouble("x", .5).toFloat(), o.optDouble("y", .4).toFloat(), o.optInt("still", n / 2), o.optDouble("ortho", 2.75).toFloat(), if (o.has("span")) o.getDouble("span").toFloat() else null, o.optDouble("alto", 2.6).toFloat(), o.optDouble("alto0", 2.2).toFloat(), o.optDouble("largo0", 1.2).toFloat()) }
            .getOrElse { Meta(1, 12, .913f, null, .5f, .4f, 0) } } }
    /** Quadro [i] com cerca de [px] de altura (decodificado menor para as miniaturas). */
    /** Visual do jogador escolhido; as telas que mostram o boneco releem quando muda. */
    var look by mutableStateOf(Look())
    /** Técnico escolhido: onde houver a versão de terno do clipe (pasta "<clipe>_tecnico"), ela entra no lugar. */
    var coach by mutableStateOf(false)
    private val suits = HashMap<String, String>()
    /** Abre só o meta.json do clipe: listar a pasta inteira passa por milhares de arquivos e prende a tela por segundos. */
    private fun suit(ctx: android.content.Context, clip: String, on: Boolean): String = if (!on) clip else synchronized(suits) { suits.getOrPut(clip) {
        if (runCatching { ctx.assets.open("atleta/${clip}_tecnico/meta.json").close() }.isSuccess) "${clip}_tecnico" else clip } }
    /** [coach]: de terno, quando o escolhido é o técnico; quem passa o visual de um jogador (editor, dupla) não passa isto. */
    fun frame(ctx: android.content.Context, clip0: String, i: Int, px: Int, look: Look = this.look, coach: Boolean = false): ImageBitmap? {
        val clip = suit(ctx, clip0, coach)
        val o = android.graphics.BitmapFactory.Options(); o.inSampleSize = if (px < 130) 2 else 1; o.inMutable = true
        val dressed = coach && clip == clip0; val key = "$clip/$i/${o.inSampleSize}/${look.code()}/$dressed"; cache.get(key)?.let { return it }
        return runCatching {
            val b = ctx.assets.open("atleta/$clip/%02d.webp".format(i)).use { android.graphics.BitmapFactory.decodeStream(it, null, o) }!!
            runCatching { ctx.assets.open("atleta/$clip/m%02d.webp".format(i)).use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inPremultiplied = false }) } }.getOrNull()
                ?.let { m -> Look.dress(b, m, look, dressed); m.recycle() }
            b.asImageBitmap() }.getOrNull()?.also { cache.put(key, it) }
    }
}
