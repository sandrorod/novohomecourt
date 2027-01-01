package app.chua

import app.chua.core.Frame
import app.chua.core.Pt
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import app.chua.core.Pose as CorePose

/** Juntas do corpo em fração da imagem (0..1). [ball]: algo se mexeu embaixo das mãos. */
class Body(private val p: Map<Int, Pair<Float, Float>>, private val sure: Set<Int>, val tMs: Long, val ball: Boolean) {
    operator fun get(id: Int) = p[id]
    val bones get() = BONES.mapNotNull { (a, b) -> val x = p[a]; val y = p[b]; if (x != null && y != null) x to y else null }
    val joints get() = p.filterKeys { it >= 11 && it !in 17..22 }.values
    val feet get() = p[27] != null && p[28] != null
    val trunk get() = p[11] != null && p[12] != null && p[23] != null && p[24] != null
    /** [ratio] = largura / altura. Espelhado, como o jogador se vê. */
    fun pose(ratio: Float) = CorePose(p.mapValues { Pt((1 - it.value.first) * ratio, it.value.second) }, sure)
    private companion object { val BONES = listOf(11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16, 11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28, 27 to 31, 28 to 32) }
}

/** Corpo em tempo real. Se o aparelho não acompanha, pula quadros em vez de atrasar a contagem. */
class BodyTracker(private val watchBall: Boolean = false, private val onBody: (Body?) -> Unit) {
    private val det = PoseDetection.getClient(PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build())
    private val busy = AtomicBoolean(false)
    @Volatile private var closed = false
    @Volatile private var last: Body? = null
    @Volatile private var moved = false
    private var prev: Frame? = null

    /** Espera o quadro anterior terminar, por no máximo [maxMs]. */
    fun rest(maxMs: Long) { val end = android.os.SystemClock.elapsedRealtime() + maxMs; while (busy.get() && !closed && android.os.SystemClock.elapsedRealtime() < end) Thread.sleep(3) }
    fun offer(f: Frame) {
        if (closed) return
        if (watchBall) { val p = prev; if (p != null && p.w == f.w && p.h == f.h && moving(p, f)) moved = true; prev = f }
        if (!busy.compareAndSet(false, true)) { if (BuildConfig.TEST) android.util.Log.d("Rastro", "P ${f.tMs}"); return }
        val w = f.w and 1.inv(); val h = f.h and 1.inv(); val ball = moved; moved = false
        try {
            det.process(InputImage.fromByteArray(f.toNv21(), w, h, 0, InputImage.IMAGE_FORMAT_NV21))
                .addOnSuccessListener { r -> if (!closed) {
                    val m = r.allPoseLandmarks.filter { it.inFrameLikelihood > 0.5f }.associate { it.landmarkType to (it.position.x / w to it.position.y / h) }
                    val b = if (m.size < 8) null else Body(m, r.allPoseLandmarks.filter { it.inFrameLikelihood > .8f }.map { it.landmarkType }.toSet(), f.tMs, ball); last = b; if (BuildConfig.TEST) android.util.Log.d("Rastro", "C ${f.tMs} " + r.allPoseLandmarks.joinToString(" ") { "%d:%.3f,%.3f,%.1f".format(java.util.Locale.US, it.landmarkType, it.position.x / h, it.position.y / h, it.inFrameLikelihood) }); onBody(b) } }
                .addOnCompleteListener { busy.set(false) }
        } catch (t: Throwable) { busy.set(false) }
    }

    /** A bola quicando muda a imagem logo abaixo da mão; mão vazia balançando no ar, não. */
    private fun moving(a: Frame, b: Frame): Boolean {
        val k = last ?: return false; val s = k[11] ?: return false; val q = k[23] ?: return false
        val torso = abs(q.second - s.second) * b.h; if (torso < 14) return false
        val ball = torso * .45f
        for (i in intArrayOf(15, 16)) { val w = k[i] ?: continue; val cx = w.first * b.w; val cy = w.second * b.h
            val x0 = (cx - torso * .4f).toInt().coerceIn(0, b.w - 1); val x1 = (cx + torso * .4f).toInt().coerceIn(x0, b.w); val y0 = (cy + torso * .22f).toInt().coerceIn(0, b.h - 1); val y1 = (cy + torso * 1.5f).toInt().coerceIn(y0, b.h)
            var n = 0; var y = y0
            while (y < y1) { var x = x0; val o = y * b.w; while (x < x1) { val j = o + x
                if (abs((a.y[j].toInt() and 255) - (b.y[j].toInt() and 255)) + 2 * abs((a.v[j].toInt() and 255) - (b.v[j].toInt() and 255)) > 26) n++; x += 2 }; y += 2 }
            if (n * 4 > .2f * ball * ball) return true }
        return false
    }
    fun close() { closed = true; det.close() }
}
