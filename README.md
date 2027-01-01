# LABS Mais Basquete

App Android nativo (Kotlin, Compose, CameraX) que conta cestas e erros pela câmera do celular, sem internet.

- `core/`: motor em Kotlin puro. `ShotEngine` recebe quadros e devolve arremessos; `HoopTracker` segura o aro se a câmera mexer e `HoopLook` o reconhece de novo depois de um giro, zoom ou corte; `DribbleCounter` e `MoveGame` contam dribles e cuidam das regras dos desafios de toque; `BlobDetector` acha objetos em movimento do tamanho da bola.
- `core/` também: `Sight`/`AutoHoop` usam o que o modelo de visão viu para achar o aro e o arremessador; `Courts` encaixa as linhas da quadra FIBA na imagem e diz de que lugar saiu o arremesso.
- `app/`: câmera, telas, treinos e histórico (SQLite). `Vision` roda o modelo (`assets/visao.onnx`, ONNX Runtime) e `Eyes` distribui o que ele vê.

## Novidades da 0.51

- Todo exercício usa a câmera: a pessoa se vê em tela cheia e o personagem ajuda num canto. O aquecimento e o controle de bola, que eram só assistidos, agora são conferidos (`GuideScreen`, `Course`). Sem câmera ou sem permissão, continuam como antes, e a tela avisa que ninguém confere.
- Contagem estrita (`Moves`): cada movimento tem a sua regra, com a medida que vai e volta e as condições que o separam dos outros. Joelho alto não vira polichinelo, trote não vira caminhada, passo lateral não vira patinador. Movimento pela metade entra como errado, com o que corrigir.
- Punhos, mãos e tornozelos: a câmera confere a posição, não o giro, e o resultado diz isso.
- Circuitos e aquecimentos mostram um resultado por exercício: certas, erradas e a correção mais pedida, também no histórico (`Lap`, `Row1`).
- O ganho salta na tela, voa até o total e soma (`Leaps`). Voz de apoio que incentiva e corrige, sem repetir a frase (`Cheer`).
- Dois botões na tela, e também em Ajustes, desligam o personagem e a voz de apoio.
- Corpo inteiro de mais perto: lente mais aberta que o celular tiver, celular em pé nos exercícios parados e só cabeça até os joelhos, ou até o quadril, quando basta (`Aim`). A borda da tela fica verde quando o corpo cabe.
- A pergunta de sair para o relógio do exercício. De frente, a câmera não distingue para que lado o giro vai, e o resultado diz isso.
- Medidas pela própria pessoa: comprimento de perna e de coxa de cada um, então criança e adulto alto são cobrados na medida deles. Um quadro sozinho, longe dos vizinhos, é leitura ruim da câmera e não vira erro.
- Prova com o detector real: `ferramentas/boneco/video_teste.py` monta um vídeo com os movimentos, o app de teste registra os corpos lidos ("Rastro" no logcat) e `MovesTest.rastroCruzado` cruza cada trecho com cada regra (`CHUA_RASTRO`, `CHUA_TRECHOS`, `CHUA_CADA`). O boneco não tem forma de gente: de perfil e com os braços colados o detector erra, e esses trechos não servem de prova.
- `MovesTest` faz o personagem executar os 90 movimentos do app diante de uma câmera simulada e confere, para cada regra, que ela conta o seu e recusa os outros. As juntas saem de `ferramentas/boneco/juntas.py`.

## Novidades da 0.50

- Raio-X só do movimento (`MoveScreen`, `Motion`): filma ou abre um vídeo só do jogador, com ou sem bola, sem a cesta. Cada arremesso é achado pelo corpo (mãos juntas perto do peito ou do rosto e, em seguida, um braço que sobe e estica) e passa pela mesma medida do Raio-X (`FormReader`). Mão que continua com a bola depois de esticar é finta ou rebote e não conta.
- Essa análise não tem acertos nem erros: não entra no histórico nem nas estatísticas, fica só no Raio-X e pode ser apagada ali. Para onde os pés apontam depende da cesta, então não é dito; a abertura entre eles, sim. Gasta a mesma vez da semana do plano grátis.
- Câmera lenta do Raio-X: Preparação, Soltura, Finalização, velocidade e corpo numa linha só, com velocidade e corpo em ícones.
- Cartão do Raio-X no início: o corpo anda só até onde os números dos ângulos não encostam no texto.
- No modo só do movimento, de frente para a câmera o joelho fica sem número e sem nota: a estimativa pelo encurtamento da perna lia dobra em quem chegava andando.
- Altura do salto só aparece se os pés voltam ao chão no tempo da queda; antes, a câmera que se mexia virava salto.
- O resumo diz quais arremessos vale rever. Nomes das fases e botões cabem com letra grande.
- Ao abrir, a busca de mensagens atrasada é adiada (`MessageJob.calm`): num aparelho lento ela disputava a tela com a abertura e o Android fechava o app.
- `MotionTest` com `CHUA_MOVIMENTO=<registro "Viva">` relê, no computador, os corpos lidos pelo celular.

## Novidades da 0.49

- Contagem do 1 contra 1 refeita a partir de um vídeo com 6 lances conferidos à mão: bola longe do aro, tabela que não entra, arremesso logo depois de outro. A 30 quadros por segundo, os 6 saem certos e com o dono certo; com menos quadros por segundo ainda há perda. Quem continua com uma bola na mão enquanto a outra voa não é o arremessador (`Versus.own`).
- Figuras pintadas no muro, cartazes e manequins não são mais tomados por jogador (`Statues`). Em vídeo da galeria, o app conhece os dois jogadores antes de começar a contar.
- Pino em cima da cabeça de cada jogador (`Pins`, `Chase`), na tela e no vídeo gravado: nome, J1 e J2 ou só a cor. Vale no 1 contra 1, no OnFire e nos duelos de arremesso.
- Antes do 1 contra 1 (`MatchSheet`): atleta do time ou convidado com nome, fim por pontos ou por tempo. Nada começa sozinho. O Show de drible também deixa escolher o tempo (`ShowSheet`).
- Gravação do treino: só os lances ou o vídeo inteiro, sem corte, também no arremesso livre.
- Raio-X com a câmera (`Film`): grava o vídeo primeiro, em Full HD quando o celular permite, e analisa depois.
- Início: Raio-X em cima, depois Arremesso, com o arremesso livre em destaque, e as outras áreas.
- Painel: mensagens e regras saem no app, no app e por e-mail, ou só por e-mail. A fila (`servidor/src/fila.js`) respeita o limite do plano, guarda uma reserva para códigos e compras e manda o resto quando houver espaço. Todo e-mail tem link para parar de receber.
- Achado pelos agentes de teste e corrigido: a bola solta no último segundo vale mesmo quando o modelo ainda não confirmou o lance; jogador parado com mais gente na imagem não é tomado por figura; o pino não some antes de um corte do vídeo; pouco espaço no celular para a gravação e salva o que já foi gravado; pausar uma regra segura os e-mails dela na fila, e trocar a regra para "no app" entrega a quem ainda esperava o e-mail.

