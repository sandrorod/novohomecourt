package app.chua

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.pow

/**
 * O visual do boneco de cada jogador: cores da pele, do cabelo, da camisa (com calção), dos detalhes e do tênis, e o número.
 * Os quadros vêm renderizados com as cores de fábrica e uma máscara (ferramentas/boneco) que diz, pixel a pixel, de que
 * material ele é e quanta luz recebe; aqui as cores são trocadas mantendo a luz e o número é colado na camisa.
 */
data class Look(val skin: Int = SKINS[1], val hair: Int = HAIRS[1], val shirt: Int = SHIRTS[0], val trim: Int = TRIMS[0], val shoe: Int = SHOES[0], val number: Int = 9) {
    /** O uniforme: camisa, detalhes e tênis. */
    val kit: String get() = listOf(shirt, trim, shoe).joinToString(",") { "%06x".format(it and 0xFFFFFF) }
    /** O mesmo atleta com o uniforme do time; pele, cabelo e número não mudam. */
    fun wear(kit: String?): Look = kit(kit)?.let { (a, b, c) -> copy(shirt = a, trim = b, shoe = c) } ?: this
    fun code() = listOf(skin, hair, shirt, trim, shoe).joinToString(",") { "%06x".format(it and 0xFFFFFF) } + ",$number"

