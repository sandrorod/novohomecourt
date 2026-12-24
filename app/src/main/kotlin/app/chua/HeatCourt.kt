package app.chua

import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Pt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Metros de quadra que aparecem, da linha de fundo para cima, e a distância do aro até ela. */
private const val DEEP = 11.8f
private const val HOOP = 1.575f
/** A zona morta tem só 90 cm e o número não caberia: aqui ela é mais larga e o meio, um pouco mais estreito. */
private const val SIDE = 5.2f
private fun squeeze(x: Float) = abs(x).let { if (it <= 6.6f) it * SIDE / 6.6f else SIDE + (it - 6.6f) * (7.5f - SIDE) / .9f } * if (x < 0) -1 else 1
private fun widen(x: Float) = abs(x).let { if (it <= SIDE) it * 6.6f / SIDE else 6.6f + (it - SIDE) * .9f / (7.5f - SIDE) } * if (x < 0) -1 else 1
/** A região em cada ponto da imagem (somado 16 na divisa), pelas mesmas contas que marcam o lugar do arremesso. */
private const val MW = 720
private const val MH = 566
private fun zoneAt(px: Float, py: Float) = Spot.at(Pt(widen(7.5f - px * 15f), py * DEEP - HOOP)).ordinal
private val zones: ByteArray by lazy {
    val z = ByteArray(MW * MH) { i -> zoneAt((i % MW + .5f) / MW, (i / MW + .5f) / MH).toByte() }
    ByteArray(MW * MH) { i -> val x = i % MW; val y = i / MW; val me = z[i]
        val edge = (x >= 3 && z[i - 3] != me) || (x < MW - 3 && z[i + 3] != me) || (y >= 3 && z[i - 3 * MW] != me) || (y < MH - 3 && z[i + 3 * MW] != me)
        if (edge) (me + 16).toByte() else me } }
private val Low = Color(0xFF3B4552); private val High = Color(0xFF17884F); private val None = Color(0xFF23282E); private val Gap = Color(0xFF14171A)
/** De 20% para baixo, cinza; de 70% para cima, verde cheio: é onde quase todo aproveitamento cai, e a diferença se vê. */
private fun tone(v: Pair<Int, Int>?) = if (v == null || v.second == 0) None else lerp(Low, High, ((v.first.toFloat() / v.second - .2f) / .5f).coerceIn(0f, 1f))
/** Onde vai a porcentagem de cada região: metros para o lado (esquerda positiva) e a partir da linha de fundo. */
private fun Spot.seat() = when (this) { Spot.PAINT -> 0f to 3.45f; Spot.FREE -> 0f to 6.6f; Spot.MID_L -> 4.5f to 3.3f; Spot.MID_R -> -4.5f to 3.3f; Spot.CORNER_L -> 7.05f to 1.9f; Spot.CORNER_R -> -7.05f to 1.9f; Spot.WING_L -> 6.75f to 7.9f; Spot.WING_R -> -6.75f to 7.9f; Spot.TOP -> 0f to 10.1f }

