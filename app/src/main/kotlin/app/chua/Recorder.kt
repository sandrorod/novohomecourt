package app.chua

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Surface
import app.chua.core.EngineState
import app.chua.core.Frame
import app.chua.core.Reel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Grava o treino num MP4 da galeria: a imagem da câmera com o placar e o arco por cima.
 * Cada quadro entra no vídeo com a hora em que a câmera o viu, não com a hora em que ficou pronto: é isso que o deixa liso.
 * [cut]: só guarda os arremessos, de 1 segundo antes de a bola sair da mão até 1,5 segundo depois de ela cair.
 * Os sons e a voz do app entram numa trilha de áudio, nos mesmos cortes da imagem.
 */
class Recorder(private val ctx: Context, fw: Int, fh: Int, val cut: Boolean = false) {
    // Até 1280 no lado maior, sempre par (exigência do codificador).
    private val k = minOf(1f, 1280f / maxOf(fw, fh))
    val w = (fw * k).toInt() and 1.inv(); val h = (fh * k).toInt() and 1.inv()
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val surface: Surface
    private var muxer: MediaMuxer? = null; private var track = -1
    private var pfd: ParcelFileDescriptor? = null; private var uri: Uri? = null; private var file: File? = null
    private val info = MediaCodec.BufferInfo()
    private var bmp: Bitmap? = null
    private var first = -1L; @Volatile private var now = 0L
    private var audio: Sound? = null
    /** Tempo de treino desde que a gravação começou. */
    val seconds get() = (now / 1000).toInt()

    /** Três ou mais cestas seguidas: a bola do vídeo aparece em chamas. */
    @Volatile var fire = false
    /** Desenho a mais por cima da imagem, em pixels do quadro (Raio-X). */ @Volatile var over: ((Canvas, Int, Int, Long) -> Unit)? = null
    @Volatile var made = 0; @Volatile var total = 0; @Volatile var goal: Int? = null; @Volatile var spot: String? = null
    /** Com dois jogadores: nome, número grande e o que vai ao lado dele. */ @Volatile var duo: List<Triple<String, Int, String>>? = null
    /** Último arremesso: arco em larguras de aro a partir do aro, se entrou e quando (relógio do aparelho). */
    @Volatile var last: Triple<List<Pair<Float, Float>>, Boolean, Long>? = null
    /** Arcos de todos os arremessos (histórico ligado) ou nulo. */
    @Volatile var history: List<Pair<List<Pair<Float, Float>>, Boolean>>? = null
    /** Lugar de cada arremesso no mapa, em frações do desenho da meia quadra, e se entrou. */
    @Volatile var dots: List<Triple<Float, Float, Boolean>> = emptyList()
    /** Exercícios de corpo: o número grande e o que ele é ("12", "pontos"). No lugar do placar de arremessos. */
    @Volatile var board: Pair<String, String>? = null

