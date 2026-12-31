# Servidor do LABS Mais Basquete

Contas, um celular por conta, times, convites, treinos sincronizados e assinaturas pela Greenn.
Node 22 + Postgres. **Toda tabela do banco começa com `chua_`.**

## Regras que o servidor aplica

- **Conta:** e-mail e senha (mínimo 8 caracteres). Entrar em outro celular derruba o anterior: o celular antigo recebe `outro_celular` e volta para a tela de entrar.
- **Grátis:** toda conta sem plano pago. O app libera um teste de arremessos por semana e um exercício de cada série por semana. O histórico nunca é apagado.
- **Pro (individual):** tudo liberado, um jogador só (não adiciona atletas).
- **Time:** o admin cria atletas até o número de vagas do plano. Com e-mail e senha, o atleta treina no próprio celular e o treino aparece para o admin assim que chega. Quem já tem conta recebe um convite para aceitar.
- **Vagas:** quem paga o próprio plano Pro não ocupa vaga. Se o plano diminuir (ex.: de 20 para 10), os que sobram ficam inativos: aparecem na lista, mas não lançam treinos. O admin escolhe quem fica ativo (desativa um para ativar outro). Se um atleta para de pagar o próprio plano e não há vaga, ele fica inativo e a conta dele vira grátis.
- **Atleta de time:** tem tudo liberado enquanto está ativo e o plano do time está em dia. Se o time para de pagar, todos voltam ao próprio plano (ou ao grátis) até o time pagar de novo. Quem é removido também: volta para a própria assinatura, se estiver paga, ou para o grátis.
- **Frequência dos treinos do técnico:** `vezes` a cada `dias`. O app não deixa refazer antes do prazo. O técnico edita, desativa e apaga o treino; apagar não mexe no histórico dos atletas.
- **Mensagens:** o master envia texto, imagem, vídeo e arquivos para todos ou para contas escolhidas por busca, tipo de conta e situação do pagamento. Até 3 anexos: foto de 1,5 MB e 1.600 pixels de lado (o painel encolhe antes de mandar), vídeo de 10 MB e PDF de 3 MB; 500 MB no total. O painel mostra enviada, aberta e lida, 10 por página. Ao apagar, escolha entre tirar só do painel ou também do app de quem recebeu.
- **Mensagens automáticas:** em Mensagens, Automáticas, o master cria regras e o servidor envia sozinho, com aviso no celular (`src/regrasmsg.js`, conferidas a cada 5 minutos).
  - Quando: N dias depois de criar a conta (0 = na hora), criou a conta e não voltou, N dias sem abrir o app, N dias sem treinar. Os dias são do calendário de Brasília e cada regra tem um horário.
  - Uma mensagem automática por pessoa por dia, fora a de boas-vindas na hora. Entre regras iguais de 3 e 7 dias, vai a mais longa que já venceu. Quem voltou e sumiu de novo recebe outra vez.
  - A última vez no app (`vista_em`) começa a contar quando esta versão entra no ar: as contas antigas não aparecem como sumidas antes disso.
- **Aviso de treino:** criar ou alterar um treino do técnico manda uma mensagem aos atletas dele, com o resumo e os exercícios.
- **Autorizações:** tudo o que a pessoa autoriza ou retira fica em `chua_consentimentos`, com nome, e-mail, responsável (menor de 18 anos), versão dos termos, IP e celular. Continua guardado por 5 anos depois que a conta é excluída. O painel mostra em **Registros**.
- **Foto de perfil:** JPG de até 150 KB e 512 pixels; o app já corta e encolhe.
- **Vencimento:** depois de vencer, o plano ainda vale por 3 dias de carência. Depois disso, a conta volta a ser grátis. Reembolso e chargeback cortam na hora.

## Colocar no ar no Easypanel

