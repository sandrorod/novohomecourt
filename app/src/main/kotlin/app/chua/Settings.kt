package app.chua

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** As páginas dos Ajustes. */
enum class Page(val title: String, val icon: Ic) {
    PLAYERS("Jogadores", Ic.PEOPLE), PLANS("Treinos do time", Ic.LIST), ACCOUNT("Conta e plano", Ic.USER), PAYMENTS("Pagamentos", Ic.CARD), DATA("Privacidade e dados", Ic.SHIELD),
    TRAINING("Durante o treino", Ic.TUNE), RECORDING("Gravação de vídeo", Ic.CAMERA), HELP("Como posicionar o celular", Ic.HELP), ABOUT("Sobre o app", Ic.INFO)
}

@Composable private fun Line(icon: Ic, title: String, value: String? = null, last: Boolean = false, end: @Composable () -> Unit = { Glyph(Ic.NEXT, Soft, 18) }, click: (() -> Unit)?) = Column {
    Row(Modifier.fillMaxWidth().then(if (click != null) Modifier.clickable(onClick = click) else Modifier).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, Soft, 22); Text(title, Modifier.weight(1f).padding(start = 14.dp, end = 10.dp), fontSize = 16.sp)
        if (value != null) Text(value, Modifier.padding(end = 6.dp).widthIn(max = 150.dp), color = Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); end() }
    if (!last) HorizontalDivider(Modifier.padding(start = 50.dp), color = Rule) }
@Composable private fun Pack(title: String, content: @Composable ColumnScope.() -> Unit) { Text(title, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium); Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card), content = content) }

