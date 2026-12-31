// Banco do LABS Mais Basquete. Regra do projeto: toda tabela começa com chua_.
export const SCHEMA = `
CREATE TABLE IF NOT EXISTS chua_contas (
  id SERIAL PRIMARY KEY,
  email TEXT NOT NULL UNIQUE,
  senha TEXT NOT NULL,
  nome TEXT NOT NULL DEFAULT '',
  altura INTEGER NOT NULL DEFAULT 170,
  visual TEXT,
  criada_em TIMESTAMPTZ NOT NULL DEFAULT now(),
  sem_senha BOOLEAN NOT NULL DEFAULT false,
  email_confirmado_em BIGINT,
  criada_por INTEGER,
  raiox BOOLEAN NOT NULL DEFAULT false,
  show_drible BOOLEAN NOT NULL DEFAULT false,
  um_contra_um BOOLEAN NOT NULL DEFAULT false,
  vista_em BIGINT,
  usou_em BIGINT,
  sem_emails BOOLEAN NOT NULL DEFAULT false,
  chave_email TEXT
);
CREATE TABLE IF NOT EXISTS chua_avisos_plano (
  chave TEXT PRIMARY KEY,
  vez TEXT NOT NULL,
  em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_downloads (
  dia INTEGER PRIMARY KEY,
  pessoas INTEGER NOT NULL DEFAULT 0,
  toques INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS chua_downloads_ips (
  dia INTEGER NOT NULL,
  ip TEXT NOT NULL,
  toques INTEGER NOT NULL DEFAULT 0,
  primeiro BIGINT NOT NULL,
  ultimo BIGINT NOT NULL,
  PRIMARY KEY (dia, ip)
);
CREATE TABLE IF NOT EXISTS chua_visitas (
  dia INTEGER NOT NULL,
  origem TEXT NOT NULL,
  pessoas INTEGER NOT NULL DEFAULT 0,
  visitas INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (dia, origem)
);
CREATE TABLE IF NOT EXISTS chua_mapa (
  bloco INTEGER NOT NULL,
  tela TEXT NOT NULL,
  tipo TEXT NOT NULL,
  parte TEXT NOT NULL,
  x INTEGER NOT NULL DEFAULT 0,
  y INTEGER NOT NULL DEFAULT 0,
  nome TEXT NOT NULL DEFAULT '',
  n INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (bloco, tela, tipo, parte, x, y, nome)
);
CREATE TABLE IF NOT EXISTS chua_travas (
  chave TEXT PRIMARY KEY,
  vezes INTEGER NOT NULL DEFAULT 0,
  em BIGINT NOT NULL,
  ate BIGINT NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS chua_codigos (
  pedido TEXT PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  tipo TEXT NOT NULL,
  email TEXT NOT NULL,
  codigo TEXT NOT NULL,
  tentativas INTEGER NOT NULL DEFAULT 0,
  expira_em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_identidades (
  chave TEXT PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_fotos (
  conta_id INTEGER PRIMARY KEY,
  dados TEXT NOT NULL,
  em BIGINT NOT NULL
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
  conta_id INTEGER,
  versao TEXT NOT NULL,
  ip TEXT,
  em BIGINT NOT NULL,
  responsavel TEXT,
  tipo TEXT NOT NULL DEFAULT 'termos',
  texto TEXT NOT NULL DEFAULT '',
  permitiu BOOLEAN NOT NULL DEFAULT true,
  menor BOOLEAN NOT NULL DEFAULT false,
  email TEXT,
  nome TEXT,
  aparelho TEXT,
  por TEXT,
  apagada_em BIGINT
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
  uniforme TEXT,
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
  ativo BOOLEAN NOT NULL DEFAULT true,
  autor_id INTEGER,
  dono_id INTEGER,
  dono_membro INTEGER,
  tempos TEXT NOT NULL DEFAULT '{}',
  cor INTEGER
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
  criada_em BIGINT NOT NULL,
  origem TEXT NOT NULL DEFAULT 'master',
  oculta BOOLEAN NOT NULL DEFAULT false,
  flash BOOLEAN NOT NULL DEFAULT false,
  link TEXT NOT NULL DEFAULT '',
  canal TEXT NOT NULL DEFAULT 'app'
);
CREATE TABLE IF NOT EXISTS chua_ajustes (chave TEXT PRIMARY KEY, valor TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS chua_emails_uso (
  id SERIAL PRIMARY KEY,
  em BIGINT NOT NULL
);
CREATE INDEX IF NOT EXISTS chua_emails_uso_em ON chua_emails_uso (em);
CREATE TABLE IF NOT EXISTS chua_emails_fila (
  id SERIAL PRIMARY KEY,
  mensagem_id INTEGER NOT NULL,
  conta_id INTEGER NOT NULL,
  situacao TEXT NOT NULL,
  tentativas INTEGER NOT NULL DEFAULT 0,
  criado_em BIGINT NOT NULL,
  tentar_em BIGINT NOT NULL,
  enviado_em BIGINT
);
CREATE INDEX IF NOT EXISTS chua_emails_fila_vez ON chua_emails_fila (situacao, tentar_em);
CREATE INDEX IF NOT EXISTS chua_emails_fila_mensagem ON chua_emails_fila (mensagem_id);
CREATE TABLE IF NOT EXISTS chua_mensagens_contas (
  id SERIAL PRIMARY KEY,
  mensagem_id INTEGER NOT NULL,
  conta_id INTEGER NOT NULL,
  enviada_em BIGINT NOT NULL,
  envios INTEGER NOT NULL DEFAULT 1,
  aberta_em BIGINT,
  lida_em BIGINT,
  no_app BOOLEAN NOT NULL DEFAULT true
);
CREATE INDEX IF NOT EXISTS chua_mensagens_contas_conta ON chua_mensagens_contas (conta_id);
CREATE INDEX IF NOT EXISTS chua_mensagens_contas_mensagem ON chua_mensagens_contas (mensagem_id);
CREATE TABLE IF NOT EXISTS chua_regras (
  id SERIAL PRIMARY KEY,
  mensagem_id INTEGER NOT NULL,
  gatilho TEXT NOT NULL,
  dias INTEGER NOT NULL DEFAULT 0,
  tipo TEXT NOT NULL DEFAULT '',
  hora INTEGER NOT NULL DEFAULT 10,
  repetir INTEGER NOT NULL DEFAULT 0,
  antigas BOOLEAN NOT NULL DEFAULT true,
  ativa BOOLEAN NOT NULL DEFAULT true,
  valendo_desde BIGINT NOT NULL,
  criada_em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_regras_envios (
  regra_id INTEGER NOT NULL,
  conta_id INTEGER NOT NULL,
  em BIGINT NOT NULL,
  PRIMARY KEY (regra_id, conta_id)
);
CREATE INDEX IF NOT EXISTS chua_regras_envios_conta ON chua_regras_envios (conta_id);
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
CREATE TABLE IF NOT EXISTS chua_usos (
  id SERIAL PRIMARY KEY,
  conta_id INTEGER,
  aparelho TEXT,
  exercicio TEXT NOT NULL,
  em BIGINT NOT NULL
);
CREATE INDEX IF NOT EXISTS chua_usos_conta ON chua_usos (conta_id, em);
CREATE INDEX IF NOT EXISTS chua_usos_aparelho ON chua_usos (aparelho, em);
CREATE TABLE IF NOT EXISTS chua_loja_categorias (
  id SERIAL PRIMARY KEY,
  nome TEXT NOT NULL,
  ordem INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS chua_loja_produtos (
  id SERIAL PRIMARY KEY,
  categoria_id INTEGER NOT NULL,
  nome TEXT NOT NULL,
  link TEXT NOT NULL,
  preco INTEGER,
  preco_em BIGINT,
  auto BOOLEAN NOT NULL DEFAULT true,
  ativo BOOLEAN NOT NULL DEFAULT true,
  ordem INTEGER NOT NULL DEFAULT 0,
  imagem_tipo TEXT,
  imagem TEXT,
  imagem_em BIGINT,
  cliques INTEGER NOT NULL DEFAULT 0,
  leitura TEXT,
  descricao TEXT,
  mostra_nome BOOLEAN NOT NULL DEFAULT true,
  mostra_preco BOOLEAN NOT NULL DEFAULT true,
  mostra_descricao BOOLEAN NOT NULL DEFAULT true,
  criado_em BIGINT NOT NULL
);
CREATE INDEX IF NOT EXISTS chua_loja_produtos_categoria ON chua_loja_produtos (categoria_id);
CREATE TABLE IF NOT EXISTS chua_ips_bloqueados (
  id SERIAL PRIMARY KEY,
  ip TEXT NOT NULL,
  email TEXT,
  motivo TEXT NOT NULL,
  em BIGINT NOT NULL,
  liberado_em BIGINT,
  liberado_por TEXT
);
CREATE INDEX IF NOT EXISTS chua_treinos_conta ON chua_treinos (conta_id);
CREATE INDEX IF NOT EXISTS chua_treinos_membro ON chua_treinos (membro_id);
CREATE INDEX IF NOT EXISTS chua_treinos_enviado ON chua_treinos (enviado_por);
CREATE INDEX IF NOT EXISTS chua_acessos_conta ON chua_acessos (conta_id);
CREATE INDEX IF NOT EXISTS chua_ips_bloqueados_ip ON chua_ips_bloqueados (ip);
CREATE TABLE IF NOT EXISTS chua_vozes (chave TEXT PRIMARY KEY, voz TEXT NOT NULL, letras INTEGER NOT NULL, audio TEXT NOT NULL, em BIGINT NOT NULL);
CREATE TABLE IF NOT EXISTS chua_vozes_uso (conta_id INTEGER NOT NULL, dia TEXT NOT NULL, letras INTEGER NOT NULL, PRIMARY KEY (conta_id, dia));
CREATE TABLE IF NOT EXISTS chua_emails_bloqueados (
  dominio TEXT PRIMARY KEY,
  em BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS chua_master_sessoes (
  token TEXT PRIMARY KEY,
  conta_id INTEGER NOT NULL,
  expira_em BIGINT NOT NULL
);
`

