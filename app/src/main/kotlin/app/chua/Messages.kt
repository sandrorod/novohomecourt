package app.chua

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.blur
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val BR = Locale("pt", "BR")
private fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
private fun f(p: String) = DateTimeFormatter.ofPattern(p, BR)
/** Quando foi, do jeito que se fala: a hora de hoje, ontem, o dia da semana ou a data. */
private fun short(ms: Long, today: LocalDate = LocalDate.now()): String { val t = at(ms); val d = t.toLocalDate()
    return when { d >= today -> t.format(f("HH:mm")); d == today.minusDays(1) -> "ontem"; d > today.minusDays(7) -> t.format(f("EEEE")).substringBefore("-"); d.year == today.year -> t.format(f("d 'de' MMM")).trimEnd('.'); else -> t.format(f("dd/MM/yy")) } }
private fun long(ms: Long, today: LocalDate = LocalDate.now()): String { val t = at(ms); val d = t.toLocalDate()
    return (when (d) { today -> "Hoje"; today.minusDays(1) -> "Ontem"; else -> t.format(f(if (d.year == today.year) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy")) }) + " às " + t.format(f("HH:mm")) }

/** O sininho, com quantas mensagens ainda não foram abertas. */
@Composable fun Bell(n: Int, click: () -> Unit) = Box {
    IconBtn(Ic.BELL, if (n == 0) "Mensagens" else "Mensagens, $n ${if (n == 1) "nova" else "novas"}", box = 44, click = click)
    if (n > 0) Text(if (n > 99) "99+" else "$n", Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp).background(Ball, RoundedCornerShape(10.dp)).defaultMinSize(minWidth = 20.dp).padding(horizontal = 5.dp, vertical = 1.dp), color = Color.White, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** Todas as mensagens, das mais novas para as mais antigas. Em negrito, só o título das que ainda não foram abertas. */
@Composable fun MessagesScreen(account: Account, open: (Message) -> Unit) {
    LaunchedEffect(Unit) { account.loadMessages() }
    val l = account.messages; val today = LocalDate.now()
    if (l.isEmpty()) { Text("Nada por aqui ainda.", Modifier.padding(top = 28.dp), fontWeight = FontWeight.SemiBold, fontSize = 18.sp); Text("Novidades do app e avisos da sua conta aparecem nesta tela.", Modifier.padding(top = 4.dp), color = Soft, lineHeight = 21.sp) }
    val fresh = l.filter { !it.opened }; val scope = rememberCoroutineScope()
    if (fresh.size > 1) Text("Marcar todas como lidas", Modifier.clip(RoundedCornerShape(10.dp)).clickable { scope.launch { account.markAll(fresh) } }.padding(horizontal = 4.dp, vertical = 12.dp), color = Ball, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    l.groupBy { val d = at(it.at).toLocalDate(); when { d >= today -> "Hoje"; d > today.minusDays(7) -> "Últimos 7 dias"; else -> "Antes" } }.forEach { (day, list) ->
        Pack(day) { list.forEachIndexed { i, m -> if (i > 0) HorizontalDivider(Modifier.padding(start = 14.dp), color = Rule); Entry(account, m) { open(m) } } } }
}

/** Uma mensagem na lista: título e hora numa linha, o começo do texto na outra. A que ainda não foi aberta leva o ponto laranja. */
@Composable private fun Entry(account: Account, m: Message, open: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir", onClick = open).padding(horizontal = 14.dp, vertical = 2.4.dp).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) { if (!m.opened) Box(Modifier.padding(end = 7.dp).size(7.dp).background(Ball, RoundedCornerShape(4.dp)))
            Text(m.title, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (m.opened) FontWeight.Normal else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(short(m.at), Modifier.padding(start = 10.dp), color = Soft, fontSize = 12.sp, lineHeight = 20.sp) }
        fun many(k: String, one: String, more: String) = m.media.count { it.show == k }.let { if (it == 0) null else if (it == 1) one else "$it $more" }
        val line = m.text.lineSequence().filter { it.isNotBlank() }.joinToString(" ").ifEmpty { listOfNotNull(many("imagem", "1 imagem", "imagens"), many("video", "1 vídeo", "vídeos"), many("arquivo", "1 PDF", "PDFs")).joinToString(", ") }
        if (line.isNotEmpty()) Text(line, color = Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    // A primeira imagem, pequena. As muito pesadas só baixam quando a mensagem é aberta.
    m.media.firstOrNull { it.show == "imagem" && it.size < 3_000_000 }?.let { x -> val p = picture(account, x, 200); Box(Modifier.padding(start = 12.dp).size(38.dp).clip(RoundedCornerShape(8.dp)).background(Raised)) { p.value?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } } } ?: if (m.media.isNotEmpty()) Glyph(Ic.FILE, Soft, 18, Modifier.padding(start = 12.dp)) else Unit
}
@Composable private fun picture(account: Account, x: Media, side: Int): State<ImageBitmap?> { val ctx = LocalContext.current; return produceState<ImageBitmap?>(null, x.id) { value = account.file(ctx.cacheDir, x)?.let { bitmap(it, side) } } }
private suspend fun bitmap(f: File, side: Int): ImageBitmap? = withContext(Dispatchers.IO) { runCatching { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / side) })?.asImageBitmap() }.getOrNull() }

private val LINK = Regex("""\b(?:https?://|www\.)[^\s<>]+""", RegexOption.IGNORE_CASE)
/** O texto com os endereços clicáveis. Só http e https: nada que abra outro app escondido. */
private fun linked(t: String, color: Color = Ball) = androidx.compose.ui.text.buildAnnotatedString { var at = 0
    for (m in LINK.findAll(t)) { val u = m.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '"', '\''); append(t.substring(at, m.range.first))
        pushLink(androidx.compose.ui.text.LinkAnnotation.Url(if (u.startsWith("http", true)) u else "https://$u", androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = color, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)))); append(u); pop(); at = m.range.first + u.length }
    append(t.substring(at)) }

/** A mensagem aberta, no alto da tela: título, texto e, embaixo, os anexos em miniatura. Conta como aberta ao entrar e como lida quando o fim dela aparece na tela. */
@Composable fun MessageSheet(account: Account, m: Message, close: () -> Unit) {
    val ctx = LocalContext.current; val scroll = rememberScrollState(); val (seen, files) = remember(m.key) { m.media.partition { it.show != "arquivo" } }
    var show by remember(m.key) { mutableStateOf<Int?>(null) }
    // Expandir: a mensagem comum cresce até a tela toda; a flash abre como no primeiro aviso, com a imagem de ponta a ponta.
    var big by remember(m.key) { mutableStateOf(false) }; var flash by remember(m.key) { mutableStateOf(false) }
    // Fora da tela: quem fecha depressa também tem a abertura avisada.
    LaunchedEffect(m.key) { MessageJob.done(ctx, m); App.scope.launch { account.mark(m, "aberta") }; delay(1500); snapshotFlow { scroll.maxValue - scroll.value }.collect { if (it < 40) { App.scope.launch { account.mark(m, "lida") }; throw kotlinx.coroutines.CancellationException() } } }
    val full = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    androidx.compose.ui.window.Dialog({ if (big) big = false else close() }, full) {
        val win = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window; val pale = big && Pal.light
        SideEffect { win?.let { w -> androidx.core.view.WindowInsetsControllerCompat(w, w.decorView).run { isAppearanceLightStatusBars = pale; isAppearanceLightNavigationBars = pale } } }
        BoxWithConstraints(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClickLabel = "Fechar", onClick = close), Alignment.TopCenter) {
        // O topo da mensagem fica a 6% da altura da tela.
        Column((if (big) Modifier.fillMaxSize().background(Card).safeDrawingPadding() else Modifier.padding(top = maxHeight * .12f, start = 14.dp, end = 14.dp).widthIn(max = 620.dp).fillMaxWidth().heightIn(max = maxHeight * .8f).clip(RoundedCornerShape(16.dp)).background(Card)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { }) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) { Text(m.title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp); Text(long(m.at), Modifier.padding(top = 2.dp), color = Soft, fontSize = 13.sp, lineHeight = 17.sp) }
                IconBtn(if (big) Ic.SHRINK else Ic.EXPAND, if (big) "Diminuir" else "Abrir na tela toda", box = 44, color = Soft, fill = Color.Transparent) { if (m.flash) flash = true else big = !big }
                IconBtn(Ic.CLOSE, "Fechar", box = 44, color = Soft, fill = Color.Transparent, click = close) }
            HorizontalDivider(color = Rule)
            Column(Modifier.weight(1f, fill = big).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 18.dp).padding(top = 14.dp, bottom = 20.dp)) {
                if (m.text.isNotBlank()) SelectionContainer { Text(remember(m.text) { linked(m.text) }, color = Ink, fontSize = 16.sp, lineHeight = 24.sp) }
                // A imagem com link aparece grande e leva direto; as outras ficam em miniatura.
                val hot = if (m.link.isEmpty()) null else seen.firstOrNull { it.show == "imagem" }; hot?.let { x -> picture(account, x, 1440).value?.let { pic -> Image(pic, x.name, Modifier.padding(top = if (m.text.isBlank()) 0.dp else 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Raised).clickable(onClickLabel = "Abrir o link") { go(ctx, m.link) }.heightIn(max = if (big) 1200.dp else 420.dp), contentScale = ContentScale.Fit) } }
                if (seen.any { it != hot }) BoxWithConstraints(Modifier.padding(top = if (m.text.isBlank()) 0.dp else 16.dp).fillMaxWidth()) { val cell = (maxWidth - 16.dp) / 3
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { seen.forEachIndexed { i, x -> if (x != hot) Thumb(account, x, Modifier.size(cell)) { show = i } } } }
                for (x in files) Paper(account, x)
            } } } }
    show?.let { i -> Viewer(account, seen, i) { show = null } }
    if (flash) FlashScreen(account, m) { flash = false }
}

