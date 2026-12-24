package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun many(v: Int, one: String, more: String) = "$v ${if (v == 1) one else more}"
/** Quanto dura a soma dos exercícios com tempo; "mais de" quando algum não tem. Nulo: nenhum tem. */
internal fun lasts(l: List<Drill>): String? { val s = l.mapNotNull { it.chosen ?: it.span }; return if (s.isEmpty()) null else (if (s.size < l.size) "mais de " else "") + "${(s.sum() / 60f).roundToInt().coerceAtLeast(1)} min" }

/** Rosto do boneco do atleta, sem toque. Quem ainda não montou o seu boneco aparece pelas iniciais: um time de rostos iguais não ajuda a achar ninguém. */
@Composable internal fun Face(look: Look?, size: Dp, modifier: Modifier = Modifier, name: String) { val plain = look == null || look.let { it.copy(shirt = Look().shirt, trim = Look().trim, shoe = Look().shoe, number = Look().number) } == Look()
    if (plain) { val l = name.trim().split(' ').filter { it.isNotEmpty() }; val tag = (l.firstOrNull()?.take(1).orEmpty() + if (l.size > 1) l.last().take(1) else "").uppercase()
        Box(modifier.size(size).clip(CircleShape).background(Courts[Math.floorMod(name.hashCode(), Courts.size)]), Alignment.Center) { Text(tag, color = Color.White, fontSize = (size.value * .36f).sp, lineHeight = (size.value * .4f).sp, fontWeight = FontWeight.Bold, maxLines = 1) }; return }
    val ctx = LocalContext.current; var img by remember(look) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(look) { img = withContext(Dispatchers.IO) { Athlete.frame(ctx, "drible", 0, 450, look) } }
    Canvas(modifier.size(size).clip(CircleShape).background(Raised)) { img?.let { drawImage(it, srcOffset = IntOffset(103, 124), srcSize = IntSize(170, 170), dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()), filterQuality = FilterQuality.High) } } }

/** O alto da ficha de um treino, igual ao abrir e ao editar: na cor da quadra dele, com o primeiro exercício ao lado do nome. */
@Composable internal fun SheetTop(court: Color, d: Drill, bar: @Composable RowScope.() -> Unit, body: @Composable ColumnScope.() -> Unit) = if (wide()) Column(Modifier.fillMaxSize().background(court)) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, content = bar); Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), content = body)
    CompositionLocalProvider(LocalCourt provides court) { Scene(d, Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp), foot = .95f, fit = 4.dp) } }
else Box(Modifier.fillMaxWidth().clipToBounds()) { val foot = .97f
    // A quadra corre inteira por trás do nome; o boneco fica nela, à direita.
    Canvas(Modifier.matchParentSize()) { backdrop(foot, court) }
    Box(Modifier.matchParentSize(), Alignment.CenterEnd) { CompositionLocalProvider(LocalCourt provides court) { Scene(d, Modifier.width(144.dp).fillMaxHeight(), foot = foot, fit = 24.dp) } }
    Column(Modifier.fillMaxWidth()) { Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, content = bar)
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 140.dp, bottom = 40.dp).heightIn(min = 100.dp), Arrangement.Bottom, content = body) } }

/** O teclado está aberto. Deitado, quase não sobra tela: o botão some enquanto se escreve, para o campo aparecer. */
@Composable internal fun typing() = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

/** O corpo da ficha: em pé, [top] rola com o resto e o botão fica embaixo; deitado, a capa e o botão ficam à esquerda e só o conteúdo rola. */
@Composable internal fun ColumnScope.SheetBody(scroll: androidx.compose.foundation.ScrollState, top: @Composable () -> Unit, act: @Composable (Modifier) -> Unit, note: @Composable () -> Unit = {}, body: @Composable ColumnScope.() -> Unit) =
    if (wide()) Row(Modifier.weight(1f).fillMaxWidth()) { Column(Modifier.width(280.dp).fillMaxHeight()) { Box(Modifier.weight(1f)) { top() }; if (!typing()) act(Modifier.padding(14.dp, 10.dp)) }
        Column(Modifier.weight(1f).fillMaxHeight()) { Column(Modifier.weight(1f).verticalScroll(scroll), content = body); note() } }
    else { Column(Modifier.weight(1f).verticalScroll(scroll)) { top(); body() }; HorizontalDivider(color = Rule); note(); act(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) }

