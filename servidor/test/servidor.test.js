import { test } from 'node:test'
import assert from 'node:assert/strict'
import crypto from 'node:crypto'
import { newDb } from 'pg-mem'
import { criarApp, bancoOcupado } from '../src/app.js'
import { migrate, quemCriou, usoDeVerdade, herdarTestes, SCHEMA } from '../src/db.js'
import { DIA, LIMITES, vagasPeloValor, vitrine, fimDoVip, VITALICIO, vigente, avisoDeVencimento } from '../src/regras.js'
import { codigoTotp, passoTotp, senhaVazada, limitador, rede } from '../src/seguranca.js'
import { criarPush } from '../src/push.js'
import { aEnviar } from '../src/regrasmsg.js'
import { medidas, semRastro, pdfPerigoso, ladoDoVideo } from '../src/midia.js'
import { criarIdentidade } from '../src/identidade.js'
import { EXERCICIOS, FECHADOS, resumoDoTreino } from '../src/exercicios.js'
import { enderecoInterno, linkOk, centavos, lerPagina, buscar, semSite, proximoLink, acharLink, dadosDoTexto, direto, nomeDoLink, resumo } from '../src/loja.js'
import { readFileSync, readdirSync, mkdirSync, writeFileSync, mkdtempSync, rmSync } from 'node:fs'
import { arquivoFala } from '../src/vozes.js'
import { lerParcelas } from '../src/parcelas.js'
import { tmpdir } from 'node:os'
import { execFileSync } from 'node:child_process'
import net from 'node:net'
import tls from 'node:tls'
import { criarCorreio, CARTAS, cartaDaMensagem, mensagem, primeiroNome } from '../src/correio.js'
import { configurarGreenn, PLANOS_GREENN, LINKS_GREENN } from '../src/greenn.js'
import { vagasPeloValor as vagasDe, vitrine as vitrineDe, PRECO_TIME as TIME } from '../src/regras.js'

const semFotos = ({ imagens, ...r }) => r
const TOKEN = 'chave-secreta-de-teste'
const PLANOS = { 'plano-pro-m': { plano: 'pro_mensal' }, 'plano-time-10': { plano: 'time_mensal', vagas: 10 }, 'plano-time-2': { plano: 'time_mensal', vagas: 2 }, 'plano-time-1': { plano: 'time_mensal', vagas: 1 } }

async function servidor(mais = {}, opcoes = {}) {
  const mem = newDb(); mem.public.registerFunction({ name: 'octet_length', args: ['text'], returns: 'integer', implementation: s => Buffer.byteLength(s) })
  const { Pool } = mem.adapters.createPg(); const db = process.env.PGLITE ? new (await import(process.env.PGLITE)).PGlite() : new Pool() // PGLITE: o Postgres de verdade, para conferir o SQL
  await migrate(db)
  const relogio = { t: Date.parse('2026-12-18T12:00:00Z') }
  const app = criarApp(db, { greennSegredo: TOKEN, greennPlanos: { ...PLANOS, ...mais }, masters: ['chefe@exemplo.com'], gravadas: null, meuIp: async () => null, agora: () => relogio.t, mx: async () => [], ...opcoes })
  if (opcoes.semMaster !== true) await app.prepararMaster('segredo1')
  const s = app.listen(0); const base = `http://127.0.0.1:${s.address().port}`
  const chamar = async (metodo, caminho, corpo, token, ip) => {
    const r = await fetch(base + caminho, { method: metodo, headers: { 'content-type': 'application/json', ...(ip ? { 'x-forwarded-for': ip } : {}), ...(token ? { authorization: `Bearer ${token}` } : {}) }, body: corpo === undefined ? undefined : JSON.stringify(corpo) })
    const txt = await r.text(); let json = null; try { json = JSON.parse(txt) } catch { json = { texto: txt } }
    return { status: r.status, json, tipo: r.headers.get("content-type") }
  }
  const greenn = (corpo, chave = TOKEN) => chamar('POST', `/greenn/${chave}`, corpo)
  // Aviso de assinatura no formato da documentação da Greenn.
  const compra = (email, plano, id, status = 'paid', fim = relogio.t + 30 * DIA, venda = {}) => greenn({
    type: 'contract', event: 'contractUpdated', oldStatus: 'created', currentStatus: status, product: { id: plano, type: 'SUBSCRIPTION' },
    contract: { id, status, current_period_end: new Date(fim).toISOString() }, client: { email, cpf_cnpj: '11122233344', street: 'Rua Secreta' },
    currentSale: { id: `${id}-${fim}`, status: 'paid', created_at: new Date(relogio.t).toISOString(), ...venda } })
  return { app, base, db, relogio, chamar, greenn, compra, fechar: () => s.close() }
}
const bloco = (nome, dados) => { const n = Buffer.alloc(4); n.writeUInt32BE(dados.length); return Buffer.concat([n, Buffer.from(nome, 'latin1'), dados, Buffer.alloc(4)]) }
/** PNG com cabeçalho de verdade (o conteúdo não importa para o servidor). */
const pngDe = (l, a, n = 10, extra = []) => { const h = Buffer.alloc(13); h.writeUInt32BE(l, 0); h.writeUInt32BE(a, 4); return Buffer.concat([Buffer.from('\x89PNG\r\n\x1a\n', 'latin1'), bloco('IHDR', h), ...extra, bloco('IDAT', Buffer.alloc(n, 7)), bloco('IEND', Buffer.alloc(0))]) }
// A conta do master já existe (prepararMaster): para ela, só entra.
const conta = async (S, email, extra = {}) => (await S.chamar('POST', email === 'chefe@exemplo.com' ? '/entrar' : '/contas', { email, senha: 'segredo1', nome: email.split('@')[0], ...extra })).json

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
    // treino do técnico marca o autor; atleta não muda nem apaga treino do técnico
    const t2 = await S.chamar('POST', '/time/planos', { titulo: 'Terça', exercicios: ['teste'], membros: [a.id] }, tec.token)
    const recebido = (await S.chamar('GET', '/eu', undefined, bia.token)).json.treinos_do_tecnico[0]
    assert.equal(recebido.autor, 'tecnico'); assert.equal(t2.json.time.planos[0].autor, 'tecnico')
    assert.equal((await S.chamar('PATCH', `/time/planos/${t2.json.id}`, { ativo: false }, bia.token)).status, 403)
    assert.equal((await S.chamar('PATCH', `/eu/planos/${t2.json.id}`, { ativo: false }, bia.token)).status, 404)
    await S.chamar('DELETE', `/eu/planos/${t2.json.id}`, undefined, bia.token)
    assert.equal((await S.chamar('GET', '/eu', undefined, bia.token)).json.treinos_do_tecnico.length, 1)
    // treino próprio: só a dona vê, muda e apaga; não vai para o técnico nem para outros atletas
    const meu = await S.chamar('POST', '/eu/planos', { titulo: 'Só meu', exercicios: ['drible'], membros: [b.id], vezes: 1, dias: 2 }, bia.token)
    assert.equal(meu.status, 201); assert.equal(meu.json.meus_treinos[0].autor, 'eu'); assert.equal(meu.json.meus_treinos[0].membros, undefined)
    assert.equal((await S.chamar('GET', '/eu', undefined, tec.token)).json.time.planos.length, 1)
    assert.equal((await S.chamar('PATCH', `/time/planos/${meu.json.id}`, { ativo: false }, tec.token)).status, 404)
    assert.equal((await S.chamar('PATCH', `/eu/planos/${meu.json.id}`, { titulo: 'x' , exercicios: ['teste'] }, tec.token)).status, 404)
    assert.equal((await S.chamar('PATCH', `/eu/planos/${meu.json.id}`, { titulo: 'Só meu 2', exercicios: ['teste'] }, bia.token)).json.meus_treinos[0].titulo, 'Só meu 2')
    assert.equal((await S.chamar('DELETE', `/eu/planos/${meu.json.id}`, undefined, bia.token)).json.meus_treinos.length, 0)
    // com o atleta escolhido no aparelho do técnico, o treino é só dele: não entra nos do time e aparece no celular da dona
    const so = await S.chamar('POST', `/time/membros/${a.id}/planos`, { titulo: 'Da Bia', exercicios: ['ritmo', 'livre'], membros: [b.id], tempos: { ritmo: 90, livre: 5, burpee: 40, 'livre:rep': 30, 'ritmo:rep': 0, 'burpee:rep': 9, 'x:rep': 3 } }, tec.token)
    assert.equal(so.status, 201); assert.equal(so.json.time.planos.length, 1); const dela = so.json.time.treinos_dos_atletas
    assert.equal(dela.length, 1); assert.equal(dela[0].dono, a.id); assert.equal(dela[0].membros, undefined); assert.deepEqual(dela[0].tempos, { ritmo: 90, 'livre:rep': 30 })
    assert.equal((await S.chamar('GET', '/eu', undefined, bia.token)).json.meus_treinos[0].titulo, 'Da Bia')
    assert.equal((await S.chamar('PATCH', `/time/membros/${b.id}/planos/${so.json.id}`, { exercicios: ['teste'] }, tec.token)).status, 404)
    assert.equal((await S.chamar('POST', `/time/membros/${a.id}/planos`, { exercicios: ['teste'] }, bia.token)).status, 403)
    assert.equal((await S.chamar('PATCH', `/time/membros/${a.id}/planos/${so.json.id}`, { titulo: 'Da Bia 2', exercicios: ['ritmo'], tempos: {} }, tec.token)).json.time.treinos_dos_atletas[0].titulo, 'Da Bia 2')
    // sem conta própria, o treino fica só no aparelho do técnico e some com o atleta
    const deB = await S.chamar('POST', `/time/membros/${b.id}/planos`, { exercicios: ['teste'] }, tec.token); assert.equal(deB.json.time.treinos_dos_atletas.length, 2)
    await S.chamar('DELETE', `/time/membros/${a.id}`, undefined, tec.token); const resto = (await S.chamar('DELETE', `/time/membros/${b.id}`, undefined, tec.token)).json
    assert.equal(resto.time.treinos_dos_atletas.length, 0); assert.equal((await S.chamar('GET', '/eu', undefined, bia.token)).json.meus_treinos.length, 1)
    // nome do time
    assert.equal((await S.chamar('PATCH', '/time', { nome: '  Águias   da Quadra ' }, tec.token)).json.time.nome, 'Águias da Quadra'); assert.equal((await S.chamar('PATCH', '/time', { nome: ' ' }, tec.token)).status, 400)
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

test('painel também em /lps; a conta do master só nasce de MASTER_SENHA', async () => {
  const S = await servidor({}, { semMaster: true })
  try {
    const email = 'chefe@exemplo.com', nenhuma = async () => assert.equal((await S.db.query('SELECT id FROM chua_contas WHERE email=$1', [email])).rows.length, 0)
    // Quem chega primeiro não vira master: nem pelo painel, nem pelo cadastro do app, com maiúsculas ou espaço, nem pelo técnico.
    for (const p of ['/lps/entrar', '/master/entrar']) assert.equal((await S.chamar('POST', p, { email, senha: 'invasor-1' })).status, 401)
    for (const e of [email, 'CHEFE@Exemplo.com', ` ${email} `]) { const r = await S.chamar('POST', '/contas', { email: e, senha: 'invasor-1' }); assert.equal(r.status, 409); assert.equal(r.json.erro, 'email_em_uso') }
    const tec = await conta(S, 'tec@x.com'); await S.compra('tec@x.com', 'plano-time-10', 'c1')
    const r = await S.chamar('POST', '/time/membros', { nome: 'Falso', email: 'Chefe@exemplo.com', senha: 'invasor-1' }, tec.token); assert.equal(r.status, 409); assert.equal(r.json.erro, 'ja_tem_conta')
    await nenhuma(); assert.equal(await S.app.mastersSemConta(), 1)
    await S.app.prepararMaster('segredo1'); assert.equal(await S.app.mastersSemConta(), 0)
    assert.equal((await S.chamar('POST', '/lps/entrar', { email: 'tec@x.com', senha: 'segredo1' })).status, 401)
    assert.equal((await S.chamar('POST', '/lps/entrar', { email, senha: 'invasor-1' })).status, 401)
    const m = await S.chamar('POST', '/lps/entrar', { email, senha: 'segredo1' }); assert.equal(m.status, 200)
    assert.equal((await S.chamar('GET', '/lps/contas', undefined, m.json.token)).json.total, 2)
    assert.equal((await S.chamar('POST', '/entrar', { email, senha: 'segredo1' })).status, 200) // a mesma conta entra no app
  } finally { S.fechar() }
})

test('convite: sem o sim do atleta o técnico não lê nem lança treinos', async () => {
  const S = await servidor()
  try {
    const tec = await conta(S, 'tec@x.com'); await S.compra('tec@x.com', 'plano-time-10', 'c1')
    const mia = await conta(S, 'mia@x.com'); await S.chamar('POST', '/treinos', [{ id: 'mia-1', exercicio: 'livre', inicio: S.relogio.t, cestas: 3, total: 5 }], mia.token)
    const ver = async (desde = 0) => (await S.chamar('GET', `/time/treinos?desde=${desde}`, undefined, tec.token)).json
    const convidar = async () => (await S.chamar('POST', '/time/convites', { email: 'mia@x.com' }, tec.token)).json.time.membros.find(m => m.email === 'mia@x.com').id
    const responder = async r => { const c = (await S.chamar('GET', '/eu', undefined, mia.token)).json.convites[0]; assert.equal((await S.chamar('POST', `/convites/${c.id}/${r}`, {}, mia.token)).status, 200) }
    const lancar = async (id, membro_id) => (await S.chamar('POST', '/treinos', [{ id, exercicio: 'minuto', inicio: S.relogio.t, membro_id }], tec.token)).json
    const daMia = async () => (await S.chamar('GET', '/treinos', undefined, mia.token)).json.map(t => t.id).sort()
    let id = await convidar()
    assert.equal((await ver()).length, 0); assert.equal((await lancar('falso-1', id)).recusados[0].erro, 'convite_nao_aceito')
    await S.chamar('PATCH', `/time/membros/${id}`, { ativo: true }, tec.token); assert.equal((await lancar('falso-2', id)).recusados[0].erro, 'convite_nao_aceito')
    await responder('recusar')
    assert.equal((await ver()).length, 0); assert.equal((await lancar('falso-3', id)).recusados[0].erro, 'convite_nao_aceito'); assert.deepEqual(await daMia(), ['mia-1'])
    // Outro atleta treina depois: o aparelho do técnico já pediu até ali quando a Mia aceita. O histórico dela chega uma vez só.
    S.relogio.t += 60_000; const rui = (await S.chamar('POST', '/time/membros', { nome: 'Rui' }, tec.token)).json.id; assert.equal((await lancar('rui-1', rui)).salvos.length, 1)
    const ate = (await ver())[0].recebido_em
    S.relogio.t += 60_000; id = await convidar(); await responder('aceitar')
    const novos = await ver(ate); assert.deepEqual(novos.map(t => [t.id, t.membro_id]), [['mia-1', id]]); assert.equal('aceito_em' in novos[0], false)
    assert.equal((await ver(novos[0].recebido_em)).length, 0)
    assert.equal((await lancar('certo-1', id)).salvos.length, 1); assert.deepEqual(await daMia(), ['certo-1', 'mia-1'])
    // Saiu do time: o técnico perde o acesso na hora.
    const time = (await S.chamar('GET', '/eu', undefined, mia.token)).json.times[0].id; await S.chamar('DELETE', `/times/${time}`, undefined, mia.token)
    assert.deepEqual((await ver()).map(t => t.id), ['rui-1']); assert.equal((await lancar('falso-4', id)).recusados[0].erro, 'nao_e_seu_atleta')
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
  for (const [n, mes, ano] of [[5, 10440, 104400], [10, 16490, 164900], [20, 27790, 277900], [30, 36990, 369900], [40, 45990, 459900], [50, 53490, 534900]]) { assert.equal(vagasPeloValor('time_mensal', mes), n); assert.equal(vagasPeloValor('time_anual', ano), n) }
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
    assert.equal(d.treinos.length, 1); assert.equal(d.autorizacoes.length, 1); assert.ok(!JSON.stringify(d).includes('"senha"'))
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
    await S.app.prepararMaster('senha-nova-1')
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
  const v = vitrine({ pro_mensal: 'https://a.com/x', pro_anual: 'javascript:alert(1)', time_mensal: { 10: 'https://a.com/10', 7: 'https://a.com/7', x: 'https://a.com/x' } })
  assert.deepEqual(v.map(p => p.preco_centavos), [1990, 19900, 3990, 39900]); assert.equal(v[2].pacotes[50], 49500)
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
    const png = pngDe(800, 600, 300_000)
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

test('cor do treino: guarda a escolhida, ignora a inválida e não avisa ninguém', async () => {
  const S = await servidor()
  try {
    const a = (await conta(S, 'ana@exemplo.com')).token, novo = await S.chamar('POST', '/eu/planos', { titulo: 'A', exercicios: ['x'], cor: 3 }, a)
    const id = novo.json.id, ver = r => r.json.meus_treinos.find(t => t.id === id).cor
    assert.equal(ver(novo), 3); assert.equal(ver(await S.chamar('PATCH', `/eu/planos/${id}`, { cor: 1 }, a)), 1)
    assert.equal(ver(await S.chamar('PATCH', `/eu/planos/${id}`, { cor: 0x1ABCDEF }, a)), 0x1ABCDEF); await S.chamar('PATCH', `/eu/planos/${id}`, { cor: 1 }, a)
    for (const cor of [99, -1, 0xFFFFFF, 0x2000000, '2', 1.5, null]) assert.equal(ver(await S.chamar('PATCH', `/eu/planos/${id}`, { cor }, a)), 1)
    assert.equal('cor' in (await S.chamar('POST', '/eu/planos', { titulo: 'B', exercicios: ['x'] }, a)).json.meus_treinos.find(t => t.titulo === 'B'), false)
    const t = (await conta(S, 'tec@exemplo.com')).token; await S.compra('tec@exemplo.com', 'plano-time-10', 'assC', 'paid', S.relogio.t + 10 * DIA)
    const membro = (await S.chamar('POST', '/time/membros', { nome: 'Bia', email: 'bia@exemplo.com', senha: 'segredo1' }, t)).json.id, b = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' })).json.token
    const eu = async () => (await S.chamar('GET', '/eu', undefined, b)).json, n = async () => (await S.chamar('GET', '/mensagens', undefined, b)).json.mensagens.length
    const p = (await S.chamar('POST', '/time/planos', { titulo: 'T', exercicios: ['x'], membros: [membro], cor: 4 }, t)).json; assert.equal((await eu()).treinos_do_tecnico[0].cor, 4)
    const antes = await n(); assert.ok(antes > 0); await S.chamar('PATCH', `/time/planos/${p.id}`, { cor: 2 }, t); assert.equal(await n(), antes); assert.equal((await eu()).treinos_do_tecnico[0].cor, 2)
  } finally { S.fechar() }
})

test('link da imagem: precisa de imagem, só aceita site e chega ao app', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, a = (await conta(S, 'ana@exemplo.com')).token
    const foto = async () => (await (await fetch(`${S.base}/master/midias?nome=a.png`, { method: 'POST', headers: { 'content-type': 'image/png', authorization: `Bearer ${m}` }, body: pngDe(60, 60) })).json()).id
    const manda = async (link, midias) => S.chamar('POST', '/master/mensagens', { para: 'ana@exemplo.com', titulo: 'Oi', texto: 'x', flash: true, link, midias }, m)
    assert.equal((await manda('https://exemplo.com.br')).json.erro, 'link_sem_imagem')
    const id = await foto(); for (const ruim of ['javascript:alert(1)', 'intent://x.com#Intent;end', 'chua://entrar', 'https://a:b@exemplo.com', 'oi', 'exemplo com.br', 'file:///x.y']) assert.equal((await manda(ruim, [id])).json.erro, 'link_invalido', ruim)
    const ok = await manda('exemplo.com.br/loja?a=1&b=2', [id]); assert.equal(ok.status, 201, JSON.stringify([id, ok.json])); assert.equal(ok.json.link, 'https://exemplo.com.br/loja?a=1&b=2')
    assert.equal((await manda('', [await foto()])).json.link, '')
    assert.deepEqual((await S.chamar('GET', '/mensagens', undefined, a)).json.mensagens.map(x => x.link).sort(), ['', 'https://exemplo.com.br/loja?a=1&b=2'])
    // Link escrito na mensagem, sem link da imagem: o toque na imagem vai para ele. Sem imagem, não há o que tocar.
    const diz = async (texto, midias) => { const id = (await S.chamar('POST', '/master/mensagens', { para: 'ana@exemplo.com', titulo: 'Oi', texto, flash: true, midias }, m)).json.id; return (await S.chamar('GET', '/mensagens', undefined, a)).json.mensagens.find(x => x.id === id).link }
    assert.equal(await diz('Veja (https://exemplo.com.br/promo). Corre!', [await foto()]), 'https://exemplo.com.br/promo')
    assert.equal(await diz('Entre em www.exemplo.com.br, já', [await foto()]), 'https://www.exemplo.com.br/')
    assert.equal(await diz('https://exemplo.com.br', []), '')
    assert.equal(await diz('http://a:b@exemplo.com javascript:alert(1)', [await foto()]), '')
  } finally { S.fechar() }
})

test('mensagem flash: o app recebe a marca, reenviar mantém e a comum continua comum', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const a = (await conta(S, 'ana@exemplo.com')).token, manda = async flash => (await S.chamar('POST', '/master/mensagens', { para: 'ana@exemplo.com', titulo: 'Oi', texto: 'x', flash }, m)).json
    const f = await manda(true); assert.equal(f.flash, true); assert.equal((await manda()).flash, false); assert.equal((await manda('sim')).flash, false)
    const caixa = async () => (await S.chamar('GET', '/mensagens', undefined, a)).json.mensagens
    assert.deepEqual((await caixa()).filter(x => x.flash).map(x => x.id), [f.id])
    await S.chamar('POST', `/mensagens/${f.id}/aberta`, undefined, a); await S.chamar('POST', `/master/mensagens/${f.id}/reenviar`, { para: 'ana@exemplo.com' }, m)
    const de = (await caixa()).find(x => x.id === f.id); assert.deepEqual([de.flash, de.aberta, de.envio], [true, false, 2])
    assert.equal((await S.chamar('GET', '/master/mensagens', undefined, m)).json.mensagens.find(x => x.id === f.id).flash, true)
    assert.equal((await S.chamar('POST', '/master/mensagens', { para: 'todos', titulo: 'Oi', texto: 'x', flash: true }, a)).status, 401) // só o master
  } finally { S.fechar() }
})

test('mensagem chega na hora: o pedido espera, acorda ao enviar e ao apagar', async () => {
  const S = await servidor({}, { espera: 4000 })
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, a = (await conta(S, 'ana@exemplo.com')).token
    const marca = (await S.chamar('GET', '/mensagens', undefined, a)).json.marca
    let t = Date.now(); const espera = S.chamar('GET', `/mensagens?marca=${marca}`, undefined, a)
    await new Promise(r => setTimeout(r, 300))
    const msg = (await S.chamar('POST', '/master/mensagens', { para: 'todos', titulo: 'Jogo', texto: 'Sábado' }, m)).json
    const r = (await espera).json; assert.equal(r.mensagens[0].titulo, 'Jogo'); const levou = Date.now() - t; assert.ok(levou >= 300 && levou < 2500, `levou ${levou}`)
    assert.notEqual(r.marca, marca)
    const outra = S.chamar('GET', `/mensagens?marca=${r.marca}`, undefined, a); await new Promise(r => setTimeout(r, 200))
    assert.equal((await S.chamar('POST', '/master/mensagens/apagar', { ids: [msg.id] }, a)).status, 401)
    assert.equal((await S.chamar('POST', '/master/mensagens/apagar', { ids: [msg.id, 999, 'x'] }, m)).json.apagadas, 1)
    assert.equal((await outra).json.mensagens.length, 0)
    t = Date.now(); const v = (await S.chamar('GET', '/mensagens', undefined, a)).json.marca; await S.chamar('GET', `/mensagens?marca=${v}`, undefined, a); assert.ok(Date.now() - t >= 3900) // nada novo: segura até o fim
  } finally { S.fechar() }
})

test('aviso pelo Firebase: só o número da mensagem, celular que sumiu é esquecido', async () => {
  const { privateKey, publicKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 }), pedidos = []
  const C = { project_id: 'chua-teste', client_email: 'servidor@chua-teste.iam', private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }) }
  const A = { project_info: { project_id: 'chua-teste', project_number: '123' }, client: [{ client_info: { mobilesdk_app_id: '1:123:android:abc', android_client_info: { package_name: 'app.chua.basquete' } }, api_key: [{ current_key: 'publica' }] }] }
  const buscar = async (url, o) => { pedidos.push([url, o.body]); return url.includes('oauth2') ? Response.json({ access_token: 'acesso', expires_in: 3600 }) : new Response('{}', { status: String(o.body).includes('morto') ? 404 : 200 }) }
  assert.equal(criarPush(null, A), null); assert.equal(criarPush(C, { ...A, project_info: { project_id: 'outro', project_number: '1' } }), null)
  const push = criarPush(C, A, { buscar }), S = await servidor({}, { push })
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const a = await conta(S, 'ana@exemplo.com'), b = (await conta(S, 'bia@exemplo.com')).token
    assert.deepEqual(a.conta.push, { projeto: 'chua-teste', remetente: '123', app_id: '1:123:android:abc', chave: 'publica' })
    assert.equal((await S.chamar('POST', '/eu/aparelho', { push: 'curto' }, a.token)).status, 400)
    await S.chamar('POST', '/eu/aparelho', { push: 'celular-da-ana-0123456789' }, a.token); await S.chamar('POST', '/eu/aparelho', { push: 'celular-morto-0123456789' }, b)
    const x = (await S.chamar('POST', '/master/mensagens', { para: 'todos', titulo: 'Segredo do título', texto: 'texto' }, m)).json
    const quantos = async () => (await S.db.query('SELECT push FROM chua_aparelhos')).rows.map(r => r.push)
    for (let i = 0; i < 50 && (await quantos()).length > 1; i++) await new Promise(r => setTimeout(r, 40))
    assert.deepEqual(await quantos(), ['celular-da-ana-0123456789'])
    const envios = pedidos.filter(p => p[0].includes('messages:send')).map(p => p[1]); assert.equal(envios.length, 2)
    assert.equal(JSON.parse(envios[0]).message.data.mensagem, String(x.id)); assert.ok(!envios.join().includes('Segredo'))
    const [cab, corpo, ass] = new URLSearchParams(pedidos[0][1]).get('assertion').split('.'); assert.ok(crypto.verify('RSA-SHA256', Buffer.from(`${cab}.${corpo}`), publicKey, Buffer.from(ass, 'base64url')))
    await S.chamar('POST', '/sair', undefined, a.token); assert.equal((await quantos()).length, 0) // saiu: não recebe mais
  } finally { S.fechar() }
})