/** Abre um endereço no navegador ou no app dele. */
private fun go(ctx: Context, url: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }.onFailure { android.widget.Toast.makeText(ctx, "Não deu para abrir o link", android.widget.Toast.LENGTH_LONG).show() } }

/**
 * Mensagem flash: toma a tela inteira. Com imagem, é só ela, de ponta a ponta, e o toque abre o link: nenhum botão além do X. O texto e os outros anexos ficam no sininho.
 * Sem imagem, a tela fica laranja com o título e o texto. Conta como aberta ao aparecer. Depois continua no sininho.
 */
@Composable fun FlashScreen(account: Account, m: Message, close: () -> Unit) {
    val ctx = LocalContext.current; val top = m.media.firstOrNull { it.show == "imagem" }
    // null: ainda baixando. Sem conseguir a imagem, a mensagem aparece em texto.
    val got by produceState<Pair<ImageBitmap?, Boolean>>(null to (top == null)) { if (top != null) value = account.file(ctx.cacheDir, top)?.let { bitmap(it, 2048) } to true }; val pic = got.first; val words = got.second && pic == null
    LaunchedEffect(Unit) { MessageJob.done(ctx, m); App.scope.launch { account.mark(m, "aberta") } }
    fun lida() { App.scope.launch { account.mark(m, "lida") } }
    androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Os ícones da hora e da bateria acompanham a cor do fundo.
        val win = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect { win?.let { w -> androidx.core.view.WindowInsetsControllerCompat(w, w.decorView).run { isAppearanceLightStatusBars = words; isAppearanceLightNavigationBars = words } } }
        if (words) Column(Modifier.fillMaxSize().background(Color(0xFFFF6A1A)).safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) { val scroll = rememberScrollState(); val seen = m.media.filter { it.show != "arquivo" }; var show by remember { mutableStateOf<Int?>(null) }
            LaunchedEffect(Unit) { delay(1500); snapshotFlow { scroll.maxValue - scroll.value }.collect { if (it < 40) { lida(); throw kotlinx.coroutines.CancellationException() } } }
            IconBtn(Ic.CLOSE, "Fechar", Modifier.align(Alignment.End).padding(12.dp), Color.White, Dark, 46, close)
            Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 24.dp, vertical = 20.dp)) { val long = m.title.length > 34
                Text(m.title, color = Dark, fontWeight = FontWeight.Black, fontSize = if (long) 32.sp else 40.sp, lineHeight = if (long) 37.sp else 44.sp, letterSpacing = (-.8).sp)
                if (m.text.isNotBlank()) Text(remember(m.text) { linked(m.text, Dark) }, Modifier.padding(top = 14.dp), color = Dark, fontSize = 19.sp, lineHeight = 27.sp)
                if (seen.isNotEmpty()) Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(8.dp)) { seen.forEachIndexed { i, x -> Thumb(account, x, Modifier.size(104.dp)) { show = i } } }
                for (x in m.media.filter { it.show == "arquivo" }) Box(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Card).padding(horizontal = 12.dp)) { Paper(account, x) } }
            Box(Modifier.padding(horizontal = 24.dp, vertical = 14.dp).widthIn(max = 592.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Dark).clickable { lida(); close() }.heightIn(min = 58.dp), Alignment.Center) { Text("Entendi", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            show?.let { i -> Viewer(account, seen, i) { show = null } } }
        else BoxWithConstraints(Modifier.fillMaxSize().background(Dark), Alignment.Center) { val shape = maxWidth / maxHeight; val all = m.media.filter { it.show == "imagem" }; val st = androidx.compose.foundation.pager.rememberPagerState { all.size }
            // Mais de uma imagem: passa de lado. O link é da primeira.
            androidx.compose.foundation.pager.HorizontalPager(st, Modifier.fillMaxSize(), userScrollEnabled = all.size > 1) { n -> val img = if (n == 0) pic else picture(account, all[n], 2048).value; val hot = n == 0 && m.link.isNotEmpty() && img != null
                // Arrastar o dedo não é tocar: só abre o link se ele soltar perto de onde encostou (o polegar escorrega um pouco ao tocar), mesmo que o celular engasgue no meio do gesto.
                val leave = { lida(); close(); go(ctx, m.link) }
                Box(Modifier.fillMaxSize().then(if (hot) Modifier.semantics { onClick("Abrir o link") { leave(); true } }.pointerInput(Unit) { awaitEachGesture { val down = awaitFirstDown(requireUnconsumed = false); var still = true
                    while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (e.changes.size > 1 || c.isConsumed || (c.position - down.position).getDistance() > 24.dp.toPx()) still = false
                        if (!c.pressed) { if (still) leave(); break } } } } else Modifier), Alignment.Center) {
                    if (img == null) androidx.compose.material3.CircularProgressIndicator(color = Color.White)
                    // Quase do formato da tela: preenche tudo. Muito diferente: aparece inteira, sem cortar nada, sobre ela mesma desfocada.
                    else { val b = img.width / img.height.toFloat(); val fill = minOf(shape / b, b / shape) > .84f
                        if (!fill) { Image(img, null, Modifier.fillMaxSize().blur(40.dp), contentScale = ContentScale.Crop); Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f))) }
                        Image(img, if (n == 0) m.title else all[n].name, Modifier.fillMaxSize(), contentScale = if (fill) ContentScale.Crop else ContentScale.Fit) } } }
            if (pic != null) LaunchedEffect(Unit) { if (m.text.isBlank()) { delay(1500); lida() } }
            if (all.size > 1) Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x99101214)).padding(8.dp), Arrangement.spacedBy(7.dp)) { for (n in all.indices) Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (n == st.currentPage) Color.White else Color.White.copy(alpha = .4f))) }
            IconBtn(Ic.CLOSE, "Fechar", Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp), Color.White, Color(0xE6101214), 46) { lida(); close() } } }
}

