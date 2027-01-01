package app.chua

import kotlin.math.roundToInt
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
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
    data class Shoot(val drill: Drill, val players: List<Player>, val video: Uri? = null, /** Treino com gravação ligada. */ val rec: Boolean = false, val xray: Boolean = false) : Screen
    /** Raio-X do arremesso: a entrada, um treino, um arremesso ou dois lado a lado. */
    data class Ray(val session: Long? = null, val shot: Long? = null, val other: Long? = null, /** A comparação foi aberta pelo resumo do treino, e volta para ele. */ val whole: Boolean = false) : Screen
    /** Raio-X com a câmera: grava primeiro, analisa depois. */ data class Film(val move: Boolean = false) : Screen
    /** Raio-X só do movimento, sem cesta na imagem. */ data class Move(val video: Uri) : Screen
    data class Intro(val drill: Drill, /** O treino do técnico de que ele faz parte. */ val plan: CoachPlan? = null, val from: Screen = Tabs) : Screen
    data class Guide(val drill: Drill, val video: Uri? = null, val round: Int = 0, val rec: Boolean = false, /** Sem câmera: o personagem conduz e nada é conferido. */ val blind: Boolean = false) : Screen
    data object Messages : Screen
    data object Shop : Screen
    data object Workouts : Screen
    data class Moves(val drill: Drill, val video: Uri? = null, val round: Int = 0, val rec: Boolean = false) : Screen
    data class Detail(val id: Long, /** De onde se veio, para voltar ao mesmo lugar. */ val from: Screen = Tabs) : Screen
    data class Story(val id: Long, val from: Screen) : Screen
    data class Past(val drill: Drill, val from: Screen = Tabs) : Screen
    data class Plans(val from: Screen = Tabs) : Screen
}

class MainActivity : ComponentActivity() {
    /** Volta do navegador depois de entrar com Google ou Apple: chua://entrar?codigo=… */
    private fun back(i: Intent?) { val u = i?.data ?: return; if (u.scheme != "chua" || u.host != "entrar") return; i.data = null
        (application as ChuaApp).account.run { App.scope.launch { returned(u.getQueryParameter("codigo"), u.getQueryParameter("erro")) } } }
    /** A mensagem tocada na notificação, até a tela abrir. */
    private var tapped by mutableStateOf<Long?>(null)
    private fun read(i: Intent?) { i?.getLongExtra(MessageJob.EXTRA, 0L)?.takeIf { it > 0 }?.let { tapped = it; i.removeExtra(MessageJob.EXTRA) } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); read(i); back(i) }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val store = (application as ChuaApp).store; if (b == null) { read(intent); back(intent) }
        if (b == null) runCatching { MessageJob.calm(this, (application as ChuaApp).account) }
        if (BuildConfig.TEST) TestFlags.cut = intent.hasExtra("corte"); TestFlags.calm = intent.hasExtra("calmo"); if (BuildConfig.TEST) TestFlags.rec = intent.hasExtra("grava")
        // Só na versão de teste: abre um treino direto, com um vídeo no lugar da câmera.
        val test = if (BuildConfig.TEST) intent.getStringExtra("treino")?.let { d -> val v = intent.getStringExtra("video")?.let(Uri::parse); val k = Drills.byId(d); if (k.warm != null) Screen.Guide(k, v, blind = v == null && intent.hasExtra("semcamera")) else if (intent.getStringExtra("raiox") == "2" && v != null) Screen.Move(v) else if (intent.hasExtra("raiox")) Screen.Shoot(k, listOf(store.player), v, xray = true) else if (k.mode == null) Screen.Shoot(intent.getStringExtra("segundos")?.toInt()?.let { k.ends(null, it) } ?: k, if (k.duel) (listOf(store.player) + store.trainers().filter { it.id != store.player.id } + Player(GUEST, "Convidado", 170)).take(2) else listOf(store.player), v) else Screen.Moves(k.at(intent.getStringExtra("segundos")?.toInt()), v) } else null
        if (BuildConfig.TEST) (Drills.all + Drills.closed).forEach { it.demo() } // um treino novo sem demonstração própria para o app aqui, na versão de teste
        if (BuildConfig.TEST && intent.hasExtra("exemplos")) { val rnd = kotlin.random.Random(4); fun one(id: String, n: Int, rate: Float): Long { val d = Drills.byId(id); val ses = store.startSession(store.player.id, id); val l = List(n) { rnd.nextFloat() < rate }
                l.forEachIndexed { i, m -> val sp = if (d.route.isNotEmpty()) d.route[i / (d.perSpot ?: 5) % d.route.size] else Spot.entries[rnd.nextInt(Spot.entries.size)]; val w = 9f + rnd.nextFloat() * 3; val end = if (m) 0f else .6f; val top = 4f + rnd.nextFloat() * 1.6f; val x = (.5f - sp.x) * 14.2f + rnd.nextFloat() * .5f; val y = sp.y * 11f - 1f + rnd.nextFloat() * .4f
                    val sid = store.addShot(ses, SavedShot(0, i * 2600L, m, sp, 50f, 44f, 3.9f, List(15) { k -> val q = k / 14f; (-w * (1 - q) + end * q) to (3.4f * (1 - q) - top * 4 * q * (1 - q)) }, x, y)); store.setPlace(sid, sp, x, y) }
                store.endSession(ses, if (d.contest) 70 else 372, if (d.contest) app.chua.core.Contest.score(l).toFloat() else null); return ses }
            val c = one("tres_pontos", 25, .64f); val f = one("livre", 40, .6f); val e = store.startSession(store.player.id, "burpee"); store.endSession(e, 60, 132f, "burpees|18;melhor sequência|11"); android.util.Log.i("Chua", "exemplos $c $f $e") }
        // Conferência das capas paradas, dezesseis por vez: am start ... -e capas 0
        val covers = if (BuildConfig.TEST) intent.getStringExtra("capas")?.toInt() else null
        if (covers != null) { setContent { ChuaTheme { Column(Modifier.fillMaxSize().background(Ground).statusBarsPadding().padding(6.dp), Arrangement.spacedBy(4.dp)) { Drills.all.drop(covers * 16).take(16).chunked(4).forEach { l -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { l.forEach { d -> Poster(d, 0, Modifier.weight(1f)) {} } } } } } }; return }
        // Conferência das demonstrações, seis por vez: am start ... -e demos 0
        val sheet = if (BuildConfig.TEST) intent.getStringExtra("demos")?.toInt() else null
        if (sheet != null) { setContent { ChuaTheme { Column(Modifier.fillMaxSize()) { Drills.all.drop(sheet * 6).take(6).chunked(2).forEach { l -> Row(Modifier.weight(1f)) { l.forEach { d -> Box(Modifier.weight(1f)) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .74f, foot = .84f, full = true); Text(d.name, Modifier.align(Alignment.BottomStart).padding(6.dp), Color.White, fontSize = 13.sp) } } } } } } }; return }
        val ask = if (BuildConfig.TEST) intent.getStringExtra("intro")?.let { Screen.Intro(Drills.byId(it)) } ?: intent.getStringExtra("story")?.let { Screen.Story(it.toLong(), Screen.Tabs) } else null
        // Só na versão de teste, com o servidor de teste: am start ... --es entrar email,senha
        val key = if (BuildConfig.TEST) intent.getStringExtra("entrar")?.split(",") else null
        if (key != null) (application as ChuaApp).let { a -> kotlinx.coroutines.MainScope().launch { a.account.signIn(key[0], key[1]) } }
        setContent { Root(store, test ?: ask, tapped) { tapped = null } }
    }
}