test('anexos: sem localização, sem imagem gigante e sem PDF com ação', async () => {
  // JPEG com Exif (virado, com GPS) e dados da imagem
  const exif = Buffer.concat([Buffer.from('Exif\0\0MM', 'latin1'), Buffer.from([0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0]), Buffer.from('GPS-23.5505-46.6333')])
  const seg = (m, d) => { const n = Buffer.alloc(2); n.writeUInt16BE(d.length + 2); return Buffer.concat([Buffer.from([0xff, m]), n, d]) }
  const sof = Buffer.from([8, 2, 88, 3, 32, 3, 1, 0, 0]), fim = Buffer.concat([seg(0xda, Buffer.from([1, 2])), Buffer.from('pixels'), Buffer.from([0xff, 0xd9])])
  const jpg = Buffer.concat([Buffer.from([0xff, 0xd8]), seg(0xe1, exif), seg(0xfe, Buffer.from('feito em casa')), seg(0xc0, sof), fim])
  assert.deepEqual(medidas('image/jpeg', jpg), [800, 600])
  const limpo = semRastro('image/jpeg', jpg); assert.ok(!limpo.includes('GPS') && !limpo.includes('casa')); assert.deepEqual(medidas('image/jpeg', limpo), [800, 600]); assert.ok(limpo.subarray(-fim.length).equals(fim))
  assert.equal(limpo[2 + 4 + 6 + 8 + 2 + 9], 6) // continua virada para o lado certo
  assert.ok(semRastro('image/jpeg', limpo).equals(limpo))
  const png = pngDe(10, 10, 10, [bloco('tEXt', Buffer.from('GPS aqui'))]); assert.ok(semRastro('image/png', png).equals(pngDe(10, 10)))
  const pedaco = (k, d) => { const n = Buffer.alloc(4); n.writeUInt32LE(d.length); return Buffer.concat([Buffer.from(k), n, d]) }
  const x = Buffer.alloc(10); x[0] = 0x08; x.writeUIntLE(99, 4, 3); x.writeUIntLE(49, 7, 3)
  const junta = l => { const c = Buffer.concat(l), n = Buffer.alloc(4); n.writeUInt32LE(c.length + 4); return Buffer.concat([Buffer.from('RIFF'), n, Buffer.from('WEBP'), c]) }
  const webp = junta([pedaco('VP8X', x), pedaco('VP8 ', Buffer.alloc(12)), pedaco('EXIF', Buffer.from('GPS lugar!'))]), w = semRastro('image/webp', webp)
  assert.deepEqual(medidas('image/webp', webp), [100, 50]); assert.ok(!w.includes('GPS')); assert.equal(w[20] & 0x0c, 0); assert.equal(w.readUInt32LE(4), w.length - 8)
  const cx = (k, d) => { const n = Buffer.alloc(4); n.writeUInt32BE(d.length + 8); return Buffer.concat([n, Buffer.from(k, 'latin1'), d]) }
  const mp4 = Buffer.concat([cx('ftyp', Buffer.from('isom')), cx('mdat', Buffer.from('+12.3456-045.6789/')), cx('moov', cx('udta', Buffer.concat([cx('\xa9xyz', Buffer.from('\0\x12\x15\xc7-23.5505-046.6333/', 'latin1')), cx('loci', Buffer.from('casa da Ana'))])))])
  const v = semRastro('video/mp4', mp4); assert.equal(v.length, mp4.length); assert.ok(!v.includes('-23.5505') && !v.includes('Ana')); assert.ok(v.includes('+12.3456-045.6789/')) // a imagem (mdat) não muda
  assert.ok(pdfPerigoso(Buffer.from('%PDF-1.4 /OpenAction << /S /JavaScript /JS (x) >>'))); assert.ok(!pdfPerigoso(Buffer.from('%PDF-1.4 /Type /Page /JSize')))
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const sobe = async (tipo, corpo) => (await (await fetch(`${S.base}/lps/midias?nome=a`, { method: 'POST', headers: { 'content-type': tipo, authorization: `Bearer ${m}` }, body: corpo })).json()).erro
    assert.equal(await sobe('image/png', pngDe(20_000, 20_000)), 'imagem_enorme'); assert.equal(await sobe('application/pdf', Buffer.from('%PDF-1.4 /Launch')), 'pdf_com_acao'); assert.equal(await sobe('image/svg+xml', Buffer.from('<svg onload="x"/>')), 'anexo_invalido'); assert.equal(await sobe('image/jpeg', jpg), undefined)
  } finally { S.fechar() }
})

test('treinos: ninguém mexe no de outra conta, números absurdos e limite grátis no servidor', async () => {
  const S = await servidor()
  try {
    const a = (await conta(S, 'ana@exemplo.com')).token, b = (await conta(S, 'bia@exemplo.com')).token; S.relogio.t += 30 * DIA
    const t = (id, exercicio, mais = {}) => ({ id, exercicio, inicio: S.relogio.t, segundos: 60, cestas: 5, total: 10, arremessos: [], ...mais })
    const manda = async (x, k = a) => { const r = (await S.chamar('POST', '/treinos', [x], k)).json; return r.recusados[0]?.erro ?? 'ok' }
    assert.equal(await manda(t('u1', 'livre')), 'ok')
    assert.equal(await manda(t('u1', 'livre', { cestas: 99, total: 99 }), b), 'de_outra_conta')
    assert.equal(await manda(t('u1', 'livre', { cestas: 6 })), 'ok'); assert.equal((await S.chamar('GET', '/treinos', undefined, a)).json[0].cestas, 6) // corrigir o próprio pode
    assert.equal(await manda(t('u2', 'livre')), 'limite_gratis'); assert.equal(await manda(t('u3', 'burpee')), 'ok')
    assert.equal(await manda(t('n1', 'prancha', { cestas: -5, total: 1e12, segundos: -3, pontos: 'x' })), 'ok'); const n = (await S.chamar('GET', '/treinos', undefined, a)).json.find(x => x.id === 'n1'); assert.deepEqual([n.cestas, n.total, n.segundos, n.pontos], [0, 5000, 0, null])
    assert.equal(await manda(t('f1', 'salto', { inicio: S.relogio.t + 30 * DIA })), 'data_invalida')
    await S.compra('ana@exemplo.com', 'plano-pro-m', 'c1'); assert.equal(await manda(t('u2', 'livre')), 'ok')
    S.relogio.t += 8 * DIA; assert.equal(await manda(t('u4', 'livre')), 'ok')
  } finally { S.fechar() }
})

test('plano grátis: o treino começado conta mesmo sem terminar, e só para quem é grátis', async () => {
  const S = await servidor()
  try {
    const a = (await conta(S, 'ana@exemplo.com')).token, b = (await conta(S, 'bia@exemplo.com')).token; S.relogio.t += 30 * DIA
    const manda = (usos, k = a) => S.chamar('POST', '/usos', { usos }, k), tem = async (k = a) => (await S.chamar('GET', '/eu', undefined, k)).json.usos?.map(u => u.exercicio)
    const t = S.relogio.t
    assert.equal((await manda([{ exercicio: 'livre', em: t }, { exercicio: 'burpee', em: t - 1000 }])).status, 200); assert.deepEqual((await tem()).sort(), ['burpee', 'livre']); assert.deepEqual(await tem(b), [])
    await manda([{ exercicio: 'livre', em: t + 60_000 }]); assert.equal((await tem()).length, 2) // começo e fim do mesmo treino
    await manda([{ exercicio: 'nao_existe', em: t }, { exercicio: 'prancha', em: 'x' }, { exercicio: 'prancha', em: t - 9 * DIA }, null]); assert.equal((await tem()).length, 2)
    await manda([{ exercicio: 'prancha', em: t + 300 * DIA }]); assert.equal((await S.chamar('GET', '/eu', undefined, a)).json.usos.find(u => u.exercicio === 'prancha').em, t) // relógio adiantado não prende a pessoa
    assert.equal((await manda('texto')).status, 200); assert.equal((await S.chamar('POST', '/usos', { usos: [] })).status, 401)
    S.relogio.t += 9 * DIA; assert.deepEqual(await tem(), [])
    await S.compra('ana@exemplo.com', 'plano-pro-m', 'c1'); await manda([{ exercicio: 'livre', em: S.relogio.t }]); assert.equal(await tem(), undefined)
  } finally { S.fechar() }
})

test('plano grátis: o limite vale para o aparelho, com outra conta e depois de excluir a conta', async () => {
  const S = await servidor()
  try {
    const a = (await conta(S, 'ana@exemplo.com')).token, b = (await conta(S, 'bia@exemplo.com')).token, ap = 'a'.repeat(64), outro = 'b'.repeat(64)
    const cham = async (m, p, k, x, corpo) => (await fetch(S.base + p, { method: m, headers: { 'content-type': 'application/json', authorization: `Bearer ${k}`, ...(x ? { 'x-aparelho': x } : {}) }, body: corpo && JSON.stringify(corpo) })).json()
    const doAp = async (k, x) => (await cham('GET', '/eu', k, x)).usos_aparelho.map(u => u.exercicio)
    await cham('POST', '/usos', a, ap, { usos: [{ exercicio: 'burpee', em: S.relogio.t }] })
    assert.deepEqual(await doAp(b, ap), ['burpee']); assert.deepEqual(await doAp(b, outro), []); assert.deepEqual(await doAp(b), []); assert.deepEqual(await doAp(b, "x' OR 1=1"), [])
    assert.ok(!JSON.stringify(await cham('GET', '/eu', b, ap)).includes('ana@')) // não mostra de quem é
    assert.equal((await S.chamar('POST', '/eu/excluir', { senha: 'segredo1' }, a)).status, 200)
    assert.deepEqual(await doAp(b, ap), ['burpee']); S.relogio.t += 9 * DIA; assert.deepEqual(await doAp(b, ap), [])
  } finally { S.fechar() }
})

test('excluir a conta pela página, menor de idade com responsável e senha vazada', async () => {
  const S = await servidor({}, { senhaVazada: async s => s === 'vazada-123' })
  try {
    const p = await fetch(S.base + '/excluir-conta'); assert.equal(p.status, 200); assert.match(p.headers.get('content-security-policy'), /nonce-/); assert.match(await p.text(), /<script nonce="/)
    assert.equal((await S.chamar('POST', '/contas', { email: 'x@exemplo.com', senha: 'vazada-123' })).json.erro, 'senha_vazada')
    assert.equal((await S.chamar('POST', '/contas', { email: 'x@exemplo.com', senha: 'segredo1', aceite: true, menor: true })).json.erro, 'sem_responsavel')
    const a = (await S.chamar('POST', '/contas', { email: 'x@exemplo.com', senha: 'segredo1', aceite: true, menor: true, responsavel: 'Rosa Lima' })).json.token
    assert.equal((await S.chamar('GET', '/eu/dados', undefined, a)).json.autorizacoes[0].responsavel, 'Rosa Lima')
    assert.equal((await S.chamar('POST', '/excluir-conta', { email: 'x@exemplo.com', senha: 'errada00' })).status, 401)
    assert.equal((await S.chamar('POST', '/excluir-conta', { email: 'x@exemplo.com', senha: 'segredo1' })).status, 200); assert.equal((await S.chamar('GET', '/eu', undefined, a)).status, 401)
    const sha1 = crypto.createHash('sha1').update('abc12345').digest('hex').toUpperCase(); let pediu
    assert.equal(await senhaVazada('abc12345', async u => { pediu = u; return new Response(`${sha1.slice(5)}:12\r\nFFF:0`) }), true); assert.ok(pediu.endsWith('/' + sha1.slice(0, 5)))
    assert.equal(await senhaVazada('abc12345', async () => { throw new Error('fora') }), false)
  } finally { S.fechar() }
})

test('limites: anexo pesado, foto fora do padrão, vídeo acima de Full HD e treino gigante', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, a = (await conta(S, 'ana@exemplo.com')).token
    const manda = (caminho, tipo, corpo, t, metodo = 'POST') => fetch(S.base + caminho, { method: metodo, headers: { 'content-type': tipo, authorization: `Bearer ${t}` }, body: corpo })
    assert.equal((await manda('/lps/midias', 'image/png', pngDe(800, 600, 2_000_000), m)).status, 413)
    assert.equal((await (await manda('/lps/midias', 'image/png', pngDe(1601, 10), m)).json()).erro, 'imagem_enorme'); assert.equal((await manda('/lps/midias', 'image/png', pngDe(1600, 1200), m)).status, 201)
    const tkhd = (l, h) => { const b = Buffer.alloc(92); b.writeUInt32BE(92, 0); b.write('tkhd', 4); b.writeUInt32BE(l * 65536, 84); b.writeUInt32BE(h * 65536, 88); return Buffer.concat([Buffer.from([0, 0, 0, 12]), Buffer.from('ftypisom'), b]) }
    assert.equal(ladoDoVideo(tkhd(3840, 2160)), 3840)
    assert.equal((await (await manda('/lps/midias', 'video/mp4', tkhd(3840, 2160), m)).json()).erro, 'video_enorme'); assert.equal((await manda('/lps/midias', 'video/mp4', tkhd(1080, 1920), m)).status, 201)
    const jpg = (l, h, n = 100) => Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xc0, 0, 11, 8, h >> 8, h & 255, l >> 8, l & 255, 1, 0, 0, 0, 0xff, 0xda, 0, 2]), Buffer.alloc(n, 5)])
    for (const [tipo, b, st] of [['image/png', pngDe(100, 100), 400], ['image/jpeg', jpg(600, 600), 400], ['image/jpeg', jpg(512, 512, 200_000), 413], ['image/jpeg', Buffer.from('<html>'), 400]]) assert.equal((await manda('/eu/foto', tipo, b, a, 'PUT')).status, st)
    const ok = await manda('/eu/foto', 'image/jpeg', jpg(512, 512), a, 'PUT'); assert.equal(ok.status, 200); assert.ok((await ok.json()).conta.foto > 0)
    const id = (await S.chamar('GET', '/lps/contas?busca=ana@', undefined, m)).json.contas[0].id
    assert.equal((await fetch(`${S.base}/eu/foto`, { headers: { authorization: `Bearer ${a}` } })).headers.get('content-type'), 'image/jpeg'); assert.equal((await fetch(`${S.base}/lps/contas/${id}/foto`, { headers: { authorization: `Bearer ${a}` } })).status, 401)
    await S.chamar('DELETE', `/lps/contas/${id}/foto`, undefined, m); assert.equal((await S.chamar('GET', '/eu', undefined, a)).json.conta.foto, null)
    // Arcos demais: o treino entra sem os arcos, e o histórico continua abrindo.
    const arco = Array.from({ length: 400 }, (_, i) => [i / 7, i / 3]), t = { id: 'grande', exercicio: 'teste', inicio: S.relogio.t, cestas: 5, total: 5, arremessos: Array.from({ length: 200 }, () => ({ m: true, a: arco })) }
    assert.deepEqual((await S.chamar('POST', '/treinos', t, a)).json.salvos, ['grande'])
    const [v] = (await S.chamar('GET', '/treinos', undefined, a)).json; assert.equal(v.arremessos.length, 200); assert.deepEqual(v.arremessos[0], { m: true })
  } finally { S.fechar() }
})

test('treino do técnico avisa o jogador ao criar, mudar e pausar', async () => {
  const S = await servidor()
  try {
    const tec = await conta(S, 'tec@exemplo.com'); await S.compra('tec@exemplo.com', 'plano-time-10', 'assT')
    const novo = async n => (await S.chamar('POST', '/time/membros', { nome: n, email: `${n}@exemplo.com`, senha: 'segredo1' }, tec.token)).json.id, bia = await novo('bia'), caio = await novo('caio')
    const entra = async n => (await S.chamar('POST', '/entrar', { email: `${n}@exemplo.com`, senha: 'segredo1' })).json.token, b = await entra('bia'), c = await entra('caio')
    const caixa = async t => (await S.chamar('GET', '/mensagens', undefined, t)).json.mensagens
    const p = (await S.chamar('POST', '/time/planos', { titulo: 'Segunda', exercicios: ['lance_livre', 'ritmo'], membros: [bia], vezes: 1, dias: 2 }, tec.token)).json.id
    let [m] = await caixa(b); assert.equal(m.titulo, 'Treino novo: Segunda'); for (const x of ['arremesso e drible', '1. Lances livres', '2. Ritmo máximo', '1 vez a cada 2 dias']) assert.ok(m.texto.includes(x), x)
    assert.equal((await caixa(c)).length, 0)
    S.relogio.t += 1000; const muda = corpo => S.chamar('PATCH', `/time/planos/${p}`, corpo, tec.token)
    await muda({ titulo: 'Segunda', exercicios: ['lance_livre', 'ritmo'], membros: [bia, caio], vezes: 1, dias: 2 })
    assert.equal((await caixa(b)).length, 1); assert.equal((await caixa(c))[0].titulo, 'Treino novo: Segunda') // para a Bia nada mudou
    S.relogio.t += 1000; await muda({ titulo: 'Segunda', exercicios: ['lance_livre'], membros: [bia, caio] }); assert.equal((await caixa(b))[0].titulo, 'Treino alterado: Segunda')
    S.relogio.t += 1000; await muda({ ativo: false }); assert.equal((await caixa(b))[0].titulo, 'Treino pausado: Segunda'); await muda({ ativo: false }); assert.equal((await caixa(b)).length, 3)
    const mt = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    assert.equal((await S.chamar('GET', '/master/mensagens', undefined, mt)).json.mensagens.length, 0) // recado do técnico não aparece para o master
    S.relogio.t += 181 * DIA; await S.app.limpar(); assert.equal((await caixa(b)).length, 0)
  } finally { S.fechar() }
})

test('VIP: validade por dia, mês, ano ou para sempre', () => {
  const d = (y, m, x) => Date.UTC(y, m - 1, x, 12)
  assert.equal(fimDoVip(d(2027, 1, 31), 1, 'mes'), d(2027, 2, 28)); assert.equal(fimDoVip(d(2028, 2, 29), 1, 'ano'), d(2029, 2, 28))
  assert.equal(fimDoVip(d(2027, 1, 1), 10, 'dia'), d(2027, 1, 11)); assert.equal(fimDoVip(0, null, 'vitalicio'), VITALICIO)
  for (const [n, u] of [[0, 'dia'], [-1, 'mes'], [1.5, 'ano'], ['x', 'dia'], [1, 'semana'], [99999, 'ano'], [undefined, 'mes']]) assert.equal(fimDoVip(0, n, u), null)
  assert.ok(!vitrine({}).some(p => /vip/.test(p.id))) // nunca à venda
})