/** Miniatura quadrada de uma imagem ou de um vídeo. */
@Composable private fun Thumb(account: Account, x: Media, modifier: Modifier, open: () -> Unit) { val ctx = LocalContext.current
    val pic by produceState<ImageBitmap?>(null, x.id) { value = account.file(ctx.cacheDir, x)?.let { f -> if (x.show == "video") still(f) else bitmap(f, 480) } }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Raised).clickable(onClickLabel = if (x.show == "video") "Abrir o vídeo ${x.name}" else "Abrir a imagem ${x.name}", onClick = open), Alignment.Center) {
        pic?.let { Image(it, x.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (x.show == "video") Box(Modifier.size(42.dp).background(Glass, RoundedCornerShape(21.dp)), Alignment.Center) { Glyph(Ic.PLAY, Color.White, 20) } } }
private suspend fun still(f: File): ImageBitmap? = withContext(Dispatchers.IO) { runCatching { val r = android.media.MediaMetadataRetriever(); try { r.setDataSource(f.path); r.getFrameAtTime(0)?.let { b -> val k = 480f / maxOf(b.width, b.height, 480); android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) }?.asImageBitmap() } finally { r.release() } }.getOrNull() }

/** Imagens e vídeos em tela cheia: passe para o lado para ver os outros, aproxime com dois dedos ou toque duas vezes. */
@Composable private fun Viewer(account: Account, all: List<Media>, first: Int, close: () -> Unit) = androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val ctx = LocalContext.current; val st = androidx.compose.foundation.pager.rememberPagerState(first) { all.size }; var zoomed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        androidx.compose.foundation.pager.HorizontalPager(st, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { i -> val x = all[i]; var ask by remember { mutableIntStateOf(0) }; var fail by remember { mutableStateOf(false) }
            val got by produceState<Pair<File, ImageBitmap?>?>(null, x.id, ask) { fail = false; val f = account.file(ctx.cacheDir, x); val b = if (f != null && x.show == "imagem") bitmap(f, 2048) else null; if (f == null || x.show == "imagem" && b == null) fail = true else value = f to b }
            Box(Modifier.fillMaxSize(), Alignment.Center) { val g = got
                if (fail) Text("Não deu para abrir. Toque para tentar de novo.", Modifier.clickable { ask++ }.padding(24.dp), color = Color.White, fontSize = 15.sp)
                else if (g == null) Text("Abrindo…", color = Color.White.copy(alpha = .7f), fontSize = 15.sp)
                else if (g.second == null) { if (st.currentPage == i) Player(g.first) } else Zoom(g.second!!, x.name, st.currentPage == i) { zoomed = it } } }
        IconBtn(Ic.CLOSE, "Fechar", Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp), Color.White, Glass, 46, close)
        if (all.size > 1) Text("${st.currentPage + 1} de ${all.size}", Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp).background(Glass, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 5.dp), color = Color.White, fontSize = 14.sp)
    } }
