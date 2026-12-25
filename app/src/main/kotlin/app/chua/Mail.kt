package app.chua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Janela com título e fechar, por cima da tela. */
@Composable fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Box(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ground).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); IconBtn(Ic.CLOSE, "Fechar", box = 44, fill = androidx.compose.ui.graphics.Color.Transparent, click = close) }
            Spacer(Modifier.height(10.dp)); content() } } }

@Composable private fun Says(t: String) = Text(t, Modifier.padding(bottom = 14.dp), color = Soft, fontSize = 16.sp, lineHeight = 22.sp)
/** O erro aparece mesmo com o teclado aberto e a tela deitada: a janela rola até ele. */
@Composable private fun Bad(t: String?) { val see = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }; LaunchedEffect(t) { if (t != null) see.bringIntoView() }
    if (t != null) Text(t, Modifier.bringIntoViewRequester(see).padding(top = 10.dp), color = Miss, fontSize = 15.sp, lineHeight = 20.sp) }
@Composable private fun CodeField(code: String, last: Boolean, set: (String) -> Unit, done: () -> Unit = {}) = OutlinedTextField(code, { set(it.filter(Char::isDigit).take(6)) }, Modifier.fillMaxWidth(), label = { Text("Código de 6 números") }, singleLine = true, shape = RoundedCornerShape(14.dp),
    textStyle = TextStyle(fontSize = 22.sp, letterSpacing = 6.sp, fontWeight = FontWeight.SemiBold), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (last) ImeAction.Done else ImeAction.Next), keyboardActions = KeyboardActions(onDone = { done() }))
/** Pedir outro código: espera um minuto, para o primeiro ter tempo de chegar. */
@Composable private fun Again(sent: Int, click: () -> Unit) { var left by remember(sent) { mutableIntStateOf(60) }; LaunchedEffect(sent) { while (left > 0) { delay(1000); left-- } }
    TextButton(click, Modifier.fillMaxWidth().padding(top = 6.dp), enabled = left == 0) { Text(if (left > 0) "Pedir outro código em $left s" else "Pedir outro código") } }

/** Quanto falta para poder pedir de novo: conta sozinho até zero. */
@Composable private fun waiting(until: Long): Int { var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(until) { while (true) { now = android.os.SystemClock.elapsedRealtime(); if (now >= until) break; delay(500) } }
    return ((until - now + 999) / 1000).toInt().coerceAtLeast(0) }
private fun waitClock(s: Int) = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)

/** Esqueci a senha: o código chega no e-mail e a senha nova já entra na conta. */
@Composable fun Forgot(account: Account, start: String, back: () -> Unit) { val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf(start) }; var ask by rememberSaveable { mutableStateOf<String?>(null) }; var sent by rememberSaveable { mutableIntStateOf(0) }
    var code by rememberSaveable { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    // O último pedido que saiu, e para quem: o código dele ainda vale se a pessoa voltar para a tela do e-mail.
    var last by rememberSaveable { mutableStateOf<String?>(null) }; var lastTo by rememberSaveable { mutableStateOf("") }
    // Muitos pedidos: o servidor manda esperar, cada vez mais. A espera é daquele e-mail.
    var until by rememberSaveable { mutableLongStateOf(0L) }; var held by rememberSaveable { mutableStateOf("") }; val left = waiting(until).let { if (held == email.trim().lowercase()) it else 0 }
    LaunchedEffect(email, code, pass) { err = null }
    fun send() { if (busy || left > 0) return; if (email.isBlank()) { err = "Preencha o e-mail."; return }; busy = true; scope.launch { val r = account.forgot(email.trim()); busy = false; if (r.ok) { ask = r.obj?.optString("pedido"); last = ask; lastTo = email.trim().lowercase(); code = ""; sent++; err = null } else { err = r.message; if (r.wait > 0) { until = android.os.SystemClock.elapsedRealtime() + r.wait * 1000L; held = email.trim().lowercase() } } } }
    fun save() { if (busy) return; err = if (code.length < 6) "Digite os 6 números do código." else if (pass.length < 8) "A senha precisa ter pelo menos 8 caracteres." else null
        if (err == null) { busy = true; scope.launch { val r = account.newPassword(ask!!, code, pass); busy = false; if (!r.ok) err = r.message } } }
    if (ask == null) {
        Says("Enviamos um código para o e-mail da sua conta. Com ele você cria uma senha nova.")
        OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail da conta") }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { send() }))
        Bad(if (left > 0) TOO_MANY else err); BigButton(if (left > 0) "Espere ${waitClock(left)}" else if (busy) "Enviando…" else "Enviar o código", Modifier.fillMaxWidth().padding(top = 18.dp), strong = left == 0, click = ::send)
        if (last != null && lastTo == email.trim().lowercase()) TextButton({ ask = last; err = null }, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Já tenho o código", color = Ink) }
    } else {
        Says("Se existe uma conta com ${email.trim()}, o código chega em alguns minutos. Olhe também no spam. Ele vale por 15 minutos.")
        CodeField(code, false, { code = it }); PasswordField(pass, { pass = it }, "Senha nova", Modifier.fillMaxWidth().padding(top = 10.dp), "Pelo menos 8 caracteres", ::save)
        Bad(err); BigButton(if (busy) "Salvando…" else "Salvar e entrar", Modifier.fillMaxWidth().padding(top = 14.dp), click = ::save); if (left > 0) Text("Outro código só em ${waitClock(left)}", Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp), color = Soft, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) else Again(sent, ::send)
        TextButton({ ask = null; err = null }, Modifier.fillMaxWidth()) { Text("Usar outro e-mail", color = Ink) } }
    TextButton(back, Modifier.fillMaxWidth()) { Text("Voltar", color = Ink) } }

