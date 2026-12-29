# 40 requisitos de segurança, LGPD e consumidor

Situação na versão 0.21.

| # | Requisito | Situação | Como |
|---|---|---|---|
| 1 | Autenticação segura | Feito | Senha de 8 caracteres ou mais, senhas óbvias recusadas, uma sessão por conta, duas etapas no painel master |
| 2 | Controle de acesso | Feito | Cada conta só lê o que é dela; técnico só vê o próprio time; testes cobrem isso |
| 3 | Criptografia de dados | Parte feita | Em trânsito sempre; senhas embaralhadas. O disco do servidor depende da hospedagem: confirme com ela |
| 4 | HTTPS/TLS | Feito | App só aceita HTTPS; página e servidor mandam HSTS |
| 5 | Hashing de senhas | Feito | scrypt com sal único |
| 6 | SQL injection | Feito | Todos os valores vão como parâmetros |
| 7 | XSS/CSRF | Feito | Política de conteúdo (CSP) e textos escapados no painel; sem cookies, então não há CSRF |
| 8 | Rate limiting | Feito | Limite por pessoa, por endereço e geral |
| 9 | Proteção de APIs | Feito | Sessão obrigatória, tamanho máximo dos pedidos, endereço secreto para a Greenn |
| 10 | Auditoria de dependências | Feito | npm audit: 0 falhas conhecidas nesta versão; repetir a cada versão |
| 11 | Política de privacidade | Feito | Na página e no app |
| 12 | Bases legais | Feito | Tabela na política |
| 13 | Minimização de dados | Feito | Sem CPF nem nascimento; o CPF que a Greenn manda é descartado |
| 14 | Finalidades documentadas | Feito | Tabela na política |
| 15 | Gestão de consentimento | Feito | Aceite com versão, data e IP; novo aceite quando o texto muda; sair do time revoga o compartilhamento |
| 16 | Política de cookies | Feito | Não há cookies; está dito na política |
| 17 | Direitos dos titulares | Feito | Ver, corrigir, baixar, sair do time e excluir, tudo no app |
| 18 | Exclusão de dados | Feito | Ajustes > Conta > Excluir minha conta |
| 19 | Retenção de dados | Feito | Limpeza diária automática pelos prazos da política |
| 20 | Contratos com operadores | Falta você | Guarde os termos de tratamento de dados da Greenn e da hospedagem |
| 21 | Termos de uso | Feito | Na página, com aceite ao criar a conta |
| 22 | Transparência de preços | Feito | Preço final, sem taxa escondida |
| 23 | Cobranças transparentes | Feito | Renovação automática avisada; histórico de pagamentos no app |
| 24 | Cancelamento de assinaturas | Feito | Caminho explicado nos termos, pela Greenn |
| 25 | Política de reembolso | Feito | 7 dias, CDC art. 49 |
| 26 | Identificação do fornecedor | Falta você | Faltam nome, CNPJ ou CPF, endereço e e-mail de contato na página |
| 27 | Publicidade transparente | Feito | Promessas que o app não cumpre saíram da página; números marcados como exemplo |
| 28 | Depoimentos autênticos | Feito | Não há depoimentos na página |
| 29 | Licenças de uso | Falta você | O modelo que enxerga a bola é AGPL-3.0: compre a licença da Ultralytics ou troque o modelo antes de vender |
| 30 | Transparência sobre IA | Feito | Aviso no app, nos termos e na página |
| 31 | Backups automatizados | Falta você | Ligar a cópia diária do Postgres no Easypanel |
| 32 | Logs seguros | Feito | Sem senhas nem dados do comprador; acessos por 6 meses |
| 33 | Monitoramento de ameaças | Parte feita | Painel mostra senhas erradas em 24 h e avisos recebidos; não há alerta automático |
| 34 | Resposta a incidentes | Feito | Plano em SEGURANCA.md |
| 35 | Notificação de incidentes | Feito | Prazo e conteúdo do aviso à ANPD em SEGURANCA.md |
| 36 | Testes de segurança | Parte feita | Testes automáticos de acesso, limites e exclusão; não houve teste de invasão por terceiros |
| 37 | Revisão de código | Parte feita | Revisto nesta versão por IA; não houve revisão por outra pessoa |
| 38 | Privilégios administrativos | Parte feita | Ações registradas e duas etapas prontas; você precisa ligar as duas etapas no painel |
| 39 | Gestão de vulnerabilidades | Feito | Rotina em SEGURANCA.md |
| 40 | Auditoria de conformidade | Parte feita | Esta lista; peça a revisão de um advogado para os termos e a política |

## Segundo vídeo (11 pontos)

| Ponto | Situação |
|---|---|
| Política de privacidade, termos e cookies | Feito |
| Aviso de cookies | Feito: a página de vendas pede permissão antes de ligar o pixel da Meta; a política de privacidade explica e deixa mudar a escolha |
| Dados da empresa no rodapé | Falta você: preencher `FORNECEDOR` em `site/index.html` |
| Preço e renovação claros | Feito |
| Cancelar visível | Feito: rodapé e dúvidas da página, botão no app |
| Reembolso nas dúvidas | Feito |
| Caixa de consentimento | Feito, desmarcada de início |
| Coleta de dados explicada | Feito |
| Analytics, pixel | Não há |
| RLS no banco | Feito: ligado em todas as tabelas; a regra por conta fica no servidor |
