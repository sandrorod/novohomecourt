package app.chua.core

import kotlin.math.*
import kotlin.random.Random

/** Quadra simulada: física 3D simples da bola e câmera ortográfica em ângulo qualquer. O aro é a origem. */
class Simulator(seed: Int, val w: Int = 640, val h: Int = 360, rate: Int = 0) {
    private val r = Random(seed)
    val rimPx = r.nextDouble(15.0, 34.0)
    private val scale = rimPx / 0.457
    val yaw = r.nextDouble(-75.0, 75.0)            // 0 = de lado para o arremesso
    private val pitch = Math.toRadians(r.nextDouble(-14.0, 4.0))
    private val noise = r.nextInt(2, 6)
    val fps = listOf(24, 30, 30, 30)[r.nextInt(4)].let { if (rate > 0) rate else it }
    private val hx = w * r.nextDouble(0.5, 0.75); private val hy = h * r.nextDouble(0.38, 0.48)
    val hoop = Hoop(hx.toFloat(), hy.toFloat(), rimPx.toFloat())
    private val bg = ByteArray(w * h); private val bu = ByteArray(w * h); private val bv = ByteArray(w * h)
    private val ballV = r.nextInt(150, 172); private val ballU = r.nextInt(98, 118); private val ballY = r.nextInt(85, 140)
    private class Person(var x: Double, val v: Double, val hgt: Double, val lum: Int, val y: Double)
    private val people = List(r.nextInt(0, 4)) { Person(r.nextDouble(0.0, w.toDouble()), r.nextDouble(-60.0, 60.0), 1.8 * scale, r.nextInt(30, 220), hy + 3.05 * scale) }

