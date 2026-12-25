package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ajustes > Jogadores > Personagem: cores e número do boneco que aparece nos exercícios. */
@Composable fun LookEditor(p: Player, uniform: String?, save: (Look) -> Unit, store: Store? = (androidx.compose.ui.platform.LocalContext.current.applicationContext as? ChuaApp)?.store, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    var d by remember { mutableStateOf(p.look) }; var num by remember { mutableStateOf("${p.look.number}") }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(close) { Text("Cancelar") }
                Text(shortName(p.name), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton({ save(d) }) { Text("Salvar") } }
            Preview(d, Modifier.fillMaxWidth().height(260.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                val mine = store?.teamColors.orEmpty()
                if (uniform != null) KitCard(uniform, d.kit == uniform) { d = d.wear(uniform) }
                Swatches("Pele", Look.SKINS, d.skin, mine, store) { d = d.copy(skin = it) }
                Swatches("Cabelo", Look.HAIRS, d.hair, mine, store) { d = d.copy(hair = it) }
                Swatches("Camisa e calção", Look.SHIRTS, d.shirt, mine, store) { d = d.copy(shirt = it) }
                Swatches("Detalhes e contorno do número", Look.TRIMS, d.trim, mine, store) { d = d.copy(trim = it) }
                Swatches("Tênis", Look.SHOES, d.shoe, mine, store) { d = d.copy(shoe = it) }
                if (store != null) Text(if (mine.isEmpty()) "Toque em + para criar uma cor. Ela pode ficar guardada, para usar de novo em qualquer jogador." else "As cores com um ponto são as que você guardou: valem para qualquer jogador. Toque e segure numa delas para tirar.",
                    Modifier.padding(top = 14.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
                Text("Número", Modifier.padding(top = 18.dp, bottom = 6.dp), fontWeight = FontWeight.SemiBold)
                OutlinedTextField(num, { v -> num = v.filter(Char::isDigit).take(2); num.toIntOrNull()?.let { d = d.copy(number = it) } }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), supportingText = { Text("De 0 a 99") }, modifier = Modifier.width(140.dp))
                TextButton({ d = Look(); num = "9" }, Modifier.padding(vertical = 12.dp)) { Text("Voltar ao padrão") }
            }
        }
    }
}