    companion object {
        // A primeira de cada lista (pele: a segunda) é a de fábrica, a dos quadros.
        val SKINS = intArrayOf(0xFFE0B6, 0xF2BE96, 0xD9996B, 0xB5754A, 0x8A5434, 0x5E3622)
        val HAIRS = intArrayOf(0x1C1410, 0x4A2618, 0x8A5A2E, 0xD9B26A, 0xA8411F, 0xBDB7B0)
        val SHIRTS = intArrayOf(0x1E1F26, 0xF0F0EC, 0x1F4FD1, 0xC8202E, 0x1E8C4A, 0x6B2FB8, 0xF2B518, 0x0E7C86)
        val TRIMS = intArrayOf(0xFF6A16, 0xF0F0EC, 0x1E1F26, 0xF2B518, 0x2BB3F0, 0xC8202E, 0x84D930, 0xE84CA0)
        val SHOES = intArrayOf(0x1E1F26, 0xF0F0EC, 0xC8202E, 0x1F4FD1, 0xF2B518, 0x84D930)
        /** Lê "camisa,detalhe,tênis"; nulo se não for um uniforme. */
        fun kit(code: String?): List<Int>? = code?.split(",")?.map { it.trim().toIntOrNull(16) ?: return null }?.takeIf { l -> l.size == 3 && l.all { it in 0..0xFFFFFF } }
        fun of(code: String?): Look = runCatching {
            val p = code!!.split(","); fun c(i: Int) = p[i].toInt(16)
            Look(c(0), c(1), c(2), c(3), c(4), p[5].toInt().coerceIn(0, 99))
        }.getOrDefault(Look())

        private val LIN = FloatArray(256) { (it / 255f).let { c -> if (c <= .04045f) c / 12.92f else ((c + .055f) / 1.055f).pow(2.4f) } }
        private val SRGB = IntArray(4097) { (it / 4096f).let { c -> ((if (c <= .0031308f) c * 12.92f else 1.055f * c.pow(1 / 2.4f) - .055f) * 255 + .5f).toInt().coerceIn(0, 255) } }
        private fun lin(c: Int) = floatArrayOf(LIN[c shr 16 and 255], LIN[c shr 8 and 255], LIN[c and 255])
        private fun out(v: Float) = SRGB[(v.coerceIn(0f, 1f) * 4096).toInt()]
        private fun lum(r: Float, g: Float, b: Float) = .2126f * r + .7152f * g + .0722f * b
        // Cores de fábrica, por material da máscara: 1 pele, 2 cabelo, 3 mecha clara, 4 camisa e calção, 5 detalhes,
        // 6 branco da roupa, 7 tênis, 8 detalhe do tênis, 9 branco do tênis, 12 lugar do número (camisa).
        // Só para vestir o técnico (no jogador valem como pele e número): 13 pele do braço, 14 pele da canela, 16 pele do decote,
        // 17 decote onde fica a gravata, 18 número das costas.
        private val OLD = arrayOfNulls<FloatArray>(20).also { o ->
            o[1] = lin(0xF2BE96); o[2] = lin(0x4A2618); o[3] = lin(0x623622); o[4] = lin(0x1E1F26); o[5] = lin(0xFF6A16); o[6] = lin(0xF0F0EC); o[7] = lin(0x1E1F26); o[8] = lin(0xFF6A16); o[9] = o[6]; o[12] = o[4]
            o[13] = o[1]; o[14] = o[1]; o[16] = o[1]; o[17] = o[1]; o[18] = o[4] }
        /** No jogador, os materiais do terno voltam a ser pele e número. */
        private val PLAYER = IntArray(20) { it }.also { a -> a[13] = 1; a[14] = 1; a[16] = 1; a[17] = 1; a[18] = 12 }
        /** Terno cinza, camisa branca, gravata grafite e sapato preto. */
        private val SUIT = arrayOfNulls<FloatArray>(20).also { o -> val gray = lin(0x7A7D84); val lapel = lin(0x5C5F66); val shoe = lin(0x16161A)
            o[4] = gray; o[12] = gray; o[18] = gray; o[13] = gray; o[14] = gray; o[6] = gray; o[5] = lapel; o[16] = lin(0xF6F6F4); o[17] = lin(0x4A4C52); o[7] = shoe; o[8] = shoe; o[9] = lin(0x0A0A0C) }
        private val numbers = HashMap<String, Pair<IntArray, Int>>()

        /** Adesivo do número: branco com contorno da cor dos detalhes, como o 9 de fábrica. */
        private fun sticker(n: Int, trim: Int): Pair<IntArray, Int> = synchronized(numbers) { numbers.getOrPut("$n/$trim") {
            val s = 192; val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val cv = Canvas(b); val t = "$n"
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-black", Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = s * .86f }
            val w = p.measureText(t); if (w > s * .9f) p.textSize *= s * .9f / w
            val y = s * .52f - (p.descent() + p.ascent()) / 2
            p.style = Paint.Style.STROKE; p.strokeWidth = s * .06f; p.strokeJoin = Paint.Join.ROUND; p.color = 0xFF000000.toInt() or trim; cv.drawText(t, s / 2f, y, p)
            p.style = Paint.Style.FILL; p.color = 0xFFF0F0EC.toInt(); cv.drawText(t, s / 2f, y, p)
            IntArray(s * s).also { b.getPixels(it, 0, s, 0, 0, s, s); b.recycle() } to s } }

        /** Pinta [frame] (mutável) com [look] segundo [mask], que pode ter o dobro do tamanho (quadro decodificado menor). */
        fun dress(frame: Bitmap, mask: Bitmap, look: Look, coach: Boolean = false) {
            val w = frame.width; val h = frame.height; val k = mask.width / w; if (k < 1 || mask.height / h != k) return
            val px = IntArray(w * h); frame.getPixels(px, 0, w, 0, 0, w, h); val mk = IntArray(mask.width * mask.height); mask.getPixels(mk, 0, mask.width, 0, 0, mask.width, mask.height)
            val hair = lin(look.hair); val now = arrayOfNulls<FloatArray>(20).also { o ->
                o[1] = lin(look.skin); o[2] = hair; o[3] = FloatArray(3) { (hair[it] * 1.45f + .012f).coerceAtMost(1f) }; o[4] = lin(look.shirt); o[5] = lin(look.trim)
                o[7] = lin(look.shoe); o[8] = lin(look.trim); o[12] = o[4]
                if (coach) for (i in SUIT.indices) SUIT[i]?.let { o[i] = it } }
            val (num, ns) = sticker(look.number, look.trim)
            // Contas que não mudam de um ponto para outro, feitas uma vez só: o laço passa por todos os pontos de cada quadro.
            val was = FloatArray(20) { i -> OLD.getOrNull(i)?.let { lum(it[0], it[1], it[2]) } ?: 1f }; val keep = FloatArray(20) { i -> now[i]?.let { (lum(it[0], it[1], it[2]) / was[i]).coerceAtMost(1f) } ?: 1f }; val end = mk.size
            for (y in 0 until h) for (x in 0 until w) {
                val m = mk[y * k * mask.width + x * k]; val raw = m shr 16 and 255; val mat = if (coach || raw >= 20) raw else PLAYER[raw]
                val new = now.getOrNull(mat) ?: continue; val old = OLD[mat] ?: continue; val dark = mat == 4 || mat == 7 || mat == 12 || mat == 18; val tag = !coach && (mat == 12)
                val i = y * w + x; val c = px[i]; if (c ushr 24 == 0) continue
                var r = LIN[c shr 16 and 255]; var g = LIN[c shr 8 and 255]; var b = LIN[c and 255]
                // Luz: nas cores escuras vem da máscara; nas claras, sai da própria imagem.
                val shade = if (dark) (m shr 8 and 255) / 255f * 2f else (lum(r, g, b) / was[mat]).coerceIn(0f, 2.2f)
                // Encostado no lugar do número é camisa inteira: sem isto fica um risco em volta dele nas camisas claras.
                val at = y * k * mask.width + x * k; val row = k * mask.width
                fun num(j: Int) = (mk[j] shr 16 and 255).let { it == 12 || it == 18 }
                val seam = mat == 4 && (m and 255) < 255 && (at >= k && num(at - k) || at + k < end && num(at + k) || at >= row && num(at - row) || at + row < end && num(at + row))
                val wt = if (mat == 12 || mat == 18 || seam) 1f else (m and 255) / 255f
                // O que sobra da cor de fábrica encolhe junto quando a cor nova é mais escura: senão o ruído da imagem vira mancha.
                val q = if (dark) 1f else 1f - wt * (1f - keep[mat])
                // Terno: cores neutras, troca inteira guardando só a luz (sobras do laranja viravam um risco esverdeado nas bordas).
                if (coach && SUIT[mat] != null) { r = new[0] * shade; g = new[1] * shade; b = new[2] * shade }
                else { r = new[0] * shade * wt + (r - old[0] * shade * wt) * q; g = new[1] * shade * wt + (g - old[1] * shade * wt) * q; b = new[2] * shade * wt + (b - old[2] * shade * wt) * q }
                if (tag) {
                    val u = (m and 255) / 255f; val v = (m ushr 24) / 255f; val s = num[(v * (ns - 1)).toInt() * ns + (u * (ns - 1)).toInt()]; val a = (s ushr 24) / 255f
                    if (a > 0f) { r += (LIN[s shr 16 and 255] * shade - r) * a; g += (LIN[s shr 8 and 255] * shade - g) * a; b += (LIN[s and 255] * shade - b) * a }
                }
                px[i] = (c and 0xFF000000.toInt()) or (out(r) shl 16) or (out(g) shl 8) or out(b)
            }
            frame.setPixels(px, 0, w, 0, 0, w, h)
        }
    }
}
