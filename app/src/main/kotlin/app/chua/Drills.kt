package app.chua

import app.chua.core.Mode
import app.chua.core.Pt
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Pontos da quadra, em fração da meia quadra vista de cima (aro em cima). */
enum class Spot(val label: String, val points: Int, val x: Float, val y: Float) {
    PAINT("Garrafão", 2, .50f, .25f),
    FREE("Lance livre", 2, .50f, .445f),
    MID_L("Meia esquerda", 2, .23f, .32f),
    MID_R("Meia direita", 2, .77f, .32f),
    CORNER_L("Zona morta esquerda", 3, .05f, .15f),
    WING_L("Ala esquerda", 3, .15f, .55f),
    TOP("Topo", 3, .50f, .71f),
    WING_R("Ala direita", 3, .85f, .55f),
    CORNER_R("Zona morta direita", 3, .95f, .15f);
    companion object {
        /** Zona de um ponto da quadra em metros a partir do aro (x positivo = esquerda de quem olha a cesta), pelas linhas da FIBA. */
        fun at(p: Pt): Spot { val left = p.x > 0; val side = abs(p.x)
            val three = if (p.y < 1.415f) side > 6.6f else hypot(p.x, p.y) > 6.75f
            return if (three) { if (p.y < 2.2f) (if (left) CORNER_L else CORNER_R) else if (atan2(side, p.y) > .47f) (if (left) WING_L else WING_R) else TOP }
            else if (side < 2.45f) (if (p.y < 3.4f) PAINT else FREE) else if (left) MID_L else MID_R }
    }
}

enum class Group(val title: String, val about: String) {
    FALL("Objetos em movimento", "Só a mão conta. Pegue antes de chegar ao chão"), BALL("Drible", "Toque nos alvos sem parar de driblar"), SHOOT("Arremesso", "Conta acertos e erros sozinho"),
    MOVE("Agilidade e reação", "Sem bola, em qualquer sala"), MIND("Mente rápida", "Pense e se mexa ao mesmo tempo")
}

/**
 * Um treino. Encerra quando atinge qualquer limite definido.
 * [mode] nulo = arremesso. [route] troca o ponto da quadra sozinho a cada [perSpot] arremessos.
 * [stars]: pontos para 1, 2 e 3 estrelas (no arremesso, cestas).
 */
data class Drill(
    val id: String, val name: String, val about: String, val group: Group, val mode: Mode? = null,
    val seconds: Int? = null, val shots: Int? = null, val makes: Int? = null, val endOnMiss: Boolean = false,
    val route: List<Spot> = emptyList(), val perSpot: Int = 0, val duel: Boolean = false,
    val steps: List<String> = emptyList(), val stars: List<Int> = emptyList(), val hard: Int = 1,
) {
    val length get() = when { seconds != null -> "$seconds s"; makes != null -> "$makes cestas"; mode == Mode.JUMP -> "$shots saltos"; mode == Mode.SURVIVE -> "3 vidas"; shots != null -> if (duel) "10 + 10" else "$shots bolas"; endOnMiss -> "Até errar"; else -> "Livre" }
    fun starsFor(v: Float) = stars.count { v >= it }
}