/** Veste o uniforme que o técnico guardou, com um toque. */
@Composable private fun KitCard(kit: String, on: Boolean, wear: () -> Unit) = Row(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).then(if (on) Modifier else Modifier.clickable(onClickLabel = "Usar uniforme do time", onClick = wear)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) { for (c in Look.kit(kit).orEmpty()) Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF000000 or c.toLong())).border(2.dp, Raised, CircleShape)) }
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(if (on) "Com o uniforme do time" else "Usar uniforme do time", fontWeight = FontWeight.SemiBold, fontSize = 16.sp); Text(if (on) "Para mudar, escolha outras cores abaixo." else "Troca camisa, detalhes e tênis de uma vez.", color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
    if (on) Glyph(Ic.CHECK, Make, 22) else Text("Usar", color = Ball, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }

/** Ajustes > Uniforme do time: as cores ficam guardadas na conta do técnico e aparecem para vestir qualquer atleta. */
@Composable fun UniformEditor(team: String, now: String?, store: Store, save: suspend (String) -> String?, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    var d by remember { mutableStateOf(Look().wear(now)) }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }; val scope = rememberCoroutineScope()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(close) { Text("Cancelar") }
            Text(team, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({ busy = true; err = null; scope.launch { err = save(d.kit); busy = false; if (err == null) close() } }, enabled = !busy) { Text(if (busy) "Salvando" else "Salvar") } }
        Preview(d, Modifier.fillMaxWidth().height(260.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) { val mine = store.teamColors
            err?.let { Text(it, Modifier.padding(top = 12.dp), color = Miss, fontSize = 14.sp) }
            Swatches("Camisa e calção", Look.SHIRTS, d.shirt, mine, store) { d = d.copy(shirt = it) }
            Swatches("Detalhes e contorno do número", Look.TRIMS, d.trim, mine, store) { d = d.copy(trim = it) }
            Swatches("Tênis", Look.SHOES, d.shoe, mine, store) { d = d.copy(shoe = it) }
            Text("Depois de salvar, abra o personagem de um atleta e toque em “Usar uniforme do time”. Pele, cabelo e número continuam os dele.", Modifier.padding(top = 18.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp) } } }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable private fun Swatches(title: String, colors: IntArray, on: Int, mine: List<Int>, store: Store?, pick: (Int) -> Unit) {
    var making by remember { mutableStateOf(false) }; var drop by remember { mutableStateOf<Int?>(null) }
    Text(title, Modifier.padding(top = 18.dp, bottom = 8.dp), fontWeight = FontWeight.SemiBold)
    // Uma linha só, rolando para o lado; o + fica no começo, sempre à vista.
    val all = colors.toList() + mine.filter { it !in colors }; val custom = on !in all; val list = (if (custom) listOf(on) else emptyList()) + all
    val sc = rememberScrollState(); val step = with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.roundToPx() }
    LaunchedEffect(on, list.size) { val k = list.indexOf(on); val x = (k + 1) * step; if (x < sc.value || x + step > sc.value + sc.viewportSize) sc.animateScrollTo(((k - 2) * step).coerceAtLeast(0)) } // a cor escolhida fica à vista
    Row(Modifier.fillMaxWidth().horizontalScroll(sc).padding(vertical = 3.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Raised).border(1.5.dp, Soft.copy(alpha = .6f), CircleShape).clickable(onClickLabel = "Criar cor") { making = true }.semantics { contentDescription = "$title: criar uma cor" }, Alignment.Center) {
            Text("+", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Medium) }
        Box(Modifier.width(1.dp).height(28.dp).background(Rule))
        for ((i, c) in list.withIndex()) {
            val sel = c == on; val team = c in mine && c !in colors; val dark = luma(c) > .6f
            Box(Modifier.size(42.dp).border(if (sel) 2.5.dp else 0.dp, if (sel) Ball else Color.Transparent, CircleShape).padding(if (sel) 4.dp else 0.dp).clip(CircleShape)
                .background(Color(0xFF000000 or c.toLong())).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent, Color.Black.copy(alpha = .18f))))
                .border(1.dp, Color.White.copy(alpha = .14f), CircleShape)
                .then(Modifier.combinedClickable(onLongClick = if (team) ({ drop = c }) else null) { pick(c) })
                .semantics { contentDescription = "$title, ${if (team) "cor guardada" else if (c !in colors) "cor própria" else "cor ${i + 1}"}${if (sel) ", escolhida" else ""}" }, Alignment.Center) {
                if (sel) Glyph(Ic.CHECK, if (dark) Color(0xFF1B1D21) else Color.White, 18)
                else if (team) Box(Modifier.size(7.dp).clip(CircleShape).background(if (dark) Color(0xFF1B1D21) else Color.White)) }
        }
    }
    if (making) ColorMaker(title, on, store != null, { making = false }) { c, keep -> pick(c); if (keep) store?.keepColor(c); making = false }
    drop?.let { c -> AlertDialog({ drop = null }, { TextButton({ store?.dropColor(c); drop = null }) { Text("Tirar") } }, dismissButton = { TextButton({ drop = null }) { Text("Cancelar") } },
        title = { Text("Tirar das cores guardadas?") }, text = { Text("Os jogadores que já usam esta cor continuam com ela.") }) }
}

private fun luma(c: Int) = (.2126f * (c shr 16 and 255) + .7152f * (c shr 8 and 255) + .0722f * (c and 255)) / 255f

