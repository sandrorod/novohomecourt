package app.chua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

/** Escolher, trocar e pagar um plano. O pagamento abre no checkout da Greenn. */
@Composable fun PlansScreen(store: Store, account: Account, back: () -> Unit) {
    val uri = LocalUriHandler.current
    var offers by remember { mutableStateOf(Offer.all) }; var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { account.offers()?.let { offers = it }; ready = true }
    val plan = store.plan; val paid = plan.tierAt() != Tier.FREE
    var team by remember { mutableStateOf(plan.tierAt() == Tier.TEAM) }
    Head(if (paid) "Trocar plano" else "Assinar plano", back)
    Text(if (paid) "Seu plano agora: ${plan.name}${if (plan.tierAt() == Tier.TEAM) ", ${plan.seats} vagas" else ""}." else "Você está no plano grátis: um treino de arremesso e um exercício de cada categoria a cada 7 dias. Em qualquer plano pago, treine quantas vezes quiser.", color = Soft)
    Row(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(8.dp)) { Chip("Para você", !team) { team = false }; Chip("Para o time", team) { team = true } }
    for (o in offers.filter { it.team == team }) key(o.id) { OfferCard(o, plan, ready) { runCatching { uri.openUri(it) } } }
    Text("Pague com o e-mail da sua conta${account.email?.let { " ($it)" }.orEmpty()}. Assim que o pagamento for aprovado, o plano entra sozinho no app. Renova sozinho até você cancelar, e você tem 7 dias para desistir.", color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
    if (paid && account.payments.isNotEmpty()) {
        Text("Trocar de plano é uma nova assinatura. Depois de pagar a nova, cancele a antiga na Greenn para não pagar as duas.", Modifier.padding(top = 10.dp), fontSize = 14.sp, lineHeight = 19.sp)
        TextButton({ runCatching { uri.openUri("https://adm.greenn.com.br") } }, contentPadding = PaddingValues(0.dp)) { Text("Abrir minhas assinaturas na Greenn") }
    }
    AlreadyPaid(store, account)
    LegalLinks()
}

/** Quem já pagou (ou trocou de celular) puxa o plano na hora, sem esperar. */
@Composable private fun AlreadyPaid(store: Store, account: Account) { val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }
    OutlinedButton({ busy = true; scope.launch { val ok = account.sync(); busy = false
        said = if (!ok) "Sem internet. Tente de novo." else if (store.plan.tierAt() != Tier.FREE) "Tudo certo: ${store.plan.name}." else "Ainda não achamos um pagamento para ${account.email}. Pix e cartão entram em minutos; boleto leva até 3 dias úteis. Confira se a compra foi feita com este e-mail." } },
        Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 48.dp), enabled = !busy, shape = RoundedCornerShape(14.dp)) { Text(if (busy) "Procurando…" else "Já paguei, atualizar meu plano", color = Ink) }
    said?.let { Text(it, Modifier.padding(top = 8.dp), color = Soft, fontSize = 14.sp, lineHeight = 19.sp) } }

@Composable private fun OfferCard(o: Offer, plan: Plan, ready: Boolean, pay: (String) -> Unit) {
    val mine = plan.tierAt() != Tier.FREE && plan.name == o.name
    val sizes = o.packs.keys.sorted()
    var n by remember(o) { mutableIntStateOf(if (!o.team) 1 else (if (mine) sizes.firstOrNull { it >= plan.seats } else 10) ?: sizes.last()) }
    val url = o.url(n)
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(if (mine) 2.dp else 1.dp, if (mine) Ball else Rule, RoundedCornerShape(18.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(o.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 18.sp); if (mine) Text("Plano atual", color = Ball, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom) { Text(reais(o.price(n)), fontWeight = FontWeight.Bold, fontSize = 28.sp); Text(" por ${o.per}", Modifier.padding(bottom = 4.dp), color = Soft) }
        if (o.team) {
            if (o.per == "ano") Text("Pague 10 meses e utilize por 12", color = Ball, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("Adicionar jogadores ao pacote", Modifier.padding(top = 14.dp, bottom = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { for (k in sizes) { val on = k == n
                Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Ball else Color.Transparent).border(1.dp, if (on) Ball else Rule, RoundedCornerShape(12.dp)).selectable(on, role = Role.RadioButton) { n = k }.semantics { contentDescription = "$k jogadores" }, Alignment.Center) {
                    Text("$k", color = if (on) Dark else Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp) } } }
            val pack = o.packs[n] ?: 0
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween) { Text("Plano time", color = Soft, fontSize = 15.sp); Text(reais(o.cents), fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), Arrangement.SpaceBetween) { Text("$n jogadores × ${reais(pack / n)}", color = Soft, fontSize = 15.sp); Text(reais(pack), fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        } else Text(if (o.per == "ano") "Economize 2 meses. Pagamento anual antecipado, equivalente a ${reais(o.cents / 12)}/mês." else "Por mês, com cobrança mensal.", color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
        if (url != null) BigButton(if (mine && (!o.team || n == plan.seats)) "Renovar" else "Assinar", Modifier.fillMaxWidth().padding(top = 14.dp)) { pay(url) }
        else if (ready) Text("O pagamento deste plano ainda não está disponível.", Modifier.padding(top = 12.dp), color = Soft, fontSize = 14.sp)
    }
}

/** Conta de time: escolher o atleta e já começar, ou ir criar o primeiro. */
@Composable fun ChooseDialog(b: Block, store: Store, close: () -> Unit, create: () -> Unit, pick: (Player) -> Unit) { val l = store.trainers()
    AlertDialog(close, { if (l.isEmpty()) TextButton(create) { Text("Ir para Jogadores") } }, dismissButton = { TextButton(close) { Text("Cancelar") } }, title = { Text("Quem vai treinar?") },
        text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { Text(if (l.isEmpty()) "${b.text} Crie ou ative um atleta para começar." else b.text, Modifier.padding(bottom = 8.dp), color = Soft)
            for (p in l) Text(p.name, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { pick(p) }.padding(horizontal = 8.dp, vertical = 1.4.dp), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp) } }) }

/** Limite do grátis atingido: contador até liberar e o caminho para assinar. */
@Composable fun BlockDialog(b: Block, close: () -> Unit, plans: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(b) { while (true) { now = System.currentTimeMillis(); if (b.until != null && now >= b.until) { close(); break }; delay(1000) } }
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
