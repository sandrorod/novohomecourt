package app.chua

import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.border
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun reais(c: Int) = "R$ " + java.text.NumberFormat.getNumberInstance(java.util.Locale("pt", "BR")).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }.format(c / 100.0)

/** O que cada plano dá. Os mesmos pontos da página de vendas, em poucas palavras. */
private val FOR_YOU = listOf("Todos os treinos, quantas vezes quiser", "Mapa da quadra com o aproveitamento por região", "Gravação só dos lances e stories com o placar", "Desafios, duelos e OnFire", "Histórico guardado, também em um celular novo")
private val FOR_TEAM = listOf("Plano Pro para cada jogador, no celular de cada um", "Treinos criados por você, com a frequência que você define", "Quem já fez e quem falta, em cada treino", "Cestas, erros e aproveitamento de todo o elenco", "Troca de jogadores a qualquer momento")

/** Escolher, trocar e pagar um plano: para quem, quantos jogadores, mensal ou anual e um botão só. O pagamento abre no checkout da Greenn. */
@Composable fun PlansScreen(store: Store, account: Account, back: () -> Unit) {
    val uri = LocalUriHandler.current; val open = { u: String -> runCatching { uri.openUri(u) }; Unit }
    var offers by remember { mutableStateOf(Offer.all) }; var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { account.offers()?.let { offers = it }; ready = true }
    val plan = store.plan; val paid = plan.tierAt() != Tier.FREE; val mine = offers.firstOrNull { paid && it.name == plan.name }
    var team by rememberSaveable { mutableStateOf(plan.tierAt() == Tier.TEAM) }; var per by rememberSaveable { mutableStateOf(mine?.per ?: "ano") }
    // Uma quantidade só, para o mensal e o anual.
    val sizes = offers.filter { it.team }.flatMap { it.packs.keys }.distinct().sorted()
    var players by rememberSaveable { mutableIntStateOf(if (plan.tierAt() == Tier.TEAM) sizes.firstOrNull { it >= plan.seats } ?: sizes.last() else 10) }
    if (sizes.isNotEmpty() && players !in sizes) players = sizes.first()
    val n = if (team) players else 1; val month = offers.firstOrNull { it.team == team && it.per == "mês" }; val year = offers.firstOrNull { it.team == team && it.per == "ano" }
    val pick = (if (per == "ano") year else month) ?: year ?: month
    Head("Planos", back)
    Text(if (paid) "Hoje você usa o ${plan.name}${if (plan.tierAt() == Tier.TEAM) ", com ${plan.seats} vagas" else ""}" + (if (plan.forever) ", para sempre." else if (plan.until > 0) ", até ${day(plan.until)}." else ".") else "Hoje você usa o plano grátis: um treino de arremesso e um exercício de cada categoria a cada 7 dias.", color = Soft, fontSize = 15.sp, lineHeight = 21.sp)
    Segments(listOf("Individual", "Time"), if (team) 1 else 0, Modifier.padding(top = 18.dp)) { team = it == 1 }
    if (team) { Label("Jogadores"); Segments(sizes.map { "$it" }, sizes.indexOf(players), says = { "$it jogadores" }) { players = sizes[it] } }
    Label("Pagamento")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).selectableGroup()) {
        year?.let { o -> val total = o.price(n); val save = month?.let { it.price(n) * 12 - total } ?: 0
            Period("Anual", if (save > 0) "Economia de ${reais(save)}" else "Pagamento único no ano", reais(total), "${reais(total / 12)} por mês", pick == o, o == mine) { per = "ano" } }
        if (year != null && month != null) HorizontalDivider(Modifier.padding(start = 50.dp), color = Rule)
        month?.let { o -> Period("Mensal", "Cancele quando quiser", reais(o.price(n)), "por mês", pick == o, o == mine) { per = "mês" } } }
    if (pick != null) {
        if (team) { val pack = pick.packs[n] ?: 0; Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 12.dp), Arrangement.spacedBy(3.dp)) { Sum("Plano time", reais(pick.cents)); Sum("$n jogadores, ${reais(pack / n)} cada${if (pick.per == "ano") " no ano" else ""}", reais(pack)) } }
        val url = pick.url(n); val same = pick == mine && (!team || n == plan.seats)
        if (url != null) BigButton("${if (same) "Renovar" else "Assinar"} por ${reais(pick.price(n))}", Modifier.fillMaxWidth().padding(top = 18.dp)) { open(url) }
        else if (ready) Text("O pagamento deste plano ainda não está disponível.", Modifier.fillMaxWidth().padding(top = 18.dp).clip(RoundedCornerShape(14.dp)).background(Raised).padding(16.dp), color = Soft, fontSize = 15.sp, textAlign = TextAlign.Center)
        else Spacer(Modifier.height(74.dp)) }
    Text("Renova sozinho até você cancelar. Você tem 7 dias para desistir e receber de volta.", Modifier.padding(top = 10.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
    Label(if (team) "Incluído no time" else "Incluído")
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp)) { for (t in if (team) FOR_TEAM else FOR_YOU) Row { Glyph(Ic.CHECK, Lime, 20, Modifier.padding(top = 1.dp)); Text(t, Modifier.padding(start = 12.dp), fontSize = 15.sp, lineHeight = 21.sp) } }
    Label("Já assinou?")
    AlreadyPaid(store, account, paid && account.payments.isNotEmpty()) { open("https://adm.greenn.com.br") }
    LegalLinks()
}

