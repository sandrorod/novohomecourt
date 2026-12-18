package app.chua

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot

// Sóbrio, como um app de esporte de verdade: grafite neutro, um só laranja para agir e verde só para cesta.
/**
 * Tema da tela. Claro ou escuro, escolhido nos Ajustes; a câmera fica sempre no escuro.
 * As cores abaixo leem este valor a cada desenho, então trocar o tema muda o app inteiro.
 */
object Pal { @Volatile var light = false }
private fun pick(dark: Long, light: Long) = Color(if (Pal.light) light else dark)
val Ground get() = pick(0xFF0D0E10, 0xFFF3F4F6); val Card get() = pick(0xFF17191C, 0xFFFFFFFF); val Raised get() = pick(0xFF212429, 0xFFE6E8EC); val Rule get() = pick(0xFF2B2F35, 0xFFD5D9DF)
val Ink get() = pick(0xFFF2F3F5, 0xFF14171B); val Soft get() = pick(0xFF959CA5, 0xFF5E6670); val Ball = Color(0xFFFF6A1A); val Lime get() = pick(0xFF3DD68C, 0xFF14935A); val Cyan get() = pick(0xFF4FB3FF, 0xFF1F7AD1); val Dark = Color(0xFF0D0E10)
/** Acerto e erro mudam de cor e também de forma (cheio / vazado), para quem não distingue as cores. */
val Make get() = pick(0xFF3DD68C, 0xFF14935A); val Miss get() = pick(0xFFFF7A3D, 0xFFE0561A)
/** Estrelas e metas: dourado discreto. */
val Gold get() = pick(0xFFE9B949, 0xFFC28A12)
/** Fundo dos mapas da quadra: sempre escuro, para as linhas brancas aparecerem. */
val Court get() = pick(0xFF212429, 0xFF2C3440)
val Glass = Color(0xB80A0B0D)
val Board = FontFamily(Font(DeviceFontFamilyName("sans-serif-condensed"), weight = FontWeight.Bold))
val Round = RoundedCornerShape(16.dp)
private val Sans = FontFamily(Font(DeviceFontFamilyName("sans-serif"), weight = FontWeight.Normal), Font(DeviceFontFamilyName("sans-serif-medium"), weight = FontWeight.Medium), Font(DeviceFontFamilyName("sans-serif-medium"), weight = FontWeight.SemiBold), Font(DeviceFontFamilyName("sans-serif"), weight = FontWeight.Bold))

@Composable fun ChuaTheme(content: @Composable () -> Unit) = MaterialTheme(
    if (Pal.light) lightColorScheme(primary = Ball, onPrimary = Color.White, background = Ground, surface = Ground, onSurface = Ink, onBackground = Ink,
        surfaceVariant = Raised, onSurfaceVariant = Soft, outline = Rule, outlineVariant = Rule, secondary = Lime, onSecondary = Color.White, secondaryContainer = Raised, onSecondaryContainer = Ink,
        surfaceContainer = Card, surfaceContainerLow = Card, surfaceContainerHigh = Card, surfaceContainerHighest = Raised, surfaceContainerLowest = Card, primaryContainer = Color(0xFFFFE3D3), onPrimaryContainer = Ink, error = Color(0xFFC62828))
    else darkColorScheme(primary = Ball, onPrimary = Dark, background = Ground, surface = Ground, onSurface = Ink, onBackground = Ink,
        surfaceVariant = Raised, onSurfaceVariant = Soft, outline = Rule, secondary = Lime, onSecondary = Dark, secondaryContainer = Raised, onSecondaryContainer = Ink,
        surfaceContainer = Card, surfaceContainerHigh = Card, surfaceContainerHighest = Raised, error = Color(0xFFFF7B72)),
    typography = Typography().run { copy(
        headlineLarge = headlineLarge.copy(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-.3).sp),
        headlineSmall = headlineSmall.copy(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp),
        titleLarge = titleLarge.copy(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, letterSpacing = (-.1).sp), titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold)) },
    content = { CompositionLocalProvider(LocalContentColor provides Ink, content = content) })

/** Celular deitado. */
@Composable fun wide(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }

/**
 * Escala das letras grandes. Antes cada tela escolhia a sua, até 220; agora são seis tamanhos, e o maior é só da contagem regressiva,
 * que se lê de longe. Ninguém deve usar outro número.
 */