## Novidades da 0.48

Duas funções em teste. Só aparecem nas contas liberadas no painel (`/lps`, conta, Conta, Funções em teste); no banco, `show_drible` e `um_contra_um`, como o `raiox`.

- Show de drible, em destaque na área Drible (`Show`, `Bounce`, `Mode.SHOW`): 30 segundos de drible livre. Conta o quique da bola, vista pelo `Vision` num recorte em volta do corpo, e a mão que a recebe; o movimento do braço fica de reserva para celular lento ou bola escondida. Pontos por drible, troca de mão, rapidez e duas trocas seguidas, multiplicador até 4 vezes, pedidos do técnico e nota no fim (ritmo, troca de mão, joelhos, cabeça). O que a câmera não mostrou fica sem nota.
- 1 contra 1, em destaque em Desafios (`Versus`): uma bola e dois jogadores reconhecidos pelo uniforme. O placar mostra os pontos e os erros de cada um; cada arremesso sai com o dono e com a distância do marcador (livre a partir de 1,6 m). Vai a 11 pontos, também com vídeo da galeria. Corrigir depois do fim refaz o resultado guardado e, se ninguém ficou com 11, o jogo continua. O histórico mostra placar, vitória ou derrota, contra quem e os erros dos dois; a gravação termina no placar final.
- `ShowTest` usa juntas e bola tiradas de um vídeo livre com uma pessoa de verdade ("Basketball-Basic Types of Dribbling", Wikimedia Commons, CC BY-SA 3.0): só os números, sem imagem.

## Novidades da 0.47

- Mensagem flash pela notificação: tocar no aviso abre a mensagem tocada na tela inteira, em qualquer tela do app e mesmo que ela já tenha sido vista. Durante um treino, ela espera o treino acabar.
- Popup da mensagem: ícone de expandir ao lado do X. A mensagem comum ocupa a tela toda e volta com o mesmo ícone; a flash abre com a imagem de ponta a ponta.

## Novidades da 0.46

- Raio-X, direção dos pés: em vez de setas para cima ou para baixo, o app diz se cada pé está reto para a cesta ou virado para a esquerda ou para a direita, com um desenho visto de cima, e se isso pode pesar no arremesso (`FormReader.aims`, `Aims`). A direção da cesta vem do lugar do jogador e do aro na imagem (`Placer.aim`) e fica guardada com o arremesso. De lado para a câmera, ou com a cesta de lado, o app avisa que não dá para ver.
- Raio-X, altura do salto: cena própria na linha de Pés, Joelho e Braço, com o chão, os pés no ponto mais alto e os centímetros; aparece também na lista e na tabela.
- Raio-X, comparar: a pessoa escolhe os dois arremessos, com filtro de certos e errados. Todas as medidas numa tabela só. Títulos em uma linha e valores sempre à mesma distância deles.
- Câmera lenta de dois arremessos no mesmo compasso: começam, preparam, soltam e terminam juntos, mesmo que um seja mais rápido (`Together`).
- Raio-X, instante da soltura: visto de costas, alguns arremessos marcavam a soltura até meio segundo tarde, com o jogador já caindo. Agora ela sai na subida ou no alto do salto (`crest`), e a preparação vem do ponto mais baixo do quadril quando o joelho não aparece bem (`squat`). O salto conta o pé que subiu menos. Conferido quadro a quadro em dez arremessos de um vídeo (`solturaNuncaEhNaQueda`).

## Novidades da 0.45

- Contagem: a análise de vídeo espera o modelo em todo quadro que ele olha, então o mesmo vídeo dá sempre o mesmo resultado, em qualquer celular (num lento, passa mais devagar). Num corte, o motor fecha a cena com o que já viu. Regras novas: bola caindo sobre o aro segura o fechamento (`coming`), bola que some na rede e reaparece logo embaixo entrou (`through`), bola que desce ao lado da rede não entrou. O fechamento conta da hora em que a bola foi vista no aro, não da prevista, e uma segunda bola que não poderia ter caído do aro até ali é ignorada (`stray`). Na bancada, imitando o app: 66 de 66 em cinco vídeos, os mesmos do ajuste; no emulador, 30 de 30 em dois deles; em três fora do ajuste, igual à 0.44 e um arremesso a mais (`ferramentas/bancada.sh` com `CHUA_MODELO=1 CHUA_FOLGA=3000 CHUA_QUADRO=1`).
- Arcos: seguem a bola vista, quadro a quadro, desde a mão (`Flight.snap`, `Flight.grow`). Se a curva contraria a bola, nenhum arco é desenhado.
- Raio-X, leitura do corpo: modelo maior do ML Kit para medir cada arremesso; braços e pernas trocados num quadro voltam ao lugar (`FormReader.sides`), junta que pula sai, e o corpo só é desenhado quando parece um corpo. Os ângulos aparecem só durante o arremesso.
- Raio-X, medidas: o braço do arremesso é o que fica no alto depois da soltura; de costas, o joelho é medido pela altura do quadril; o que a câmera não mostrou (preparação cortada, cotovelo de frente ou de costas) não é medido nem descontado (`FormTest`). `BodyBench` relê no computador os corpos gravados pela versão de prova.
- Raio-X, análise em cenas (`XRayLesson.kt`): Pés, Joelho, Tronco, Braço, Mão e Resultado. A foto chega perto da parte, o ideal aparece ao lado do que a pessoa fez, com uma palavra e uma dica. No treino, um erro e um acerto lado a lado.
- Raio-X, textos que não se contradizem: a comparação e o resumo escolhem a mesma medida (`FormReader.apart`), cada dica diz de qual arremesso fala, um pé no ar não conta como base (`planted`) e braço que a leitura perdeu não é mostrado (`reaches`). "Faltou" e "Passou" viraram "a menos" e "a mais".
- Raio-X, o que a câmera não mostra: de costas, o braço escondido atrás do corpo não é desenhado (`visible`) e o cotovelo só é medido quando aparece (`shows`); sem medida, não conta na nota. O braço do arremesso segue o costume da pessoa (`habit`): uma leitura ruim não troca direita por esquerda. A abertura dos pés aparece em porcentagem da largura dos ombros.
- Toque numa foto do jogador para ver em tela cheia, passar para o lado e aproximar.
- "Sem limite" virou "LIVRE", e os botões da preparação ficam numa linha só, que rola.

