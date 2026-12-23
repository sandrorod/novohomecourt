package app.chua

/** Os quatro grupos da biblioteca de controle de bola, na ordem em que aparecem. */
val CONTROL_SETS = listOf("Controle parado", "Controle com drible", "Controle em movimento", "Controle e coordenação")

/**
 * Controle de bola: o boneco demonstra e o jogador repete sozinho, sem câmera. Usa o mesmo motor do aquecimento guiado
 * ([Warm], [Part], [WarmScreen]): cronômetro, pausa, histórico e treinos do técnico já funcionam.
 * Só entra aqui o que o app ainda não tem: drible baixo, na cintura, alternado, andando, em níveis, crossover e de cabeça erguida já estão em Drible e Aquecimento.
 */
object Controls {
    private fun one(id: String, name: String, goal: String, set: Int, rank: String, start: String, amount: String, steps: List<String>, care: List<String>, vararg parts: Part) =
        Drill(id, name, goal, Group.CONTROL, steps = steps, hard = when (rank) { "Iniciante" -> 1; "Intermediário" -> 2; else -> 3 }, warm = Warm(0, start, amount, care, parts.toList(), CONTROL_SETS[set], rank))
    private val BALL = listOf("bola")
    val all = listOf(
        one("cb_pontas", "Batidas com a ponta dos dedos", "Melhora a sensibilidade das mãos e o controle da bola.", 0, "Iniciante", "Em pé, pés afastados, joelhos soltos e a bola na frente do peito.", "25 segundos",
            listOf("Segure a bola na frente do peito, com os dedos abertos.", "Passe a bola de uma mão para a outra, só com as pontas dos dedos.", "Faça trocas curtas e rápidas, com a bola perto do corpo."),
            listOf("Não use a palma da mão.", "Olhe para a frente, não para a bola.", "Se perder o controle, diminua a velocidade."),
            Part("pontas", "Toques rápidos", "Passe a bola de uma mão para a outra com a ponta dos dedos.", seconds = 25)),
        one("cb_cintura", "Bola ao redor da cintura", "Desenvolve a coordenação e a agilidade das mãos.", 0, "Iniciante", "Em pé, pés afastados, com a bola na frente da cintura.", "20 s por sentido",
            listOf("Comece com a bola na frente, nas duas mãos.", "Leve a bola para o lado e para trás com uma mão.", "Atrás das costas, entregue para a outra mão.", "Traga a bola para a frente e siga em círculos. Depois, inverta o sentido."),
            listOf("Deixe a bola perto do corpo, sem encostar.", "Mexa os braços e deixe o quadril quase parado.", "Cabeça erguida o tempo todo."),
            Part("cintura", "Primeiro sentido", "Gire a bola em volta da cintura.", seconds = 20, show = BALL), Part("cintura", "Sentido contrário", "Agora para o outro lado.", seconds = 20, back = true, show = BALL)),
        one("cb_cabeca", "Bola ao redor da cabeça", "Melhora a coordenação e a noção de espaço.", 0, "Iniciante", "Em pé, pés afastados, com a bola na frente do queixo.", "20 s por sentido",
            listOf("Leve a bola para a lateral da cabeça.", "Passe a bola por trás da cabeça, de uma mão para a outra.", "Complete a volta pela frente. Depois, inverta o sentido."),
            listOf("Mantenha a cabeça parada e o pescoço solto.", "Não deixe a bola encostar no rosto.", "Comece devagar e acelere só com controle."),
            Part("cabeca", "Primeiro sentido", "Gire a bola em volta da cabeça.", seconds = 20), Part("cabeca", "Sentido contrário", "Agora para o outro lado.", seconds = 20, back = true)),
        one("cb_pernas", "Bola ao redor das pernas", "Trabalha a coordenação e o domínio da bola.", 0, "Iniciante", "Pés próximos, joelhos dobrados e a bola na frente das pernas.", "20 s por sentido",
            listOf("Dobre os joelhos e incline um pouco o tronco.", "Leve a bola pelo lado de fora das pernas.", "Atrás das pernas, passe a bola para a outra mão.", "Complete o círculo pela frente. Depois, inverta o sentido."),
            listOf("Dobre os joelhos em vez de curvar as costas.", "Tente não olhar para a bola.", "Pare se sentir dor nas costas."),
            Part("pernas", "Primeiro sentido", "Gire a bola em volta das pernas.", seconds = 20, show = BALL), Part("pernas", "Sentido contrário", "Agora para o outro lado.", seconds = 20, back = true, show = BALL)),
        one("cb_oito", "Oito entre as pernas", "Melhora o domínio da bola, a coordenação e a agilidade.", 0, "Iniciante", "Pés bem afastados, joelhos dobrados e a bola na frente.", "30 segundos",
            listOf("Leve a bola por fora de uma perna, até atrás dela.", "Passe a bola no meio das pernas e receba com a outra mão.", "Contorne a outra perna do mesmo jeito.", "A bola desenha um oito. Na metade do tempo, faça o caminho contrário."),
            listOf("Mantenha as pernas abertas e o quadril baixo.", "Passe a bola perto do chão, sem quicar.", "Primeiro acerte o caminho, depois acelere."),
            Part("oito", "Desenhe o oito", "Contorne uma perna, passe no meio e contorne a outra.", seconds = 15, show = BALL), Part("oito", "Caminho contrário", "Agora faça o oito ao contrário.", seconds = 15, back = true, show = BALL)),
        one("cb_entre_pernas", "Drible entre as pernas", "Controla a bola na troca de mãos com proteção do corpo.", 1, "Avançado", "Um pé à frente do outro, bem afastados, joelhos dobrados e a bola na mão direita.", "30 segundos",
            listOf("Dê um drible ao lado do corpo com a mão direita.", "Empurre a bola para o chão, no meio das pernas.", "Receba com a mão esquerda e dê um drible.", "Devolva pelo mesmo caminho e continue."),
            listOf("A bola toca o chão entre os pés, não embaixo do joelho.", "Mantenha a postura baixa.", "Aprenda parado antes de tentar andando."),
            Part("entre_pernas", "De uma mão para a outra", "Um drible de cada lado e a bola passa no meio das pernas.", seconds = 30)),
        one("cb_tras", "Drible para trás", "Mantém o controle da bola ao recuar.", 2, "Intermediário", "Posição atlética, joelhos dobrados e a bola na mão direita, com espaço livre atrás.", "20 segundos",
            listOf("Comece o drible ao lado do corpo.", "Ande para trás com passos pequenos.", "Mantenha o olhar para a frente.", "Volte ao ponto de partida driblando."),
            listOf("Confira antes se não há nada atrás de você.", "Passos curtos, sem cruzar os pés.", "A bola fica ao lado, nunca na frente dos pés."),
            Part("drible_tras", "Para trás", "Passos curtos para trás, driblando ao lado do corpo.", seconds = 12, pace = -.416f), Part("anda_drible", "Volte ao início", "Volte andando para a frente, sem parar o drible.", seconds = 8, pace = .6f)),
        one("cb_lateral", "Drible lateral", "Melhora o deslocamento e a troca de direção com a bola.", 2, "Intermediário", "Posição defensiva: pés afastados, quadril baixo e a bola na mão direita.", "30 segundos",
            listOf("Deslize para a direita, driblando com a mão direita.", "Troque a bola de mão na frente do corpo.", "Deslize para a esquerda, driblando com a mão esquerda.", "Continue de um lado ao outro."),
            listOf("Não cruze os pés.", "Fique baixo do começo ao fim.", "Proteja a bola com a posição do corpo."),
            Part("drible_lado", "De um lado ao outro", "Deslize, troque de mão e volte.", seconds = 30)),
        one("cb_ziguezague", "Drible em zigue-zague", "Trabalha a mudança de direção e a proteção da bola.", 2, "Intermediário", "Atrás do primeiro de cinco cones, com cerca de um metro entre eles.", "4 percursos",
            listOf("Comece atrás do primeiro cone.", "Contorne cada cone por fora, com a bola na mão mais longe dele.", "Entre dois cones, troque a bola de mão e mude de direção.", "Termine depois do último cone e recomece."),
            listOf("Sem cones? Use garrafas ou tênis.", "Baixe o quadril para mudar de direção.", "Procure o próximo cone, não a bola."),
            Part("ziguezague", "Entre os cinco cones", "Contorne os cones, trocando de mão a cada mudança de direção.", reps = 4)),
        one("cb_ritmo", "Drible com mudança de velocidade", "Desenvolve o controle no ritmo variado do jogo.", 2, "Intermediário", "Em pé, com a bola na mão direita e espaço para andar em linha reta.", "30 segundos",
            listOf("Caminhe devagar, driblando ao lado do corpo.", "Aumente a velocidade aos poucos, até uma corrida leve.", "Reduza e volte a caminhar.", "Repita, sem parar o drible."),
            listOf("Na corrida, a bola vai um pouco mais à frente.", "Reduza dobrando os joelhos, sem frear de uma vez.", "Um drible para cada passo."),
            Part("ritmo_muda", "Devagar, rápido, devagar", "Acelere até uma corrida leve e depois volte a andar.", seconds = 30)),
        one("cb_cone", "Drible ao redor de um cone", "Controla a bola em movimento circular.", 2, "Intermediário", "Ao lado de um cone, com a bola na mão de fora.", "20 s por sentido",
            listOf("Contorne o cone driblando com a mão de fora.", "Complete a volta sem se afastar dele.", "Depois, troque de mão e faça o sentido contrário."),
            listOf("Incline um pouco o corpo para dentro da curva.", "Mantenha sempre a mesma distância do cone.", "Cabeça erguida."),
            Part("cone_volta", "Mão direita por fora", "Contorne o cone com a bola na mão direita.", seconds = 20), Part("cone_volta_e", "Mão esquerda por fora", "Agora para o outro lado, com a esquerda.", seconds = 20)),
        one("cb_duas_juntas", "Duas bolas ao mesmo tempo", "Trabalha a coordenação das duas mãos juntas.", 3, "Avançado", "Joelhos dobrados, uma bola em cada mão, ao lado do corpo.", "20 segundos",
            listOf("Solte as duas bolas ao mesmo tempo.", "Use a mesma força nas duas mãos.", "As bolas tocam o chão juntas: você ouve um som só."),
            listOf("Use duas bolas do mesmo tamanho.", "Se uma mão for mais fraca, comece com dribles baixos.", "Olhe para a frente."),
            Part("duas_juntas", "As duas juntas", "Drible as duas bolas ao mesmo tempo.", seconds = 20)),
        one("cb_duas_alternadas", "Duas bolas alternadas", "Desenvolve a coordenação e a independência das mãos.", 3, "Avançado", "Joelhos dobrados, uma bola em cada mão, ao lado do corpo.", "20 segundos",
            listOf("Solte primeiro a bola da direita.", "Quando ela subir, empurre a da esquerda.", "Enquanto uma bola sobe, a outra desce."),
            listOf("Conte em voz alta: direita, esquerda.", "Mantenha as duas bolas na mesma altura.", "Se perder o ritmo, pare e recomece."),
            Part("duas_alternadas", "Uma sobe, a outra desce", "Alterne: direita, esquerda, direita, esquerda.", seconds = 20)),
    )
}
