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
    SHOOT("Arremesso", "A câmera conta cada cesta e cada erro"),
    WARM("Aquecimento", "Antes de treinar. O personagem mostra, e a câmera confere cada movimento"),
    CONTROL("Controle de bola", "O personagem mostra, e a câmera conta só o que sai certo"),
    DUEL("Desafios", "Dois jogadores, um contra o outro"),
    HARD("Treino intenso", "Corpo inteiro e abdominais. Só mexer os braços não conta"),
    FALL("Objetos em movimento", "Corra, agache e salte para pegar com a mão"), BALL("Drible", "Toque nos alvos sem parar de driblar"),
    MOVE("Agilidade e reação", "Pernas rápidas, sem bola"), MIND("Mente rápida", "Pense enquanto corre de um lado ao outro")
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
    /** Os dois jogadores arremessam ao mesmo tempo, cada um com a sua bola. */ val both: Boolean = false,
    /** 1 contra 1: uma bola para os dois. Cesta de dentro vale 1 e de fora do arco, 2. */ val versus: Boolean = false, /** Pontos que encerram o 1 contra 1; nulo = até parar. */ val target: Int? = null,
    /** Desafio de 3 pontos: vale a soma dos carrinhos, com a bola de ouro valendo 2. */ val contest: Boolean = false,
    /** Aquecimento guiado: a câmera confere cada movimento, sem pontos. */ val warm: Warm? = null,
    /** Tempo que um treino montado definiu para este exercício, em segundos. Nulo: o tempo normal. */ val chosen: Int? = null,
    /** Repetições que o técnico pediu neste treino. Nulo: as normais. */ val chosenReps: Int? = null,
) {
    /** A dificuldade ou, no aquecimento, a etapa. */
    val level get() = warm?.let { if (it.rank.isNotEmpty()) it.rank else if (it.stage == 0) "As 4 etapas" else "Etapa ${it.stage}" } ?: grade
    /** A mesma dificuldade das estrelas, em palavras. */
    val grade get() = listOf("Iniciante", "Intermediário", "Avançado")[hard - 1]
    val length get() = when { warm != null -> span(chosen ?: warm.seconds); contest -> "$shots bolas, ${span(seconds!!)}"; seconds != null -> span(seconds); makes != null -> "$makes cestas"; mode == Mode.JUMP -> "$shots saltos"; mode == Mode.SURVIVE -> "3 vidas"; target != null -> "Até $target"; shots != null -> if (duel) "10 + 10" else "$shots bolas"; endOnMiss -> "Até errar"; else -> "Livre" }
    /** Os números do exercício, cada um com o seu nome, sem repetir: o que fazer, quanto dura e, no aquecimento, a etapa. O nível vai por escrito; embaixo do boneco, em estrelas. */
    fun facts(): List<Pair<String, String>> { val time = (if (warm != null) chosen ?: warm.seconds else seconds)?.let { span(it) to "Duração" }
        if (warm != null) { val work = warm.work(); val counted = warm.parts.any { it.reps > 0 }
            return listOfNotNull(if (counted) work else time, if (counted) time else work, if (warm.rank.isNotEmpty()) null else if (warm.stage > 0) "${warm.stage} de 4" to "Etapa" else "4" to "Etapas",
                warm.rank.ifEmpty { grade } to "Nível") }
        val goal = when { contest -> "$shots" to "Bolas"; seconds != null -> null; makes != null -> "$makes" to "Cestas"; mode == Mode.JUMP -> "$shots" to "Saltos"; mode == Mode.SURVIVE -> "3" to "Vidas"; versus -> "Você escolhe" to "Pontos ou tempo"
            shots != null -> (if (duel) "2 × ${shots / 2}" else "$shots") to "Arremessos"; endOnMiss -> "No 1º erro" to "Termina"; else -> "Livre" to "Duração" }
        return listOfNotNull(goal, time, level to "Nível") }
    /** Em que são contadas as metas das estrelas. */
    val unit get() = if (mode == Mode.JUMP) "centímetros" else if (contest || mode != null) "pontos" else if (endOnMiss) "cestas seguidas" else "cestas"
    fun starsFor(v: Float) = stars.count { v >= it }
    /** Dá para mudar o tempo num treino montado. Salto, Sobrevivência e o Duelo por vez acabam por conta própria. */
    val timed get() = mode != Mode.HEIGHTS && (seconds != null || warm != null || mode == null && !duel)
    /** O tempo normal, em segundos; nulo em quem não tem relógio. */ val span get() = seconds ?: warm?.seconds
    /** Exercício de repetições: o técnico pode mudar quantas (bolas, saltos ou vezes de cada movimento do aquecimento). */
    val counted get() = shots != null && seconds == null && !contest && !duel && warm == null || warm?.parts?.any { it.reps > 0 && !it.rest } == true
    /** As repetições normais: por posição nos arremessos com rota, por movimento no aquecimento. */
    val baseReps: Int? get() = if (warm != null) warm.parts.firstOrNull { it.reps > 0 && !it.rest }?.reps else if (route.isNotEmpty() && perSpot > 0) perSpot else shots
    /** Quem diz o que é uma repetição neste exercício. */
    val repWord get() = if (warm != null) "repetições de cada movimento" else if (mode == Mode.JUMP) "saltos" else if (route.size > 1) "bolas em cada posição" else "bolas"
    /** O mesmo exercício com [n] repetições, só para um treino. As metas acompanham. */
    fun reps(n: Int?): Drill { val old = baseReps; if (n == null || !counted || old == null || n == old) return this
        if (warm != null) return copy(warm = warm.reps(n), chosenReps = n)
        val total = if (route.isNotEmpty() && perSpot > 0) n * route.size else n; val was = shots ?: old
        fun say(t: String) = t.replace(Regex("\\b$was\\b"), "$total").let { if (route.size > 1) it.replace(Regex("\\b$old\\b"), "$n") else it }
        return copy(shots = total, perSpot = if (perSpot > 0) n else perSpot, chosenReps = n, about = say(about), steps = steps.map(::say),
            stars = if (mode == Mode.JUMP) stars else stars.map { Math.round(it * total / was.toFloat()).coerceIn(1, total) }) }
    /** O mesmo exercício com outro tempo, só para um treino. As metas acompanham o tempo; nos arremessos com bolas contadas, não. */
    fun at(s: Int?): Drill { if (s == null || !timed || s == span) return this
        if (warm != null) return copy(warm = warm.at(s), chosen = s)
        val old = seconds ?: return copy(seconds = s, chosen = s); fun say(t: String) = t.replace("$old segundos", "$s segundos")
        return copy(seconds = s, chosen = s, about = say(about), steps = steps.map(::say), stars = if (contest) stars else stars.map { Math.round(it * s / old.toFloat()).coerceAtLeast(1) }) }
}

