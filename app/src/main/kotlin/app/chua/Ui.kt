package app.chua

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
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
val Ink get() = pick(0xFFF2F3F5, 0xFF14171B); val Soft get() = pick(0xFF959CA5, 0xFF5E6670); /** No tema claro, um laranja mais fechado: o texto e os botões ficam legíveis. */ val Ball get() = pick(0xFFFF6A1A, 0xFFD84E0C); val Lime get() = pick(0xFF3DD68C, 0xFF14935A); val Cyan get() = pick(0xFF4FB3FF, 0xFF1F7AD1); val Dark = Color(0xFF0D0E10)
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

/** Largura das páginas: deitado, usam quase a tela toda. */
@Composable internal fun pageWidth() = if (wide()) 960.dp else 720.dp
/** Largura de uma quadra ou gráfico de proporção [ratio]: deitado, a altura fica em dois terços da tela, para caber sem rolar. */
@Composable internal fun artWidth(ratio: Float, most: androidx.compose.ui.unit.Dp = 440.dp) = if (wide()) minOf(most, androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .64f * ratio) else most
/** Duas partes: uma embaixo da outra em pé, lado a lado com o celular deitado. */
@Composable internal fun Duo(a: @Composable ColumnScope.() -> Unit, b: @Composable ColumnScope.() -> Unit) = if (wide()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) { Column(Modifier.weight(1f), content = a); Column(Modifier.weight(1f), content = b) } else Column(Modifier.fillMaxWidth()) { a(); b() }
/** Uma lista em [cols] colunas iguais, na ordem de leitura. */
@Composable internal fun <T> Grid(l: List<T>, cols: Int, gap: androidx.compose.ui.unit.Dp = 0.dp, item: @Composable (Int, T) -> Unit) = Column(Modifier.fillMaxWidth()) { l.withIndex().chunked(cols).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap)) {
    for ((i, x) in row) Box(Modifier.weight(1f)) { item(i, x) }; repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } } } }

/**
 * Escala das letras grandes. Antes cada tela escolhia a sua, até 220; agora são seis tamanhos, e o maior é só da contagem regressiva,
 * que se lê de longe. Ninguém deve usar outro número.
 */
object Big { const val COUNT = 132; const val RESULT = 68; const val LIVE = 48; const val FLASH = 22; const val SCORE = 34; const val STAT = 26; const val ROW = 21 }
@Composable fun Num(text: String, size: Int, color: Color = Ink, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Board, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = size.sp, fontFeatureSettings = "tnum"))

/** Uma linha que nunca é cortada: sem espaço, a letra diminui até [min]. */
@Composable fun Fit(text: String, size: Float, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, weight: FontWeight = FontWeight.Normal, min: Float = 9f, font: FontFamily? = null, align: TextAlign = TextAlign.Unspecified) =
    androidx.compose.foundation.text.BasicText(text, modifier, TextStyle(color = color, fontWeight = weight, fontFamily = font, textAlign = align, fontFeatureSettings = if (font == Board) "tnum" else null), maxLines = 1, softWrap = false,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(min.sp, size.sp, .25.sp))

/** Um número e o que ele é. [center]: no meio do espaço. */
@Composable fun Stat(value: String, label: String, modifier: Modifier = Modifier, color: Color = Ink, center: Boolean = false) = Column(modifier, horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
    Fit(value, Big.STAT.toFloat(), color = color, weight = FontWeight.Bold, min = 12f, font = Board); Fit(label, 13f, color = Soft, min = 6f) }

/** Ficha de números lado a lado, num cartão só: o nome em cima, o valor embaixo, colunas iguais separadas por um traço. */
@Composable fun FactRow(l: List<Pair<String, String>>, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(14.dp)).background(Card).padding(vertical = 14.dp)) {
    l.forEachIndexed { i, (value, label) -> if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Rule))
        Column(Modifier.weight(1f).padding(horizontal = if (l.size > 3) 8.dp else if (l.size > 2) 11.dp else 14.dp).semantics(mergeDescendants = true) {}) { Fit(label, 13f, color = Soft, min = 6f); Spacer(Modifier.height(3.dp)); Fit(value, 20f, color = Ink, weight = FontWeight.SemiBold, min = 7f) } } }

