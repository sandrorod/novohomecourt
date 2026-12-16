package app.chua.core
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Vídeo inteiro sem marcar nada: as caixas do modelo vêm de arquivos .det feitos fora do app, com o atraso do celular. */
class AutoTest {
    @Test fun auto() {
        val dir = System.getenv("CHUA_AUTO").orEmpty(); assumeTrue(dir.isNotEmpty()); val log = !System.getenv("CHUA_LOG").isNullOrEmpty()
        val every = System.getenv("CHUA_CADA")?.toInt() ?: 6; val late = System.getenv("CHUA_ATRASO")?.toInt() ?: 5
        for (fps in System.getenv("CHUA_FPS")?.split(",")?.map { it.toInt() } ?: listOf(30)) for (l in File(dir, "auto.txt").readLines().filter { it.isNotBlank() && System.getenv("CHUA_SO").let { o -> o.isNullOrEmpty() || it.startsWith(o) } }) {
            val c = l.split(" "); if (!File(dir, c[0]).exists()) { println("@@ FALTA ${c[0]}"); continue }; val w = c[1].toInt(); val h = c[2].toInt(); val src = FilmedTest.load(dir, c[0], w, h)
            val det = File(dir, c[0].replace(".yuv", ".det")).readLines().associate { r -> val q = r.split(" "); q[0].toInt() to q.drop(1).map { b -> val v = b.split(","); Seen(when (v[0]) { "b" -> Kind.BALL; "j" -> Kind.PLAYER; else -> Kind.RIM }, v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), v[5].toFloat()) } }
            var e: ShotEngine? = null; val auto = AutoHoop(); var got = ""; var seen = 0; var n = 0; val shots = ArrayList<Shot>(); var view: CourtView? = null; var tries = 0; var ms = 0L; var start = -1; var lastTry = -99; var fed = -1
            fun frame(i: Int) = Frame(w, h, src[i][0], src[i][1], src[i][2], i * 1000L / 30)
            // Como no app: num vídeo, primeiro procura o aro e depois conta desde o começo.
            for (i in det.keys.sorted().filter { it % every == 0 }) { val f = frame(i); auto.see(Sight(f, det[i]!!))?.let { hp -> e = ShotEngine(hp, f, guided = true) { if (log) println("   $it") }; start = i }; if (e != null) break }
            val quick = System.getenv("CHUA_RAPIDO")?.toInt() ?: 3; var busy = false; val place = Placer(true); val where = ArrayList<Pair<Shot, Pt?>>(); var cuts = 0; val views = ArrayList<CourtView>()
            var k = 0f; while (k < src.size) { val i = k.toInt(); k += 30f / fps; n++
                val at = i - late; val z = at / 3 * 3; if (z >= 0 && z - fed >= (if (busy) quick else every)) det[z]?.let { b -> fed = z; val s = Sight(frame(z), b); place.see(s)
                    val eng = e; if (eng == null) auto.see(s)?.let { hp -> e = ShotEngine(hp, s.f, guided = true) { if (log) println("   $it") }; start = i } else eng.see(s)
                    val r = s.rim; if (r != null && (view?.score ?: 0f) < .8f && i - lastTry > 24 && e != null) { lastTry = i; tries++; val t = System.nanoTime(); Courts.fit(s.f, s.players, r.hoop())?.let { v -> if (log) println("   quadra %.2f em %.1f,%.1f,%.1f f=%.2f giro=%.0f".format(v.score, v.x, v.y, v.z, v.f / maxOf(w, h), Math.toDegrees(v.turn.toDouble()))); if (v.score > (view?.score ?: 0f)) view = v }; ms += (System.nanoTime() - t) / 1000000 } }
                val st = e?.process(frame(i)) ?: continue; busy = st.busy; if (st.cuts != cuts) { cuts = st.cuts; view = null }; if (st.hoopSeen) seen++; if (log) println("  q$i aro %.1f,%.1f %.1f %b".format(st.hoop.cx, st.hoop.cy, st.hoop.w, st.hoopSeen)); st.finished?.let { shots += it; where += it to it.from?.let { q -> place.locate(q, w, h, 1f, view) }; if (log) it.arc.let { a -> println("   ARCO " + a.joinToString(" ") { p -> "%d:%.1f,%.1f".format(p.tMs, (p.x - st.hoop.cx) / st.hoop.w, (p.y - st.hoop.cy) / st.hoop.w) }) }; got += (if (it.result == ShotResult.MAKE) "A" else "E") + "@%.1fs ".format(i / 30f) } }
            // Como no app: no fim do vídeo espera parado no último quadro.
            e?.let { g -> for (j in 1..45) { val f = frame(src.size - 1); g.process(Frame(f.w, f.h, f.y, f.u, f.v, f.tMs + j * 33L)).finished?.let { shots += it; got += (if (it.result == ShotResult.MAKE) "A" else "E") + "@cauda " } } }
            for ((s, p) in where) println("@@   %.1fs %s voo=%s h=%.0f aro=%.1f -> %s".format(s.startMs / 1000f, s.result, s.from?.airMs, s.from?.h ?: 0f, s.from?.hoop?.w ?: 0f, p?.let { "x=%.1f y=%.1f dist=%.1f".format(it.x, it.y, kotlin.math.hypot(it.x, it.y)) }))
            e?.flush(src.size * 1000L / 30 + 1500)?.let { shots += it; got += (if (it.result == ShotResult.MAKE) "A" else "E") + "@fim " }
            val v = view; println("@@ %d q/s %-8s esperado=%-3s obtido=%-18s começou %.1fs aro %d%% quadra %.2f (%d x %d ms) câmera %s".format(fps, c[0], c[3], got, start / 30f, 100 * seen / n, v?.score ?: 0f, tries, ms / maxOf(1, tries), v?.let { "%.1f,%.1f,%.1f".format(it.x, it.y, it.z) }))
        }
    }
}
