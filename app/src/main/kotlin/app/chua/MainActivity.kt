package app.chua

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sqrt

class ChuaApp : Application() { val store by lazy { Store(this) }
    /** Uma só para o app e para a busca de mensagens em segundo plano. */
    val account by lazy { Account(store) }
    // O aviso pode acordar o app fechado: o Firebase precisa estar pronto antes de qualquer tela.
    override fun onCreate() { super.onCreate(); if (account.signedIn) Push.start(this, account.pushConfig) } }

private sealed interface Screen {
    data object Tabs : Screen
    data class Shoot(val drill: Drill, val players: List<Player>, val video: Uri? = null) : Screen
    data class Intro(val drill: Drill, /** O treino do técnico de que ele faz parte. */ val plan: CoachPlan? = null) : Screen
    data class Guide(val drill: Drill) : Screen
    data object Messages : Screen
    data class Moves(val drill: Drill, val video: Uri? = null, val round: Int = 0) : Screen
    data class Detail(val id: Long, /** De onde se veio, para voltar ao mesmo lugar. */ val from: Screen = Tabs) : Screen
    data class Story(val id: Long, val from: Screen) : Screen
    data class Past(val drill: Drill, val from: Screen = Tabs) : Screen
    data class Plans(val from: Screen = Tabs) : Screen
}

class MainActivity : ComponentActivity() {
    /** A mensagem tocada na notificação, até a tela abrir. */
    private var tapped by mutableStateOf<Long?>(null)
    private fun read(i: Intent?) { i?.getLongExtra(MessageJob.EXTRA, 0L)?.takeIf { it > 0 }?.let { tapped = it; i.removeExtra(MessageJob.EXTRA) } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); read(i) }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val store = (application as ChuaApp).store; if (b == null) read(intent)
        if (BuildConfig.TEST) TestFlags.cut = intent.hasExtra("corte"); if (BuildConfig.TEST) TestFlags.rec = intent.hasExtra("grava")
        // Só na versão de teste: abre um treino direto, com um vídeo no lugar da câmera.
        val test = if (BuildConfig.TEST) intent.getStringExtra("treino")?.let { d -> val v = intent.getStringExtra("video")?.let(Uri::parse); val k = Drills.byId(d); if (k.warm != null) Screen.Guide(k) else if (k.mode == null) Screen.Shoot(k, listOf(store.player), v) else Screen.Moves(k, v) } else null
        if (BuildConfig.TEST) Drills.all.forEach { it.demo() } // um treino novo sem demonstração própria para o app aqui, na versão de teste
        if (BuildConfig.TEST && intent.hasExtra("exemplos")) { val rnd = kotlin.random.Random(4); fun one(id: String, n: Int, rate: Float): Long { val d = Drills.byId(id); val ses = store.startSession(store.player.id, id); val l = List(n) { rnd.nextFloat() < rate }
                l.forEachIndexed { i, m -> val sp = if (d.route.isNotEmpty()) d.route[i / (d.perSpot ?: 5) % d.route.size] else Spot.entries[rnd.nextInt(Spot.entries.size)]; val w = 9f + rnd.nextFloat() * 3; val end = if (m) 0f else .6f; val top = 4f + rnd.nextFloat() * 1.6f; val x = (.5f - sp.x) * 14.2f + rnd.nextFloat() * .5f; val y = sp.y * 11f - 1f + rnd.nextFloat() * .4f
                    val sid = store.addShot(ses, SavedShot(0, i * 2600L, m, sp, 50f, 44f, 3.9f, List(15) { k -> val q = k / 14f; (-w * (1 - q) + end * q) to (3.4f * (1 - q) - top * 4 * q * (1 - q)) }, x, y)); store.setPlace(sid, sp, x, y) }
                store.endSession(ses, if (d.contest) 70 else 372, if (d.contest) app.chua.core.Contest.score(l).toFloat() else null); return ses }
            val c = one("tres_pontos", 25, .64f); val f = one("livre", 40, .6f); val e = store.startSession(store.player.id, "burpee"); store.endSession(e, 60, 132f, "burpees|18;melhor sequência|11"); android.util.Log.i("Chua", "exemplos $c $f $e") }
        // Conferência das demonstrações, seis por vez: am start ... -e demos 0
        val sheet = if (BuildConfig.TEST) intent.getStringExtra("demos")?.toInt() else null
        if (sheet != null) { setContent { ChuaTheme { Column(Modifier.fillMaxSize()) { Drills.all.drop(sheet * 6).take(6).chunked(2).forEach { l -> Row(Modifier.weight(1f)) { l.forEach { d -> Box(Modifier.weight(1f)) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .74f, foot = .84f, full = true); Text(d.name, Modifier.align(Alignment.BottomStart).padding(6.dp), Color.White, fontSize = 13.sp) } } } } } } }; return }
        val ask = if (BuildConfig.TEST) intent.getStringExtra("intro")?.let { Screen.Intro(Drills.byId(it)) } ?: intent.getStringExtra("story")?.let { Screen.Story(it.toLong(), Screen.Tabs) } else null
        setContent { Root(store, test ?: ask, tapped) { tapped = null } }
    }
}

