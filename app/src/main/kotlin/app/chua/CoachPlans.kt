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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val diaMes = DateTimeFormatter.ofPattern("dd/MM")
private fun quando(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(diaMes)

/** Bolinha de feito / a fazer. */
@Composable private fun Check(on: Boolean, size: Int = 22) = Canvas(Modifier.size(size.dp)) {
    if (on) { drawCircle(Make); val w = 2.2.dp.toPx()
        drawLine(Color.White, Offset(this.size.width * .28f, this.size.height * .52f), Offset(this.size.width * .44f, this.size.height * .68f), w, StrokeCap.Round)
        drawLine(Color.White, Offset(this.size.width * .44f, this.size.height * .68f), Offset(this.size.width * .73f, this.size.height * .35f), w, StrokeCap.Round) }
    else drawCircle(Soft, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()), radius = this.size.minDimension / 2 - 1.dp.toPx())
}

/**
 * Na tela de treinar: os treinos que o técnico mandou para o jogador escolhido.
 * Tocar num exercício abre o exercício; o que já foi feito depois de o treino chegar ganha o visto.
 * [create] só para o técnico: abre a tela de montar um treino.
 */
@Composable fun CoachPlansCard(account: Account, player: Player, open: (Drill) -> Unit, create: (() -> Unit)?, modifier: Modifier = Modifier) {
    val list = account.plansFor(player)
    if (list.isEmpty() && create == null) return
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Rule, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (create != null) "Treinos do time" else "Treino do técnico", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (create != null && list.isEmpty()) Text((if (player == NOBODY) "Escolha um atleta para ver os treinos dele, ou monte um" else "Nenhum treino para ${player.name}. Monte um") + " e escolha quem recebe.", color = Soft, fontSize = 13.sp)
            }
            if (create != null) AddIcon("Criar treino", create)
        }
        for (plan in list) {
            val feitos = account.done(plan, player)
            Column(Modifier.padding(top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(plan.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${feitos.size} de ${plan.drills.size}", color = if (feitos.size == plan.drills.size) Make else Soft, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                Text(listOfNotNull(plan.team, "desde ${quando(plan.created)}").joinToString(" · "), color = Soft, fontSize = 12.sp)
                for (id in plan.drills) { val d = Drills.byIdOrNull(id) ?: continue
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Raised).clickable(onClickLabel = "Abrir ${d.name}") { open(d) }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Check(id in feitos)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(d.name, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${d.group.title} · ${d.length}", color = Soft, fontSize = 12.sp, maxLines = 1)
                        }
                        Text("›", color = Soft, fontSize = 20.sp)
                    }
                }
            }
        }
    }
}

/** Ajustes > Treinos (técnico): todos os treinos do time, quem recebeu e quanto cada um já fez. */
@Composable fun PlansSection(account: Account, create: () -> Unit) {
    val scope = rememberCoroutineScope(); var apagar by remember { mutableStateOf<Long?>(null) }; var erro by remember { mutableStateOf<String?>(null) }
    Section("Treinos do time", { AddIcon("Criar treino", create) }) {
        Text("Monte um treino com os exercícios que quiser e escolha os atletas. Ele aparece na tela de treinar de cada um, no celular do atleta e no seu.", color = Soft, fontSize = 13.sp)
        if (account.plans.isEmpty()) Text("Nenhum treino criado ainda.", Modifier.padding(top = 10.dp), color = Soft)
        erro?.let { Text(it, Modifier.padding(top = 6.dp), color = Miss, fontSize = 13.sp) }
    }
    for (plan in account.plans) Section(plan.title, {
        TextButton({ if (apagar == plan.id) scope.launch { val r = account.deletePlan(plan); erro = if (r.ok) null else r.message; apagar = null } else apagar = plan.id }) {
            Text(if (apagar == plan.id) "Confirmar" else "Apagar", color = if (apagar == plan.id) Miss else Soft) } }) {
        Text("Criado em ${quando(plan.created)} · ${plan.drills.mapNotNull { Drills.byIdOrNull(it)?.name }.joinToString(", ")}", color = Soft, fontSize = 13.sp)
        for (mid in plan.members) { val m = account.members.firstOrNull { it.id == mid }; val p = account.playerOf(mid)
            val feitos = p?.let { account.done(plan, it).size } ?: 0
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Check(feitos == plan.drills.size, 18)
                Text(m?.name ?: p?.name ?: "Atleta removido", Modifier.weight(1f).padding(start = 8.dp), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (m?.active == false) Soft else Ink)
                Text("$feitos de ${plan.drills.size}", color = Soft, fontSize = 13.sp)
            }
        }
    }
}

