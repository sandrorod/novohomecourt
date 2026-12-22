package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Mode

/** O número que conta em cada treino e como escrevê-lo. */
class Measure(val unit: String, /** Em "Vinte cestas" vale terminar antes. */ val less: Boolean, val of: (Session) -> Float) {
    fun text(v: Float) = when (unit) { "%" -> "%.0f%%".format(v); "cm" -> "%.0f cm".format(v); "tempo" -> "%d:%02d".format(v.toInt() / 60, v.toInt() % 60); else -> "%.0f".format(v) }
    fun best(l: List<Float>) = if (less) l.min() else l.max()
}
fun Drill.measure() = when {
    contest -> Measure("pontos", false) { it.score ?: 0f }
    mode == Mode.JUMP -> Measure("cm", false) { it.score ?: 0f }
    mode != null -> Measure("pontos", false) { it.score ?: 0f }
    warm != null -> Measure("tempo", false) { it.score ?: 0f }
    makes != null -> Measure("tempo", true) { it.seconds.toFloat() }
    shots != null || id == "livre" -> Measure("%", false) { if (it.total == 0) 0f else it.made * 100f / it.total }
    else -> Measure("cestas", false) { it.made.toFloat() }
}
/** Só o que foi até o fim: em "Vinte cestas", um treino interrompido não tem tempo para comparar. */
fun List<Session>.of(d: Drill) = filter { it.drill == d.id && (d.makes == null || it.made >= d.makes) }

