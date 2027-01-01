package app.chua

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Check
import app.chua.core.FormReader
import app.chua.core.Phase
import app.chua.core.Together
import app.chua.core.Track
import app.chua.core.Pt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Cor da nota: verde de 80 para cima, dourado no meio, laranja abaixo de 55. */
fun scoreTone(n: Int) = if (n >= 80) Make else if (n >= 55) Gold else Miss
internal fun tone(c: Check) = if (c.gap == 0f) Make else if (c.points >= .4f) Gold else Miss
private val br = Locale("pt", "BR")

// ---------------------------------------------------------------- o corpo desenhado

internal val BONES = listOf(11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16, 11 to 23, 12 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28, 27 to 31, 28 to 32)
/** Corpo do Raio-X: ossos, cabeça, quadril, a base dos pés e os ângulos do cotovelo e do joelho do braço que arremessa. [m] nulo: sem os números. */
fun DrawScope.xbody(p: Map<Int, Offset>, right: Boolean, m: TextMeasurer?, ground: Boolean = true, sp: Float = 15f, bone: Color = Color.White, /** Cores dos ângulos do cotovelo e do joelho. */ tones: Pair<Color, Color> = Lime to Lime, /** Os ângulos só dizem alguma coisa durante o arremesso. */ angles: Boolean = true) {
    fun mid(a: Int, b: Int): Offset? { val x = p[a]; val y = p[b]; return if (x != null && y != null) (x + y) / 2f else x ?: y }
    val sh = mid(11, 12) ?: return; val hp = mid(23, 24) ?: return; val torso = (sh - hp).getDistance(); if (torso < 4f) return; val w = (torso * .045f).coerceIn(1.5.dp.toPx(), 4.dp.toPx())
    // A base: onde os pés apoiam.
    val soles = listOf(29 to 31, 30 to 32).mapNotNull { (h, t) -> p[h]?.let { a -> p[t]?.let { b -> a to b } } }.filter { (a, b) -> (b - a).getDistance() > torso * .06f }
    // Cada pé no seu círculo, a distância entre os calcanhares pontilhada e uma seta para onde o pé aponta.
    if (ground && soles.size == 2) { for ((a, b) in soles) { val c = (a + b) / 2f; val rx = torso * .27f; drawOval(Ball, Offset(c.x - rx, c.y - rx * .36f), Size(rx * 2, rx * .72f), alpha = .22f); drawOval(Ball, Offset(c.x - rx, c.y - rx * .36f), Size(rx * 2, rx * .72f), style = Stroke(w * .6f)) }
        drawLine(Color.White, soles[0].first, soles[1].first, w * .6f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(w * 1.4f, w * 1.4f))) }
    else if (ground) { val a = p[27]; val b = p[28]; if (a != null && b != null) { val c = (a + b) / 2f; val rx = maxOf(abs(a.x - b.x) / 2 + torso * .2f, torso * .34f); val y = maxOf(a.y, b.y) + torso * .1f
        drawOval(Ball, Offset(c.x - rx, y - rx * .2f), Size(rx * 2, rx * .4f), alpha = .28f); drawOval(Ball, Offset(c.x - rx, y - rx * .2f), Size(rx * 2, rx * .4f), style = Stroke(w * .7f)) } }
    val arm = if (right) setOf(12, 14, 16) else setOf(11, 13, 15)
    for ((a, b) in BONES) { val x = p[a] ?: continue; val y = p[b] ?: continue; drawLine(Color.Black, x, y, w * 1.9f, StrokeCap.Round, alpha = .35f); drawLine(if (a in arm && b in arm) Ball else bone, x, y, w, StrokeCap.Round) }
    p[23]?.let { a -> p[24]?.let { b -> val e = (b - a) * .35f; drawLine(Gold, a - e, b + e, w * 1.3f, StrokeCap.Round) } }
    p[0]?.let { n -> val ear = mid(7, 8) ?: n; drawCircle(bone, torso * .2f, (n + ear) / 2f, style = Stroke(w)) }
    for ((k, o) in p) if (k in 11..16 || k in 23..28) drawCircle(bone, w * .95f, o)
    if (angles) for ((q, hue) in listOf((if (right) Triple(12, 14, 16) else Triple(11, 13, 15)) to tones.first, (if (right) Triple(24, 26, 28) else Triple(23, 25, 27)) to tones.second)) { if (hue == tones.second && q.first >= 23 && FormReader.facing(p.mapValues { Pt(it.value.x, it.value.y) })) continue // de costas, a dobra não aparece na imagem: o ângulo desenhado seria falso
        if (q.first <= 12 && !FormReader.shows(p.mapValues { Pt(it.value.x, it.value.y) }, right)) continue
        val (i, j, k) = q; corner(p[i] ?: continue, p[j] ?: continue, p[k] ?: continue, torso * .26f, w, m, sp, hue) }
}
/** O ângulo em [b]: um setor aceso entre os dois ossos e, ao lado, quantos graus. */
private fun DrawScope.corner(a: Offset, b: Offset, c: Offset, r: Float, w: Float, m: TextMeasurer?, sp: Float, hue: Color) {
    val deg = FormReader.angle(Pt(a.x, a.y), Pt(b.x, b.y), Pt(c.x, c.y))?.takeIf { it >= FormReader.LEAST } ?: return; val from = Math.toDegrees(atan2(a.y - b.y, a.x - b.x).toDouble()).toFloat(); val to = Math.toDegrees(atan2(c.y - b.y, c.x - b.x).toDouble()).toFloat()
    val sweep = ((to - from) % 360 + 540) % 360 - 180; val o = b - Offset(r, r); val s = Size(2 * r, 2 * r)
    drawArc(hue, from, sweep, true, o, s, alpha = .38f); drawArc(hue, from, sweep, false, o, s, style = Stroke(w * .8f, cap = StrokeCap.Round))
    if (m == null) return
    // O número vai para o lado de fora da dobra, onde não há osso.
    val out = Math.toRadians((from + sweep / 2 + 180).toDouble()); val d = r * .8f + sp.sp.toPx() * 1.3f; words(m, "${deg.roundToInt()}°", b + Offset((d * Math.cos(out)).toFloat(), (d * Math.sin(out)).toFloat()), sp, Color.White) }
/** O braço que está mais alto: ao vivo, antes de saber qual arremessa. */
fun upperArm(b: Body) = (b[16]?.second ?: 9f) <= (b[15]?.second ?: 9f)
fun Body.map(w: Float, h: Float) = (0..32).mapNotNull { k -> this[k]?.let { k to Offset(it.first * w, it.second * h) } }.toMap()

/** Cantos em volta do aro: verde se entrou, laranja se não. */
fun DrawScope.rimFrame(c: Offset, w: Float, made: Boolean) { val k = if (made) Lime else Miss; val a = c + Offset(-1.25f * w, -1.5f * w); val b = c + Offset(1.25f * w, 1f * w); val l = w * .6f; val t = (w * .09f).coerceIn(2.dp.toPx(), 5.dp.toPx())
    drawRoundRect(k, a, Size(b.x - a.x, b.y - a.y), CornerRadius(w * .15f), alpha = .16f)
    for ((x, dx) in listOf(a.x to 1, b.x to -1)) for ((y, dy) in listOf(a.y to 1, b.y to -1)) { drawLine(k, Offset(x, y), Offset(x + dx * l, y), t, StrokeCap.Round); drawLine(k, Offset(x, y), Offset(x, y + dy * l), t, StrokeCap.Round) } }

// ---------------------------------------------------------------- na câmera

/** Um risquinho por arremesso: verde entrou, laranja errou, apagado ainda não foi. */
@Composable private fun Ticks(made: List<Boolean>, goal: Int?, modifier: Modifier) = Canvas(modifier.height(12.dp).semantics { contentDescription = "${made.count { it }} cestas em ${made.size} arremessos" }) {
    val n = maxOf(goal ?: 0, made.size, 10); val from = (made.size - 30).coerceAtLeast(0); val shown = minOf(n, 30); val step = size.width / shown; val w = (step * .62f).coerceAtMost(6.dp.toPx())
    for (i in 0 until shown) { val v = made.getOrNull(from + i); val h = if (v == true) size.height else size.height * .55f
        drawRoundRect(if (v == null) Color.White.copy(alpha = .22f) else if (v) Lime else Miss, Offset(i * step + (step - w) / 2, size.height - h), Size(w, h), CornerRadius(w / 2)) } }