@Composable private fun Root(store: Store, first: Screen?, tapped: Long?, tappedDone: () -> Unit) {
    val ctx = LocalContext.current; val coach = remember { Coach(ctx, store) }; DisposableEffect(Unit) { onDispose { coach.close() } }
    // Conta: plano, time e treinos sobem e descem sozinhos enquanto houver internet.
    val app = ctx.applicationContext as ChuaApp; val account = app.account
    remember(coach) { coach.cloud = { t, wait -> account.voiceFile(store.voiceId, t, wait) }; 0 }
    LaunchedEffect(account.token, account.mustAccept) { while (account.signedIn) { account.sync(); MessageJob.announce(app, account, true)
        account.permits(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED, if (android.os.Build.VERSION.SDK_INT >= 33) MessageJob.allowed(app) else null); delay(30_000) } }
    // Com o app na tela, uma conexão fica esperando: a mensagem aparece assim que é enviada.
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(account.token, account.mustAccept) { life.repeatOnLifecycle(Lifecycle.State.STARTED) { var rest = 2_000L
        while (account.signedIn) { if (account.awaitMessages()) { rest = 2_000L; MessageJob.announce(app, account, true) } else { delay(rest); rest = minOf(rest * 2, 30_000L) } } } }
    LaunchedEffect(account.token, account.pushConfig) { if (account.signedIn && Push.start(app, account.pushConfig)) Push.register(account) }
    // Avisos: explica, pede a permissão uma vez, depois de entrar na conta, e liga a busca de mensagens em segundo plano.
    var askNotify by remember { mutableStateOf(false) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(account.signedIn, account.mustAccept, account.pushConfig) { if (account.signedIn) { MessageJob.schedule(app, account); if (!account.mustAccept && !MessageJob.allowed(app) && store.text("pediu_avisos") == null) { askNotify = true } } else MessageJob.cancel(app) }
    var message by remember { mutableStateOf<Message?>(null) }
    // Apagada para todo mundo no painel: some daqui também, mesmo aberta.
    LaunchedEffect(account.messages) { message?.let { m -> if (account.messages.none { it.id == m.id }) message = null } }
    // Mensagem flash: abre sozinha, na tela inteira, assim que a pessoa não está treinando nem montando nada.
    var flash by remember { mutableStateOf<Message?>(null) }
    LaunchedEffect(account.messages) { flash?.let { m -> if (account.messages.none { it.id == m.id }) flash = null } }
    var block by remember { mutableStateOf<Block?>(null) }
    LaunchedEffect(store.spent) { if (store.spent > 0) account.sendUses() }
    // Técnico montando um treino (com o atleta escolhido já marcado).
    var planning by remember { mutableStateOf<Planning?>(null) }
    var screen by remember { mutableStateOf(first ?: Screen.Tabs) }; var tab by remember { mutableIntStateOf(0) }
    val aba = remember { mutableStateOf<Page?>(null) } // página aberta nos Ajustes: fora do key(light), para trocar o tema sem sair dela
    // Guardados aqui, fora das telas: ao voltar de um treino, a lista está no mesmo ponto em que ficou.
    val keep = remember { Keep() }
    // O boneco dos exercícios usa o visual do jogador escolhido.
    val look = store.player.look; val coachOn = store.player.id == NOBODY.id; SideEffect { Athlete.look = look; Athlete.coach = coachOn }
    // De onde se abriu o exercício: ao sair dele, volta-se para lá, no mesmo ponto da lista.
    var origin by remember { mutableStateOf<Screen>(Screen.Tabs) }
    var pending by remember { mutableStateOf<Screen?>(null) }; var denied by remember { mutableStateOf(false) }; var rival by remember { mutableStateOf<Drill?>(null) }; /** Show de drible esperando a escolha do tempo. */ var timing by remember { mutableStateOf<Drill?>(null) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> asked = false; val g = pending as? Screen.Guide; if (ok) pending?.let { screen = it } else if (g != null) screen = g.copy(blind = true) else denied = true; pending = null }
    fun withCamera(s: Screen) { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) screen = s else pending = s }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) screen = Screen.Shoot(Drills.shooting.first(), listOf(store.player), u) }
    /** 1 contra 1 por um vídeo da galeria: primeiro o vídeo, depois quem são os dois. */ var clip by remember { mutableStateOf<Uri?>(null) }
    val pickDuel = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) { clip = u; rival = Drills.versus } }
    /** Raio-X do arremesso: vale e gasta como o arremesso livre. */
    /** O vídeo que está sendo escolhido é só do movimento. */ var onlyMove by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val pickRay = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) { origin = Screen.Ray(); screen = if (onlyMove) Screen.Move(u) else Screen.Shoot(Drills.shooting.first(), listOf(store.player), u, xray = true) } }
    /** O que fazer depois de escolher o atleta no aviso. */
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun start(asked: Drill, plan: CoachPlan? = null) { var d = asked; if (!account.can(d) && !BuildConfig.TEST) { screen = Screen.Tabs; return }; clip = null; origin = (screen as? Screen.Intro)?.from ?: Screen.Tabs; store.blocked(d)?.let { block = it; after = { start(d, plan) }; return }; store.next = null
        // O treino pode ter mudado enquanto a apresentação estava aberta: vale o de agora.
        plan?.let { p -> val now = account.plansFor(store.player).firstOrNull { it.id == p.id }; if (now != null && d.id in now.drills) { val (w, no) = account.work(now, d, store.player); if (no != null) { block = no; return }; store.next = w?.let { d.id to it }; d = now.drill(d.id) } }
        val rec = plan != null && plan.id in store.recPlans
        if (d.warm != null) withCamera(Screen.Guide(d, rec = rec)) else if (d.id == Drills.show.id) timing = d else if (d.mode != null) withCamera(Screen.Moves(d, rec = rec)) else if (d.duel) rival = d else withCamera(Screen.Shoot(d, listOf(store.player), rec = rec)) }
    fun video() { store.blocked(Drills.shooting.first())?.let { block = it; after = { video() }; return }; origin = Screen.Tabs; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    fun duelVideo() { val d = Drills.versus; store.blocked(d)?.let { block = it; after = { duelVideo() }; return }; store.next = null; origin = Screen.Tabs; pickDuel.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    fun ray(film: Boolean, move: Boolean) { val d = Drills.shooting.first(); store.blocked(d)?.let { block = it; after = { ray(film, move) }; return }; store.next = null; origin = Screen.Ray(); onlyMove = move
        if (film) pickRay.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) else withCamera(Screen.Film(move)) }
    fun open(d: Drill) { screen = Screen.Intro(d) }
    // Tocou na notificação: abre a mensagem tocada, esteja em que tela estiver. A flash abre na tela inteira, mesmo que já tenha sido vista; durante um treino, espera ele acabar.
    LaunchedEffect(tapped, account.messages, account.signedIn) { val id = tapped ?: return@LaunchedEffect; if (!account.signedIn) { tappedDone(); return@LaunchedEffect }
        val m = account.messages.firstOrNull { it.id == id } ?: run { account.loadMessages(); account.messages.firstOrNull { it.id == id } }; if (m?.flash == true) { message = null; flash = m } else if (m != null) { flash = null; message = m }; tappedDone() }

    // A câmera fica sempre no escuro; fora dela vale o tema escolhido. Trocar o tema refaz as telas, mas listas e período continuam em [keep].
    val light = store.light && screen !is Screen.Film && screen !is Screen.Move && screen !is Screen.Shoot && screen !is Screen.Moves && screen !is Screen.Guide; Pal.light = light
    val act = ctx as? ComponentActivity
    LaunchedEffect(light) { act?.enableEdgeToEdge(if (light) SystemBarStyle.light(0, 0) else SystemBarStyle.dark(0), if (light) SystemBarStyle.light(0, 0) else SystemBarStyle.dark(0)) }
    key(light) { ChuaTheme {
    // Sem conta, o app abre em entrar ou criar conta. Um treino em andamento nunca é interrompido.
    val gate = account.enabled && !account.signedIn && screen == Screen.Tabs
    LaunchedEffect(gate) { if (gate) { tab = 0; aba.value = null; planning = null } } // quem entra começa pelo início
    val make: () -> Unit = { planning = if (!account.admin) Planning(own = true) else if (store.player == NOBODY) Planning() else account.memberOf(store.player)?.let { m -> Planning(own = true, owner = m.id) } }
    if (gate) WelcomeScreen(store, account) else if (account.signedIn && account.mustAccept && screen == Screen.Tabs) TermsScreen(account) else when (val s = screen) {
        is Screen.Shoot -> key(s) { ShootScreen(s.drill, s.players, s.video, store, coach, s.rec, s.xray) { id -> screen = if (id == null) origin else if (s.xray) Screen.Ray(id) else Screen.Detail(id, origin) } }
        is Screen.Move -> key(s) { LaunchedEffect(account.canLab) { if (!account.canLab && !BuildConfig.TEST) screen = Screen.Tabs }; MoveScreen(store, s.video, { screen = Screen.Ray() }) { screen = Screen.Ray(it) } }
        is Screen.Film -> { LaunchedEffect(account.canLab) { if (!account.canLab && !BuildConfig.TEST) screen = Screen.Tabs }; FilmScreen(coach, s.move, { screen = Screen.Ray() }) { u -> origin = Screen.Ray(); screen = if (s.move) Screen.Move(u) else Screen.Shoot(Drills.shooting.first(), listOf(store.player), u, xray = true) } }
        is Screen.Ray -> { val back = { screen = if (s.other != null && !s.whole) Screen.Ray(s.session, s.shot) else if (s.shot != null) Screen.Ray(s.session) else if (s.session != null) Screen.Ray() else Screen.Tabs }
            LaunchedEffect(account.canLab) { if (!account.canLab && !BuildConfig.TEST) screen = Screen.Tabs }; BackHandler { back() }; val rolls = remember { mutableMapOf<Screen, ScrollState>() }
            key(s.session, s.shot, s.other != null) { Page(rolls.getOrPut(Screen.Ray(s.session, s.shot, s.other)) { ScrollState(0) }) { val ses = s.session; val one = s.shot
                if (ses == null) XRayHome(store, back, { screen = Screen.Ray(it) }, { ray(true, it) }) { ray(false, it) } else if (one == null) XRaySession(store, ses, back, { screen = Screen.Ray(ses, it) }) { a, b -> screen = Screen.Ray(ses, a, b, true) }
                else XRayShot(store, ses, one, s.other, back) { a, b -> screen = Screen.Ray(ses, a, b, s.whole && b != null) } } } }
        is Screen.Intro -> { BackHandler { screen = s.from }; IntroScreen(store, coach, s.drill, { screen = s.from }, { screen = Screen.Past(s.drill, s) }) { start(s.drill, s.plan) } }
        is Screen.Guide -> key(s) { GuideScreen(s.drill, store.player, s.video, store, coach, s.blind, s.rec, { val no = store.blocked(s.drill); if (no != null) { block = no; screen = origin } else screen = s.copy(round = s.round + 1) }) { screen = origin } }
        is Screen.Messages -> { LaunchedEffect(account.signedIn) { if (!account.signedIn) screen = Screen.Tabs }; BackHandler { screen = Screen.Tabs }; Box(Modifier.fillMaxSize().background(Ground).safeDrawingPadding()) { TabPage({ TopBar("Mensagens", { screen = Screen.Tabs }) }) { MessagesScreen(account) { message = it } } } }
        is Screen.Moves -> key(s) { BodyScreen(s.drill, store.player, s.video, store, coach, s.rec, { val no = store.blocked(s.drill); if (!account.can(s.drill) && !BuildConfig.TEST) screen = Screen.Tabs else if (no != null) { block = no; screen = origin } else screen = s.copy(round = s.round + 1) }, { screen = Screen.Past(s.drill, origin) }, { screen = Screen.Story(it, origin) }) { screen = origin } }
        is Screen.Detail -> { BackHandler { screen = s.from }; val tip = remember { mutableStateOf(false) }; Page(foot = { Tip(tip.value, "Toque num arco para ver só ele") }) { DetailScreen(store, s.id, { tip.value = it }, { screen = Screen.Story(s.id, s) }) { screen = s.from } } }
        is Screen.Shop -> { BackHandler { screen = Screen.Tabs }; Box(Modifier.fillMaxSize().background(Ground).safeDrawingPadding()) { TabPage({ TopBar("Lojinha", { screen = Screen.Tabs }) }) { ShopScreen(account) } } }
        is Screen.Workouts -> { BackHandler { screen = Screen.Tabs }; Page(keep.workScroll) { Head("Treinos", { screen = Screen.Tabs }); BigButton("Montar treino", Modifier.fillMaxWidth().padding(bottom = 10.dp), strong = false, click = make); CoachPlansCard(account, store, store.player, { d, p -> screen = Screen.Intro(d, p, Screen.Workouts) }, null, full = true, edit = { planning = it }, spot = keep.work, picked = { screen = Screen.Tabs; tab = 0 }) } }
        is Screen.Plans -> { BackHandler { screen = s.from }; Page { PlansScreen(store, account) { screen = s.from } } }
        is Screen.Story -> { BackHandler { screen = s.from }; StoryScreen(store, s.id) { screen = s.from } }
        is Screen.Past -> { BackHandler { screen = s.from }; val sc = rememberScrollState(); Page(sc) { PastScreen(store, s.drill, sc, { screen = s.from }) { screen = Screen.Detail(it, s) } } }
        Screen.Tabs -> { val side = wide(); val roll = rememberCoroutineScope()
            // Treinar sempre leva ao alto da página inicial, venha de onde vier.
            BackHandler(tab != 0) { tab = 0 } // voltar leva ao início; de lá, sai do app
            fun choose(i: Int) { if (tab == i) aba.value = null; if (i == 0) roll.launch { val here = if (side) keep.trainSide else keep.train; if (tab == 0) here.animateScrollTo(0) else { keep.train.scrollTo(0); keep.trainSide.scrollTo(0) } }; tab = i }
            Scaffold(containerColor = Ground, bottomBar = {
            if (!side) NavigationBar(containerColor = Card) { listOf("Treinar", "Histórico", "Evolução", "Ajustes").forEachIndexed { i, t ->
                NavigationBarItem(tab == i, { choose(i) }, { TabIcon(i, tab == i) }, label = { Fit(t, 12f, min = 7f, weight = FontWeight.Medium) }, colors = NavigationBarItemDefaults.colors(indicatorColor = Raised, selectedTextColor = Ink, unselectedTextColor = Soft)) } }
        }) { p -> Row(Modifier.padding(p)) {
            if (side) NavigationRail(containerColor = Card) { listOf("Treinar", "Histórico", "Evolução", "Ajustes").forEachIndexed { i, t ->
                // Cada item com um quarto da altura: o menu ocupa a lateral inteira.
                Box(Modifier.weight(1f), Alignment.Center) { NavigationRailItem(tab == i, { choose(i) }, { TabIcon(i, tab == i) }, label = { Fit(t, 12f, min = 7f, weight = FontWeight.Medium) }, colors = NavigationRailItemDefaults.colors(indicatorColor = Raised, selectedTextColor = Ink, unselectedTextColor = Soft)) } } }
            when (tab) {
            0 -> TrainTab(store, account, make, keep, ::open, { d, p -> screen = Screen.Intro(d, p) }, { screen = Screen.Messages }, { start(Drills.shooting.first()) }, { screen = Screen.Ray() }, { screen = Screen.Past(Drills.shooting.first()) }, { screen = Screen.Shop }, { if (account.signedIn && account.admin && store.player == NOBODY) { tab = 3; aba.value = Page.PLANS } else screen = Screen.Workouts }, { planning = it }, ::start, ::duelVideo, { screen = Screen.Past(it) }) { video() }
            1 -> HistoryTab(store, keep) { screen = Screen.Detail(it) }
            2 -> ProgressTab(store); else -> SettingsTab(store, account, aba, { screen = Screen.Plans() }) { planning = it } } } } }
    }
    // Treino do time é só do técnico: com um atleta escolhido, primeiro se volta para Técnico.
    if (!gate) planning?.let { p -> if (!p.own && account.admin && store.player != NOBODY) AlertDialog({ planning = null }, { TextButton({ store.select(null) }) { Text("Continuar como Técnico") } }, dismissButton = { TextButton({ planning = null }) { Text("Cancelar") } },
        title = { Text("Só o técnico monta treinos do time") }, text = { Text("${store.player.name} está escolhido para treinar. Volte para Técnico para montar ou mudar um treino do time.") })
        else PlanEditor(account, p) { planning = null } }
    if (!gate && !account.mustAccept && screen !is Screen.Film && screen !is Screen.Move && screen !is Screen.Shoot && screen !is Screen.Moves && screen !is Screen.Guide) message?.let { MessageSheet(account, it) { message = null } }
    val calm = !gate && account.signedIn && !account.mustAccept && planning == null && message == null && block == null && !askNotify && pending == null && rival == null && timing == null && (screen == Screen.Tabs || screen is Screen.Messages || screen is Screen.Workouts || screen is Screen.Shop || screen is Screen.Past || screen is Screen.Detail)
    LaunchedEffect(calm, account.messages, flash, tapped) { if (calm && flash == null && tapped == null) flash = account.messages.firstOrNull { it.flash && !it.opened } }
    if (!gate && !account.mustAccept && screen !is Screen.Film && screen !is Screen.Move && screen !is Screen.Shoot && screen !is Screen.Moves && screen !is Screen.Guide && message == null) flash?.let { m -> key(m.key) { FlashScreen(account, m) { flash = null } } }
    block?.let { b -> if (b.choose) ChooseDialog(b, store, { block = null }, { block = null; tab = 3; aba.value = Page.PLAYERS; screen = Screen.Tabs }) { p -> store.select(p); block = null; after?.invoke() } else BlockDialog(b, { block = null }) { block = null; screen = Screen.Plans(screen) } }
    if (account.kicked) AlertDialog({ account.kicked = false }, { TextButton({ account.kicked = false }) { Text("Entendi") } }, title = { Text("Conta aberta em outro celular") },
        text = { Text("Sua conta só fica aberta em um celular por vez. Os treinos deste aparelho continuam salvos aqui. Para voltar a usá-la neste celular, toque em “Já tenho conta”.") })
    // O motivo vem antes do pedido do Android.
    if (pending != null && !asked) AlertDialog({ pending = null }, { TextButton({ asked = true; ask.launch(Manifest.permission.CAMERA) }) { Text("Continuar") } }, dismissButton = { TextButton({ val g = pending as? Screen.Guide; pending = null; if (g != null) screen = g.copy(blind = true) }) { Text(if (pending is Screen.Guide) "Fazer sem câmera" else "Agora não") } },
        title = { Text("Ligar a câmera") }, text = { Text("O app usa a câmera para ver a bola, o aro e os seus movimentos, e contar por você. A imagem é analisada no celular e não é enviada para ninguém.") })
    if (askNotify && screen == Screen.Tabs) AlertDialog({}, { TextButton({ askNotify = false; store.putText("pediu_avisos", "1"); notify.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Continuar") } }, dismissButton = { TextButton({ askNotify = false; store.putText("pediu_avisos", "1") }) { Text("Agora não") } },
        title = { Text("Avisos no celular") }, text = { Text("Avisamos quando chega uma mensagem sobre a sua conta, o seu plano ou o app. Nada de propaganda de terceiros. Dá para desligar nos Ajustes.") })
    if (denied) AlertDialog({ denied = false }, { TextButton({ denied = false; ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }) { Text("Abrir ajustes") } },
        dismissButton = { TextButton({ denied = false }) { Text("Agora não") } }, title = { Text("O app precisa da câmera") }, text = { Text("É por ela que o app conta os arremessos e os movimentos. As imagens não saem do celular.") })
    rival?.let { d -> MatchSheet(d, store, store.trainers().filter { it.id != store.player.id }, clip != null, { rival = null; clip = null }) { game, o ->
        rival = null; val v = clip; clip = null; val s = Screen.Shoot(game, listOf(store.player, o), v); if (v != null) screen = s else withCamera(s) } }
    timing?.let { d -> ShowSheet(d, store, { timing = null }) { timing = null; withCamera(Screen.Moves(it)) } }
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
class Keep { val plans = PlanSpot(); val work = PlanSpot(); val workScroll = ScrollState(0)
    val train = ScrollState(0); val trainSide = ScrollState(0); val rows = Group.entries.associateWith { androidx.compose.foundation.lazy.LazyListState() }
    val history = androidx.compose.foundation.lazy.LazyListState(); var from by mutableStateOf<LocalDate?>(null); var to by mutableStateOf<LocalDate?>(null); var more by mutableIntStateOf(10)
    /** No time: de quem é o histórico mostrado. Nulo segue quem está escolhido para treinar. */ var who by mutableStateOf<Long?>(null) }

/** Dica que fica parada no centro do rodapé, por cima da página. */
@Composable private fun BoxScope.Tip(on: Boolean, text: String) = androidx.compose.animation.AnimatedVisibility(on, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
    Text(text, Modifier.background(Ink, RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 11.dp), color = Ground, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
@Composable private fun Page(scroll: ScrollState = rememberScrollState(), foot: @Composable BoxScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().background(Ground).safeDrawingPadding(), Alignment.TopCenter) { Column(Modifier.widthIn(max = pageWidth()).fillMaxSize().verticalScroll(scroll).padding(horizontal = 18.dp).padding(bottom = 24.dp), content = content); foot() }
/** [top]: fica parado no alto; só o resto rola. */
@Composable internal fun TabPage(top: (@Composable () -> Unit)? = null, scroll: androidx.compose.foundation.ScrollState? = null, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) { val sc = scroll ?: rememberScrollState(); CompositionLocalProvider(LocalScroll provides sc) { Column(Modifier.widthIn(max = pageWidth()).fillMaxSize()) {
    if (top != null) { Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) { top() }; HorizontalDivider(color = if (sc.value > 0) Rule else Color.Transparent) }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(sc).padding(horizontal = 18.dp).padding(top = if (top != null) 10.dp else 0.dp, bottom = 24.dp), content = content) } } }
/** Moldura de uma seção dos Ajustes: título, ações à direita na mesma linha e o conteúdo. */
@Composable fun Section(title: String, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium); actions() }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(horizontal = 14.dp, vertical = 10.dp), content = content) }
@Composable private fun H(t: String) = Text(t, Modifier.padding(top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)

/**
 * Nome numa linha só. Se não couber, rola devagar enquanto está na tela: para 2 segundos no começo, anda no ritmo de leitura e recomeça.
 * Quem desligou as animações do celular vê o nome inteiro, em duas linhas.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable private fun RollingName(name: String, modifier: Modifier = Modifier) { val ctx = LocalContext.current
    val still = remember { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }; var seen by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().onGloballyPositioned { val r = it.boundsInWindow(); val s = r.height > 0f && r.width > it.size.width * .5f; if (s != seen) seen = s }) {
        Text(name, if (seen && !still) Modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 2000, initialDelayMillis = 2000, spacing = MarqueeSpacing(36.dp), velocity = 26.dp) else Modifier,
            fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp, maxLines = if (still) 2 else 1, softWrap = still) } }

/** Cartaz de um treino: a cena ocupa tudo e o nome fica embaixo. */
/** [place]: a ordem dele no treino escolhido; [done]: já feito hoje nesse treino. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable private fun Poster(d: Drill, stars: Int, modifier: Modifier = Modifier.width(125.dp), place: Int? = null, done: Boolean = false, go: () -> Unit) { var peek by remember { mutableStateOf(false) }
    // Num celular lento o toque longo pode chegar como toque comum: vale o tempo que o dedo ficou mesmo na tela.
    val held = remember { longArrayOf(0) }; val moved = remember { booleanArrayOf(false) }; val later = rememberCoroutineScope(); val hold = androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis
    if (peek) Peek(d, { peek = false }) { peek = false; go() }
    Column(modifier.pointerInput(Unit) { awaitPointerEventScope { var t0 = 0L; var p0 = Offset.Zero; while (true) { val c = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.first(); if (c.pressed && !c.previousPressed) { t0 = c.uptimeMillis; p0 = c.position; held[0] = 0; moved[0] = false } else { held[0] = c.uptimeMillis - t0; if ((c.position - p0).getDistance() > viewConfiguration.touchSlop) moved[0] = true } } } }
        .combinedClickable(onClickLabel = if (done) "Abrir, já feito" else null, onLongClickLabel = "Ver a execução", onLongClick = { later.launch { delay(80); if (!moved[0]) peek = true } }) { val long = held[0] >= hold; held[0] = 0; if (long) peek = true else go() }) {
    Box(Modifier.fillMaxWidth().height(157.dp).clip(Round).then(if (done) Modifier.border(3.dp, Make, Round) else Modifier)) {
        Scene(d, Modifier.fillMaxSize(), foot = .95f, fit = 30.dp) // o alto fica para o selo da duração
        Row(Modifier.align(Alignment.TopStart).padding(8.dp).background(Glass, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (d.seconds != null) Canvas(Modifier.padding(end = 5.dp).size(12.dp, 14.dp)) { val c = Offset(size.width / 2, size.height * .58f); val r = size.width * .42f; val w = 1.4.dp.toPx(); drawCircle(Lime, r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w)); drawLine(Lime, c, c + Offset(r * .45f, -r * .45f), w); drawLine(Lime, Offset(c.x, 0f), Offset(c.x, c.y - r), w) }
            Text(if (d.contest) "${d.seconds} s" else d.length, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
        LevelStars(d, 11, Modifier.align(Alignment.BottomEnd).padding(end = 9.dp, bottom = 8.dp))
        if (done) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f)))
        if (done) Row(Modifier.align(Alignment.Center).background(Make, RoundedCornerShape(20.dp)).padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) { val ink = if (Make.luminance() > .3f) Color(0xFF0D0F12) else Color.White; Glyph(Ic.CHECK, ink, 20); Text("Feito", Modifier.padding(start = 5.dp), ink, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        if (place != null) Text("$place", Modifier.align(Alignment.TopEnd).padding(8.dp).background(Glass, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp), Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    RollingName(d.name, Modifier.padding(top = 8.dp))
    // Estrela é nível; o que a pessoa já alcançou vai por escrito, para não confundir.
    if (d.stars.isNotEmpty() && stars > 0) Text("$stars de ${d.stars.size} metas", Modifier.padding(top = 2.dp), color = Soft, fontSize = 12.sp)
} }

/** Segurar a miniatura: a execução em tamanho grande, sem som. Toque fora ou no X para fechar. */
@Composable private fun Peek(d: Drill, close: () -> Unit, open: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) { val side = wide()
    val scene = @Composable { m: Modifier -> Box(m) { Scene(d, Modifier.fillMaxSize(), run = true, scale = if (side) .86f else .74f, foot = if (side) .88f else .86f, full = true)
        LevelStars(d, 14, Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 12.dp))
        Box(Modifier.align(Alignment.TopStart).padding(12.dp)) { RoundIcon("Fechar", close, color = Glass) { val w = 2.5.dp.toPx(); drawLine(Color.White, Offset(size.width * .36f, size.height * .36f), Offset(size.width * .64f, size.height * .64f), w); drawLine(Color.White, Offset(size.width * .64f, size.height * .36f), Offset(size.width * .36f, size.height * .64f), w) } } } }
    val words = @Composable { m: Modifier -> Column(m) { Text(d.group.title, color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(d.name, Modifier.padding(top = 2.dp), Ink, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
        Text(d.about, Modifier.padding(top = 6.dp), Soft, fontSize = 15.sp, lineHeight = 20.sp) } }
    // Tocar na folga em volta do cartão também fecha.
    Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = close).safeDrawingPadding().padding(16.dp), Alignment.Center) {
        val card = Modifier.clip(RoundedCornerShape(20.dp)).background(Card).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { }
        if (side) Row(card.widthIn(max = 760.dp).fillMaxWidth().fillMaxHeight()) { scene(Modifier.weight(1.1f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight().padding(20.dp)) { words(Modifier.weight(1f).verticalScroll(rememberScrollState())); BigButton("Abrir exercício", Modifier.fillMaxWidth().padding(top = 12.dp), click = open) } }
        else Column(card.widthIn(max = 420.dp).fillMaxWidth()) { scene(Modifier.fillMaxWidth().weight(1f, fill = false).height(400.dp)); Column(Modifier.padding(18.dp)) { words(Modifier); BigButton("Abrir exercício", Modifier.fillMaxWidth().padding(top = 16.dp), click = open) } } } }

/** Controle de bola: o que a pessoa já praticou de verdade até hoje. */
@Composable private fun ControlDone(p: Progress) { val (kinds, times, secs) = p.practice(Group.CONTROL)
    if (times > 0) Text("$kinds de ${Controls.all.size} feitos, ${clock(secs)} de prática em $times ${if (times == 1) "sessão" else "sessões"}", Modifier.padding(top = 4.dp), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
/** Os quatro grupos, para filtrar; a fila corre até a borda da tela, como a dos cartões. */
@Composable private fun ControlSets(set: String?, pad: androidx.compose.ui.unit.Dp, pick: (String?) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = pad, end = pad, bottom = 12.dp), Arrangement.spacedBy(8.dp)) { Chip("Todos", set == null) { pick(null) }; for (s in CONTROL_SETS) Chip(s.removePrefix("Controle ").replaceFirstChar { it.uppercase() }.let { if (it == "E coordenação") "Coordenação" else it }, set == s) { pick(s) } } }

/** Quem está treinando. Na conta de time, o toque troca entre Técnico e os atletas. */
@Composable private fun Who(store: Store) { val pl = store.player; var open by remember { mutableStateOf(false) }; val team = store.team
    val shown = if (pl.id == NOBODY.id) pl.name else shortName(pl.name)
    Box { Row(if (team) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Trocar quem treina") { open = true } else Modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(shown, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineLarge.let { if (shown.length > 12) it.copy(fontSize = 21.sp, lineHeight = 25.sp) else it }, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (team) Glyph(Ic.DOWN, Soft, 20, Modifier.padding(start = 6.dp)) }
        if (team) PlayerMenu(open, store, pl.id, { open = false }) { p -> open = false; store.select(p) } } }

/** Primeiro e último nome ("Ana Clara de Souza" vira "Ana Souza"). */
fun shortName(n: String): String { val w = n.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }; return if (w.size <= 2) w.joinToString(" ") else "${w.first()} ${w.last()}" }

/** Lista do time, compacta: "Técnico" e cada atleta como "#1 - Nome". Inativo aparece apagado e não treina. */
@Composable private fun PlayerMenu(open: Boolean, store: Store, now: Long, close: () -> Unit, pick: (Player?) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val r = remember(store.version, open) { store.remotes() }
    val all = remember(store.version, open) { store.players().filter { r[it.id]?.startsWith("m") == true } }
    androidx.compose.material3.DropdownMenu(open, close, Modifier.widthIn(min = 220.dp, max = 320.dp).heightIn(max = 460.dp), shape = RoundedCornerShape(14.dp), containerColor = Card, border = androidx.compose.foundation.BorderStroke(1.dp, Rule)) {
        @Composable fun Line(text: String, on: Boolean, active: Boolean, label: String, tap: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClickLabel = label, onClick = tap).padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = if (active) Ink else Soft, fontSize = 17.6.sp, lineHeight = 24.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (on) Glyph(Ic.CHECK, Ball, 18, Modifier.padding(start = 8.dp)) }
        Line("Técnico", now == NOBODY.id, true, "Escolher Técnico") { pick(null) }
        all.forEachIndexed { i, p -> Line("#${i + 1} - ${p.name}" + if (p.active) "" else " (inativo)", p.id == now, p.active, "Escolher ${p.name}") {
            if (p.active) pick(p) else android.widget.Toast.makeText(ctx, "${p.name} está inativo. Ative em Ajustes, Atletas, para ele treinar.", android.widget.Toast.LENGTH_LONG).show() } }
        if (all.isEmpty()) Text("Nenhum atleta no time ainda.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Soft, fontSize = 15.4.sp)
    }
}

@Composable private fun TrainTab(store: Store, account: Account, plan: () -> Unit, keep: Keep, open: (Drill) -> Unit, work: (Drill, CoachPlan) -> Unit, messages: () -> Unit, shoot: () -> Unit, ray: () -> Unit, past: () -> Unit, shop: () -> Unit, allPlans: () -> Unit, edit: (Planning) -> Unit, begin: (Drill) -> Unit, duelVideo: () -> Unit, pastOf: (Drill) -> Unit, video: () -> Unit) {
    val pl = store.player; val p = remember(store.version, pl) { Progress(store, pl) }; val free = Drills.shooting.first(); val side = wide()
    val greet = @Composable { m: Modifier -> Row(m, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Fit(LocalDate.now().format(if (side) DAY else TODAY).replaceFirstChar { it.uppercase() }, 14f, color = Soft, min = 7f); Who(store) }
        Row(Modifier.padding(start = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { IconBtn(Ic.BAG, "Lojinha", box = 44, click = shop); if (account.signedIn) Bell(account.unread, messages) } } }
    // A cena em cima e o texto embaixo: nada passa por cima do boneco, em nenhum tamanho de letra.
    val hero = @Composable { m: Modifier -> Column(m.clip(RoundedCornerShape(20.dp)).background(Card)) {
        Scene(free, Modifier.fillMaxWidth().height(if (side) 184.dp else 212.dp), run = true, foot = .93f, scale = .86f)
        Column(Modifier.padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 18.dp)) {
            Text("Arremesso livre", color = Ink, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-.2).sp)
            // Sempre em uma linha: em tela estreita ou letra grande, a letra diminui.
            androidx.compose.foundation.text.BasicText(if (p.todayShots == 0) "A câmera conta cada cesta e cada erro" else "${p.todayShots} ${if (p.todayShots == 1) "arremesso" else "arremessos"} hoje", Modifier.padding(top = 2.dp), androidx.compose.ui.text.TextStyle(color = Soft), maxLines = 1, softWrap = false,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(9.sp, 16.sp, .25.sp))
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { BigButton("Arremessar", Modifier.weight(1.15f), click = shoot); BigButton("Usar vídeo", Modifier.weight(1f), strong = false, click = video)
                Surface(past, Modifier.size(56.dp), shape = RoundedCornerShape(14.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Histórico do arremesso livre" }, Alignment.Center) { Glyph(Ic.HISTORY) } } }
        } } }
    // Funções em teste, só nas contas liberadas: cartão largo no começo da área a que pertencem.
    val star = @Composable { d: Drill, m: Modifier -> Column(m.clip(RoundedCornerShape(20.dp)).background(Card)) {
        Scene(d, Modifier.fillMaxWidth().height(if (side) 184.dp else 212.dp).clickable(onClickLabel = "Ver como funciona: ${d.name}") { open(d) }, run = true, foot = .93f, scale = .86f)
        Column(Modifier.padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 18.dp)) {
            Text(d.name, color = Ink, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-.2).sp)
            Fit(if (d.versus) "Uma bola, pontos e erros de cada jogador" else "Você escolhe o tempo, cada movimento vale ponto", 16f, Modifier.padding(top = 2.dp), color = Soft)
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { BigButton(if (d.versus) "Jogar" else "Driblar", Modifier.weight(1.15f)) { begin(d) }
                if (d.versus) BigButton("Usar vídeo", Modifier.weight(1f), strong = false, click = duelVideo) else BigButton("Como é", Modifier.weight(1f), strong = false) { open(d) }
                Surface({ pastOf(d) }, Modifier.size(56.dp), shape = RoundedCornerShape(14.dp), color = Raised) { Box(Modifier.semantics { contentDescription = "Histórico: ${d.name}" }, Alignment.Center) { Glyph(Ic.HISTORY) } } }
        } } }
    val coach = @Composable { m: Modifier, pad: androidx.compose.ui.unit.Dp -> CoachPlansCard(account, store, pl, work, if (account.signedIn && (account.admin || pl != NOBODY)) plan else null, m, all = allPlans, edit = edit, spot = keep.plans, pad = pad) }
    var set by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }; val scope = rememberCoroutineScope()
    val lists = @Composable { pad: androidx.compose.ui.unit.Dp -> for ((i, g) in Group.entries.withIndex()) {
        Column(Modifier.padding(start = pad, end = pad, top = if (i == 0) (if (side) 4.dp else 8.dp) else 28.dp, bottom = 12.dp)) { Text(g.title, style = MaterialTheme.typography.titleLarge); Text(g.about, color = Soft, fontSize = 14.sp); if (g == Group.CONTROL) ControlDone(p) }
        if (g == Group.CONTROL) ControlSets(set, pad) { set = it; scope.launch { keep.rows.getValue(g).scrollToItem(0) } }
        if (g == Group.SHOOT) hero(Modifier.padding(start = pad, end = pad, bottom = 12.dp).fillMaxWidth())
        Drills.closed.firstOrNull { it.group == g && account.can(it) }?.let { star(it, Modifier.padding(start = pad, end = pad, bottom = 12.dp).fillMaxWidth()) }
        LazyRow(state = keep.rows.getValue(g), contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(Drills.all.filter { it.group == g && it.id != free.id && (g != Group.CONTROL || set == null || it.warm?.set == set) }, { it.id }) { d -> Poster(d, p.stars(d)) { open(d) } } }
        // Arremesso vem primeiro; os treinos, logo depois. Deitado, eles ficam na coluna ao lado.
        if (g == Group.SHOOT && !side) coach(Modifier.padding(top = 28.dp), pad) } }
    // Em teste: só nas contas liberadas no painel.
    val plate = @Composable { m: Modifier -> if (account.canLab) XRayCard(m.fillMaxWidth().height(if (side) 172.dp else 204.dp), ray) }
    // Com um treino escolhido, só os exercícios dele, na ordem do treino e com os de hoje marcados.
    val chosen = account.plansFor(pl).firstOrNull { it.id == store.chosenPlan(pl.id) }
    val own = @Composable { pad: androidx.compose.ui.unit.Dp -> chosen?.let { plan -> val t = remember(store.version, plan, pl) { account.turn(plan, pl) }; val ids = plan.drills.filter { Drills.byIdOrNull(it) != null }; val n = ids.count { it in t.done }
        Column(Modifier.padding(start = pad, end = pad, top = if (side) 10.dp else 22.dp, bottom = 12.dp)) { Text(if (n == ids.size) "Treino completo" else "Exercícios do treino", style = MaterialTheme.typography.titleLarge)
            Text(if (n == ids.size) (t.next?.let { "Tudo feito. Libera de novo ${it.near()}." } ?: "Tudo feito hoje. Se abrir um exercício e fizer de novo, o treino recomeça.") else if (n == 0) "Faça todos hoje. Amanhã as marcas recomeçam." else "Faltam ${ids.size - n}. Termine hoje: amanhã as marcas recomeçam.", color = Soft, fontSize = 14.sp, lineHeight = 19.sp) }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = pad)) { val cols = ((maxWidth + 12.dp) / 137.dp).roundToInt().coerceIn(2, 6)
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) { ids.withIndex().chunked(cols).forEach { l -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                l.forEach { (i, id) -> val d = plan.drill(id); Poster(d, p.stars(d), Modifier.weight(1f), i + 1, id in t.done) { work(d, plan) } }; repeat(cols - l.size) { Spacer(Modifier.weight(1f)) } } } } } } }
    if (side) Row(Modifier.fillMaxSize().padding(start = 14.dp)) {
        Column(Modifier.width(300.dp).fillMaxHeight().padding(vertical = 10.dp)) { greet(Modifier.padding(bottom = 10.dp)); coach(Modifier.verticalScroll(rememberScrollState()), 0.dp) }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(keep.trainSide).padding(top = 10.dp, bottom = 20.dp)) { InviteCards(account, Modifier.padding(horizontal = 18.dp)); MailCard(account, Modifier.padding(horizontal = 18.dp)); if (chosen != null) own(18.dp) else { plate(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 20.dp)); lists(18.dp) } }
    } else Column(Modifier.fillMaxSize().verticalScroll(keep.train).padding(bottom = 24.dp)) {
        greet(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)); InviteCards(account, Modifier.padding(horizontal = 18.dp)); MailCard(account, Modifier.padding(horizontal = 18.dp)); if (chosen != null) { coach(Modifier, 18.dp); own(18.dp) } else { plate(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 20.dp)); lists(18.dp) }
    }
}