@Composable private fun Label(t: String) = Text(t, Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium)
@Composable private fun Sum(what: String, value: String) = Row(Modifier.fillMaxWidth()) { Text(what, Modifier.weight(1f), color = Soft, fontSize = 14.sp); Text(value, color = Soft, fontSize = 14.sp) }

/** Escolha em uma barra só: as opções dividem a largura e a escolhida fica destacada. */
@Composable internal fun Segments(options: List<String>, at: Int, modifier: Modifier = Modifier, says: (String) -> String = { it }, pick: (Int) -> Unit) =
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card).padding(4.dp).selectableGroup()) { options.forEachIndexed { i, t -> val on = i == at
        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(9.dp)).background(if (on) Ink else Color.Transparent).selectable(on, role = Role.RadioButton) { pick(i) }.semantics { contentDescription = says(t) }, Alignment.Center) {
            Fit(t, 15f, Modifier.padding(horizontal = 4.dp), if (on) Ground else Ink, if (on) FontWeight.SemiBold else FontWeight.Normal, min = 9f, align = TextAlign.Center) } } }

/** Mensal ou anual: a marca de escolha, o nome e, à direita, o preço. */
@Composable private fun Period(name: String, note: String, price: String, under: String, on: Boolean, mine: Boolean, pick: () -> Unit) =
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = pick).padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(22.dp)) { val r = size.minDimension / 2; if (on) { drawCircle(Ball, r); drawCircle(Color.White, r * .4f) } else drawCircle(Soft, r - 1.dp.toPx(), style = Stroke(1.6.dp.toPx())) }
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) { Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text(if (mine) "Seu plano atual" else note, Modifier.padding(top = 2.dp), color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
        Column(horizontalAlignment = Alignment.End) { Text(price, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1); Text(under, Modifier.padding(top = 2.dp), color = Soft, fontSize = 13.sp, maxLines = 1) } }

/** Quem já pagou (ou trocou de celular) puxa o plano na hora, sem esperar. Quem tem assinatura também abre a Greenn por aqui. */
@Composable private fun AlreadyPaid(store: Store, account: Account, manage: Boolean, greenn: () -> Unit) { val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Card)) {
        Line(Ic.RESEND, if (busy) "Procurando…" else "Atualizar meu plano", last = !manage, note = said ?: "O plano entra sozinho. Pague com o e-mail da sua conta${account.email?.let { ", $it" }.orEmpty()}.", end = {}) { if (busy) return@Line; busy = true; scope.launch { val ok = account.sync(); busy = false
            said = if (!ok) "Sem internet. Tente de novo." else if (store.plan.tierAt() != Tier.FREE) "Tudo certo: ${store.plan.name}." else "Ainda não achamos um pagamento para ${account.email}. Pix e cartão entram em minutos; boleto leva até 3 dias úteis." } }
        if (manage) Line(Ic.CARD, "Minhas assinaturas na Greenn", last = true, note = "Trocou de plano? Cancele a assinatura antiga para não pagar as duas.") { greenn() } } }

