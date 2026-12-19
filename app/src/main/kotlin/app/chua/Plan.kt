package app.chua

/** Tipo de conta. Grátis: um teste de arremessos e um exercício de cada categoria a cada 7 dias. */
enum class Tier { FREE, PRO, TEAM }

/**
 * Plano da conta, como o servidor mandou da última vez. Vencido, ainda vale por [GRACE_DAYS] dias de carência;
 * depois a conta volta a ser grátis, sem perder o histórico.
 */
data class Plan(val tier: Tier = Tier.FREE, val seats: Int = 1, val until: Long = 0L, val name: String = "Grátis") {
    val graceUntil: Long get() = until + GRACE_DAYS * DAY
    /** O tipo que vale agora, já contando a carência. */
    fun tierAt(t: Long = System.currentTimeMillis()): Tier = if (tier != Tier.FREE && t <= graceUntil) tier else Tier.FREE
    /** Vencido, mas ainda na carência. */
    fun late(t: Long = System.currentTimeMillis()) = tier != Tier.FREE && t > until && t <= graceUntil
    fun write() = "${tier.name}|$seats|$until|$name"
    companion object {
        const val GRACE_DAYS = 3
        const val DAY = 86_400_000L
        fun read(s: String?): Plan = s?.split("|")?.takeIf { it.size >= 4 }?.let {
            Plan(Tier.entries.firstOrNull { t -> t.name == it[0] } ?: Tier.FREE, it[1].toIntOrNull() ?: 1, it[2].toLongOrNull() ?: 0L, it.drop(3).joinToString("|"))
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

/** Plano à venda. [link]: checkout do plano individual; [links]: um checkout por número de jogadores. */
data class Offer(val id: String, val name: String, val team: Boolean, val per: String, val cents: Int, val each: Int = 0, val link: String? = null, val links: Map<Int, String> = emptyMap()) {
    fun price(n: Int) = if (team) cents + each * n else cents
    fun url(n: Int) = if (team) links[n] else link
    companion object {
        /** Os mesmos preços da página, para a tela abrir mesmo sem internet. */
        val all = listOf(Offer("pro_mensal", "Pro Mensal", false, "mês", 2980), Offer("pro_anual", "Pro Anual", false, "ano", 27980),
            Offer("time_mensal", "Time Mensal", true, "mês", 1990, 590), Offer("time_anual", "Time Anual", true, "ano", 17980, 3990))
    }
}