/** Atletas que o técnico cadastrou antes da 0.39: quem criou está na autorização do cadastro. Só o que ainda está no time dele, sem plano próprio, e enquanto o atleta não assumiu a conta.
 * Roda uma vez, quando a coluna nasce: refazer isto a cada partida devolveria ao técnico contas que o atleta já assumiu. */
export async function quemCriou(db) {
  for (const c of (await db.query("SELECT DISTINCT a.conta_id, t.id AS tecnico FROM chua_consentimentos a JOIN chua_contas c ON c.id=a.conta_id JOIN chua_contas t ON t.email=a.por WHERE a.tipo='cadastro' AND c.criada_por IS NULL AND c.email_confirmado_em IS NULL AND c.sem_senha=false")).rows)
    if (c.conta_id !== c.tecnico && (await db.query("SELECT m.id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND t.admin_id=$2 AND m.convite='aceito'", [c.conta_id, c.tecnico])).rows.length
      && !(await db.query('SELECT id FROM chua_assinaturas WHERE conta_id=$1 LIMIT 1', [c.conta_id])).rows.length && !(await db.query("SELECT id FROM chua_acessos WHERE conta_id=$1 AND acao IN ('trocou_senha','recuperou_senha','trocou_email') LIMIT 1", [c.conta_id])).rows.length) await db.query('UPDATE chua_contas SET criada_por=$2 WHERE id=$1', [c.conta_id, c.tecnico])
}

