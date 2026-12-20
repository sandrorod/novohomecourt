// Banco do Chuá. Regra do projeto: toda tabela começa com chua_.
export const SCHEMA = `
CREATE TABLE IF NOT EXISTS chua_contas (
  id SERIAL PRIMARY KEY,
  email TEXT NOT NULL UNIQUE,
  senha TEXT NOT NULL,
  nome TEXT NOT NULL DEFAULT '',
  altura INTEGER NOT NULL DEFAULT 170,
  visual TEXT,
  criada_em TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS chua_logins (
  token TEXT PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  aparelho TEXT NOT NULL DEFAULT '',
  ativo BOOLEAN NOT NULL DEFAULT true,
  criado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS chua_assinaturas (
  id SERIAL PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  email TEXT NOT NULL,
  conta_id INTEGER,
  plano TEXT NOT NULL,
  vagas INTEGER NOT NULL DEFAULT 1,
  status TEXT NOT NULL,
  vence_em BIGINT NOT NULL,
  produto TEXT,
  atualizada_em TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS chua_greenn_eventos (
  id SERIAL PRIMARY KEY,
  chave TEXT NOT NULL UNIQUE,
  tipo TEXT,
  resumo TEXT NOT NULL,
  resultado TEXT,
  recebido_em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_consentimentos (
  id SERIAL PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  versao TEXT NOT NULL,
  ip TEXT,
  em BIGINT NOT NULL,
  responsavel TEXT
);
CREATE TABLE IF NOT EXISTS chua_acessos (
  id SERIAL PRIMARY KEY,
  conta_id INTEGER,
  acao TEXT NOT NULL,
  ip TEXT,
  aparelho TEXT,
  em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_mudancas_plano (
  id SERIAL PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  quem TEXT NOT NULL,
  o_que TEXT NOT NULL,
  de TEXT NOT NULL,
  de_vagas INTEGER NOT NULL DEFAULT 1,
  para TEXT NOT NULL,
  para_vagas INTEGER NOT NULL DEFAULT 1,
  vence_em BIGINT,
  em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_master_acoes (
  id SERIAL PRIMARY KEY,
  master_id INTEGER NOT NULL,
  acao TEXT NOT NULL,
  alvo INTEGER,
  ip TEXT,
  em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_master_2fa (
  conta_id INTEGER PRIMARY KEY,
  segredo TEXT NOT NULL,
  ativo BOOLEAN NOT NULL DEFAULT false,
  ultimo_passo BIGINT NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS chua_times (
  id SERIAL PRIMARY KEY,
  admin_id INTEGER NOT NULL UNIQUE,
  nome TEXT NOT NULL DEFAULT 'Meu time',
  criado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS chua_membros (
  id SERIAL PRIMARY KEY,
  time_id INTEGER NOT NULL,
  conta_id INTEGER,
  nome TEXT NOT NULL,
  altura INTEGER NOT NULL DEFAULT 170,
  visual TEXT,
  ativo BOOLEAN NOT NULL DEFAULT true,
  convite TEXT NOT NULL DEFAULT 'aceito',
  criado_em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_treinos (
  id TEXT PRIMARY KEY,
  conta_id INTEGER,
  membro_id INTEGER,
  exercicio TEXT NOT NULL,
  inicio BIGINT NOT NULL,
  segundos INTEGER NOT NULL DEFAULT 0,
  pontos REAL,
  cestas INTEGER NOT NULL DEFAULT 0,
  total INTEGER NOT NULL DEFAULT 0,
  detalhe TEXT NOT NULL DEFAULT '',
  arremessos TEXT NOT NULL DEFAULT '[]',
  enviado_por INTEGER,
  recebido_em BIGINT NOT NULL,
  plano_id INTEGER,
  plano_titulo TEXT,
  plano_total INTEGER,
  rodada TEXT
);
CREATE TABLE IF NOT EXISTS chua_planos_treino (
  id SERIAL PRIMARY KEY,
  time_id INTEGER NOT NULL,
  titulo TEXT NOT NULL,
  exercicios TEXT NOT NULL DEFAULT '[]',
  criado_em BIGINT NOT NULL,
  vezes INTEGER NOT NULL DEFAULT 0,
  dias INTEGER NOT NULL DEFAULT 0,
  ativo BOOLEAN NOT NULL DEFAULT true
);
CREATE TABLE IF NOT EXISTS chua_planos_treino_atletas (
  id SERIAL PRIMARY KEY,
  plano_id INTEGER NOT NULL,
  membro_id INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_pagamentos (
  id SERIAL PRIMARY KEY,
  chave TEXT NOT NULL UNIQUE,
  conta_id INTEGER,
  email TEXT NOT NULL,
  assinatura TEXT,
  pedido TEXT,
  evento TEXT NOT NULL,
  plano TEXT,
  vagas INTEGER NOT NULL DEFAULT 1,
  valor_centavos INTEGER,
  status TEXT NOT NULL,
  origem TEXT NOT NULL DEFAULT 'greenn',
  pago_em BIGINT NOT NULL,
  forma TEXT
);
CREATE TABLE IF NOT EXISTS chua_mensagens (
  id SERIAL PRIMARY KEY,
  titulo TEXT NOT NULL,
  texto TEXT NOT NULL DEFAULT '',
  para_todos BOOLEAN NOT NULL DEFAULT false,
  criada_em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_mensagens_contas (
  id SERIAL PRIMARY KEY,
  mensagem_id INTEGER NOT NULL,
  conta_id INTEGER NOT NULL,
  enviada_em BIGINT NOT NULL,
  envios INTEGER NOT NULL DEFAULT 1,
  aberta_em BIGINT,
  lida_em BIGINT
);
CREATE INDEX IF NOT EXISTS chua_mensagens_contas_conta ON chua_mensagens_contas (conta_id);
CREATE INDEX IF NOT EXISTS chua_mensagens_contas_mensagem ON chua_mensagens_contas (mensagem_id);
CREATE TABLE IF NOT EXISTS chua_midias (
  id SERIAL PRIMARY KEY,
  mensagem_id INTEGER,
  tipo TEXT NOT NULL,
  nome TEXT NOT NULL,
  tamanho INTEGER NOT NULL,
  dados TEXT NOT NULL,
  criada_em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_aparelhos (
  push TEXT PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_master_sessoes (
  token TEXT PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  expira_em BIGINT NOT NULL
);
`