@Composable private fun Zoom(p: ImageBitmap, name: String, here: Boolean, zoomed: (Boolean) -> Unit) { var k by remember { mutableFloatStateOf(1f) }; var o by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }; var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    LaunchedEffect(here) { if (!here) { k = 1f; o = androidx.compose.ui.geometry.Offset.Zero } }; LaunchedEffect(k > 1f, here) { if (here) zoomed(k > 1f) }
    fun put(z: Float, d: androidx.compose.ui.geometry.Offset) { k = z.coerceIn(1f, 5f); val mx = box.width * (k - 1) / 2; val my = box.height * (k - 1) / 2; o = androidx.compose.ui.geometry.Offset(d.x.coerceIn(-mx, mx), d.y.coerceIn(-my, my)) }
    val t = androidx.compose.foundation.gestures.rememberTransformableState { z, pan, _ -> put(k * z, o + pan) }
    Image(p, name, Modifier.fillMaxSize().onSizeChanged { box = it }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (k > 1f) put(1f, androidx.compose.ui.geometry.Offset.Zero) else put(2.5f, (androidx.compose.ui.geometry.Offset(box.width / 2f, box.height / 2f) - it) * 1.5f) }) }
        .transformable(t, canPan = { k > 1f }).graphicsLayer { scaleX = k; scaleY = k; translationX = o.x; translationY = o.y }, contentScale = ContentScale.Fit) }

