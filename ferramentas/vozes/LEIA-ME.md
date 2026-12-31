# Gravar as falas do app (voz Amigo ágil)

O app só fala em voz natural as frases que estão gravadas em `servidor/vozes/amigo-agil/`. Frase sem gravação sai na voz do celular.

**Quando gravar:** toda vez que o app ganhar ou mudar uma frase falada (exercício novo, aviso novo). O teste `FalasTest` acusa o que falta e escreve a lista de hoje em `app/build/falas.txt`.

1. Atualize a lista: rode `./gradlew :app:testDebugUnitTest --tests app.chua.FalasTest`. O `grava.py` lê direto de `app/build/falas.txt`.
2. Abra o estúdio no Kaggle (grátis, 30 h de placa por semana): notebook com **Settings > Accelerator > GPU T4 x2** e internet ligada, e rode a célula do audio.cpp, a do notebook `colab_audio_cpp.ipynb` do projeto. O endereço `https://….trycloudflare.com` muda a cada vez.
   Se aparecer "CUDA::cuda_driver ... not found", a versão mais nova do audio.cpp não traz o pacote CUDA 12.8 que a célula procura. Fixe a última que traz, trocando no texto da célula `0xShug0/audio.cpp/releases/latest` por `0xShug0/audio.cpp/releases/tags/v0.9.9` (só esse endereço: o do `cloudflared` continua em `latest`).
3. Na pasta `ferramentas/vozes`, com `REFS` = pasta das amostras da voz (fica só no Drive, não vai para o GitHub):

       python3 grava.py grava   URL "$REFS" trabalho amigo-agil
       python3 grava.py confere URL "$REFS" trabalho amigo-agil
       python3 grava.py entrega URL "$REFS" trabalho amigo-agil

   `grava` só faz o que falta, ouve cada trecho na hora e tenta de novo se não saiu igual ao texto. `confere` ouve tudo outra vez, já cortado. `entrega` passa para `servidor/vozes`.
4. Rode os testes do servidor, envie ao GitHub e clique em **Implantar** no `chua-api`. O app não precisa de versão nova.
5. Pare a sessão do Kaggle, para não gastar as horas da semana.

Aprendido: o estilo da voz tem de ser pedido em português e os números escritos por extenso; em inglês, frases curtas saem com sotaque ("18" virava "eighteen"). Sem placa funciona com `--sem-placa`, mas leva cerca de 7 horas.
