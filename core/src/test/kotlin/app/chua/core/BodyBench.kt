package app.chua.core

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Relê, no computador, os corpos que o celular mediu. CHUA_CORPO: o registro "Corpo" da versão de prova. */
class BodyBench {
    @Test fun rele() { val f = System.getenv("CHUA_CORPO")?.let(::File); assumeTrue(f?.exists() == true)
        val shots = LinkedHashMap<Long, ArrayList<Stance>>()
        for (l in f!!.readLines()) { val v = l.substringAfter("Corpo   :", "").trim().split(" ").mapNotNull { it.toLongOrNull() }; if (v.size < 20) continue
            shots.getOrPut(v[0]) { ArrayList() } += Stance(v[1], (2 until v.size - 2 step 3).associate { v[it].toInt() to Pt(v[it + 1].toFloat(), v[it + 2].toFloat()) }) }
        val leans = ArrayList<Float>(); val all = System.getenv("CHUA_QUADROS") != null
        for ((t, l) in shots) { val r = FormReader.read(l, t, habit = FormReader.habit(leans)); r?.let { leans += it.lean }
            println("\n@@ $t ${if (r == null) "sem leitura" else "${if (r.right) "dir" else "ESQ"} ${r.lean.toInt()} nota ${r.score} " + r.at.entries.joinToString(" ") { "${it.key.name.take(3)}${it.value.tMs - t}" } + " " + r.checks.joinToString(" ") { "${it.id}=${it.text}" }}")
            if (all) { val c = FormReader.calm(l); val k = FormReader.knees(c, r?.right ?: true); fun g(a: Pt?, b: Pt?, d: Pt?) = if (a == null || b == null || d == null) "-" else "${FormReader.angle(a, b, d)?.toInt()}"
                for (s in c) { val u = s[12] ?: continue; val v = s[11] ?: continue; val torso = s[24]?.let { u.to(it) } ?: 1f; println("@@    ${s.tMs - t}  D cot ${g(s[12], s[14], s[16])} mao ${"%.1f".format((u.y - (s[16]?.y ?: 0f)) / torso)}  E cot ${g(s[11], s[13], s[15])} mao ${"%.1f".format((v.y - (s[15]?.y ?: 0f)) / torso)}  joelho D ${g(s[24], s[26], s[28])} E ${g(s[23], s[25], s[27])} conta ${k[c.indexOf(s)]?.toInt()}") } } } }
}
