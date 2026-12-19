package app.chua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun meters(cm: Int) = "%d,%02d m".format(cm / 100, cm % 100)
private val dia = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(dia)

/** Uma linha de jogador: nome e altura, selo, boneco e lápis na mesma linha. */
@Composable private fun PlayerRow(p: Player, on: Boolean, note: String?, modifier: Modifier = Modifier, pick: () -> Unit, dress: () -> Unit, edit: () -> Unit) =
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(Card).border(if (on) 2.dp else 1.dp, if (on) Ball else Rule, RoundedCornerShape(14.dp))
        .clickable(onClickLabel = "Escolher ${p.name}", onClick = pick).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(p.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (p.active) Ink else Soft)
        Text("  ${meters(p.heightCm)}", color = Soft, fontSize = 13.sp, maxLines = 1)
        Spacer(Modifier.weight(.01f))
        val tag = note ?: if (on) "Treinando" else null
        if (tag != null) Text(tag, Modifier.padding(end = 6.dp).background((if (on) Ball else Soft).copy(alpha = .16f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp), color = if (on) Ball else Soft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Avatar(p.look, Modifier.size(38.dp), label = "Personagem de ${p.name}", click = dress)
        Spacer(Modifier.width(6.dp))
        EditIcon("Editar ${p.name}", Modifier.size(38.dp), click = edit)
    }

/** Aba Jogadores dos Ajustes. No plano de time, ativos e inativos, com arrastar para trocar. */
@Composable fun PlayersSection(store: Store, account: Account, dress: (Player) -> Unit, edit: (Player) -> Unit) {
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var member by remember { mutableStateOf<Pair<Player, Member>?>(null) }
    if (!account.admin) {
        Section("Jogadores", { if (store.seatsLeft() > 0) AddIcon("Adicionar jogador") { edit(Player(0, "", 170)) } }) {
            store.seatsNote()?.let { Text(it, color = Soft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp)) }
            for (p in store.players()) PlayerRow(p, p.id == store.player.id, null, pick = { store.select(p) }, dress = { dress(p) }, edit = { edit(p) })
            Text("Toque para escolher quem treina. O boneco muda o visual; o lápis, nome e altura.", color = Soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    } else {
        val plan = store.plan; val players = store.players()
        val withMember = players.mapNotNull { p -> account.memberOf(p)?.let { p to it } }
        val on = withMember.filter { it.first.active }; val off = withMember.filter { !it.first.active }
        val counted = on.count { !it.second.paysOwn }
        var split by remember { mutableFloatStateOf(Float.MAX_VALUE) }
        val left = maxOf(0, plan.seats - counted)
        Section("Atletas ativos", { if (left > 0) AddIcon("Adicionar atleta") { adding = true } }) {
            Text(if (left > 0) "$counted de ${plan.seats} vagas usadas. Ainda cabem $left." else "Todas as ${plan.seats} vagas estão em uso. Arraste um atleta para Inativos para liberar vaga.", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            if (on.isEmpty()) Text("Nenhum atleta ativo. Toque em + para criar.", color = Soft, fontSize = 13.sp)
            for ((p, m) in on) Draggable(p, m, split, store, { scope.launch { val r = account.setMemberActive(m, false); if (!r.ok) msg = r.message } }, dress = { dress(p) }) { member = p to m }
        }
        Column(Modifier.onGloballyPositioned { split = it.boundsInRoot().top }) {
            Section("Inativos") {
                Text("Aparecem aqui, mas não lançam treinos. Segure e arraste para Ativos (precisa de vaga).", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                if (off.isEmpty()) Text("Nenhum.", color = Soft, fontSize = 13.sp)
                for ((p, m) in off) Draggable(p, m, split, store, { scope.launch { val r = account.setMemberActive(m, true); if (!r.ok) msg = r.message } }, dress = { dress(p) }) { member = p to m }
            }
        }
        val pend = account.members.filter { it.invite == "pendente" }
        if (pend.isNotEmpty()) Section("Convites enviados") { for (m in pend) Text("${m.email ?: m.name}: aguardando aceitar", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp)) }
    }
    if (adding) AddMemberDialog(account, { adding = false }) { msg = it }
    member?.let { (p, m) -> MemberDialog(p, m, account, { member = null }) { msg = it } }
    msg?.let { AlertDialog({ msg = null }, { TextButton({ msg = null }) { Text("Ok") } }, text = { Text(it) }) }
}

/** Linha que se arrasta entre Ativos e Inativos: soltar do outro lado da divisa troca o estado. */
@Composable private fun Draggable(p: Player, m: Member, split: Float, store: Store, move: () -> Unit, dress: () -> Unit, edit: () -> Unit) {
    var dy by remember(p.id, p.active) { mutableFloatStateOf(0f) }; var top by remember { mutableFloatStateOf(0f) }; var h by remember { mutableFloatStateOf(0f) }
    PlayerRow(p, p.id == store.player.id && p.active, when { m.paysOwn -> "Paga o próprio"; !p.active -> "Inativo"; else -> null },
        Modifier.onGloballyPositioned { val b = it.boundsInRoot(); top = b.top - dy; h = b.height }.zIndex(if (dy != 0f) 1f else 0f).graphicsLayer { translationY = dy; shadowElevation = if (dy != 0f) 12f else 0f }
            .pointerInput(p.id, p.active, split) { detectDragGesturesAfterLongPress(onDragEnd = {  val mid = top + dy + h / 2; if (p.active && mid > split || !p.active && mid < split) move(); dy = 0f }, onDragCancel = { dy = 0f }) { ch, d -> ch.consume(); dy += d.y } },
        pick = { if (p.active) store.select(p) }, dress = dress, edit = edit)
}

@Composable private fun AddMemberDialog(account: Account, close: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var invite by remember { mutableStateOf(false) }; var name by remember { mutableStateOf("") }; var h by remember { mutableStateOf("170") }
    var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    val cm = h.toIntOrNull()
    val ok = if (invite) email.contains("@") else name.isNotBlank() && cm != null && cm in 80..250 && (email.isBlank() || (email.contains("@") && pass.length >= 6))
    AlertDialog(close, { TextButton({ busy = true; scope.launch {
        val r = if (invite) account.invite(email.trim()) else account.addMember(name.trim(), cm!!, email.trim().ifBlank { null }, pass)
        busy = false; if (r.ok) { close(); say(if (invite) "Convite enviado. Quando o atleta aceitar, ele aparece em Ativos." else if (email.isNotBlank()) "Atleta criado. Ele entra no celular dele com ${email.trim()} e a senha que você escolheu." else "Atleta criado.") } else err = r.message } }, enabled = ok && !busy) { Text(if (invite) "Convidar" else "Criar") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Novo atleta") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Criar atleta", !invite) { invite = false }; Chip("Já tem conta", invite) { invite = true } }
            if (invite) { OutlinedTextField(email, { email = it.take(80) }, label = { Text("E-mail da conta do atleta") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                Text("Ele recebe um pedido na conta dele e entra no time quando aceitar.", color = Soft, fontSize = 13.sp) }
            else {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Nome") }, singleLine = true)
                OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, label = { Text("Altura em cm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(email, { email = it.take(80) }, label = { Text("E-mail (opcional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                if (email.isNotBlank()) OutlinedTextField(pass, { pass = it.take(64) }, label = { Text("Senha para o atleta") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), supportingText = { Text("Pelo menos 6 caracteres") })
                Text("Com e-mail e senha, o atleta treina no próprio celular e o treino aparece aqui assim que termina.", color = Soft, fontSize = 13.sp)
            }
            err?.let { Text(it, color = Ball, fontSize = 13.sp) }
        } })
}

@Composable private fun MemberDialog(p: Player, m: Member, account: Account, close: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(p.name) }; var h by remember { mutableStateOf("${p.heightCm}") }; var sure by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    val cm = h.toIntOrNull()
    AlertDialog(close, { TextButton({ scope.launch { val r = account.editMember(m.id, name.trim(), cm!!, null); if (r.ok) close() else err = r.message } }, enabled = name.isNotBlank() && cm != null && cm in 80..250) { Text("Salvar") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Editar atleta") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(24) }, label = { Text("Nome") }, singleLine = true)
            OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, label = { Text("Altura em cm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            m.email?.let { Text("Conta: $it", color = Soft, fontSize = 13.sp) }
            Toggle("Ativo", p.active, { v -> scope.launch { val r = account.setMemberActive(m, v); if (r.ok) close() else err = r.message } }, "Inativo aparece na lista, mas não lança treinos")
            TextButton({ if (!sure) sure = true else scope.launch { val r = account.removeMember(m); if (r.ok) { close(); say("${p.name} saiu do time. Os treinos dele continuam guardados.") } else err = r.message } }) { Text(if (sure) "Toque de novo para excluir" else "Excluir do time", color = Ball) }
            err?.let { Text(it, color = Ball, fontSize = 13.sp) }
        } })
}

/** Aba Conta dos Ajustes: entrar, criar conta, plano, convites e sair. */
@Composable fun AccountSection(store: Store, account: Account) {
    val scope = rememberCoroutineScope()
    if (!account.enabled) { Section("Conta") { Text("A conta online ainda não está ligada nesta versão do app. Tudo continua funcionando e salvo neste celular.", color = Soft) }; return }
    if (!account.signedIn) {
        var create by remember { mutableStateOf(false) }; var email by remember { mutableStateOf(account.email.orEmpty()) }; var pass by remember { mutableStateOf("") }
        var name by remember { mutableStateOf(store.player.name) }; var h by remember { mutableStateOf("${store.player.heightCm}") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
        Section(if (create) "Criar conta" else "Entrar") {
            Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(8.dp)) { Chip("Entrar", !create) { create = false }; Chip("Criar conta", create) { create = true } }
            OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            OutlinedTextField(pass, { pass = it.take(64) }, Modifier.fillMaxWidth(), label = { Text("Senha") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), supportingText = { if (create) Text("Pelo menos 6 caracteres") })
            if (create) { OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(), label = { Text("Seu nome") }, singleLine = true)
                OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), label = { Text("Altura em cm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
            err?.let { Text(it, color = Ball, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
            BigButton(if (busy) "Aguarde…" else if (create) "Criar conta" else "Entrar", Modifier.fillMaxWidth().padding(top = 10.dp)) {
                if (busy) return@BigButton
                busy = true; err = null
                scope.launch { val r = if (create) account.signUp(email.trim(), pass, name.trim(), h.toIntOrNull() ?: 170) else account.signIn(email.trim(), pass); busy = false; if (!r.ok) err = r.message }
            }
            Text("Use o mesmo e-mail da compra na Kiwify: o plano entra sozinho. A conta fica aberta em um celular por vez; ao entrar em outro, os treinos da conta vêm junto.", color = Soft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
        return
    }
    val plan = store.plan
    Section("Sua conta") {
        Text(account.email.orEmpty(), fontWeight = FontWeight.SemiBold)
        Text(plan.name, color = Ball, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        when {
            plan.tierAt() == Tier.FREE -> Text("Plano grátis: um teste de arremessos e um exercício de cada série por semana. Assine para treinar à vontade; o histórico fica guardado.", color = Soft, fontSize = 13.sp)
            plan.late() -> Text("Venceu em ${day(plan.until)}. Ainda vale até ${day(plan.graceUntil)}; renove para não voltar ao plano grátis.", color = Ball, fontSize = 13.sp)
            plan.until > 0 -> Text("Renova ou vence em ${day(plan.until)}.", color = Soft, fontSize = 13.sp)
        }
        if (plan.tierAt() == Tier.TEAM) Text("Time${account.teamName?.let { ": $it" }.orEmpty()} · ${plan.seats} vagas", color = Soft, fontSize = 13.sp)
        TextButton({ scope.launch { account.signOut() } }) { Text("Sair deste celular") }
    }
    PaymentsSection(if (account.admin) "Pagamentos do time" else "Seus pagamentos", account.payments, true)
    if (account.teamPayments.isNotEmpty()) PaymentsSection("Plano do time", account.teamPayments, false)
    if (account.invites.isNotEmpty()) Section("Convites de time") {
        for (i in account.invites) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${i.team} quer você no time", Modifier.weight(1f), fontSize = 14.sp)
            TextButton({ scope.launch { account.answer(i, false) } }) { Text("Recusar") }
            TextButton({ scope.launch { account.answer(i, true) } }) { Text("Aceitar", color = Ball) }
        }
    }
}

private fun reais(c: Int) = (if (c < 0) "-" else "") + "R$ %d,%02d".format(kotlin.math.abs(c) / 100, kotlin.math.abs(c) % 100)

/** Histórico de pagamentos: data, plano, situação e, para quem pagou, o valor. */
@Composable private fun PaymentsSection(title: String, list: List<Payment>, mine: Boolean) = Section(title) {
    if (list.isEmpty()) Text(if (mine) "Nenhum pagamento ainda. As compras pela Kiwify aparecem aqui assim que são aprovadas." else "", color = Soft, fontSize = 13.sp)
    for (p in list.take(24)) Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.plan + if (p.seats > 1) " · ${p.seats} vagas" else "", fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(day(p.at), p.status, p.team).joinToString(" · "), color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        p.cents?.let { Text(reais(it), color = if (it < 0) Miss else Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
    }
}
