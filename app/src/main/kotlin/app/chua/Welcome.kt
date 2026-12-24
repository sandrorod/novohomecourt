package app.chua

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private enum class Way { HOME, CREATE }
private val Night = Color(0xFF0B0D11)

/** Abertura do app sem conta: a foto enche a tela e os jeitos de entrar ficam embaixo, ao alcance do polegar. */
@Composable fun WelcomeScreen(store: Store, account: Account) {
    var way by rememberSaveable { mutableStateOf(Way.HOME) }; var login by rememberSaveable { mutableStateOf(false) }; val uri = LocalUriHandler.current; val social = account.social
    LaunchedEffect(login) { account.ways() } // de novo ao abrir o login: na abertura a internet pode não estar pronta
    BackHandler(way != Way.HOME || social != null) { way = Way.HOME; account.social = null }
    if (social != null) { Form(when (social.step) { Social.Step.NEW -> "Falta pouco"; else -> "Esta conta já existe" }, { account.social = null }) { if (social.step == Social.Step.NEW) NewAccount(store, account, social) else Link(account, social) }; return }
    if (way == Way.CREATE) { Form("Criar conta", { way = Way.HOME }) { NewAccount(store, account, null) { way = Way.HOME; login = true } }; return }
    if (login) LoginDialog(account, { login = false }) { login = false; way = Way.CREATE }

    val side = wide(); val last = account.lastWay ?: if (account.email != null) "email" else null
    @Composable fun enter(way: String, text: String, icon: Ic, fill: Color, ink: Color, click: () -> Unit) = Surface(click, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp), color = fill, contentColor = ink) {
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(icon, ink, 23); Box(Modifier.weight(1f).padding(horizontal = 12.dp)) { Fit(text, 16f, weight = FontWeight.SemiBold, min = 12f) }
            if (last == way) Text("Último acesso", Modifier.background(ink.copy(alpha = .12f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1) } }
    @Composable fun paper(text: String, page: String) = Text(text, Modifier.clickable { runCatching { uri.openUri("$SITE/$page") } }.padding(vertical = 12.dp), color = Color.White.copy(alpha = .78f), fontSize = 13.sp)
    val ways = @Composable { Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        account.socialError?.let { Text(it, Modifier.fillMaxWidth().background(Night.copy(alpha = .86f), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp), color = Color(0xFFFFB59A), fontSize = 15.sp) }
        if (account.entering) Text("Entrando…", Modifier.padding(vertical = 18.dp), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium) else {
            if (account.apple) enter("apple", "Continuar com a Apple", Ic.APPLE, Color.White, Color.Black) { runCatching { uri.openUri(account.socialUrl("apple")) } }
            if (account.google) enter("google", "Continuar com o Google", Ic.GOOGLE, Color.White, Color(0xFF1F1F1F)) { runCatching { uri.openUri(account.socialUrl("google")) } }
            val only = !account.apple && !account.google
            enter("criar", "Criar conta com e-mail", Ic.MAIL, if (only) Ball else Color(0xFF2A2E35), Color.White) { account.socialError = null; way = Way.CREATE }
            Row(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp)).clickable { account.socialError = null; login = true }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Já tenho conta", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (last == "email") Text("Último acesso", Modifier.padding(start = 10.dp).background(Color.White.copy(alpha = .14f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1) } }
        Row(Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(22.dp)) { paper("Termos de uso", "termos.html"); paper("Privacidade", "privacidade.html") } } }
    Box(Modifier.fillMaxSize().background(Night)) {
        Image(painterResource(R.drawable.entrada), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = if (side) Alignment.CenterStart else Alignment.TopCenter)
        Box(Modifier.fillMaxSize().background(if (side) Brush.horizontalGradient(.25f to Color.Transparent, .62f to Night) else Brush.verticalGradient(0f to Night.copy(alpha = .35f), .22f to Color.Transparent, .5f to Night.copy(alpha = .12f), .78f to Night.copy(alpha = .94f), 1f to Night)))
        val name = @Composable { Brand(56.dp) }
        if (side) Row(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) { Spacer(Modifier.weight(1f)); Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.Center) { name(); Spacer(Modifier.height(14.dp)); ways() } }
        else Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) { Spacer(Modifier.weight(1f)); Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) { name(); Spacer(Modifier.height(18.dp)) }; ways() }
    }
}

/** "Já tenho conta": o login num popup, por cima da abertura. */
@Composable private fun LoginDialog(account: Account, close: () -> Unit, create: () -> Unit) =
    androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var forgot by rememberSaveable { mutableStateOf<String?>(null) }
        Box(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp), Alignment.Center) {
            Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ground).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(if (forgot != null) "Esqueci a senha" else "Entrar", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); IconBtn(Ic.CLOSE, "Fechar", box = 44, fill = Color.Transparent, click = close) }
                Spacer(Modifier.height(10.dp)); forgot?.let { Forgot(account, it) { forgot = null } } ?: SignIn(account, create) { forgot = it } } } }