/** Confirmar o e-mail da conta com o código que chega nele. */
@Composable fun ConfirmMail(account: Account, close: () -> Unit) = Sheet("Confirmar e-mail", close) { val scope = rememberCoroutineScope()
    var ask by rememberSaveable { mutableStateOf<String?>(null) }; var sent by rememberSaveable { mutableIntStateOf(0) }; var code by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    var fix by rememberSaveable { mutableStateOf(false) }; var email by rememberSaveable { mutableStateOf(account.email.orEmpty()) }; var pass by remember { mutableStateOf("") }
    LaunchedEffect(code, email, pass) { err = null }
    fun send() { if (busy) return; busy = true; scope.launch { val r = account.sendCode(); busy = false; if (!r.ok) err = r.message else if (r.obj?.optBoolean("confirmado") == true) { account.sync(); close() } else { ask = r.obj?.optString("pedido"); code = ""; sent++; err = null } } }
    fun check() { if (busy) return; if (code.length < 6) { err = "Digite os 6 números do código."; return }; busy = true; scope.launch { val r = account.confirmCode(ask!!, code); busy = false; if (r.ok) close() else err = r.message } }
    fun change() { if (busy) return; if (email.isBlank() || pass.isEmpty()) { err = "Preencha o e-mail certo e a sua senha."; return }; busy = true; scope.launch { val r = account.fixEmail(email.trim(), pass); busy = false; if (r.ok) { fix = false; ask = null; pass = ""; err = null } else err = r.message } }
    if (fix) {
        Says("Escreva o e-mail certo. É com ele que você vai entrar daqui para a frente.")
        OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail certo") }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
        PasswordField(pass, { pass = it }, "Sua senha", Modifier.fillMaxWidth().padding(top = 10.dp), done = ::change); Bad(err)
        BigButton(if (busy) "Salvando…" else "Salvar o e-mail", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::change); TextButton({ fix = false; err = null }, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Voltar", color = Ink) }
    } else {
        if (ask == null) { Says("Vamos enviar um código para ${account.email}."); Bad(err); BigButton(if (busy) "Enviando…" else "Enviar o código", Modifier.fillMaxWidth().padding(top = 4.dp), click = ::send) }
        else { Says("O código foi para ${account.email}. Olhe também no spam. Ele vale por 15 minutos."); CodeField(code, true, { code = it }, ::check); Bad(err)
            BigButton(if (busy) "Conferindo…" else "Confirmar", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::check); Again(sent, ::send) }
        TextButton({ fix = true; err = null }, Modifier.fillMaxWidth()) { Text("O e-mail está errado", color = Ink) } } }

private const val TOO_MANY = "Você já pediu o código várias vezes. Para proteger a conta, é preciso esperar um pouco."

/** Trocar o e-mail da conta: a senha, o código no endereço novo e pronto. Até lá, vale o e-mail de antes. */
@Composable fun ChangeMail(account: Account, close: () -> Unit) = Sheet("Trocar o e-mail", close) { val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var ask by rememberSaveable { mutableStateOf<String?>(null) }; var code by rememberSaveable { mutableStateOf("") }; var sent by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }; var done by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(email, pass, code) { err = null }
    fun send() { if (busy) return; if (email.isBlank() || pass.isEmpty()) { err = "Preencha o e-mail novo e a sua senha."; return }; busy = true; scope.launch { val r = account.changeEmail(email.trim(), pass); busy = false; if (r.ok) { ask = r.obj?.optString("pedido"); code = ""; sent++; err = null } else err = r.message } }
    fun check() { if (busy) return; if (code.length < 6) { err = "Digite os 6 números do código."; return }; busy = true; scope.launch { val r = account.confirmEmail(ask!!, code); busy = false; if (r.ok) done = true else err = r.message } }
    if (done) { Says("Pronto! A partir de agora, entre com ${account.email}."); BigButton("Fechar", Modifier.fillMaxWidth(), click = close) }
    else if (account.noPassword) { Says("Você entra com Google ou Apple. Crie uma senha primeiro; depois volte aqui para trocar o e-mail."); BigButton("Entendi", Modifier.fillMaxWidth(), click = close) }
    else if (ask == null) {
        Says("Hoje a conta usa ${account.email}. Enviamos um código para o endereço novo, para confirmar que ele é seu.")
        OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail novo") }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
        PasswordField(pass, { pass = it }, "Sua senha", Modifier.fillMaxWidth().padding(top = 10.dp), done = ::send); Bad(err)
        BigButton(if (busy) "Enviando…" else "Enviar o código", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::send)
    } else {
        Says("O código foi para ${email.trim()}. Olhe também no spam. Ele vale por 15 minutos."); CodeField(code, true, { code = it }, ::check); Bad(err)
        BigButton(if (busy) "Conferindo…" else "Trocar o e-mail", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::check)
        Again(sent) { if (pass.isEmpty()) ask = null; send() }
        TextButton({ ask = null; err = null }, Modifier.fillMaxWidth()) { Text("Usar outro endereço", color = Ink) } } }

