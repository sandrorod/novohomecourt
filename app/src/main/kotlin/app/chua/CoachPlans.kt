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

/**
 * Na tela de treinar: os treinos que o técnico mandou, fechados; tocar abre os exercícios.
 * Fora do prazo que o técnico definiu, o treino diz quando libera. [create] só para o técnico: montar um treino.
 */
@Composable fun CoachPlansCard(account: Account, store: Store, player: Player, open: (Drill, CoachPlan) -> Unit, create: (() -> Unit)?, modifier: Modifier = Modifier) {
    val list = account.plansFor(player)
    if (list.isEmpty() && create == null) return
    var shown by rememberSaveable { mutableStateOf<Long?>(null) }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Rule, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (create != null) "Treinos do time" else "Treinos do técnico", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (create != null && list.isEmpty()) Text(if (player == NOBODY) "Escolha um atleta para ver os treinos dele." else "Nenhum treino para ${player.name}.", color = Soft, fontSize = 13.sp)
            }
            if (create != null) AddIcon("Criar treino", create)
        }
        for (plan in list) { val t = remember(store.version, plan, player.id) { account.turn(plan, player) }; val all = plan.known; val on = shown == plan.id; val wait = t.next != null && t.round == null
            HorizontalDivider(Modifier.padding(top = 6.dp), color = Rule)
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Fechar ${plan.title}" else "Abrir ${plan.title}") { shown = if (on) null else plan.id }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Check(wait || all.isNotEmpty() && t.done.containsAll(all))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(plan.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (wait) "Feito. Libera de novo ${t.next!!.near()}" else if (t.round != null) "${all.count { it in t.done }} de ${all.size} feitos" + (t.next?.let { ", termine antes de abrir outro" } ?: "") else if (t.done.isNotEmpty()) "Feito hoje" else n(all.size, "exercício", "exercícios") + " · " + paceText(plan.times, plan.days),
                        color = if (wait) Ball else Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Glyph(if (on) Ic.DOWN else Ic.NEXT, Soft, 20)
            }
            if (on) Column(Modifier.padding(bottom = 8.dp)) {
                Text(listOfNotNull(plan.team, paceText(plan.times, plan.days), if (t.times > 0) "feito ${n(t.times, "vez", "vezes")}" else null).joinToString(" · "), Modifier.padding(bottom = 4.dp), color = Soft, fontSize = 13.sp)
                for (id in all) { val d = Drills.byId(id); val free = t.free(id)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Raised).clickable(onClickLabel = "Abrir ${d.name}") { open(d, plan) }.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Check(id in t.done)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(d.name, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (free) Ink else Soft)
                            Text("${d.group.title} · ${d.length}", color = Soft, fontSize = 12.sp, maxLines = 1)
                        }
                        if (free) Glyph(Ic.NEXT, Soft, 18)
                    }
                }
            }
        }
    }
}

/** O que o editor abre: um treino novo ([plan] nulo) ou um que já existe, já no ponto que se quer mudar. */
data class Planning(val plan: CoachPlan? = null, val preselect: Long? = null, /** 0 = nome e frequência, 1 = atletas, 2 = exercícios. */ val at: Int = 0)

