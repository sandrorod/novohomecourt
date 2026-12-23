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
class PlanSpot { var shown by mutableStateOf<Long?>(null); var unfolded by mutableStateOf(false); /** O treino que estava escolhido: mudou em outra tela, a lista volta recolhida. */ var last: Long? = null; val scroll = androidx.compose.foundation.ScrollState(0); val heights = mutableStateMapOf<Long, Int>() }

/**
 * Na tela de treinar: os treinos que o técnico mandou, numa caixa que começa recolhida. Aberta, mostra dois e rola para
 * os outros. Treino já feito sai daqui até o dia em que libera de novo; todos ficam na página de treinos ([all]).
 * Fora do prazo que o técnico definiu, o treino diz quando libera. [create] só para o técnico: montar um treino.
 * [full]: a página com todos os treinos, sem recolher nem esconder.
 */
@Composable fun CoachPlansCard(account: Account, store: Store, player: Player, open: (Drill, CoachPlan) -> Unit, create: (() -> Unit)?, modifier: Modifier = Modifier, all: (() -> Unit)? = null, full: Boolean = false, edit: ((Planning) -> Unit)? = null, spot: PlanSpot = remember { PlanSpot() }, picked: () -> Unit = {}) {
    val scope = rememberCoroutineScope(); var apagar by remember { mutableStateOf<CoachPlan?>(null) }; var erro by remember { mutableStateOf<String?>(null) }
    val every = account.plansFor(player)
    if (every.isEmpty() && create == null && !full) return
    val turns = every.associate { plan -> plan.id to remember(store.version, plan, player.id) { account.turn(plan, player) } }
    // Feito: com prazo, até liberar; sem prazo, até amanhã.
    fun done(plan: CoachPlan) = turns.getValue(plan.id).let { t -> t.round == null && (t.next != null || t.done.isNotEmpty()) }
    if (!full) { val pick = every.firstOrNull { it.id == store.chosenPlan(player.id) }
        PlanPicker(account, store, player, every, turns, pick, every.sortedBy { done(it) }, ::done, create, all, spot, modifier); return }
    val list = every
    var shown by spot::shown; var unfolded by spot::unfolded; val openList = full || unfolded; val coach = account.admin && player == NOBODY
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Rule, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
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
                if (player != NOBODY) RecRow(store, plan)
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

/** Cada exercício do treino começa gravando. Vale neste celular. */
@Composable private fun RecRow(store: Store, plan: CoachPlan) { val rec = plan.id in store.recPlans
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Raised).clickable(onClickLabel = if (rec) "Desligar a gravação de ${plan.title}" else "Gravar ${plan.title}") { store.recPlan(plan.id, !rec) }.padding(start = 10.dp, end = 6.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(Ic.CAMERA, if (rec) Ball else Soft, 20)
        Column(Modifier.weight(1f).padding(start = 10.dp)) { Text("Gravar os exercícios", fontSize = 15.sp, fontWeight = FontWeight.Medium); Text(if (rec) "Cada exercício começa gravando; dá para parar na tela." else "Os vídeos vão para a galeria.", color = Soft, fontSize = 12.sp, lineHeight = 15.sp) }
        Switch(rec, { store.recPlan(plan.id, it) }, Modifier.semantics { contentDescription = "Gravar os exercícios" }, colors = SwitchDefaults.colors(checkedTrackColor = Ball, checkedThumbColor = Color.White)) } }