@Composable internal fun SettingsTab(store: Store, account: Account, open: MutableState<Page?>, offers: () -> Unit, plan: (Planning) -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var edit by remember { mutableStateOf<Player?>(null) }; var dress by remember { mutableStateOf<Player?>(null) }; var adding by remember { mutableStateOf(false) }
    var page by open; val coach = account.signedIn && account.admin
    if (page == Page.PLANS && !coach) page = null
    BackHandler(page != null) { page = null }
    key(page) { TabPage { val at = page
        if (at == null) {
            Head("Ajustes")
            val me = if (coach) null else store.player
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable { page = Page.ACCOUNT }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (me != null) Avatar(me.look, Modifier.size(52.dp), "Visual de ${me.name}") { dress = me } else Box(Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).background(Raised), Alignment.Center) { Glyph(Ic.PEOPLE, Ink, 26) }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(me?.name ?: account.teamName?.takeIf { it.isNotBlank() } ?: "Time", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(account.email ?: "Sem conta neste celular", color = Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(store.plan.let { if (it.tierAt() == Tier.FREE) "Plano grátis" else it.name }, color = Ball, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                Glyph(Ic.NEXT, Soft, 18) }
            Pack(if (coach) "Time" else "Treino") {
                if (coach) { Line(Ic.PEOPLE, "Atletas", "${store.trainers().size} ativos") { page = Page.PLAYERS }; Line(Ic.LIST, Page.PLANS.title, "${account.plans.size}") { page = Page.PLANS } } else Line(Ic.PEOPLE, "Jogador") { page = Page.PLAYERS }
                Line(Ic.TUNE, Page.TRAINING.title) { page = Page.TRAINING }; Line(Ic.CAMERA, Page.RECORDING.title, last = true) { page = Page.RECORDING } }
            Pack("Conta") { Line(Ic.USER, Page.ACCOUNT.title, account.invites.size.takeIf { it > 0 }?.let { if (it == 1) "1 convite" else "$it convites" }) { page = Page.ACCOUNT }
                if (account.signedIn) Line(Ic.CARD, Page.PAYMENTS.title) { page = Page.PAYMENTS }; Line(Ic.SHIELD, Page.DATA.title, last = true) { page = Page.DATA } }
            Pack("Aplicativo") {
                Line(Ic.THEME, "Aparência", end = { ThemeIcons(store.light) { store.light = it } }, click = null)
                if (account.signedIn) Line(Ic.BELL, "Avisos de mensagens", if (MessageJob.allowed(ctx)) "Ligados" else "Desligados") { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
                Line(Ic.HELP, Page.HELP.title) { page = Page.HELP }; Line(Ic.INFO, Page.ABOUT.title, BuildConfig.VERSION_NAME, last = true) { page = Page.ABOUT } }
        } else {
            Head(if (at == Page.PLAYERS && coach) "Atletas" else at.title, { page = null }) { when (at) {
                Page.PLAYERS -> if (coach) AddIcon("Adicionar atleta") { adding = true } else if (store.seatsLeft() > 0) AddIcon("Adicionar jogador") { edit = Player(0, "", 170) }
                Page.PLANS -> AddIcon("Criar treino") { plan(Planning()) }; else -> Unit } }
            when (at) {
                Page.PLAYERS -> PlayersSection(store, account, adding, { adding = false }, { dress = it }) { edit = it }
                Page.PLANS -> PlansSection(account, store, plan)
                Page.ACCOUNT -> { InviteCards(account); AccountSection(store, account, offers) }
                Page.PAYMENTS -> PaymentsPage(account)
                Page.DATA -> { Section("Câmera e treinos") { Text("As imagens são analisadas no celular e não são enviadas para lugar nenhum. O vídeo só fica guardado se você tocar em Gravar treino, e vai para a galeria do próprio celular. Com a conta ligada, só os números dos treinos (cestas, pontos, arcos) vão para a sua conta, para você ver em outro celular e o técnico acompanhar.", color = Soft, fontSize = 15.sp, lineHeight = 21.sp); if (!account.signedIn) LegalLinks() }
                    if (account.signedIn) DataSection(account) }
                Page.TRAINING -> { Section("Na tela") { Toggle("Arco da bola", store.showArc, { store.showArc = it }, "Desenha a trajetória do arremesso"); Toggle("Histórico de arcos", store.arcHistory, { store.arcHistory = it }, "Mantém na tela os arcos dos últimos $ARCS arremessos"); Toggle("Esqueleto do jogador", store.showSkeleton, { store.showSkeleton = it }, "Linhas sobre o corpo. Gasta mais bateria") }
                    Section("Som") { Toggle("Voz", store.voice, { store.voice = it }, "Ordens dos exercícios e próxima posição"); Toggle("Efeitos", store.sound, { store.sound = it }, "Rede, aro, fogo, apito e buzina") }
                    Section("Câmera") { Toggle("Câmera de lado", store.sideView, { store.sideView = it }, "Ligue se o celular filma da lateral da quadra. Muda o cálculo do mapa e libera a medida dos ângulos") } }
                Page.RECORDING -> Section("Sons que entram no vídeo") { Toggle("Voz", store.recVoice, { store.recVoice = it }); Toggle("Rede e aro", store.recNet, { store.recNet = it }, "Cesta, ferro e bola longe")
                    Toggle("Fogo", store.recFire, { store.recFire = it }, "Quando a sequência pega fogo e quando apaga"); Toggle("Apito, buzina e contagem", store.recCall, { store.recCall = it }, "Início, fim, troca de lugar e relógio")
                    Text("Vale mesmo com a voz ou os efeitos desligados no treino.", Modifier.padding(top = 4.dp), color = Soft, fontSize = 13.sp) }
                Page.HELP -> Section("Antes de arremessar") { for (t in listOf("Use um tripé ou apoie o celular firme.", "Enquadre o aro, a tabela e o arremessador, com espaço acima do aro para o arco.", "Quanto maior o aro na imagem, melhor a contagem.", "Evite sol direto na lente.")) Row(Modifier.padding(vertical = 6.dp)) { Glyph(Ic.CHECK, Ball, 20); Text(t, Modifier.padding(start = 12.dp), fontSize = 15.sp, lineHeight = 21.sp) } }
                Page.ABOUT -> { Section("Versão") { Text("Chuá ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Text("Compilação ${BuildConfig.VERSION_CODE}", color = Soft, fontSize = 13.sp); LegalLinks() }
                    Section("Inteligência artificial") { Text("A bola, o aro e os movimentos são reconhecidos por inteligência artificial dentro do celular. Ela pode errar: no fim do treino, toque no arremesso para corrigir.", color = Soft, fontSize = 15.sp, lineHeight = 21.sp) }
                    Section("Licenças") { Text("Jetpack Compose, CameraX e ONNX Runtime (Apache 2.0 e MIT). ML Kit (Google). Corpo do personagem: MakeHuman (CC0). Movimentos: CMU Graphics Lab Motion Capture. Modelo de visão: Element-Detect-Basketball, feito com Ultralytics YOLOv8 (AGPL-3.0).", color = Soft, fontSize = 13.sp) } }
            }
        }
    } }
    dress?.let { p -> LookEditor(p, { lk -> store.savePlayer(p.copy(look = lk)); dress = null; scope.launch { account.savePlayer(p.copy(look = lk)) } }) { dress = null } }
    edit?.let { p -> var name by remember(p) { mutableStateOf(p.name) }; var num by remember(p) { mutableStateOf("${p.look.number}") }; var h by remember(p) { mutableStateOf("${p.heightCm}") }; val cm = h.toIntOrNull()
        AlertDialog({ edit = null }, { TextButton({ val look = p.look.copy(number = num.toInt()); if (p.id == 0L) store.addPlayer(name.trim(), cm!!).let { store.savePlayer(it.copy(look = look)); store.select(it) } else { val np = p.copy(name = name.trim(), heightCm = cm!!, look = look); store.savePlayer(np); scope.launch { account.savePlayer(np) } }; edit = null }, enabled = name.isNotBlank() && num.isNotEmpty() && cm != null && cm in 80..250) { Text("Salvar") } },
            dismissButton = { TextButton({ edit = null }) { Text("Cancelar") } }, title = { Text(if (p.id == 0L) "Novo jogador" else "Editar jogador") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome e sobrenome") }, singleLine = true)
                OutlinedTextField(num, { num = it.filter(Char::isDigit).take(2) }, label = { Text("Número da camisa") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, label = { Text("Altura em cm") }, supportingText = { Text("Usada para medir o salto") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) } }) }
}
