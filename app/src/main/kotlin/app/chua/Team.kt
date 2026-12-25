package app.chua

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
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
internal fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(dia)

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
        if (sent.isNotEmpty()) Section("Convites enviados") { for (m in sent) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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

/** Número da camisa e altura, lado a lado. */
@Composable fun NumberAndHeight(num: String, setNum: (String) -> Unit, h: String, setH: (String) -> Unit) { val keys = KeyboardOptions(keyboardType = KeyboardType.Number)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(num, { setNum(it.filter(Char::isDigit).take(2)) }, Modifier.weight(1f), label = { Text("Número", maxLines = 1) }, singleLine = true, keyboardOptions = keys)
        OutlinedTextField(h, { setH(it.filter(Char::isDigit).take(3)) }, Modifier.weight(1f), label = { Text("Altura", maxLines = 1) }, suffix = { Text("cm", color = Soft) }, singleLine = true, keyboardOptions = keys) } }

@Composable private fun AddMemberDialog(account: Account, close: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var invite by remember { mutableStateOf(false) }; var name by remember { mutableStateOf("") }; var h by remember { mutableStateOf("170") }
    var num by remember { mutableStateOf("") }; var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    var allowed by remember { mutableStateOf(false) }; val age = remember { Age() }
    val cm = h.toIntOrNull()
    val ok = if (invite) email.contains("@") else name.isNotBlank() && num.isNotEmpty() && cm != null && cm in 80..250 && (email.isBlank() || (email.contains("@") && pass.length >= 8)) && allowed && age.error == null
    AlertDialog(close, { TextButton({ busy = true; scope.launch {
        val r = if (invite) account.invite(email.trim()) else account.addMember(name.trim(), cm!!, email.trim().ifBlank { null }, pass, Look().copy(number = num.toIntOrNull() ?: 0).code(), age.guardian)
        busy = false; if (r.ok) { close(); say(if (invite) "Convite enviado. Quando o atleta aceitar, ele aparece em Ativos." else if (email.isNotBlank()) "Atleta criado. Ele entra no celular dele com ${email.trim()} e a senha que você escolheu." else "Atleta criado.") } else err = r.message } }, enabled = ok && !busy) { Text(if (invite) "Convidar" else "Criar") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Novo atleta") },
        text = { Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Criar atleta", !invite) { invite = false }; Chip("Já tem conta", invite) { invite = true } }
            if (invite) { OutlinedTextField(email, { email = it.take(80) }, label = { Text("E-mail da conta do atleta") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                Text("Ele recebe um pedido na conta dele e entra no time quando aceitar.", color = Soft, fontSize = 13.sp) }
            else {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome e sobrenome") }, singleLine = true)
                NumberAndHeight(num, { num = it }, h) { h = it }
                OutlinedTextField(email, { email = it.take(80) }, label = { Text("E-mail (opcional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                if (email.isNotBlank()) PasswordField(pass, { pass = it }, "Senha para o atleta", hint = "Pelo menos 8 caracteres")
                AgeChoice(age, athlete = true)
                Tick(allowed, if (age.adult == false) "O responsável autorizou o cadastro." else "O atleta autorizou o cadastro.") { allowed = it }
                Text("Com e-mail e senha, o atleta treina no próprio celular e o treino aparece aqui assim que termina.", color = Soft, fontSize = 13.sp)
            }
            err?.let { Text(it, color = Ball, fontSize = 13.sp) }
        } })
}

@Composable private fun MemberDialog(p: Player, m: Member, account: Account, close: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(p.name) }; var num by remember { mutableStateOf("${p.look.number}") }; var h by remember { mutableStateOf("${p.heightCm}") }; var sure by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    val cm = h.toIntOrNull(); var access by remember { mutableStateOf(false) }
    if (access) { AthleteAccess(account, m, shortName(p.name), close, say); return }
    AlertDialog(close, { TextButton({ scope.launch { val r = account.editMember(m.id, name.trim(), cm!!, p.look.copy(number = num.toInt()).code()); if (r.ok) close() else err = r.message } }, enabled = name.isNotBlank() && num.isNotEmpty() && cm != null && cm in 80..250) { Text("Salvar") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Editar atleta") },
        text = { Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome e sobrenome") }, singleLine = true)
                NumberAndHeight(num, { num = it }, h) { h = it }
            m.email?.let { if (m.managed) Column { Line(Ic.KEY, "E-mail e senha", last = true, note = it) { access = true } } else Text("Conta: $it. Só o atleta troca o e-mail e a senha, no celular dele.", color = Soft, fontSize = 13.sp, lineHeight = 18.sp) }
            Toggle("Ativo", p.active, { v -> scope.launch { val r = account.setMemberActive(m, v); if (r.ok) close() else err = r.message } }, "Inativo aparece na lista, mas não lança treinos")
            TextButton({ if (!sure) sure = true else scope.launch { val r = account.removeMember(m); if (r.ok) { close(); say("${p.name} saiu do time. Os treinos dele continuam guardados.") } else err = r.message } }) { Text(if (sure) "Toque de novo para excluir" else "Excluir do time", color = Ball) }
            err?.let { Text(it, color = Ball, fontSize = 13.sp) }
        } })
}

/** Aba Conta dos Ajustes: entrar, criar conta, plano, convites e sair. */
@Composable fun AccountSection(store: Store, account: Account, offers: () -> Unit) {
    val scope = rememberCoroutineScope()
    if (!account.enabled) { Section("Conta") { Text("A conta online ainda não está ligada nesta versão do app. Tudo continua funcionando e salvo neste celular.", color = Soft) }; return }
    if (!account.signedIn) return
    val plan = store.plan; val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var change by remember { mutableStateOf(false) }; var mail by remember { mutableStateOf(false) }; var out by remember { mutableStateOf(false) }
    PhotoCard(store, account)
    val free = plan.tierAt() == Tier.FREE; val cancel = !free && account.payments.isNotEmpty() // só quem compra cancela: atleta de time não vê
    Pack("Plano") {
        Line(Ic.CARD, if (free) "Grátis" else plan.name, if (plan.tierAt() == Tier.TEAM) "${plan.seats} vagas" else null, note = when { free -> "Um treino de arremesso e um exercício de cada categoria a cada 7 dias."
            plan.late() -> "Venceu em ${day(plan.until)}. Ainda vale até ${day(plan.graceUntil)}."; plan.forever -> "Vitalício."; plan.until > 0 -> "Vale até ${day(plan.until)}."; else -> null }, end = {}, click = null)
        Line(Ic.TUNE, if (free) "Assinar um plano" else "Trocar de plano", last = !cancel, color = if (free) Ball else Ink, click = offers)
        if (cancel) Line(Ic.OUT, "Cancelar a assinatura", last = true, note = "Abre a Greenn. Entre com o e-mail da compra, em Minhas Compras. O plano vale até o fim do período pago.") { runCatching { uri.openUri("https://adm.greenn.com.br") } } }
    Pack("Acesso") {
        Line(Ic.USER, "Trocar o e-mail", note = account.email) { mail = true }
        Line(Ic.KEY, if (account.noPassword) "Criar uma senha" else "Trocar a senha", note = if (account.noPassword) "Para entrar também com o e-mail." else null) { change = true }
        Line(Ic.POWER, "Sair da conta", last = true, color = Miss, end = {}) { out = true } }
    if (out) AlertDialog({ out = false }, { TextButton({ out = false; scope.launch { account.signOut() } }) { Text("Sair", color = Miss) } }, dismissButton = { TextButton({ out = false }) { Text("Cancelar") } },
        title = { Text("Sair da conta?") }, text = { Text("Os treinos continuam guardados. Para voltar, é só entrar de novo.") })
    if (change) PasswordDialog(account) { change = false }
    if (mail) ChangeMail(account) { mail = false }
    if (account.joined.isNotEmpty()) { var leave by remember { mutableStateOf<Pair<Long, String>?>(null) }; var err by remember { mutableStateOf<String?>(null) }
        Pack("Times em que você está") { account.joined.forEachIndexed { i, t -> Line(Ic.PEOPLE, t.second.ifBlank { "Time" }, last = i == account.joined.lastIndex, note = "O técnico vê o seu nome, altura, visual, e-mail e treinos.", end = { Text("Sair", color = Miss, fontSize = 15.sp, fontWeight = FontWeight.Medium) }) { leave = t } } }
        err?.let { Text(it, Modifier.padding(top = 6.dp), color = Miss, fontSize = 13.sp) }
        leave?.let { t -> AlertDialog({ leave = null }, { TextButton({ leave = null; scope.launch { val r = account.leaveTeam(t.first); err = if (r.ok) null else r.message } }) { Text("Sair do time") } }, dismissButton = { TextButton({ leave = null }) { Text("Cancelar") } },
            title = { Text("Sair do time?") }, text = { Text("O técnico deixa de ver os seus treinos. Eles continuam com você. Se era o time que pagava o seu plano, a sua conta volta ao plano grátis.") }) }
    }
}

/** Quem está nesta conta, com a foto. Na conta de time, é a foto do time. */
@Composable private fun PhotoCard(store: Store, account: Account) { val scope = rememberCoroutineScope(); val ctx = androidx.compose.ui.platform.LocalContext.current; val team = account.admin
    var menu by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    // A foto escolhida abre no recorte: quem escolhe diz que parte aparece.
    var crop by remember { mutableStateOf<android.graphics.Bitmap?>(null) }; var rename by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { err = null; crop = upright(ctx, u); if (crop == null) err = "Não deu para abrir essa imagem." } }
    crop?.let { b -> CropDialog(b, { crop = null }) { jpg -> crop = null; busy = true; scope.launch { err = account.savePhoto(jpg); busy = false } } }
    if (rename) RenameTeam(account) { rename = false }
    fun choose() = pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).semantics { contentDescription = if (team) "Foto do time" else "Sua foto" }.clickable(onClickLabel = if (team) "Trocar a foto do time" else "Trocar a foto") { if (busy) return@clickable; if (account.photo != null) menu = true else choose() }) {
            val p = account.photo; if (p != null) androidx.compose.foundation.Image(p, if (team) "Foto do time" else "Sua foto", Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Box(Modifier.fillMaxSize().background(Raised, androidx.compose.foundation.shape.CircleShape), Alignment.Center) { Glyph(if (team) Ic.PEOPLE else Ic.USER, Soft, 44) }
            Box(Modifier.align(Alignment.BottomEnd).size(34.dp).background(Card, androidx.compose.foundation.shape.CircleShape).padding(3.dp).background(Ball, androidx.compose.foundation.shape.CircleShape), Alignment.Center) { Glyph(Ic.PHOTO, androidx.compose.ui.graphics.Color.White, 17) }
            DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text("Escolher outra foto") }, { menu = false; choose() }); DropdownMenuItem({ Text("Tirar a foto", color = Miss) }, { menu = false; busy = true; scope.launch { err = account.removePhoto(); busy = false } }) } }
        Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).then(if (team) Modifier.clickable(onClickLabel = "Trocar o nome do time") { rename = true } else Modifier).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (team) account.teamName?.takeIf { it.isNotBlank() } ?: "Meu time" else store.player.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, fontSize = 19.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (team) Glyph(Ic.EDIT, Soft, 17, Modifier.padding(start = 8.dp)) }
        Text(account.email.orEmpty(), color = Soft, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (busy) Text("Guardando a foto…", Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.sp); err?.let { Text(it, Modifier.padding(top = 6.dp), color = Miss, fontSize = 13.sp) } } }

