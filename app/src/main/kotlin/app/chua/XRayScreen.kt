package app.chua

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.contentDescription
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
private fun tone(c: Check) = if (c.gap == 0f) Make else if (c.points >= .4f) Gold else Miss
private val br = Locale("pt", "BR")

// ---------------------------------------------------------------- o corpo desenhado

private val BONES = listOf(11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16, 11 to 23, 12 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28, 27 to 31, 28 to 32)
/** Corpo do Raio-X: ossos, cabeça, quadril, a base dos pés e os ângulos do cotovelo e do joelho do braço que arremessa. [m] nulo: sem os números. */
fun DrawScope.xbody(p: Map<Int, Offset>, right: Boolean, m: TextMeasurer?, ground: Boolean = true, sp: Float = 15f, bone: Color = Color.White, /** Cores dos ângulos do cotovelo e do joelho. */ tones: Pair<Color, Color> = Lime to Lime) {
    fun mid(a: Int, b: Int): Offset? { val x = p[a]; val y = p[b]; return if (x != null && y != null) (x + y) / 2f else x ?: y }
    val sh = mid(11, 12) ?: return; val hp = mid(23, 24) ?: return; val torso = (sh - hp).getDistance(); if (torso < 4f) return; val w = (torso * .045f).coerceIn(1.5.dp.toPx(), 4.dp.toPx())
    // A base: onde os pés apoiam.
    if (ground) { val a = p[27]; val b = p[28]; if (a != null && b != null) { val c = (a + b) / 2f; val rx = maxOf(abs(a.x - b.x) / 2 + torso * .2f, torso * .34f); val y = maxOf(a.y, b.y) + torso * .1f
        drawOval(Ball, Offset(c.x - rx, y - rx * .2f), Size(rx * 2, rx * .4f), alpha = .28f); drawOval(Ball, Offset(c.x - rx, y - rx * .2f), Size(rx * 2, rx * .4f), style = Stroke(w * .7f)) } }
    val arm = if (right) setOf(12, 14, 16) else setOf(11, 13, 15)
    for ((a, b) in BONES) { val x = p[a] ?: continue; val y = p[b] ?: continue; drawLine(Color.Black, x, y, w * 1.9f, StrokeCap.Round, alpha = .35f); drawLine(if (a in arm && b in arm) Ball else bone, x, y, w, StrokeCap.Round) }
    p[23]?.let { a -> p[24]?.let { b -> val e = (b - a) * .35f; drawLine(Gold, a - e, b + e, w * 1.3f, StrokeCap.Round) } }
    p[0]?.let { n -> val ear = mid(7, 8) ?: n; drawCircle(bone, torso * .2f, (n + ear) / 2f, style = Stroke(w)) }
    for ((k, o) in p) if (k in 11..16 || k in 23..28) drawCircle(bone, w * .95f, o)
    for ((q, hue) in listOf((if (right) Triple(12, 14, 16) else Triple(11, 13, 15)) to tones.first, (if (right) Triple(24, 26, 28) else Triple(23, 25, 27)) to tones.second)) { val (i, j, k) = q; corner(p[i] ?: continue, p[j] ?: continue, p[k] ?: continue, torso * .26f, w, m, sp, hue) }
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
    g.shots.lastOrNull()?.takeIf { card == it.shot.id && (wide || !fix) }?.let { e -> LiveCard(g.shots.size, e.shot, xr.results[e.shot.id], ready, xr.full, Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).padding(bottom = if (wide) 0.dp else 60.dp).clickable { card = null }) }
    Column(Modifier.align(Alignment.BottomStart), Arrangement.spacedBy(8.dp)) {
        if (fix && g.shots.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GlassButton("Trocar último") { g.flipLast() }; GlassButton("Apagar último") { g.dropLast() } }
        ShootMenu(store, recording, "Encerrar", rec = rec, end = end) { var on by remember { mutableStateOf(xr.show) }; GlassButton("Corpo", Modifier.semantics { contentDescription = if (on) "Corpo ao vivo, ligado" else "Corpo ao vivo, desligado" }, on = on) { on = !on; xr.show = on; store.putText(XRAY_LIVE, if (on) null else "0") }; GlassButton("Corrigir", on = fix) { fix = !fix } } }
}

/** A ficha que aparece na câmera: número, resultado, o caminho da bola e as fotos. */
@Composable private fun LiveCard(n: Int, s: SavedShot, x: XShot?, ready: Boolean, full: Boolean, modifier: Modifier) = Column(modifier.widthIn(max = 420.dp).background(Color(0xEB0D0E10), RoundedCornerShape(16.dp)).padding(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Arremesso $n", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(8.dp)); Text(if (s.made) "Cesta" else "Erro", color = if (s.made) Lime else Miss, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f)); if (x != null) Text("Nota ${x.score}", color = scoreTone(x.score), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
    if (x == null) Text(if (!ready) "Medindo o corpo…" else if (full) "O celular está sem espaço para guardar as fotos deste arremesso." else "O corpo não apareceu inteiro neste arremesso. Afaste um pouco o celular.", Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = .8f), fontSize = 13.sp, lineHeight = 17.sp)
    else Row(Modifier.padding(top = 8.dp).height(150.dp), Arrangement.spacedBy(6.dp)) { if (s.arc.size > 3) BallPath(s, Modifier.width(62.dp).fillMaxHeight()); Strip(x, 94.dp, Modifier.weight(1f).fillMaxHeight(), small = true) } }

/** O caminho da bola da mão até o aro. */
@Composable fun BallPath(s: SavedShot, modifier: Modifier) { val a = remember(s) { tidyArc(s.arc, s.made) }
    Canvas(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF17191C)).semantics { contentDescription = "Caminho da bola" }) { if (a.size < 3) return@Canvas
        val l = minOf(-.8f, a.minOf { it.first }); val r = maxOf(.8f, a.maxOf { it.first }); val t = a.minOf { it.second }; val b = maxOf(1f, a.maxOf { it.second }); val pad = 9.dp.toPx(); val k = minOf((size.width - 2 * pad) / (r - l), (size.height - 2 * pad) / (b - t))
        fun at(p: Pair<Float, Float>) = Offset((size.width - (l + r) * k) / 2 + p.first * k, (size.height - (t + b) * k) / 2 + p.second * k)
        val c = if (s.made) Lime else Miss; line(a.map(::at), c, 2.5.dp.toPx(), dashed = !s.made); drawLine(Ball, at(-.5f to 0f), at(.5f to 0f), 3.dp.toPx(), StrokeCap.Round); drawCircle(c, 3.5.dp.toPx(), at(a.first())) } }

