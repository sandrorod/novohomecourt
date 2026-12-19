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
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val QUANDO = DateTimeFormatter.ofPattern("d 'de' MMM, HH:mm", Locale("pt", "BR"))
private fun moment(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(QUANDO)

/** O sininho, com quantas mensagens ainda não foram abertas. */
@Composable fun Bell(n: Int, click: () -> Unit) = Box {
    IconBtn(Ic.BELL, if (n == 0) "Mensagens" else "Mensagens, $n ${if (n == 1) "nova" else "novas"}", box = 44, click = click)
    if (n > 0) Text(if (n > 99) "99+" else "$n", Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp).background(Ball, RoundedCornerShape(10.dp)).defaultMinSize(minWidth = 20.dp).padding(horizontal = 5.dp, vertical = 1.dp), color = Color.White, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** Todas as mensagens, das mais novas para as mais antigas. Em negrito, só o título das que ainda não foram abertas. */
@Composable fun MessagesScreen(account: Account, back: () -> Unit, open: (Message) -> Unit) {
    LaunchedEffect(Unit) { account.loadMessages() }
    Head("Mensagens", back)
    if (account.messages.isEmpty()) Text("Nenhuma mensagem ainda.", color = Soft)
    for (m in account.messages) { Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir") { open(m) }.padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 12.dp).size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (m.opened) Color.Transparent else Ball))
        Column(Modifier.weight(1f)) { Text(m.title, fontSize = 16.sp, fontWeight = if (m.opened) FontWeight.Normal else FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(moment(m.at), color = Soft, fontSize = 13.sp) }
        if (m.media.isNotEmpty()) Glyph(Ic.FILE, Soft, 18); Glyph(Ic.NEXT, Soft, 20, Modifier.padding(start = 6.dp)) }; HorizontalDivider(color = Rule) }
}

/** A mensagem aberta. Conta como aberta ao entrar e como lida quando o fim dela aparece na tela. */
@Composable fun MessageDialog(account: Account, m: Message, close: () -> Unit) {
    val ctx = LocalContext.current; val scroll = rememberScrollState()
    // Fora da tela: quem fecha depressa também tem a abertura avisada.
    LaunchedEffect(m.key) { MessageJob.done(ctx, m); App.scope.launch { account.mark(m, "aberta") }; delay(1500); snapshotFlow { scroll.maxValue - scroll.value }.collect { if (it < 40) { App.scope.launch { account.mark(m, "lida") }; throw kotlinx.coroutines.CancellationException() } } }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 28.dp).widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Rule, RoundedCornerShape(22.dp))) {
            Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 8.dp)) { Column(Modifier.weight(1f).padding(top = 6.dp)) { Text(m.title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp); Text(moment(m.at), color = Soft, fontSize = 13.sp) }
                IconBtn(Ic.CLOSE, "Fechar", click = close) }
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, bottom = 22.dp)) {
                if (m.text.isNotBlank()) SelectionContainer { Text(m.text, color = Ink, fontSize = 16.sp, lineHeight = 23.sp) }
                for (x in m.media) Attachment(account, x)
            }
        }
    }
}

@Composable private fun Attachment(account: Account, x: Media) {
    val ctx = LocalContext.current; var file by remember(x.id) { mutableStateOf<File?>(null) }; var fail by remember(x.id) { mutableStateOf(false) }; var ask by remember(x.id) { mutableIntStateOf(if (x.show == "arquivo") 0 else 1) }
    var pic by remember(x.id) { mutableStateOf<ImageBitmap?>(null) }
    fun share() { val f = file ?: return; val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".story", f)
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, x.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(x.type).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) } } }
    LaunchedEffect(x.id, ask) { if (ask == 0) return@LaunchedEffect; fail = false; file = account.file(ctx.cacheDir, x); fail = file == null
        if (x.show == "imagem") file?.let { f -> pic = withContext(Dispatchers.IO) { runCatching { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 1600) })?.asImageBitmap() }.getOrNull() }; if (pic == null) fail = true }
        if (x.show == "arquivo" && file != null) share() }
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised), Alignment.Center) {
        val f = file; val p = pic
        when {
            fail -> Text("Não deu para baixar ${x.name}. Toque para tentar de novo.", Modifier.clickable { ask++ }.padding(18.dp), color = Soft, fontSize = 14.sp)
            x.show == "arquivo" -> Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir ${x.name}") { if (file != null) share() else ask++ }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.FILE); Column(Modifier.padding(start = 12.dp).weight(1f)) { Text(x.name, color = Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (ask > 0 && file == null) "Baixando…" else size(x.size), color = Soft, fontSize = 13.sp) } }
            p != null -> Image(p, x.name, Modifier.fillMaxWidth().aspectRatio(p.width / p.height.toFloat()), contentScale = ContentScale.Fit)
            x.show == "video" && f != null -> Player(f)
            else -> Text("Baixando ${if (x.show == "video") "o vídeo" else "a imagem"}…", Modifier.padding(28.dp), color = Soft, fontSize = 14.sp)
        }
    }
}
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
    private var work: Job? = null
    override fun onStartJob(p: JobParameters): Boolean { val app = application as ChuaApp
        if (!app.account.signedIn) { cancel(this); return false }
        work = App.scope.launch { runCatching { app.account.loadMessages(); announce(app, app.account) }; jobFinished(p, false) }; return true }
    override fun onStopJob(p: JobParameters): Boolean { work?.cancel(); return true }

    companion object {
        private const val ID = 20; private const val CHANNEL = "mensagens"; const val EXTRA = "mensagem"
        fun schedule(ctx: Context) { val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.allPendingJobs.none { it.id == ID }) js.schedule(JobInfo.Builder(ID, ComponentName(ctx, MessageJob::class.java)).setPeriodic(15 * 60_000L).setPersisted(true).build()) }
        fun cancel(ctx: Context) = ctx.getSystemService(JobScheduler::class.java).cancel(ID)
        fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        fun done(ctx: Context, m: Message) { ctx.getSystemService(NotificationManager::class.java).cancel(m.id.toInt()) }
        /** Uma notificação por envio: o mesmo envio nunca avisa duas vezes, e reenviar avisa de novo. */
        fun announce(app: ChuaApp, account: Account) { if (!allowed(app)) return
            val store = app.store; val told = store.text("msg_avisadas").orEmpty().split(",").toSet(); val fresh = account.messages.filter { !it.opened && it.key !in told }; val nm = app.getSystemService(NotificationManager::class.java)
            if (fresh.isEmpty()) return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Mensagens", NotificationManager.IMPORTANCE_HIGH))
            for (m in fresh.take(5).reversed()) { val tap = PendingIntent.getActivity(app, m.id.toInt(), Intent(app, MainActivity::class.java).putExtra(EXTRA, m.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                nm.notify(m.id.toInt(), Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_aviso).setColor(0xFFFF6A1A.toInt()).setContentTitle(m.title).setContentText(m.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)).setWhen(m.at).setShowWhen(true).setAutoCancel(true).setContentIntent(tap).build()) }
            store.putText("msg_avisadas", account.messages.map { it.key }.filter { k -> k in told || fresh.any { it.key == k } }.joinToString(",")) }
    }
}