1. **Banco:** no projeto do Easypanel, clique em **+ Service → Postgres**. Nome: `chua-banco`. Depois de criado, copie a **Internal Connection URL** (começa com `postgres://`).
2. **App:** **+ Service → App**. Nome: `chua-api`.
   - Source: GitHub `sandrorod/novohomecourt`, branch `main`, **Build Path `/servidor`**, Build: Dockerfile.
   - **Environment:**
     ```
     DATABASE_URL=<a Internal Connection URL do passo 1>
     GREENN_SEGREDO=<uma chave sua, com 16 letras e números ou mais, sem espaço>
     GREENN_PLANOS=<opcional: os produtos já estão em src/greenn.js>
     GREENN_LINKS=<opcional: os links já estão em src/greenn.js>
     MASTER_EMAILS=<seu e-mail de master; vários separados por vírgula>
     URL_PUBLICA=<o endereço deste servidor, com https://>
     GOOGLE_CLIENT_ID=<opcional: botão Entrar com Google>
     APPLE_SERVICE_ID=<opcional: botão Entrar com Apple>
     FIREBASE_CONTA=<opcional: aviso na hora com o app fechado, ver "Aviso na hora">
     ML_CLIENT_ID=<opcional: preço e fotos do Mercado Livre, ver "Lojinha">
     ML_CLIENT_SECRET=<opcional>
     SHOPEE_APP_ID=<opcional: preço da Shopee pela API de afiliados>
     SHOPEE_SECRET=<opcional>
     VOZES_URL=<opcional: endereço do app das vozes do gerador, ver "Vozes">
     VOZ_URL=<opcional: endereço do app de voz Kokoro, ver "Vozes">
     DATABASE_CONEXOES=<opcional: máximo de conexões com o banco, de 2 a 80; sem ele, 20>
     FIREBASE_APP=<opcional: idem>
     SMTP_SERVIDOR=<opcional: envio de e-mail, ver "E-mail">
     SMTP_PORTA=<465 ou 587>
     SMTP_USUARIO=<opcional>
     SMTP_SENHA=<opcional>
     SMTP_REMETENTE=<opcional: o endereço que aparece para quem recebe>
     MASTER_SENHA=<só para criar ou recuperar a senha do primeiro master; apague depois de entrar>
     ```
   - **Domains:** adicione um domínio (ex.: `api-chua.ijtffp.easypanel.host`), porta **3000**, HTTPS ligado.
   - Clique em **Deploy**. Abrir `https://<seu domínio>/` deve mostrar `{"ok":true,"servico":"chua"}`. As tabelas são criadas sozinhas na primeira vez.
3. Me passe o endereço do domínio: eu coloco no app.

## Painel master

- Endereço: `https://chua.maisbasquete.com.br/lps` (o site encaminha `/lps` para este servidor; também responde direto em `/lps` e `/master` no domínio do servidor).
- Só entra quem está em `MASTER_EMAILS`. A conta do master não nasce na tela de entrada nem no cadastro do app: coloque o e-mail em primeiro em `MASTER_EMAILS`, defina `MASTER_SENHA`, faça o Deploy, entre e apague `MASTER_SENHA`. Para um segundo master, repita com o e-mail dele em primeiro. A sessão do painel é separada da do celular: entrar no painel não derruba o app.
- Mostra todas as contas (plano, time, treinos, celular), o histórico de pagamentos e o total recebido. Para cada conta: dar plano sem Greenn (cortesia), tirar plano manual, trocar senha, desconectar o celular e apagar a conta.

## Aviso na hora (Firebase)

Com o app aberto, a mensagem já chega na hora. Para chegar também com o app fechado, o Android exige o Firebase, do Google (grátis):

1. Em https://console.firebase.google.com, **Criar projeto** (nome `chua`; pode desligar o Google Analytics).
2. Na página do projeto, **Adicionar app > Android**. Nome do pacote: `app.chua.basquete`. Registre e baixe o **google-services.json**. O resto do passo a passo da tela pode ser pulado.
3. Engrenagem > **Configurações do projeto > Contas de serviço > Gerar nova chave privada**. Baixa outro JSON. Este é secreto: não mande para ninguém nem para o GitHub.
4. No Easypanel, `chua-api` > **Environment**: `FIREBASE_APP=` com o conteúdo do primeiro arquivo e `FIREBASE_CONTA=` com o do segundo, cada um **em uma linha só**. Salve e clique em **Deploy**.
5. Confira em `/lps`, Segurança: "Aviso na hora no celular" deve mostrar **Ligado**. Os celulares entram na conta de prontos quando abrem o app.

Pelo Google passa só o número da mensagem; título, texto e anexos o app busca direto neste servidor.

## E-mail (confirmação e "Esqueci a senha")

Sem isto configurado, o app funciona como antes: não há "Esqueci a senha" e ninguém confirma o e-mail. Serve qualquer e-mail com SMTP; o servidor só manda com criptografia.

