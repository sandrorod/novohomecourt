package app.chua

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as Draw
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.chua.core.Contest
import app.chua.core.Mode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Tudo o que entra na imagem do story. */
private class Tale(val d: Drill, val name: String, val day: String, val big: String, val unit: String, val line: String, val stars: Int?, val record: Boolean, val facts: List<Pair<String, String>>, val shots: List<SavedShot>,
    /** Os três números do modelo sobre foto: rótulo e valor. */ val trio: List<Pair<String, String>>)

private fun tale(store: Store, id: Long): Tale? {
    val p = store.players().firstOrNull { p -> store.sessions(p.id).any { it.id == id } } ?: return null; val all = store.sessions(p.id); val s = all.first { it.id == id }; val d = Drills.byId(s.drill); val shots = store.shots(id); val m = d.measure()
    val before = all.of(d).filter { it.start < s.start }.map(m.of); val mine = m.of(s); val record = before.isNotEmpty() && (if (m.less) mine < before.min() else mine > before.max())
    val made = shots.count { it.made }; var r = 0; val run = shots.maxOfOrNull { r = if (it.made) r + 1 else 0; r } ?: 0; val time = "%d:%02d".format(s.seconds / 60, s.seconds % 60)
    val facts = if (shots.isEmpty()) s.detail.split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 2 }?.let { it[1] to it[0] } }.take(3) else listOf("$made de ${shots.size}" to "cestas", "$run" to if (run == 1) "seguida" else "seguidas", time to "de treino")
    val v = s.score ?: 0f; val pts = "%.0f".format(v)
    val trio = when { d.contest -> listOf("Pontos" to "$pts de ${Contest.MAX}", "Cestas" to "$made de ${shots.size}", "Tempo" to time)
        shots.isNotEmpty() -> listOf("Cestas" to "$made de ${shots.size}", "Aproveitamento" to "${made * 100 / shots.size}%", "Tempo" to time)
        else -> listOf((if (d.mode == Mode.JUMP) "Melhor salto" to "$pts cm" else "Pontos" to pts)) + facts.filter { it.second != "pontos" }.take(1).map { it.second.replaceFirstChar { c -> c.uppercase() } to it.first } + ("Tempo" to time) }
    return Tale(d, p.name, s.day.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale("pt", "BR"))),
        if (d.contest) "%.0f".format(v) else if (shots.isNotEmpty()) "${made * 100 / shots.size}%" else "%.0f".format(v),
        if (d.contest) "de ${Contest.MAX} pontos" else if (shots.isNotEmpty()) "de aproveitamento" else if (d.mode == Mode.JUMP) "centímetros" else "pontos", d.length,
        if (d.stars.isEmpty() || d.makes != null) null else d.starsFor(if (d.mode == null && !d.contest) made.toFloat() else v), record, facts, shots, trio)
}

private const val SW = 1080; private const val SH = 1920
private enum class Look(val title: String, val tip: String) {
    PHOTO("Sua foto", "Os números do treino sobre uma foto sua."),
    CLEAR("Transparente", "Copie e cole por cima de qualquer foto ou vídeo do seu story."),
    ART("Arte do Chuá", "Escolha Stories no Instagram ou Status no WhatsApp.") }

private fun hero(ctx: Context, t: Tale) = runCatching { ctx.assets.open("poses/${t.d.demo().clip}.webp").use(BitmapFactory::decodeStream)!!.asImageBitmap() }.getOrNull()