/** Um celular deitado, apoiado no chão. */
@Composable private fun PhoneFlat() = Canvas(Modifier.size(44.dp, 30.dp)) { val w = 2.dp.toPx(); val c = Ball
    drawRoundRect(c, Offset(w, w), androidx.compose.ui.geometry.Size(size.width - 2 * w, size.height * .74f), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
    drawCircle(c, 1.4.dp.toPx(), Offset(w + 5.dp.toPx(), w + size.height * .37f)); drawLine(c, Offset(size.width * .1f, size.height - w / 2), Offset(size.width * .9f, size.height - w / 2), w, androidx.compose.ui.graphics.StrokeCap.Round) }

/** Como deixar o celular: em pé pega o corpo todo de mais perto; deitado, mais espaço para os lados. [show] = o que precisa aparecer. */
@Composable private fun PhoneTip(up: Boolean, show: String?) = Row(Modifier.padding(top = 16.dp).fillMaxWidth().background(Card, Round).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(if (up) Modifier.size(44.dp).graphicsLayer { rotationZ = -90f } else Modifier, Alignment.Center) { PhoneFlat() }
    Column(Modifier.padding(start = 14.dp)) { Text(if (up) "Celular em pé" else "Celular na horizontal", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(if (show == null) "Cabe mais espaço na imagem e o personagem fica num canto, sem cobrir você." else (if (up) "Assim ele pega você de mais perto. " else "Cabe mais espaço para os lados. ") + "Apareça $show, a uns ${if ("pés" in show || "abertos" in show) "2 metros" else "2 passos"} dele.", color = Soft, fontSize = 14.sp, lineHeight = 19.sp) } }

/** Apresentação do treino antes da câmera: demonstração, como fazer e metas. */
@Composable private fun IntroScreen(store: Store, coach: Coach, d: Drill, back: () -> Unit, past: () -> Unit, go: () -> Unit) {
    val p = remember(store.version) { Progress(store, store.player) }; val best = p.best(d); val side = wide()
    // A voz conta o que o boneco está fazendo. Sai da tela, ou desliga no botão, e ela para.
    LaunchedEffect(d, store.introVoice) { if (store.introVoice) { delay(500); coach.explain(d.spoken()) } else coach.hush() }
    DisposableEffect(d) { onDispose { coach.hush() } }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current; DisposableEffect(life) { val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) coach.hush() }; life.lifecycle.addObserver(o); onDispose { life.lifecycle.removeObserver(o) } }
    val free = remember(store.version, store.spent, store.plan, d) { store.freeNote(d) }
    val bar = @Composable { m: Modifier -> Column(m) { if (free != null) Text(free, Modifier.padding(top = 10.dp, bottom = 10.dp), color = Soft, fontSize = 13.sp, lineHeight = 17.sp); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { BigButton("Começar", Modifier.weight(1f)) { coach.hush(); go() }
        Surface({ store.introVoice = !store.introVoice }, Modifier.size(56.dp), shape = RoundedCornerShape(14.dp), color = Raised) { Box(Modifier.semantics { contentDescription = if (store.introVoice) "Desligar a explicação em voz" else "Ligar a explicação em voz" }, Alignment.Center) { Glyph(if (store.introVoice) Ic.VOICE else Ic.MUTE, if (store.introVoice) Ball else Soft, 26) } } } } }
    val title = @Composable { m: Modifier -> Column(m) { Text(d.group.title + d.warm?.set.orEmpty().let { if (it.isEmpty()) "" else ", ${it.lowercase()}" }, color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text(d.name, color = Ink, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-.3).sp) } }
    val facts = @Composable { m: Modifier -> Column(m) {
        if (d.group == Group.CONTROL) Text("Objetivo", Modifier.padding(top = 10.dp), color = Soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(d.about, Modifier.padding(top = 4.dp), fontSize = if (side) 15.sp else 17.sp, lineHeight = if (side) 20.sp else 24.sp)
        FactRow(d.facts() + if (d.warm == null) listOf((best?.let { "%.0f".format(it) } ?: "–") to "Seu recorde") else emptyList(), Modifier.padding(top = if (side) 10.dp else 18.dp))
        if (d.chosen != null) Text("Tempo definido para este treino. O normal é ${Drills.byId(d.id).let { x -> if (x.span == null) "sem tempo" else x.length }}." + if (d.warm != null && d.counted) " As repetições acompanham." else "", Modifier.padding(top = 8.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
        if (d.stars.isNotEmpty()) Column(Modifier.padding(top = if (side) 10.dp else 18.dp).fillMaxWidth().background(Card, Round).padding(16.dp, if (side) 10.dp else 14.dp)) { Text("Metas em ${d.unit}", Modifier.padding(bottom = if (side) 4.dp else 10.dp), color = Soft, fontSize = 13.sp); Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { d.stars.forEachIndexed { i, v -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Stars(i + 1, 16); Num("$v", Big.ROW, if ((best ?: -1f) >= v) Gold else Ink, Modifier.padding(top = if (side) 2.dp else 8.dp)) } } } }
        PastCard(store, d, Modifier.padding(top = 12.dp), past)
        if (d.warm != null) { PhoneTip(!d.sideways, d.warm.parts.filter { !it.rest }.maxOf { app.chua.core.Moves(it.clip).frame }.text + if (d.warm.parts.any { it.clip.startsWith("bracos") }) ", com os braços abertos" else ""); WarmFacts(d.warm, d.steps); return@Column }
        val how = d.steps.ifEmpty { listOf("Apoie o celular firme, na horizontal, com o aro e o arremessador na imagem.", "O app acha o aro sozinho e começa a contar. Com as linhas da quadra à vista, ele também marca de onde você arremessou.", "Arremesse. Acertos e erros são contados sozinhos, e o som avisa: rede quando entra, ferro quando bate no aro, vento quando passa longe.") }
        PhoneTip(d.mode != null && !d.sideways, if (d.mode == null) null else if (d.mode in app.chua.core.MoveGame.FEET) "da cabeça aos pés" else "da cabeça aos joelhos")
        H("Como fazer")
        how.forEachIndexed { i, t -> Row(Modifier.padding(vertical = 8.dp)) { Box(Modifier.size(26.dp).border(1.5.dp, Rule, RoundedCornerShape(13.dp)), Alignment.Center) { Text("${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }; Text(t, Modifier.padding(start = 12.dp), fontSize = 16.sp, lineHeight = 22.sp) } } } }
    val out = @Composable { Box(Modifier.safeDrawingPadding().padding(14.dp)) { RoundIcon("Voltar", back, color = Glass) { val w = 2.5.dp.toPx(); drawLine(Color.White, Offset(size.width * .57f, size.height * .33f), Offset(size.width * .41f, size.height * .5f), w); drawLine(Color.White, Offset(size.width * .41f, size.height * .5f), Offset(size.width * .57f, size.height * .67f), w) } } }
    if (side) Row(Modifier.fillMaxSize().background(Ground)) {
        Box(Modifier.weight(1f).fillMaxHeight()) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .86f, foot = .88f, full = true); LevelStars(d, 15, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 14.dp)); out() }
        Column(Modifier.weight(1.08f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)).padding(horizontal = 22.dp)) {
            Box(Modifier.weight(1f)) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 24.dp)) { title(Modifier); facts(Modifier) }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Ground)))) }
            bar(Modifier.fillMaxWidth().padding(bottom = 12.dp)) }
    } else Box(Modifier.fillMaxSize().background(Ground)) {
        val sheet = rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(sheet).padding(bottom = 120.dp)) {
            Box(Modifier.fillMaxWidth().height(400.dp)) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .74f, foot = .84f, full = true)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.8f to Color.Transparent, 1f to Ground)))
                LevelStars(d, 15, Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 24.dp)) }
            title(Modifier.padding(horizontal = 20.dp)); facts(Modifier.padding(horizontal = 20.dp).widthIn(max = 640.dp))
        }
        // Com a ficha rolada, o texto some antes da hora e do botão de voltar.
        val under by androidx.compose.animation.core.animateFloatAsState(if (sheet.value > 0) 1f else 0f, label = "topo"); Box(Modifier.fillMaxWidth().alpha(under).background(Brush.verticalGradient(.7f to Ground, 1f to Color.Transparent)).statusBarsPadding().height(86.dp))
        out()
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .22f to Ground)).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 20.dp)) { bar(Modifier.fillMaxWidth()) }
    }
}