/** Grupo de uma tela, no padrão dos Ajustes: nome pequeno em cima e um cartão liso. [pad]: o conteúdo não é uma lista de linhas. */
@Composable fun Pack(title: String, note: String? = null, pad: Boolean = false, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium); if (note != null) Text(note, color = Soft, fontSize = 14.sp) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).then(if (pad) Modifier.padding(16.dp) else Modifier), content = content) }
/** Linha de um [Pack]: ícone, nome, uma explicação embaixo, o valor e o que houver no fim. */
@Composable fun Line(icon: Ic?, title: String, value: String? = null, last: Boolean = false, note: String? = null, color: Color = Ink, end: @Composable () -> Unit = { Glyph(Ic.NEXT, Soft, 18) }, click: (() -> Unit)?) = Column {
    Row(Modifier.fillMaxWidth().then(if (click != null) Modifier.clickable(onClick = click) else Modifier).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Glyph(icon, if (color == Ink) Soft else color, 22)
        Column(Modifier.weight(1f).padding(start = if (icon != null) 14.dp else 0.dp, end = 10.dp)) { Text(title, fontSize = 16.sp, color = color); if (note != null) Text(note, Modifier.padding(top = 1.dp), color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
        if (value != null) Text(value, Modifier.padding(end = 6.dp).widthIn(max = 150.dp), color = Soft, fontSize = 14.sp, textAlign = TextAlign.End); end() }
    if (!last) HorizontalDivider(Modifier.padding(start = if (icon != null) 50.dp else 14.dp), color = Rule) }
/** Linha que liga e desliga. */
@Composable fun SwitchLine(icon: Ic, title: String, on: Boolean, set: (Boolean) -> Unit, note: String? = null, last: Boolean = false) =
    Line(icon, title, last = last, note = note, end = { Switch(on, set, Modifier.semantics { contentDescription = title }, colors = SwitchDefaults.colors(checkedTrackColor = Ball, checkedThumbColor = Color.White)) }) { set(!on) }

@Composable fun Head(title: String, back: (() -> Unit)? = null, action: @Composable () -> Unit = {}) = if (back != null && wide()) TopBar(title, back, action) else Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp)) {
    if (back != null) Row(verticalAlignment = Alignment.CenterVertically) { RoundIcon("Voltar", back) { drawLine(Ink, Offset(size.width * .6f, size.height * .32f), Offset(size.width * .42f, size.height * .5f), 2.5.dp.toPx(), StrokeCap.Round); drawLine(Ink, Offset(size.width * .42f, size.height * .5f), Offset(size.width * .6f, size.height * .68f), 2.5.dp.toPx(), StrokeCap.Round) }; Spacer(Modifier.weight(1f)); action() }
    Row(Modifier.padding(top = if (back != null) 14.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge); if (back == null) action() }
}
/** Barra parada no topo de uma página: voltar, título e o botão da página, na mesma linha. */
@Composable fun TopBar(title: String, back: () -> Unit, action: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
    IconBtn(Ic.BACK, "Voltar", box = 42, click = back)
    Text(title, Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.2).sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); action() }