object Big { const val COUNT = 132; const val RESULT = 68; const val LIVE = 48; const val FLASH = 22; const val SCORE = 34; const val STAT = 26; const val ROW = 21 }
@Composable fun Num(text: String, size: Int, color: Color = Ink, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Board, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = size.sp, fontFeatureSettings = "tnum"))

@Composable fun Stat(value: String, label: String, modifier: Modifier = Modifier, color: Color = Ink) = Column(modifier) { Num(value, Big.STAT, color); Text(label, color = Soft, fontSize = 13.sp, maxLines = 1, softWrap = false) }

@Composable fun Head(title: String, back: (() -> Unit)? = null, action: @Composable () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp)) {
    if (back != null) Row(verticalAlignment = Alignment.CenterVertically) { RoundIcon("Voltar", back) { drawLine(Ink, Offset(size.width * .6f, size.height * .32f), Offset(size.width * .42f, size.height * .5f), 2.5.dp.toPx(), StrokeCap.Round); drawLine(Ink, Offset(size.width * .42f, size.height * .5f), Offset(size.width * .6f, size.height * .68f), 2.5.dp.toPx(), StrokeCap.Round) }; Spacer(Modifier.weight(1f)); action() }
    Row(Modifier.padding(top = if (back != null) 14.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge); if (back == null) action() }
}
@Composable fun RoundIcon(label: String, click: () -> Unit, modifier: Modifier = Modifier, color: Color = Raised, draw: DrawScope.() -> Unit) =
    Canvas(modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(color).clickable(onClickLabel = label, onClick = click).semantics { contentDescription = label }, draw)

@Composable fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit, note: String? = null) = Row(
    Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(label, fontSize = 16.sp); if (note != null) Text(note, color = Soft, fontSize = 13.sp) }
    Switch(on, set, colors = SwitchDefaults.colors(checkedTrackColor = Ball, checkedThumbColor = Color.White))
}

@Composable fun BigButton(text: String, modifier: Modifier = Modifier, strong: Boolean = true, click: () -> Unit) = Surface(
    click, modifier.heightIn(min = 56.dp), shape = RoundedCornerShape(14.dp), color = if (strong) Ball else Raised, contentColor = if (strong) Color.White else Ink) {
    Box(Modifier.padding(horizontal = 22.dp, vertical = 14.dp), Alignment.Center) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1) }
}

/** Botão para usar em cima da imagem da câmera. */
@Composable fun GlassButton(text: String, modifier: Modifier = Modifier, on: Boolean = false, click: () -> Unit) = Surface(
    click, modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp), color = if (on) Ball else Glass, contentColor = Color.White) {
    Box(Modifier.padding(horizontal = 13.dp, vertical = 10.dp), Alignment.Center) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1) }
}
/** Placar de canto, legível de longe. */
@Composable fun ScoreBox(text: String, modifier: Modifier = Modifier, color: Color = Lime, size: Int = Big.LIVE, under: String? = null) = Column(modifier.background(Glass, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp)) { Num(text, size, color); if (under != null) Text(under, color = Color.White, fontSize = 13.sp) }