@Composable private fun Root(store: Store, first: Screen?, tapped: Long?, tappedDone: () -> Unit) {
    val ctx = LocalContext.current; val coach = remember { Coach(ctx, store) }; DisposableEffect(Unit) { onDispose { coach.close() } }
    // Conta: plano, time e treinos sobem e descem sozinhos enquanto houver internet.
    val app = ctx.applicationContext as ChuaApp; val account = app.account
    LaunchedEffect(account.token, account.mustAccept) { while (account.signedIn) { account.sync(); MessageJob.announce(app, account); delay(30_000) } }
    // Com o app na tela, uma conexão fica esperando: a mensagem aparece assim que é enviada.
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(account.token, account.mustAccept) { life.repeatOnLifecycle(Lifecycle.State.STARTED) { var rest = 2_000L
        while (account.signedIn) { if (account.awaitMessages()) { rest = 2_000L; MessageJob.announce(app, account) } else { delay(rest); rest = minOf(rest * 2, 30_000L) } } } }
    LaunchedEffect(account.token, account.pushConfig) { if (account.signedIn && Push.start(app, account.pushConfig)) Push.register(account) }
    // Avisos: explica, pede a permissão uma vez, depois de entrar na conta, e liga a busca de mensagens em segundo plano.
    var askNotify by remember { mutableStateOf(false) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(account.signedIn, account.mustAccept, account.pushConfig) { if (account.signedIn) { MessageJob.schedule(app, account); if (!account.mustAccept && !MessageJob.allowed(app) && store.text("pediu_avisos") == null) { askNotify = true } } else MessageJob.cancel(app) }
    var message by remember { mutableStateOf<Message?>(null) }
    var block by remember { mutableStateOf<Block?>(null) }
    // Técnico montando um treino (com o atleta escolhido já marcado).
    var planning by remember { mutableStateOf<Planning?>(null) }
    var screen by remember { mutableStateOf(first ?: Screen.Tabs) }; var tab by remember { mutableIntStateOf(0) }
    val aba = remember { mutableStateOf<Page?>(null) } // página aberta nos Ajustes: fora do key(light), para trocar o tema sem sair dela
    // Guardados aqui, fora das telas: ao voltar de um treino, a lista está no mesmo ponto em que ficou.
    val keep = remember { Keep() }
    // O boneco dos exercícios usa o visual do jogador escolhido.
    val look = store.player.look; SideEffect { Athlete.look = look }
    var pending by remember { mutableStateOf<Screen?>(null) }; var denied by remember { mutableStateOf(false) }; var rival by remember { mutableStateOf<Drill?>(null) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> asked = false; if (ok) pending?.let { screen = it } else denied = true; pending = null }
    fun withCamera(s: Screen) { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) screen = s else pending = s }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) screen = Screen.Shoot(Drills.shooting.first(), listOf(store.player), u) }
    /** O que fazer depois de escolher o atleta no aviso. */
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun start(d: Drill, plan: CoachPlan? = null) { store.blocked(d)?.let { block = it; after = { start(d, plan) }; return }; store.next = null
        // O treino pode ter mudado enquanto a apresentação estava aberta: vale o de agora.
        plan?.let { p -> val now = account.plansFor(store.player).firstOrNull { it.id == p.id }; if (now != null && d.id in now.drills) { val (w, no) = account.work(now, d, store.player); if (no != null) { block = no; return }; store.next = w?.let { d.id to it } } }
        if (d.warm != null) screen = Screen.Guide(d) else if (d.mode != null) withCamera(Screen.Moves(d)) else if (d.duel) rival = d else withCamera(Screen.Shoot(d, listOf(store.player))) }
    fun video() { store.blocked(Drills.shooting.first())?.let { block = it; after = { video() }; return }; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    fun open(d: Drill) { screen = Screen.Intro(d) }
    LaunchedEffect(tapped, account.messages, account.signedIn) { val id = tapped ?: return@LaunchedEffect; if (!account.signedIn) { tappedDone(); return@LaunchedEffect }
        val m = account.messages.firstOrNull { it.id == id } ?: run { account.loadMessages(); account.messages.firstOrNull { it.id == id } }; message = m ?: message; tappedDone() }

    // A câmera fica sempre no escuro; fora dela vale o tema escolhido. Trocar o tema refaz as telas, mas listas e período continuam em [keep].
    val light = store.light && screen !is Screen.Shoot && screen !is Screen.Moves && screen !is Screen.Guide; Pal.light = light
    val act = ctx as? ComponentActivity
    LaunchedEffect(light) { act?.enableEdgeToEdge(if (light) SystemBarStyle.light(0, 0) else SystemBarStyle.dark(0), if (light) SystemBarStyle.light(0, 0) else SystemBarStyle.dark(0)) }
    key(light) { ChuaTheme {
    // Sem conta, o app abre em entrar ou criar conta. Um treino em andamento nunca é interrompido.
    val gate = account.enabled && !account.signedIn && screen == Screen.Tabs
    LaunchedEffect(gate) { if (gate) { tab = 0; aba.value = null } } // quem entra começa pelo início
    if (gate) WelcomeScreen(store, account) else if (account.signedIn && account.mustAccept && screen == Screen.Tabs) TermsScreen(account) else when (val s = screen) {
        is Screen.Shoot -> key(s) { ShootScreen(s.drill, s.players, s.video, store, coach) { id -> screen = if (id == null) Screen.Tabs else Screen.Detail(id) } }
        is Screen.Intro -> { BackHandler { screen = Screen.Tabs }; IntroScreen(store, s.drill, { screen = Screen.Tabs }, { screen = Screen.Past(s.drill, s) }) { start(s.drill, s.plan) } }
        is Screen.Guide -> key(s) { WarmScreen(s.drill, store.player, store, coach) { screen = Screen.Tabs } }
        is Screen.Messages -> { LaunchedEffect(account.signedIn) { if (!account.signedIn) screen = Screen.Tabs }; BackHandler { screen = Screen.Tabs }; Page { MessagesScreen(account, { screen = Screen.Tabs }) { message = it } } }
        is Screen.Moves -> key(s) { BodyScreen(s.drill, store.player, s.video, store, coach, { screen = s.copy(round = s.round + 1) }, { screen = Screen.Past(s.drill) }, { screen = Screen.Story(it, Screen.Tabs) }) { screen = Screen.Tabs } }
        is Screen.Detail -> { BackHandler { screen = s.from }; Page { DetailScreen(store, s.id, { screen = Screen.Story(s.id, s) }) { screen = s.from } } }
        is Screen.Plans -> { BackHandler { screen = s.from }; Page { PlansScreen(store, account) { screen = s.from } } }
        is Screen.Story -> { BackHandler { screen = s.from }; StoryScreen(store, s.id) { screen = s.from } }
        is Screen.Past -> { BackHandler { screen = s.from }; val sc = rememberScrollState(); Page(sc) { PastScreen(store, s.drill, sc, { screen = s.from }) { screen = Screen.Detail(it, s) } } }
        Screen.Tabs -> { val side = wide(); Scaffold(containerColor = Ground, bottomBar = {
            if (!side) NavigationBar(containerColor = Card) { listOf("Treinar", "Histórico", "Evolução", "Ajustes").forEachIndexed { i, t ->
                NavigationBarItem(tab == i, { if (tab == i) aba.value = null; tab = i }, { TabIcon(i, tab == i) }, label = { Text(t) }, colors = NavigationBarItemDefaults.colors(indicatorColor = Raised, selectedTextColor = Ink, unselectedTextColor = Soft)) } }
        }) { p -> Row(Modifier.padding(p)) {
            if (side) NavigationRail(containerColor = Card) { Spacer(Modifier.weight(1f)); listOf("Treinar", "Histórico", "Evolução", "Ajustes").forEachIndexed { i, t ->
                NavigationRailItem(tab == i, { if (tab == i) aba.value = null; tab = i }, { TabIcon(i, tab == i) }, label = { Text(t) }, colors = NavigationRailItemDefaults.colors(indicatorColor = Raised, selectedTextColor = Ink, unselectedTextColor = Soft)) }; Spacer(Modifier.weight(1f)) }
            when (tab) {
            0 -> TrainTab(store, account, { planning = Planning(preselect = account.memberOf(store.player)?.id) }, keep, ::open, { d, p -> screen = Screen.Intro(d, p) }, { screen = Screen.Messages }, { start(Drills.shooting.first()) }, { screen = Screen.Past(Drills.shooting.first()) }) { video() }
            1 -> HistoryTab(store, keep) { screen = Screen.Detail(it) }
            2 -> ProgressTab(store); else -> SettingsTab(store, account, aba, { screen = Screen.Plans() }) { planning = it } } } } }
    }
    if (!gate) planning?.let { PlanEditor(account, it) { planning = null } }
    if (!gate && !account.mustAccept && screen !is Screen.Shoot && screen !is Screen.Moves && screen !is Screen.Guide) message?.let { MessageSheet(account, it) { message = null } }
    block?.let { b -> if (b.choose) ChooseDialog(b, store, { block = null }, { block = null; tab = 3; aba.value = Page.PLAYERS; screen = Screen.Tabs }) { p -> store.select(p); block = null; after?.invoke() } else BlockDialog(b, { block = null }) { block = null; screen = Screen.Plans(screen) } }
    if (account.kicked) AlertDialog({ account.kicked = false }, { TextButton({ account.kicked = false }) { Text("Entendi") } }, title = { Text("Conta aberta em outro celular") },
        text = { Text("Sua conta só fica aberta em um celular por vez. Os treinos deste aparelho continuam salvos aqui; entre de novo em Ajustes, Conta, para voltar a usá-la neste celular.") })
    // O motivo vem antes do pedido do Android.
    if (pending != null && !asked) AlertDialog({ pending = null }, { TextButton({ asked = true; ask.launch(Manifest.permission.CAMERA) }) { Text("Continuar") } }, dismissButton = { TextButton({ pending = null }) { Text("Agora não") } },
        title = { Text("Ligar a câmera") }, text = { Text("O app usa a câmera para ver a bola, o aro e os seus movimentos, e contar por você. A imagem é analisada no celular e não é enviada para ninguém.") })
    if (askNotify && screen == Screen.Tabs) AlertDialog({}, { TextButton({ askNotify = false; store.putText("pediu_avisos", "1"); notify.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Continuar") } }, dismissButton = { TextButton({ askNotify = false; store.putText("pediu_avisos", "1") }) { Text("Agora não") } },
        title = { Text("Avisos no celular") }, text = { Text("Avisamos quando chega uma mensagem sobre a sua conta, o seu plano ou o app. Nada de propaganda de terceiros. Dá para desligar nos Ajustes.") })
    if (denied) AlertDialog({ denied = false }, { TextButton({ denied = false; ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }) { Text("Abrir ajustes") } },
        dismissButton = { TextButton({ denied = false }) { Text("Agora não") } }, title = { Text("O app precisa da câmera") }, text = { Text("É por ela que os arremessos são contados. As imagens não saem do celular.") })
    rival?.let { d -> val others = store.trainers().filter { it.id != store.player.id }
        AlertDialog({ rival = null }, { TextButton({ rival = null }) { Text("Cancelar") } }, title = { Text("Contra quem?") }, text = { Column {
            if (others.isEmpty()) Text("Cadastre outro jogador na aba Ajustes para jogar um duelo.")
            for (o in others) TextButton({ rival = null; withCamera(Screen.Shoot(d, listOf(store.player, o))) }) { Text(o.name) } } }) }
    } }
}

@Composable private fun TabIcon(i: Int, on: Boolean) { val c = if (on) Ball else Soft
    Canvas(Modifier.size(24.dp)) { val u = size.width / 24; val w = 2 * u; val st = androidx.compose.ui.graphics.drawscope.Stroke(w)
        when (i) {
            0 -> { drawCircle(c, 9 * u, style = st); drawLine(c, Offset(3 * u, 12 * u), Offset(21 * u, 12 * u), w); drawLine(c, Offset(12 * u, 3 * u), Offset(12 * u, 21 * u), w) }
            1 -> for (k in 0..2) { drawCircle(c, 1.6f * u, Offset(4 * u, (6 + 6 * k) * u)); drawLine(c, Offset(9 * u, (6 + 6 * k) * u), Offset(21 * u, (6 + 6 * k) * u), w) }
            2 -> { drawLine(c, Offset(3 * u, 18 * u), Offset(9 * u, 12 * u), w); drawLine(c, Offset(9 * u, 12 * u), Offset(14 * u, 15 * u), w); drawLine(c, Offset(14 * u, 15 * u), Offset(21 * u, 6 * u), w) }
            else -> { drawLine(c, Offset(3 * u, 8 * u), Offset(21 * u, 8 * u), w); drawLine(c, Offset(3 * u, 16 * u), Offset(21 * u, 16 * u), w); drawCircle(c, 3 * u, Offset(8 * u, 8 * u)); drawCircle(c, 3 * u, Offset(16 * u, 16 * u)) }
        } } }

/** Onde cada lista parou e o período escolhido no histórico. */
class Keep { val train = ScrollState(0); val trainSide = ScrollState(0); val rows = Group.entries.associateWith { androidx.compose.foundation.lazy.LazyListState() }
    val history = androidx.compose.foundation.lazy.LazyListState(); var from by mutableStateOf<LocalDate?>(null); var to by mutableStateOf<LocalDate?>(null); var more by mutableIntStateOf(10)
    /** No time: de quem é o histórico mostrado. Nulo segue quem está escolhido para treinar. */ var who by mutableStateOf<Long?>(null) }

@Composable private fun Page(scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().background(Ground).safeDrawingPadding(), Alignment.TopCenter) { Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(scroll).padding(horizontal = 18.dp).padding(bottom = 24.dp), content = content) }
@Composable internal fun TabPage(content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) { val sc = rememberScrollState(); CompositionLocalProvider(LocalScroll provides sc) { Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(sc).padding(horizontal = 18.dp).padding(bottom = 24.dp), content = content) } }
/** Moldura de uma seção dos Ajustes: título, ações à direita na mesma linha e o conteúdo. */
@Composable fun Section(title: String, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Rule, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); actions() }
        content() }
