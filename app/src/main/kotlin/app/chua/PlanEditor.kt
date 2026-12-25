package app.chua

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** O máximo de exercícios num treino, igual ao do servidor. */
private const val MOST = 30
private enum class At { MAIN, DRILLS }
private fun plain(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
private fun many(v: Int, one: String, more: String) = "$v ${if (v == 1) one else more}"

/**
 * Montar ou corrigir um treino, em tela inteira. A primeira página é o próprio treino: o nome, os exercícios na ordem e as escolhas.
 * Exercícios, atletas e frequência se escolhem cada um na sua página; voltar traz para o treino.
 */
@Composable fun PlanEditor(account: Account, what: Planning, close: () -> Unit) { var leave by remember { mutableStateOf({ close() }) }; Dialog({ leave() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val scope = rememberCoroutineScope(); val old = what.plan; val own = what.own
    var title by remember { mutableStateOf(old?.title.orEmpty()) }; var times by remember { mutableIntStateOf(old?.times ?: 0) }; var days by remember { mutableIntStateOf(old?.days?.takeIf { it > 0 } ?: 7) }
    val drills = remember { mutableStateListOf<String>().apply { old?.let { p -> addAll(p.drills.filter { Drills.byIdOrNull(it) != null }) } } }
    val team = account.members.filter { it.invite == "aceito" }
    val athletes = remember { mutableStateListOf<Long>().apply { old?.let { p -> addAll(p.members.filter { id -> team.any { it.id == id } }) } ?: what.preselect?.let { add(it) } } }
    val clock = remember { mutableStateMapOf<String, Int>().apply { old?.let { putAll(it.clock) } } }
    var color by remember { mutableIntStateOf(old?.let { paintCode(it) } ?: ((account.plans + account.own).size % Courts.size)) }
    val court = paintOf(color) ?: Courts[0]; var asking by remember { mutableStateOf(false) }
    // Veio de "Mudar os atletas": a lista abre sozinha, mas só na chegada.
    var direct by remember { mutableStateOf(what.at == 1) }
    var timing by remember { mutableStateOf<Drill?>(null) }; var counting by remember { mutableStateOf<Drill?>(null) }
    var busy by remember { mutableStateOf(false) }; var erro by remember { mutableStateOf<String?>(null) }; var told by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableStateOf(At.MAIN) }
    var group by remember { mutableStateOf(Group.SHOOT) }; val grids = remember { Group.entries.associateWith { LazyGridState() } }; val scroll = rememberScrollState()
    // Tirou sem querer: volta para o mesmo lugar, com o tempo e as repetições de antes.
    var gone by remember { mutableStateOf<Triple<Int, String, Pair<Int?, Int?>>?>(null) }; LaunchedEffect(gone) { if (gone != null) { kotlinx.coroutines.delay(6000); gone = null } }
    fun drop(id: String) { val at = drills.indexOf(id); if (at < 0) return; drills.removeAt(at); gone = Triple(at, id, clock.remove(id) to clock.remove("$id:rep")) }
    fun undo() { gone?.let { (at, id, c) -> if (id !in drills) { drills.add(at.coerceAtMost(drills.size), id); c.first?.let { clock[id] = it }; c.second?.let { clock["$id:rep"] = it } } }; gone = null }
    /** Sem nome escrito: o de costume, com um número se já houver um igual. */
    fun free(n: String): String { val used = (account.plans + account.own).map { it.title }.toSet(); return if (n !in used) n else (2..99).map { "$n $it" }.first { it !in used } }
    // Voltar com mudanças não salvas pergunta antes.
    fun now() = listOf(title, times, days, drills.toList(), athletes.toSet(), clock.toMap(), color)
    val first = remember { now() }; var quit by remember { mutableStateOf(false) }
    // Mexeu no que faltava: o aviso já não vale.
    LaunchedEffect(drills.size, athletes.size) { erro = null }
    val back: () -> Unit = { if (page != At.MAIN) page = At.MAIN else if (now() != first) quit = true else close() }
    SideEffect { leave = back }
    val whose = what.owner?.let { id -> account.members.firstOrNull { it.id == id }?.name }
    fun save() { if (busy) return
        erro = if (drills.isEmpty()) "Escolha pelo menos um exercício." else if (!own && athletes.isEmpty()) "Escolha quem vai receber o treino." else null
        if (erro != null) { scope.launch { scroll.animateScrollTo(0) }; return }
        busy = true; scope.launch { val d = if (times == 0) 0 else days; val t = clock.filterKeys { it.removeSuffix(":rep") in drills }
            val r = if (own) account.saveOwnPlan(old?.id, title.trim().ifBlank { free("Meu treino") }, drills.toList(), times, d, t, what.owner, color) else account.savePlan(old?.id, title.trim().ifBlank { free("Treino do técnico") }, drills.toList(), athletes.toList(), times, d, t, color)
            busy = false; if (r.ok) { told = if (own) null else notices(r); if (told == null) close() } else { erro = r.message; scroll.animateScrollTo(0) } } }
    Sheet(if (page == At.MAIN) court else Ground) { Column(Modifier.widthIn(max = 960.dp).fillMaxSize()) { when (page) {
        At.MAIN -> {
            val focus = LocalFocusManager.current; val big = TextStyle(color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp)
            SheetBody(scroll, { SheetTop(court, Drills.byId(drills.firstOrNull() ?: "ritmo"), { IconBtn(Ic.CLOSE, "Cancelar", box = 42, color = Color.White, fill = Color.Black.copy(alpha = .25f), click = back)
                    Text(if (old != null) "Editar treino" else if (whose != null) "Treino de ${shortName(whose)}" else if (own) "Meu treino novo" else "Treino novo do time", Modifier.weight(1f).padding(horizontal = 12.dp), color = Color.White.copy(alpha = .88f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }) {
                    BasicTextField(title, { title = it.replace('\n', ' ').take(60) }, Modifier.fillMaxWidth().semantics { contentDescription = "Nome do treino" }, textStyle = big, cursorBrush = SolidColor(Color.White), maxLines = 4,
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = androidx.compose.foundation.text.KeyboardActions { focus.clearFocus() },
                        decorationBox = { inner -> Box { if (title.isEmpty()) Text("Nome do treino", style = big.copy(color = Color.White.copy(alpha = .62f))); inner() } }) } }, { m -> BigButton(if (drills.isEmpty()) "Escolher exercícios" else if (busy) "Salvando…" else "Salvar treino", Modifier.fillMaxWidth().then(m)) { if (drills.isEmpty()) page = At.DRILLS else save() } }, {
                gone?.let { (_, id, _) -> Row(Modifier.fillMaxWidth().background(Raised).padding(start = 18.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) { Text("Tirou ${Drills.byId(id).name}", Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); TextButton(::undo) { Text("Desfazer", color = Ball, fontWeight = FontWeight.SemiBold) } } } }) {
                erro?.let { Text(it, Modifier.padding(horizontal = 18.dp).padding(top = 12.dp), color = Miss, fontSize = 15.sp, lineHeight = 20.sp) }
                Spacer(Modifier.height(6.dp)); val pace = @Composable { Pace(times, days, own && whose == null, { focus.clearFocus() }) { t, d -> times = t; days = d } }
                if (!own) People(account, team, athletes, direct) { focus.clearFocus(); direct = false }; pace(); Paint(color, { focus.clearFocus() }) { color = it }
                if (drills.isEmpty()) { Text("Exercícios", Modifier.padding(horizontal = 18.dp).padding(top = 24.dp), style = MaterialTheme.typography.titleLarge)
                    Text("Escolha na ordem em que ${if (own && whose == null) "você vai" else "o atleta vai"} treinar. Depois dá para trocar de lugar.", Modifier.padding(horizontal = 18.dp).padding(top = 3.dp, bottom = 20.dp), color = Soft, fontSize = 15.sp, lineHeight = 20.sp)
                } else { val all = drills.map { Drills.byId(it).at(clock[it]).reps(clock["$it:rep"]) }
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(many(drills.size, "exercício", "exercícios"), style = MaterialTheme.typography.titleLarge); lasts(all)?.let { Text(it, color = Soft, fontSize = 14.sp) } }
                        TextButton({ page = At.DRILLS }) { Glyph(Ic.PLUS, Ball, 20); Text("Adicionar", Modifier.padding(start = 6.dp), color = Ball, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } }
                    Ordered(all, court, scroll, { from, to -> drills.add(to, drills.removeAt(from)) }, ::drop, { timing = Drills.byId(it.id) }, { counting = Drills.byId(it.id) })
                    if (drills.size > 1) Text("Segure nos pontos e arraste para mudar a ordem.", Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = Soft, fontSize = 13.sp) }
                if (old != null) { HorizontalDivider(Modifier.padding(top = 12.dp), color = Rule); Act(Ic.TRASH, "Apagar treino", null, Miss) { asking = true }; Spacer(Modifier.height(12.dp)) } } }
        At.DRILLS -> Library(drills, group, { group = it }, grids, ::drop) { page = At.MAIN }
    } } }
    if (asking && old != null) DropPlan(account, old, { asking = false }) { close() }
    if (quit) AlertDialog({ quit = false }, { TextButton({ quit = false; close() }) { Text("Sair sem salvar", color = Miss) } }, dismissButton = { TextButton({ quit = false }) { Text("Continuar") } }, title = { Text("Sair sem salvar?") }, text = { Text("O que você mudou neste treino se perde.") })
    told?.let { AlertDialog({ told = null; close() }, { TextButton({ told = null; close() }) { Text("Entendi") } }, title = { Text("Treino salvo") }, text = { Text(it, fontSize = 15.sp, lineHeight = 21.sp) }) }
    timing?.let { d -> TimeDialog(d, clock[d.id], { timing = null }) { v -> if (v == null) clock.remove(d.id) else clock[d.id] = v; timing = null } }
    counting?.let { d -> RepsDialog(d, clock["${d.id}:rep"], { counting = null }) { v -> if (v == null) clock.remove("${d.id}:rep") else clock["${d.id}:rep"] = v; counting = null } }
} }

/** Select: a escolha numa linha, com o que vale agora à direita; o toque abre a lista logo abaixo. */
@Composable private fun Select(name: String, value: String, empty: Boolean, open: Boolean, set: (Boolean) -> Unit, list: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) { val w = maxWidth - 36.dp
    Row(Modifier.fillMaxWidth().clickable(role = Role.DropdownList) { set(true) }.semantics { contentDescription = "$name: $value" }.heightIn(min = 60.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(value, Modifier.weight(1f).padding(start = 16.dp, end = 6.dp), color = if (empty) Ball else Soft, fontSize = 16.sp, fontWeight = if (empty) FontWeight.SemiBold else FontWeight.Normal, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis); Glyph(Ic.DOWN, if (empty) Ball else Soft, 20) }
    // Sempre do começo, com meia linha à mostra embaixo quando há mais.
    val list0 = rememberScrollState(); LaunchedEffect(open) { if (open) list0.scrollTo(0) }
    DropdownMenu(open, { set(false) }, Modifier.width(w).heightIn(max = 366.dp), scrollState = list0, offset = androidx.compose.ui.unit.DpOffset(18.dp, 0.dp), containerColor = Raised, shape = RoundedCornerShape(12.dp), content = list) }
/** Linha da lista. [one]: só uma vale, e a marca é só o visto; senão, caixa de marcar. */
@Composable private fun Item(name: String, note: String?, on: Boolean, one: Boolean, click: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = if (one) Role.RadioButton else Role.Checkbox, onClick = click).semantics { selected = on }.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(name, color = Ink, fontSize = 16.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis); if (note != null) Text(note, color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
    if (one) { if (on) Glyph(Ic.CHECK, Ball, 22) } else Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(if (on) Ball else Color.Transparent).border(1.5.dp, if (on) Ball else Soft, RoundedCornerShape(6.dp)), Alignment.Center) { if (on) Glyph(Ic.CHECK, Color.White, 16) } }

private val Paces = listOf(Triple("Sem limite", 0, 0), Triple("Todo dia", 1, 1), Triple("Dia sim, dia não", 1, 2), Triple("1 vez por semana", 1, 7), Triple("2 vezes por semana", 2, 7), Triple("3 vezes por semana", 3, 7))
/** Com que frequência: um select em que só uma opção vale. "Outra" mostra os contadores embaixo. */
@Composable private fun Pace(times: Int, days: Int, mine: Boolean, touch: () -> Unit, set: (Int, Int) -> Unit) { var open by remember { mutableStateOf(false) }; val now = Paces.firstOrNull { it.second == times && (times == 0 || it.third == days) }; var other by remember { mutableStateOf(now == null) }
    Column {
        Select("Frequência", if (other || now == null) paceText(times, days).replaceFirstChar { it.uppercase() } else now.first, false, open, { if (it) touch(); open = it }) {
            for ((t, v, d) in Paces) Item(t, if (v > 0) null else if (mine) "Faça quando e quantas vezes quiser" else "O atleta faz quando e quantas vezes quiser", !other && now?.first == t, true) { other = false; set(v, if (v > 0) d else days); open = false }
            Item("Outra", null, other, true) { other = true; if (times == 0) set(1, days); open = false } }
        if (other) Column(Modifier.padding(horizontal = 18.dp)) { Count("Quantas vezes", times, 1..14, many(times, "vez", "vezes")) { set(it, days) }; Count("A cada", days, 1..60, many(days, "dia", "dias")) { set(times, it) } }
        if (times > 0) Text(if (times == 1) "Quem completa só faz de novo quando o prazo passar." else "Quem completa as $times vezes só faz de novo quando o prazo passar.", Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
        HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = Rule) } }
/** Quem recebe: um select com o time inteiro, que continua aberto para marcar vários. Os marcados aparecem embaixo, fora dele, e saem num toque. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun People(account: Account, team: List<Member>, picked: MutableList<Long>, first: Boolean, touch: () -> Unit) { var open by remember { mutableStateOf(first && team.isNotEmpty()) }; LaunchedEffect(Unit) { if (first) touch() }; val whole = team.isNotEmpty() && team.all { it.id in picked }
    fun flip(id: Long) { if (id in picked) picked.remove(id) else picked.add(id) }
    Column {
        if (team.isEmpty()) { Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) { Text("Quem recebe", fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text("Ainda não há atletas. Crie em Ajustes, Atletas, para mandar treinos.", Modifier.padding(top = 6.dp), color = Soft, fontSize = 15.sp, lineHeight = 20.sp) }; return@Column }
        Select("Quem recebe", if (picked.isEmpty()) "Escolher atletas" else if (whole && team.size > 1) "Time todo, ${team.size}" else many(picked.size, "atleta", "atletas"), picked.isEmpty(), open, { if (it) touch(); open = it }) {
            if (team.size > 1) { Item("Time todo", many(team.size, "atleta", "atletas"), whole, false) { val all = whole; picked.clear(); if (!all) picked.addAll(team.map { it.id }) }; HorizontalDivider(color = Rule) }
            for (m in team) Item(m.name, if (m.active) null else "Inativo: recebe quando voltar a ficar ativo", m.id in picked, false) { flip(m.id) } }
        // Os escolhidos, fora da lista: o rosto e o nome de cada um. O toque tira.
        if (picked.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) { val n = (maxWidth / 66.dp).toInt().coerceAtLeast(4); val each = maxWidth / n
            FlowRow(verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = n) { for (id in picked.toList()) team.firstOrNull { it.id == id }?.let { m ->
                Column(Modifier.width(each).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Tirar ${m.name}") { picked.remove(id) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box { Face(account.playerOf(id)?.look, 48.dp, name = m.name); Box(Modifier.align(Alignment.TopEnd).offset(5.dp, (-3).dp).size(20.dp).background(Ground, androidx.compose.foundation.shape.CircleShape).padding(2.dp).background(Raised, androidx.compose.foundation.shape.CircleShape), Alignment.Center) { Glyph(Ic.CLOSE, Ink, 10) } }
                    Text(shortName(m.name), Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp), color = Ink, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } } } }
        HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = Rule)
    } }
/** A cor da capa, a mesma no celular de todos: uma das prontas ou uma criada na hora. */
@Composable private fun Paint(now: Int, touch: () -> Unit, set: (Int) -> Unit) = Column(Modifier.fillMaxWidth()) { var making by remember { mutableStateOf(false) }; val made = now shr 24 == 1; val round = androidx.compose.foundation.shape.CircleShape
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text("Cor do treino", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold); TextButton({ touch(); making = true }) { Text("Criar cor", color = Ball, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } }
    @Composable fun RowScope.Dot(name: String, on: Boolean, fill: Modifier, click: () -> Unit) = Box(Modifier.weight(1f).height(52.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.RadioButton) { touch(); click() }.semantics { selected = on; contentDescription = name }, Alignment.Center) {
        Box(Modifier.size(42.dp).border(if (on) 3.dp else 0.dp, if (on) Ink else Color.Transparent, round).padding(if (on) 6.dp else 2.dp).clip(round).then(fill).border(1.dp, Color.White.copy(alpha = .16f), round), Alignment.Center) { if (on) Glyph(Ic.CHECK, Color.White, 16) } }
    // A última é a criada; enquanto não há, mostra todas as cores juntas.
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) { val per = if (maxWidth > 560.dp) 12 else 6
        Column { (0..Paints.size).chunked(per).forEach { l -> Row(Modifier.fillMaxWidth()) { for (i in l) if (i < Paints.size) Dot("Cor ${PaintNames[i]}", i == now, Modifier.background(Paints[i])) { set(i) }
            else Dot(if (made) "Cor criada, mudar" else "Criar uma cor", made, if (made) Modifier.background(paintOf(now)!!) else Modifier.background(androidx.compose.ui.graphics.Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, .85f, .95f) }))) { making = true } } } } }
    HorizontalDivider(Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp), color = Rule)
    if (making) ColorMaker("Cor do treino", (paintOf(now) ?: Paints[0]).let { with(it) { ((red * 255).roundToInt() shl 16) or ((green * 255).roundToInt() shl 8) or (blue * 255).roundToInt() } }, false, { making = false }, ::readable) { c, _ -> set(MADE or c); making = false } }