object Drills {
    val shooting = listOf(
        Drill("livre", "Arremesso livre", "Sem limite. Conta acertos e erros até você parar.", Group.SHOOT),
        Drill("minuto", "Um minuto", "Quantas cestas você faz em 60 segundos?", Group.SHOOT, seconds = 60, stars = listOf(4, 8, 13)),
        Drill("lance_livre", "Lances livres", "10 arremessos da linha, com calma.", Group.SHOOT, shots = 10, route = listOf(Spot.FREE), perSpot = 10, stars = listOf(4, 6, 8)),
        Drill("volta", "Volta ao arco", "5 bolas de cada um dos 5 pontos da linha de 3.", Group.SHOOT, shots = 25,
            route = listOf(Spot.CORNER_L, Spot.WING_L, Spot.TOP, Spot.WING_R, Spot.CORNER_R), perSpot = 5, stars = listOf(6, 11, 16), hard = 3),
        Drill("meia", "Meia distância", "5 bolas de cada um de 4 lugares dentro do arco.", Group.SHOOT, shots = 20,
            route = listOf(Spot.MID_L, Spot.PAINT, Spot.FREE, Spot.MID_R), perSpot = 5, stars = listOf(6, 10, 14), hard = 2),
        Drill("vinte", "Vinte cestas", "Só termina quando entrarem 20. Vale o tempo.", Group.SHOOT, makes = 20, hard = 2),
        Drill("sem_errar", "Sem errar", "O primeiro erro encerra. Até onde vai a sequência?", Group.SHOOT, endOnMiss = true, stars = listOf(3, 6, 10), hard = 3),
        Drill("duelo", "Duelo", "Dois jogadores, um arremesso de cada vez, 10 para cada.", Group.SHOOT, shots = 20, duel = true),
    )
    private fun move(id: String, name: String, about: String, g: Group, m: Mode, sec: Int, stars: List<Int>, hard: Int, vararg steps: String) = Drill(id, name, about, g, m, seconds = sec, stars = stars, hard = hard, steps = steps.toList())
    val body = listOf(
        move("chuva", "Chuva de bolas", "As bolas caem em velocidades diferentes. Pegue com a mão antes do chão.", Group.FALL, Mode.CATCH, 60, listOf(150, 300, 480), 1,
            "Leve a mão até a bola. Braço, corpo e cabeça não contam.", "Quanto mais alto você pegar, mais vale. A estrela cai rápido e vale 15.", "Do nível 2 em diante caem bombas: tocar nelas tira 5 pontos."),
        Drill("sobrevivencia", "Sobrevivência", "Três vidas. Cada bola que chega ao chão leva uma.", Group.FALL, Mode.SURVIVE, stars = listOf(150, 350, 650), hard = 3,
            steps = listOf("Pegue todas as bolas com as mãos.", "A cada 8 bolas o nível sobe e tudo cai mais rápido.", "Bola no chão ou bomba tocada custa uma vida. Acaba na terceira.")),
        move("corte", "Corte no ar", "As bolas sobem em arco. Corte com a mão antes que voltem.", Group.FALL, Mode.SLICE, 60, listOf(140, 280, 450), 2,
            "As bolas saltam de baixo, em grupos.", "Passe a mão rápido por elas. Duas seguidas dão bônus.", "Não corte as bombas."),
        move("mao_certa", "Mão certa", "Azul só com a esquerda, verde só com a direita.", Group.FALL, Mode.COLORS, 60, listOf(140, 280, 450), 2,
            "E, em azul, é da mão esquerda. D, em verde, é da direita.", "Pegue antes de chegar ao chão.", "Pegar com a mão trocada tira 3 pontos."),
        move("desvio", "Desvie", "Blocos caem em cima de você. Saia de baixo e pegue as estrelas.", Group.FALL, Mode.DODGE, 60, listOf(60, 120, 190), 2,
            "Mova os pés para o bloco não acertar a cabeça nem o tronco.", "Cada bloco desviado vale 3 pontos.", "Pegue as estrelas com a mão: valem 15."),
        move("bola_maluca", "Bola maluca", "As bolas quicam pelas bordas da tela. Pegue antes que fujam.", Group.FALL, Mode.BOUNCE, 60, listOf(150, 320, 520), 1,
            "As bolas batem nas bordas e mudam de direção.", "Antecipe o caminho e toque com a mão.", "A cada 8 toques elas ficam mais rápidas e mais numerosas."),
        move("chuva_drible", "Chuva com drible", "Drible com uma mão e pegue as bolas que caem com a outra.", Group.BALL, Mode.RAIN, 60, listOf(100, 200, 320), 3,
            "Comece a driblar.", "Só a mão livre pega as bolas que caem.", "Se parar de driblar, cada uma vale só 2."),
        move("conta_queda", "Conta em queda", "Três respostas caem. Pegue a certa antes do chão.", Group.MIND, Mode.SUMS, 60, listOf(70, 150, 240), 2,
            "A conta aparece no alto da tela.", "Toque com a mão só na resposta certa.", "Quanto mais alto pegar, mais vale. Errar tira 3 pontos."),
        move("drible_alvo", "Alvo único", "Drible com uma mão e toque no alvo com a outra.", Group.BALL, Mode.SINGLE, 60, listOf(120, 260, 420), 1,
            "Drible com uma mão, joelhos flexionados e cabeça erguida.", "Toque no alvo com a mão livre.", "Driblar mais rápido faz aparecer mais alvos. Tocar mais rápido vale mais."),
        move("alvo_duplo", "Alvo duplo", "Dois alvos, um para cada mão. Troque a bola de mão no meio.", Group.BALL, Mode.DOUBLE, 60, listOf(110, 240, 400), 2,
            "Aparecem dois alvos, um de cada lado.", "Cada alvo só aceita a mão do lado dele.", "Acerte um, faça o crossover e acerte o outro."),
        move("controle", "Controle de bola", "Crossovers largos para levar a bola até as barras de luz.", Group.BALL, Mode.CONTROL, 45, listOf(120, 240, 380), 1,
            "Uma barra acende na lateral da tela.", "Leve a bola até ela com um crossover largo.", "A barra troca de lado a cada toque e fica mais longe."),
        move("crossover", "Crossover turbo", "Toque no alvo azul e ganhe 3 segundos para trocar de mão sem parar.", Group.BALL, Mode.CROSS, 60, listOf(70, 150, 260), 2,
            "Toque no alvo azul com a mão livre.", "O turbo liga: cada troca de mão vale 3 pontos.", "Quando o turbo acabar, procure o próximo alvo."),
        move("hesitacao", "Hesitação", "A cor muda a cada 2 dribles. Pare no verde e toque.", Group.BALL, Mode.HESITATE, 60, listOf(60, 130, 210), 3,
            "O alvo vai de vermelho a amarelo e verde, a cada 2 dribles.", "No verde, segure o drible e toque com a mão livre.", "Tocar em outra cor tira pontos."),
        move("misto", "Tudo misturado", "Os cinco desafios de drible, trocando a cada 12 segundos.", Group.BALL, Mode.MIX, 60, listOf(110, 230, 380), 3,
            "O desafio muda a cada 12 segundos.", "O nome do próximo aparece na tela e é falado.", "Não pare de driblar nas trocas."),
        move("ritmo", "Ritmo máximo", "Quantos dribles você dá em 60 segundos?", Group.BALL, Mode.RHYTHM, 60, listOf(90, 130, 170), 1,
            "Drible baixo e rápido, com qualquer mão.", "Cada drible vale 1 ponto.", "Mantenha as mãos e os joelhos na imagem."),
        move("reflexo", "Reação", "Toque nos alvos assim que aparecerem.", Group.MOVE, Mode.REACT, 45, listOf(120, 240, 360), 1,
            "Use qualquer uma das mãos.", "Quanto antes tocar, mais pontos.", "A cada 8 toques o nível sobe e os alvos encolhem."),
        Drill("reflexo_duelo", "Duelo de reação", "Dois jogadores, tela dividida. Quem toca mais?", Group.MOVE, Mode.REACT, seconds = 45, duel = true, hard = 2,
            steps = listOf("Deite o celular, para caberem dois.", "Cada jogador fica numa metade da imagem.", "Cada um toca os alvos do seu lado.")),
        move("lateral", "Deslize defensivo", "De um lado ao outro, na base de defesa.", Group.MOVE, Mode.SLIDE, 30, listOf(8, 14, 20), 1,
            "Fique na base de defesa, no meio da imagem.", "Deslize até o cone de um lado e volte até o outro.", "Não cruze os pés."),
        move("partida", "Arranque lateral", "Reaja à seta e exploda para o lado certo.", Group.MOVE, Mode.SPLIT, 45, listOf(50, 100, 150), 2,
            "Comece no meio, com um pulinho.", "Quando a seta acender, arranque para o lado dela.", "Volte ao centro para receber a próxima."),
        move("barreiras", "Barreiras", "Passe por cima das barreiras de luz sem encostar.", Group.MOVE, Mode.HURDLE, 45, listOf(50, 100, 160), 2,
            "Apareça de corpo inteiro, com os pés na imagem.", "Vá de um lado ao outro, erguendo os pés sobre cada barreira.", "Arrastar o pé derruba a barreira e tira pontos."),
        Drill("salto", "Salto vertical", "Cinco saltos. Vale o mais alto.", Group.MOVE, Mode.JUMP, shots = 5, stars = listOf(25, 40, 55),
            steps = listOf("Apoie o celular no chão ou num banco.", "Apareça da cabeça aos pés e fique parado um instante.", "Salte o mais alto que puder, cinco vezes.")),
        move("conta", "Conta rápida", "Resolva a conta e toque na resposta.", Group.MIND, Mode.MATH, 60, listOf(70, 150, 240), 1,
            "A conta aparece no alto da tela.", "Segure a mão um instante sobre a resposta certa.", "Errar tira 3 pontos. Quer mais difícil? Faça driblando."),
        move("soletrar", "Soletrar", "Monte a palavra tocando nas letras na ordem.", Group.MIND, Mode.SPELL, 60, listOf(60, 130, 210), 2,
            "A palavra é falada em voz alta.", "Toque na próxima letra entre as três opções.", "Completar a palavra dá 10 pontos de bônus."),
    )
    val all = shooting + body
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: shooting.first()
}
