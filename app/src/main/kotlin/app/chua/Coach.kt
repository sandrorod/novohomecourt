package app.chua

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Sons, vibração e voz: com o celular no tripé, é pelo som que o jogador sabe se entrou. A voz só dá ordens, nunca diz acerto ou erro. */
class Coach(private val ctx: Context, private val store: Store) {
    /** Gravando: recebe cada som tocado (PCM 44,1 kHz mono) e a hora em que tocou, para ele entrar no vídeo. */
    @Volatile var tap: ((ShortArray, Long) -> Unit)? = null
    private val synthPcm = HashMap<AudioTrack, ShortArray>()
    private var ready = false
    private var tts: TextToSpeech? = null
    @Suppress("DEPRECATION") private val vib = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    // Sons feitos na hora, sem arquivos: cada nota é (frequência, início, duração, volume).
    private val hitS = sound(listOf(N(880f, 0f, .16f), N(1318f, .05f, .2f)))
    // Os do arremesso são arquivos (ferramentas/sons): rede, aro, vento, fogo, apito e buzina.
    private val pool = android.media.SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val net = pool.load(ctx, R.raw.cesta, 1); private val goldS = pool.load(ctx, R.raw.cesta_ouro, 1); private val rim = pool.load(ctx, R.raw.aro, 1); private val wide = pool.load(ctx, R.raw.passou_longe, 1)
    private val fireS = pool.load(ctx, R.raw.fogo, 1); private val outS = pool.load(ctx, R.raw.apagou, 1); private val nextS = pool.load(ctx, R.raw.troca, 1); private val hornS = pool.load(ctx, R.raw.fim, 1)
    private val raws = mapOf(net to R.raw.cesta, goldS to R.raw.cesta_ouro, rim to R.raw.aro, wide to R.raw.passou_longe, fireS to R.raw.fogo, outS to R.raw.apagou, nextS to R.raw.troca, hornS to R.raw.fim)
    private val pcm = HashMap<Int, ShortArray>()
    /** O que entra no vídeo é escolhido em Ajustes, à parte do que toca no treino. */
    private fun keep(id: Int) = when (id) { net, goldS, rim, wide -> store.recNet; fireS, outS -> store.recFire; else -> store.recCall }
    private fun ring(id: Int) { if (store.sound) pool.play(id, 1f, 1f, 1, 0, 1f); if (!keep(id)) return
        tap?.let { t -> val now = android.os.SystemClock.elapsedRealtime(); (pcm[id] ?: raws[id]?.let { r -> runCatching { wav(ctx.resources.openRawResource(r).use { it.readBytes() }) }.getOrNull() }?.also { pcm[id] = it })?.let { t(it, now) } } }
    private val topS = sound(listOf(N(1046f, 0f, .14f), N(1568f, .05f, .16f), N(2093f, .1f, .24f)))
    private val badS = sound(listOf(N(196f, 0f, .22f, .9f), N(147f, .09f, .26f, .9f)))
    private val tickS = sound(listOf(N(660f, 0f, .11f)))
    private val goS = sound(listOf(N(1320f, 0f, .4f)))
    private val levelS = sound(listOf(N(523f, 0f, .16f), N(659f, .08f, .16f), N(784f, .16f, .16f), N(1046f, .24f, .34f)))
    private val endS = sound(listOf(N(220f, 0f, .7f, .7f), N(277f, 0f, .7f, .6f), N(330f, 0f, .7f, .5f)), fade = 2f)
    private class N(val f: Float, val at: Float, val len: Float, val vol: Float = .7f)

