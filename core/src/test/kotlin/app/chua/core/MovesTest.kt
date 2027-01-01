package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** Os movimentos do boneco num corpo de gente (ferramentas/boneco/juntas.py), filmados por uma câmera de mentira. */
internal object Film {
    class Clip(val name: String, val yaw: Float, val frames: List<FloatArray>, val ball: List<FloatArray?>) { val lap get() = frames.size * 1000L / 24 }
    val IDS = intArrayOf(0, 7, 8, 11, 12, 13, 14, 15, 16, 19, 20, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32)
    val clips: Map<String, Clip> by lazy { val l = Film::class.java.getResource("/movimentos.txt")!!.readText().trim().split("\n"); val o = LinkedHashMap<String, Clip>(); var i = 0
        while (i < l.size) { val h = l[i].split(" "); val n = h[3].toInt(); val rows = l.subList(i + 1, i + 1 + n).map { it.split(" ") }
            o[h[1]] = Clip(h[1], h[4].toFloat(), rows.map { r -> FloatArray(IDS.size * 3) { r[it].toFloat() / 1000 } }, rows.map { r -> if (r.last() == "-") null else FloatArray(3) { k -> r[r.size - 3 + k].toFloat() / 1000 } }); i += n + 1 }; o }
    /** Quem filma: [turn] = 0 de frente, 1 no giro do boneco; [far] = distância em metros; [cut] = tornozelos fora da imagem. */
    class Actor(val c: Clip, val speed: Float = 1f, val turn: Float = 0f, val noise: Float = .003f, val far: Float = 3f, val cut: Boolean = false, seed: Int = 7) { private val r = Random(seed)
        private fun g(): Float { var s = 0f; repeat(4) { s += r.nextFloat() - .5f }; return s * .87f * 2 }
        private fun see(x: Float, y: Float, z: Float, shake: Boolean): Pt { val a = if (turn < 0) turn else -c.yaw * (1 - turn); val x1 = x * cos(a) + z * sin(a); val z1 = -x * sin(a) + z * cos(a); val d = far - z1; val f = .78f
            // Espelhado: a esquerda da pessoa fica à esquerda da tela.
            return Pt(.5f - x1 / d * f + (if (shake) g() * noise else 0f), .5f - (y - 1f) / d * f + (if (shake) g() * noise else 0f)) }
        private fun at(t: Long): Pair<Int, Float> { val q = t / 1000f * 24 * speed; val i = floor(q).toInt(); return i to q - i }
        fun pose(t: Long): Pose { val (i, u) = at(t); val a = c.frames[i % c.frames.size]; val b = c.frames[(i + 1) % c.frames.size]; fun m(k: Int) = a[k] + (b[k] - a[k]) * u
            return Pose(IDS.withIndex().filter { !cut || it.value < 27 }.associate { (n, id) -> id to see(m(n * 3), m(n * 3 + 1), m(n * 3 + 2), true) }) }
        fun ball(t: Long): Pt? { val (i, _) = at(t); return c.ball[i % c.ball.size]?.let { see(it[0], it[1], it[2], true) } } }
}

