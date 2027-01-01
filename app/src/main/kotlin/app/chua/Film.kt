package app.chua

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Sight
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FilmStep { FRAME, COUNT, ROLL, SAVE }

/**
 * Raio-X com a câmera: primeiro só grava o treino, em alta qualidade e sem analisar nada; a análise vem depois, em cima do vídeo.
 * Antes de gravar, o app confere se o aro e o corpo (ou só o corpo) estão na imagem: depois não dá mais para consertar o enquadramento.
 * [done] recebe o vídeo gravado, já na galeria.
 */
@SuppressLint("MissingPermission")
@Composable fun FilmScreen(coach: Coach, /** Só o movimento: basta o jogador, sem o aro. */ move: Boolean, back: () -> Unit, done: (Uri) -> Unit) {
    val ctx = LocalContext.current; val act = LocalActivity.current; val main = remember { ctx.mainExecutor }; val rotation = rememberRotation(); KeepScreen(); val wide = wide()
    var take by remember { mutableStateOf(FilmStep.FRAME) }; var count by remember { mutableIntStateOf(5) }; var sec by remember { mutableIntStateOf(0) }; var error by remember { mutableStateOf<String?>(null) }; var ask by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }; var zoomMax by remember { mutableFloatStateOf(1f) }; var drop by remember { mutableStateOf(false) }
    val film = remember { VideoCapture.Builder(androidx.camera.video.Recorder.Builder().setQualitySelector(QualitySelector.fromOrderedList(listOf(Quality.FHD, Quality.HD, Quality.SD), FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build()).setTargetFrameRate(android.util.Range(30, 30)).build() }
    val tape = remember { object { var now: Recording? = null; var gone = false } }
    // Só no enquadramento; gravando, o celular não analisa nada.
    val eyes = remember { Eyes(ctx, lines = false) { } }; DisposableEffect(Unit) { onDispose { eyes.close(); tape.gone = true; tape.now?.stop() } }
    LaunchedEffect(take) { act?.requestedOrientation = if (take == FilmStep.FRAME) ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR else ActivityInfo.SCREEN_ORIENTATION_LOCKED }
    fun roll() { val name = "LABS_RaioX_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"; var kept: Uri? = null
        val ready = if (Build.VERSION.SDK_INT >= 29) film.output.prepareRecording(ctx, MediaStoreOutputOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4"); put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/LABS Mais Basquete") }).build())
            else File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), name).let { f -> f.parentFile?.mkdirs(); kept = Uri.fromFile(f); film.output.prepareRecording(ctx, FileOutputOptions.Builder(f).build()) }
        tape.now = ready.start(main) { e -> when (e) {
            is VideoRecordEvent.Start -> { take = FilmStep.ROLL; coach.go() }
            is VideoRecordEvent.Status -> sec = (e.recordingStats.recordedDurationNanos / 1_000_000_000L).toInt()
            is VideoRecordEvent.Finalize -> { tape.now = null; val uri = kept ?: e.outputResults.outputUri.takeIf { it != Uri.EMPTY }
                // Ligação ou app fechado no meio: o que já foi gravado continua valendo.
                val good = uri != null && (!e.hasError() || e.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE || e.error == VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE && sec > 2)
                if (drop) { uri?.let { u -> runCatching { if (u.scheme == "file") File(u.path!!).delete() else ctx.contentResolver.delete(u, null, null) } }; if (!tape.gone) back() }
                else if (tape.gone) Unit else if (good) done(uri!!) else { android.util.Log.w("Chua", "gravação ${e.error}", e.cause); error = if (e.error == VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE) "Falta espaço no celular para gravar o vídeo." else "Não consegui gravar o vídeo. Feche outros apps que usem a câmera e tente de novo." } } } } }
    fun stop() { if (take != FilmStep.ROLL) return; take = FilmStep.SAVE; coach.horn(); tape.now?.stop() }
    LaunchedEffect(take) { if (take == FilmStep.COUNT) { count = 5; while (count > 0) { coach.tick(); delay(1000); count-- }; runCatching { roll() }.onFailure { android.util.Log.w("Chua", "gravação", it); error = "Não consegui gravar o vídeo neste celular." } } }
    BackHandler { if (take == FilmStep.ROLL) ask = true else if (take == FilmStep.COUNT) { val t = tape.now; if (t != null) { drop = true; t.stop() } else take = FilmStep.FRAME } else if (take == FilmStep.FRAME || error != null) back() }

    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        Box(Modifier.aspectRatio(if (rotation == 0 || rotation == 2) 9f / 16 else 16f / 9)) { val filming = take != FilmStep.FRAME
            key(filming) { CameraBox(false, zoom, rotation, { zoomMax = it }, { error = it }, film = film.takeIf { filming }) { f -> eyes.offer(f) } } }
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) { val s = eyes.sight; val rim = s?.rim != null; val body = s?.players?.isNotEmpty() == true; val fit = if (move) s?.let(::fits) else null
            when (take) {
                FilmStep.FRAME -> { Column(Modifier.align(Alignment.TopCenter).widthIn(max = 440.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                        if (move) { if (fit == null) Note("Mostre o corpo inteiro", "De lado para o celular, a uns 3 metros. A cesta não precisa aparecer.") else Note(fit.first, fit.second) }
                        else Note(if (rim) "Aro na imagem" else "Mostre o aro inteiro", if (rim) "Fique de lado para o celular, de corpo inteiro." else "Deixe espaço em cima da tabela, para o caminho da bola."); if (!eyes.broken && !move) Scene3(s, null) }
                    Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                        if (zoomMax > 1f) Row(Modifier.background(Glass, Round).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Num("%.1f×".format(zoom), 20, Color.White, Modifier.width(48.dp)); Slider(zoom, { zoom = it }, Modifier.weight(1f), valueRange = 1f..zoomMax) }
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Box(Modifier.weight(1f)) { GlassButton("Cancelar", click = back) }; Shutter(false) { take = FilmStep.COUNT }; Text(if (eyes.broken || (if (move) body else rim && body)) "" else if (move || rim) "Falta você na imagem" else "Falta o aro", Modifier.weight(1f), Color.White, fontSize = 14.sp, lineHeight = 18.sp) } } }
                FilmStep.COUNT -> { Num("$count", Big.COUNT, Lime, Modifier.align(Alignment.Center)); Note("Vá para o seu lugar", "Arremesse à vontade. A análise vem depois.", Modifier.align(Alignment.TopCenter)) }
                FilmStep.ROLL -> { Row(Modifier.align(Alignment.TopCenter).background(Glass, Round).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.size(12.dp)) { drawCircle(RED) }; Num("%d:%02d".format(sec / 60, sec % 60), Big.LIVE, Color.White, Modifier.padding(start = 12.dp)) }
                    Column(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) { Shutter(true) { stop() }; Text("Parar e analisar", Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(Glass).clickable { stop() }.padding(horizontal = 12.dp, vertical = 4.dp), Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) } }
                FilmStep.SAVE -> Note("Guardando o vídeo", "A análise começa em seguida.", Modifier.align(Alignment.Center)) }
            error?.let { Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Note("Não deu certo", it); BigButton("Voltar", Modifier.padding(top = 16.dp), click = back) } } } }
    if (ask && take == FilmStep.ROLL) AlertDialog({ ask = false }, { TextButton({ ask = false; stop() }) { Text("Parar e analisar") } }, dismissButton = { TextButton({ ask = false; drop = true; stop() }) { Text("Descartar", color = Miss) } },
        title = { Text("Parar a gravação?") }, text = { Text("O vídeo fica na galeria, pasta Filmes/LABS Mais Basquete. Se descartar, ele é apagado.") })
}

