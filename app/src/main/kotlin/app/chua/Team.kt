package app.chua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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

/** "#9 - Rui Silva". */
val Player.tag: String get() = "#${look.number} - $name"

/** Uma linha de jogador: número e nome, selo, boneco e lápis na mesma linha. [grip] põe a alça de arrastar. */
@Composable private fun PlayerRow(p: Player, on: Boolean, note: String?, modifier: Modifier = Modifier, grip: Modifier? = null, pick: () -> Unit, dress: () -> Unit, edit: () -> Unit) =
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(Ground).border(if (on) 2.dp else 1.dp, if (on) Ball else Rule, RoundedCornerShape(14.dp))
        .clickable(onClickLabel = if (on) "Tirar a escolha de ${p.name}" else "Escolher ${p.name}", onClick = pick).padding(start = if (grip != null) 2.dp else 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (grip != null) Box(grip.size(36.dp, 40.dp), Alignment.Center) { Glyph(Ic.GRIP, Soft, 22) }
        Text(p.tag, Modifier.weight(1f).padding(end = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (p.active) Ink else Soft)
        val tag = note ?: if (on) "Treinando" else null
        if (tag != null) Text(tag, Modifier.padding(end = 8.dp).background((if (on) Ball else Soft).copy(alpha = .16f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp), color = if (on) Ball else Soft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Avatar(p.look, Modifier.size(38.dp), label = "Personagem de ${p.name}", click = dress)
        Spacer(Modifier.width(6.dp))
        IconBtn(Ic.EDIT, "Editar ${p.name}", box = 38, click = edit)
    }

/** A rolagem da página, para a lista andar quando se arrasta um atleta até a borda da tela. */
val LocalScroll = compositionLocalOf<androidx.compose.foundation.ScrollState?> { null }

/** Ajustes > Atletas. No plano de time, ativos e inativos na mesma lista: arraste pela alça para trocar. */
@Composable fun PlayersSection(store: Store, account: Account, adding: Boolean, added: () -> Unit, dress: (Player) -> Unit, edit: (Player) -> Unit) {
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var member by remember { mutableStateOf<Pair<Player, Member>?>(null) }
    if (!account.admin) {
        for (p in store.players()) PlayerRow(p, p.id == store.player.id, null, pick = { store.select(p) }, dress = { dress(p) }, edit = { edit(p) })
        store.seatsNote()?.let { Text(it, color = Soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
    } else {
        val plan = store.plan; val players = store.players()
        val withMember = players.mapNotNull { p -> account.memberOf(p)?.let { p to it } }
        val on = withMember.filter { it.first.active }; val off = withMember.filter { !it.first.active }
        val counted = on.count { !it.second.paysOwn }
        val split = remember { mutableFloatStateOf(Float.MAX_VALUE) }
        // Quem foi solto do outro lado muda de lista na hora; o servidor confirma em seguida.
        fun move(p: Player, m: Member) { val to = !p.active; if (to && !m.paysOwn && counted >= plan.seats) { msg = "As ${plan.seats} vagas estão em uso. Arraste outro atleta para Inativos antes."; return }
            store.setActive(p, to); scope.launch { val r = account.setMemberActive(m, to); if (!r.ok) { store.setActive(p, !to); msg = r.message } } }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Rule, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 12.dp)) {
            Band("Ativos", "$counted de ${plan.seats} vagas")
            if (on.isEmpty()) Text("Nenhum atleta ativo.", Modifier.padding(vertical = 10.dp), color = Soft, fontSize = 14.sp)
            for ((p, m) in on) key(p.id) { Draggable(p, m, split, store, { move(p, m) }, dress = { dress(p) }) { member = p to m } }
            Box(Modifier.padding(top = 14.dp).onGloballyPositioned { split.floatValue = it.positionInRoot().y }) { Band("Inativos", "não treinam") }
            if (off.isEmpty()) Text("Arraste um atleta para cá para liberar a vaga.", Modifier.padding(vertical = 10.dp), color = Soft, fontSize = 14.sp)
            for ((p, m) in off) key(p.id) { Draggable(p, m, split, store, { move(p, m) }, dress = { dress(p) }) { member = p to m } }
        }
        val sent = account.members.filter { it.invite == "pendente" || it.invite == "recusado" }
        if (sent.isNotEmpty()) Spacer(Modifier.height(12.dp))
        if (sent.isNotEmpty()) Section("Convites") { for (m in sent) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(m.email ?: m.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (m.invite == "pendente") "Aguardando a resposta" else "Recusado", color = if (m.invite == "pendente") Soft else Miss, fontSize = 13.sp) }
            IconBtn(Ic.RESEND, "Enviar de novo", box = 38) { scope.launch { val r = account.inviteAgain(m); msg = if (r.ok) "Convite enviado de novo." else r.message } }; Spacer(Modifier.width(6.dp))
            IconBtn(Ic.TRASH, "Apagar o convite", box = 38, color = Miss) { scope.launch { val r = account.removeMember(m); if (!r.ok) msg = r.message } } } }
    }
    if (adding) AddMemberDialog(account, added) { msg = it }
    member?.let { (p, m) -> MemberDialog(p, m, account, { member = null }) { msg = it } }
    msg?.let { AlertDialog({ msg = null }, { TextButton({ msg = null }) { Text("Ok") } }, text = { Text(it) }) }
}
@Composable private fun Band(title: String, note: String) = Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp); Text(note, color = Soft, fontSize = 13.sp) }

