package app.chua

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Uma linha do histórico: um exercício solto, ou um treino do técnico inteiro, que abre e mostra os exercícios. */
private class Entry(val key: String, val list: List<Session>, val work: Work?) { val ids = list.map { it.id }.toSet(); val last = list.maxBy { it.start } }
private fun entries(l: List<Session>): List<Entry> = l.groupBy { s -> s.work?.let { "${s.player}/${it.round}" } ?: "${s.id}" }.map { (k, v) -> Entry(k, v.sortedBy { it.start }, v[0].work) }.sortedByDescending { it.last.start }

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun HistoryTab(store: Store, keep: Keep, open: (Long) -> Unit) {
    val team = store.team; val squad = remember(store.version, team) { if (team) store.remotes().let { r -> store.players().filter { r[it.id]?.startsWith("m") == true } } else emptyList() }
    LaunchedEffect(store.player.id) { keep.who = null }
    val who = if (team) keep.who ?: store.player.id else store.player.id; val whole = team && who == NOBODY.id; val names = squad.associate { it.id to it.name }
    val all = remember(store.version, who, squad) { if (whole) squad.flatMap { store.sessions(it.id) }.sortedByDescending { it.start } else store.sessions(who) }
    val list = remember(all, keep.from, keep.to) { entries(all.within(keep.from, keep.to)) }; val st = keep.history
    // Dez de cada vez: chegando perto do fim, entram mais dez.
    LaunchedEffect(st, list.size) { snapshotFlow { st.layoutInfo.visibleItemsInfo.lastOrNull()?.index to st.layoutInfo.totalItemsCount }.collect { (last, n) -> if (last != null && last >= n - 3 && keep.more < list.size) keep.more += 10 } }
    // Seleção para apagar: nula fora do modo de escolha. Só vale o que está no período mostrado.
    var picked by remember(who) { mutableStateOf<Set<Long>?>(null) }; var ask by remember { mutableStateOf(false) }; var shown by remember { mutableStateOf(setOf<String>()) }
    val ids = remember(list) { list.flatMap { it.ids }.toSet() }; val chosen = picked.orEmpty().intersect(ids); val count = list.count { e -> e.ids.any { it in chosen } }
    BackHandler(picked != null) { picked = null }
    val tint = CheckboxDefaults.colors(checkedColor = Ball, checkmarkColor = Color.White)
    fun hold(x: Set<Long>) { picked = picked.orEmpty() + x }
    fun mark(x: Set<Long>) { val p = picked.orEmpty(); picked = if (p.containsAll(x)) p - x else p + x }
    fun tap(s: Session) { if (picked != null) mark(setOf(s.id)) else if (s.total > 0 || s.detail.isNotEmpty()) open(s.id) }
    fun by(s: Session) = if (whole) names[s.player]?.let { "$it, " }.orEmpty() else ""
    // A data aparece uma vez por dia; o mês, uma vez por mês, e fica preso no alto enquanto a lista passa.
    val rows = list.take(keep.more); val months = remember(list) { list.groupingBy { it.last.month }.eachCount() }
    Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), st, contentPadding = PaddingValues(horizontal = 18.dp)) {
        item { Head("Histórico") }
        if (team && squad.isNotEmpty()) item { Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip("Time todo", whole) { keep.who = NOBODY.id; keep.more = 10 }; Select("Escolher atleta", squad.map { it.id to it.name }, who.takeIf { !whole }, Modifier.weight(1f, fill = false)) { keep.who = it; keep.more = 10 } } }
        if (all.isEmpty()) item { Text(if (whole) "Os treinos dos atletas aparecem aqui." else if (team) "Nenhum treino deste atleta ainda." else "Seus treinos aparecem aqui assim que você terminar o primeiro.", Modifier.padding(top = 6.dp), color = Soft) }
        else item { Dates(keep.from, keep.to) { a, b -> keep.from = a; keep.to = b; keep.more = 10 }
            if (list.isEmpty()) Text("Nenhum treino nesse período.", Modifier.padding(top = 14.dp), Soft) }
        for ((m, group) in rows.groupBy { it.last.month }) {
            stickyHeader(key = "$m") { MonthHead(m, months[m] ?: group.size, Modifier.background(Ground)) }
            itemsIndexed(group, { _, e -> e.key }) { i, e -> val w = e.work; val day = e.last.day.takeIf { i == 0 || group[i - 1].last.day != it }; val p = picked
                if (w == null) { val s = e.last; val (v, u) = s.result()
                    LogRow(day, Drills.byId(s.drill).name, by(s) + s.hour, v, u, if (s.total > 0) s.made / s.total.toFloat() else null, marked = p?.let { s.id in it }, first = i == 0, hold = { hold(e.ids) }) { tap(s) } }
                else { val on = e.key in shown; val did = e.list.map { it.drill }.distinct().size; val turn = { shown = if (on) shown - e.key else shown + e.key }
                    LogRow(day, w.title, by(e.last) + e.list[0].hour, "$did/${maxOf(w.total, did)}", "exercícios", tone = if (did >= w.total) Make else Ink, marked = p?.containsAll(e.ids), first = i == 0, label = if (p != null) "Selecionar" else if (on) "Fechar" else "Abrir", hold = { hold(e.ids) },
                        end = { Glyph(if (on) Ic.DOWN else Ic.NEXT, Soft, 20, Modifier.padding(start = 8.dp).clickable(onClickLabel = if (on) "Fechar" else "Abrir", onClick = turn).semantics { contentDescription = if (on) "Fechar ${w.title}" else "Abrir ${w.title}" }) }) { if (p != null) mark(e.ids) else turn() }
                    if (on) Column(Modifier.padding(bottom = 10.dp)) { for (s in e.list) LogChild(s, p?.let { s.id in it }, { hold(setOf(s.id)) }) { tap(s) } } } }
        }
        if (keep.more < list.size) item { Text("Carregando mais treinos…", Modifier.fillMaxWidth().padding(vertical = 18.dp), Soft, fontSize = 14.sp, textAlign = TextAlign.Center) }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (picked != null && list.isNotEmpty()) Row(Modifier.fillMaxWidth().background(Card).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val every = chosen.size == ids.size
        Row(Modifier.weight(1f).clickable { picked = if (every) emptySet() else ids }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(every, null, colors = tint); Text("Selecionar todos", Modifier.padding(start = 12.dp)) }
        TextButton({ picked = null }) { Text("Cancelar", color = Ink) }
        TextButton({ ask = true }, enabled = chosen.isNotEmpty()) { Text(if (chosen.isEmpty()) "Apagar" else "Apagar ($count)", color = if (chosen.isEmpty()) Soft else Miss) }
    } }
    if (ask) AlertDialog({ ask = false }, { TextButton({ ask = false; store.deleteSessions(chosen); picked = null }) { Text("Apagar", color = Miss) } }, dismissButton = { TextButton({ ask = false }) { Text("Manter") } },
        title = { Text(if (count == 1) "Apagar 1 treino?" else "Apagar $count treinos?") }, text = { Text("Somem do histórico e da evolução, aqui e na sua conta. Não dá para desfazer.") })
}