**Com um e-mail do seu domínio** (por exemplo `app@maisbasquete.com.br`), no Easypanel, `chua-api` > **Environment**:
```
SMTP_SERVIDOR=<servidor de saída que a hospedagem do e-mail informa>
SMTP_PORTA=465
SMTP_USUARIO=app@maisbasquete.com.br
SMTP_SENHA=<a senha desse e-mail>
```

**Com o Brevo (plano grátis, 300 e-mails por dia):** crie a conta em brevo.com, confirme o remetente e gere uma chave SMTP. Use `SMTP_PORTA=587`, o servidor, o usuário e a chave que o Brevo mostrar, e `SMTP_REMETENTE` com o e-mail confirmado lá.

Salve, clique em **Deploy** e confira o registro do servidor: "E-mail: ligado e a senha funciona". Em `/lps`, Segurança, aparece **Ligado** e o último erro, se houver.

**O que o servidor envia:** código de confirmação e de senha, conta criada, senha trocada, e-mail trocado, compra ou renovação confirmada e os avisos de vencimento. Todos contam no limite do provedor.

**Mensagens por e-mail:** no painel, cada mensagem ou regra pode ir pelo app, pelos dois ou só por e-mail. O servidor conta tudo o que envia e não passa do limite do plano (Segurança, **Limite de e-mails do plano**; começa em 300 por dia). Uma parte fica guardada para códigos, senha e compras. O que não cabe espera na fila e sai sozinho quando o plano renova. Se quiser que o número venha direto do Brevo, crie uma **chave de API** (é outra, diferente da chave SMTP) e coloque em `BREVO_CHAVE_API`; sem ela, vale a contagem do servidor, que não enxerga e-mails enviados por fora do LABS.

**Vencimento:** todo dia às 6h (Brasília) o servidor olha todas as assinaturas e escreve na véspera, no dia e nos 3 dias depois do vencimento, uma vez por dia. Se o correio falhar, tenta de novo de hora em hora. No quarto dia a conta passa para o grátis. Se o servidor estava parado às 6h, a varredura sai quando ele volta, até as 21h. Assinatura cancelada e VIP recebem só o aviso da véspera e o do dia.

Depois de ligado: compra feita com o e-mail de uma conta só entra nela quando a pessoa confirma o e-mail pelo código. Quem já tinha plano continua com ele. A senha do master não muda por e-mail, só por `MASTER_SENHA`.

## Entrar com Google e Apple

Os botões só aparecem no app depois de configurados aqui. Nenhum deles pede chave secreta.

**Google (grátis):**
1. Em https://console.cloud.google.com, crie o projeto `chua` (ou use o do Firebase) e abra **APIs e serviços > Tela de permissão OAuth**. Tipo **Externo**, nome **LABS Mais Basquete**, seu e-mail e a página `https://chua.maisbasquete.com.br/privacidade.html`. Depois, **Publicar aplicativo**.
2. **Credenciais > Criar credenciais > ID do cliente OAuth**, tipo **Aplicativo da Web**.
3. Em **URIs de redirecionamento autorizados**, coloque `<URL_PUBLICA>/entrar/google/volta`.
4. Copie o ID (termina em `.apps.googleusercontent.com`) para `GOOGLE_CLIENT_ID` e clique em **Deploy**.

**Apple (precisa da conta Apple Developer, paga por ano):**
1. Em https://developer.apple.com/account, **Identifiers**, crie um **App ID** com **Sign in with Apple** ligado.
2. Crie um **Services ID** (ex.: `br.com.maisbasquete.chua`), ligue **Sign in with Apple** e, em **Configure**, informe o domínio deste servidor e a URL de volta `<URL_PUBLICA>/entrar/apple/volta`.
3. Copie o Services ID para `APPLE_SERVICE_ID` e clique em **Deploy**.

## Lojinha
Produtos com link de parceiro, cadastrados no painel (aba Lojinha). O servidor lê nome, imagem e preço na página do produto (dados estruturados e etiquetas `og:`/`product:`) e relê os preços a cada 6 horas. Só busca páginas `https://` de endereço público: nada da rede interna, até 8 redirecionamentos, 10 s e 3 MB por página. Lojas grandes às vezes bloqueiam a leitura automática; aí o preço é preenchido à mão (e "Atualizar o preço sozinho" fica desligado). Links curtos da Shopee (`br.shp.ee`) são seguidos até o produto e trazem nome e foto; o preço não vem na página dela e é sempre digitado. No campo do link cabe também a mensagem inteira que a loja gera ao compartilhar. Redes de afiliados (Awin, Rakuten, CJ, Lomadee, Admitad e outras) são abertas até a loja. AliExpress, Netshoes, Centauro, Nike, Casas Bahia, Magalu e a página direta do produto no Mercado Livre bloqueiam a leitura: complete à mão. `mostra_nome`, `mostra_preco` e `mostra_descricao` dizem o que sai no app; o que está desligado não sai do servidor. Tabelas: `chua_loja_categorias` e `chua_loja_produtos`.

