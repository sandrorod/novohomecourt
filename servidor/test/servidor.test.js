import { test } from 'node:test'
import assert from 'node:assert/strict'
import crypto from 'node:crypto'
import { newDb } from 'pg-mem'
import { criarApp } from '../src/app.js'
import { migrate, SCHEMA } from '../src/db.js'
import { DIA, vagasPeloValor, vitrine } from '../src/regras.js'
import { codigoTotp, passoTotp } from '../src/seguranca.js'

const TOKEN = 'chave-secreta-de-teste'
const PLANOS = { 'plano-pro-m': { plano: 'pro_mensal' }, 'plano-time-10': { plano: 'time_mensal', vagas: 10 }, 'plano-time-2': { plano: 'time_mensal', vagas: 2 }, 'plano-time-1': { plano: 'time_mensal', vagas: 1 } }

async function servidor(mais = {}) {
  const mem = newDb(); const { Pool } = mem.adapters.createPg(); const db = new Pool()
  await migrate(db)
  const relogio = { t: Date.parse('2026-12-18T12:00:00Z') }
  const app = criarApp(db, { greennSegredo: TOKEN, greennPlanos: { ...PLANOS, ...mais }, masters: ['chefe@exemplo.com'], agora: () => relogio.t })
  const s = app.listen(0); const base = `http://127.0.0.1:${s.address().port}`
  const chamar = async (metodo, caminho, corpo, token) => {
    const r = await fetch(base + caminho, { method: metodo, headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) }, body: corpo === undefined ? undefined : JSON.stringify(corpo) })
    return { status: r.status, json: await r.json() }
  }
  const greenn = (corpo, chave = TOKEN) => chamar('POST', `/greenn/${chave}`, corpo)
  // Aviso de assinatura no formato da documentação da Greenn.
  const compra = (email, plano, id, status = 'paid', fim = relogio.t + 30 * DIA, venda = {}) => greenn({
    type: 'contract', event: 'contractUpdated', oldStatus: 'created', currentStatus: status, product: { id: plano, type: 'SUBSCRIPTION' },
    contract: { id, status, current_period_end: new Date(fim).toISOString() }, client: { email, cpf_cnpj: '11122233344', street: 'Rua Secreta' },
    currentSale: { id: `${id}-${fim}`, status: 'paid', created_at: new Date(relogio.t).toISOString(), ...venda } })
  return { app, base, db, relogio, chamar, greenn, compra, fechar: () => s.close() }
}
const conta = async (S, email, extra = {}) => (await S.chamar('POST', '/contas', { email, senha: 'segredo1', nome: email.split('@')[0], ...extra })).json

test('todas as tabelas começam com chua_', () => {
  const nomes = [...SCHEMA.matchAll(/CREATE TABLE IF NOT EXISTS (\w+)/g)].map(m => m[1])
  assert.ok(nomes.length >= 7)
  for (const n of nomes) assert.match(n, /^chua_/)
})

test('conta nova é grátis e um celular derruba o outro', async () => {
  const S = await servidor()
  try {
    const a = await conta(S, 'Ana@Exemplo.com')
    assert.equal(a.conta.plano.tipo, 'FREE')
    assert.equal(a.conta.conta.email, 'ana@exemplo.com')
    assert.equal((await S.chamar('POST', '/contas', { email: 'ana@exemplo.com', senha: 'outra123' })).status, 409)
    const b = (await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'segredo1', aparelho: 'celular 2' })).json
    const velho = await S.chamar('GET', '/eu', undefined, a.token)
    assert.equal(velho.status, 401); assert.equal(velho.json.erro, 'outro_celular')
    assert.equal((await S.chamar('GET', '/eu', undefined, b.token)).status, 200)
    assert.equal((await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'errada' })).status, 401)
  } finally { S.fechar() }
})

test('Greenn: chave errada é recusada; compra libera; vencido tem 3 dias de carência', async () => {
  const S = await servidor()
  try {
    const a = await conta(S, 'bia@x.com')
    assert.equal((await S.greenn({ event: 'contractUpdated' }, 'falsa')).status, 401)
    assert.equal((await S.compra('bia@x.com', 'plano-pro-m', 'sub1', 'paid', S.relogio.t + 30 * DIA)).json.resultado, 'ativa')
    assert.equal((await S.compra('bia@x.com', 'plano-pro-m', 'sub1', 'paid', S.relogio.t + 30 * DIA)).json.repetido, true)
    let eu = (await S.chamar('GET', '/eu', undefined, a.token)).json
    assert.equal(eu.plano.tipo, 'PRO')
    S.relogio.t += 31 * DIA // venceu ontem
    eu = (await S.chamar('GET', '/eu', undefined, a.token)).json
    assert.equal(eu.plano.tipo, 'PRO'); assert.equal(eu.plano.atrasado, true)
    S.relogio.t += 3 * DIA // passou a carência
    eu = (await S.chamar('GET', '/eu', undefined, a.token)).json
    assert.equal(eu.plano.tipo, 'FREE')
    await S.compra('bia@x.com', 'plano-pro-m', 'sub1', 'paid', S.relogio.t + 30 * DIA) // renovou
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).json.plano.tipo, 'PRO')
  } finally { S.fechar() }
})

test('compra antes de criar a conta, reembolso corta na hora, plano desconhecido não libera', async () => {
  const S = await servidor()
  try {
    await S.compra('caio@x.com', 'plano-pro-m', 'sub2')
    const c = await conta(S, 'caio@x.com')
    assert.equal(c.conta.plano.tipo, 'PRO')
    await S.compra('caio@x.com', 'plano-pro-m', 'sub2', 'canceled', undefined, { status: 'refunded' })
    assert.equal((await S.chamar('GET', '/eu', undefined, c.token)).json.plano.tipo, 'FREE')
    assert.equal((await S.compra('dani@x.com', 'plano-que-nao-existe', 'sub3')).json.resultado, 'plano_nao_configurado')
  } finally { S.fechar() }
})