## Novidades da 0.44

- Raio-X, análise do corpo redesenhada (`XRayParts.kt`): um quadro só com Pernas, Braço, Tronco e Ritmo. Cada medida é o desenho da articulação sobre a faixa ideal, com um número, quanto faltou ou passou e uma dica. No treino, cada arremesso é um ponto na borda: cheio se entrou, vazado se errou.
- Telas de análise do Raio-X com uma nota grande no topo e o que corrigir, espaços na grade de 8 e poucos tamanhos de letra (13, 16, 28 e 64).
- Raio-X, pés: cada pé no seu círculo, linha pontilhada entre os calcanhares e seta para onde o pé aponta, ao vivo e nas fotos. Área nova "Pés" com a abertura e o alinhamento de um pé com o outro (`FormReader.toes`), medidos na base logo antes da soltura, e os pés de perto.

## Novidades da 0.43

- Raio-X, na câmera: o corpo e os ângulos são marcados em tempo real, com liga e desliga (na tela do Raio-X e no menu da câmera). O modelo carrega enquanto se procura o aro, e jogador mais longe também é marcado.
- Raio-X, análise: até oito fotos por arremesso, rolando para o lado; áreas que abrem e fecham (Pernas, Braço, Tronco e Ritmo); em cada medida, o que a pessoa fez, o ideal e quanto faltou ou passou (`Check.ideal`, `Check.gapText` em `Form.kt`).
- Raio-X, treino: "Acertos e erros" compara os certos com os errados; a lista filtra Todos, Certos ou Errados sem mudar o número do arremesso.
- Raio-X, comparar: tela refeita, com os dois arremessos parados no mesmo momento e as medidas dos dois em volta do ideal.
- "Sem limite" aparece inteiro na escolha de quantos arremessos.
- As bibliotecas do APK vão comprimidas (`useLegacyPackaging`): o arquivo ficou menor.

## Novidades da 0.42

- Raio-X do arremesso (`XRay.kt`, `XRayScreen.kt` e, no motor, `Form.kt`): a cada arremesso, três fotos (Preparação, Soltura e Finalização) com o esqueleto e os ângulos, nota estimada, câmera lenta, comparação entre dois arremessos e resumo do treino. Pela câmera ou num vídeo da galeria. As fotos ficam só no celular. Função fechada: só aparece nas contas liberadas no painel master, em Conta > "Raio-X do arremesso" (coluna `raiox`).
- Vozes do treino: ficaram Voz 1, Voz 2 e Técnico (a antiga Amigo ágil; o código dela no servidor continua `amigo-agil`).

## Novidades da 0.41

- Quem montou um treino vê "Apagar treino" ao lado de "Editar treino", na tela inicial, e também no fim da edição (`DropPlan` em `CoachPlans.kt`). O histórico fica.
- Cor do treino: 11 cores prontas ou qualquer uma, em "Criar cor". O app escurece as claras demais para o nome branco se ler (`readable` em `PlanCovers.kt`). O servidor guarda em `cor`.

## Novidades da 0.40

- Mensagem flash: na tela fica só a imagem e o X para fechar. O toque na imagem abre o link direto, sem os botões "Abrir" e "Ler a mensagem". Na mensagem aberta pelo sininho, a imagem e os links do texto também abrem no toque.

## Novidades da 0.39

- Trocar o e-mail e a senha: em Editar jogador e em Ajustes > Conta e plano (`ChangeMail` em `Mail.kt`). O código vai para o endereço novo e o antigo recebe um aviso. O técnico faz o mesmo em Editar atleta, só nas contas que ele criou e que o atleta ainda não assumiu (`AthleteAccess`).
- "Esqueci a senha" com limite: 3 pedidos, depois espera de 15 minutos, 1 hora, 6 horas e 24 horas (`chua_travas`). O botão mostra quanto falta.
- Quem montou um treino vê o botão "Editar treino" na tela inicial e em Treinos.
- E-mails com a marca, nome da pessoa e resumo (`servidor/src/correio.js`): conta criada, código, senha e e-mail trocados, compra e renovação.
- Vencimento do plano: o servidor olha todas as contas às 6h (Brasília) e escreve na véspera, no dia e nos 3 dias seguintes. No quarto dia a conta passa para o grátis.
- Página de vendas: o botão é "Baixe e Teste Grátis" e sempre entrega a última versão. Painel master, aba Visitas: quantas pessoas baixaram por dia (tocar no número mostra os IPs, guardados por 6 meses), quem está na página agora, em que parte e de onde veio, e os totais por dia, sem cookies nem Google Analytics. O mapa de calor mostra, em cima da própria página, onde ficam mais tempo e onde mais clicam (última hora, dia ou semana).
- Pixel da Meta na página de vendas (`<script id="pixel">` em `site/index.html`): PageView na visita, Lead no toque em baixar, InitiateCheckout no toque que leva ao pagamento. Só liga para quem toca em Aceitar no aviso (`#aviso`, resposta em `labs_pixel` no navegador). Não conta fora do site publicado nem no mapa de calor; na política de privacidade dá para mudar a escolha.
- Janelas de Editar jogador e Editar atleta rolam com a tela deitada ou letra grande.
- Vozes do gerador de vídeo (Amigo ágil, Narrador e Alegre) em Ajustes > Durante o treino > Voz. Rodam num serviço à parte, na pasta `vozes/`; só aparecem quando ele está ligado.
- Servidor: limite e prazo nas conexões com o banco, com aviso claro quando está cheio.

## Novidades da 0.38

