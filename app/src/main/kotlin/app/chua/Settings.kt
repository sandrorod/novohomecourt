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

@Composable internal fun SettingsTab(store: Store, account: Account, open: MutableState<Page?>, offers: () -> Unit, plan: (Planning) -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var edit by remember { mutableStateOf<Player?>(null) }; var dress by remember { mutableStateOf<Player?>(null) }; var adding by remember { mutableStateOf(false) }
    var page by open; val coach = account.signedIn && account.admin
    if (page == Page.PLANS && !coach) page = null
    BackHandler(page != null) { page = null }
    key(page) { TabPage(page?.let { at -> { TopBar(if (at == Page.PLAYERS && coach) "Atletas" else at.title, { page = null }) { when (at) {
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
            when (at) {
                Page.PLAYERS -> PlayersSection(store, account, adding, { adding = false }, { dress = it }) { edit = it }
                Page.PLANS -> PlansSection(account, store, plan)
                Page.ACCOUNT -> { InviteCards(account); AccountSection(store, account, offers) }
                Page.PAYMENTS -> PaymentsPage(account)
                Page.DATA -> { Pack("Câmera e treinos") {
                        Line(Ic.CAMERA, "Imagens", note = "São analisadas no celular e não vão para lugar nenhum.", end = {}, click = null)
                        Line(Ic.PLAY, "Vídeos", note = "Só existem se você gravar, e ficam na galeria do celular.", end = {}, click = null)
                        Line(Ic.LIST, "Números dos treinos", last = true, note = "Cestas, pontos e arcos vão para a sua conta, para você e o seu técnico verem.", end = {}, click = null) }
                    DataSection(account) }
                Page.TRAINING -> { Pack("Na tela") { SwitchLine(Ic.ARC, "Arco da bola", store.showArc, { store.showArc = it }, "Desenha o caminho do arremesso"); SwitchLine(Ic.ARCS, "Histórico de arcos", store.arcHistory, { store.arcHistory = it }, "Mantém na tela os últimos $ARCS arremessos"); SwitchLine(Ic.BODY, "Esqueleto do jogador", store.showSkeleton, { store.showSkeleton = it }, "Linhas sobre o corpo. Gasta mais bateria", last = true) }
                    Pack("Som") { SwitchLine(Ic.VOICE, "Voz no treino", store.voice, { store.voice = it }, "Ordens dos exercícios e próxima posição"); SwitchLine(Ic.INFO, "Voz na explicação", store.introVoice, { store.introVoice = it }, "Conta como se faz cada exercício"); SwitchLine(Ic.NET, "Efeitos", store.sound, { store.sound = it }, "Rede, aro, fogo, apito e buzina", last = true) }
                    Pack("Câmera") { SwitchLine(Ic.SIDE, "Câmera de lado", store.sideView, { store.sideView = it }, "Para o celular na lateral da quadra. Acerta o mapa e mede os ângulos", last = true) } }
                Page.RECORDING -> { Pack("Sons que entram no vídeo") { SwitchLine(Ic.VOICE, "Voz", store.recVoice, { store.recVoice = it }, "Ordens dos exercícios"); SwitchLine(Ic.NET, "Rede e aro", store.recNet, { store.recNet = it }, "Cesta, ferro e bola longe")
                        SwitchLine(Ic.FIRE, "Fogo", store.recFire, { store.recFire = it }, "Quando a sequência acende e quando apaga"); SwitchLine(Ic.WHISTLE, "Apito e buzina", store.recCall, { store.recCall = it }, "Início, fim, troca de lugar e relógio", last = true) }
                    Text("Entram no vídeo mesmo com o som do treino desligado.", Modifier.padding(start = 4.dp, top = 10.dp), color = Soft, fontSize = 13.sp) }
                Page.HELP -> Pack("Antes de arremessar") { Line(Ic.TRIPOD, "Celular firme", note = "Use um tripé ou apoie bem o celular.", end = {}, click = null); Line(Ic.FRAME, "Aro e jogador na imagem", note = "Deixe espaço acima da tabela para o arco.", end = {}, click = null)
                    Line(Ic.NET, "Aro grande na tela", note = "Quanto maior o aro, melhor a contagem.", end = {}, click = null); Line(Ic.SUN, "Sem sol na lente", last = true, note = "Contra a luz, a câmera perde a bola.", end = {}, click = null) }
                Page.ABOUT -> { val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    Pack("Aplicativo") { Line(Ic.INFO, "Versão", BuildConfig.VERSION_NAME, end = {}, click = null); Line(Ic.CHIP, "Inteligência artificial", last = true, note = "Reconhece a bola, o aro e os movimentos dentro do celular. Ela pode errar: no fim do treino, toque no arremesso para corrigir.", end = {}, click = null) }
                    Pack("Documentos") { Line(Ic.FILE, "Termos de uso") { runCatching { uri.openUri("$SITE/termos.html") } }; Line(Ic.SHIELD, "Política de privacidade", last = true) { runCatching { uri.openUri("$SITE/privacidade.html") } } }
                    Pack("Licenças", pad = true) { Text("Jetpack Compose, CameraX e ONNX Runtime (Apache 2.0 e MIT). ML Kit (Google). Corpo do personagem: MakeHuman (CC0). Movimentos: CMU Graphics Lab Motion Capture. Modelo de visão: Element-Detect-Basketball, feito com Ultralytics YOLOv8 (AGPL-3.0).", color = Soft, fontSize = 13.sp, lineHeight = 18.sp) } }
            }
        }
    } }
    dress?.let { p -> LookEditor(p, { lk -> store.savePlayer(p.copy(look = lk)); dress = null; scope.launch { account.savePlayer(p.copy(look = lk)) } }) { dress = null } }
    edit?.let { p -> var name by remember(p) { mutableStateOf(p.name) }; var num by remember(p) { mutableStateOf("${p.look.number}") }; var h by remember(p) { mutableStateOf("${p.heightCm}") }; val cm = h.toIntOrNull()
        AlertDialog({ edit = null }, { TextButton({ val look = p.look.copy(number = num.toInt()); if (p.id == 0L) store.addPlayer(name.trim(), cm!!).let { store.savePlayer(it.copy(look = look)); store.select(it) } else { val np = p.copy(name = name.trim(), heightCm = cm!!, look = look); store.savePlayer(np); scope.launch { account.savePlayer(np) } }; edit = null }, enabled = name.isNotBlank() && num.isNotEmpty() && cm != null && cm in 80..250) { Text("Salvar") } },
            dismissButton = { TextButton({ edit = null }) { Text("Cancelar") } }, title = { Text(if (p.id == 0L) "Novo jogador" else "Editar jogador") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome e sobrenome") }, singleLine = true)
                NumberAndHeight(num, { num = it }, h) { h = it }; Text("A altura é usada para medir o salto.", color = Soft, fontSize = 13.sp) } }) }
}