// ---------------------------------------------------------------- fotos

private fun decode(f: File, small: Boolean = false): Bitmap? = if (!f.exists()) null else BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565; if (small) inSampleSize = 2 })
@Composable private fun picture(f: File, small: Boolean = false): ImageBitmap? { val v = XRays.version; return produceState<ImageBitmap?>(null, f, v) { value = withContext(Dispatchers.IO) { decode(f, small)?.asImageBitmap() } }.value }
/** Parte da foto que interessa: o jogador inteiro, com o formato do quadro em que ela vai aparecer. */
private fun frameOf(f: XFrame, ratio: Float): FloatArray { val l = f.p.filterKeys { it in 0..32 }.values; if (l.isEmpty()) return floatArrayOf(0f, 0f, f.w.toFloat(), f.h.toFloat())
    val x0 = l.minOf { it.x }; val x1 = l.maxOf { it.x }; val y0 = l.minOf { it.y }; val y1 = l.maxOf { it.y }; var h = (y1 - y0) * 1.24f; var w = maxOf((x1 - x0) * 1.35f, h * ratio); h = maxOf(h, w / ratio)
    // Nunca maior que a foto: não sobra faixa vazia em volta.
    // Só quando o corpo não caberia: antes uma faixa do lado que a cabeça ou os pés cortados.
    h = maxOf(minOf(h, f.h.toFloat(), f.w / ratio), minOf(f.h.toFloat(), (y1 - y0) * 1.08f)); w = h * ratio
    return floatArrayOf(if (w > f.w) (f.w - w) / 2 else ((x0 + x1) / 2 - w / 2).coerceIn(0f, f.w - w), ((y0 + y1) / 2 - h / 2).coerceIn(0f, (f.h - h).coerceAtLeast(0f)), w, h) }
/** Desenha a foto e o corpo no mesmo recorte. Fora da imagem fica escuro. */
private fun DrawScope.shot(img: ImageBitmap?, f: XFrame, box: FloatArray, right: Boolean, m: TextMeasurer?, sp: Float, bones: Boolean = true, tones: Pair<Color, Color> = Color.White to Color.White) { val k = size.width / box[2]; val o = Offset(-box[0] * k, -box[1] * k)
    clipRect { if (img != null) drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(o.x.roundToInt(), o.y.roundToInt()), IntSize((f.w * k).roundToInt(), (f.h * k).roundToInt()))
        if (bones) xbody(f.p.mapValues { o + Offset(it.value.x * k, it.value.y * k) }, right, m, sp = sp, tones = tones) } }
/** Nas fotos principais, cada ângulo tem a cor do resultado; nos outros momentos, sem julgamento, fica branco. */
private fun tones(x: XShot, p: Phase?): Pair<Color, Color> { val e = if (p == Phase.SET) x["cotovelo_base"] else if (p == Phase.RELEASE) x["cotovelo"] else null; val k = if (p == Phase.SET) x["joelho"] else null; return (e?.let(::tone) ?: Color.White) to (k?.let(::tone) ?: Color.White) }

/** As fotos do arremesso, do começo do movimento à queda, rolando para o lado. */
@Composable fun Strip(x: XShot, width: androidx.compose.ui.unit.Dp, modifier: Modifier, small: Boolean = false) { val l = x.moments
    // Raio-X antigo ou com poucos quadros: as três principais.
    if (l.count { it.phase != null } < x.photos.size) { Row(modifier, Arrangement.spacedBy(6.dp)) { for (p in Phase.entries) Shutter(x, p.title, p, null, Modifier.weight(1f).fillMaxHeight(), small) }; return }
    val at = androidx.compose.runtime.key(x.id) { rememberScrollState() }
    Row(modifier.horizontalScroll(at), Arrangement.spacedBy(if (small) 6.dp else 8.dp)) { for (k in l) Shutter(x, k.title, k.phase, k.frame, Modifier.width(width).fillMaxHeight(), small) } }

/** Uma das fotos, com o corpo por cima e os dois ângulos embaixo. [p]: uma das três principais; senão, o quadro [i] da câmera lenta. */
@Composable private fun Shutter(x: XShot, title: String, p: Phase?, i: Int?, modifier: Modifier, small: Boolean = false) { val ctx = LocalContext.current; val f = if (p != null) x.photos[p] else x.frames.getOrNull(i ?: -1); val img = picture(if (p != null) XRays.photo(ctx, x.id, p) else XRays.move(ctx, x.id, i ?: 0), small)
    val st = f?.let { app.chua.core.Stance(0, it.p) }; val elbow = if (p != null) x.elbow[p] else st?.let { FormReader.elbow(it, x.right) }; val knee = if (p != null) x.knee[p] else st?.let { FormReader.anyKnee(it, x.right) }
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF17191C)).semantics(mergeDescendants = true) {}) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) { if (f != null) shot(img, f, frameOf(f, size.width / size.height), x.right, null, 12f, tones = tones(x, p)) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = if (small) 3.dp else 7.dp), horizontalAlignment = Alignment.CenterHorizontally) { Fit(title, if (small) 11f else 13f, color = Color.White, weight = FontWeight.SemiBold, min = 7f)
            Fit(if (f == null) "não apareceu" else "Cotovelo ${elbow?.roundToInt()?.let { "$it°" } ?: "–"}", if (small) 10.5f else 12f, color = Color.White.copy(alpha = .75f), min = 7f); if (!small && p == Phase.SET) Goal(x["cotovelo_base"]) else if (!small) Goal(if (p == Phase.RELEASE) x["cotovelo"] else null); if (f != null) Fit("Joelho ${knee?.roundToInt()?.let { "$it°" } ?: "–"}", if (small) 10.5f else 12f, color = Color.White.copy(alpha = .75f), min = 7f); if (!small) Goal(if (p == Phase.SET) x["joelho"] else null) } } }

