package app.chua

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.chua.core.AutoHoop
import app.chua.core.CourtView
import app.chua.core.Courts
import app.chua.core.Frame
import app.chua.core.Hoop
import app.chua.core.Looks
import app.chua.core.Sight
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Olha a cena em segundo plano: aro, bola e jogadores várias vezes por segundo e, com calma, as linhas da quadra. */
class Eyes(ctx: Context, /** Procura as linhas da quadra: só quando importa de onde saiu a bola. */ private val lines: Boolean = true, private val onCourt: () -> Unit) {
    private val vision = Vision(ctx); private val ready = ConcurrentLinkedQueue<Sight>()
    private val fitter = Executors.newSingleThreadExecutor { Thread(it).apply { priority = 4 } }; private val fitting = AtomicBoolean(false)
    @Volatile private var closed = false; @Volatile private var fitAt = 0L; /** Descanso entre buscas das linhas: num celular lento elas não podem roubar o tempo da contagem. */ @Volatile private var rest = 1200L; @Volatile private var viewAt = 0L; @Volatile private var era = 0
    private val looks = Looks(); private var auto = AutoHoop(); private var steady: Hoop? = null; private var since = 0L
    var sight by mutableStateOf<Sight?>(null); private set
    /** Onde a câmera está em relação à quadra; nulo até as linhas serem reconhecidas com segurança. */
    var court by mutableStateOf<CourtView?>(null); private set
    val broken get() = vision.broken

    /** Manda um quadro para análise, quando for hora: a imagem toda de vez em quando e, no meio, só o recorte em volta do aro [h]. */
    fun offer(f: Frame, busy: Boolean = false, h: Hoop? = null) { if (vision.busy) return
        var w = looks.next(f.tMs, busy && h != null); if (w == Looks.What.NONE) return; if (w == Looks.What.NEAR && h == null) { if (f.tMs - looks.last < 190) return; w = Looks.What.FULL }
        if (vision.offer(f, if (w == Looks.What.NEAR) Looks.around(h!!, f.w, f.h) else null) { ready += it; if (!it.near) { sight = it; fit(it) } }) looks.did(f.tMs, w) }
    /** Vídeo da galeria: espera a olhada em andamento, por no máximo [maxMs]. Assim o motor recebe sempre as mesmas olhadas nos mesmos quadros, e o resultado não depende da velocidade do celular. */
    fun catchUp(maxMs: Long) { val end = SystemClock.elapsedRealtime() + maxMs; while (vision.busy && !closed && SystemClock.elapsedRealtime() < end) Thread.sleep(3) }
    /** O que ainda estava sendo olhado, esperando no máximo [maxMs]. */
    fun rest(maxMs: Long): List<Sight> { val end = SystemClock.elapsedRealtime() + maxMs; while (vision.busy && !closed && SystemClock.elapsedRealtime() < end) Thread.sleep(3); return ArrayList<Sight>().also { l -> drain { l += it } } }
    fun now(f: Frame): Sight? = vision.see(f)?.also { sight = it; fit(it) }
    fun drain(each: (Sight) -> Unit) { while (true) each(ready.poll() ?: return) }

    /** Aro confiável neste quadro e há quanto tempo ele está no mesmo lugar. */
    fun hoop(s: Sight): Pair<Hoop, Long>? { val h = auto.see(s) ?: return null; val b = steady
        if (b == null || kotlin.math.hypot(b.cx - h.cx, b.cy - h.cy) > .7f * h.w || h.w / b.w !in .7f..1.4f) { steady = h; since = s.f.tMs }
        return h to s.f.tMs - since }
    /** A imagem mudou de forma ou de aproximação: tudo o que se sabia da cena deixa de valer. */
    @Synchronized fun reset() { era++; best = null; ready.clear(); auto = AutoHoop(); steady = null; court = null; sight = null; looks.reset(); fitAt = 0L }

    /** Corte no vídeo: a câmera está em outro lugar, então as linhas da cena anterior não servem mais. */
    @Synchronized fun cut() { era++; best = null; court = null }

    /** Enquanto espera a vez, guarda o quadro mais nítido: com a câmera virando, as linhas borram. */
    private var best: Sight? = null; private var bestClear = 0f
    private fun clear(f: Frame): Float { var n = 0; var m = 0L; var y = f.h / 3; while (y < f.h) { var x = 2; val o = y * f.w; while (x < f.w - 2) { m += kotlin.math.abs((f.y[o + x + 1].toInt() and 255) - (f.y[o + x - 1].toInt() and 255)); n++; x += 3 }; y += 3 }; return m / n.toFloat() }

    @Synchronized private fun fit(now: Sight) {
        if (!lines || now.rim == null) return; val q = clear(now.f); if (best == null || q > bestClear) { best = now; bestClear = q }
        val s = best!!; val rim = s.rim!!; val t = SystemClock.elapsedRealtime(); val c = court
        // Depois de bem reconhecida, confere de vez em quando se o celular não foi mudado de lugar.
        if (closed || t - fitAt < (if (c != null && c.score >= .8f) 20_000L else rest) || !fitting.compareAndSet(false, true)) return
        val e = era; best = null
        fitter.execute { try {
            val v = Courts.fit(s.f, s.players, rim.hoop()) { !closed && e == era }; val b = court
            if (BuildConfig.TEST) android.util.Log.d("Chua", "quadra ${v?.score} em ${SystemClock.elapsedRealtime() - t} ms")
            if (v != null && !closed && e == era && v.score >= Courts.GOOD && (b == null || v.score > b.score - if (SystemClock.elapsedRealtime() - viewAt > 15_000) .08f else 0f)) { court = v; viewAt = SystemClock.elapsedRealtime(); onCourt() }
        } catch (_: Exception) { } finally { fitAt = SystemClock.elapsedRealtime(); rest = ((fitAt - t) * 4).coerceIn(1200, 30_000); fitting.set(false) } }
    }
    fun settle(ms: Long) { val end = SystemClock.elapsedRealtime() + ms; while (fitting.get() && !closed && SystemClock.elapsedRealtime() < end) Thread.sleep(20) }
    fun close() { closed = true; vision.close(); fitter.shutdown() }
}