test('VIP individual e de time: guarda o plano antigo, limita jogadores e devolve ao acabar', async () => {
  const S = await servidor()
  try {
    const entraM = async () => (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const eu = async t => (await S.chamar('GET', '/eu', undefined, t)).json, vip = async (id, corpo, t) => S.chamar('PUT', `/master/contas/${id}/plano`, corpo, t ?? await entraM())
    // Individual por cima de um plano pago: o pago volta quando o VIP acaba.
    const ana = (await conta(S, 'ana@exemplo.com')).token, idA = (await eu(ana)).conta.id; await S.compra('ana@exemplo.com', 'plano-pro-m', 'assA', 'paid', S.relogio.t + 40 * DIA)
    assert.equal((await vip(idA, { plano: 'vip', quantidade: 10, unidade: 'dia' })).status, 200)
    let p = (await eu(ana)).plano; assert.deepEqual([p.tipo, p.nome, p.vip, p.vitalicio], ['PRO', 'VIP', true, false])
    S.relogio.t += 11 * DIA; p = (await eu(ana)).plano; assert.deepEqual([p.nome, p.vip], ['Pro Mensal', false])
    // Validade errada é recusada, e quem não é master não consegue.
    assert.equal((await vip(idA, { plano: 'vip', quantidade: 0, unidade: 'dia' })).status, 400); assert.equal((await vip(idA, { plano: 'vip' })).status, 400); assert.equal((await vip(idA, { plano: 'vip', unidade: 'vitalicio' }, ana)).status, 401)
    // Time vitalício com 2 jogadores.
    const tec = (await conta(S, 'tec@exemplo.com')).token, idT = (await eu(tec)).conta.id
    await vip(idT, { plano: 'vip_time', vagas: 2, unidade: 'vitalicio' }); p = (await eu(tec)).plano; assert.deepEqual([p.tipo, p.nome, p.vagas, p.vitalicio], ['TEAM', 'VIP Time', 2, true])
    const novo = async n => S.chamar('POST', '/time/membros', { nome: n, email: `${n}@exemplo.com`, senha: 'segredo1' }, tec), bia = (await novo('bia')).json.id
    assert.equal((await novo('caio')).status, 201); assert.equal((await novo('duda')).status, 409)
    const b = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' })).json.token; assert.equal((await eu(b)).plano.tipo, 'PRO')
    await S.chamar('DELETE', `/time/membros/${bia}`, undefined, tec); assert.equal((await eu(b)).plano.tipo, 'FREE') // saiu do time: grátis
    S.relogio.t += 3000 * DIA; assert.equal((await S.chamar('GET', `/master/contas/${idT}`, undefined, await entraM())).json.plano.nome, 'VIP Time')
    const m2 = await entraM()
    assert.equal((await S.chamar('DELETE', `/master/contas/${idT}/vip`, undefined, m2)).json.plano.tipo, 'FREE')
  } finally { S.fechar() }
})

test('uniforme do time fica salvo e chega aos atletas', async () => {
  const S = await servidor()
  try {
    const tec = (await conta(S, 'tec@exemplo.com')).token; await S.compra('tec@exemplo.com', 'plano-time-10', 'assT')
    await S.chamar('POST', '/time/membros', { nome: 'bia', email: 'bia@exemplo.com', senha: 'segredo1' }, tec)
    assert.equal((await S.chamar('PATCH', '/time', { uniforme: '1F4FD1,f0f0ec,1e1f26' }, tec)).json.time.uniforme, '1f4fd1,f0f0ec,1e1f26')
    assert.equal((await S.chamar('PATCH', '/time', { nome: 'Leões' }, tec)).json.time.uniforme, '1f4fd1,f0f0ec,1e1f26')
    for (const u of ['', 'x', '<b>', '1f4fd1,f0f0ec', null]) assert.equal((await S.chamar('PATCH', '/time', { uniforme: u }, tec)).status, 400)
    const b = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' })).json.token
    const t = (await S.chamar('GET', '/eu', undefined, b)).json.times[0]; assert.deepEqual([t.nome, t.uniforme], ['Leões', '1f4fd1,f0f0ec,1e1f26'])
    assert.equal((await S.chamar('PATCH', '/time', { uniforme: '1f4fd1,f0f0ec,1e1f26' }, b)).status, 403)
  } finally { S.fechar() }
})

test('aviso de treino chega a quem aceita depois e o técnico sabe quem não recebe', async () => {
  const S = await servidor()
  try {
    const tec = (await conta(S, 'tec@exemplo.com')).token; await S.compra('tec@exemplo.com', 'plano-time-10', 'assT')
    const leo = (await S.chamar('POST', '/time/membros', { nome: 'Leo' }, tec)).json.id
    const ana = (await conta(S, 'ana@exemplo.com')).token; await S.chamar('POST', '/time/convites', { email: 'ana@exemplo.com' }, tec)
    const caixa = async () => (await S.chamar('GET', '/mensagens', undefined, ana)).json.mensagens.map(m => m.titulo)
    assert.deepEqual(await caixa(), ['Convite: Meu time'])
    const conv = (await S.chamar('GET', '/eu', undefined, ana)).json.convites[0].id
    const r = (await S.chamar('POST', '/time/planos', { titulo: 'Base', exercicios: ['livre'], membros: [leo, conv] }, tec)).json
    assert.deepEqual([r.avisos.enviados, r.avisos.sem_conta, r.avisos.convite.length], [[], ['Leo'], 1]); assert.equal((await caixa()).length, 1)
    S.relogio.t += 1000; await S.chamar('POST', `/convites/${conv}/aceitar`, undefined, ana); assert.equal((await caixa())[0], 'Treino novo: Base')
    const r2 = (await S.chamar('PATCH', `/time/planos/${r.id}`, { exercicios: ['livre'], membros: [leo] }, tec)).json; assert.equal(r2.avisos, undefined)
    S.relogio.t += 1000; const r3 = (await S.chamar('PATCH', `/time/planos/${r.id}`, { exercicios: ['livre'], membros: [leo, conv] }, tec)).json; assert.equal(r3.avisos.enviados.length, 1); assert.equal((await caixa()).filter(x => x === 'Treino novo: Base').length, 2)
  } finally { S.fechar() }
})

test('os exercícios do servidor são os mesmos do app', () => {
  const le = f => readFileSync(new URL(`../../app/src/main/kotlin/app/chua/${f}`, import.meta.url), 'utf8'), d = le('Drills.kt'), w = le('Warm.kt') + le('Control.kt')
  const doApp = [...[...d.matchAll(/(?:Drill|move)\("(\w+)", "([^"]+)", "(?:[^"\\]|\\.)*", Group/g)], ...w.matchAll(/(?:one|Drill)\("((?:aq|cb)_\w+)", "([^"]+)"/g)].map(x => [x[1], x[2]]).sort()
  assert.deepEqual([...Object.values(EXERCICIOS), ...Object.values(FECHADOS)].flatMap(Object.entries).sort(), doApp)
  assert.ok(resumoDoTreino({ titulo: 'x', exercicios: ['__proto__', 'nao_existe'], vezes: 0, dias: 0 }, 'T').includes('Tipo: variado'))
})

test('master acha as pessoas por nome, e-mail, tipo e pagamento e manda só para as marcadas', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const ana = (await conta(S, 'ana@exemplo.com')).token, bia = (await conta(S, 'bia@exemplo.com')).token; await conta(S, 'caio@exemplo.com')
    await S.compra('ana@exemplo.com', 'plano-pro-m', 'x1'); await S.compra('bia@exemplo.com', 'plano-time-10', 'x2'); await S.compra('bia@exemplo.com', 'plano-time-10', 'x2', 'canceled')
    const acha = async f => (await S.chamar('GET', `/lps/destinatarios?${f}`, undefined, m)).json, nomes = async f => (await acha(f)).contas.map(c => c.nome)
    assert.deepEqual(await nomes('busca=AN'), ['ana']); assert.deepEqual(await nomes('tipo=PRO'), ['ana']); assert.deepEqual(await nomes('tipo=TEAM&situacao=cancelado'), ['bia']); assert.deepEqual(await nomes('situacao=em_dia'), ['ana']); assert.ok((await nomes('situacao=nunca')).includes('caio'))
    assert.equal((await S.chamar('GET', '/lps/destinatarios', undefined, ana)).status, 401)
    const ids = (await acha('busca=@exemplo.com')).contas.filter(c => ['ana', 'bia'].includes(c.nome)).map(c => c.id)
    assert.equal((await S.chamar('POST', '/lps/mensagens', { para: [], titulo: 'a', texto: 'b' }, m)).json.erro, 'sem_destino')
    const r = (await S.chamar('POST', '/lps/mensagens', { para: [...ids, 9999], titulo: 'Oi', texto: 'b' }, m)).json; assert.equal(r.enviadas, 2); assert.equal(r.para_todos, false)
    for (const [t, n] of [[ana, 1], [bia, 1]]) assert.equal((await S.chamar('GET', '/mensagens', undefined, t)).json.mensagens.length, n)
    S.relogio.t += 40 * DIA; const de = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    assert.deepEqual((await S.chamar('GET', '/lps/destinatarios?situacao=vencido', undefined, de)).json.contas.map(c => c.nome), ['ana', 'bia'])
  } finally { S.fechar() }
})

test('entrar com Google e Apple: bilhete conferido, conta nova, conta que já existia e segredo do app', async () => {
  const { privateKey, publicKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 }), chaves = { keys: [{ ...publicKey.export({ format: 'jwk' }), kid: 'k1', alg: 'RS256' }] }
  const relogio = () => Date.parse('2026-12-18T12:00:00Z'), identidade = criarIdentidade({ clientes: { google: 'cliente-g', apple: 'app.chua.web' }, url: 'https://api.exemplo.com/', buscar: async () => Response.json(chaves), agora: relogio })
  const S = await servidor({}, { identidade }), b64 = o => Buffer.from(JSON.stringify(o)).toString('base64url')
  const bilhete = (c, chave = privateKey, alg = 'RS256') => { const x = `${b64({ alg, kid: 'k1' })}.${b64({ iss: 'https://accounts.google.com', aud: 'cliente-g', exp: relogio() / 1000 + 3600, iat: relogio() / 1000, sub: '77', email: 'Nova@Exemplo.com', email_verified: true, name: 'Nova Pessoa', ...c })}`; return `${x}.${crypto.sign('RSA-SHA256', Buffer.from(x), chave).toString('base64url')}` }
  const segredo = 'segredo-do-celular', desafio = crypto.createHash('sha256').update(segredo).digest('base64url')
  const volta = async (p, c, ...r) => { const t = await (await fetch(`${S.base}/entrar/${p}/volta`, { method: 'POST', body: new URLSearchParams({ state: desafio, id_token: bilhete({ nonce: desafio, ...c }, ...r) }) })).text(); return Object.fromEntries(new URLSearchParams(t.match(/chua:\/\/entrar\?([^"]+)/)[1])) }
  const troca = (corpo) => S.chamar('POST', '/entrar/conta', { segredo, aparelho: 'x', ...corpo })
  try {
    assert.deepEqual((await S.chamar('GET', '/entrar/opcoes')).json, { google: true, apple: true, correio: false })
    const ir = new URL((await fetch(`${S.base}/entrar/google/ir?desafio=${desafio}`, { redirect: 'manual' })).headers.get('location')); assert.equal(ir.host, 'accounts.google.com'); assert.equal(ir.searchParams.get('redirect_uri'), 'https://api.exemplo.com/entrar/google/volta'); assert.equal(ir.searchParams.get('nonce'), desafio)
    assert.equal((await fetch(`${S.base}/entrar/google/ir?desafio=curto`)).status, 400); assert.equal((await fetch(`${S.base}/entrar/outro/ir?desafio=${desafio}`)).status, 404)
    // Bilhetes que não valem
    const outra = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 }).privateKey
    for (const [c, ...r] of [[{ aud: 'outro-app' }], [{ iss: 'https://mal.com' }], [{ exp: relogio() / 1000 - 5 }], [{ nonce: 'x' }], [{ email_verified: false }], [{}, outra], [{}, privateKey, 'none']]) assert.deepEqual(await volta('google', c, ...r), { erro: 'invalido' })
    // Conta nova: primeiro diz que é nova, depois cria com o aceite
    const { codigo } = await volta('google', {}); assert.equal((await troca({ codigo, segredo: 'outro celular' })).status, 401)
    assert.deepEqual((await troca({ codigo })).json, { conta_nova: true, email: 'nova@exemplo.com', nome: 'Nova Pessoa' })
    const n = await troca({ codigo, aceite: true, altura: 181 }); assert.equal(n.status, 201); assert.equal(n.json.conta.conta.nome, 'Nova Pessoa'); assert.equal(n.json.conta.conta.sem_senha, true); assert.equal(n.json.conta.termos_pendentes, false)
    assert.equal((await troca({ codigo })).status, 401) // um código entra uma vez só
    assert.equal((await troca({ codigo: (await volta('google', { email: 'mudou@exemplo.com' })).codigo })).json.conta.conta.email, 'nova@exemplo.com') // vale quem é, não o e-mail
    // Já existia com senha: precisa da senha uma vez
    await conta(S, 'ana@exemplo.com'); const apple = { iss: 'https://appleid.apple.com', aud: 'app.chua.web', sub: 'a1', email: 'ana@exemplo.com' }, v = await volta('apple', apple)
    assert.equal((await troca({ codigo: v.codigo })).json.erro, 'pede_senha'); assert.equal((await troca({ codigo: v.codigo, senha: 'errada00' })).json.erro, 'senha_errada'); assert.equal((await troca({ codigo: v.codigo, senha: 'segredo1' })).status, 200)
    const t = (await troca({ codigo: (await volta('apple', apple)).codigo })).json.token
    // Sem senha: cria uma, ou exclui a conta digitando o e-mail
    const g = (await troca({ codigo: (await volta('google', {})).codigo })).json.token
    assert.equal((await S.chamar('POST', '/eu/excluir', { confirmar: 'ana@exemplo.com' }, g)).status, 403); assert.equal((await S.chamar('POST', '/eu/excluir', { confirmar: 'ana@exemplo.com' }, t)).status, 403)
    assert.equal((await S.chamar('POST', '/eu/senha', { nova: 'cesta-azul-9' }, g)).status, 200); assert.equal((await S.chamar('POST', '/eu/senha', { nova: 'cesta-azul-8' }, g)).status, 403)
    assert.equal((await S.chamar('POST', '/eu/excluir', { senha: 'cesta-azul-9' }, g)).status, 200); assert.equal((await S.db.query("SELECT chave FROM chua_identidades WHERE chave='google:77'")).rows.length, 0)
    assert.deepEqual((await (await servidorSem()).json), { google: false, apple: false, correio: false })
  } finally { S.fechar() }
  async function servidorSem() { const X = await servidor(); try { return await X.chamar('GET', '/entrar/opcoes') } finally { X.fechar() } }
})

test('autorizações: termos, responsável, celular, foto e time ficam guardadas, também depois de excluir a conta', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const a = (await conta(S, 'ana@exemplo.com', { aceite: true, menor: true, responsavel: 'Maria da Silva', aparelho: 'Moto G' })).token
    for (const p of [false, true, true, false]) await S.chamar('POST', '/eu/autorizacoes', { tipo: 'camera', permitiu: p }, a)
    assert.equal((await S.chamar('POST', '/eu/autorizacoes', { tipo: 'termos', permitiu: true }, a)).status, 400)
    const tec = await conta(S, 'tec@exemplo.com'); await S.compra('tec@exemplo.com', 'plano-time-10', 'assT'); await S.chamar('POST', '/time/convites', { email: 'ana@exemplo.com' }, tec.token)
    const eu = (await S.chamar('GET', '/eu', undefined, a)).json; await S.chamar('POST', `/convites/${eu.convites[0].id}/aceitar`, undefined, a); await S.chamar('DELETE', `/times/${(await S.chamar('GET', '/eu', undefined, a)).json.times[0].id}`, undefined, a)
    assert.equal((await S.chamar('POST', '/time/membros', { nome: 'Beto', menor: true, responsavel: '' }, tec.token)).json.erro, 'sem_responsavel')
    await S.chamar('POST', '/time/membros', { nome: 'Beto', menor: true, responsavel: 'João Pai', autorizado: true }, tec.token)
    const busca = async b => (await S.chamar('GET', `/lps/autorizacoes?busca=${encodeURIComponent(b)}`, undefined, m)).json.autorizacoes
    assert.deepEqual((await busca('ana@')).map(x => [x.tipo, x.permitiu]).reverse(), [['termos', true], ['responsavel', true], ['camera', true], ['camera', false], ['time', true], ['time', false]])
    assert.ok((await busca('joão pai'))[0].texto.includes('Beto')); assert.equal((await busca('joão pai'))[0].por, 'tec@exemplo.com')
    assert.equal((await S.chamar('GET', '/lps/autorizacoes', undefined, a)).status, 401); assert.equal((await S.chamar('GET', '/eu/dados', undefined, a)).json.autorizacoes.length, 6)
    await S.chamar('POST', '/eu/excluir', { senha: 'segredo1' }, a)
    const r = await busca('maria da silva'); assert.deepEqual(r.map(x => [x.email, x.conta_id, x.aparelho, x.apagada_em > 0]), [['ana@exemplo.com', null, 'Moto G', true], ['ana@exemplo.com', null, 'Moto G', true]])
    S.relogio.t += 4 * 365 * DIA; await S.app.limpar(); assert.equal((await S.db.query("SELECT id FROM chua_consentimentos WHERE email='ana@exemplo.com'")).rows.length, 6)
    S.relogio.t += 2 * 365 * DIA; await S.app.limpar(); assert.equal((await S.db.query("SELECT id FROM chua_consentimentos WHERE email='ana@exemplo.com'")).rows.length, 0)
  } finally { S.fechar() }
})

test('mensagens do master: páginas de 10 e apagar só do painel ou de todo mundo', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, a = (await conta(S, 'ana@exemplo.com')).token
    for (let i = 1; i <= 21; i++) await S.chamar('POST', '/lps/mensagens', { para: 'todos', titulo: `M${i}`, texto: 'x' }, m)
    const pag = async n => (await S.chamar('GET', `/lps/mensagens?pagina=${n}`, undefined, m)).json, app = async () => (await S.chamar('GET', '/mensagens', undefined, a)).json.mensagens.map(x => x.titulo)
    const p1 = await pag(1); assert.deepEqual([p1.total, p1.paginas, p1.mensagens.length, p1.mensagens[0].titulo], [21, 3, 10, 'M21']); const p3 = await pag(3); assert.deepEqual(p3.mensagens.map(x => x.titulo), ['M1']); assert.equal((await pag('abc')).pagina, 1)
    const ids = [p3.mensagens[0].id]; assert.equal((await S.chamar('POST', '/lps/mensagens/apagar', { ids, de: 'x' }, m)).status, 400)
    assert.equal((await S.chamar('POST', '/lps/mensagens/apagar', { ids, de: 'painel' }, m)).json.apagadas, 1)
    const d = await pag(3); assert.deepEqual([d.total, d.pagina, d.mensagens.length], [20, 2, 10]); assert.ok((await app()).includes('M1')); assert.equal((await S.chamar('GET', `/lps/mensagens/${ids[0]}`, undefined, m)).status, 404)
    await S.chamar('POST', '/lps/mensagens/apagar', { ids: [p1.mensagens[0].id], de: 'todos' }, m); assert.ok(!(await app()).includes('M21')); assert.equal((await app()).length, 20)
  } finally { S.fechar() }
})

test('registros do painel: três partes, com tipo, busca e 20 por página', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, ver = async p => (await S.chamar('GET', '/lps/registro?' + p, undefined, m)).json
    for (let i = 0; i < 21; i++) await conta(S, `r${i}@exemplo.com`, { aceite: true, ...(i === 3 ? { menor: true, responsavel: 'Célia Lima' } : {}) })
    const a = await ver('parte=autorizacoes&pagina=2'); assert.ok(a.total >= 22); assert.equal(a.pagina, 2); assert.equal((await ver('parte=autorizacoes')).linhas.length, 20)
    const menor = await ver('tipo=menor'); assert.equal(menor.total, 2); assert.ok(menor.linhas.every(x => x.responsavel === 'Célia Lima'))
    assert.equal((await ver('busca=' + encodeURIComponent('célia'))).total, 2); assert.equal((await ver('tipo=retirou')).total, 0)
    await S.chamar('POST', '/lps/mensagens', { para: 'todos', titulo: 'Oi', texto: 'a', midias: [] }, m)
    const p = await ver('parte=painel&tipo=mensagem'); assert.equal(p.total, 1); assert.equal((await ver('parte=greenn')).total, 0); assert.equal((await ver('parte=greenn&pagina=99')).pagina, 1)
    assert.equal((await S.chamar('GET', '/lps/registro')).status, 401)
  } finally { S.fechar() }
})

test('lojinha: link aceito, endereço interno, preço e leitura da página', async () => {
  for (const ip of ['127.0.0.1', '10.1.2.3', '172.20.0.1', '192.168.0.40', '169.254.169.254', '100.64.0.1', '0.0.0.0', '::1', 'fd00::1', 'fe80::1', '::ffff:127.0.0.1']) assert.ok(enderecoInterno(ip), ip)
  for (const ip of ['8.8.8.8', '172.32.0.1', '2800:3f0:4001::1']) assert.ok(!enderecoInterno(ip), ip)
  assert.ok(linkOk('https://www.loja.com.br/p/123?a=1'))
  for (const l of ['http://loja.com.br', 'https://127.0.0.1/x', 'https://[::1]/', 'https://user:x@loja.com', 'https://loja.com:8080/', 'javascript:alert(1)', 'https://localhost/', '']) assert.equal(linkOk(l), null, l)
  await assert.rejects(buscar('https://localhost.localdomain.invalid/', 1000))
  assert.equal(centavos('1.299,90'), 129990); assert.equal(centavos('1299.90'), 129990); assert.equal(centavos('R$ 49,9'), 4990); assert.equal(centavos(89.9), 8990); assert.equal(centavos('1.299'), 129900); assert.equal(centavos('abc'), null); assert.equal(centavos(0), null)
  assert.equal(semSite('Kit joelheira | Shopee Brasil', null, 'https://shopee.com.br/p/1'), 'Kit joelheira'); assert.equal(semSite('Bola - Tamanho 7', null, 'https://loja.com.br/x'), 'Bola - Tamanho 7')
  assert.equal(proximoLink('<script>var CONFIG={httpUrl:"https:\\/\\/shopee.com.br\\/product\\/1\\/2?a=1\\u0026b=2"}</script>', 'https://br.shp.ee/x'), 'https://shopee.com.br/product/1/2?a=1&b=2')
  assert.equal(proximoLink('<script>var CONFIG={httpUrl:"http://10.0.0.1/x"}</script>', 'https://br.shp.ee/x'), null)
  assert.equal(lerPagina('<html>"price_min":4990000000</html>', 'https://shopee.com.br/product/1/2').preco, 4990000)
  const ld = lerPagina(`<html><head><title>Loja X</title><meta property="og:image" content="/i/b.jpg"><script type="application/ld+json">{"@context":"https://schema.org","@graph":[{"@type":"Product","name":"Bola de basquete &amp; bomba","image":["https://cdn.loja.com/b.jpg"],"offers":{"@type":"Offer","price":"189.90","priceCurrency":"BRL"}}]}</script></head></html>`, 'https://loja.com/p')
  assert.deepEqual(semFotos(ld), { nome: 'Bola de basquete & bomba', imagem: 'https://cdn.loja.com/b.jpg', preco: 18990, descricao: null })
  const meta = lerPagina(`<meta content="Tênis de quadra" property="og:title"><meta property="og:image" content="//cdn.loja.com/t.webp"><meta property="product:price:amount" content="349,00">`, 'https://loja.com/p')
  assert.deepEqual(semFotos(meta), { nome: 'Tênis de quadra', imagem: 'https://cdn.loja.com/t.webp', preco: 34900, descricao: null })
  assert.equal(lerPagina('<meta property="og:image" content="http://cdn.loja.com/x.jpg">', 'https://loja.com').imagem, null) // sem https, a imagem não vem
})

test('lojinha: links de afiliado de cada loja', async () => {
  const vai = l => direto(new URL(l)).href
  assert.equal(acharLink('mercadolivre.com/sec/2AEzBfj'), 'https://mercadolivre.com/sec/2AEzBfj'); assert.equal(acharLink('Olha isso (https://s.shopee.com.br/4fxNtVmiLc).'), 'https://s.shopee.com.br/4fxNtVmiLc')
  for (const l of ['javascript:alert(1)', 'http://loja.com.br/x', 'só um texto', 'https://10.0.0.1/x', '']) assert.equal(acharLink(l), null, l)
  assert.deepEqual(dadosDoTexto('Dê uma olhada em Bola Wilson NBA 7 por R$ 169,99. Compre na Shopee agora! https://s.shopee.com.br/x'), { nome: 'Bola Wilson NBA 7', preco: 16999 })
  assert.deepEqual(dadosDoTexto('https://s.shopee.com.br/x'), { nome: null, preco: null })
  const sp = 'https://shopee.com.br/product/1930141978/58269985912'
  for (const l of ['https://shopee.com.br/opaanlp/1930141978/58269985912?__mobile__=1&gads=' + 'a'.repeat(900), 'https://shopee.com.br/universal-link/product/1930141978/58269985912?x=1', 'https://shopee.com.br/Bola-Tamanho-7-i.1930141978.58269985912?sp_atk=1', 'https://s.shopee.com.br/an_redir?origin_link=' + encodeURIComponent(sp) + '&affiliate_id=1']) assert.equal(vai(l), sp, l)
  assert.equal(vai('https://www.amazon.com.br/Bola-Wilson/dp/B091MJMKVK/ref=sr_1_1?tag=x-20'), 'https://www.amazon.com.br/dp/B091MJMKVK')
  assert.equal(vai('https://m.aliexpress.com/p/coin-index/index.html?productIds=1005012639987986&x=1'), 'https://pt.aliexpress.com/item/1005012639987986.html')
  assert.equal(vai('https://www.awin1.com/cread.php?awinmid=1&ued=https%3A%2F%2Fwww.kabum.com.br%2Fproduto%2F95804'), 'https://www.kabum.com.br/produto/95804')
  assert.equal(vai('https://click.linksynergy.com/deeplink?id=a&murl=https%3A%2F%2Floja.com.br%2Fbola'), 'https://loja.com.br/bola')
  assert.equal(vai('https://www.awin1.com/cread.php?ued=http%3A%2F%2F127.0.0.1%2F'), 'https://www.awin1.com/cread.php?ued=http%3A%2F%2F127.0.0.1%2F') // endereço interno escondido: não segue
  assert.equal(nomeDoLink('https://produto.mercadolivre.com.br/MLB-3357283262-bola-de-basquete-_JM'), 'Bola de basquete'); assert.equal(nomeDoLink('https://www.magazineluiza.com.br/bola-de-basquete-wilson/p/237155300/es/esbb/'), 'Bola de basquete wilson'); assert.equal(nomeDoLink('https://loja.com.br/x/123'), null)
  const ml = lerPagina('<meta property="og:title" content="Bola Penalty 7.8 - R$ 1.607,05"><meta property="og:image" content="https://http2.mlstatic.com/D_1-P.webp"><script type="application/ld+json">{"@type":"Product","name":"Outro","offers":{"price":5}}</script>', 'https://www.mercadolivre.com.br/social/fulano?ref=a')
  assert.deepEqual(semFotos(ml), { nome: 'Bola Penalty 7.8', imagem: 'https://http2.mlstatic.com/D_1-O.webp', preco: 160705, descricao: null })
  const am = lerPagina('<title>Bola Wilson DRV 7 | Amazon.com.br</title><img data-a-hires="https://m.media-amazon.com/i/b.jpg"><div id="feature-bullets"><ul><li><span class="a-list-item">Oficial NBA</span></li><li><span class="a-list-item">Boa aderência.</span></li></ul></div><div class="twister-plus-buying-options-price-data">{"a":[{"displayPrice":"R$ 169,99","priceAmount":169.99}]}</div>', 'https://www.amazon.com.br/dp/B091MJMKVK')
  assert.deepEqual(semFotos(am), { nome: 'Bola Wilson DRV 7', imagem: 'https://m.media-amazon.com/i/b.jpg', preco: 16999, descricao: 'Oficial NBA. Boa aderência' })
  assert.equal(lerPagina('<title>luan on Shopee Video</title><meta property="og:title" content="luan on Shopee Video"><meta property="og:description" content="Joelheira anti impacto.#joelho | 5 likes , watch">', 'https://sv.shopee.com.br/share-video/a').nome, 'Joelheira anti impacto')
  assert.deepEqual(lerPagina('<title>Shopee Brasil | Ofertas incríveis</title><meta property="og:image" content="https://x.com/logo.png">', 'https://shopee.com.br/'), { nome: null, imagem: null, preco: null, descricao: null })
  assert.ok(resumo('<p>' + 'palavra '.repeat(200)).length <= 400)
})

