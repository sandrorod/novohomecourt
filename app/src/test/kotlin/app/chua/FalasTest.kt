package app.chua

import app.chua.core.Cue
import app.chua.core.Hand
import app.chua.core.MoveGame
import app.chua.core.Show
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import app.chua.core.Part as Beat

/**
 * Todas as frases fixas que o app fala, para as vozes gravadas (servidor/vozes/falas.txt). Frase nova ou mudada precisa ser gravada:
 * este teste escreve a lista de hoje em app/build/falas.txt e acusa o que falta na do servidor. Sem gravação, o app usa a voz do celular.
 */
class FalasTest {
    private fun frases(): List<String> { val f = LinkedHashSet<String>(); fun add(t: String) { f += t.replace(Regex("\\s+"), " ").trim() }
        add("Bora treinar! Cinco arremessos de cada lugar. Valendo!")
        for (d in Drills.all) d.warm?.parts?.let { p -> p.indices.forEach { add(p.said(it)) } }
        add("Exercício concluído."); add("Aquecimento concluído.")
        Spot.entries.forEach { add(it.label) }
        MoveGame.VOICE.values.forEach(::add); add("abre"); add("fecha"); add("Crossover!"); MoveGame.NAMES.values.forEach(::add); MoveGame.WORDS.forEach { add(it.lowercase()) }; Cue.entries.forEach { add(it.text.lowercase()) }
        val alturas = listOf(Hand.R, Hand.L).flatMap { h -> (0..2).map { Beat(h, it, false, 0).name } }
        alturas.forEach { add("$it. Joelhos dobrados. Vai!") }; alturas.forEach { add("Descanse. Depois, ${it.lowercase()}") }
        add("Empate")
        for (d in Drills.all + Drills.closed) add(d.spoken())
        Show.Ask.entries.forEach { add(it.voice) }; ShootGame.TALK.forEach(::add)
        for (n in 5..90) add("$n centímetros"); for (n in 5..90) add("Melhor salto, $n centímetros")
        // Voz de apoio: incentivo, correção e enquadramento.
        Cheer.ALL.forEach(::add); app.chua.core.Fix.entries.forEach { add(it.voice) }; Aim.ALL.forEach { add(it.voice) }; add(Aim.READY)
        return f.toList() }

    @Test fun todasGravadas() { val l = frases(); File("build/falas.txt").apply { parentFile.mkdirs() }.writeText(l.joinToString("\n"))
        val gravadas = File("../servidor/vozes/falas.txt").takeIf { it.exists() }?.readLines()?.toSet() ?: emptySet()
        val falta = l.filter { it !in gravadas }; assertTrue("${falta.size} frases sem gravação:\n" + falta.take(20).joinToString("\n"), falta.isEmpty()) }
}
