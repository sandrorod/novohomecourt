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
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** As páginas dos Ajustes. */
enum class Page(val title: String, val icon: Ic) {
    PLAYERS("Jogadores", Ic.PEOPLE), PLANS("Treinos do time", Ic.LIST), ACCOUNT("Conta e plano", Ic.USER), PAYMENTS("Pagamentos", Ic.CARD), DATA("Privacidade e dados", Ic.SHIELD),
    TRAINING("Durante o treino", Ic.TUNE), VOICE("Voz do treino", Ic.VOICE), RECORDING("Gravação de vídeo", Ic.CAMERA), HELP("Como posicionar o celular", Ic.HELP), ABOUT("Sobre o app", Ic.INFO)
}

@Composable internal fun SettingsTab(store: Store, account: Account, open: MutableState<Page?>, offers: () -> Unit, plan: (Planning) -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var edit by remember { mutableStateOf<Player?>(null) }; var dress by remember { mutableStateOf<Player?>(null) }; var adding by remember { mutableStateOf(false) }; var kit by remember { mutableStateOf(false) }; var mail by remember { mutableStateOf(false) }; var key by remember { mutableStateOf(false) }
    var page by open; val coach = account.signedIn && account.admin
    if (page == Page.PLANS && !coach) page = null
    fun back() { page = if (page == Page.VOICE) Page.TRAINING else null } // a voz abre de dentro de "Durante o treino"
    BackHandler(page != null) { back() }
    val top = androidx.compose.foundation.rememberScrollState() // os Ajustes voltam para onde estavam
    key(page) { TabPage(scroll = if (page == null) top else null, top = page?.let { at -> { TopBar(if (at == Page.PLAYERS && coach) "Atletas" else at.title, ::back) { when (at) {
            Page.PLAYERS -> if (coach) AddIcon("Adicionar atleta") { adding = true } else if (store.seatsLeft() > 0) AddIcon("Adicionar jogador") { edit = Player(0, "", 170) }
            Page.PLANS -> AddIcon("Criar treino") { plan(Planning()) }; else -> Unit } } } }) { val at = page
        if (at == null) {
            Head("Ajustes")
            val me = if (coach) null else store.player
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable { page = Page.ACCOUNT }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val pic = account.photo; if (pic != null) androidx.compose.foundation.Image(pic, if (coach) "Foto do time" else "Sua foto", Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else if (me != null) Avatar(me.look, Modifier.size(52.dp), "Visual de ${me.name}") { dress = me } else Box(Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).background(Raised), Alignment.Center) { Glyph(Ic.PEOPLE, Ink, 26) }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(me?.name ?: account.teamName?.takeIf { it.isNotBlank() } ?: "Time", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(account.email ?: "Sem conta neste celular", color = Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(store.plan.let { if (it.tierAt() == Tier.FREE) "Plano grátis" else it.name }, color = Ball, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                Glyph(Ic.NEXT, Soft, 18) }
            Duo({ Pack(if (coach) "Time" else "Treino") {
                if (coach) { Line(Ic.PEOPLE, "Atletas", store.trainers().size.let { if (it == 1) "1 ativo" else "$it ativos" }) { page = Page.PLAYERS }; Line(Ic.LIST, Page.PLANS.title, "${account.plans.size}") { page = Page.PLANS }; Line(Ic.SHIRT, "Uniforme do time", if (account.uniform == null) "Montar" else null) { kit = true } } else Line(Ic.PEOPLE, "Jogador") { page = Page.PLAYERS }
                Line(Ic.TUNE, Page.TRAINING.title) { page = Page.TRAINING }; Line(Ic.CAMERA, Page.RECORDING.title, last = true) { page = Page.RECORDING } } }, {
            Pack("Conta") { Line(Ic.USER, Page.ACCOUNT.title, account.invites.size.takeIf { it > 0 }?.let { if (it == 1) "1 convite" else "$it convites" }) { page = Page.ACCOUNT }
                if (account.signedIn) Line(Ic.CARD, Page.PAYMENTS.title) { page = Page.PAYMENTS }; Line(Ic.SHIELD, Page.DATA.title, last = true) { page = Page.DATA } } })
            Pack("Aplicativo") {
                Line(Ic.THEME, "Aparência", end = { ThemeIcons(store.light) { store.light = it } }, click = null)
                if (account.signedIn) Line(Ic.BELL, "Avisos de mensagens", if (MessageJob.allowed(ctx)) "Ligados" else "Desligados") { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
                Line(Ic.HELP, Page.HELP.title) { page = Page.HELP }; Line(Ic.INFO, Page.ABOUT.title, BuildConfig.VERSION_NAME, last = true) { page = Page.ABOUT } }
        } else {
            when (at) {
                Page.PLAYERS -> PlayersSection(store, account, adding, { adding = false }, { dress = it }) { edit = it }
                Page.PLANS -> PlansSection(account, store, plan)
                Page.ACCOUNT -> { InviteCards(account); MailCard(account, home = false); AccountSection(store, account, offers) }
                Page.PAYMENTS -> PaymentsPage(account)
                Page.DATA -> { Pack("Câmera e treinos") {
                        Line(Ic.CAMERA, "Imagens", note = "São analisadas no celular e não vão para lugar nenhum.", end = {}, click = null)
                        Line(Ic.PLAY, "Vídeos", note = "Só existem se você gravar, e ficam na galeria do celular.", end = {}, click = null)
                        Line(Ic.LIST, "Números dos treinos", last = true, note = "Cestas, pontos e arcos vão para a sua conta, para você e o seu técnico verem.", end = {}, click = null) }
                    DataSection(account) }
                Page.TRAINING -> Duo({ Pack("Na tela") { SwitchLine(Ic.ARC, "Arco da bola", store.showArc, { store.showArc = it }, "Desenha o caminho do arremesso"); SwitchLine(Ic.ARCS, "Histórico de arcos", store.arcHistory, { store.arcHistory = it }, "Mantém na tela os últimos $ARCS arremessos"); SwitchLine(Ic.BODY, "Esqueleto do jogador", store.showSkeleton, { store.showSkeleton = it }, "Linhas sobre o corpo. Gasta mais bateria"); SwitchLine(Ic.PLAY, "Personagem no canto", store.mini, { store.mini = it }, "Mostra o movimento enquanto você faz", last = true) }; Pack("Na cabeça de cada jogador, nos jogos de dois", pad = true) { PinPicker(store) } }, {
                    Pack("Som") { Line(Ic.VOICE, "Voz", store.voiceName.ifEmpty { "Do celular" }) { page = Page.VOICE }; SwitchLine(if (store.voice) Ic.VOICE else Ic.MUTE, "Voz no treino", store.voice, { store.voice = it }, "Ordens dos exercícios e próxima posição"); SwitchLine(Ic.PEOPLE, "Voz de apoio", store.cheer, { store.cheer = it }, "Incentiva no acerto e diz o que corrigir"); SwitchLine(Ic.INFO, "Voz na explicação", store.introVoice, { store.introVoice = it }, "Conta como se faz cada exercício"); SwitchLine(Ic.NET, "Efeitos", store.sound, { store.sound = it }, "Rede, aro, fogo, apito e buzina", last = true) }
                    Pack("Câmera") { SwitchLine(Ic.SIDE, "Câmera de lado", store.sideView, { store.sideView = it }, "Para o celular na lateral da quadra. Acerta o mapa e mede os ângulos", last = true) } })
                Page.VOICE -> VoicePage(store, account)
                Page.RECORDING -> { Pack("O que fica no vídeo dos arremessos", pad = true) { Pickers(listOf("Só os lances", "Treino inteiro"), if (store.recAll) 1 else 0) { store.recAll = it == 1 }; Text(if (store.recAll) "Sem corte, do começo ao fim. Cada 10 minutos ocupam uns 300 MB." else "De 1 segundo antes de a bola sair da mão até ela cair. O resto não ocupa espaço.", Modifier.padding(top = 12.dp), color = Soft, fontSize = 14.sp, lineHeight = 20.sp) }
                    Pack("Sons que entram no vídeo") { SwitchLine(Ic.VOICE, "Voz", store.recVoice, { store.recVoice = it }, "Ordens dos exercícios"); SwitchLine(Ic.NET, "Rede e aro", store.recNet, { store.recNet = it }, "Cesta, ferro e bola longe")
                        SwitchLine(Ic.FIRE, "Fogo", store.recFire, { store.recFire = it }, "Quando a sequência acende e quando apaga"); SwitchLine(Ic.WHISTLE, "Apito e buzina", store.recCall, { store.recCall = it }, "Início, fim, troca de lugar e relógio", last = true) }
                    Text("Entram no vídeo mesmo com o som do treino desligado.", Modifier.padding(start = 4.dp, top = 10.dp), color = Soft, fontSize = 13.sp) }
                Page.HELP -> Pack("Antes de arremessar") { Line(Ic.HELP, "Na horizontal", note = "Deitado, o celular mostra mais da quadra e o personagem fica num canto, sem cobrir você.", end = {}, click = null); Line(Ic.TRIPOD, "Celular firme", note = "Use um tripé ou apoie bem o celular.", end = {}, click = null); Line(Ic.FRAME, "Aro e jogador na imagem", note = "Deixe espaço acima da tabela para o arco.", end = {}, click = null)
                    Line(Ic.NET, "Aro grande na tela", note = "Quanto maior o aro, melhor a contagem.", end = {}, click = null); Line(Ic.SUN, "Sem sol na lente", last = true, note = "Contra a luz, a câmera perde a bola.", end = {}, click = null) }
                Page.ABOUT -> { val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    Pack("Aplicativo") { Line(Ic.INFO, "Versão", BuildConfig.VERSION_NAME, end = {}, click = null); Line(Ic.CHIP, "Inteligência artificial", last = true, note = "Reconhece a bola, o aro e os movimentos dentro do celular. Ela pode errar: no fim do treino, toque no arremesso para corrigir.", end = {}, click = null) }
                    Pack("Documentos") { Line(Ic.FILE, "Termos de uso") { runCatching { uri.openUri("$SITE/termos.html") } }; Line(Ic.SHIELD, "Política de privacidade", last = true) { runCatching { uri.openUri("$SITE/privacidade.html") } } }
                    Pack("Licenças", pad = true) { Text("Jetpack Compose, CameraX e ONNX Runtime (Apache 2.0 e MIT). ML Kit (Google). Corpo do personagem: MakeHuman (CC0). Movimentos: CMU Graphics Lab Motion Capture. Modelo de visão: Element-Detect-Basketball, feito com Ultralytics YOLOv8 (AGPL-3.0).", color = Soft, fontSize = 13.sp, lineHeight = 18.sp) } }
            }
        }
    } }
    if (kit) UniformEditor(account.teamName?.takeIf { it.isNotBlank() } ?: "Uniforme do time", account.uniform, store, { k -> account.saveUniform(k).let { if (it.ok) null else it.message } }) { kit = false }
    dress?.let { p -> LookEditor(p, account.uniform, { lk -> store.savePlayer(p.copy(look = lk)); dress = null; scope.launch { account.savePlayer(p.copy(look = lk)) } }) { dress = null } }
    if (mail) ChangeMail(account) { mail = false }; if (key) PasswordDialog(account) { key = false }
    edit?.let { p -> var name by remember(p) { mutableStateOf(p.name) }; var num by remember(p) { mutableStateOf("${p.look.number}") }; var h by remember(p) { mutableStateOf("${p.heightCm}") }; val cm = h.toIntOrNull()
        AlertDialog({ edit = null }, { TextButton({ val look = p.look.copy(number = num.toInt()); if (p.id == 0L) store.addPlayer(name.trim(), cm!!).let { store.savePlayer(it.copy(look = look)); store.select(it) } else { val np = p.copy(name = name.trim(), heightCm = cm!!, look = look); store.savePlayer(np); scope.launch { account.savePlayer(np) } }; edit = null }, enabled = name.isNotBlank() && num.isNotEmpty() && cm != null && cm in 80..250) { Text("Salvar") } },
            dismissButton = { TextButton({ edit = null }) { Text("Cancelar") } }, title = { Text(if (p.id == 0L) "Novo jogador" else "Editar jogador") },
            text = { Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome e sobrenome") }, singleLine = true)
                NumberAndHeight(num, { num = it }, h) { h = it }; Text("A altura é usada para medir o salto.", color = Soft, fontSize = 13.sp)
                // O jogador da conta: o acesso dela muda daqui também.
                if (p.id != 0L && account.signedIn && p.id == store.player.id) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Raised)) {
                    Line(Ic.USER, "Trocar o e-mail", note = account.email) { edit = null; mail = true }; Line(Ic.KEY, if (account.noPassword) "Criar uma senha" else "Trocar a senha", last = true) { edit = null; key = true } } } }) }
}