@Composable private fun H(t: String) = Text(t, Modifier.padding(top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)

/** Cartaz de um treino: a cena ocupa tudo e o nome fica embaixo. */
@Composable private fun Poster(d: Drill, stars: Int, go: () -> Unit) = Column(Modifier.width(156.dp).clickable(onClick = go)) {
    Box(Modifier.fillMaxWidth().height(196.dp).clip(Round)) {
        Scene(d, Modifier.fillMaxSize(), scale = .82f, foot = .88f)
        Row(Modifier.align(Alignment.TopStart).padding(8.dp).background(Glass, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (d.seconds != null) Canvas(Modifier.padding(end = 5.dp).size(12.dp, 14.dp)) { val c = Offset(size.width / 2, size.height * .58f); val r = size.width * .42f; val w = 1.4.dp.toPx(); drawCircle(Lime, r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w)); drawLine(Lime, c, c + Offset(r * .45f, -r * .45f), w); drawLine(Lime, Offset(c.x, 0f), Offset(c.x, c.y - r), w) }
            Text(if (d.contest) "${d.seconds} s" else d.length, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
    }
    Text(d.name, Modifier.padding(top = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp)
    Row(verticalAlignment = Alignment.CenterVertically) { Text(d.level, color = Soft, fontSize = 13.sp); if (d.stars.isNotEmpty() && stars > 0) Stars(stars, 10, Modifier.padding(start = 8.dp)) }
}

@Composable private fun TrainTab(store: Store, account: Account, plan: () -> Unit, keep: Keep, open: (Drill) -> Unit, work: (Drill, CoachPlan) -> Unit, messages: () -> Unit, shoot: () -> Unit, past: () -> Unit, video: () -> Unit) {
    val pl = store.player; val p = remember(store.version, pl) { Progress(store, pl) }; val free = Drills.shooting.first(); val side = wide()
    val greet = @Composable { m: Modifier -> Row(m, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(LocalDate.now().format(if (side) DAY else TODAY).replaceFirstChar { it.uppercase() }, color = Soft, fontSize = 14.sp, maxLines = 1); Text(pl.name, style = MaterialTheme.typography.headlineLarge.let { if (pl.name.length > 12) it.copy(fontSize = 21.sp, lineHeight = 25.sp) else it }, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
        if (account.signedIn) { Bell(account.unread, messages); Spacer(Modifier.width(10.dp)) }
        if (pl.id != NOBODY.id) Row(Modifier.border(1.dp, Rule, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp)) { Mini("${p.dayStreak}", if (p.dayStreak == 1) "dia seguido" else "dias seguidos"); Mini("${p.allStars}", if (p.allStars == 1) "estrela" else "estrelas") } } }
    // A cena em cima e o texto embaixo: nada passa por cima do boneco, em nenhum tamanho de letra.
    val hero = @Composable { m: Modifier -> Column(m.clip(RoundedCornerShape(20.dp)).background(Card)) {
        Scene(free, if (side) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().height(236.dp), run = true, foot = .93f, scale = .86f)
        Column(Modifier.padding(horizontal = if (side) 14.dp else 18.dp).padding(top = if (side) 8.dp else 12.dp, bottom = if (side) 12.dp else 18.dp)) {
            Text("Arremesso livre", color = Ink, fontWeight = FontWeight.Bold, fontSize = if (side) 19.sp else 22.sp, letterSpacing = (-.2).sp)
            // Sempre em uma linha: em tela estreita ou letra grande, a letra diminui.
            if (!side) androidx.compose.foundation.text.BasicText(if (p.todayShots == 0) "A câmera conta cada cesta e cada erro" else "${p.todayShots} ${if (p.todayShots == 1) "arremesso" else "arremessos"} hoje", Modifier.padding(top = 2.dp), androidx.compose.ui.text.TextStyle(color = Soft), maxLines = 1, softWrap = false,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(9.sp, 16.sp, .25.sp))
            Row(Modifier.fillMaxWidth().padding(top = if (side) 8.dp else 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { BigButton("Arremessar", Modifier.weight(1.15f), click = shoot); BigButton(if (side) "Vídeo" else "Usar vídeo", Modifier.weight(1f), strong = false, click = video)
                Surface(past, Modifier.size(56.dp), shape = RoundedCornerShape(14.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Histórico do arremesso livre" }, Alignment.Center) { Glyph(Ic.HISTORY) } } }
        } } }
    val coach = @Composable { m: Modifier -> CoachPlansCard(account, store, pl, work, if (account.signedIn && account.admin) plan else null, m) }
    val lists = @Composable { pad: androidx.compose.ui.unit.Dp -> for ((i, g) in Group.entries.withIndex()) {
        Column(Modifier.padding(start = pad, end = pad, top = if (side && i == 0) 4.dp else 28.dp, bottom = 12.dp)) { Text(g.title, style = MaterialTheme.typography.titleLarge); Text(g.about, color = Soft, fontSize = 14.sp) }
        LazyRow(state = keep.rows.getValue(g), contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(Drills.all.filter { it.group == g && it.id != free.id }, { it.id }) { d -> Poster(d, p.stars(d)) { open(d) } } } } }
    if (side) Row(Modifier.fillMaxSize().padding(start = 14.dp)) {
        Column(Modifier.width(300.dp).fillMaxHeight().padding(vertical = 10.dp)) { greet(Modifier.padding(bottom = 10.dp)); hero(Modifier.fillMaxWidth().weight(1f)) }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(keep.trainSide).padding(top = 10.dp, bottom = 20.dp)) { InviteCards(account, Modifier.padding(horizontal = 18.dp)); coach(Modifier.padding(horizontal = 18.dp).padding(bottom = 6.dp)); lists(18.dp) }
    } else Column(Modifier.fillMaxSize().verticalScroll(keep.train).padding(bottom = 24.dp)) {
        greet(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)); InviteCards(account, Modifier.padding(horizontal = 18.dp)); hero(Modifier.padding(horizontal = 18.dp).fillMaxWidth()); coach(Modifier.padding(horizontal = 18.dp).padding(top = 16.dp)); lists(18.dp)
    }
}
@Composable private fun Mini(v: String, l: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) { Num(v, 18); Text(l, color = Soft, fontSize = 11.sp) }

/** Apresentação do treino antes da câmera: demonstração, como fazer e metas. */
@Composable private fun IntroScreen(store: Store, d: Drill, back: () -> Unit, past: () -> Unit, go: () -> Unit) {
    val p = remember(store.version) { Progress(store, store.player) }; val best = p.best(d); val side = wide()
    val title = @Composable { m: Modifier -> Column(m) { Text(d.group.title, color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text(d.name, color = Ink, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-.3).sp) } }
    val facts = @Composable { m: Modifier -> Column(m) {
        Text(d.about, Modifier.padding(top = 4.dp), fontSize = if (side) 15.sp else 17.sp, lineHeight = if (side) 20.sp else 24.sp)
        Row(Modifier.fillMaxWidth().padding(top = if (side) 10.dp else 18.dp)) { Stat(if (d.contest) "${d.seconds} s" else d.length, "duração", Modifier.weight(1f)); if (d.warm != null) Stat(d.warm.amount, if (d.warm.stage == 0) "em 4 etapas" else "Etapa ${d.warm.stage}", Modifier.weight(1.6f)) else { Stat(d.level, "nível", Modifier.weight(1f)); Stat(best?.let { "%.0f".format(it) } ?: "–", "seu recorde", Modifier.weight(1f)) } }
        if (d.stars.isNotEmpty()) Row(Modifier.padding(top = if (side) 10.dp else 18.dp).fillMaxWidth().background(Card, Round).padding(16.dp, if (side) 10.dp else 16.dp), Arrangement.SpaceBetween) { d.stars.forEachIndexed { i, v -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Stars(i + 1, 16); Num("$v", Big.ROW, if ((best ?: -1f) >= v) Gold else Ink, Modifier.padding(top = if (side) 2.dp else 8.dp)) } } }
        PastCard(store, d, Modifier.padding(top = 12.dp), past)
        if (d.warm != null) { WarmFacts(d.warm, d.steps); return@Column }
        val how = d.steps.ifEmpty { listOf("Apoie o celular firme, em pé ou deitado, com o aro e o arremessador na imagem.", "O app acha o aro sozinho e começa a contar. Com as linhas da quadra à vista, ele também marca de onde você arremessou.", "Arremesse. Acertos e erros são contados sozinhos, e o som avisa: rede quando entra, ferro quando bate no aro, vento quando passa longe.") }
        H("Como fazer")
        how.forEachIndexed { i, t -> Row(Modifier.padding(vertical = 8.dp)) { Box(Modifier.size(26.dp).border(1.5.dp, Rule, RoundedCornerShape(13.dp)), Alignment.Center) { Text("${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }; Text(t, Modifier.padding(start = 12.dp), fontSize = 16.sp, lineHeight = 22.sp) } } } }
    val out = @Composable { Box(Modifier.safeDrawingPadding().padding(14.dp)) { RoundIcon("Voltar", back, color = Glass) { val w = 2.5.dp.toPx(); drawLine(Color.White, Offset(size.width * .57f, size.height * .33f), Offset(size.width * .41f, size.height * .5f), w); drawLine(Color.White, Offset(size.width * .41f, size.height * .5f), Offset(size.width * .57f, size.height * .67f), w) } } }
    if (side) Row(Modifier.fillMaxSize().background(Ground)) {
        Box(Modifier.weight(1f).fillMaxHeight()) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .86f, foot = .88f, full = true); out() }
        Column(Modifier.weight(1.08f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)).padding(horizontal = 22.dp)) {
            Box(Modifier.weight(1f)) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 24.dp)) { title(Modifier); facts(Modifier) }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Ground)))) }
            BigButton("Começar", Modifier.fillMaxWidth().padding(bottom = 12.dp), click = go) }
    } else Box(Modifier.fillMaxSize().background(Ground)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp)) {
            Box(Modifier.fillMaxWidth().height(400.dp)) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .74f, foot = .84f, full = true)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.8f to Color.Transparent, 1f to Ground))) }
            title(Modifier.padding(horizontal = 20.dp)); facts(Modifier.padding(horizontal = 20.dp).widthIn(max = 640.dp))
        }
        out()
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Ground))).navigationBarsPadding().padding(20.dp)) { BigButton("Começar", Modifier.fillMaxWidth(), click = go) }
    }
}

