# Segurança e dados pessoais

## O que fica guardado
| Dado | Para quê | Prazo |
|---|---|---|
| E-mail, nome, senha (scrypt), altura, visual | conta | até excluir a conta |
| Treinos (números, sem imagens) | histórico | até excluir a conta |
| Pagamentos (e-mail, plano, valor, data) | liberar o plano, obrigação fiscal | 5 anos |
| Entradas na conta (IP, data, aparelho) | segurança, Marco Civil art. 15 | 6 meses |
| Endereço de aviso do celular (Firebase) | aviso de mensagem | até sair da conta |
| Aceites dos termos, com o nome do responsável de quem é menor | prova | até excluir a conta |
| Ações do master | auditoria | 1 ano |

O aviso da Greenn traz CPF, telefone e endereço: o servidor usa o e-mail e descarta o resto. A limpeza dos prazos roda uma vez por dia.

## Cópia de segurança do banco
No Easypanel, serviço do Postgres, aba de backups: agende uma cópia diária para um armazenamento externo e guarde pelo menos 7. Uma vez por mês, restaure uma cópia num banco de teste para ter certeza de que funciona.

## Se houver um incidente
1. **Conter:** troque `GREENN_SEGREDO` e a senha do banco, desconecte as contas afetadas no painel e faça o Deploy.
2. **Entender:** veja no painel as senhas erradas e as ações do master; guarde os logs do Easypanel.
3. **Avaliar:** que dados e quantas pessoas foram afetados.
4. **Avisar:** se houver risco relevante, comunique a ANPD e as pessoas em até 3 dias úteis (Resolução CD/ANPD 15/2024): o que aconteceu, quais dados, o que foi feito e como se proteger.
5. **Corrigir e registrar** o ocorrido.

## Conferido na 0.22
- Tudo o que entra tem limite, para ninguém encher o servidor: foto de 1,5 MB e 1.600 pixels, vídeo de 10 MB, PDF de 3 MB, 3 anexos por mensagem, 500 MB de anexos no total, foto de perfil de 150 KB, e teto de exercícios, treinos, atletas e tamanho dos textos. O site também recusa envios grandes antes de chegarem ao servidor.
- Entrar com Google ou Apple: o servidor confere a assinatura, o destinatário, o prazo e o desafio criado pelo app. O código de volta vale uma vez e por pouco tempo.
- Texto dentro de imagem, vídeo ou PDF nunca é lido nem executado: o arquivo é só guardado e mostrado.
- Autorizações ficam num registro próprio, que continua depois da exclusão da conta por 5 anos.

## Conferido na 0.21
- Trocar a senha derruba as outras sessões e os avisos dos outros celulares. Senha que já vazou é recusada (Have I Been Pwned; só 5 letras do código da senha saem do servidor; se ele estiver fora do ar, o cadastro segue).
- Login, cadastro e convite têm limite de tentativas, para ninguém descobrir em massa quais e-mails existem.
- O limite semanal do grátis é conferido no servidor e também por celular: conta nova ou app alterado não libera mais treinos salvos.
- Anexos do master: o conteúdo tem de bater com o tipo, SVG e executável não entram, PDF com script ou ação automática é recusado, localização da foto e do vídeo é removida.
- O técnico só vê e só lança treinos de quem aceitou o convite. Pendente, recusado ou fora do time: nada.
- E-mail de `MASTER_EMAILS` não pode ser cadastrado pelo app, pelo técnico nem na entrada do painel; a conta nasce só de `MASTER_SENHA`.
- Muitas senhas erradas no mesmo e-mail apertam só as redes desconhecidas (3 tentativas por hora); de onde o dono já entrou, ele continua entrando.
- O histórico sai em partes (até 500 treinos ou 3 MB) e cada conta guarda até 300 MB. O contador de tentativas tem teto de memória.
- Erros do banco não aparecem para quem usa; só no log.

## Depende de você
- **E-mail em seu nome:** o domínio não tem SPF nem DMARC, então qualquer um pode mandar e-mail fingindo ser de lá. Se você não usa e-mail nesse domínio, crie dois registros TXT: `@` com `v=spf1 -all` e `_dmarc` com `v=DMARC1; p=reject`. Se usa, peça ao provedor do e-mail os valores certos.
- **Banco:** não abra a porta do Postgres para a internet no Easypanel.
- **Código:** o repositório do GitHub é público, porque a página baixa o APK de lá. O código pode ser copiado. Para fechar, o APK precisa ir para outro lugar antes.

## Rotina
- A cada versão: `npm test` e `npm audit --omit=dev`.
- Mudou um texto de `site/termos.html` ou `site/privacidade.html`: aumente `VERSAO_TERMOS` em `src/app.js`, e o app pede um novo aceite.
- Mantenha um master só, com a verificação em duas etapas ligada.