O painel traz todas as fotos que a página declara (até 10) para o master escolher. Em qualquer loja o preço é procurado nos dados estruturados, nas etiquetas e em ofertas em JSON dentro da página. O Mercado Livre bloqueia a leitura automática da página: com `ML_CLIENT_ID` e `ML_CLIENT_SECRET` (um aplicativo criado em developers.mercadolivre.com.br) o servidor usa a API oficial e traz nome, preço, descrição e fotos. A Shopee não mostra o preço na página: com `SHOPEE_APP_ID` e `SHOPEE_SECRET` (affiliate.shopee.com.br, Open API) o preço vem da API de afiliados. As duas integrações ainda não foram testadas com chaves de verdade.

Quando a loja bloqueia a leitura pelo servidor (o Mercado Livre bloqueia qualquer leitura automática, e Shopee e Amazon costumam tratar servidores de datacenter pior que uma internet de casa), o painel tem o botão **Enviar ao LABS** (Lojinha > Enviar ao LABS): um favorito do navegador. Na página do produto, aberta no navegador do master, ele lê nome, preço (dados estruturados ou o maior "R$" da tela), descrição e fotos, e abre o painel com o formulário preenchido. As fotos são baixadas e conferidas pelo servidor (`POST /lps/loja/fotos`, só https, até 10). Nada é salvo sem o master conferir e tocar em Salvar.

Link de vídeo da Shopee (`br.shp.ee` que abre `sv.shopee.com.br/share-video/…`): o vídeo não diz qual é o produto nem o preço. O painel traz a legenda e a capa e avisa para usar o link do produto.

## E-mail temporário

Além da lista, o servidor olha o MX do domínio (DNS, sem custo): se o e-mail é entregue num serviço de caixa temporária conhecido, vale a mesma regra, mesmo para um domínio novo. Gmail, Outlook e outros comuns não são consultados; domínio sem MX ou DNS lento (3 s) não bloqueia. O resultado fica guardado por domínio enquanto o servidor roda.

Criar conta com e-mail de caixa temporária (lista em `src/descartaveis.js`, mais os domínios que o master coloca em Segurança, tabela `chua_emails_bloqueados`) é recusado e o IP de quem tentou fica 24 horas sem criar conta nova (`chua_ips_bloqueados`). Quem já tem conta não é afetado. O master vê IP, e-mail e data em Segurança e libera com um clique; a liberação fica registrada. Atleta cadastrado pelo técnico com e-mail temporário é recusado sem bloquear o técnico.

## Greenn

4. **Produtos:** crie na Greenn os produtos por assinatura, com os preços da página. Bastam quatro: Pro Mensal, Pro Anual, Time Mensal e Time Anual. Nos dois de time, crie **uma oferta por pacote de jogadores**, com o preço exato da tabela:

   | Pacote | Mensal | Anual |
   |---|---|---|
   | 5 | R$ 104,40 | R$ 1.044,00 |
   | 10 | R$ 164,90 | R$ 1.649,00 |
   | 20 | R$ 277,90 | R$ 2.779,00 |
   | 30 | R$ 369,90 | R$ 3.699,00 |
   | 40 | R$ 459,90 | R$ 4.599,00 |
   | 50 | R$ 534,90 | R$ 5.349,00 |

   Pro Mensal: R$ 19,90. Pro Anual: R$ 199,00. Quem assinou pelo preço antigo (por jogador) renova no mesmo valor e fica com as mesmas vagas.
   O aviso da Greenn não diz qual oferta foi comprada, então o servidor conta as vagas pelo valor pago, à vista ou parcelado (a Greenn soma 3,39% ao mês no parcelado; se a tarifa mudar, ajuste `TARIFA` em `src/regras.js` e `parcela` na LP). Se o valor não bater (cupom, por exemplo), o time entra com 1 vaga e o painel mostra "confira as vagas".