private val TODAY = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "BR"))
/** Dia e hora em que o treino começou. */
val Session.moment: String get() = day.format(DAY).replaceFirstChar { it.uppercase() } + " às " + java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d 'de' MMM", Locale("pt", "BR"))
fun Session.headline() = when { Drills.byId(drill).warm != null -> clock(seconds); Drills.byId(drill).contest -> "%.0f pts".format(score ?: 0f); total > 0 -> "$made/$total"; drill == "salto" -> "%.0f cm".format(score); else -> "%.0f".format(score ?: 0f) }

@Composable private fun DetailScreen(store: Store, id: Long, story: () -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current; var tick by remember { mutableIntStateOf(0) }; var del by remember { mutableStateOf(false) }
    val shots = remember(tick, store.version) { store.shots(id) }
    val s = remember(tick, store.version) { store.players().flatMap { store.sessions(it.id) }.firstOrNull { it.id == id } } ?: return
    val made = shots.count { it.made }; var r = 0; val best = shots.maxOfOrNull { r = if (it.made) r + 1 else 0; r } ?: 0
    var share by remember { mutableStateOf(false) }
    fun text() { val d = Drills.byId(s.drill)
        val t = if (d.contest) "${d.name}: ${s.headline()}, $made de ${shots.size} bolas. Treinei com o Chuá." else if (shots.isEmpty()) "${d.name}: ${s.headline()}. Treinei com o Chuá." else "${d.name}: $made de ${shots.size} (${made * 100 / shots.size}%), melhor sequência de $best. Treinei com o Chuá."
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) }
    Head(Drills.byId(s.drill).name, back) { Box { TextButton({ share = true }) { Text("Compartilhar") }
        DropdownMenu(share, { share = false }) { DropdownMenuItem({ Text("Story com o resultado") }, { share = false; story() }); DropdownMenuItem({ Text("Só o texto") }, { share = false; text() }) } } }
    Text(s.moment, color = Soft); s.work?.let { Text("Treino do técnico: ${it.title}", Modifier.padding(top = 2.dp), color = Soft, fontSize = 14.sp) }
    BigButton("Criar story do resultado", Modifier.padding(top = 14.dp).fillMaxWidth(), click = story)
    if (shots.isEmpty()) { val d = Drills.byId(s.drill); val v = s.score ?: 0f
        if (d.stars.isNotEmpty()) Stars(d.starsFor(v), 28, Modifier.padding(top = 20.dp)); Num(if (d.warm != null) clock(v.toInt()) else "%.0f".format(v), Big.RESULT, Lime, Modifier.padding(top = 10.dp)); Text(if (d.warm != null) "de aquecimento" else if (d.mode == app.chua.core.Mode.JUMP) "centímetros" else "pontos", color = Soft)
        Facts(s.detail.split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 2 }?.let { it[0] to it[1] } }, Modifier.padding(top = 18.dp)) }
    else {
    val d = Drills.byId(s.drill); if (d.contest) ContestCard(store, shots, s.player)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
        Num(if (shots.isEmpty()) "–" else "${made * 100 / shots.size}%", Big.LIVE); Spacer(Modifier.width(16.dp))
        Stat("$made", "acertos", Modifier.weight(1f)); Stat("${shots.size - made}", "erros", Modifier.weight(1f)); Stat("$best", "seguidas", Modifier.weight(1f))
    }
    H("Arremesso por arremesso"); Text("Contou errado? Toque na marca para trocar.", color = Soft, fontSize = 14.sp)
    shots.chunked(8).forEach { row -> Row { row.forEach { x -> Canvas(Modifier.size(42.dp).clickable(onClickLabel = "Trocar") { store.setMade(x.id, !x.made); if (d.contest) store.rescore(id); tick++ }.semantics { contentDescription = if (x.made) "Acerto" else "Erro" }) { mark(x.made, center, 9.dp.toPx()) } } } }
    Legend()
    val map = @Composable { PlaceMap(shots) }
    map()
    if (shots.any { it.arc.size >= 4 }) { H("Arcos do treino"); ArcBoard(shots) }
    val ang = shots.mapNotNull { it.release }; val ent = shots.mapNotNull { it.entry }
    if (ang.size >= 2) { H("Ângulos"); val m = ang.average(); val sd = sqrt(ang.sumOf { (it - m) * (it - m) } / ang.size)
        Row(Modifier.fillMaxWidth()) { Stat("%.0f°".format(m), "saída média", Modifier.weight(1f)); Stat("±%.1f°".format(sd), "variação", Modifier.weight(1f)); Stat(if (ent.isEmpty()) "–" else "%.0f°".format(ent.average()), "entrada média", Modifier.weight(1f)) }
        Text("Medidos na imagem. Só valem com a câmera de lado para o arremesso.", Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.sp) }
    }
    TextButton({ del = true }, Modifier.padding(top = 18.dp), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Apagar treino") }
    if (del) AlertDialog({ del = false }, { TextButton({ del = false; store.deleteSessions(listOf(id)); back() }) { Text("Apagar") } }, dismissButton = { TextButton({ del = false }) { Text("Manter") } }, title = { Text("Apagar este treino?") }, text = { Text("Os arremessos dele saem das suas estatísticas. Não dá para desfazer.") })
}