/** Linha que se arrasta pela alça entre Ativos e Inativos: soltar do outro lado da divisa troca o estado. Perto da borda, a página rola junto. */
@Composable private fun Draggable(p: Player, m: Member, split: FloatState, store: Store, move: () -> Unit, dress: () -> Unit, edit: () -> Unit) {
    var dy by remember(p.id, p.active) { mutableFloatStateOf(0f) }; var held by remember { mutableStateOf(false) }; var top by remember { mutableFloatStateOf(0f) }; var h by remember { mutableFloatStateOf(0f) }
    val drop by rememberUpdatedState(move); val scroll = LocalScroll.current; val screen = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    LaunchedEffect(held) { while (held && scroll != null) { withFrameNanos { }; val mid = top + dy + h / 2; val v = if (mid < screen * .16f) -14f else if (mid > screen * .80f) 14f else 0f; if (v != 0f) dy += scroll.dispatchRawDelta(v) } }
    PlayerRow(p, p.id == store.player.id && p.active, when { m.paysOwn -> "Paga o próprio"; else -> null },
        Modifier.onGloballyPositioned { top = it.positionInRoot().y; h = it.size.height.toFloat() }.zIndex(if (held) 1f else 0f).graphicsLayer { translationY = dy; if (held) { shadowElevation = 16f; scaleX = 1.02f; scaleY = 1.02f } },
        Modifier.pointerInput(p.id, p.active) { detectDragGestures({ held = true }, { held = false; val mid = top + dy + h / 2; val over = mid > split.floatValue; dy = 0f; if (p.active == over) drop() }, { held = false; dy = 0f }) { ch, d -> ch.consume(); dy += d.y } },
        pick = { if (p.active) store.select(if (p.id == store.player.id) null else p) }, dress = dress, edit = edit)
}