private val TODAY = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "BR"))
/** Dia e hora em que o treino começou. */
val Session.moment: String get() = day.format(DAY).replaceFirstChar { it.uppercase() } + " às " + java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d 'de' MMM", Locale("pt", "BR"))
/** Placar de um 1 contra 1, do lado de quem é o treino: "11 a 8". */
fun Session.versus() = detail.split(";").firstOrNull { it.startsWith("placar|") }?.substringAfter("|")
fun Session.rival() = detail.split(";").firstOrNull { it.startsWith("erros de ") }?.removePrefix("erros de ")?.substringBefore("|")
/** "Vitória", "Derrota" ou "Empate", para quem é o treino. */
fun Session.outcome() = versus()?.split(" a ")?.map { it.toIntOrNull() ?: 0 }?.let { val b = it.getOrElse(1) { 0 }; if (it[0] > b) "Vitória" else if (it[0] < b) "Derrota" else "Empate" }.orEmpty()
/** Aquecimento e controle de bola: o que a câmera conferiu. Nulo nos treinos de antes disso. */
fun Session.checked(): String? { val f = detail.split(";").associate { it.substringBefore("|") to it.substringAfter("|", "") }; if (f["câmera"] == "não usada") return "Sem câmera, ninguém conferiu"; val g = f["certas"]?.toIntOrNull() ?: return null; val b = f["erradas"]?.toIntOrNull() ?: 0; return "$g ${if (g == 1) "certa" else "certas"}, $b ${if (b == 1) "errada" else "erradas"}" }
fun Session.headline() = when { versus() != null -> versus()!!; Drills.byId(drill).warm != null -> clock(seconds); Drills.byId(drill).contest -> "%.0f pts".format(score ?: 0f); total > 0 -> "$made/$total"; drill == "salto" -> "%.0f cm".format(score); else -> "%.0f".format(score ?: 0f) }