/** Desafio de 3 pontos: carrinho por carrinho e a classificação entre os jogadores do aparelho. */
@Composable private fun ContestCard(store: Store, shots: List<SavedShot>, me: Long) {
    val made = shots.map { it.made }; val d = Drills.byId("tres_pontos"); val total = app.chua.core.Contest.score(made)
    Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) { Num("$total", Big.RESULT, Lime); Text("de ${app.chua.core.Contest.MAX} pontos", Modifier.padding(start = 10.dp, bottom = 10.dp), Soft); Spacer(Modifier.weight(1f)); Stars(d.starsFor(total.toFloat()), 24, Modifier.padding(bottom = 10.dp)) }
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().background(Card, Round).padding(horizontal = 16.dp, vertical = 8.dp)) {
        d.route.forEachIndexed { i, p -> val l = made.drop(i * 5).take(5); Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.label, Modifier.weight(1f), fontSize = 15.sp); Canvas(Modifier.size(110.dp, 20.dp).semantics { contentDescription = "${l.count { it }} de ${l.size}" }) { if (l.isNotEmpty()) rackBalls(l, Offset(0f, size.height / 2), size.width / 5) }
            Num("${app.chua.core.Contest.score(l)}", Big.ROW, if (l.isEmpty()) Soft else Ink, Modifier.width(34.dp).wrapContentWidth(Alignment.End)) } } }
    val table = remember(store.version) { store.players().mapNotNull { p -> Progress(store, p).best(d)?.let { p to it } }.sortedByDescending { it.second } }
    if (table.size > 1) { H("Classificação"); table.forEachIndexed { i, (p, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Num("${i + 1}º", Big.ROW, if (i == 0) Gold else Soft, Modifier.width(40.dp)); Text(p.name, Modifier.weight(1f), fontWeight = if (p.id == me) FontWeight.SemiBold else FontWeight.Normal); Num("%.0f".format(v), Big.ROW) } } }
}