/** O jogador inteiro e com espaço para os braços subirem? */
private fun fits(s: Sight): Pair<String, String>? { val p = s.players.filter { it.score > .35f }.maxByOrNull { it.h } ?: return null; val h = s.f.h.toFloat()
    return if (p.h < .3f * h) "Chegue mais perto" to "O corpo precisa ocupar pelo menos um terço da altura da imagem." else if (p.y1 > .985f * h) "Os pés estão cortados" to "Afaste ou incline o celular até os pés aparecerem." else if (p.y0 < .16f * p.h) "Deixe espaço em cima" to "Os braços sobem acima da cabeça e precisam caber na imagem." else "Corpo inteiro na imagem" to "Pode gravar. Fique de lado para o celular." }

private val RED = Color(0xFFFF3B30)
@Composable private fun Shutter(on: Boolean, click: () -> Unit) = Canvas(Modifier.size(80.dp).clip(CircleShape).background(Glass).clickable(onClickLabel = if (on) "Parar a gravação" else "Gravar o treino", onClick = click).semantics { contentDescription = if (on) "Parar" else "Gravar" }) {
    drawCircle(Color.White, size.minDimension * .44f, style = Stroke(4.dp.toPx())); if (on) { val q = size.minDimension * .36f; drawRoundRect(RED, Offset(center.x - q / 2, center.y - q / 2), Size(q, q), CornerRadius(6.dp.toPx())) } else drawCircle(RED, size.minDimension * .35f) }