/** Cor feita à mão: matiz, intensidade e brilho, com a prévia e o código. [team] mostra a opção de guardar para o time. [fit] acerta a cor que vai ser usada. */
@Composable internal fun ColorMaker(title: String, start: Int, team: Boolean, close: () -> Unit, fit: (Int) -> Int = { it }, done: (Int, Boolean) -> Unit) {
    val hsv0 = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(0xFF000000.toInt() or start, it) } }
    var h by remember { mutableFloatStateOf(hsv0[0]) }; var s by remember { mutableFloatStateOf(hsv0[1]) }; var v by remember { mutableFloatStateOf(hsv0[2]) }
    var keep by remember { mutableStateOf(true) }
    val c = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)) and 0xFFFFFF
    var hex by remember { mutableStateOf("%06X".format(start and 0xFFFFFF)) }
    LaunchedEffect(c) { if (hex.toIntOrNull(16) != c) hex = "%06X".format(c) }
    // Código pela metade não é cor: o botão espera os seis. Completo, o teclado sai da frente.
    val used = fit(c); val whole = hex.length == 6; val focus = androidx.compose.ui.platform.LocalFocusManager.current; val side = wide()
    @Composable fun Code() = Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF000000 or used.toLong())).border(1.dp, Rule, CircleShape))
        OutlinedTextField(hex, { t -> hex = t.uppercase().filter { it in "0123456789ABCDEF" }.take(6); if (hex.length == 6) { hex.toInt(16).let { n -> val q = FloatArray(3); android.graphics.Color.colorToHSV(0xFF000000.toInt() or n, q); h = q[0]; s = q[1]; v = q[2] }; focus.clearFocus() } },
            Modifier.padding(start = 14.dp).width(130.dp), singleLine = true, isError = !whole, prefix = { Text("#") }, label = { Text("Código") }, keyboardActions = androidx.compose.foundation.text.KeyboardActions { focus.clearFocus() }) }
    @Composable fun Bar(name: String, value: Float, max: Float, brush: androidx.compose.ui.graphics.Brush, set: (Float) -> Unit) {
        Text(name, Modifier.padding(top = if (side) 2.dp else 14.dp), fontSize = 14.sp, color = Soft)
        Box(Modifier.fillMaxWidth().height(if (side) 32.dp else 36.dp), Alignment.Center) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(brush))
            Slider(value, { set(it); if (hex.length < 6) hex = "%06X".format(c) }, valueRange = 0f..max, modifier = Modifier.semantics { contentDescription = name }, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent)) } }
    @Composable fun Bars() { Bar("Cor", h, 360f, androidx.compose.ui.graphics.Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) })) { h = it }
        Bar("Intensidade", s, 1f, androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.hsv(h, 0f, v), Color.hsv(h, 1f, v)))) { s = it }
        Bar("Brilho", v, 1f, androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Black, Color.hsv(h, s, 1f)))) { v = it } }
    @Composable fun Note() { val t = if (!whole) "O código tem 6 letras ou números." else if (used != c) "Ela fica um pouco mais escura para o nome aparecer bem, como na amostra." else null
        if (t != null) Text(t, Modifier.padding(top = 10.dp), color = if (whole) Soft else Miss, fontSize = 13.sp, lineHeight = 18.sp) }
    AlertDialog(close, { TextButton({ done(used, team && keep) }, enabled = whole) { Text("Usar esta cor") } }, if (side) Modifier.width(560.dp) else Modifier, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = !side), dismissButton = { TextButton(close) { Text("Cancelar") } },
        title = { Text(title) }, text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            // Deitado, o código fica ao lado das barras: tudo à vista.
            if (side) Row { Column(Modifier.width(214.dp)) { Code(); Note() }; Column(Modifier.weight(1f).padding(start = 14.dp)) { Bars() } } else { Code(); Bars(); Note() }
            if (team) Row(Modifier.padding(top = 12.dp).clickable { keep = !keep }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(keep, { keep = it }); Text("Guardar esta cor para usar de novo", fontSize = 15.sp) }
        } })
}

/** O boneco driblando com o visual que está sendo escolhido. */
@Composable private fun Preview(look: Look, modifier: Modifier) {
    val ctx = LocalContext.current; val m = remember { Athlete.meta(ctx, "drible") }; val t = rememberClock()
    var img by remember { mutableStateOf<ImageBitmap?>(null) }; val i = (t.value * m.fps).toInt() % m.n; val cur by rememberUpdatedState(i)
    LaunchedEffect(look) { snapshotFlow { cur }.collect { k -> withContext(Dispatchers.IO) { Athlete.frame(ctx, "drible", k, 400, look) }?.let { img = it } } }
    Canvas(modifier) {
        val fy = size.height * .95f; backdrop(.95f); val hh = size.height * 1.05f; val ww = hh * .8f; val top = fy - hh * m.floor
        img?.let { drawImage(it, dstOffset = IntOffset(((size.width - ww) / 2).toInt(), top.toInt()), dstSize = IntSize(ww.toInt(), hh.toInt()), filterQuality = FilterQuality.Medium) }
    }
}