/** Acertos e erros numa barra só. */
@Composable private fun Split(made: Int, total: Int, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = "$made acertos e ${total - made} erros" }) {
    val r = CornerRadius(size.height / 2); val gap = if (made in 1 until total) 3.dp.toPx() else 0f; val w = (size.width - gap) * made / total.coerceAtLeast(1)
    if (made > 0) drawRoundRect(Make, size = Size(w, size.height), cornerRadius = r); if (made < total) drawRoundRect(Miss.copy(alpha = .55f), Offset(w + gap, 0f), Size(size.width - w - gap, size.height), r) }
/** Risco entre dois números. */
@Composable private fun Bar() = Box(Modifier.width(1.dp).height(34.dp).background(Rule))

@Composable private fun ColumnScope.DetailScreen(store: Store, id: Long, hint: (Boolean) -> Unit, story: () -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current; var tick by remember { mutableIntStateOf(0) }; var del by remember { mutableStateOf(false) }
    val shots = remember(tick, store.version) { store.shots(id) }
    val s = remember(tick, store.version) { (store.players() + store.player).flatMap { store.sessions(it.id) }.firstOrNull { it.id == id } } ?: return
    val made = shots.count { it.made }; var r = 0; val best = shots.maxOfOrNull { r = if (it.made) r + 1 else 0; r } ?: 0
    var share by remember { mutableStateOf(false) }
    fun text() { val d = Drills.byId(s.drill)
        val t = if (s.versus() != null) "${d.name}${s.rival()?.let { " contra $it" }.orEmpty()}: ${s.outcome()} por ${s.headline()}. Acertei $made de ${shots.size} arremessos. Treinei com o LABS Mais Basquete." else if (d.contest) "${d.name}: ${s.headline()}, $made de ${shots.size} bolas. Treinei com o LABS Mais Basquete." else if (shots.isEmpty()) "${d.name}: ${s.headline()}. Treinei com o LABS Mais Basquete." else "${d.name}: $made de ${shots.size} (${pct(made, shots.size)}%), melhor sequência de $best. Treinei com o LABS Mais Basquete."
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) }
    Head(Drills.byId(s.drill).name, back) { Box { TextButton({ share = true }) { Text("Compartilhar") }
        DropdownMenu(share, { share = false }) { DropdownMenuItem({ Text("Story com o resultado") }, { share = false; story() }); DropdownMenuItem({ Text("Só o texto") }, { share = false; text() }) } } }
    Text(s.moment, color = Soft); s.work?.let { Text("Treino: ${it.title}", Modifier.padding(top = 2.dp), color = Soft, fontSize = 14.sp) }
    Spacer(Modifier.height(16.dp))
    if (shots.isEmpty()) { val d = Drills.byId(s.drill); val v = s.score ?: 0f
        val f = s.detail.split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 2 }?.let { it[0].replaceFirstChar { c -> c.uppercase() } to it[1] } }
        val jump = d.mode == app.chua.core.Mode.JUMP; val own = if (d.warm == null) listOf("Duração" to clock(s.seconds)) else emptyList()
        // Até cinco números ao lado do principal; o que passar disso vem embaixo.
        val side = (f + own).ifEmpty { listOf("Duração" to clock(s.seconds)) }
        PastSummary(if (d.warm != null) clock(v.toInt()) else "%.0f".format(v), if (d.warm != null) "Tempo" else if (jump) "Altura" else "Pontos", if (d.group == Group.CONTROL) "de prática" else if (d.warm != null) "de aquecimento" else if (jump) "centímetros" else "neste treino", side.take(5), Ink)
        if (d.stars.isNotEmpty()) Stars(s.played().starsFor(v), 22, Modifier.padding(top = 14.dp))
        Row1.read(s.detail).let { l -> if (l.isNotEmpty()) { Text(if (l.size > 1) "Resultado de cada exercício" else "O que valeu", Modifier.padding(top = 28.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge); Rows(l) } }
        if (side.size > 5) Pack("Mais números") { side.drop(5).forEachIndexed { i, (k, x) -> Line(null, k, x, last = i == side.size - 6, end = {}, click = null) } } }
    else {
    val d = Drills.byId(s.drill)
    // No 1 contra 1 o que importa é o placar e contra quem; o acerto vem ao lado.
    val rival = s.rival(); val score = s.versus()?.takeIf { rival != null }
    if (score != null) PastSummary(score, s.outcome(), "contra $rival", listOf("Cestas" to "$made de ${shots.size}", "Acerto" to "${pct(made, shots.size)}%", "Seguidas" to "$best", "Duração" to clock(s.seconds)), Ink)
    else PastSummary("${pct(made, shots.size)}%", "Acerto", "$made de ${shots.size} arremessos", listOf("Acertos" to "$made", "Erros" to "${shots.size - made}", "Seguidas" to "$best", "Duração" to clock(s.seconds)), Ink)
    Split(made, shots.size, Modifier.padding(top = 16.dp))
    val each = @Composable { Pack("Arremesso por arremesso", pad = true) {
        // Bolinhas juntas: 5 dp entre uma e outra, nas duas direções.
        BoxWithConstraints(Modifier.fillMaxWidth()) { val n = ((maxWidth + 5.dp) / 21.dp).toInt().coerceAtLeast(6)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) { shots.chunked(n).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { row.forEach { x -> Canvas(Modifier.size(16.dp).clickable(enabled = !d.versus, onClickLabel = "Trocar") { store.setMade(x.id, !x.made); if (d.contest) store.rescore(id); tick++ }.semantics { contentDescription = if (x.made) "Acerto" else "Erro" }) { mark(x.made, center, 7.dp.toPx()) } } } } } }
        Legend(Modifier.padding(top = 8.dp)) } }
    if (d.versus) { val l = s.detail.split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 2 && (score == null || it[0] != "placar") } }; if (l.isNotEmpty()) { Pack("1 contra 1") { l.forEachIndexed { i, (k, v) -> Line(null, k.replaceFirstChar { it.uppercase() }, v, last = i == l.lastIndex, end = {}, click = null) } } } }
    if (d.contest) Duo({ ContestCard(store, shots, s.player) }, { each() }) else each()
    PlaceMap(shots)
    if (shots.any { it.arc.size >= 4 }) Pack("Arcos", pad = true) { ArcBoard(shots, hint) }
    val ang = shots.mapNotNull { it.release }; val ent = shots.mapNotNull { it.entry }
    if (ang.size >= 2) { val m = ang.average(); val sd = sqrt(ang.sumOf { (it - m) * (it - m) } / ang.size)
        Pack("Ângulos", pad = true) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Stat("%.0f°".format(m), "saída média", Modifier.weight(1f), center = true); Bar(); Stat("±%.1f°".format(Locale("pt", "BR"), sd), "variação", Modifier.weight(1f), center = true); Bar(); Stat(if (ent.isEmpty()) "–" else "%.0f°".format(ent.average()), "entrada média", Modifier.weight(1f), center = true) }
            Text("Medidos na imagem. Só valem com a câmera de lado para o arremesso.", Modifier.padding(top = 12.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp) } }
    }
    BigButton("Criar story do resultado", Modifier.padding(top = 20.dp).fillMaxWidth(), click = story)
    TextButton({ del = true }, Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Apagar treino") }
    if (shots.any { it.arc.size > 1 }) Spacer(Modifier.height(64.dp)) // lugar do aviso do rodapé
    if (del) AlertDialog({ del = false }, { TextButton({ del = false; store.deleteSessions(listOf(id)); back() }) { Text("Apagar") } }, dismissButton = { TextButton({ del = false }) { Text("Manter") } }, title = { Text("Apagar este treino?") }, text = { Text("Os arremessos dele saem das suas estatísticas. Não dá para desfazer.") })
}