/** O desenho do treino: os arcos da bola até o aro. Sem arcos, o mapa da quadra; num exercício, o próprio movimento. */
private fun DrawScope.trace(ctx: Context, t: Tale, o: Offset, box: Size) {
    val arcs = t.shots.filter { it.arc.size >= 4 }.takeLast(40); val map = t.shots.filter { it.x != null && it.y != null }; val w = 1.7f.dp.toPx()
    if (arcs.isNotEmpty()) {
        // Todos os arcos para o mesmo lado: o treino vira um leque, mesmo com arremessos dos dois cantos.
        val l = arcs.map { a -> val q = if (a.arc.first().first > 0) -1 else 1; a.arc.map { Offset(it.first * q, it.second) } to a.made }; val all = l.flatMap { it.first }
        val x0 = all.minOf { it.x }; val x1 = maxOf(all.maxOf { it.x }, 1.25f); val y0 = minOf(all.minOf { it.y }, -1.3f); val y1 = maxOf(all.maxOf { it.y }, 1.1f)
        val k = minOf(box.width / (x1 - x0), box.height / (y1 - y0)); val c = Offset(o.x + (box.width - (x1 - x0) * k) / 2 - x0 * k, o.y + (box.height - (y1 - y0) * k) / 2 - y0 * k)
        for ((a, made) in l.sortedBy { it.second }) { val p = Path(); a.forEachIndexed { i, q -> val z = c + q * k; if (i == 0) p.moveTo(z.x, z.y) else { val b = c + a[i - 1] * k; p.quadraticTo(b.x, b.y, (b.x + z.x) / 2, (b.y + z.y) / 2); if (i == a.size - 1) p.lineTo(z.x, z.y) } }
            drawPath(p, if (made) Ball else Color.White.copy(alpha = .5f), style = Stroke(if (made) w else w * .7f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        hoopArt(c, k)
    } else if (map.size >= 3) { val cw = minOf(box.width, box.height * 1.15f); courtArt(Offset(o.x + (box.width - cw) / 2, o.y), cw, map) }
    else hero(ctx, t)?.let { val k = minOf(box.width / it.width, box.height / it.height); val w2 = it.width * k; val h2 = it.height * k; drawImage(it, dstOffset = IntOffset((o.x + (box.width - w2) / 2).toInt(), (o.y + box.height - h2).toInt()), dstSize = IntSize(w2.toInt(), h2.toInt()), filterQuality = FilterQuality.High) }
}

/** Números grandes no centro e o desenho do treino embaixo, sobre a foto da pessoa ou sem fundo nenhum. */
private fun stats(ctx: Context, t: Tale, tm: TextMeasurer, photo: ImageBitmap?, clear: Boolean): Bitmap {
    val out = ImageBitmap(SW, SH)
    CanvasDrawScope().draw(Density(3f, 1f), LayoutDirection.Ltr, Canvas(out), Size(SW.toFloat(), SH.toFloat())) {
        fun d(v: Float) = v.dp.toPx()
        if (!clear) { drawRect(Color(0xFF15171A))
            photo?.let { val k = maxOf(size.width / it.width, size.height / it.height); val w = it.width * k; val h = it.height * k; drawImage(it, dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.High)
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .22f), .3f to Color.Black.copy(alpha = .34f), .8f to Color.Black.copy(alpha = .44f), 1f to Color.Black.copy(alpha = .22f))) } }
        val shade = Shadow(Color.Black.copy(alpha = .55f), Offset(0f, d(1f)), d(5f))
        fun mid(s: String, y: Float, sp: Float, board: Boolean = false, c: Color = Color.White, weight: FontWeight = FontWeight.SemiBold): Float { var z = sp; fun m() = tm.measure(s, TextStyle(color = c, fontSize = z.sp, fontWeight = weight, fontFamily = if (board) Board else null, shadow = shade), maxLines = 1, softWrap = false, density = this)
            var r = m(); while (r.size.width > d(318f) && z > 10f) { z *= .94f; r = m() }; drawText(r, topLeft = Offset((size.width - r.size.width) / 2, d(y))); return r.size.width / density }
        var y = 108f; mid(t.d.name, y, 18f, weight = FontWeight.Bold); if (t.record) mid("Novo recorde", y + 25f, 14f, c = Gold, weight = FontWeight.Bold); y += 54f
        for ((label, value) in t.trio) { mid(label, y, 14.5f, weight = FontWeight.Medium); mid(value, y + 16f, 42f, board = true); y += 74f }
        trace(ctx, t, Offset(d(58f), d(y + 6f)), Size(d(244f), d(148f)))
        val w = mid("Chuá", 560f, 22f, weight = FontWeight.Bold); basketball(Offset(size.width / 2 - d(w / 2 + 15f), d(575f)), d(10f), -20f)
    }
    return out.asAndroidBitmap()
}

/** Foto da galeria, já na posição certa e num tamanho que cabe na memória. */
private fun load(ctx: Context, u: Uri): ImageBitmap? = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, u)) { dec, info, _ -> dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; dec.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / SW)) }.asImageBitmap()
    else ctx.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }!!.asImageBitmap() }.getOrNull()