/** Lista que se abre embaixo de um campo; a opção em uso leva a marca. */
@Composable fun <T> Menu(open: Boolean, options: List<Pair<T, String>>, now: T?, close: () -> Unit, pick: (T) -> Unit) = DropdownMenu(open, close, Modifier.widthIn(min = 200.dp).heightIn(max = 380.dp), shape = RoundedCornerShape(14.dp), containerColor = Card, border = androidx.compose.foundation.BorderStroke(1.dp, Rule)) {
    for ((v, t) in options) DropdownMenuItem({ Text(t, fontSize = 16.sp, fontWeight = if (v == now) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, { pick(v) }, trailingIcon = if (v == now) ({ Glyph(Ic.CHECK, Ball, 18) }) else null) }

/** Campo de escolher um de uma lista, no mesmo desenho dos botões de filtro. */
@Composable fun <T> Select(hint: String, options: List<Pair<T, String>>, now: T?, modifier: Modifier = Modifier, pick: (T) -> Unit) { var open by remember { mutableStateOf(false) }; val t = options.firstOrNull { it.first == now }?.second
    Box(modifier) { Row(Modifier.clip(RoundedCornerShape(10.dp)).background(if (t != null) Ink else Color.Transparent).then(if (t == null) Modifier.border(1.dp, Rule, RoundedCornerShape(10.dp)) else Modifier).clickable(onClickLabel = hint) { open = true }.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t ?: hint, Modifier.weight(1f, fill = false), color = if (t != null) Ground else Ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Glyph(Ic.DOWN, if (t != null) Ground else Soft, 18, Modifier.padding(start = 6.dp)) }
        Menu(open, options, now, { open = false }) { open = false; pick(it) } } }

@Composable fun RoundIcon(label: String, click: () -> Unit, modifier: Modifier = Modifier, color: Color = Raised, draw: DrawScope.() -> Unit) =
    Canvas(modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(color).clickable(onClickLabel = label, onClick = click).semantics { contentDescription = label }, draw)

@Composable fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit, note: String? = null) = Row(
    Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(label, fontSize = 16.sp); if (note != null) Text(note, color = Soft, fontSize = 13.sp) }
    Switch(on, set, colors = SwitchDefaults.colors(checkedTrackColor = Ball, checkedThumbColor = Color.White))
}

@Composable fun BigButton(text: String, modifier: Modifier = Modifier, strong: Boolean = true, tint: Color = Ink, click: () -> Unit) = Surface(
    click, modifier.heightIn(min = 56.dp), shape = RoundedCornerShape(14.dp), color = if (strong) Ball else Raised, contentColor = if (strong) Color.White else tint) {
    Box(Modifier.padding(horizontal = 8.dp, vertical = 14.dp), Alignment.Center) { Fit(text, 16f, weight = FontWeight.SemiBold) }
}

/** Botão para usar em cima da imagem da câmera. */
@Composable fun GlassButton(text: String, modifier: Modifier = Modifier, on: Boolean = false, click: () -> Unit) = Surface(
    click, modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp), color = if (on) Ball else Glass, contentColor = Color.White) {
    Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), Alignment.Center) { Fit(text, 15f, weight = FontWeight.SemiBold) }
}
/** Placar de canto, legível de longe. */
@Composable fun ScoreBox(text: String, modifier: Modifier = Modifier, color: Color = Lime, size: Int = Big.LIVE, under: String? = null) = Column(modifier.background(Glass, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp)) { Num(text, size, color); if (under != null) Text(under, color = Color.White, fontSize = 13.sp) }

