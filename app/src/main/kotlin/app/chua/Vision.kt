package app.chua

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import app.chua.core.Frame
import app.chua.core.Kind
import app.chua.core.Seen
import app.chua.core.Sight
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/** Acha aro, bola e jogadores num quadro. O modelo vai dentro do app e roda sem internet. */
class Vision(ctx: Context) {
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val loaded = lazy { OrtSession.SessionOptions().use { o ->
        // Metade dos núcleos: a outra metade segue a bola, que não pode perder quadros.
        o.setIntraOpNumThreads((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4))
        env.createSession(ctx.assets.open("visao.onnx").use { it.readBytes() }, o) } }
    /** O aparelho não conseguiu rodar o modelo: sobra marcar o aro à mão. */
    @Volatile var broken = false; private set
    private val input = ByteBuffer.allocateDirect(3 * N * N * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val px = FloatArray(3 * N * N)
    private val exec = Executors.newSingleThreadExecutor(); private val working = AtomicBoolean(false); val busy get() = working.get()
    @Volatile private var closed = false

    /** Analisa em segundo plano; se ainda estiver no quadro anterior, ignora este. */
    fun offer(f: Frame, then: (Sight) -> Unit): Boolean {
        if (closed || broken || !working.compareAndSet(false, true)) return false
        return try { exec.execute { try { see(f)?.let(then) } finally { working.set(false) } }; true } catch (_: RejectedExecutionException) { working.set(false); false }
    }

    @Synchronized fun see(f: Frame): Sight? = if (closed || broken) null else try { val t = android.os.SystemClock.elapsedRealtime(); run(f).also { if (BuildConfig.TEST) android.util.Log.d("Chua", "visão ${f.tMs} em ${android.os.SystemClock.elapsedRealtime() - t} ms: " + it.all.joinToString(" ") { b -> "%s%.2f(%.0f,%.0f,%.0f)".format(b.kind.name[0], b.score, b.cx, b.y0, b.w) }) } } catch (t: Throwable) { android.util.Log.e("Chua", "visão", t); broken = true; null }
    private fun run(f: Frame): Sight {
        val session = loaded.value
        val k = N.toFloat() / max(f.w, f.h); val w = min(N, (f.w * k).toInt()); val h = min(N, (f.h * k).toInt()); val x0 = (N - w) / 2; val y0 = (N - h) / 2
        px.fill(114f / 255)
        for (y in 0 until h) { val o = min(f.h - 1, (y / k).toInt()) * f.w; val d = (y + y0) * N + x0
            for (x in 0 until w) { val i = o + min(f.w - 1, (x / k).toInt()); val l = 1.164f * ((f.y[i].toInt() and 255) - 16); val u = (f.u[i].toInt() and 255) - 128; val v = (f.v[i].toInt() and 255) - 128
                px[d + x] = (l + 1.793f * v).coerceIn(0f, 255f) / 255; px[N * N + d + x] = (l - .533f * v - .213f * u).coerceIn(0f, 255f) / 255; px[2 * N * N + d + x] = (l + 2.112f * u).coerceIn(0f, 255f) / 255 } }
        input.rewind(); input.put(px); input.rewind()
        OnnxTensor.createTensor(env, input, longArrayOf(1, 3, N.toLong(), N.toLong())).use { t -> session.run(mapOf("images" to t)).use { r ->
            val b = (r[0] as OnnxTensor).floatBuffer; val n = b.remaining() / 7; val out = FloatArray(7 * n); b.get(out); val all = ArrayList<Seen>()
            for (c in 0..2) { val kind = KINDS[c]; val s = (4 + c) * n; val l = ArrayList<Seen>()
                for (i in 0 until n) if (out[s + i] > .25f) { val cx = out[i]; val cy = out[n + i]; val bw = out[2 * n + i]; val bh = out[3 * n + i]
                    l += Seen(kind, out[s + i], (cx - bw / 2 - x0) / k, (cy - bh / 2 - y0) / k, (cx + bw / 2 - x0) / k, (cy + bh / 2 - y0) / k) }
                l.sortByDescending { it.score }; val keep = ArrayList<Seen>(); for (q in l) if (keep.none { over(it, q) > .5f }) keep += q; all += keep }
            return Sight(f, all) } }
    }
    private fun over(a: Seen, b: Seen): Float { val i = max(0f, min(a.x1, b.x1) - max(a.x0, b.x0)) * max(0f, min(a.y1, b.y1) - max(a.y0, b.y0)); return i / (a.w * a.h + b.w * b.h - i) }
    fun close() { closed = true; exec.execute { synchronized(this) { if (loaded.isInitialized()) loaded.value.close() } }; exec.shutdown() }
    private companion object { const val N = 640; val KINDS = arrayOf(Kind.BALL, Kind.PLAYER, Kind.RIM) }
}
