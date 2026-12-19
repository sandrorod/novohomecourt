# Segurança e dados pessoais

## O que fica guardado
| Dado | Para quê | Prazo |
|---|---|---|
| E-mail, nome, senha (scrypt), altura, visual | conta | até excluir a conta |
| Treinos (números, sem imagens) | histórico | até excluir a conta |
| Pagamentos (e-mail, plano, valor, data) | liberar o plano, obrigação fiscal | 5 anos |
| Entradas na conta (IP, data, aparelho) | segurança, Marco Civil art. 15 | 6 meses |
| Aceites dos termos | prova | até excluir a conta |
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

## Rotina
- A cada versão: `npm test` e `npm audit --omit=dev`.
- Mudou um texto de `site/termos.html` ou `site/privacidade.html`: aumente `VERSAO_TERMOS` em `src/app.js`, e o app pede um novo aceite.
- Mantenha um master só, com a verificação em duas etapas ligada.
