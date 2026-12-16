# Chuá

App Android nativo (Kotlin, Compose, CameraX) que conta cestas e erros pela câmera do celular, sem internet.

- `core/`: motor em Kotlin puro. `ShotEngine` recebe quadros e devolve arremessos; `HoopTracker` segura o aro se a câmera mexer e `HoopLook` o reconhece de novo depois de um giro, zoom ou corte; `DribbleCounter` e `MoveGame` contam dribles e cuidam das regras dos desafios de toque; `BlobDetector` acha objetos em movimento do tamanho da bola.
- `core/` também: `Sight`/`AutoHoop` usam o que o modelo de visão viu para achar o aro e o arremessador; `Courts` encaixa as linhas da quadra FIBA na imagem e diz de que lugar saiu o arremesso.
- `app/`: câmera, telas, treinos e histórico (SQLite). `Vision` roda o modelo (`assets/visao.onnx`, ONNX Runtime) e `Eyes` distribui o que ele vê.

## Como decide acerto ou erro
1. O modelo de visão acha o aro (ou o usuário toca nele, se preferir); a largura dele (45,7 cm) dá a escala da imagem.
2. Um objeto do tamanho da bola que cai com a gravidade esperada e passa acima do aro vira arremesso.
3. Abaixo do aro compara a descida com a queda livre. A rede freia a bola e tira o movimento lateral; se nada disso aconteceu, passou por fora.
4. O modelo de visão também vê a bola algumas vezes por segundo. Antes de contar, o motor confere o veredito da física com essas posições: bola atravessando o aro vira cesta, bola que espirra para o lado ou volta para cima vira erro, e um lance em que o modelo viu a bola longe do aro é descartado (era gente se mexendo perto da tabela).
5. Lances que o rastreio da física perdeu (bandeja, câmera andando, aro pequeno, tabela de acrílico em que o rastreio não trava) são contados só pelo que o modelo viu: bola descendo junto do aro ou espirrando dele.

## Como sabe de onde foi o arremesso
Com o aro no lugar, testa posições de câmera até as linhas FIBA desenhadas caírem sobre as linhas da imagem. Só aceita encaixe bom (`Courts.GOOD`).
O lugar é o dos pés de quem soltou a bola. Sem linhas visíveis, ou sem o aro e o arremessador na imagem na hora do arremesso, fica sem posição.

## Gravar treino
O botão Gravar treino grava a imagem com o placar, o aro, o arco e o aviso de cesta por cima (`Recorder`, MediaCodec H.264).
O vídeo vai para a galeria, pasta Filmes/Chuá (no Android 8 e 9, para a pasta do app). O desenho roda numa linha separada e pula quadros se o celular não der conta, para não atrasar a contagem.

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
`AutoTest` roda vídeos sem marcar o aro, com as caixas do modelo em arquivos `.det` (`CHUA_AUTO=<pasta>`; `ferramentas/det.py` gera os `.det` e `ferramentas/auto.sh [clipe] [log]` roda o teste).
Para a sensibilidade foram usados, além dos seus vídeos, trechos de jogos e de um estudo científico com licença CC BY (Wikimedia Commons, PLOS One): só para teste, nada disso vai dentro do app.
Nas versões debug e prova (`:app:assembleProva`, rápida como a final), `am start -n app.chua.basquete/app.chua.MainActivity -e treino drible_alvo -e video file:///...` abre um treino com um vídeo no lugar da câmera.
A versão release está assinada com a chave de depuração: serve para instalar direto, não para a Play Store.

### Silhueta do atleta (v0.5)
Os quadros renderizados viram silhueta esportiva com `ferramentas/boneco/silhueta.py <origem> app/src/main/assets/atleta`
(corpo escuro, contorno laranja, bola com a cor original). Rode sobre os quadros WebP coloridos que saem do `empacota.py`.

## Boneco (v0.8)
O atleta das telas é um boneco de brinquedo em blocos, desenhado e animado por `ferramentas/boneco/boneco.py`, sem captura de
movimento nem Blender: `python -I ferramentas/boneco/boneco.py app/src/main/assets/atleta [movimento ...]` (precisa de numpy e pillow).
Os scripts das versões anteriores (`blocos.py`, `atleta.py` e outros) ficaram só como referência.

## Testes com vídeo
`AutoTest` roda o motor inteiro fora do celular com vídeos em `.yuv` e caixas em `.det` (veja `ferramentas/prep.sh`).