/** Histórico de um exercício: recorde, evolução e cada vez que foi feito. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun PastScreen(store: Store, d: Drill, scroll: androidx.compose.foundation.ScrollState, back: () -> Unit, open: (Long) -> Unit) {
    val every = remember(store.version, d) { store.sessions(store.player.id).of(d) }; val m = d.measure()
    var from by remember { mutableStateOf<java.time.LocalDate?>(null) }; var to by remember { mutableStateOf<java.time.LocalDate?>(null) }; var more by remember { mutableIntStateOf(10) }
    val list = every.within(from, to)
    // Dez de cada vez: perto do fim da página, entram mais dez.
    LaunchedEffect(list.size) { snapshotFlow { scroll.maxValue - scroll.value }.collect { if (it < 900 && more < list.size) more += 10 } }
    // Igual à aba Histórico: mesmo título, mesmas linhas, segurar para escolher e apagar.
    var picked by remember { mutableStateOf<Set<Long>?>(null) }; var ask by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(picked != null) { picked = null }
    Head("Histórico", back); Text(d.name + if (store.player.id != NOBODY.id) " · ${store.player.name}" else "", Modifier.padding(bottom = 6.dp), Soft, fontSize = 15.sp)
    if (every.isEmpty()) { Text("Este exercício aparece aqui assim que você terminar o primeiro.", Modifier.padding(top = 6.dp), color = Soft); return }
    Dates(from, to) { a, b -> from = a; to = b; more = 10 }
    Text(if (list.isEmpty()) "Nenhum treino nesse período." else "${list.size} ${if (list.size == 1) "treino" else "treinos"}", Modifier.padding(top = 4.dp, bottom = 6.dp), Soft, fontSize = 14.sp)
    if (list.isEmpty()) return
    val fair = list.filter { it.fair(d) }.ifEmpty { list }; val v = fair.map(m.of); val week = list.count { it.day > java.time.LocalDate.now().minusDays(7) }
    Row(Modifier.fillMaxWidth().padding(top = 20.dp)) { Stat(m.text(m.best(v)), "recorde", Modifier.weight(1f), Gold); Stat(m.text(v.average().toFloat()), "média", Modifier.weight(1f)); Stat("${list.size}", if (list.size == 1) "vez" else "vezes", Modifier.weight(1f)); Stat("$week", "em 7 dias", Modifier.weight(1f)) }
    if (fair.size >= 2) { Text("Evolução", Modifier.padding(top = 28.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge); Trend(d, fair.take(20).reversed(), m) }
    Text("Todas as vezes", Modifier.padding(top = 28.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge)
    val top = m.best(v); val record = fair.filter { m.of(it) == top }.maxByOrNull { it.made }; val tint = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = Ball, checkmarkColor = Color.White)
    val p0 = picked; if (p0 != null) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val ids = list.map { it.id }.toSet(); val every2 = p0.containsAll(ids)
        Row(Modifier.weight(1f).clickable { picked = if (every2) emptySet() else ids }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Checkbox(every2, null, colors = tint); Text("Selecionar todos", Modifier.padding(start = 12.dp)) }
        androidx.compose.material3.TextButton({ picked = null }) { Text("Cancelar", color = Ink) }
        androidx.compose.material3.TextButton({ ask = true }, enabled = p0.isNotEmpty()) { Text(if (p0.isEmpty()) "Apagar" else "Apagar (${p0.size})", color = if (p0.isEmpty()) Soft else Miss) } }
    list.take(more).forEach { s -> val x = m.of(s)
        Row(Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Selecionar", onLongClick = { picked = picked.orEmpty() + s.id }) { val p = picked; if (p != null) picked = if (s.id in p) p - s.id else p + s.id else if (s.total > 0 || s.detail.isNotEmpty()) open(s.id) }.padding(vertical = 2.1.dp), verticalAlignment = Alignment.CenterVertically) {
            picked?.let { p -> androidx.compose.material3.Checkbox(s.id in p, null, Modifier.padding(end = 14.dp), colors = tint) }
            Column(Modifier.weight(1f)) { Text(s.moment.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1)
                Text(if (s.total > 0) "Duração ${s.seconds / 60}:%02d".format(s.seconds % 60) else s.detail.split(";").mapNotNull { f -> f.split("|").takeIf { it.size == 2 }?.let { "${it[1]} ${it[0]}" } }.take(2).joinToString(", "), color = Soft, fontSize = 14.sp, maxLines = 1) }
            if (s === record) Text("Recorde", Modifier.padding(end = 10.dp).background(Gold, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp), Dark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Column(horizontalAlignment = Alignment.End) { Num(s.headline(), Big.ROW); if (s.total > 0) Text("${pct(s.made, s.total)}%", color = Soft, fontSize = 13.sp) else if (m.unit != "tempo") Text(m.text(x), color = Soft, fontSize = 13.sp) } }
        HorizontalDivider(color = Rule) }
    if (ask) { val n = picked.orEmpty().size; androidx.compose.material3.AlertDialog({ ask = false }, { androidx.compose.material3.TextButton({ ask = false; store.deleteSessions(picked.orEmpty()); picked = null }) { Text("Apagar", color = Miss) } }, dismissButton = { androidx.compose.material3.TextButton({ ask = false }) { Text("Manter") } },
        title = { Text(if (n == 1) "Apagar 1 treino?" else "Apagar $n treinos?") }, text = { Text("Somem do histórico e da evolução, aqui e na sua conta. Não dá para desfazer.") }) }
}

/** Uma barra por vez, da mais antiga à mais nova; a linha tracejada é a próxima estrela. Toque numa barra para ler. */
@Composable private fun Trend(d: Drill, l: List<Session>, m: Measure) {
    var sel by remember(l.size) { mutableIntStateOf(l.lastIndex) }; val v = l.map(m.of); val best = m.best(v)
    val goal = if (d.mode != null || d.contest) d.stars.firstOrNull { it > best }?.toFloat() else null
    val top = maxOf(v.max(), if (m.unit == "%") 100f else 1f, goal?.takeIf { it < best * 1.6f } ?: 0f)
    Text("${l[sel].day.format(DAY).replaceFirstChar { it.uppercase() }}: ${m.text(v[sel])}${if (m.unit == "pontos" || m.unit == "cestas") " ${m.unit}" else ""}", color = Soft)
    Box(Modifier.fillMaxWidth().height(160.dp).padding(top = 10.dp)) {
        if (goal != null && goal <= top) Canvas(Modifier.fillMaxSize()) { val y = size.height * (1 - goal / top * .94f); drawLine(Gold, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))) }
        Row(Modifier.fillMaxSize()) { v.forEachIndexed { i, x -> Canvas(Modifier.weight(1f).fillMaxHeight().clickable { sel = i }.semantics { contentDescription = "${l[i].day.format(DAY)}: ${m.text(x)}" }) {
            val w = minOf(size.width * .66f, 26.dp.toPx()); val h = (size.height * .94f * x / top).coerceAtLeast(2.dp.toPx()); val r = CornerRadius(4.dp.toPx()); val c = if (i == sel) Lime else Lime.copy(alpha = .45f)
            drawRoundRect(c, Offset((size.width - w) / 2, size.height - h), Size(w, h), r); if (h > r.y * 2) drawRect(c, Offset((size.width - w) / 2, size.height - r.y), Size(w, r.y)) } } }
    }
    HorizontalDivider(color = Rule); if (goal != null && goal <= top) Text("Linha tracejada: próxima estrela, ${goal.toInt()} pontos", Modifier.padding(top = 6.dp), Soft, fontSize = 13.sp)
}