/** Desafio de 3 pontos: carrinho por carrinho e a classificação entre os jogadores do aparelho. */
@Composable private fun ContestCard(store: Store, shots: List<SavedShot>, me: Long) {
    val made = shots.map { it.made }; val d = Drills.byId("tres_pontos"); val total = app.chua.core.Contest.score(made)
    Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) { Num("$total", Big.RESULT); Text("de ${app.chua.core.Contest.MAX} pontos", Modifier.padding(start = 10.dp, bottom = 10.dp), Soft); Spacer(Modifier.weight(1f)); Stars(d.starsFor(total.toFloat()), 24, Modifier.padding(bottom = 10.dp)) }
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().background(Card, Round).padding(horizontal = 16.dp, vertical = 8.dp)) {
        d.route.forEachIndexed { i, p -> val l = made.drop(i * 5).take(5); Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.label, Modifier.weight(1f), fontSize = 15.sp); Canvas(Modifier.size(110.dp, 20.dp).semantics { contentDescription = "${l.count { it }} de ${l.size}" }) { if (l.isNotEmpty()) rackBalls(l, Offset(0f, size.height / 2), size.width / 5) }
            Num("${app.chua.core.Contest.score(l)}", Big.ROW, if (l.isEmpty()) Soft else Ink, Modifier.width(34.dp).wrapContentWidth(Alignment.End)) } } }
    val table = remember(store.version) { store.players().mapNotNull { p -> Progress(store, p).best(d)?.let { p to it } }.sortedByDescending { it.second } }
    if (table.size > 1) Pack("Classificação", pad = true) { table.forEachIndexed { i, (p, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Num("${i + 1}º", Big.ROW, if (i == 0) Gold else Soft, Modifier.width(40.dp)); Text(p.name, Modifier.weight(1f), fontWeight = if (p.id == me) FontWeight.SemiBold else FontWeight.Normal); Num("%.0f".format(v), Big.ROW) } } }
}