@Composable private fun Done(text: String, click: () -> Unit) { HorizontalDivider(color = Rule); BigButton(text, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), click = click) }

/** Os escolhidos, na ordem. Os pontos à direita arrastam; a lista acompanha quando se chega à borda da tela. */
@Composable private fun Ordered(l: List<Drill>, court: Color?, scroll: ScrollState, move: (Int, Int) -> Unit, drop: (String) -> Unit, time: (Drill) -> Unit, reps: (Drill) -> Unit) { val high = 84.dp; val h = with(LocalDensity.current) { high.toPx() }
    var held by remember { mutableStateOf<String?>(null) }; var dy by remember { mutableFloatStateOf(0f) }; val scope = rememberCoroutineScope(); val fresh by rememberUpdatedState(l)
    fun settle() { val i = fresh.indexOfFirst { it.id == held }; if (i < 0) return; val to = (i + (dy / h).roundToInt()).coerceIn(0, fresh.lastIndex); if (to != i) { dy -= (to - i) * h; move(i, to) } }
    Column { l.forEachIndexed { i, d -> key(d.id) { val up = held == d.id
        Row(Modifier.fillMaxWidth().height(high).zIndex(if (up) 1f else 0f).graphicsLayer { translationY = if (up) dy else 0f }.background(if (up) Raised else Ground).padding(start = 18.dp, end = 6.dp)
            .semantics { customActions = listOfNotNull(if (i > 0) CustomAccessibilityAction("Subir ${d.name}") { move(i, i - 1); true } else null, if (i < l.lastIndex) CustomAccessibilityAction("Descer ${d.name}") { move(i, i + 1); true } else null) }, verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalCourt provides court) { Scene(d, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)), foot = .94f, fit = 5.dp) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text("${i + 1}. ${d.name}", fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(14.dp)) {
                    if (d.timed) Tune(d.span?.let { s -> (d.chosen ?: s).let { if (it < 60) "$it s" else clock(it) } } ?: d.chosen?.let { clock(it) } ?: "Sem tempo", "Mudar o tempo de ${d.name}", d.chosen != null) { time(d) }
                    if (d.counted) Tune("${d.baseReps} ${if (d.warm != null) "vezes" else if (d.route.size > 1) "bolas por posição" else d.repWord.substringBefore(" ")}", "Mudar as repetições de ${d.name}", d.chosenReps != null) { reps(d) }
                    if (!d.timed && !d.counted) Text(d.length, Modifier.padding(vertical = 5.dp), color = Soft, fontSize = 14.sp) } }
            IconBtn(Ic.TRASH, "Tirar ${d.name}", box = 44, color = Soft, fill = Color.Transparent) { drop(d.id) }
            if (l.size > 1) Box(Modifier.size(44.dp, high).pointerInput(d.id) { detectDragGestures({ held = d.id; dy = 0f }, { held = null; dy = 0f }, { held = null; dy = 0f }) { c, m -> c.consume(); dy += m.y; settle()
                // Perto da borda, a página rola junto e o cartão continua debaixo do dedo.
                val top = scroll.value; val y = fresh.indexOfFirst { it.id == d.id } * h + dy; val view = scroll.viewportSize; val listTop = scroll.maxValue + view - fresh.size * h - 40
                val go = if (m.y > 0 && y + listTop - top > view - 1.6f * h) 18f else if (m.y < 0 && y + listTop - top < .6f * h) -18f else 0f
                if (go != 0f) scope.launch { dy += scroll.scrollBy(go) } } }.semantics { contentDescription = "Arrastar ${d.name}" }, Alignment.Center) { Glyph(Ic.GRIP, if (up) Ball else Soft, 26) } }
        if (!up) HorizontalDivider(Modifier.padding(start = 94.dp), color = Rule) } } }
}
@Composable private fun Tune(text: String, label: String, changed: Boolean, click: () -> Unit) = Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = label, onClick = click).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, color = if (changed) Ball else Soft, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1); Glyph(Ic.DOWN, if (changed) Ball else Soft, 14, Modifier.padding(start = 2.dp)) }

