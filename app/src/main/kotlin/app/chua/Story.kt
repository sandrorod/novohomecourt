package app.chua

import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.nativeCanvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
private class Tale(val d: Drill, val name: String, val day: String, val big: String, val unit: String, val line: String, val stars: Int?, val record: Boolean, val facts: List<Pair<String, String>>, val shots: List<SavedShot>, val look: Look,
    /** Os três números do modelo sobre foto: rótulo e valor. */ val trio: List<Pair<String, String>>)

private fun tale(store: Store, id: Long): Tale? {
    val p = store.players().firstOrNull { p -> store.sessions(p.id).any { it.id == id } } ?: return null; val all = store.sessions(p.id); val s = all.first { it.id == id }; val d = if (s.drill == Drills.show.id) s.played() else Drills.byId(s.drill); val shots = store.shots(id); val m = d.measure()
    val before = all.of(d).filter { it.start < s.start && (d.id != Drills.show.id || it.fair(d)) }.map(m.of); val mine = m.of(s); val record = before.isNotEmpty() && (if (m.less) mine < before.min() else mine > before.max())
    val made = shots.count { it.made }; var r = 0; val run = shots.maxOfOrNull { r = if (it.made) r + 1 else 0; r } ?: 0; val time = "%d:%02d".format(s.seconds / 60, s.seconds % 60)
    val facts = if (shots.isEmpty()) s.detail.split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 2 }?.let { it[1] to it[0] } }.take(3) else listOf("$made de ${shots.size}" to "cestas", "$run" to if (run == 1) "seguida" else "seguidas", time to "de treino")
    val v = s.score ?: 0f; val pts = "%.0f".format(v)
    val trio = when { d.versus && s.versus() != null -> listOf("Placar" to s.versus()!!, "Cestas" to "$made de ${shots.size}", "Tempo" to time); d.contest -> listOf("Pontos" to "$pts de ${Contest.MAX}", "Cestas" to "$made de ${shots.size}", "Tempo" to time)
        shots.isNotEmpty() -> listOf("Cestas" to "$made de ${shots.size}", "Aproveitamento" to "${pct(made, shots.size)}%", "Tempo" to time)
        d.warm != null -> facts.map { it.second.replaceFirstChar { c -> c.uppercase() } to it.first } + ("Tempo" to time)
        else -> listOf((if (d.mode == Mode.JUMP) "Melhor salto" to "$pts cm" else "Pontos" to pts)) + facts.filter { it.second != "pontos" }.take(1).map { it.second.replaceFirstChar { c -> c.uppercase() } to it.first } + ("Tempo" to time) }
    return Tale(d, p.name, s.day.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale("pt", "BR"))),
        if (d.versus && s.versus() != null) s.versus()!! else if (d.contest) "%.0f".format(v) else if (shots.isNotEmpty()) "${pct(made, shots.size)}%" else if (d.warm != null) m.text(v) else "%.0f".format(v),
        if (d.versus && s.versus() != null) "placar" else if (d.contest) "de ${Contest.MAX} pontos" else if (shots.isNotEmpty()) "de aproveitamento" else if (d.mode == Mode.JUMP) "centímetros" else if (d.group == Group.CONTROL) "de prática" else if (d.warm != null) "de aquecimento" else "pontos", d.length,
        if (d.stars.isEmpty() || d.makes != null) null else s.played().starsFor(if (d.mode == null && !d.contest) made.toFloat() else v), record, facts, shots, p.look, trio)
}

private const val SW = 1080; private const val SH = 1920
/** O desenho do story: os números em coluna, como num app de corrida, ou o cartaz com o boneco. */
private enum class Style(val title: String) { BOARD("Placar"), POSTER("Cartaz") }
/** O que fica atrás: a arte do app, uma foto da pessoa ou nada, para colar por cima de outra imagem. */
private enum class Bg(val title: String, val tip: String) {
    ART("Arte", "Escolha Stories no Instagram ou Status no WhatsApp."),
    PHOTO("Sua foto", "Os números do treino sobre uma foto sua."),
    CLEAR("Sem fundo", "Copie e cole por cima de qualquer foto ou vídeo do seu story.") }
/** Cores fixas da imagem: o story sai igual com o app no tema claro ou no escuro. */
private val SGold = Color(0xFFE9B949); private val SMake = Color(0xFF3DD68C)

