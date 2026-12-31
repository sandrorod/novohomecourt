package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** "45 s", "1:30", "5 min". */
internal fun spell(s: Int) = if (s < 60) "$s s" else if (s % 60 == 0) "${s / 60} min" else "%d:%02d".format(s / 60, s % 60)

/** Escolhas lado a lado, todas com o mesmo tamanho; a marcada fica cheia. */
@Composable internal fun Pickers(options: List<String>, at: Int, modifier: Modifier = Modifier, pick: (Int) -> Unit) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    options.forEachIndexed { i, t -> val on = i == at
        Surface({ pick(i) }, Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = on }, shape = RoundedCornerShape(12.dp), color = if (on) Ink else Raised, contentColor = if (on) Ground else Ink) {
            Box(Modifier.padding(horizontal = 4.dp), Alignment.Center) { Fit(t, 16f, weight = FontWeight.SemiBold) } } } }

@Composable private fun Name(t: String) = Text(t, Modifier.padding(top = 24.dp, bottom = 8.dp), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium)

/** A folha que abre antes de um jogo: nada começa sozinho, só no botão. */
@Composable private fun Before(title: String, go: String, ready: Boolean, close: () -> Unit, start: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).padding(24.dp)) {
            Text(title, color = Ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()), content = content)
            Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { TextButton(close, Modifier.heightIn(min = 48.dp)) { Text("Cancelar", color = Soft, fontSize = 16.sp) }
                Box(Modifier.weight(1f)) { BigButton(go, Modifier.fillMaxWidth(), tint = if (ready) Ink else Soft, strong = ready) { if (ready) start() } } } } } }

/** Como o 1 contra 1 termina: [points] ou [secs]; os dois nulos, no fim do vídeo. */
internal fun Drill.ends(points: Int?, secs: Int?) = copy(target = points, seconds = secs)

/**
 * Antes de um jogo de dois: contra quem, como termina (no 1 contra 1) e o que vai em cima da cabeça de cada um.
 * [film]: a partida vem de um vídeo da galeria, que acaba quando o vídeo acaba.
 */
@Composable fun MatchSheet(d: Drill, store: Store, others: List<Player>, film: Boolean, close: () -> Unit, play: (Drill, Player) -> Unit) {
    var team by remember { mutableStateOf(others.isNotEmpty()) }; var who by remember { mutableStateOf<Player?>(null) }; var guest by remember { mutableStateOf("") }; val focus = LocalFocusManager.current
    val saved = remember { store.text("x1_fim") ?: "p11" }; var timed by remember { mutableStateOf(saved.startsWith("t")) }
    var points by remember { mutableIntStateOf(saved.takeIf { it.startsWith("p") }?.drop(1)?.toIntOrNull() ?: 11) }; var secs by remember { mutableIntStateOf(saved.takeIf { it.startsWith("t") }?.drop(1)?.toIntOrNull() ?: 300) }
    Before(d.name, if (film) "Analisar vídeo" else "Jogar", !team || who != null, close, {
        if (d.versus && !film) store.putText("x1_fim", if (timed) "t$secs" else "p$points")
        play(if (!d.versus) d else if (film) d.ends(null, null) else if (timed) d.ends(null, secs) else d.ends(points, null), if (team) who!! else Player(GUEST, guest.trim().ifEmpty { "Convidado" }, 170)) }) {
        Name("Contra quem")
        if (others.isNotEmpty()) Pickers(listOf("Atleta do time", "Convidado"), if (team) 0 else 1) { team = it == 0; focus.clearFocus() }
        if (team) PickPlayer(others, who, Modifier.padding(top = 8.dp)) { who = it }
        else OutlinedTextField(guest, { guest = it.take(20) }, Modifier.fillMaxWidth().padding(top = if (others.isEmpty()) 0.dp else 8.dp), label = { Text("Nome do convidado (opcional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() })
        if (d.versus && !film) { Name("Termina"); Pickers(listOf("Por pontos", "Por tempo"), if (timed) 1 else 0) { timed = it == 1 }
            if (timed) Step("${secs / 60}", "minutos", secs > 60, secs < 3600, { secs -= if (secs > 900) 300 else 60 }, { secs += if (secs >= 900) 300 else 60 })
            else Step("$points", if (points == 1) "ponto" else "pontos", points > 1, points < 99, { points-- }, { points++ })
            Pickers(if (timed) listOf("3 min", "5 min", "10 min", "15 min") else listOf("7", "11", "15", "21"), (if (timed) listOf(180, 300, 600, 900).indexOf(secs) else listOf(7, 11, 15, 21).indexOf(points))) { if (timed) secs = listOf(180, 300, 600, 900)[it] else points = listOf(7, 11, 15, 21)[it] } }
        Name("Marca em cima de cada jogador"); PinPicker(store) } }

/** Um número grande entre menos e mais. */
@Composable private fun Step(v: String, unit: String, less: Boolean, more: Boolean, down: () -> Unit, up: () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    @Composable fun turn(t: String, says: String, on: Boolean, go: () -> Unit) = Surface(go, Modifier.size(56.dp), enabled = on, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = says }, Alignment.Center) { Text(t, fontSize = 24.sp, color = if (on) Ink else Soft) } }
    turn("−", "Menos $unit", less, down)
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Num(v, Big.LIVE); Text(unit, color = Soft, fontSize = 14.sp, textAlign = TextAlign.Center) }
    turn("+", "Mais $unit", more, up) }