test('lojinha: categorias e produtos no painel, lista no app e clique contado', async () => {
  const png = pngDe(400, 400)
  const lidos = []; const ler = async l => { lidos.push(l); return { nome: 'Bola oficial', preco: 19990, imagem: { tipo: 'image/png', dados: png } } }
  const S = await servidor({}, { lerLink: ler })
  try {
    await conta(S, 'chefe@exemplo.com'); const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    assert.equal((await S.chamar('POST', '/lps/loja/categorias', { nome: 'Bolas' })).status, 401)
    const bolas = (await S.chamar('POST', '/lps/loja/categorias', { nome: 'Bolas' }, m)).json, tenis = (await S.chamar('POST', '/lps/loja/categorias', { nome: 'Tênis' }, m)).json
    assert.equal((await S.chamar('POST', '/lps/loja/categorias', { nome: 'bolas' }, m)).status, 409)
    const lido = await S.chamar('POST', '/lps/loja/ler', { link: 'https://loja.com.br/bola' }, m)
    assert.equal(lido.json.preco, 19990); assert.equal(lido.json.imagem.tipo, 'image/png')
    assert.equal((await S.chamar('POST', '/lps/loja/ler', { link: 'http://loja.com.br/bola' }, m)).status, 400)
    const p = (await S.chamar('POST', '/lps/loja/produtos', { categoria_id: bolas.id, nome: 'Bola oficial', link: 'https://loja.com.br/bola?afiliado=9', preco: '199,90', imagem: lido.json.imagem }, m))
    assert.equal(p.status, 201); assert.equal(p.json.preco, 19990)
    assert.equal((await S.chamar('POST', '/lps/loja/produtos', { categoria_id: bolas.id, nome: 'X', link: 'https://192.168.0.1/' }, m)).status, 400)
    assert.equal((await S.chamar('POST', '/lps/loja/produtos', { categoria_id: 999, nome: 'X', link: 'https://loja.com.br/x' }, m)).status, 400)
    assert.equal((await S.chamar('POST', '/lps/loja/produtos', { categoria_id: bolas.id, nome: 'X', link: 'https://loja.com.br/x', imagem: { tipo: 'image/png', dados: 'bm90IGltYWdl' } }, m)).status, 400)
    await S.chamar('POST', '/lps/loja/produtos', { categoria_id: tenis.id, nome: 'Tênis escondido', link: 'https://loja.com.br/t', ativo: false }, m)
    // App: só as categorias com produto ativo, sem link, sem cliques, sem o que é do painel.
    const app = (await S.chamar('GET', '/loja')).json
    assert.deepEqual(app.categorias.map(c => c.nome), ['Bolas']); assert.equal(app.produtos.length, 1)
    assert.equal(app.produtos[0].loja, 'loja.com.br'); assert.equal(app.produtos[0].link, undefined); assert.equal(app.produtos[0].auto, undefined)
    // Botões do que aparece no app: o escondido nem sai do servidor.
    const mudar = c => S.chamar('PATCH', `/lps/loja/produtos/${p.json.id}`, c, m), noApp = async () => (await S.chamar('GET', '/loja')).json.produtos[0]
    assert.equal((await noApp()).descricao, null); await mudar({ descricao: 'Couro sintético' }); assert.equal((await noApp()).descricao, 'Couro sintético')
    const semTudo = await mudar({ mostra_nome: false, mostra_preco: false, mostra_descricao: false }); assert.equal(semTudo.json.nome, 'Bola oficial'); assert.equal(semTudo.json.mostra_nome, false)
    const oculto = await noApp(); assert.equal(oculto.nome, ''); assert.equal(oculto.preco, null); assert.equal(oculto.descricao, null); assert.equal(oculto.mostra_nome, undefined)
    await mudar({ mostra_nome: true, mostra_preco: true, mostra_descricao: true }); assert.equal((await noApp()).preco, 19990)
    const img = await fetch(`${S.base}/loja/imagens/${p.json.id}`); assert.equal(img.status, 200); assert.equal(img.headers.get('content-type'), 'image/png')
    const ir = await fetch(`${S.base}/loja/ir/${p.json.id}`, { redirect: 'manual' }); assert.equal(ir.status, 302); assert.equal(ir.headers.get('location'), 'https://loja.com.br/bola?afiliado=9')
    await fetch(`${S.base}/loja/ir/${p.json.id}`, { redirect: 'manual' }) // mesmo lugar no mesmo minuto: não conta de novo
    let painel = (await S.chamar('GET', '/lps/loja', undefined, m)).json; assert.equal(painel.produtos.find(x => x.id === p.json.id).cliques, 1)
    assert.equal((await fetch(`${S.base}/loja/ir/9999`, { redirect: 'manual' })).status, 404)
    // Preço relido de tempos em tempos.
    lidos.length = 0; S.relogio.t += 7 * 3600_000; await S.app.relerLoja()
    assert.deepEqual(lidos, ['https://loja.com.br/bola?afiliado=9'])
    painel = (await S.chamar('GET', '/lps/loja', undefined, m)).json; const b = painel.produtos.find(x => x.id === p.json.id)
    assert.equal(b.preco_em, S.relogio.t); assert.equal(b.leitura, 'ok')
    assert.equal((await S.chamar('PATCH', `/lps/loja/produtos/${p.json.id}`, { preco: '179,90', auto: false }, m)).json.preco, 17990)
    assert.equal((await S.chamar('DELETE', `/lps/loja/categorias/${bolas.id}`, undefined, m)).status, 409)
    assert.equal((await S.chamar('DELETE', `/lps/loja/produtos/${p.json.id}`, undefined, m)).status, 200)
    assert.equal((await S.chamar('DELETE', `/lps/loja/categorias/${bolas.id}`, undefined, m)).status, 200)
  } finally { S.fechar() }
})

test('e-mail temporário: lista, domínio-pai, nome típico; e-mail comum passa', async () => {
  const { descartavel } = await import('../src/descartaveis.js')
  for (const e of ['a@mailinator.com', 'b@YOPMAIL.com', 'c@x.guerrillamail.com', 'd@10minutemail.net', 'e@meu-tempmail-novo.io', 'f@sharklasers.com']) assert.equal(descartavel(e), true, e)
  for (const e of ['ana@gmail.com', 'b@hotmail.com', 'c@uol.com.br', 'x@privaterelay.appleid.com', 'tecnico@clube.com.br', 'semarroba']) assert.equal(descartavel(e), false, e)
  assert.equal(descartavel('z@novo.com', new Set(['novo.com'])), true)
})

test('e-mail temporário de domínio novo: o MX entrega num serviço temporário', async () => {
  const mx = { 'caixa-nova.xyz': [{ exchange: 'in.mail.tm' }], 'outra.top': [{ exchange: 'mx2.yopmail.com.' }], 'empresa.com.br': [{ exchange: 'aspmx.l.google.com' }] }
  const S = await servidor({}, { mx: async d => { if (d === 'lento.net') return new Promise(() => {}); if (!mx[d]) throw new Error('sem MX'); return mx[d] } })
  try {
    const r = await S.chamar('POST', '/contas', { email: 'a@caixa-nova.xyz', senha: 'segredo1', nome: 'A' })
    assert.equal(r.status, 403); assert.equal(r.json.erro, 'email_temporario')
    const X = await servidor({}, { mx: async d => mx[d] ?? [] })
    try {
      // Provedor de verdade e domínio sem MX passam; o temporário vem por último, porque bloqueia o IP.
      assert.equal((await X.chamar('POST', '/contas', { email: 'c@empresa.com.br', senha: 'segredo1', nome: 'C' })).status, 201)
      assert.equal((await X.chamar('POST', '/contas', { email: 'd@sem-mx.org', senha: 'segredo1', nome: 'D' })).status, 201)
      assert.equal((await X.chamar('POST', '/contas', { email: 'b@outra.top', senha: 'segredo1', nome: 'B' })).json.erro, 'email_temporario')
    } finally { X.fechar() }
  } finally { S.fechar() }
})

test('e-mail temporário: 24 horas sem criar conta naquele IP, sem afetar quem já tem conta; domínio a mais no painel', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const tec = await conta(S, 'tec@exemplo.com')
    // O técnico cadastrando atleta com e-mail temporário: recusa, sem bloquear quem já tem conta.
    const at = await S.chamar('POST', '/time/membros', { nome: 'Leo', email: 'leo@yopmail.com', senha: 'segredo1' }, tec.token)
    assert.ok([400, 403].includes(at.status)); if (at.status === 400) assert.equal(at.json.erro, 'email_temporario')
    assert.equal((await S.chamar('GET', '/planos')).status, 200)
    const r = await S.chamar('POST', '/contas', { email: 'rob@mailinator.com', senha: 'segredo1', nome: 'Rob' })
    assert.equal(r.status, 403); assert.equal(r.json.erro, 'email_temporario')
    const nova = (ip, email = 'boa@exemplo.com') => S.chamar('POST', '/contas', { email, senha: 'segredo1', nome: 'Boa' }, undefined, ip)
    const p = await nova(); assert.equal(p.status, 403); assert.equal(p.json.erro, 'ip_bloqueado')
    // Quem já tem conta, no mesmo IP, entra e usa normalmente. Outra rede cria conta.
    assert.equal((await S.chamar('GET', '/planos')).status, 200)
    const t2 = await S.chamar('POST', '/entrar', { email: 'tec@exemplo.com', senha: 'segredo1' }); assert.equal(t2.status, 200)
    assert.equal((await S.chamar('GET', '/eu', undefined, t2.json.token)).status, 200); assert.equal((await nova('200.1.1.1', 'outra@exemplo.com')).status, 201)
    // O painel continua aberto e mostra o bloqueio com e-mail e IP.
    const l = (await S.chamar('GET', '/lps/bloqueios', undefined, m)).json
    assert.equal(l.ips.length, 1); assert.equal(l.ips[0].email, 'rob@mailinator.com'); assert.ok(l.ips[0].ip); assert.equal(l.ips[0].liberado_em, null); assert.equal(l.ips[0].ativo, true)
    assert.equal((await S.chamar('POST', `/lps/bloqueios/${l.ips[0].id}/liberar`, {}, m)).status, 200)
    assert.equal((await nova()).status, 201)
    assert.equal((await S.chamar('POST', `/lps/bloqueios/${l.ips[0].id}/liberar`, {}, m)).status, 404)
    const l2 = (await S.chamar('GET', '/lps/bloqueios', undefined, m)).json; assert.ok(l2.ips[0].liberado_em); assert.equal(l2.ips[0].liberado_por, 'chefe@exemplo.com')
    // Domínio a mais: e-mail comum não pode; depois de bloquear, quem usa é recusado.
    assert.equal((await S.chamar('POST', '/lps/bloqueios/dominios', { dominio: 'gmail.com' }, m)).status, 400)
    assert.equal((await S.chamar('POST', '/lps/bloqueios/dominios', { dominio: 'https://Caixa-Nova.net/' }, m)).status, 201)
    assert.deepEqual((await S.chamar('GET', '/lps/bloqueios', undefined, m)).json.dominios.map(d => d.dominio), ['caixa-nova.net'])
    assert.equal((await S.chamar('POST', '/contas', { email: 'x@caixa-nova.net', senha: 'segredo1', nome: 'X' })).status, 403)
    assert.equal((await S.chamar('GET', '/lps/bloqueios', undefined, m)).json.ips.filter(b => b.ativo).length, 1)
    // Sem ninguém liberar, o prazo acaba em 24 horas.
    S.relogio.t += 23 * 3600_000; assert.equal((await nova(undefined, 'depois@exemplo.com')).status, 403)
    S.relogio.t += 2 * 3600_000; assert.equal((await nova(undefined, 'depois@exemplo.com')).status, 201)
    const m3 = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    assert.ok((await S.chamar('GET', '/lps/bloqueios', undefined, m3)).json.ips.every(b => !b.ativo))
    assert.equal((await S.chamar('GET', '/lps/bloqueios')).status, 401)
  } finally { S.fechar() }
})

test('lojinha: todas as fotos da página, preço em JSON de qualquer loja e código do Mercado Livre', async () => {
  const { codigoMl } = await import('../src/loja.js')
  const html = `<html><head><meta property="og:title" content="Bola de basquete oficial | Loja X"><meta property="og:image" content="https://cdn.x.com/1.jpg"><meta property="og:image" content="https://cdn.x.com/2.jpg">
    <script type="application/ld+json">{"@type":"Product","name":"Bola de basquete oficial","image":["https://cdn.x.com/1.jpg","https://cdn.x.com/3.jpg"]}</script>
    <script>window.__DATA__={"produto":{"offers":{"priceCurrency":"BRL","price":"249.90"}}}</script></head></html>`
  const d = lerPagina(html, 'https://loja.x.com/bola')
  assert.equal(d.nome, 'Bola de basquete oficial'); assert.equal(d.preco, 24990)
  assert.deepEqual(d.imagens, ['https://cdn.x.com/1.jpg', 'https://cdn.x.com/3.jpg', 'https://cdn.x.com/2.jpg'])
  assert.deepEqual(codigoMl('https://produto.mercadolivre.com.br/MLB-3456789012-bola-de-basquete-_JM'), { tipo: 'items', id: 'MLB3456789012' })
  assert.deepEqual(codigoMl('https://www.mercadolivre.com.br/bola-spalding/p/MLB19212345'), { tipo: 'products', id: 'MLB19212345' })
  assert.equal(codigoMl('https://www.amazon.com.br/dp/B000000000'), null)
})

test('vozes: cada família vai para o seu serviço e só aparece a que está ligada', async () => {
  const http = await import('node:http'); const pedidos = []
  const sobe = nome => new Promise(ok => { const h = http.createServer(async (req, res) => { let t = ''; for await (const d of req) t += d; pedidos.push([nome, JSON.parse(t).voice]); res.end(Buffer.alloc(300, 1)) }).listen(0, '127.0.0.1', () => ok(h)) })
  const a = await sobe('gerador'), b = await sobe('kokoro'); const S = await servidor()
  try {
    assert.equal((await S.chamar('GET', '/vozes')).json.ativo, false)
    process.env.VOZES_URL = `http://127.0.0.1:${a.address().port}`
    assert.deepEqual((await S.chamar('GET', '/vozes')).json.vozes.map(v => v.nome), ['Técnico', 'Narrador', 'Alegre'])
    const c = (await conta(S, 'voz2@teste.dev')).token
    assert.equal((await S.chamar('POST', '/voz', { voz: 'narrador', texto: 'Oi' }, c)).status, 200)
    assert.equal((await S.chamar('POST', '/voz', { voz: 'pf_dora', texto: 'Oi' }, c)).status, 503)
    process.env.VOZ_URL = `http://127.0.0.1:${b.address().port}`
    assert.equal((await S.chamar('GET', '/vozes')).json.vozes.length, 6)
    assert.equal((await S.chamar('POST', '/voz', { voz: 'pf_dora', texto: 'Oi' }, c)).status, 200)
    assert.deepEqual(pedidos, [['gerador', 'narrador'], ['kokoro', 'pf_dora']])
  } finally { delete process.env.VOZES_URL; delete process.env.VOZ_URL; a.close(); b.close(); await S.fechar() }
})

test('vozes: lista pública, frase gerada uma vez só, voz e texto conferidos, limite por dia', async () => {
  let chamadas = 0
  const S = await servidor({}, { falar: async (voz, texto) => { chamadas++; await new Promise(r => setTimeout(r, 20)); return Buffer.from(`mp3:${voz}:${texto}`) } })
  try {
    const l = await S.chamar('GET', '/vozes'); assert.equal(l.json.ativo, true); assert.ok(l.json.vozes.length >= 3)
    const voz = l.json.vozes[0].id
    assert.equal((await S.chamar('POST', '/voz', { voz, texto: 'Oi' })).status, 401)
    const c = (await S.chamar('POST', '/contas', { email: 'voz@exemplo.com', senha: 'segredo1', nome: 'Voz' })).json.token
    const [a, b] = await Promise.all([S.chamar('POST', '/voz', { voz, texto: 'Vez de  Ana' }, c), S.chamar('POST', '/voz', { voz, texto: 'Vez de Ana' }, c)])
    assert.equal(a.status, 200); assert.equal(b.status, 200); assert.equal(chamadas, 1); assert.equal(a.tipo, 'audio/mpeg'); assert.equal(a.json.texto, `mp3:${voz}:Vez de Ana`)
    assert.equal((await S.chamar('POST', '/voz', { voz, texto: 'Vez de Ana' }, c)).status, 200); assert.equal(chamadas, 1)
    assert.equal((await S.chamar('POST', '/voz', { voz: 'qualquer', texto: 'Oi' }, c)).status, 400)
    assert.equal((await S.chamar('POST', '/voz', { voz, texto: '' }, c)).status, 400)
    for (let i = 0; i < 11; i++) await S.chamar('POST', '/voz', { voz, texto: `${i} ${'a'.repeat(3990)}` }, c)
    assert.equal((await S.chamar('POST', '/voz', { voz, texto: 'frase nova ' + 'b'.repeat(200) }, c)).status, 429)
    assert.equal((await S.chamar('POST', '/voz', { voz, texto: 'Vez de Ana' }, c)).status, 200) // a guardada continua saindo
  } finally { await S.fechar() }
})

test('lojinha: link de vídeo da Shopee traz legenda sem hashtags e capa, com aviso; fotos do navegador só https', async () => {
  const { lerVideoShopee } = await import('../src/loja.js')
  const dados = { props: { pageProps: { mediaInfo: { video: { caption: 'Joelheira anti impacto.#impacto #joelho #esporte', watermarkCoverUrl: 'https://mms.img.susercontent.com/capa' } } } } }
  const d = lerVideoShopee(`<html><script id="__NEXT_DATA__" type="application/json">${JSON.stringify(dados)}</script></html>`)
  assert.equal(d.nome, 'Joelheira anti impacto'); assert.equal(d.imagem, 'https://mms.img.susercontent.com/capa'); assert.equal(d.preco, null); assert.match(d.aviso, /vídeo da Shopee/)
  assert.equal(lerVideoShopee('<html></html>').nome, null)
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    assert.equal((await S.chamar('POST', '/lps/loja/fotos', { urls: ['http://127.0.0.1/x.png', 'file:///etc/passwd', 'javascript:alert(1)'] }, m)).json.imagens.length, 0)
    assert.equal((await S.chamar('POST', '/lps/loja/fotos', { urls: [] })).status, 401)
  } finally { S.fechar() }
})

test('lojinha: foto que vem no link da Shopee', async () => {
  const { fotoDoLink } = await import('../src/loja.js')
  assert.equal(fotoDoLink('https://shopee.com.br/Lum-i.4998.2129?image_ids=br-11134207-820ln-msjuqi1s07447a'), 'https://down-br.img.susercontent.com/file/br-11134207-820ln-msjuqi1s07447a')
  assert.equal(fotoDoLink('https://shopee.com.br/Lum-i.4998.2129'), null)
  assert.equal(fotoDoLink('https://loja.x.com/p?image_ids=br-11134207-820ln-msjuqi1s07447a'), null)
  assert.equal(fotoDoLink('https://shopee.com.br/x?image_ids=../../etc'), null)
})

test('limitador: chave comprida e muitas chaves não enchem a memória; IPv6 conta por rede', async () => {
  let t = 0; const l = limitador(() => t, 100), longa = 'x'.repeat(50_000)
  assert.equal(l(longa, 1, 1000), true); assert.equal(l(longa, 1, 1000), false); l.zerar(longa); assert.equal(l(longa, 1, 1000), true)
  for (let i = 0; i < 1000; i++) l(`k${i}`, 1, 1000)
  assert.ok(l.total() <= 100); assert.equal(l('k999', 1, 1000), false); t = 1000; assert.equal(l('k999', 1, 1000), true)
  assert.equal(rede('200.1.2.3'), '200.1.2.3'); assert.equal(rede('2001:0db8:0:1::5'), rede('2001:db8:0:1:ffff:1:2:3')); assert.notEqual(rede('2001:db8:0:1::5'), rede('2001:db8:0:2::5'))
  const S = await servidor()
  try { const r = await S.chamar('POST', '/entrar', { email: `${'a'.repeat(50_000)}@x.com`, senha: 'segredo1' }); assert.equal(r.status, 401)
    assert.equal((await S.db.query('SELECT id FROM chua_acessos')).rows.length, 0) } finally { S.fechar() }
})

test('senha errada de vários lugares não tranca a dona da conta', async () => {
  const S = await servidor()
  try {
    const entrar = (ip, senha = 'segredo1', email = 'ana@x.com') => S.chamar('POST', '/entrar', { email, senha }, undefined, ip).then(r => r.status)
    assert.equal((await S.chamar('POST', '/contas', { email: 'ana@x.com', senha: 'segredo1', nome: 'Ana' }, undefined, '200.0.0.1')).status, 201)
    for (let i = 0; i < 48; i++) assert.equal(await entrar(`10.0.${i % 8}.1`, 'errada00'), 401)
    assert.equal(await entrar('200.0.0.1'), 200) // de onde ela já entrou
    assert.equal(await entrar('200.9.9.9'), 200) // de uma rede nova
    // Quem ataca de rede desconhecida tem 3 tentativas por hora, mesmo passando os 15 minutos do outro limite.
    for (const s of [401, 401, 401, 429]) assert.equal(await entrar('10.9.9.9', 'errada00'), s)
    // Da rede conhecida também não dá para tentar sem fim.
    for (let i = 0; i < 8; i++) assert.equal(await entrar('200.0.0.1', 'errada00'), 401)
    assert.equal(await entrar('200.0.0.1', 'errada00'), 429)
    // E-mail sem conta responde igual, para não contar quem tem conta.
    for (let i = 0; i < 48; i++) assert.equal(await entrar(`10.1.${i % 8}.1`, 'errada00', 'ninguem@x.com'), 401)
    for (const s of [401, 401, 401, 429]) assert.equal(await entrar('10.8.8.8', 'errada00', 'ninguem@x.com'), s)
  } finally { S.fechar() }
})

test('histórico em partes: vem tudo, sem repetir, para o atleta e para o técnico; teto de espaço', async () => {
  const S = await servidor(), antes = { ...LIMITES }
  try {
    LIMITES.pagina = 10; LIMITES.paginaBytes = 20_000
    // O mesmo que o app faz: pede de novo a partir do maior recebido_em.
    const baixar = async (caminho, token, desde = 0) => { const ids = [], partes = []; for (;;) { const l = (await S.chamar('GET', `${caminho}?desde=${desde}`, undefined, token)).json; if (!l.length) return { ids, partes, desde }
      ids.push(...l.map(t => t.id)); partes.push(l.length); desde = Math.max(...l.map(t => t.recebido_em)) } }
    const treinos = (n, p, extra = {}) => Array.from({ length: n }, (_, i) => ({ id: `${p}${String(i).padStart(3, '0')}`, exercicio: 'livre', inicio: S.relogio.t - i * 60_000, ...extra }))
    const tec = await conta(S, 'tec@x.com'); await S.compra('tec@x.com', 'plano-time-10', 'c1')
    const mia = await conta(S, 'mia@x.com'); await S.compra('mia@x.com', 'plano-pro-m', 'c2')
    // O relógio do teste fica parado: os 35 chegam "na mesma hora" e mesmo assim nenhum se perde.
    assert.equal((await S.chamar('POST', '/treinos', treinos(35, 'm'), mia.token)).json.salvos.length, 35)
    const a = await baixar('/treinos', mia.token); assert.deepEqual(a.partes, [10, 10, 10, 5]); assert.equal(new Set(a.ids).size, 35); assert.equal(a.ids.length, 35)
    // Treinos pesados: a parte é cortada pelo tamanho.
    const pesado = { arremessos: [{ arc: 'x'.repeat(8000) }] }; await S.chamar('POST', '/treinos', treinos(5, 'p', pesado), mia.token)
    const b = await baixar('/treinos', mia.token, a.desde); assert.deepEqual(b.partes, [2, 2, 1])
    // Treinos antigos com a mesma hora gravada não são separados.
    await S.db.query("UPDATE chua_treinos SET recebido_em=5 WHERE id LIKE 'm%'"); const c = await baixar('/treinos', mia.token); assert.equal(new Set(c.ids).size, 40)
    // O técnico já está adiante quando a Mia aceita: recebe o histórico inteiro dela, em partes.
    const rui = (await S.chamar('POST', '/time/membros', { nome: 'Rui' }, tec.token)).json.id
    await S.chamar('POST', '/treinos', treinos(3, 'r', { membro_id: rui }), tec.token); const d = await baixar('/time/treinos', tec.token); assert.equal(d.ids.length, 3)
    await S.chamar('POST', '/time/convites', { email: 'mia@x.com' }, tec.token); const k = (await S.chamar('GET', '/eu', undefined, mia.token)).json.convites[0].id
    await S.chamar('POST', `/convites/${k}/aceitar`, {}, mia.token)
    const e = await baixar('/time/treinos', tec.token, d.desde); assert.equal(new Set(e.ids).size, 40); assert.equal(e.ids.length, 40); assert.ok(e.ids.every(i => /^[mp]/.test(i)))
    await S.chamar('POST', '/treinos', treinos(1, 'z'), mia.token); assert.deepEqual((await baixar('/time/treinos', tec.token, e.desde)).ids, ['z000'])
    assert.equal((await S.chamar('GET', '/treinos?desde=abc', undefined, mia.token)).status, 200)
    // A cópia dos dados continua completa, com JSON válido, também sem nenhum treino.
    const dados = (await S.chamar('GET', '/eu/dados', undefined, mia.token)).json; assert.equal(dados.treinos.length, 41); assert.equal(dados.conta.email, 'mia@x.com'); assert.ok(Array.isArray(dados.acessos))
    assert.deepEqual((await S.chamar('GET', '/eu/dados', undefined, (await conta(S, 'novo@x.com')).token)).json.treinos, [])
    // Espaço: o que passa do teto é recusado; sem desenho dos arremessos ainda entra.
    LIMITES.espacoTreinos = 50_000; const r = (await S.chamar('POST', '/treinos', treinos(3, 'w', pesado), mia.token)).json; assert.equal(r.salvos.length, 1); assert.deepEqual(r.recusados.map(x => x.erro), ['historico_cheio', 'historico_cheio'])
    assert.equal((await S.chamar('POST', '/treinos', treinos(1, 'v'), mia.token)).json.salvos.length, 1)
  } finally { Object.assign(LIMITES, antes); S.fechar() }
})