object Drills {
    val shooting = listOf(
        Drill("livre", "Arremesso livre", "Conta acertos e erros até você parar.", Group.SHOOT),
        Drill("tres_pontos", "Desafio de 3 pontos", "Cinco posições, cinco bolas em cada uma, 70 segundos. A última bola de cada carrinho é de ouro e vale 2.", Group.SHOOT, seconds = 70, shots = 25,
            route = listOf(Spot.CORNER_L, Spot.WING_L, Spot.TOP, Spot.WING_R, Spot.CORNER_R), perSpot = 5, stars = listOf(8, 14, 20), hard = 3, contest = true,
            steps = listOf("Deixe cinco bolas em cada posição, ou tenha alguém para devolver a bola.", "Comece na zona morta esquerda. Depois de cada cinco arremessos o apito toca: vá para a próxima posição.", "As quatro primeiras valem 1 ponto. A quinta é a bola de ouro e vale 2. O máximo é 30.", "O relógio não para. A buzina encerra aos 70 segundos ou na última bola.")),
        Drill("minuto", "Um minuto", "Quantas cestas você faz em 60 segundos?", Group.SHOOT, seconds = 60, stars = listOf(4, 8, 13)),
        Drill("lance_livre", "Lances livres", "10 arremessos da linha, com calma.", Group.SHOOT, shots = 10, route = listOf(Spot.FREE), perSpot = 10, stars = listOf(4, 6, 8)),
        Drill("volta", "Volta ao arco", "5 bolas de cada um dos 5 pontos da linha de 3.", Group.SHOOT, shots = 25,
            route = listOf(Spot.CORNER_L, Spot.WING_L, Spot.TOP, Spot.WING_R, Spot.CORNER_R), perSpot = 5, stars = listOf(6, 11, 16), hard = 3),
        Drill("meia", "Meia distância", "5 bolas de cada um de 4 lugares dentro do arco.", Group.SHOOT, shots = 20,
            route = listOf(Spot.MID_L, Spot.PAINT, Spot.FREE, Spot.MID_R), perSpot = 5, stars = listOf(6, 10, 14), hard = 2),
        Drill("vinte", "Vinte cestas", "Só termina quando entrarem 20. Vale o tempo.", Group.SHOOT, makes = 20, hard = 2),
        Drill("sem_errar", "Sem errar", "O primeiro erro encerra. Até onde vai a sequência?", Group.SHOOT, endOnMiss = true, stars = listOf(3, 6, 10), hard = 3),
        Drill("duelo", "Duelo", "Dois jogadores, um arremesso de cada vez, 10 para cada.", Group.DUEL, shots = 20, duel = true),
        Drill("onfire", "OnFire", "Dois jogadores, duas bolas, a mesma cesta, ao mesmo tempo. Quem faz mais cestas em 90 segundos?", Group.DUEL, seconds = 90, duel = true, both = true, hard = 3,
            steps = listOf("Apoie o celular firme, de frente para a cesta, com o aro e os dois jogadores inteiros na imagem.", "Cada um fica de um lado do aro, com a sua bola. Uniformes de cores bem diferentes ajudam muito.",
                "Antes de começar, o app decora as cores de cada jogador. O nome aparece em cima da cabeça de cada um.", "Valendo! Arremessem sem esperar a vez. Cada cesta e cada erro vão para o placar de quem arremessou, mesmo se vocês trocarem de lado.", "Três cestas seguidas e o jogador pega fogo. Vence quem fizer mais cestas.")),
    )
    private fun move(id: String, name: String, about: String, g: Group, m: Mode, sec: Int, stars: List<Int>, hard: Int, vararg steps: String) = Drill(id, name, about, g, m, seconds = sec, stars = stars, hard = hard, steps = steps.toList())
    val body = listOf(
        move("circuito", "Circuito completo", "Seis exercícios seguidos, 15 segundos cada, sem descanso.", Group.HARD, Mode.CIRCUIT, 90, listOf(180, 340, 520), 3,
            "Polichinelo, patinador, agacha e salta, joelhos altos, vai e volta e burpee.", "O nome do próximo é falado e aparece na tela.", "Não pare nas trocas: o relógio não para."),
        move("circuito_leve", "Circuito iniciante", "Polichinelo, pés rápidos e joelhos altos, 20 segundos cada.", Group.HARD, Mode.STARTER, 60, listOf(90, 170, 260), 1,
            "Para começar a semana ou aquecer antes do jogo.", "O nome do próximo é falado e aparece na tela.", "Mantenha o ritmo nas trocas: o relógio não para."),
        move("burpee", "Burpee", "Mãos no chão, pernas atrás, volte e salte com os braços para cima.", Group.HARD, Mode.BURPEE, 60, listOf(50, 100, 160), 3,
            "Apareça de corpo inteiro e agache até pôr as mãos no chão.", "Leve as pernas para trás e volte.", "Salte com as duas mãos acima da cabeça. Quanto mais rápido, mais vale."),
        move("abdominal", "Abdominal", "Do chão até sentar, com controle na descida.", Group.HARD, Mode.SITUP, 45, listOf(60, 110, 160), 1,
            "Deite o celular e fique de lado para ele, com o corpo inteiro na imagem.", "Joelhos dobrados, pés no chão, mãos na cabeça sem puxar o pescoço.", "Suba até sentar e desça até encostar as costas. Meia subida não conta."),
        move("flexao", "Flexão", "Mãos no chão, corpo reto: desça o peito e empurre de volta.", Group.HARD, Mode.PUSHUP, 45, listOf(50, 100, 150), 2,
            "Deite o celular e fique de lado para ele, com o corpo inteiro na imagem.", "Mãos no chão um pouco mais abertas que os ombros, braços esticados.", "Desça até o cotovelo dobrar bem e suba até esticar. Quadril caído não conta."),
        move("bicicleta", "Bicicleta no chão", "Cotovelo no joelho contrário, alternando sem parar.", Group.HARD, Mode.BICYCLE, 40, listOf(70, 140, 220), 2,
            "Deitado de lado para o celular, tire os ombros do chão.", "Traga um joelho até o peito enquanto a outra perna estica.", "Repetir a mesma perna não conta."),
        move("canivete", "Canivete", "Tronco e pernas sobem juntos e as mãos buscam os pés.", Group.HARD, Mode.VUP, 40, listOf(50, 95, 150), 3,
            "Deite esticado, de lado para o celular, braços atrás da cabeça.", "Suba o tronco e as pernas ao mesmo tempo.", "Volte a esticar tudo antes da próxima."),
        move("escalador", "Escalador", "Na posição de flexão, corra com os joelhos até o peito.", Group.HARD, Mode.CLIMBER, 40, listOf(90, 180, 280), 2,
            "Apoie as mãos no chão, braços esticados, de lado para o celular.", "Leve um joelho ao peito de cada vez, o mais rápido que der.", "Mantenha o quadril baixo."),
        move("prancha", "Prancha", "Corpo reto, apoiado nos antebraços. Aguente firme.", Group.HARD, Mode.PLANK, 60, listOf(80, 160, 230), 2,
            "Apoie os antebraços e a ponta dos pés, de lado para o celular.", "Ombro, quadril e tornozelo na mesma linha.", "Se o quadril cair ou subir demais, a tela avisa e os pontos param."),
        move("circuito_abdominal", "Circuito abdominal", "Cinco abdominais seguidos, 20 segundos cada, sem descanso.", Group.HARD, Mode.CORE, 100, listOf(160, 300, 460), 3,
            "Abdominal, escalador, bicicleta, canivete e prancha.", "Fique de lado para o celular o tempo todo.", "O nome do próximo é falado e aparece na tela."),
        move("agacha_salta", "Agacha e salta", "Agache fundo e exploda para cima.", Group.HARD, Mode.SQUATJUMP, 45, listOf(60, 110, 170), 2,
            "Pés na largura dos ombros. Agache até a tela pedir o salto.", "Salte com os dois pés.", "Agachar mais fundo vale mais."),
        move("vai_volta", "Vai e volta", "Corra de uma ponta à outra e toque no chão.", Group.HARD, Mode.SHUTTLE, 60, listOf(90, 170, 270), 3,
            "Deite o celular para ter mais espaço.", "Corra até a luz e toque no chão com a mão.", "A próxima acende na outra ponta. Chegar antes vale mais."),
        move("patinador", "Patinador", "Saltos largos de um pé para o outro.", Group.HARD, Mode.SKATER, 45, listOf(60, 110, 170), 2,
            "Salte para o lado e caia num pé só.", "Leve a outra perna por trás e salte de volta.", "Saltos mais largos valem mais."),
        move("polichinelo", "Polichinelo", "Braços e pernas abrem e fecham juntos.", Group.HARD, Mode.JACKS, 60, listOf(130, 220, 310), 1,
            "Salte abrindo as pernas e levando as mãos acima da cabeça.", "Volte com os pés juntos e as mãos embaixo.", "Só braço ou só perna não conta. A contagem vem quando você fecha de novo."),
        move("joelhos", "Joelhos altos", "Corra no lugar com o joelho na altura da cintura.", Group.HARD, Mode.KNEES, 45, listOf(150, 300, 450), 2,
            "Suba um joelho de cada vez até perto da cintura.", "Alterne sem parar.", "Quanto mais rápido, mais vale."),
        move("pes_rapidos", "Pés rápidos", "Passinhos curtos na base de defesa, o mais rápido que der.", Group.HARD, Mode.QUICK, 30, listOf(100, 220, 340), 1,
            "Base baixa, peso na ponta dos pés.", "Tire os pés do chão, um de cada vez, bem rápido.", "Cada passo conta. Repetir o mesmo pé não vale."),
        move("rebote", "Rebote", "Salte e pegue a bola no ponto mais alto.", Group.HARD, Mode.REBOUND, 60, listOf(80, 160, 250), 2,
            "A bola aparece acima do seu alcance.", "Vá para baixo dela e salte com as mãos para cima.", "Só vale com os dois pés fora do chão."),
        move("cantos", "Quatro cantos", "Embaixo de um lado, no alto do outro.", Group.HARD, Mode.CORNERS, 60, listOf(130, 250, 380), 2,
            "Agache e toque a luz de baixo.", "Estique, ou salte, e toque a do alto, do outro lado.", "Siga a ordem sem parar no meio."),
        move("sombra", "Sombra defensiva", "Acompanhe o atacante de luz sem levantar da base.", Group.MOVE, Mode.SHADOW, 45, listOf(60, 120, 180), 2,
            "Flexione os joelhos e fique baixo.", "Deslize para ficar em cima da sombra, sem cruzar os pés.", "Se levantar, para de contar."),
        move("quatro_direcoes", "Quatro direções", "Salte, agache, esquerda, direita. Obedeça na hora.", Group.MOVE, Mode.FOUR, 60, listOf(120, 220, 330), 2,
            "Comece no meio da imagem.", "A ordem aparece e é falada.", "Responda com o corpo inteiro. Quanto antes, mais vale."),
        move("laser", "Laser", "Salte, agache ou saia do lugar antes de o feixe disparar.", Group.MOVE, Mode.LASER, 60, listOf(50, 95, 140), 2,
            "Feixe no chão: salte. Feixe no alto: agache.", "Coluna em cima de você: saia para o lado.", "Quando o feixe fica branco, ele dispara."),
        move("arranque_drible", "Arranque com drible", "Corra de uma ponta à outra sem perder a bola.", Group.BALL, Mode.BURST, 60, listOf(80, 160, 250), 3,
            "Deite o celular para ter mais espaço.", "Leve a bola driblando até a barra de luz.", "Chegue com o corpo todo. Sem driblar no caminho, não conta."),
        move("drible_niveis", "Drible em níveis", "Alto em pé, baixo agachado, trocando o tempo todo.", Group.BALL, Mode.LEVELS, 60, listOf(130, 250, 370), 2,
            "Em pé, drible na altura da cintura.", "Quando pedir, agache e drible abaixo do joelho.", "A troca vem a cada quatro dribles."),
        move("chuva", "Chuva de bolas", "As bolas caem em velocidades diferentes. Pegue com a mão antes do chão.", Group.FALL, Mode.CATCH, 60, listOf(130, 270, 430), 1,
            "As bolas caem por toda a largura: corra até elas e pegue com a mão.", "Quanto mais alto você pegar, mais vale. A estrela cai rápido e vale 15.", "Do nível 2 em diante caem bombas: tocar nelas tira 5 pontos."),
        Drill("sobrevivencia", "Sobrevivência", "Três vidas. Cada bola que chega ao chão leva uma.", Group.FALL, Mode.SURVIVE, stars = listOf(150, 350, 650), hard = 3,
            steps = listOf("Pegue todas as bolas com as mãos.", "A cada 8 bolas o nível sobe e tudo cai mais rápido.", "Bola no chão ou bomba tocada custa uma vida. Acaba na terceira.")),
        move("corte", "Corte no ar", "As bolas sobem em arco. Corte com a mão antes que voltem.", Group.FALL, Mode.SLICE, 60, listOf(140, 280, 450), 2,
            "As bolas saltam de baixo, em grupos.", "Passe a mão rápido por elas. Duas seguidas dão bônus.", "Não corte as bombas."),
        move("mao_certa", "Mão certa", "Azul só com a esquerda, verde só com a direita.", Group.FALL, Mode.COLORS, 60, listOf(120, 250, 400), 2,
            "E, em azul, é da mão esquerda. D, em verde, é da direita.", "Pegue antes de chegar ao chão.", "Pegar com a mão trocada tira 3 pontos."),
        move("desvio", "Desvie", "Blocos caem em cima de você. Saia de baixo e pegue as estrelas.", Group.FALL, Mode.DODGE, 60, listOf(60, 120, 190), 2,
            "Mova os pés para o bloco não acertar a cabeça nem o tronco.", "Cada bloco desviado vale 3 pontos.", "Pegue as estrelas com a mão: valem 15."),
        move("bola_maluca", "Bola maluca", "As bolas quicam pelas bordas da tela. Pegue antes que fujam.", Group.FALL, Mode.BOUNCE, 60, listOf(150, 320, 520), 1,
            "As bolas batem nas bordas e mudam de direção.", "Antecipe o caminho e toque com a mão.", "A cada 8 toques elas ficam mais rápidas e mais numerosas."),
        move("chuva_drible", "Chuva com drible", "Drible com uma mão e pegue as bolas que caem com a outra.", Group.BALL, Mode.RAIN, 60, listOf(100, 200, 320), 3,
            "Comece a driblar.", "Só a mão livre pega as bolas que caem.", "Se parar de driblar, cada uma vale só 2."),
        move("conta_queda", "Conta em queda", "Três respostas caem. Pegue a certa antes do chão.", Group.MIND, Mode.SUMS, 60, listOf(70, 150, 240), 2,
            "A conta aparece no alto da tela.", "Toque com a mão só na resposta certa.", "Quanto mais alto pegar, mais vale. Errar tira 3 pontos."),
        move("drible_alvo", "Alvo único", "Drible com uma mão e toque no alvo com a outra.", Group.BALL, Mode.SINGLE, 60, listOf(100, 220, 360), 1,
            "Drible com uma mão, joelhos flexionados e cabeça erguida.", "Toque no alvo com a mão livre.", "Driblar mais rápido faz aparecer mais alvos. Tocar mais rápido vale mais."),
        move("alvo_duplo", "Alvo duplo", "Dois alvos, um para cada mão. Troque a bola de mão no meio.", Group.BALL, Mode.DOUBLE, 60, listOf(90, 200, 340), 2,
            "Aparecem dois alvos, um de cada lado.", "Cada alvo só aceita a mão do lado dele.", "Acerte um, faça o crossover e acerte o outro."),
        move("controle", "Controle de bola", "Crossovers largos para levar a bola até as barras de luz.", Group.BALL, Mode.CONTROL, 45, listOf(120, 240, 380), 1,
            "Uma barra acende na lateral da tela.", "Leve a bola até ela com um crossover largo.", "A barra troca de lado a cada toque e fica mais longe."),
        move("crossover", "Crossover turbo", "Toque no alvo azul e ganhe 3 segundos para trocar de mão sem parar.", Group.BALL, Mode.CROSS, 60, listOf(70, 150, 260), 2,
            "Toque no alvo azul com a mão livre.", "O turbo liga: cada troca de mão vale 3 pontos.", "Quando o turbo acabar, procure o próximo alvo."),
        move("hesitacao", "Hesitação", "A cor muda a cada 2 dribles. Pare no verde e toque.", Group.BALL, Mode.HESITATE, 60, listOf(60, 130, 210), 3,
            "O alvo vai de vermelho a amarelo e verde, a cada 2 dribles.", "No verde, segure o drible e toque com a mão livre.", "Tocar em outra cor tira pontos."),
        move("misto", "Tudo misturado", "Os cinco desafios de drible, trocando a cada 12 segundos.", Group.BALL, Mode.MIX, 60, listOf(110, 230, 380), 3,
            "O desafio muda a cada 12 segundos.", "O nome do próximo aparece na tela e é falado.", "Não pare de driblar nas trocas."),
        move("drible_basico", "Drible básico", "Ritmo, alvo, barra e alvo duplo, 15 segundos cada.", Group.BALL, Mode.BASIC, 60, listOf(100, 200, 320), 1,
            "Para quem está começando a driblar sem olhar a bola.", "O desafio muda a cada 15 segundos.", "Cabeça erguida: os alvos aparecem em volta de você."),
        move("ritmo", "Ritmo máximo", "Quantos dribles você dá em 60 segundos?", Group.BALL, Mode.RHYTHM, 60, listOf(90, 130, 170), 1,
            "Drible baixo e rápido, com qualquer mão.", "Cada drible vale 1 ponto.", "Mantenha as mãos e os joelhos na imagem."),
        move("ritmo_alturas", "Ritmo em três alturas", "Intensidade máxima: baixo, na cintura e acima dela, 20 segundos cada e 10 de descanso.", Group.BALL, Mode.HEIGHTS, 170, listOf(110, 190, 270), 3,
            "Joelhos dobrados o tempo todo: em pé, o drible não conta.", "Com a mão direita, 20 segundos batendo a bola baixo, o mais rápido que der. Descanse 10.", "Depois 20 segundos na altura da cintura, descanse 10, e 20 segundos acima da cintura.", "Descanse 10 e faça as três alturas com a mão esquerda. A voz avisa cada troca."),
        move("reflexo", "Reação", "Alvos no alto, no chão e longe. Chegue antes que apaguem.", Group.MOVE, Mode.REACT, 45, listOf(100, 200, 310), 1,
            "Dê um passo, agache ou salte até o alvo. Vale qualquer mão.", "Quanto antes tocar, mais pontos.", "A cada 8 toques o nível sobe e os alvos encolhem."),
        Drill("reflexo_duelo", "Duelo de reação", "Dois jogadores, tela dividida. Quem toca mais?", Group.DUEL, Mode.REACT, seconds = 45, duel = true, hard = 2,
            steps = listOf("Deite o celular, para caberem dois.", "Cada jogador fica numa metade da imagem. Quem está com o app aberto fica à esquerda.", "Cada um toca os alvos do seu lado.")),
        move("lateral", "Deslize defensivo", "De um lado ao outro, na base de defesa.", Group.MOVE, Mode.SLIDE, 30, listOf(8, 14, 20), 1,
            "Fique na base de defesa, no meio da imagem.", "Deslize até o cone de um lado e volte até o outro.", "Joelhos dobrados e sem cruzar os pés: em pé, a travessia não conta."),
        move("partida", "Arranque lateral", "Reaja à seta e exploda para o lado certo.", Group.MOVE, Mode.SPLIT, 45, listOf(50, 100, 150), 2,
            "Comece no meio, com um pulinho.", "Quando a seta acender, arranque para o lado dela.", "Volte ao centro para receber a próxima."),
        move("barreiras", "Barreiras", "Passe por cima das barreiras de luz sem encostar.", Group.MOVE, Mode.HURDLE, 45, listOf(50, 100, 160), 2,
            "Apareça de corpo inteiro, com os pés na imagem.", "Vá de um lado ao outro, erguendo os pés sobre cada barreira.", "Arrastar o pé derruba a barreira e tira pontos."),
        Drill("salto", "Salto vertical", "Cinco saltos. Vale o mais alto.", Group.MOVE, Mode.JUMP, shots = 5, stars = listOf(25, 40, 55),
            steps = listOf("Apoie o celular no chão ou num banco.", "Apareça da cabeça aos pés e fique parado um instante.", "Salte o mais alto que puder, cinco vezes.")),
        move("conta", "Conta rápida", "Resolva a conta e corra até a resposta.", Group.MIND, Mode.MATH, 60, listOf(60, 125, 200), 1,
            "A conta aparece no alto da tela.", "As respostas ficam nas pontas e embaixo: corra ou agache e segure a mão na certa.", "Errar tira 3 pontos. Quer mais difícil? Faça driblando."),
        move("par_impar", "Par ou ímpar", "Drible e toque no lado certo: o número é par ou ímpar?", Group.MIND, Mode.PARITY, 60, listOf(70, 150, 240), 1,
            "Drible com uma mão e olhe o número no alto da tela.", "PAR fica numa ponta e ÍMPAR na outra. Os lados trocam a cada pergunta.", "Corra driblando e toque com a mão livre. Parado, a resposta vale só 3."),
        move("conte_toque", "Conte e toque", "Faça os dribles pedidos e só então toque no alvo.", Group.MIND, Mode.COUNT, 60, listOf(40, 90, 150), 1,
            "O número de dribles aparece no alto: conte em voz baixa.", "O alvo amarelo fica verde quando você chega lá.", "Toque na hora. Driblar demais ou tocar antes tira pontos."),
        move("sequencia", "Sequência", "Descubra o próximo número da sequência e vá até ele driblando.", Group.MIND, Mode.SEQUENCE, 60, listOf(50, 110, 180), 2,
            "Quatro números no alto, o último é a pergunta: 3, 6, 9, ?", "As respostas ficam nas pontas e embaixo: corra ou agache driblando.", "Do nível 2 em diante vêm sequências que dobram e que somam as anteriores."),
        move("cor_certa", "Cor certa", "Toque a cor da tinta, não a cor escrita.", Group.MIND, Mode.STROOP, 60, listOf(60, 130, 210), 2,
            "Uma cor aparece escrita no alto, pintada de outra cor.", "Vale a cor da tinta. A cor escrita também aparece entre as respostas, para enganar.", "Drible sem parar enquanto decide."),
        move("memoria", "Memória", "As luzes acendem em ordem. Repita a ordem driblando.", Group.MIND, Mode.MEMORY, 90, listOf(50, 110, 180), 3,
            "Fique no meio e olhe: quatro luzes acendem uma de cada vez.", "Na sua vez, toque nelas na mesma ordem, sem parar de driblar.", "Acertou a ordem inteira? A próxima tem uma luz a mais."),
        move("mente_total", "Mente total", "Par ou ímpar, contagem, sequência e cor certa, 15 segundos cada.", Group.MIND, Mode.BRAIN, 60, listOf(50, 110, 180), 3,
            "O desafio muda a cada 15 segundos e o nome aparece na tela.", "Não pare de driblar nas trocas.", "Cada resposta errada tira pontos."),
        move("soletrar", "Soletrar", "Monte a palavra tocando nas letras na ordem.", Group.MIND, Mode.SPELL, 60, listOf(50, 110, 180), 2,
            "A palavra é falada em voz alta.", "Corra até a próxima letra: nas pontas ou embaixo.", "Completar a palavra dá 10 pontos de bônus."),
    )
    val all = shooting + body + Warms.all + Controls.all
    /** Em teste: só aparecem nas contas liberadas no painel, em destaque na área de cada uma. Ficam fora das listas, das estrelas e dos treinos montados. */
    val show = move("show_drible", "Show de drible", "Drible livre pelo tempo que você escolher. A câmera dá pontos a cada movimento e uma nota no fim.", Group.BALL, Mode.SHOW, 30, listOf(80, 180, 320), 2,
        "Apoie bem o celular e apareça da cabeça aos pés, com a bola na mão.", "Cada drible vale 1 ponto. Trocar de mão e acelerar valem 2, e duas trocas seguidas valem 3.", "Sem parar de driblar, tudo é multiplicado, até 4 vezes. Parou, volta ao começo.", "O técnico faz pedidos no meio. Atenda e ganhe bônus.", "Joelhos dobrados e cabeça erguida contam na nota.")
    val versus = Drill("um_contra_um", "1 contra 1", "Uma bola, dois jogadores. A câmera sabe quem arremessou, de onde e se estava marcado.", Group.DUEL, duel = true, both = true, versus = true, target = 11, hard = 2,
        steps = listOf("Apoie o celular firme, de frente para a cesta, com o aro e os dois jogadores inteiros na imagem.", "Fique um de cada lado do aro por alguns segundos. O app decora as cores dos uniformes: quanto mais diferentes, melhor.",
            "Joguem à vontade. O nome acompanha cada um, mesmo quando vocês trocam de lado.", "Cesta de dentro do arco vale 1 e de fora vale 2.", "O placar mostra os pontos e os erros de cada jogador. No fim, veja quanto cada um acertou livre e marcado."))
    val closed = listOf(show, versus)
    fun shoots(id: String) = id == versus.id || shooting.any { it.id == id }
    fun byId(id: String) = byIdOrNull(id) ?: shooting.first()
    fun byIdOrNull(id: String) = all.firstOrNull { it.id == id } ?: closed.firstOrNull { it.id == id }
}

