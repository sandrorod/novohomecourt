package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/** Bolinha de feito / a fazer. */
@Composable private fun Check(on: Boolean, size: Int = 22) = Canvas(Modifier.size(size.dp)) {
    if (on) { drawCircle(Make); val w = 2.2.dp.toPx()
        drawLine(Color.White, Offset(this.size.width * .28f, this.size.height * .52f), Offset(this.size.width * .44f, this.size.height * .68f), w, StrokeCap.Round)
        drawLine(Color.White, Offset(this.size.width * .44f, this.size.height * .68f), Offset(this.size.width * .73f, this.size.height * .35f), w, StrokeCap.Round) }
    else drawCircle(Soft, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()), radius = this.size.minDimension / 2 - 1.dp.toPx())
}
private fun n(v: Int, one: String, many: String) = "$v ${if (v == 1) one else many}"
private val CoachPlan.known get() = drills.filter { Drills.byIdOrNull(it) != null }

/** Onde a lista de treinos parou, para voltar de um exercício ao mesmo ponto. */
class PlanSpot { var shown by mutableStateOf<Long?>(null); var unfolded by mutableStateOf(false); /** O treino que estava escolhido: mudou em outra tela, a lista volta recolhida. */ var last: Long? = null; val scroll = androidx.compose.foundation.ScrollState(0); val row = androidx.compose.foundation.lazy.LazyListState(); val heights = mutableStateMapOf<Long, Int>() }

/**
 * Na tela de treinar: os treinos que o técnico mandou, numa caixa que começa recolhida. Aberta, mostra dois e rola para
 * os outros. Treino já feito sai daqui até o dia em que libera de novo; todos ficam na página de treinos ([all]).
 * Fora do prazo que o técnico definiu, o treino diz quando libera. [create] só para o técnico: montar um treino.
 * [full]: a página com todos os treinos, sem recolher nem esconder.
 */