@Composable private fun PlaceMap(shots: List<SavedShot>) {
    val spots = shots.filter { it.spot != null }.groupBy { it.spot!! }.mapValues { e -> e.value.count { it.made } to e.value.size }
    val dots = shots.filter { it.x != null && it.y != null }
    if (spots.isNotEmpty() || dots.isNotEmpty()) { H("Mapa de arremessos"); CourtMap(if (dots.isEmpty()) spots else emptyMap(), null, dots = dots)
        if (dots.isNotEmpty()) { Legend(); Text("Lugares estimados pela câmera. A margem costuma ser de meio metro a um metro e meio.", Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.sp); Facts(spots.entries.sortedByDescending { it.value.second }.map { it.key.label to "${it.value.first}/${it.value.second}" }, Modifier.padding(top = 12.dp).widthIn(max = 440.dp)) } }
}

@Composable private fun ProgressTab(store: Store) {
    val pl = store.player; val p = remember(store.version, pl) { Progress(store, pl) }
    TabPage {
        Head("Evolução")
        Row(Modifier.fillMaxWidth()) { Stat("${p.total}", "arremessos", Modifier.weight(1f)); Stat(if (p.total == 0) "–" else "${p.made * 100 / p.total}%", "acerto geral", Modifier.weight(1f)); Stat("${p.bestRun}", "melhor sequência", Modifier.weight(1f)) }
        H("Últimos 14 dias"); DaysChart(p)
        H("Notas")
        for ((n, v) in p.ratings) Column(Modifier.padding(vertical = 7.dp)) {
            Row { Text(n, Modifier.weight(1f)); Text(v?.toString() ?: "Treine para ver", fontWeight = FontWeight.SemiBold, color = if (v == null) Soft else Ink) }
            Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Rule)) { if (v != null) Box(Modifier.fillMaxWidth(v / 100f).fillMaxHeight().background(Ball, RoundedCornerShape(4.dp))) }
        }
        val spots = p.recent.filter { it.spot != null }.groupBy { it.spot!! }.mapValues { e -> e.value.count { it.made } to e.value.size }
        if (spots.isNotEmpty()) { H("De onde você acerta"); CourtMap(spots, null); Text("Últimos 200 arremessos", color = Soft, fontSize = 13.sp) }
        H("Medalhas")
        for ((n, how, got) in p.medals) Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).background(if (got) Lime else Rule), Alignment.Center) { if (got) Text("✓", color = Dark, fontWeight = FontWeight.Bold) }
            Column(Modifier.padding(start = 12.dp)) { Text(n, fontWeight = FontWeight.SemiBold, color = if (got) Ink else Soft); Text(how, color = Soft, fontSize = 14.sp) } }
    }
}