@Composable private fun PlaceMap(shots: List<SavedShot>) {
    val spots = shots.filter { it.spot != null }.groupBy { it.spot!! }.mapValues { e -> e.value.count { it.made } to e.value.size }
    val dots = shots.filter { it.x != null && it.y != null }
    if (spots.isNotEmpty() || dots.isNotEmpty()) Pack("Mapa de arremessos", pad = true) { if (dots.isEmpty()) HeatCourt(spots)
        else if (wide()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) { CourtMap(emptyMap(), null, Modifier.width(artWidth(1.15f)), dots = dots); Column(Modifier.weight(1f)) { Legend(); Zones(spots) } }
        else { CourtMap(emptyMap(), null, dots = dots); Legend(Modifier.padding(top = 6.dp)); Zones(spots) } }
}

/** Cada região da quadra num anel que se fecha: a parte verde são os acertos (a mesma cor do mapa). Três por linha, ou mais se couber. */
@Composable private fun Zones(spots: Map<Spot, Pair<Int, Int>>) {
    val l = spots.entries.sortedByDescending { it.value.second }; if (l.isEmpty()) return
    val top = l.filter { it.value.second >= 3 && it.value.first > 0 }.maxWithOrNull(compareBy({ it.value.first.toFloat() / it.value.second }, { it.value.second }))?.key
    BoxWithConstraints(Modifier.padding(top = 20.dp).fillMaxWidth()) { val gap = 8.dp; val n = (maxWidth / 104.dp).toInt().coerceIn(3, 5); val ring = ((maxWidth - gap * (n - 1)) / n * .72f).coerceIn(56.dp, 84.dp)
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) { l.chunked(n).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap)) { row.forEach { (p, v) -> Ring(p.label, v.first, v.second, p == top, ring, Modifier.weight(1f)) }; repeat(n - row.size) { Spacer(Modifier.weight(1f)) } } } } }
}
/** Anel de progresso: verde é o que entrou, cinza o que faltou. No meio, a porcentagem; embaixo, a região e os acertos. */
@Composable private fun Ring(name: String, made: Int, total: Int, best: Boolean, ring: androidx.compose.ui.unit.Dp, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) { contentDescription = "$name: $made acertos em $total arremessos, ${pct(made, total)}%${if (best) ", a melhor região" else ""}" }, horizontalAlignment = Alignment.CenterHorizontally) {
    val part by androidx.compose.animation.core.animateFloatAsState(made.toFloat() / total.coerceAtLeast(1), androidx.compose.animation.core.tween(700)); val k = ring.value / 76f
    Box(Modifier.size(ring), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val w = 6.dp.toPx() * k; val st = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round); val o = Offset(w / 2, w / 2); val z = Size(size.width - w, size.height - w)
            drawArc(Rule, 0f, 360f, false, o, z, style = st); if (part > 0f) drawArc(Make, -90f, 360f * part, false, o, z, style = st) }
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${pct(made, total)}", color = Ink, fontSize = (22 * k).sp, lineHeight = (22 * k).sp, fontWeight = FontWeight.SemiBold, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
            Text("%", Modifier.padding(start = 1.dp, bottom = (2 * k).dp), color = Soft, fontSize = (12 * k).sp, lineHeight = (12 * k).sp, fontWeight = FontWeight.Medium) } }
    Text(name, Modifier.padding(top = 6.dp), color = Ink, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
    Text("$made de $total", Modifier.padding(top = 1.dp), color = Soft, fontSize = 12.sp, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (best) Text("melhor região", Modifier.padding(top = 3.dp).background(Make.copy(alpha = .16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp), color = Make, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold)
}

@Composable private fun ProgressTab(store: Store) {
    val pl = store.player; val p = remember(store.version, pl) { Progress(store, pl) }
    TabPage {
        Head("Evolução"); if (store.team) Who(store)
        if (store.team && pl.id == NOBODY.id) { Text("Escolha um atleta para ver a evolução dele.", Modifier.padding(top = 10.dp), color = Soft, fontSize = 16.sp, lineHeight = 22.sp); return@TabPage }
        Duo({ Column(Modifier.fillMaxWidth().then(if (wide()) Modifier.padding(top = 16.dp) else Modifier).clip(Round).background(Card).padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Stat(thousands(p.total), "arremessos", Modifier.weight(1f), center = true); Bar(); Stat(if (p.total == 0) "–" else "${pct(p.made, p.total)}%", "acerto geral", Modifier.weight(1f), center = true); Bar(); Stat("${p.bestRun}", "melhor sequência", Modifier.weight(1f), center = true) }
            if (p.total > 0) Split(p.made, p.total, Modifier.padding(top = 18.dp)) }
        Pack("Últimos 14 dias", pad = true) { DaysChart(p) } }, {
        Pack("Notas", "de 0 a 99") { p.ratings.forEachIndexed { i, (n, v) -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Rule)
            Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Fit(n, 15f, Modifier.width(136.dp), if (v == null) Soft else Ink, min = 7f)
                Box(Modifier.weight(1f).height(4.2.dp).clip(RoundedCornerShape(3.dp)).background(Rule)) { if (v != null) Box(Modifier.fillMaxWidth(v / 100f).fillMaxHeight().background(Ball, RoundedCornerShape(3.dp))) }
                Box(Modifier.width(40.dp), Alignment.CenterEnd) { Num(v?.toString() ?: "–", 18, if (v == null) Soft else Ink) } } } }
        if (p.ratings.any { it.second == null }) Text("Sem nota ainda: falta treinar esse tipo de exercício.", Modifier.padding(start = 4.dp, top = 8.dp), color = Soft, fontSize = 13.sp) })
        val spots = p.recent.filter { it.spot != null }.groupBy { it.spot!! }.mapValues { e -> e.value.count { it.made } to e.value.size }
        if (spots.isNotEmpty()) Pack("De onde você acerta", spots.values.sumOf { it.second }.let { if (it >= 200) "últimos 200" else "$it ${if (it == 1) "arremesso" else "arremessos"}" }, pad = true) { HeatCourt(spots) }
        val won = p.medals.count { it.won }
        Pack("Medalhas", "$won de ${p.medals.size}", pad = true) { BoxWithConstraints(Modifier.fillMaxWidth()) { val n = if (maxWidth < 560.dp) 3 else (maxWidth / 130.dp).toInt().coerceIn(4, 7) // em pé: sempre 3 por linha
            val side = ((maxWidth - 8.dp * (n - 1)) / n * .8f).coerceIn(56.dp, 76.dp)
            // As ganhas primeiro; depois, as que estão mais perto.
            Column(verticalArrangement = Arrangement.spacedBy(22.dp)) { p.medals.sortedWith(compareByDescending<Medal> { it.won }.thenByDescending { it.part }).chunked(n).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { row.forEach { m -> MedalCell(m, Modifier.weight(1f), side) }; repeat(n - row.size) { Spacer(Modifier.weight(1f)) } } } } } }
    }
}
private fun thousands(n: Int) = java.text.NumberFormat.getIntegerInstance(Locale("pt", "BR")).format(n)