/** As outras funções em teste chegam a quem já testava o Raio-X, uma vez só, na criação das colunas. Vale apenas se for uma conta única: com mais de uma, quem libera é o painel. */
export async function herdarTestes(db) { const l = (await db.query('SELECT id FROM chua_contas WHERE raiox')).rows; if (l.length === 1) await db.query('UPDATE chua_contas SET show_drible=true, um_contra_um=true WHERE id=$1', [l[0].id]) }

/** usou_em é só uso de verdade, para mostrar no painel. O vista_em repetido em várias contas é o dia em que a coluna nasceu, não um acesso. */
export async function usoDeVerdade(db) {
  const n = new Map(), l = (await db.query('SELECT id, vista_em FROM chua_contas WHERE vista_em IS NOT NULL')).rows; for (const c of l) n.set(String(c.vista_em), (n.get(String(c.vista_em)) ?? 0) + 1)
  for (const c of l) if (n.get(String(c.vista_em)) === 1) await db.query('UPDATE chua_contas SET usou_em=$2 WHERE id=$1', [c.id, c.vista_em])
}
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
  const contas = (await db.query("SELECT column_name FROM information_schema.columns WHERE table_name='chua_contas'")).rows.map(r => r.column_name), semCriador = contas.length > 0 && !contas.includes('criada_por'), semShow = contas.length > 0 && !contas.includes('show_drible'), semVista = contas.length > 0 && !contas.includes('vista_em'), semUso = contas.length > 0 && !contas.includes('usou_em')
  // Treinos do técnico de antes da 0.20: sem limite de vezes, ativos; os feitos não diziam de qual treino eram.
  for (const [tabela, coluna, tipo] of [['chua_times', 'uniforme', 'TEXT'], ['chua_planos_treino', 'vezes', 'INTEGER NOT NULL DEFAULT 0'], ['chua_planos_treino', 'cor', 'INTEGER'], ['chua_planos_treino', 'autor_id', 'INTEGER'], ['chua_planos_treino', 'dono_id', 'INTEGER'], ['chua_planos_treino', 'dono_membro', 'INTEGER'], ['chua_planos_treino', 'tempos', "TEXT NOT NULL DEFAULT '{}'"], ['chua_planos_treino', 'dias', 'INTEGER NOT NULL DEFAULT 0'], ['chua_planos_treino', 'ativo', 'BOOLEAN NOT NULL DEFAULT true'],
    ['chua_loja_produtos', 'descricao', 'TEXT'], ['chua_loja_produtos', 'mostra_nome', 'BOOLEAN NOT NULL DEFAULT true'], ['chua_loja_produtos', 'mostra_preco', 'BOOLEAN NOT NULL DEFAULT true'], ['chua_loja_produtos', 'mostra_descricao', 'BOOLEAN NOT NULL DEFAULT true'],
    ['chua_contas', 'sem_senha', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_contas', 'email_confirmado_em', 'BIGINT'], ['chua_contas', 'criada_por', 'INTEGER'], ['chua_contas', 'raiox', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_contas', 'show_drible', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_contas', 'um_contra_um', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_contas', 'vista_em', 'BIGINT'], ['chua_contas', 'usou_em', 'BIGINT'], ['chua_mensagens', 'origem', "TEXT NOT NULL DEFAULT 'master'"], ['chua_mensagens', 'oculta', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_mensagens', 'flash', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_mensagens', 'link', "TEXT NOT NULL DEFAULT ''"], ['chua_mensagens', 'canal', "TEXT NOT NULL DEFAULT 'app'"], ['chua_mensagens_contas', 'no_app', 'BOOLEAN NOT NULL DEFAULT true'], ['chua_contas', 'sem_emails', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_contas', 'chave_email', 'TEXT'],
    ['chua_consentimentos', 'responsavel', 'TEXT'], ['chua_consentimentos', 'tipo', "TEXT NOT NULL DEFAULT 'termos'"], ['chua_consentimentos', 'texto', "TEXT NOT NULL DEFAULT ''"], ['chua_consentimentos', 'permitiu', 'BOOLEAN NOT NULL DEFAULT true'],
    ['chua_consentimentos', 'menor', 'BOOLEAN NOT NULL DEFAULT false'], ['chua_consentimentos', 'email', 'TEXT'], ['chua_consentimentos', 'nome', 'TEXT'], ['chua_consentimentos', 'aparelho', 'TEXT'], ['chua_consentimentos', 'por', 'TEXT'], ['chua_consentimentos', 'apagada_em', 'BIGINT'],
    ['chua_treinos', 'plano_id', 'INTEGER'], ['chua_treinos', 'plano_titulo', 'TEXT'], ['chua_treinos', 'plano_total', 'INTEGER'], ['chua_treinos', 'rodada', 'TEXT']]) {
    const tem = (await db.query('SELECT column_name FROM information_schema.columns WHERE table_name=$1', [tabela])).rows.map(r => r.column_name)
    if (tem.length && !tem.includes(coluna)) await db.query(`ALTER TABLE ${tabela} ADD COLUMN ${coluna} ${tipo}`)
  }
  for (const sql of SCHEMA.split(';').map(s => s.trim()).filter(Boolean)) await db.query(sql)
  // Conta que nasceu com Google ou Apple: o e-mail já foi conferido lá.
  await db.query('UPDATE chua_contas SET email_confirmado_em=0 WHERE sem_senha=true AND email_confirmado_em IS NULL')
  if (semCriador) await quemCriou(db)
  // Antes desta coluna ninguém sabia quando a pessoa abriu o app: a contagem começa agora, para não dizer "sumiu" a quem usou ontem.
  if (semShow) await herdarTestes(db)
  if (semVista) await db.query('UPDATE chua_contas SET vista_em=$1 WHERE vista_em IS NULL', [Date.now()])
  if (semUso && !semVista) await usoDeVerdade(db)
  // A autorização continua guardada depois que a conta é excluída.
  await db.query('ALTER TABLE chua_consentimentos ALTER COLUMN conta_id DROP NOT NULL')
  // Autorizações de antes da 0.22 não guardavam de quem eram: completa pela conta, enquanto ela existe.
  for (const c of (await db.query('SELECT DISTINCT a.conta_id, c.email, c.nome FROM chua_consentimentos a JOIN chua_contas c ON c.id=a.conta_id WHERE a.email IS NULL')).rows) {
    await db.query('UPDATE chua_consentimentos SET email=$2, nome=$3 WHERE conta_id=$1 AND email IS NULL', [c.conta_id, c.email, c.nome])
    await db.query('UPDATE chua_consentimentos SET menor=true WHERE conta_id=$1 AND responsavel IS NOT NULL', [c.conta_id])
  }
  // RLS: só o dono das tabelas (este servidor) lê e escreve; outro usuário do banco não vê nenhuma linha.
  for (const [, tabela] of SCHEMA.matchAll(/CREATE TABLE IF NOT EXISTS (chua_\w+)/g)) {
    try { await db.query(`ALTER TABLE ${tabela} ENABLE ROW LEVEL SECURITY`) } catch (e) { if (process.env.DATABASE_URL) console.error(`RLS em ${tabela}:`, e.message) }
  }
}