/** Ajustes > Treinos do time: cada treino fechado; tocar mostra exercícios, atletas e o que cada um já fez. */
@Composable fun PlansSection(account: Account, store: Store, edit: (Planning) -> Unit) {
    val scope = rememberCoroutineScope(); var apagar by remember { mutableStateOf<CoachPlan?>(null) }; var erro by remember { mutableStateOf<String?>(null) }; var shown by rememberSaveable { mutableStateOf<Long?>(null) }
    erro?.let { Text(it, Modifier.padding(bottom = 10.dp), color = Miss, fontSize = 14.sp) }
    if (account.plans.isEmpty()) Text("Nenhum treino ainda. Toque em + para montar o primeiro.", color = Soft)
    for (plan in account.plans) key(plan.id) { val on = shown == plan.id; val all = plan.known
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Rule, RoundedCornerShape(16.dp))) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Fechar ${plan.title}" else "Abrir ${plan.title}") { shown = if (on) null else plan.id }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(plan.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (plan.active) Ink else Soft)
                    Text((if (plan.active) "" else "Desativado · ") + "${n(all.size, "exercício", "exercícios")} · ${n(plan.members.size, "atleta", "atletas")}", color = Soft, fontSize = 13.sp, maxLines = 1)
                }
                Glyph(if (on) Ic.DOWN else Ic.NEXT, Soft, 20)
            }
            if (on) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Frequência", color = Soft, fontSize = 13.sp); Text(paceText(plan.times, plan.days), fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                    IconBtn(Ic.EDIT, "Editar ${plan.title}") { edit(Planning(plan)) }; Spacer(Modifier.width(8.dp))
                    IconBtn(Ic.POWER, if (plan.active) "Desativar ${plan.title}" else "Ativar ${plan.title}", color = if (plan.active) Make else Soft) { scope.launch { val r = account.setPlanActive(plan, !plan.active); erro = if (r.ok) null else r.message } }; Spacer(Modifier.width(8.dp))
                    IconBtn(Ic.TRASH, "Apagar ${plan.title}", color = Miss) { apagar = plan }
                }
                if (!plan.active) Text("Os atletas não veem este treino enquanto ele estiver desativado.", Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.sp)
                Sub("Exercícios", "Adicionar exercícios") { edit(Planning(plan, at = 2)) }
                all.forEachIndexed { i, id -> val d = Drills.byId(id); Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { Text("${i + 1}", Modifier.width(24.dp), color = Soft, fontSize = 15.sp); Text(d.name, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(d.length, color = Soft, fontSize = 13.sp) } }
                Sub("Atletas", "Adicionar atletas") { edit(Planning(plan, at = 1)) }
                for (mid in plan.members) { val m = account.members.firstOrNull { it.id == mid }; val p = account.playerOf(mid); val r = remember(store.version, p?.id) { p?.let { store.rounds(it.id, plan.id) }.orEmpty() }
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { Text(m?.name ?: p?.name ?: "Atleta removido", Modifier.weight(1f).padding(end = 8.dp), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (m?.active == false) Soft else Ink)
                        Text(if (r.isEmpty()) "Ainda não fez" else "${n(r.size, "vez", "vezes")}, última ${r[0].day.near()}", color = Soft, fontSize = 13.sp) } }
            }
        }
    }
    apagar?.let { plan -> AlertDialog({ apagar = null }, { TextButton({ apagar = null; scope.launch { val r = account.deletePlan(plan); erro = if (r.ok) null else r.message } }) { Text("Apagar", color = Miss) } }, dismissButton = { TextButton({ apagar = null }) { Text("Cancelar") } },
        title = { Text("Apagar “${plan.title}”?") }, text = { Text("O treino some da lista dos atletas. O que eles já fizeram continua no histórico.") }) }
}
@Composable private fun Sub(title: String, label: String, add: () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp); IconBtn(Ic.PLUS, label, box = 36, click = add) }

