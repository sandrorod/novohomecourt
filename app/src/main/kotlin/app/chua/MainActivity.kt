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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sqrt

class ChuaApp : Application() { val store by lazy { Store(this) } }

private sealed interface Screen {
    data object Tabs : Screen
    data class Shoot(val drill: Drill, val players: List<Player>, val video: Uri? = null) : Screen
    data class Intro(val drill: Drill) : Screen
    data class Moves(val drill: Drill, val video: Uri? = null, val round: Int = 0) : Screen
    data class Detail(val id: Long, /** De onde se veio, para voltar ao mesmo lugar. */ val from: Screen = Tabs) : Screen
    data class Past(val drill: Drill, val from: Screen = Tabs) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val store = (application as ChuaApp).store
        // Só na versão de teste: abre um treino direto, com um vídeo no lugar da câmera.
        val test = if (BuildConfig.TEST) intent.getStringExtra("treino")?.let { d -> val v = intent.getStringExtra("video")?.let(Uri::parse); val k = Drills.byId(d); if (k.mode == null) Screen.Shoot(k, listOf(store.player), v) else Screen.Moves(k, v) } else null
        setContent { ChuaTheme { Root(store, test) } }
    }
}

@Composable private fun Root(store: Store, first: Screen?) {
    val ctx = LocalContext.current; val coach = remember { Coach(ctx, store) }; DisposableEffect(Unit) { onDispose { coach.close() } }
    var screen by remember { mutableStateOf(first ?: Screen.Tabs) }; var tab by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<Screen?>(null) }; var denied by remember { mutableStateOf(false) }; var rival by remember { mutableStateOf<Drill?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) pending?.let { screen = it } else denied = true; pending = null }
    fun withCamera(s: Screen) { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) screen = s else { pending = s; ask.launch(Manifest.permission.CAMERA) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) screen = Screen.Shoot(Drills.shooting.first(), listOf(store.player), u) }
    fun start(d: Drill) { if (d.mode != null) withCamera(Screen.Moves(d)) else if (d.duel) rival = d else withCamera(Screen.Shoot(d, listOf(store.player))) }
    fun open(d: Drill) { screen = Screen.Intro(d) }

    when (val s = screen) {
        is Screen.Shoot -> key(s) { ShootScreen(s.drill, s.players, s.video, store, coach) { id -> screen = if (id == null) Screen.Tabs else Screen.Detail(id) } }
        is Screen.Intro -> { BackHandler { screen = Screen.Tabs }; IntroScreen(store, s.drill, { screen = Screen.Tabs }, { screen = Screen.Past(s.drill, s) }) { start(s.drill) } }
        is Screen.Moves -> key(s) { BodyScreen(s.drill, store.player, s.video, store, coach, { screen = s.copy(round = s.round + 1) }, { screen = Screen.Past(s.drill) }) { screen = Screen.Tabs } }
        is Screen.Detail -> { BackHandler { screen = s.from }; Page { DetailScreen(store, s.id) { screen = s.from } } }
        is Screen.Past -> { BackHandler { screen = s.from }; Page { PastScreen(store, s.drill, { screen = s.from }) { screen = Screen.Detail(it, s) } } }
        Screen.Tabs -> { val side = wide(); Scaffold(bottomBar = {
            if (!side) NavigationBar(containerColor = Card) { listOf("Treinar", "Histórico", "Evolução", "Ajustes").forEachIndexed { i, t ->
                NavigationBarItem(tab == i, { tab = i }, { TabIcon(i, tab == i) }, label = { Text(t) }, colors = NavigationBarItemDefaults.colors(indicatorColor = Raised, selectedTextColor = Ink, unselectedTextColor = Soft)) } }
        }) { p -> Row(Modifier.padding(p)) {
            if (side) NavigationRail(containerColor = Card) { Spacer(Modifier.weight(1f)); listOf("Treinar", "Histórico", "Evolução", "Ajustes").forEachIndexed { i, t ->
                NavigationRailItem(tab == i, { tab = i }, { TabIcon(i, tab == i) }, label = { Text(t) }, colors = NavigationRailItemDefaults.colors(indicatorColor = Raised, selectedTextColor = Ink, unselectedTextColor = Soft)) }; Spacer(Modifier.weight(1f)) }
            when (tab) {
            0 -> TrainTab(store, ::open, { start(Drills.shooting.first()) }, { screen = Screen.Past(Drills.shooting.first()) }) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            1 -> HistoryTab(store) { screen = Screen.Detail(it) }
            2 -> ProgressTab(store); else -> SettingsTab(store) } } } }
    }
    if (denied) AlertDialog({ denied = false }, { TextButton({ denied = false; ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }) { Text("Abrir ajustes") } },
        dismissButton = { TextButton({ denied = false }) { Text("Agora não") } }, title = { Text("O app precisa da câmera") }, text = { Text("É por ela que os arremessos são contados. As imagens não saem do celular.") })
    rival?.let { d -> val others = store.players().filter { it.id != store.player.id }
        AlertDialog({ rival = null }, { TextButton({ rival = null }) { Text("Cancelar") } }, title = { Text("Contra quem?") }, text = { Column {
            if (others.isEmpty()) Text("Cadastre outro jogador na aba Ajustes para jogar um duelo.")
            for (o in others) TextButton({ rival = null; withCamera(Screen.Shoot(d, listOf(store.player, o))) }) { Text(o.name) } } }) }
}