@Composable fun CoachPlansCard(account: Account, store: Store, player: Player, open: (Drill, CoachPlan) -> Unit, create: (() -> Unit)?, modifier: Modifier = Modifier, all: (() -> Unit)? = null, full: Boolean = false, edit: ((Planning) -> Unit)? = null, spot: PlanSpot = remember { PlanSpot() }, picked: () -> Unit = {}, pad: androidx.compose.ui.unit.Dp = 0.dp) {
    val scope = rememberCoroutineScope(); var apagar by remember { mutableStateOf<CoachPlan?>(null) }; var erro by remember { mutableStateOf<String?>(null) }
    val every = account.plansFor(player)
    if (every.isEmpty() && create == null && !full) return
    val turns = every.associate { plan -> plan.id to remember(store.version, plan, player.id) { account.turn(plan, player) } }
    // Feito: com prazo, até liberar; sem prazo, até amanhã.
    fun done(plan: CoachPlan) = turns.getValue(plan.id).let { t -> t.round == null && (t.next != null || t.done.isNotEmpty()) }
    if (!full) { val pick = every.firstOrNull { it.id == store.chosenPlan(player.id) }
        PlanPicker(account, store, player, turns, pick, every.sortedBy { done(it) }, ::done, open, create, all, spot, modifier, pad); return }
    val list = every
    var shown by spot::shown; var unfolded by spot::unfolded; val openList = full || unfolded; val coach = account.admin && player == NOBODY
    Column(modifier.fillMaxWidth()) {
        erro?.let { Text(it, Modifier.padding(vertical = 6.dp), color = Miss, fontSize = 14.sp) }
        if (!openList || list.isEmpty()) { if (full && list.isEmpty()) Text("Nenhum treino ainda.", Modifier.padding(vertical = 8.dp), color = Soft, fontSize = 15.sp); return@Column }
        // Dois à vista; os outros, rolando dentro da caixa.
        val heights = spot.heights; val sc = spot.scroll; val dens = androidx.compose.ui.platform.LocalDensity.current
        val cap = if (full || list.size <= 2) null else list.take(2).sumOf { heights[it.id] ?: 0 }.takeIf { it > 0 }?.let { with(dens) { it.toDp() } }
        Column(Modifier.fillMaxWidth().then(if (cap != null) Modifier.heightIn(max = cap) else Modifier).scrollBar(sc, cap != null).then(if (cap != null) Modifier.verticalScroll(sc) else Modifier)) {
        for (plan in list) { val t = turns.getValue(plan.id); val all = plan.known; val on = shown == plan.id; val wait = t.next != null && t.round == null
          Column(Modifier.fillMaxWidth().onSizeChanged { heights[plan.id] = it.height }) {
            if (!full || plan !== list.first()) HorizontalDivider(Modifier.padding(top = 2.dp), color = Rule)
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Fechar ${plan.title}" else "Abrir ${plan.title}") { shown = if (on) null else plan.id }.padding(vertical = 3.dp).padding(end = if (cap != null) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                all.firstOrNull()?.let { CompositionLocalProvider(LocalCourt provides courtOf(plan.id)) { Scene(plan.drill(it), Modifier.padding(vertical = 6.dp).size(64.dp).clip(RoundedCornerShape(8.dp)), scale = .82f, foot = .92f) }; Spacer(Modifier.width(12.dp)) }
                PlanLine(plan.title, if (wait) "Feito. Libera de novo ${t.next!!.near()}" else if (t.round != null) "${all.count { it in t.done }} de ${all.size} feitos" + (t.next?.let { ", termine antes de abrir outro" } ?: "") else if (t.done.isNotEmpty()) "Feito hoje" else (if (plan.owner != null) "Próprio · " else if (plan.mine) "Seu · " else if (!account.admin) "Técnico · " else "") + n(all.size, "exercício", "exercícios") + " · " + paceText(plan.times, plan.days),
                    wait || all.isNotEmpty() && t.done.containsAll(all), on, wait)
            }
            if (on) Column(Modifier.padding(bottom = 8.dp, end = if (cap != null) 8.dp else 0.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(listOfNotNull(plan.by, plan.team, paceText(plan.times, plan.days), if (t.times > 0) "feito ${n(t.times, "vez", "vezes")}" else null).joinToString(" · "), Modifier.weight(1f), color = Soft, fontSize = 13.sp)
                    // Só quem criou muda ou apaga: o jogador, os treinos dele; os do técnico, não.
                    if (plan.mine && edit != null) { IconBtn(Ic.EDIT, "Editar ${plan.title}", box = 36) { edit(Planning(plan, own = true)) }; Spacer(Modifier.width(6.dp)); IconBtn(Ic.TRASH, "Apagar ${plan.title}", box = 36, color = Miss) { apagar = plan } }
                }
                if (player != NOBODY) { val mark = store.chosenPlan(player.id) == plan.id
                    Row(Modifier.padding(top = 4.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Tool(if (mark) Ic.CLOSE else Ic.PLAY, if (mark) "Deixar de seguir" else "Escolher este treino", if (mark) Ink else Ball) { store.choosePlan(player.id, if (mark) null else plan.id); if (!mark) picked() } } }
                // Gravar: cada exercício deste treino começa gravando (vale neste celular).
                if (player != NOBODY) RecChoice(store, plan, Modifier.padding(vertical = 8.dp))
                for (id in all) { val d = plan.drill(id); val free = t.free(id)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Raised).clickable(onClickLabel = "Abrir ${d.name}") { open(d, plan) }.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Check(id in t.done)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(d.name, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 19.sp, color = if (free) Ink else Soft)
                            Text("${d.group.title} · ${d.length}", color = Soft, fontSize = 12.sp, maxLines = 1)
                        }
                        if (free) Glyph(Ic.NEXT, Soft, 18)
                    }
                }
            }
          }
        }
        }
    }
    apagar?.let { plan -> AlertDialog({ apagar = null }, { TextButton({ apagar = null; scope.launch { val r = account.deletePlan(plan); erro = if (r.ok) null else r.message } }) { Text("Apagar", color = Miss) } }, dismissButton = { TextButton({ apagar = null }) { Text("Cancelar") } },
        title = { Text("Apagar “${plan.title}”?") }, text = { Text("O que você já fez continua no histórico.") }) }
}

