package app.chua.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Quadra de mentira: câmera e jogador em lugares conhecidos, o mapa tem de acertar perto e nunca ficar sem marca. */
class PlacerTest {
    private val w = 720; private val h = 1280; private val f = .8f * h
    /** Câmera em [c] (metros, a partir do aro), apontada para o aro; jogador de 1,8 m em [p]. */
    private fun feet(c: Pt, high: Float, p: Pt, body: Boolean = true): Feet {
        val d = hypot(c.x, c.y); val ux = -c.x / d; val uy = -c.y / d // direção do aro
        fun x(q: Pt): Pair<Float, Float> { val a = q.x - c.x; val b = q.y - c.y; return (a * uy - b * ux) to (a * ux + b * uy) }
        val (side, deep) = x(p); val cy = h / 2f - f * (3.05f - high) / d
        return Feet(w / 2f + f * side / deep, if (body) h / 2f + f * high / deep else 0f, Hoop(w / 2f, cy, f * .457f / d), 0, if (body) f * 1.8f / deep else 0f, null)
    }
    private fun check(c: Pt, behind: Boolean, spots: List<Pt>, slack: Float) { for (p in spots) {
        val q = Placer(false).where(feet(c, 1.3f, p), w, h, 1f, null, behind); println("câmera ${c.x},${c.y} real ${p.x},${p.y} mapa $q")
        assertTrue("$p virou $q", q != null && hypot(q.x - p.x, q.y - p.y) < slack) } }
    @Test fun atras() = check(Pt(0f, 10f), true, listOf(Pt(0f, 4.6f), Pt(1.5f, 5f), Pt(-1.5f, 3f), Pt(0f, 6.8f)), .8f)
    @Test fun ladoDireito() = check(Pt(9f, 3.5f), false, listOf(Pt(0f, 4.6f), Pt(2f, 5f), Pt(1f, 3f)), 1.2f)
    @Test fun ladoEsquerdo() = check(Pt(-9f, 3.5f), false, listOf(Pt(0f, 4.6f), Pt(-2f, 5f), Pt(-1f, 3f)), 1.2f)
    @Test fun semPe() { for (b in listOf(true, false)) assertTrue(Placer(false).where(feet(Pt(0f, 10f), 1.3f, Pt(1f, 5f), false), w, h, 1f, null, b) != null) }
    /** A direção da cesta para quem arremessa, a partir da linha da câmera até ele. */
    @Test fun direcaoDaCesta() { fun a(c: Pt, p: Pt) = Placer(false).aim(feet(c, 1.3f, p), w, h, 1f)!!
        assertTrue(kotlin.math.abs(a(Pt(0f, 10f), Pt(0f, 4.6f))) < 4f)
        for (p in listOf(Pt(1.5f, 5f), Pt(-1.5f, 4f), Pt(2f, 4.5f))) { val c = Pt(0f, 10f); val ray = Math.toDegrees(kotlin.math.atan2((p.x - c.x).toDouble(), (c.y - p.y).toDouble())); val goal = Math.toDegrees(kotlin.math.atan2(-p.x.toDouble(), p.y.toDouble()))
            val real = -(goal - ray) /* no mapa o x cresce para a esquerda da imagem */; val got = a(c, p); println("$p direção real $real medida $got"); assertTrue("$p $real $got", kotlin.math.abs(got - real) < 12f) } }
}