/** Show de drible: quanto tempo desta vez. */
@Composable fun ShowSheet(d: Drill, store: Store, close: () -> Unit, play: (Drill) -> Unit) { var s by remember { mutableIntStateOf(store.text("show_tempo")?.toIntOrNull() ?: d.seconds ?: 30) }; val quick = listOf(30, 60, 120, 180)
    Before(d.name, "Driblar", true, close, { store.putText("show_tempo", "$s"); play(d.at(s)) }) {
        Name("Quanto tempo"); Step(if (s < 60) "$s" else "%d:%02d".format(s / 60, s % 60), if (s < 60) "segundos" else "minutos", s > 15, s < 600, { s -= if (s > 180) 30 else 15 }, { s += if (s >= 180) 30 else 15 })
        Pickers(quick.map(::spell), quick.indexOf(s)) { s = quick[it] } } }

/** As três formas do pino, desenhadas. Vale para todos os jogos de dois. */
@Composable fun PinPicker(store: Store) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { for (p in PinStyle.entries) { val on = store.pin == p; val shape = RoundedCornerShape(12.dp)
    Column(Modifier.weight(1f).clip(shape).background(Raised).then(if (on) Modifier.border(2.dp, Ball, shape) else Modifier).clickable(role = Role.RadioButton) { store.pin = p }.semantics { selected = on }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) { for (i in 0..1) PinArt(when (p) { PinStyle.NAME -> if (i == 0) "Ana" else "Leo"; PinStyle.CODE -> "J${i + 1}"; PinStyle.FILL -> "" }, Color(PIN_COLORS[i])) }
        Text(p.title, Modifier.padding(top = 8.dp), color = if (on) Ink else Soft, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) } } }

@Composable private fun PinArt(label: String, color: Color) = Column(Modifier.height(60.dp), Arrangement.Bottom, Alignment.CenterHorizontally) {
    if (label.isNotEmpty()) Text(label, Modifier.background(color, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp), Dark, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    val big = label.isEmpty(); Canvas(Modifier.padding(top = 2.dp).size(if (big) 20.dp else 14.dp, if (big) 14.dp else 10.dp)) { drawPath(Path().apply { lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close() }, color) }
    // Cabeça e ombros de quem está embaixo do pino.
    val body = Soft; Canvas(Modifier.padding(top = 4.dp).size(24.dp, 22.dp)) { drawCircle(body, size.width * .25f, Offset(size.width / 2, size.width * .25f)); drawRoundRect(body, Offset(0f, size.height * .62f), Size(size.width, size.height * .6f), CornerRadius(size.width * .3f)) } }