/** O fundo do story. Na foto, um véu escuro deixa os números legíveis sobre qualquer imagem. */
private fun DrawScope.ground(t: Tale, bg: Bg, photo: ImageBitmap?) {
    fun d(v: Float) = v.dp.toPx()
    when (bg) {
        Bg.CLEAR -> Unit
        Bg.PHOTO -> { drawRect(Color(0xFF15171A))
            photo?.let { val k = maxOf(size.width / it.width, size.height / it.height); val w = it.width * k; val h = it.height * k; drawImage(it, dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.High) }
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .30f), .3f to Color.Black.copy(alpha = .38f), .8f to Color.Black.copy(alpha = .50f), 1f to Color.Black.copy(alpha = .30f))) }
        Bg.ART -> { val glow = t.d.group.glow()
            drawRect(Brush.verticalGradient(0f to lerp(glow, Color.White, .10f), .55f to glow, 1f to lerp(glow, Color.Black, .55f)))
            rotate(-14f, Offset(d(250f), d(250f))) { val w = Color.White.copy(alpha = .13f); drawCircle(w, d(170f), Offset(d(250f), d(250f)), style = Stroke(d(5f))); drawCircle(w, d(58f), Offset(d(250f), d(250f)), style = Stroke(d(5f))); drawLine(w, Offset(d(-200f), d(250f)), Offset(d(700f), d(250f)), d(5f)) } }
    }
}
private fun DrawScope.star(c: Offset, r: Float, color: Color) { val q = Path(); for (j in 0 until 10) { val a = Math.PI * (j / 5.0 - .5); val z = if (j % 2 == 0) r else r * .45f; val o = c + Offset((z * Math.cos(a)).toFloat(), (z * Math.sin(a)).toFloat()); if (j == 0) q.moveTo(o.x, o.y) else q.lineTo(o.x, o.y) }; q.close(); drawPath(q, color) }