test('correções do teste com usuários simulados', async () => {
  const S = await servidor()
  try {
    const mestre = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const eu = async t => (await S.chamar('GET', '/eu', undefined, t)).json
    const tec = (await conta(S, 'tec@exemplo.com')).token, id = (await eu(tec)).conta.id
    // Dois planos de time: vale o de mais vagas, seja VIP ou pago.
    const T = 'pago', vence = S.relogio.t + 30 * DIA
    assert.equal(vigente([{ plano: 'vip_time', vagas: 1, vence_em: vence }, { plano: 'time_mensal', vagas: 50, vence_em: vence, id: T }], S.relogio.t).id, T)
    await S.chamar('PUT', `/master/contas/${id}/plano`, { plano: 'vip_time', vagas: 5, unidade: 'dia', quantidade: 10 }, mestre)
    // Atleta com e-mail e sem nome: recusa sem criar a conta.
    const semNome = { nome: ' ', email: 'gil@exemplo.com', senha: 'segredo1' }; assert.equal((await S.chamar('POST', '/time/membros', semNome, tec)).status, 400)
    const gil = (await S.chamar('POST', '/time/membros', { ...semNome, nome: 'Gil\0' }, tec)); assert.equal(gil.status, 201); assert.equal(gil.json.time.membros[0].nome, 'Gil')
    // Código que não é número, enorme ou malformado: nunca é erro do servidor.
    for (const x of ['abc', '1.5', '99999999999999', '%E0%A4%A']) for (const [m, c] of [['PATCH', '/time/membros/'], ['DELETE', '/times/'], ['PATCH', '/time/planos/']]) { const r = await S.chamar(m, c + x, {}, tec); assert.ok([400, 404].includes(r.status), `${m} ${c}${x} ${r.status}`) }
    assert.equal((await S.chamar('GET', '/master/contas/abc', undefined, mestre)).status, 404)
    // Uniforme certo com nome vazio: não grava pela metade. Nome vazio não apaga o do atleta.
    assert.equal((await S.chamar('PATCH', '/time', { uniforme: '112233,445566,778899', nome: '' }, tec)).status, 400); assert.equal((await eu(tec)).time.uniforme, null)
    await S.chamar('PATCH', `/time/membros/${gil.json.id}`, { nome: '  ' }, tec); assert.equal((await eu(tec)).time.membros[0].nome, 'Gil')
    // Mudar só o título ou a frequência do treino vale, e mantém exercícios e atletas.
    const p = (await S.chamar('POST', '/time/planos', { titulo: 'Base', exercicios: ['livre'], membros: [gil.json.id], vezes: 0, dias: 0 }, tec)).json.id
    const q = (await S.chamar('PATCH', `/time/planos/${p}`, { titulo: 'Base 2' }, tec)).json.time.planos[0]; assert.deepEqual([q.titulo, q.exercicios, q.membros], ['Base 2', ['livre'], [gil.json.id]])
    // Atleta inativo não vê o treino; reativado, volta a ver.
    const g = (await S.chamar('POST', '/entrar', { email: 'gil@exemplo.com', senha: 'segredo1' })).json.token; assert.equal((await eu(g)).treinos_do_tecnico.length, 1)
    await S.chamar('PATCH', `/time/membros/${gil.json.id}`, { ativo: false }, tec); assert.equal((await eu(g)).treinos_do_tecnico.length, 0)
    await S.chamar('PATCH', `/time/membros/${gil.json.id}`, { ativo: true }, tec); assert.equal((await eu(g)).treinos_do_tecnico.length, 1)
    // Convite: só aceitar ou recusar.
    const lia = (await conta(S, 'lia@exemplo.com')).token; await S.chamar('POST', '/time/convites', { email: 'lia@exemplo.com' }, tec); const cv = (await eu(lia)).convites[0].id
    assert.equal((await S.chamar('POST', `/convites/${cv}/talvez`, {}, lia)).status, 400); assert.equal((await eu(lia)).convites.length, 1)
    // Treinos de atleta sem conta saem com a conta do técnico, mesmo de quem já tinha deixado o time.
    const rui = (await S.chamar('POST', '/time/membros', { nome: 'Rui' }, tec)).json.id; await S.chamar('POST', '/treinos', [{ id: 'rui-1', exercicio: 'livre', inicio: S.relogio.t, membro_id: rui, cestas: 1, total: 2 }], tec)
    await S.chamar('DELETE', `/time/membros/${rui}`, undefined, tec); assert.equal((await S.db.query("SELECT id FROM chua_treinos WHERE id='rui-1'")).rows.length, 1)
    await S.chamar('POST', '/eu/excluir', { senha: 'segredo1' }, tec); assert.equal((await S.db.query("SELECT id FROM chua_treinos WHERE id='rui-1'")).rows.length, 0)
    // VIP dado pelo master acaba com a conta: quem cadastrar o mesmo e-mail depois começa no grátis.
    assert.equal((await eu((await conta(S, 'tec@exemplo.com')).token)).plano.tipo, 'FREE')
  } finally { S.fechar() }
})

// ---------- e-mail
const caixa = () => { const cartas = []; return { cartas, correio: { enviar: async c => { cartas.push(c) } }, codigo: async (para, n = 1) => { for (let i = 0; i < 100; i++) { const l = cartas.filter(c => c.para === para && /\d{6}/.test(c.texto)); if (l.length >= n) return l.at(-1).texto.match(/\d{6}/)[0]; await new Promise(r => setTimeout(r, 5)) } } } }
const outro = c => c === '000000' ? '111111' : '000000'

test('compra só é liberada depois de confirmar o e-mail', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio })
  try {
    // Alguém cria a conta com o e-mail de outra pessoa; a dona do e-mail compra.
    const intruso = await conta(S, 'dona@exemplo.com')
    assert.equal(intruso.conta.conta.confirmar_email, true); assert.equal(intruso.conta.conta.compra_esperando, false)
    await S.compra('dona@exemplo.com', 'plano-pro-m', 'c1')
    let eu = (await S.chamar('GET', '/eu', undefined, intruso.token)).json
    assert.equal(eu.plano.tipo, 'FREE'); assert.equal(eu.conta.compra_esperando, true); assert.equal(eu.pagamentos.length, 0)
    // A dona usa "Esqueci a senha": fica com a conta e o plano, e o intruso cai.
    const { pedido } = (await S.chamar('POST', '/senha/esqueci', { email: 'Dona@exemplo.com' })).json
    const codigo = await C.codigo('dona@exemplo.com')
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido, codigo, nova: 'curta' })).json.erro, 'senha_curta')
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido, codigo: outro(codigo), nova: 'nova-senha-9' })).json.erro, 'codigo_errado')
    const r = await S.chamar('POST', '/senha/nova', { pedido, codigo, nova: 'nova-senha-9' })
    assert.equal(r.status, 200); assert.equal(r.json.conta.plano.tipo, 'PRO'); assert.equal(r.json.conta.conta.confirmar_email, false); assert.equal(r.json.conta.pagamentos.length, 1)
    assert.equal((await S.chamar('GET', '/eu', undefined, intruso.token)).status, 401)
    assert.equal((await S.chamar('POST', '/entrar', { email: 'dona@exemplo.com', senha: 'segredo1' })).status, 401)
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido, codigo, nova: 'outra-senha-9' })).json.erro, 'codigo_errado') // código usado não serve de novo
    // Renovação continua ligada, e compra nova de conta confirmada entra na hora.
    await S.compra('dona@exemplo.com', 'plano-time-2', 'c2')
    assert.equal((await S.chamar('GET', '/eu', undefined, r.json.token)).json.plano.tipo, 'TEAM')
  } finally { S.fechar() }
})

test('confirmar o e-mail da conta e corrigir o endereço', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio })
  try {
    await S.compra('certo@exemplo.com', 'plano-pro-m', 'c1')
    const a = await conta(S, 'errado@exemplo.com'), b = await conta(S, 'bia@exemplo.com')
    assert.equal((await S.chamar('POST', '/eu/email', { email: 'certo@exemplo.com', senha: 'errada00' }, a.token)).status, 403)
    assert.equal((await S.chamar('POST', '/eu/email', { email: 'bia@exemplo.com', senha: 'segredo1' }, a.token)).status, 409)
    assert.equal((await S.chamar('POST', '/eu/email', { email: 'chefe@exemplo.com', senha: 'segredo1' }, a.token)).status, 409)
    const velho = (await S.chamar('POST', '/eu/email/codigo', {}, a.token)).json.pedido, cv = await C.codigo('errado@exemplo.com')
    assert.equal((await S.chamar('POST', '/eu/email', { email: 'certo@exemplo.com', senha: 'segredo1' }, a.token)).json.conta.compra_esperando, true)
    assert.equal((await S.chamar('POST', '/eu/email/confirmar', { pedido: velho, codigo: cv }, a.token)).status, 400) // código do endereço antigo
    const { pedido } = (await S.chamar('POST', '/eu/email/codigo', {}, a.token)).json, codigo = await C.codigo('certo@exemplo.com')
    assert.equal((await S.chamar('POST', '/eu/email/confirmar', { pedido, codigo }, b.token)).status, 400) // de outra conta
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido, codigo, nova: 'nova-senha-9' })).status, 400) // código de confirmar não troca senha
    const r = await S.chamar('POST', '/eu/email/confirmar', { pedido, codigo: ` ${codigo.slice(0, 3)} ${codigo.slice(3)}` }, a.token)
    assert.equal(r.status, 200); assert.equal(r.json.plano.tipo, 'PRO'); assert.equal(r.json.conta.confirmar_email, false)
    assert.equal((await S.chamar('POST', '/eu/email/codigo', {}, a.token)).json.confirmado, true)
    assert.equal((await S.chamar('POST', '/eu/email', { email: 'x@exemplo.com', senha: 'segredo1' }, a.token)).json.erro, 'ja_confirmado')
    // O master corrige o e-mail: precisa confirmar de novo.
    const m = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    await S.chamar('PATCH', `/lps/contas/${r.json.conta.id}`, { email: 'novo@exemplo.com' }, m)
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).json.conta.confirmar_email, true)
  } finally { S.fechar() }
})

test('esqueci a senha: erros, prazo, limites e master', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio })
  try {
    await conta(S, 'ana@exemplo.com')
    const pedir = async (email, ip) => S.chamar('POST', '/senha/esqueci', { email }, null, ip)
    // Com conta, sem conta e master: a mesma resposta.
    for (const e of ['ana@exemplo.com', 'ninguem@exemplo.com', 'chefe@exemplo.com']) { const r = await pedir(e); assert.equal(r.status, 200); assert.deepEqual(Object.keys(r.json), ['pedido']) }
    const c0 = await C.codigo('ana@exemplo.com'); assert.deepEqual(C.cartas.filter(c => /\d{6}/.test(c.texto)).map(c => c.para), ['ana@exemplo.com'])
    // 5 erros acabam com o código; e o pedido de outra pessoa não serve.
    const p1 = (await pedir('ana@exemplo.com')).json.pedido, c1 = await C.codigo('ana@exemplo.com', 2)
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido: 'x'.repeat(43), codigo: c1, nova: 'nova-senha-9' })).status, 400)
    for (let i = 0; i < 5; i++) assert.equal((await S.chamar('POST', '/senha/nova', { pedido: p1, codigo: outro(c1), nova: 'nova-senha-9' })).status, 400)
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido: p1, codigo: c1, nova: 'nova-senha-9' })).status, 400)
    // Vence em 15 minutos.
    const p2 = (await pedir('ana@exemplo.com')).json.pedido, c2 = await C.codigo('ana@exemplo.com', 3); S.relogio.t += 15 * 60_000 + 1
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido: p2, codigo: c2, nova: 'nova-senha-9' })).status, 400)
    // No máximo 6 por hora para o mesmo e-mail, de qualquer rede.
    for (let i = 0; i < 3; i++) await pedir('ana@exemplo.com'); assert.equal((await pedir('ana@exemplo.com', '203.0.113.9')).status, 429)
    // Dois pedidos iguais ao mesmo tempo: só um usa o código.
    S.relogio.t += 3600_000
    const n = C.cartas.filter(c => /\d{6}/.test(c.texto)).length, p3 = (await pedir('ana@exemplo.com')).json.pedido, c3 = await C.codigo('ana@exemplo.com', n + 1)
    const dois = await Promise.all([1, 2].map(i => S.chamar('POST', '/senha/nova', { pedido: p3, codigo: c3, nova: `nova-senha-${i}` })))
    assert.deepEqual(dois.map(r => r.status).sort(), [200, 400]); assert.ok(c0)
    assert.equal((await S.db.query('SELECT * FROM chua_codigos')).rows.length, 0)
    // Pedidos de fora não trancam o dono: da rede onde ele já entrou, o código ainda sai. E confirmar o e-mail tem conta própria.
    await S.chamar('POST', '/contas', { email: 'bia@exemplo.com', senha: 'segredo1' }, null, '198.51.100.7')
    for (let i = 0; i < 6; i++) assert.equal((await pedir('bia@exemplo.com', `203.0.${i + 1}.9`)).status, 200)
    assert.equal((await pedir('bia@exemplo.com', '203.0.99.9')).status, 429); assert.equal((await pedir('bia@exemplo.com', '198.51.100.7')).status, 200)
    const bia = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' }, null, '198.51.100.7')).json.token
    assert.equal((await S.chamar('POST', '/eu/email/codigo', {}, bia, '198.51.100.7')).status, 200)
    assert.equal((await S.chamar('POST', '/senha/esqueci', { email: { toString: 1 } })).status, 400)
  } finally { S.fechar() }
})

test('esqueci a senha: a cada 3 pedidos a espera cresce, igual para e-mail sem conta', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio }), MIN = 60_000
  const pedir = async (email, ip = '203.0.113.5') => S.chamar('POST', '/senha/esqueci', { email }, null, ip)
  try {
    await S.chamar('POST', '/contas', { email: 'ana@exemplo.com', senha: 'segredo1' }, null, '198.51.100.7')
    for (const e of ['ana@exemplo.com', 'ninguem@exemplo.com']) {
      const t0 = S.relogio.t
      for (const [i, min] of [15, 60, 360, 1440, 1440].entries()) {
        for (let k = 0; k < 3; k++) { const r = await pedir(e); assert.equal(r.status, 200, `${e} rodada ${i} pedido ${k}: ${JSON.stringify(r.json)}`) }
        const r = await pedir(e); assert.deepEqual([r.status, r.json.erro, r.json.espera], [429, 'espere', min * 60])
        assert.match(r.json.mensagem, new RegExp(['15 minutos', '1 hora', '6 horas', '24 horas', '24 horas'][i]))
        S.relogio.t += min * MIN - 1000; assert.equal((await pedir(e)).json.espera, 1); S.relogio.t += 1000 // pedir durante a espera não a aumenta
      }
      S.relogio.t += 2 * DIA; for (let k = 0; k < 3; k++) assert.equal((await pedir(e)).status, 200)
      assert.equal((await pedir(e)).json.espera, 15 * 60); assert.ok(S.relogio.t > t0); S.relogio.t += 3 * DIA
    }
    // Vários pedidos ao mesmo tempo não passam de 3.
    const muitos = await Promise.all(Array.from({ length: 8 }, () => pedir('ana@exemplo.com'))); assert.equal(muitos.filter(r => r.status === 200).length, 3)
    // Quem trancou foi aquela rede: a dona, na rede dela, pede normalmente. E a trava é só do e-mail pedido.
    assert.equal((await pedir('ana@exemplo.com', '198.51.100.7')).status, 200); assert.equal((await pedir('bia@exemplo.com')).status, 200)
    // Vale também depois de reiniciar o servidor.
    const app2 = criarApp(S.db, { greennSegredo: TOKEN, greennPlanos: PLANOS, masters: [], agora: () => S.relogio.t, mx: async () => [], correio: C.correio }).listen(0)
    const r2 = await fetch(`http://127.0.0.1:${app2.address().port}/senha/esqueci`, { method: 'POST', headers: { 'content-type': 'application/json', 'x-forwarded-for': '203.0.113.5' }, body: '{"email":"ana@exemplo.com"}' }); assert.equal(r2.status, 429); app2.close()
    // Criou a senha nova: a contagem daquela rede recomeça. A limpeza apaga as travas vencidas.
    S.relogio.t += 3 * DIA; const n = C.cartas.filter(c => c.para === 'ana@exemplo.com' && /\d{6}/.test(c.texto)).length
    await pedir('ana@exemplo.com'); const { pedido } = (await pedir('ana@exemplo.com')).json, codigo = await C.codigo('ana@exemplo.com', n + 2)
    assert.equal((await S.chamar('POST', '/senha/nova', { pedido, codigo, nova: 'nova-senha-9' }, null, '203.0.113.5')).status, 200)
    for (let k = 0; k < 3; k++) assert.equal((await pedir('ana@exemplo.com')).status, 200)
    assert.ok(!JSON.stringify((await S.db.query('SELECT * FROM chua_travas')).rows).includes('ana@'))
    S.relogio.t += 3 * DIA; await S.app.limpar(); assert.equal((await S.db.query('SELECT * FROM chua_travas')).rows.length, 0)
  } finally { S.fechar() }
})

test('trocar o e-mail da conta: senha, código no endereço novo e aviso no antigo', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio }), para = e => C.cartas.filter(c => c.para === e)
  const trocar = (t, email, senha = 'segredo1') => S.chamar('POST', '/eu/email/trocar', { email, senha }, t)
  try {
    const a = await conta(S, 'ana@exemplo.com', { nome: 'Ana' }), b = await conta(S, 'bia@exemplo.com')
    const c1 = (await S.chamar('POST', '/eu/email/codigo', {}, a.token)).json.pedido
    await S.chamar('POST', '/eu/email/confirmar', { pedido: c1, codigo: await C.codigo('ana@exemplo.com') }, a.token)
    await S.compra('nova@exemplo.com', 'plano-pro-m', 'c9') // comprou com o endereço novo: entra na conta depois do código
    assert.deepEqual([(await trocar(a.token, 'nova@exemplo.com', 'errada00')).json.erro, (await trocar(a.token, 'x')).json.erro, (await trocar(a.token, 'ANA@exemplo.com')).json.erro, (await trocar(a.token, 'bia@exemplo.com')).json.erro, (await trocar(a.token, 'chefe@exemplo.com')).json.erro],
      ['senha_errada', 'email_invalido', 'mesmo_email', 'email_em_uso', 'email_em_uso'])
    assert.equal((await S.chamar('POST', '/eu/email/trocar', { email: 'z@exemplo.com', senha: 'segredo1' })).status, 401)
    const { pedido } = (await trocar(a.token, ' Nova@Exemplo.com ')).json, codigo = await C.codigo('nova@exemplo.com')
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).json.conta.email, 'ana@exemplo.com') // nada muda antes do código
    const conf = (p, c, t) => S.chamar('POST', '/eu/email/trocar/confirmar', { pedido: p, codigo: c }, t)
    assert.equal((await conf(pedido, codigo, b.token)).status, 400); assert.equal((await conf(pedido, outro(codigo), a.token)).status, 400)
    assert.equal((await S.chamar('POST', '/eu/email/confirmar', { pedido, codigo }, a.token)).status, 400); assert.equal((await S.chamar('POST', '/senha/nova', { pedido, codigo, nova: 'nova-senha-9' })).status, 400)
    const r = await conf(pedido, codigo, a.token); assert.equal(r.status, 200); assert.deepEqual([r.json.conta.email, r.json.conta.confirmar_email, r.json.plano.tipo], ['nova@exemplo.com', false, 'PRO'])
    assert.equal((await conf(pedido, codigo, a.token)).status, 400)
    assert.match(para('ana@exemplo.com').at(-1).assunto, /e-mail da sua conta foi trocado/); assert.ok(!para('ana@exemplo.com').at(-1).texto.includes('nova@'))
    assert.equal((await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'segredo1' })).status, 401); assert.equal((await S.chamar('POST', '/entrar', { email: 'nova@exemplo.com', senha: 'segredo1' })).status, 200)
    // O endereço foi usado por outra conta depois do pedido: não troca.
    const p2 = (await trocar(b.token, 'tarde@exemplo.com')).json.pedido, c2 = await C.codigo('tarde@exemplo.com'); await conta(S, 'tarde@exemplo.com'); assert.equal((await conf(p2, c2, b.token)).json.erro, 'email_em_uso')
    const m = await conta(S, 'chefe@exemplo.com'); assert.equal((await trocar(m.token, 'outro@exemplo.com')).json.erro, 'conta_master')
  } finally { S.fechar() }
})

test('técnico troca e-mail e senha só da conta que criou, até o atleta assumir', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio }), para = e => C.cartas.filter(c => c.para === e)
  const entra = async (email, senha) => (await S.chamar('POST', '/entrar', { email, senha })).status
  try {
    await conta(S, 'ana@exemplo.com'); const tec = async (email, n) => { const t = await conta(S, email); await S.compra(email, 'plano-time-10', n); const { pedido } = (await S.chamar('POST', '/eu/email/codigo', {}, t.token)).json; await S.chamar('POST', '/eu/email/confirmar', { pedido, codigo: await C.codigo(email) }, t.token); return t.token }
    const t = await tec('tec@exemplo.com', 'c1'), t2 = await tec('rival@exemplo.com', 'c2')
    const novo = async (nome, email) => (await S.chamar('POST', '/time/membros', { nome, email, senha: 'segredo1', autorizado: true }, t)).json
    const leo = await novo('Leo', 'leo@exemplo.com'), id = leo.id, muda = (corpo, quem = t, qual = id) => S.chamar('PATCH', `/time/membros/${qual}/conta`, corpo, quem)
    assert.equal(leo.time.membros.find(m => m.id === id).gerida, true)
    assert.equal((await muda({ senha: '123' })).status, 400); assert.equal((await muda({ email: 'ana@exemplo.com' })).status, 409); assert.equal((await muda({ email: 'chefe@exemplo.com' })).status, 409)
    assert.equal((await muda({ senha: 'outra-senha-1' }, t2)).status, 404); assert.equal(await entra('leo@exemplo.com', 'segredo1'), 200)
    assert.equal((await muda({ email: 'leo2@exemplo.com', senha: 'outra-senha-1' })).status, 200)
    assert.deepEqual([await entra('leo@exemplo.com', 'segredo1'), await entra('leo2@exemplo.com', 'segredo1'), await entra('leo2@exemplo.com', 'outra-senha-1')], [401, 401, 200])
    assert.match(para('leo2@exemplo.com')[0].texto, /O seu técnico criou/); await muda({ senha: 'outra-senha-2' }); assert.match(para('leo2@exemplo.com').at(-1).texto, /técnico trocou a senha/)
    assert.ok(!C.cartas.some(c => /outra-senha/.test(c.texto + c.html)))
    // O banco de antes da 0.39 não dizia quem criou: a atualização descobre pela autorização.
    await S.db.query('UPDATE chua_contas SET criada_por=NULL'); await quemCriou(S.db); assert.equal((await muda({ senha: 'outra-senha-3' })).status, 200)
    // O atleta trocou a senha: a conta passa a ser só dele, também depois de outra atualização.
    const l = (await S.chamar('POST', '/entrar', { email: 'leo2@exemplo.com', senha: 'outra-senha-3' })).json.token; assert.equal((await S.chamar('POST', '/eu/senha', { atual: 'outra-senha-3', nova: 'so-do-leo-1' }, l)).status, 200)
    await quemCriou(S.db); assert.equal((await muda({ senha: 'outra-senha-4' })).json.erro, 'conta_do_atleta'); assert.equal(await entra('leo2@exemplo.com', 'so-do-leo-1'), 200)
    // Confirmou o e-mail: idem. Quem entrou por convite nunca é do técnico. Atleta sem conta também não tem o que trocar.
    const nina = await novo('Nina', 'nina@exemplo.com'), n = (await S.chamar('POST', '/entrar', { email: 'nina@exemplo.com', senha: 'segredo1' })).json.token, { pedido } = (await S.chamar('POST', '/eu/email/codigo', {}, n)).json
    await S.chamar('POST', '/eu/email/confirmar', { pedido, codigo: await C.codigo('nina@exemplo.com') }, n); assert.equal((await muda({ senha: 'outra-senha-4' }, t, nina.id)).status, 403)
    const conv = (await S.chamar('POST', '/time/convites', { email: 'ana@exemplo.com' }, t)).json.time.membros.find(m => m.email === 'ana@exemplo.com'); assert.equal(conv.gerida, false); assert.equal((await muda({ senha: 'outra-senha-4' }, t, conv.id)).status, 404)
    // Plano próprio (ou compra esperando pelo e-mail) prende a conta ao atleta, e quem saiu do time e voltou por convite também.
    const gil = await novo('Gil', 'gil@exemplo.com'); assert.equal((await muda({ email: 'gil2@exemplo.com' }, t, gil.id)).status, 200); assert.match(para('gil@exemplo.com').at(-1).texto, /acabou de ser trocado/)
    await S.compra('gil2@exemplo.com', 'plano-pro-m', 'g1'); assert.equal((await muda({ email: 'gil3@exemplo.com' }, t, gil.id)).status, 403)
    const bia = await novo('Bia', 'bia@exemplo.com'), bt = (await S.chamar('POST', '/entrar', { email: 'bia@exemplo.com', senha: 'segredo1' })).json.token
    await S.chamar('DELETE', `/times/${bia.time.id}`, undefined, bt); const volta = (await S.chamar('POST', '/time/convites', { email: 'bia@exemplo.com' }, t)).json.time.membros.find(m => m.email === 'bia@exemplo.com')
    assert.equal((await S.chamar('POST', `/convites/${volta.id}/aceitar`, {}, bt)).status, 200); assert.equal((await muda({ senha: 'outra-senha-5' }, t, volta.id)).status, 403)
    // Cada atleta: até 5 trocas de e-mail por dia, para não virar máquina de cartas.
    const lia = await novo('Lia', 'lia@exemplo.com'), st = []; for (let i = 0; i < 6; i++) st.push((await muda({ email: `lia${i}@exemplo.com` }, t, lia.id)).status); assert.deepEqual(st, [200, 200, 200, 200, 200, 429])
    const sem = (await S.chamar('POST', '/time/membros', { nome: 'Rui' }, t)).json; assert.equal((await muda({ senha: 'outra-senha-4' }, t, sem.id)).status, 403)
  } finally { S.fechar() }
})