    init {
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            var l = 120 + 40 * sin(x / 47.0) + 25 * sin(y / 31.0) + if ((x / 60 + y / 45) % 2 == 0) 12 else 0
            if (y > hy + 2.6 * scale) l = 140 + 18 * sin(x / 9.0)
            bg[i] = l.toInt().coerceIn(0, 255).toByte()
            bu[i] = (if (y > hy + 2.6 * scale) 110 else 130).toByte(); bv[i] = (if (y > hy + 2.6 * scale) 146 else 126).toByte()
        }
        // tabela
        for (a in -90..90) for (b in 0..105) {
            val edge = abs(a) > 86 || b < 4 || b > 101 || (abs(a) in 27..30 && b in 10..55) || (abs(a) < 30 && b in 52..55)
            val (px, py) = project(0.38, 0.15 - 0.05 + b / 100.0, a / 100.0)
            put(bg, px, py, if (edge) 235 else 165)
        }
        for (d in 0 until 360) { val t = Math.toRadians(d.toDouble()); val (px, py) = project(0.2285 * cos(t), 0.0, 0.2285 * sin(t)); put(bg, px, py, 110); put(bv, px, py, 180) }
    }
    private fun put(a: ByteArray, x: Double, y: Double, v: Int) { val i = x.toInt(); val j = y.toInt(); if (i in 0 until w && j in 0 until h) a[j * w + i] = v.toByte() }
    private fun project(x: Double, y: Double, z: Double): Pair<Double, Double> {
        val c = cos(Math.toRadians(yaw)); val s = sin(Math.toRadians(yaw))
        val depth = -x * s + z * c
        return hx + (x * c + z * s) * scale to hy - (y * cos(pitch) + depth * sin(pitch)) * scale
    }

    private var px = 0.0; private var py = 0.0; private var pz = 0.0
    private var vx = 0.0; private var vy = 0.0; private var vz = 0.0
    private var n = 0; private var flying = false
    private var inside = false; private var truth: ShotResult? = null; private var reached = false
    var missKind = ""

    private fun launch() {
        val dist = r.nextDouble(2.5, 7.0); val side = r.nextDouble(-0.5, 0.5)
        px = -dist; pz = side; py = r.nextDouble(-1.2, -0.6)
        val ang = Math.toRadians(r.nextDouble(46.0, 60.0))
        // mira com erro: cerca de metade não entra
        val tx = r.nextGaussian() * 0.17; val tz = r.nextGaussian() * 0.09
        val d = hypot(tx - px, tz - pz)
        val v = sqrt(9.81 * d * d / (2 * cos(ang).pow(2) * (d * tan(ang) + py)))
        vx = v * cos(ang) * (tx - px) / d; vz = v * cos(ang) * (tz - pz) / d; vy = v * sin(ang)
        flying = true; inside = false; truth = null; reached = false
    }
    private fun Random.nextGaussian() = sqrt(-2 * ln(nextDouble(1e-9, 1.0))) * cos(2 * PI * nextDouble())

    private fun step(dt: Double) {
        val rb = 0.12
        vy -= 9.81 * dt
        val oy = py
        px += vx * dt; py += vy * dt; pz += vz * dt
        val rr = hypot(px, pz)
        if (oy > 0 && py <= 0) { if (rr < 0.2285 && vy < 0) inside = true else if (!inside && abs(px) < 2) { reached = true } }
        if (inside && py > 0.02) inside = false
        if (inside) {
            if (py < -0.02) { vx *= 1 - 9 * dt; vz *= 1 - 9 * dt; if (vy < -2.2) vy += (-2.2 - vy) * min(1.0, 14 * dt) }
            if (rr > 0.11 && py < -0.02) { px *= 0.11 / rr; pz *= 0.11 / rr }
            if (py < -0.42) { truth = ShotResult.MAKE; inside = false }
        } else if (truth == null) {
            // aro
            val a = atan2(pz, px); val qx = 0.2285 * cos(a); val qz = 0.2285 * sin(a)
            bounce(px - qx, py, pz - qz, rb + 0.008, 0.62)
            // tabela
            if (px + rb > 0.38 && px < 0.5 && vx > 0 && abs(pz) < 0.9 && py in 0.1..1.2) { vx = -vx * 0.72; px = 0.38 - rb }
            if (py < -0.9 && reached) truth = ShotResult.MISS
        }
        if (py < -2.93) { py = -2.93; vy = -vy * 0.72; if (truth == null) truth = ShotResult.MISS }
    }
    private fun bounce(dx: Double, dy: Double, dz: Double, rad: Double, e: Double) {
        val d = sqrt(dx * dx + dy * dy + dz * dz); if (d >= rad || d < 1e-6) return
        val nx = dx / d; val ny = dy / d; val nz = dz / d; val vn = vx * nx + vy * ny + vz * nz
        px += nx * (rad - d); py += ny * (rad - d); pz += nz * (rad - d)
        if (vn < 0) { vx -= (1 + e) * vn * nx; vy -= (1 + e) * vn * ny; vz -= (1 + e) * vn * nz }
        reached = true
    }

    /** Gera os quadros de um arremesso e devolve o resultado verdadeiro. */
    fun shoot(sink: (Frame) -> Unit): ShotResult {
        launch()
        repeat(fps / 3) { sink(render()) }
        var after = 0
        while (after < fps * 2) {
            repeat(16) { step(1.0 / fps / 16) }
            sink(render()); if (truth != null) after++
        }
        return truth!!
    }
    /** Quica a bola longe do aro: não pode contar nada. */
    fun dribble(seconds: Int, sink: (Frame) -> Unit) {
        px = -4.0; pz = 0.0; vx = 0.8; vz = 0.0; vy = 0.0; py = -2.0; truth = null
        repeat(seconds * fps) { repeat(8) { vy -= 9.81 / fps / 8; px += vx / fps / 8; py += vy / fps / 8; if (py < -2.93) { py = -2.93; vy = 4.4 } }; sink(render()) }
    }

    private fun render(): Frame {
        val y = bg.copyOf(); val u = bu.copyOf(); val v = bv.copyOf()
        for (p in people) {
            p.x += p.v / fps; if (p.x < 0) p.x = w.toDouble(); if (p.x > w) p.x = 0.0
            for (j in (p.y - p.hgt).toInt()..p.y.toInt()) for (i in (p.x - p.hgt * 0.14).toInt()..(p.x + p.hgt * 0.14).toInt())
                if (i in 0 until w && j in 0 until h) { val k = j * w + i; y[k] = (p.lum + 25 * sin((i - p.x) / 3) * sin(j / 5.0 + n / 3.0)).toInt().coerceIn(0, 255).toByte(); u[k] = 128.toByte(); v[k] = 128.toByte() }
        }
        // bola borrada pelo movimento, com 4 subposições
        val rad = 0.12 * scale
        for (s in 0 until 4) {
            val b = s / 4.0 * 0.012
            val (cx, cy) = project(px - vx * b, py - vy * b, pz - vz * b)
            for (j in (cy - rad).toInt()..(cy + rad + 1).toInt()) for (i in (cx - rad).toInt()..(cx + rad + 1).toInt()) {
                if (i !in 0 until w || j !in 0 until h) continue
                val q = hypot(i - cx, j - cy) / rad; if (q > 1) continue
                val k = j * w + i; val shade = ballY - 30 * q
                y[k] = ((y[k].toInt() and 255) * 0.4 + shade * 0.6).toInt().toByte()
                u[k] = ((u[k].toInt() and 255) * 0.4 + ballU * 0.6).toInt().toByte(); v[k] = ((v[k].toInt() and 255) * 0.4 + ballV * 0.6).toInt().toByte()
            }
        }
        // rede por cima da bola
        for (j in 0..(0.42 * scale).toInt()) { val hw = rimPx / 2 * (1 - 0.35 * j / (0.42 * scale)); for (i in -hw.toInt()..hw.toInt()) if ((i + j) % 4 == 0 || (i - j) % 4 == 0) put(y, hx + i, hy + j, 225) }
        for (i in y.indices) y[i] = ((y[i].toInt() and 255) + r.nextInt(-noise, noise + 1)).coerceIn(0, 255).toByte()
        return Frame(w, h, y, u, v, 1000L * n++ / fps)
    }
}
