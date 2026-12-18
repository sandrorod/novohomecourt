package app.chua

/** Tipo de conta. Grátis: um teste de arremessos e um exercício de cada série por semana. */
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