/** Uma medalha: o metal diz a dificuldade e o número, a meta. A que falta fica só no contorno, com o quanto já foi. */
@Composable private fun MedalCell(m: Medal, modifier: Modifier, side: androidx.compose.ui.unit.Dp = 76.dp) = Column(modifier.semantics(mergeDescendants = true) { contentDescription = "${m.name}. ${m.how}. ${if (m.won) "Conquistada" else "Faltam ${thousands(m.goal - m.now)}"}" }, horizontalAlignment = Alignment.CenterHorizontally) {
    val metal = listOf(Color(0xFFD08B5B) to Color(0xFF8A4F2A), Color(0xFFD9DEE5) to Color(0xFF8B95A3), Color(0xFFF6CF62) to Color(0xFFB57A10))[m.tier]; val rule = Rule; val soft = Soft
    Box(Modifier.size(side), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val c = center; val r = size.minDimension / 2
            fun hex(k: Float) = androidx.compose.ui.graphics.Path().apply { for (i in 0 until 6) { val a = Math.toRadians(60.0 * i - 90); val x = c.x + (k * Math.cos(a)).toFloat(); val y = c.y + (k * Math.sin(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
            fun soft(w: Float) = androidx.compose.ui.graphics.drawscope.Stroke(w, join = androidx.compose.ui.graphics.StrokeJoin.Round, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            if (m.won) { val b = Brush.linearGradient(listOf(metal.first, metal.second), Offset(0f, 0f), Offset(size.width, size.height)); drawPath(hex(r * .9f), b); drawPath(hex(r * .9f), b, style = soft(r * .14f)); drawPath(hex(r * .72f), Color.White.copy(alpha = .5f), style = soft(1.4.dp.toPx())) }
            else { drawPath(hex(r * .9f), rule, style = soft(2.5.dp.toPx())); if (m.part > 0f) { val q = android.graphics.PathMeasure(hex(r * .9f).let { p -> android.graphics.Path(p.asAndroidPath()) }, false); val cut = android.graphics.Path(); q.getSegment(0f, q.length * m.part, cut, true); drawPath(cut.asComposePath(), Ball, style = soft(2.5.dp.toPx())) } } }
        Fit(m.badge, 25f * side.value / 76f, Modifier.width(side * .63f), if (!m.won) soft else if (m.tier == 0) Color.White else Color(0xFF1B1D21), FontWeight.Bold, 11f, Board, androidx.compose.ui.text.style.TextAlign.Center) }
    Text(m.name, Modifier.padding(top = 6.dp), color = if (m.won) Ink else Soft, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    Text(if (m.won || m.now == 0) m.how else "${thousands(m.now)} de ${thousands(m.goal)}", Modifier.padding(top = 2.dp), color = Soft, fontSize = 11.sp, lineHeight = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** Acertos e erros por dia, empilhados. Toque num dia para ver os números. */
@Composable private fun DaysChart(p: Progress) {
    val today = LocalDate.now(); val days = (13 downTo 0).map { today.minusDays(it.toLong()) }
    val v = days.map { d -> p.sessions.filter { it.day == d }.let { l -> l.sumOf { it.made } to l.sumOf { it.total - it.made } } }
    val top = v.maxOf { it.first + it.second }; var sel by remember { mutableIntStateOf(13) }
    if (top == 0) { Text("Nenhum arremesso nesse período.", color = Soft); return }
    Text("${if (sel == 13) "Hoje" else days[sel].format(DAY)}: ${v[sel].first} ${if (v[sel].first == 1) "acerto" else "acertos"}, ${v[sel].second} ${if (v[sel].second == 1) "erro" else "erros"}", color = Soft)
    Row(Modifier.fillMaxWidth().height(if (wide()) 104.dp else 150.dp).padding(top = 8.dp)) { v.forEachIndexed { i, (a, b) ->
        Canvas(Modifier.weight(1f).fillMaxHeight().background(if (i == sel) Raised else Color.Transparent, RoundedCornerShape(6.dp)).clickable { sel = i }.semantics { contentDescription = "${days[i].format(DAY)}: $a acertos, $b erros" }) {
            val w = minOf(size.width * .62f, 24.dp.toPx()); val x = (size.width - w) / 2; val k = (size.height - 6.dp.toPx()) / top; val rr = CornerRadius(4.dp.toPx()); val gap = 2.dp.toPx()
            val ha = a * k; val hb = b * k
            fun bar(y: Float, h: Float, c: Color, round: Boolean) { if (h <= 0f) return; if (round) { drawRoundRect(c, Offset(x, y), Size(w, h), rr); if (h > rr.y) drawRect(c, Offset(x, y + h / 2), Size(w, h / 2)) } else drawRect(c, Offset(x, y), Size(w, h)) }
            bar(size.height - ha, ha, Make, b == 0); bar(size.height - ha - hb, hb - if (a > 0) gap else 0f, Miss, true)
        } } }
    HorizontalDivider(color = Rule); Legend()
}
