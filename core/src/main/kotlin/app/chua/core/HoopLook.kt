package app.chua.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Como a tabela marcada se parece, em miniatura e com cores: [N] células por largura de aro.
 * Serve para reconhecê-la em qualquer lugar da imagem, mesmo com outro zoom ou de um ângulo
 * um pouco diferente, coisa que a comparação pixel a pixel não aguenta.
 */
class HoopLook(f: Frame, x: Float, y: Float, private val w: Float) {
    class Place(val x: Float, val y: Float, val scale: Float, val score: Float, val flip: Boolean)
    private var cells = sample(f, x, y, w)
    private var partial = cells[0].any { it < 0 }

    /** Média de cada célula em volta de (x, y), com o aro medindo [ws] pixels. -1 = fora da imagem. */
    private fun sample(f: Frame, x: Float, y: Float, ws: Float): Array<FloatArray> {
        val c = ws / N; val out = Array(3) { FloatArray(CW * CH) { -1f } }; val st = max(1, (c / 4).toInt())
        for (j in 0 until CH) { val y0 = y + (j - UP) * c; val y1 = y0 + c; if (y0 < -.2f * c || y1 > f.h + .2f * c) continue
            for (i in 0 until CW) { val x0 = x + (i - SIDE) * c; val x1 = x0 + c; if (x0 < -.2f * c || x1 > f.w + .2f * c) continue
                var a = 0; var b = 0; var d = 0; var n = 0; var yy = max(0, y0.toInt()); val ye = min(f.h, max(y1.toInt(), y0.toInt() + 1)); val xs = max(0, x0.toInt()); val xe = min(f.w, max(x1.toInt(), x0.toInt() + 1))
                while (yy < ye) { var xx = xs; val o = yy * f.w; while (xx < xe) { a += f.y[o + xx].toInt() and 255; b += f.u[o + xx].toInt() and 255; d += f.v[o + xx].toInt() and 255; n++; xx += st }; yy += st }
                if (n > 0) { val k = j * CW + i; out[0][k] = a.toFloat() / n; out[1][k] = UV * b / n; out[2][k] = UV * d / n } } }
        return out
    }

    /** Semelhança (1 = igual) da tabela marcada com o que está em (x, y). */
    fun score(f: Frame, x: Float, y: Float, scale: Float, flip: Boolean): Float {
        val s = sample(f, x, y, w * scale); return match(s, CW, CH, 0, 0, flip, .45f) }

    /** Se a tabela estava cortada ao ser marcada, aprende o resto quando ele aparece. */
    fun complete(f: Frame, x: Float, y: Float, scale: Float, flip: Boolean) {
        if (!partial || flip) return
        val s = sample(f, x, y, w * scale)
        for (k in 0 until CW * CH) if (cells[0][k] < 0 && s[0][k] >= 0) for (c in 0..2) cells[c][k] = s[c][k]
        partial = cells[0].any { it < 0 }
    }

    /** Correlação das três camadas juntas, com a miniatura começando na célula (ox, oy) da imagem [im]. */
    private fun match(im: Array<FloatArray>, iw: Int, ih: Int, ox: Int, oy: Int, flip: Boolean, cover: Float): Float {
        var cov = 0f; var va = 0f; var vb = 0f; var n = 0
        for (c in 0..2) { val t = cells[c]; val m = im[c]; var sa = 0f; var sb = 0f; var aa = 0f; var bb = 0f; var ab = 0f; n = 0
            for (j in max(0, -oy) until min(CH, ih - oy)) { val r = (oy + j) * iw + ox
                for (i in max(0, -ox) until min(CW, iw - ox)) { val p = t[j * CW + if (flip) CW - 1 - i else i]; val q = m[r + i]; if (p < 0 || q < 0) continue
                    n++; sa += p; sb += q; aa += p * p; bb += q * q; ab += p * q } }
            if (n < cover * CW * CH) return -1f
            cov += ab - sa * sb / n; va += aa - sa * sa / n; vb += bb - sb * sb / n
            // Só pelo brilho já dá para descartar quase tudo.
            if (c == 0 && cov < .35f * sqrt(max(1f, va * vb))) return 0f }
        return if (va < n * 12f || vb < n * 12f) 0f else cov / sqrt(va * vb)
    }

    /** Procura na imagem inteira, com a tabela [scale] vezes o tamanho marcado. */
    fun find(f: Frame, scale: Float, flip: Boolean): Place? {
        val k = N / (w * scale); val iw = (f.w * k).toInt(); val ih = (f.h * k).toInt(); if (iw < 4 || ih < 4) return null
        val im = Array(3) { FloatArray(iw * ih) }; val cnt = IntArray(iw * ih); val mapX = IntArray(f.w) { min(iw - 1, (it * k).toInt()) }; val st = max(1, (1 / k / 4).toInt())
        var yy = 0
        while (yy < f.h) { val r = min(ih - 1, (yy * k).toInt()) * iw; val o = yy * f.w; var xx = 0
            while (xx < f.w) { val q = r + mapX[xx]; im[0][q] += (f.y[o + xx].toInt() and 255).toFloat(); im[1][q] += (f.u[o + xx].toInt() and 255).toFloat(); im[2][q] += (f.v[o + xx].toInt() and 255).toFloat(); cnt[q]++; xx += st }; yy += st }
        for (q in cnt.indices) { val n = max(1, cnt[q]); im[0][q] /= n.toFloat(); im[1][q] *= UV / n; im[2][q] *= UV / n }
        var best = 0f; var bx = 0; var by = 0
        for (oy in -CH / 2..ih - CH / 2) for (ox in -CW / 2..iw - CW / 2) { val s = match(im, iw, ih, ox, oy, flip, .45f); if (s > best) { best = s; bx = ox; by = oy } }
        if (best < .68f) return null
        // Afina lugar e tamanho.
        var x = (bx + SIDE) / k; var y = (by + UP) / k; var z = scale; var s = score(f, x, y, z, flip); var step = .3f / k
        for (turn in 0 until 3) { for (round in 0 until 3) { var moved = false
                for ((dx, dy, dz) in NEAR) { val nx = x + dx * step; val ny = y + dy * step; val nz = z * (1 + dz * .05f / (turn + 1)); val v = score(f, nx, ny, nz, flip); if (v > s + .0005f) { x = nx; y = ny; z = nz; s = v; moved = true } }
                if (!moved) break }
            step /= 2 }
        return Place(x, y, z, s, flip)
    }

    private companion object {
        const val N = 4; const val UV = 2.5f
        const val SIDE = 9; const val UP = 11; const val CW = 2 * SIDE; const val CH = UP + 4
        val NEAR = listOf(Triple(1, 0, 0), Triple(-1, 0, 0), Triple(0, 1, 0), Triple(0, -1, 0), Triple(0, 0, 1), Triple(0, 0, -1))
    }
}