/** PDF: baixa ao tocar e abre no leitor do celular. */
@Composable private fun Paper(account: Account, x: Media) { val ctx = LocalContext.current; var file by remember(x.id) { mutableStateOf<File?>(null) }; var fail by remember(x.id) { mutableStateOf(false) }; var ask by remember(x.id) { mutableIntStateOf(0) }
    fun share() { val f = file ?: return; val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".story", f)
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, x.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(x.type).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) } } }
    LaunchedEffect(x.id, ask) { if (ask == 0) return@LaunchedEffect; fail = false; file = account.file(ctx.cacheDir, x); fail = file == null; if (file != null) share() }
    Row(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).fillMaxWidth().background(Raised).clickable(onClickLabel = "Abrir ${x.name}") { if (file != null) share() else ask++ }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.FILE)
        Column(Modifier.padding(start = 12.dp).weight(1f)) { Text(x.name, color = Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (fail) "Não deu para baixar. Toque para tentar de novo." else if (ask > 0 && file == null) "Baixando…" else size(x.size), color = Soft, fontSize = 13.sp) } } }
private fun size(b: Long) = if (b >= 1_000_000) "%.1f MB".format(Locale("pt", "BR"), b / 1e6) else "${maxOf(1, b / 1000)} kB"

@Composable private fun Player(f: File) { var ratio by remember { mutableFloatStateOf(16 / 9f) }; var on by remember { mutableStateOf(false) }; var ended by remember { mutableStateOf(false) }; var view by remember { mutableStateOf<android.widget.VideoView?>(null) }
    Box(Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(.6f, 2.4f)).clickable(onClickLabel = if (on) "Pausar" else "Tocar") { view?.let { v -> if (on) v.pause() else v.start(); on = !on; ended = false } }, Alignment.Center) {
        AndroidView({ c -> android.widget.VideoView(c).apply { view = this; setOnPreparedListener { mp -> if (mp.videoHeight > 0) ratio = mp.videoWidth / mp.videoHeight.toFloat(); if (!on) seekTo(1) }; setOnCompletionListener { on = false; ended = true }; setOnErrorListener { _, _, _ -> true }; setVideoPath(f.path) } }, Modifier.fillMaxSize(), onRelease = { it.stopPlayback() })
        if (!on) Box(Modifier.size(64.dp).clip(RoundedCornerShape(32.dp)).background(Glass), Alignment.Center) { androidx.compose.foundation.Canvas(Modifier.size(26.dp)) { drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(size.width * .18f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * .18f, size.height); close() }, Color.White) } }
    } }