/** Rosto e ombros do boneco do jogador, num círculo: o atalho para trocar o visual dele. */
@Composable fun Avatar(look: Look, modifier: Modifier = Modifier, label: String = "Personagem", click: () -> Unit) {
    val ctx = LocalContext.current; var img by remember(look) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(look) { img = withContext(Dispatchers.IO) { Athlete.frame(ctx, "drible", 0, 450, look) } }
    Canvas(modifier.size(56.dp).clip(CircleShape).background(Raised).clickable(onClickLabel = label, onClick = click).semantics { contentDescription = label }) {
        img?.let { drawImage(it, srcOffset = IntOffset(103, 124), srcSize = IntSize(170, 170), dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High) } }
}
/** Lápis: editar nome e altura. */
@Composable fun EditIcon(label: String, modifier: Modifier = Modifier, click: () -> Unit) = RoundIcon(label, click, modifier) {
    val W = size.width; val a = androidx.compose.ui.geometry.Offset(W * .27f, W * .73f); val b = androidx.compose.ui.geometry.Offset(W * .71f, W * .29f)
    val len = (b - a).getDistance(); val d = (b - a) / len; val n = androidx.compose.ui.geometry.Offset(-d.y, d.x) * (W * .085f)
    val t0 = a + d * (len * .24f); val e = b - d * (len * .2f); val sw = 1.8.dp.toPx()
    val st = androidx.compose.ui.graphics.drawscope.Stroke(sw, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(a.x, a.y); lineTo(t0.x + n.x, t0.y + n.y); lineTo(b.x + n.x, b.y + n.y); lineTo(b.x - n.x, b.y - n.y); lineTo(t0.x - n.x, t0.y - n.y); close() }, Ink, style = st)
    drawLine(Ink, t0 + n, t0 - n, sw); drawLine(Ink, e + n, e - n, sw)
}

/** Mais: adicionar. */
@Composable fun AddIcon(label: String, click: () -> Unit) = RoundIcon(label, click, Modifier.size(38.dp), color = Ball) {
    val w = 2.2.dp.toPx(); val c = size.width / 2; val r = size.width * .22f
    drawLine(Color.White, androidx.compose.ui.geometry.Offset(c - r, c), androidx.compose.ui.geometry.Offset(c + r, c), w, androidx.compose.ui.graphics.StrokeCap.Round)
    drawLine(Color.White, androidx.compose.ui.geometry.Offset(c, c - r), androidx.compose.ui.geometry.Offset(c, c + r), w, androidx.compose.ui.graphics.StrokeCap.Round)
}

/** Claro ou escuro: sol e lua, lado a lado. O escolhido fica laranja. */
@Composable fun ThemeIcons(light: Boolean, set: (Boolean) -> Unit) = androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
    val ink = Ink
    RoundIcon(if (light) "Tela clara, em uso" else "Tela clara", { set(true) }, Modifier.size(38.dp), color = if (light) Ball else Raised) {
        val c = center; val r = size.width * .15f; val p = if (light) Color.White else ink; val w = 1.9.dp.toPx()
        drawCircle(p, r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        for (i in 0 until 8) { val a = i * Math.PI / 4; val d = androidx.compose.ui.geometry.Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()); drawLine(p, c + d * (r * 1.6f), c + d * (r * 2.15f), w, androidx.compose.ui.graphics.StrokeCap.Round) } }
    RoundIcon(if (light) "Tela escura" else "Tela escura, em uso", { set(false) }, Modifier.size(38.dp), color = if (light) Raised else Ball) {
        val c = center; val r = size.width * .25f; val o = androidx.compose.ui.geometry.Offset(r * .55f, -r * .4f)
        val full = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }; val cut = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(c + o, r * .85f)) }
        drawPath(androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, cut), if (light) ink else Color.White) }
}