/** Desenha o story em 1080 × 1920. As faixas de cima e de baixo ficam livres: é onde os aplicativos põem nome e resposta. */
private fun paint(ctx: Context, t: Tale, tm: TextMeasurer): Bitmap {
    val out = ImageBitmap(SW, SH); val glow = t.d.group.glow()
    val hero = hero(ctx, t)
    CanvasDrawScope().draw(Density(3f, 1f), LayoutDirection.Ltr, Canvas(out), Size(SW.toFloat(), SH.toFloat())) {
        fun put(s: String, x: Float, y: Float, sp: Float, c: Color = Color.White, board: Boolean = false, weight: FontWeight = FontWeight.Bold, max: Float = 324f, right: Boolean = false): Size {
            var z = sp; var r = tm.measure(s, TextStyle(color = c, fontSize = z.sp, fontWeight = weight, fontFamily = if (board) Board else null, letterSpacing = if (board) (-.01f * sp).sp else 0.sp), maxLines = 1, softWrap = false, density = this)
            while (r.size.width > max.dp.toPx() && z > 10) { z *= .94f; r = tm.measure(s, TextStyle(color = c, fontSize = z.sp, fontWeight = weight, fontFamily = if (board) Board else null), maxLines = 1, softWrap = false, density = this) }
            drawText(r, topLeft = Offset(if (right) x.dp.toPx() - r.size.width else x.dp.toPx(), y.dp.toPx())); return Size(r.size.width / density, r.size.height / density) }
        fun d(v: Float) = v.dp.toPx()
        // Fundo: a cor do grupo do exercício, com as linhas da quadra cruzando a imagem.
        drawRect(Brush.verticalGradient(0f to lerp(glow, Color.White, .10f), .55f to glow, 1f to lerp(glow, Color.Black, .55f)))
        rotate(-14f, Offset(d(250f), d(250f))) { val w = Color.White.copy(alpha = .13f); drawCircle(w, d(170f), Offset(d(250f), d(250f)), style = Stroke(d(5f))); drawCircle(w, d(58f), Offset(d(250f), d(250f)), style = Stroke(d(5f))); drawLine(w, Offset(d(-200f), d(250f)), Offset(d(700f), d(250f)), d(5f)) }
        val flat = t.d.mode in app.chua.core.MoveGame.FLOOR
        hero?.let { val top = if (flat) 150f else 92f; val box = Size(d(if (flat) 320f else 232f), d(if (flat) 190f else 300f)); val k = minOf(box.width / it.width, box.height / it.height); val w = it.width * k; val h = it.height * k; val x = if (flat) (size.width - w) / 2 else size.width - w - d(18f); val y = d(top) + box.height - h
            drawOval(Color.Black.copy(alpha = .28f), Offset(x + w * .08f, y + h - d(9f)), Size(w * .84f, d(18f))); drawImage(it, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.High) }
        basketball(Offset(d(31f), d(82f)), d(11f), -20f); put("Chuá", 48f, 68f, 22f); put(t.day, 342f, 72f, 14f, weight = FontWeight.Medium, right = true)
        if (t.record) { drawRoundRect(Gold, Offset(d(18f), d(116f)), Size(d(112f), d(28f)), CornerRadius(d(8f))); put("Novo recorde", 28f, 121f, 14f, Dark) }
        // Resultado
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .5f)), d(300f), d(430f)), Offset(0f, d(300f)), Size(size.width, size.height - d(300f)))
        val map = t.shots.filter { it.x != null && it.y != null }; val racks = t.d.contest; val aside = map.size >= 3 && !racks
        put(t.d.name, 18f, 352f, 23f, max = if (aside) 170f else 324f); val n = put(t.big, 16f, 370f, 92f, board = true, max = if (aside) 176f else 250f)
        if (aside) put(t.unit, 18f, 470f, 16f, weight = FontWeight.Medium) else put(t.unit, 24f + n.width, 434f, 17f, weight = FontWeight.Medium, max = 150f)
        t.stars?.let { for (i in 0..2) { val c = Offset(d((if (aside) 30f else 34f + n.width) + i * 25f), d(if (aside) 508f else 418f)); val q = Path(); for (j in 0 until 10) { val a = Math.PI * (j / 5.0 - .5); val r = d(if (j % 2 == 0) 11f else 5f); val o = c + Offset((r * Math.cos(a)).toFloat(), (r * Math.sin(a)).toFloat()); if (j == 0) q.moveTo(o.x, o.y) else q.lineTo(o.x, o.y) }; q.close(); drawPath(q, if (i < it) Gold else Color.White.copy(alpha = .25f)) } }
        if (aside) { val w = d(136f); val h = w / 1.15f; val o = Offset(size.width - w - d(18f), d(384f)); drawRoundRect(Color.Black.copy(alpha = .45f), o, Size(w, h), CornerRadius(d(8f))); courtArt(o, w, map) }
        if (racks) t.shots.map { it.made }.chunked(Contest.BALLS).forEachIndexed { i, l -> val x = 18f + i * 66f; put("${Contest.score(l)}", x, 478f, 20f, board = true); rackBalls(l, Offset(d(x), d(512f)), d(11.4f)) }
        else t.facts.forEachIndexed { i, (v, l) -> val x = 18f + i * 110f; put(v, x, 528f, 24f, board = true, max = 104f); put(l.replaceFirstChar { it.uppercase() }, x, 557f, 12.5f, Color.White.copy(alpha = .85f), weight = FontWeight.Normal, max = 104f) }
        put(t.name, 18f, if (racks) 536f else 592f, 14f, weight = FontWeight.Medium)
    }
    return out.asAndroidBitmap()
}