@Composable private fun Small(label: String, c: Check?, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().padding(vertical = 1.5.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), Color.White.copy(alpha = .72f), fontSize = 12.sp, maxLines = 1); Text(c?.text ?: "–", color = if (c == null) Soft else if (c.good) Color.White else Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
/** O corpo de uma das fotos, sem a foto. */
@Composable fun Stick(x: XShot?, phase: Phase, modifier: Modifier) = Canvas(modifier) { val f = x?.photos?.get(phase) ?: return@Canvas; val l = f.p.filterKeys { it in listOf(0, 7, 8) || it in 11..16 || it in 23..32 }.values; if (l.isEmpty()) return@Canvas
    val x0 = l.minOf { it.x }; val x1 = l.maxOf { it.x }; val y0 = l.minOf { it.y }; val y1 = l.maxOf { it.y }; val pad = 8.dp.toPx(); val k = minOf((size.width - 2 * pad) / (x1 - x0).coerceAtLeast(1f), (size.height - 2 * pad) / (y1 - y0).coerceAtLeast(1f))
    val o = Offset((size.width - (x0 + x1) * k) / 2, (size.height - (y0 + y1) * k) / 2); xbody(f.p.mapValues { o + Offset(it.value.x * k, it.value.y * k) }, x.right, null) }

/** Placar do Raio-X em cima da imagem: o arremesso da vez, a nota, os ângulos, o mapa e, depois de cada arremesso, a ficha com as fotos. */
@Composable fun BoxScope.XHud(g: ShootGame, xr: XRay, store: Store, goal: Int?, wide: Boolean, recording: Boolean, busyBall: Boolean, rec: () -> Unit, end: () -> Unit) {
    val lastId = g.shots.lastOrNull()?.shot?.id; /* Só o arremesso da vez: a nota de um não pode aparecer no outro. */ val x = lastId?.let { xr.results[it] }
    val scores = g.shots.mapNotNull { xr.results[it.shot.id]?.score }
    val head = @Composable { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column { Text("Arremesso", color = Color.White.copy(alpha = .72f), fontSize = 12.sp); Row(verticalAlignment = Alignment.Bottom) { Num("${g.shots.size}", 30, Color.White); if (goal != null) Num("/$goal", 17, Color.White.copy(alpha = .6f), Modifier.padding(bottom = 2.dp)) } }
        Spacer(Modifier.weight(1f)); Column(horizontalAlignment = Alignment.End) { Text("Nota", color = Color.White.copy(alpha = .72f), fontSize = 12.sp); Num(x?.score?.toString() ?: "–", 30, x?.let { scoreTone(it.score) } ?: Soft) } } }
    val rows = @Composable { Column { Small("Cotovelo na soltura", x?.get("cotovelo")); Small("Joelho dobrado", x?.get("joelho")); Small("Tempo de soltura", x?.get("tempo")); Small("Inclinação", x?.get("inclinacao")) } }
    val map = @Composable { Column(Modifier.background(Glass, RoundedCornerShape(14.dp)).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) { MiniCourt(emptyList(), emptyMap(), null, g.shots.map { it.shot })
        Row(Modifier.padding(top = 5.dp), Arrangement.spacedBy(9.dp)) { Text("${g.made} ${if (g.made == 1) "cesta" else "cestas"}", color = Lime, fontSize = 12.sp, fontWeight = FontWeight.Bold); Text("${g.missed} ${if (g.missed == 1) "erro" else "erros"}", color = Miss, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        Text(if (g.shots.isEmpty()) "–" else "${pct(g.made, g.shots.size)}% de acerto", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        if (scores.size > 1) Text("Nota média ${scores.average().roundToInt()}", color = Color.White.copy(alpha = .8f), fontSize = 12.sp) } }
    if (wide) { Column(Modifier.align(Alignment.TopStart).width(204.dp).background(Glass, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) { head(); Ticks(g.shots.map { it.shot.made }, goal, Modifier.fillMaxWidth().padding(vertical = 0.dp)); Spacer(Modifier.height(6.dp)); rows(); if (x != null) Stick(x, Phase.RELEASE, Modifier.fillMaxWidth().height(72.dp)) }
        Box(Modifier.align(Alignment.TopEnd)) { map() } }
    else Row(Modifier.align(Alignment.TopCenter).fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Column(Modifier.weight(1f).background(Glass, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) { head(); Ticks(g.shots.map { it.shot.made }, goal, Modifier.fillMaxWidth()); Spacer(Modifier.height(5.dp)); rows() }; map() }
    // A ficha do arremesso fica até a próxima bola subir ou por alguns segundos.
    var card by remember { mutableStateOf<Long?>(null) }; val ready = lastId != null && xr.results.containsKey(lastId)
    LaunchedEffect(lastId, ready) { if (lastId != null) { card = lastId; if (ready) { delay(7000); card = null } else { delay(9000); if (!xr.results.containsKey(lastId)) card = null } } }
    LaunchedEffect(busyBall) { if (busyBall && ready) card = null }
    var fix by remember { mutableStateOf(false) }
    g.shots.lastOrNull()?.takeIf { card == it.shot.id && (wide || !fix) }?.let { e -> LiveCard(g.shots.size, e.shot, xr.results[e.shot.id], ready, xr.noRoom, Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).padding(bottom = if (wide) 0.dp else 60.dp).clickable { card = null }) }
    Column(Modifier.align(Alignment.BottomStart), Arrangement.spacedBy(8.dp)) {
        if (fix && g.shots.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GlassButton("Trocar último") { g.flipLast() }; GlassButton("Apagar último") { g.dropLast() } }
        ShootMenu(store, recording, "Encerrar", rec = rec, end = end) { var on by remember { mutableStateOf(xr.show) }; GlassButton("Corpo", Modifier.semantics { contentDescription = if (on) "Corpo ao vivo, ligado" else "Corpo ao vivo, desligado" }, on = on) { on = !on; xr.show = on; store.putText(XRAY_LIVE, if (on) null else "0") }; GlassButton("Corrigir", on = fix) { fix = !fix } } }
}

/** A ficha que aparece na câmera: número, resultado, o caminho da bola e as fotos. */
@Composable private fun LiveCard(n: Int, s: SavedShot, x: XShot?, ready: Boolean, full: Boolean, modifier: Modifier) = Column(modifier.widthIn(max = 420.dp).background(Color(0xEB0D0E10), RoundedCornerShape(16.dp)).padding(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Arremesso $n", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(8.dp)); Text(if (s.made) "Cesta" else "Erro", color = if (s.made) Lime else Miss, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f)); if (x != null) Text("Nota ${x.score}", color = scoreTone(x.score), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
    if (x == null) Text(if (!ready) "Medindo o corpo…" else if (full) "O celular está sem espaço para guardar as fotos deste arremesso." else "O corpo não apareceu inteiro neste arremesso. Afaste um pouco o celular.", Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = .8f), fontSize = 13.sp, lineHeight = 17.sp)
    else Row(Modifier.padding(top = 8.dp).height(150.dp), Arrangement.spacedBy(6.dp)) { if (s.arc.size > 3) BallPath(s, Modifier.width(62.dp).fillMaxHeight()); Strip(x, 94.dp, Modifier.weight(1f).fillMaxHeight(), small = true, tap = false) } }

/** O caminho da bola da mão até o aro. */
@Composable fun BallPath(s: SavedShot, modifier: Modifier) { val a = remember(s) { tidyArc(s.arc, s.made) }
    Canvas(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF17191C)).semantics { contentDescription = "Caminho da bola" }) { if (a.size < 3) return@Canvas
        val l = minOf(-.8f, a.minOf { it.first }); val r = maxOf(.8f, a.maxOf { it.first }); val t = a.minOf { it.second }; val b = maxOf(1f, a.maxOf { it.second }); val pad = 9.dp.toPx(); val k = minOf((size.width - 2 * pad) / (r - l), (size.height - 2 * pad) / (b - t))
        fun at(p: Pair<Float, Float>) = Offset((size.width - (l + r) * k) / 2 + p.first * k, (size.height - (t + b) * k) / 2 + p.second * k)
        val c = if (s.made) Lime else Miss; line(a.map(::at), c, 2.5.dp.toPx(), dashed = !s.made); drawLine(Ball, at(-.5f to 0f), at(.5f to 0f), 3.dp.toPx(), StrokeCap.Round); if (a.first().second > -.4f) drawCircle(c, 3.5.dp.toPx(), at(a.first())) } }

// ---------------------------------------------------------------- fotos

private fun decode(f: File, small: Boolean = false): Bitmap? = if (!f.exists()) null else BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565; if (small) inSampleSize = 2 })
@Composable internal fun picture(f: File, small: Boolean = false): ImageBitmap? { val v = XRays.version; return produceState<ImageBitmap?>(null, f, v) { value = withContext(Dispatchers.IO) { decode(f, small)?.asImageBitmap() } }.value }
/** Parte da foto que interessa: o jogador inteiro, com o formato do quadro em que ela vai aparecer. */
internal fun frameOf(f: XFrame, ratio: Float): FloatArray { val l = f.p.filterKeys { it in 0..32 }.values; if (l.isEmpty()) return floatArrayOf(0f, 0f, f.w.toFloat(), f.h.toFloat())
    val x0 = l.minOf { it.x }; val x1 = l.maxOf { it.x }; val y1 = l.maxOf { it.y }; /* o ponto mais alto é o olho: a cabeça sobe mais um pouco */ val y0 = l.minOf { it.y }.let { it - (y1 - it) * .08f }.coerceAtLeast(0f); var h = (y1 - y0) * 1.16f; var w = maxOf((x1 - x0) * 1.35f, h * ratio); h = maxOf(h, w / ratio)
    // Nunca maior que a foto: não sobra faixa vazia em volta.
    // Só quando o corpo não caberia: antes uma faixa do lado que a cabeça ou os pés cortados.
    h = maxOf(minOf(h, f.h.toFloat(), f.w / ratio), minOf(f.h.toFloat(), (y1 - y0) * 1.03f)); w = h * ratio
    return floatArrayOf(if (w > f.w) (f.w - w) / 2 else ((x0 + x1) / 2 - w / 2).coerceIn(0f, f.w - w), ((y0 + y1) / 2 - h / 2).coerceIn(0f, (f.h - h).coerceAtLeast(0f)), w, h) }
/** Desenha a foto e o corpo no mesmo recorte. Fora da imagem fica escuro. */
/** A foto no recorte [box] e, por cima, o que [draw] desenhar com as juntas já no lugar da tela. */
internal fun DrawScope.photo(img: ImageBitmap?, f: XFrame, box: FloatArray, draw: DrawScope.(Map<Int, Offset>) -> Unit) { val k = size.width / box[2]; val o = Offset(-box[0] * k, -box[1] * k)
    clipRect { if (img != null) drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(o.x.roundToInt(), o.y.roundToInt()), IntSize((f.w * k).roundToInt(), (f.h * k).roundToInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.High); draw(f.seen.mapValues { o + Offset(it.value.x * k, it.value.y * k) }) } }