@Composable private fun TabIcon(i: Int, on: Boolean) { val c = if (on) Ball else Soft
    Canvas(Modifier.size(24.dp)) { val u = size.width / 24; val w = 2 * u; val st = androidx.compose.ui.graphics.drawscope.Stroke(w)
        when (i) {
            0 -> { drawCircle(c, 9 * u, style = st); drawLine(c, Offset(3 * u, 12 * u), Offset(21 * u, 12 * u), w); drawLine(c, Offset(12 * u, 3 * u), Offset(12 * u, 21 * u), w) }
            1 -> for (k in 0..2) { drawCircle(c, 1.6f * u, Offset(4 * u, (6 + 6 * k) * u)); drawLine(c, Offset(9 * u, (6 + 6 * k) * u), Offset(21 * u, (6 + 6 * k) * u), w) }
            2 -> { drawLine(c, Offset(3 * u, 18 * u), Offset(9 * u, 12 * u), w); drawLine(c, Offset(9 * u, 12 * u), Offset(14 * u, 15 * u), w); drawLine(c, Offset(14 * u, 15 * u), Offset(21 * u, 6 * u), w) }
            else -> { drawLine(c, Offset(3 * u, 8 * u), Offset(21 * u, 8 * u), w); drawLine(c, Offset(3 * u, 16 * u), Offset(21 * u, 16 * u), w); drawCircle(c, 3 * u, Offset(8 * u, 8 * u)); drawCircle(c, 3 * u, Offset(16 * u, 16 * u)) }
        } } }