test('plano individual não gerencia time', async () => {
  const S = await servidor()
  try {
    const a = await conta(S, 'eva@x.com'); await S.compra('eva@x.com', 'plano-pro-m', 'sub4')
    assert.equal((await S.chamar('POST', '/time/membros', { nome: 'Zé' }, a.token)).status, 403)
  } finally { S.fechar() }
})

test('time: vagas, atleta com conta própria, convite, inativos ao diminuir o plano', async () => {
  const S = await servidor()
  try {
    const adm = await conta(S, 'tecnico@x.com'); await S.compra('tecnico@x.com', 'plano-time-2', 'subT')
    let eu = (await S.chamar('GET', '/eu', undefined, adm.token)).json
    assert.equal(eu.plano.tipo, 'TEAM'); assert.equal(eu.time.livres, 2)
    // atleta com e-mail e senha: ganha conta própria
    const m1 = (await S.chamar('POST', '/time/membros', { nome: 'Leo', altura: 182, email: 'leo@x.com', senha: 'segredo1' }, adm.token)).json
    assert.equal(m1.time.livres, 1)
    const leo = (await S.chamar('POST', '/entrar', { email: 'leo@x.com', senha: 'segredo1' })).json
    assert.equal(leo.conta.plano.tipo, 'PRO'); assert.equal(leo.conta.plano.origem, 'time')
    assert.equal((await S.chamar('POST', '/time/membros', { nome: 'Sem email' }, leo.token)).status, 403) // atleta não adiciona ninguém
    await S.chamar('POST', '/time/membros', { nome: 'Rui' }, adm.token)
    const cheio = await S.chamar('POST', '/time/membros', { nome: 'Teo' }, adm.token)
    assert.equal(cheio.status, 409); assert.equal(cheio.json.erro, 'sem_vaga')
    // convite para quem já tem conta e paga o próprio plano: não ocupa vaga
    const mia = await conta(S, 'mia@x.com'); await S.compra('mia@x.com', 'plano-pro-m', 'subM')
    assert.equal((await S.chamar('POST', '/time/membros', { nome: 'Mia', email: 'mia@x.com', senha: 'x123456' }, adm.token)).json.erro, 'ja_tem_conta')
    assert.equal((await S.chamar('POST', '/time/convites', { email: 'mia@x.com' }, adm.token)).status, 201)
    const pend = (await S.chamar('GET', '/eu', undefined, mia.token)).json.convites
    assert.equal(pend.length, 1)
    eu = (await S.chamar('POST', `/convites/${pend[0].id}/aceitar`, {}, mia.token)).json
    assert.equal(eu.times.length, 1); assert.equal(eu.times[0].ativo, true)
    eu = (await S.chamar('GET', '/eu', undefined, adm.token)).json
    assert.equal(eu.time.membros.length, 3); assert.equal(eu.time.livres, 0)
    // Mia para de pagar: volta a ocupar vaga e, sem vaga, fica inativa (e grátis na conta dela)
    await S.compra('mia@x.com', 'plano-pro-m', 'subM', 'canceled', undefined, { status: 'refunded' })
    eu = (await S.chamar('GET', '/eu', undefined, adm.token)).json
    assert.equal(eu.time.membros.find(m => m.nome === 'mia').ativo, false)
    assert.equal((await S.chamar('GET', '/eu', undefined, mia.token)).json.plano.tipo, 'FREE')
    // admin troca: desativa Rui e ativa Mia
    const rui = eu.time.membros.find(m => m.nome === 'Rui'), miaM = eu.time.membros.find(m => m.nome === 'mia')
    assert.equal((await S.chamar('PATCH', `/time/membros/${miaM.id}`, { ativo: true }, adm.token)).status, 409)
    await S.chamar('PATCH', `/time/membros/${rui.id}`, { ativo: false }, adm.token)
    assert.equal((await S.chamar('PATCH', `/time/membros/${miaM.id}`, { ativo: true }, adm.token)).status, 200)
    // plano diminui de 2 para 1 vaga: sobra fica inativa, mas continua na lista
    await S.compra('tecnico@x.com', 'plano-time-1', 'subT')
    eu = (await S.chamar('GET', '/eu', undefined, adm.token)).json
    assert.equal(eu.time.membros.length, 3)
    assert.equal(eu.time.membros.filter(m => m.ativo).length, 1)
    // excluir atleta
    eu = (await S.chamar('DELETE', `/time/membros/${rui.id}`, undefined, adm.token)).json
    assert.equal(eu.time.membros.length, 2)
  } finally { S.fechar() }
})

test('treinos: atleta envia, admin vê, celular novo baixa o histórico, reenviar não duplica, inativo não lança', async () => {
  const S = await servidor()
  try {
    const adm = await conta(S, 'coach@x.com'); await S.compra('coach@x.com', 'plano-time-10', 'subC')
    await S.chamar('POST', '/time/membros', { nome: 'Ivo', email: 'ivo@x.com', senha: 'segredo1' }, adm.token)
    const ivo = (await S.chamar('POST', '/entrar', { email: 'ivo@x.com', senha: 'segredo1' })).json
    const t1 = { id: 'aparelho1-1', exercicio: 'livre', inicio: S.relogio.t, segundos: 300, cestas: 7, total: 10, arremessos: [{ made: true }] }
    assert.deepEqual((await S.chamar('POST', '/treinos', [t1, t1], ivo.token)).json.salvos, ['aparelho1-1', 'aparelho1-1'])
    const doAdmin = (await S.chamar('GET', '/time/treinos', undefined, adm.token)).json
    assert.equal(doAdmin.length, 1); assert.equal(doAdmin[0].cestas, 7); assert.equal(doAdmin[0].arremessos.length, 1)
    const novo = (await S.chamar('POST', '/entrar', { email: 'ivo@x.com', senha: 'segredo1', aparelho: 'novo' })).json
    assert.equal((await S.chamar('GET', '/treinos', undefined, novo.token)).json.length, 1)
    // admin lança treino de um atleta no celular dele; atleta inativo é recusado
    const eu = (await S.chamar('GET', '/eu', undefined, adm.token)).json; const m = eu.time.membros[0]
    assert.deepEqual((await S.chamar('POST', '/treinos', [{ id: 'adm-1', exercicio: 'livre', inicio: S.relogio.t, membro_id: m.id, cestas: 2, total: 5 }], adm.token)).json.salvos, ['adm-1'])
    await S.chamar('PATCH', `/time/membros/${m.id}`, { ativo: false }, adm.token)
    assert.equal((await S.chamar('POST', '/treinos', [{ id: 'adm-2', exercicio: 'livre', inicio: S.relogio.t, membro_id: m.id }], adm.token)).json.recusados[0].erro, 'atleta_inativo')
    assert.equal((await S.chamar('GET', '/treinos', undefined, novo.token)).json.length, 2) // o do admin entra no histórico do atleta
  } finally { S.fechar() }
})

