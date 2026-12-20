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
@Composable fun ColumnScope.ShopScreen(account: Account, back: () -> Unit) {
    var shop by remember { mutableStateOf<Shop?>(null) }; var failed by remember { mutableStateOf(false) }; var tries by remember { mutableIntStateOf(0) }
    var find by rememberSaveable { mutableStateOf("") }; var only by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(tries) { failed = false; val s = account.shop(); if (s == null) failed = shop == null else shop = s }
    Head("Lojinha", back)
    val s = shop
    if (s == null) { if (failed) { Text("Sem conexão com a lojinha agora.", Modifier.padding(top = 12.dp), fontSize = 17.sp); TextButton({ tries++ }, Modifier.padding(top = 4.dp)) { Text("Tentar de novo") } }
        else Text("Carregando…", Modifier.padding(top = 12.dp), color = Soft); return }
    if (s.items.isEmpty()) { Text("A lojinha ainda está vazia. Volte daqui a pouco.", Modifier.padding(top = 12.dp), fontSize = 17.sp, lineHeight = 24.sp); return }
    OutlinedTextField(find, { find = it.take(60) }, Modifier.fillMaxWidth(), placeholder = { Text("Pesquisar produto") },
        singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        trailingIcon = if (find.isNotEmpty()) ({ IconBtn(Ic.CLOSE, "Limpar a pesquisa", box = 36, fill = Color.Transparent) { find = "" } }) else null)
    if (s.categories.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
        Chip("Tudo", only == null) { only = null }; for (c in s.categories) Chip(c.name, only == c.id) { only = if (only == c.id) null else c.id } }
    val q = plain(find.trim()); val cols = if (wide()) 4 else 2 // grade, como nas lojas de aplicativo
    var any = false
    for (c in s.categories) { if (only != null && only != c.id) continue
        val l = s.items.filter { it.category == c.id && (q.isEmpty() || plain(it.name).contains(q) || plain(it.store).contains(q)) }; if (l.isEmpty()) continue; any = true
        Text(c.name, Modifier.padding(top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        for (row in l.chunked(cols)) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(IntrinsicSize.Max), Arrangement.spacedBy(6.dp)) {
            for (i in row) Product(account, i, Modifier.weight(1f).fillMaxHeight()); repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } } }
    if (!any) Text("Nada encontrado para \"${find.trim()}\".", Modifier.padding(top = 20.dp), color = Soft, fontSize = 16.sp)
    Text("Links de parceiros: o Chuá pode ganhar uma comissão nas compras, sem custo a mais para você. Preço, estoque e entrega são da loja e podem mudar.", Modifier.padding(top = 18.dp), color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable private fun Product(account: Account, i: ShopItem, modifier: Modifier) { val ctx = LocalContext.current; val uri = LocalUriHandler.current
    val pic by produceState<ImageBitmap?>(null, i.id, i.imageAt) { value = account.shopImage(ctx.cacheDir, i)?.let { f -> withContext(Dispatchers.IO) { runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= 480) k *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = k })?.asImageBitmap() }.getOrNull() } } }
    Column(modifier.clip(RoundedCornerShape(6.dp)).background(Card).clickable(onClickLabel = "Abrir na loja") { runCatching { uri.openUri(account.shopLink(i)) } }
        .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(i.name, i.price?.let { BRL.format(it / 100.0) }, "na ${i.store}").joinToString(", ") }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White), Alignment.Center) {
            pic?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Glyph(Ic.BAG, Color(0xFFB8BCC4), 34) }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp).padding(top = 6.dp, bottom = 8.dp)) {
            Text(i.name, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 34.dp))
            Spacer(Modifier.weight(1f))
            Text(i.price?.let { BRL.format(it / 100.0) } ?: "Ver preço na loja", Modifier.padding(top = 6.dp), fontSize = if (i.price != null) 16.sp else 13.sp, fontWeight = FontWeight.Bold, color = Ball, maxLines = 1)
            Text(i.store, Modifier.padding(top = 1.dp), color = Soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