internal fun DrawScope.shot(img: ImageBitmap?, f: XFrame, box: FloatArray, right: Boolean, m: TextMeasurer?, sp: Float, bones: Boolean = true, tones: Pair<Color, Color> = Color.White to Color.White, angles: Boolean = true) { val k = size.width / box[2]; val o = Offset(-box[0] * k, -box[1] * k)
    clipRect { if (img != null) drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(o.x.roundToInt(), o.y.roundToInt()), IntSize((f.w * k).roundToInt(), (f.h * k).roundToInt()))
        if (bones) xbody(f.seen.mapValues { o + Offset(it.value.x * k, it.value.y * k) }, right, m, sp = sp, tones = tones, angles = angles) } }
/** Nas fotos principais, cada ângulo tem a cor do resultado; nos outros momentos, sem julgamento, fica branco. */
internal fun tones(x: XShot, p: Phase?): Pair<Color, Color> { val e = if (p == Phase.SET) x["cotovelo_base"] else if (p == Phase.RELEASE) x["cotovelo"] else null; val k = if (p == Phase.SET) x["joelho"] else null; return (e?.let(::tone) ?: Color.White) to (k?.let(::tone) ?: Color.White) }

/** Os ângulos que a foto permite medir: o que a câmera não mostra fica sem número. De frente ou de costas, o joelho só é confiável na preparação. */
internal fun bends(x: XShot, p: Phase?, i: Int?): Pair<Float?, Float?> { val f = (if (p != null) x.photos[p] else x.frames.getOrNull(i ?: -1)) ?: return null to null
    val e = (if (p != null) x.elbow[p] else FormReader.elbow(app.chua.core.Stance(0, f.p), x.right))?.takeIf { FormReader.shows(f.p, x.right) }; val k = if (p == Phase.SET && x["joelho"] == null) null /* no meio de um passo a dobra não é da preparação: sem nota, sem número */ else if (p != null) x.knee[p] else x.bends.getOrNull(i ?: -1)
    return e to k?.takeIf { p == Phase.SET || !FormReader.facing(f.p) } }

/** As fotos do arremesso, do começo do movimento à queda, rolando para o lado. */
@Composable fun Strip(x: XShot, width: androidx.compose.ui.unit.Dp, modifier: Modifier, small: Boolean = false, /** Na câmera, o toque é da ficha. */ tap: Boolean = true) { val l = x.moments; var big by remember(x.id) { mutableStateOf<Pair<Phase?, Int?>?>(null) }; big?.let { (p, i) -> Album(x, p, i) { big = null } }; fun open(p: Phase?, i: Int?): (() -> Unit)? = if (tap) ({ big = p to i }) else null
    // Raio-X antigo ou com poucos quadros: as três principais.
    if (l.count { it.phase != null } < x.photos.size) { Row(modifier, Arrangement.spacedBy(8.dp)) { for (p in Phase.entries) Shutter(x, p.title, p, null, Modifier.weight(1f).fillMaxHeight(), small, open(p, null)) }; return }
    val at = androidx.compose.runtime.key(x.id) { rememberScrollState() }
    Row(modifier.horizontalScroll(at), Arrangement.spacedBy(if (small) 8.dp else 8.dp)) { for (k in l) Shutter(x, k.title, k.phase, k.frame, Modifier.width(width).fillMaxHeight(), small, open(k.phase, k.frame)) } }

/** Uma das fotos, com o corpo por cima e os dois ângulos embaixo. [p]: uma das três principais; senão, o quadro [i] da câmera lenta. */
@Composable private fun Shutter(x: XShot, title: String, p: Phase?, i: Int?, modifier: Modifier, small: Boolean = false, open: (() -> Unit)? = null) { val ctx = LocalContext.current; val f = if (p != null) x.photos[p] else x.frames.getOrNull(i ?: -1); val img = picture(if (p != null) XRays.photo(ctx, x.id, p) else XRays.move(ctx, x.id, i ?: 0), small)
    val st = f?.let { app.chua.core.Stance(0, it.p) }; val (elbow, knee) = bends(x, p, i)
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF17191C)).then(if (open != null && f != null) Modifier.clickable(onClickLabel = "Ver a foto em tela cheia", onClick = open) else Modifier).semantics(mergeDescendants = true) {}) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) { if (f != null) shot(img, f, frameOf(f, size.width / size.height), x.right, null, 12f, tones = tones(x, p)) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (small) 4.dp else 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { Fit(title, 13f, color = Color.White, weight = FontWeight.SemiBold, min = 7f)
            // Ângulo com ideal: o número na cor do resultado e o ideal embaixo. As linhas vazias ficam no fim, para as fotos terem a mesma altura.
            val lines = ArrayList<Pair<String, Color>>(); fun add(k: String, v: Float?, c: Check?) { if (v == null) return; lines += "$k ${v.roundToInt()}°" to (c?.let(::tone) ?: Color.White.copy(alpha = .8f)); if (c != null && !small) lines += "ideal ${c.ideal}" to Color.White.copy(alpha = .6f) /* o quadro da foto é escuro nos dois temas */ }
            if (f == null) lines += "não apareceu" to Soft else { add("Cotovelo", elbow, if (p == Phase.SET) x["cotovelo_base"] else if (p == Phase.RELEASE) x["cotovelo"] else null); add("Joelho", knee, if (p == Phase.SET) x["joelho"] else null) }
            while (lines.size < if (small) 2 else 4) lines += " " to Soft
            for ((t, k) in lines) Fit(t, 13f, color = k, min = 7f) } } }

/** Os pés de perto, na base de onde a pessoa sobe; sem essa foto, na da preparação. */
@Composable private fun FeetShot(x: XShot) { val c = LocalContext.current; val out = x.photos[Phase.RELEASE]?.t; val k = if (out == null) null else x.frames.indices.filter { x.frames[it].t in out - 450..out - 80 && XRays.move(c, x.id, it).exists() }.minByOrNull { abs(x.frames[it].t - (out - 250)) }
    val f = (if (k != null) x.frames[k] else x.photos[Phase.SET]) ?: return; val l = listOf(27, 28, 29, 30, 31, 32).mapNotNull { f.p[it] }; if (l.size < 4) return; val img = picture(if (k != null) XRays.move(c, x.id, k) else XRays.photo(c, x.id, Phase.SET))
    Column(Modifier.padding(bottom = 24.dp).widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF17191C))) { Canvas(Modifier.fillMaxWidth().aspectRatio(1.9f).semantics { contentDescription = "Os pés antes de subir" }) { val r = size.width / size.height
        val x0 = l.minOf { it.x }; val x1 = l.maxOf { it.x }; val y0 = l.minOf { it.y }; val y1 = l.maxOf { it.y }; val h = maxOf((y1 - y0) * 2.2f, (x1 - x0) * 1.9f / r, f.h * .2f).coerceAtMost(minOf(f.h.toFloat(), f.w / r)); val w = h * r
        shot(img, f, floatArrayOf(((x0 + x1) / 2 - w / 2).coerceIn(0f, (f.w - w).coerceAtLeast(0f)), ((y0 + y1) / 2 - h * .55f).coerceIn(0f, (f.h - h).coerceAtLeast(0f)), w, h), x.right, null, 12f) }
        Soles(x, x["pes_direcao"]?.let(::tone) ?: Color.White, Modifier.fillMaxWidth().heightIn(min = 72.dp).then(if (x.aims != null) Modifier.height(116.dp) else Modifier.padding(vertical = 12.dp))) } }

/** Ao trocar de arremesso começa do zero: o corpo novo não aparece sobre as fotos do anterior. */
@Composable private fun SlowKeyed(l: List<Pair<String, XShot>>, wide: Boolean) = androidx.compose.runtime.key(l.map { it.second.id }) { Slow(l, wide) }