test('técnico cria treino para atletas e o atleta recebe', async () => {
  const S = await servidor()
  try {
    const tec = await conta(S, 'tec@exemplo.com'); await S.compra('tec@exemplo.com', 'plano-time-10', 'assT')
    const a = (await S.chamar('POST', '/time/membros', { nome: 'Bia', email: 'bia@exemplo.com', senha: 'segredo1' }, tec.token)).json
    const b = (await S.chamar('POST', '/time/membros', { nome: 'Caio' }, tec.token)).json
    const sem = await S.chamar('POST', '/time/planos', { titulo: 'x', exercicios: [], membros: [a.id] }, tec.token)
    assert.equal(sem.json.erro, 'sem_exercicios')
    const r = await S.chamar('POST', '/time/planos', { titulo: 'Segunda', exercicios: ['teste', 'drible', 'teste'], membros: [a.id, b.id, 999] }, tec.token)
    assert.equal(r.status, 201)
    assert.deepEqual(r.json.time.planos[0].exercicios, ['teste', 'drible'])
    assert.deepEqual(r.json.time.planos[0].membros, [a.id, b.id])
    const bia = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' })).json
    assert.equal(bia.conta.treinos_do_tecnico.length, 1)
    assert.equal(bia.conta.treinos_do_tecnico[0].titulo, 'Segunda')
    // outra conta não vê nem apaga
    const fora = await conta(S, 'fora@exemplo.com')
    assert.equal(fora.conta.treinos_do_tecnico.length, 0)
    assert.equal((await S.chamar('POST', '/time/planos', { exercicios: ['teste'], membros: [a.id] }, fora.token)).status, 403)
    const apagado = await S.chamar('DELETE', `/time/planos/${r.json.id}`, undefined, tec.token)
    assert.equal(apagado.json.time.planos.length, 0)
    assert.equal((await S.chamar('GET', '/eu', undefined, bia.token)).json.treinos_do_tecnico.length, 0)
  } finally { S.fechar() }
})

test('master lista, dá plano, troca senha e apaga conta', async () => {
  const S = await servidor()
  try {
    await conta(S, 'chefe@exemplo.com'); const ze = await conta(S, 'ze@exemplo.com')
    assert.equal((await S.chamar('POST', '/master/entrar', { email: 'ze@exemplo.com', senha: 'segredo1' })).status, 401) // não é master
    assert.equal((await S.chamar('GET', '/master/contas', undefined, ze.token)).status, 401) // token do celular não serve
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json
    assert.ok(m.token)
    const lista = (await S.chamar('GET', '/master/contas?busca=ze', undefined, m.token)).json
    assert.equal(lista.total, 2); assert.equal(lista.contas.length, 1)
    const id = lista.contas[0].id
    const dado = (await S.chamar('POST', `/master/contas/${id}/plano`, { plano: 'time_mensal', vagas: 3, dias: 10 }, m.token)).json
    assert.equal(dado.plano.tipo, 'TEAM'); assert.equal(dado.plano.vagas, 3)
    assert.equal((await S.chamar('GET', '/eu', undefined, ze.token)).json.plano.tipo, 'TEAM')
    const resumo = (await S.chamar('GET', '/master/resumo', undefined, m.token)).json
    assert.equal(resumo.por_plano.TEAM, 1)
    await S.chamar('POST', `/master/contas/${id}/plano`, {}, m.token)
    assert.equal((await S.chamar('GET', '/eu', undefined, ze.token)).json.plano.tipo, 'FREE')
    await S.chamar('POST', `/master/contas/${id}/senha`, { senha: 'novasenha' }, m.token)
    assert.equal((await S.chamar('GET', '/eu', undefined, ze.token)).status, 401) // celular desconectado
    assert.equal((await S.chamar('POST', '/entrar', { email: 'ze@exemplo.com', senha: 'novasenha' })).status, 200)
    const det = (await S.chamar('GET', `/master/contas/${id}`, undefined, m.token)).json
    assert.equal(det.email, 'ze@exemplo.com'); assert.ok(Array.isArray(det.ultimos_treinos))
    assert.equal((await S.chamar('DELETE', `/master/contas/${id}`, undefined, m.token)).status, 200)
    assert.equal((await S.chamar('GET', '/master/contas', undefined, m.token)).json.total, 1)
    // entrar como master não derruba o celular do master
    const cel = (await S.chamar('POST', '/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json
    await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })
    assert.equal((await S.chamar('GET', '/eu', undefined, cel.token)).status, 200)
  } finally { S.fechar() }
})

test('painel também em /lps e o primeiro acesso do master cria a conta', async () => {
  const S = await servidor()
  try {
    assert.equal((await S.chamar('POST', '/lps/entrar', { email: 'outro@exemplo.com', senha: 'segredo1' })).status, 401)
    assert.equal((await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: '123' })).status, 400) // senha curta não cria
    const m = await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })
    assert.equal(m.status, 200)
    assert.equal((await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'errada1' })).status, 401) // depois disso vale a senha criada
    assert.equal((await S.chamar('GET', '/lps/contas', undefined, m.json.token)).json.total, 1)
    assert.equal((await S.chamar('POST', '/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).status, 200) // a mesma conta entra no app
  } finally { S.fechar() }
})

