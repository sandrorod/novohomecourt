package app.chua

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A imagem escolhida, de pé e com no máximo uns 1600 px do lado maior. */
suspend fun upright(ctx: android.content.Context, u: android.net.Uri): Bitmap? = withContext(Dispatchers.IO) { runCatching {
    val cr = ctx.contentResolver; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; cr.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }
    var k = 1; while (maxOf(o.outWidth, o.outHeight) / k > 1600) k *= 2
    val b = cr.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) } ?: return@runCatching null
    val turn = runCatching { cr.openInputStream(u)!!.use { android.media.ExifInterface(it) }.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1).let { if (it == 6) 90f else if (it == 3) 180f else if (it == 8) 270f else 0f }
    if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(turn) }, true) }.getOrNull() }

/** O quadrado [r] da imagem, com até 400 px: o suficiente para um rosto na tela. */
private fun cut(b: Bitmap, r: Rect): ByteArray { val side = r.width.toInt().coerceIn(1, 400); val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(out); c.drawColor(-1)
    c.drawBitmap(b, android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()), android.graphics.Rect(0, 0, side, side), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    return java.io.ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 86, it) }.toByteArray() }

/** Escolher que parte da foto aparece: arraste para mover, dois dedos ou a barra para aproximar. O círculo mostra como vai ficar. */
@Composable fun CropDialog(b: Bitmap, close: () -> Unit, use: (ByteArray) -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    val pic = remember(b) { b.asImageBitmap() }; var zoom by remember { mutableFloatStateOf(1f) }; var move by remember { mutableStateOf(Offset.Zero) }; var side by remember { mutableIntStateOf(0) }
    // Em zoom 1 o lado menor da foto cobre o quadrado inteiro: nunca sobra borda vazia.
    fun scale(z: Float = zoom) = side / minOf(b.width, b.height).toFloat() * z
    fun put(z: Float, m: Offset) { zoom = z.coerceIn(1f, 5f); val s = scale(); val mx = ((b.width * s - side) / 2).coerceAtLeast(0f); val my = ((b.height * s - side) / 2).coerceAtLeast(0f); move = Offset(m.x.coerceIn(-mx, mx), m.y.coerceIn(-my, my)) }
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0C0E)).systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(close) { Text("Cancelar", color = Color.White) }; Text("Ajustar a foto", Modifier.weight(1f), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({ val s = scale(); val w = side / s; val x = (b.width / 2f - move.x / s - w / 2).coerceIn(0f, b.width - w); val y = (b.height / 2f - move.y / s - w / 2).coerceIn(0f, b.height - w); use(cut(b, Rect(Offset(x, y), Size(w, w)))) }, enabled = side > 0) { Text("Usar foto", color = Ball, fontWeight = FontWeight.SemiBold) } }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { val d = minOf(maxWidth, maxHeight)
            Canvas(Modifier.size(d).clipToBounds().onSizeChanged { side = it.width; put(zoom, move) }.pointerInput(b) { detectTransformGestures { at, pan, z, _ -> val c = Offset(side / 2f, side / 2f); val nz = (zoom * z).coerceIn(1f, 5f); val f = nz / zoom; put(nz, (move - (at - c)) * f + (at - c) + pan) } }
                .semantics { contentDescription = "Foto. Arraste para escolher a parte que aparece" }) {
                val s = scale(); val w = b.width * s; val h = b.height * s
                drawImage(pic, dstOffset = IntOffset(((size.width - w) / 2 + move.x).toInt(), ((size.height - h) / 2 + move.y).toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.High)
                val hole = Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addOval(Rect(Offset.Zero, size)) }; drawPath(hole, Color(0xB30B0C0E)); drawCircle(Color.White.copy(alpha = .85f), size.width / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx())) } }
        Text("Arraste para mover e use a barra para aproximar.", Modifier.padding(top = 14.dp), color = Color.White.copy(alpha = .7f), fontSize = 14.sp)
        Slider(zoom, { put(it, move * (it / zoom)) }, Modifier.widthIn(max = 420.dp).padding(horizontal = 32.dp, vertical = 10.dp).semantics { contentDescription = "Aproximar" }, valueRange = 1f..5f, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Ball, inactiveTrackColor = Color.White.copy(alpha = .25f)))
        Spacer(Modifier.height(12.dp)) } }
