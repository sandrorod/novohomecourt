package app.chua

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import app.chua.core.Frame
import java.nio.ByteBuffer
import kotlin.math.max

/** Converte os planos YUV do Android num [Frame] em pé, com o lado maior em até 640 px. */
object FrameMaker {
    class Plane(val b: ByteBuffer, val row: Int, val px: Int)

    fun from(planes: List<Plane>, crop: Rect, rotation: Int, tMs: Long, /** Lado maior, em pontos. */ cap: Int = 640): Frame {
        val cw = crop.width() and 1.inv(); val ch = crop.height() and 1.inv()
        val step = max(1, (max(cw, ch) + cap - 1) / cap)
        val sw = cw / step; val sh = ch / step
        val turn = rotation == 90 || rotation == 270
        val w = if (turn) sh else sw; val h = if (turn) sw else sh
        val y = ByteArray(w * h); val u = ByteArray(w * h); val v = ByteArray(w * h)
        val (py, pu, pv) = planes; val yp = py.px; val up = pu.px; val vp = pv.px
        // Copia linhas inteiras de uma vez: ler byte a byte do buffer da câmera é lento demais no celular.
        val l0 = ByteArray(py.row); val l1 = ByteArray(py.row); val lu = ByteArray(pu.row); val lv = ByteArray(pv.row)
        fun row(p: Plane, r: Int, o: ByteArray) { val b = p.b.duplicate(); val at = r * p.row; if (at >= b.limit()) return; b.position(at); b.get(o, 0, minOf(o.size, b.limit() - at)) }
        for (j in 0 until sh) {
            val r = crop.top + j * step; row(py, r, l0); if (step > 1) row(py, r + 1, l1); row(pu, r / 2, lu); row(pv, r / 2, lv)
            // Onde esta linha começa na imagem em pé e quanto anda a cada ponto.
            var o = when (rotation) { 90 -> w - 1 - j; 180 -> (h - j) * w - 1; 270 -> (h - 1) * w + j; else -> j * w }
            val go = when (rotation) { 90 -> w; 180 -> -1; 270 -> -w; else -> 1 }
            var sx = crop.left
            if (step == 1) for (i in 0 until sw) { y[o] = l0[sx * yp]; val c = sx shr 1; u[o] = lu[c * up]; v[o] = lv[c * vp]; o += go; sx++ }
            else for (i in 0 until sw) { y[o] = (((l0[sx * yp].toInt() and 255) + (l1[(sx + 1) * yp].toInt() and 255)) shr 1).toByte(); val c = sx shr 1; u[o] = lu[c * up]; v[o] = lv[c * vp]; o += go; sx += step }
        }
        return Frame(w, h, y, u, v, tMs)
    }
}

private val argb = ThreadLocal<IntArray>()
fun Frame.toBitmap(reuse: Bitmap?): Bitmap {
    val px = argb.get()?.takeIf { it.size == w * h } ?: IntArray(w * h).also { argb.set(it) }
    for (i in px.indices) {
        val l = (y[i].toInt() and 255) - 16; val cb = (u[i].toInt() and 255) - 128; val cr = (v[i].toInt() and 255) - 128
        val k = 1192 * l
        val r = ((k + 1836 * cr) shr 10).coerceIn(0, 255); val g = ((k - 546 * cr - 218 * cb) shr 10).coerceIn(0, 255); val b = ((k + 2164 * cb) shr 10).coerceIn(0, 255)
        px[i] = (255 shl 24) or (r shl 16) or (g shl 8) or b
    }
    val bmp = reuse?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.setPixels(px, 0, w, 0, 0, w, h)
    return bmp
}

/** [by]: largura e altura múltiplas disto. O detector de corpo recusa um recorte de largura que não seja múltipla de 4. */
fun Frame.toNv21(by: Int = 2): ByteArray {
    val ew = w - w % by; val eh = h - h % by
    val out = ByteArray(ew * eh * 3 / 2)
    for (j in 0 until eh) System.arraycopy(y, j * w, out, j * ew, ew)
    var o = ew * eh
    for (j in 0 until eh step 2) for (i in 0 until ew step 2) { out[o++] = v[j * w + i]; out[o++] = u[j * w + i] }
    return out
}