@Composable private fun AddMemberDialog(account: Account, close: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var invite by remember { mutableStateOf(false) }; var name by remember { mutableStateOf("") }; var h by remember { mutableStateOf("170") }
    var num by remember { mutableStateOf("") }; var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    var allowed by remember { mutableStateOf(false) }
    val cm = h.toIntOrNull()
    val ok = if (invite) email.contains("@") else name.isNotBlank() && num.isNotEmpty() && cm != null && cm in 80..250 && (email.isBlank() || (email.contains("@") && pass.length >= 8)) && allowed
    AlertDialog(close, { TextButton({ busy = true; scope.launch {
        val r = if (invite) account.invite(email.trim()) else account.addMember(name.trim(), cm!!, email.trim().ifBlank { null }, pass, Look().copy(number = num.toIntOrNull() ?: 0).code())
        busy = false; if (r.ok) { close(); say(if (invite) "Convite enviado. Quando o atleta aceitar, ele aparece em Ativos." else if (email.isNotBlank()) "Atleta criado. Ele entra no celular dele com ${email.trim()} e a senha que você escolheu." else "Atleta criado.") } else err = r.message } }, enabled = ok && !busy) { Text(if (invite) "Convidar" else "Criar") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Novo atleta") },
        text = { Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Criar atleta", !invite) { invite = false }; Chip("Já tem conta", invite) { invite = true } }
            if (invite) { OutlinedTextField(email, { email = it.take(80) }, label = { Text("E-mail da conta do atleta") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                Text("Ele recebe um pedido na conta dele e entra no time quando aceitar.", color = Soft, fontSize = 13.sp) }
            else {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome e sobrenome") }, singleLine = true)
                OutlinedTextField(num, { num = it.filter(Char::isDigit).take(2) }, label = { Text("Número da camisa") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, label = { Text("Altura em cm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(email, { email = it.take(80) }, label = { Text("E-mail (opcional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                if (email.isNotBlank()) PasswordField(pass, { pass = it }, "Senha para o atleta", hint = "Pelo menos 8 caracteres")
                Tick(allowed, "O atleta autorizou o cadastro. Se for menor de 18 anos, o responsável autorizou.") { allowed = it }
                Text("Com e-mail e senha, o atleta treina no próprio celular e o treino aparece aqui assim que termina.", color = Soft, fontSize = 13.sp)
            }
            err?.let { Text(it, color = Ball, fontSize = 13.sp) }
        } })
}

@Composable private fun MemberDialog(p: Player, m: Member, account: Account, close: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(p.name) }; var num by remember { mutableStateOf("${p.look.number}") }; var h by remember { mutableStateOf("${p.heightCm}") }; var sure by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    val cm = h.toIntOrNull()
    AlertDialog(close, { TextButton({ scope.launch { val r = account.editMember(m.id, name.trim(), cm!!, p.look.copy(number = num.toInt()).code()); if (r.ok) close() else err = r.message } }, enabled = name.isNotBlank() && num.isNotEmpty() && cm != null && cm in 80..250) { Text("Salvar") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Editar atleta") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome e sobrenome") }, singleLine = true)
            OutlinedTextField(num, { num = it.filter(Char::isDigit).take(2) }, label = { Text("Número da camisa") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, label = { Text("Altura em cm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            m.email?.let { Text("Conta: $it", color = Soft, fontSize = 13.sp) }
            Toggle("Ativo", p.active, { v -> scope.launch { val r = account.setMemberActive(m, v); if (r.ok) close() else err = r.message } }, "Inativo aparece na lista, mas não lança treinos")
            TextButton({ if (!sure) sure = true else scope.launch { val r = account.removeMember(m); if (r.ok) { close(); say("${p.name} saiu do time. Os treinos dele continuam guardados.") } else err = r.message } }) { Text(if (sure) "Toque de novo para excluir" else "Excluir do time", color = Ball) }
            err?.let { Text(it, color = Ball, fontSize = 13.sp) }
        } })
}

/** Aba Conta dos Ajustes: entrar, criar conta, plano, convites e sair. */
@Composable fun AccountSection(store: Store, account: Account, offers: () -> Unit) {
    val scope = rememberCoroutineScope()
    if (!account.enabled) { Section("Conta") { Text("A conta online ainda não está ligada nesta versão do app. Tudo continua funcionando e salvo neste celular.", color = Soft) }; return }
    if (!account.signedIn) { LoginForm(store, account); return }
    val plan = store.plan
    Section("Sua conta") {
        Text(account.email.orEmpty(), fontWeight = FontWeight.SemiBold)
        Text(plan.name, color = Ball, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        when {
            plan.tierAt() == Tier.FREE -> Text("Plano grátis: um treino de arremesso e um exercício de cada categoria a cada 7 dias. Assine para treinar à vontade; o histórico fica guardado.", color = Soft, fontSize = 13.sp)
            plan.late() -> Text("Venceu em ${day(plan.until)}. Ainda vale até ${day(plan.graceUntil)}; renove para não voltar ao plano grátis.", color = Ball, fontSize = 13.sp)
            plan.until > 0 -> Text("Renova ou vence em ${day(plan.until)}.", color = Soft, fontSize = 13.sp)
        }
        if (plan.tierAt() == Tier.TEAM) Text("Time${account.teamName?.let { ": $it" }.orEmpty()} · ${plan.seats} vagas", color = Soft, fontSize = 13.sp)
        BigButton(if (plan.tierAt() == Tier.FREE) "Assinar plano" else "Trocar plano", Modifier.fillMaxWidth().padding(vertical = 10.dp), click = offers)
        // Só quem compra cancela: atleta de time não vê.
        if (plan.tierAt() != Tier.FREE && account.payments.isNotEmpty()) { val uri = androidx.compose.ui.platform.LocalUriHandler.current
            TextButton({ runCatching { uri.openUri("https://adm.greenn.com.br") } }, contentPadding = PaddingValues(0.dp)) { Text("Cancelar a assinatura") }
            Text("Abre a Greenn. Entre com o e-mail da compra e abra Minhas Compras. O plano vale até o fim do período pago.", color = Soft, fontSize = 13.sp) }
        var change by remember { mutableStateOf(false) }
        TextButton({ change = true }, contentPadding = PaddingValues(0.dp)) { Text("Trocar a senha") }
        var out by remember { mutableStateOf(false) }
        BigButton("Sair da conta", Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), strong = false) { out = true }
        if (out) AlertDialog({ out = false }, { TextButton({ out = false; scope.launch { account.signOut() } }) { Text("Sair", color = Miss) } }, dismissButton = { TextButton({ out = false }) { Text("Cancelar") } },
            title = { Text("Sair da conta?") }, text = { Text("Os treinos continuam guardados. Para voltar, entre com o seu e-mail e a sua senha.") })
        if (change) PasswordDialog(account) { change = false }
    }
    if (account.joined.isNotEmpty()) Section("Times em que você está") {
        var leave by remember { mutableStateOf<Pair<Long, String>?>(null) }; var err by remember { mutableStateOf<String?>(null) }
        for (t in account.joined) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(t.second.ifBlank { "Time" }, Modifier.weight(1f)); TextButton({ leave = t }) { Text("Sair do time") } }
        Text("O técnico vê o seu nome, altura, visual, e-mail e treinos.", color = Soft, fontSize = 13.sp); err?.let { Text(it, color = Ball, fontSize = 13.sp) }
        leave?.let { t -> AlertDialog({ leave = null }, { TextButton({ leave = null; scope.launch { val r = account.leaveTeam(t.first); err = if (r.ok) null else r.message } }) { Text("Sair do time") } }, dismissButton = { TextButton({ leave = null }) { Text("Cancelar") } },
            title = { Text("Sair do time?") }, text = { Text("O técnico deixa de ver os seus treinos. Eles continuam com você. Se era o time que pagava o seu plano, a sua conta volta ao plano grátis.") }) }
    }
}

/** Convite de um time, para aceitar ou recusar. Aparece no início e em Conta até ser respondido. */
@Composable fun InviteCards(account: Account, modifier: Modifier = Modifier) { val scope = rememberCoroutineScope(); var err by remember { mutableStateOf<String?>(null) }
    for (i in account.invites) Column(modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.5.dp, Ball, RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text("Convite de time", color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text("${i.team.ifBlank { "Um técnico" }} quer você no time", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text("O técnico vai ver o seu nome, altura, visual, e-mail e treinos.", Modifier.padding(top = 2.dp), color = Soft, fontSize = 13.sp); err?.let { Text(it, color = Miss, fontSize = 13.sp) }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { BigButton("Aceitar", Modifier.weight(1f)) { scope.launch { val r = account.answer(i, true); err = if (r.ok) null else r.message } }; BigButton("Recusar", Modifier.weight(1f), strong = false) { scope.launch { val r = account.answer(i, false); err = if (r.ok) null else r.message } } }
    } }
/** Ajustes > Pagamentos. */
@Composable fun PaymentsPage(account: Account) { PaymentsSection(if (account.admin) "Plano do time" else "Seus pagamentos", account.payments, true); if (account.teamPayments.isNotEmpty()) PaymentsSection("Pagos pelo time", account.teamPayments, false) }

private fun reais(c: Int) = (if (c < 0) "-" else "") + "R$ %d,%02d".format(kotlin.math.abs(c) / 100, kotlin.math.abs(c) % 100)

/** Histórico de pagamentos: data, plano, situação e, para quem pagou, o valor. */
@Composable private fun PaymentsSection(title: String, list: List<Payment>, mine: Boolean) = Section(title) {
    if (list.isEmpty()) Text(if (mine) "Nenhum pagamento ainda. As compras pela Greenn aparecem aqui assim que são aprovadas." else "", color = Soft, fontSize = 13.sp)
    for (p in list.take(24)) Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.plan + if (p.seats > 1) " · ${p.seats} vagas" else "", fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(day(p.at), p.status, p.how, p.team).joinToString(" · "), color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        p.cents?.let { Text(reais(it), color = if (it < 0) Miss else Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
    }
}

const val SITE = "https://chua.maisbasquete.com.br"
@Composable private fun LinkText(text: String, page: String) { val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Text(text, Modifier.clickable { runCatching { uri.openUri("$SITE/$page") } }.padding(vertical = 8.dp), color = Ball, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
@Composable fun LegalLinks() = Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { LinkText("Termos de uso", "termos.html"); LinkText("Privacidade", "privacidade.html") }
@Composable private fun Tick(on: Boolean, text: String, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Checkbox(on, set, colors = CheckboxDefaults.colors(checkedColor = Ball, checkmarkColor = androidx.compose.ui.graphics.Color.White)); Text(text, fontSize = 13.sp, lineHeight = 17.sp) }

/** Entrar ou criar conta. Usado na abertura do app e em Ajustes, Conta. */
@Composable fun LoginForm(store: Store, account: Account) {
    val scope = rememberCoroutineScope()
    var create by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }; var email by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(account.email.orEmpty()) }; var pass by remember { mutableStateOf("") }
    var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(store.player.name.takeIf { it != "Jogador 1" }.orEmpty()) }; var h by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("${store.player.heightCm}") }
    var ok by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    Section(if (create) "Criar conta" else "Entrar") {
        Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(8.dp)) { Chip("Entrar", !create) { create = false; err = null }; Chip("Criar conta", create) { create = true; err = null } }
        if (create) OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Seu nome e sobrenome") }, singleLine = true)
        OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        PasswordField(pass, { pass = it }, "Senha", Modifier.fillMaxWidth(), if (create) "Pelo menos 8 caracteres" else null)
        if (create) { OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), label = { Text("Altura em cm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Tick(ok, "Li e aceito os termos e a política de privacidade. Tenho 18 anos ou mais, ou autorização do meu responsável.") { ok = it }; LegalLinks() }
        err?.let { Text(it, color = Ball, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
        BigButton(if (busy) "Aguarde…" else if (create) "Criar minha conta" else "Entrar na conta", Modifier.fillMaxWidth().padding(top = 10.dp)) {
            if (busy) return@BigButton
            err = when { email.isBlank() || pass.isBlank() -> "Preencha o e-mail e a senha."; create && name.isBlank() -> "Diga o seu nome."; create && pass.length < 8 -> "A senha precisa ter pelo menos 8 caracteres."; create && !ok -> "Marque que aceita os termos para criar a conta."; else -> null }
            if (err != null) return@BigButton
            busy = true; scope.launch { val r = if (create) account.signUp(email.trim(), pass, name.trim(), h.toIntOrNull() ?: 170) else account.signIn(email.trim(), pass); busy = false; if (!r.ok) err = r.message }
        }
        Text(if (create) "Já comprou um plano? Use o mesmo e-mail da compra na Greenn, e ele entra sozinho." else "A conta fica aberta em um celular por vez. Os seus treinos vêm junto.", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

/** Abertura do app sem conta: entrar ou criar. */
@Composable fun WelcomeScreen(store: Store, account: Account) = Box(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().imePadding(), Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 18.dp, vertical = 28.dp)) {
        Text("Chuá", color = Ball, fontWeight = FontWeight.Bold, fontSize = 40.sp); Text("Entre ou crie a sua conta para treinar.", Modifier.padding(top = 2.dp, bottom = 18.dp), fontSize = 17.sp)
        LoginForm(store, account)
    }
}

/** Conta sem aceite desta versão dos termos. */
@Composable fun TermsDialog(account: Account) { val scope = rememberCoroutineScope(); var err by remember { mutableStateOf<String?>(null) }
    AlertDialog({}, { TextButton({ scope.launch { val r = account.accept(); err = if (r.ok) null else r.message } }) { Text("Aceito") } }, dismissButton = { TextButton({ scope.launch { account.signOut() } }) { Text("Sair da conta") } },
        title = { Text("Termos e privacidade") }, text = { Column { Text("Para continuar, leia e aceite os termos de uso e a política de privacidade. Se você tem menos de 18 anos, peça para o seu responsável ler e autorizar."); LegalLinks(); err?.let { Text(it, color = Ball) } } }) }

@Composable private fun PasswordDialog(account: Account, close: () -> Unit) {
    val scope = rememberCoroutineScope(); var old by remember { mutableStateOf("") }; var new by remember { mutableStateOf("") }; var msg by remember { mutableStateOf<String?>(null) }; var done by remember { mutableStateOf(false) }
    AlertDialog(close, { if (done) TextButton(close) { Text("Ok") } else TextButton({ scope.launch { val r = account.changePassword(old, new); done = r.ok; msg = if (r.ok) null else r.message } }, enabled = old.isNotEmpty() && new.length >= 8) { Text("Trocar") } },
        dismissButton = { if (!done) TextButton(close) { Text("Cancelar") } }, title = { Text(if (done) "Senha trocada" else "Trocar a senha") }, text = { if (!done) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PasswordField(old, { old = it }, "Senha atual")
            PasswordField(new, { new = it }, "Senha nova", hint = "Pelo menos 8 caracteres"); msg?.let { Text(it, color = Ball, fontSize = 13.sp) } } })
}

/** Direitos sobre os dados: cópia e exclusão. */
@Composable fun DataSection(account: Account) {
    val scope = rememberCoroutineScope(); val ctx = androidx.compose.ui.platform.LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }; var del by remember { mutableStateOf(false) }
    val save = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) scope.launch { val t = account.myData()
            note = if (t != null && runCatching { ctx.contentResolver.openOutputStream(u)!!.use { it.write(t.toByteArray()) } }.isSuccess) "Cópia salva." else "Não deu para salvar a cópia. Confira a internet e tente de novo." } }
    Section("Seus dados") {
        TextButton({ save.launch("meus-dados-chua.json") }, contentPadding = PaddingValues(0.dp)) { Text("Baixar uma cópia") }
        TextButton({ del = true }, contentPadding = PaddingValues(0.dp)) { Text("Excluir minha conta", color = Miss) }
        LegalLinks(); note?.let { Text(it, color = Soft, fontSize = 13.sp) }
    }
    if (del) { var pass by remember { mutableStateOf("") }; var err by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
        AlertDialog({ del = false }, { TextButton({ busy = true; scope.launch { val r = account.deleteAccount(pass); busy = false; if (r.ok) del = false else err = r.message } }, enabled = pass.isNotEmpty() && !busy) { Text("Excluir para sempre", color = Miss) } },
            dismissButton = { TextButton({ del = false }) { Text("Cancelar") } }, title = { Text("Excluir a conta?") }, text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("A conta e todos os treinos são apagados, aqui e no servidor. Não dá para desfazer. Se você tem uma assinatura, cancele antes na Greenn: excluir a conta não para a cobrança.")
                PasswordField(pass, { pass = it }, "Sua senha"); err?.let { Text(it, color = Ball, fontSize = 13.sp) } } }) }
}