/** A quadra pintada pelo aproveitamento: quanto mais verde, mais cai. O toque numa região conta as cestas de lá. */
@Composable fun HeatCourt(stats: Map<Spot, Pair<Int, Int>>) {
    val best = remember(stats) { stats.filter { it.value.second >= 3 && it.value.first > 0 }.maxWithOrNull(compareBy({ it.value.first.toFloat() / it.value.second }, { it.value.second }))?.key }
    var pick by remember(stats) { mutableStateOf(best ?: stats.maxByOrNull { it.value.second }?.key) }; var img by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(stats, pick) { img = withContext(Dispatchers.Default) { val fill = Spot.entries.map { tone(stats[it]).toArgb() }; val z = zones; val on = pick?.ordinal; val white = Color.White.toArgb(); val gap = Gap.toArgb()
        android.graphics.Bitmap.createBitmap(IntArray(MW * MH) { i -> val v = z[i].toInt(); if (v < 16) fill[v] else if (v - 16 == on) white else gap }, MW, MH, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap() } }
    val court = @Composable { m: Modifier -> BoxWithConstraints(m.aspectRatio(15f / DEEP).clip(RoundedCornerShape(10.dp)).background(None).pointerInput(Unit) { detectTapGestures { o -> pick = Spot.entries[zoneAt((o.x / size.width).coerceIn(0f, .999f), (o.y / size.height).coerceIn(0f, .999f))] } }
            .semantics { contentDescription = "Quadra. " + stats.entries.joinToString { "${it.key.label}: ${pct(it.value.first, it.value.second)}%, ${it.value.first} de ${it.value.second}" } }) {
            Canvas(Modifier.fillMaxSize()) { img?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High) }
                val m = size.width / 15; val c = Color.White.copy(alpha = .5f); val t = 1.5.dp.toPx(); fun p(x: Float, y: Float) = Offset((7.5f + squeeze(x)) * m, y * m)
                // Garrafão e semicírculo do lance livre, só para se reconhecer a quadra: as divisas das regiões já desenham o resto.
                drawPath(Path().apply { p(-2.45f, 0f).let { moveTo(it.x, it.y) }; p(-2.45f, 5.8f).let { lineTo(it.x, it.y) }; p(2.45f, 5.8f).let { lineTo(it.x, it.y) }; p(2.45f, 0f).let { lineTo(it.x, it.y) }
                    for (k in 0..24) { val a = Math.PI * k / 24; val q = p((1.8 * cos(a)).toFloat(), 5.8f + (1.8 * sin(a)).toFloat()); if (k == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) } }, c.copy(alpha = .28f), style = Stroke(t))
                drawLine(Color.White, p(-1.1f, 1.15f), p(1.1f, 1.15f), t * 1.6f); drawCircle(Color.White, .3f * m, p(0f, HOOP), style = Stroke(t)) }
            for ((s, v) in stats) if (v.second > 0) { val (x, y) = s.seat(); val slim = s == Spot.CORNER_L || s == Spot.CORNER_R; val k = (maxWidth / 350.dp).coerceIn(.7f, 1.15f); val w = maxWidth * if (slim) .15f else .24f; val h = 44.dp * k
                Box(Modifier.offset(maxWidth * ((7.5f - squeeze(x)) / 15f) - w / 2, maxHeight * (y / DEEP) - h / 2).size(w, h).clearAndSetSemantics { }, Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // A porcentagem e, embaixo, as cestas e os arremessos. A letra segue o tamanho da quadra, para caber sempre na região.
                    val big = with(LocalDensity.current) { ((if (slim) 15.dp else 21.dp) * k).toSp() }; val low = with(LocalDensity.current) { ((if (slim) 11.5.dp else 13.5.dp) * k).toSp() }; val tnum = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                    Text("${pct(v.first, v.second)}%", color = Color.White, fontSize = big, lineHeight = big * 1.15f, fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp, maxLines = 1, softWrap = false, style = tnum)
                    Text(if (slim) "${v.first}/${v.second}" else "${v.first} de ${v.second}", color = Color.White.copy(alpha = .92f), fontSize = low, lineHeight = low * 1.2f, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, style = tnum) } } } } }
    val shot = stats.entries.filter { it.value.second > 0 }
    // O nome da região, de onde vêm os números, e a porcentagem grande ao lado: uma leitura só.
    val told = @Composable { of: Spot?, m: Modifier -> of?.let { s -> val v = stats[s] ?: (0 to 0)
            Row(m.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 14.dp)) {
                    Text(if (s == best && shot.size > 1) "Sua melhor região" else "Região escolhida", color = if (s == best && shot.size > 1) Make else Soft, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Fit(s.label, 20f, Modifier.padding(top = 1.dp), Ink, FontWeight.Bold, 14f)
                    Text(if (v.second == 0) "Nenhum arremesso daqui" else "${v.first} ${if (v.first == 1) "cesta" else "cestas"} em ${v.second} ${if (v.second == 1) "arremesso" else "arremessos"}", Modifier.padding(top = 1.dp), color = Soft, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1) }
                if (v.second > 0) Num("${pct(v.first, v.second)}%", 44) } } }
    val scale = @Composable { Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Text("Cai menos", color = Soft, fontSize = 13.sp)
            Canvas(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))) { drawRect(Brush.horizontalGradient(listOf(Low, High))) }; Text("Cai mais", color = Soft, fontSize = 13.sp) } }
    // Deitado: a quadra de um lado e, do outro, a melhor região e a classificação de todas, da que mais cai para a que menos cai.
    if (wide()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(26.dp), Alignment.Top) { Column(Modifier.width(artWidth(15f / DEEP))) { court(Modifier.fillMaxWidth()); scale() }
        Column(Modifier.weight(1f)) { told(if (shot.size > 1 && best != null) best else pick, Modifier.padding(bottom = 10.dp))
            // Com menos de 3 arremessos a porcentagem ainda não diz nada: essas ficam no fim.
            if (shot.size > 1) shot.sortedWith(compareByDescending<Map.Entry<Spot, Pair<Int, Int>>> { it.value.second >= 3 }.thenByDescending { it.value.first.toFloat() / it.value.second }.thenByDescending { it.value.second }).forEach { (s, v) -> val on = s == pick
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (on) Raised else Color.Transparent).clickable { pick = s }.heightIn(min = 27.dp).padding(horizontal = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Fit(s.label, 14f, Modifier.width(138.dp), if (on) Ink else Soft, if (on) FontWeight.SemiBold else FontWeight.Medium, 11f)
                    Canvas(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))) { drawRect(Rule); drawRect(Make, size = Size(size.width * v.first / v.second, size.height)) }
                    Fit("${v.first} de ${v.second}", 13f, Modifier.width(62.dp), Soft, align = androidx.compose.ui.text.style.TextAlign.End)
                    Fit("${pct(v.first, v.second)}%", 15f, Modifier.width(44.dp), Ink, FontWeight.Bold, align = androidx.compose.ui.text.style.TextAlign.End) } } } }
    else Column(Modifier.widthIn(max = 440.dp).fillMaxWidth()) { court(Modifier.fillMaxWidth()); scale(); told(pick, Modifier.padding(top = 16.dp)) }
}