/** Cada movimento conta o que é dele e não conta nenhum dos outros. */
class MovesTest {
    private class Out(val m: Moves, val want: Float)
    private fun run(rule: String, clip: String, sec: Int = 20, speed: Float = 1f, turn: Float = 0f, far: Float = 3f, cut: Boolean = false, noise: Float = .003f, fps: Int = 20, ball: Boolean = true, seed: Int = 7): Out { val c = Film.clips.getValue(clip); val a = Film.Actor(c, speed, turn, noise, far, cut, seed); val d = DribbleCounter(); val m = Moves(rule, Film.clips[rule]?.lap ?: 1200)
        val calm = Film.Actor(Film.clips.getValue("pescoco_inclina"), 0f, 0f, noise, far, cut, seed); for (z in -1500L until 0L step 1000L / fps) m.legs.step(1000 + z, calm.pose(0)); m.start()
        var t = 1000L; while (t < 1000 + sec * 1000L) { val p = a.pose(t); val q = a.ball(t); val beat = d.step(t, p, q != null); m.step(t, p, beat, if (ball && (t / (1000 / fps)) % 2 == 0L) q else null); t += 1000 / fps }
        return Out(m, sec * 1000f * speed / c.lap) }
    /** Quantas contagens cada volta do movimento vale. */
    private val per = mapOf("caminhada" to 2f, "trote" to 2f, "eleva_joelho" to 2f, "joelhos" to 2f, "pes_rapidos" to 2f, "defensiva" to 2f, "lateral" to 2f, "drible" to 2f, "drible_e" to 2f, "anda_drible" to 2f, "anda_drible_e" to 2f, "drible_tras" to 2.3f, "drible_lado" to 8f, "pontas" to 8f, "duas_juntas" to 2f, "duas_alternadas" to 4f, "entre_pernas" to 2f, "ritmo_muda" to 13f, "cone_volta" to 10f, "cone_volta_e" to 10f)
    /** Movimentos que são o mesmo, ou que contêm o outro: contar não é engano. */
    private val STEADY = setOf("drible", "niveis", "alturas", "toque", "pega_drible", "hesita"); private val WALK = setOf("conduz", "anda_drible", "anda_drible_e", "drible_tras", "drible_lado", "ritmo_muda", "cone_volta", "cone_volta_e", "ziguezague", "duplo")
    /** O que cada regra pode contar além do próprio clipe: o mesmo movimento, ou um que o contém de verdade (quem agacha para escapar do feixe agachou; quem dribla correndo está driblando). */
    private val kin = listOf("quadril_frente" to setOf("quadril_lado"), "quadril_lado" to setOf("quadril_frente"), "agachamento_lado" to setOf("agachamento_frente", "laser", "niveis", "soletra"), "agachamento_frente" to setOf("agachamento_lado", "laser", "niveis", "soletra"),
        "joelhos_frente" to setOf("joelhos_lado"), "joelhos_lado" to setOf("joelhos_frente"), "punhos" to setOf("maos", "pontas"), "maos" to setOf("punhos", "pontas"), "cotovelos" to setOf("laser", "abdominal"),
        "drible" to STEADY + WALK + setOf("duas_juntas", "duas_alternadas"), "drible_e" to WALK + setOf("hesita"), "joelhos" to setOf("ritmo_muda", "eleva_joelho", "barreiras", "conduz", "cone_volta", "cone_volta_e", "ziguezague"), "eleva_joelho" to setOf("ritmo_muda", "joelhos", "barreiras", "bicicleta", "conduz", "cone_volta", "cone_volta_e", "ziguezague"),
        // Passos de quem joga: a pessoa está mesmo andando ou correndo.
        "caminhada" to WALK + setOf("avanco", "vai_volta", "patinador", "cantos", "quatro", "pegar", "salva", "maluca", "defesa"), "trote" to WALK, "lateral" to WALK + setOf("defesa", "vai_volta", "cantos", "pegar", "desvio", "resposta", "sombra", "reacao", "soletra", "salva", "maluca", "barreiras", "patinador"),
        "duas_alternadas" to setOf("crossover", "niveis", "drible_e", "oito", "drible_lado"), "entre_pernas" to WALK, "SKATER" to setOf("pegar", "barreiras", "maluca", "ziguezague", "salva", "desvio", "conduz"), "SQUATJUMP" to setOf("laser", "maluca", "soma", "salto", "rebote", "cantos", "patinador"), "defensiva" to setOf("conta", "resposta", "quatro", "corte", "avanco")) + listOf("anda_drible", "anda_drible_e", "drible_tras", "drible_lado", "ritmo_muda", "cone_volta", "cone_volta_e", "ziguezague").map { it to WALK }
    private val may = kin.toMap()
    /** Contados pelo tempo na posição: fazer devagar não muda a conta. */ private val HOLD = setOf("punhos", "maos", "tornozelo_d", "tornozelo_e")
    /** Uma regra que conta passo ou drible pode escorregar num começo de movimento; repetição, nunca mais de uma. */ private fun MOST(r: String) = if (Moves.RULES.getValue(r).unit in setOf("passos", "joelhos", "dribles", "toques")) 5 else 2
    private val rules = Moves.RULES.keys.sorted()
    @Test fun contaOsProprios() { val bad = ArrayList<String>()
        for (r in rules) { val l = ArrayList<String>(); for ((n, o) in if (r == "ziguezague") listOf("vindo" to run(r, r, turn = -1.5708f, far = 7.5f)) else listOf("frente" to run(r, r), "giro" to run(r, r, turn = .4f), "lento" to run(r, r, speed = .8f, sec = 25), "longe" to run(r, r, far = 4f), "30q" to run(r, r, fps = 30, seed = 3), "12q" to run(r, r, fps = 12))) { val w = o.want * (per[r] ?: 1f); val k = o.m.good / w; l += "$n ${o.m.good}/${w.toInt()} e${o.m.bad}"; if (n == "lento" && r in HOLD) continue; if (k !in (if (n == "12q") .55f else if (r == "ziguezague") .6f else .78f)..1.2f) bad += "$r $n ${o.m.good} de ${w.toInt()} ${o.m.faults}" }; println("@@ $r: ${l.joinToString("  ")}") }
        println("@@ FALHAS\n@@ " + bad.joinToString("\n@@ ")); assertTrue(bad.joinToString("\n"), bad.isEmpty()) }
    @Test fun naoContaOsOutros() { val bad = ArrayList<String>()
        for (l in rules.parallelStream().map { r -> val bad = ArrayList<String>(); for (c in Film.clips.keys) { if (c == r || may[r]?.contains(c) == true) continue; val o = run(r, c); if (o.m.good > MOST(r)) bad += "$r contou ${o.m.good} em $c" }; bad }.toList()) bad += l
        println("@@ ENGANOS ${bad.size}\n@@ " + bad.joinToString("\n@@ ")); assertTrue(bad.joinToString("\n"), bad.isEmpty()) }
    /** Corpos lidos pelo celular num registro "Rastro" (CHUA_RASTRO=arquivo). Com CHUA_REGRA, mostra a conta quadro a quadro; com CHUA_TRECHOS=clipe,clipe (7 s cada), cruza cada trecho com cada regra. */
    private val NAMES = listOf("TILT","TURN","SHRUG","HEAD","WL","WR","XL","XR","SL","SR","HL","HR","GL","GR","EL","ER","KL","KR","LL","LR","WW","MX","MY","HIPX","SP","LEG","ANK","DEP","AIR","BODY","HX","LEAN","TORSO","TL","TR","FX","LD","BX","BY","BH")
    private fun lidos(): List<Pair<Long, Pose>> = java.io.File(System.getenv("CHUA_RASTRO")).readLines().mapNotNull { l -> Regex(" C ([0-9]+) (.*)").find(l)?.let { q -> q.groupValues[1].toLong() to Pose(q.groupValues[2].trim().split(" ").filter { it.count { c -> c == ',' } == 2 }.associate { x -> val (k, v) = x.split(":"); val (a, b, c) = v.split(",").map { it.toFloat() }; k.toInt() to Triple(a, b, c) }.filterValues { it.third > .5f }.mapValues { Pt(.5625f - it.value.first, it.value.second) }) } }
    @Test fun rastro() { if (System.getenv("CHUA_RASTRO") == null) return; val m = Moves(System.getenv("CHUA_REGRA") ?: return)
        for ((t, p) in lidos()) { val w = m.bad; val n = m.step(t, p); if (n > 0 || m.bad > w) println("@@ R $t certas ${m.good} erradas ${m.bad} ${if (m.bad > w) m.fix else ""}") } }
    @Test fun rastroCruzado() { if (System.getenv("CHUA_RASTRO") == null) return; val l = (System.getenv("CHUA_TRECHOS") ?: return).split(","); val all = lidos(); val calm = all.filter { it.first < 3000 }; val each = (System.getenv("CHUA_CADA") ?: "7000").toLong()
        val balls = java.io.File(System.getenv("CHUA_RASTRO")).readLines().mapNotNull { Regex(": B ([0-9]+) ([0-9.]+) ([0-9.]+) ").find(it)?.groupValues }.map { it[1].toLong() to Pt(it[2].toFloat(), it[3].toFloat()) }; fun ball(t: Long) = balls.lastOrNull { t - it.first in 0..140 }?.second
        val rules = l.filter { it in Moves.RULES } + if (balls.isEmpty()) emptyList() else listOf("drible_e", "drible_lado", "duas_juntas", "duas_alternadas", "anda_drible", "anda_drible_e", "drible_tras", "ritmo_muda", "cone_volta", "ziguezague", "entre_pernas", "pontas"); val modes = own.filterValues { it.first in l }.keys
        for ((i, c) in l.withIndex()) { val seg = all.filter { it.first in i * each + 200 until (i + 1) * each }; if (seg.size < 20) { println("@@ X $c só ${seg.size} quadros"); continue }; val want = (each - 200f) / Film.clips.getValue(c).lap * (per[c] ?: 1f); val t0 = seg[0].first
            val got = rules.mapNotNull { r -> val m = Moves(r, Film.clips[r]?.lap ?: 1200); for ((t, p) in calm) m.legs.step(t0 - 3200 + t, p); m.start(); val d = DribbleCounter(); for ((t, p) in seg) { val b = ball(t); m.step(t, p, d.step(t, p, b != null), b) }; if (r == c) { if (System.getenv("CHUA_MEDE") != null) println("@@ M $c " + NAMES.indices.joinToString(" ") { "${NAMES[it]} %.2f/%.2f/%.2f~%.2f".format(java.util.Locale.US, m.low(it, 0), m.mean(it, 0), m.high(it, 0), m.span(it, 0)) }); println("@@ X $c: ${m.good} de %.1f, erradas ${m.bad} ${m.faults}, ${seg.size} quadros".format(want)); null } else if (m.good > 0 && may[r]?.contains(c) != true) "$r ${m.good}" else null }
            val g = modes.mapNotNull { k -> val m = MoveGame(k, 1f, seed = 3); for ((t, p) in calm) m.legs.step(t0 - 3200 + t, p); for ((t, p) in seg) m.step(t, p, false); if (own.getValue(k).first == c) { println("@@ X   treino $k: ${m.hits} de %.1f, erradas ${m.lap.wrong}".format(6800f / Film.clips.getValue(c).lap * own.getValue(k).second)); null } else if (m.hits > 0) "treino $k ${m.hits}" else null }
            if (got.size + g.size > 0) println("@@ X   enganos em $c: " + (got + g).joinToString("; ")) } }
    /** Só para acertar os limites: as medidas de cada movimento. CHUA_MEDE = nomes. */
    @Test fun olhaBurpee() { if (System.getenv("CHUA_MEDE") == null) return; play(Mode.BURPEE, listOf("burpee" to 8)); for (turn in listOf(0f, 1f)) { val a = Film.Actor(Film.clips.getValue("burpee"), turn = turn); val l = Legs(); var t = 1000L; while (t < 4200) { val p = a.pose(t); l.step(t, p); println("@@ B$turn $t ok ${p.ok} mão %.2f peito %.2f quadril %.2f ar ${l.air} alto ${l.handsUp} pousou ${l.landed} x %.2f".format(l.hand, l.chest, l.seat, p.hips!!.y)); t += 100 } } }
    @Test fun mede() { val l = System.getenv("CHUA_MEDE") ?: return; val n = NAMES
        if (l == "x") return; for (c in l.split(",")) { if (c.startsWith("=")) { val (r, k) = c.drop(1).split(">"); val o = run(r, k, 9); println("@@ $r>$k " + n.indices.joinToString(" ") { "${n[it]} %.2f/%.2f/%.2f".format(java.util.Locale.US, o.m.low(it, 0), o.m.mean(it, 0), o.m.high(it, 0)) }); continue }; val (r, turn) = c.split(":").let { it[0] to (it.getOrNull(1)?.toFloat() ?: 0f) }; val o = run(r, r, 9, turn = turn); println("@@ $r " + n.indices.joinToString(" ") { "${n[it]} %.2f/%.2f/%.2f".format(java.util.Locale.US, o.m.low(it, 0), o.m.mean(it, 0), o.m.high(it, 0)) } + " ${o.m.faults}") } }