test('cartas: primeiro nome filtrado, logo dentro da mensagem e nada de fora', () => {
  assert.deepEqual(['ana maria', "D'Ávila", 'João-Pedro X', 'www.golpe.com', '<b>oi</b>', 'Ligue:119999', '', null, 'x'.repeat(40), '11999998888'].map(primeiroNome), ['ana', "D'Ávila", 'João-Pedro', '', '', '', '', '', '', ''])
  const todas = [CARTAS.senha('123456', 'Ana'), CARTAS.email('123456', 'Ana'), CARTAS.novo('123456'), CARTAS.emailTrocado('Ana'), CARTAS.criada(true, 'Ana'), CARTAS.criada(false, 'Ana'), CARTAS.trocada('Ana'), CARTAS.trocada('Ana', true)]
  for (const c of todas) { assert.ok(c.assunto && c.texto.includes('labs.maisbasquete.com.br')); assert.ok(!/undefined|null|<script/.test(c.html + c.texto)); assert.deepEqual([...c.html.matchAll(/src="([^"]+)"/g)].map(m => m[1]), ['cid:logo@labs']); assert.ok(c.html.length < 90_000)
    const m = mensagem({ de: 'a@b.com', nome: 'LABS', para: 'c@d.com', ...c }); assert.match(m, /multipart\/related/); assert.match(m, /Content-ID: <logo@labs>/); assert.ok(m.split('\r\n').every(l => l.length <= 998)) }
  assert.ok(todas[0].html.includes('Olá, Ana!')); assert.ok(!todas[2].html.includes('Ana'))
})

test('vencimento: dias de calendário em Brasília e plano grátis no quarto dia', () => {
  const v = Date.parse('2026-12-20T10:00:00-03:00'), a = (mais = {}) => ({ codigo: 'greenn:1', plano: 'pro_mensal', status: 'ativa', vagas: 1, vence_em: v, ...mais }), em = d => Date.parse(`${d}-03:00`)
  const dias = (l, d) => avisoDeVencimento(l, em(d))?.dias ?? null
  assert.deepEqual(['2026-12-18T23:59', '2026-12-19T00:00', '2026-12-19T06:00', '2026-12-20T06:00', '2026-12-20T23:59', '2026-12-21T06:00', '2026-12-22T06:00', '2026-12-23T23:59', '2026-12-24T00:00'].map(d => dias([a()], d)), [null, -1, -1, 0, 0, 1, 2, 3, null])
  assert.ok(vigente([a()], em('2026-12-23T23:59:59'))); assert.equal(vigente([a()], em('2026-12-24T00:00:00')), null)
  // Venceu quase à meia-noite ou logo depois dela: conta o dia certo de Brasília.
  assert.equal(dias([a({ vence_em: em('2026-12-20T23:59:59') })], '2026-12-21T00:00'), 1); assert.equal(dias([a({ vence_em: em('2026-12-20T00:00:01') })], '2026-12-19T23:00'), -1)
  // VIP e cancelada: antes e no dia. Vitalício, ou outro plano que continua: nada.
  for (const x of [{ plano: 'vip', codigo: 'vip:1' }, { status: 'cancelada' }]) assert.deepEqual([dias([a(x)], '2026-12-19T06:00'), dias([a(x)], '2026-12-20T06:00'), dias([a(x)], '2026-12-21T06:00')], [-1, 0, null])
  const longo = a({ codigo: 'greenn:2', plano: 'pro_anual', vence_em: v + 300 * DIA }); assert.equal(dias([a(), longo], '2026-12-19T06:00'), null)
  assert.equal(dias([a({ plano: 'time_mensal', vagas: 5 }), longo], '2026-12-19T06:00'), -1); assert.equal(dias([a({ plano: 'vip', vence_em: VITALICIO })], '2026-12-19T06:00'), null)
})

test('varredura das 6h: uma carta por dia, sem repetir, e recupera falha e servidor desligado', async () => {
  const C = caixa(); let falha = false; const envia = C.correio.enviar; C.correio.enviar = async c => { if (falha) throw new Error('fora do ar'); return envia(c) }
  const S = await servidor({}, { correio: C.correio }), em = d => { S.relogio.t = Date.parse(`${d}-03:00`) }, cartas = e => C.cartas.filter(c => c.para === e && /plano (vence|venceu|termina)/.test(c.assunto)).map(c => c.assunto)
  const plano = (id, vence, mais = {}) => S.db.query('INSERT INTO chua_assinaturas(codigo, email, conta_id, plano, vagas, status, vence_em) VALUES($1,$2,$3,$4,$5,$6,$7)', [mais.codigo ?? `greenn:${id}`, 'x', id, mais.plano ?? 'pro_mensal', 5, mais.status ?? 'ativa', Date.parse(vence)])
  try {
    const ids = {}; for (const n of ['ana', 'bia', 'caio', 'duda']) ids[n] = (await conta(S, `${n}@exemplo.com`, { nome: n === 'ana' ? 'Ana' : n })).conta.conta.id
    await plano(ids.ana, '2026-12-20T10:00:00-03:00'); await plano(ids.bia, '2026-12-20T10:00:00-03:00', { plano: 'time_mensal', status: 'cancelada' }); await plano(ids.caio, '2027-02-20T10:00:00-03:00')
    em('2026-12-19T05:59'); assert.equal(await S.app.varreduraDoDia(), null); em('2026-12-19T06:00'); assert.deepEqual(await S.app.varreduraDoDia(), { contas: 2, enviados: 2, falhas: 0 })
    assert.equal(await S.app.varreduraDoDia(), null); assert.equal((await S.app.avisarVencimentos()).enviados, 0) // reiniciou o servidor: não repete
    em('2026-12-20T06:03'); falha = true; assert.equal((await S.app.varreduraDoDia()).falhas, 2); falha = false; em('2026-12-20T06:08'); assert.equal((await S.app.varreduraDoDia()).enviados, 2)
    em('2026-12-21T14:30'); assert.equal((await S.app.varreduraDoDia()).enviados, 1) // estava desligado às 6h
    em('2026-12-22T06:00'); await S.app.varreduraDoDia(); em('2026-12-23T06:00'); await S.app.varreduraDoDia(); em('2026-12-24T06:00'); await S.app.varreduraDoDia(); em('2026-12-25T06:00'); await S.app.varreduraDoDia()
    assert.deepEqual(cartas('ana@exemplo.com'), ['O seu plano vence amanhã', 'O seu plano vence hoje', 'O seu plano venceu ontem', 'O seu plano venceu há 2 dias', 'O seu plano venceu há 3 dias'])
    assert.deepEqual(cartas('bia@exemplo.com'), ['O seu plano termina amanhã', 'O seu plano termina hoje']); assert.equal(cartas('caio@exemplo.com').length + cartas('duda@exemplo.com').length, 0)
    const a = (await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'segredo1' })).json; assert.equal(a.conta.plano.tipo, 'FREE')
    const ult = C.cartas.filter(c => /há 3 dias/.test(c.assunto))[0]; assert.match(ult.texto, /Olá, Ana!/); assert.match(ult.texto, /20\/12\/2026/); assert.match(ult.texto, /amanhã a conta passa para o plano grátis/); assert.match(ult.html, /#planos/)
  } finally { S.fechar() }
})

test('compra e renovação mandam carta uma vez; troca de senha logado avisa', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio }), de = (e, r) => C.cartas.filter(c => c.para === e && r.test(c.assunto)), logo = () => new Promise(r => setTimeout(r, 40))
  try {
    await S.compra('ana@exemplo.com', 'plano-pro-m', 'c1', 'paid', S.relogio.t + 30 * DIA, { amount: 19.9, method: 'PIX' }); await logo()
    const [c] = de('ana@exemplo.com', /Compra confirmada/); assert.match(c.texto, /Pro Mensal/); assert.match(c.texto, /R\$ 19,90/); assert.match(c.texto, /Pix/); assert.match(c.texto, /17\/01\/2027/); assert.match(c.texto, /crie uma conta com este mesmo e-mail/)
    await S.compra('ana@exemplo.com', 'plano-pro-m', 'c1', 'paid', S.relogio.t + 30 * DIA, { amount: 19.9, method: 'PIX' }); await logo(); assert.equal(de('ana@exemplo.com', /confirmada/).length, 1)
    const a = await conta(S, 'ana@exemplo.com', { nome: 'Ana' }), { pedido } = (await S.chamar('POST', '/eu/email/codigo', {}, a.token)).json; await S.chamar('POST', '/eu/email/confirmar', { pedido, codigo: await C.codigo('ana@exemplo.com') }, a.token)
    S.relogio.t += 30 * DIA; await S.compra('ana@exemplo.com', 'plano-pro-m', 'c1', 'paid', S.relogio.t + 30 * DIA); await logo()
    const [n] = de('ana@exemplo.com', /Renovação confirmada/); assert.match(n.texto, /Olá, Ana!/); assert.ok(!/crie uma conta/.test(n.texto))
    await S.compra('ana@exemplo.com', 'plano-pro-m', 'c1', 'canceled'); await logo(); assert.equal(de('ana@exemplo.com', /confirmada/).length, 2)
    const t = (await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'segredo1' })).json.token; await S.chamar('POST', '/eu/senha', { atual: 'segredo1', nova: 'nova-senha-9' }, t); await logo()
    assert.equal(de('ana@exemplo.com', /senha foi trocada/).length, 1)
  } finally { S.fechar() }
})

test('banco sem conexão livre: pede para tentar de novo', async () => {
  for (const m of ['timeout exceeded when trying to connect', 'Connection terminated due to connection timeout']) assert.equal(bancoOcupado(new Error(m)), true)
  assert.equal(bancoOcupado(Object.assign(new Error('x'), { code: '53300' })), true); assert.equal(bancoOcupado(new Error('outro')), false)
  const S = await servidor(); try { const a = await conta(S, 'ana@exemplo.com'), q = S.db.query; S.db.query = async () => { throw new Error('timeout exceeded when trying to connect') }
    const r = await S.chamar('GET', '/eu', undefined, a.token); assert.deepEqual([r.status, r.json.erro], [503, 'ocupado']); S.db.query = q; assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).status, 200) } finally { S.fechar() }
})

test('sem envio de e-mail tudo segue como antes', async () => {
  const S = await servidor()
  try {
    await S.compra('ana@exemplo.com', 'plano-pro-m', 'c1'); const a = await conta(S, 'ana@exemplo.com')
    assert.equal(a.conta.plano.tipo, 'PRO'); assert.equal(a.conta.conta.confirmar_email, false)
    assert.equal((await S.chamar('GET', '/entrar/opcoes')).json.correio, false)
    assert.equal((await S.chamar('POST', '/senha/esqueci', { email: 'ana@exemplo.com' })).status, 503)
    assert.equal((await S.chamar('POST', '/eu/email/codigo', {}, a.token)).status, 503)
  } finally { S.fechar() }
})

test('conta nova recebe o e-mail de conta criada', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio }), para = e => C.cartas.filter(c => c.para === e)
  const chegou = async (e, n = 1) => { for (let i = 0; i < 100 && para(e).length < n; i++) await new Promise(r => setTimeout(r, 5)); assert.equal(para(e).length, n); return para(e).at(-1) }
  try {
    assert.equal((await S.chamar('POST', '/contas', { email: ' Ana@Exemplo.com ', senha: 'segredo1', nome: 'Visite golpe.example' })).status, 201)
    const c = await chegou('ana@exemplo.com'); assert.match(c.assunto, /foi criada/); assert.match(c.texto, /Boas-vindas/)
    assert.ok(!/golpe|segredo1/.test(c.texto + c.html)) // nem o nome digitado nem a senha entram na carta
    // Cadastro recusado e entrada em conta que já existe não mandam nada.
    assert.equal((await S.chamar('POST', '/contas', { email: 'ana@exemplo.com', senha: 'segredo1' })).status, 409)
    assert.equal((await S.chamar('POST', '/contas', { email: 'bia@exemplo.com', senha: '1' })).status, 400)
    assert.equal((await S.chamar('POST', '/entrar', { email: 'ana@exemplo.com', senha: 'segredo1' })).status, 200)
    // Atleta cadastrado pelo técnico: a carta conta quem criou. Atleta sem e-mail não recebe.
    const t = await conta(S, 'tec@exemplo.com'); await S.compra('tec@exemplo.com', 'plano-time-2', 'c1')
    const { pedido } = (await S.chamar('POST', '/eu/email/codigo', {}, t.token)).json
    await S.chamar('POST', '/eu/email/confirmar', { pedido, codigo: await C.codigo('tec@exemplo.com') }, t.token)
    assert.equal((await S.chamar('POST', '/time/membros', { nome: 'Leo', email: 'leo@exemplo.com', senha: 'segredo1' }, t.token)).status, 201)
    assert.equal((await S.chamar('POST', '/time/membros', { nome: 'Nina' }, t.token)).status, 201)
    assert.match((await chegou('leo@exemplo.com')).texto, /O seu técnico criou/)
    await new Promise(r => setTimeout(r, 30)); assert.equal(para('ana@exemplo.com').length, 1); assert.equal(para('bia@exemplo.com').length, 0)
    assert.equal(C.cartas.length, 5) // ana, tec (conta, compra e código) e leo
  } finally { S.fechar() }
})

test('falha no envio avisa a pessoa e o master', async () => {
  const S = await servidor({}, { correio: { enviar: async () => { throw new Error('usuário e senha: o servidor de e-mail respondeu 535') } } })
  try {
    const a = await conta(S, 'ana@exemplo.com'); assert.equal((await S.chamar('POST', '/eu/email/codigo', {}, a.token)).json.erro, 'email_nao_saiu')
    assert.equal((await S.chamar('POST', '/senha/esqueci', { email: 'ana@exemplo.com' })).status, 200)
  } finally { S.fechar() }
})