test('histórico de pagamentos para a conta, o atleta do time e o master', async () => {
  const S = await servidor()
  try {
    const tec = await conta(S, 'tec@exemplo.com')
    const fim = S.relogio.t + 30 * DIA
    await S.compra('tec@exemplo.com', 'plano-time-10', 'sP', 'paid', fim, { amount: 78.9 })
    await S.compra('tec@exemplo.com', 'plano-time-10', 'sP', 'paid', fim, { amount: 78.9 }) // repetido não duplica
    await S.compra('tec@exemplo.com', 'plano-time-10', 'sP', 'paid', fim + 30 * DIA, { amount: '78.90' })
    const eu = (await S.chamar('GET', '/eu', undefined, tec.token)).json
    assert.equal(eu.pagamentos.length, 2)
    assert.deepEqual(eu.pagamentos.map(p => p.valor_centavos).sort(), [7890, 7890])
    await S.chamar('POST', '/time/membros', { nome: 'Bia', email: 'bia@exemplo.com', senha: 'segredo1' }, tec.token)
    const bia = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' })).json.conta
    assert.equal(bia.pagamentos.length, 0)
    assert.equal(bia.pagamentos_do_time.length, 2)
    assert.equal(bia.pagamentos_do_time[0].valor_centavos, undefined) // atleta não vê valores
    // comprou antes de ter conta: o pagamento aparece quando a conta é criada
    await S.compra('novo@exemplo.com', 'plano-pro-m', 'sN')
    assert.equal((await conta(S, 'novo@exemplo.com')).conta.pagamentos.length, 1)
    await conta(S, 'chefe@exemplo.com')
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json
    const r = (await S.chamar('GET', '/master/resumo', undefined, m.token)).json
    assert.equal(r.pagamentos.length, 3); assert.equal(r.recebido_centavos, 15780)
  } finally { S.fechar() }
})

test('Greenn: vagas pelo valor pago, atraso, cancelamento e devolução', async () => {
  assert.equal(vagasPeloValor('time_mensal', 7890), 10); assert.equal(vagasPeloValor('time_anual', 57880), 10); assert.equal(vagasPeloValor('time_mensal', 7000), null)
  const S = await servidor({ 'time-livre': { plano: 'time_mensal' } })
  try {
    const t = await conta(S, 'tec@x.com'); const eu = async () => (await S.chamar('GET', '/eu', undefined, t.token)).json
    const fim = S.relogio.t + 30 * DIA
    assert.equal((await S.compra('tec@x.com', 'time-livre', 'c1', 'pending_payment', fim, { status: 'waiting_payment', amount: 78.9 })).json.resultado, 'ainda_nao_paga')
    assert.equal((await eu()).plano.tipo, 'FREE')
    await S.compra('tec@x.com', 'time-livre', 'c1', 'paid', fim, { amount: 78.9 })
    assert.equal((await eu()).plano.vagas, 10)
    await S.compra('tec@x.com', 'time-livre', 'c1', 'canceled', fim, { amount: 78.9 }) // cancelou: vale até o fim do que pagou
    assert.equal((await eu()).plano.tipo, 'TEAM')
    // devolução pelo aviso de venda, sem o contrato junto
    assert.equal((await S.greenn({ type: 'sale', event: 'saleUpdated', currentStatus: 'refunded', product: { id: 'time-livre', type: 'SUBSCRIPTION' }, client: { email: 'tec@x.com' }, sale: { id: `c1-${fim}`, status: 'refunded', amount: 78.9 } })).json.resultado, 'reembolsada')
    assert.equal((await eu()).plano.tipo, 'FREE'); assert.equal((await eu()).pagamentos[0].valor_centavos, -7890)
    assert.equal((await S.compra('tec@x.com', 'time-livre', 'c1', 'canceled', fim + 1, {})).json.resultado, 'ja_devolvida')
    const cupom = await S.compra('tec@x.com', 'time-livre', 'c2', 'paid', fim, { amount: 70 })
    assert.equal(cupom.json.resultado, 'ativa: confira as vagas')
    // CPF e endereço do comprador não ficam guardados
    const guardado = JSON.stringify((await S.db.query('SELECT * FROM chua_greenn_eventos')).rows)
    assert.ok(!/11122233344|Rua Secreta|tec@x\.com/.test(guardado))
    assert.equal((await S.compra('tec@x.com', 'desconhecido', 'c9')).json.resultado, 'plano_nao_configurado')
  } finally { S.fechar() }
})

test('LGPD: aceite, cópia dos dados e exclusão', async () => {
  const S = await servidor()
  try {
    const a = await conta(S, 'ana@x.com'); assert.equal(a.conta.termos_pendentes, true)
    assert.equal((await S.chamar('POST', '/eu/aceite', {}, a.token)).json.termos_pendentes, false)
    assert.equal((await conta(S, 'bia@x.com', { aceite: true })).conta.termos_pendentes, false)
    await S.chamar('POST', '/treinos', [{ id: 't1', exercicio: 'minuto', inicio: S.relogio.t }], a.token)
    const d = (await S.chamar('GET', '/eu/dados', undefined, a.token)).json
    assert.equal(d.treinos.length, 1); assert.equal(d.aceites.length, 1); assert.ok(!JSON.stringify(d).includes('"senha"'))
    assert.equal((await S.chamar('POST', '/eu/excluir', { senha: 'nao-e-essa' }, a.token)).status, 403)
    assert.equal((await S.chamar('POST', '/eu/excluir', { senha: 'segredo1' }, a.token)).status, 200)
    for (const tabela of ['chua_treinos', 'chua_consentimentos']) assert.equal((await S.db.query(`SELECT * FROM ${tabela} WHERE conta_id=1`)).rows.length, 0)
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).status, 401)
  } finally { S.fechar() }
})