@Composable private fun RenameTeam(account: Account, close: () -> Unit) { val scope = rememberCoroutineScope(); var name by remember { mutableStateOf(account.teamName.orEmpty()) }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(close, { TextButton({ busy = true; scope.launch { val r = account.renameTeam(name.trim()); busy = false; if (r.ok) close() else err = r.message } }, enabled = name.isNotBlank() && !busy) { Text("Salvar") } }, dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Nome do time") },
        text = { Column { OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true); Text("Os atletas veem esse nome nos treinos e nos convites.", Modifier.padding(top = 8.dp), color = Soft, fontSize = 13.sp); err?.let { Text(it, Modifier.padding(top = 6.dp), color = Miss, fontSize = 13.sp) } } }) }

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
@Composable private fun PaymentsSection(title: String, list: List<Payment>, mine: Boolean) = Pack(title) {
    if (list.isEmpty()) Line(Ic.CARD, "Nenhum pagamento ainda", last = true, note = if (mine) "As compras pela Greenn aparecem aqui assim que são aprovadas." else null, end = {}, click = null)
    val l = list.take(24); l.forEachIndexed { i, p -> Line(Ic.CARD, p.plan + if (p.seats > 1) ", ${p.seats} vagas" else "", last = i == l.lastIndex, note = listOfNotNull(day(p.at), p.status, p.how, p.team).joinToString(", "),
        end = { p.cents?.let { Text(reais(it), color = if (it < 0) Miss else Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) } }, click = null) }
}