/** Conta de time: escolher o atleta e já começar, ou ir criar o primeiro. */
@Composable fun ChooseDialog(b: Block, store: Store, close: () -> Unit, create: () -> Unit, pick: (Player) -> Unit) { val l = store.trainers(); var who by remember { mutableStateOf<Player?>(null) }
    AlertDialog(close, { if (l.isEmpty()) TextButton(create) { Text("Ir para Atletas") } else TextButton({ who?.let(pick) }, enabled = who != null) { Text("Começar") } }, dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Quem vai treinar?") },
        text = { Column(Modifier.fillMaxWidth()) { Text(if (l.isEmpty()) "${b.text} Crie ou ative um atleta para começar." else b.text, color = Soft)
            if (l.isNotEmpty()) PickPlayer(l, who, Modifier.padding(top = 16.dp)) { who = it } } }) }

/** Select de um atleta: o campo mostra quem está escolhido e o toque abre a lista logo abaixo, com a foto e o nome. */
@Composable internal fun PickPlayer(l: List<Player>, now: Player?, modifier: Modifier = Modifier, pick: (Player) -> Unit) { var open by remember { mutableStateOf(false) }; var w by remember { mutableIntStateOf(0) }
    Box(modifier.fillMaxWidth().onSizeChanged { w = it.width }) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Raised).border(1.dp, if (open) Ball else Rule, RoundedCornerShape(12.dp)).clickable(role = androidx.compose.ui.semantics.Role.DropdownList) { open = true }.semantics { contentDescription = "Atleta: ${now?.name ?: "nenhum escolhido"}" }.heightIn(min = 60.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (now != null) Face(now.look, 36.dp, Modifier.padding(end = 0.dp), now.name)
            Text(now?.name ?: "Escolher atleta", Modifier.weight(1f).padding(start = if (now != null) 12.dp else 2.dp, end = 8.dp), color = if (now == null) Ball else Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Glyph(Ic.DOWN, if (now == null) Ball else Soft, 20) }
        androidx.compose.material3.DropdownMenu(open, { open = false }, Modifier.width(with(androidx.compose.ui.platform.LocalDensity.current) { w.toDp() }).heightIn(max = 340.dp), containerColor = Raised, shape = RoundedCornerShape(12.dp)) {
            for (p in l) Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.RadioButton) { open = false; pick(p) }.semantics { selected = p.id == now?.id }.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Face(p.look, 36.dp, name = p.name)
                Text(p.name, Modifier.weight(1f).padding(horizontal = 12.dp), color = Ink, fontSize = 16.sp, fontWeight = if (p.id == now?.id) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); if (p.id == now?.id) Glyph(Ic.CHECK, Ball, 22) } } } }

/** Limite do grátis atingido: contador até liberar e o caminho para assinar. */
@Composable fun BlockDialog(b: Block, close: () -> Unit, plans: () -> Unit) {
    var now by remember { mutableLongStateOf(TrueTime.now()) }
    LaunchedEffect(b) { while (true) { now = TrueTime.now(); if (b.until != null && now >= b.until) { close(); break }; delay(1000) } }
    if (b.until == null) { AlertDialog(close, { TextButton(close) { Text("Entendi") } }, title = { Text("Treino bloqueado") }, text = { Text(b.text) }); return }
    if (b.coach) { AlertDialog(close, { TextButton(close) { Text("Entendi") } }, title = { Text("Ainda não é hora") }, text = { Column(Modifier.fillMaxWidth()) { Text(b.text)
        Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(14.dp)).background(Raised).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Libera em", color = Soft, fontSize = 13.sp); Text(waitText(b.until - now), color = Ball, fontWeight = FontWeight.Bold, fontSize = 24.sp, textAlign = TextAlign.Center) } } }); return }
    AlertDialog(close, { Column(Modifier.fillMaxWidth()) { BigButton("Assinar plano", Modifier.fillMaxWidth(), click = plans); TextButton(close, Modifier.align(Alignment.CenterHorizontally)) { Text("Agora não") } } },
        title = { Text("Limite do plano grátis") }, text = { Column(Modifier.fillMaxWidth()) { Text(b.text)
            Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(14.dp)).background(Raised).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Libera de novo em", color = Soft, fontSize = 13.sp); Text(waitText(b.until - now), color = Ball, fontWeight = FontWeight.Bold, fontSize = 24.sp, textAlign = TextAlign.Center) }
            Text("Com um plano pago, você treina quantas vezes quiser.", Modifier.padding(top = 14.dp), color = Soft, fontSize = 14.sp) } })
}
