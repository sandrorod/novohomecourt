import { test } from 'node:test'
import assert from 'node:assert/strict'
import crypto from 'node:crypto'
import { newDb } from 'pg-mem'
import { criarApp } from '../src/app.js'
import { migrate, SCHEMA } from '../src/db.js'
import { DIA } from '../src/regras.js'

const TOKEN = 'token-de-teste'
const PLANOS = { 'plano-pro-m': { plano: 'pro_mensal' }, 'plano-time-10': { plano: 'time_mensal', vagas: 10 }, 'plano-time-2': { plano: 'time_mensal', vagas: 2 }, 'plano-time-1': { plano: 'time_mensal', vagas: 1 } }

async function servidor() {
  const mem = newDb(); const { Pool } = mem.adapters.createPg(); const db = new Pool()
  await migrate(db)
  const relogio = { t: Date.parse('2026-12-18T12:00:00Z') }
  const app = criarApp(db, { kiwifyToken: TOKEN, kiwifyPlanos: PLANOS, agora: () => relogio.t })
  const s = app.listen(0); const base = `http://127.0.0.1:${s.address().port}`
  const chamar = async (metodo, caminho, corpo, token) => {
    const r = await fetch(base + caminho, { method: metodo, headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) }, body: corpo === undefined ? undefined : JSON.stringify(corpo) })
    return { status: r.status, json: await r.json() }
  }
  const kiwify = async (corpo, assinatura) => {
    const cru = JSON.stringify(corpo)
    const sig = assinatura ?? crypto.createHmac('sha1', TOKEN).update(cru).digest('hex')
    const r = await fetch(`${base}/kiwify?signature=${sig}`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: cru })
    return { status: r.status, json: await r.json() }
  }
  const compra = (email, plano, id, tipo = 'order_approved', proximo = relogio.t + 30 * DIA) => kiwify({
    order_id: `${id}-${tipo}-${proximo}`, order_status: 'paid', webhook_event_type: tipo, subscription_id: id,
    Customer: { email }, Subscription: { id, status: 'active', next_payment: new Date(proximo).toISOString(), plan: { id: plano, frequency: 'monthly' } },
  })
  return { db, relogio, chamar, kiwify, compra, fechar: () => s.close() }
}
const conta = async (S, email, extra = {}) => (await S.chamar('POST', '/contas', { email, senha: 'segredo1', nome: email.split('@')[0], ...extra })).json

test('todas as tabelas começam com chua_', () => {
  const nomes = [...SCHEMA.matchAll(/CREATE TABLE IF NOT EXISTS (\w+)/g)].map(m => m[1])
  assert.ok(nomes.length >= 7)
  for (const n of nomes) assert.match(n, /^chua_/)
})

test('assinatura da Kiwify confere com o exemplo da documentação', () => {
  const corpo = '{"order_id":"9b1c2d3e-0000-4000-8000-000000000001","order_status":"paid","webhook_event_type":"order_approved"}'
  assert.equal(crypto.createHmac('sha1', 'kiwify-token-de-teste').update(corpo).digest('hex'), 'bf18f352a4f981b91dfa3f6d8742a81080ab8c86')
})

test('conta nova é grátis e um celular derruba o outro', async () => {
  const S = await servidor()
  try {
    const a = await conta(S, 'Ana@Exemplo.com')
    assert.equal(a.conta.plano.tipo, 'FREE')
    assert.equal(a.conta.conta.email, 'ana@exemplo.com')
    assert.equal((await S.chamar('POST', '/contas', { email: 'ana@exemplo.com', senha: 'outra12' })).status, 409)
    const b = (await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'segredo1', aparelho: 'celular 2' })).json
    const velho = await S.chamar('GET', '/eu', undefined, a.token)
    assert.equal(velho.status, 401); assert.equal(velho.json.erro, 'outro_celular')
    assert.equal((await S.chamar('GET', '/eu', undefined, b.token)).status, 200)
    assert.equal((await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'errada' })).status, 401)
  } finally { S.fechar() }
})

test('Kiwify: assinatura falsa é recusada; compra libera; vencido tem 3 dias de carência', async () => {
  const S = await servidor()
  try {
    const a = await conta(S, 'bia@x.com')
    assert.equal((await S.kiwify({ webhook_event_type: 'order_approved' }, 'falsa')).status, 401)
    assert.equal((await S.compra('bia@x.com', 'plano-pro-m', 'sub1', 'order_approved', S.relogio.t + 30 * DIA)).json.resultado, 'ativa')
    assert.equal((await S.compra('bia@x.com', 'plano-pro-m', 'sub1', 'order_approved', S.relogio.t + 30 * DIA)).json.repetido, true)
    let eu = (await S.chamar('GET', '/eu', undefined, a.token)).json
    assert.equal(eu.plano.tipo, 'PRO')
    S.relogio.t += 31 * DIA // venceu ontem
    eu = (await S.chamar('GET', '/eu', undefined, a.token)).json
    assert.equal(eu.plano.tipo, 'PRO'); assert.equal(eu.plano.atrasado, true)
    S.relogio.t += 3 * DIA // passou a carência
    eu = (await S.chamar('GET', '/eu', undefined, a.token)).json
    assert.equal(eu.plano.tipo, 'FREE')
    await S.compra('bia@x.com', 'plano-pro-m', 'sub1', 'subscription_renewed', S.relogio.t + 30 * DIA) // renovou
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).json.plano.tipo, 'PRO')
  } finally { S.fechar() }
})

test('compra antes de criar a conta, reembolso corta na hora, plano desconhecido não libera', async () => {
  const S = await servidor()
  try {
    await S.compra('caio@x.com', 'plano-pro-m', 'sub2')
    const c = await conta(S, 'caio@x.com')
    assert.equal(c.conta.plano.tipo, 'PRO')
    await S.compra('caio@x.com', 'plano-pro-m', 'sub2', 'order_refunded')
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
    await S.compra('mia@x.com', 'plano-pro-m', 'subM', 'order_refunded')
    eu = (await S.chamar('GET', '/eu', undefined, adm.token)).json
    assert.equal(eu.time.membros.find(m => m.nome === 'mia').ativo, false)
    assert.equal((await S.chamar('GET', '/eu', undefined, mia.token)).json.plano.tipo, 'FREE')
    // admin troca: desativa Rui e ativa Mia
    const rui = eu.time.membros.find(m => m.nome === 'Rui'), miaM = eu.time.membros.find(m => m.nome === 'mia')
    assert.equal((await S.chamar('PATCH', `/time/membros/${miaM.id}`, { ativo: true }, adm.token)).status, 409)
    await S.chamar('PATCH', `/time/membros/${rui.id}`, { ativo: false }, adm.token)
    assert.equal((await S.chamar('PATCH', `/time/membros/${miaM.id}`, { ativo: true }, adm.token)).status, 200)
    // plano diminui de 2 para 1 vaga: sobra fica inativa, mas continua na lista
    await S.compra('tecnico@x.com', 'plano-time-1', 'subT', 'subscription_renewed')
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