/** O boneco do story, com o visual de quem fez o treino. Movimento sem pose grande usa o quadro da ficha. */
private fun hero(ctx: Context, t: Tale): ImageBitmap? { val clip = t.d.demo().clip
    return runCatching { val b = ctx.assets.open("poses/$clip.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inMutable = true }) }!!
        val m = ctx.assets.open("poses/$clip.m.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPremultiplied = false }) }!!; Look.dress(b, m, t.look); m.recycle(); b.asImageBitmap() }.getOrNull()
        ?: Athlete.frame(ctx, clip, Athlete.meta(ctx, clip).still, 450, t.look) }

/** O desenho do treino: os arcos da bola até o aro. Sem arcos, o mapa da quadra; num exercício, o próprio movimento. */
private fun DrawScope.trace(ctx: Context, t: Tale, o: Offset, box: Size) {
    val arcs = t.shots.filter { it.arc.size >= 4 }.takeLast(40); val map = t.shots.filter { it.x != null && it.y != null }; val w = 2.3f.dp.toPx()
    if (arcs.isNotEmpty()) {
        // Todos os arcos para o mesmo lado: o treino vira um leque, mesmo com arremessos dos dois cantos.
        val l = arcs.map { a -> val q = if (a.arc.first().first > 0) -1 else 1; a.arc.map { Offset(it.first * q, it.second) } to a.made }; val all = l.flatMap { it.first }
        val x0 = all.minOf { it.x }; val x1 = maxOf(all.maxOf { it.x }, 1.25f); val y0 = minOf(all.minOf { it.y }, -1.3f); val y1 = maxOf(all.maxOf { it.y }, 1.1f)
        val k = minOf(box.width / (x1 - x0), box.height / (y1 - y0)); val c = Offset(o.x + (box.width - (x1 - x0) * k) / 2 - x0 * k, o.y + (box.height - (y1 - y0) * k) / 2 - y0 * k)
        for ((a, made) in l.sortedBy { it.second }) { val p = Path(); a.forEachIndexed { i, q -> val z = c + q * k; if (i == 0) p.moveTo(z.x, z.y) else { val b = c + a[i - 1] * k; p.quadraticTo(b.x, b.y, (b.x + z.x) / 2, (b.y + z.y) / 2); if (i == a.size - 1) p.lineTo(z.x, z.y) } }
            drawPath(p, if (made) Ball else Color.White.copy(alpha = .55f), style = Stroke(if (made) w else w * .7f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (made) null else PathEffect.dashPathEffect(floatArrayOf(w * 2.4f, w * 2f)))) }
        hoopArt(c, k)
    } else if (map.size >= 3) { val cw = minOf(box.width, box.height * 1.15f); courtArt(Offset(o.x + (box.width - cw) / 2, o.y), cw, map) }
    else hero(ctx, t)?.let { val k = minOf(box.width / it.width, box.height / it.height); val w2 = it.width * k; val h2 = it.height * k; drawImage(it, dstOffset = IntOffset((o.x + (box.width - w2) / 2).toInt(), (o.y + box.height - h2).toInt()), dstSize = IntSize(w2.toInt(), h2.toInt()), filterQuality = FilterQuality.High) }
}

private fun DrawScope.brand(x: Float, y: Float, h: Float) = drawContext.canvas.nativeCanvas.let { Logo.draw(it, x, y, h, -1, 0xFF0D0F12.toInt()) }

/** Placar: dia, treino e os três números em coluna, com o desenho do treino e cada arremesso embaixo. */
private fun stats(ctx: Context, t: Tale, tm: TextMeasurer, photo: ImageBitmap?, bg: Bg): Bitmap {
    val out = ImageBitmap(SW, SH)
    CanvasDrawScope().draw(Density(3f, 1f), LayoutDirection.Ltr, Canvas(out), Size(SW.toFloat(), SH.toFloat())) {
        fun d(v: Float) = v.dp.toPx()
        ground(t, bg, photo)
        val shade = Shadow(Color.Black.copy(alpha = .55f), Offset(0f, d(1f)), d(5f))
        fun mid(s: CharSequence, y: Float, sp: Float, board: Boolean = false, c: Color = Color.White, weight: FontWeight = FontWeight.SemiBold, space: Float = 0f): Float { var z = sp; fun m() = tm.measure(s as? androidx.compose.ui.text.AnnotatedString ?: androidx.compose.ui.text.AnnotatedString(s.toString()), TextStyle(color = c, fontSize = z.sp, fontWeight = weight, fontFamily = if (board) Board else null, shadow = shade, letterSpacing = space.sp), maxLines = 1, softWrap = false, density = this)
            var r = m(); while (r.size.width > d(318f) && z > 10f) { z *= .94f; r = m() }; drawText(r, topLeft = Offset((size.width - r.size.width) / 2, d(y))); return r.size.width / density }
        var y = 92f; mid(t.day.uppercase(), y, 12f, c = Color.White.copy(alpha = .85f), weight = FontWeight.Medium, space = 1.5f); mid(t.d.name, y + 17f, 21f, weight = FontWeight.Bold); y += 50f
        if (t.record) { mid("NOVO RECORDE", y, 12.5f, c = SGold, weight = FontWeight.Bold, space = 1.2f); y += 20f }
        t.stars?.let { n -> for (i in 0..2) star(Offset(size.width / 2 + d((i - 1) * 24f), d(y + 9f)), d(9.5f), if (i < n) SGold else Color.White.copy(alpha = .28f)); y += 26f }
        y += 6f
        for ((label, value) in t.trio) { mid(label.uppercase(), y, 11.5f, c = Color.White.copy(alpha = .85f), weight = FontWeight.Medium, space = 1.2f); mid(value, y + 14f, 44f, board = true); y += 72f }
        val box = (528f - y).coerceIn(96f, 150f); trace(ctx, t, Offset(d(58f), d(y + 4f)), Size(d(244f), d(box))); y += box + 12f
        // Cada arremesso, na ordem: cheio é cesta, vazado é erro.
        val l = t.shots.takeLast(50); if (l.isNotEmpty()) { val per = minOf(25, l.size); val gap = d(11f); l.chunked(per).forEachIndexed { row, part -> val x0 = size.width / 2 - (per - 1) * gap / 2
            part.forEachIndexed { i, x -> val c = Offset(x0 + i * gap, d(y + 4f + row * 12f)); if (x.made) drawCircle(SMake, d(3.6f), c) else drawCircle(Color.White.copy(alpha = .75f), d(3f), c, style = Stroke(d(1.4f))) } } }
        brand((size.width - Logo.width(d(32f))) / 2, d(580f), d(32f))
    }
    return out.asAndroidBitmap()
}

/** Foto da galeria, já na posição certa e num tamanho que cabe na memória. */
private fun load(ctx: Context, u: Uri): ImageBitmap? = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, u)) { dec, info, _ -> dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; dec.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / SW)) }.asImageBitmap()
    else ctx.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }!!.asImageBitmap() }.getOrNull()