- Evolução: a melhor região aparece com nome, cestas e porcentagem grande. Deitado, a lista mostra todas as regiões, da que mais cai para a que menos cai (HeatCourt.kt).
- Tela inicial: segurar a miniatura de um exercício abre a execução em tamanho grande, sem som (Peek em MainActivity.kt).

## Novidades da 0.37

- Plano grátis: a vez da semana é gasta no primeiro arremesso ou aos 10 segundos de exercício (`spend` em `Store.kt`), não mais no fim. Sair no meio, fechar o app ou tocar em "De novo" não dá outra vez.
- Os usos vão para o servidor (`POST /usos`, tabela `chua_usos`, 8 dias): apagar os dados do app ou trocar de celular não recomeça a semana. Vão com um resumo do código do aparelho (`X-Aparelho`), para o limite valer também com outra conta.
- O limite usa a hora do servidor (`TrueTime`): mudar a data do celular não libera antes. Depois de reiniciar sem internet, o app pede conexão para liberar a semana nova.
- Tela inicial: imagens e nomes dos exercícios 20% menores; nas capas de treino, a linha da quadra passa sob os pés, rente ao nome.

## Novidades da 0.36

- Mapa da Evolução: embaixo da porcentagem, as cestas e os arremessos de cada região (`HeatCourt.kt`).
- Celular deitado: menu lateral na altura toda, mapas limitados pela altura da tela com os números ao lado, páginas mais largas e listas em duas colunas (`Duo`, `Grid` e `artWidth` em `Ui.kt`); ficha e editor de treino com a capa fixa à esquerda (`SheetBody`).
- Imagens dos treinos sem corte: `ferramentas/boneco/mede.py` mede cada animação e o app enquadra por essas medidas (`fit` em `Scene`). Rodar depois de gerar animações novas.
- Texto sobre os exercícios num padrão só, a etiqueta de `words` (`BodyScreen.kt`) e `Tag` (`Warm.kt`). Exercício novo escreve sempre por elas; letra dentro de alvo usa `inside`.
- Conta de time: em "Quem vai treinar?", o atleta se escolhe num select (`PickPlayer`).

## Novidades da 0.35

- Treinos do time (Ajustes), refeitos: uma linha por treino com a capa, a duração e os atletas; o toque abre a ficha em tela inteira, com os exercícios na ordem e como cada atleta está (`PlanSheet.kt`).
- Criar e editar treino no mesmo desenho da ficha: cor da quadra à escolha (`cor` em `chua_planos_treino`), atletas escolhidos com rosto e nome, frequência numa linha (`PlanEditor.kt`).
- Mapa da Evolução: cada região pintada pelo aproveitamento, com a porcentagem; o toque conta as cestas de lá (`HeatCourt.kt`).
- Mensagem flash: o toque na imagem abre o link mesmo quando ele foi escrito no texto da mensagem, e aceita o dedo escorregar um pouco.

## Novidades da 0.34

- Mensagem flash: um botão em "Nova mensagem" do painel faz a mensagem abrir sozinha, na tela inteira do celular (`FlashScreen` em `Messages.kt`). Com imagem, é só ela, de ponta a ponta. Com o app fechado chega o aviso, e a tela abre ao entrar.
- Link na imagem: o painel põe um endereço na primeira imagem da mensagem, e o toque leva direto. Só http e https.
- Tela inicial: os treinos viraram capas com cor de quadra e o boneco fazendo o exercício (`PlanCovers.kt`). Gravar ou não é uma chave só.
- Montar treino, refeito (`PlanEditor.kt`): o nome no alto, exercícios em imagens por área, com busca, ordem que se muda arrastando, frequência e atletas cada um na sua página.
- "Esqueci a senha": código de 6 números por e-mail, na entrada do app (`Mail.kt`, `servidor/src/correio.js`). Vale 15 minutos, aguenta 5 erros e só serve no celular que pediu.
- E-mail de conta criada: sai no cadastro pelo app, com Google ou Apple, e quando o técnico cadastra um atleta com e-mail (`CARTAS.criada`, em `servidor/src/correio.js`).
- Confirmação de e-mail: a compra feita com o e-mail de uma conta só entra nela depois que a pessoa confirma o endereço. Quem errou o e-mail ao criar a conta corrige na mesma tela.
- Assinaturas na Greenn: 4 produtos e 14 links em `servidor/src/greenn.js`. Os botões de compra aparecem quando `GREENN_SEGREDO` está preenchido.
- Vagas do time reconhecidas também no cartão parcelado com juros.
- "Esqueci a senha" e a confirmação só aparecem depois de configurar o e-mail no Easypanel (`servidor/README.md`, "E-mail").

## Novidades da 0.33

- O app se chama **LABS Mais Basquete**. Marca nova: a bola dentro de um frasco de laboratório e LABS na altura das duas linhas de "Mais Basquete" (`Logo.kt`, `ic_fg.xml`, `site/index.html`, `master.html`; as letras são Roboto, Apache 2.0, já em desenho). Continuam com o nome antigo só as partes técnicas: pacote `app.chua.basquete`, tabelas `chua_`, endereços e este repositório.
- Tela inicial: treino escolhido (`PlanPicker`, `Store.choosePlan`) mostra só os exercícios dele, com o que já foi feito marcado; cada treino guarda as próprias marcas, e elas zeram no dia seguinte se o treino não terminou (`Pace.turn`). "Mostrar todos os exercícios" desfaz a escolha.
- Uniforme do time salvo na conta do técnico (`PATCH /time {uniforme}`) e "Usar uniforme do time" ao personalizar o atleta.
- Plano VIP, individual ou time, dado pelo painel master por dias, meses, anos ou vitalício, com quantidade de jogadores.
- Treinos do time em cartões separados; exercícios por área, abrindo uma de cada vez. Ao salvar, o técnico vê quem recebeu o aviso, e quem não recebeu e por quê.
- Miniatura do exercício no canto inferior da câmera (liga e desliga em Ajustes) e recomendação do celular na horizontal.
- Exercício novo: Ritmo em três alturas (`Mode.HEIGHTS`), 20 s por altura e 10 s de descanso, com uma mão e depois com a outra, joelhos flexionados.

## Novidades da 0.32

