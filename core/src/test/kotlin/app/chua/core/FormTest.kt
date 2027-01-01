package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FormTest {
    /** Jogador de lado, virado para a direita da imagem: [knee] e [elbow] são os ângulos das juntas, [arm] o ângulo do braço (90 = na horizontal, 180 = para cima). */
    private fun body(t: Long, knee: Double, elbow: Double, arm: Double, lean: Double = 0.0, lift: Double = 0.0, right: Boolean = true, guide: Double = 90.0): Stance {
        fun r(d: Double) = Math.toRadians(d)
        val k = 60.0
        val foot = 500.0 - lift; val half = r((180 - knee) / 2)
        val kn = 100 + k * sin(half) to foot - k * cos(half); val hip = kn.first - k * sin(half) to kn.second - k * cos(half)
        val sh = hip.first + 80 * sin(r(lean)) to hip.second - 80 * cos(r(lean))
        fun arm(e: Double): Pair<Pair<Double, Double>, Pair<Double, Double>> { val el = sh.first + 40 * sin(r(arm)) to sh.second + 40 * cos(r(arm)); val b = arm + (180 - e); return el to (el.first + 40 * sin(r(b)) to el.second + 40 * cos(r(b))) }
        val (e1, w1) = arm(elbow); val (e2, w2) = arm(guide)
        fun p(q: Pair<Double, Double>, d: Int = 0) = Pt((q.first + d).toFloat(), q.second.toFloat())
        val (se, sw, ge, gw) = if (right) listOf(14, 16, 13, 15) else listOf(13, 15, 14, 16)
        return Stance(t, mapOf(0 to Pt(sh.first.toFloat(), (sh.second - 25).toFloat()), 11 to p(sh, 3), 12 to p(sh), se to p(e1), sw to p(w1), ge to p(e2), gw to p(w2), 23 to p(hip, 3), 24 to p(hip), 25 to p(kn, 3), 26 to p(kn), 27 to p(100.0 to foot, 3), 28 to p(100.0 to foot)))
    }
    /** Arremesso completo: desce até [low], sobe e solta em t=1000 com o cotovelo em [ext]; a mão fica no alto por [hold] ms. */
    private fun shot(low: Double = 110.0, ext: Double = 172.0, lean: Double = 3.0, hold: Int = 500, right: Boolean = true): List<Stance> = (0..1900 step 50).map { t ->
        when {
            t <= 550 -> { val q = t / 550.0; body(t.toLong(), 172 - (172 - low) * q, 80.0, 60 + 30 * q, lean, right = right) }
            t <= 1000 -> { val q = (t - 550) / 450.0; body(t.toLong(), low + (174 - low) * q, 80 + (ext - 80) * q * q, 90 + 75 * q, lean, 25 * q, right, 90 + 15 * q) }
            t <= 1000 + hold -> body(t.toLong(), 172.0, ext, 165.0, lean, 10.0, right, 105.0)
            else -> body(t.toLong(), 172.0, 150.0, 30.0, lean, 0.0, right, 150.0)
        } }

    @Test fun achaAsTresFotos() { val f = FormReader.read(shot(), 1000)!!
        assertTrue(f.right); assertEquals(550f, f.at.getValue(Phase.SET).tMs.toFloat(), 60f); assertEquals(1000f, f.at.getValue(Phase.RELEASE).tMs.toFloat(), 60f); assertEquals(1330f, f.at.getValue(Phase.FINISH).tMs.toFloat(), 60f)
        assertEquals(110f, f.knee.getValue(Phase.SET), 6f); assertEquals(172f, f.elbow.getValue(Phase.RELEASE), 10f); assertEquals(3f, f["inclinacao"]!!.value, 1f); assertTrue("nota ${f.score}", f.score >= 90); assertTrue(f.checks.all { it.tip == null }) }
    @Test fun relogioDoMotorPodeErrar() { for (d in listOf(-200L, -100L, 100L, 250L)) { val f = FormReader.read(shot(), 1000 + d)!!; assertEquals("$d", 1000f, f.at.getValue(Phase.RELEASE).tMs.toFloat(), 60f) } }
    @Test fun costumeSoDesempata() { assertTrue(FormReader.read(shot(), 1000, habit = 45f)!!.right); assertFalse(FormReader.read(shot(right = false), 1000, habit = 5f)!!.right); assertTrue(FormReader.read(shot(), 1000)!!.lean > 0f) }
    @Test fun corpoDeCabecaParaBaixoNaoVale() { val l = shot(); val turned = Stance(l[2].tMs, l[2].p.mapValues { Pt(it.value.x, 1000f - it.value.y) }); val got = FormReader.sane(l.take(2) + turned + l.drop(3), 1000); assertEquals(l.size - 1, got.size); assertTrue(got.none { it === turned }) }
    /** Pés vistos de frente ou de lado, com o pé de 100 e cada um virado [l] e [r] graus; a câmera achata a profundidade em [flat]. */
    private fun feet(l: Double, r: Double, flat: Double = .25) = Stance(0, listOf(l to 29, r to 30).flatMap { (d, k) -> val x = if (k == 29) 300f else 200f; val a = Math.toRadians(d); listOf(k to Pt(x, 800f), k + 2 to Pt((x + 100 * Math.sin(a)).toFloat(), (800 + 100 * flat * Math.cos(a)).toFloat())) }.toMap())
    @Test fun pesParalelosEAbertos() { assertEquals(0f, FormReader.toes(feet(0.0, 0.0), 100f)!!, 3f); assertEquals(20f, FormReader.toes(feet(10.0, -10.0), 100f)!!, 3f); assertEquals(80f, FormReader.toes(feet(40.0, -40.0), 100f)!!, 3f); assertEquals(20f, FormReader.toes(feet(170.0, 190.0), 100f)!!, 3f)
        assertEquals("de lado", 0f, FormReader.toes(feet(88.0, 92.0), 100f)!!, 5f); assertEquals("um pé parece vir e o outro, ir", 0f, FormReader.toes(feet(-29.0, -151.0), 100f)!!, 3f); assertNull(FormReader.toes(Stance(0, mapOf(29 to Pt(0f, 0f))), 100f)); assertNull("um para cada lado não existe", FormReader.toes(feet(80.0, -80.0), 100f)) }
    @Test fun direcaoDosPesNosGuardados() { val l = (0..10).map { k -> Stance(k * 50L, feet(40.0, -40.0).p + mapOf(11 to Pt(280f, 300f), 12 to Pt(220f, 300f), 23 to Pt(270f, 500f), 24 to Pt(230f, 500f))) }
        val c = FormReader.feet(l, 500)!!; assertTrue("${c.value}", c.value in 70f..90f); assertNotNull(c.tip); assertNull(FormReader.feet(l, 5000)); assertNull(FormReader.feet(emptyList(), 0)) }
    @Test fun passadaNaoContaComoBase() { // Pés longe um do outro na preparação e juntos na hora de subir: vale a base da subida.
        fun wide(k: Float) = shot().map { s -> val m = s.p.toMutableMap(); val c = (m.getValue(23).x + m.getValue(24).x) / 2; for ((top, to) in listOf(11 to c + 45, 12 to c - 45)) { val d = to - m.getValue(top).x; for (j in listOf(top, top + 2, top + 4)) m[j]?.let { m[j] = Pt(it.x + d, it.y) } }; val w = 45 * if (s.tMs <= 550) 2.5f else k; m[27] = Pt(c + w, m.getValue(27).y); m[28] = Pt(c - w, m.getValue(28).y); Stance(s.tMs, m) }
        assertEquals(1f, FormReader.read(wide(1f), 1000)!!["base"]!!.value, .1f); assertEquals(.5f, FormReader.read(wide(.5f), 1000)!!["base"]!!.value, .1f) }
    @Test fun ladoTrocadoNumQuadroVoltaAoLugar() { val l = shot().map { s -> Stance(s.tMs, s.p.mapValues { (k, v) -> if (k % 2 == 0) Pt(v.x - 25f, v.y) else v }) }
        val bad = l.mapIndexed { i, s -> if (i % 7 != 3) s else Stance(s.tMs, s.p.entries.associate { (k, v) -> (if (k < 11) k else if (k % 2 == 1) k + 1 else k - 1) to v }) }
        FormReader.sides(bad).zip(l).forEach { (a, b) -> for (k in listOf(14, 16, 26, 28)) assertEquals("${a.tMs} $k", b[k]!!.x, a[k]!!.x, .01f) } }
    @Test fun juntaQuePulaNaoContaESubidaRapidaNaoAtrasa() { val l = shot(); val i = l.size / 2; val m = l[i].p.toMutableMap(); val o = m.getValue(26); m[26] = Pt(o.x + 80f, o.y - 60f); val bad = l.toMutableList(); bad[i] = Stance(l[i].tMs, m)
        assertTrue(FormReader.calm(bad)[i][26]!!.to(o) < 12f); /* depois de 1500 o braço do exemplo cai de uma vez, o que ninguém faz */ FormReader.calm(l).zip(l).filter { it.first.tMs <= 1400 }.forEach { (a, b) -> assertTrue("${a.tMs}", a[16]!!.to(b[16]!!) < 14f) } }
    @Test fun corpoVivoSoQuandoParece() { val p = shot()[5].p; assertTrue(FormReader.whole(p)); assertFalse(FormReader.whole(p + (26 to Pt(900f, 20f)))); assertFalse(FormReader.whole(p - 23 - 24)) }
    /** O mesmo jogador visto de costas: ombros e quadris abertos na imagem e as pernas dobrando para a frente, onde a câmera não vê o ângulo. */
    private fun behind(low: Double, high: Boolean = true) = (0..1900 step 50).map { t ->
        val q = t / 550.0
        val knee = if (t <= 550) 172 - (172 - low) * q else if (t <= 1000) low + (172 - low) * (t - 550) / 450.0 else 172.0; val leg = 120 * sin(Math.toRadians(knee / 2)); val hip = 500 - leg; val sh = hip - 80
        val up = if (t <= 550) -.6 else if (t <= 1000) -.6 + 1.4 * (t - 550) / 450.0 else .8; val guide = if (t <= 1100) up else -.7
        fun arm(x: Double, u: Double, o: Int) = listOf(x + o * 8 to sh - 80 * u / 2, x + o * 4 to sh - 80 * u)
        val a = arm(125.0, up, 1); val b = arm(75.0, guide, -1); val (rr, ll) = if (high) a to b else arm(125.0, guide, 1) to arm(75.0, up, -1)
        fun p(v: Pair<Double, Double>) = Pt(v.first.toFloat(), v.second.toFloat())
        Stance(t.toLong(), mapOf(0 to p(100.0 to sh - 25), 11 to p(75.0 to sh), 12 to p(125.0 to sh), 13 to p(ll[0]), 14 to p(rr[0]), 15 to p(ll[1]), 16 to p(rr[1]), 23 to p(85.0 to hip), 24 to p(115.0 to hip), 25 to p(83.0 to 500 - leg / 2), 26 to p(117.0 to 500 - leg / 2), 27 to p(82.0 to 500.0), 28 to p(118.0 to 500.0))) }
    @Test fun deCostasOJoelhoSaiDaAlturaDoQuadril() { for (k in listOf(105.0, 125.0, 150.0)) { val f = FormReader.read(behind(k), 1000)!!; assertEquals("$k", k.toFloat(), f.knee[Phase.SET]!!, 9f); assertTrue(f.checks.none { it.id == "cotovelo_base" }) } }
    @Test fun oBracoDoArremessoEOQueFicaNoAlto() { assertTrue(FormReader.read(behind(110.0), 1000)!!.right); assertFalse(FormReader.read(behind(110.0, high = false), 1000)!!.right) }
    @Test fun saidaMarcadaCedoAindaAchaOArremesso() { val f = FormReader.read(shot(hold = 800), 300)!!; assertEquals(1000f, f.at.getValue(Phase.RELEASE).tMs.toFloat(), 110f) }
    @Test fun canhoto() { assertFalse(FormReader.read(shot(right = false), 1000)!!.right) }
    @Test fun apontaCadaDefeito() {
        fun bad(l: List<Stance>) = FormReader.read(l, 1000)!!.checks.filter { it.tip != null }.map { it.id }
        assertTrue("joelho" in bad(shot(low = 160.0))); assertTrue("cotovelo" in bad(shot(ext = 135.0))); assertTrue("inclinacao" in bad(shot(lean = 18.0))); assertTrue("segura" in bad(shot(hold = 100)))
        FormReader.read(shot(low = 160.0, ext = 135.0, lean = 18.0, hold = 100), 1000)!!.let { f -> assertTrue("${f.score} " + f.at.entries.joinToString { "${it.key} ${it.value.tMs}" } + f.checks.joinToString { "${it.id} ${it.text} ${it.points}" }, f.score < 55 /* abaixo disto a nota fica laranja */) } }
    @Test fun semArremessoNaoInventa() { assertNull(FormReader.read((0..1900 step 50).map { body(it.toLong(), 172.0, 90.0, 40.0) }, 1000)); assertNull(FormReader.read(emptyList(), 1000)); assertNull(FormReader.read(shot().take(4), 1000)) }
    @Test fun juntasFaltandoNaoQuebram() { for (gone in listOf(setOf(26, 28), setOf(25, 26), setOf(27, 28), setOf(0), setOf(11), setOf(23, 24), setOf(16), setOf(14, 13))) FormReader.read(shot().map { s -> Stance(s.tMs, s.p - gone) }, 1000) }
    @Test fun tremorNaoMudaMuito() { val r = java.util.Random(5); val f = FormReader.read(shot().map { s -> Stance(s.tMs, s.p.mapValues { Pt(it.value.x + (r.nextGaussian() * 2).toFloat(), it.value.y + (r.nextGaussian() * 2).toFloat()) }) }, 1000)!!
        assertEquals(110f, f.knee.getValue(Phase.SET), 14f); assertTrue("nota ${f.score}", f.score >= 75) }
    @Test fun corteECorpoImpossivelNaoEntram() {
        // Antes da subida, outra cena com o jogador em outro lugar; no meio, uma leitura absurda.
        val l = shot().map { s -> if (s.tMs < 400) Stance(s.tMs, s.p.mapValues { Pt(it.value.x + 400, it.value.y - 30) }) else if (s.tMs == 700L) Stance(s.tMs, s.p.mapValues { Pt(it.value.x, if (it.key >= 25) 380f else it.value.y) }) else s }
        val f = FormReader.read(l, 1000)!!; assertEquals(110f, f.knee.getValue(Phase.SET), 6f); assertTrue(f.at.getValue(Phase.SET).tMs in 450..650) }
    @Test fun idealEQuantoFaltou() {
        fun c(v: Float, u: String, a: Float, b: Float) = Check("", "", v, u, a, b, 1f, 1, null)
        assertEquals("16° a mais", c(156f, "°", 95f, 140f).gapText); assertEquals("12° a menos", c(83f, "°", 95f, 140f).gapText); assertEquals("No ideal", c(140.4f, "°", 95f, 140f).gapText); assertEquals("95° a 140°", c(1f, "°", 95f, 140f).ideal)
        assertEquals("até 10°", c(3f, "°", 0f, 10f).ideal); assertEquals("0,35 s ou mais", c(.2f, "s", .35f, 9f).ideal); assertEquals("0,15 s a menos", c(.2f, "s", .35f, 9f).gapText) }
    @Test fun momentosEmOrdemESemRepetir() {
        val t = (-1200..800 step 50).toList(); val m = FormReader.moments(t, t.map { true }, -500, 330)
        assertEquals(listOf("Início", "Preparação", "Subida", "Armação", "Soltura", "Bola no ar", "Finalização", "Queda"), m.map { it.title }); assertEquals(m.size, m.map { it.frame }.toSet().size); assertEquals(0, t[m.first { it.phase == Phase.RELEASE }.frame])
        // Poucos quadros ou corpo não lido: mostra menos, sem inventar.
        assertEquals(listOf("Preparação", "Soltura", "Finalização"), FormReader.moments(listOf(-500, 0, 330), listOf(true, true, true), -500, 330).map { it.title })
        assertEquals(emptyList<Moment>(), FormReader.moments(t, t.map { false }, -500, 330)) }
    @Test fun regularidade() { fun s(a: Float) = listOf("joelho" to a, "cotovelo" to 170f)
        assertNull(FormReader.steady(listOf(s(1f), s(2f)))); assertEquals(100, FormReader.steady(listOf(s(110f), s(110f), s(110f)))); assertTrue(FormReader.steady(listOf(s(90f), s(120f), s(150f)))!! < 60) }

    @Test fun movimentosOpostosNaoSaoIguais() { fun k(id: String, v: Float, pts: Float) = Check(id, id, v, "°", 95f, 140f, pts, 25, null)
        // 84° e 149°: notas quase iguais, erros contrários.
        assertEquals("joelho", FormReader.apart(listOf(k("joelho", 84f, .63f)), listOf(k("joelho", 149f, .7f)))!!.first.id)
        assertNull(FormReader.apart(listOf(k("joelho", 100f, 1f)), listOf(k("joelho", 120f, 1f)))) }

    @Test fun passoNaoEhBase() { val p = mapOf(25 to Pt(40f, 100f), 26 to Pt(60f, 100f), 27 to Pt(40f, 150f), 28 to Pt(60f, 145f)); assertTrue(FormReader.planted(p)); assertFalse(FormReader.planted(p + (28 to Pt(70f, 115f)))) }

    @Test fun bracoEncolhidoNaoEhMostrado() { val p = mapOf(12 to Pt(50f, 50f), 14 to Pt(55f, 20f), 16 to Pt(55f, -10f), 24 to Pt(50f, 110f)); assertTrue(FormReader.reaches(p, true)); assertFalse(FormReader.reaches(p + mapOf(14 to Pt(58f, 52f), 16 to Pt(44f, 45f)), true)) }

    /** De costas com a bola na frente do corpo, o modelo desenha o braço sobre as costas: não é mostrado nem medido. */
    @Test fun bracoEscondidoNaoEhDesenhado() { val p = mapOf(11 to Pt(100f, 100f), 12 to Pt(160f, 100f), 14 to Pt(150f, 150f), 16 to Pt(120f, 170f), 13 to Pt(85f, 150f), 15 to Pt(80f, 190f), 23 to Pt(110f, 210f), 24 to Pt(150f, 210f))
        val v = FormReader.visible(p); assertTrue(14 !in v && 16 !in v); assertTrue(13 in v && 15 in v); assertFalse(FormReader.shows(p, true))
        // De frente, a mão na frente do corpo aparece.
        val front = p + mapOf(11 to Pt(160f, 100f), 12 to Pt(100f, 100f)); assertEquals(front, FormReader.visible(front)) }
    /** Depois de vários arremessos com a direita, uma leitura ruim não troca o braço; com poucos, ainda pode. */
    @Test fun costumeFicaMaisForte() { assertTrue(FormReader.habit(listOf(7f, 31f, 45f, 4f)) > 57f); assertTrue(FormReader.habit(listOf(60f)) < 57f); assertEquals(0f, FormReader.habit(emptyList()), 0f) }
    /** Uma passada larga, com os dois pés no chão, também não é base. */
    @Test fun passadaLargaNaoEhBase() { fun legs(gap: Float) = mapOf(25 to Pt(100f, 100f), 27 to Pt(100f, 150f), 26 to Pt(100f + gap, 100f), 28 to Pt(100f + gap, 150f))
        assertTrue(FormReader.planted(legs(25f))); assertTrue(FormReader.planted(legs(50f))); assertFalse(FormReader.planted(legs(72f))) }
    /** De costas ([front] falso) ou de frente para a câmera, com os pés virados na imagem. */
    private fun based(l: Double, r: Double, front: Boolean) = (0..10).map { k -> val s = if (front) 1 else -1; val up = if (front) 1 else -1
        val feet = listOf(Triple(l, 29, 50f * s), Triple(r, 30, -50f * s)).flatMap { (d, h, x) -> val a = Math.toRadians(d); listOf(h to Pt(250f + x, 800f), h + 2 to Pt((250 + x + 100 * Math.sin(a)).toFloat(), (800 + up * 25 * Math.cos(a)).toFloat())) }
        Stance(k * 50L, mapOf(11 to Pt(250f + 50 * s, 300f), 12 to Pt(250f - 50 * s, 300f), 23 to Pt(250f + 20 * s, 500f), 24 to Pt(250f - 20 * s, 500f)) + feet) }
    @Test fun paraOndeOsPesApontam() { fun a(l: Double, r: Double, front: Boolean, b: Float?) = FormReader.aims(based(l, r, front), 500, b)
        a(0.0, 0.0, false, 0f)!!.let { assertEquals(0f, it.left, 2f); assertEquals(Aims.Way.STRAIGHT, it.way) }
        a(-30.0, -30.0, false, 0f)!!.let { assertEquals("de costas, a esquerda da imagem é a dele", -30f, it.left, 3f); assertEquals(Aims.Way.SAME, it.way) }
        a(30.0, 30.0, false, 30f)!!.let { assertEquals("cesta à direita: os pés estão retos para ela", 0f, it.right, 3f) }
        a(30.0, 30.0, true, 180f)!!.let { assertEquals("de frente, a direita da imagem é a esquerda dele", -30f, it.left, 3f) }
        assertEquals(Aims.Way.APART, a(-25.0, 25.0, false, 0f)!!.way); assertEquals(Aims.Way.FAR, a(-70.0, -70.0, false, 0f)!!.way); a(-30.0, -10.0, false, 0f)!!.spread(8f).let { assertEquals(8f, it.right - it.left, .1f); assertEquals(-20f, it.mean, 3f) }
        assertNull("cesta de lado", a(0.0, 0.0, false, 90f)); assertNull("sem a cesta", a(0.0, 0.0, false, null)); assertEquals(30, Aims.round(-28f)) }
    /** A câmera que sobe durante o arremesso desloca o corpo inteiro e não pode virar salto. */
    @Test fun cameraQueSeMexeNaoViraSalto() { val l = shot(); val moved = l.map { s -> val up = ((s.tMs - 700) / 400f).coerceIn(0f, 1f) * 90; Stance(s.tMs, s.p.mapValues { Pt(it.value.x, it.value.y - up) }) }
        assertNotNull(FormReader.read(l, 1000)!!["impulso"]); assertNull(FormReader.read(moved, 1000)?.get("impulso")?.text) }
    @Test fun saltoTemOInstanteMaisAlto() { val f = FormReader.read(shot(), 1000)!!; assertTrue("${f["impulso"]?.text}", f["impulso"]!!.value > 3f); assertTrue("${f.peak}", f.peak!! in 750L..1350L) }
    /** De costas e com salto: o braço só parece esticar de todo depois da queda. A soltura continua sendo no alto. */
    @Test fun solturaNuncaEhNaQueda() { val l = (0..2000 step 40).map { t -> // quadril: em pé, agacha até 600, sobe até o alto em 1100 e cai até 1450
            val hip = if (t <= 600) 300 + 25 * t / 600f else if (t <= 1100) 325 - 85 * (t - 600) / 500f else if (t <= 1450) 240 + 65 * (t - 1100) / 350f else 300f; val foot = 400 - maxOf(0f, 290 - hip)
            val up = if (t < 700) -.6f else if (t < 950) -.6f + 1.1f * (t - 700) / 250f else if (t < 1450) .5f else .85f; val sh = hip - 80
            val bend = if (t < 950) 14f else if (t < 1450) 5f else 1f // o quanto o cotovelo sai da linha entre o ombro e a mão
            fun arm(x: Float, k: Int) = Pt(x + k * bend, sh - up * 40) to Pt(x, sh - up * 80)
            val (el, wl) = arm(80f, -1); val (er, wr) = arm(120f, 1)
            Stance(t.toLong(), mapOf(0 to Pt(100f, sh - 25), 11 to Pt(80f, sh), 12 to Pt(120f, sh), 13 to el, 14 to er, 15 to wl, 16 to wr, 23 to Pt(88f, hip), 24 to Pt(112f, hip), 25 to Pt(86f, (hip + foot) / 2), 26 to Pt(114f, (hip + foot) / 2), 27 to Pt(80f, foot), 28 to Pt(120f, foot))) }
        val f = FormReader.read(l, 1100)!!; assertTrue("soltura ${f.at[Phase.RELEASE]?.tMs}", f.at.getValue(Phase.RELEASE).tMs in 860L..1180L); assertTrue("preparação ${f.at[Phase.SET]?.tMs}", f.at.getValue(Phase.SET).tMs in 440L..760L)
        // Uma perna levantada não aumenta o salto.
        val kick = l.map { s -> if (s.tMs < 1000) s else Stance(s.tMs, s.p + (27 to Pt(s.p[27]!!.x, s.p[27]!!.y - 40))) }; assertEquals(f["impulso"]!!.value, FormReader.read(kick, 1100)!!["impulso"]!!.value, 3f) }
    /** Um rápido e um lento: começam, soltam e terminam juntos. */
    @Test fun doisNoMesmoCompasso() { val a = Track(-1300, 1200, mapOf(Phase.SET to -500, Phase.RELEASE to 0, Phase.FINISH to 300)); val b = Track(-900, 1000, mapOf(Phase.SET to -700, Phase.RELEASE to 0, Phase.FINISH to 360)); val t = Together(listOf(a, b))
        assertEquals(-600, t.marks[Phase.SET]); for ((i, k) in listOf(a, b).withIndex()) { for (p in Phase.entries) assertEquals(k.marks.getValue(p).toFloat(), t.own(i, t.marks.getValue(p).toFloat()), 1f); assertTrue(t.own(i, t.from.toFloat()) >= k.first - 1); assertTrue(t.own(i, t.to.toFloat()) <= k.last + 1) }
        assertEquals("o mais curto começa no seu primeiro quadro", -900f, t.own(1, t.from.toFloat()), 1f); assertEquals(1000f, t.own(1, t.to.toFloat()), 1f)
        var last = -9999f; for (x in t.from..t.to step 10) { val v = t.own(0, x.toFloat()); assertTrue(v >= last); last = v }
        val c = Together(listOf(Track(-500, 400, emptyMap()), Track(-300, 600, emptyMap()))); assertEquals(-300, c.from); assertEquals(400, c.to); assertEquals(5f, c.own(0, 5f), 0f) }
}