/** O ideal da medida, embaixo do número da foto. Sem ideal, a linha fica vazia para as fotos terem a mesma altura. */
@Composable private fun Goal(c: Check?) { Fit(if (c == null) " " else "ideal ${c.ideal}", 11f, color = if (c == null) Soft else tone(c), weight = FontWeight.SemiBold, min = 7f) }

/** Ao trocar de arremesso começa do zero: o corpo novo não aparece sobre as fotos do anterior. */
@Composable private fun SlowKeyed(l: List<Pair<String, XShot>>, wide: Boolean) = androidx.compose.runtime.key(l.map { it.second.id }) { Slow(l, wide) }

/** Câmera lenta de um arremesso ou de dois, um ao lado do outro, com as bolas saindo da mão no mesmo instante. */
@Composable private fun Slow(l: List<Pair<String, XShot>>, wide: Boolean) { val ctx = LocalContext.current; val m = rememberTextMeasurer(); val ids = l.map { it.second.id }
    val clips = produceState<List<List<ImageBitmap?>>?>(null, ids) { value = withContext(Dispatchers.IO) { l.map { (_, x) -> x.frames.indices.map { i -> decode(XRays.move(ctx, x.id, i), l.size > 1)?.asImageBitmap() } } } }.value
    if (clips == null) { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = Ball) }; return }
    if (clips.any { c -> c.isEmpty() || c.count { it == null } > c.size / 3 }) { Text("A câmera lenta fica guardada só nos arremessos mais recentes. As fotos e as medidas continuam aqui.", color = Soft, fontSize = 14.sp, lineHeight = 19.sp); return }
    val from = l.minOf { it.second.frames.first().t }; val to = l.maxOf { it.second.frames.last().t }; var t by remember(ids) { mutableFloatStateOf(from.toFloat()) }; var play by remember(ids) { mutableStateOf(true) }; var pose by remember(ids) { mutableStateOf<Phase?>(null) }; var bones by remember { mutableStateOf(true) }; var speed by remember { mutableFloatStateOf(.25f) }
    LaunchedEffect(play, speed, ids) { var last = 0L; while (play) withFrameMillis { n -> if (last > 0) { t += (n - last) * speed; if (t > to + 250) t = from.toFloat() }; last = n } }
    // O recorte fica no quadril do jogador, pela média dos quadros vizinhos: não treme, não corta a pessoa nem sobra faixa vazia.
    val mids = remember(ids) { l.map { (_, x) -> val h = x.frames.map { f -> listOfNotNull(f.p[23], f.p[24]).takeIf { it.isNotEmpty() }?.map { it.x / f.w }?.average()?.toFloat() }; h.indices.map { i -> (maxOf(0, i - 4)..minOf(h.lastIndex, i + 4)).mapNotNull { h[it] }.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: .5f } } }
    val show = @Composable { w: Modifier -> Row(w, Arrangement.spacedBy(8.dp)) { l.forEachIndexed { i, (name, x) -> val ratio = if (l.size > 1) .62f else .78f
        /* Parado num momento, cada arremesso mostra o seu próprio quadro dele. */ val at = pose?.let { x.photos[it]?.t?.toFloat() } ?: t; val k = x.frames.indices.minBy { abs(x.frames[it].t - at) }; val f = x.frames[k]; val bh = minOf(f.h.toFloat(), f.w / ratio); val box = floatArrayOf(((if (pose != null) listOfNotNull(f.p[23], f.p[24]).map { it.x }.takeIf { it.isNotEmpty() }?.average()?.toFloat() else null) ?: (mids[i][k] * f.w)).let { (it - bh * ratio / 2).coerceIn(0f, (f.w - bh * ratio).coerceAtLeast(0f)) }, f.h - bh, bh * ratio, bh)
        Column(Modifier.weight(1f)) { Canvas(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(Color(0xFF17191C)).clickable(onClickLabel = if (play) "Pausar" else "Tocar") { play = !play; pose = null }) { shot(clips.getOrNull(i)?.getOrNull(k), f, box, x.right, m, if (l.size > 1) 12f else 15f, bones, tones(x, pose)) }
        } } } }
    val hand = @Composable { Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(if (play) Ic.PAUSE else Ic.PLAY, if (play) "Pausar" else "Tocar", box = 44) { play = !play; pose = null }
        Slider(t.coerceIn(from.toFloat(), to.toFloat()), { play = false; pose = null; t = it }, Modifier.weight(1f).padding(horizontal = 10.dp), valueRange = from.toFloat()..to.toFloat(), colors = SliderDefaults.colors(thumbColor = Ball, activeTrackColor = Ball, inactiveTrackColor = Raised))
        Text(if (pose != null) "parado" else if (abs(t) < 35) "soltura" else "%.2f s %s\nda soltura".format(br, abs(t) / 1000, if (t < 0) "antes" else "depois"), Modifier.width(92.dp), minLines = 2, color = Soft, fontSize = 13.sp, textAlign = TextAlign.End) }
    // Os momentos principais param a imagem; no lado a lado, os dois no mesmo ponto do movimento.
    FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (p in Phase.entries) if (l.all { it.second.photos[p] != null }) Chip(p.title, pose == p) { if (pose == p) { pose = null; play = true } else { pose = p; play = false; t = l[0].second.photos.getValue(p).t.toFloat() } }
        val steps = listOf(.12f to "0,1×", .25f to "0,25×", .5f to "0,5×", 1f to "1×"); Chip("Velocidade ${steps.first { it.first == speed }.second}", false) { speed = steps[(steps.indexOfFirst { it.first == speed } + 1) % steps.size].first }; Chip(if (bones) "Esconder corpo" else "Mostrar corpo", false) { bones = !bones } } }
    // Deitado, a imagem e os controles ficam lado a lado e cabem juntos na tela.
    if (wide) Row(verticalAlignment = Alignment.CenterVertically) { show(Modifier.width(if (l.size > 1) 250.dp else 210.dp)); Column(Modifier.weight(1f).padding(start = 16.dp)) { hand() } }
    else Column { show(Modifier.widthIn(max = if (l.size > 1) 640.dp else 360.dp).fillMaxWidth()); hand() } }

// ---------------------------------------------------------------- telas