    init {
        tts = runCatching { TextToSpeech(ctx.applicationContext) { s ->
            if (s == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("pt", "BR"))
                ready = r != null && r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setSpeechRate(1.15f); waiting?.let { waiting = null; if (ready) explain(it) }
                tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { id?.let { pending.remove(it)?.invoke() } }
                    @Deprecated("") override fun onError(id: String?) { id?.let { pending.remove(it) } } })
            }
        } }.getOrNull()
    }
    private fun sound(notes: List<N>, fade: Float = 5f): AudioTrack? = runCatching {
        val rate = 22050; val n = (notes.maxOf { it.at + it.len } * rate).toInt(); val mix = FloatArray(n)
        for (k in notes) { val a = (k.at * rate).toInt(); for (i in 0 until min((k.len * rate).toInt(), n - a)) { val t = i / rate.toFloat(); val w = 2 * PI * k.f * t
            mix[a + i] += k.vol * min(1f, t / .004f) * exp(-fade * t / k.len) * min(1f, (k.len - t) / .01f) * (sin(w) + .3 * sin(2 * w) + .12 * sin(3 * w)).toFloat() * .5f } }
        val pcm = ShortArray(n) { (mix[it].coerceIn(-1f, 1f) * 32000).toInt().toShort() }
        val wide = ShortArray(n * 2) { pcm[minOf(it / 2, n - 1)] }
        AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(n * 2).setTransferMode(AudioTrack.MODE_STATIC).build().also { it.write(pcm, 0, n); synthPcm[it] = wide }
    }.getOrNull()
    private fun play(s: AudioTrack?) { if (s == null) return; if (store.sound) runCatching { s.stop(); s.reloadStaticData(); s.play() }
        if (if (s === topS) store.recNet else store.recCall) tap?.let { t -> synthPcm[s]?.let { t(it, android.os.SystemClock.elapsedRealtime()) } } }

    /** O que falta explicar enquanto a voz do celular ainda está abrindo. */ private var waiting: String? = null
    /** Busca o MP3 da frase na voz escolhida em Ajustes (null = não deu a tempo). Vem da conta. */
    var cloud: (suspend (String, Long) -> java.io.File?)? = null
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var talk: kotlinx.coroutines.Job? = null; private var mp: android.media.MediaPlayer? = null
    private fun cloudOn() = store.voiceId.isNotEmpty() && !store.voiceId.startsWith("tts:") && cloud != null
    /** A voz do celular escolhida em Ajustes (ou a padrão em português). */
    private var applied: String? = null
    private fun phoneVoice() { val id = store.voiceId.takeIf { it.startsWith("tts:") } ?: ""; if (id == applied) return; val t = tts ?: return; applied = id
        val v = if (id.isEmpty()) null else runCatching { t.voices?.firstOrNull { it.name == id.removePrefix("tts:") } }.getOrNull()
        if (v != null) t.voice = v else t.setLanguage(Locale("pt", "BR")) }
    private fun stopMp() { mp?.let { runCatching { it.stop() }; it.release() }; mp = null }
    private fun playMp3(f: java.io.File) { stopMp(); tts?.stop()
        mp = android.media.MediaPlayer().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            setDataSource(f.path); setOnCompletionListener { if (mp === it) mp = null; it.release() }; prepare(); start() } }
    /** Fala na voz escolhida: espera até [wait] ms pela frase; senão, [phone] fala com a voz do celular. */
    private fun cloudSay(text: String, wait: Long, speak: Boolean, rec: Long?, phone: () -> Unit) {
        val c = cloud ?: return; if (speak) talk?.cancel()
        val j = scope.launch { val f = c(text, wait)
            if (speak) { if (f == null || runCatching { playMp3(f) }.isFailure) phone() }
            if (rec != null) { if (f != null) { val key = f.name.hashCode(); val v = voices[key] ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { mp3Pcm(f) }.also { voices[key] = it }; if (v.isNotEmpty()) tap?.invoke(v, rec) } else recordPhone(text, rec) } }
        if (speak) talk = j }
    /** Explica um exercício, sem pressa. Tem o próprio botão de ligar, na tela do exercício. */
    fun explain(text: String) { if (cloudOn()) { cloudSay(text, 12_000, true, null) { phoneExplain(text) }; return }; phoneExplain(text) }
    private fun phoneExplain(text: String) { if (!ready) { waiting = text; return }; phoneVoice(); tts?.setSpeechRate(1f); tts?.speak(text.take(3900), TextToSpeech.QUEUE_FLUSH, null, "explica"); tts?.setSpeechRate(1.15f) }
    fun hush() { waiting = null; talk?.cancel(); stopMp(); tts?.stop() }
    fun say(text: String) { val at = android.os.SystemClock.elapsedRealtime(); val rec = if (store.recVoice && tap != null) at else null
        if (cloudOn()) { if (store.voice || rec != null) cloudSay(text, 2_500, store.voice, rec) { if (ready) phoneVoice(); if (ready) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "chua") }; return }
        if (!ready) return; phoneVoice(); if (store.voice) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "chua")
        if (rec != null) recordPhone(text, rec) }
    /** Para o vídeo: a mesma frase vira um arquivo, e o som entra na hora em que foi dita. */
    private fun recordPhone(text: String, at: Long) { if (!ready) return; phoneVoice(); val t = tap ?: return; val key = text.lowercase().hashCode()
        voices[key]?.let { t(it, at); return }
        val f = java.io.File(ctx.cacheDir, "voz_$key.wav"); pending["rec$key"] = { runCatching { wav(f.readBytes()) }.getOrNull()?.let { v -> voices[key] = v; tap?.invoke(v, at) } }
        tts?.synthesizeToFile(text, null, f, "rec$key") }
    private val voices = HashMap<Int, ShortArray>(); private val pending = java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

    /** MP3 da voz escolhida em PCM 44,1 kHz mono, para entrar no vídeo. */
    private fun mp3Pcm(f: java.io.File): ShortArray = runCatching {
        val ex = android.media.MediaExtractor(); ex.setDataSource(f.path); ex.selectTrack(0); val fmt = ex.getTrackFormat(0)
        val codec = android.media.MediaCodec.createDecoderByType(fmt.getString(android.media.MediaFormat.KEY_MIME)!!); codec.configure(fmt, null, null, 0); codec.start()
        var rate = fmt.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE); var ch = fmt.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
        val out = java.io.ByteArrayOutputStream(); val info = android.media.MediaCodec.BufferInfo(); var inDone = false; var guard = 0
        try { while (guard++ < 200_000) {
            if (!inDone) { val i = codec.dequeueInputBuffer(5000); if (i >= 0) { val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true } else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() } } }
            val o = codec.dequeueOutputBuffer(info, 5000)
            if (o == android.media.MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) codec.outputFormat.let { rate = it.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE); ch = it.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT) }
            else if (o >= 0) { val b = codec.getOutputBuffer(o)!!; val a = ByteArray(info.size); b.position(info.offset); b.get(a); out.write(a); codec.releaseOutputBuffer(o, false)
                if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break } } } finally { codec.stop(); codec.release(); ex.release() }
        // Um cabeçalho WAV na frente, e o mesmo conversor dos outros sons faz o resto.
        val d = out.toByteArray(); val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + d.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(ch.toShort()).putInt(rate).putInt(rate * ch * 2).putShort((ch * 2).toShort()).putShort(16).put("data".toByteArray()).putInt(d.size)
        wav(h.array() + d) }.getOrDefault(ShortArray(0))

    /** WAV PCM 16 bits de qualquer taxa, em 44,1 kHz mono. */
    private fun wav(b: ByteArray): ShortArray {
        val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN); var rate = 44100; var ch = 1; var at = 12
        while (at + 8 <= b.size) { val id = String(b, at, 4); val n = bb.getInt(at + 4)
            if (id == "fmt ") { ch = bb.getShort(at + 10).toInt(); rate = bb.getInt(at + 12) }
            if (id == "data") { val len = minOf(n, b.size - at - 8) / 2 / ch; val src = ShortArray(len) { bb.getShort(at + 8 + it * 2 * ch) }
                if (rate == 44100) return src; val out = ShortArray((len.toLong() * 44100 / rate).toInt())
                for (i in out.indices) { val x = i * rate / 44100.0; val k = x.toInt(); val f = x - k; out[i] = (src[minOf(k, len - 1)] * (1 - f) + src[minOf(k + 1, len - 1)] * f).toInt().toShort() }
                return out }
            at += 8 + n + (n and 1) }
        return ShortArray(0)
    }
    fun make() { play(topS); buzz(40) }
    /** Cesta: a bola na rede. [fire] = a que acende a sequência; [gold] = bola que vale 2. */
    fun net(fire: Boolean, gold: Boolean) { ring(if (fire) fireS else if (gold) goldS else net); buzz(40) }
    /** Erro: bateu no ferro ou passou longe; [out] = apagou a sequência em chamas. */
    fun iron(far: Boolean, out: Boolean) = ring(if (out) outS else if (far) wide else rim)
    /** Troca de lugar na quadra. */
    fun move() = ring(nextS)
    fun horn() { ring(hornS); buzz(300) }
    fun hit(great: Boolean) { play(if (great) topS else hitS); buzz(20) }
    fun bad() { play(badS); buzz(90) }
    fun level() = play(levelS)
    fun tick() = play(tickS)
    fun go() = play(goS)
    fun end() { play(endS); buzz(300) }
    private fun buzz(ms: Long) { runCatching { vib?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } }
    fun close() { talk?.cancel(); stopMp(); tts?.shutdown(); pool.release(); for (s in listOf(hitS, topS, badS, tickS, goS, levelS, endS)) s?.release() }
}
