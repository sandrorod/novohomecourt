package app.chua.core
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.max

/** Vídeo inteiro sem marcar nada: as caixas do modelo vêm de arquivos .det feitos fora do app, com o atraso do celular. */
class AutoTest {
    @Test fun auto() {
        val dir = System.getenv("CHUA_AUTO").orEmpty(); assumeTrue(dir.isNotEmpty()); val log = !System.getenv("CHUA_LOG").isNullOrEmpty()
        val every = System.getenv("CHUA_CADA")?.toInt() ?: 6; val late = System.getenv("CHUA_ATRASO")?.toInt() ?: 5
        for (fps in System.getenv("CHUA_FPS")?.split(",")?.map { it.toInt() } ?: listOf(30)) for (l in File(dir, "auto.txt").readLines().filter { it.isNotBlank() && System.getenv("CHUA_SO").let { o -> o.isNullOrEmpty() || it.startsWith(o) } }) {
            val c = l.split(" "); if (!File(dir, c[0]).exists()) { println("@@ FALTA ${c[0]}"); continue }; val w = c[1].toInt(); val h = c[2].toInt(); val src = FilmedTest.load(dir, c[0], w, h)
            fun boxes(ext: String) = File(dir, c[0].replace(".yuv", ext)).let { if (it.exists()) it.readLines() else emptyList() }.associate { r -> val q = r.split(" "); q[0].toInt() to q.drop(1).filter { it.isNotBlank() }.map { b -> val v = b.split(","); Seen(when (v[0]) { "b" -> Kind.BALL; "j" -> Kind.PLAYER; else -> Kind.RIM }, v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), v[5].toFloat()) } }
            val det = boxes(".det"); val roi = boxes(".roi")
            var e: ShotEngine? = null; val auto = AutoHoop(); var got = ""; var seen = 0; var n = 0; val shots = ArrayList<Shot>(); var view: CourtView? = null; var tries = 0; var ms = 0L; var start = -1; var lastTry = -99; var fed = -1
            fun frame(i: Int) = Frame(w, h, src[i][0], src[i][1], src[i][2], i * 1000L / 30)
            // Como no app: num vídeo, primeiro procura o aro e depois conta desde o começo.
            for (i in det.keys.sorted().filter { it % every == 0 }) { val f = frame(i); auto.see(Sight(f, det[i]!!))?.let { hp -> e = ShotEngine(hp, f, guided = true) { if (log) println("   $it") }; start = i }; if (e != null) break }
            val quick = System.getenv("CHUA_RAPIDO")?.toInt() ?: 3; var busy = false; val place = Placer(true); val where = ArrayList<Pair<Shot, Pt?>>(); var cuts = 0; val views = ArrayList<CourtView>()
            fun look(z: Int, near: Boolean = false) { (if (near) roi else det)[z]?.let { b -> fed = z; val s = Sight(frame(z), b, near); place.see(s)
                    val eng = e; if (eng == null) auto.see(s)?.let { hp -> e = ShotEngine(hp, s.f, guided = true) { if (log) println("   $it") }; start = z } else eng.see(s)
                    val r = s.rim; if (!near && r != null && (view?.score ?: 0f) < .8f && z - lastTry > 24 && e != null) { lastTry = z; tries++; val t = System.nanoTime(); Courts.fit(s.f, s.players, r.hoop())?.let { v -> if (log) println("   quadra %.2f em %.1f,%.1f,%.1f f=%.2f giro=%.0f".format(v.score, v.x, v.y, v.z, v.f / maxOf(w, h), Math.toDegrees(v.turn.toDouble()))); if (v.score > (view?.score ?: 0f)) view = v }; ms += (System.nanoTime() - t) / 1000000 } } }
            val delays = ArrayList<Long>(); var clock = 0L; var show = 0L
            fun step(i: Int) { n++; val st = e?.process(frame(i)) ?: return; busy = st.busy; if (st.cuts != cuts) { cuts = st.cuts; view = null }; if (st.hoopSeen) seen++; if (log) println("  q$i aro %.1f,%.1f %.1f %b".format(st.hoop.cx, st.hoop.cy, st.hoop.w, st.hoopSeen)); st.finished?.let { shots += it; where += it to it.from?.let { q -> place.locate(q, w, h, 1f, view) }; delays += clock - show - it.rimMs(st.hoop); if (log) it.arc.let { a -> println("   ARCO " + a.joinToString(" ") { p -> "%d:%.1f,%.1f".format(p.tMs, (p.x - st.hoop.cx) / st.hoop.w, (p.y - st.hoop.cy) / st.hoop.w) }) }; got += (if (it.result == ShotResult.MAKE) "A" else "E") + "@%.1fs ".format(i / 30f) } }
            val cost = System.getenv("CHUA_MODELO")?.toLong()
            if (cost != null) {
                // Relógio de um celular simulado: cada quadro custa [per], cada olhada do modelo custa [cost] em paralelo.
                val lead0 = System.getenv("CHUA_FOLGA")?.toLong() ?: 0L; val per = System.getenv("CHUA_QUADRO")?.toLong() ?: 25L; show = lead0
                var free = 0L; val looks = Looks(); var wait = -1; var near = false; var i = 0; var skip = 0; var count = 0; var low = 9999L
                val full = cost * ((w * 640 / maxOf(w, h) + 31) / 32 * 32L) * ((h * 640 / maxOf(w, h) + 31) / 32 * 32L) / 409600
                while (i < src.size) { val t = i * 1000L / 30; var lead = show + t - clock
                    if (lead > lead0) { clock += lead - lead0; lead = lead0 }
                    low = minOf(low, lead); val floor = if (lead0 > 0) 60 else -45; if (floor > lead && 3 > skip) { skip++; i++; continue }; skip = 0
                    clock += per; if (wait >= 0 && clock >= free) { look(wait, near); wait = -1 }
                    step(i)
                    if (wait < 0) { val q = looks.next(t, busy)
                        if (q == Looks.What.FULL && i % 3 == 0 || q == Looks.What.NEAR && i % 2 == 0) { near = q == Looks.What.NEAR; wait = i; looks.did(t, q); free = clock + if (near) cost * 27 / 100 else full; count++ } }
                    if (lead0 > 0 && busy && wait >= 0 && t - looks.last >= 33 && lead > Looks.MIN) { clock = minOf(maxOf(clock, free), clock + lead - Looks.MIN); if (clock >= free) { look(wait, near); wait = -1 } }
                    i++ }
                println("@@   atraso (olhadas $count, menor folga $low)")
                println("@@   atraso do resultado depois do aro: " + delays.joinToString(" ") { "%.1f".format(it / 1000f) })
            } else { var k = 0f; while (k < src.size) { val i = k.toInt(); k += 30f / fps
                val at = i - late; val z = at / 3 * 3; if (z >= 0 && z - fed >= (if (busy) quick else every)) look(z)
                clock = i * 1000L / 30; step(i) } }
            // Como no app: no fim do vídeo espera parado no último quadro.
            e?.let { g -> for (j in 1..45) { val f = frame(src.size - 1); g.process(Frame(f.w, f.h, f.y, f.u, f.v, f.tMs + j * 33L)).finished?.let { shots += it; got += (if (it.result == ShotResult.MAKE) "A" else "E") + "@cauda " } } }
            for ((s, p) in where) println("@@   %.1fs %s voo=%s h=%.0f aro=%.1f -> %s".format(s.startMs / 1000f, s.result, s.from?.airMs, s.from?.h ?: 0f, s.from?.hoop?.w ?: 0f, p?.let { "x=%.1f y=%.1f dist=%.1f".format(it.x, it.y, kotlin.math.hypot(it.x, it.y)) }))
            e?.flush(src.size * 1000L / 30 + 1500)?.let { shots += it; got += (if (it.result == ShotResult.MAKE) "A" else "E") + "@fim " }
            val v = view; println("@@ %d q/s %-8s esperado=%-3s obtido=%-18s começou %.1fs aro %d%% quadra %.2f (%d x %d ms) câmera %s".format(fps, c[0], c[3], got, start / 30f, 100 * seen / n, v?.score ?: 0f, tries, ms / maxOf(1, tries), v?.let { "%.1f,%.1f,%.1f".format(it.x, it.y, it.z) }))
        }
    }

    /** OnFire com imagem de verdade: dois jogadores no mesmo vídeo. dois.txt: arquivo larg alt lances da esquerda ; lances da direita (segundo:A ou E). */
    @Test fun dois() {
        val dir = System.getenv("CHUA_DOIS").orEmpty(); assumeTrue(dir.isNotEmpty()); val log = !System.getenv("CHUA_LOG").isNullOrEmpty()
        for (every in System.getenv("CHUA_CADA")?.split(",")?.map { it.toInt() } ?: listOf(3, 6, 12)) for (l in File(dir, "dois.txt").readLines().filter { it.isNotBlank() }) {
            val (head, right) = l.split(";"); val c = head.trim().split(" "); val w = c[1].toInt(); val h = c[2].toInt(); val src = FilmedTest.load(dir, c[0], w, h)
            fun truth(x: List<String>, who: Int) = x.filter { it.isNotBlank() }.map { val (a, b) = it.split(":"); Triple(a.toFloat(), b == "A", who) }
            val real = truth(c.drop(3), 0) + truth(right.trim().split(" "), 1)
            fun boxes(ext: String) = File(dir, c[0].replace(".yuv", ext)).readLines().associate { r -> val q = r.split(" "); q[0].toInt() to q.drop(1).filter { it.isNotBlank() }.map { b -> val v = b.split(","); Seen(when (v[0]) { "b" -> Kind.BALL; "j" -> Kind.PLAYER; else -> Kind.RIM }, v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), v[5].toFloat()) } }
            val det = boxes(".det"); val roi = boxes(".roi"); fun frame(i: Int) = Frame(w, h, src[i][0], src[i][1], src[i][2], i * 1000L / 30)
            val auto = AutoHoop(); var hoop: Hoop? = null; val men = Players()
            for (i in det.keys.sorted().filter { it % every == 0 }) { val s = Sight(frame(i), det[i]!!); if (hoop == null) hoop = auto.see(s); men.see(s, hoop ?: s.rim?.hoop()); if (hoop != null && men.ready) break }
            val e = Duo(hoop!!, frame(0), true, men) { if (log && "bola?" !in it) println("   $it") }; val got = ArrayList<Shot>(); var near = false
            // Como no app ([Looks]): recorte em volta do aro, mais rápido, quando há bola no ar; imagem inteira no resto.
            val looks = Looks(); var busy = false; var wait = -1; var free = 0
            for (i in src.indices) { if (wait >= 0 && i >= free) { e.see(if (near) Sight(frame(wait), roi[wait].orEmpty(), true) else Sight(frame(wait), det[wait].orEmpty())); wait = -1 }
                val st = e.process(frame(i)); busy = st.busy; st.finished?.let { got += it }
                if (wait < 0) { val t = i * 1000L / 30; val q = looks.next(t, busy)
                    if (q == Looks.What.FULL && i % 3 == 0 || q == Looks.What.NEAR && i % 2 == 0) { near = q == Looks.What.NEAR; wait = i; looks.did(t, q); free = i + max(1, if (near) every * 2 / 5 else every) } } }
            got += e.close(src.size * 1000L / 30 + 1500)
            val left = got.toMutableList(); var ok = 0; var who = 0; var res = 0; var lost = 0
            for (t in real.sortedBy { it.first }) { val m = left.filter { kotlin.math.abs((it.rimAt ?: it.endMs) / 1000f - t.first) < 1.1f }.minByOrNull { kotlin.math.abs((it.rimAt ?: it.endMs) / 1000f - t.first) + if (it.who == t.third) 0f else 1f }
                println("@@   ${t.first} j${t.third} ${if (t.second) "A" else "E"} -> " + m?.let { "j${it.who} ${it.result} ${it.rimAt}" }); if (m == null) { lost++; continue }; left -= m
                if (m.who != t.third) who++ else if ((m.result == ShotResult.MAKE) != t.second) res++ else ok++ }
            println("@@ cada $every ${c[0]}: ${real.size} lances, certos $ok, jogador trocado $who, resultado trocado $res, perdidos $lost, a mais ${left.map { "j${it.who} ${it.result} ${it.rimAt}" }}")
        }
    }
}