/** Acertos e erros por dia, empilhados. Toque num dia para ver os números. */
@Composable private fun DaysChart(p: Progress) {
    val today = LocalDate.now(); val days = (13 downTo 0).map { today.minusDays(it.toLong()) }
    val v = days.map { d -> p.sessions.filter { it.day == d }.let { l -> l.sumOf { it.made } to l.sumOf { it.total - it.made } } }
    val top = v.maxOf { it.first + it.second }; var sel by remember { mutableIntStateOf(13) }
    if (top == 0) { Text("Nenhum arremesso nesse período.", color = Soft); return }
    Text("${if (sel == 13) "Hoje" else days[sel].format(DAY)}: ${v[sel].first} ${if (v[sel].first == 1) "acerto" else "acertos"}, ${v[sel].second} ${if (v[sel].second == 1) "erro" else "erros"}", color = Soft)
    Row(Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp)) { v.forEachIndexed { i, (a, b) ->
        Canvas(Modifier.weight(1f).fillMaxHeight().background(if (i == sel) Raised else Color.Transparent, RoundedCornerShape(6.dp)).clickable { sel = i }.semantics { contentDescription = "${days[i].format(DAY)}: $a acertos, $b erros" }) {
            val w = minOf(size.width * .62f, 24.dp.toPx()); val x = (size.width - w) / 2; val k = (size.height - 6.dp.toPx()) / top; val rr = CornerRadius(4.dp.toPx()); val gap = 2.dp.toPx()
            val ha = a * k; val hb = b * k
            fun bar(y: Float, h: Float, c: Color, round: Boolean) { if (h <= 0f) return; if (round) { drawRoundRect(c, Offset(x, y), Size(w, h), rr); if (h > rr.y) drawRect(c, Offset(x, y + h / 2), Size(w, h / 2)) } else drawRect(c, Offset(x, y), Size(w, h)) }
            bar(size.height - ha, ha, Make, b == 0); bar(size.height - ha - hb, hb - if (a > 0) gap else 0f, Miss, true)
        } } }
    HorizontalDivider(color = Rule); Legend()
}