/** Desenha o story em 1080 × 1920. As faixas de cima e de baixo ficam livres: é onde os aplicativos põem nome e resposta. */
private fun paint(ctx: Context, t: Tale, tm: TextMeasurer, photo: ImageBitmap?, bg: Bg): Bitmap {
    val out = ImageBitmap(SW, SH)
    val hero = hero(ctx, t)
    CanvasDrawScope().draw(Density(3f, 1f), LayoutDirection.Ltr, Canvas(out), Size(SW.toFloat(), SH.toFloat())) {
        fun put(q: CharSequence, x: Float, y: Float, sp: Float, c: Color = Color.White, board: Boolean = false, weight: FontWeight = FontWeight.Bold, max: Float = 324f, right: Boolean = false): Size {
            val s = q as? androidx.compose.ui.text.AnnotatedString ?: androidx.compose.ui.text.AnnotatedString(q.toString()); var z = sp; var r = tm.measure(s, TextStyle(color = c, fontSize = z.sp, fontWeight = weight, fontFamily = if (board) Board else null, letterSpacing = if (board) (-.01f * sp).sp else 0.sp), maxLines = 1, softWrap = false, density = this)
            while (r.size.width > max.dp.toPx() && z > 10) { z *= .94f; r = tm.measure(s, TextStyle(color = c, fontSize = z.sp, fontWeight = weight, fontFamily = if (board) Board else null), maxLines = 1, softWrap = false, density = this) }
            drawText(r, topLeft = Offset(if (right) x.dp.toPx() - r.size.width else x.dp.toPx(), y.dp.toPx())); return Size(r.size.width / density, r.size.height / density) }
        fun d(v: Float) = v.dp.toPx()
        // Fundo: a cor do grupo do exercício com as linhas da quadra, a foto da pessoa ou nada.
        ground(t, bg, photo)
        val flat = t.d.mode in app.chua.core.MoveGame.FLOOR
        hero?.let { val top = if (flat) 150f else 92f; val box = Size(d(if (flat) 320f else 232f), d(if (flat) 190f else 300f)); val k = minOf(box.width / it.width, box.height / it.height); val w = it.width * k; val h = it.height * k; val x = if (flat) (size.width - w) / 2 else size.width - w - d(18f); val y = d(top) + box.height - h
            drawOval(Color.Black.copy(alpha = .28f), Offset(x + w * .08f, y + h - d(9f)), Size(w * .84f, d(18f))); drawImage(it, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.High) }
        brand(d(18f), d(66f), d(32f)); put(t.day, 342f, 72f, 14f, weight = FontWeight.Medium, right = true)
        if (t.record) { drawRoundRect(SGold, Offset(d(18f), d(116f)), Size(d(112f), d(28f)), CornerRadius(d(8f))); put("Novo recorde", 28f, 121f, 14f, Dark) }
        // Resultado
        if (bg != Bg.CLEAR) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .5f)), d(300f), d(430f)), Offset(0f, d(300f)), Size(size.width, size.height - d(300f)))
        val map = t.shots.filter { it.x != null && it.y != null }; val racks = t.d.contest; val aside = map.size >= 3 && !racks
        put(t.d.name, 18f, 352f, 23f, max = if (aside) 170f else 324f); val n = put(t.big, 16f, 370f, 92f, board = true, max = if (aside) 176f else 250f)
        if (aside) put(t.unit, 18f, 470f, 16f, weight = FontWeight.Medium) else put(t.unit, 24f + n.width, 434f, 17f, weight = FontWeight.Medium, max = 150f)
        t.stars?.let { for (i in 0..2) { val c = Offset(d((if (aside) 30f else 34f + n.width) + i * 25f), d(if (aside) 508f else 418f)); val q = Path(); for (j in 0 until 10) { val a = Math.PI * (j / 5.0 - .5); val r = d(if (j % 2 == 0) 11f else 5f); val o = c + Offset((r * Math.cos(a)).toFloat(), (r * Math.sin(a)).toFloat()); if (j == 0) q.moveTo(o.x, o.y) else q.lineTo(o.x, o.y) }; q.close(); drawPath(q, if (i < it) SGold else Color.White.copy(alpha = .25f)) } }
        if (aside) { val w = d(136f); val h = w / 1.15f; val o = Offset(size.width - w - d(18f), d(384f)); drawRoundRect(Color.Black.copy(alpha = .45f), o, Size(w, h), CornerRadius(d(8f))); courtArt(o, w, map) }
        if (racks) t.shots.map { it.made }.chunked(Contest.BALLS).forEachIndexed { i, l -> val x = 18f + i * 66f; put("${Contest.score(l)}", x, 478f, 20f, board = true); rackBalls(l, Offset(d(x), d(512f)), d(11.4f)) }
        else t.facts.forEachIndexed { i, (v, l) -> val x = 18f + i * 110f; put(v, x, 528f, 24f, board = true, max = 104f); put(l.replaceFirstChar { it.uppercase() }, x, 557f, 12.5f, Color.White.copy(alpha = .85f), weight = FontWeight.Normal, max = 104f) }
        put(t.name, 18f, if (racks) 536f else 592f, 14f, weight = FontWeight.Medium)
    }
    return out.asAndroidBitmap()
}