    init {
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 30 * .14f).toInt().coerceIn(2_000_000, 8_000_000))
            // Quadro-chave a cada meio segundo: o corte começa no máximo meio segundo antes do pedido.
            setInteger(MediaFormat.KEY_FRAME_RATE, 30); setFloat(MediaFormat.KEY_I_FRAME_INTERVAL, .5f)
        }
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = codec.createInputSurface(); codec.start()
        audio = runCatching { Sound() }.getOrNull()
        val name = "LABS_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/LABS Mais Basquete"); put(MediaStore.Video.Media.IS_PENDING, 1) }
            uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: error("sem galeria")
            pfd = ctx.contentResolver.openFileDescriptor(uri!!, "rw") ?: error("sem galeria")
            muxer = MediaMuxer(pfd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            file = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), name).also { it.parentFile?.mkdirs() }
            muxer = MediaMuxer(file!!.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
    }

    /** Onde o vídeo foi parar, para avisar a pessoa. */
    val place get() = if (file != null) file!!.path else "Galeria, pasta Filmes/LABS Mais Basquete"

    // Desenhar e codificar roda numa linha própria, para não atrasar a contagem. Uma espera curta absorve os soluços do celular sem perder quadros.
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val waiting = java.util.concurrent.atomic.AtomicInteger()
    @Volatile var failed = false; private set
    /** O espaço do celular está acabando: a gravação para e o que já foi gravado fica salvo. */ @Volatile var full = false; private set
    private var checked = 0L
    private fun room() { if (now - checked < 5000) return; checked = now; val dir = file?.parentFile ?: android.os.Environment.getExternalStorageDirectory()
        if (runCatching { android.os.StatFs(dir.path).availableBytes }.getOrDefault(Long.MAX_VALUE) < 80L shl 20) { full = true; failed = true } }
    fun frame(f: Frame, st: EngineState?) = post(f.tMs, 6) { draw(f.toBitmap(bmp).also { bmp = it }, f.w, f.h, f.tMs, st) }
    fun frame(b: Bitmap, tMs: Long, st: EngineState?) = post(tMs, 12) { draw(b, b.width, b.height, tMs, st) }
    private fun post(t: Long, most: Int, job: () -> Unit) {
        if (failed) return; if (first < 0) first = t; now = t - first; off = SystemClock.elapsedRealtime() - t
        if (waiting.get() >= most) return; waiting.incrementAndGet()
        worker.execute { try { room(); job() } catch (_: Throwable) { failed = true } finally { waiting.decrementAndGet() } }
    }
    /** Um arremesso saiu da mão em [start] e foi decidido em [end], no relógio dos quadros. */
    fun shot(start: Long, end: Long) { if (cut && !failed) worker.execute { runCatching { reel.shot((start - first) * 1000, (end - first) * 1000) }.onFailure { failed = true } } }
    /** Hora em que cada quadro foi entregue ao codificador e a hora da câmera que ele deve ter no vídeo. */
    private val sent = ArrayDeque<LongArray>()
    private class Bit(val bytes: ByteArray, val flags: Int)
    private val out = MediaCodec.BufferInfo()
    private fun put(b: Bit, us: Long) { out.set(0, b.bytes.size, us, b.flags); muxer?.writeSampleData(track, java.nio.ByteBuffer.wrap(b.bytes), out); wrote = true }
    private val reel = Reel<Bit>(write = ::put); private var wrote = false; private var lastUs = -1L
    private fun draw(b: Bitmap, fw: Int, fh: Int, t: Long, st: EngineState?) {
        val c = surface.lockHardwareCanvas()
        try { c.save(); c.scale(w / fw.toFloat(), h / fh.toFloat()); c.drawBitmap(b, 0f, 0f, null); over?.invoke(c, fw, fh, t); st?.let { scene(c, it) }; c.restore(); hud(c) }
        finally { sent.addLast(longArrayOf(System.nanoTime() / 1000, t)); surface.unlockCanvasAndPost(c) }
        drain(false); audio?.let { runCatching { it.feed((t - first) * 1000 - LAG) }.onFailure { audio = null } }
    }

    /** Um som do app tocou agora (relógio do aparelho): PCM 16 bits, 44,1 kHz, mono. */
    fun sound(pcm: ShortArray, at: Long) { if (failed || first < 0 || audio == null) return; val src = (at - off - first) * 1000
        worker.execute { runCatching { audio?.add(pcm, src) } } }
    @Volatile private var off = 0L; private var started = false

    /**
     * Trilha de som: os sons tocados vão para uma mistura que o codificador AAC lê com [LAG] de atraso, para dar tempo
     * à voz, que fica pronta depois de ser falada. No vídeo cortado, cada pedaço de som vai para onde a imagem foi.
     */
    private inner class Sound {
        val enc: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        lateinit var format: MediaFormat; var track = -1
        private val clips = ArrayList<Pair<ShortArray, Long>>() // som e amostra em que começa
        private var fed = 0L; private val ai = MediaCodec.BufferInfo(); private val waiting = ArrayDeque<Pair<ByteArray, Long>>(); private var lastOut = -1L
        init {
            enc.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply { setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 96_000); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1024 * 2 * 4) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            // O formato de saída (com os dados de configuração) só aparece depois do primeiro pedaço.
            var tries = 0; while (!::format.isInitialized && tries++ < 200) { if (fed == 0L) chunk(); pull() ; if (!::format.isInitialized) Thread.sleep(2) }
            if (!::format.isInitialized) error("sem AAC")
        }
        fun add(pcm: ShortArray, srcUs: Long) { clips += pcm to maxOf(srcUs * RATE / 1_000_000, fed) }
        /** Codifica a mistura até o instante [untilUs] do tempo original. */
        fun feed(untilUs: Long) { while (fed * 1_000_000 / RATE + CH_US <= untilUs) { if (!chunk()) break }; pull(); flush(false) }
        private fun chunk(end: Boolean = false): Boolean {
            val i = enc.dequeueInputBuffer(if (end) 10_000 else 0); if (i < 0) return false
            val buf = enc.getInputBuffer(i)!!; buf.clear(); val n = CH
            for (k in 0 until n) { var v = 0; val at = fed + k; for ((p, s0) in clips) { val j = at - s0; if (j in p.indices) v += p[j.toInt()] }; buf.putShort(v.coerceIn(-32767, 32767).toShort()) }
            enc.queueInputBuffer(i, 0, n * 2, fed * 1_000_000 / RATE, if (end) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            fed += n; clips.removeAll { it.second + it.first.size < fed }; return true
        }
        private fun pull() { while (true) { val i = enc.dequeueOutputBuffer(ai, 0)
            when { i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> format = enc.outputFormat
                i >= 0 -> { val b = enc.getOutputBuffer(i)!!; if (ai.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && ai.size > 0) { b.position(ai.offset); b.limit(ai.offset + ai.size); val a = ByteArray(ai.size); b.get(a); waiting.addLast(a to ai.presentationTimeUs) }
                    enc.releaseOutputBuffer(i, false); if (ai.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return }
                else -> return } } }
        /** Escreve o som cuja imagem já tem destino. No [end], o que sobrou. */
        fun flush(end: Boolean) { val mx = muxer ?: return; if (!started || track < 0) return
            while (waiting.isNotEmpty()) { val (b, us) = waiting.first(); val to: Long?
                if (cut) { if (!end && us >= reel.decided) return; to = reel.place(us) } else to = us
                waiting.removeFirst(); if (to == null || to <= lastOut) continue
                aout.set(0, b.size, to, 0); mx.writeSampleData(track, java.nio.ByteBuffer.wrap(b), aout); lastOut = to } }
        fun close(untilUs: Long) { runCatching { feed(untilUs); repeat(8) { if (chunk(true)) return@repeat }; var n = 0; while (n++ < 50) { pull(); Thread.sleep(2) }; flush(true) }; runCatching { enc.stop() }; runCatching { enc.release() } }
        private val aout = MediaCodec.BufferInfo()
    }
    private fun stamp(us: Long): Long { while (sent.size > 1 && kotlin.math.abs(sent[1][0] - us) <= kotlin.math.abs(sent[0][0] - us)) sent.removeFirst()
        return (if (sent.isEmpty()) lastUs + 33_000 else (sent.first()[1] - first) * 1000).coerceAtLeast(lastUs + 1000).also { lastUs = it } }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); color = 0xFFFFFFFF.toInt() }
    private val orange = 0xFFFF7A3D.toInt(); private val green = 0xFF3DD68C.toInt()

    /** O mesmo desenho de arcTrail na tela, em larguras de aro a partir do aro [hp]. */
    private fun trail(c: Canvas, pts: List<Pair<Float, Float>>, hp: app.chua.core.Hoop, color: Int, w: Float, alpha: Float, strong: Boolean, miss: Boolean) {
        if (pts.size < 2 || alpha <= 0f) return; val u = hp.w
        val p = Path(); val q = ArrayList<Pair<Float, Float>>(); pts.forEach { (x, y) -> val px = hp.cx + x * u; val py = hp.cy + y * u; q += px to py }
        p.moveTo(q[0].first, q[0].second); for (i in 1 until q.lastIndex) p.quadTo(q[i].first, q[i].second, (q[i].first + q[i + 1].first) / 2, (q[i].second + q[i + 1].second) / 2); p.lineTo(q.last().first, q.last().second)
        val x1 = hp.cx + pts.last().first * u; val y1 = hp.cy + pts.last().second * u
        fun tone(rgb: Int, a: Float) = (rgb and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
        stroke.pathEffect = if (miss) android.graphics.DashPathEffect(floatArrayOf(w * 2.2f, w * 2.1f), 0f) else null
        fun fade(rgb: Int, a: Float) = android.graphics.LinearGradient(q[0].first, q[0].second, x1, y1, intArrayOf(tone(rgb, a * ARC_TAIL), tone(rgb, a), tone(rgb, a)), floatArrayOf(0f, .55f, 1f), android.graphics.Shader.TileMode.CLAMP)
        stroke.color = -1; stroke.shader = fade(0, (if (strong) .45f else .28f) * alpha); stroke.strokeWidth = w * 1.4f; c.drawPath(p, stroke)
        stroke.shader = fade(color, alpha); stroke.strokeWidth = w; c.drawPath(p, stroke); stroke.pathEffect = null; stroke.shader = null
        if (strong && miss) { val r = w * 1.5f; for ((k, z) in listOf(tone(0, .5f) to w * 1.9f, tone(color, 1f) to w)) { stroke.color = k; stroke.strokeWidth = z; c.drawLine(x1 - r, y1 - r, x1 + r, y1 + r, stroke); c.drawLine(x1 - r, y1 + r, x1 + r, y1 - r, stroke) } }
        else if (strong) { fill.color = tone(0, .5f); c.drawCircle(x1, y1, w * 1.75f, fill); fill.color = tone(color, 1f); c.drawCircle(x1, y1, w * 1.35f, fill); fill.color = -1; c.drawCircle(x1, y1, w * .6f, fill) }
        stroke.alpha = 255; fill.alpha = 255
    }

    /** Desenho em coordenadas do quadro da câmera. */
    private fun scene(c: Canvas, st: EngineState) {
        val hp = st.hoop; val u = hp.w
        // Mesmo desenho da tela: só os últimos arcos, com 85% da largura do arco no ar, os mais velhos mais apagados.
        history?.let { all -> if (st.hoopSeen) { val air = st.inFlight || st.flying
            for (n in maxOf(0, all.size - ARCS) until all.size) { val (pts, ok) = all[n]; val age = all.size - 1 - n
                trail(c, pts, hp, if (ok) green else orange, u * .1f * ARC_PAST, arcFade(age) * if (air) .45f else 1f, age == 0 && !air, !ok) } } }
        if (st.inFlight || st.flying) last = last?.takeIf { SystemClock.elapsedRealtime() - it.third < 1600 }?.copy(first = emptyList())
        val arc = last?.takeIf { history == null && SystemClock.elapsedRealtime() - it.third < ARC_MS && !st.inFlight && !st.flying }
        if (arc != null && arc.first.size > 1 && st.hoopSeen) {
            trail(c, arc.first, hp, if (arc.second) green else orange, u * .11f, 1f, true, !arc.second)
        }
        if ((st.inFlight || st.flying) && st.trail.size > 2) {
            val q = st.trail; val p = Path(); q.forEachIndexed { i, a -> if (i == 0) p.moveTo(a.x, a.y) else p.lineTo(a.x, a.y) }
            if (fire) { stroke.color = 0xFFE0381C.toInt(); stroke.alpha = 90; stroke.strokeWidth = u * .32f; c.drawPath(p, stroke); stroke.color = 0xFFFF7A1A.toInt(); stroke.alpha = 210; stroke.strokeWidth = u * .16f; c.drawPath(p, stroke); stroke.color = 0xFFFFE08A.toInt(); stroke.alpha = 255; stroke.strokeWidth = u * .06f; c.drawPath(p, stroke) }
            else { stroke.color = orange; stroke.alpha = 70; stroke.strokeWidth = u * .28f; c.drawPath(p, stroke); stroke.alpha = 255; stroke.strokeWidth = u * .1f; c.drawPath(p, stroke) }
        }
        if (fire && (st.inFlight || st.flying)) st.ball?.let { b -> val t = st.trail; val dx = if (t.size > 1) t[t.size - 1].x - t[t.size - 2].x else 0f; val dy = if (t.size > 1) t[t.size - 1].y - t[t.size - 2].y else -1f; val r = maxOf(u * .27f, 5f)
            fill.color = 0xFFFF7A1A.toInt(); fill.alpha = 56; c.drawCircle(b.x, b.y, r * 2.3f, fill); fill.color = 0xFFFFC233.toInt(); fill.alpha = 77; c.drawCircle(b.x, b.y, r * 1.5f, fill)
            for (f in Fire.flames(b.x, b.y, r, dx, dy, SystemClock.uptimeMillis())) { fill.color = f.color; fill.alpha = (f.alpha * 255).toInt(); c.drawCircle(f.x, f.y, f.r, fill) }
            fill.alpha = 255 }
    }

    /** Placar, mapa e o aviso de cesta, em coordenadas do vídeo. */
    private fun hud(c: Canvas) {
        val s = minOf(w, h) / 360f; val m = 14 * s
        board?.let { (big, note) -> text.textSize = 30 * s; val bw = text.measureText(big); text.textSize = 12 * s; val nw = text.measureText(note)
            fill.color = 0xB80A0B0D.toInt(); c.drawRoundRect(RectF(m, m, m + maxOf(bw, nw) + 2 * m, m + 58 * s), 12 * s, 12 * s, fill)
            text.textSize = 30 * s; text.color = green; c.drawText(big, 2 * m, m + 32 * s, text)
            text.textSize = 12 * s; text.color = 0xB8FFFFFF.toInt(); c.drawText(note, 2 * m, m + 49 * s, text); return }
        duo?.let { l -> val wide = l.map { (n, _, _) -> text.textSize = 12 * s; maxOf(text.measureText(n.take(14)), (if (l.any { it.third.length > 4 }) 84 else 52) * s) }
            fill.color = 0xB80A0B0D.toInt(); c.drawRoundRect(RectF(m, m, m + wide.sum() + 44 * s, m + 58 * s), 12 * s, 12 * s, fill); var x = 2 * m
            for ((i, p) in l.withIndex()) { val k = if (i == 0) green else 0xFF4FB3FF.toInt(); text.color = k; text.textSize = 26 * s; c.drawText("${p.second}", x, m + 27 * s, text); text.color = 0xB8FFFFFF.toInt(); val q = text.measureText("${p.second}"); text.textSize = 14 * s; c.drawText(p.third, x + q + 2 * s, m + 27 * s, text)
                text.color = k; text.textSize = 12 * s; c.drawText(p.first.take(14), x, m + 46 * s, text); x += wide[i] + 18 * s }
            said(c, s, m); return }
        // Placar compacto no canto, no mesmo estilo da tela.
        val big = "$made"; val small = "/${goal ?: total}"; val pct = if (total == 0) "–" else "${pct(made, total)}%"
        val note = if (fire) "Em chamas" else (spot?.let { "$it · " } ?: "") + "${total - made} ${if (total - made == 1) "erro" else "erros"}"
        text.textSize = 30 * s; val bw = text.measureText(big); text.textSize = 18 * s; val sw = text.measureText(small)
        val left = bw + sw + 2 * s; text.textSize = 15 * s; val pw = text.measureText(pct); text.textSize = 11 * s; val nw = text.measureText(note)
        val boxW = m + left + 24 * s + maxOf(pw, nw) + m; val boxH = 50 * s
        fill.color = 0xB80A0B0D.toInt(); c.drawRoundRect(RectF(m, m, m + boxW, m + boxH), 12 * s, 12 * s, fill)
        text.textSize = 30 * s; text.color = green; c.drawText(big, 2 * m, m + 36 * s, text)
        text.textSize = 18 * s; text.color = 0xB8FFFFFF.toInt(); c.drawText(small, 2 * m + bw + 2 * s, m + 36 * s, text)
        fill.color = 0x29FFFFFF; c.drawRect(2 * m + left + 11 * s, m + 11 * s, 2 * m + left + 12 * s, m + 39 * s, fill)
        val tx = 2 * m + left + 24 * s
        text.textSize = 15 * s; text.color = 0xFFFFFFFF.toInt(); c.drawText(pct, tx, m + 24 * s, text)
        text.textSize = 11 * s; text.color = if (fire) 0xFFFF7A1A.toInt() else 0xFF959CA5.toInt(); c.drawText(note, tx, m + 39 * s, text)
        map(c, s, m); said(c, s, m)
    }
    /** O aviso de cesta ou erro. */
    private fun said(c: Canvas, s: Float, m: Float) {
        last?.takeIf { SystemClock.elapsedRealtime() - it.third < 1600 }?.let { (_, ok, _) ->
            val word = if (ok) "CESTA!" else "ERROU"; text.textSize = 24 * s; val ww = text.measureText(word)
            val r = RectF(w - m - ww - 24 * s, m, w - m, m + 34 * s)
            fill.color = if (ok) green else 0xD80D0E10.toInt(); c.drawRoundRect(r, 9 * s, 9 * s, fill)
            text.color = if (ok) 0xFF0D0E10.toInt() else 0xFFFFFFFF.toInt(); c.drawText(word, w - m - ww - 12 * s, m + 25.5f * s, text)
        }
    }

    /** Mapa da meia quadra no canto de baixo, com um ponto por arremesso (mesmas linhas da tela de resultado). */
    private fun map(c: Canvas, s: Float, m: Float) {
        val mw = 118 * s; val mh = mw / 1.15f; val x0 = w - m - mw; val y0 = h - m - mh
        fill.color = 0xB80A0B0D.toInt(); c.drawRoundRect(RectF(x0, y0, x0 + mw, y0 + mh), 10 * s, 10 * s, fill)
        c.save(); c.clipRect(x0, y0, x0 + mw, y0 + mh)
        val k = mw / 15
        fun px(x: Float) = x0 + (7.5f + x) * k
        fun py(y: Float) = y0 + y * k
        stroke.color = 0x8CFFFFFF.toInt(); stroke.strokeWidth = 1.3f * s; stroke.pathEffect = null
        c.drawRect(px(-2.45f), py(0f), px(2.45f), py(5.8f), stroke)
        c.drawArc(RectF(px(-1.8f), py(4f), px(1.8f), py(7.6f)), 0f, 180f, false, stroke)
        c.drawLine(px(-6.6f), py(0f), px(-6.6f), py(2.99f), stroke); c.drawLine(px(6.6f), py(0f), px(6.6f), py(2.99f), stroke)
        c.drawArc(RectF(px(-6.75f), py(1.575f - 6.75f), px(6.75f), py(1.575f + 6.75f)), 12.1f, 155.8f, false, stroke)
        stroke.color = 0xFFFFFFFF.toInt(); c.drawLine(px(-.9f), py(1.2f), px(.9f), py(1.2f), stroke); c.drawCircle(px(0f), py(1.575f), .3f * k, stroke)
        val r = 3.6f * s
        for ((fx, fy, ok) in dots) { val cx = x0 + fx * mw; val cy = y0 + fy * mh
            if (ok) { fill.color = green; c.drawCircle(cx, cy, r, fill) } else { stroke.color = orange; stroke.strokeWidth = r * .45f; c.drawCircle(cx, cy, r * .8f, stroke) } }
        c.restore()
    }

    private fun drain(end: Boolean) {
        val mx = muxer ?: return
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                i == MediaCodec.INFO_TRY_AGAIN_LATER -> if (end) continue else return
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = mx.addTrack(codec.outputFormat); audio?.let { a -> a.track = mx.addTrack(a.format) }; mx.start(); started = true }
                i >= 0 -> {
                    val buf = codec.getOutputBuffer(i)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && track >= 0) { buf.position(info.offset); buf.limit(info.offset + info.size); val b = ByteArray(info.size); buf.get(b); val us = stamp(info.presentationTimeUs)
                        if (cut) reel.add(Bit(b, info.flags), us, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) else put(Bit(b, info.flags), us) }
                    codec.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private companion object { const val RATE = 44_100; const val CH = 1024; const val CH_US = CH * 1_000_000L / RATE; const val LAG = 2_500_000L }
    /** Fecha o arquivo. Devolve falso se nada chegou a ser gravado. */
    fun finish(): Boolean = runCatching { worker.submit<Boolean> { close() }.get() }.getOrDefault(false).also { worker.shutdown() }
    private fun close(): Boolean {
        var ok = false
        try { codec.signalEndOfInputStream(); drain(true) } catch (_: Throwable) {}
        ok = wrote // o fim pode falhar com o resto já escrito: quem decide é o fechamento do arquivo
        if (ok) audio?.close(now * 1000 + 300_000) else runCatching { audio?.close(0) }
        runCatching { codec.stop() }; runCatching { codec.release() }; runCatching { surface.release() }
        if (wrote) runCatching { muxer!!.stop() }.onFailure { ok = false }; runCatching { muxer?.release() }; muxer = null
        runCatching { pfd?.close() }
        uri?.let { u -> if (ok) ctx.contentResolver.update(u, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) else ctx.contentResolver.delete(u, null, null) }
        if (!ok) file?.delete()
        return ok
    }
}