/** Botão de ação com nome, para as listas de treinos. */
@Composable private fun Tool(icon: Ic, text: String, color: Color = Ink, click: () -> Unit) = Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Raised).clickable(onClick = click).heightIn(min = 44.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    Glyph(icon, color, 18); Text(text, Modifier.padding(start = 8.dp), color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }

/** Linha de um treino, igual na página inicial, na página de todos os treinos e em Ajustes. */
@Composable private fun RowScope.PlanLine(title: String, sub: String, done: Boolean, on: Boolean, hot: Boolean = false, dim: Boolean = false) {
    Column(Modifier.weight(1f).padding(end = 10.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (dim) Soft else Ink)
        Text(sub, color = if (hot) Ball else Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (done) Check(true)
    Glyph(if (on) Ic.DOWN else Ic.NEXT, Soft, 20, Modifier.padding(start = 8.dp))
}

/** Barra fina à direita mostrando onde se está na rolagem (só quando [on]). */
private fun Modifier.scrollBar(s: androidx.compose.foundation.ScrollState, on: Boolean) = if (!on) this else drawWithContent {
    drawContent(); if (s.maxValue <= 0) return@drawWithContent
    val h = size.height; val bar = (h * h / (h + s.maxValue)).coerceAtLeast(24.dp.toPx()); val y = (h - bar) * s.value / s.maxValue
    drawRoundRect(Soft.copy(alpha = .55f), Offset(size.width - 3.dp.toPx(), y), androidx.compose.ui.geometry.Size(3.dp.toPx(), bar), androidx.compose.ui.geometry.CornerRadius(1.5f.dp.toPx()))
}

/** O que o servidor contou sobre os avisos deste treino, em frases. Nulo: ninguém novo para avisar. */
internal fun notices(r: Reply): String? { val a = r.obj?.optJSONObject("avisos") ?: return null
    fun who(k: String) = a.optJSONArray(k)?.let { l -> (0 until l.length()).map { shortName(l.getString(it)) } }.orEmpty().let { l -> if (l.size < 2) l.firstOrNull() else l.dropLast(1).joinToString(", ") + " e " + l.last() }
    return listOfNotNull(who("enviados")?.let { "Mensagem enviada para $it." }, who("sem_conta")?.let { "Sem conta no app, não recebe mensagem: $it. Mostre o treino neste celular: escolha o atleta no alto da tela inicial." },
        who("convite")?.let { "Ainda não aceitou o convite: $it. A mensagem vai assim que aceitar." }, who("inativos")?.let { "Inativo no time: $it. A mensagem vai quando voltar a ficar ativo." }).joinToString("\n\n").ifEmpty { null } }

/** O que o editor abre: um treino novo ([plan] nulo) ou um que já existe, já no ponto que se quer mudar. */
data class Planning(val plan: CoachPlan? = null, val preselect: Long? = null, /** 0 = nome e frequência, 1 = atletas, 2 = exercícios. */ val at: Int = 0,
    /** Treino do próprio jogador: sem atletas, só para ele. */ val own: Boolean = plan?.mine == true, /** No aparelho do técnico: o atleta escolhido, dono do treino. */ val owner: Long? = plan?.owner)

/** Ajustes > Treinos do time: cada treino fechado; tocar mostra exercícios, atletas e o que cada um já fez. */
@Composable fun PlansSection(account: Account, store: Store, edit: (Planning) -> Unit) {
    val scope = rememberCoroutineScope(); var apagar by remember { mutableStateOf<CoachPlan?>(null) }; var erro by remember { mutableStateOf<String?>(null) }; var shown by rememberSaveable { mutableStateOf<Long?>(null) }
    erro?.let { Text(it, Modifier.padding(bottom = 10.dp), color = Miss, fontSize = 14.sp) }
    if (account.plans.isEmpty()) Text("Nenhum treino ainda. Toque em + para montar o primeiro.", color = Soft)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { for (plan in account.plans) key(plan.id) { val on = shown == plan.id; val ids = plan.known
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card)) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Fechar ${plan.title}" else "Abrir ${plan.title}") { shown = if (on) null else plan.id }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(plan.title, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp, color = if (plan.active) Ink else Soft)
                    Text(paceText(plan.times, plan.days) + if (plan.active) "" else ", desativado", Modifier.padding(top = 3.dp), color = Soft, fontSize = 14.sp) }
                Glyph(if (on) Ic.DOWN else Ic.NEXT, Soft, 20, Modifier.padding(start = 10.dp)) }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(28.dp)) { Figure("${ids.size}", if (ids.size == 1) "exercício" else "exercícios"); Figure("${plan.members.size}", if (plan.members.size == 1) "atleta" else "atletas")
                val today = plan.members.count { mid -> account.playerOf(mid)?.let { account.turn(plan, it).let { t -> ids.isNotEmpty() && t.done.containsAll(ids) } } == true }; Figure("$today", "em dia") }
            if (on) Column(Modifier.fillMaxWidth()) { HorizontalDivider(color = Rule)
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                    if (!plan.active) Text("Os atletas não veem este treino enquanto ele estiver desativado.", Modifier.padding(top = 14.dp), color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
                    Sub("Exercícios", "Mudar os exercícios") { edit(Planning(plan, at = 2)) }
                    for ((g, l) in ids.map { plan.drill(it) }.groupBy { it.group }) { Text(g.title, Modifier.padding(top = 10.dp, bottom = 2.dp), color = Soft, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        for (d in l) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(d.name, Modifier.weight(1f).padding(end = 12.dp), fontSize = 16.sp, lineHeight = 20.sp); Text(d.length, color = Soft, fontSize = 14.sp) } }
                    HorizontalDivider(Modifier.padding(top = 16.dp), color = Rule)
                    Sub("Atletas", "Mudar os atletas") { edit(Planning(plan, at = 1)) }
                    for (mid in plan.members) { val m = account.members.firstOrNull { it.id == mid }; val p = account.playerOf(mid); val r = remember(store.version, p?.id, plan) { p?.let { store.rounds(it.id, plan.id) }.orEmpty() }; val full = r.filter { it.drills.containsAll(ids) }; val now = r.firstOrNull()?.takeIf { it.day == java.time.LocalDate.now() && it !in full }
                        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) { Text((m?.name ?: p?.name ?: "Atleta removido") + if (m?.active == false) " (inativo)" else "", fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (m?.active == false) Soft else Ink)
                            Text(if (now != null) "Fazendo hoje: ${ids.count { it in now.drills }} de ${ids.size}" else if (full.isEmpty()) (if (r.isEmpty()) "Ainda não fez" else "Começou ${r[0].day.near()}, não terminou") else "Completou ${n(full.size, "vez", "vezes")}, a última ${full[0].day.near()}", Modifier.padding(top = 1.dp), color = if (now != null) Ball else Soft, fontSize = 14.sp) } }
                    HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 14.dp), color = Rule)
                    @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tool(Ic.EDIT, "Editar") { edit(Planning(plan)) }
                        Tool(Ic.POWER, if (plan.active) "Desativar" else "Ativar") { scope.launch { val r = account.setPlanActive(plan, !plan.active); erro = if (r.ok) null else r.message } }
                        Tool(Ic.TRASH, "Apagar", Miss) { apagar = plan } } } } } } }
    apagar?.let { plan -> AlertDialog({ apagar = null }, { TextButton({ apagar = null; scope.launch { val r = account.deletePlan(plan); erro = if (r.ok) null else r.message } }) { Text("Apagar", color = Miss) } }, dismissButton = { TextButton({ apagar = null }) { Text("Cancelar") } },
        title = { Text("Apagar “${plan.title}”?") }, text = { Text("O treino some da lista dos atletas. O que eles já fizeram continua no histórico.") }) }
}
/** Um número com o nome embaixo. */
@Composable private fun Figure(v: String, name: String) = Column(Modifier.semantics(mergeDescendants = true) {}) { Text(v, fontSize = 20.sp, fontWeight = FontWeight.SemiBold); Text(name, color = Soft, fontSize = 13.sp) }
@Composable private fun Sub(title: String, label: String, add: () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp); IconBtn(Ic.EDIT, label, box = 40, click = add) }

