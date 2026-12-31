package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PT = Locale("pt", "BR"); private val WEEK = DateTimeFormatter.ofPattern("EEE", PT); private val MONTH = DateTimeFormatter.ofPattern("MMMM", PT); private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
val Session.hour: String get() = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).format(HOUR)
val Session.month: YearMonth get() = YearMonth.from(day)
/** O resultado em duas partes: o número grande e o que ele é. */
fun Session.result(): Pair<String, String> { val d = Drills.byId(drill)
    return when { versus() != null -> versus()!! to outcome().lowercase(); d.warm != null -> clock(seconds) to "tempo"; d.contest -> "%.0f".format(score ?: 0f) to "pontos"; total > 0 -> "${pct(made, total)}%" to "$made de $total"; d.mode == app.chua.core.Mode.JUMP -> "%.0f".format(score ?: 0f) to "cm"; else -> "%.0f".format(score ?: 0f) to "pontos" } }

/** Largura da coluna do dia: as linhas do mesmo dia ficam embaixo de uma data só, como numa agenda. */
private val RAIL = 54.dp

@Composable fun MonthHead(m: YearMonth, count: Int, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
    Text(m.format(MONTH).replaceFirstChar { it.uppercase() } + if (m.year != LocalDate.now().year) " ${m.year}" else "", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp)
    Text("$count ${if (count == 1) "treino" else "treinos"}", color = Soft, fontSize = 14.sp) }

/**
 * Uma linha de qualquer histórico: o dia à esquerda (só na primeira linha dele), o que foi feito no meio e o resultado à direita.
 * [part]: aproveitamento, numa barra fina. [record]: a linha toda fica contornada. [marked]: nulo fora do modo de escolher.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun LogRow(day: LocalDate?, title: String, note: String, value: String, unit: String, part: Float? = null, record: Boolean = false, tone: Color = Ink, marked: Boolean? = null, first: Boolean = false,
    label: String? = null, hold: () -> Unit, end: @Composable () -> Unit = {}, click: () -> Unit) = Column {
    // Dia novo: linha inteira. Mesmo dia: só a partir do texto.
    if (!first) HorizontalDivider(Modifier.padding(start = if (day == null) RAIL else 0.dp), color = if (record) Color.Transparent else Rule)
    Row(Modifier.fillMaxWidth().then(if (record) Modifier.semantics { stateDescription = "Recorde" }.drawBehind { val o = 9.dp.toPx(); val r = CornerRadius(14.dp.toPx()); val a = Offset(-o, 0f); val b = Size(size.width + 2 * o, size.height); drawRoundRect(Gold.copy(alpha = .08f), a, b, r); drawRoundRect(Gold, a, b, r, Stroke(1.8.dp.toPx())) } else Modifier)
        .combinedClickable(onClickLabel = label, onLongClickLabel = "Selecionar", onLongClick = hold, onClick = click).heightIn(min = 64.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (marked != null) Checkbox(marked, null, Modifier.padding(end = 12.dp), colors = CheckboxDefaults.colors(checkedColor = Ball, checkmarkColor = Color.White))
        Column(Modifier.width(RAIL)) { if (day != null) { val today = day == LocalDate.now(); Num("${day.dayOfMonth}", 22, if (today) Ball else Ink); Text(if (today) "hoje" else day.format(WEEK).trimEnd('.'), color = if (today) Ball else Soft, fontSize = 13.sp, lineHeight = 16.sp) } }
        Column(Modifier.weight(1f).padding(end = 14.dp)) { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(note, Modifier.padding(top = 1.dp), color = Soft, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (part != null) Canvas(Modifier.padding(top = 7.dp).fillMaxWidth().height(4.dp)) { val r = CornerRadius(size.height / 2); drawRoundRect(Raised, Offset.Zero, size, r); if (part > 0f) drawRoundRect(Make, Offset.Zero, Size((size.width * part).coerceAtLeast(size.height), size.height), r) } }
        Column(Modifier.widthIn(min = 62.dp), horizontalAlignment = Alignment.End) { Num(value, 22, tone); Text(unit, color = Soft, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1) }
        end() } }

/** Exercício dentro de um treino do técnico já aberto: mais baixo, preso por um traço à linha de cima. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun LogChild(s: Session, marked: Boolean?, hold: () -> Unit, click: () -> Unit) { val (v, u) = s.result()
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Selecionar", onLongClick = hold, onClick = click).height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        if (marked != null) Checkbox(marked, null, Modifier.padding(end = 12.dp), colors = CheckboxDefaults.colors(checkedColor = Ball, checkmarkColor = Color.White))
        Box(Modifier.width(RAIL).fillMaxHeight()) { Box(Modifier.padding(start = 12.dp).width(2.dp).fillMaxHeight().background(Rule)) }
        Text(Drills.byId(s.drill).name, Modifier.weight(1f).padding(top = 9.dp, bottom = 9.dp, end = 14.dp), fontSize = 15.sp, lineHeight = 19.sp)
        Text(u, Modifier.padding(end = 8.dp), color = Soft, fontSize = 13.sp); Num(v, 20) } }

/** O resumo de qualquer histórico, de um exercício ou de um treino: o número principal à esquerda e, à direita, o resto em linhas alinhadas. */
@Composable fun PastSummary(best: String, bestLabel: String, bestNote: String, facts: List<Pair<String, String>>, tone: Color = Gold) = Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) { Text(bestLabel, color = Soft, fontSize = 14.sp); Fit(best, 52f, Modifier.padding(vertical = 2.dp), tone, FontWeight.Bold, 24f, Board); Text(bestNote, color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
    // O traço acompanha a coluna da direita: medir a altura pela letra que encolhe cortava o texto da esquerda.
    val rule = Rule; Column(Modifier.weight(1.15f).drawBehind { drawRect(rule, Offset.Zero, Size(1.dp.toPx(), size.height)) }.padding(start = 16.dp)) { facts.forEachIndexed { i, (k, v) -> if (i > 0) HorizontalDivider(color = Rule)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(k, Modifier.weight(1f).padding(end = 8.dp), color = Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Número grande; palavra (grupo, nível) em texto comum, que pode quebrar em duas linhas.
            if (v.any { it.isDigit() } && v.length <= 9) Num(v, 21) else Text(v, Modifier.widthIn(max = 112.dp), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 2) } } } }
