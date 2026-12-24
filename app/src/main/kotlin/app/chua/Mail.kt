package app.chua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
@Composable private fun Bad(t: String?) { if (t != null) Text(t, Modifier.padding(top = 10.dp), color = Miss, fontSize = 15.sp, lineHeight = 20.sp) }
@Composable private fun CodeField(code: String, last: Boolean, set: (String) -> Unit, done: () -> Unit = {}) = OutlinedTextField(code, { set(it.filter(Char::isDigit).take(6)) }, Modifier.fillMaxWidth(), label = { Text("Código de 6 números") }, singleLine = true, shape = RoundedCornerShape(14.dp),
    textStyle = TextStyle(fontSize = 22.sp, letterSpacing = 6.sp, fontWeight = FontWeight.SemiBold), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (last) ImeAction.Done else ImeAction.Next), keyboardActions = KeyboardActions(onDone = { done() }))
/** Pedir outro código: espera um minuto, para o primeiro ter tempo de chegar. */
@Composable private fun Again(sent: Int, click: () -> Unit) { var left by remember(sent) { mutableIntStateOf(60) }; LaunchedEffect(sent) { while (left > 0) { delay(1000); left-- } }
    TextButton(click, Modifier.fillMaxWidth().padding(top = 6.dp), enabled = left == 0) { Text(if (left > 0) "Pedir outro código em $left s" else "Pedir outro código") } }

/** Esqueci a senha: o código chega no e-mail e a senha nova já entra na conta. */
@Composable fun Forgot(account: Account, start: String, back: () -> Unit) { val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf(start) }; var ask by rememberSaveable { mutableStateOf<String?>(null) }; var sent by rememberSaveable { mutableIntStateOf(0) }
    var code by rememberSaveable { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(email, code, pass) { err = null }
    fun send() { if (busy) return; if (email.isBlank()) { err = "Preencha o e-mail."; return }; busy = true; scope.launch { val r = account.forgot(email.trim()); busy = false; if (r.ok) { ask = r.obj?.optString("pedido"); code = ""; sent++; err = null } else err = r.message } }
    fun save() { if (busy) return; err = if (code.length < 6) "Digite os 6 números do código." else if (pass.length < 8) "A senha precisa ter pelo menos 8 caracteres." else null
        if (err == null) { busy = true; scope.launch { val r = account.newPassword(ask!!, code, pass); busy = false; if (!r.ok) err = r.message } } }
    if (ask == null) {
        Says("Enviamos um código para o e-mail da sua conta. Com ele você cria uma senha nova.")
        OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail da conta") }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { send() }))
        Bad(err); BigButton(if (busy) "Enviando…" else "Enviar o código", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::send)
    } else {
        Says("Se existe uma conta com ${email.trim()}, o código chega em alguns minutos. Olhe também no spam. Ele vale por 15 minutos.")
        CodeField(code, false, { code = it }); PasswordField(pass, { pass = it }, "Senha nova", Modifier.fillMaxWidth().padding(top = 10.dp), "Pelo menos 8 caracteres", ::save)
        Bad(err); BigButton(if (busy) "Salvando…" else "Salvar e entrar", Modifier.fillMaxWidth().padding(top = 14.dp), click = ::save); Again(sent, ::send)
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

/** Aviso de e-mail sem confirmar. No início ([home]) dá para deixar para depois, a não ser que uma compra esteja esperando. */
@Composable fun MailCard(account: Account, modifier: Modifier = Modifier, home: Boolean = true) { var open by rememberSaveable { mutableStateOf(false) }
    if (open && account.unconfirmed) ConfirmMail(account) { open = false }
    if (!account.unconfirmed || (home && account.mailLater && !account.boughtWaiting)) return
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.5.dp, Ball, RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text(if (account.boughtWaiting) "Sua compra chegou" else "Confirme o seu e-mail", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text(if (account.boughtWaiting) "Confirme que ${account.email} é seu para liberar o plano." else "Assim você recupera a conta se esquecer a senha, e as suas compras entram nela.", Modifier.padding(top = 2.dp), color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { BigButton("Confirmar", Modifier.weight(1f)) { open = true }; if (home && !account.boughtWaiting) BigButton("Depois", Modifier.weight(1f), strong = false) { account.later() } } } }