/** Lê um vídeo da galeria quadro a quadro, no ritmo real (pulando quadros se o aparelho não der conta) ou o mais rápido possível. */
class VideoFrames(private val ctx: Context, private val uri: Uri, /** Recebe antes a imagem no tamanho original. */ private val raw: ((List<FrameMaker.Plane>, Rect, Int, Long) -> Unit)? = null) {
    val length: Long get() { val m = MediaMetadataRetriever(); return try { m.setDataSource(ctx, uri); m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } catch (t: RuntimeException) { 0L } finally { m.release() } }
    /** Um quadro só, perto de [ms]. */
    fun at(ms: Long): Frame? { var r: Frame? = null; read(false, ms) { r = it; it.tMs < ms }; return r }

    /** Chama [onFrame] para cada quadro (~30 por segundo); pare devolvendo false. Roda na thread de quem chama. */
    fun read(realTime: Boolean, from: Long = 0, gap: Long = 25, /** Atrasado: pode pular este quadro. */ late: ((Long) -> Boolean)? = null, onFrame: (Frame) -> Boolean) {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/") } ?: error("sem vídeo")
            ex.selectTrack(track); if (from > 0) ex.seekTo(from * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val fmt = ex.getTrackFormat(track)
            val rot = if (fmt.containsKey(MediaFormat.KEY_ROTATION)) fmt.getInteger(MediaFormat.KEY_ROTATION) else 0
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            // O giro é feito aqui; com ele no formato, alguns aparelhos giram duas vezes.
            fmt.setInteger(MediaFormat.KEY_ROTATION, 0)
            val c = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!); codec = c
            c.configure(fmt, null, null, 0); c.start()
            val info = MediaCodec.BufferInfo(); var sent = false; var last = -1000L; var clock = 0L; var first = -1L; var skipped = 0
            while (true) {
                if (!sent) {
                    val i = c.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); sent = true }
                        else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 5000)
                if (o < 0) continue
                val t = info.presentationTimeUs / 1000
                var go = true
                // No ritmo real: se a análise ficou para trás, pula quadros (até 3 seguidos) em vez de deixar o vídeo em câmera lenta.
                val behind = if (late != null) first >= 0 && late(t) else realTime && first >= 0 && (System.currentTimeMillis() - clock) - (t - first) > 45
                if (behind && skipped < 3 && info.size > 0) { skipped++; c.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return; continue }
                if (BuildConfig.TEST && realTime && info.size > 0 && t / 1000 != last / 1000) android.util.Log.d("Chua", "vídeo %d ms, atraso %d ms".format(t - first, System.currentTimeMillis() - clock - (t - first)))
                if (info.size > 0 && t - last >= gap) {
                    skipped = 0
                    if ((System.currentTimeMillis() - clock) - (t - first) > 1500) clock = System.currentTimeMillis() - (t - first)
                    val f = c.getOutputImage(o)?.use { convert(it, rot, t) }
                    if (f != null) {
                        if (first < 0) { first = t; clock = System.currentTimeMillis() }
                        if (realTime) { val wait = (t - first) - (System.currentTimeMillis() - clock); if (wait in 1..1000) Thread.sleep(wait) }
                        last = t; go = onFrame(f)
                    }
                }
                c.releaseOutputBuffer(o, false)
                if (!go || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        } finally { runCatching { codec?.stop() }; codec?.release(); ex.release() }
    }
    private fun convert(img: Image, rot: Int, t: Long): Frame { val p = img.planes.map { FrameMaker.Plane(it.buffer, it.rowStride, it.pixelStride) }; raw?.invoke(p, img.cropRect, rot, t); return FrameMaker.from(p, img.cropRect, rot, t) }
}
