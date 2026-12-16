package app.chua.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Acha objetos em movimento do tamanho da bola comparando três quadros:
 * um pixel só conta se mudou tanto em relação ao quadro de antes quanto ao de depois.
 * Isso isola a posição atual da bola e ignora o fundo, sem precisar de modelo treinado.
 */
class BlobDetector(private val threshold: Int = 26) {
    private var mask = ByteArray(0)
    private var stack = IntArray(0)

    /** [ax],[ay]: deslocamento da câmera de [a] até [b]; [cx],[cy]: de [b] até [c]. */
    fun detect(a: Frame, b: Frame, c: Frame, ax: Float, ay: Float, cx: Float, cy: Float, ballPx: Float): List<Blob> {
        val w = b.w; val h = b.h; val n = w * h
        if (mask.size != n) { mask = ByteArray(n); stack = IntArray(n) }
        mask.fill(0)
        val adx = ax.roundToInt(); val ady = ay.roundToInt()
        val cdx = cx.roundToInt(); val cdy = cy.roundToInt()
        val x0 = max(0, max(adx, -cdx)) + 1; val x1 = min(w, min(w + adx, w - cdx)) - 1
        val y0 = max(0, max(ady, -cdy)) + 1; val y1 = min(h, min(h + ady, h - cdy)) - 1
        // Com a câmera andando sobra erro de alinhamento nas bordas: exige diferença maior.
        val th = threshold + min(14, 2 * (abs(adx) + abs(ady) + abs(cdx) + abs(cdy)))
        // Tela filmada e lâmpada piscam: iguala o brilho geral dos três quadros antes de comparar.
        val lb = light(b); ga = gain(lb, light(a)); gc = gain(lb, light(c))
        for (y in y0 until y1) {
            var i = y * w + x0
            var ia = (y - ady) * w + (x0 - adx)
            var ic = (y + cdy) * w + (x0 + cdx)
            for (x in x0 until x1) {
                val d1 = diff(a, ia, b, i, ga)
                if (d1 > th && diff(c, ic, b, i, gc) > th) mask[i] = 1
                i++; ia++; ic++
            }
        }
        return components(b, w, h, ballPx)
    }

    private var ga = 1024; private var gc = 1024
    private fun light(f: Frame): Int { var s = 0L; var i = 7; var n = 0; while (i < f.y.size) { s += f.y[i].toInt() and 255; n++; i += 37 }; return (s * 16 / max(1, n)).toInt() }
    private fun gain(to: Int, from: Int): Int { val g = 1024 * max(1, to) / max(1, from); return if (g in 1014..1034) 1024 else g.coerceIn(800, 1300) }

    private fun diff(p: Frame, ip: Int, q: Frame, iq: Int, g: Int): Int {
        val dy = abs(((p.y[ip].toInt() and 255) * g shr 10) - (q.y[iq].toInt() and 255))
        val du = abs((p.u[ip].toInt() and 255) - (q.u[iq].toInt() and 255))
        val dv = abs((p.v[ip].toInt() and 255) - (q.v[iq].toInt() and 255))
        return dy + 2 * (du + dv)
    }

    private fun components(f: Frame, w: Int, h: Int, ballPx: Float): List<Blob> {
        val out = ArrayList<Blob>()
        val ballArea = 0.785f * ballPx * ballPx
        val minArea = max(5f, ballArea * 0.22f); val maxArea = ballArea * 3.2f
        for (s in mask.indices) {
            if (mask[s].toInt() != 1) continue
            var sp = 0; stack[sp++] = s; mask[s] = 2
            var area = 0; var sx = 0L; var sy = 0L; var su = 0L; var sv = 0L
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            while (sp > 0) {
                val i = stack[--sp]; val x = i % w; val y = i / w
                area++; sx += x; sy += y
                su += f.u[i].toInt() and 255; sv += f.v[i].toInt() and 255
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (mask[j].toInt() == 1) { mask[j] = 2; stack[sp++] = j }
                }
            }
            if (area < minArea || area > maxArea) continue
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            val long = max(bw, bh); val short = min(bw, bh)
            if (long > ballPx * 3f || long > short * 3.6f) continue
            if (area < bw * bh * 0.38f) continue
            out += Blob(sx.toFloat() / area, sy.toFloat() / area, sqrt(area / 0.785f), area,
                su.toFloat() / area, sv.toFloat() / area, f.tMs)
        }
        return out
    }
}