/** O técnico corrige o e-mail ou põe uma senha nova na conta que criou para o atleta. */
@Composable internal fun AthleteAccess(account: Account, m: Member, name: String, close: () -> Unit, say: (String) -> Unit) = Sheet("Acesso de $name", close) { val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf(m.email.orEmpty()) }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(email, pass) { err = null }
    fun save() { if (busy) return; val e = email.trim().takeIf { !it.equals(m.email, true) }; val p = pass.takeIf { it.isNotEmpty() }
        err = if (email.isBlank()) "Preencha o e-mail." else if (e == null && p == null) "Mude o e-mail ou escreva uma senha nova." else if (p != null && p.length < 8) "A senha precisa ter pelo menos 8 caracteres." else null
        if (err == null) { busy = true; scope.launch { val r = account.athleteAccount(m.id, e, p); busy = false; if (r.ok) { close(); say(if (p != null) "Pronto. Passe a senha nova para $name: ela não vai no e-mail." else "Pronto. $name agora entra com ${email.trim()}.") } else err = r.message } } }
    Says("Você criou esta conta. Quando o atleta confirmar o e-mail ou trocar a senha, só ele muda.")
    OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail do atleta") }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
    PasswordField(pass, { pass = it }, "Senha nova", Modifier.fillMaxWidth().padding(top = 10.dp), "Deixe em branco para manter a atual", ::save); Bad(err)
    BigButton(if (busy) "Salvando…" else "Salvar", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::save) }

/** Aviso de e-mail sem confirmar. No início ([home]) dá para deixar para depois, a não ser que uma compra esteja esperando. */
@Composable fun MailCard(account: Account, modifier: Modifier = Modifier, home: Boolean = true) { var open by rememberSaveable { mutableStateOf(false) }
    if (open && account.unconfirmed) ConfirmMail(account) { open = false }
    if (!account.unconfirmed || (home && account.mailLater && !account.boughtWaiting)) return
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.5.dp, Ball, RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text(if (account.boughtWaiting) "Sua compra chegou" else "Confirme o seu e-mail", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text(if (account.boughtWaiting) "Confirme que ${account.email} é seu para liberar o plano." else "Assim você recupera a conta se esquecer a senha, e as suas compras entram nela.", Modifier.padding(top = 2.dp), color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { BigButton("Confirmar", Modifier.weight(1f)) { open = true }; if (home && !account.boughtWaiting) BigButton("Depois", Modifier.weight(1f), strong = false) { account.later() } } } }