/** Cria as tabelas que faltarem e traz o banco da versão com Kiwify (0.15 e 0.16) para a atual. */
export async function migrate(db) {
  const colunas = (await db.query("SELECT column_name FROM information_schema.columns WHERE table_name='chua_assinaturas'")).rows.map(r => r.column_name)
  if (colunas.includes('kiwify_assinatura')) await db.query('ALTER TABLE chua_assinaturas RENAME COLUMN kiwify_assinatura TO codigo')
  if (colunas.includes('kiwify_plano')) await db.query('ALTER TABLE chua_assinaturas RENAME COLUMN kiwify_plano TO produto')
  // Times de antes da 0.19 não tinham data: vale a desta atualização, e os treinos antigos do técnico continuam aceitos.
  const times = (await db.query("SELECT column_name FROM information_schema.columns WHERE table_name='chua_times'")).rows.map(r => r.column_name)
  if (times.length && !times.includes('criado_em')) await db.query('ALTER TABLE chua_times ADD COLUMN criado_em TIMESTAMPTZ NOT NULL DEFAULT now()')
  // Pagamentos de antes da 0.19 não diziam como foram feitos.
  const pgs = (await db.query("SELECT column_name FROM information_schema.columns WHERE table_name='chua_pagamentos'")).rows.map(r => r.column_name)
  if (pgs.length && !pgs.includes('forma')) await db.query('ALTER TABLE chua_pagamentos ADD COLUMN forma TEXT')
  // Treinos do técnico de antes da 0.20: sem limite de vezes, ativos; os feitos não diziam de qual treino eram.
  for (const [tabela, coluna, tipo] of [['chua_planos_treino', 'vezes', 'INTEGER NOT NULL DEFAULT 0'], ['chua_planos_treino', 'dias', 'INTEGER NOT NULL DEFAULT 0'], ['chua_planos_treino', 'ativo', 'BOOLEAN NOT NULL DEFAULT true'],
    ['chua_consentimentos', 'responsavel', 'TEXT'], ['chua_treinos', 'plano_id', 'INTEGER'], ['chua_treinos', 'plano_titulo', 'TEXT'], ['chua_treinos', 'plano_total', 'INTEGER'], ['chua_treinos', 'rodada', 'TEXT']]) {
    const tem = (await db.query('SELECT column_name FROM information_schema.columns WHERE table_name=$1', [tabela])).rows.map(r => r.column_name)
    if (tem.length && !tem.includes(coluna)) await db.query(`ALTER TABLE ${tabela} ADD COLUMN ${coluna} ${tipo}`)
  }
  for (const sql of SCHEMA.split(';').map(s => s.trim()).filter(Boolean)) await db.query(sql)
  // RLS: só o dono das tabelas (este servidor) lê e escreve; outro usuário do banco não vê nenhuma linha.
  for (const [, tabela] of SCHEMA.matchAll(/CREATE TABLE IF NOT EXISTS (chua_\w+)/g)) {
    try { await db.query(`ALTER TABLE ${tabela} ENABLE ROW LEVEL SECURITY`) } catch (e) { if (process.env.DATABASE_URL) console.error(`RLS em ${tabela}:`, e.message) }
  }
}
