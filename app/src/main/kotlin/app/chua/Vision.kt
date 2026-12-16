package app.chua

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import app.chua.core.Frame
import app.chua.core.Kind
import app.chua.core.Looks
import app.chua.core.Seen
import app.chua.core.Sight
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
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
    /** Centros e passos das células do modelo para cada tamanho de entrada. */
    private val grids = HashMap<Int, Pair<FloatBuffer, FloatBuffer>>()
    private fun grid(w: Int, h: Int) = grids.getOrPut(w * 10_000 + h) {
        val n = intArrayOf(8, 16, 32).sumOf { (w / it) * (h / it) }; val a = FloatArray(2 * n); val s = FloatArray(n); var i = 0
        for (k in intArrayOf(8, 16, 32)) for (y in 0 until h / k) for (x in 0 until w / k) { a[i] = x + .5f; a[n + i] = y + .5f; s[i] = k.toFloat(); i++ }
        direct(a) to direct(s) }
    private fun direct(v: FloatArray) = ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(v); rewind() }
    private val exec = Executors.newSingleThreadExecutor(); private val working = AtomicBoolean(false); val busy get() = working.get()
    @Volatile private var closed = false

    /** Analisa em segundo plano; se ainda estiver no quadro anterior, ignora este. */
    fun offer(f: Frame, crop: IntArray? = null, then: (Sight) -> Unit): Boolean {
        if (closed || broken || !working.compareAndSet(false, true)) return false
        return try { exec.execute { try { see(f, crop)?.let(then) } finally { working.set(false) } }; true } catch (_: RejectedExecutionException) { working.set(false); false }
    }

    @Synchronized fun see(f: Frame, crop: IntArray? = null): Sight? = if (closed || broken) null else try { val t = android.os.SystemClock.elapsedRealtime(); run(f, crop).also { if (BuildConfig.TEST) android.util.Log.d("Chua", "visão ${if (crop == null) "toda" else "recorte"} ${f.tMs} em ${android.os.SystemClock.elapsedRealtime() - t} ms: " + it.all.joinToString(" ") { b -> "%s%.2f(%.0f,%.0f,%.0f)".format(b.kind.name[0], b.score, b.cx, b.y0, b.w) }) } } catch (t: Throwable) { android.util.Log.e("Chua", "visão", t); broken = true; null }
    /** [crop]: só esse pedaço da imagem (x, y, largura, altura), quatro vezes mais rápido que ela toda. */
    private fun run(f: Frame, crop: IntArray?): Sight {
        val session = loaded.value
        val (cx0, cy0, cw, ch) = crop ?: intArrayOf(0, 0, f.w, f.h); val top = if (crop == null) N else NEAR
        val k = top.toFloat() / max(cw, ch); val w = min(top, (cw * k).toInt()); val h = min(top, (ch * k).toInt())
        // A entrada tem só o tamanho da imagem, arredondado para 32: borda vazia custa tempo e não ajuda.
        val bw = (w + 31) / 32 * 32; val bh = (h + 31) / 32 * 32; val x0 = (bw - w) / 2; val y0 = (bh - h) / 2; val area = bw * bh
        java.util.Arrays.fill(px, 0, 3 * area, 114f / 255)
        for (y in 0 until h) { val o = (cy0 + min(ch - 1, (y / k).toInt())) * f.w + cx0; val d = (y + y0) * bw + x0
            for (x in 0 until w) { val i = o + min(cw - 1, (x / k).toInt()); val l = 1.164f * ((f.y[i].toInt() and 255) - 16); val u = (f.u[i].toInt() and 255) - 128; val v = (f.v[i].toInt() and 255) - 128
                px[d + x] = (l + 1.793f * v).coerceIn(0f, 255f) / 255; px[area + d + x] = (l - .533f * v - .213f * u).coerceIn(0f, 255f) / 255; px[2 * area + d + x] = (l + 2.112f * u).coerceIn(0f, 255f) / 255 } }
        input.clear(); input.put(px, 0, 3 * area); input.flip(); val (an, st) = grid(bw, bh); an.rewind(); st.rewind(); val cells = st.remaining().toLong()
        OnnxTensor.createTensor(env, input, longArrayOf(1, 3, bh.toLong(), bw.toLong())).use { t -> OnnxTensor.createTensor(env, an, longArrayOf(1, 2, cells)).use { ta -> OnnxTensor.createTensor(env, st, longArrayOf(1, cells)).use { ts ->
          session.run(mapOf("images" to t, "ancoras" to ta, "passos" to ts)).use { r ->
            val b = (r[0] as OnnxTensor).floatBuffer; val n = b.remaining() / 7; val out = FloatArray(7 * n); b.get(out); val all = ArrayList<Seen>()
            for (c in 0..2) { val kind = KINDS[c]; val s = (4 + c) * n; val l = ArrayList<Seen>()
                for (i in 0 until n) if (out[s + i] > .25f) { val cx = out[i]; val cy = out[n + i]; val gw = out[2 * n + i]; val gh = out[3 * n + i]
                    l += Seen(kind, out[s + i], (cx - gw / 2 - x0) / k + cx0, (cy - gh / 2 - y0) / k + cy0, (cx + gw / 2 - x0) / k + cx0, (cy + gh / 2 - y0) / k + cy0) }
                l.sortByDescending { it.score }; val keep = ArrayList<Seen>(); for (q in l) if (keep.none { over(it, q) > .5f }) keep += q; all += keep }
            return Sight(f, if (crop == null) all else all.filter { Looks.keep(it, crop, f.w, f.h) }, crop != null) } } } }
    }
    private fun over(a: Seen, b: Seen): Float { val i = max(0f, min(a.x1, b.x1) - max(a.x0, b.x0)) * max(0f, min(a.y1, b.y1) - max(a.y0, b.y0)); return i / (a.w * a.h + b.w * b.h - i) }
    fun close() { closed = true; exec.execute { synchronized(this) { if (loaded.isInitialized()) loaded.value.close() } }; exec.shutdown() }
    private companion object { const val N = 640; const val NEAR = 320; val KINDS = arrayOf(Kind.BALL, Kind.PLAYER, Kind.RIM) }
}