/** A dificuldade do exercício: 1 a 3 estrelas acesas, as outras apagadas. */
@Composable fun LevelStars(d: Drill, size: Int, modifier: Modifier = Modifier) = Stars(d.hard, size, modifier, "Nível ${d.hard} de 3", .3f)
@Composable fun Stars(n: Int, size: Int = 14, modifier: Modifier = Modifier, says: String = "$n de 3 estrelas", off: Float = .16f) = Canvas(modifier.size((size * 3 + 8).dp, size.dp).semantics { contentDescription = says }) {
    val r = size.dp.toPx() / 2
    for (i in 0..2) { val cx = r + i * (2 * r + 4.dp.toPx()); val p = Path()
        for (k in 0 until 10) { val a = Math.PI * (k / 5.0 - .5); val q = if (k % 2 == 0) r else r * .45f; val x = cx + (q * Math.cos(a)).toFloat(); val y = r + (q * Math.sin(a)).toFloat(); if (k == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        p.close(); drawPath(p, if (i < n) Gold else Ink.copy(alpha = off)) }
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
    val desc = if (dots.isNotEmpty()) "Quadra com ${dots.size} ${if (dots.size == 1) "arremesso" else "arremessos"}" else if (stats.isEmpty()) "Meia quadra" else stats.entries.joinToString { "${it.key.label}: ${it.value.first} de ${it.value.second}" }
    BoxWithConstraints(modifier.widthIn(max = artWidth(1.15f)).aspectRatio(1.15f).clip(RoundedCornerShape(12.dp)).background(Court).semantics { contentDescription = desc }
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

/**
 * Arco pronto para desenhar, em larguras de aro a partir do aro: vai da mão até a altura do aro e para ali.
 * Numa cesta a ponta é levada ao centro do aro aos poucos, na descida, e todas as cestas se encontram no mesmo lugar.
 */
fun tidyArc(a: List<Pair<Float, Float>>, made: Boolean): List<Pair<Float, Float>> {
    if (a.size < 3) return a
    val k = a.indices.minBy { a[it].second }; val j = (k + 1 until a.size).firstOrNull { a[it].second >= 0f }
    val l = if (j == null) a else { val p = a[j - 1]; val q = a[j]; val f = if (q.second - p.second < 1e-4f) 1f else ((0f - p.second) / (q.second - p.second)).coerceIn(0f, 1f); a.take(j) + (p.first + (q.first - p.first) * f to p.second + (q.second - p.second) * f) }
    if (!made) return l
    val (ex, ey) = l.last(); if (kotlin.math.abs(ex) > 1.5f || kotlin.math.abs(ey) > 1.5f || l.lastIndex <= k) return l
    return l.mapIndexed { i, p -> if (i <= k) p else { val f = (i - k).toFloat() / (l.lastIndex - k); val g = f * f; p.first - ex * g to p.second - ey * g } }
}

/** Porcentagem arredondada, igual em todas as telas. */
fun pct(made: Int, total: Int) = if (total == 0) 0 else Math.round(made * 100f / total)
/** Histórico de arcos na câmera e no vídeo gravado: os últimos [ARCS]. */
const val ARCS = 10
/** Largura do arco no histórico, comparada com a do arco da bola no ar. */
const val ARC_PAST = .85f
/** Força do arco de [age] arremessos atrás: o mais novo é cheio e os outros vão se apagando. */
fun arcFade(age: Int) = if (age == 0) 1f else (.72f - .06f * (age - 1)).coerceAtLeast(.24f)
/** Força do arco na mão de quem arremessa; cresce até o aro, para os arcos não virarem um bolo de linhas na saída. */
const val ARC_TAIL = .22f

/**
 * Um arco na imagem da câmera. Contorno escuro para aparecer sobre céu, árvore ou tabela; cesta em linha cheia, erro tracejado.
 * Só o mais novo ([strong]) leva a marca no fim, para o aro não ficar coberto.
 */
fun DrawScope.arcTrail(p: List<Offset>, color: Color, width: Float, alpha: Float = 1f, strong: Boolean = false, miss: Boolean = false) {
    if (p.size < 2 || alpha <= 0f) return
    val path = smooth(p); val dash = if (miss) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(width * 2.2f, width * 2.1f)) else null
    fun tone(c: Color, a: Float) = androidx.compose.ui.graphics.Brush.linearGradient(0f to c.copy(alpha = a * ARC_TAIL), .55f to c.copy(alpha = a), 1f to c.copy(alpha = a), start = p.first(), end = p.last())
    drawPath(path, tone(Color.Black, (if (strong) .45f else .28f) * alpha), style = Stroke(width + 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
    drawPath(path, tone(color, alpha), style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
    if (strong) arcEnd(p.last(), color, width, miss)
}
/** Curva que passa pelos pontos sem quinas. */
fun smooth(p: List<Offset>) = Path().apply { moveTo(p[0].x, p[0].y)
    for (i in 1 until p.lastIndex) { val m = (p[i] + p[i + 1]) / 2f; quadraticTo(p[i].x, p[i].y, m.x, m.y) }; lineTo(p.last().x, p.last().y) }
/** Fim do arco: ponto na cesta, x no erro. */
private fun DrawScope.arcEnd(z: Offset, color: Color, width: Float, miss: Boolean) {
    if (miss) { val r = width * 1.5f; for ((c, w) in listOf(Color.Black.copy(alpha = .5f) to width * 1.9f, color to width)) { drawLine(c, z - Offset(r, r), z + Offset(r, r), w, StrokeCap.Round); drawLine(c, z + Offset(-r, r), z + Offset(r, -r), w, StrokeCap.Round) } }
    else { drawCircle(Color.Black, width * 1.75f, z, .5f); drawCircle(color, width * 1.35f, z); drawCircle(Color.White, width * .6f, z) }
}

/** Arcos do treino, como a câmera viu: todos juntos, só acertos ou só erros, e um de cada vez ao tocar ou nas setas. */
/** [hint]: avisa se o gráfico está à vista e sem arco escolhido, para a página mostrar a dica no rodapé. */
@Composable fun ArcBoard(shots: List<SavedShot>, hint: (Boolean) -> Unit = {}) {
    val all = remember(shots) { shots.mapIndexedNotNull { i, s -> if (s.arc.size >= 4) Triple(i, s, tidyArc(s.arc, s.made)) else null } }; if (all.isEmpty()) return
    var only by remember { mutableStateOf<Boolean?>(null) }; var pick by remember(shots.size) { mutableStateOf<Int?>(null) }
    val list = all.filter { only == null || it.second.made == only }; val sel = list.firstOrNull { it.first == pick }; val hits = all.count { it.second.made }
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
        Chip("Todos ${all.size}", only == null) { only = null; pick = null }
        if (hits > 0) Chip("Acertos $hits", only == true) { only = true; pick = null }
        if (hits < all.size) Chip("Erros ${all.size - hits}", only == false) { only = false; pick = null } }
    // A escala vale para o treino inteiro: trocar o filtro não muda o tamanho do desenho.
    val pts = all.flatMap { it.third }; val l = minOf(-1.6f, pts.minOf { it.first }); val r = maxOf(1.6f, pts.maxOf { it.first }); val t = minOf(-2f, pts.minOf { it.second }); val b = maxOf(1.4f, pts.maxOf { it.second })
    val green = Make; val orange = Miss; val rim = Ink
    fun place(w: Float, h: Float, pad: Float): Triple<Float, Float, Float> { val k = minOf((w - 2 * pad) / (r - l), (h - 2 * pad) / (b - t)); return Triple(k, (w - (r - l) * k) / 2 - l * k, (h - (b - t) * k) / 2 - t * k) }
    val page = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height; var seen by remember { mutableStateOf(false) }
    LaunchedEffect(seen, sel == null) { hint(seen && sel == null) }; DisposableEffect(Unit) { onDispose { hint(false) } }
    val ratio = ((r - l) / (b - t)).coerceIn(1.1f, 1.8f); val board = @Composable { Canvas(Modifier.onGloballyPositioned { val r = it.boundsInWindow(); seen = r.height > it.size.height * .5f && r.top < page * .85f }.widthIn(max = artWidth(ratio, 560.dp)).fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(Ground)
        .pointerInput(list) { detectTapGestures { o -> val (k, ox, oy) = place(size.width.toFloat(), size.height.toFloat(), 18.dp.toPx())
            val near = list.map { a -> a to a.third.minOf { (x, y) -> kotlin.math.hypot(ox + x * k - o.x, oy + y * k - o.y) } }.minByOrNull { it.second }
            pick = near?.takeIf { it.second < 28.dp.toPx() && it.first.first != pick }?.first?.first } }
        .semantics { contentDescription = "Trajetória de ${list.size} ${if (list.size == 1) "arremesso" else "arremessos"} até o aro" }) {
        val (k, ox, oy) = place(size.width, size.height, 18.dp.toPx()); fun at(p: Pair<Float, Float>) = Offset(ox + p.first * k, oy + p.second * k)
        // Muitos arcos juntos: cada um mais leve, e onde eles se repetem a cor acumula.
        val faint = if (sel != null) .16f else when { list.size <= 8 -> .85f; list.size <= 20 -> .6f; else -> .4f }; val w = if (list.size <= 20) 2.2.dp.toPx() else 1.8.dp.toPx()
        // Rede e aro por baixo dos arcos.
        val net = rim.copy(alpha = .28f); for (i in 0..4) { val x = -.5f + i * .25f; drawLine(net, at(x to 0f), at(x * .6f to .8f), 1.dp.toPx()) }; for (i in 1..3) { val y = .8f * i / 3; val h = .5f - .2f * i / 3; drawLine(net, at(-h to y), at(h to y), 1.dp.toPx()) }
        for (a in list.sortedBy { it.second.made }) if (a !== sel) line(a.third.map(::at), if (a.second.made) green else orange, w, dashed = !a.second.made, alpha = faint)
        drawLine(rim, at(-.5f to 0f), at(.5f to 0f), 4.dp.toPx(), StrokeCap.Round)
        sel?.let { a -> val c = if (a.second.made) green else orange; line(a.third.map(::at), c, 4.dp.toPx()); arcEnd(at(a.third.last()), c, 4.dp.toPx(), !a.second.made); drawCircle(c, 4.dp.toPx(), at(a.third.first())) }
    } }
    val steps = @Composable { Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val i = list.indexOf(sel); fun go(d: Int) { pick = list[if (i < 0) (if (d > 0) 0 else list.lastIndex) else (i + d + list.size) % list.size].first }
        IconBtn(Ic.BACK, "Arremesso anterior", box = 44) { go(-1) }
        Text(sel?.let { (n, s) -> "Arremesso ${n + 1}: ${if (s.made) "cesta" else "erro"}" + if (s.x != null && s.y != null) ", a %.1f m".format(java.util.Locale("pt", "BR"), kotlin.math.hypot(s.x, s.y)) else "" } ?: if (list.size == 1) "1 arremesso" else "${list.size} arremessos", Modifier.weight(1f), color = if (sel == null) Soft else Ink, fontSize = 14.sp, textAlign = TextAlign.Center)
        IconBtn(Ic.NEXT, "Próximo arremesso", box = 44) { go(1) } }
    Text((if (all.size < shots.size) "${shots.size - all.size} de ${shots.size} sem arco: a câmera não viu a bola o bastante. " else "") + "Linha cheia é cesta; tracejada é erro.", color = Soft, fontSize = 13.sp, lineHeight = 18.sp) }
    if (wide()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) { Box(Modifier.weight(1.4f, fill = false)) { board() }; Column(Modifier.weight(1f)) { steps() } } else { board(); steps() }
}

fun DrawScope.line(p: List<Offset>, color: Color, width: Float, dashed: Boolean = false, alpha: Float = 1f) {
    if (p.size < 2) return
    val path = smooth(p)
    drawPath(path, color, alpha, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round,
        pathEffect = if (dashed) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(width * 3, width * 3)) else null))
}

/** Acertos e erros lado a lado, marca e palavra na mesma linha. */
@Composable fun Legend(modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(44.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
    for ((m, t) in listOf(true to "Acertos", false to "Erros")) Row(Modifier.heightIn(min = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(12.dp)) { mark(m, center, 5.dp.toPx()) }; Text(t, Modifier.padding(start = 6.dp), fontSize = 13.sp, lineHeight = 17.sp, color = Soft)
    }
}