5. **`GREENN_PLANOS`:** o ID de cada produto, numa linha só:
   ```json
   {"111":{"plano":"pro_mensal"},"222":{"plano":"pro_anual"},"333":{"plano":"time_mensal"},"444":{"plano":"time_anual"}}
   ```
   Para um produto de time com número fixo de jogadores, acrescente `"vagas":10`.
6. **Webhook, em cada produto:** Produtos > Meus Produtos > engrenagem > **Entrega e integrações** > **+ Adicionar entrega** > **Webhook** > Adicionar.
   - Eventos: ligue **todos os de Assinatura** (paga, em trial, aguardando pagamento, não paga, cancelada, finalizada). Se os de Venda aparecerem, ligue também paga, reembolsada e chargeback.
   - Enviar para a URL: `https://<seu domínio>/greenn/<GREENN_SEGREDO>`. Não mostre esse endereço a ninguém: a Greenn não documenta assinatura nos avisos, e é a chave que prova que o aviso é dela.
   - Todas as ofertas > **Criar Liberação**.
7. **Teste:** mande o webhook de teste e veja em `/lps`, "Avisos recebidos da Greenn". `plano_nao_configurado` quer dizer que falta o ID do produto em `GREENN_PLANOS`. O cliente é ligado à conta pelo **e-mail da compra**.
8. **Os produtos 217130 a 217133 e os 14 links já estão em `src/greenn.js`**, então os passos 5 e 8 só servem para trocar. Os botões de compra só aparecem com `GREENN_SEGREDO` preenchido. **`GREENN_LINKS`:** os links de checkout, numa linha só. Valem para os botões do app e da página. Nos planos de time, um link por pacote (5, 10, 20, 30, 40 ou 50; outros números são ignorados):
   ```json
   {"pro_mensal":"https://...","pro_anual":"https://...","time_mensal":{"5":"https://...","10":"https://..."},"time_anual":{"10":"https://..."}}
   ```
   Plano sem link aparece no app com "pagamento ainda não disponível".

Referência: https://greenn.com.br/ajuda/vendo/webhook/

## Rodar e testar aqui

```bash
npm install
npm test
DATABASE_URL=postgres://... GREENN_SEGREDO=... npm start
```

## Rotas

