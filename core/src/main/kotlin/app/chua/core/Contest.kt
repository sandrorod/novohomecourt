package app.chua.core

/** Desafio de 3 pontos: cinco carrinhos de cinco bolas. A última de cada carrinho, a bola de ouro, vale 2. */
object Contest {
    const val RACKS = 5; const val BALLS = 5; const val MAX = RACKS * (BALLS + 1)
    fun gold(i: Int) = i % BALLS == BALLS - 1
    fun worth(i: Int) = if (gold(i)) 2 else 1
    fun score(made: List<Boolean>) = made.withIndex().sumOf { (i, m) -> if (m) worth(i) else 0 }
    /** Pontos de cada carrinho já começado. */
    fun racks(made: List<Boolean>) = made.chunked(BALLS).map { score(it) }
}