/** A voz do Técnico, gravada no servidor. O código é o antigo nome dela. */ const val TEC = "amigo-agil"

/** Escolha da voz que fala no treino: duas do próprio celular ou a do Técnico, gravada no servidor. */
@Composable private fun VoicePage(store: Store, account: Account) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<Pair<Boolean, List<VoiceOpt>>?>(null) }; var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf<String?>(null) }; var playing by remember { mutableStateOf<String?>(null) }
    val mp = remember { arrayOfNulls<android.media.MediaPlayer>(1) }
    // As vozes em português instaladas no celular (Google e outras). As "de rede" são as mais naturais e usam internet.
    var phone by remember { mutableStateOf<List<android.speech.tts.Voice>>(emptyList()) }
    val tts = remember { arrayOfNulls<android.speech.tts.TextToSpeech>(1) }
    DisposableEffect(Unit) {
        tts[0] = android.speech.tts.TextToSpeech(ctx.applicationContext) { ok -> if (ok == android.speech.tts.TextToSpeech.SUCCESS) phone = runCatching { tts[0]?.voices.orEmpty()
            .filter { it.locale.language == "pt" && !it.features.contains(android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy({ it.locale.country != "BR" }, { !it.isNetworkConnectionRequired }, { -it.quality }, { it.name })) }.getOrDefault(emptyList()) }
        onDispose { mp[0]?.release(); mp[0] = null; tts[0]?.shutdown() } }
    LaunchedEffect(Unit) { val r = account.voices(); if (r == null) failed = true else list = r }
    val sample = "Bora treinar! Cinco arremessos de cada lugar. Valendo!"
    fun stop() { mp[0]?.release(); mp[0] = null; tts[0]?.stop(); playing = null }
    fun listenPhone(v: android.speech.tts.Voice?, id: String) { stop(); val t = tts[0] ?: return; if (v != null) t.voice = v else t.setLanguage(java.util.Locale("pt", "BR")); playing = id
        t.speak(sample, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "amostra") }
    fun listen(v: VoiceOpt) { if (loading != null) return; stop(); loading = v.id; scope.launch {
        val f = account.voiceFile(v.id, sample, 30_000); loading = null
        if (f == null) { android.widget.Toast.makeText(ctx, "A voz não respondeu agora. Tente de novo.", android.widget.Toast.LENGTH_SHORT).show(); return@launch }
        playing = v.id; mp[0] = runCatching { android.media.MediaPlayer().apply { setDataSource(f.path); setOnCompletionListener { playing = null }; prepare(); start() } }.getOrNull() } }
    @Composable fun Ends(id: String, busy: Boolean, label: String, play: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
        if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Ball)
        else IconBtn(Ic.PLAY, "Ouvir $label", box = 40, fill = androidx.compose.ui.graphics.Color.Transparent, color = if (playing == id) Ball else Soft, click = play)
        Box(Modifier.size(28.dp), Alignment.Center) { if (store.voiceId == id) Glyph(Ic.CHECK, Ball, 20) } }
    // Só três opções: as duas primeiras do celular e a do Técnico. Quem tinha outra passa para a Voz 1.
    val two = phone.take(2)
    LaunchedEffect(two) { two.firstOrNull()?.let { v -> if (store.voiceId != TEC && two.none { "tts:${it.name}" == store.voiceId }) store.pickVoice("tts:${v.name}", "Voz 1") } }
    Pack("Vozes do celular") {
        if (two.isEmpty()) Line(null, "Voz 1", note = "Funciona sem internet", last = true, end = { Ends("", false, "Voz 1") { listenPhone(null, "") } }) { store.pickVoice("", ""); listenPhone(null, "") }
        two.forEachIndexed { i, v -> val id = "tts:${v.name}"; val name = "Voz ${i + 1}"
            Line(null, name, note = if (v.isNetworkConnectionRequired) "Natural, usa internet" else "Funciona sem internet", last = i == two.lastIndex, end = { Ends(id, false, name) { listenPhone(v, id) } }) { store.pickVoice(id, name); listenPhone(v, id) } } }
    val l = list
    Pack("Voz do LABS Mais Basquete") {
        when {
            failed -> Line(null, "Sem conexão agora", note = "Abra de novo com internet para ver esta voz.", last = true, end = {}, click = null)
            l == null -> Line(null, "Carregando…", last = true, end = {}, click = null)
            !l.first -> Line(null, "Ainda não disponível", note = "Será ligada em breve.", last = true, end = {}, click = null)
            !account.signedIn -> Line(Ic.USER, "Entre na sua conta", note = "Esta voz funciona com a conta do LABS Mais Basquete.", last = true, end = {}, click = null)
            else -> l.second.filter { it.id == TEC }.let { t -> t.forEachIndexed { i, v -> Line(null, v.name, note = "${v.style} · ${v.kind}", last = i == t.lastIndex, end = { Ends(v.id, loading == v.id, v.name) { listen(v) } }) { store.pickVoice(v.id, v.name); listen(v) } } }
        }
    }
    Text("Cada frase precisa de internet na primeira vez; depois fica guardada no celular.", Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
}