private val SPEEDS = listOf(.12f to "0,1×", .25f to "0,25×", .5f to "0,5×", 1f to "1×")
/** Os momentos, a velocidade e o corpo, sempre numa linha só. Os três nomes têm a mesma letra, a maior que couber. */
@Composable private fun Controls(phases: List<Phase>, pose: Phase?, speed: Float, setSpeed: (Float) -> Unit, bones: Boolean, body: () -> Unit, pick: (Phase) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
    val m = rememberTextMeasurer(); val base = androidx.compose.material3.LocalTextStyle.current /* a mesma letra do texto de verdade, sem espaço extra: os três nomes cabem até com letra grande */; val d = androidx.compose.ui.platform.LocalDensity.current; val gap = 6.dp; val box = 44.dp; val free = maxWidth - box * 2 - gap * (phases.size + 1)
    fun wide(sp: Float) = phases.map { m.measure(it.title, base.merge(androidx.compose.ui.text.TextStyle(fontSize = sp.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)), softWrap = false).size.width }
    val sp = remember(phases, maxWidth, d) { generateSequence(14f) { it - .5f }.first { s -> s <= 7f || with(d) { wide(s).sum().toDp() } + 12.dp * phases.size <= free } }; val w = remember(phases, sp, d) { wide(sp) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap), Alignment.CenterVertically) {
        phases.forEachIndexed { i, p -> val on = pose == p; Box(Modifier.weight(w[i] + with(d) { 12.dp.toPx() }).height(box).clip(RoundedCornerShape(10.dp)).then(if (on) Modifier.background(Ink) else Modifier.border(1.dp, Rule, RoundedCornerShape(10.dp))).clickable(onClickLabel = if (on) "Continuar" else "Parar em ${p.title}") { pick(p) }.semantics { selected = on }, Alignment.Center) {
            Text(p.title, color = if (on) Ground else Ink, fontSize = sp.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) } }
        val at = SPEEDS.indexOfFirst { it.first == speed }.coerceAtLeast(0)
        // O ponteiro sobe com a velocidade, e o valor fica embaixo dele.
        Column(Modifier.size(box).clip(RoundedCornerShape(10.dp)).border(1.dp, Rule, RoundedCornerShape(10.dp)).clickable(onClickLabel = "Mudar a velocidade") { setSpeed(SPEEDS[(at + 1) % SPEEDS.size].first) }.clearAndSetSemantics { contentDescription = "Velocidade ${SPEEDS[at].second}"; role = androidx.compose.ui.semantics.Role.Button; onClick("Mudar a velocidade") { setSpeed(SPEEDS[(at + 1) % SPEEDS.size].first); true } }, Arrangement.Center, Alignment.CenterHorizontally) { val ink = Ink
            Canvas(Modifier.size(22.dp, 16.dp)) { val u = size.width / 22f; val c = Offset(11 * u, 13.5f * u); val r = 10 * u; drawArc(ink, 180f, 180f, false, c - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(1.8f * u, cap = StrokeCap.Round))
                val a = Math.toRadians(-155.0 + at * 43.0); drawLine(Ball, c, c + Offset((6.6f * u * Math.cos(a)).toFloat(), (6.6f * u * Math.sin(a)).toFloat()), 2.2f * u, StrokeCap.Round); drawCircle(ink, 1.7f * u, c) }
            Text(SPEEDS[at].second, color = Ink, fontSize = with(d) { 10.dp.toSp() }, lineHeight = with(d) { 12.dp.toSp() }, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        Box(Modifier.size(box).clip(RoundedCornerShape(10.dp)).then(if (bones) Modifier.background(Ink) else Modifier.border(1.dp, Rule, RoundedCornerShape(10.dp))).clickable(onClick = body).semantics { contentDescription = if (bones) "Esconder o corpo desenhado" else "Mostrar o corpo desenhado" }, Alignment.Center) { Glyph(Ic.BODY, if (bones) Ground else Ink, 24) } } }

/** Câmera lenta de um arremesso ou de dois, um ao lado do outro, com as bolas saindo da mão no mesmo instante. */
@Composable private fun Slow(l: List<Pair<String, XShot>>, wide: Boolean) { val ctx = LocalContext.current; val m = rememberTextMeasurer(); val ids = l.map { it.second.id }
    val clips = produceState<List<List<ImageBitmap?>>?>(null, ids) { value = withContext(Dispatchers.IO) { l.map { (_, x) -> x.frames.indices.map { i -> decode(XRays.move(ctx, x.id, i), l.size > 1)?.asImageBitmap() } } } }.value
    if (clips == null) { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = Ball) }; return }
    if (clips.any { c -> c.isEmpty() || c.count { it == null } > c.size / 3 }) { Text("A câmera lenta fica guardada só nos arremessos mais recentes. As fotos e as medidas continuam aqui.", color = Soft, fontSize = 13.sp, lineHeight = 20.sp); return }
    // Dois arremessos no mesmo compasso: começam, soltam e terminam juntos, mesmo que um seja mais rápido.
    val beat = remember(ids) { Together(l.map { (_, x) -> Track(x.frames.first().t, x.frames.last().t, x.photos.mapValues { it.value.t }) }) }; val from = if (l.size > 1) beat.from else l[0].second.frames.first().t; val to = if (l.size > 1) beat.to else l[0].second.frames.last().t; val own = { i: Int, v: Float -> if (l.size > 1) beat.own(i, v) else v }
     var t by remember(ids) { mutableFloatStateOf(from.toFloat()) }; var play by remember(ids) { mutableStateOf(true) }; var pose by remember(ids) { mutableStateOf<Phase?>(null) }; var bones by remember { mutableStateOf(true) }; var speed by remember { mutableFloatStateOf(.25f) }
    LaunchedEffect(play, speed, ids) { var last = 0L; while (play) withFrameMillis { n -> if (last > 0) { t += (n - last) * speed; if (t > to + 250) t = from.toFloat() }; last = n } }
    // O recorte fica no quadril do jogador, pela média dos quadros vizinhos: não treme, não corta a pessoa nem sobra faixa vazia.
    val mids = remember(ids) { l.map { (_, x) -> val h = x.frames.map { f -> listOfNotNull(f.p[23], f.p[24]).takeIf { it.isNotEmpty() }?.map { it.x / f.w }?.average()?.toFloat() }; h.indices.map { i -> (maxOf(0, i - 4)..minOf(h.lastIndex, i + 4)).mapNotNull { h[it] }.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: .5f } } }
    val show = @Composable { w: Modifier -> Row(w, Arrangement.spacedBy(8.dp)) { l.forEachIndexed { i, (name, x) -> val ratio = if (l.size > 1) .62f else .78f
        /* Parado num momento, cada arremesso mostra o seu próprio quadro dele. */ val at = pose?.let { x.photos[it]?.t?.toFloat() } ?: own(i, t); val k = x.frames.indices.minBy { abs(x.frames[it].t - at) }; val f = x.frames[k]; val bh = minOf(f.h.toFloat(), f.w / ratio); val box = floatArrayOf(((if (pose != null) listOfNotNull(f.p[23], f.p[24]).map { it.x }.takeIf { it.isNotEmpty() }?.average()?.toFloat() else null) ?: (mids[i][k] * f.w)).let { (it - bh * ratio / 2).coerceIn(0f, (f.w - bh * ratio).coerceAtLeast(0f)) }, f.h - bh, bh * ratio, bh)
        Column(Modifier.weight(1f)) { if (l.size > 1) Fit(name, 13f, Modifier.padding(bottom = 4.dp), color = Soft, min = 9f)
            Canvas(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(Color(0xFF17191C)).clickable(onClickLabel = if (play) "Pausar" else "Tocar") { play = !play; pose = null }) { shot(clips.getOrNull(i)?.getOrNull(k), f, box, x.right, m, if (l.size > 1) 12f else 15f, bones, tones(x, pose), pose != null || FormReader.raised(f.p, x.right)) }
        } } } }
    val hand = @Composable { Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(if (play) Ic.PAUSE else Ic.PLAY, if (play) "Pausar" else "Tocar", box = 44) { play = !play; pose = null }
        Slider(t.coerceIn(from.toFloat(), to.toFloat()), { play = false; pose = null; t = it }, Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = from.toFloat()..to.toFloat(), colors = SliderDefaults.colors(thumbColor = Ball, activeTrackColor = Ball, inactiveTrackColor = Raised))
        Text(if (pose != null) "parado" else if (l.size > 1) (if (t < (beat.marks[Phase.SET] ?: -400) - 40) "início" else if (t < (beat.marks[Phase.SET] ?: -400) + 60) "preparação" else if (t < -35) "subida" else if (t < 35) "soltura" else if (t < (beat.marks[Phase.FINISH] ?: 330) + 60) "finalização" else "queda") else if (abs(t) < 35) "soltura" else "%.2f s %s\nda soltura".format(br, abs(t) / 1000, if (t < 0) "antes" else "depois"), Modifier.width(92.dp), minLines = if (l.size > 1) 1 else 2, maxLines = if (l.size > 1) 1 else 2, softWrap = false, color = Soft, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { 13.dp.toSp() } /* numa coluna fixa, não cresce: o botão embaixo não muda de lugar */, textAlign = TextAlign.End) }
    // Os momentos principais param a imagem; no lado a lado, os dois no mesmo ponto do movimento.
    Controls(Phase.entries.filter { p -> l.all { it.second.photos[p] != null } }, pose, speed, { speed = it }, bones, { bones = !bones }) { p -> if (pose == p) { pose = null; play = true } else { pose = p; play = false; t = (if (l.size > 1) beat.marks[p] else l[0].second.photos[p]?.t)?.toFloat() ?: 0f } } }
    // Deitado, a imagem e os controles ficam lado a lado e cabem juntos na tela.
    if (wide) Row(verticalAlignment = Alignment.CenterVertically) { show(Modifier.width(if (l.size > 1) 250.dp else 210.dp)); Column(Modifier.weight(1f).padding(start = 16.dp)) { hand() } }
    else Column { show(Modifier.widthIn(max = if (l.size > 1) 640.dp else 360.dp).fillMaxWidth()); hand() } }

// ---------------------------------------------------------------- telas

/** Uma medida de um arremesso só. */
private fun one(c: Check) = BodyPart(c, if (c.weight == 0) Ink else tone(c), if (c.weight == 0) null else c.gapText, c.tip)
/** O que falta numa área, em poucas palavras. */
private fun status(l: List<Check>): String { val k = l.filter { it.weight > 0 }; if (k.isEmpty()) return "Sem nota nesta parte"; if (k.all { it.gap == 0f }) return "Tudo no ideal"
    // Só pede ajuste quando a medida aberta tem um conselho para dar.
    val calm = if (k.count { it.gap == 0f } * 5 >= k.size * 4) "Quase sempre no ideal" else "Perto do ideal"
    val w = k.filter { it.tip != null }.groupBy { it.id }.values.maxByOrNull { g -> g.sumOf { ((1 - it.points) * it.weight).toDouble() } } ?: return calm; val of = k.count { it.id == w[0].id }
    return if (w.size * 5 <= of) calm else "Ajuste: ${w[0].name.lowercase()}" }
