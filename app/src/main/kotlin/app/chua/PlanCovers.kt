package app.chua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Um traço por exercício, aceso nos que já foram feitos. Com muitos, vira uma barra só. */
@Composable internal fun Steps(done: List<Boolean>, modifier: Modifier = Modifier, off: Color = Color.White.copy(alpha = .28f)) {
    if (done.size > 14) Box(modifier.fillMaxWidth().height(4.dp).background(off)) { Box(Modifier.fillMaxWidth(done.count { it } / done.size.toFloat()).fillMaxHeight().background(Color.White)) }
    else Row(modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) { for (d in done) Box(Modifier.weight(1f).height(4.dp).background(if (d) Color.White else off)) } }

/** As cores das quadras de rua. Cada treino fica sempre com a mesma, e assim se acha pela cor. */
internal val Courts = listOf(Color(0xFF1D5C8C), Color(0xFFA63D1E), Color(0xFF2B6B4A), Color(0xFF7D2A3A), Color(0xFF8A5A12))
internal val CourtNames = listOf("azul", "laranja", "verde", "vinho", "mostarda")
internal fun courtOf(p: CoachPlan) = Courts[courtIndex(p)]
/** A cor escolhida por quem montou; sem escolha, uma fixa pelo número do treino. */
internal fun courtIndex(p: CoachPlan) = p.color?.takeIf { it in Courts.indices } ?: Math.floorMod(p.id, Courts.size.toLong()).toInt()

/** Capa de um treino: em cima, o boneco fazendo [d] na quadra; embaixo, o nome e o andamento. */
@Composable private fun Cover(d: Drill?, court: Color, title: String, sub: String, steps: List<Boolean>, modifier: Modifier, big: Boolean = false, on: Boolean = false, run: Boolean = false, corner: @Composable BoxScope.() -> Unit = {}) =
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(court).background(Color.Black.copy(alpha = .22f)).then(if (on) Modifier.border(3.dp, Ink, RoundedCornerShape(12.dp)) else Modifier)) {
        Column(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalCourt provides court) { if (d != null) Scene(d, Modifier.fillMaxWidth().weight(1f), run = run, foot = .97f, fit = if (big) 14.dp else 10.dp) else Spacer(Modifier.weight(1f)) }
            Column(Modifier.fillMaxWidth().padding(horizontal = if (big) 16.dp else 12.dp).padding(top = if (big) 2.dp else 1.dp, bottom = if (big) 16.dp else 12.dp)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (big) 24.sp else 17.sp, lineHeight = if (big) 28.sp else 21.sp, letterSpacing = (-.3).sp, maxLines = if (big) 2 else 1, overflow = TextOverflow.Ellipsis)
                Text(sub, Modifier.padding(top = 1.dp, bottom = if (steps.isEmpty()) 0.dp else if (big) 12.dp else 8.dp), color = Color.White.copy(alpha = .86f), fontSize = if (big) 15.sp else 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (steps.isNotEmpty()) Steps(steps) } }
        corner() }

/** Só contar ou gravar também: vale para todos os exercícios do treino, neste celular. */
@Composable internal fun RecChoice(store: Store, plan: CoachPlan, modifier: Modifier = Modifier) { val rec = plan.id in store.recPlans
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(rec, role = Role.Switch) { store.recPlan(plan.id, it) }.heightIn(min = 60.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        // O botão vermelho das câmeras: aceso quando grava, só o aro quando não.
        Box(Modifier.size(38.dp).border(2.5.dp, if (rec) Ink else Soft, CircleShape).padding(6.dp).background(if (rec) Color(0xFFE5322D) else Color.Transparent, CircleShape))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(if (rec) "Vai gravar o treino" else "Gravar o treino", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(if (rec) "Os vídeos vão para a galeria" else "Agora o app só conta, sem vídeo", color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
        Switch(rec, null, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFE5322D), checkedThumbColor = Color.White)) } }

/**
 * Na tela de treinar: os treinos em capas, lado a lado. Escolhido um, a capa dele toma a largura e a página mostra só os seus exercícios.
 * Os já feitos vão para o fim da fila e continuam abrindo. [pad]: a margem da página, para a fila correr até a borda da tela.
 */