/** Página em janela própria: a faixa da hora leva a cor de [top], e os ícones dela e os de baixo se leem nos dois temas. */
@Composable internal fun Sheet(top: Color, content: @Composable BoxScope.() -> Unit) {
    val win = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window; val low = Ground.luminance() > .5f; val high = top.luminance() > .5f
    SideEffect { win?.let { w -> w.setDimAmount(0f); androidx.core.view.WindowInsetsControllerCompat(w, w.decorView).run { isAppearanceLightStatusBars = high; isAppearanceLightNavigationBars = low } } }
    Surface(Modifier.fillMaxSize(), color = Ground) { Column { Box(Modifier.fillMaxWidth().background(top).statusBarsPadding()); Box(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))).imePadding(), Alignment.TopCenter, content = content) } } }

/** Ajustes > Treinos do time: uma linha por treino; o toque abre a ficha dele. */
@Composable fun PlansSection(account: Account, store: Store, edit: (Planning) -> Unit) { var shown by rememberSaveable { mutableStateOf<Long?>(null) }
    if (account.plans.isEmpty()) { CompositionLocalProvider(LocalCourt provides Courts[0]) { Scene(Drills.byId("ritmo"), Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)), run = true, foot = .94f, fit = 12.dp) }
        Text("Monte o primeiro treino do time", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge)
        Text("Você escolhe os exercícios, a ordem e quem recebe. Cada atleta vê o treino no celular dele.", Modifier.padding(top = 4.dp, bottom = 16.dp), color = Soft, fontSize = 15.sp, lineHeight = 21.sp)
        BigButton("Montar treino", Modifier.fillMaxWidth()) { edit(Planning()) }; return }
    // Os ligados primeiro; os desativados, no fim e apagados.
    val cols = if (wide()) 2 else 1; Grid(account.plans.sortedBy { !it.active }, cols, 20.dp) { i, plan -> key(plan.id) { Column { val ids = plan.known; if (i >= cols) HorizontalDivider(Modifier.padding(start = 98.dp), color = Rule)
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir ${plan.title}") { shown = plan.id }.padding(vertical = 14.dp).alpha(if (plan.active) 1f else .55f), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalCourt provides courtOf(plan)) { Scene(ids.firstOrNull()?.let { plan.drill(it) } ?: Drills.byId("ritmo"), Modifier.size(84.dp).clip(RoundedCornerShape(10.dp)), foot = .94f, fit = 6.dp) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(plan.title, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (plan.active) many(ids.size, "exercício", "exercícios") + (lasts(ids.map { plan.drill(it) })?.let { ", $it" } ?: "") else "Desativado", Modifier.padding(top = 2.dp), color = Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { val faces = plan.members.mapNotNull { account.playerOf(it) }.take(4)
                    if (faces.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) { for (p in faces) Face(p.look, 28.dp, Modifier.border(2.dp, Ground, CircleShape), p.name) }
                    val today = plan.members.count { m -> done(account, store, plan, m) }
                    Text(if (today > 0) "$today de ${plan.members.size} em dia" else many(plan.members.size, "atleta", "atletas"), Modifier.padding(start = if (faces.isEmpty()) 0.dp else 8.dp), color = if (today > 0) Make else Soft, fontSize = 14.sp, maxLines = 1) } }
            Glyph(Ic.NEXT, Soft, 20) } } } }
    account.plans.firstOrNull { it.id == shown }?.let { PlanSheet(account, store, it, edit) { shown = null } }
}
@Composable private fun done(account: Account, store: Store, plan: CoachPlan, member: Long): Boolean { val p = account.playerOf(member) ?: return false; val ids = plan.known
    return remember(store.version, plan, p.id) { ids.isNotEmpty() && account.turn(plan, p).done.containsAll(ids) } }