@Composable internal fun Count(label: String, v: Int, range: IntRange, text: String, set: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), fontSize = 15.sp)
    Surface({ set(v - 1) }, Modifier.size(42.dp), enabled = v > range.first, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Menos" }, Alignment.Center) { Text("−", fontSize = 20.sp, color = if (v > range.first) Ink else Soft) } }
    Text(text, Modifier.width(92.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    Surface({ set(v + 1) }, Modifier.size(42.dp), enabled = v < range.last, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Mais" }, Alignment.Center) { Text("+", fontSize = 20.sp, color = if (v < range.last) Ink else Soft) } } }

/** Quantas repetições o atleta faz neste exercício, só neste treino. [now] nulo: as normais. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RepsDialog(d: Drill, now: Int?, close: () -> Unit, set: (Int?) -> Unit) { val base = d.baseReps ?: 10; var v by remember { mutableIntStateOf(now ?: base) }; val top = if (d.warm != null) 100 else 200
    @Composable fun turn(t: String, label: String, on: Boolean, go: () -> Unit) = Surface(go, Modifier.size(48.dp), enabled = on, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = label }, Alignment.Center) { Text(t, fontSize = 22.sp, color = if (on) Ink else Soft) } }
    AlertDialog(close, { TextButton({ set(v.takeIf { it != base }) }) { Text("Salvar") } }, dismissButton = { TextButton(close) { Text("Cancelar") } },
        title = { Text(d.name, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold) },
        text = { Column {
            Text("Quantas ${d.repWord} o atleta faz. Vale só neste treino; o normal é $base.", color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                turn("−", "Menos repetições", v > 1) { v = (v - if (v > 20) 5 else 1).coerceAtLeast(1) }
                Box(Modifier.weight(1f), Alignment.Center) { Num("$v", Big.SCORE) }
                turn("+", "Mais repetições", v < top) { v = (v + if (v >= 20) 5 else 1).coerceAtMost(top) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Normal", v == base) { v = base }
                for (n in listOf(5, 10, 15, 20, 30, 50)) if (n != base && n <= top) Chip("$n", v == n) { v = n } } } }) }

/** "45 s", "1:30". */
private fun timeText(s: Int) = if (s < 60) "$s s" else clock(s)

/** Muda o tempo de um exercício só no treino que está sendo montado. [now] nulo: o tempo normal dele. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun TimeDialog(d: Drill, now: Int?, close: () -> Unit, set: (Int?) -> Unit) { var v by remember { mutableStateOf(now ?: d.span) }; val top = 1800
    // Passos curtos em tempos curtos, longos nos longos.
    fun step(s: Int, up: Boolean) = if (s < 60 || s == 60 && !up) 5 else if (s < 180 || s == 180 && !up) 15 else 30
    @Composable fun turn(t: String, label: String, on: Boolean, go: () -> Unit) = Surface(go, Modifier.size(48.dp), enabled = on, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = label }, Alignment.Center) { Text(t, fontSize = 22.sp, color = if (on) Ink else Soft) } }
    AlertDialog(close, { TextButton({ set(v.takeIf { it != d.span }) }) { Text("Salvar") } }, dismissButton = { TextButton(close) { Text("Cancelar") } },
        title = { Text(d.name, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold) },
        text = { Column {
            Text("O novo tempo vale só neste treino. " + (d.span?.let { "O normal é ${timeText(it)}." } ?: "Normalmente, ele não tem tempo."), color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) { val s = v
                turn("−", "Menos tempo", s != null && s > 10) { v = (s!! - step(s, false)).coerceAtLeast(10) }
                Box(Modifier.weight(1f), Alignment.Center) { if (s == null) Text("Sem tempo", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) else Num(timeText(s), Big.SCORE) }
                turn("+", "Mais tempo", s == null || s < top) { v = if (s == null) 60 else (s + step(s, true)).coerceAtMost(top) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (d.span == null) "Sem tempo" else "Normal", v == d.span) { v = d.span }
                for (s in listOf(30, 45, 60, 90, 120, 180, 300)) if (s != d.span) Chip(timeText(s), v == s) { v = s } } } }) }