- Planos refeitos (`PlansScreen.kt`): Individual ou Time, uma quantidade de jogadores que vale para o mensal e o anual, os dois preços lado a lado num cartão só e um botão com o valor. Economia do anual calculada pelos preços.
- Nível do exercício em estrelas (1 a 3) nos cartões da tela inicial e na cena do exercício aberto (`LevelStars`). As metas alcançadas aparecem por escrito no cartão. No aquecimento, a etapa fica só na ficha.
- Nome do exercício no cartão numa linha só: quando não cabe, rola devagar enquanto está na tela (`RollingName`).
- Página: o print aberto não tem mais frase embaixo; prints novos do Duelo de reação, OnFire, zigue-zague e pescoço.

## Novidades da 0.31

- Animações: o chão fica parado e o jogador no mesmo nível em todos os exercícios. O zigue-zague e a volta no cone foram refeitos de lado (imagem larga, câmera quase na altura do chão; `span` no `meta.json`); saiu a aproximação da câmera nos aquecimentos e o piso que corria.
- Ficha do exercício (`Drill.facts()`): duração, repetições, séries, sentidos, percursos e nível, cada um com o seu nome e sem repetir. Testes em `FactsTest`.
- Históricos: dia e resultado 20% menores; o detalhe do treino usa o mesmo resumo do histórico do exercício (número principal à esquerda, os outros à direita).
- Treinar, no menu, sempre leva ao alto da página inicial.
- Página: a quantidade de jogadores escolhida vale para o mensal e o anual; no celular a bola da capa encosta no topo.

## Novidades da 0.30

- Categoria "Controle de bola": 13 exercícios guiados, em 4 grupos (parado, com drible, em movimento, coordenação), com objetivo, nível, passo a passo, cuidados, cronômetro e botão "Concluir". Cadastro em `Control.kt`; usa o mesmo motor do aquecimento guiado (`Warm.kt`). Entraram só os que o app ainda não tinha.
- 14 animações novas do mesmo boneco em `ferramentas/boneco/boneco.py`. `python3 boneco.py confere [clipes]` mede se a bola atravessa o corpo ou o chão, se a mão acompanha a bola e se o pé pisa no cone.
- Históricos refeitos (`Log.kt`): um dia por data, mês separado, resultado grande à direita e barra de aproveitamento; o recorde contorna a linha toda. Resumo do exercício com a melhor marca em destaque.
- Preços novos: Pro R$ 19,90 e R$ 199,00; time com pacotes de 5, 10, 20, 30, 40 ou 50 jogadores. Quem já assinava mantém preço e vagas.

## Novidades da 0.29

- Exercícios de corpo e arremesso: botão gravar na tela do exercício, que vira "parar" enquanto grava. O vídeo vai para a galeria com o placar.
- Treino do técnico: "Gravar os exercícios" faz cada exercício daquele treino começar gravando sozinho; dá para parar em cada um.
- O técnico escolhe quantas repetições o atleta faz nos exercícios de repetição (fica no mesmo campo `tempos` do treino, chave `<exercício>:rep`).
- Histórico do arremesso livre (botão ao lado de "Usar vídeo") com o mesmo visual da aba Histórico, inclusive segurar para apagar.
- Novo exercício: Flexão, contada pelo ângulo do cotovelo com o corpo de lado para o celular.
- Com "Técnico" escolhido, o boneco aparece de terno em todos os exercícios: as máscaras ganharam materiais novos (pele do braço, da canela, decote e gravata) e o app troca as cores.
- Seletor de jogadores 10% maior; cores do personagem numa linha só.
- Servidor: e-mail temporário também pelo MX do domínio.

## Novidades da 0.28

- Evolução > Medalhas: no celular cabem 3 por linha, sempre.
- Com "Técnico" escolhido na conta de time, o boneco da tela inicial aparece de terno e calça cinza, camisa branca, gravata cinza e sapato preto. A animação de terno sai do mesmo gerador (`ferramentas/boneco/boneco.py`, clipe `arremesso_tecnico`), sem máscara de cores.
- Personagem: além das cores prontas, o botão + abre uma cor feita à mão (cor, intensidade, brilho ou código). Ela pode ficar guardada nas cores do time e aparece para todos os jogadores daquele celular; segure numa cor do time para tirar.

## Novidades da 0.27

- Ajustes > Durante o treino > Voz: escolha a voz que fala no treino, com botão para ouvir antes. Duas fontes, as duas grátis:
  - as vozes em português do próprio celular (as do Google que usam internet são as mais naturais);
  - as vozes naturais do LABS Mais Basquete (Dora, Alex e Santa), feitas no servidor pelo Kokoro, modelo aberto de licença Apache 2.0. Cada frase é gerada uma vez e guardada no servidor e no celular; sem internet, ou se o servidor demorar, fala a voz do celular.
- A voz escolhida também entra no vídeo gravado.
- Como ligar as vozes do servidor: veja "Vozes" em `servidor/README.md`.

## Novidades da 0.26
- Seletor da página inicial: o técnico vê todo o time como "#1 - Nome", em linhas compactas; inativos aparecem apagados. Escolhido, mostra só o primeiro e o último nome.
- Histórico: os círculos por região têm os acertos em verde (a mesma cor do mapa), número legível e cabem 3 por linha.
- Servidor recusa e-mail temporário e bloqueia o IP de quem tentou (`chua_ips_bloqueados`); o master libera em Segurança e pode bloquear domínios a mais (`chua_emails_bloqueados`).
- Lojinha no painel: lista de produtos e categorias compacta, com botões de editar e apagar; renomear e criar categoria numa janela do painel (o `prompt()` do navegador era bloqueado). As opções "O que aparece no app" ficam numa linha; o aviso de link recusado diz qual loja e o motivo.
- Leitura de links: todas as fotos da página para escolher; preço procurado também em ofertas em JSON; Mercado Livre e Shopee pela API oficial quando as chaves estão no Easypanel.
- Lojinha do app relê os produtos a cada 20 s e ao voltar para o app.
- Painel no celular: menu só com ícones.