/** Uma página simples de formulário, com a volta no alto. */
@Composable private fun Form(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().imePadding(), Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(bottom = 24.dp)) { Head(title, back); content() } }
@Composable private fun Wrong(t: String?) { if (t != null) Text(t, Modifier.padding(top = 10.dp), color = Miss, fontSize = 15.sp, lineHeight = 20.sp) }

@Composable private fun SignIn(account: Account, create: () -> Unit, forgot: (String) -> Unit) { val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf(account.email.orEmpty()) }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    fun go() { if (busy) return; err = if (email.isBlank() || pass.isBlank()) "Preencha o e-mail e a senha." else null; if (err == null) { busy = true; scope.launch { val r = account.signIn(email.trim(), pass); busy = false; if (!r.ok) err = r.message } } }
    OutlinedTextField(email, { email = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
    PasswordField(pass, { pass = it }, "Senha", Modifier.fillMaxWidth().padding(top = 10.dp), done = ::go); Wrong(err); LaunchedEffect(email, pass) { err = null }
    BigButton(if (busy) "Entrando…" else "Entrar", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::go)
    if (account.mail) TextButton({ forgot(email.trim()) }, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Esqueci a senha") }
    TextButton(create, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Ainda não tenho conta", color = Ink) } }

/** Já havia conta com senha neste e-mail: a senha, uma vez, prova que é a mesma pessoa. */
@Composable private fun Link(account: Account, s: Social) { val scope = rememberCoroutineScope(); var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    fun go() { if (busy || pass.isEmpty()) return; busy = true; scope.launch { val r = account.finish(s.code, password = pass); busy = false; if (!r.ok) err = r.message } }
    Text("Digite a senha do LABS Mais Basquete de ${s.email}. É só desta vez.", color = Soft, fontSize = 16.sp, lineHeight = 22.sp)
    PasswordField(pass, { pass = it }, "Senha", Modifier.fillMaxWidth().padding(top = 14.dp), done = ::go); Wrong(err)
    BigButton(if (busy) "Entrando…" else "Entrar", Modifier.fillMaxWidth().padding(top = 18.dp), click = ::go)
    if (account.mail) { var lost by rememberSaveable { mutableStateOf(false) }; TextButton({ lost = true }, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Esqueci a senha") }; if (lost) Sheet("Esqueci a senha", { lost = false }) { Forgot(account, s.email) { lost = false } } } }

/** Conta nova. Com Google ou Apple ([s]), o e-mail já vem e não há senha. */
@Composable private fun NewAccount(store: Store, account: Account, s: Social?, have: (() -> Unit)? = null) { val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(s?.name?.take(40)?.ifBlank { null } ?: store.player.name.takeIf { it != "Jogador 1" }.orEmpty()) }; var email by rememberSaveable { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var h by rememberSaveable { mutableStateOf("${store.player.heightCm}") }
    val age = remember { Age() }; var ok by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    val shape = RoundedCornerShape(14.dp); val full = Modifier.fillMaxWidth()
    if (s != null) Text(s.email, Modifier.padding(bottom = 12.dp), color = Soft, fontSize = 16.sp)
    OutlinedTextField(name, { name = it.take(40) }, full, label = { Text("Nome e sobrenome") }, singleLine = true, shape = shape, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
    if (s == null) { OutlinedTextField(email, { email = it.take(80) }, full.padding(top = 10.dp), label = { Text("E-mail") }, singleLine = true, shape = shape, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
        PasswordField(pass, { pass = it }, "Senha", full.padding(top = 10.dp), "Pelo menos 8 caracteres") }
    OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, full.padding(top = 10.dp), label = { Text("Altura") }, suffix = { Text("cm", color = Soft) }, singleLine = true, shape = shape, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    AgeChoice(age, Modifier.padding(top = 14.dp)); Spacer(Modifier.height(8.dp)); Tick(ok, "Li e aceito os termos de uso e a política de privacidade.") { ok = it }; LegalLinks(); Wrong(err)
    LaunchedEffect(name, email, pass, h, ok, age.error) { err = null } // corrigiu o campo: o aviso sai
    BigButton(if (busy) "Criando…" else "Criar conta", full.padding(top = 16.dp)) { if (busy) return@BigButton; val cm = h.toIntOrNull()
        err = when { name.isBlank() -> "Diga o seu nome."; s == null && email.isBlank() -> "Preencha o e-mail."; s == null && pass.length < 8 -> "A senha precisa ter pelo menos 8 caracteres."; cm == null || cm !in 80..250 -> "Confira a altura, em centímetros."; age.error != null -> age.error; !ok -> "Marque que aceita os termos para criar a conta."; else -> null }
        if (err == null) { busy = true; scope.launch { val r = if (s == null) account.signUp(email.trim(), pass, name.trim(), cm!!, age.guardian) else account.finish(s.code, name = name.trim(), height = cm!!, guardian = age.guardian); busy = false; if (!r.ok) err = r.message } } }
    if (s == null) Text("Já comprou um plano? Use o mesmo e-mail da compra.", Modifier.padding(top = 14.dp), color = Soft, fontSize = 14.sp)
    if (have != null) TextButton(have, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Já tenho conta", color = Ink) } }