const val SITE = "https://chua.maisbasquete.com.br"
@Composable private fun LinkText(text: String, page: String) { val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Text(text, Modifier.clickable { runCatching { uri.openUri("$SITE/$page") } }.padding(vertical = 8.dp), color = Ball, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
@Composable fun LegalLinks() = Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { LinkText("Termos de uso", "termos.html"); LinkText("Privacidade", "privacidade.html") }
@Composable fun Tick(on: Boolean, text: String, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Checkbox(on, set, colors = CheckboxDefaults.colors(checkedColor = Ball, checkmarkColor = androidx.compose.ui.graphics.Color.White)); Text(text, fontSize = 13.sp, lineHeight = 17.sp) }

@Composable internal fun PasswordDialog(account: Account, close: () -> Unit) {
    val first = remember { account.noPassword }; val scope = rememberCoroutineScope(); var old by remember { mutableStateOf("") }; var new by remember { mutableStateOf("") }; var msg by remember { mutableStateOf<String?>(null) }; var done by remember { mutableStateOf(false) }
    AlertDialog(close, { if (done) TextButton(close) { Text("Ok") } else TextButton({ scope.launch { val r = account.changePassword(old, new); done = r.ok; msg = if (r.ok) null else r.message } }, enabled = (old.isNotEmpty() || first) && new.length >= 8) { Text(if (first) "Criar" else "Trocar") } },
        dismissButton = { if (!done) TextButton(close) { Text("Cancelar") } }, title = { Text(if (first) (if (done) "Senha criada" else "Criar uma senha") else if (done) "Senha trocada" else "Trocar a senha") }, text = { if (!done) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!first) PasswordField(old, { old = it }, "Senha atual")
            PasswordField(new, { new = it }, "Senha nova", hint = "Pelo menos 8 caracteres"); msg?.let { Text(it, color = Ball, fontSize = 13.sp) } } })
}