/** Botão de ação com nome, para as listas de treinos. */
@Composable private fun Tool(icon: Ic, text: String, color: Color = Ink, click: () -> Unit) = Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Raised).clickable(onClick = click).heightIn(min = 44.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    Glyph(icon, color, 18); Text(text, Modifier.padding(start = 8.dp), color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }

/**
 * Na tela de treinar: escolher um treino. Escolhido, a página mostra só os exercícios dele; "Mostrar todos os exercícios" desfaz.
 * Os já feitos vão para o fim da lista, marcados, e continuam abrindo.
 * Os exercícios ficam na página, então aqui não há lista deles: só o andamento e se é para gravar.
 */
@Composable private fun PlanPicker(account: Account, store: Store, player: Player, every: List<CoachPlan>, turns: Map<Long, Turn>, pick: CoachPlan?, list: List<CoachPlan>, done: (CoachPlan) -> Boolean, create: (() -> Unit)?, all: (() -> Unit)?, spot: PlanSpot, modifier: Modifier) {
    val coach = account.admin && player == NOBODY; var open by spot::unfolded; val scope = rememberCoroutineScope(); val sc = spot.scroll
    LaunchedEffect(pick?.id) { if (spot.last != pick?.id) { spot.last = pick?.id; open = false } }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(if (pick != null) 1.5.dp else 1.dp, if (pick != null) Ball else Rule, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            val can = list.isNotEmpty()
            Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).then(if (can) Modifier.clickable(onClickLabel = if (open) "Fechar a lista de treinos" else if (pick != null) "Trocar de treino" else "Escolher um treino") { open = !open } else Modifier).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (pick != null) { val t = turns.getValue(pick.id); val ids = pick.known; val n = ids.count { it in t.done }
                        Text("Treino escolhido", color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text(pick.title, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("$n de ${n(ids.size, "exercício feito", "exercícios feitos")}", color = Soft, fontSize = 13.sp) }
                    else { Text(if (coach) "Treinos do time" else if (account.admin) "Treinos de ${shortName(player.name)}" else "Escolher treino", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(when { coach -> if (account.plans.isEmpty()) "Toque em + para montar um treino do time." else n(account.plans.size, "treino montado", "treinos montados"); every.isEmpty() && create != null -> if (account.admin) "Toque em + para montar um treino só de ${shortName(player.name)}." else "Toque em + para montar um treino seu."; every.isEmpty() -> "Nenhum treino para ${shortName(player.name)}."; list.all(done) -> "Tudo feito por hoje"; else -> n(list.count { !done(it) }, "treino para fazer", "treinos para fazer") }, color = Soft, fontSize = 13.sp, maxLines = 2) } }
                if (can) Glyph(if (open) Ic.DOWN else Ic.NEXT, Soft, 20, Modifier.padding(horizontal = 6.dp)) }
            if (all != null && (every.isNotEmpty() || create != null)) { IconBtn(Ic.ALL, "Ver todos os treinos", box = 40, click = all); Spacer(Modifier.width(8.dp)) }
            if (create != null) AddIcon(if (coach) "Criar treino do time" else if (account.admin) "Criar treino de ${player.name}" else "Criar meu treino", create) }
        if (pick != null) { val ids = pick.known; val f = if (ids.isEmpty()) 0f else ids.count { it in turns.getValue(pick.id).done } / ids.size.toFloat()
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Raised)) { Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Make)) } }
        if (open && list.isNotEmpty()) Column(Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(max = 300.dp).scrollBar(sc, sc.maxValue > 0).verticalScroll(sc).padding(end = if (sc.maxValue > 0) 8.dp else 0.dp), Arrangement.spacedBy(8.dp)) {
            for (plan in list) { val on = plan === pick; val t = turns.getValue(plan.id); val ids = plan.known; val n = ids.count { it in t.done }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Raised).then(if (on) Modifier.border(1.5.dp, Ball, RoundedCornerShape(12.dp)) else Modifier).clickable(onClickLabel = "Escolher ${plan.title}") { store.choosePlan(player.id, plan.id); open = false }.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(plan.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((if (plan.owner != null) "Próprio" else if (plan.mine) "Seu" else "Do técnico") + ", " + if (done(plan)) t.next?.let { "feito, libera de novo ${it.near()}" } ?: "feito hoje" else if (n > 0) "$n de ${ids.size} feitos" else n(ids.size, "exercício", "exercícios"), color = if (done(plan)) Make else Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    if (on) Glyph(Ic.CHECK, Ball, 20) } } }
        if (pick != null) { RecRow(store, pick)
            Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { store.choosePlan(player.id, null); open = false; scope.launch { sc.scrollTo(0) } }.heightIn(min = 44.dp), Arrangement.Center, Alignment.CenterVertically) { Glyph(Ic.CLOSE, Ball, 16); Text("Mostrar todos os exercícios", Modifier.padding(start = 8.dp), color = Ball, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } } }
}

/** Linha de um treino, igual na página inicial, na página de todos os treinos e em Ajustes. */
@Composable private fun RowScope.PlanLine(title: String, sub: String, done: Boolean, on: Boolean, hot: Boolean = false, dim: Boolean = false) {
    Check(done)
    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (dim) Soft else Ink)
        Text(sub, color = if (hot) Ball else Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Glyph(if (on) Ic.DOWN else Ic.NEXT, Soft, 20)
}