@Composable private fun Page(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp), content = content)
@Composable private fun TabPage(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp), content = content)
@Composable private fun H(t: String) = Text(t, Modifier.padding(top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)

/** Cartaz de um treino: a cena ocupa tudo e o nome fica embaixo. */
@Composable private fun Poster(d: Drill, stars: Int, go: () -> Unit) = Column(Modifier.width(156.dp).clickable(onClick = go)) {
    Box(Modifier.fillMaxWidth().height(196.dp).clip(Round)) {
        Scene(d, Modifier.fillMaxSize(), scale = .82f, foot = .88f)
        Text(d.length, Modifier.align(Alignment.TopStart).padding(8.dp).background(Glass, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp), Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
    Text(d.name, Modifier.padding(top = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
    Row(verticalAlignment = Alignment.CenterVertically) { Text(listOf("Fácil", "Médio", "Difícil")[d.hard - 1], color = Soft, fontSize = 13.sp); if (d.stars.isNotEmpty() && stars > 0) Stars(stars, 10, Modifier.padding(start = 8.dp)) }
}

@Composable private fun TrainTab(store: Store, open: (Drill) -> Unit, shoot: () -> Unit, past: () -> Unit, video: () -> Unit) {
    val pl = store.player; val p = remember(store.version, pl) { Progress(store, pl) }; val free = Drills.shooting.first()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(LocalDate.now().format(TODAY).replaceFirstChar { it.uppercase() }, color = Soft, fontSize = 14.sp); Text(pl.name, style = MaterialTheme.typography.headlineLarge, maxLines = 1) }
            Row(Modifier.border(1.dp, Rule, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp)) { Mini("${p.dayStreak}", if (p.dayStreak == 1) "dia seguido" else "dias seguidos"); Mini("${p.allStars}", "estrelas") }
        }
        val side = wide(); val hero = @Composable { m: Modifier -> Box(m.clip(RoundedCornerShape(20.dp))) {
            Scene(free, Modifier.fillMaxSize(), run = true, foot = if (side) .48f else .49f, scale = .42f)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, .62f to Card.copy(alpha = .85f), 1f to Card)))
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                Text("Arremesso livre", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-.3).sp)
                Text(if (p.todayShots == 0) "A câmera conta cada cesta e cada erro" else "${p.todayShots} ${if (p.todayShots == 1) "arremesso" else "arremessos"} hoje", Modifier.padding(top = 2.dp, bottom = 14.dp), Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { BigButton("Arremessar", click = shoot); BigButton("Usar vídeo", strong = false, click = video) }
                TextButton(past, contentPadding = PaddingValues(0.dp)) { Text("Ver histórico", color = Color.White, fontSize = 15.sp) }
            }
        } }
        val daily = @Composable {
        Text("Treino do dia", Modifier.padding(start = 18.dp, top = if (side) 0.dp else 28.dp, bottom = if (side) 4.dp else 10.dp), style = MaterialTheme.typography.titleLarge)
        p.daily.forEach { d -> val ok = d.id in p.doneToday
            Row(Modifier.padding(horizontal = 18.dp, vertical = 5.dp).fillMaxWidth().clip(Round).background(Card).clickable { open(d) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Scene(d, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)), scale = .95f)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(d.name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Text("${d.group.title}, ${d.length}", color = Soft, fontSize = 14.sp) }
                Canvas(Modifier.size(30.dp).semantics { contentDescription = if (ok) "Feito" else "A fazer" }) { val st = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()); if (ok) { drawCircle(Lime); drawLine(Dark, Offset(size.width * .28f, size.height * .52f), Offset(size.width * .44f, size.height * .68f), st.width); drawLine(Dark, Offset(size.width * .44f, size.height * .68f), Offset(size.width * .73f, size.height * .34f), st.width) } else drawCircle(Rule, size.width / 2 - st.width, style = st) }
            } } }
        // Deitado, o destaque e o treino do dia dividem a largura.
        if (side) Row(Modifier.padding(start = 18.dp)) { hero(Modifier.weight(1f).height(262.dp)); Column(Modifier.weight(1f)) { daily() } }
        else { hero(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(384.dp)); daily() }
        for (g in Group.entries) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 12.dp)) { Text(g.title, style = MaterialTheme.typography.titleLarge); Text(g.about, color = Soft, fontSize = 14.sp) }
            LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(Drills.all.filter { it.group == g && it.id != free.id }, { it.id }) { d -> Poster(d, p.stars(d)) { open(d) } } }
        }
    }
}
@Composable private fun Mini(v: String, l: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) { Num(v, 20); Text(l, color = Soft, fontSize = 11.sp) }

/** Apresentação do treino antes da câmera: demonstração, como fazer e metas. */
@Composable private fun IntroScreen(store: Store, d: Drill, back: () -> Unit, past: () -> Unit, go: () -> Unit) {
    val p = remember(store.version) { Progress(store, store.player) }; val best = p.best(d)
    Box(Modifier.fillMaxSize().background(Ground)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp)) {
            Box(Modifier.fillMaxWidth().height(if (wide()) 250.dp else 400.dp)) { Scene(d, Modifier.fillMaxSize(), run = true, scale = .78f, foot = .86f)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.7f to Color.Transparent, 1f to Ground)))
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp)) { Text(d.group.title, color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text(d.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = (-.5).sp) } }
            Column(Modifier.padding(horizontal = 20.dp).widthIn(max = 640.dp)) {
                Text(d.about, Modifier.padding(top = 6.dp), fontSize = 17.sp, lineHeight = 24.sp)
                Row(Modifier.fillMaxWidth().padding(top = 20.dp)) { Stat(d.length, "duração", Modifier.weight(1f)); Stat(listOf("Fácil", "Médio", "Difícil")[d.hard - 1], "nível", Modifier.weight(1f)); Stat(best?.let { "%.0f".format(it) } ?: "–", "seu recorde", Modifier.weight(1f)) }
                if (d.stars.isNotEmpty()) Row(Modifier.padding(top = 20.dp).fillMaxWidth().background(Card, Round).padding(16.dp), Arrangement.SpaceBetween) { d.stars.forEachIndexed { i, v -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Stars(i + 1, 16); Num("$v", 24, if ((best ?: -1f) >= v) Gold else Ink, Modifier.padding(top = 8.dp)) } } }
                PastCard(store, d, Modifier.padding(top = 12.dp), past)
                val how = d.steps.ifEmpty { listOf("Apoie o celular firme, em pé ou deitado, com o aro e o arremessador na imagem.", "O app acha o aro sozinho e começa a contar. Com as linhas da quadra à vista, ele também marca de onde você arremessou.", "Arremesse. Acertos e erros são contados sozinhos, e a voz diz o placar.") }
                H("Como fazer")
                how.forEachIndexed { i, t -> Row(Modifier.padding(vertical = 8.dp)) { Box(Modifier.size(26.dp).border(1.5.dp, Rule, RoundedCornerShape(13.dp)), Alignment.Center) { Text("${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }; Text(t, Modifier.padding(start = 12.dp), fontSize = 16.sp, lineHeight = 22.sp) } }
            }
        }
        Box(Modifier.safeDrawingPadding().padding(14.dp)) { RoundIcon("Voltar", back, color = Glass) { val w = 2.5.dp.toPx(); drawLine(Color.White, Offset(size.width * .57f, size.height * .33f), Offset(size.width * .41f, size.height * .5f), w); drawLine(Color.White, Offset(size.width * .41f, size.height * .5f), Offset(size.width * .57f, size.height * .67f), w) } }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Ground))).navigationBarsPadding().padding(20.dp)) { BigButton("Começar", Modifier.fillMaxWidth(), click = go) }
    }
}