private const val SHOULDER = "1,0× é a largura dos seus ombros."
/** Uma medida: como foi, o ideal, quanto faltou ou passou e a faixa boa desenhada. */
@Composable private fun Measure(c: Check, last: Boolean) = Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
    Text(c.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().padding(top = 7.dp)) { @Composable fun Cell(k: String, v: String, color: Color, m: Modifier) = Column(m) { Text(k, color = Soft, fontSize = 12.sp); Fit(v, 17f, color = color, weight = FontWeight.SemiBold, min = 10f) }
        Cell("Você fez", c.text, if (c.weight == 0) Ink else tone(c), Modifier.weight(.8f)); if (c.weight > 0) { Cell("Ideal", c.ideal, Ink, Modifier.weight(1.2f)); Cell("Diferença", c.gapText, tone(c), Modifier.weight(1.1f)) } }
    if (c.weight > 0) Range(listOf(c), Modifier.padding(top = 8.dp))
    if (c.weight == 0) Text("Quanto você saiu do chão. Não tem ideal e não entra na nota.", Modifier.padding(top = 4.dp), color = Soft, fontSize = 13.sp)
    if (c.unit == "x") Text(SHOULDER, Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.sp)
    if (c.tip != null) Text(c.tip!!, Modifier.padding(top = 6.dp), color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
    if (!last) HorizontalDivider(Modifier.padding(top = 12.dp), color = Rule) }
/** A régua da medida: a faixa boa acesa e um ponto por arremesso. No lado a lado, o primeiro é cheio e o segundo, vazado. */
@Composable private fun Range(l: List<Check>, modifier: Modifier = Modifier) { val c = l[0]; val most = l.maxOf { it.value }
    val top = if (c.unit == "s" && c.hi > 5f) maxOf(c.lo * 2.4f, most * 1.1f) else if (c.unit == "°" && c.hi > 60f) 180f else maxOf(c.hi * 2f, most * 1.1f); val base = if (c.unit == "°" && c.hi > 60f) 30f else 0f
    Canvas(modifier.fillMaxWidth().height(12.dp).semantics { contentDescription = l.joinToString(". ") { "${it.text}, ${it.gapText}" } + ". Ideal: ${c.ideal}" }) { fun x(v: Float) = ((v - base) / (top - base)).coerceIn(0f, 1f) * size.width
        val h = 5.dp.toPx(); val y = (size.height - h) / 2
        drawRoundRect(Raised, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2)); drawRoundRect(Make, Offset(x(c.lo), y), Size(x(minOf(c.hi, top)) - x(c.lo), h), CornerRadius(h / 2), alpha = .5f)
        val r = size.height / 2; l.forEachIndexed { i, q -> val o = Offset(x(q.value).coerceIn(r, size.width - r), size.height / 2); drawCircle(Card, r + 1.5.dp.toPx(), o); if (i == 0) drawCircle(tone(q), r, o) else drawCircle(tone(q), r - 1.2.dp.toPx(), o, style = Stroke(2.4.dp.toPx())) } } }

/** Liga e desliga o corpo ao vivo; sem nada guardado, ligado. */ const val XRAY_LIVE = "raiox_vivo"

/** As áreas abertas continuam abertas ao passar de um arremesso para outro. */ private val opened = androidx.compose.runtime.mutableStateMapOf<String, Boolean>("treinar" to true, "arremessos" to true)
/** Uma área da análise: recolhida mostra só o nome e o resumo; o toque abre e fecha. */
@Composable private fun Fold(id: String, title: String, sum: String?, tone: Color = Soft, pad: Boolean = false, content: @Composable ColumnScope.() -> Unit) { val on = opened[id] == true
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Card)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Fechar $title" else "Abrir $title") { opened[id] = !on }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold); if (sum != null) Text(sum, Modifier.padding(start = 10.dp), color = tone, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End); Glyph(Ic.DOWN, Soft, 20, Modifier.padding(start = 8.dp).rotate(if (on) 180f else 0f)) }
        if (on) Column(Modifier.fillMaxWidth().then(if (pad) Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp) else Modifier), content = content) } }
/** As áreas do corpo e as medidas de cada uma. */
private val AREAS = listOf(Triple("pernas", "Pernas", listOf("joelho", "base", "impulso")), Triple("braco", "Braço", listOf("cotovelo_base", "cotovelo", "segura")), Triple("tronco", "Tronco", listOf("inclinacao")), Triple("ritmo", "Ritmo", listOf("tempo")))
/** Quanto uma área valeu, de 0 a 100, pelo peso de cada medida. */
private fun worth(l: List<Check>): Int? { val k = l.filter { it.weight > 0 }; return if (k.isEmpty()) null else (100 * k.sumOf { (it.points * it.weight).toDouble() } / k.sumOf { it.weight }).roundToInt() }

/** O que a lista de arremessos mostra: 0 todos, 1 certos, 2 errados. Continua ao abrir um arremesso e voltar. */
private val filter = mutableStateOf(0)
private class Run(val s: Session, val l: List<Pair<SavedShot, XShot?>>) { val seen = l.mapNotNull { it.second }; val score = seen.map { it.score }.let { if (it.isEmpty()) null else it.average().roundToInt() } }
private fun steady(l: List<XShot>) = FormReader.steady(l.map { x -> x.checks.map { it.id to it.value } })
@Composable private fun <T> loaded(store: Store, vararg k: Any?, read: (Context) -> T): T? { val ctx = LocalContext.current; val v = XRays.version; val d = store.version; val key = listOf(read.javaClass.name, *k)
    // Ao voltar, começa pelo que já estava na tela: sem isso a página encolhe por um instante e perde o lugar da rolagem.
    @Suppress("UNCHECKED_CAST") return produceState(kept[key] as T?, v, d, *k) { value = withContext(Dispatchers.IO) { read(ctx) }.also { kept.remove(key); if (it != null) kept[key] = it; while (kept.size > 4) kept.remove(kept.keys.first()) } }.value }
private val kept = LinkedHashMap<List<Any?>, Any>()

