# Vozes do LABS Mais Basquete

As três vozes do gerador de vídeo (Amigo ágil, Narrador e Alegre) falando no treino. Roda no próprio servidor, sem custo por uso, com o [Pocket TTS](https://github.com/kyutai-labs/pocket-tts) (código MIT, modelo CC-BY-4.0).

## 1. Fazer os arquivos das vozes (uma vez só)

Cada voz é um arquivo em `vozes/vozes/`: `amigo-agil.safetensors`, `narrador.safetensors` e `alegre.safetensors`. O modelo que aprende uma voz pede conta no Hugging Face:

1. Entre em https://huggingface.co/kyutai/pocket-tts e aceite os termos.
2. No computador, entre com `hf auth login`.
3. Para cada voz: `pocket-tts export-voice --language portuguese padrao-narrador.wav vozes/vozes/narrador.safetensors`

Só o resultado vai para o servidor, que não precisa da conta do Hugging Face.

## 2. Ligar no Easypanel

1. Projeto "dominios", novo App com o nome `chua-vozes`, do mesmo GitHub, caminho de build `/vozes`, usando o Dockerfile.
2. Em Montagens, um volume em `/modelo`. Não crie domínio: só a API usa este serviço.
3. No app `chua-api`, em Ambiente, acrescente `VOZES_URL=http://chua-vozes:8880` (se o Easypanel mostrar outro endereço interno, use o dele) e implante.

Sem `VOZES_URL`, as três vozes não aparecem no app e nada mais muda.