private val TODAY = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "BR"))
val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d 'de' MMM", Locale("pt", "BR"))
private fun Session.headline() = when { total > 0 -> "$made/$total"; drill == "salto" -> "%.0f cm".format(score); else -> "%.0f".format(score ?: 0f) }

@Composable private fun HistoryTab(store: Store, open: (Long) -> Unit) {
    val list = store.sessions(store.player.id)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 18.dp)) {
        item { Head("Histórico") }
        if (list.isEmpty()) item { Text("Seus treinos aparecem aqui assim que você terminar o primeiro.", color = Soft) }
        items(list, { it.id }) { s -> Row(Modifier.fillMaxWidth().clickable(s.total > 0 || s.detail.isNotEmpty()) { open(s.id) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(Drills.byId(s.drill).name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Text(s.day.format(DAY), color = Soft, fontSize = 14.sp) }
            Column(horizontalAlignment = Alignment.End) { Num(s.headline(), 26); if (s.total > 0) Text("${s.made * 100 / s.total}%", color = Soft, fontSize = 14.sp) } }; HorizontalDivider(color = Rule) }
    }
}

@Composable private fun DetailScreen(store: Store, id: Long, back: () -> Unit) {
    val ctx = LocalContext.current; var tick by remember { mutableIntStateOf(0) }; var del by remember { mutableStateOf(false) }
    val shots = remember(tick, store.version) { store.shots(id) }
    val s = remember(tick, store.version) { store.players().flatMap { store.sessions(it.id) }.firstOrNull { it.id == id } } ?: return
    val made = shots.count { it.made }; var r = 0; val best = shots.maxOfOrNull { r = if (it.made) r + 1 else 0; r } ?: 0
    Head(Drills.byId(s.drill).name, back) { TextButton({
        val t = if (shots.isEmpty()) "${Drills.byId(s.drill).name}: ${s.headline()}. Treinei com o Chuá." else "${Drills.byId(s.drill).name}: $made de ${shots.size} (${if (shots.isEmpty()) 0 else made * 100 / shots.size}%), melhor sequência de $best. Treinei com o Chuá."
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) }) { Text("Compartilhar") } }
    Text(s.day.format(DAY), color = Soft)
    if (shots.isEmpty()) { val d = Drills.byId(s.drill); val v = s.score ?: 0f
        if (d.stars.isNotEmpty()) Stars(d.starsFor(v), 28, Modifier.padding(top = 20.dp)); Num("%.0f".format(v), 96, Lime, Modifier.padding(top = 10.dp)); Text(if (d.mode == app.chua.core.Mode.JUMP) "centímetros" else "pontos", color = Soft)
        Facts(s.detail.split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 2 }?.let { it[0] to it[1] } }, Modifier.padding(top = 18.dp)) }
    else {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
        Num(if (shots.isEmpty()) "–" else "${made * 100 / shots.size}%", 64); Spacer(Modifier.width(16.dp))
        Stat("$made", "acertos", Modifier.weight(1f)); Stat("${shots.size - made}", "erros", Modifier.weight(1f)); Stat("$best", "seguidas", Modifier.weight(1f))
    }
    H("Arremesso por arremesso"); Text("Contou errado? Toque na marca para trocar.", color = Soft, fontSize = 14.sp)
    shots.chunked(8).forEach { row -> Row { row.forEach { x -> Canvas(Modifier.size(42.dp).clickable(onClickLabel = "Trocar") { store.setMade(x.id, !x.made); tick++ }.semantics { contentDescription = if (x.made) "Acerto" else "Erro" }) { mark(x.made, center, 9.dp.toPx()) } } } }
    Legend()
    val map = @Composable { PlaceMap(shots) }
    map()
    val ang = shots.mapNotNull { it.release }; val ent = shots.mapNotNull { it.entry }
    if (ang.size >= 2) { H("Ângulos"); val m = ang.average(); val sd = sqrt(ang.sumOf { (it - m) * (it - m) } / ang.size)
        Row(Modifier.fillMaxWidth()) { Stat("%.0f°".format(m), "saída média", Modifier.weight(1f)); Stat("±%.1f°".format(sd), "variação", Modifier.weight(1f)); Stat(if (ent.isEmpty()) "–" else "%.0f°".format(ent.average()), "entrada média", Modifier.weight(1f)) }
        Text("Medidos na imagem. Só valem com a câmera de lado para o arremesso.", Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.sp) }
    }
    TextButton({ del = true }, Modifier.padding(top = 18.dp), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Apagar treino") }
    if (del) AlertDialog({ del = false }, { TextButton({ del = false; store.deleteSession(id); back() }) { Text("Apagar") } }, dismissButton = { TextButton({ del = false }) { Text("Manter") } }, title = { Text("Apagar este treino?") }, text = { Text("Os arremessos dele saem das suas estatísticas. Não dá para desfazer.") })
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

@Composable private fun SettingsTab(store: Store) {
    var edit by remember { mutableStateOf<Player?>(null) }
    TabPage {
        Head("Ajustes")
        Text("Jogadores", style = MaterialTheme.typography.titleLarge)
        for (p in store.players()) Row(Modifier.fillMaxWidth().clickable { store.select(p) }, verticalAlignment = Alignment.CenterVertically) { RadioButton(p.id == store.player.id, { store.select(p) }); Column(Modifier.weight(1f)) { Text(p.name); Text("${p.heightCm} cm", color = Soft, fontSize = 13.sp) }; TextButton({ edit = p }) { Text("Editar") } }
        TextButton({ edit = Player(0, "", 170) }) { Text("Adicionar jogador") }
        H("Durante o treino")
        Toggle("Arco da bola", store.showArc, { store.showArc = it }, "Desenha a trajetória na tela"); Toggle("Histórico de arcos", store.arcHistory, { store.arcHistory = it }, "Deixa na tela o arco de todos os arremessos do treino"); Toggle("Esqueleto do jogador", store.showSkeleton, { store.showSkeleton = it }, "Linhas sobre o corpo. Gasta mais bateria")
        Toggle("Voz", store.voice, { store.voice = it }, "Fala o placar a cada arremesso"); Toggle("Sons", store.sound, { store.sound = it })
        Toggle("Câmera de lado", store.sideView, { store.sideView = it }, "Ligue se o celular filma da lateral da quadra. O mapa usa isso para calcular o lugar, e só assim dá para medir ângulos.")
        H("Como posicionar o celular"); Text("Use um tripé ou apoie firme. O aro, a tabela e o arremessador precisam aparecer, com espaço acima do aro para o arco. Quanto maior o aro na imagem, melhor a contagem. Evite sol direto na lente.", color = Soft)
        H("Privacidade"); Text("As imagens são analisadas no celular e não são enviadas para lugar nenhum. Só ficam guardadas se você tocar em Gravar treino: aí o vídeo vai para a galeria do próprio celular. O app não usa internet.", color = Soft)
    }
    edit?.let { p -> var name by remember(p) { mutableStateOf(p.name) }; var h by remember(p) { mutableStateOf("${p.heightCm}") }; val cm = h.toIntOrNull()
        AlertDialog({ edit = null }, { TextButton({ if (p.id == 0L) store.select(store.addPlayer(name.trim(), cm!!)) else store.savePlayer(p.copy(name = name.trim(), heightCm = cm!!)); edit = null }, enabled = name.isNotBlank() && cm != null && cm in 80..250) { Text("Salvar") } },
            dismissButton = { TextButton({ edit = null }) { Text("Cancelar") } }, title = { Text(if (p.id == 0L) "Novo jogador" else "Editar jogador") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(name, { name = it.take(24) }, label = { Text("Nome") }, singleLine = true); OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, label = { Text("Altura em cm") }, supportingText = { Text("Usada para medir o salto") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) } }) }
}