    // ---------------------------------------------------------------- dentro dos treinos

    private fun play(m: Mode, clips: List<Pair<String, Int>>, fps: Int = 20, seed: Int = 7): MoveGame { val g = MoveGame(m, 1f, seed = 3); var t = 1000L
        for ((c, sec) in clips) { val k = Film.clips.getValue(c); val a = Film.Actor(k, seed = seed, turn = if (m in MoveGame.FLOOR) 1f else 0f); val end = t + sec * 1000L; while (t < end) { g.step(t, a.pose(t), a.ball(t) != null); t += 1000 / fps } }; return g }
    private val own = mapOf(Mode.JACKS to ("polichinelo" to 1f), Mode.KNEES to ("joelhos" to 2f), Mode.QUICK to ("pes_rapidos" to 2f), Mode.SQUATJUMP to ("agacha_salta" to 1f), Mode.BURPEE to ("burpee" to 1f), Mode.SKATER to ("patinador" to 2f),
        Mode.SITUP to ("abdominal" to 1f), Mode.VUP to ("canivete" to 1f), Mode.BICYCLE to ("bicicleta" to 2f), Mode.CLIMBER to ("escalador" to 2f), Mode.PUSHUP to ("flexao" to 1f))
    @Test fun treinosContamSoODeles() { val bad = ArrayList<String>()
        for ((m, o) in own) { val (c, n) = o; val g = play(m, listOf(c to 20)); val want = 20_000f / Film.clips.getValue(c).lap * n; println("@@ $m ${g.hits}/${want.toInt()} e${g.lap.wrong} ${g.lap.faults}"); if (g.hits / want !in .68f..1.15f) bad += "$m contou ${g.hits} de ${want.toInt()} ${g.lap.faults}" }
        for (m in own.keys) for (c in Film.clips.keys) if (c != own.getValue(m).first) { if (m == Mode.KNEES && c in may.getValue("joelhos") || may[m.name]?.contains(c) == true) continue; val g = play(m, listOf(c to 12)); if (g.hits > 2) bad += "$m contou ${g.hits} em $c" }
        println("@@ TREINOS " + bad.joinToString("\n@@ ")); assertTrue(bad.joinToString("\n"), bad.isEmpty()) }
    /** O caso do jogador: circuito de polichinelo, pés rápidos e joelhos altos feito inteiro com joelho alto. */
    @Test fun joelhoAltoNaoViraPolichinelo() { val g = play(Mode.STARTER, listOf("joelhos" to 59)); val l = g.laps.associateBy { it.mode }; println("@@ L " + g.laps.joinToString { "${it.mode} ${it.hits}/${it.wrong} ${it.tip}" })
        assertEquals(0, l.getValue(Mode.JACKS).hits); assertTrue(l.getValue(Mode.QUICK).hits <= 1); assertTrue(l.getValue(Mode.KNEES).hits > 45); assertTrue(l.getValue(Mode.JACKS).wrong > 3) }
    @Test fun cadaExercicioTemOSeuResultado() { val g = play(Mode.STARTER, listOf("polichinelo" to 20, "pes_rapidos" to 20, "joelhos" to 19)); println("@@ C " + g.laps.joinToString { "${it.mode} ${it.hits}/${it.wrong} ${it.best}" }); assertEquals(MoveGame.EASY, g.laps.map { it.mode }); assertEquals(g.hits, g.laps.sumOf { it.hits }); assertTrue(g.laps.all { it.hits > 15 && it.wrong <= 3 }) }
    @Test fun percursoGuiado() { val c = Course(listOf(Step("agachamento_frente", 4, 0, 2200, fresh = true), Step("pescoco_inclina", 0, 3000, 3200, rest = true), Step("polichinelo", 0, 8000, 1000, fresh = true), Step("ombros", 3, 0, 1600)))
        fun on(clip: String, until: (Course) -> Boolean, from: Long): Long { val a = Film.Actor(Film.clips.getValue(clip)); var t = from; while (!c.over && !until(c) && t - from < 120_000) { c.step(t, a.pose(t), false, null); t += 50 }; return t }
        var t = on("agachamento_frente", { it.at == 1 }, 1000L); assertEquals(4, c.done[0].good); t = on("pescoco_inclina", { it.at == 2 }, t); t = on("joelhos", { it.at == 3 }, t); assertEquals(0, c.done[1].good); assertTrue(c.done[1].bad > 1)
        // Sem fazer o pedido, o trecho acaba sozinho e fica marcado.
        on("pescoco_inclina", { it.over }, t); assertTrue(c.over); assertTrue(c.done[2].cut); assertEquals(0, c.done[2].good) }
}