## Novidades da 0.25
- Só o técnico monta treino para os outros. Na página inicial ele aparece como "Técnico" e pode abrir a visão de um atleta; o treino do time só se cria sem atleta escolhido. O jogador cria treinos só para ele.
- Tempo de cada exercício ajustável no treino montado (`tempos` em `chua_planos_treino`), sem mudar o exercício fora dele.
- Voltar de um exercício devolve à mesma tela, no mesmo ponto, com o treino ainda aberto.
- Nome do time editável e recorte da foto de perfil (`Crop.kt`).
- Histórico compacto, com "Time todo" ou um atleta, seleção com toque longo e datas em dd/mm/aaaa. No resultado, cada região da quadra tem um anel de aproveitamento.
- Topo fixo (voltar, título e botão) nos Ajustes, em Mensagens e na Lojinha; mensagens com lista e popup novos.
- Lojinha: mostra só nome, preço e descrição, cada um ligado ou desligado no painel. O leitor entende links de afiliado de várias lojas e redes, e também a mensagem inteira copiada da loja.
- Duelo de reação com os dois jogadores na demonstração. `StressTest` e `DrillsTest` passam todos os exercícios por situações difíceis; o Memória não perde mais as luzes quando o celular gira.
- Página: telas do app em linha e o treino contado em balões.

## Novidades da 0.24
- Desafios: seção nova com Duelo, Duelo de reação e **OnFire**, em que dois jogadores arremessam ao mesmo tempo na mesma cesta. `Duo` roda dois `ShotEngine` no mesmo quadro (um por lado do aro) e `Players` decora as cores da camisa e do calção de cada um, só na memória e só durante o jogo. Dá para jogar contra um convidado, que não fica guardado.
- Exercícios: só conta o movimento completo, feito pela mesma pessoa. Saltos contam na aterrissagem, e agachar pela metade, recuar da câmera ou outra pessoa passar na frente não contam.
- Treinos mostram quem criou. O jogador monta treinos só para ele e não muda os do técnico; no treino do time, nenhum atleta vem marcado.
- Cartões de treino iguais nas duas áreas, nível junto da imagem, bolinhas do arremesso por arremesso mais juntas, story com a imagem que está na tela e lojinha com visual novo.
- Links curtos da Shopee trazem nome e foto (o preço a Shopee não mostra: é digitado no painel).

### Quanto o OnFire acerta
- Simulação (`DuoTest`): 95% dos lances com o dono e o resultado certos; 93% com o modelo lento.
- Imagem real montada (`AutoTest.dois`: lances de verdade, o segundo jogador é o vídeo espelhado com a camisa tingida): 43 de 50 com o modelo a cada 170 a 230 ms, sem trocar o jogador; 39 de 50 (3 com o jogador trocado) a cada 100 ms; 31 de 50 (3 trocados) a cada 330 ms, um celular lento. Quase todo erro é de duas bolas chegando ao aro com menos de 0,2 s de diferença. Falta medir com dois jogadores filmados juntos de verdade.

## Novidades da 0.23
- Lojinha: produtos com link de parceiro, em grade, separados por categoria e com pesquisa. O ícone fica no topo da página inicial, ao lado do sininho.
- Painel master, aba Lojinha: categorias (com ordem), produtos com imagem e preço lidos da página da loja, preço relido a cada 6 horas e cliques contados.
- Página inicial sem a caixa de dias seguidos; treinos do técnico numa caixa recolhida (dois à vista, o resto rolando), atalho para todos os treinos, e treino feito sai da inicial até liberar de novo.
- "Já tenho conta" abre o login num popup.

## Novidades da 0.22

- Contagem: cesta que sai da rede andando de lado não vira mais erro; corte no vídeo ou aro fora da imagem no meio do lance não conta erro que ninguém viu.
- Explicação do exercício com voz, e botão de ligar e desligar no canto.
- Entrada nova, com Google e Apple (quando configurados no servidor); foto de perfil ou do time.
- Mensagens: janela no alto, links que abrem, fotos em miniatura embaixo do texto; aviso de treino criado ou alterado; o master apaga só do painel ou de todos.
- Resultado, evolução, medalhas e ajustes refeitos; nível do exercício só na imagem; arco do histórico com 85% da largura do arco ao vivo.
- Painel: página Registros (autorizações, ações e Greenn), busca e filtros para escolher quem recebe a mensagem.
- Servidor: limites menores para tudo que é enviado e registro de todas as autorizações, com o responsável do menor. Ver `servidor/README.md`.

## Novidades da 0.21

- Mensagens na hora com o app aberto (o servidor segura a conexão até haver novidade) e, com o Firebase ligado no servidor, também com o app fechado.
- Painel master redesenhado: menu lateral, gaveta de detalhes, seleção de várias mensagens para apagar e checks de enviada, aberta e lida que mudam sozinhos.
- Tela de termos, lista de mensagens e mensagem aberta refeitas; nomes de exercício inteiros; número e altura na mesma linha.
- Idade e nome do responsável no cadastro; motivo da câmera e dos avisos antes do pedido do Android; botão "Já paguei, atualizar meu plano"; limite do grátis também por aparelho.
- Servidor: página para excluir a conta, senha vazada recusada, anexos conferidos e sem GPS, limite semanal conferido também no servidor. Ver `servidor/SEGURANCA.md`.

## Novidades da 0.20

- Aquecimento – Basquete: 15 exercícios em 4 etapas com o boneco animado, setas, voz e contagem, mais a rotina completa.
- Treinos do técnico com frequência (ex.: uma vez a cada 2 dias), edição, desativação e histórico agrupado por treino, para o atleta e para o time inteiro.
- Mensagens do master com sininho, notificação e anexos; painel com enviada, aberta e lida.
- Ajustes refeitos em menu; jogadores com número e nome, arrastados entre ativos e inativos.
- Tela inicial: o texto não fica mais sobre o boneco; ícone de histórico ao lado de Usar vídeo.
- Convites e times ficam guardados no celular e não somem ao atualizar.

## Novidades da 0.18

- Conta nova começa sem treinos: os da conta anterior do mesmo celular ficam guardados à parte e voltam quando ela entrar de novo.
- Limite da semana com contador em dias e horas e o botão Assinar plano.
- Ajustes > Conta: assinar e trocar de plano, com pagamento na Greenn.
- Histórico: selecionar um, vários ou todos os treinos e apagar.
- Painel master: altera plano, vagas, validade, nome, e-mail e pagamentos de qualquer conta.

## Novidades da 0.17