@Composable fun Stars(n: Int, size: Int = 14, modifier: Modifier = Modifier) = Canvas(modifier.size((size * 3 + 8).dp, size.dp).semantics { contentDescription = "$n de 3 estrelas" }) {
    val r = size.dp.toPx() / 2
    for (i in 0..2) { val cx = r + i * (2 * r + 4.dp.toPx()); val p = Path()
        for (k in 0 until 10) { val a = Math.PI * (k / 5.0 - .5); val q = if (k % 2 == 0) r else r * .45f; val x = cx + (q * Math.cos(a)).toFloat(); val y = r + (q * Math.sin(a)).toFloat(); if (k == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        p.close(); drawPath(p, if (i < n) Gold else Ink.copy(alpha = .16f)) }
}

fun DrawScope.mark(made: Boolean, c: Offset, r: Float) = if (made) drawCircle(Make, r, c) else drawCircle(Miss, r * .8f, c, style = Stroke(r * .42f))

/** Linhas da meia quadra FIBA em escala: 15 m de largura, aro a 1,575 m da linha de fundo. */
private fun DrawScope.courtLines(c: Color, t: Float) { val m = size.width / 15; val s = Stroke(t); fun p(x: Float, y: Float) = Offset((7.5f + x) * m, y * m)
    drawRect(c, p(-2.45f, 0f), Size(4.9f * m, 5.8f * m), style = s); drawArc(c, 0f, 180f, false, p(-1.8f, 4f), Size(3.6f * m, 3.6f * m), style = s)
    drawLine(c, p(-6.6f, 0f), p(-6.6f, 2.99f), t); drawLine(c, p(6.6f, 0f), p(6.6f, 2.99f), t)
    drawArc(c, 12.1f, 155.8f, false, p(-6.75f, 1.575f - 6.75f), Size(13.5f * m, 13.5f * m), style = s)
    drawLine(Color.White, p(-.9f, 1.2f), p(.9f, 1.2f), t * 1.5f); drawCircle(Color.White, .3f * m, p(0f, 1.575f), style = s) }
/** Arremessos no lugar exato em que a câmera viu. */
private fun DrawScope.shotDots(l: List<SavedShot>, r: Float) { for (x in l) if (x.x != null && x.y != null) { val k = size.width / 15; mark(x.made, Offset(((7.5f - x.x) * k).coerceIn(r * 1.3f, size.width - r * 1.3f), ((x.y + 1.575f) * k).coerceIn(r * 1.3f, size.height - r * 1.3f)), r) } }

/** Meia quadra com os arremessos, numa parte qualquer de uma imagem. */
fun DrawScope.courtArt(o: Offset, w: Float, l: List<SavedShot>) = inset(o.x, o.y, size.width - o.x - w, size.height - o.y - w / 1.15f) { clipRect { courtLines(Color.White.copy(alpha = .55f), w * .012f) }; shotDots(l, w * .028f) }

/** Meia quadra vista de cima. [stats] = acertos e total por ponto; [dots] = cada arremesso no seu lugar. */
@Composable fun CourtMap(stats: Map<Spot, Pair<Int, Int>>, selected: Spot?, modifier: Modifier = Modifier, dots: List<SavedShot> = emptyList(), onPick: ((Spot) -> Unit)? = null) {
    val desc = if (dots.isNotEmpty()) "Quadra com ${dots.size} arremessos" else if (stats.isEmpty()) "Meia quadra" else stats.entries.joinToString { "${it.key.label}: ${it.value.first} de ${it.value.second}" }
    BoxWithConstraints(modifier.widthIn(max = 440.dp).aspectRatio(1.15f).clip(RoundedCornerShape(12.dp)).background(Court).semantics { contentDescription = desc }
        .then(if (onPick == null) Modifier else Modifier.pointerInput(Unit) {
            detectTapGestures { o -> onPick(Spot.entries.minBy { hypot(it.x * size.width - o.x, it.y * size.height - o.y) }) }
        })) {
        Canvas(Modifier.fillMaxSize()) { courtLines(Color.White.copy(alpha = .55f), 2.dp.toPx()); shotDots(dots, 6.dp.toPx()) }
        for (sp in Spot.entries) {
            val st = stats[sp]; if (st == null && onPick == null) continue
            val on = sp == selected
            Box(Modifier.offset((maxWidth * sp.x - 24.dp).coerceIn(2.dp, maxWidth - 50.dp), (maxHeight * sp.y - 17.dp).coerceIn(2.dp, maxHeight - 36.dp)).size(48.dp, 34.dp)
                .clip(RoundedCornerShape(8.dp)).background(if (on) Ball else Dark), Alignment.Center) {
                Text(st?.let { "${it.first}/${it.second}" } ?: "${sp.points}", color = if (on) Dark else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

/** Quadra pequena do placar: ponto da vez aceso, acertos de cada ponto e o lugar de cada arremesso reconhecido. */
@Composable fun MiniCourt(route: List<Spot>, stats: Map<Spot, Pair<Int, Int>>, now: Spot?, dots: List<SavedShot> = emptyList()) = Canvas(Modifier.size(118.dp, 96.dp)) {
    val w = size.width; val h = size.height; val c = Color.White.copy(alpha = .5f)
    drawRoundRect(c, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()), style = Stroke(1.5.dp.toPx())); clipRect { courtLines(c, 1.5.dp.toPx()) }
    for (p in route) { val o = Offset((w * p.x).coerceIn(w * .08f, w * .92f), (h * p.y).coerceIn(h * .1f, h * .9f)); val st = stats[p]; val r = 8.dp.toPx()
        drawCircle(if (p == now) Ball else Dark, r, o); drawCircle(if (p == now) Color.White else c, r, o, style = Stroke(1.5.dp.toPx()))
        if (st != null) drawArc(Lime, -90f, 360f * st.first / st.second, false, o - Offset(r, r), Size(r * 2, r * 2), style = Stroke(3.dp.toPx())) }
    if (route.isEmpty()) shotDots(dots, 3.5.dp.toPx())
}

/** Todos os arcos do treino sobrepostos, com o aro no lugar. */
@Composable fun ArcPlot(shots: List<SavedShot>, modifier: Modifier = Modifier) {
    val arcs = shots.filter { it.arc.size >= 4 }
    Canvas(modifier.widthIn(max = 560.dp).fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(12.dp)).background(Card)
        .semantics { contentDescription = "Trajetória de ${arcs.size} arremessos até o aro" }) {
        val all = arcs.flatMap { it.arc }
        val l = minOf(-2.5f, all.minOfOrNull { it.first } ?: 0f); val r = maxOf(2.5f, all.maxOfOrNull { it.first } ?: 0f)
        val t = minOf(-3f, all.minOfOrNull { it.second } ?: 0f); val b = maxOf(2f, all.maxOfOrNull { it.second } ?: 0f)
        val pad = 16.dp.toPx(); val k = minOf((size.width - 2 * pad) / (r - l), (size.height - 2 * pad) / (b - t))
        val ox = (size.width - (r - l) * k) / 2 - l * k; val oy = (size.height - (b - t) * k) / 2 - t * k
        for (s in arcs) line(s.arc.map { Offset(ox + it.first * k, oy + it.second * k) }, if (s.made) Make else Miss, 2.dp.toPx(), dashed = !s.made, alpha = .75f)
        drawLine(Ink, Offset(ox - .5f * k, oy), Offset(ox + .5f * k, oy), 4.dp.toPx(), StrokeCap.Round)
    }
}

/** Histórico de arcos: só os últimos [ARCS] ficam na tela; o mais novo forte, os outros cada vez mais claros. */
const val ARCS = 8
fun arcFade(age: Int) = if (age == 0) 1f else (.6f - .07f * (age - 1)).coerceAtLeast(.16f)

/** Arco como um cometa: nasce transparente na mão e ganha cor até o aro, onde termina num ponto (cesta) ou num x (erro).
 * Assim os começos, que se amontoam perto do arremessador, não viram um borrão. */
fun DrawScope.arcTrail(p: List<Offset>, color: Color, width: Float, alpha: Float = 1f, glow: Boolean = false, miss: Boolean = false) {
    if (p.size < 2 || alpha <= 0f) return
    val path = Path().apply { moveTo(p[0].x, p[0].y); for (i in 1 until p.size) lineTo(p[i].x, p[i].y) }
    val a = p.first(); val z = p.last(); val st = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (glow) drawPath(path, Brush.linearGradient(0f to color.copy(alpha = 0f), 1f to color.copy(alpha = .28f * alpha), start = a, end = z), style = Stroke(width * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, Brush.linearGradient(0f to color.copy(alpha = 0f), .3f to color.copy(alpha = .5f * alpha), 1f to color.copy(alpha = alpha), start = a, end = z), style = st)
    val c = color.copy(alpha = alpha)
    if (miss) { val r = width * 1.25f; drawLine(c, z - Offset(r, r), z + Offset(r, r), width * .85f, StrokeCap.Round); drawLine(c, z + Offset(-r, r), z + Offset(r, -r), width * .85f, StrokeCap.Round) }
    else { drawCircle(c, width * 1.15f, z); drawCircle(Color.White.copy(alpha = .9f * alpha), width * .45f, z) }
}

fun DrawScope.line(p: List<Offset>, color: Color, width: Float, dashed: Boolean = false, alpha: Float = 1f) {
    if (p.size < 2) return
    val path = Path().apply { moveTo(p[0].x, p[0].y); for (q in p.drop(1)) lineTo(q.x, q.y) }
    drawPath(path, color, alpha, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round,
        pathEffect = if (dashed) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(width * 3, width * 3)) else null))
}

@Composable fun Legend() = Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(16.dp)) {
    for ((m, t) in listOf(true to "Acerto", false to "Erro")) Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(14.dp)) { mark(m, center, 5.dp.toPx()) }; Text(t, Modifier.padding(start = 6.dp), fontSize = 13.sp, color = Soft)
    }
}