test('atleta troca a senha e sai do time; o técnico deixa de ver os treinos', async () => {
  const S = await servidor()
  try {
    const t = await conta(S, 'tec@x.com'); await S.compra('tec@x.com', 'plano-time-10', 'c1')
    await S.chamar('POST', '/time/membros', { nome: 'Leo', email: 'leo@x.com', senha: 'do-tecnico' }, t.token)
    const l = (await S.chamar('POST', '/entrar', { email: 'leo@x.com', senha: 'do-tecnico' })).json
    await S.chamar('POST', '/treinos', [{ id: 'tl', exercicio: 'minuto', inicio: S.relogio.t }], l.token)
    assert.equal((await S.chamar('POST', '/eu/senha', { atual: 'errada00', nova: 'so-minha-1' }, l.token)).status, 403)
    assert.equal((await S.chamar('POST', '/eu/senha', { atual: 'do-tecnico', nova: 'so-minha-1' }, l.token)).status, 200)
    assert.equal((await S.chamar('POST', '/entrar', { email: 'leo@x.com', senha: 'do-tecnico' })).status, 401)
    const time = l.conta.times[0].id
    assert.equal((await S.chamar('DELETE', `/times/${time}`, undefined, t.token)).status, 200) // outra conta não tira o Leo
    assert.equal((await S.chamar('GET', '/eu', undefined, t.token)).json.time.membros.length, 1)
    assert.equal((await S.chamar('DELETE', `/times/${time}`, undefined, l.token)).json.times.length, 0)
    assert.equal((await S.chamar('GET', '/eu', undefined, t.token)).json.time.membros.length, 0)
    const tr = (await S.db.query('SELECT conta_id, membro_id FROM chua_treinos')).rows[0]
    assert.ok(tr.conta_id); assert.equal(tr.membro_id, null)
  } finally { S.fechar() }
})

test('segurança: tentativas limitadas, senha fraca, cabeçalhos e limpeza', async () => {
  const S = await servidor()
  try {
    await conta(S, 'ana@x.com')
    assert.equal((await S.chamar('POST', '/contas', { email: 'f@x.com', senha: '12345678' })).json.erro, 'senha_fraca')
    for (let i = 0; i < 8; i++) assert.equal((await S.chamar('POST', '/entrar', { email: 'ana@x.com', senha: 'errada00' })).status, 401)
    assert.equal((await S.chamar('POST', '/entrar', { email: 'ana@x.com', senha: 'segredo1' })).status, 429)
    S.relogio.t += 16 * 60_000
    assert.equal((await S.chamar('POST', '/entrar', { email: 'ana@x.com', senha: 'segredo1' })).status, 200)
    const r = await fetch(`${S.base}/lps`); const h = await r.text()
    assert.match(r.headers.get('content-security-policy'), /nonce-/); assert.equal(r.headers.get('x-powered-by'), null)
    assert.ok(h.includes(`nonce="${r.headers.get('content-security-policy').match(/nonce-([^']+)/)[1]}"`))
    assert.ok((await S.db.query('SELECT * FROM chua_acessos')).rows.length > 0)
    S.relogio.t += 200 * DIA; await S.app.limpar()
    assert.equal((await S.db.query('SELECT * FROM chua_acessos')).rows.length, 0)
  } finally { S.fechar() }
})

test('master: duas etapas, registro das ações e MASTER_SENHA', async () => {
  assert.equal(codigoTotp('GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ', 1), '287082') // exemplo da RFC 6238
  const S = await servidor()
  try {
    await conta(S, 'chefe@exemplo.com'); await S.app.prepararMaster('senha-nova-1') // recupera o acesso
    const entrar = extra => S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'senha-nova-1', ...extra })
    const m = (await entrar()).json; assert.ok(m.token)
    const { segredo } = (await S.chamar('POST', '/lps/2fa/novo', {}, m.token)).json
    assert.ok((await entrar()).json.token) // ainda não confirmou
    const cod = () => codigoTotp(segredo, Math.floor(S.relogio.t / 30_000))
    assert.equal((await S.chamar('POST', '/lps/2fa/ligar', { codigo: cod() }, m.token)).status, 200)
    assert.equal((await entrar()).json.erro, 'pede_codigo')
    assert.equal((await entrar({ codigo: cod() })).json.erro, 'codigo_errado') // já usado
    S.relogio.t += 60_000
    assert.ok((await entrar({ codigo: cod() })).json.token)
    assert.equal(passoTotp(segredo, '12', S.relogio.t), null)
    const r = (await S.chamar('GET', '/lps/resumo', undefined, m.token)).json
    assert.equal(r.duas_etapas, true); assert.ok(r.acoes.some(a => a.acao === 'ligou_2fa'))
  } finally { S.fechar() }
})

test('banco da versão com Kiwify é atualizado sem perder planos', async () => {
  const { Pool } = newDb({ noAstCoverageCheck: true }).adapters.createPg(); const db = new Pool()
  await db.query("CREATE TABLE chua_assinaturas (id SERIAL PRIMARY KEY, kiwify_assinatura TEXT NOT NULL UNIQUE, email TEXT, plano TEXT, kiwify_plano TEXT)")
  await db.query("INSERT INTO chua_assinaturas(kiwify_assinatura, email, plano) VALUES('manual:1','a@x.com','pro_mensal')")
  await migrate(db); await migrate(db)
  assert.equal((await db.query('SELECT codigo FROM chua_assinaturas')).rows[0].codigo, 'manual:1')
})

