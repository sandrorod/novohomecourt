package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
@Composable fun LookEditor(p: Player, save: (Look) -> Unit, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    var d by remember { mutableStateOf(p.look) }; var num by remember { mutableStateOf("${p.look.number}") }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(close) { Text("Cancelar") }
                Text("Personagem de ${p.name}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton({ save(d) }) { Text("Salvar") } }
            Preview(d, Modifier.fillMaxWidth().height(260.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Swatches("Pele", Look.SKINS, d.skin) { d = d.copy(skin = it) }
                Swatches("Cabelo", Look.HAIRS, d.hair) { d = d.copy(hair = it) }
                Swatches("Camisa e calção", Look.SHIRTS, d.shirt) { d = d.copy(shirt = it) }
                Swatches("Detalhes e contorno do número", Look.TRIMS, d.trim) { d = d.copy(trim = it) }
                Swatches("Tênis", Look.SHOES, d.shoe) { d = d.copy(shoe = it) }
                Text("Número", Modifier.padding(top = 18.dp, bottom = 6.dp), fontWeight = FontWeight.SemiBold)
                OutlinedTextField(num, { v -> num = v.filter(Char::isDigit).take(2); num.toIntOrNull()?.let { d = d.copy(number = it) } }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), supportingText = { Text("De 0 a 99") }, modifier = Modifier.width(140.dp))
                TextButton({ d = Look(); num = "9" }, Modifier.padding(vertical = 12.dp)) { Text("Voltar ao padrão") }
            }
        }
    }
}

@Composable private fun Swatches(title: String, colors: IntArray, on: Int, pick: (Int) -> Unit) {
    Text(title, Modifier.padding(top = 18.dp, bottom = 8.dp), fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for ((i, c) in colors.withIndex()) {
        val sel = c == on
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF000000 or c.toLong())).border(if (sel) 3.dp else 1.dp, if (sel) Lime else Rule, CircleShape)
            .clickable { pick(c) }.semantics { contentDescription = "$title, cor ${i + 1}${if (sel) ", escolhida" else ""}" })
    } }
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