- Sem conta, o app abre em entrar ou criar conta. Senha de 8 caracteres ou mais, com aceite dos termos.
- Claro e escuro viraram ícones (sol e lua) na linha do título Tela, em Ajustes > App.
- Cobrança pela Greenn no lugar da Kiwify: vagas do time contadas pelo valor pago.
- Segurança e LGPD: limite de tentativas, verificação em duas etapas no painel, registro de acessos, cópia dos dados e exclusão da conta no app, termos e privacidade na página. Ver `servidor/REQUISITOS.md` e `servidor/SEGURANCA.md`.
- No app: trocar a senha e sair do time.
- Página: foto da capa mais baixa, da bola até a cintura.

## Novidades da 0.16

- App ligado ao servidor (`dominios-chua-api`): conta, time, sincronia e planos passam a valer. Sem plano pago, vale o grátis.
- Treinos do técnico: o técnico escolhe exercícios e atletas; o treino aparece na tela de treinar do atleta, com visto no que já foi feito.
- Histórico de pagamentos na aba Conta (o atleta vê o do plano do time, sem valores).
- Painel master no servidor (`/lps`, também em chua.maisbasquete.com.br/lps): lista contas, dá plano, troca senha, desconecta, apaga e mostra todos os pagamentos.

## Novidades da 0.15

- Conta com e-mail e senha, aberta em um celular por vez; ao entrar num celular novo, o histórico vem junto.
- Plano de time: o técnico cria atletas (com e-mail e senha para o celular deles) ou convida quem já tem conta; ativos e inativos conforme as vagas; o treino do atleta aparece para o técnico assim que termina.
- Planos por assinatura (servidor em `servidor/`), grátis com um teste de arremessos e um exercício de cada série por semana, 3 dias de carência depois do vencimento. Só passa a valer quando o servidor estiver no ar e o endereço entrar no app.
- Ajustes em abas com molduras; exercícios espalham os alvos por mais área da tela.

## Novidades da 0.14

- Ajustes: cada jogador num cartão com o rosto do próprio boneco (abre o visual) e um lápis (nome e altura); altura em metros e selo de quem está treinando.
- Tela inicial: Arremessar e Usar vídeo do mesmo tamanho, ocupando a linha inteira; bonecos sem redução de resolução.
- Página: capa inteira no celular, passos em cartões numerados, cada plano numa tela e total do time na linha do seletor.

## Novidades da 0.13

- **Apuração do arremesso mais precisa**, medida em 900 arremessos simulados (câmera a 15, 30 e 60 quadros por segundo): em celulares lentos os erros de contagem caíram pela metade (de 16% para 7%). Com poucos quadros dentro da rede, vale onde a bola cruzou o aro; arremessos bem retos agora também abrem o lance.
- **Histórico de arcos novo:** cada arco é um cometa que nasce transparente na mão e termina num ponto (cesta) ou num × (erro). Só os últimos 8 ficam na tela, o mais recente mais forte. Igual no vídeo gravado.
- **Menu antes do play:** ao analisar um vídeo ou treino ao vivo, o menu aparece já no carregamento, para ligar gravação e arcos antes do primeiro arremesso.
- **Personagem certo em toda a demonstração:** dois quadros do arremesso mostravam o visual antigo; corrigido.
- **Exercícios:** em "Cortar no ar", bolas sumiam ao nascer e contavam como perdidas a partir do nível 2; no salto vertical, aterrissar um passo à frente travava a contagem. Os dois corrigidos, com testes.

## Novidades da 0.12

- Arco nasce na mão do atleta, acompanha a bola em tempo real e fica 1 segundo depois da queda. Com o histórico ligado, o último arco fica forte e os anteriores mais claros.
- Gravação corta 1,5 s depois da bola cair e volta 1 s antes do próximo arremesso, agora com os sons e a voz do app no vídeo. Em Ajustes dá para escolher quais sons entram na gravação.
- Mapa usa também o ângulo da tabela quando as linhas da quadra não aparecem.
- Voz guia os exercícios ("sobe", "desce", "salta", correções de postura). Voz e sons silenciam separados.
- Personagem do jogador: pele, cabelo, camisa, detalhes, tênis e número, em Ajustes > Jogadores.

## Novidades da 0.11

- **Histórico com datas:** atalhos (tudo, 7 e 30 dias) e um calendário para escolher começo e fim, na aba Histórico e no histórico de cada exercício. A lista carrega de 10 em 10 conforme se rola a tela.
- **Story novo:** dois desenhos (Placar, com data, estrelas, os três números, o desenho do treino e cada arremesso; e Cartaz, com o boneco) e três fundos para qualquer um deles: arte do app, uma foto sua ou sem fundo. As imagens são montadas fora da linha da tela.
- **Tema claro ou escuro** em Ajustes. A tela da câmera fica sempre escura.
- **Volta ao mesmo ponto:** sair de um exercício devolve a tela inicial (e cada fileira de treinos) onde ela estava; o histórico também guarda a posição e o período.
- **8 treinos novos (61 no total), do fácil ao difícil:** Par ou ímpar, Conte e toque, Sequência, Cor certa, Memória e Mente total (lógica com bola, em Mente rápida), Circuito iniciante e Drible básico. Cada um com demonstração própria. Regras em `MoveGame.kt`, testadas em `MoveGameTest` (chutar respostas não pontua; sem driblar vale menos).

## Novidades da 0.10

- **Arco só do arremesso:** a linha é uma curva física única, do momento em que a bola sai da mão até o aro (`Flight.kt`). Subida com a bola na mão, drible e autopasse não viram risco. Se a bola quase não foi vista, o app prefere não desenhar.
- **Histórico de arcos** com metade da largura da linha do arremesso.
- **Vídeo gravado** sem a área de tempo, e mensagem de cesta ou erro pequena.
- **Tabelinha** que cai no meio do aro conta como cesta; bola quicando longe do aro não vira erro.
- **Desafio de 3 pontos:** cinco posições, cinco bolas em cada uma, 70 segundos, última bola vale 2.
- **Abdominais** na seção de treino intenso (5 exercícios e um circuito).
- **Demonstração própria de cada exercício**, com cronômetro nos que têm tempo.
- **Story do resultado:** números sobre uma foto, fundo transparente para colar, ou a arte do app.
- **Sons** de rede, ferro e bola passando longe no lugar da voz dizendo acertou ou errou (`ferramentas/sons/sons.py`).
- **Tela deitada** redesenhada e números grandes em tamanhos mais equilibrados. O treino do dia saiu.