/** Resumo para a apresentação do treino: as últimas vezes e o caminho para o histórico inteiro. */
@Composable fun PastCard(store: Store, d: Drill, modifier: Modifier = Modifier, open: () -> Unit) {
    val list = remember(store.version, d) { store.sessions(store.player.id).of(d) }; val m = d.measure()
    Row(modifier.fillMaxWidth().background(Card, Round).clickable(onClickLabel = "Ver histórico", onClick = open).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text("Histórico", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(if (list.isEmpty()) "Nenhuma vez ainda" else "${list.size} ${if (list.size == 1) "vez" else "vezes"}. Última: ${m.text(m.of(list[0]))}", color = Soft, fontSize = 14.sp) }
        if (list.size >= 2) { val v = list.take(8).map(m.of).reversed(); val top = v.max().coerceAtLeast(1f)
            Canvas(Modifier.padding(end = 12.dp).size(84.dp, 34.dp)) { val w = size.width / 8; v.forEachIndexed { i, x -> val h = (size.height * x / top).coerceAtLeast(2.dp.toPx()); drawRoundRect(if (i == v.lastIndex) Lime else Lime.copy(alpha = .45f), Offset((8 - v.size + i) * w + w * .15f, size.height - h), Size(w * .7f, h), CornerRadius(2.dp.toPx())) } } }
        Canvas(Modifier.size(18.dp)) { val w = 2.5.dp.toPx(); drawLine(Soft, Offset(size.width * .35f, size.height * .2f), Offset(size.width * .65f, size.height * .5f), w); drawLine(Soft, Offset(size.width * .65f, size.height * .5f), Offset(size.width * .35f, size.height * .8f), w) }
    }
}

/** Só os treinos entre duas datas; sem datas, todos. */
fun List<Session>.within(from: java.time.LocalDate?, to: java.time.LocalDate?) = if (from == null) this else filter { it.day >= from && (to == null || it.day <= to) }

private val SHORT = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Período do histórico: atalhos e um calendário para escolher o começo e o fim. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable fun Dates(from: java.time.LocalDate?, to: java.time.LocalDate?, modifier: Modifier = Modifier, set: (java.time.LocalDate?, java.time.LocalDate?) -> Unit) {
    var pick by remember { mutableStateOf(false) }; val today = java.time.LocalDate.now()
    Row(modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
        for ((n, back) in listOf("Tudo" to null, "7 dias" to 6L, "30 dias" to 29L)) Chip(n, to == null && from == back?.let { today.minusDays(it) }) { set(back?.let { today.minusDays(it) }, null) }
        Chip(if (to != null && from != null) "${from.format(SHORT)} a ${to.format(SHORT)}" else "Escolher datas", to != null) { pick = true }
    }
    if (pick) { val utc = java.time.ZoneOffset.UTC; val st = androidx.compose.material3.rememberDateRangePickerState(from?.atStartOfDay(utc)?.toInstant()?.toEpochMilli(), to?.atStartOfDay(utc)?.toInstant()?.toEpochMilli(),
            selectableDates = object : androidx.compose.material3.SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.atStartOfDay(utc).toInstant().toEpochMilli() })
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(utc).toLocalDate()
        androidx.compose.material3.DatePickerDialog({ pick = false }, { androidx.compose.material3.TextButton({ st.selectedStartDateMillis?.let { a -> set(day(a), day(st.selectedEndDateMillis ?: a)) }; pick = false }, enabled = st.selectedStartDateMillis != null) { Text("Aplicar") } },
            dismissButton = { androidx.compose.material3.TextButton({ pick = false }) { Text("Cancelar") } }) {
            androidx.compose.material3.DateRangePicker(st, Modifier.weight(1f), title = { Text("Escolha o período", Modifier.padding(start = 24.dp, top = 16.dp), fontSize = 16.sp) }, showModeToggle = false,
                headline = { Text("${st.selectedStartDateMillis?.let { day(it).format(SHORT) } ?: "Início"} a ${st.selectedEndDateMillis?.let { day(it).format(SHORT) } ?: "fim"}", Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }) } }
}

@Composable fun Chip(text: String, on: Boolean, click: () -> Unit) = androidx.compose.material3.Surface(click, shape = RoundedCornerShape(10.dp), color = if (on) Ink else Color.Transparent, contentColor = if (on) Ground else Ink,
    border = if (on) null else androidx.compose.foundation.BorderStroke(1.dp, Rule)) { Text(text, Modifier.padding(horizontal = 14.dp, vertical = 9.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