/** Tela inteira para o técnico montar um treino: nome, exercícios e atletas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun PlanEditor(account: Account, preselect: Long?, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    val drills = remember { mutableStateListOf<String>() }
    val athletes = remember { mutableStateListOf<Long>().apply { preselect?.let { add(it) } } }
    var group by remember { mutableStateOf<Group?>(null) }
    var busy by remember { mutableStateOf(false) }; var erro by remember { mutableStateOf<String?>(null) }
    val team = account.members.filter { it.invite == "aceito" }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(close) { Text("Cancelar") }; Spacer(Modifier.weight(1f))
                Text("Criar treino", fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Spacer(Modifier.weight(1f))
                TextButton({ busy = true; erro = null; scope.launch { val r = account.createPlan(title.trim().ifBlank { "Treino do técnico" }, drills.toList(), athletes.toList()); busy = false; if (r.ok) close() else erro = r.message } },
                    enabled = !busy && drills.isNotEmpty() && athletes.isNotEmpty()) { Text(if (busy) "Enviando" else "Enviar") }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                item {
                    OutlinedTextField(title, { title = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Nome do treino") }, placeholder = { Text("Ex.: Treino de segunda") }, singleLine = true)
                    erro?.let { Text(it, Modifier.padding(top = 8.dp), color = Miss, fontSize = 14.sp) }
                    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Atletas que recebem", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (team.isNotEmpty()) TextButton({ if (athletes.size == team.size) athletes.clear() else { athletes.clear(); athletes.addAll(team.map { it.id }) } }) { Text(if (athletes.size == team.size) "Nenhum" else "Todos") }
                    }
                    if (team.isEmpty()) Text("Crie atletas em Ajustes > Jogadores para mandar treinos.", color = Soft, fontSize = 14.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in team) Chip(if (m.active) m.name else "${m.name} (inativo)", m.id in athletes) { if (m.id in athletes) athletes.remove(m.id) else athletes.add(m.id) }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Exercícios", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (drills.isEmpty()) "nenhum escolhido" else "${drills.size} escolhido${if (drills.size > 1) "s" else ""}", color = if (drills.isEmpty()) Soft else Ball, fontSize = 13.sp)
                    }
                    if (drills.isNotEmpty()) Text(drills.mapIndexed { i, id -> "${i + 1}. ${Drills.byId(id).name}" }.joinToString("   "), color = Soft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                        Chip("Todos", group == null) { group = null }; for (g in Group.entries) Chip(g.title, group == g) { group = g }
                    }
                }
                items(Drills.all.filter { group == null || it.group == group }, { it.id }) { d -> val on = d.id in drills
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Card).border(if (on) 2.dp else 1.dp, if (on) Ball else Rule, RoundedCornerShape(12.dp))
                        .clickable { if (on) drills.remove(d.id) else drills.add(d.id) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) Ball else Color.Transparent).border(1.5.dp, if (on) Ball else Soft, CircleShape), Alignment.Center) {
                            if (on) Text("${drills.indexOf(d.id) + 1}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(d.name, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${d.group.title} · ${d.length} · ${listOf("Fácil", "Médio", "Difícil")[d.hard - 1]}", color = Soft, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