private fun lerp(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

private fun file(ctx: Context, b: Bitmap): Uri { val f = File(ctx.cacheDir, "story").apply { mkdirs() }.let { File(it, "chua_story.png") }; f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return FileProvider.getUriForFile(ctx, ctx.packageName + ".story", f) }
private fun share(ctx: Context, u: Uri) { val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.clipData = ClipData.newRawUri("story", u); ctx.startActivity(Intent.createChooser(i, null)) }
private fun copy(ctx: Context, u: Uri) = ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newUri(ctx.contentResolver, "Chuá", u))
private fun save(ctx: Context, b: Bitmap): Boolean = runCatching {
    val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "Chua_story_${System.currentTimeMillis()}.png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png"); if (android.os.Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Chua") }
    val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!; ctx.contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.getOrDefault(false)

/** Prévia do story. Desliza entre os modelos: sobre a foto da pessoa, só os números sem fundo, ou a arte do app. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun StoryScreen(store: Store, id: Long, back: () -> Unit) {
    val ctx = LocalContext.current; val tm = rememberTextMeasurer(); val go = rememberCoroutineScope(); val t = remember(id) { tale(store, id) }
    var photo by remember { mutableStateOf<ImageBitmap?>(null) }; var note by remember { mutableStateOf<String?>(null) }; val pages = rememberPagerState { Look.entries.size }; val look = Look.entries[pages.currentPage]
    LaunchedEffect(look) { note = null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) go.launch { photo = withContext(Dispatchers.IO) { load(ctx, u) }; note = if (photo == null) "Não deu para abrir essa foto. Escolha outra." else null } }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    if (t == null) { Column(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().padding(horizontal = 18.dp)) { Head("Story do treino", back); Text("Este treino não está mais no histórico.", color = Soft) }; return }
    val art = remember(t) { paint(ctx, t, tm) }; val clear = remember(t) { stats(ctx, t, tm, null, true) }; val mine = remember(t, photo) { stats(ctx, t, tm, photo, false) }
    fun pic(l: Look) = when (l) { Look.PHOTO -> mine; Look.CLEAR -> clear; Look.ART -> art }
    fun send(act: (Uri) -> Unit) { val b = pic(look); go.launch { val u = withContext(Dispatchers.IO) { runCatching { file(ctx, b) }.getOrNull() }; if (u == null) note = "Não deu para criar a imagem. Confira o espaço livre." else act(u) } }
    val view = @Composable { m: Modifier -> HorizontalPager(pages, m.aspectRatio(9f / 16, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(14.dp)), pageSpacing = 10.dp) { i -> val l = Look.entries[i]
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)), Alignment.BottomCenter) {
            // Quadriculado: o jeito conhecido de mostrar que ali não há fundo.
            if (l == Look.CLEAR) Draw(Modifier.fillMaxSize()) { drawRect(Color(0xFF4A4E55)); val q = 11.dp.toPx(); var y = 0; while (y * q < size.height) { var x = y % 2; while (x * q < size.width) { drawRect(Color(0xFF3D4147), Offset(x * q, y * q), Size(q, q)); x += 2 }; y++ } }
            val pic = pic(l); val img = remember(pic) { pic.asImageBitmap() }; Image(img, "Prévia: ${l.title}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } } }
    val acts: @Composable ColumnScope.() -> Unit = {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) { Look.entries.forEachIndexed { i, l -> val on = i == pages.currentPage
            Surface({ go.launch { pages.animateScrollToPage(i) } }, shape = RoundedCornerShape(10.dp), color = if (on) Raised else Color.Transparent, contentColor = if (on) Ink else Soft) { Text(l.title, Modifier.padding(horizontal = 11.dp, vertical = 10.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) } } }
        Text(note ?: look.tip, Modifier.padding(top = 4.dp).fillMaxWidth(), Soft, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(10.dp)) {
            if (look == Look.CLEAR) BigButton("Copiar", Modifier.weight(1f)) { send { copy(ctx, it); note = "Copiado. No story, toque na tela e cole." } }
            if (android.os.Build.VERSION.SDK_INT >= 29) BigButton("Salvar", Modifier.weight(1f), strong = false) { note = if (save(ctx, pic(look))) "Salvo na galeria, em Pictures/Chua." else "Não deu para salvar. Confira o espaço livre." }
            if (look != Look.CLEAR) { val need = look == Look.PHOTO && photo == null; BigButton(if (need) "Escolher foto" else "Compartilhar", Modifier.weight(1.4f)) { if (need) choose() else send { share(ctx, it) } } } }
        if (look == Look.PHOTO && photo != null) TextButton(::choose, Modifier.align(Alignment.CenterHorizontally)) { Text("Trocar foto") } }
    if (wide()) Row(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(28.dp)) {
        view(Modifier.fillMaxHeight()); Column(Modifier.weight(1f).widthIn(max = 460.dp)) { Head("Story do treino", back); acts() } }
    else Column(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().padding(horizontal = 18.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { Head("Story do treino", back); view(Modifier.weight(1f)); acts() }
}