| Rota | O que faz |
|---|---|
| `POST /contas` | cria conta `{email, senha, nome, altura, aparelho}` → `{token, conta}` |
| `POST /entrar` | entra `{email, senha, aparelho}` e derruba o outro celular |
| `GET /eu` · `PATCH /eu` | conta, plano valendo, time (se admin), convites e times do atleta |
| `POST /sair` | sai deste celular |
| `GET /entrar/opcoes` · `GET /entrar/:provedor/ir?desafio=` · `POST /entrar/:provedor/volta` · `POST /entrar/conta` | entrar com Google ou Apple: o que está ligado, ida, volta e troca do código pela sessão |
| `GET`/`PUT`/`DELETE /eu/foto` | foto de perfil |
| `POST /eu/autorizacoes` | registra o que a pessoa autorizou ou retirou no celular |
| `POST /treinos` · `GET /treinos?desde=` | envia treinos (sem duplicar) e baixa o histórico |
| `GET /time/treinos?desde=` | treinos dos atletas do time (admin) |
| `POST /time/membros` · `PATCH`/`DELETE /time/membros/:id` | cria (com e-mail e senha opcionais), ativa/desativa, edita, exclui atleta |
| `POST /time/convites` · `POST /convites/:id/aceitar\|recusar` | convite para quem já tem conta |
| `POST /time/planos` · `PATCH`/`DELETE /time/planos/:id` | técnico cria, edita, desativa e apaga treinos para atletas escolhidos |
| `POST /visita` | a LP avisa que há alguém nela e em que parte (`src/visitas.js`): ao vivo na memória, totais por dia e origem em `chua_visitas`, tempo e toques do mapa de calor em `chua_mapa` (8 dias), sem IP. Painel: `GET /lps/visitas` e `GET /lps/visitas/mapa?periodo=hora\|dia\|semana&tela=c\|p` |
| `GET /baixar` | botão da LP: soma o dia em `chua_downloads` (`?novo=1` = primeira vez no navegador), guarda o IP por 6 meses em `chua_downloads_ips` (vem da página em `X-Visitante`, aceito só de dentro do servidor) e leva à última versão no GitHub |
| `POST /eu/planos` · `PATCH`/`DELETE /eu/planos/:id` | jogador cria, edita e apaga treinos só dele; ninguém mais vê |
| `GET /mensagens?marca=` | espera até 25 s por novidade depois da marca e responde na hora em que ela chega |
| `POST /eu/aparelho` | endereço de aviso do celular no Firebase |
| `GET`/`POST /excluir-conta` | página para excluir a conta sem o app |
| `GET /mensagens` · `POST /mensagens/:id/aberta\|lida` · `GET /mensagens/midias/:id` | mensagens da conta, aviso de abertura e leitura, anexos |
| `/lps/...` (= `/master/...`) | painel master: `entrar`, `contas`, `contas/:id`, `plano`, `senha`, `desconectar`, `pagamentos`, `membros/:id`, `resumo`, `mensagens?pagina=`, `registro?parte=&tipo=&busca=&pagina=` |
| `GET /loja` · `GET /loja/imagens/:id` · `GET /loja/ir/:id` | lojinha no app: categorias e produtos à mostra, imagem, e o toque (conta o clique e manda para o link de parceiro) |
| `/lps/loja/...` | painel: `categorias`, `produtos` (com imagem em base64), `ler` (lê nome, preço e imagem do link sem salvar), `produtos/:id/atualizar` |
| `POST /senha/esqueci`, `POST /senha/nova` | código por e-mail e senha nova |
| `POST /eu/email/codigo`, `POST /eu/email/confirmar`, `POST /eu/email` | confirmar o e-mail e corrigir o endereço |
| `POST /eu/email/trocar`, `POST /eu/email/trocar/confirmar` | trocar o e-mail da conta (senha, depois o código no endereço novo) |
| `PATCH /time/membros/:id/conta` | o técnico troca o e-mail ou a senha da conta que criou, enquanto o atleta não a assume |
| `POST /greenn/:segredo` | avisos de pagamento da Greenn |
| `POST /eu/aceite` · `GET /eu/dados` · `POST /eu/excluir` · `POST /eu/senha` · `DELETE /times/:id` | aceite dos termos, cópia dos dados, exclusão da conta, troca de senha e saída do time |

## Vozes

Em Ajustes > Durante o treino > Voz, o jogador escolhe entre as vozes do próprio celular (as do Google, inclusive as naturais, que usam internet) e as vozes naturais do servidor, feitas pelo Kokoro: modelo aberto, licença Apache 2.0, sem custo por frase. Em português do Brasil: Dora (feminina), Alex e Santa (masculinas).

A voz do **Técnico** (pasta `amigo-agil`, o nome antigo dela) já vem gravada: as 412 frases do app estão em `vozes/amigo-agil/` e vão junto com o `chua-api`, sem outro serviço, sem variável e sem custo. Frase que não estiver gravada sai na voz do celular. Para gravar frases novas: `ferramentas/vozes/LEIA-ME.md`.

Para ligar também as do Kokoro no Easypanel:
1. No projeto, **+ Service > App**, nome `chua-voz`. Em **Source**, escolha **Docker Image** e use `ghcr.io/remsky/kokoro-fastapi-cpu:latest`. Não precisa de domínio: só o `chua-api` fala com ele. Clique em **Deploy** e espere ficar verde (a primeira vez baixa uns 2 GB). Ele usa cerca de 1,5 GB de memória.
2. Em `chua-api` > **Environment**: `VOZ_URL=http://chua-voz:8880` (o nome do serviço, se for outro, troque aqui). Salve e clique em **Deploy**.

No app só aparecem as vozes que estão ligadas. Sem `VOZ_URL`, aparece só o Técnico, e as do celular continuam funcionando.

- `POST /voz` (com login) devolve o áudio da frase. Frase gravada sai do arquivo, sem gastar o limite. Nas vozes do Kokoro, cada frase é gerada uma vez por voz e guardada em `chua_vozes`; o mesmo texto para outro jogador sai do banco, sem gerar de novo.
- Frases novas: até 40 mil letras por conta por dia (`chua_vozes_uso`), para ninguém ocupar o servidor de voz sozinho.
- No celular, cada frase ouvida fica guardada (até 60 MB). Frase nova espera até 2,5 s; se o servidor demorar, fala com a voz do celular e a frase fica pronta para a próxima vez.