test('master altera plano, conta e pagamentos', async () => {
  const S = await servidor()
  try {
    const u = await conta(S, 'cli@x.com'); const id = u.conta.conta.id
    await S.compra('cli@x.com', 'plano-time-10', 'c1', 'paid', S.relogio.t + 30 * DIA, { amount: 78.9 })
    const m = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'senha-nova-1' })).json
    const eu = async () => (await S.chamar('GET', '/eu', undefined, u.token)).json
    const put = corpo => S.chamar('PUT', `/lps/contas/${id}/plano`, corpo, m.token)
    assert.equal((await put({ plano: 'pro_anual', vence_em: S.relogio.t + 90 * DIA })).status, 200)
    assert.equal((await eu()).plano.nome, 'Pro Anual') // troca até um plano de time da Greenn
    assert.equal((await put({ plano: 'time_anual', vagas: 7, vence_em: S.relogio.t + 90 * DIA })).json.plano.vagas, 7)
    await put({ plano: 'gratis' }); assert.equal((await eu()).plano.tipo, 'FREE')
    assert.equal((await put({ plano: 'pro_anual', vence_em: 'x' })).status, 400)
    assert.equal((await S.chamar('PUT', `/lps/contas/${id}/plano`, { plano: 'pro_anual' }, u.token)).status, 401) // cliente não consegue
    const pg = (await eu()).pagamentos[0]
    assert.equal((await S.chamar('PATCH', `/lps/pagamentos/${pg.id}`, { plano: 'pro_mensal', valor_centavos: 2980, status: 'pago', em: pg.em }, m.token)).status, 200)
    assert.equal((await eu()).pagamentos[0].valor_centavos, 2980)
    await S.chamar('POST', `/lps/contas/${id}/pagamentos`, { plano: 'pro_mensal', valor_centavos: 100, status: 'pago', em: S.relogio.t }, m.token)
    assert.equal((await eu()).pagamentos.length, 2)
    await S.chamar('DELETE', `/lps/pagamentos/${pg.id}`, undefined, m.token); assert.equal((await eu()).pagamentos.length, 1)
    assert.equal((await S.chamar('PATCH', `/lps/contas/${id}`, { nome: 'Novo', email: 'novo@x.com' }, m.token)).json.email, 'novo@x.com')
    // a renovação chega com o e-mail antigo e continua na mesma conta
    await S.compra('cli@x.com', 'plano-time-10', 'c1', 'paid', S.relogio.t + 60 * DIA, { amount: 78.9 })
    assert.equal((await eu()).plano.tipo, 'TEAM'); assert.ok((await eu()).conta.criada_em > 0)
    assert.ok((await S.chamar('GET', '/lps/resumo', undefined, m.token)).json.acoes.some(a => a.acao.startsWith('apagou_pagamento')))
  } finally { S.fechar() }
})

test('planos à venda: só links https', () => {
  const v = vitrine({ pro_mensal: 'https://a.com/x', pro_anual: 'javascript:alert(1)', time_mensal: { 10: 'https://a.com/10', x: 'https://a.com/x' } })
  assert.deepEqual(v.map(p => p.link ?? p.links ?? null), ['https://a.com/x', null, { 10: 'https://a.com/10' }, {}])
})

test('conta de time não lança treino próprio, só de atleta', async () => {
  const S = await servidor()
  try {
    const t = await conta(S, 'tec@x.com'); await S.compra('tec@x.com', 'plano-time-10', 'c1')
    const rui = (await S.chamar('POST', '/time/membros', { nome: 'Rui' }, t.token)).json.time.membros[0].id
    const r = (await S.chamar('POST', '/treinos', [{ id: 'antigo', exercicio: 'livre', inicio: S.relogio.t - 5000 }, { id: 'tec', exercicio: 'livre', inicio: S.relogio.t + 5000 }, { id: 'rui', exercicio: 'livre', inicio: S.relogio.t + 5000, membro_id: rui }], t.token)).json
    // O master vê quantos jogadores a conta tem e os treinos dos atletas, com o nome de cada um.
    await conta(S, 'chefe@exemplo.com'); const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const l = (await S.chamar('GET', '/master/contas', undefined, m)).json.contas; const c = l.find(x => x.email === 'tec@x.com')
    assert.equal(c.jogadores, 1); assert.equal(c.treinos, 2); assert.equal(l.find(x => x.email === 'chefe@exemplo.com').jogadores, 1)
    const tr = (await S.chamar('GET', '/master/contas/' + c.id, undefined, m)).json.ultimos_treinos; assert.equal(tr.find(x => x.id === 'rui').atleta, 'Rui')
    const cada = (await S.chamar('GET', '/master/contas/' + c.id, undefined, m)).json.membros.find(x => x.nome === 'Rui')
    const j = (await S.chamar('GET', '/master/membros/' + cada.id, undefined, m)).json; assert.deepEqual([j.nome, j.treinos, j.ultimos_treinos.map(x => x.id), j.conta_id], ['Rui', 1, ['rui'], null])
    assert.equal((await S.chamar('GET', '/master/membros/' + cada.id)).status, 401); assert.equal((await S.chamar('GET', '/master/membros/999', undefined, m)).status, 404)
    // Pagamento com a forma escolhida; forma fora da lista não entra.
    const pg = { plano: 'pro_mensal', valor_centavos: 2980, status: 'pago', em: S.relogio.t }
    assert.equal((await S.chamar('POST', `/master/contas/${c.id}/pagamentos`, { ...pg, forma: 'Pix' }, m)).status, 200)
    assert.equal((await S.chamar('POST', `/master/contas/${c.id}/pagamentos`, { ...pg, forma: 'cheque voador' }, m)).status, 400)
    const ps = async () => (await S.chamar('GET', '/master/contas/' + c.id, undefined, m)).json.pagamentos.find(p => p.origem === 'manual')
    const p = await ps(); assert.equal(p.forma, 'Pix')
    await S.chamar('PATCH', `/master/pagamentos/${p.id}`, { ...pg, forma: 'Boleto' }, m); assert.equal((await ps()).forma, 'Boleto')
    assert.deepEqual(r.salvos, ['antigo', 'rui']); assert.deepEqual(r.recusados, [{ id: 'tec', erro: 'escolha_um_atleta' }])
  } finally { S.fechar() }
})

