package app.chua

/** Tipo de conta. Grátis: um teste de arremessos e um exercício de cada categoria a cada 7 dias. */
enum class Tier { FREE, PRO, TEAM }

/**
 * Plano da conta, como o servidor mandou da última vez. Vencido, ainda vale até [grace], que o servidor manda (sem ela, [GRACE_DAYS] dias);
 * depois a conta volta a ser grátis, sem perder o histórico.
 */
data class Plan(val tier: Tier = Tier.FREE, val seats: Int = 1, val until: Long = 0L, val name: String = "Grátis", val grace: Long = 0L) {
    val graceUntil: Long get() = if (grace >= until && grace > 0) grace else until + GRACE_DAYS * DAY
    /** O tipo que vale agora, já contando a carência. */
    fun tierAt(t: Long = System.currentTimeMillis()): Tier = if (tier != Tier.FREE && t <= graceUntil) tier else Tier.FREE
    /** Vencido, mas ainda na carência. */
    fun late(t: Long = System.currentTimeMillis()) = tier != Tier.FREE && t > until && t <= graceUntil
    /** Plano dado sem data para acabar. */
    val forever: Boolean get() = until >= FOREVER
    fun write() = "${tier.name}|$seats|$until|$name|$grace"
    companion object {
        const val GRACE_DAYS = 3
        const val DAY = 86_400_000L
        /** Ano 2900: o servidor marca o vitalício com uma data além desta. */
        const val FOREVER = 29_348_006_400_000L
        fun read(s: String?): Plan = s?.split("|")?.takeIf { it.size >= 4 }?.let {
            Plan(Tier.entries.firstOrNull { t -> t.name == it[0] } ?: Tier.FREE, it[1].toIntOrNull() ?: 1, it[2].toLongOrNull() ?: 0L, it[3], it.getOrNull(4)?.toLongOrNull() ?: 0L)
        } ?: Plan()
    }
}

/** Por que um treino não pode começar. [until]: quando libera de novo; nulo se não depende do tempo. [choose]: falta escolher o atleta. */
data class Block(val text: String, val until: Long?, val choose: Boolean = false, /** O prazo é do técnico, não do plano. */ val coach: Boolean = false)

/** Quanto falta, em dias e horas; no último dia, em horas e minutos. */
fun waitText(ms: Long): String {
    val min = maxOf(1L, (ms + 59_999) / 60_000); val d = min / 1440; val h = min % 1440 / 60; val m = min % 60
    fun n(v: Long, one: String, many: String) = "$v ${if (v == 1L) one else many}"
    return if (d > 0) n(d, "dia", "dias") + (if (h > 0) " e " + n(h, "hora", "horas") else "") else if (h > 0) n(h, "hora", "horas") + (if (m > 0) " e $m min" else "") else "$m min"
}

/** Plano à venda. [packs]: valor de cada pacote de jogadores, somado ao plano; [link]: checkout do plano individual; [links]: um checkout por pacote. */
data class Offer(val id: String, val name: String, val team: Boolean, val per: String, val cents: Int, val packs: Map<Int, Int> = emptyMap(), val link: String? = null, val links: Map<Int, String> = emptyMap()) {
    fun price(n: Int) = cents + (packs[n] ?: 0)
    fun url(n: Int) = if (team) links[n] else link
    companion object {
        /** Pacotes de jogadores por mês, em centavos. No ano, paga 10 meses. */
        private val PACKS = mapOf(5 to 6450, 10 to 12500, 20 to 23800, 30 to 33000, 40 to 42000, 50 to 49500)
        /** Os mesmos preços da página, para a tela abrir mesmo sem internet. */
        val all = listOf(Offer("pro_mensal", "Pro Mensal", false, "mês", 1990), Offer("pro_anual", "Pro Anual", false, "ano", 19900),
            Offer("time_mensal", "Time Mensal", true, "mês", 3990, PACKS), Offer("time_anual", "Time Anual", true, "ano", 39900, PACKS.mapValues { it.value * 10 }))
    }
}

/**
 * A hora de verdade, aprendida do servidor: adiantar ou atrasar o relógio do celular não muda o limite do plano grátis.
 * Sem ter falado com o servidor desde que o celular ligou, vale o relógio do aparelho.
 */
object TrueTime {
    /** Hora do servidor menos o tempo desde que o celular ligou. */ @Volatile var gap: Long? = null
    fun now(): Long = gap?.let { it + android.os.SystemClock.elapsedRealtime() } ?: System.currentTimeMillis()
}