/** Aviso honesto, no fim de cada tela. */
@Composable private fun Fine(text: String) = Text(text, Modifier.padding(top = 18.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
private const val ESTIMATE = "As medidas são estimativas feitas pela imagem, em duas dimensões. Mudar o celular de lugar muda os números: para comparar treinos, filme sempre do mesmo ponto."

/** Entrada do Raio-X: como posicionar, quantos arremessos, câmera ou vídeo, e o que já foi medido. */
@Composable fun ColumnScope.XRayHome(store: Store, back: () -> Unit, open: (Long) -> Unit, video: () -> Unit, start: (Int?) -> Unit) {
    var goal by remember { mutableStateOf(store.text("raiox_meta")?.toIntOrNull() ?: 10) }; val side = wide(); val pl = store.player
    val runs = loaded(store, pl.id) { c -> if (!XRays.any(c)) emptyList() else store.sessions(pl.id).filter { it.drill == Drills.shooting.first().id }.map { Run(it, XRays.of(c, it, store.shots(it.id))) }.filter { it.seen.isNotEmpty() } }
    Head("Raio-X do arremesso", back)
    val art = @Composable { m: Modifier -> Column(m.clip(RoundedCornerShape(20.dp)).background(Color(0xFF17191C)).padding(14.dp)) { Row(Modifier.fillMaxWidth().height(150.dp)) { for (p in Phase.entries) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Stick(SAMPLE, p, Modifier.fillMaxWidth().weight(1f)); Text(p.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } }
        Text("A cada arremesso, até oito fotos suas com os ângulos do corpo, uma nota e o que melhorar.", Modifier.padding(top = 12.dp), color = Color.White.copy(alpha = .8f), fontSize = 15.sp, lineHeight = 20.sp) } }
    val go = @Composable { Column { Text("Quantos arremessos?", Modifier.padding(start = 4.dp, bottom = 8.dp), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for ((n, t) in listOf(5 to "5", 10 to "10", 15 to "15", 25 to "25", 0 to "Sem limite")) Chip(t, goal == n) { goal = n; store.putText("raiox_meta", "$n") } }
        BigButton("Começar com a câmera", Modifier.fillMaxWidth().padding(top = 14.dp)) { start(goal.takeIf { it > 0 }) }; BigButton("Analisar um vídeo", Modifier.fillMaxWidth().padding(top = 8.dp), strong = false) { video() } } }
    if (side) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { art(Modifier.weight(1f)); Box(Modifier.weight(1f)) { go() } } else { art(Modifier.fillMaxWidth()); Spacer(Modifier.height(18.dp)); go() }
    var liveBody by remember { mutableStateOf(store.text(XRAY_LIVE) != "0") }
    Pack("Na câmera") { SwitchLine(Ic.BODY, "Corpo ao vivo", liveBody, { liveBody = it; store.putText(XRAY_LIVE, if (it) null else "0") }, note = "Marca o corpo e os ângulos em tempo real, enquanto você se move.", last = true) }
    Fold("posicao", "Como posicionar o celular", null) { Line(Ic.SIDE, "Fique de lado para o celular", note = "O braço que arremessa vira para a câmera. É assim que os ângulos saem certos.", end = {}, click = null)
        Line(Ic.FRAME, "Corpo inteiro e aro na imagem", note = "Da cabeça aos pés, com espaço em cima para a bola subir.", end = {}, click = null); Line(Ic.TRIPOD, "Celular parado", note = "Apoiado ou num tripé, na altura da cintura, a uns 4 a 6 metros.", last = true, end = {}, click = null) }
    runs?.takeIf { it.isNotEmpty() }?.let { l -> val all = l.flatMap { it.seen }; fun avg(id: String) = all.mapNotNull { it[id]?.value }.let { if (it.isEmpty()) "–" else "${it.average().roundToInt()}°" }
        Pack("Suas médias, em ${all.size} ${if (all.size == 1) "arremesso medido" else "arremessos medidos"}") { FactRow(listOf("${all.map { it.score }.average().roundToInt()}" to "Nota", avg("cotovelo") to "Cotovelo", avg("joelho") to "Joelho")) }
        val goal = { id: String -> all.firstNotNullOfOrNull { it[id] }?.ideal }; val gc = goal("cotovelo"); val gj = goal("joelho"); if (gc != null && gj != null) Text("Ideal: cotovelo de $gc na soltura e joelho de $gj na preparação.", Modifier.padding(start = 4.dp, top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
        Pack("Análises anteriores") { l.forEachIndexed { i, r -> Line(null, java.text.SimpleDateFormat("d 'de' MMMM, HH:mm", br).format(java.util.Date(r.s.start)), value = "Nota ${r.score}", note = "${r.s.made} de ${r.s.total} cestas", last = i == l.lastIndex) { open(r.s.id) } } } }
    Fine("$ESTIMATE As fotos ficam só neste celular e não são enviadas para ninguém.")
}

/** Um treino com Raio-X: os números, a diferença entre cesta e erro e cada arremesso com as suas fotos. */
@Composable fun ColumnScope.XRaySession(store: Store, id: Long, back: () -> Unit, open: (Long) -> Unit, compare: (Long, Long) -> Unit) {
    val r = loaded(store, id) { c -> store.sessions(store.player.id).firstOrNull { it.id == id }?.let { Run(it, XRays.of(c, it, store.shots(id))) } }
    Head("Raio-X do treino", back); if (r == null) { Text("Carregando…", color = Soft); return }
    if (XRays.busy > 0) Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), color = Ball, strokeWidth = 2.dp); Text("Medindo os últimos arremessos…", Modifier.padding(start = 12.dp), fontSize = 15.sp) }
    var only by filter; val hits = r.l.count { it.first.made }; FactRow(listOf("$hits de ${r.l.size}" to "Cestas", "${pct(hits, r.l.size)}%" to "Acerto", (r.score?.toString() ?: "–") to "Nota média", (steady(r.seen)?.let { "$it%" } ?: "–") to "Regularidade"))
    if (r.seen.size > 1) Text("Regularidade: quanto o seu movimento se repete de um arremesso para o outro.", Modifier.padding(top = 8.dp, start = 4.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
    if (r.seen.isEmpty()) { if (XRays.busy == 0) Text("O corpo não apareceu bem em nenhum arremesso. Deixe a pessoa inteira na imagem, de lado, a uns 4 a 6 metros do celular.", Modifier.padding(top = 16.dp), color = Soft, fontSize = 15.sp, lineHeight = 21.sp) }
    else {
        // O que mais aparece fora da faixa é o que mais vale treinar.
        fun worst(l: List<XShot>) = l.flatMap { it.checks.filter { c -> c.tip != null } }.groupBy { it.id }.values.maxByOrNull { k -> k.sumOf { ((1 - it.points) * it.weight).toDouble() } }
        fun shots(n: Int) = "$n ${if (n == 1) "arremesso medido" else "arremessos medidos"}"
        val bad = worst(r.seen)
        Fold("treinar", "O que treinar", null, pad = true) { if (bad == null) Text("Tudo dentro da faixa boa. Mantenha o mesmo movimento e aumente a distância aos poucos.", fontSize = 16.sp, lineHeight = 22.sp) else { Text(bad.groupBy { it.tip }.maxBy { it.value.size }.key!!, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold); Text("${bad[0].name}: fora da faixa em ${bad.size} de ${shots(r.seen.size)}.", Modifier.padding(top = 4.dp), color = Soft, fontSize = 14.sp) } }
        val a = r.l.filter { it.first.made }.mapNotNull { it.second }; val b = r.l.filter { !it.first.made }.mapNotNull { it.second }
        fun mean(l: List<XShot>, k: String): Check? { val v = l.mapNotNull { it[k] }; return v.firstOrNull()?.let { Check(k, it.name, v.map { c -> c.value }.average().toFloat(), it.unit, it.lo, it.hi, v.map { c -> c.points }.average().toFloat(), it.weight, null) } }
        // A média pode cair no ideal com cada arremesso para um lado: aí conta quantos ficaram mesmo.
        fun kept(l: List<XShot>, k: String) = l.mapNotNull { it[k] }.let { v -> v.count { it.gap == 0f } to v.size }
        fun far(l: List<XShot>, k: String): String? { val c = mean(l, k)?.takeIf { it.weight > 0 } ?: return null; val (n, of) = kept(l, k); return if (c.gap != 0f || n == of) c.gapText else "$n de $of no ideal" }
        fun hue(l: List<XShot>, k: String): Color { val c = mean(l, k)?.takeIf { it.weight > 0 } ?: return Ink; val (n, of) = kept(l, k); return if (c.gap == 0f && n < of) Ink /* a média é boa, mas nem todos ficaram nela: sem cor de aprovado nem de errado */ else tone(c) }
        @Composable fun Heads() = Row(Modifier.padding(bottom = 4.dp)) { Spacer(Modifier.weight(1f)); Text("Certos", Modifier.width(92.dp), Make, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End); Text("Errados", Modifier.width(92.dp), Miss, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End) }
        @Composable fun Pair(name: String, x: String?, y: String?, cx: Color = Ink, cy: Color = Ink, gx: String? = null, gy: String? = null) = Row(Modifier.padding(vertical = 5.dp)) { Text(name, Modifier.weight(1f), fontSize = 15.sp); for ((v, c, g) in listOf(Triple(x, cx, gx), Triple(y, cy, gy))) Column(Modifier.width(92.dp).padding(start = 10.dp), horizontalAlignment = Alignment.End) { Text(v ?: "–", color = if (v == null) Soft else c, fontSize = 15.sp, fontWeight = FontWeight.SemiBold); if (g != null) Fit(g, 12f, color = if (g.endsWith("no ideal") && c == Ink) Soft else c, min = 8f) } }
        Fold("certos_errados", "Acertos e erros", "$hits ${if (hits == 1) "certo" else "certos"}, ${r.l.size - hits} ${if (r.l.size - hits == 1) "errado" else "errados"}", pad = true) {
            Heads(); Pair("Arremessos", "$hits", "${r.l.size - hits}"); Pair("Medidos", "${a.size}", "${b.size}"); val note = { l: List<XShot> -> if (l.isEmpty()) null else l.map { it.score }.average().roundToInt() }
            Pair("Nota média", note(a)?.toString(), note(b)?.toString(), note(a)?.let(::scoreTone) ?: Soft, note(b)?.let(::scoreTone) ?: Soft)
            @Composable fun Say(head: String, text: String) { Text(head, Modifier.padding(top = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold); Text(text, Modifier.padding(top = 3.dp), color = Soft, fontSize = 14.sp, lineHeight = 20.sp) }
            // A medida que mais muda de um grupo para o outro, comparada com a folga de cada uma.
            val gap = if (a.isEmpty() || b.isEmpty()) null else AREAS.flatMap { it.third }.mapNotNull { k -> val x = mean(a, k); val y = mean(b, k); if (x == null || y == null || x.weight == 0) null else Triple(x, y, abs(x.value - y.value) / when (x.unit) { "°" -> 10f; "s" -> .15f; else -> .3f }) }.maxByOrNull { it.third }?.takeIf { it.third >= 1f }
            if (gap != null) Say("O que mais muda", "${gap.first.name}: média de ${gap.first.text} nos certos (${kept(a, gap.first.id).let { (n, of) -> "$n de $of no ideal" }}) e de ${gap.second.text} nos errados (${kept(b, gap.first.id).let { (n, of) -> "$n de $of no ideal" }}). O ideal é ${gap.first.ideal}.")
            else if (a.isNotEmpty() && b.isNotEmpty()) Say("O que mais muda", "O movimento foi parecido nos certos e nos errados. A diferença pode estar na força ou na direção da bola.")
            worst(b)?.let { w -> Say("Nos errados", "${w[0].name}: fora da faixa em ${w.size} de ${shots(b.size)}. ${w.groupBy { it.tip }.maxBy { it.value.size }.key}") }
            worst(a)?.let { w -> Say("Nos certos", "${w[0].name}: fora da faixa em ${w.size} de ${shots(a.size)}. ${w.groupBy { it.tip }.maxBy { it.value.size }.key}") }
            if (a.size < 3 || b.size < 3) Text("Com poucos arremessos medidos de cada lado, a diferença pode ser acaso.", Modifier.padding(top = 10.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp) }
        for ((k, name, ids) in AREAS) { val all = r.seen.flatMap { x -> x.checks.filter { it.id in ids } }; if (all.isEmpty()) continue; val v = worth(all)
            Fold(k, name, v?.let { "Nota $it" }, v?.let(::scoreTone) ?: Soft, pad = true) { Text("Médias dos arremessos medidos. A nota diz o quanto eles chegaram perto do ideal.", Modifier.padding(bottom = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp); Heads(); for (id in ids) { val x = mean(a, id); val y = mean(b, id); val n = (x ?: y ?: continue); Pair(n.name, x?.text, y?.text, hue(a, id), hue(b, id), far(a, id), far(b, id))
                val out = all.filter { it.id == id }; if (n.weight > 0) Text("Ideal: ${n.ideal}. Ficou no ideal em ${out.count { it.gap == 0f }} de ${out.size}.", color = Soft, fontSize = 13.sp, lineHeight = 18.sp); out.filter { it.tip != null }.groupBy { it.tip }.entries.sortedByDescending { it.value.size }.let { t -> /* Um pouco para cada lado: as duas dicas, dizendo em quantos vale cada uma. */ for ((tip, w) in t) Text(if (t.size > 1) "Em ${w.size}: ${tip!!.replaceFirstChar(Char::lowercase)}" else tip!!, Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 19.sp) }; Spacer(Modifier.height(8.dp)) } } }
        // A melhor e a pior nota são a comparação que mais ensina.
        if (r.seen.size > 1) { val hi = r.seen.maxBy { it.score }; val lo = r.seen.minBy { it.score }.takeIf { it !== hi } ?: r.seen.last(); BigButton("Comparar o melhor com o pior", Modifier.fillMaxWidth().padding(top = 10.dp), strong = false) { compare(hi.id, lo.id) } } }
    // O número é o da ordem do treino e não muda com o filtro.
    val shown = r.l.withIndex().filter { (_, q) -> when (only) { 1 -> q.first.made; 2 -> !q.first.made; else -> true } }
    if (r.l.any { it.first.x != null }) Fold("mapa", "De onde você arremessou", null, pad = true) { CourtMap(emptyMap(), null, dots = r.l.map { it.first }) }
    Fold("arremessos", "Cada arremesso", "${r.l.size}") {
        FlowRow(Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for ((k, t) in listOf(0 to "Todos ${r.l.size}", 1 to "Certos $hits", 2 to "Errados ${r.l.size - hits}")) Chip(t, only == k) { only = k } }
        if (shown.isEmpty()) Text(if (only == 1) "Nenhum arremesso certo neste treino." else "Nenhum arremesso errado neste treino.", Modifier.padding(14.dp), color = Soft, fontSize = 15.sp)
        shown.forEachIndexed { n, (i, q) -> val (s, x) = q; val on = x != null && opened["t${s.id}"] == true
            if (n > 0) HorizontalDivider(color = Rule)
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().then(if (x != null) Modifier.clickable(onClickLabel = if (on) "Fechar" else "Ver as fotos") { opened["t${s.id}"] = !on } else Modifier).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.size(16.dp)) { mark(s.made, center, 6.dp.toPx()) }
                    Column(Modifier.padding(start = 10.dp, end = 10.dp).weight(1f)) { Text("Arremesso ${i + 1}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text((if (s.made) "Certo" else "Errado") + if (x == null && XRays.busy == 0) ". O corpo não apareceu inteiro na imagem." else "", color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
                    if (x != null) { Text("Nota ${x.score}", color = scoreTone(x.score), fontSize = 15.sp, fontWeight = FontWeight.Bold); Glyph(Ic.DOWN, Soft, 18, Modifier.padding(start = 6.dp).rotate(if (on) 180f else 0f)) } else Text("sem medida", color = Soft, fontSize = 14.sp) }
                if (on && x != null) { Strip(x, 118.dp, Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(210.dp), small = true); BigButton("Ver a análise completa", Modifier.fillMaxWidth().padding(14.dp), strong = false) { open(x.id) } } } } }
    Fine(ESTIMATE)
}

/** A ficha completa de um arremesso ou, com [other], os dois lado a lado. */
@Composable fun ColumnScope.XRayShot(store: Store, session: Long, id: Long, other: Long?, back: () -> Unit, go: (Long, Long?) -> Unit) {
    val r = loaded(store, session) { c -> store.sessions(store.player.id).firstOrNull { it.id == session }?.let { Run(it, XRays.of(c, it, store.shots(session))) } }; val side = wide()
    val i = r?.l?.indexOfFirst { it.first.id == id } ?: -1; Head(if (other != null) "Comparar" else if (i < 0) "Raio-X" else "Arremesso ${i + 1}", back); if (r == null) { Text("Carregando…", color = Soft); return }; val me = r.l.getOrNull(i); val x = me?.second ?: run { Text("Este Raio-X não está mais guardado.", color = Soft); return }; val s = me.first
    fun name(k: Long) = "Arremesso ${r.l.indexOfFirst { it.first.id == k } + 1}"
    val list = r.l.filter { it.second != null }.map { it.first.id }
    if (other != null) { val z = r.l.firstOrNull { it.first.id == other }?.second ?: return; val zs = r.l.first { it.first.id == other }.first
        // Mesmas duas colunas de cima a baixo: escolha, nota, imagem e medidas.
        val two = listOf(Triple(id, s, x), Triple(other, zs, z))
        val top = @Composable { m: Modifier -> Row(m, Arrangement.spacedBy(8.dp)) { two.forEachIndexed { n, (k, q, y) -> Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp)) { var open by remember { mutableStateOf(false) }
            Box { Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Trocar o arremesso") { open = true }.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) { Fit(name(k), 15f, Modifier.weight(1f), weight = FontWeight.SemiBold, min = 10f); Glyph(Ic.DOWN, Soft, 18) }
                val pick = list.filter { it != two[1 - n].first }; Menu(open, pick.map { it to name(it) + if (r.l.first { v -> v.first.id == it }.first.made) ", certo" else ", errado" }, k, { open = false }) { open = false; if (n == 0) go(it, other) else go(id, it) } }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) { Num("${y.score}", 34, scoreTone(y.score)); Text("nota", Modifier.weight(1f).padding(start = 5.dp, bottom = 3.dp), color = Soft, fontSize = 13.sp); Text(if (q.made) "Certo" else "Errado", Modifier.padding(bottom = 3.dp), color = if (q.made) Make else Miss, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } } } } }
        top(Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); SlowKeyed(listOf(name(id) to x, name(other) to z), side)
        val same = AREAS.map { (_, n, ids) -> n to ids.mapNotNull { k -> x[k]?.let { a -> z[k]?.let { b -> a to b } } } }.filter { it.second.isNotEmpty() }
        // O que mais separa os dois, pesando cada medida.
        same.flatMap { it.second }.filter { it.first.weight > 0 }.maxByOrNull { (a, b) -> abs(a.points - b.points) * kotlin.math.sqrt(a.weight.toFloat()) }?.takeIf { (a, b) -> abs(a.points - b.points) > .1f }?.let { (a, b) -> val first = a.points > b.points; val best = if (first) name(id) else name(other); val worse = if (first) name(other) else name(id); val good = if (first) a else b; val bad = if (first) b else a
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).background(Card).padding(16.dp)) { Text("Maior diferença: ${a.name.lowercase()}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text("O ideal é ${a.ideal}. $best ${if (good.gap == 0f) "ficou no ideal, com ${good.text}" else "chegou mais perto, com ${good.text}"}. $worse ${bad.gapText.replaceFirstChar(Char::lowercase)}." + (bad.tip?.let { " $it" } ?: ""), Modifier.padding(top = 3.dp), color = Soft, fontSize = 14.sp, lineHeight = 20.sp) } }
        Text("Na régua, a parte verde é o ideal. Ponto cheio: ${name(id)}. Ponto vazado: ${name(other)}.", Modifier.padding(top = 12.dp, start = 4.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
        for ((area, l) in same) Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Card).padding(horizontal = 16.dp, vertical = 14.dp)) { Text(area, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            l.forEachIndexed { n, (a, b) -> if (n > 0) HorizontalDivider(Modifier.padding(top = 12.dp), color = Rule)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { @Composable fun Side(c: Check, end: Boolean) = Column(Modifier.width(92.dp), horizontalAlignment = if (end) Alignment.End else Alignment.Start) { Fit(c.text, 20f, color = if (c.weight == 0) Ink else tone(c), weight = FontWeight.Bold, min = 12f); if (c.weight > 0) Fit(c.gapText, 12f, color = tone(c), min = 8f) }
                    Side(a, false); Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(a.name, fontSize = 14.sp, lineHeight = 18.sp, textAlign = TextAlign.Center); if (a.weight > 0) Text("Ideal ${a.ideal}", Modifier.padding(top = 2.dp), color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center) }; Side(b, true) }
                if (a.weight > 0) Range(listOf(a, b), Modifier.padding(top = 8.dp)); if (a.unit == "x") Text(SHOULDER, Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.sp) } }
        Fine(ESTIMATE); return }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Num("${x.score}", 46, scoreTone(x.score)); Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(if (s.made) "Certo" else "Errado", color = if (s.made) Make else Miss, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Nota estimada, de 0 a 100. Braço ${if (x.right) "direito" else "esquerdo"}." + if (s.x != null && s.y != null) " A %.1f m do aro.".format(br, hypot(s.x, s.y)) else "", color = Soft, fontSize = 13.sp, lineHeight = 18.sp) }
        val k = list.indexOf(id); if (list.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { IconBtn(Ic.BACK, "Arremesso anterior", box = 42) { go(list[(k - 1 + list.size) % list.size], null) }; IconBtn(Ic.NEXT, "Próximo arremesso", box = 42) { go(list[(k + 1) % list.size], null) } } }
    Strip(x, if (side) 172.dp else 158.dp, Modifier.fillMaxWidth().padding(top = 12.dp).height(if (side) 300.dp else 296.dp))
    if (x.moments.size > 3) Text("${x.moments.size} momentos. Arraste as fotos para o lado.", Modifier.padding(start = 4.dp, top = 6.dp), color = Soft, fontSize = 13.sp)
    for ((k, area, ids) in AREAS) { val c = x.checks.filter { it.id in ids }.sortedBy { ids.indexOf(it.id) }; if (c.isEmpty()) continue; val v = worth(c); Fold("ficha_$k", area, v?.let { "Nota $it" }, v?.let(::scoreTone) ?: Soft, pad = true) { c.forEachIndexed { n, q -> Measure(q, n == c.lastIndex) } } }
    if (s.arc.size > 3) Fold("bola", "Caminho da bola", null, pad = true) { BallPath(s, Modifier.fillMaxWidth().height(180.dp)); Text("A linha é o caminho da bola até o aro, que é o traço. Com a câmera atrás do jogador, ela aparece quase reta para cima.", Modifier.padding(top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp) }
    Fold("lenta", "Câmera lenta", null, pad = true) { SlowKeyed(listOf(name(id) to x), side) }
    if (list.size > 1) BigButton("Comparar com outro arremesso", Modifier.fillMaxWidth().padding(top = 16.dp), strong = false) { go(id, r.seen.filter { it.id != id }.maxBy { it.score }.id) }
    Fine(ESTIMATE)
}

/** Um arremesso de exemplo, desenhado à mão, para a tela de entrada. */
private val SAMPLE: XShot by lazy {
    fun f(vararg v: Int) = XFrame(0, 200, 300, listOf(0, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28, 31, 32).mapIndexed { i, k -> k to Pt(v[i * 2].toFloat(), v[i * 2 + 1].toFloat()) }.toMap())
    XShot(-1, 0, 0, true, 90, emptyList(), mapOf(
        Phase.SET to f(112, 78, 102, 76, 102, 76, 92, 112, 100, 112, 118, 142, 124, 140, 128, 108, 132, 104, 72, 178, 80, 178, 112, 212, 120, 212, 82, 256, 92, 256, 98, 264, 110, 264),
        Phase.RELEASE to f(108, 62, 98, 60, 98, 60, 92, 96, 100, 96, 118, 62, 122, 62, 122, 34, 136, 24, 92, 164, 100, 164, 94, 212, 104, 212, 90, 256, 100, 256, 104, 266, 116, 266),
        Phase.FINISH to f(110, 58, 100, 56, 100, 56, 94, 92, 102, 92, 120, 68, 126, 62, 134, 48, 154, 34, 96, 160, 104, 160, 98, 208, 106, 208, 92, 252, 102, 252, 106, 262, 118, 262)), emptyMap(), emptyMap(), emptyList()) }