test('histórico do plano: quem mudou, o quê e quando', async () => {
  const S = await servidor()
  try {
    await S.compra('novo@x.com', 'plano-time-10', 'c0'); await conta(S, 'novo@x.com') // comprou antes de ter conta
    await conta(S, 'ze@x.com'); await S.compra('ze@x.com', 'plano-time-10', 'c1')
    await conta(S, 'chefe@exemplo.com'); const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const l = (await S.chamar('GET', '/master/contas', undefined, m)).json.contas; const id = e => l.find(x => x.email === e).id
    const h = async e => (await S.chamar('GET', '/master/contas/' + id(e), undefined, m)).json.mudancas
    assert.deepEqual((await h('novo@x.com')).map(x => [x.quem, x.o_que]), [['cliente', 'assinou antes de criar a conta']])
    const muda = p => S.chamar('PUT', `/master/contas/${id('ze@x.com')}/plano`, p, m); const ate = S.relogio.t + 30 * 864e5
    await muda({ plano: 'pro_mensal', vence_em: ate }); await muda({ plano: 'pro_mensal', vence_em: ate }) // igual: não repete
    await muda({ plano: 'gratis' })
    const z = await h('ze@x.com'); assert.deepEqual(z.map(x => [x.quem, x.o_que, x.de, x.para]), [['master', 'tirou o plano', 'Pro Mensal', 'Grátis'], ['master', 'trocou o plano', 'Time Mensal', 'Pro Mensal'], ['cliente', 'assinou', 'Grátis', 'Time Mensal']])
    assert.ok(z.every(x => x.em > 0)); assert.equal((await h('chefe@exemplo.com')).length, 0)
    await muda({ plano: 'pro_mensal', vence_em: ate }); S.relogio.t += 40 * 864e5
    const m2 = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const v = (await S.chamar('GET', '/master/contas/' + id('ze@x.com'), undefined, m2)).json.mudancas[0]; assert.deepEqual([v.quem, v.o_que, v.para], ['sistema', 'venceu', 'Grátis'])
  } finally { S.fechar() }
})

test('apagar treinos: só os próprios e os de atleta sem conta do próprio time', async () => {
  const S = await servidor()
  try {
    const t = await conta(S, 'tec@x.com'), o = await conta(S, 'outra@x.com'); await S.compra('tec@x.com', 'plano-time-10', 'c1')
    const rui = (await S.chamar('POST', '/time/membros', { nome: 'Rui' }, t.token)).json.time.membros[0].id
    await S.chamar('POST', '/treinos', [{ id: 'a', exercicio: 'minuto', inicio: S.relogio.t - 1000 }, { id: 'b', exercicio: 'minuto', inicio: S.relogio.t, membro_id: rui }], t.token)
    await S.chamar('POST', '/treinos', [{ id: 'c', exercicio: 'minuto', inicio: S.relogio.t }], o.token)
    const ids = async () => (await S.db.query('SELECT id FROM chua_treinos ORDER BY id')).rows.map(r => r.id).join('')
    await S.chamar('POST', '/treinos/apagar', { ids: ['a', 'b'] }, o.token); assert.equal(await ids(), 'abc')
    await S.chamar('POST', '/treinos/apagar', { ids: ['a', 'b', 'c'] }, t.token); assert.equal(await ids(), 'c')
  } finally { S.fechar() }
})

test('treino do técnico: frequência, editar, desativar e apagar sem perder o histórico', async () => {
  const S = await servidor()
  try {
    const tec = await conta(S, 'tec@exemplo.com'); await S.compra('tec@exemplo.com', 'plano-time-10', 'assT')
    const a = (await S.chamar('POST', '/time/membros', { nome: 'Bia', email: 'bia@exemplo.com', senha: 'segredo1' }, tec.token)).json
    const b = (await S.chamar('POST', '/time/membros', { nome: 'Caio' }, tec.token)).json
    const p = (await S.chamar('POST', '/time/planos', { titulo: 'Segunda', exercicios: ['minuto', 'ritmo'], membros: [a.id], vezes: 1, dias: 2 }, tec.token)).json
    assert.deepEqual([p.time.planos[0].vezes, p.time.planos[0].dias, p.time.planos[0].ativo], [1, 2, true])
    const bia = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' })).json
    assert.equal(bia.conta.treinos_do_tecnico[0].dias, 2)
    await S.chamar('POST', '/treinos', [{ id: 'x1', exercicio: 'minuto', inicio: S.relogio.t, pontos: 10, plano_id: p.id, plano_titulo: 'Segunda', plano_total: 2, rodada: 'r1' }], bia.token)
    const e = (await S.chamar('PATCH', `/time/planos/${p.id}`, { titulo: 'Terça', exercicios: ['ritmo', 'burpee', 'minuto'], membros: [a.id, b.id], vezes: 3, dias: 7 }, tec.token)).json.time.planos[0]
    assert.deepEqual([e.titulo, e.exercicios.length, e.membros, e.vezes, e.dias], ['Terça', 3, [a.id, b.id], 3, 7])
    assert.equal((await S.chamar('PATCH', `/time/planos/${p.id}`, { exercicios: [] }, tec.token)).json.erro, 'sem_exercicios')
    const d = (await S.chamar('PATCH', `/time/planos/${p.id}`, { ativo: false }, tec.token)).json.time.planos[0]
    assert.deepEqual([d.ativo, d.titulo], [false, 'Terça'])
    assert.equal((await S.chamar('GET', '/eu', undefined, bia.token)).json.treinos_do_tecnico.length, 0)
    await S.chamar('PATCH', `/time/planos/${p.id}`, { ativo: true }, tec.token)
    assert.equal((await S.chamar('GET', '/eu', undefined, bia.token)).json.treinos_do_tecnico.length, 1)
    const fora = await conta(S, 'fora@exemplo.com'); await S.compra('fora@exemplo.com', 'plano-time-2', 'assF')
    assert.equal((await S.chamar('PATCH', `/time/planos/${p.id}`, { ativo: false }, fora.token)).status, 404)
    await S.chamar('DELETE', `/time/planos/${p.id}`, undefined, tec.token)
    for (const [rota, t] of [['/treinos', bia.token], ['/time/treinos', tec.token]]) {
      const h = (await S.chamar('GET', rota, undefined, t)).json
      assert.deepEqual([h.length, h[0].plano_titulo, h[0].plano_total, h[0].rodada], [1, 'Segunda', 2, 'r1'])
    }
  } finally { S.fechar() }
})

