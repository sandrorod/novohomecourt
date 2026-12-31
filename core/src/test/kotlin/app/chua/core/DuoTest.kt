package app.chua.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** Dois jogadores de uniformes diferentes, um de cada lado da cesta, cada um com a sua bola e no seu ritmo. */
class DuoTest {
    private class Look(val top: Triple<Int, Int, Int>, val low: Triple<Int, Int, Int>)
    private class Truth(val who: Int, val made: Boolean, val t: Long, val gap: Double = 9.0)
    private class Court(seed: Int, val looks: List<Look>, val rimPx: Double = 0.0, val together: Boolean = false, val swap: Boolean = false, val visionMs: Int = 130, /** De vez em quando a câmera perde um dos dois por um instante, mais quem está com a bola. */ val blink: Boolean = false, /** 1 contra 1: uma bola só, quem ataca muda a cada lance e o outro marca de perto ou larga. */ val solo: Boolean = false,
        /** Parte das bolas sai curta, longa ou para o lado e nem chega perto do aro; e de vez em quando os dois trocam passe. */ val wild: Boolean = false) {
        var gapNow = 9.0
        val r = Random(seed); val w = 640; val h = 360; val rim = if (rimPx > 0) rimPx else r.nextDouble(17.0, 27.0); val k = rim / .457; val hx = w * r.nextDouble(.45, .55); val hy = h * .36; val hoop = Hoop(hx.toFloat(), hy.toFloat(), rim.toFloat())
        val fps = 30; var n = 0; val noise = 4; val truth = ArrayList<Truth>()
        val y0 = ByteArray(w * h); val u0 = ByteArray(w * h); val v0 = ByteArray(w * h); val floor = hy + 3.05 * k
        /** Bola: x para a direita, y para cima (0 = aro), z para longe da câmera. */
        inner class Ball(var who: Int) { var x = 0.0; var y = 0.0; var z = 0.0; var vx = 0.0; var vy = 0.0; var vz = 0.0; var fly = false; var inside = false; var done: Boolean? = null; var hit = false; var wait = if (together) 1.0 else r.nextDouble(.6, 2.2); var after = 0.0; var rimT = 0L
            fun hold(p: Man) { x = p.x + (if (who == 0) .25 else -.25); y = -3.05 + 1.35; z = p.z; vx = 0.0; vy = 0.0; vz = 0.0 }
            fun launch(p: Man) { x = p.x; y = -3.05 + 2.25; z = p.z; val ang = Math.toRadians(r.nextDouble(48.0, 60.0)); val far = wild && r.nextInt(100) < 45; val dir = if (x < 0) 1 else -1; val tx = if (far) dir * (if (r.nextBoolean()) -r.nextDouble(.9, 1.5) else r.nextDouble(.9, 1.6)) else gauss() * .11; val tz = if (far) -r.nextDouble(.2, .5) else gauss() * .13; toss = 0.0; val d = hypot(tx - x, tz - z)
                val v = sqrt(9.81 * d * d / (2 * cos(ang).pow(2) * (d * tan(ang) + y))); vx = v * cos(ang) * (tx - x) / d; vz = v * cos(ang) * (tz - z) / d; vy = v * sin(ang); fly = true; inside = false; done = null; hit = false; after = 0.0; rimT = 0L }
            /** Passe de peito: vai do peito de um ao do outro, quase reto. */ var toss = 0.0; private var x0 = 0.0; private var dur = 1.0
            fun pass(p: Man, q: Man) { x0 = p.x; dur = max(.25, abs(q.x - p.x) / 7.0); toss = 1e-6; y = -1.7; z = p.z }
            fun passing(p: Man, q: Man, dt: Double) { toss += dt; val a = min(1.0, toss / dur); x = x0 + (q.x - x0) * a; z = p.z + (q.z - p.z) * a; y = -1.7 + 9.81 / 2 * (a * dur) * (dur - a * dur); vx = (q.x - x0) / dur; if (a >= 1.0) { toss = 0.0; vx = 0.0; who = 1 - who; wait = r.nextDouble(.9, 1.5) } }
            fun step(dt: Double) { vy -= 9.81 * dt; val oy = y; x += vx * dt; y += vy * dt; z += vz * dt; val q = hypot(x, z)
                if (oy > 0 && y <= .15 && vy < 0 && rimT == 0L) rimT = 1000L * n / fps; if (oy > 0 && y <= 0) { if (q < .2285 && vy < 0) inside = true else if (!inside && q < 2) hit = true }
                if (inside && y > .02) inside = false
                if (inside) { if (y < -.02) { vx *= 1 - 9 * dt; vz *= 1 - 9 * dt; if (vy < -2.2) vy += (-2.2 - vy) * min(1.0, 14 * dt); if (q > .11) { x *= .11 / q; z *= .11 / q } }; if (y < -.42) { done(true); inside = false } }
                else { val a = atan2(z, x); bounce(x - .2285 * cos(a), y, z - .2285 * sin(a)); if (z + .12 > .38 && z < .5 && vz > 0 && abs(x) < .9 && y in .1..1.2) { vz = -vz * .72; z = .26 }; if (y < -.9 && hit) done(false) }
                if (y < -2.93) { y = -2.93; vy = -vy * .7; done(false) } }
            fun done(m: Boolean) { if (done == null) { done = m; truth += Truth(who, m, if (rimT > 0) rimT else 1000L * n / fps, gapNow) } }
            fun bounce(dx: Double, dy: Double, dz: Double) { val d = sqrt(dx * dx + dy * dy + dz * dz); if (d >= .128 || d < 1e-6) return; val a = dx / d; val b = dy / d; val c = dz / d; val q = vx * a + vy * b + vz * c; x += a * (.128 - d); y += b * (.128 - d); z += c * (.128 - d); if (q < 0) { vx -= 1.62 * q * a; vy -= 1.62 * q * b; vz -= 1.62 * q * c }; hit = true }
        }
        class Man(var x: Double, var z: Double, val look: Look, var goal: Double)
        val men = listOf(Man(-r.nextDouble(3.0, 5.0), -r.nextDouble(.5, 2.0), looks[0], 0.0), Man(r.nextDouble(3.0, 5.0), -r.nextDouble(.5, 2.0), looks[1], 0.0)).onEach { it.goal = it.x }
        val balls = if (solo) listOf(Ball(0).also { it.wait = 2.5 }) else listOf(Ball(0), Ball(1))
        /** Novo lance do 1 contra 1: sorteia quem ataca, de que lado e a que distância o outro marca. */
        fun next(b: Ball) { b.who = r.nextInt(2); val lado = if (r.nextBoolean()) 1 else -1; val x = lado * r.nextDouble(2.2, 5.0); val perto = r.nextBoolean(); gapNow = if (perto) r.nextDouble(.7, 1.1) else r.nextDouble(2.4, 3.4); men[b.who].goal = x; men[1 - b.who].goal = x - lado * gapNow; b.wait = r.nextDouble(.7, 1.6) }
        fun gauss() = sqrt(-2 * ln(r.nextDouble(1e-9, 1.0))) * cos(2 * PI * r.nextDouble())
        init { for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; val g = y > floor - 6; y0[i] = (if (g) 140 + 14 * sin(x / 9.0) else 120 + 30 * sin(x / 47.0) + 20 * sin(y / 31.0) + if ((x / 60 + y / 45) % 2 == 0) 10 else 0).toInt().toByte(); u0[i] = (if (g) 112 else 130).toByte(); v0[i] = (if (g) 144 else 126).toByte() }
            for (a in -(.9 * k).toInt()..(.9 * k).toInt()) for (b in 0..(1.05 * k).toInt()) { val e = abs(a) > .87 * k || b < 2 || b > 1.02 * k; px(y0, hx + a, hy - .1 * k - b, if (e) 235 else 165) }
            for (d in 0 until 360) { val t = Math.toRadians(d.toDouble()); px(y0, hx + rim / 2 * cos(t), hy + rim * .08 * sin(t), 110); px(v0, hx + rim / 2 * cos(t), hy + rim * .08 * sin(t), 180) } }
        fun px(a: ByteArray, x: Double, y: Double, v: Int) { val i = x.toInt(); val j = y.toInt(); if (i in 0 until w && j in 0 until h) a[j * w + i] = v.coerceIn(0, 255).toByte() }
        private val q = Random(seed + 99); private var hidden = 0; private var hideEnd = 0
        fun frame(): Pair<Frame, Sight?> { val t = n / fps.toDouble()
            if (swap && t > 14 && men[0].goal < 0) { val a = men[0].goal; men[0].goal = men[1].goal; men[1].goal = a }
            if (solo) { val q = men[1 - balls[0].who]; if (abs(q.goal - q.x) > .1) q.x += sign(q.goal - q.x) * 3.4 / fps }
            for (b in balls) { val p = men[b.who]; val walk = abs(p.goal - p.x) > .1 || solo && abs(men[1 - b.who].goal - men[1 - b.who].x) > .1; if (abs(p.goal - p.x) > .1) p.x += sign(p.goal - p.x) * (if (solo) 3.4 else 2.6) / fps
                if (b.toss > 0) b.passing(p, men[1 - b.who], 1.0 / fps) else if (!b.fly) { b.hold(p); b.wait -= 1.0 / fps; if (b.wait <= 0 && !walk) { if (wild && r.nextInt(100) < 35) b.pass(p, men[1 - b.who]) else b.launch(p) } } else { repeat(16) { b.step(1.0 / fps / 16) }; if (b.done != null) { b.after += 1.0 / fps; if (b.after > .9) { b.fly = false; if (solo) next(b) else b.wait = if (together) 1.6 else r.nextDouble(.7, 2.4) } } } }
            val y = y0.copyOf(); val u = u0.copyOf(); val v = v0.copyOf(); val seen = ArrayList<Seen>()
            if (blink && n >= hideEnd && q.nextInt(100) < 5) { hidden = if (q.nextInt(4) > 0) balls[0].who else 1 - balls[0].who; hideEnd = n + 6 + q.nextInt(10) }
            for ((i, p) in men.withIndex()) { val cx = hx + p.x * k; val foot = floor - p.z * 3; val hh = 1.85 * k; 
                for (yy in 0..hh.toInt()) { val f = yy / hh; val half = if (f < .15) .10 * k else if (f < .5) .23 * k else if (f < .72) .2 * k else .12 * k; val c = if (f < .15) Triple(105, 112, 150) else if (f < .5) p.look.top else if (f < .72) p.look.low else Triple(100, 114, 148)
                    for (xx in -half.toInt()..half.toInt()) { val sh = (10 * sin(xx / 3.0) * sin(yy / 5.0 + n / 4.0)).toInt(); px(y, cx + xx, foot - hh + yy, c.first + sh); px(u, cx + xx, foot - hh + yy, c.second); px(v, cx + xx, foot - hh + yy, c.third) } }
                fun j() = r.nextDouble(-2.0, 2.0)
                if (!blink || n >= hideEnd || hidden != i) seen += Seen(Kind.PLAYER, .8f, (cx - .27 * k + j()).toFloat(), (foot - hh + j()).toFloat(), (cx + .27 * k + j()).toFloat(), (foot + j()).toFloat()) }
            val rad = .12 * k; for (b in balls) { val cx = hx + b.x * k; val cy = hy - b.y * k - b.z * 1.2
                for (s in 0 until 4) { val q = s * .003; val bx = cx - b.vx * q * k; val by = cy + b.vy * q * k; for (jj in (by - rad).toInt()..(by + rad + 1).toInt()) for (i in (bx - rad).toInt()..(bx + rad + 1).toInt()) { val o = hypot(i - bx, jj - by) / rad; if (o > 1 || i !in 0 until w || jj !in 0 until h) continue; val e = jj * w + i; y[e] = ((y[e].toInt() and 255) * .4 + (110 - 30 * o) * .6).toInt().toByte(); u[e] = ((u[e].toInt() and 255) * .4 + 105 * .6).toInt().toByte(); v[e] = ((v[e].toInt() and 255) * .4 + 162 * .6).toInt().toByte() } }
                if (cy > 2 && r.nextInt(100) < 88) seen += Seen(Kind.BALL, r.nextDouble(.4, .9).toFloat(), (cx - rad + r.nextDouble(-1.0, 1.0)).toFloat(), (cy - rad + r.nextDouble(-1.0, 1.0)).toFloat(), (cx + rad).toFloat(), (cy + rad).toFloat()) }
            for (j in 0..(.42 * k).toInt()) { val hw = rim / 2 * (1 - .35 * j / (.42 * k)); for (i in -hw.toInt()..hw.toInt()) if ((i + j) % 4 == 0 || (i - j) % 4 == 0) px(y, hx + i, hy + j, 225) }
            for (i in y.indices) y[i] = ((y[i].toInt() and 255) + r.nextInt(-noise, noise + 1)).coerceIn(0, 255).toByte()
            seen += Seen(Kind.RIM, .9f, (hx - rim / 2 / .85).toFloat(), (hy - .1 * rim / .86).toFloat(), (hx + rim / 2 / .85).toFloat(), (hy + .9 * rim / .86).toFloat())
            val f = Frame(w, h, y, u, v, 1000L * n / fps); val look = n % max(1, visionMs * fps / 1000) == 0; n++; return f to if (look) Sight(f, seen) else null }
    }
    private val red = Look(Triple(90, 105, 200), Triple(235, 128, 128)); private val blue = Look(Triple(80, 190, 100), Triple(30, 128, 128)); private val white = Look(Triple(230, 128, 128), Triple(225, 128, 128)); private val black = Look(Triple(30, 128, 128), Triple(28, 128, 128))
    private class Tally(var ok: Int = 0, var wrongWho: Int = 0, var wrongResult: Int = 0, var lost: Int = 0, var extra: Int = 0, var real: Int = 0, var wrongGap: Int = 0, var blind: Int = 0) { fun add(o: Tally) { ok += o.ok; wrongWho += o.wrongWho; wrongResult += o.wrongResult; lost += o.lost; extra += o.extra; real += o.real; wrongGap += o.wrongGap; blind += o.blind }
        override fun toString() = "$real lances: certos $ok, jogador trocado $wrongWho, resultado trocado $wrongResult, perdidos $lost, a mais $extra, marcação trocada $wrongGap, sem marcação $blind" }
    private fun play(c: Court, seconds: Int = 40, log: Boolean = false, players: Players = Players()): Tally { val say: ((String) -> Unit)? = if (log) { m -> println("   $m") } else null; val d: Counter = if (c.solo) Versus(c.hoop, guided = true, players = players, log = say) else Duo(c.hoop, guided = true, players = players, log = say); val got = ArrayList<Pair<Shot, Long>>()
        for (i in 0 until seconds * c.fps) { val (f, s) = c.frame(); d.process(f).finished?.let { got += it to f.tMs }; s?.let { d.see(it) } }
        val end = 1000L * seconds; d.close(end).forEach { got += it to end }
        val t = Tally(); val left = got.toMutableList()
        for (x in c.truth.filter { it.t < end - 1500 }) { t.real++; val g = left.filter { abs((it.first.rimAt ?: it.second) - x.t) < 1100 }.minByOrNull { (if (it.first.who == x.who) 0 else 500) + abs((it.first.rimAt ?: it.second) - x.t) }
            if (g == null) t.lost++ else { left -= g; if (g.first.who != x.who) t.wrongWho++ else if ((g.first.result == ShotResult.MAKE) != x.made) t.wrongResult++ else t.ok++
                if (c.solo && g.first.who == x.who) { val v = g.first.gap; if (v == null) t.blind++ else if ((v >= Versus.OPEN) != (x.gap >= Versus.OPEN)) t.wrongGap++ } }
            if (log) println("verdade ${x.t} j${x.who} ${x.made} marca ${x.gap} -> ${g?.first?.let { "${it.who} ${it.result} ${it.rimAt}" }}") }
        t.extra = left.count { (it.first.rimAt ?: it.second) < end - 1500 }; if (log) left.forEach { println("a mais ${it.first.who} ${it.first.result} ${it.first.rimAt}") }; return t }
    private fun many(name: String, seeds: IntRange, make: (Int) -> Court): Tally { val t = Tally(); seeds.toList().parallelStream().map { it to play(make(it)) }.toList().forEach { (k, v) -> t.add(v); if (v.ok < v.real || v.extra > 0) println("   $name $k: $v") }; println("$name: $t"); return t }
    private fun good(t: Tally, least: Double) { assertTrue("$t", t.ok >= t.real * least); assertTrue("jogador trocado: $t", t.wrongWho <= t.real * .03); assertTrue("a mais: $t", t.extra <= t.real * .05) }

    @Test fun cadaUmNoSeuRitmo() = good(many("ritmos diferentes", 1..12) { Court(it, listOf(red, blue)) }, .85)
    @Test fun aoMesmoTempo() = good(many("bolas juntas", 1..12) { Court(it, listOf(red, blue), together = true) }, .75)
    @Test fun trocaramDeLado() = good(many("trocaram de lado", 1..12) { Court(it, listOf(red, blue), swap = true) }, .85)
    @Test fun brancoEPreto() = good(many("branco e preto, trocando de lado", 1..8) { Court(it, listOf(white, black), swap = true) }, .85)
    @Test fun visaoLenta() = good(many("celular lento", 1..8) { Court(it, listOf(red, blue), visionMs = 330) }, .8)
    @Test fun uniformesIguaisAvisa() { val p = Players(); play(Court(1, listOf(red, red)), 10, players = p); assertTrue(p.twins); val q = Players(); play(Court(1, listOf(red, blue)), 10, players = q); assertFalse(q.twins); println("diferença: iguais ${p.apart}, diferentes ${q.apart}") }
    private fun versus(name: String, looks: List<Look>, vision: Int = 130, blink: Boolean = false): Tally { val t = many(name, 1..8) { Court(it, looks, visionMs = vision, solo = true, blink = blink) }; assertTrue("livre ou marcado: $t", t.wrongGap <= t.real * .08 && t.blind <= t.real * .1); return t }
    @Test fun umContraUm() = good(versus("1 contra 1", listOf(red, blue)), .85)
    @Test fun umContraUmBrancoEPreto() = good(versus("1 contra 1, branco e preto", listOf(white, black)), .85)
    @Test fun umContraUmCelularLento() = good(versus("1 contra 1, celular lento", listOf(red, blue), 330), .8)
    @Test fun umContraUmSumindo() = good(versus("1 contra 1, câmera perde um dos dois", listOf(red, blue), blink = true), .85)
    /** Bola que passa longe do aro é erro de quem arremessou; passe de um para o outro não é nada. */
    @Test fun umContraUmBolaLonge() = good(many("1 contra 1, bolas longe do aro e passes", 1..10) { Court(it, listOf(red, blue), solo = true, wild = true) }, .85)
    @Test fun umaSemente() { val e = System.getenv("CHUA_DUO") ?: return; val (s, k) = e.split(","); println(play(Court(s.toInt(), listOf(red, blue), together = k == "1", swap = k == "2", visionMs = if (k == "3") 330 else 130, solo = k == "4" || k == "5", wild = k == "5"), log = true)) }
}
