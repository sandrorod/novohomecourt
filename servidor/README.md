# Servidor do Chuá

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
- **Mensagens:** o master envia texto, imagem, vídeo e arquivos (até 30 MB) para todos ou para uma conta, reenvia e apaga. O painel mostra enviada, aberta e lida.
- **Vencimento:** depois de vencer, o plano ainda vale por 3 dias de carência. Depois disso, a conta volta a ser grátis. Reembolso e chargeback cortam na hora.

## Colocar no ar no Easypanel

1. **Banco:** no projeto do Easypanel, clique em **+ Service → Postgres**. Nome: `chua-banco`. Depois de criado, copie a **Internal Connection URL** (começa com `postgres://`).
2. **App:** **+ Service → App**. Nome: `chua-api`.
   - Source: GitHub `sandrorod/novohomecourt`, branch `main`, **Build Path `/servidor`**, Build: Dockerfile.
   - **Environment:**
     ```
     DATABASE_URL=<a Internal Connection URL do passo 1>
     GREENN_SEGREDO=<uma chave sua, com 16 letras e números ou mais, sem espaço>
     GREENN_PLANOS=<o JSON do passo 5>
     GREENN_LINKS=<o JSON dos links de pagamento, passo 8>
     MASTER_EMAILS=<seu e-mail de master; vários separados por vírgula>
     FIREBASE_CONTA=<opcional: aviso na hora com o app fechado, ver "Aviso na hora">
     FIREBASE_APP=<opcional: idem>
     MASTER_SENHA=<só para criar ou recuperar a senha do primeiro master; apague depois de entrar>
     ```
   - **Domains:** adicione um domínio (ex.: `api-chua.ijtffp.easypanel.host`), porta **3000**, HTTPS ligado.
   - Clique em **Deploy**. Abrir `https://<seu domínio>/` deve mostrar `{"ok":true,"servico":"chua"}`. As tabelas são criadas sozinhas na primeira vez.
3. Me passe o endereço do domínio: eu coloco no app.

## Painel master

- Endereço: `https://chua.maisbasquete.com.br/lps` (o site encaminha `/lps` para este servidor; também responde direto em `/lps` e `/master` no domínio do servidor).
- Só entra quem está em `MASTER_EMAILS`. No primeiro acesso, se esse e-mail ainda não tem conta, a conta é criada com a senha digitada. A sessão do painel é separada da do celular: entrar no painel não derruba o app.
- Mostra todas as contas (plano, time, treinos, celular), o histórico de pagamentos e o total recebido. Para cada conta: dar plano sem Greenn (cortesia), tirar plano manual, trocar senha, desconectar o celular e apagar a conta.

## Aviso na hora (Firebase)

Com o app aberto, a mensagem já chega na hora. Para chegar também com o app fechado, o Android exige o Firebase, do Google (grátis):

1. Em https://console.firebase.google.com, **Criar projeto** (nome `chua`; pode desligar o Google Analytics).
2. Na página do projeto, **Adicionar app > Android**. Nome do pacote: `app.chua.basquete`. Registre e baixe o **google-services.json**. O resto do passo a passo da tela pode ser pulado.
3. Engrenagem > **Configurações do projeto > Contas de serviço > Gerar nova chave privada**. Baixa outro JSON. Este é secreto: não mande para ninguém nem para o GitHub.
4. No Easypanel, `chua-api` > **Environment**: `FIREBASE_APP=` com o conteúdo do primeiro arquivo e `FIREBASE_CONTA=` com o do segundo, cada um **em uma linha só**. Salve e clique em **Deploy**.
5. Confira em `/lps`, Segurança: "Aviso na hora no celular" deve mostrar **Ligado**. Os celulares entram na conta de prontos quando abrem o app.

Pelo Google passa só o número da mensagem; título, texto e anexos o app busca direto neste servidor.

## Greenn

4. **Produtos:** crie na Greenn os produtos por assinatura, com os preços da página. Bastam quatro: Pro Mensal, Pro Anual, Time Mensal e Time Anual. Nos dois de time, crie **uma oferta por número de jogadores**, com o preço exato da calculadora da página (mensal: R$ 19,90 + R$ 5,90 por jogador; anual: R$ 179,80 + R$ 39,90 por jogador). O aviso da Greenn não diz qual oferta foi comprada, então o servidor conta as vagas pelo valor pago. Se o valor não bater (cupom, por exemplo), o time entra com 1 vaga e o painel mostra "confira as vagas".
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
8. **`GREENN_LINKS`:** os links de checkout, numa linha só. Valem para os botões do app e da página. Nos planos de time, um link por número de jogadores:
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
| `POST /treinos` · `GET /treinos?desde=` | envia treinos (sem duplicar) e baixa o histórico |
| `GET /time/treinos?desde=` | treinos dos atletas do time (admin) |
| `POST /time/membros` · `PATCH`/`DELETE /time/membros/:id` | cria (com e-mail e senha opcionais), ativa/desativa, edita, exclui atleta |
| `POST /time/convites` · `POST /convites/:id/aceitar\|recusar` | convite para quem já tem conta |
| `POST /time/planos` · `PATCH`/`DELETE /time/planos/:id` | técnico cria, edita, desativa e apaga treinos para atletas escolhidos |
| `GET /mensagens?marca=` | espera até 25 s por novidade depois da marca e responde na hora em que ela chega |
| `POST /eu/aparelho` | endereço de aviso do celular no Firebase |
| `GET`/`POST /excluir-conta` | página para excluir a conta sem o app |
| `GET /mensagens` · `POST /mensagens/:id/aberta\|lida` · `GET /mensagens/midias/:id` | mensagens da conta, aviso de abertura e leitura, anexos |
| `/lps/...` (= `/master/...`) | painel master: `entrar`, `contas`, `contas/:id`, `plano`, `senha`, `desconectar`, `pagamentos`, `membros/:id`, `resumo` |
| `POST /greenn/:segredo` | avisos de pagamento da Greenn |
| `POST /eu/aceite` · `GET /eu/dados` · `POST /eu/excluir` · `POST /eu/senha` · `DELETE /times/:id` | aceite dos termos, cópia dos dados, exclusão da conta, troca de senha e saída do time |