test('regras de plano do atleta: time em dia, time que parou de pagar e saída do time', async () => {
  const S = await servidor()
  try {
    const plano = async t => (await S.chamar('GET', '/eu', undefined, t)).json.plano.tipo
    const tec = await conta(S, 'tec@exemplo.com'); await S.compra('tec@exemplo.com', 'plano-time-10', 'assT', 'paid', S.relogio.t + 10 * DIA)
    const novo = (await S.chamar('POST', '/time/membros', { nome: 'Novo', email: 'novo@exemplo.com', senha: 'segredo1' }, tec.token)).json.id
    const so = (await S.chamar('POST', '/entrar', { email: 'novo@exemplo.com', senha: 'segredo1' })).json.token
    const ana = (await conta(S, 'ana@exemplo.com')).token; await S.compra('ana@exemplo.com', 'plano-pro-m', 'assA', 'paid', S.relogio.t + 40 * DIA)
    assert.equal((await S.chamar('POST', '/time/convites', { email: 'ana@exemplo.com' }, tec.token)).status, 201)
    // o convite continua lá até a resposta, para os dois lados
    for (let i = 0; i < 2; i++) { assert.equal((await S.chamar('GET', '/eu', undefined, ana)).json.convites.length, 1); assert.equal((await S.chamar('GET', '/eu', undefined, tec.token)).json.time.membros.filter(m => m.convite === 'pendente').length, 1) }
    const conv = (await S.chamar('GET', '/eu', undefined, ana)).json.convites[0].id
    await S.chamar('POST', `/convites/${conv}/aceitar`, undefined, ana)
    assert.equal(await plano(so), 'PRO')
    S.relogio.t += 20 * DIA // o time não pagou
    assert.equal(await plano(so), 'FREE'); assert.equal(await plano(ana), 'PRO')
    await S.compra('tec@exemplo.com', 'plano-time-10', 'assT', 'paid', S.relogio.t + 60 * DIA) // pagou de novo
    assert.equal(await plano(so), 'PRO')
    await S.chamar('DELETE', `/time/membros/${novo}`, undefined, tec.token); await S.chamar('DELETE', `/time/membros/${conv}`, undefined, tec.token)
    assert.equal(await plano(so), 'FREE') // saiu sem assinatura própria
    assert.equal(await plano(ana), 'PRO') // volta à própria, em dia
    S.relogio.t += 30 * DIA
    assert.equal(await plano(ana), 'FREE') // a própria venceu
  } finally { S.fechar() }
})

test('mensagens do master: envio, aberta, lida, anexo, reenvio e apagar', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const a = (await conta(S, 'ana@exemplo.com')).token, b = (await conta(S, 'bia@exemplo.com')).token
    const png = Buffer.concat([Buffer.from([0x89]), Buffer.from('PNG\r\n\x1a\n', 'latin1'), Buffer.alloc(300_000, 7)])
    const sobe = (tipo, corpo, t = m) => fetch(`${S.base}/master/midias?nome=foto.png`, { method: 'POST', headers: { 'content-type': tipo, authorization: `Bearer ${t}` }, body: corpo })
    assert.equal((await sobe('image/png', png, a)).status, 401)
    assert.equal((await sobe('text/html', Buffer.from('<script>'))).status, 400)
    assert.equal((await sobe('image/jpeg', png)).status, 400) // o conteúdo não é o que diz ser
    const midia = (await (await sobe('image/png', png)).json()).id
    assert.equal((await S.chamar('POST', '/master/mensagens', { para: 'todos', titulo: '', texto: 'x' }, m)).json.erro, 'sem_titulo')
    assert.equal((await S.chamar('POST', '/master/mensagens', { para: 'ninguem@x.com', titulo: 'a', texto: 'x' }, m)).status, 404)
    const msg = (await S.chamar('POST', '/master/mensagens', { para: 'ana@exemplo.com', titulo: 'Olá', texto: 'Bem-vinda', midias: [midia] }, m)).json
    const caixa = async t => (await S.chamar('GET', '/mensagens', undefined, t)).json.mensagens
    assert.equal((await caixa(b)).length, 0)
    const [r] = await caixa(a); assert.deepEqual([r.titulo, r.aberta, r.envio, r.midias[0].mostra], ['Olá', false, 1, 'imagem'])
    const baixa = t => fetch(`${S.base}/mensagens/midias/${midia}`, { headers: { authorization: `Bearer ${t}` } })
    const arq = await baixa(a); assert.equal(arq.headers.get('content-type'), 'image/png'); assert.ok(Buffer.from(await arq.arrayBuffer()).equals(png))
    assert.equal((await baixa(b)).status, 404)
    const conta1 = async () => { const x = (await S.chamar('GET', `/master/mensagens/${msg.id}`, undefined, m)).json; return [x.enviadas, x.abertas, x.lidas] }
    assert.deepEqual(await conta1(), [1, 0, 0])
    await S.chamar('POST', `/mensagens/${msg.id}/aberta`, undefined, b); assert.deepEqual(await conta1(), [1, 0, 0]) // não é dela
    await S.chamar('POST', `/mensagens/${msg.id}/aberta`, undefined, a); assert.deepEqual(await conta1(), [1, 1, 0]); assert.equal((await caixa(a))[0].aberta, true)
    await S.chamar('POST', `/mensagens/${msg.id}/lida`, undefined, a); assert.deepEqual(await conta1(), [1, 1, 1])
    assert.equal((await S.chamar('POST', `/master/mensagens/${msg.id}/reenviar`, { para: 'todos' }, m)).json.enviadas, 3)
    assert.deepEqual(await conta1(), [3, 0, 0]); const [d] = await caixa(a); assert.deepEqual([d.aberta, d.envio], [false, 2]); assert.equal((await caixa(b)).length, 1)
    assert.equal((await S.chamar('DELETE', `/master/mensagens/${msg.id}`, undefined, a)).status, 401)
    await S.chamar('DELETE', `/master/mensagens/${msg.id}`, undefined, m)
    assert.equal((await caixa(a)).length, 0); assert.equal((await baixa(a)).status, 404)
  } finally { S.fechar() }
})
