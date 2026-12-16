package app.chua.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class Kind { BALL, PLAYER, RIM }

/** Algo reconhecido pelo modelo de visão, em pixels do quadro. */
class Seen(val kind: Kind, val score: Float, val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
    val w get() = x1 - x0; val h get() = y1 - y0; val cx get() = (x0 + x1) / 2
    /** A caixa do aro inclui a rede: a boca fica no alto, e a altura ajuda quando a largura pega um pedaço do suporte. */
    fun hoop() = Hoop(cx, y0 + .1f * h, min(.85f * w, .86f * h))
}

/** Tudo o que foi reconhecido num quadro. */
class Sight(val f: Frame, val all: List<Seen>, /** Só o recorte em volta do aro foi olhado. */ val near: Boolean = false) {
    private val seen = all.filter { it.kind == Kind.RIM && it.score >= .4f && it.w / it.h in .4f..2.2f }
    /** Aro cortado pela borda da imagem: existe, mas não serve para medir. */
    private fun cut(s: Seen) = s.x0 < 3f || s.y0 < 2f || s.x1 > f.w - 3f || s.y1 > f.h - 2f || s.w / s.h < .55f
    private val rims = seen.filterNot(::cut)
    val partial get() = rims.isEmpty() && seen.isNotEmpty()
    /** O aro principal: entre vários, o maior, porque ginásio costuma ter outras tabelas ao fundo. */
    val rim get() = rims.maxByOrNull { it.score * it.hoop().w }
    /** O aro que tem o tamanho do que já estava sendo seguido. */
    fun rimLike(w: Float) = rims.filter { it.hoop().w / w in .62f..1.6f }.maxByOrNull { it.score }
    val ball get() = all.filter { it.kind == Kind.BALL }.maxByOrNull { it.score }
    val players get() = all.filter { it.kind == Kind.PLAYER }
}

/** Decide quando o aro visto pelo modelo é confiável para começar a contar sem ninguém marcar nada. */
class AutoHoop {
    private val last = ArrayDeque<Pair<Seen, Frame>?>()
    /** Devolve o aro quando ele aparece em 2 dos últimos 4 quadros analisados, com tamanho parecido. Um engano aqui custa pouco: o motor troca de lugar se o modelo apontar outro aro. */
    fun see(s: Sight): Hoop? {
        last.addLast(s.rim?.let { it to s.f }); while (last.size > 4) last.removeFirst()
        val now = last.last()?.first ?: return null; val hoop = now.hoop(); if (now.score < .5f || hoop.w < 9f) return null
        val same = last.filterNotNull().map { it.first.hoop().w }.filter { abs(it - hoop.w) < .3f * max(it, hoop.w) }.sorted()
        return if (same.size >= 2) hoop.copy(w = same[same.size / 2]) else null
    }
}
