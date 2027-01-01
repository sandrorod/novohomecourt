package app.chua

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.FormReader
import app.chua.core.Motion
import app.chua.core.Pt
import app.chua.core.Shot
import app.chua.core.ShotResult
import app.chua.core.Sight
import app.chua.core.Stance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.roundToInt

private enum class MoveStep { READ, MEASURE, NONE }

/**
 * Raio-X só do movimento: lê o vídeo do jogador, sem precisar da cesta, acha cada arremesso pelo corpo ([Motion]) e mede todos.
 * [done] recebe a análise pronta.
 */
@Composable fun MoveScreen(store: Store, video: Uri, back: () -> Unit, done: (Long) -> Unit) {
    val ctx = LocalContext.current; val main = remember { ctx.mainExecutor }; KeepScreen(); val pl = store.player; val began = remember { System.currentTimeMillis() }
    var step by remember { mutableStateOf(MoveStep.READ) }; var pic by remember { mutableStateOf<Bitmap?>(null) }; var at by remember { mutableLongStateOf(0L) }; var length by remember { mutableLongStateOf(0L) }; var found by remember { mutableIntStateOf(0) }
    var stop by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    val eyes = remember { Eyes(ctx, lines = false) { } }; val bodies = remember { ConcurrentLinkedQueue<Stance>() }
    val xr = remember { XRay(ctx, true) { eyes.sight }.also { x -> x.front = false; x.show = store.text(XRAY_LIVE) != "0"; x.pose = { bodies += it } } }
    DisposableEffect(Unit) { onDispose { eyes.close(); xr.close() } }
    // Só entra na conta o que foi medido: a tela não promete um arremesso que depois some.
    val read = xr.results.values.count { it != null }; LaunchedEffect(read > 0) { if (read > 0) store.spend(Drills.shooting.first().id) }
    LaunchedEffect(video) { withContext(Dispatchers.Default) {
        try { val film = VideoFrames(ctx, video, xr::raw); length = film.length; val motion = Motion(); var seen: Sight? = null; var n = 0
            // A primeira olhada vem antes: o recorte já começa em cima do jogador.
            VideoFrames(ctx, video).at(0)?.let { eyes.now(it) }
            fun take(l: List<Long>) { for (t in l) { val s = Shot(ShotResult.MISS, t, t, emptyList(), null, null, null); xr.take(s, pl.heightCm, 0); xr.bind(s, began * 1000 + n++, began, began, pl.id); val k = n; main.execute { found = k } } }
            fun drain() { while (true) { val b = bodies.poll() ?: break; if (BuildConfig.TEST) android.util.Log.d("Viva", "${b.tMs} " + b.p.entries.joinToString(" ") { "${it.key} ${it.value.x.roundToInt()} ${it.value.y.roundToInt()}" }); take(motion.see(b)) } }
            film.read(realTime = false) { f ->
                eyes.offer(f); val s = eyes.sight
                if (s != null && s !== seen) { seen = s; s.ball?.let { b -> val k = xr.full.toFloat() / s.f.w; val p = Pt(b.cx * k, (b.y0 + b.y1) / 2 * k); if (k > 0) { motion.ball(s.f.tMs, p); if (BuildConfig.TEST) android.util.Log.d("Viva", "bola ${s.f.tMs} ${p.x} ${p.y}") } } }
                drain(); pic = f.toBitmap(null); at = f.tMs
                // Num celular lento, o vídeo anda mais devagar para o recorte não perder o jogador.
                val end = SystemClock.elapsedRealtime() + 6000; while (isActive && !eyes.broken && (eyes.sight?.f?.tMs ?: 0L) < f.tMs - 750 && SystemClock.elapsedRealtime() < end) Thread.sleep(5)
                isActive && !stop }
            xr.settle(1500); delay(50); drain(); take(motion.end())
        } catch (c: CancellationException) { throw c } catch (t: Throwable) { if (BuildConfig.TEST) android.util.Log.e("Chua", "movimento", t); error = if (pic == null) "Não consegui ler este vídeo. Tente um MP4 gravado pela câmera do celular." else "A leitura do vídeo parou no meio. O que já foi medido está guardado." }
        step = MoveStep.MEASURE; while (isActive && xr.measures) delay(80); delay(150) }
        if (xr.results.values.any { it != null } && error == null) done(began) else step = MoveStep.NONE }
    fun leave() { if (step == MoveStep.NONE) { if (read > 0) done(began) else back() } else ask = true }
    BackHandler { leave() }

    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) { val tags = rememberTextMeasurer()
        pic?.let { b -> Canvas(Modifier.aspectRatio(b.width.toFloat() / b.height)) { drawImage(b.asImageBitmap(), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            if (step == MoveStep.READ && xr.show) { xr.beat; xr.body(at)?.let { z -> val p = z.map(size.width, size.height); val arm = upperArm(z); val up = FormReader.raised(p.mapValues { Pt(it.value.x, it.value.y) }, arm); xbody(p, arm, if (up) tags else null, angles = up) } } } }
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            if (step != MoveStep.NONE) { Column(Modifier.align(Alignment.TopStart).background(Glass, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp)) { Text("Arremessos", color = Color.White.copy(alpha = .8f), fontSize = 13.sp); Num("$read", Big.LIVE, Color.White) }
                Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).fillMaxWidth().background(Glass, RoundedCornerShape(16.dp)).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text(if (step == MoveStep.MEASURE || stop) "Medindo os últimos arremessos" else "Analisando o movimento", Modifier.weight(1f), color = Color.White, fontSize = 16.sp); if (step == MoveStep.READ && length > 0) Text("${(100 * at / length).coerceIn(0, 100)}%", color = Color.White, fontSize = 16.sp) }
                    val bar = Modifier.fillMaxWidth().padding(top = 12.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                    if (step == MoveStep.READ && length > 0 && !stop) LinearProgressIndicator({ (at.toFloat() / length).coerceIn(0f, 1f) }, bar, color = Ball, trackColor = Color.White.copy(alpha = .2f), strokeCap = StrokeCap.Butt, gapSize = 0.dp, drawStopIndicator = {}) else LinearProgressIndicator(bar, color = Ball, trackColor = Color.White.copy(alpha = .2f), strokeCap = StrokeCap.Butt, gapSize = 0.dp)
                    if (step == MoveStep.READ && !stop) GlassButton("Encerrar", Modifier.padding(top = 12.dp)) { ask = true } } }
            else Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                if (error != null) Note("Não deu certo", error!!) else if (found > 0) Note("Não deu para medir", "O corpo não apareceu inteiro no arremesso. Filme da cabeça aos pés, de lado, a uns 3 metros.") else if (stop) Note("Análise encerrada", "Nenhum arremesso apareceu na parte do vídeo que foi analisada.") else Note("Nenhum arremesso no vídeo", "Faça o movimento completo: as mãos perto do peito, a subida e o braço esticado no alto. De corpo inteiro na imagem, a uns 3 metros.")
                BigButton(if (read > 0) "Ver o que foi medido" else "Voltar", Modifier.padding(top = 16.dp)) { if (read > 0) done(began) else back() } } } }
    if (ask && step != MoveStep.NONE) AlertDialog({ ask = false }, { TextButton({ ask = false; stop = true }) { Text("Encerrar") } }, dismissButton = { TextButton({ ask = false }) { Text("Continuar") } },
        title = { Text("Encerrar a análise?") }, text = { Text("O que já foi medido fica guardado no Raio-X.") })
}