/** O que vive enquanto o processo do app vive. */
object App { val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main) }

/**
 * Procura mensagens novas com o app fechado, de tempos em tempos (o Android decide a hora exata, no mínimo a cada 15 minutos),
 * e mostra uma notificação com o título. Tocar abre a mensagem.
 */
class MessageJob : JobService() {
    private val works = mutableMapOf<Int, Job>()
    override fun onStartJob(p: JobParameters): Boolean { val app = application as ChuaApp
        if (!app.account.signedIn) { cancel(this); return false }
        // As próximas ficam marcadas antes de trabalhar: se o Android encerrar o app no meio, a corrente continua.
        works[p.jobId] = App.scope.launch { runCatching { chain(this@MessageJob, app.account, p.jobId) }; runCatching { app.account.loadMessages(); announce(app, app.account) }; jobFinished(p, false) }; return true }
    override fun onStopJob(p: JobParameters): Boolean { works.remove(p.jobId)?.cancel(); return true }

    companion object {
        private const val ID = 20; private const val SOON = 21; private const val CHANNEL = "mensagens"; const val EXTRA = "mensagem"
        fun schedule(ctx: Context, account: Account) { chain(ctx, account, 0); val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.allPendingJobs.none { it.id == ID }) js.schedule(JobInfo.Builder(ID, ComponentName(ctx, MessageJob::class.java)).setPeriodic(15 * 60_000L).setPersisted(true).build()) }
        /**
         * Sem o Firebase, uma busca por minuto. São dois pares que se revezam (21 e 22, 23 e 24): quem começa marca o outro par,
         * nunca a si mesmo, porque remarcar o próprio número cancela a busca em andamento. O segundo do par é a reserva.
         * O Android espaça tudo isso quando o celular está parado ou economizando bateria.
         */
        private fun chain(ctx: Context, account: Account, from: Int) { val js = ctx.getSystemService(JobScheduler::class.java)
            if (account.pushConfig != null) { for (i in SOON..SOON + 3) if (i != from) js.cancel(i); return }
            if (from == ID && (SOON..SOON + 3).any { js.getPendingJob(it) != null }) return
            fun arm(id: Int, ms: Long) = js.schedule(JobInfo.Builder(id, ComponentName(ctx, MessageJob::class.java)).setMinimumLatency(ms - 20_000).setOverrideDeadline(ms).setPersisted(true).build())
            val next = if (from == SOON || from == SOON + 1) SOON + 2 else SOON
            arm(next, 60_000); arm(next + 1, 180_000); if (from == SOON || from == SOON + 2) js.cancel(from + 1) }
        /** O app está abrindo: a busca atrasada sai da frente. Num celular lento ela disputava a tela com a abertura, e o Android fechava o app por falta de resposta. Aberto, o app já busca sozinho. */
        fun calm(ctx: Context, account: Account) { val js = ctx.getSystemService(JobScheduler::class.java); if ((SOON..SOON + 3).none { js.getPendingJob(it) != null }) return; js.cancel(SOON + 2); js.cancel(SOON + 3); chain(ctx, account, 0) }
        fun cancel(ctx: Context) = ctx.getSystemService(JobScheduler::class.java).run { cancel(ID); for (i in SOON..SOON + 3) cancel(i) }
        fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        fun done(ctx: Context, m: Message) { ctx.getSystemService(NotificationManager::class.java).cancel(m.id.toInt()) }
        /** Uma notificação por envio: o mesmo envio nunca avisa duas vezes, e reenviar avisa de novo. */
        /** [here]: o app está aberto e a mensagem flash vai aparecer sozinha; se não aparecer, a próxima busca avisa. */
        fun announce(app: ChuaApp, account: Account, here: Boolean = false) { if (!allowed(app)) return
            val store = app.store; val told = store.text("msg_avisadas").orEmpty().split(",").toSet(); val fresh = account.messages.filter { !it.opened && it.key !in told && !(here && it.flash) }; val nm = app.getSystemService(NotificationManager::class.java)
            // Apagada no painel para todo mundo: o aviso dela também sai do celular.
            val gone = told.filter { k -> k.isNotEmpty() && account.messages.none { it.key == k } }; for (k in gone) k.substringBefore(":").toIntOrNull()?.let { id -> if (account.messages.none { it.id.toInt() == id }) nm.cancel(id) }
            if (gone.isNotEmpty()) store.putText("msg_avisadas", (told - gone.toSet()).filter { it.isNotEmpty() }.joinToString(","))
            if (fresh.isEmpty()) return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Mensagens", NotificationManager.IMPORTANCE_HIGH))
            for (m in fresh.take(5).reversed()) { val tap = PendingIntent.getActivity(app, m.id.toInt(), Intent(app, MainActivity::class.java).putExtra(EXTRA, m.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                nm.notify(m.id.toInt(), Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_aviso).setColor(0xFFFF6A1A.toInt()).setContentTitle(m.title).setContentText(m.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)).setWhen(m.at).setShowWhen(true).setAutoCancel(true).setContentIntent(tap).build()) }
            store.putText("msg_avisadas", account.messages.map { it.key }.filter { k -> k in told || fresh.any { it.key == k } }.joinToString(",")) }
    }
}