@Composable internal fun PlanPicker(account: Account, store: Store, player: Player, turns: Map<Long, Turn>, pick: CoachPlan?, list: List<CoachPlan>, done: (CoachPlan) -> Boolean, open: (Drill, CoachPlan) -> Unit, create: (() -> Unit)?, all: (() -> Unit)?, spot: PlanSpot, modifier: Modifier, pad: Dp, edit: ((Planning) -> Unit)? = null) {
    val coach = account.admin && player == NOBODY; var more by spot::unfolded; val side = wide(); val inset = Modifier.padding(horizontal = pad)
    LaunchedEffect(pick?.id) { if (spot.last != pick?.id) { spot.last = pick?.id; more = false } }
    val shown = if (coach) account.plans else list
    // Treino novo entra na frente: a fila volta ao começo para ele aparecer.
    var had by remember { mutableIntStateOf(shown.size) }; LaunchedEffect(shown.size) { if (shown.size > had) spot.row.scrollToItem(0); had = shown.size }
    fun ids(p: CoachPlan) = p.drills.filter { Drills.byIdOrNull(it) != null }
    fun count(k: Int) = "$k ${if (k == 1) "exercício" else "exercícios"}"
    val row = @Composable { val only = shown.size == 1 /* um só ocupa a linha inteira */; LazyRow(state = spot.row, contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(shown, { it.id }) { plan -> val l = ids(plan); val t = turns[plan.id]; val on = plan === pick; val n = l.count { t != null && it in t.done }
            val sub = when { coach -> count(l.size) + if (plan.active) "" else ", desativado"; done(plan) -> t?.next?.let { "Feito. Libera ${it.near()}" } ?: "Feito hoje"; n > 0 -> "$n de ${l.size} feitos"
                else -> (if (plan.owner != null || plan.mine) "" else "Do técnico, ") + count(l.size) }
            Cover(l.firstOrNull()?.let { plan.drill(it) }, courtOf(plan), plan.title, sub, if (coach) emptyList() else l.map { t != null && it in t.done }, (if (only) Modifier.fillParentMaxWidth() else Modifier.width(if (side) 196.dp else 210.dp)).height( if (side) 172.dp else 204.dp)
                .clickable(onClickLabel = if (coach) "Ver ${plan.title}" else "Escolher ${plan.title}") { if (coach) all?.invoke() else { store.choosePlan(player.id, plan.id); more = false } }, on = on) } } }
    Column(modifier.fillMaxWidth()) {
        if (pick == null) {
            Row(inset.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (coach) "Treinos do time" else if (account.admin) "Treinos de ${shortName(player.name)}" else "Seus treinos", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (all != null && shown.isNotEmpty()) Text("Ver todos", Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = all).padding(horizontal = 6.dp, vertical = 7.dp), color = Ball, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (create != null && shown.isNotEmpty()) IconBtn(Ic.PLUS, "Montar treino", Modifier.padding(start = 10.dp), box = 40, click = create) }
            if (shown.isNotEmpty()) row()
            // Sem nenhum: uma capa só, que já leva para montar o primeiro.
            else if (create != null) Cover(Drills.byId("ritmo"), Courts[0], if (coach) "Monte o primeiro treino do time" else "Monte o seu treino", if (coach) "Escolha os exercícios e quem recebe" else "Escolha os exercícios e a ordem", emptyList(), inset.fillMaxWidth().height(if (side) 160.dp else 190.dp).clickable(onClickLabel = "Montar treino", onClick = create)) {
                Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(44.dp).background(Ball, CircleShape), Alignment.Center) { Glyph(Ic.PLUS, Color.White, 24) } }
            else Text("Nenhum treino para ${shortName(player.name)}.", inset, color = Soft, fontSize = 15.sp)
            return@Column }
        val l = ids(pick); val t = turns.getValue(pick.id); val n = l.count { it in t.done }; val next = l.firstOrNull { it !in t.done }?.let { pick.drill(it) }
        Cover(next ?: l.firstOrNull()?.let { pick.drill(it) }, courtOf(pick), pick.title, if (next == null) t.next?.let { "Completo. Libera de novo ${it.near()}" } ?: "Completo por hoje" else "$n de ${l.size} feitos", l.map { it in t.done }, inset.fillMaxWidth().height(if (side) 190.dp else 270.dp), big = !side, run = next != null) {
            if (shown.size > 1) Text(if (more) "Fechar" else "Trocar", Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(Glass).clickable(onClickLabel = if (more) "Fechar a lista de treinos" else "Trocar de treino") { more = !more }.padding(horizontal = 12.dp, vertical = 9.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        if (more) Box(Modifier.padding(top = 12.dp)) { row() }
        if (next != null) BigButton(if (n == 0) "Começar o treino" else "Continuar: ${next.name}", inset.fillMaxWidth().padding(top = 12.dp)) { open(next, pick) }
        RecChoice(store, pick, inset.padding(top = 10.dp))
        // Só quem montou o treino muda ele; o do técnico, não.
        if (pick.mine && edit != null) BigButton("Editar treino", inset.fillMaxWidth().padding(top = 6.dp), strong = false) { edit(Planning(pick, own = true)) }
        Text("Mostrar todos os exercícios", inset.padding(top = 4.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Deixar de seguir este treino") { store.choosePlan(player.id, null); more = false }.padding(horizontal = 12.dp, vertical = 13.dp), color = Soft, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