@Composable private fun Count(label: String, v: Int, range: IntRange, text: String, set: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), fontSize = 15.sp)
    Surface({ set(v - 1) }, Modifier.size(42.dp), enabled = v > range.first, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Menos" }, Alignment.Center) { Text("−", fontSize = 20.sp, color = if (v > range.first) Ink else Soft) } }
    Text(text, Modifier.width(92.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    Surface({ set(v + 1) }, Modifier.size(42.dp), enabled = v < range.last, shape = RoundedCornerShape(12.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Mais" }, Alignment.Center) { Text("+", fontSize = 20.sp, color = if (v < range.last) Ink else Soft) } } }

/** Tela inteira para montar ou corrigir um treino: nome, frequência, atletas e exercícios. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun PlanEditor(account: Account, what: Planning, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    val scope = rememberCoroutineScope(); val old = what.plan
    var title by remember { mutableStateOf(old?.title.orEmpty()) }; var times by remember { mutableIntStateOf(old?.times ?: 0) }; var days by remember { mutableIntStateOf(old?.days?.takeIf { it > 0 } ?: 7) }
    val drills = remember { mutableStateListOf<String>().apply { old?.let { addAll(it.known) } } }
    val team = account.members.filter { it.invite == "aceito" }
    val athletes = remember { mutableStateListOf<Long>().apply { old?.let { p -> addAll(p.members.filter { id -> team.any { it.id == id } }) } ?: what.preselect?.let { add(it) } } }
    var group by remember { mutableStateOf<Group?>(null) }
    var busy by remember { mutableStateOf(false) }; var erro by remember { mutableStateOf<String?>(null) }
    val at = rememberLazyListState(what.at)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(close) { Text("Cancelar") }; Spacer(Modifier.weight(1f))
                Text(if (old == null) "Criar treino" else "Editar treino", fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Spacer(Modifier.weight(1f))
                TextButton({ busy = true; erro = null; scope.launch { val r = account.savePlan(old?.id, title.trim().ifBlank { "Treino do técnico" }, drills.toList(), athletes.toList(), times, if (times == 0) 0 else days); busy = false; if (r.ok) close() else { erro = r.message; at.scrollToItem(0) } } },
                    enabled = !busy && drills.isNotEmpty() && athletes.isNotEmpty()) { Text(if (busy) "Salvando" else "Salvar") }
            }
            LazyColumn(Modifier.weight(1f), at, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                item {
                    OutlinedTextField(title, { title = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Nome do treino") }, placeholder = { Text("Ex.: Treino de segunda") }, singleLine = true)
                    erro?.let { Text(it, Modifier.padding(top = 8.dp), color = Miss, fontSize = 14.sp) }
                    Text("Com que frequência", Modifier.padding(top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Sem limite", times == 0) { times = 0 }
                        for ((t, v, d) in listOf(Triple("Todo dia", 1, 1), Triple("A cada 2 dias", 1, 2), Triple("1 por semana", 1, 7), Triple("2 por semana", 2, 7), Triple("3 por semana", 3, 7))) Chip(t, times == v && days == d) { times = v; days = d }
                    }
                    if (times > 0) { Count("Quantas vezes", times, 1..14, n(times, "vez", "vezes")) { times = it }; Count("A cada", days, 1..60, n(days, "dia", "dias")) { days = it } }
                    Text(if (times == 0) "O atleta faz quando e quantas vezes quiser." else "${paceText(times, days)}. Feito o treino, o app só deixa fazer de novo quando o prazo passar.", Modifier.padding(top = 10.dp), color = Soft, fontSize = 13.sp)
                }
                item {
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
                    if (drills.isNotEmpty()) Text(drills.mapIndexed { i, id -> "${i + 1}. ${Drills.byId(id).name}" }.joinToString("   "), color = Soft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                        Chip("Todos", group == null) { group = null }; for (g in Group.entries) Chip(g.title, group == g) { group = g }
                    }
                }
                items(Drills.all.filter { group == null || it.group == group }, { it.id }) { d -> val on = d.id in drills
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Card).border(if (on) 2.dp else 1.dp, if (on) Ball else Rule, RoundedCornerShape(12.dp))
                        .clickable { if (on) drills.remove(d.id) else if (drills.size < 30) drills.add(d.id) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) Ball else Color.Transparent).border(1.5.dp, if (on) Ball else Soft, CircleShape), Alignment.Center) {
                            if (on) Text("${drills.indexOf(d.id) + 1}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(d.name, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${d.group.title} · ${d.length} · ${d.level}", color = Soft, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