/** Feito num treino com mais tempo que o normal: não disputa recorde com as outras vezes. */
fun Session.fair(d: Drill) = if (d.id == Drills.show.id) round15(seconds) == d.seconds /* cada tempo do Show tem o seu recorde */ else d.seconds == null || d.versus || seconds <= d.seconds + 5
private fun round15(s: Int) = (s + 7) / 15 * 15
/** O exercício como foi feito nesta vez: num treino com outro tempo, as metas são as daquele tempo. */
fun Session.played(): Drill { val d = Drills.byId(drill); val std = d.seconds; if (d.id == Drills.show.id) return d.at(round15(seconds).coerceAtLeast(15)); return if (work == null || d.mode == null || std == null || kotlin.math.abs(seconds - std) <= 5) d else d.at(seconds) }

/** O Show como está gravado na voz do Técnico; na tela, o texto diz que o tempo é escolhido. */
private const val SHOW_SAID = "Drible livre por 30 segundos. A câmera dá pontos a cada movimento e uma nota no fim."
/** O que a voz conta na tela do exercício: para que serve e, passo a passo, o que o boneco está fazendo. */
fun Drill.spoken(): String { fun dot(t: String) = t.trim().let { if (it.endsWith(".") || it.endsWith("!") || it.endsWith("?")) it else "$it." }
    val how = steps.ifEmpty { listOf("Apoie o celular firme, com o aro e o jogador na imagem.", "Arremesse. Os acertos e os erros são contados sozinhos.") }
    return buildString { append(dot(name)); append(' '); append(dot(if (id == Drills.show.id) SHOW_SAID else about)); warm?.let { append(" Comece assim: "); append(dot(it.start.replaceFirstChar { c -> c.lowercase() })) }
        append(" Veja no desenho. "); how.forEachIndexed { i, s -> append(listOf("Primeiro: ", "Depois: ", "Em seguida: ").getOrElse(i) { if (i == how.lastIndex) "Por fim: " else "" }); append(dot(s)); append(' ') }
        warm?.care?.takeIf { it.isNotEmpty() }?.let { append("Cuidados. "); it.forEach { c -> append(dot(c)); append(' ') } } }.trim() }