/** Servidor SMTP de mentira. [tlsDe]: { key, cert } para o STARTTLS. */
async function smtp({ tlsDe, oferece = true, senhaOk = true } = {}) {
  const visto = []
  const atender = s => { let dados = null, resto = ''; s.on('error', () => {}); s.setEncoding('utf8')
    s.on('data', d => { resto += d; for (let i; (i = resto.indexOf('\r\n')) >= 0;) { const l = resto.slice(0, i); resto = resto.slice(i + 2)
      if (dados) { if (l === '.') { visto.push(['carta', dados.join('\n')]); dados = null; s.write('250 ok\r\n') } else dados.push(l); continue }
      visto.push([s.encrypted ? 'tls' : 'aberto', l])
      if (/^EHLO/.test(l)) s.write(s.encrypted ? '250-oi\r\n250 AUTH LOGIN PLAIN\r\n' : `250-oi\r\n250 ${oferece ? 'STARTTLS' : 'SIZE'}\r\n`)
      else if (l === 'STARTTLS') { s.write('220 vai\r\n'); s.removeAllListeners('data'); const t = new tls.TLSSocket(s, { isServer: true, ...tlsDe }); atender(t); return }
      else if (/^AUTH/.test(l)) s.write(senhaOk ? '235 ok\r\n' : '535 nao\r\n')
      else if (l === 'DATA') { dados = []; s.write('354 manda\r\n') } else if (l === 'QUIT') s.end('221 tchau\r\n'); else s.write('250 ok\r\n') } }) }
  const srv = net.createServer(s => { s.write('220 pronto\r\n'); atender(s) }); await new Promise(ok => srv.listen(0, '127.0.0.1', ok))
  return { porta: srv.address().port, visto, fechar: () => srv.close() }
}
test('SMTP: só fala com criptografia e monta a mensagem certa', async () => {
  const dir = mkdtempSync(`${tmpdir()}/smtp-`); execFileSync('openssl', ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-keyout', `${dir}/k`, '-out', `${dir}/c`, '-days', '1', '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost'], { stdio: 'ignore' })
  const tlsDe = { key: readFileSync(`${dir}/k`), cert: readFileSync(`${dir}/c`) }; rmSync(dir, { recursive: true })
  const cfg = { servidor: 'localhost', usuario: 'app@exemplo.com', senha: 'segredissimo', prazo: 4000, tlsExtra: { ca: tlsDe.cert } }
  const A = await smtp({ tlsDe }), B = await smtp({ oferece: false }), D = await smtp({ tlsDe, senhaOk: false })
  try {
    const c = criarCorreio({ ...cfg, porta: A.porta }); await c.enviar({ para: 'ana@exemplo.com', ...CARTAS.senha('123456') })
    const carta = A.visto.find(v => v[0] === 'carta')[1]; assert.match(carta, /^To: <ana@exemplo.com>$/m); assert.match(carta, /multipart\/alternative/)
    assert.ok(carta.split('\n\n').some(p => Buffer.from(p.replace(/\n--.*/s, ''), 'base64').toString().includes('123456')))
    assert.ok(A.visto.filter(v => v[0] === 'aberto').every(v => /^(EHLO|STARTTLS)/.test(v[1]))) // nada de senha antes da criptografia
    await assert.rejects(c.enviar({ para: 'a@b.com>\r\nRCPT TO:<x@y.com', ...CARTAS.senha('1') }), /recusado/)
    await assert.rejects(criarCorreio({ ...cfg, porta: B.porta }).conferir(), /criptografia/); assert.ok(!B.visto.some(v => /AUTH/.test(v[1])))
    await assert.rejects(criarCorreio({ ...cfg, porta: D.porta }).conferir(), e => /535/.test(e.message) && !e.message.includes('segredissimo'))
    await assert.rejects(criarCorreio({ ...cfg, porta: A.porta, tlsExtra: {} }).conferir()) // certificado desconhecido
    assert.equal(criarCorreio({ servidor: 'x' }), null)
  } finally { A.fechar(); B.fechar(); D.fechar() }
})

test('links da Greenn: um por plano e pacote, escondidos sem a chave', () => {
  assert.deepEqual(configurarGreenn({ segredo: '' }).greennLinks, {}); assert.deepEqual(configurarGreenn({ links: { pro_mensal: 'https://a.b/c' } }).greennLinks, {}); assert.equal(configurarGreenn({}).greennPlanos, PLANOS_GREENN)
  assert.deepEqual(configurarGreenn({ segredo: 'x'.repeat(16), links: { pro_mensal: 'https://a.b/c' }, planos: { 9: { plano: 'pro_anual' } } }), { greennPlanos: { 9: { plano: 'pro_anual' } }, greennLinks: { pro_mensal: 'https://a.b/c' } })
  const v = vitrineDe(configurarGreenn({ segredo: 'x'.repeat(16) }).greennLinks), todos = []
  for (const p of v) {
    const produto = Object.keys(PLANOS_GREENN).find(k => PLANOS_GREENN[k].plano === p.id)
    if (p.tipo === 'TEAM') assert.deepEqual(Object.keys(p.links), Object.keys(p.pacotes))
    for (const l of p.tipo === 'TEAM' ? Object.values(p.links) : [p.link]) { assert.match(l, new RegExp(`^https://payfast\\.greenn\\.com\\.br/${produto}/offer/\\w{6}$`)); todos.push(l) }
  }
  assert.equal(new Set(todos).size, 14); assert.ok(LINKS_GREENN)
})

test('vagas do time no cartão parcelado, com ou sem a tarifa no valor', async () => {
  // Parcelas mostradas no checkout do time anual de 50 (R$ 5.349,00).
  for (const [n, v] of [[1, 534900], [2, 281126], [3, 190523], [6, 100021], [9, 69954], [12, 54996]]) assert.equal(vagasDe('time_anual', n * v, n), 50, `${n}x`)
  for (const plano of ['time_mensal', 'time_anual']) for (const [vagas, v] of Object.entries(TIME[plano].pacotes)) for (let n = 1; n <= 12; n++) {
    const total = TIME[plano].base + v, i = 0.0339
    assert.equal(vagasDe(plano, total, n), Number(vagas))
    assert.equal(vagasDe(plano, Math.round(n === 1 ? total : n * total * i / (1 - (1 + i) ** -n)), n), Number(vagas), `${plano} ${vagas} em ${n}x`)
  }
  const S = await servidor({ 217133: { plano: 'time_anual' } })
  try {
    const a = await conta(S, 'tec@exemplo.com'); await S.compra('tec@exemplo.com', '217133', 'c9', 'paid', S.relogio.t + 365 * DIA, { amount: 6599.52, installments: 12 })
    const eu = (await S.chamar('GET', '/eu', undefined, a.token)).json; assert.equal(eu.plano.tipo, 'TEAM'); assert.equal(eu.plano.vagas, 50)
  } finally { S.fechar() }
})

test('vozes: pedidos ao mesmo tempo não passam do limite do dia, e a voz que falha não gasta', async () => {
  let falha = false; const S = await servidor({}, { falar: async () => { await new Promise(r => setTimeout(r, 15)); if (falha) throw new Error('x'); return Buffer.alloc(300, 1) } })
  try {
    const c = (await conta(S, 'voz3@exemplo.com')).token, pede = t => S.chamar('POST', '/voz', { voz: 'narrador', texto: t }, c)
    assert.equal((await S.chamar('POST', '/voz', { voz: { toString: 1 }, texto: 'oi' }, c)).status, 400); assert.equal((await S.chamar('POST', '/voz', { voz: 'narrador', texto: { toString: 1 } }, c)).status, 400)
    falha = true; for (let i = 0; i < 3; i++) assert.equal((await pede(`f${i} ` + 'a'.repeat(3900))).status, 502); falha = false
    const r = await Promise.all([...Array(20).keys()].map(i => pede(`${String(i).padStart(2, '0')} ` + 'a'.repeat(3997)))); assert.equal(r.filter(x => x.status === 200).length, 10); assert.equal(r.filter(x => x.status === 429).length, 10)
  } finally { S.fechar() }
})

test('aviso de vencimento: plano que vence hoje não some atrás de um time cancelado, e o dado pelo master não fala em pagamento', () => {
  const t = Date.parse('2026-12-20T15:00:00Z'), a = (codigo, plano, status, dias, vagas = 1) => ({ codigo, plano, status, vence_em: t + dias * DIA, vagas })
  const x = avisoDeVencimento([a('t', 'time_mensal', 'cancelada', -2, 10), a('p', 'pro_mensal', 'ativa', 0)], t); assert.equal(x.a.codigo, 'p'); assert.equal(x.dias, 0)
  for (const dias of [-1, 0, 1, 3]) assert.ok(!/pagamento|Greenn|cobrança/.test(CARTAS.vencimento({ nome: 'Ana', plano: 'Pro', vence: t, dias, semCobranca: true }).texto))
})

test('reinício não devolve ao técnico a conta que o atleta assumiu', async () => {
  const { readFileSync } = await import('node:fs'); const fonte = readFileSync(new URL('../src/db.js', import.meta.url), 'utf8')
  assert.match(fonte, /if \(semCriador\) await quemCriou\(db\)/)
})

test('downloads da LP: leva ao arquivo, conta pessoas e toques por dia e mostra só para o master', async () => {
  const S = await servidor()
  const baixar = (url = '/baixar', extra = {}) => fetch(S.base + url, { redirect: 'manual', ...extra, headers: { 'user-agent': 'Mozilla/5.0 (Linux; Android 14) Chrome/130', ...extra.headers } })
  try {
    const resumo = async () => { const m = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json; return (await S.chamar('GET', '/lps/resumo', undefined, m.token)).json.downloads }
    assert.deepEqual({ ...(await resumo()), dias: 0 }, { pessoas: 0, toques: 0, hoje: 0, semana: 0, dias: 0 })
    const r = await baixar('/baixar?novo=1')
    assert.equal(r.status, 302); assert.match(r.headers.get('location'), /^https:\/\/github\.com\/sandrorod\/.+-arm64\.apk$/)
    await baixar(); await baixar('/baixar?novo=1') // a mesma pessoa de novo, e outra pessoa
    // Robô, prévia de link e consulta sem baixar levam ao arquivo, mas não contam.
    assert.equal((await baixar('/baixar?novo=1', { headers: { 'user-agent': 'facebookexternalhit/1.1' } })).status, 302)
    assert.equal((await baixar('/baixar?novo=1', { method: 'HEAD' })).status, 302)
    assert.deepEqual({ ...(await resumo()), dias: 0 }, { pessoas: 2, toques: 3, hoje: 2, semana: 2, dias: 0 })
    S.relogio.t += 8 * DIA; await baixar('/baixar?novo=1')
    const d = await resumo()
    assert.deepEqual({ ...d, dias: 0 }, { pessoas: 3, toques: 4, hoje: 1, semana: 1, dias: 0 })
    assert.deepEqual(d.dias, [{ dia: '2026-12-26', pessoas: 1, toques: 1 }, { dia: '2026-12-18', pessoas: 2, toques: 3 }])
    assert.equal((await S.chamar('GET', '/lps/resumo')).status, 401)
  } finally { S.fechar() }
})

test('downloads da LP: o master vê os IPs de cada dia, por 6 meses, e ninguém inventa um IP', async () => {
  const S = await servidor({}, { meuIp: async () => '203.0.113.9' }), dia = '2026-12-18'
  // Pela página: o pedido chega do próprio servidor (rede interna ou endereço público dele). Direto: o proxy diz quem é.
  const baixar = (de, visitante) => fetch(`${S.base}/baixar`, { redirect: 'manual', headers: { 'user-agent': 'Mozilla/5.0 Chrome/130', 'x-forwarded-for': de, ...(visitante && { 'x-visitante': visitante }) } })
  try {
    const { token } = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json
    const ver = async d => (await S.chamar('GET', `/lps/downloads/${d}`, undefined, token))
    assert.deepEqual((await ver(dia)).json, { dia, quantos: 0, sem_ip: 0, ips: [] })
    const t0 = S.relogio.t; await baixar('10.0.0.5', '198.51.100.7'); S.relogio.t += 60_000
    await baixar('203.0.113.9', '198.51.100.7'); S.relogio.t += 60_000
    await baixar('198.51.100.80', '1.2.3.4') // de fora, tentando se passar por outro
    await baixar('10.0.0.5', '<b>x</b>'); await baixar('10.0.0.5') // sem endereço que preste
    const r = (await ver(dia)).json
    assert.deepEqual(r, { dia, quantos: 2, sem_ip: 2, ips: [{ ip: '198.51.100.80', toques: 1, primeiro: t0 + 120_000, ultimo: t0 + 120_000 }, { ip: '198.51.100.7', toques: 2, primeiro: t0, ultimo: t0 + 60_000 }] })
    assert.equal((await ver('ontem')).status, 400); assert.equal((await S.chamar('GET', `/lps/downloads/${dia}`)).status, 401)
    const guardados = async () => (await S.db.query('SELECT ip FROM chua_downloads_ips')).rows.length
    S.relogio.t += 182 * DIA; await S.app.limpar(); assert.equal(await guardados(), 2)
    S.relogio.t += 3 * DIA; await S.app.limpar(); assert.equal(await guardados(), 0)
  } finally { S.fechar() }
})

test('LP: parcela em 12x igual à do checkout da Greenn, em todos os pacotes', () => {
  const lp = readFileSync(new URL('../../site/index.html', import.meta.url), 'utf8'), conta = lp.match(/const parcela=v=>(.+);/)[1], parcela = new Function('v', `return ${conta}`)
  // Lido no checkout em 25/12/2026.
  for (const [v, x] of [[104400, 10734], [164900, 16954], [277900, 28572], [369900, 38031], [459900, 47285], [534900, 54996]]) assert.equal(parcela(v), x)
  assert.match(lp, /data-x>169,54</)
})

test('parcelas do Pro Anual: só aparecem quando o checkout da Greenn parcela', async () => {
  let max = null, preco = 199, status = 200, html = null
  const pagina = () => `<script type="application/json" id="__NUXT_DATA__">${JSON.stringify(['x', { max_subscription_installments: 2, amount: 3 }, max, preco])}</script>`
  const S = await servidor({}, { greennLinks: { pro_anual: 'https://payfast.greenn.com.br/1/offer/a' }, buscarGreenn: async () => new Response(html ?? pagina(), { status }) })
  try {
    const ver = async () => { await S.app.relerParcelas(); const p = (await S.chamar('GET', '/planos')).json.planos.find(x => x.id === 'pro_anual'); return [p.parcelas, p.parcela_centavos] }
    const nada = [undefined, undefined]
    assert.deepEqual(await ver(), nada)
    max = 12; assert.deepEqual(await ver(), [12, 2046])
    // Greenn fora do ar, página diferente ou preço trocado: fica o último valor certo.
    status = 503; assert.deepEqual(await ver(), [12, 2046]); status = 200; html = 'outra coisa'; assert.deepEqual(await ver(), [12, 2046]); html = null; preco = 249; assert.deepEqual(await ver(), [12, 2046])
    preco = 199; max = null; assert.deepEqual(await ver(), nada)
    await assert.rejects(lerParcelas('https://greenn.com.br.outro.com/x', 19900), /fora da Greenn/)
  } finally { S.fechar() }
})

test('visitas da LP: ao vivo por parte e origem, totais do dia, sem IP e só para o master', async () => {
  const S = await servidor(), CEL = 'Mozilla/5.0 (Linux; Android 14) Mobile Chrome/130', PC = 'Mozilla/5.0 (Macintosh) Chrome/130', id = n => `pessoa${String(n).padStart(6, '0')}`
  const visita = async (corpo, ua = CEL) => { const r = await fetch(`${S.base}/visita`, { method: 'POST', headers: { 'content-type': 'text/plain;charset=UTF-8', 'user-agent': ua, 'x-visitante': '198.51.100.7' }, body: typeof corpo === 'string' ? corpo : JSON.stringify(corpo) }); await new Promise(ok => setTimeout(ok, 5)); return r.status }
  try {
    const { token } = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json
    const ver = async () => (await S.chamar('GET', '/lps/visitas', undefined, token)).json
    assert.deepEqual({ ...(await ver()), minutos: 0 }, { agora: 0, celular: 0, partes: [], origens: [], minutos: 0, semana: [], dias: [{ dia: '2026-12-18', pessoas: 0, visitas: 0, baixaram: 0, toques: 0, contas: 1 }], baixados: { hoje: 0, semana: 0, total: 0 }, contas: { hoje: 1, semana: 1, total: 1 } }) // a conta do master
    assert.equal(await visita({ id: id(1), v: 1, novo: 1, parte: 'planos', de: 'l.instagram.com' }), 204)
    await visita({ id: id(2), v: 1, novo: 1, parte: 'topo', de: '' }, PC); await visita({ id: id(3), v: 1, novo: 0, parte: '__proto__', de: 'www.google.com' })
    // O que não conta: robô, código inválido, corpo que não é JSON.
    await visita({ id: id(4), v: 1 }, 'Googlebot/2.1'); await visita({ id: '<b>', v: 1 }); assert.ok(await visita('lixo') >= 200)
    let r = await ver()
    assert.deepEqual([r.agora, r.celular, r.minutos.length, r.minutos.at(-1)], [3, 2, 30, 3])
    assert.deepEqual(r.partes, [{ nome: 'Capa', n: 2 }, { nome: 'Planos', n: 1 }]); assert.deepEqual(r.origens.map(o => o.nome).sort(), ['Busca', 'Direto', 'Instagram'])
    assert.deepEqual(r.dias, [{ dia: '2026-12-18', pessoas: 2, visitas: 3, baixaram: 0, toques: 0, contas: 1 }])
    // Continua na página: muda de parte e não soma visita. Fechou: sai na hora. Sumiu: sai em 50 segundos.
    S.relogio.t += 40_000; await visita({ id: id(1), parte: 'baixar' }); await visita({ id: id(2), fim: 1 })
    r = await ver(); assert.equal(r.agora, 2); assert.deepEqual(r.partes.map(x => x.nome), ['Capa', 'Baixar']); assert.equal(r.dias[0].visitas, 3)
    S.relogio.t += 20_000; assert.equal((await ver()).agora, 1)
    S.relogio.t += 60_000; r = await ver(); assert.equal(r.agora, 0); assert.equal(Math.max(...r.minutos), 3)
    // Downloads aparecem na mesma tabela, também em dia sem visita contada.
    await S.db.query('INSERT INTO chua_downloads(dia, pessoas, toques) VALUES($1,4,6),($2,1,2)', [Math.floor(S.relogio.t / DIA), Math.floor(S.relogio.t / DIA) - 8])
    r = await ver(); assert.deepEqual(r.baixados, { hoje: 4, semana: 4, total: 5 }); assert.deepEqual(r.dias.map(d => [d.dia, d.visitas, d.baixaram, d.toques]), [['2026-12-18', 3, 4, 6], ['2026-12-10', 0, 1, 2]])
    // Contas criadas: o dia é o de Brasília, e dia só com conta nova também aparece.
    for (const [e, t] of [['x1@x.com', '2026-12-18T02:59:00Z'], ['x2@x.com', '2026-12-18T03:01:00Z'], ['x3@x.com', '2026-10-01T12:00:00Z']]) await S.db.query('INSERT INTO chua_contas(email, senha, nome, criada_em) VALUES($1,$2,$3,$4)', [e, 'x', 'n', new Date(t)])
    r = await ver(); assert.deepEqual(r.contas, { hoje: 2, semana: 3, total: 4 }); assert.deepEqual(r.dias.map(d => [d.dia, d.contas]), [['2026-12-18', 2], ['2026-12-17', 1], ['2026-12-10', 0]])
    // Muita gente ao mesmo tempo não trava o painel nem o download, que têm outro limite.
    for (let i = 0; i < 700; i += 50) await Promise.all(Array.from({ length: 50 }, (_, k) => fetch(`${S.base}/visita`, { method: 'POST', body: JSON.stringify({ id: id(100 + i + k), v: 1 }), headers: { 'user-agent': CEL } })))
    r = await ver(); assert.equal(r.agora, 700)
    assert.deepEqual(Object.keys((await S.db.query('SELECT * FROM chua_visitas')).rows[0]).sort(), ['dia', 'origem', 'pessoas', 'visitas'])
    assert.equal((await S.chamar('GET', '/lps/visitas')).status, 401)
  } finally { S.fechar() }
})

test('mapa de calor da LP: tempo e cliques por período e aparelho, sem aceitar número inventado', async () => {
  const S = await servidor(), id = 'pessoa000001'
  const visita = async corpo => { await fetch(`${S.base}/visita`, { method: 'POST', headers: { 'content-type': 'text/plain', 'user-agent': 'Mozilla/5.0 (Linux; Android 14) Mobile Chrome/130' }, body: JSON.stringify(corpo) }); await new Promise(ok => setTimeout(ok, 5)) }
  try {
    const { token } = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json
    const ver = async (periodo, tela = 'c') => (await S.chamar('GET', `/lps/visitas/mapa?periodo=${periodo}&tela=${tela}`, undefined, token)).json
    await visita({ id: 'desconhecido1', tela: 'c', fim: 1, t: { 'planos.1': 5 }, k: [['planos', 1, 1, 'X']] }) // quem não estava na página não conta
    await visita({ id, v: 1, novo: 1, parte: 'topo', tela: 'c' }); S.relogio.t += 10_000
    await visita({ id, parte: 'planos', tela: 'c', t: { 'planos.1': 8, 'planos.2': 6, 'topo.0': 999, 'outra.1': 5, 'planos.10': 5, 'planos.3': -4, '__proto__.1': 3 }, k: [['planos', 25, 90, ' Quero o  anual '], ['fixa', 25, 50, 'Baixe e Teste Grátis'], ['planos', 50, 1, 'fora'], ['nada', 1, 1, ''], 'lixo', null] })
    let r = await ver('hora')
    assert.deepEqual(r.partes, [{ parte: 'topo', nome: 'Capa', n: 12 }, { parte: 'planos', nome: 'Planos', n: 8 }]) // 999 vira o que cabia em 10 s
    assert.deepEqual(r.tempo.sort(), [['planos', 0, 1, 8], ['planos', 0, 2, 6], ['topo', 0, 0, 12]])
    assert.deepEqual([r.total, r.toques.length], [2, 2]); assert.deepEqual(r.alvos.map(a => [a.nome, a.onde, a.n]).sort(), [['Baixe e Teste Grátis', 'Botão fixo', 1], ['Quero o anual', 'Planos', 1]])
    assert.equal((await ver('hora', 'p')).total, 0)
    // Mais tarde: a hora esquece, o dia e a semana lembram. Os cliques da saída também entram.
    S.relogio.t += 3 * 3600_000; await visita({ id: 'pessoa000002', v: 1, parte: 'topo', tela: 'c' }); await visita({ id: 'pessoa000002', fim: 1, tela: 'c', k: [['planos', 25, 90, 'Quero o anual']] })
    assert.deepEqual([(await ver('hora')).total, (await ver('dia')).total, (await ver('semana')).alvos[0].n], [1, 3, 2])
    S.relogio.t += 2 * DIA; const e = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, de = async p => (await S.chamar('GET', `/lps/visitas/mapa?periodo=${p}`, undefined, e)).json.total
    assert.deepEqual([await de('dia'), await de('semana')], [0, 3])
    S.relogio.t += 7 * DIA; await S.app.limpar(); assert.equal((await S.db.query('SELECT * FROM chua_mapa')).rows.length, 0)
    assert.equal((await S.chamar('GET', '/lps/visitas/mapa')).status, 401)
  } finally { S.fechar() }
})

test('downloads da LP: banco fora do ar não impede o download', async () => {
  const S = await servidor()
  try {
    const q = S.db.query.bind(S.db); S.db.query = (sql, ...r) => /chua_downloads/.test(sql) ? Promise.reject(new Error('fora')) : q(sql, ...r)
    assert.equal((await fetch(`${S.base}/baixar?novo=1`, { redirect: 'manual' })).status, 302)
  } finally { S.fechar() }
})

test('LP: oferece a mesma versão do app e o botão passa pela contagem', () => {
  const ler = p => readFileSync(new URL(`../../${p}`, import.meta.url), 'utf8')
  const lp = ler('site/index.html'), versao = ler('app/build.gradle.kts').match(/versionName = "([\d.]+)"/)[1]
  assert.deepEqual([...lp.matchAll(/Versão (\d+\.\d+)/g)].map(m => m[1]).filter(v => v !== versao), []); assert.ok(lp.includes(`Versão ${versao}`))
  assert.equal(lp.match(/data-baixa href="\/baixar"/g).length, 2); assert.ok(!lp.includes('.apk"'))
})

test('vozes gravadas: saem do arquivo sem serviço ligado e sem gastar o limite; frase não gravada fica com a voz do celular', async () => {
  const pasta = mkdtempSync(`${tmpdir()}/vozes-`), som = Buffer.alloc(900, 5)
  mkdirSync(`${pasta}/amigo-agil`); writeFileSync(`${pasta}/amigo-agil/${arquivoFala('Bora treinar!')}`, som)
  const S = await servidor({}, { gravadas: pasta })
  try {
    const l = (await S.chamar('GET', '/vozes')).json; assert.equal(l.ativo, true); assert.deepEqual(l.vozes.map(v => v.id), ['amigo-agil'])
    const { token } = await conta(S, 'voz4@exemplo.com'), pede = b => fetch(`${S.base}/voz`, { method: 'POST', headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` }, body: JSON.stringify(b) })
    const r = await pede({ voz: 'amigo-agil', texto: '  Bora   treinar! ' })
    assert.equal(r.status, 200); assert.equal(r.headers.get('content-type'), 'audio/mp4'); assert.deepEqual(Buffer.from(await r.arrayBuffer()), som)
    assert.equal((await S.db.query('SELECT * FROM chua_vozes_uso')).rows.length, 0)
    assert.equal((await pede({ voz: 'amigo-agil', texto: 'Vez de Ana' })).status, 503)
    assert.equal((await pede({ voz: 'narrador', texto: 'Bora treinar!' })).status, 503)
    assert.equal((await S.chamar('POST', '/voz', { voz: 'amigo-agil', texto: 'Bora treinar!' })).status, 401)
  } finally { S.fechar(); rmSync(pasta, { recursive: true }) }
})

test('vozes gravadas: toda frase da lista tem o áudio nas vozes entregues', () => {
  const raiz = new URL('../vozes/', import.meta.url), falas = readFileSync(new URL('falas.txt', raiz), 'utf8').split('\n').filter(Boolean)
  const vozes = readdirSync(raiz, { withFileTypes: true }).filter(d => d.isDirectory()).map(d => d.name)
  assert.ok(vozes.length && falas.length > 300)
  for (const v of vozes) { const tem = new Set(readdirSync(new URL(`${v}/`, raiz))), falta = falas.filter(f => !tem.has(arquivoFala(f))); assert.deepEqual(falta.slice(0, 5), [], `${v}: faltam ${falta.length}`) }
})

for (const funcao of ['raiox', 'show_drible', 'um_contra_um']) test(`${funcao}: fechado para todos, liberado só na conta escolhida no painel`, async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const a = await conta(S, 'raiox1@exemplo.com'), b = await conta(S, 'raiox2@exemplo.com'), id = (await S.chamar('GET', '/eu', undefined, a.token)).json.conta.id
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).json.conta[funcao], false)
    assert.equal((await S.chamar('POST', `/master/contas/${id}/${funcao}`, { liberar: true }, a.token)).status, 401)
    assert.equal((await S.chamar('POST', `/master/contas/${id}/${funcao}`, { liberar: 'sim' }, m)).status, 400)
    assert.equal((await S.chamar('POST', `/master/contas/${id}/${funcao}`, { liberar: true }, m)).status, 200)
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).json.conta[funcao], true)
    assert.equal((await S.chamar('GET', '/eu', undefined, b.token)).json.conta[funcao], false)
    assert.equal((await S.chamar('GET', `/master/contas/${id}`, undefined, m)).json[funcao], true)
    await S.chamar('POST', `/master/contas/${id}/${funcao}`, { liberar: false }, m)
    assert.equal((await S.chamar('GET', '/eu', undefined, a.token)).json.conta[funcao], false)
  } finally { S.fechar() }
})

test('funções em teste passam para quem testava o Raio-X só se for uma conta única', async () => {
  const S = await servidor()
  try {
    await conta(S, 'h1@exemplo.com'); await conta(S, 'h2@exemplo.com'); const quem = async () => (await S.db.query('SELECT email FROM chua_contas WHERE show_drible AND um_contra_um')).rows.map(r => r.email)
    await herdarTestes(S.db); assert.deepEqual(await quem(), [])
    await S.db.query("UPDATE chua_contas SET raiox=true WHERE email IN ('h1@exemplo.com', 'h2@exemplo.com')"); await herdarTestes(S.db); assert.deepEqual(await quem(), [])
    await S.db.query("UPDATE chua_contas SET raiox=false WHERE email='h2@exemplo.com'"); await herdarTestes(S.db); assert.deepEqual(await quem(), ['h1@exemplo.com'])
  } finally { S.fechar() }
})

test('LP: o pixel da Meta conta visita, download e pagamento, e só para quem aceitou', () => {
  const lp = readFileSync(new URL('../../site/index.html', import.meta.url), 'utf8'), codigo = lp.match(/<script id="pixel">([\s\S]*?)<\/script>/)[1]
  class Element { constructor(baixa, plano, href) { Object.assign(this, { baixa, dataset: { plano }, href }) } closest() { return this } matches() { return this.baixa } getAttribute() { return this.href } }
  const roda = ({ host = 'labs.maisbasquete.com.br', resposta = 'sim', quadro = false, gpc = false }) => {
    const carregou = [], janela = {}, guardou = [], aviso = { hidden: true, addEventListener: (_, f) => { aviso.toca = f } }; let toque
    const document = { createElement: () => ({}), getElementsByTagName: () => [{ parentNode: { insertBefore: t => carregou.push(t.src) } }], addEventListener: (n, f) => { if (n === 'click') toque = f; else f() }, getElementById: () => aviso }
    new Function('window', 'document', 'navigator', 'localStorage', 'location', 'self', 'top', 'Element', 'fbq', codigo)(janela, document, { globalPrivacyControl: gpc }, { getItem: () => resposta, setItem: (k, v) => guardou.push([k, v]) }, { hostname: host }, 1, quadro ? 2 : 1, Element, (...a) => janela.fbq(...a))
    return { carregou, toque, aviso, guardou, fila: () => (janela.fbq?.queue ?? []).map(a => [...a]) }
  }
  const p = roda({}); assert.deepEqual(p.carregou, ['https://connect.facebook.net/en_US/fbevents.js']); assert.deepEqual(p.fila(), [['init', '1798307670665514'], ['track', 'PageView']])
  p.toque({ target: new Element(true) }); p.toque({ target: new Element(false, 'pro_anual', 'https://pagamento.exemplo/x') }); p.toque({ target: new Element(false, 'pro_anual', '#baixar') })
  assert.deepEqual(p.fila().slice(2).map(a => a[1]), ['Lead', 'InitiateCheckout'])
  for (const x of [{ host: 'localhost' }, { resposta: 'nao' }, { quadro: true }, { resposta: null, quadro: true }, { resposta: null, gpc: true }]) { const q = roda(x); assert.deepEqual(q.carregou, [], JSON.stringify(x)); assert.ok(q.aviso.hidden) }
  assert.ok(p.aviso.hidden)
  for (const v of ['sim', 'nao']) { // sem resposta: pergunta, e nada carrega antes do toque
    const q = roda({ resposta: null }); assert.equal(q.aviso.hidden, false); assert.deepEqual(q.carregou, [])
    const b = new Element(); b.dataset = { pixel: v }; q.aviso.toca({ target: b }); assert.ok(q.aviso.hidden); assert.deepEqual(q.guardou, [['labs_pixel', v]])
    assert.deepEqual(q.fila().map(a => a[1]), v === 'sim' ? ['1798307670665514', 'PageView'] : [])
  }
})

test('mensagens automáticas: quem se encaixa, uma por dia, uma por vez e a regra mais longa', () => {
  const t0 = Date.parse('2026-12-18T15:00:00Z'), c = (id, x) => ({ id, tipo: 'FREE', criada: t0 - 30 * DIA, vista: t0, treino: null, ...x })
  const r = (id, gatilho, dias, x = {}) => ({ id, gatilho, dias, tipo: '', hora: 10, repetir: 0, antigas: true, ativa: true, valendo_desde: t0, ...x })
  const ids = (rs, cs, env = [], t = t0) => aEnviar(rs, cs, env.map(([k, em, chegou = true]) => ({ regra: +k.split(':')[0], conta: +k.split(':')[1], em, chegou })), t).map(e => `${e.regra.id}:${e.conta}`)
  const t7 = r(1, 'sem_treino', 7), t3 = r(2, 'sem_treino', 3)
  assert.deepEqual(ids([t7], [c(1, { treino: t0 - 7 * DIA }), c(2, { treino: t0 - 6 * DIA }), c(3), c(4, { criada: t0 - 2 * DIA })]), ['1:1', '1:3'])
  assert.deepEqual(ids([t7], [c(1, { treino: Date.parse('2026-12-12T02:30:00Z') })]), ['1:1']) // 23h30 do dia 11 em Brasília
  assert.deepEqual(ids([t3, t7], [c(1), c(2, { treino: t0 - 4 * DIA })]), ['1:1', '2:2'])
  assert.deepEqual(ids([t3, t7], [c(1)], [['1:1', t0 - DIA]]), []) // a de 7 já foi: não volta para a de 3
  assert.deepEqual(ids([t7], [c(1, { treino: t0 - 8 * DIA })], [['1:1', t0 - 10 * DIA]]), ['1:1']) // voltou a treinar e parou de novo
  assert.deepEqual(ids([{ ...t7, repetir: 5 }], [c(1), c(2)], [['1:1', t0 - 5 * DIA], ['1:2', t0 - 4 * DIA]]), ['1:1'])
  assert.deepEqual(ids([t7, r(3, 'sem_abrir', 5)], [c(1, { vista: t0 - 9 * DIA })]), ['1:1']) // uma por dia
  assert.deepEqual(ids([t7, r(3, 'sem_abrir', 5)], [c(1, { vista: t0 - 9 * DIA })], [['1:1', t0 - DIA]]), ['3:1'])
  assert.deepEqual(ids([t7], [c(1)], [], Date.parse('2026-12-18T12:59:00Z')), []); assert.deepEqual(ids([t7], [c(1)], [], Date.parse('2026-12-19T01:30:00Z')), []) // 9h59 e 22h30
  assert.deepEqual(ids([{ ...t7, ativa: false }], [c(1)]), []); assert.deepEqual(ids([{ ...t7, tipo: 'PRO' }], [c(1), c(2, { tipo: 'PRO' })]), ['1:2'])
  assert.deepEqual(ids([{ ...t7, antigas: false }], [c(1), c(2, { treino: t0 - 7 * DIA })]), ['1:2']) // só quem chega no prazo daqui para a frente
  const nv = r(5, 'nao_voltou', 3); assert.deepEqual(ids([nv], [c(1, { criada: t0 - 3 * DIA, vista: t0 - 3 * DIA + 3600_000 }), c(2, { criada: t0 - 3 * DIA, vista: t0 - 2 * DIA }), c(3, { criada: t0 - 2 * DIA, vista: null })]), ['5:1'])
  const bv = r(6, 'conta_nova', 0), d2 = r(7, 'conta_nova', 2, { valendo_desde: t0 - 5 * DIA })
  assert.deepEqual(ids([{ ...t7, ativa: false }, r(3, 'sem_abrir', 5)], [c(1, { vista: t0 - 9 * DIA })], [['1:1', t0 - 3600_000]]), []) // pausada depois de enviar: continua uma por dia
  assert.deepEqual(ids([r(3, 'sem_abrir', 5)], [c(1, { vista: t0 - 9 * DIA })], [['9:1', t0 - 3600_000]]), []) // a regra que enviou hoje foi apagada
  assert.deepEqual(aEnviar([t7], [c(1)], [{ regra: 1, conta: 1, em: t0 - 3600_000, chegou: false }], t0).map(e => e.antes), [t0 - 3600_000]) // marcada e não entregue: vai agora
  assert.deepEqual(ids([{ ...t7, repetir: 1 }, r(3, 'sem_abrir', 5)], [c(1, { vista: t0 - 9 * DIA })], [['1:1', t0 - DIA]]), ['3:1']) // inédita antes de repetição
  const s1 = r(8, 'conta_nova', 1, { valendo_desde: 0 }), s2 = { ...s1, id: 9, dias: 2 }; assert.deepEqual(ids([s2, s1, nv], [c(1, { criada: t0 - 3 * DIA, vista: null })]), ['8:1']); assert.deepEqual(ids([s1], [c(1, { criada: t0 - 5 * DIA })]), []) // em ordem e sem chegar tarde
  assert.deepEqual(ids([{ ...bv, valendo_desde: 0 }], [c(1, { criada: t0 - DIA })]), []) // boas-vindas só no primeiro dia
  assert.deepEqual(ids([bv], [c(1), c(2, { criada: t0 + 1 })], [], t0 + 12 * 3600_000), ['6:2']) // só conta criada depois da regra, a qualquer hora
  assert.deepEqual(ids([bv, d2], [c(1), c(2, { criada: t0 - 2 * DIA }), c(3, { criada: t0 - DIA })]), ['7:2'])
})

test('mensagens automáticas: o master cria a regra e ela vai sozinha, com push, uma vez só', async () => {
  const push = [], S = await servidor({}, { push: { publico: { a: 1 }, avisar: async (ps, m) => { push.push([ps.length, m]); return [] } } })
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, entra = async () => (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    const M = async (a, b, c) => S.chamar(a, '/master' + b, c, await entra())
    const ana = await conta(S, 'ana@exemplo.com'), caixa = async t => (await S.chamar('GET', '/mensagens', undefined, t)).json.mensagens
    const base = { titulo: 'Oi', texto: 'Tudo bem?', gatilho: 'conta_nova', dias: 0 }; S.relogio.t += 1000
    for (const [x, erro] of [[{ gatilho: 'toString' }, 'gatilho_invalido'], [{ gatilho: 'sem_treino', dias: 0 }, 'dias_invalidos'], [{ dias: 1.5 }, 'dias_invalidos'], [{ hora: 23 }, 'hora_invalida'], [{ tipo: 'X' }, 'tipo_invalido'], [{ titulo: '' }, 'sem_titulo'], [{ texto: '' }, 'sem_conteudo'], [{ gatilho: 'sem_treino', dias: 3, repetir: -1 }, 'repetir_invalido']])
      assert.equal((await M('POST', '/regras', { ...base, ...x })).json.erro, erro)
    assert.equal((await S.chamar('POST', '/master/regras', base, ana.token)).status, 401)
    const bv = (await M('POST', '/regras', { ...base, titulo: 'Bem-vindo' })).json; assert.equal(bv.ativa, true)
    const sem = (await M('POST', '/regras', { ...base, titulo: 'Bora treinar', gatilho: 'sem_treino', dias: 7, hora: 10 })).json
    const bia = await conta(S, 'bia@exemplo.com'); assert.deepEqual((await caixa(bia.token)).map(x => x.titulo), ['Bem-vindo']); assert.equal((await caixa(ana.token)).length, 0)
    await S.chamar('POST', '/eu/aparelho', { push: 'x'.repeat(40) }, ana.token)
    assert.equal(await S.app.enviarRegras(), 0)
    S.relogio.t += 5 * DIA; await S.chamar('POST', '/treinos', [{ id: 't1', exercicio: 'livre', inicio: S.relogio.t, cestas: 1, total: 2 }], bia.token)
    S.relogio.t += 2 * DIA - 3600_000 // 8h em Brasília
    assert.deepEqual((await M('POST', '/regras/previa', { gatilho: 'sem_treino', dias: 7 })).json, { total: 2, nomes: ['Master', 'ana'], recebem: 2, depois: 0, quando: 'hoje' })
    assert.equal(await S.app.enviarRegras(), 0); S.relogio.t += 2 * 3600_000
    assert.deepEqual(await Promise.all([S.app.enviarRegras(), S.app.enviarRegras()]), [2, 0]); assert.equal(await S.app.enviarRegras(), 0)
    assert.deepEqual((await caixa(ana.token)).map(x => x.titulo), ['Bora treinar']); assert.equal((await caixa(bia.token)).length, 1); await new Promise(r => setTimeout(r, 20)); assert.deepEqual(push.at(-1), [1, sem.mensagem_id])
    await S.chamar('POST', `/mensagens/${sem.mensagem_id}/aberta`, {}, ana.token)
    const l = (await M('GET', '/regras')).json.regras; assert.deepEqual(l.map(x => [x.id, x.titulo, x.enviadas, x.abertas]), [[sem.id, 'Bora treinar', 2, 1], [bv.id, 'Bem-vindo', 1, 0]])
    assert.equal((await M('GET', '/mensagens')).json.total, 0); assert.equal((await M('GET', `/mensagens/${sem.mensagem_id}`)).status, 404)
    assert.equal((await M('GET', `/regras/${sem.id}`)).json.contas.length, 2)
    // editar, com anexo; pausar não envia
    const foto = (await (await fetch(`${S.base}/master/midias?nome=a.png`, { method: 'POST', headers: { 'content-type': 'image/png', authorization: `Bearer ${await entra()}` }, body: pngDe(20, 20) })).json()).id
    const ed = (await M('PUT', `/regras/${sem.id}`, { ...base, titulo: 'Novo', gatilho: 'sem_treino', dias: 7, repetir: 2, midias: [foto], link: 'exemplo.com.br' })).json; assert.deepEqual([ed.titulo, ed.repetir, ed.midias.length, ed.link], ['Novo', 2, 1, 'https://exemplo.com.br/'])
    assert.equal((await M('PUT', `/regras/${sem.id}`, { ...base, titulo: 'Novo', gatilho: 'sem_treino', dias: 7, repetir: 2, midias: [foto], link: 'exemplo.com.br' })).json.midias.length, 1)
    await M('POST', `/regras/${sem.id}/ativa`, { ativa: false }); S.relogio.t += 2 * DIA; assert.equal(await S.app.enviarRegras(), 0)
    await M('POST', `/regras/${sem.id}/ativa`, { ativa: true }); assert.equal(await S.app.enviarRegras(), 2); assert.equal((await caixa(ana.token))[0].envio, 2)
    assert.equal((await M('PUT', `/regras/${sem.id}`, { ...base, gatilho: 'sem_treino', dias: 7 })).json.midias.length, 0)
    // apagar: só a regra, ou também do app de quem recebeu
    assert.equal((await M('DELETE', `/regras/${sem.id}`)).status, 200); await S.app.limpar(); assert.equal((await caixa(ana.token)).length, 1)
    await M('DELETE', `/regras/${bv.id}?de=todos`); assert.equal((await caixa(bia.token)).length, 0); assert.equal((await M('GET', '/regras')).json.regras.length, 0)
    assert.equal((await M('GET', '/regras/999')).status, 404)
    assert.equal((await M('GET', '/registro?parte=painel&tipo=mensagem')).json.total >= 5, true)
  } finally { S.fechar() }
})

test('última vez no app: só com ele aberto; quem criou e não voltou recebe, e excluir a conta leva os envios', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token
    await S.chamar('POST', '/master/regras', { titulo: 'Volta', texto: 'x', gatilho: 'nao_voltou', dias: 3, hora: 8 }, m)
    const a = await conta(S, 'ana@exemplo.com'), b = await conta(S, 'bia@exemplo.com'), visto = async () => (await S.db.query("SELECT vista_em FROM chua_contas WHERE email='ana@exemplo.com'")).rows[0].vista_em
    const antes = await visto(); S.relogio.t += DIA; await S.chamar('GET', '/mensagens', undefined, a.token); assert.equal(await visto(), antes)
    await S.chamar('GET', '/eu', undefined, b.token); S.relogio.t += 2 * DIA; assert.equal(await S.app.enviarRegras(), 1 + 1) // ana e o master
    assert.equal((await S.chamar('GET', '/mensagens', undefined, a.token)).json.mensagens.length, 1); assert.equal((await S.chamar('GET', '/mensagens', undefined, b.token)).json.mensagens.length, 0)
    assert.equal((await S.chamar('DELETE', `/master/contas/${(await S.db.query("SELECT id FROM chua_contas WHERE email='ana@exemplo.com'")).rows[0].id}`, undefined, (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token)).status, 200); assert.equal((await S.db.query('SELECT * FROM chua_regras_envios')).rows.length, 1)
  } finally { S.fechar() }
})

test('mensagens automáticas: servidor cai no meio, tipo de conta e regra que muda', async () => {
  const S = await servidor()
  try {
    const M = async (a, b, c) => S.chamar(a, '/master' + b, c, (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token), q = async (x, p) => (await S.db.query(x, p)).rows
    for (const n of ['ana', 'bia', 'caio']) await conta(S, `${n}@exemplo.com`)
    S.relogio.t += 7 * DIA + 3 * 3600_000; const r = (await M('POST', '/regras', { titulo: 'Volta', texto: 'x', gatilho: 'sem_treino', dias: 7, hora: 8 })).json
    const real = S.db.query.bind(S.db); let n = 0; S.db.query = async (x, p) => { if (/INSERT INTO chua_mensagens_contas/.test(x) && ++n === 3) throw new Error('caiu'); return real(x, p) }
    await assert.rejects(S.app.enviarRegras()); S.db.query = real
    const caixas = () => q('SELECT conta_id, envios FROM chua_mensagens_contas ORDER BY conta_id'); assert.equal((await caixas()).length, 2)
    S.relogio.t += 5 * 60_000; await S.app.enviarRegras(); S.relogio.t += 6 * 60_000; await S.app.enviarRegras()
    assert.deepEqual((await caixas()).map(x => x.envios), [1, 1, 1, 1]); assert.equal(await S.app.enviarRegras(), 0) // todas, e uma vez cada
    // apagou a regra: outra não sai no mesmo dia; no dia seguinte, sai
    await M('DELETE', `/regras/${r.id}`); const o = (await M('POST', '/regras', { titulo: 'Outra', texto: 'x', gatilho: 'sem_abrir', dias: 2, hora: 8 })).json
    assert.deepEqual((({ recebem, depois }) => ({ recebem, depois }))((await M('POST', '/regras/previa', { gatilho: 'sem_abrir', dias: 2, hora: 8, id: o.id })).json), { recebem: 0, depois: 4 })
    assert.equal(await S.app.enviarRegras(), 0); S.relogio.t += DIA; assert.equal(await S.app.enviarRegras(), 4)
    assert.equal((await M('PUT', `/regras/${o.id}`, { titulo: 'x', texto: '', midias: [999], gatilho: 'sem_abrir', dias: 2 })).json.erro, 'sem_conteudo')
    // pausar e ligar não tira da fila a conta nova que já esperava; PUT sem 'ativa' não religa
    const nova = (await M('POST', '/regras', { titulo: 'Dica', texto: 'x', gatilho: 'conta_nova', dias: 5, hora: 8 })).json; await M('POST', `/regras/${o.id}/ativa`, { ativa: false })
    assert.equal((await M('PUT', `/regras/${o.id}`, { titulo: 'x', texto: 'y', gatilho: 'sem_abrir', dias: 2 })).json.ativa, false)
    S.relogio.t += 1000; const d = await conta(S, 'dudu@exemplo.com'); S.relogio.t += 2 * DIA; for (const ativa of [false, true]) await M('POST', `/regras/${nova.id}/ativa`, { ativa })
    S.relogio.t += 3 * DIA; assert.equal(await S.app.enviarRegras(), 1); assert.equal((await S.chamar('GET', '/mensagens', undefined, d.token)).json.mensagens[0].titulo, 'Dica')
    // boas-vindas por tipo: espera a conferência seguinte
    await M('POST', '/regras', { titulo: 'Grátis', texto: 'x', gatilho: 'conta_nova', dias: 0, tipo: 'FREE' }); S.relogio.t += 1000; const e = await conta(S, 'eva@exemplo.com'), caixa = async () => (await S.chamar('GET', '/mensagens', undefined, e.token)).json.mensagens.length
    assert.equal(await caixa(), 0); await S.app.enviarRegras(); assert.equal(await caixa(), 1)
  } finally { S.fechar() }
})

test('master: contas em páginas de 20, com busca e filtros valendo para todas', async () => {
  const S = await servidor()
  try {
    const m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, ver = async x => (await S.chamar('GET', '/master/contas?' + new URLSearchParams(x), undefined, m)).json
    for (let i = 1; i <= 44; i++) await S.db.query('INSERT INTO chua_contas(email, senha, nome) VALUES($1,$2,$3)', [`p${i}@exemplo.com`, 'x', i % 2 ? 'Impar' : 'Par'])
    const ids = async e => (await S.db.query('SELECT id FROM chua_contas WHERE email=$1', [e])).rows[0].id
    const ps = await Promise.all([1, 2, 3].map(pagina => ver({ pagina }))); assert.deepEqual(ps.map(p => p.contas.length), [20, 20, 5]); assert.equal(new Set(ps.flatMap(p => p.contas.map(c => c.id))).size, 45)
    assert.deepEqual([ps[0].total, ps[0].encontradas, ps[0].paginas, ps[0].contas[0].email], [45, 45, 3, 'p44@exemplo.com'])
    assert.equal((await ver({ pagina: 99 })).pagina, 3); assert.equal((await ver({ pagina: -1 })).pagina, 1)
    const b = await ver({ busca: 'PAR', pagina: 2 }); assert.deepEqual([b.total, b.encontradas, b.contas.length], [45, 44, 20]); assert.equal((await ver({ busca: 'p7@' })).encontradas, 1); assert.deepEqual((await ver({ busca: '%' })).contas, [])
    // a primeira conta, que ficaria na última página, aparece no filtro; atleta do time pago não é Grátis
    const tec = await ids('p1@exemplo.com'), a = await ids('p2@exemplo.com'), c = await ids('p3@exemplo.com')
    await S.chamar('PUT', `/master/contas/${tec}/plano`, { plano: 'time_mensal', vagas: 5, vence_em: S.relogio.t + 30 * DIA }, m); await S.chamar('PUT', `/master/contas/${await ids('p4@exemplo.com')}/plano`, { plano: 'pro_mensal', vence_em: S.relogio.t + 30 * DIA }, m)
    let t = (await S.db.query('SELECT id FROM chua_times WHERE admin_id=$1', [tec])).rows[0]?.id ?? (await S.db.query("INSERT INTO chua_times(nome, admin_id) VALUES('T',$1) RETURNING id", [tec])).rows[0].id
    for (const [x, convite] of [[a, 'aceito'], [c, 'pendente']]) await S.db.query('INSERT INTO chua_membros(time_id, conta_id, nome, convite, ativo, criado_em) VALUES($1,$2,$3,$4,true,$5)', [t, x, 'x', convite, S.relogio.t])
    const r = await ver({ filtro: 'TEAM' }); assert.deepEqual(r.contas.map(x => x.id), [tec]); assert.deepEqual(r.numeros, { '': 45, FREE: 42, PRO: 1, TEAM: 1, ATLETA: 2 }); assert.equal((await ver({ filtro: 'ATLETA' })).contas.length, 2)
  } finally { S.fechar() }
})

test('master: último acesso é uso de verdade, e a data da atualização não conta como acesso', async () => {
  const S = await servidor()
  try {
    let m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token, ver = async () => Object.fromEntries((await S.chamar('GET', '/master/contas', undefined, m)).json.contas.map(c => [c.email, c.ultimo_acesso]))
    for (const [e, v] of [['a@x.com', 1000], ['b@x.com', 1000], ['c@x.com', 2000]]) await S.db.query('INSERT INTO chua_contas(email, senha, nome, vista_em) VALUES($1,$2,$3,$4)', [e, 'x', 'n', v])
    await usoDeVerdade(S.db)
    let v = await ver(); assert.deepEqual([v['a@x.com'], v['b@x.com'], v['c@x.com']], [null, null, 2000])
    const z = await conta(S, 'z@x.com'); assert.ok((await ver())['z@x.com'] > 0) // entrou agora
    S.relogio.t = Date.now() + DIA; await S.chamar('GET', '/eu', undefined, z.token); m = (await S.chamar('POST', '/master/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token; assert.equal((await ver())['z@x.com'], S.relogio.t)
    assert.equal((await ver())['a@x.com'], null)
  } finally { S.fechar() }
})

// ---------- mensagens por e-mail
/** Pedidos ao painel; se o relógio andou e a sessão venceu, entra de novo. */
const doPainel = S => { let t; const entrar = async () => { t = (await S.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token }; return async (m, c, b) => { if (!t) await entrar(); let r = await S.chamar(m, '/lps' + c, b, t); if (r.status === 401) { await entrar(); r = await S.chamar(m, '/lps' + c, b, t) } return r } }
test('mensagem por e-mail: canal, limite do plano, fila que espera renovar e link para parar', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio, endereco: 'https://api.exemplo.com' })
  try {
    const ps = []; for (const n of ['a', 'b', 'c', 'd', 'e']) ps.push(await conta(S, `${n}@x.com`))
    const P = doPainel(S), espera = async f => { for (let i = 0; i < 200 && !await f(); i++) await new Promise(r => setTimeout(r, 5)); assert.ok(await f()) }
    await espera(() => C.cartas.length === 5); C.cartas.length = 0 // as cartas de conta criada também contam no limite
    let e = (await P('GET', '/emails')).json; assert.equal(e.limite, 300); assert.equal(e.usados, 5); assert.equal(e.reserva, 30); assert.equal(e.livres, 265)
    assert.equal((await P('POST', '/emails/plano', { limite: 0, periodo: 'dia' })).status, 400)
    e = (await P('POST', '/emails/plano', { limite: 9, periodo: 'dia' })).json; assert.equal(e.livres, 3) // 9 - 5 usados - 1 de reserva
    assert.equal((await P('POST', '/mensagens', { titulo: 'x', texto: 'y', canal: 'zap', para: 'todos' })).status, 400)
    const para = ps.map(p => p.conta.conta.id), r = await P('POST', '/mensagens', { titulo: 'Treino <aberto>', texto: 'Venha em https://exemplo.com.br/a?b=1&c=2.\n\nAté lá', canal: 'email', flash: true, para })
    assert.equal(r.status, 201); assert.deepEqual([r.json.saida.agora, r.json.saida.depois, r.json.flash, r.json.canal], [3, 2, false, 'email'])
    await espera(() => C.cartas.length === 3); await new Promise(r => setTimeout(r, 30)); assert.equal(C.cartas.length, 3)
    assert.match(C.cartas[0].html, /Treino &#60;aberto&#62;/); assert.match(C.cartas[0].html, /href="https:\/\/exemplo\.com\.br\/a\?b=1&#38;c=2"/); assert.match(C.cartas[0].texto, /Até lá/)
    assert.equal((await S.chamar('GET', '/mensagens', undefined, ps[0].token)).json.mensagens.length, 0) // só e-mail não aparece no app
    let m = (await P('GET', '/mensagens/' + r.json.id)).json; assert.deepEqual(m.emails, { enviados: 3, espera: 2, falhas: 0, recusou: 0 }); assert.equal(m.contas.filter(c => c.por_email.situacao === 'espera').length, 2)
    // Código de senha sai mesmo com as mensagens esperando.
    await S.chamar('POST', '/senha/esqueci', { email: 'a@x.com' }); await espera(() => C.cartas.length === 4)
    e = (await P('GET', '/emails')).json; assert.equal(e.livres, 0); assert.equal(e.fila, 2); assert.ok(e.proximo > S.relogio.t && e.proximo <= S.relogio.t + DIA)
    assert.equal(await S.app.enviarEmails(), 0)
    // Quem está na fila pede para parar: abrir o link não muda nada, só o botão.
    const link = C.cartas[0].sair; assert.match(link, /^https:\/\/api\.exemplo\.com\/emails\/[\w-]{32}$/); const chave = link.split('/').at(-1), quem = C.cartas[0].para
    assert.match((await S.chamar('GET', '/emails/' + chave)).json.texto, /Parar de receber/)
    assert.equal((await S.db.query('SELECT COUNT(*)::int AS n FROM chua_contas WHERE sem_emails=true')).rows[0].n, 0)
    const f = await fetch(`${S.base}/emails/${chave}`, { method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' }, body: 'List-Unsubscribe=One-Click' }); assert.equal(f.status, 200)
    assert.equal((await S.db.query('SELECT email FROM chua_contas WHERE sem_emails=true')).rows[0].email, quem); assert.equal((await S.chamar('GET', '/emails/' + 'x'.repeat(32))).status, 404)
    S.relogio.t += DIA + 1000; assert.equal(await S.app.enviarEmails(), 2) // o plano renovou
    m = (await P('GET', '/mensagens/' + r.json.id)).json; assert.equal(m.emails.enviados, 5); assert.equal(m.emails.espera, 0)
    // Nos dois: aparece no app de todos e o e-mail não vai para quem pediu para parar.
    S.relogio.t += DIA + 1000; C.cartas.length = 0; const d = (await P('POST', '/mensagens', { titulo: 'Oi', texto: 'Tudo certo', canal: 'ambos', para })).json
    assert.equal(d.saida.recusou, 1); await espera(() => C.cartas.length === 4); assert.ok(!C.cartas.some(c => c.para === quem))
    assert.equal((await S.chamar('GET', '/mensagens', undefined, ps[0].token)).status, 200)
    for (const p of ps) assert.equal((await S.chamar('GET', '/mensagens', undefined, p.token)).json.mensagens[0].titulo, 'Oi')
    await fetch(`${S.base}/emails/${chave}`, { method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' }, body: 'receber=1' }); assert.equal((await S.db.query('SELECT COUNT(*)::int AS n FROM chua_contas WHERE sem_emails=true')).rows[0].n, 0)
  } finally { S.fechar() }
})

test('mensagem por e-mail: sem correio é recusada, correio fora do ar espera, endereço ruim desiste, saldo do provedor manda', async () => {
  const semCorreio = await servidor()
  try { const t = (await semCorreio.chamar('POST', '/lps/entrar', { email: 'chefe@exemplo.com', senha: 'segredo1' })).json.token; assert.equal((await semCorreio.chamar('POST', '/lps/mensagens', { titulo: 'x', texto: 'y', canal: 'email', para: 'todos' }, t)).json.erro, 'sem_correio') } finally { semCorreio.fechar() }
  const cartas = []; let erro = null, resta = null, chama = 0
  const S = await servidor({}, { endereco: 'https://api.exemplo.com', saldo: async () => { chama++; return resta }, correio: { enviar: async c => { if (erro) throw new Error(erro); cartas.push(c) } } })
  try {
    const P = doPainel(S), pausa = () => new Promise(r => setTimeout(r, 40))
    const a = await conta(S, 'a@x.com'), id = a.conta.conta.id; await pausa(); cartas.length = 0
    erro = 'o servidor de e-mail demorou demais'; const m = (await P('POST', '/mensagens', { titulo: 'x', texto: 'y', canal: 'email', para: [id] })).json; await pausa()
    assert.deepEqual((await P('GET', '/mensagens/' + m.id)).json.emails, { enviados: 0, espera: 1, falhas: 0, recusou: 0 })
    erro = null; assert.equal(await S.app.enviarEmails(), 0); S.relogio.t += 11 * 60_000; assert.equal(await S.app.enviarEmails(), 1); assert.equal(cartas.length, 1)
    erro = 'destinatário: o servidor de e-mail respondeu 550'; await P('POST', `/mensagens/${m.id}/reenviar`, { para: [id] }); await pausa(); for (let i = 0; i < 3; i++) { S.relogio.t += 7 * 3600_000; await S.app.enviarEmails() }
    assert.equal((await P('GET', '/mensagens/' + m.id)).json.emails.falhas, 1)
    // O Brevo diz quanto resta: vale mais que a nossa conta.
    erro = null; resta = 30; S.relogio.t += 11 * 60_000; const e = (await P('GET', '/emails')).json; assert.equal(e.provedor, 30); assert.equal(e.livres, 0); assert.ok(chama > 0)
    // Regra automática por e-mail: vai uma vez só e não aparece no app.
    resta = null; S.relogio.t = Date.parse('2026-12-28T15:00:00Z'); cartas.length = 0
    const r = await P('POST', '/regras', { gatilho: 'conta_nova', dias: 0, titulo: 'Oi', texto: 'Bem-vindo', canal: 'email', para: [] }); assert.equal(r.status, 201); assert.equal(r.json.canal, 'email')
    const b = await conta(S, 'b@x.com'); await pausa(); await S.app.enviarEmails(); await pausa(); await S.app.enviarRegras()
    assert.equal(cartas.filter(c => c.para === 'b@x.com' && c.assunto === 'Oi').length, 1); assert.equal((await S.chamar('GET', '/mensagens', undefined, b.token)).json.mensagens.length, 0)
  } finally { S.fechar() }
})

test('mensagem por e-mail: regra pausada segura a fila, trocar para o app entrega a quem esperava e recusa conta uma vez', async () => {
  const C = caixa(), S = await servidor({}, { correio: C.correio, endereco: 'https://api.exemplo.com' })
  try {
    S.relogio.t = Date.parse('2026-12-28T15:00:00Z'); const P = doPainel(S), pausa = () => new Promise(r => setTimeout(r, 60)), doApp = async c => (await S.chamar('GET', '/mensagens', undefined, c.token)).json.mensagens.length
    const base = { gatilho: 'conta_nova', dias: 0, titulo: 'Oi', texto: 'Bem-vindo', para: [] }
    await P('POST', '/emails/plano', { limite: 1, periodo: 'dia' }); const r = (await P('POST', '/regras', { ...base, canal: 'email' })).json
    const a = await conta(S, 'a@x.com'); await pausa(); await S.app.enviarRegras(); await pausa(); assert.equal((await P('GET', '/emails')).json.fila, 1); C.cartas.length = 0
    await P('POST', `/regras/${r.id}/ativa`, { ativa: false }); await P('POST', '/emails/plano', { limite: 300, periodo: 'dia' }); assert.equal(await S.app.enviarEmails(), 0); assert.equal(C.cartas.length, 0)
    await P('POST', '/emails/plano', { limite: 1, periodo: 'dia' }); await P('POST', `/regras/${r.id}/ativa`, { ativa: true }); assert.equal(await doApp(a), 0)
    assert.equal((await P('PUT', `/regras/${r.id}`, { ...base, canal: 'app' })).status, 200); assert.equal(await doApp(a), 1); assert.equal((await P('GET', '/emails')).json.fila, 0)
    await S.db.query('UPDATE chua_contas SET sem_emails=true'); const id = a.conta.conta.id, m = (await P('POST', '/mensagens', { titulo: 'x', texto: 'y', canal: 'email', para: [id] })).json; await P('POST', `/mensagens/${m.id}/reenviar`, { para: [id] })
    assert.equal((await P('GET', '/mensagens/' + m.id)).json.emails.recusou, 1)
  } finally { S.fechar() }
})

test('e-mail da mensagem: imagem no corpo, PDF anexado e botão de sair', () => {
  const c = cartaDaMensagem({ titulo: 'Jogo', texto: 'Oi', link: 'https://x.com/', canal: 'ambos', midias: [{ tipo: 'image/png', nome: 'a "b".png', dados: 'QUJD' }, { tipo: 'application/pdf', nome: 'tabela.pdf', dados: 'REVG' }, { tipo: 'video/mp4', nome: 'v.mp4', dados: 'R0hJ' }] }, 'https://api.x/emails/k')
  const t = mensagem({ de: 'labs@x.com', nome: 'LABS', para: 'a@x.com', ...c })
  assert.match(t, /Content-ID: <foto0@labs>/); assert.match(t, /multipart\/mixed/); assert.match(t, /attachment; filename="tabela\.pdf"/); assert.match(t, /List-Unsubscribe: <https:\/\/api\.x\/emails\/k>/); assert.ok(!t.includes('v.mp4')); assert.match(c.texto, /tem um vídeo/); assert.match(c.html, /<a href="https:\/\/x\.com\/"><img/)
})
