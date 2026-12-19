# Servidor do Chuá

Contas, um celular por conta, times, convites, treinos sincronizados e assinaturas pela Kiwify.
Node 22 + Postgres. **Toda tabela do banco começa com `chua_`.**

## Regras que o servidor aplica

- **Conta:** e-mail e senha (mínimo 6 caracteres). Entrar em outro celular derruba o anterior: o celular antigo recebe `outro_celular` e volta para a tela de entrar.
- **Grátis:** toda conta sem plano pago. O app libera um teste de arremessos por semana e um exercício de cada série por semana. O histórico nunca é apagado.
- **Pro (individual):** tudo liberado, um jogador só (não adiciona atletas).
- **Time:** o admin cria atletas até o número de vagas do plano. Com e-mail e senha, o atleta treina no próprio celular e o treino aparece para o admin assim que chega. Quem já tem conta recebe um convite para aceitar.
- **Vagas:** quem paga o próprio plano Pro não ocupa vaga. Se o plano diminuir (ex.: de 20 para 10), os que sobram ficam inativos: aparecem na lista, mas não lançam treinos. O admin escolhe quem fica ativo (desativa um para ativar outro). Se um atleta para de pagar o próprio plano e não há vaga, ele fica inativo e a conta dele vira grátis.
- **Vencimento:** depois de vencer, o plano ainda vale por 3 dias de carência. Depois disso, a conta volta a ser grátis. Reembolso e chargeback cortam na hora.

## Colocar no ar no Easypanel

1. **Banco:** no projeto do Easypanel, clique em **+ Service → Postgres**. Nome: `chua-banco`. Depois de criado, copie a **Internal Connection URL** (começa com `postgres://`).
2. **App:** **+ Service → App**. Nome: `chua-api`.
   - Source: GitHub `sandrorod/novohomecourt`, branch `main`, **Build Path `/servidor`**, Build: Dockerfile.
   - **Environment:**
     ```
     DATABASE_URL=<a Internal Connection URL do passo 1>
     KIWIFY_TOKEN=<o token do webhook da Kiwify, passo 4>
     KIWIFY_PLANOS=<o JSON do passo 5>
     MASTER_EMAILS=<seu e-mail de master; vários separados por vírgula>
     ```
   - **Domains:** adicione um domínio (ex.: `api-chua.ijtffp.easypanel.host`), porta **3000**, HTTPS ligado.
   - Clique em **Deploy**. Abrir `https://<seu domínio>/` deve mostrar `{"ok":true,"servico":"chua"}`. As tabelas são criadas sozinhas na primeira vez.
3. Me passe o endereço do domínio: eu coloco no app.

## Painel master

- Endereço: `https://chua.maisbasquete.com.br/lps` (o site encaminha `/lps` para este servidor; também responde direto em `/lps` e `/master` no domínio do servidor).
- Só entra quem está em `MASTER_EMAILS`. No primeiro acesso, se esse e-mail ainda não tem conta, a conta é criada com a senha digitada. A sessão do painel é separada da do celular: entrar no painel não derruba o app.
- Mostra todas as contas (plano, time, treinos, celular), o histórico de pagamentos e o total recebido. Para cada conta: dar plano sem Kiwify (cortesia), tirar plano manual, trocar senha, desconectar o celular e apagar a conta.

## Kiwify

4. **Webhook:** em **Apps → Webhooks → Criar webhook**:
   - URL: `https://<seu domínio>/kiwify`
   - Produtos: os do Chuá.
   - Eventos: **Compra aprovada, Compra reembolsada, Chargeback, Assinatura cancelada, Assinatura atrasada, Assinatura renovada**.
   - Copie o **token** que a Kiwify mostra e cole em `KIWIFY_TOKEN` no Easypanel (o token assina cada envio; sem ele o servidor recusa).
5. **Produtos e planos:** crie um produto de assinatura para cada plano. No time, como a Kiwify cobra um preço fixo por plano, crie um plano por número de atletas (ex.: 5, 10, 15, 20, 30). Pegue o **ID de cada plano** (ou do produto) e monte o JSON, numa linha só:
   ```json
   {"ID_PRO_MENSAL":{"plano":"pro_mensal"},"ID_PRO_ANUAL":{"plano":"pro_anual"},"ID_TIME_M_10":{"plano":"time_mensal","vagas":10},"ID_TIME_M_20":{"plano":"time_mensal","vagas":20},"ID_TIME_A_10":{"plano":"time_anual","vagas":10}}
   ```
   Planos válidos: `pro_mensal`, `pro_anual`, `time_mensal`, `time_anual`. O servidor procura nessa ordem: ID do plano da assinatura, ID do produto, nome do produto.
6. **Teste:** na tela do webhook, use **Testar webhook** e confira em **Ver logs** que a resposta foi 200. O cliente é ligado à conta pelo **e-mail da compra**: ele deve criar a conta no app com o mesmo e-mail (antes ou depois de comprar).

## Rodar e testar aqui

```bash
npm install
npm test
DATABASE_URL=postgres://... KIWIFY_TOKEN=... npm start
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
| `POST /time/planos` · `DELETE /time/planos/:id` | técnico cria e apaga treinos para atletas escolhidos |
| `/lps/...` (= `/master/...`) | painel master: `entrar`, `contas`, `contas/:id`, `plano`, `senha`, `desconectar`, `resumo` |
| `POST /kiwify?signature=` | webhook da Kiwify (HMAC-SHA1 do corpo com o token) |