/** A ficha de um treino do time, em tela inteira: os exercícios na ordem, quem recebe e como cada um está. */
@Composable private fun PlanSheet(account: Account, store: Store, plan: CoachPlan, edit: (Planning) -> Unit, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val scope = rememberCoroutineScope(); var asking by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var erro by remember { mutableStateOf<String?>(null) }; val ids = plan.known; val all = ids.map { plan.drill(it) }
    Sheet(courtOf(plan)) { Column(Modifier.widthIn(max = 960.dp).fillMaxSize()) {
        SheetBody(rememberScrollState(), { SheetTop(courtOf(plan), all.firstOrNull() ?: Drills.byId("ritmo"), { IconBtn(Ic.BACK, "Voltar", box = 42, color = Color.White, fill = Color.Black.copy(alpha = .25f), click = close) }) {
                Text(plan.title, color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(paceText(plan.times, plan.days).replaceFirstChar { it.uppercase() } + (lasts(all)?.let { ", $it" } ?: ""), Modifier.padding(top = 5.dp), color = Color.White.copy(alpha = .88f), fontSize = 15.sp, lineHeight = 20.sp) } }, { m -> BigButton("Editar treino", Modifier.fillMaxWidth().then(m)) { edit(Planning(plan)) } }) {
            erro?.let { Text(it, Modifier.padding(horizontal = 18.dp).padding(top = 14.dp), color = Miss, fontSize = 15.sp, lineHeight = 20.sp) }
            if (!plan.active) Text("Desativado: os atletas não veem este treino.", Modifier.padding(horizontal = 18.dp).padding(top = 16.dp), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            Title(many(ids.size, "exercício", "exercícios"), "Mudar os exercícios") { edit(Planning(plan, at = 2)) }
            Grid(all, if (wide()) 2 else 1) { i, d -> Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Num("${i + 1}", 18, Soft, Modifier.width(28.dp)); CompositionLocalProvider(LocalCourt provides courtOf(plan)) { Scene(d, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)), foot = .94f, fit = 5.dp) }
                Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(d.name, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold); Text(d.length, Modifier.padding(top = 1.dp), color = Soft, fontSize = 14.sp, lineHeight = 18.sp) } } }
            Title(many(plan.members.size, "atleta", "atletas"), "Mudar os atletas") { edit(Planning(plan, at = 1)) }
            Grid(plan.members, if (wide()) 2 else 1) { _, mid -> val m = account.members.firstOrNull { it.id == mid }; val p = account.playerOf(mid); val r = remember(store.version, p?.id, plan) { p?.let { store.rounds(it.id, plan.id) }.orEmpty() }
                val full = r.filter { it.drills.containsAll(ids) }; val now = r.firstOrNull()?.takeIf { it.day == java.time.LocalDate.now() && it !in full }; val ok = done(account, store, plan, mid)
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).alpha(if (m?.active == false) .55f else 1f), verticalAlignment = Alignment.CenterVertically) { Face(p?.look, 44.dp, name = m?.name ?: p?.name ?: "?")
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text((m?.name ?: p?.name ?: "Atleta removido") + if (m?.active == false) " (inativo)" else "", fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (now != null) "Fazendo hoje, ${ids.count { it in now.drills }} de ${ids.size}" else if (full.isEmpty()) (if (r.isEmpty()) "Ainda não fez" else "Começou ${r[0].day.near()}, não terminou") else "Completou ${many(full.size, "vez", "vezes")}, a última ${full[0].day.near()}", Modifier.padding(top = 1.dp), color = if (now != null) Ball else Soft, fontSize = 14.sp, lineHeight = 18.sp) }
                    if (ok) Glyph(Ic.CHECK, Make, 22) } }
            HorizontalDivider(Modifier.padding(top = 20.dp), color = Rule)
            Act(Ic.POWER, if (plan.active) "Desativar treino" else "Ativar treino", if (plan.active) "Some do celular dos atletas até você ativar de novo" else "Volta a aparecer no celular dos atletas") { if (!busy) { busy = true; scope.launch { val r = account.setPlanActive(plan, !plan.active); erro = if (r.ok) null else r.message; busy = false } } }
            Act(Ic.TRASH, "Apagar treino", null, Miss) { asking = true }; Spacer(Modifier.height(16.dp)) }
    } }
    if (asking) AlertDialog({ asking = false }, { TextButton({ asking = false; scope.launch { val r = account.deletePlan(plan); if (r.ok) close() else erro = r.message } }) { Text("Apagar", color = Miss) } }, dismissButton = { TextButton({ asking = false }) { Text("Cancelar") } },
        title = { Text("Apagar “${plan.title}”?") }, text = { Text("O treino some da lista dos atletas. O que eles já fizeram continua no histórico.") })
}
@Composable private fun Title(text: String, label: String, click: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton(click) { Text("Mudar", Modifier.semantics { contentDescription = label }, color = Ball, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } }
@Composable private fun Act(icon: Ic, text: String, note: String?, color: Color = Ink, click: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = click).heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(icon, color, 22)
    Column(Modifier.padding(start = 16.dp)) { Text(text, color = color, fontSize = 16.sp, fontWeight = FontWeight.Medium); if (note != null) Text(note, color = Soft, fontSize = 13.sp, lineHeight = 17.sp) } }