## Como decide acerto ou erro
1. O modelo de visão acha o aro (ou o usuário toca nele, se preferir); a largura dele (45,7 cm) dá a escala da imagem.
2. Um objeto do tamanho da bola que cai com a gravidade esperada e passa acima do aro vira arremesso.
3. Abaixo do aro compara a descida com a queda livre. A rede freia a bola e tira o movimento lateral; se nada disso aconteceu, passou por fora.
4. O modelo de visão também vê a bola algumas vezes por segundo. Antes de contar, o motor confere o veredito da física com essas posições: bola atravessando o aro vira cesta, bola que espirra para o lado ou volta para cima vira erro, e um lance em que o modelo viu a bola longe do aro é descartado (era gente se mexendo perto da tabela).
5. Lances que o rastreio da física perdeu (bandeja, câmera andando, aro pequeno, tabela de acrílico em que o rastreio não trava) são contados só pelo que o modelo viu: bola descendo junto do aro ou espirrando dele.

## Como sabe de onde foi o arremesso
Com o aro no lugar, testa posições de câmera até as linhas FIBA desenhadas caírem sobre as linhas da imagem. Só aceita encaixe bom (`Courts.GOOD`).
O lugar é o dos pés de quem soltou a bola. Sem linhas visíveis, `Placer` estima pela altura do jogador, pelos pés, pela lente da câmera e pelo tempo de voo. Todo arremesso ganha uma marca: se nem o jogador foi visto, ela sai da direção e da duração do voo e é só aproximada.

## Gravar treino
O botão Gravar treino grava a imagem com o placar, o arco e o aviso de cesta por cima (`Recorder`, MediaCodec H.264).
O vídeo vai para a galeria, pasta Filmes/LABS Mais Basquete (no Android 8 e 9, para a pasta do app). O desenho roda numa linha separada, com uma fila curta que absorve os soluços do celular, e cada quadro leva a hora em que a câmera o viu: é o que deixa o vídeo liso.
Com a câmera ao vivo, `Reel` guarda só os arremessos: de 2 segundos antes de a bola sair da mão até 2 segundos depois do resultado.

## Vídeo da galeria
Depois de achar o aro há uma contagem de 3 segundos, e a análise já corre nela: fica até 3 segundos na frente do que a tela mostra (`Looks.MAX`). Por isso o vídeo toca na velocidade normal e o resultado sai junto com a bola no aro.
`Looks` decide o que o modelo olha: a imagem toda de vez em quando e, no meio, só um recorte em volta do aro, bem mais barato. `ferramentas/modelo.py` gera o modelo de tamanho variável.

## Exercícios de corpo inteiro
`Legs` mede agachamento, salto, joelho alto, pés abertos e mão no chão em relação ao tamanho da pessoa; `MoveGame` aplica as regras. `LegsTest` confere que quem faz pontua e que ficar parado ou mexer só os braços não vale nada.

## Atleta das apresentações
Os quadros em `assets/atleta` são renderizados no Blender a partir de capturas de movimento reais da Carnegie Mellon (mocap.cs.cmu.edu, uso livre) num corpo do MPFB/MakeHuman (CC0), com uniforme e bola feitos nos scripts de `ferramentas/boneco`.
`render.sh anima.py <pasta>` renderiza um movimento (`CHUA_CLIP=clipe,início,fim,bola`), `todos.sh <pasta>` renderiza os sete do app e `empacota.py <renders> app/src/main/assets/atleta` converte para WebP.
Os objetos de cada desafio (alvos, bolas caindo, aro) continuam desenhados em código por cima (`Art.kt`).

## Licença do modelo
`visao.onnx` vem de MTerryJack/Element-Detect-Basketball (Hugging Face), que não declara licença, e foi treinado sobre o YOLOv8 (AGPL-3.0).
Para uso próprio não há problema. Antes de publicar ou vender o app, troque o modelo ou acerte a licença.

## Comandos
    ./gradlew :core:test              # motor contra 160 arremessos simulados
    ./gradlew :app:assembleRelease    # APKs em app/build/outputs/apk/release

`CHUA_SEED=5001` troca os arremessos simulados. `CHUA_VIDEOS=<pasta>` roda vídeos reais (formato em `RealVideoTest.kt`).
`FullVideoTest` e `FilmedTest` rodam vídeos inteiros e uma tela filmada (formatos nos próprios arquivos).
`AutoTest` roda vídeos sem marcar o aro, com as caixas do modelo em arquivos `.det` (`CHUA_AUTO=<pasta>`; `ferramentas/prep.sh` prepara o vídeo e gera os `.det` e `ferramentas/auto.sh [clipe] [log]` roda o teste).
Para a sensibilidade foram usados, além dos seus vídeos, trechos de jogos e de um estudo científico com licença CC BY (Wikimedia Commons, PLOS One): só para teste, nada disso vai dentro do app.
Nas versões debug e prova (`:app:assembleProva`, rápida como a final), `am start -n app.chua.basquete/app.chua.MainActivity -e treino drible_alvo -e video file:///...` abre um treino com um vídeo no lugar da câmera.
A versão release está assinada com a chave de depuração: serve para instalar direto, não para a Play Store.

### Silhueta do atleta (v0.5)
Os quadros renderizados viram silhueta esportiva com `ferramentas/boneco/silhueta.py <origem> app/src/main/assets/atleta`
(corpo escuro, contorno laranja, bola com a cor original). Rode sobre os quadros WebP coloridos que saem do `empacota.py`. (Histórico: desde a 0.8 vale o boneco abaixo.)

## Boneco (v0.8)
O atleta das telas é um boneco de brinquedo em blocos, desenhado e animado por `ferramentas/boneco/boneco.py`, sem captura de
movimento nem Blender: `python -I ferramentas/boneco/boneco.py app/src/main/assets/atleta [movimento ...]` (precisa de numpy e pillow).
Os scripts das versões anteriores (`blocos.py`, `atleta.py` e outros) ficaram só como referência.

## Testes com vídeo
`AutoTest` roda o motor inteiro fora do celular com vídeos em `.yuv` e caixas em `.det` (veja `ferramentas/prep.sh`).

## Página de vendas
`site/` é a página do app (HTML único com imagens ao lado, sem etapa de montagem). Abra com `python3 -m http.server` dentro da pasta. As imagens saem do próprio app; a lista de treinos vem de `Drills.kt`.
