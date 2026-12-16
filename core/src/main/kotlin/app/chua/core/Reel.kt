package app.chua.core

/**
 * Corta da gravação o tempo em que nada acontece: de cada arremesso fica desde [pre] antes de a bola sair da mão
 * até [post] depois do resultado. Os pedaços já codificados esperam aqui até se saber se interessam, porque só
 * depois do lance se descobre quando ele começou. Tempos em microssegundos.
 */
class Reel<T>(private val pre: Long = 2_000_000, private val post: Long = 2_000_000, private val hold: Long = 12_000_000, private val write: (T, Long) -> Unit) {
    private class Bit<T>(val data: T, val us: Long, val key: Boolean)
    private val q = ArrayDeque<Bit<T>>()
    private var from = 0L; private var to = -1L; private var want = false; private var writing = false
    private var joined = false; private var shift = 0L; private var last = -1L
    var count = 0; private set
    /** Trechos separados que entraram no vídeo. */ var parts = 0; private set

    fun add(data: T, us: Long, key: Boolean) { q.addLast(Bit(data, us, key)); pump() }
    fun shot(start: Long, end: Long) { from = start - pre; to = maxOf(to, end + post); want = true; pump() }

    private fun pump() {
        while (q.isNotEmpty()) {
            if (writing) { if (q.first().us > to) { writing = false; continue }; put(q.removeFirst()); continue }
            if (want && q.last().us >= from) { want = false
                val k = q.indexOfLast { it.key && it.us <= from }
                // O trecho anterior ainda emenda neste: segue sem corte.
                if (k < 0 && joined) { writing = true; continue }
                val at = if (k >= 0) k else q.indexOfFirst { it.key }; if (at < 0) return
                repeat(at) { q.removeFirst() }; shift = (if (last < 0) 0 else last + 33_000) - q.first().us; writing = true; parts++; continue }
            val next = (1 until q.size).firstOrNull { q[it].key } ?: return
            if (q.last().us - q[next].us < hold) return
            repeat(next) { q.removeFirst() }; joined = false
        }
    }
    private fun put(b: Bit<T>) { if (parts == 0) parts = 1; val t = maxOf(b.us + shift, last + 1000); write(b.data, t); last = t; joined = true; count++ }
}