/** Os exercícios do app, em imagens, por área ou pela busca. O número no canto é o lugar dele no treino. */
@Composable private fun ColumnScope.Library(drills: MutableList<String>, group: Group, pick: (Group) -> Unit, grids: Map<Group, LazyGridState>, drop: (String) -> Unit, back: () -> Unit) { var find by remember { mutableStateOf("") }; val found = remember { LazyGridState() }; var full by remember { mutableStateOf(false) }; val side = wide(); val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { IconBtn(Ic.BACK, "Voltar ao treino", box = 42, click = back)
        Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(Raised).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.SEARCH, Soft, 20)
            BasicTextField(find, { find = it.take(40) }, Modifier.weight(1f).padding(horizontal = 10.dp).semantics { contentDescription = "Buscar exercício" }, singleLine = true, textStyle = TextStyle(color = Ink, fontSize = 16.sp), cursorBrush = SolidColor(Ball), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = androidx.compose.foundation.text.KeyboardActions { focus.clearFocus() },
                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (find.isEmpty()) Text("Buscar exercício", color = Soft, fontSize = 16.sp); inner() } })
            if (find.isNotEmpty()) IconBtn(Ic.CLOSE, "Limpar a busca", box = 44, color = Soft, fill = Color.Transparent) { find = "" } }
        // Deitado, o botão sobe para esta linha e a grade fica com a tela.
        if (side) BigButton(if (drills.isEmpty()) "Voltar" else "Pronto, ${drills.size}", Modifier.width(150.dp), click = back) }
    // A grade só muda quando a digitação para: refazer as imagens a cada letra travava celular lento.
    var q by remember { mutableStateOf("") }; LaunchedEffect(find) { if (find.isNotBlank()) kotlinx.coroutines.delay(250); q = plain(find.trim()) }
    if (q.isEmpty()) { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) { for (g in listOf(Group.SHOOT, Group.BALL, Group.CONTROL, Group.WARM) + Group.entries.filter { it !in listOf(Group.SHOOT, Group.BALL, Group.CONTROL, Group.WARM) }) { val on = g == group; val n = drills.count { Drills.byId(it).group == g }; var w by remember { mutableIntStateOf(0) }
            Column(Modifier.clickable(role = Role.Tab) { pick(g) }.semantics { selected = on }.padding(horizontal = 10.dp)) { Row(Modifier.height(44.dp).onSizeChanged { w = it.width }, verticalAlignment = Alignment.CenterVertically) { Text(g.title, color = if (on) Ink else Soft, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    if (n > 0) Text("$n", Modifier.padding(start = 6.dp), color = Ball, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                Box(Modifier.width(with(LocalDensity.current) { w.toDp() }).height(3.dp).background(if (on) Ball else Color.Transparent)) } } }
        HorizontalDivider(color = Rule) }
    val list = remember(q, group) { if (q.isEmpty()) Drills.all.filter { it.group == group } else Drills.all.filter { q in plain(it.name) || q in plain(it.group.title) || q in plain(it.warm?.set.orEmpty()) }.sortedBy { val n = plain(it.name); if (n.startsWith(q)) 0 else if (q in n) 1 else 2 } }
    LaunchedEffect(q) { found.scrollToItem(0) }
    if (list.isEmpty()) Text("Nenhum exercício com “${find.trim()}”.", Modifier.weight(1f).padding(18.dp), color = Soft, fontSize = 16.sp)
    else LazyVerticalGrid(GridCells.Adaptive(if (side) 132.dp else 148.dp), Modifier.weight(1f), if (q.isEmpty()) grids.getValue(group) else found, PaddingValues(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        for ((set, l) in list.groupBy { if (q.isEmpty()) it.warm?.set.orEmpty() else "" }) { if (set.isNotEmpty()) item("s$set", { GridItemSpan(maxLineSpan) }) { Text(set, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            items(l, { it.id }) { d -> val at = drills.indexOf(d.id); val on = at >= 0
                Column(Modifier.clickable(role = Role.Checkbox) { if (on) { drop(d.id); full = false } else if (drills.size < MOST) drills.add(d.id) else full = true }.semantics(mergeDescendants = true) { selected = on; if (on) stateDescription = "Escolhido, número ${at + 1}" }) {
                    Box(Modifier.fillMaxWidth().height(if (side) 118.dp else 138.dp).clip(RoundedCornerShape(10.dp)).then(if (on) Modifier.border(3.dp, Ball, RoundedCornerShape(10.dp)) else Modifier)) { CompositionLocalProvider(LocalCourt provides if (on) Courts[1] else null) { Scene(d, Modifier.fillMaxSize(), foot = .95f, fit = 10.dp) }
                        if (on) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(30.dp).background(Ball, RoundedCornerShape(15.dp)), Alignment.Center) { Text("${at + 1}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) } }
                    Text(d.name, Modifier.padding(top = 7.dp), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${d.length}, ${d.level.lowercase()}", color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } } } }
    if (full) Text("O treino já tem $MOST exercícios, o máximo.", Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), color = Miss, fontSize = 14.sp)
    if (!side) Done(if (drills.isEmpty()) "Voltar ao treino" else "Pronto, ${many(drills.size, "escolhido", "escolhidos")}", back)
}