/** Direitos sobre os dados: cópia e exclusão. */
@Composable fun DataSection(account: Account) {
    val scope = rememberCoroutineScope(); val ctx = androidx.compose.ui.platform.LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }; var del by remember { mutableStateOf(false) }
    val save = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) scope.launch { val t = account.myData()
            note = if (t != null && runCatching { ctx.contentResolver.openOutputStream(u)!!.use { it.write(t.toByteArray()) } }.isSuccess) "Cópia salva." else "Não deu para salvar a cópia. Confira a internet e tente de novo." } }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Pack("Documentos") { Line(Ic.FILE, "Termos de uso") { runCatching { uri.openUri("$SITE/termos.html") } }; Line(Ic.SHIELD, "Política de privacidade", last = true) { runCatching { uri.openUri("$SITE/privacidade.html") } } }
    if (account.signedIn) Pack("Seus dados") {
        Line(Ic.DOWN_FILE, "Baixar uma cópia", note = note ?: "Tudo o que a sua conta guarda, com as suas autorizações.") { save.launch("meus-dados-labs.json") }
        Line(Ic.TRASH, "Excluir minha conta", last = true, color = Miss) { del = true } }
    if (del) { var pass by remember { mutableStateOf("") }; var err by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
        AlertDialog({ del = false }, { TextButton({ busy = true; scope.launch { val r = account.deleteAccount(pass); busy = false; if (r.ok) del = false else err = r.message } }, enabled = pass.isNotEmpty() && !busy) { Text("Excluir para sempre", color = Miss) } },
            dismissButton = { TextButton({ del = false }) { Text("Cancelar") } }, title = { Text("Excluir a conta?") }, text = { Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("A conta e todos os treinos são apagados, aqui e no servidor. Não dá para desfazer. Se você tem uma assinatura, cancele antes na Greenn: excluir a conta não para a cobrança.")
                if (account.noPassword) OutlinedTextField(pass, { pass = it.take(80) }, label = { Text("Escreva o e-mail da conta") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)) else PasswordField(pass, { pass = it }, "Sua senha"); err?.let { Text(it, color = Ball, fontSize = 13.sp) } } }) }
}
