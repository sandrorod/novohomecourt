package app.chua

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.text.NumberFormat
import java.util.Locale

private val BRL = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"))
private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

/** Lojinha: produtos de parceiros por categoria, com pesquisa. O toque abre a loja. */
@Composable fun ColumnScope.ShopScreen(account: Account) {
    var shop by remember { mutableStateOf<Shop?>(null) }; var failed by remember { mutableStateOf(false) }; var tries by remember { mutableIntStateOf(0) }
    var find by rememberSaveable { mutableStateOf("") }; var only by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(tries) { failed = false; val s = account.shop(); if (s == null) failed = shop == null else shop = s }
    // Produto lançado no painel aparece sem precisar sair da tela: relê a cada 20 s e ao voltar para o app.
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(20_000); account.shop()?.let { shop = it } } }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) { val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tries++ }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) } }
    val s = shop
    if (s == null) { if (failed) { Text("Sem conexão com a lojinha agora.", Modifier.padding(top = 12.dp), fontSize = 17.sp); TextButton({ tries++ }, Modifier.padding(top = 4.dp)) { Text("Tentar de novo") } }
        else Text("Carregando…", Modifier.padding(top = 12.dp), color = Soft); return }
    if (s.items.isEmpty()) { Text("A lojinha ainda está vazia. Volte daqui a pouco.", Modifier.padding(top = 12.dp), fontSize = 17.sp, lineHeight = 24.sp); return }
    TextField(find, { find = it.take(60) }, Modifier.fillMaxWidth(), placeholder = { Text("O que você procura?", color = Soft) },
        singleLine = true, shape = RoundedCornerShape(26.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        colors = TextFieldDefaults.colors(focusedContainerColor = Raised, unfocusedContainerColor = Raised, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Ball),
        leadingIcon = { Glyph(Ic.SEARCH, Soft, 20) },
        trailingIcon = if (find.isNotEmpty()) ({ IconBtn(Ic.CLOSE, "Limpar a pesquisa", box = 36, fill = Color.Transparent) { find = "" } }) else null)
    if (s.categories.size > 1) Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(22.dp)) {
            Tab("Tudo", only == null) { only = null }; for (c in s.categories) Tab(c.name, only == c.id) { only = c.id } }
        HorizontalDivider(color = Rule) }
    val q = plain(find.trim()); val cols = if (wide()) 4 else 2 // grade, como nas lojas de aplicativo
    var any = false
    for (c in s.categories) { if (only != null && only != c.id) continue
        val l = s.items.filter { it.category == c.id && (q.isEmpty() || plain(it.name).contains(q) || plain(it.text).contains(q)) }; if (l.isEmpty()) continue; any = true
        if (only == null) Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(c.name, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp)
            Text("${l.size} ${if (l.size == 1) "item" else "itens"}", color = Soft, fontSize = 13.sp) }
        else Spacer(Modifier.height(14.dp))
        for (row in l.chunked(cols)) Row(Modifier.fillMaxWidth().padding(bottom = 18.dp).height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
            for (i in row) Product(account, i, Modifier.weight(1f).fillMaxHeight()); repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } } }
    if (!any) Text("Nada encontrado para \"${find.trim()}\".", Modifier.padding(top = 20.dp), color = Soft, fontSize = 16.sp)
    Text("Links de parceiros: o LABS Mais Basquete pode ganhar uma comissão nas compras, sem custo a mais para você. Preço, estoque e entrega são da loja e podem mudar.", Modifier.padding(top = 18.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable private fun Product(account: Account, i: ShopItem, modifier: Modifier) { val ctx = LocalContext.current; val uri = LocalUriHandler.current
    val pic by produceState<ImageBitmap?>(null, i.id, i.imageAt) { value = account.shopImage(ctx.cacheDir, i)?.let { f -> withContext(Dispatchers.IO) { runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= 480) k *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = k })?.asImageBitmap() }.getOrNull() } } }
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Abrir na loja") { runCatching { uri.openUri(account.shopLink(i)) } }
        .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(i.name.ifBlank { "Produto" }, i.price?.let { BRL.format(it / 100.0) }, i.text.ifBlank { null }).joinToString(", ") }) {
        Box(Modifier.fillMaxWidth().aspectRatio(.92f).clip(RoundedCornerShape(16.dp)).background(Color.White), Alignment.Center) {
            pic?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Glyph(Ic.BAG, Color(0xFFB8BCC4), 34) }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp).padding(top = 9.dp, bottom = 4.dp)) {
            // Preço primeiro: "R$" e centavos menores, como em etiqueta de loja.
            if (i.price != null) Row(verticalAlignment = Alignment.Bottom) {
                Text("R$", Modifier.padding(bottom = 3.dp, end = 3.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text(NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR")).format(i.price / 100), fontSize = 21.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, color = Ink, letterSpacing = (-.4).sp)
                Text(",%02d".format(i.price % 100), Modifier.padding(bottom = 3.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink) }
            if (i.name.isNotBlank()) Text(i.name, Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Ink.copy(alpha = .92f))
            if (i.text.isNotBlank()) Text(i.text, Modifier.padding(top = 4.dp), color = Soft, fontSize = 12.5.sp, lineHeight = 16.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Categoria em aba, com risco embaixo da escolhida. */
@Composable private fun Tab(t: String, on: Boolean, click: () -> Unit) = Column(Modifier.clickable(onClick = click).padding(top = 8.dp).width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(t, Modifier.padding(bottom = 9.dp), fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) Ink else Soft, maxLines = 1)
    Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(if (on) Ball else Color.Transparent))
}