private fun lerp(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

// Um arquivo novo a cada envio: Instagram e WhatsApp guardam a imagem pelo endereço e mandariam a anterior.
private fun file(ctx: Context, b: Bitmap): Uri { val dir = File(ctx.cacheDir, "story").apply { mkdirs() }; dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 3_600_000 }?.forEach { it.delete() }
    val f = File(dir, "chua_story_${System.currentTimeMillis()}.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return FileProvider.getUriForFile(ctx, ctx.packageName + ".story", f) }
private fun share(ctx: Context, u: Uri) { val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.clipData = ClipData.newRawUri("story", u); ctx.startActivity(Intent.createChooser(i, null)) }
private fun copy(ctx: Context, u: Uri) = ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newUri(ctx.contentResolver, "LABS Mais Basquete", u))
private fun save(ctx: Context, b: Bitmap): Boolean = runCatching {
    val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "LABS_story_${System.currentTimeMillis()}.png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png"); if (android.os.Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LABS Mais Basquete") }
    val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!; ctx.contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.getOrDefault(false)

/** Prévia do story. Desliza entre os dois desenhos; embaixo, escolhe o fundo: arte, uma foto sua ou nenhum. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun StoryScreen(store: Store, id: Long, back: () -> Unit) {
    val ctx = LocalContext.current; val tm = rememberTextMeasurer(); val go = rememberCoroutineScope(); val t = remember(id) { tale(store, id) }
    var photo by remember { mutableStateOf<ImageBitmap?>(null) }; var note by remember { mutableStateOf<String?>(null) }; var bg by remember { mutableStateOf(Bg.ART) }
    val pages = rememberPagerState { Style.entries.size }; val style = Style.entries[pages.currentPage]
    LaunchedEffect(style, bg) { note = null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) go.launch { val p = withContext(Dispatchers.IO) { load(ctx, u) }; if (p != null) { photo = p; bg = Bg.PHOTO; note = null } else note = "Não deu para abrir essa foto. Escolha outra." } }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    if (t == null) { Column(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().padding(horizontal = 18.dp)) { Head("Story do treino", back); Text("Este treino não está mais no histórico.", color = Soft) }; return }
    val shown = if (bg == Bg.PHOTO && photo == null) Bg.ART else bg
    // As imagens são montadas fora da linha da tela: trocar de fundo não trava o toque.
    val pics = remember { mutableStateMapOf<Triple<Style, Bg, ImageBitmap?>, Bitmap>() }
    fun make(s: Style) = if (s == Style.BOARD) stats(ctx, t, tm, photo, shown) else paint(ctx, t, tm, photo, shown)
    LaunchedEffect(shown, photo, style) { for (s in listOf(style) + Style.entries) { val k = Triple(s, shown, photo); if (k !in pics) pics[k] = withContext(Dispatchers.Default) { make(s) } } }
    suspend fun pic(s: Style) = pics[Triple(s, shown, photo)] ?: withContext(Dispatchers.Default) { make(s) }
    // O desenho que está na tela no momento do toque.
    fun send(act: (Uri) -> Unit) { val now = Style.entries[pages.currentPage]; go.launch { val b = pic(now); val u = withContext(Dispatchers.IO) { runCatching { file(ctx, b) }.getOrNull() }; if (u == null) note = "Não deu para criar a imagem. Confira o espaço livre." else act(u) } }
    val view = @Composable { m: Modifier -> HorizontalPager(pages, m.aspectRatio(9f / 16, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(14.dp)), pageSpacing = 10.dp) { i -> val l = Style.entries[i]
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)), Alignment.BottomCenter) {
            // Quadriculado: o jeito conhecido de mostrar que ali não há fundo.
            if (shown == Bg.CLEAR) Draw(Modifier.fillMaxSize()) { drawRect(Color(0xFF4A4E55)); val q = 11.dp.toPx(); var y = 0; while (y * q < size.height) { var x = y % 2; while (x * q < size.width) { drawRect(Color(0xFF3D4147), Offset(x * q, y * q), Size(q, q)); x += 2 }; y++ } }
            val b = pics[Triple(l, shown, photo)]; if (b == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Ball) else { val img = remember(b) { b.asImageBitmap() }; Image(img, "Prévia: ${l.title}, fundo ${shown.title}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } } } }
    fun pills(l: List<String>, on: Int, click: (Int) -> Unit) = @Composable { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { l.forEachIndexed { i, x -> val sel = i == on
        Surface({ click(i) }, shape = RoundedCornerShape(10.dp), color = if (sel) Raised else Color.Transparent, contentColor = if (sel) Ink else Soft, border = if (sel) null else androidx.compose.foundation.BorderStroke(1.dp, Rule)) { Text(x, Modifier.padding(horizontal = 12.dp, vertical = 9.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) } } } }
    val acts: @Composable ColumnScope.() -> Unit = {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) { Fit("Desenho", 13f, Modifier.width(64.dp).padding(end = 6.dp), Soft, min = 7f); Box(Modifier.weight(1f)) { pills(Style.entries.map { it.title }, pages.currentPage) { go.launch { pages.animateScrollToPage(it) } }() } }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Fit("Fundo", 13f, Modifier.width(64.dp).padding(end = 6.dp), Soft, min = 7f); Box(Modifier.weight(1f)) { pills(Bg.entries.map { it.title }, bg.ordinal) { i -> val b = Bg.entries[i]; if (b == Bg.PHOTO && photo == null) choose() else bg = b }() } }
        Text(note ?: shown.tip, Modifier.padding(top = 8.dp).fillMaxWidth(), Soft, fontSize = 14.sp, minLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(10.dp)) {
            if (shown == Bg.CLEAR) BigButton("Copiar", Modifier.weight(1f)) { send { copy(ctx, it); note = "Copiado. No story, toque na tela e cole." } }
            if (android.os.Build.VERSION.SDK_INT >= 29) BigButton("Salvar", Modifier.weight(1f), strong = false) { val now = Style.entries[pages.currentPage]; go.launch { val b = pic(now); note = if (withContext(Dispatchers.IO) { save(ctx, b) }) "Salvo na galeria, em Pictures/LABS Mais Basquete." else "Não deu para salvar. Confira o espaço livre." } }
            if (shown != Bg.CLEAR) BigButton("Compartilhar", Modifier.weight(1.4f)) { send { share(ctx, it) } } }
        if (shown == Bg.PHOTO) TextButton(::choose, Modifier.align(Alignment.CenterHorizontally)) { Text("Trocar foto") } }
    if (wide()) Row(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(28.dp)) {
        view(Modifier.fillMaxHeight()); Column(Modifier.weight(1f).widthIn(max = 460.dp).verticalScroll(rememberScrollState())) { Head("Story do treino", back); acts() } }
    else Column(Modifier.fillMaxSize().background(Ground).safeDrawingPadding().padding(horizontal = 18.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { Head("Story do treino", back); view(Modifier.weight(1f)); acts() }
}