/** Barra fina à direita mostrando onde se está na rolagem (só quando [on]). */
private fun Modifier.scrollBar(s: androidx.compose.foundation.ScrollState, on: Boolean) = if (!on) this else drawWithContent {
    drawContent(); if (s.maxValue <= 0) return@drawWithContent
    val h = size.height; val bar = (h * h / (h + s.maxValue)).coerceAtLeast(24.dp.toPx()); val y = (h - bar) * s.value / s.maxValue
    drawRoundRect(Soft.copy(alpha = .55f), Offset(size.width - 3.dp.toPx(), y), androidx.compose.ui.geometry.Size(3.dp.toPx(), bar), androidx.compose.ui.geometry.CornerRadius(1.5f.dp.toPx()))
}

/** O que o servidor contou sobre os avisos deste treino, em frases. Nulo: ninguém novo para avisar. */
private fun notices(r: Reply): String? { val a = r.obj?.optJSONObject("avisos") ?: return null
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

@Composable private fun Count(label: String, v: Int, range: IntRange, text: String, set: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), fontSize = 15.sp)
    Surface({ set(v - 1) }, Modifier.size(42.dp), enabled = v > range.first, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Menos" }, Alignment.Center) { Text("−", fontSize = 20.sp, color = if (v > range.first) Ink else Soft) } }
    Text(text, Modifier.width(92.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    Surface({ set(v + 1) }, Modifier.size(42.dp), enabled = v < range.last, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Mais" }, Alignment.Center) { Text("+", fontSize = 20.sp, color = if (v < range.last) Ink else Soft) } } }

/** Tela inteira para montar ou corrigir um treino: nome, frequência, atletas e exercícios. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun PlanEditor(account: Account, what: Planning, close: () -> Unit) { var leave by remember { mutableStateOf({ close() }) }; Dialog({ leave() }, DialogProperties(usePlatformDefaultWidth = false)) {
    val scope = rememberCoroutineScope(); val old = what.plan
    val own = what.own
    var title by remember { mutableStateOf(old?.title.orEmpty()) }; var times by remember { mutableIntStateOf(old?.times ?: 0) }; var days by remember { mutableIntStateOf(old?.days?.takeIf { it > 0 } ?: 7) }
    val drills = remember { mutableStateListOf<String>().apply { old?.let { addAll(it.known) } } }
    val team = account.members.filter { it.invite == "aceito" }
    val athletes = remember { mutableStateListOf<Long>().apply { old?.let { p -> addAll(p.members.filter { id -> team.any { it.id == id } }) } ?: what.preselect?.let { add(it) } } }
    // Uma área aberta de cada vez, para a lista ficar curta. Todas começam fechadas.
    var group by rememberSaveable { mutableStateOf<Group?>(null) }; var told by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }; var erro by remember { mutableStateOf<String?>(null) }
    val at = rememberLazyListState(what.at); val clock = remember { mutableStateMapOf<String, Int>().apply { old?.let { putAll(it.clock) } } }; var timing by remember { mutableStateOf<Drill?>(null) }; var counting by remember { mutableStateOf<Drill?>(null) }
    // Voltar com mudanças não salvas pergunta antes.
    fun now() = listOf(title, times, days, drills.toList(), athletes.toSet(), clock.toMap())
    val first = remember { now() }; var quit by remember { mutableStateOf(false) }
    val back: () -> Unit = { if (now() != first) quit = true else close() }
    SideEffect { leave = back }
    val whose = what.owner?.let { id -> account.members.firstOrNull { it.id == id }?.name }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(back) { Text("Cancelar", maxLines = 1, softWrap = false) }
                Fit(if (old == null) (if (whose != null) "Criar treino" else if (own) "Criar meu treino" else "Criar treino do time") else "Editar treino", 17f, Modifier.weight(1f).padding(horizontal = 4.dp), Ink, FontWeight.SemiBold, 9f, align = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton({ erro = when { drills.isEmpty() -> "Escolha pelo menos um exercício."; !own && athletes.isEmpty() -> "Escolha quem vai receber o treino."; else -> null }
                    if (erro != null) scope.launch { at.scrollToItem(0) } else { busy = true; scope.launch { val d = if (times == 0) 0 else days
                        val r = if (own) account.saveOwnPlan(old?.id, title.trim().ifBlank { "Meu treino" }, drills.toList(), times, d, clock.filterKeys { it.removeSuffix(":rep") in drills }, what.owner) else account.savePlan(old?.id, title.trim().ifBlank { "Treino do técnico" }, drills.toList(), athletes.toList(), times, d, clock.filterKeys { it.removeSuffix(":rep") in drills })
                        busy = false; if (r.ok) { told = if (own) null else notices(r); if (told == null) close() } else { erro = r.message; at.scrollToItem(0) } } } },
                    enabled = !busy) { Text(if (busy) "Salvando" else "Salvar", maxLines = 1, softWrap = false) }
            }
            LazyColumn(Modifier.weight(1f), at, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                item {
                    OutlinedTextField(title, { title = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Nome do treino") }, placeholder = { Text("Ex.: Treino de segunda") }, singleLine = true,
                        supportingText = if (title.isBlank()) ({ Text(if (own) "Sem nome, fica Meu treino." else "Sem nome, fica Treino do técnico.") }) else if (title.length >= 50) ({ Text("${title.length} de 60 letras") }) else null)
                    erro?.let { Text(it, Modifier.padding(top = 8.dp), color = Miss, fontSize = 14.sp) }
                    Text("Com que frequência", Modifier.padding(top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Sem limite", times == 0) { times = 0 }
                        for ((t, v, d) in listOf(Triple("Todo dia", 1, 1), Triple("A cada 2 dias", 1, 2), Triple("1 por semana", 1, 7), Triple("2 por semana", 2, 7), Triple("3 por semana", 3, 7))) Chip(t, times == v && days == d) { times = v; days = d }
                    }
                    if (times > 0) { Count("Quantas vezes", times, 1..14, n(times, "vez", "vezes")) { times = it }; Count("A cada", days, 1..60, n(days, "dia", "dias")) { days = it } }
                    Text(if (times == 0) (if (own && whose == null) "Você faz quando e quantas vezes quiser." else "O atleta faz quando e quantas vezes quiser.") else "${paceText(times, days)}. Feito o treino, o app só deixa fazer de novo quando o prazo passar.", Modifier.padding(top = 10.dp), color = Soft, fontSize = 13.sp)
                }
                if (own) item { Text(if (whose != null) "Este treino é só de $whose. Para montar um treino do time, volte para Técnico." else "Este treino é só seu: não vai para o técnico nem para outros jogadores.", Modifier.padding(top = 18.dp), color = Soft, fontSize = 13.sp) }
                if (!own) item {
                    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Atletas que recebem", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (team.isNotEmpty()) TextButton({ if (athletes.size == team.size) athletes.clear() else { athletes.clear(); athletes.addAll(team.map { it.id }) } }) { Text(if (athletes.size == team.size) "Nenhum" else "Todos") }
                    }
                    if (team.isEmpty()) Text("Crie atletas em Ajustes, Atletas, para mandar treinos.", color = Soft, fontSize = 14.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in team) Chip(if (m.active) m.name else "${m.name} (inativo)", m.id in athletes) { if (m.id in athletes) athletes.remove(m.id) else athletes.add(m.id) }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Exercícios", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (drills.isEmpty()) "nenhum escolhido" else n(drills.size, "escolhido", "escolhidos"), color = if (drills.isEmpty()) Soft else Ball, fontSize = 13.sp)
                    }
                    Text("Toque numa área para ver os exercícios dela.", Modifier.padding(top = 6.dp, bottom = 6.dp), color = Soft, fontSize = 14.sp)
                }
                for (g in Group.entries) { val inside = Drills.all.filter { it.group == g }; val up = group == g; val picked = inside.count { it.id in drills }
                    item("g${g.name}") { Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(if (up) Raised else Card).clickable(onClickLabel = if (up) "Recolher ${g.title}" else "Abrir ${g.title}") { group = if (up) null else g }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(g.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Text(n(inside.size, "exercício", "exercícios"), color = Soft, fontSize = 13.sp) }
                        if (picked > 0) Text(n(picked, "escolhido", "escolhidos"), Modifier.padding(end = 10.dp), color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Glyph(if (up) Ic.DOWN else Ic.NEXT, Soft, 20) } }
                    if (up) for ((set, l) in inside.groupBy { it.warm?.set.orEmpty() }) { if (set.isNotEmpty()) item("s${g.name}$set") { Text(set, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                items(l, { it.id }) { d -> val on = d.id in drills
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Card).border(if (on) 2.dp else 1.dp, if (on) Ball else Rule, RoundedCornerShape(12.dp))
                        .clickable { if (on) { drills.remove(d.id); clock.remove(d.id); clock.remove("${d.id}:rep") } else if (drills.size < 30) drills.add(d.id) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) Ball else Color.Transparent).border(1.5.dp, if (on) Ball else Soft, CircleShape), Alignment.Center) {
                            if (on) Fit("${drills.indexOf(d.id) + 1}", 12f, color = Color.White, weight = FontWeight.Bold, min = 7f) }
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(d.name, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 19.sp)
                            Text("${d.length}, ${d.level.lowercase()}", color = Soft, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                } } }
                // A lista do que já foi escolhido fica depois das áreas: assim marcar um exercício não empurra os outros debaixo do dedo.
                if (drills.isNotEmpty()) item("escolhidos") { Text("Escolhidos, na ordem do treino", Modifier.padding(top = 22.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (drills.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(horizontal = 12.dp, vertical = 2.dp)) { drills.forEachIndexed { i, id -> val d = Drills.byId(id).at(clock[id]).reps(clock["$id:rep"])
                        if (i > 0) HorizontalDivider(color = Rule)
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", Modifier.width(24.dp), color = Soft, fontSize = 14.sp)
                            Text(d.name, Modifier.weight(1f).padding(end = 8.dp), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (d.timed) Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Raised).clickable(onClickLabel = "Mudar o tempo de ${d.name}") { timing = Drills.byId(id) }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Glyph(Ic.CLOCK, if (d.chosen != null) Ball else Soft, 18); Text(d.span?.let { timeText(d.chosen ?: it) } ?: "Sem tempo", Modifier.padding(start = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (d.chosen != null) Ball else Ink, maxLines = 1) }
                            else if (!d.counted) Text(d.length, color = Soft, fontSize = 13.sp)
                            if (d.counted) Row(Modifier.padding(start = 6.dp).clip(RoundedCornerShape(10.dp)).background(Raised).clickable(onClickLabel = "Mudar as repetições de ${d.name}") { counting = Drills.byId(id) }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${d.baseReps}×", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (d.chosenReps != null) Ball else Ink, maxLines = 1) }
                            IconBtn(Ic.CLOSE, "Tirar ${d.name}", box = 34, color = Soft, fill = Color.Transparent) { drills.remove(id); clock.remove(id); clock.remove("$id:rep") } } } } }
            }
        }
    }
    if (quit) AlertDialog({ quit = false }, { TextButton({ quit = false; close() }) { Text("Sair sem salvar", color = Miss) } }, dismissButton = { TextButton({ quit = false }) { Text("Continuar") } }, title = { Text("Sair sem salvar?") }, text = { Text("O que você mudou neste treino se perde.") })
    told?.let { AlertDialog({ told = null; close() }, { TextButton({ told = null; close() }) { Text("Entendi") } }, title = { Text("Treino salvo") }, text = { Text(it, fontSize = 15.sp, lineHeight = 21.sp) }) }
    timing?.let { d -> TimeDialog(d, clock[d.id], { timing = null }) { v -> if (v == null) clock.remove(d.id) else clock[d.id] = v; timing = null } }
    counting?.let { d -> RepsDialog(d, clock["${d.id}:rep"], { counting = null }) { v -> if (v == null) clock.remove("${d.id}:rep") else clock["${d.id}:rep"] = v; counting = null } }
} }

/** Quantas repetições o atleta faz neste exercício, só neste treino. [now] nulo: as normais. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun RepsDialog(d: Drill, now: Int?, close: () -> Unit, set: (Int?) -> Unit) { val base = d.baseReps ?: 10; var v by remember { mutableIntStateOf(now ?: base) }; val top = if (d.warm != null) 100 else 200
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
@Composable private fun TimeDialog(d: Drill, now: Int?, close: () -> Unit, set: (Int?) -> Unit) { var v by remember { mutableStateOf(now ?: d.span) }; val top = 1800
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