/** A faixa boa, curta para caber na coluna da tabela. */
private fun lean(c: Check): String { val t = c.ideal; return if (c.weight == 0) "–" else if (t.endsWith(" ou mais")) "mín. " + t.removeSuffix(" ou mais") else if (t.startsWith("até")) t else { val (a, b) = t.split(" a "); a.trimEnd('s', '°', '%', ' ') + "–" + b } }
/** Todas as medidas dos dois arremessos numa tabela: o que é, um valor de cada e o ideal. */
@Composable private fun Versus(a: Take, b: Take) = Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).background(Card).padding(horizontal = 16.dp, vertical = 8.dp)) {
    @Composable fun Line(name: String, cells: List<Pair<String, Color>>, ideal: String, head: Boolean = false, say: String? = null) = Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).then(if (say != null) Modifier.clearAndSetSemantics { contentDescription = say } else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Fit(name, 13f, Modifier.weight(1.85f), color = if (head) Soft else Ink, min = 9f)
        for ((t, c) in cells) Fit(t, if (head) 13f else 14f, Modifier.weight(.85f), color = c, weight = FontWeight.SemiBold, min = 9f, align = TextAlign.End); Fit(ideal, 13f, Modifier.weight(1.1f).padding(start = 8.dp), color = Soft, min = 9f, align = TextAlign.End) }
    fun short(t: Take) = t.name.replace("Arremesso", "Arr.")
    Line("Medida", listOf(short(a) to Ink, short(b) to Ink), "Ideal", head = true)
    HorizontalDivider(color = Rule); Line("Nota do movimento", listOf(a, b).map { "${it.x.score}" to scoreTone(it.x.score) }, "100", say = "Nota do movimento: ${a.name}, ${a.x.score}. ${b.name}, ${b.x.score}.")
    var any = false
    for (id in AREAS.flatMap { it.third }) { val l = listOf(a.x[id], b.x[id]); val c = l.firstNotNullOfOrNull { it } ?: continue; HorizontalDivider(color = Rule); if (l.any { it != null && it.weight > 0 && it.gap != 0f }) any = true
        Line(brief(c), l.map { q -> if (q == null) "–" to Soft else ((if (q.weight == 0 || q.gap == 0f) "" else if (q.gap < 0) "↓ " else "↑ ") + q.text) to (if (q.weight == 0) Ink else tone(q)) }, lean(c), say = brief(c) + ". " + listOf(a, b).zip(l).joinToString(" ") { (t, q) -> "${t.name}: ${q?.text ?: "sem medida"}${if (q != null && q.weight > 0) ", ${q.gapText}" else ""}." } + if (c.weight > 0) " Ideal ${c.ideal}." else "") }
    val notes = listOfNotNull("↑ passou do ideal, ↓ faltou.".takeIf { any }, "Abertura dos pés: 100% é a largura dos ombros.".takeIf { a.x["base"] != null || b.x["base"] != null }); if (notes.isNotEmpty()) { HorizontalDivider(color = Rule); Text(notes.joinToString(" "), Modifier.padding(vertical = 8.dp), color = Soft, fontSize = 12.sp, lineHeight = 16.sp) } }

/** Quais arremessos aparecem ao escolher: 0 todos, 1 certos, 2 errados. */ private val wanted = mutableStateOf(0)
/** Escolher um arremesso para comparar, entre todos, só os certos ou só os errados. [not]: o que não pode ser escolhido. */
@Composable private fun PickShot(r: Run, now: Long?, not: Long?, /** O que está do outro lado: escolher ele inverte os dois. */ across: Long?, close: () -> Unit, pick: (Long) -> Unit) = Sheet("Escolha o arremesso", close) { var only by wanted
    val l = r.l.withIndex().filter { it.value.second != null && it.value.first.id != not }; val hits = l.count { it.value.first.made }
    if (!r.free) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { for ((k, t) in listOf(0 to "Todos ${l.size}", 1 to "Certos $hits", 2 to "Errados ${l.size - hits}")) Chip(t, only == k) { only = k } }
    val seen = l.filter { r.free || only == 0 || it.value.first.made == (only == 1) }; if (seen.isEmpty()) Text(if (only == 1) "Nenhum outro arremesso certo medido neste treino." else "Nenhum outro arremesso errado medido neste treino.", Modifier.padding(vertical = 24.dp), color = Soft, fontSize = 14.sp, lineHeight = 20.sp)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) { seen.forEachIndexed { n, (i, q) -> val (s, x) = q; if (n > 0) HorizontalDivider(color = Rule)
        Row(Modifier.fillMaxWidth().clickable { close(); pick(s.id) }.heightIn(min = 56.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { if (!r.free) Canvas(Modifier.size(16.dp)) { mark(s.made, center, 6.dp.toPx()) }
            Column(Modifier.weight(1f).padding(start = if (r.free) 0.dp else 12.dp, end = 12.dp)) { Text("Arremesso ${i + 1}", fontSize = 16.sp, fontWeight = if (s.id == now) FontWeight.Bold else FontWeight.Medium); Text(shotNote(s, x), color = Soft, fontSize = 13.sp) }
            if (s.id == now || s.id == across) Text(if (s.id == now) "na tela" else "do outro lado", Modifier.padding(end = 12.dp), color = Soft, fontSize = 13.sp); Text("${x!!.score}", color = scoreTone(x.score), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) } } } }
/** Certo ou errado e a altura do salto. Sem cesta na imagem, só o salto. */
private fun shotNote(s: SavedShot, x: XShot?) = if (XRays.free(s.id)) x?.get("impulso")?.let { "Salto de ${it.text}" } ?: "Braço ${if (x?.right != false) "direito" else "esquerdo"}" else (if (s.made) "Certo" else "Errado") + (x?.get("impulso")?.let { ", salto de ${it.text}" } ?: "")
/** Acertou? Nulo quando só o movimento foi filmado. */ private val SavedShot.hit: Boolean? get() = made.takeIf { !XRays.free(id) }
/** Os dois arremessos da comparação: tocar num deles troca por outro, certo ou errado. */
@Composable private fun Duel(r: Run, a: Long, b: Long, modifier: Modifier, set: (Long, Long) -> Unit) { var side by remember { mutableStateOf<Int?>(null) }
    Row(modifier, Arrangement.spacedBy(8.dp)) { listOf(a, b).forEachIndexed { n, id -> val i = r.l.indexOfFirst { it.first.id == id }; val (s, x) = r.l.getOrNull(i) ?: return@forEachIndexed
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Card).clickable(onClickLabel = "Trocar o arremesso") { side = n }.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Fit("Arremesso ${i + 1}", 16f, Modifier.weight(1f), color = Ink, weight = FontWeight.SemiBold, min = 11f); Glyph(Ic.DOWN, Soft, 18) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { if (!r.free) { Canvas(Modifier.size(10.dp)) { mark(s.made, center, 4.dp.toPx()) }; Fit(if (s.made) "Certo" else "Errado", 13f, Modifier.weight(1f).padding(start = 8.dp), color = Soft, min = 9f) }; if (x != null) { Text("Nota", Modifier.padding(end = 4.dp), color = Soft, fontSize = 13.sp, maxLines = 1); Text("${x.score}", color = scoreTone(x.score), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) } } } } }
    side?.let { n -> PickShot(r, if (n == 0) a else b, null, if (n == 0) b else a, { side = null }) { if (it == (if (n == 0) b else a)) set(b, a) else if (n == 0) set(it, b) else set(a, it) } } }
/** Os dois que a pessoa escolheu em cada treino. */ private val chosen = androidx.compose.runtime.mutableStateMapOf<Long, Pair<Long, Long>>()

/** Na entrada, ficou escolhido só o movimento. */ private const val XRAY_MOVE = "raiox_movimento"
/** Liga e desliga o corpo ao vivo; sem nada guardado, ligado. */ const val XRAY_LIVE = "raiox_vivo"

/** As áreas abertas continuam abertas ao passar de um arremesso para outro. */ internal val opened = androidx.compose.runtime.mutableStateMapOf<String, Boolean>("arremessos" to true)
/** Uma área da análise: recolhida mostra só o nome e o resumo; o toque abre e fecha. */
@Composable private fun Fold(id: String, title: String, sum: String?, tone: Color = Soft, pad: Boolean = false, content: @Composable ColumnScope.() -> Unit) { val on = opened[id] == true
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(Card)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Fechar $title" else "Abrir $title") { opened[id] = !on }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold); if (sum != null) Text(sum, Modifier.padding(start = 8.dp), color = tone, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End); Glyph(Ic.DOWN, Soft, 20, Modifier.padding(start = 8.dp).rotate(if (on) 180f else 0f)) }
        if (on) Column(Modifier.fillMaxWidth().then(if (pad) Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp) else Modifier), content = content) } }
/** As áreas do corpo e as medidas de cada uma. */
internal val AREAS = listOf(Triple("pes", "Pés", listOf("base", "pes_direcao")), Triple("pernas", "Pernas", listOf("joelho", "impulso")), Triple("braco", "Braço", listOf("cotovelo_base", "cotovelo", "segura")), Triple("tronco", "Tronco", listOf("inclinacao")), Triple("ritmo", "Ritmo", listOf("tempo")))
/** Quanto uma área valeu, de 0 a 100, pelo peso de cada medida. */
internal fun worth(l: List<Check>): Int? { val k = l.filter { it.weight > 0 }; return if (k.isEmpty()) null else (100 * k.sumOf { (it.points * it.weight).toDouble() } / k.sumOf { it.weight }).roundToInt() }

/** O que a lista de arremessos mostra: 0 todos, 1 certos, 2 errados. Continua ao abrir um arremesso e voltar. */
private val filter = mutableStateOf(0)
private class Run(val s: Session, val l: List<Pair<SavedShot, XShot?>>) { /** Só o movimento, sem cesta na imagem. */ val free = XRays.free(s.id); val seen = l.mapNotNull { it.second }; val score = seen.map { it.score }.let { if (it.isEmpty()) null else it.average().roundToInt() } }
private fun steady(l: List<XShot>) = FormReader.steady(l.map { x -> x.checks.map { it.id to it.value } })
/** O treino do histórico ou a análise só do movimento. */
private fun runOf(c: Context, store: Store, id: Long): Run? = if (XRays.free(id)) XRays.moves(c, store.player.id).firstOrNull { it.first.id == id }?.let { Run(it.first, it.second) } else store.sessions(store.player.id).firstOrNull { it.id == id }?.let { Run(it, XRays.of(c, it, store.shots(id))) }
@Composable private fun <T> loaded(store: Store, vararg k: Any?, read: (Context) -> T): T? { val ctx = LocalContext.current; val v = XRays.version; val d = store.version; val key = listOf(read.javaClass.name, *k)
    // Ao voltar, começa pelo que já estava na tela: sem isso a página encolhe por um instante e perde o lugar da rolagem.
    @Suppress("UNCHECKED_CAST") return produceState(kept[key] as T?, v, d, *k) { value = withContext(Dispatchers.IO) { read(ctx) }.also { kept.remove(key); if (it != null) kept[key] = it; while (kept.size > 4) kept.remove(kept.keys.first()) } }.value }
private val kept = LinkedHashMap<List<Any?>, Any>()

/** Aviso honesto, no fim de cada tela. */
@Composable private fun Fine(text: String) = Text(text, Modifier.padding(top = 16.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp)
private const val ESTIMATE = "As medidas são estimativas feitas pela imagem, em duas dimensões. Mudar o celular de lugar muda os números: para comparar treinos, filme sempre do mesmo ponto."

/** Entrada do Raio-X: como posicionar, quantos arremessos, câmera ou vídeo, e o que já foi medido. */
@Composable fun ColumnScope.XRayHome(store: Store, back: () -> Unit, open: (Long) -> Unit, video: (move: Boolean) -> Unit, start: (move: Boolean) -> Unit) {
    val side = wide(); val pl = store.player; var move by remember { mutableStateOf(store.text(XRAY_MOVE) == "1") }
    val runs = loaded(store, pl.id) { c -> if (!XRays.any(c)) emptyList() else store.sessions(pl.id).filter { it.drill == Drills.shooting.first().id }.map { Run(it, XRays.of(c, it, store.shots(it.id))) }.filter { it.seen.isNotEmpty() }.plus(XRays.moves(c, pl.id).map { Run(it.first, it.second) }).sortedByDescending { it.s.start } }
    Head("Raio-X do arremesso", back)
    val art = @Composable { m: Modifier -> Column(m.clip(RoundedCornerShape(20.dp)).background(Color(0xFF17191C)).padding(16.dp)) { Row(Modifier.fillMaxWidth().height(150.dp)) { for (p in Phase.entries) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Stick(SAMPLE, p, Modifier.fillMaxWidth().weight(1f)); Fit(p.title, 13f, Modifier.padding(horizontal = 4.dp), Color.White, FontWeight.SemiBold, min = 9f) } }
        Text("A cada arremesso, até oito fotos suas com os ângulos do corpo, uma nota e o que melhorar.", Modifier.padding(top = 16.dp), color = Color.White.copy(alpha = .8f), fontSize = 16.sp, lineHeight = 24.sp) } }
    val go = @Composable { Column { Segments(listOf("Com a cesta", "Só o movimento"), if (move) 1 else 0) { move = it == 1; store.putText(XRAY_MOVE, if (move) "1" else null) }
        Text(if (move) "Filme só o jogador, com ou sem bola. A cesta não precisa aparecer." else "Filme o jogador e o aro. Além do corpo, o app conta acertos e erros.", Modifier.padding(start = 4.dp, top = 8.dp, bottom = 16.dp).heightIn(min = 40.dp), color = Soft, fontSize = 14.sp, lineHeight = 20.sp)
        BigButton("Gravar com a câmera", Modifier.fillMaxWidth()) { start(move) }; BigButton("Analisar um vídeo", Modifier.fillMaxWidth().padding(top = 8.dp), strong = false) { video(move) }
        Text("A câmera grava primeiro, sem analisar nada. Quando você para, o app analisa o vídeo quadro a quadro.", Modifier.padding(start = 4.dp, top = 16.dp), color = Soft, fontSize = 14.sp, lineHeight = 20.sp) } }
    if (side) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { art(Modifier.weight(1f)); Box(Modifier.weight(1f)) { go() } } else { art(Modifier.fillMaxWidth()); Spacer(Modifier.height(16.dp)); go() }
    var liveBody by remember { mutableStateOf(store.text(XRAY_LIVE) != "0") }
    Pack("Durante a análise") { SwitchLine(Ic.BODY, "Mostrar o corpo", liveBody, { liveBody = it; store.putText(XRAY_LIVE, if (it) null else "0") }, note = "Desenha os ossos e os ângulos por cima do vídeo.", last = true) }
    Fold("posicao", "Como posicionar o celular", null) { Line(Ic.SIDE, "Fique de lado para o celular", note = if (move) "O braço que arremessa vira para a câmera. De frente, a dobra do joelho não aparece e fica sem nota." else "O braço que arremessa vira para a câmera. É assim que os ângulos saem certos.", end = {}, click = null)
        Line(Ic.FRAME, if (move) "Corpo inteiro na imagem" else "Corpo inteiro e aro na imagem", note = if (move) "Da cabeça aos pés, com espaço em cima para os braços." else "Da cabeça aos pés, com espaço em cima para a bola subir.", end = {}, click = null); Line(Ic.TRIPOD, "Celular parado", note = if (move) "Apoiado ou num tripé, na altura da cintura, a uns 3 metros." else "Apoiado ou num tripé, na altura da cintura, a uns 4 a 6 metros.", last = true, end = {}, click = null) }
    if (runs == null) Text("Carregando suas análises…", Modifier.padding(start = 4.dp, top = 24.dp), color = Soft, fontSize = 14.sp)
    runs?.takeIf { it.isNotEmpty() }?.let { l -> val all = l.flatMap { it.seen }; fun avg(id: String) = all.mapNotNull { it[id]?.value }.let { if (it.isEmpty()) "–" else "${it.average().roundToInt()}°" }
        Pack("Suas médias, em ${all.size} ${if (all.size == 1) "arremesso medido" else "arremessos medidos"}") { FactRow(listOf("${all.map { it.score }.average().roundToInt()}" to "Nota", avg("cotovelo") to "Cotovelo", avg("joelho") to "Joelho")) }
        val goal = { id: String -> all.firstNotNullOfOrNull { it[id] }?.ideal }; val gc = goal("cotovelo"); val gj = goal("joelho"); if (gc != null && gj != null) Text("Ideal: cotovelo de $gc na soltura e joelho de $gj na preparação.", Modifier.padding(start = 4.dp, top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp)
        Pack("Análises anteriores") { l.forEachIndexed { i, r -> Line(null, java.text.SimpleDateFormat("d 'de' MMMM, HH:mm", br).format(java.util.Date(r.s.start)), value = "Nota ${r.score}", note = if (r.free) "Só o movimento, ${r.l.size} ${if (r.l.size == 1) "arremesso" else "arremessos"}" else "${r.s.made} de ${r.s.total} cestas", last = i == l.lastIndex) { open(r.s.id) } } } }
    Fine("$ESTIMATE As fotos ficam só neste celular e não são enviadas para ninguém.")
}

/** Quais arremessos têm algo para ajustar: cada um diz o que é. */
private fun review(n: List<Int>) = if (n.size == 1) "Vale rever o arremesso ${n[0]}." else if (n.size <= 4) "Vale rever os arremessos ${n.dropLast(1).joinToString(", ")} e ${n.last()}." else "Vale rever ${n.size} arremessos: os de nota mais baixa primeiro."

/** Um treino com Raio-X: os números, a diferença entre cesta e erro e cada arremesso com as suas fotos. */
@Composable fun ColumnScope.XRaySession(store: Store, id: Long, back: () -> Unit, open: (Long) -> Unit, compare: (Long, Long) -> Unit) {
    val r = loaded(store, id) { c -> runOf(c, store, id) }; val free = XRays.free(id)
    val side = wide(); Head(if (free) "Raio-X do movimento" else "Raio-X do treino", back); if (r == null) { Text("Carregando…", color = Soft); return }
    if (XRays.busy > 0) Row(Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(16.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), color = Ball, strokeWidth = 2.dp); Text("Medindo os últimos arremessos…", Modifier.padding(start = 16.dp), fontSize = 16.sp) }
    var only by filter; val hits = r.l.count { it.first.made }; val basic = if (free) listOf(Triple("Arremessos", null as String?, "${r.l.size}")) else listOf(Triple("Cestas", null as String?, "$hits de ${r.l.size}"), Triple("Acerto", null as String?, "${pct(hits, r.l.size)}%"))
    if (r.seen.isEmpty()) { Facts(basic); if (XRays.busy == 0) Text("O corpo não apareceu bem em nenhum arremesso. Deixe a pessoa inteira na imagem, de lado, a uns 4 a 6 metros do celular.", Modifier.padding(top = 16.dp), color = Soft, fontSize = 16.sp, lineHeight = 24.sp) }
    else {
        // O que mais aparece fora da faixa é o que mais vale treinar.
        fun worst(l: List<XShot>) = l.flatMap { it.checks.filter { c -> c.tip != null } }.groupBy { it.id }.values.maxByOrNull { k -> k.sumOf { ((1 - it.points) * it.weight).toDouble() } }
        val bad = worst(r.seen)
        Hero("Nota média", r.score, if (bad != null && r.score!! >= 90 && bad.size * 3 < r.seen.size) "Movimento muito perto do ideal. " + review(r.l.withIndex().filter { (_, q) -> q.second?.checks?.any { it.tip != null } == true }.map { it.index + 1 }) else if (bad == null) "${if (r.seen.all { x -> x.checks.all { it.weight == 0 || it.gap == 0f } }) "Tudo dentro do ideal" else "Tudo no ideal ou bem perto dele"}. Mantenha o movimento e aumente a distância aos poucos." else bad.groupBy { it.tip }.maxBy { it.value.size }.key!!)
        // O mesmo jogador, um erro e um acerto: é a comparação que qualquer um entende. Sem os dois, o melhor e o pior; com um só, ele mesmo.
        val pair = run { val e = r.l.withIndex().filter { it.value.second != null }; fun take(q: IndexedValue<Pair<SavedShot, XShot?>>) = Take("Arremesso ${q.index + 1}", q.value.first.hit, q.value.second!!)
            val mine = chosen[id]?.toList()?.mapNotNull { k -> e.firstOrNull { it.value.first.id == k } }?.takeIf { it.size == 2 }
            val ok = e.filter { it.value.first.made }.maxByOrNull { it.value.second!!.score }; val no = e.filter { !it.value.first.made }.minByOrNull { it.value.second!!.score }
            if (mine != null) mine.map(::take) else if (ok != null && no != null) listOf(take(no), take(ok)) else if (e.size > 1) { val lo = e.minBy { it.value.second!!.score }; val hi = e.last { q -> q !== lo && q.value.second!!.score == e.filter { it !== lo }.maxOf { it.value.second!!.score } }; listOf(take(lo), take(hi)) } else listOf(take(e[0])) }
        if (pair.size > 1) { Text("Compare dois arremessos", Modifier.padding(start = 4.dp, top = 24.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Duel(r, pair[0].x.id, pair[1].x.id, Modifier.fillMaxWidth().padding(top = 8.dp)) { a, b -> chosen[id] = a to b } }
        Lesson(pair, side, Modifier.padding(top = if (pair.size > 1) 8.dp else 24.dp))
        if (pair.size > 1) BigButton("Abrir a comparação completa", Modifier.fillMaxWidth().padding(top = 8.dp), strong = false) { compare(pair[0].x.id, pair[1].x.id) }
        Facts(basic + listOfNotNull(steady(r.seen)?.let { Triple("Regularidade", "Quanto o movimento se repete", "$it%") }))
        val a = r.l.filter { it.first.made }.mapNotNull { it.second }; val b = r.l.filter { !it.first.made }.mapNotNull { it.second }
        fun mean(l: List<XShot>, k: String): Check? { val v = l.mapNotNull { it[k] }; return v.firstOrNull()?.let { Check(k, it.name, v.map { c -> c.value }.average().toFloat(), it.unit, it.lo, it.hi, v.map { c -> c.points }.average().toFloat(), it.weight, null) } }
        // A média pode cair no ideal com cada arremesso para um lado: aí conta quantos ficaram mesmo.
        fun kept(l: List<XShot>, k: String) = l.mapNotNull { it[k] }.let { v -> v.count { it.gap == 0f } to v.size }
        fun far(l: List<XShot>, k: String): String? { val c = mean(l, k)?.takeIf { it.weight > 0 } ?: return null; val (n, of) = kept(l, k); return if (c.gap != 0f || n == of) c.gapText else "$n de $of no ideal" }
        fun hue(l: List<XShot>, k: String): Color { val c = mean(l, k)?.takeIf { it.weight > 0 } ?: return Ink; val (n, of) = kept(l, k); return if (c.gap == 0f && n < of) Ink /* a média é boa, mas nem todos ficaram nela: sem cor de aprovado nem de errado */ else tone(c) }
        /** A média de uma medida, com cada arremesso na borda do desenho e uma dica só. */
        fun part(k: String): BodyPart? { val c = mean(r.seen, k) ?: return null; val out = r.seen.mapNotNull { it[k] }.filter { it.tip != null }.groupBy { it.tip!! }.entries.sortedByDescending { it.value.size }; val n = out.sumOf { it.value.size }; val of = r.seen.count { it[k] != null }
            val tip = if (c.weight == 0 || n * 5 <= of) null else if (out.size > 1 && out[1].value.size * 3 >= n) "Ora falta, ora passa. Procure repetir sempre o mesmo movimento." else if (c.gap == 0f) "Nos que ficaram mais longe do ideal: ${out[0].key.replaceFirstChar { it.lowercase() }}" else out[0].key
            return BodyPart(c, hue(r.seen, k), far(r.seen, k), tip, if (c.weight == 0) emptyList() else r.l.mapNotNull { (q, x) -> x?.get(k)?.let { it.value to (free || q.made) } }, mean(a, k)?.text, if (free) null else mean(b, k)?.text) }
        if (!free) Fold("certos_errados", "Acertos e erros", "$hits ${if (hits == 1) "certo" else "certos"}, ${r.l.size - hits} ${if (r.l.size - hits == 1) "errado" else "errados"}", pad = true) {
            val note = { l: List<XShot> -> if (l.isEmpty()) null else l.map { it.score }.average().roundToInt() }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) { for ((t, l, k) in listOf(Triple("Certos", a, Make), Triple("Errados", b, Miss))) Column(Modifier.weight(1f)) { Text(t, color = k, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Row(verticalAlignment = Alignment.Bottom) { Num(note(l)?.toString() ?: "–", 28); Text("nota média", Modifier.padding(start = 8.dp, bottom = 4.dp), color = Soft, fontSize = 13.sp) }; Text("${l.size} ${if (l.size == 1) "medido" else "medidos"}", color = Soft, fontSize = 13.sp) } }
            // A medida que mais muda de um grupo para o outro, comparada com a folga de cada uma.
            val gap = if (a.isEmpty() || b.isEmpty()) null else AREAS.flatMap { it.third }.mapNotNull { k -> val x = mean(a, k); val y = mean(b, k); if (x == null || y == null || x.weight == 0) null else Triple(x, y, abs(x.value - y.value) / when (x.unit) { "°" -> 10f; "s" -> .15f; else -> .3f }) }.maxByOrNull { it.third }?.takeIf { it.third >= 1f }
            if (a.isNotEmpty() && b.isNotEmpty()) { HorizontalDivider(Modifier.padding(vertical = 16.dp), color = Rule); Text("O que mais muda", Modifier.padding(bottom = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (gap != null) part(gap.first.id)?.let { PartView(BodyPart(it.c, it.hue, it.side, null, it.shots, it.made, it.missed), Modifier.fillMaxWidth())
                    if (abs(gap.first.gap) > abs(gap.second.gap)) Text("Aqui os certos ficaram mais longe do ideal do que os errados. Com poucos arremessos, pode ser acaso.", Modifier.padding(top = 16.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp) } else Text("O movimento foi parecido nos certos e nos errados. A diferença pode estar na força ou na direção da bola.", color = Soft, fontSize = 13.sp, lineHeight = 24.sp) }
            // Só quando o conselho dos errados é outro: repetir a frase do topo não ajuda.
            worst(b)?.takeIf { it[0].id != bad?.get(0)?.id && it[0].id != gap?.first?.id }?.let { w -> Text("Nos errados, cuide também de: ${w[0].name.lowercase()}", Modifier.padding(top = 16.dp), fontSize = 16.sp, lineHeight = 24.sp) }
            if (a.size < 3 || b.size < 3) Text("Com poucos arremessos medidos de cada lado, a diferença pode ser acaso.", Modifier.padding(top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp) }
        val areas = AREAS.map { (k, name, ids) -> Triple(k, name, ids.mapNotNull(::part)) }.filter { it.third.isNotEmpty() }
        Pack("Medidas de cada parte") { areas.forEachIndexed { n, (k, name, l) -> val all = r.seen.flatMap { x -> x.checks.filter { c -> l.any { it.c.id == c.id } } }; AreaRow(k, k, name, status(all), worth(all), n == areas.lastIndex) { Parts(l, side) } } }
        Text("Em verde, a faixa ideal. Cada ponto é um arremesso" + if (free) "." else ": cheio entrou, vazado errou.", Modifier.padding(start = 4.dp, top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp)
    }
    // O número é o da ordem do treino e não muda com o filtro.
    val shown = r.l.withIndex().filter { (_, q) -> when (if (free) 0 else only) { 1 -> q.first.made; 2 -> !q.first.made; else -> true } }
    if (r.l.any { it.first.x != null }) Fold("mapa", "De onde você arremessou", null, pad = true) { CourtMap(emptyMap(), null, dots = r.l.map { it.first }) }
    Fold("arremessos", "Cada arremesso", "${r.l.size}") {
        if (!free) FlowRow(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for ((k, t) in listOf(0 to "Todos ${r.l.size}", 1 to "Certos $hits", 2 to "Errados ${r.l.size - hits}")) Chip(t, only == k) { only = k } }
        if (shown.isEmpty()) Text(if (only == 1) "Nenhum arremesso certo neste treino." else "Nenhum arremesso errado neste treino.", Modifier.padding(16.dp), color = Soft, fontSize = 16.sp)
        shown.forEachIndexed { n, (i, q) -> val (s, x) = q; val on = x != null && opened["t${s.id}"] == true
            if (n > 0) HorizontalDivider(color = Rule)
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().then(if (x != null) Modifier.clickable(onClickLabel = if (on) "Fechar" else "Ver as fotos") { opened["t${s.id}"] = !on } else Modifier).heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { if (!free) Canvas(Modifier.size(16.dp)) { mark(s.made, center, 6.dp.toPx()) }
                    Column(Modifier.padding(start = if (free) 0.dp else 8.dp, end = 8.dp).weight(1f)) { Text("Arremesso ${i + 1}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(shotNote(s, x) + if (x == null && XRays.busy == 0) ", não deu para ler o corpo" else "", color = Soft, fontSize = 13.sp, lineHeight = 20.sp) }
                    if (x != null) { Text("Nota ${x.score}", color = scoreTone(x.score), fontSize = 16.sp, fontWeight = FontWeight.Bold); Glyph(Ic.DOWN, Soft, 18, Modifier.padding(start = 8.dp).rotate(if (on) 180f else 0f)) } else Text("Sem nota", color = Soft, fontSize = 13.sp) }
                if (on && x != null) { Strip(x, 118.dp, Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(210.dp), small = true); BigButton("Ver a análise completa", Modifier.fillMaxWidth().padding(16.dp), strong = false) { open(x.id) } } } } }
    if (free) { var ask by remember { mutableStateOf(false) }; val ctx = LocalContext.current; BigButton("Apagar esta análise", Modifier.fillMaxWidth().padding(top = 16.dp), strong = false, tint = Miss) { ask = true }
        if (ask) androidx.compose.material3.AlertDialog({ ask = false }, { androidx.compose.material3.TextButton({ ask = false; XRays.erase(ctx, id); back() }) { Text("Apagar", color = Miss) } }, dismissButton = { androidx.compose.material3.TextButton({ ask = false }) { Text("Cancelar") } }, title = { Text("Apagar esta análise?") }, text = { Text("As fotos e as medidas saem deste celular e não voltam. O vídeo continua na galeria.") }) }
    Fine(ESTIMATE + if (free) " Esta análise não entra no seu histórico de acertos." else "")
}

/** A ficha completa de um arremesso ou, com [other], os dois lado a lado. */
@Composable fun ColumnScope.XRayShot(store: Store, session: Long, id: Long, other: Long?, back: () -> Unit, go: (Long, Long?) -> Unit) {
    val r = loaded(store, session) { c -> runOf(c, store, session) }; val side = wide()
    val i = r?.l?.indexOfFirst { it.first.id == id } ?: -1; Head(if (other != null) "Comparar" else if (i < 0) "Raio-X" else "Arremesso ${i + 1}", back); if (r == null) { Text("Carregando…", color = Soft); return }; val me = r.l.getOrNull(i); val x = me?.second ?: run { Text("Este Raio-X não está mais guardado.", color = Soft); return }; val s = me.first
    fun name(k: Long) = "Arremesso ${r.l.indexOfFirst { it.first.id == k } + 1}"
    val list = r.l.filter { it.second != null }.map { it.first.id }
    if (other != null) { val z = r.l.firstOrNull { it.first.id == other }?.second ?: return; val zs = r.l.first { it.first.id == other }.first
        Duel(r, id, other, Modifier.fillMaxWidth()) { a, b -> chosen[session] = a to b; go(a, b) }; Lesson(listOf(Take(name(id), s.hit, x), Take(name(other), zs.hit, z)), side, Modifier.padding(top = 8.dp)); Text("Câmera lenta", Modifier.padding(top = 24.dp, bottom = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold); SlowKeyed(listOf(name(id) to x, name(other) to z), side)
        // O que mais separa os dois, pesando cada medida.
        FormReader.apart(x.checks, z.checks)?.let { (a, b) -> val first = a.points > b.points; val best = if (first) name(id) else name(other); val worse = if (first) name(other) else name(id); val good = if (first) a else b; val bad = if (first) b else a
            Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).background(Card).padding(16.dp)) { Text("O que mais pesou", color = Soft, fontSize = 13.sp); Fit(a.name, 16f, Modifier.padding(top = 2.dp), weight = FontWeight.SemiBold); Text("O ideal é ${a.ideal}. $best ${if (good.gap == 0f) "ficou no ideal, com ${good.text}" else "chegou mais perto, com ${good.text}"}. $worse ficou com ${bad.text}, ${bad.gapText.replaceFirstChar(Char::lowercase)}." + (bad.tip?.let { " $it" } ?: ""), Modifier.padding(top = 4.dp), color = Soft, fontSize = 13.sp, lineHeight = 24.sp) } }
        Versus(Take(name(id), s.hit, x), Take(name(other), zs.hit, z))
        if ((x["base"] == null) != (z["base"] == null)) Text("Os dois parecem filmados de ângulos diferentes: compare com cuidado.", Modifier.padding(top = 8.dp, start = 4.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp)
        Fine(ESTIMATE); return }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { Box(Modifier.weight(1f)) { Hero(if (s.hit == null) "Nota do movimento" else if (s.made) "Certo" else "Errado", x.score, x.checks.filter { it.tip != null }.maxByOrNull { (1 - it.points) * it.weight }?.tip ?: if (s.hit != false) "Movimento dentro do ideal." else "O corpo fez o movimento certo. O erro foi na força ou na direção da bola.", note = (if (s.hit == null) "" else "A nota é do movimento do corpo, não da cesta. ") + "Braço ${if (x.right) "direito" else "esquerdo"}" + if (s.x != null && s.y != null) ", a %.1f m do aro".format(br, hypot(s.x, s.y)) else "", tone = if (s.hit == null) Soft else if (s.made) Make else Miss) }
        val k = list.indexOf(id); if (list.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { IconBtn(Ic.BACK, "Arremesso anterior", box = 48) { go(list[(k - 1 + list.size) % list.size], null) }; IconBtn(Ic.NEXT, "Próximo arremesso", box = 48) { go(list[(k + 1) % list.size], null) } } }
    Lesson(listOf(Take(name(id), s.hit, x)), side, Modifier.padding(top = 24.dp)); Text("Fotos do movimento", Modifier.padding(start = 4.dp, top = 24.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    Strip(x, if (side) 172.dp else 158.dp, Modifier.fillMaxWidth().padding(top = 8.dp).height(if (side) 300.dp else 296.dp))
    if (x.moments.size > 3) Text("${x.moments.size} momentos. Arraste para o lado e toque para ver em tela cheia.", Modifier.padding(start = 4.dp, top = 8.dp), color = Soft, fontSize = 13.sp)
    val areas = AREAS.map { (k, n, ids) -> Triple(k, n, ids.mapNotNull { x[it] }) }.filter { it.third.isNotEmpty() }
    Pack("Medidas de cada parte") { areas.forEachIndexed { n, (k, area, c) -> AreaRow("ficha_$k", k, area, status(c), worth(c), n == areas.lastIndex) { if (k == "pes") FeetShot(x); Parts(c.map(::one), side) } } }
        Text("Em verde, a faixa ideal.", Modifier.padding(start = 4.dp, top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp)
    if (s.arc.size > 3) Fold("bola", "Caminho da bola", null, pad = true) { BallPath(s, Modifier.fillMaxWidth().height(180.dp)); Text("A linha é o caminho da bola até o aro, que é o traço." + (if (s.arc.first().second <= -.4f) " A saída da mão não apareceu na imagem: a linha começa onde a bola foi vista." else "") + if (s.arc.maxOf { it.first } - s.arc.minOf { it.first } < 1.6f) " Com a câmera atrás do jogador, ela fica quase reta para cima." else "", Modifier.padding(top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp) }
    Fold("lenta", "Câmera lenta", null, pad = true) { SlowKeyed(listOf(name(id) to x), side) }
    if (list.size > 1) { var pick by remember { mutableStateOf(false) }; BigButton("Comparar com outro arremesso", Modifier.fillMaxWidth().padding(top = 16.dp), strong = false) { pick = true }; if (pick) PickShot(r, null, id, null, { pick = false }) { go(id, it) } }
    Fine(ESTIMATE)
}

/** Um arremesso de exemplo, desenhado à mão, para a tela de entrada. */
internal val SAMPLE: XShot by lazy {
    fun f(vararg v: Int) = XFrame(0, 200, 300, listOf(0, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28, 31, 32).mapIndexed { i, k -> k to Pt(v[i * 2].toFloat(), v[i * 2 + 1].toFloat()) }.toMap())
    XShot(-1, 0, 0, true, 90, emptyList(), mapOf(
        Phase.SET to f(112, 78, 102, 76, 102, 76, 92, 112, 100, 112, 118, 142, 124, 140, 128, 108, 132, 104, 72, 178, 80, 178, 112, 212, 120, 212, 82, 256, 92, 256, 98, 264, 110, 264),
        Phase.RELEASE to f(108, 62, 98, 60, 98, 60, 92, 96, 100, 96, 118, 62, 122, 62, 122, 34, 136, 24, 92, 164, 100, 164, 94, 212, 104, 212, 90, 256, 100, 256, 104, 266, 116, 266),
        Phase.FINISH to f(110, 58, 100, 56, 100, 56, 94, 92, 102, 92, 120, 68, 126, 62, 134, 48, 154, 34, 96, 160, 104, 160, 98, 208, 106, 208, 92, 252, 102, 252, 106, 262, 118, 262)), emptyMap(), emptyMap(), emptyList()) }
