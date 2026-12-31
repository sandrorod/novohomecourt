import express from 'express'
import crypto from 'node:crypto'
import { promisify } from 'node:util'
import { readFileSync } from 'node:fs'
import { limitador, novoSegredo, passoTotp, ipDe, rede, redeDe, visitanteDe } from './seguranca.js'
import { medidas, cabeNaTela, ladoDoVideo, semRastro, pdfPerigoso } from './midia.js'
import { criarIdentidade, DESAFIO } from './identidade.js'
import { exercicio, resumoDoTreino } from './exercicios.js'
import { rotasLoja } from './loja.js'
import { rotasVozes } from './vozes.js'
import { criarVisitas } from './visitas.js'
import { CARTAS } from './correio.js'
import { criarFila, paginaSair, CANAIS } from './fila.js'
import { GATILHOS, ULTIMA_HORA, encaixa, jaFoi, aEnviar } from './regrasmsg.js'
import { descartavel, descartavelPeloMx, dominioDe } from './descartaveis.js'
import { promises as dnsP } from 'node:dns'
import { lerParcelas } from './parcelas.js'
import { PRECOS, LIMITES, situacaoDe, ANEXOS, anexoConfere, frequencia, FORMAS, formaDe, pagaSozinho, DIA, PLANOS, vigente, resumo, excedentes, vagasLivres, proximoVencimento, vagasPeloValor, vitrine, fimDoVip, VITALICIO, avisoDeVencimento, diaDe, horaDe } from './regras.js'

const scrypt = promisify(crypto.scrypt)
const PAGINA_EXCLUIR = readFileSync(new URL('./excluir.html', import.meta.url), 'utf8')
const PAGINA_MASTER = readFileSync(new URL('./master.html', import.meta.url), 'utf8')
/** Mudou o texto dos termos ou da privacidade: mude a versão, e o app pede um novo aceite. */
/** Funções fechadas do app, liberadas conta a conta no painel. */
const EM_TESTE = ['raiox', 'show_drible', 'um_contra_um']

export const VERSAO_TERMOS = '7'
const COMUNS = new Set(['123456', '1234567', '12345678', '123456789', 'senha123', 'password', 'qwerty', 'qwerty123', '11111111', '00000000', 'basquete'])
const sha = s => crypto.createHash('sha256').update(s).digest('hex')
const limpa = e => typeof e === 'string' ? e.trim().toLowerCase() : ''
const emailOk = e => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(e)

async function hashSenha(senha) {
  const sal = crypto.randomBytes(16)
  return `${sal.toString('hex')}:${(await scrypt(senha, sal, 32)).toString('hex')}`
}
async function confere(senha, guardada) {
  const [sal, h] = guardada.split(':')
  const novo = await scrypt(senha, Buffer.from(sal, 'hex'), 32)
  return crypto.timingSafeEqual(novo, Buffer.from(h, 'hex'))
}

/** Comparada quando o e-mail não existe, para a resposta demorar o mesmo tempo. */
const FALSA = await hashSenha('x')

/** O Postgres recusa o caractere nulo em texto. */
const semNulo = (_, v) => typeof v === 'string' ? v.replaceAll('\0', '') : v
/** Corta sem partir um emoji ao meio. */
const corta = (s, n) => String(s ?? '').slice(0, n).replace(/[\uD800-\uDBFF]$/, '')
/** O banco não tinha conexão livre, demorou demais ou está reiniciando. */
export const bancoOcupado = e => ['53300', '57014', '57P01', '57P03', 'ECONNREFUSED', 'ECONNRESET', 'ETIMEDOUT'].includes(e?.code) || /timeout exceeded when trying to connect|Connection terminated/i.test(e?.message ?? '')
class Erro extends Error { constructor(status, codigo, msg, mais) { super(msg ?? codigo); this.status = status; this.codigo = codigo; this.mais = mais } }

/** Sempre a última versão: o arquivo é trocado no GitHub a cada entrega. */
const APK = 'https://github.com/sandrorod/novohomecourt/raw/main/apk/LABS-Mais-Basquete-arm64.apk'
const ROBO = /bot|crawl|spider|slurp|preview|externalhit|whatsapp|telegram|curl|wget|python|headless/i

/**
 * Servidor do LABS Mais Basquete.
 * db: objeto com query(sql, params) -> { rows } (pg.Pool ou pg-mem).
 * opcoes: { greennSegredo, greennPlanos: { [id do produto]: { plano, vagas } }, masters: [e-mails], agora: () => ms,
 *   identidade: de criarIdentidade (Google e Apple), push: de criarPush ou null, correio: de criarCorreio ou null, senhaVazada: async senha => bool, espera: ms que o app fica esperando mensagem nova }
 */
export function criarApp(db, opcoes = {}) {
  const agora = opcoes.agora ?? (() => Date.now())
  const planosGreenn = opcoes.greennPlanos ?? {}
  const identidade = opcoes.identidade ?? criarIdentidade()
  /** Envio de e-mail. Sem ele, não há confirmação nem "Esqueci a senha", e a compra liga pelo e-mail da conta, como antes. */
  const correio = !opcoes.correio ? null : { enviar: async c => { await opcoes.correio.enviar(c); await fila.usou() } }
  /** Para onde cada domínio entrega e-mail (DNS). Nos testes vem de fora; false desliga. */
  const resolverMx = opcoes.mx === false ? null : (opcoes.mx ?? (d => dnsP.resolveMx(d)))
  const masters = new Set((opcoes.masters ?? []).map(e => String(e).trim().toLowerCase()).filter(Boolean))
  const q = async (sql, p = []) => (await db.query(sql, p)).rows
  const um = async (sql, p) => (await q(sql, p))[0]
  const fila = criarFila({ q, um, agora, correio, saldo: opcoes.saldo, falhou: e => falhaCorreio(e), endereco: opcoes.endereco ?? '' })
  const app = express()

  app.disable('x-powered-by')
  app.set('trust proxy', 1) // um proxy na frente (Easypanel)
  app.use((_req, res, next) => {
    res.set({ 'X-Content-Type-Options': 'nosniff', 'X-Frame-Options': 'DENY', 'Referrer-Policy': 'no-referrer', 'Strict-Transport-Security': 'max-age=31536000', 'Cache-Control': 'no-store' })
    next()
  })
  const limite = limitador(agora)
  const barra = (chave, max, janela) => { if (!limite(chave, max, janela)) throw new Erro(429, 'muitas_tentativas', 'Muitas tentativas. Espere alguns minutos e tente de novo.') }
  let meuIp = null // o endereço deste servidor: a página de vendas mora nele e chama daqui de dentro
  const enderecoDaqui = opcoes.meuIp ?? (async () => (await dnsP.lookup('dominios-chua-api.ijtffp.easypanel.host', 4)).address)
  const acharMeuIp = async () => meuIp ??= await Promise.race([enderecoDaqui(), new Promise(ok => setTimeout(ok, 1500, null).unref())]).catch(() => null)
  // Visitas da LP: chegam todas pelo mesmo endereço e a toda hora. Ficam antes do limite geral, com um limite delas, para não travar o resto.
  const visitas = criarVisitas({ q, agora, limite, meuIp: acharMeuIp })
  app.post('/visita', visitas.ler, visitas.receber)
  app.use((req, _res, next) => { try { barra(`geral:${redeDe(req)}`, 600, 60_000); next() } catch (e) { next(e) } })
  // IPs que tentaram criar conta com e-mail temporário: por 24 horas não criam conta nova. Quem já tem conta entra e treina
  // normalmente, porque muita gente divide o mesmo IP (internet do celular, escola, ginásio).
  let ipsBloqueados = null, dominiosExtras = new Set()
  const carregarBloqueios = async () => {
    ipsBloqueados = new Map((await q('SELECT ip, em FROM chua_ips_bloqueados WHERE liberado_em IS NULL AND em>$1 ORDER BY em', [agora() - DIA])).map(r => [rede(r.ip), Number(r.em)]))
    dominiosExtras = new Set((await q('SELECT dominio FROM chua_emails_bloqueados')).map(r => r.dominio))
  }
  async function podeCriarConta(req) {
    if (!ipsBloqueados) await carregarBloqueios()
    const r = redeDe(req), em = ipsBloqueados.get(r); if (em === undefined) return
    if (em <= agora() - DIA) { ipsBloqueados.delete(r); return }
    throw new Erro(403, 'ip_bloqueado', 'Não dá para criar conta nova nesta internet por 24 horas. Tente em outra rede ou escreva para o suporte do LABS Mais Basquete.')
  }
  /** E-mail temporário: recusa e, se [bloquear], o IP de quem tentou fica 24 horas sem criar conta. */
  async function semTemporario(req, email, bloquear = true) {
    if (!ipsBloqueados) await carregarBloqueios()
    email = String(email ?? '').trim().toLowerCase()
    // Primeiro a lista e o nome; depois, os servidores de entrada do domínio (pega os domínios novos dos serviços temporários).
    if (!descartavel(email, dominiosExtras) && !(await descartavelPeloMx(email, dominiosExtras, resolverMx))) return
    const ip = ipDe(req)
    if (bloquear && ip) {
      await q('INSERT INTO chua_ips_bloqueados(ip, email, motivo, em) VALUES($1,$2,$3,$4)', [ip, email.slice(0, 200), 'email_temporario', agora()]); ipsBloqueados.set(rede(ip), agora())
    }
    await q('INSERT INTO chua_acessos(conta_id, acao, ip, aparelho, em) VALUES(NULL,$1,$2,NULL,$3)', ['email_temporario', ip, agora()])
    throw new Erro(bloquear ? 403 : 400, 'email_temporario', 'Não aceitamos e-mail temporário. Use o seu e-mail de sempre.')
  }
  app.use('/treinos', express.json({ limit: '3mb', reviver: semNulo }))
  app.use(['/lps/loja/produtos', '/master/loja/produtos'], express.json({ limit: '2mb', reviver: semNulo })) // a imagem do produto vem junto
  app.use(express.json({ limit: '60kb', reviver: semNulo }))
  /** Anexo e foto vão inteiros no corpo do pedido. Passou do limite, o servidor para de ler. */
  const corpoInteiro = (req, res, max) => new Promise((ok, erro) => express.raw({ type: () => true, limit: max })(req, res, e => e ? erro(e) : ok(req.body)))
  const tipoDe = req => String(req.get('content-type') ?? '').split(';')[0].trim().toLowerCase()
  app.post('/greenn/:segredo', (req, res, next) => greenn(req, res).catch(next))

  const rota = f => (req, res, next) => f(req, res).catch(next)
  // Código que não é número nunca existe: responde 404 sem ir ao banco.
  const soNumero = (_req, _res, next, v) => next(/^\d{1,9}$/.test(v) ? undefined : new Erro(404, 'nao_encontrado', 'Não encontrado'))
  app.param('id', soNumero); app.param('membro', soNumero)
  app.get('/', (_req, res) => res.json({ ok: true, servico: 'chua' }))
  // Botão da LP: conta e leva ao arquivo, que é trocado a cada versão. Guarda os totais por dia e, por 6 meses, os IPs de cada dia;
  // quem diz se é a primeira vez (?novo=1) é o próprio navegador. Contar nunca pode impedir o download.
  app.get('/baixar', async (req, res) => {
    if (req.method === 'GET' && !ROBO.test(req.get('user-agent') ?? '')) try {
      const p = req.query.novo === '1' ? 1 : 0
      await q('INSERT INTO chua_downloads(dia, pessoas, toques) VALUES($1,$2,1) ON CONFLICT (dia) DO UPDATE SET pessoas=chua_downloads.pessoas+$2, toques=chua_downloads.toques+1', [diaDe(agora()), p])
      const ip = visitanteDe(req, await acharMeuIp())
      if (ip) await q('INSERT INTO chua_downloads_ips(dia, ip, toques, primeiro, ultimo) VALUES($1,$2,1,$3,$3) ON CONFLICT (dia, ip) DO UPDATE SET toques=chua_downloads_ips.toques+1, ultimo=$3', [diaDe(agora()), ip, agora()])
    } catch (e) { console.error('download não contado:', e.message) }
    res.redirect(302, APK)
  })
  // Parcelamento do Pro Anual: relido no checkout. Ligou ou desligou lá, a página de vendas acompanha.
  const parcelas = {}
  app.relerParcelas = async () => {
    const link = opcoes.greennLinks?.pro_anual; if (typeof link !== 'string') return
    try { parcelas.pro_anual = await lerParcelas(link, PRECOS.pro_anual, opcoes.buscarGreenn) } catch (e) { console.error('parcelas:', e.message) }
  }
  app.get('/planos', (_req, res) => res.json({ planos: vitrine(opcoes.greennLinks, parcelas) }))

  // ---------- registros de segurança (apagados sozinhos depois do prazo)
  const registrar = (req, acao, contaId = null, aparelho = null) => q('INSERT INTO chua_acessos(conta_id, acao, ip, aparelho, em) VALUES($1,$2,$3,$4,$5)', [contaId, acao, ipDe(req), aparelho, agora()])
  app.limpar = async () => {
    const t = agora()
    await q('DELETE FROM chua_acessos WHERE em<$1', [t - 183 * DIA])
    await visitas.apagarVelhos(); await fila.limpar()
    await q('DELETE FROM chua_downloads_ips WHERE dia<$1', [diaDe(t - 183 * DIA)])
    await q('DELETE FROM chua_master_acoes WHERE em<$1', [t - 366 * DIA])
    await q('DELETE FROM chua_master_sessoes WHERE expira_em<$1', [t])
    await q('DELETE FROM chua_codigos WHERE expira_em<$1', [t])
    await q('DELETE FROM chua_avisos_plano WHERE em<$1', [t - 400 * DIA])
    await q('DELETE FROM chua_travas WHERE em<$1 AND ate<$2', [t - 2 * DIA, t])
    await q('DELETE FROM chua_greenn_eventos WHERE recebido_em<$1', [t - 5 * 366 * DIA])
    await q('DELETE FROM chua_pagamentos WHERE pago_em<$1', [t - 5 * 366 * DIA])
    await q('DELETE FROM chua_consentimentos WHERE apagada_em<$1', [t - 5 * 366 * DIA])
    await q('DELETE FROM chua_midias WHERE mensagem_id IS NULL AND criada_em<$1', [t - DIA]) // anexo de mensagem que não foi enviada
    // Aviso de treino novo é recado do momento: depois de 180 dias sai do sininho.
    // Recado de treino dura 180 dias. A mensagem que o master tirou só do painel dura 1 ano no app, para os anexos não ocuparem espaço para sempre.
    for (const m of await q("SELECT id FROM chua_mensagens WHERE (origem='treino' AND criada_em<$1) OR (oculta=true AND criada_em<$2)", [t - 180 * DIA, t - 365 * DIA])) { await q('DELETE FROM chua_midias WHERE mensagem_id=$1', [m.id]); await q('DELETE FROM chua_mensagens_contas WHERE mensagem_id=$1', [m.id]); await fila.cancelar(m.id, true); await q('DELETE FROM chua_mensagens WHERE id=$1', [m.id]) }
    await q('DELETE FROM chua_regras_envios WHERE em<$1 AND regra_id NOT IN (SELECT id FROM chua_regras)', [t - 2 * DIA]) // de regra apagada
    await q('DELETE FROM chua_logins WHERE ativo=false AND criado_em<$1', [new Date(t - 183 * DIA)])
  }
  /** Esta conta já entrou por esta rede nos últimos 90 dias, no app ou no painel? */
  async function redeConhecida(id, de) {
    const desde = agora() - 90 * DIA
    return [...await q("SELECT ip FROM chua_acessos WHERE conta_id=$1 AND acao IN ('entrou','conta_criada') AND em>$2 ORDER BY id DESC LIMIT 200", [id, desde]),
      ...await q("SELECT ip FROM chua_master_acoes WHERE master_id=$1 AND acao='entrou' AND em>$2 ORDER BY id DESC LIMIT 200", [id, desde])].some(r => r.ip && rede(r.ip) === de)
  }
  /** Confere e-mail e senha com limite de tentativas por pessoa e por endereço. */
  async function conferirSenha(req, email, senha) {
    const de = redeDe(req)
    barra(`senha:${de}`, 60, 15 * 60_000); if (email.length > 200) return null
    barra(`senha:${de}:${email}`, 8, 15 * 60_000)
    const c = await um('SELECT id, senha FROM chua_contas WHERE email=$1', [email])
    // Muitas tentativas no mesmo e-mail, de vários lugares: aperta para rede desconhecida, mas não tranca o dono.
    // De onde ele já entrou antes, vale só o limite de cima. De rede nova, ainda tem 3 tentativas por hora.
    if (!limite(`senha:${email}`, 40, 15 * 60_000) && !(c && await redeConhecida(c.id, de))) { barra(`poucas:${de}:${email}`, 3, 3600_000); barra(`teto:${email}`, 300, 3600_000) }
    const ok = await confere(String(senha ?? ''), c?.senha ?? FALSA)
    if (c && ok) { limite.zerar(`senha:${de}:${email}`); limite.zerar(`poucas:${de}:${email}`); return c.id }
    await registrar(req, 'senha_errada', c?.id)
    return null
  }

  // ---------- contas
  async function novoLogin(contaId, aparelho) {
    // Um celular por vez: entrar em outro derruba o anterior.
    await q('UPDATE chua_logins SET ativo=false WHERE conta_id=$1 AND ativo=true', [contaId])
    await q('DELETE FROM chua_aparelhos WHERE conta_id=$1', [contaId])
    const token = crypto.randomBytes(32).toString('hex')
    await q('INSERT INTO chua_logins(token, conta_id, aparelho) VALUES($1,$2,$3)', [sha(token), contaId, String(aparelho ?? '').slice(0, 80)])
    return token
  }
  async function senhaOk(senha, vazada = true) {
    senha = String(senha ?? '')
    if (senha.length < 8) throw new Erro(400, 'senha_curta', 'A senha precisa ter pelo menos 8 caracteres')
    if (senha.length > 200) throw new Erro(400, 'senha_longa', 'Senha longa demais')
    if (COMUNS.has(senha.toLowerCase())) throw new Erro(400, 'senha_fraca', 'Essa senha é muito fácil de adivinhar. Escolha outra.')
    if (vazada && await opcoes.senhaVazada?.(senha)) throw new Erro(400, 'senha_vazada', 'Essa senha já apareceu em vazamentos de outros sites. Escolha outra.')
  }
  /** Menor de 18 anos: guarda o nome do responsável que autorizou. Versões antigas do app não dizem a idade. */
  const responsavelDe = b => {
    if (b?.menor !== true) return null
    const nome = String(b.responsavel ?? '').trim().slice(0, 80)
    if (nome.length < 3) throw new Erro(400, 'sem_responsavel', 'Escreva o nome do responsável')
    return nome
  }
  /**
   * Registro de tudo o que a pessoa autorizou ou retirou: só entra linha nova, nenhuma é mudada. Guarda o e-mail e o nome da hora,
   * para continuar valendo como prova se a conta for excluída (aí fica por 5 anos).
   */
  async function autorizar(req, contaId, tipo, texto, { permitiu = true, responsavel = null, por = null } = {}) {
    const c = await um('SELECT email, nome FROM chua_contas WHERE id=$1', [contaId]); if (!c) return
    const l = await um('SELECT aparelho FROM chua_logins WHERE conta_id=$1 AND ativo=true LIMIT 1', [contaId])
    await q('INSERT INTO chua_consentimentos(conta_id, versao, ip, em, responsavel, tipo, texto, permitiu, menor, email, nome, aparelho, por) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13)',
      [contaId, VERSAO_TERMOS, ipDe(req), agora(), responsavel, tipo, texto.slice(0, 400), permitiu, !!responsavel, c.email, c.nome, String(req.body?.aparelho ?? l?.aparelho ?? '').slice(0, 80) || null, por])
  }
  const aceitar = async (req, contaId) => { const responsavel = responsavelDe(req.body)
    await autorizar(req, contaId, 'termos', 'Li e aceito os termos de uso e a política de privacidade.', { responsavel })
    if (responsavel) await autorizar(req, contaId, 'responsavel', 'É menor de 18 anos e o responsável autorizou o uso do LABS Mais Basquete.', { responsavel }) }
  const consentimento = r => ({ id: r.id, conta_id: r.conta_id, em: Number(r.em), tipo: r.tipo, texto: r.texto || 'Li e aceito os termos de uso e a política de privacidade.', permitiu: r.permitiu, versao: r.versao, menor: r.menor, responsavel: r.responsavel, email: r.email, nome: r.nome, ip: r.ip, aparelho: r.aparelho, por: r.por, apagada_em: r.apagada_em == null ? null : Number(r.apagada_em) })
  const autorizacoesDe = async (onde, p) => (await q(`SELECT * FROM chua_consentimentos WHERE ${onde} ORDER BY em DESC, id DESC LIMIT 200`, p)).map(consentimento)
  /** [semSenha]: entrou com Google ou Apple; a senha guardada é um sorteio que ninguém conhece. */
  async function criarConta({ email, senha, nome, altura }, semSenha = false, master = false) {
    email = limpa(email)
    if (!emailOk(email) || email.length > 200) throw new Erro(400, 'email_invalido', 'E-mail inválido')
    if (semSenha) senha = crypto.randomBytes(32).toString('hex'); else await senhaOk(senha)
    // E-mail de master só vira conta por prepararMaster. A resposta é a mesma de um e-mail já usado, para não contar quem é master.
    if ((masters.has(email) && !master) || await um('SELECT id FROM chua_contas WHERE email=$1', [email])) throw new Erro(409, 'email_em_uso', 'Já existe uma conta com esse e-mail')
    // Google e Apple já conferiram o e-mail; o do master vem do Easypanel.
    const provado = semSenha || master
    const c = await um('INSERT INTO chua_contas(email, senha, nome, altura, sem_senha, email_confirmado_em, criada_em, vista_em) VALUES($1,$2,$3,$4,$5,$6,$7,$8) RETURNING id', [email, await hashSenha(senha), corta(nome, 40), alturaOk(altura), semSenha, provado ? agora() : null, new Date(agora()), agora()])
      .catch(async e => { if (await um('SELECT id FROM chua_contas WHERE email=$1', [email])) throw new Erro(409, 'email_em_uso', 'Já existe uma conta com esse e-mail'); throw e }) // dois cadastros no mesmo instante
    if (provado || !correio) await ligarCompras(c.id, email, 'assinou antes de criar a conta')
    if (!master) await app.enviarRegras(c.id).catch(e => console.error('mensagem automática:', e.message)) // boas-vindas na hora
    return c.id
  }
  /** Compras feitas com este e-mail que ainda não são de nenhuma conta passam para [id]. Só depois de a pessoa provar que o e-mail é dela. */
  async function ligarCompras(id, email, oQue = 'assinou antes de confirmar o e-mail') {
    const antes = await planoAgora(id)
    await q('UPDATE chua_assinaturas SET conta_id=$1 WHERE email=$2 AND conta_id IS NULL', [id, email])
    await q('UPDATE chua_pagamentos SET conta_id=$1 WHERE email=$2 AND conta_id IS NULL', [id, email])
    await anotarPlano(id, 'cliente', antes, oQue)
    await ajustarTime(id)
    for (const x of await q("SELECT t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='aceito'", [id])) await ajustarTime(x.admin_id, id)
  }
  async function confirmarEmail(id, email) {
    if (!(await um('UPDATE chua_contas SET email_confirmado_em=$2, criada_por=NULL WHERE id=$1 AND email=$3 AND email_confirmado_em IS NULL RETURNING id', [id, agora(), email]))) return
    await ligarCompras(id, email)
  }

  // ---------- códigos por e-mail: confirmar o e-mail e criar senha nova
  // O código tem 6 números, vale 15 minutos e aguenta 5 erros. Só serve junto do [pedido], que fica no celular de quem pediu:
  // outra pessoa não consegue nem tentar adivinhar nem gastar as tentativas do dono.
  const CODIGO = { minutos: 15, erros: 5 }
  const semCorreio = () => { if (!correio) throw new Erro(503, 'sem_correio', 'O envio de e-mail ainda não está ligado. Escreva para o suporte do LABS Mais Basquete.') }
  // Quem já entrou na conta conta pela conta: pedidos de fora com o e-mail dela não atrapalham.
  const limiteDaConta = (req, id) => { barra(`codigo:${redeDe(req)}`, 20, 3600_000); barra(`codigo:conta:${id}`, 5, 3600_000); barra(`codigos:conta:${id}`, 15, DIA) }
  // A cada 3 pedidos, uma espera maior: 15 minutos, 1 hora, 6 horas e, daí em diante, 24 horas. Zera depois de 2 dias sem pedir ou ao criar a senha nova.
  // Fica no banco, para valer também depois de reiniciar o servidor. Vale por rede e e-mail: quem está em outro lugar não tranca o dono.
  const ESPERA = { cada: 3, minutos: [15, 60, 360, 1440], zera: 2 * DIA }, chaveTrava = c => sha(`trava:${c}`)
  const porExtenso = ms => { const m = Math.max(1, Math.ceil(ms / 60_000)); if (m < 60) return m === 1 ? '1 minuto' : `${m} minutos`; const h = Math.ceil(m / 60); return h === 1 ? '1 hora' : `${h} horas` }
  async function travaCrescente(nome) {
    const chave = chaveTrava(nome), t = agora(), [a, b, c, d] = ESPERA.minutos.map(m => t + m * 60_000), n = ESPERA.cada
    await q('INSERT INTO chua_travas(chave, vezes, em, ate) VALUES($1,0,$2,0) ON CONFLICT (chave) DO NOTHING', [chave, t])
    // Conta e tranca num passo só: pedidos ao mesmo tempo não passam do limite.
    // Depois da quarta espera a contagem volta para o fim da terceira: a cada rodada, mais 24 horas.
    const foi = await um(`UPDATE chua_travas SET vezes=CASE WHEN em<$3 THEN 1 WHEN vezes+1>=${4 * n} THEN ${3 * n} ELSE vezes+1 END, em=$2,
      ate=CASE WHEN em<$3 THEN CAST(0 AS BIGINT) WHEN vezes+1=${n} THEN CAST($4 AS BIGINT) WHEN vezes+1=${2 * n} THEN CAST($5 AS BIGINT) WHEN vezes+1=${3 * n} THEN CAST($6 AS BIGINT) WHEN vezes+1>=${4 * n} THEN CAST($7 AS BIGINT) ELSE CAST(0 AS BIGINT) END
      WHERE chave=$1 AND ate<=$2 RETURNING vezes`, [chave, t, t - ESPERA.zera, a, b, c, d])
    if (!foi) await conferirTrava(nome, true)
  }
  /** Recusa enquanto a espera não acabou, sem contar o pedido. */
  async function conferirTrava(nome, sempre = false) {
    const t = agora(), falta = Math.max(sempre ? 1000 : 0, Number((await um('SELECT ate FROM chua_travas WHERE chave=$1', [chaveTrava(nome)]))?.ate ?? 0) - t); if (falta <= 0) return
    throw new Erro(429, 'espere', `Você já pediu o código várias vezes. Para proteger a conta, espere ${porExtenso(falta)} para pedir de novo.`, { espera: Math.ceil(falta / 1000) })
  }
  /** Sem login. Depois de muitos pedidos para o mesmo e-mail, só passa quem está numa rede onde o dono já entrou: ninguém tranca a recuperação dele. */
  async function limiteDaSenha(req, email) {
    const de = redeDe(req), trava = `senha:${de}:${email}`; barra(`codigo:${de}`, 20, 3600_000); await conferirTrava(trava)
    const hora = limite(`codigo:${email}`, 6, 3600_000), dia = limite(`codigos:${email}`, 15, DIA)
    if (!hora || !dia) { const c = await um('SELECT id FROM chua_contas WHERE email=$1', [email]); if (!c || !await redeConhecida(c.id, de)) barra(`codigo-cheio:${de}:${email}`, 0, 3600_000) }
    await travaCrescente(trava) // por último: pedido recusado pelo limite geral não gasta a vez do dono
  }
  const resumoCodigo = (pedido, codigo) => sha(`${pedido}:${codigo}`)
  async function mandarCodigo(pedido, tipo, id, email, nome) {
    const codigo = String(crypto.randomInt(1_000_000)).padStart(6, '0')
    await q('DELETE FROM chua_codigos WHERE expira_em<$1', [agora()])
    await q('INSERT INTO chua_codigos(pedido, conta_id, tipo, email, codigo, expira_em) VALUES($1,$2,$3,$4,$5,$6)', [sha(pedido), id, tipo, email, resumoCodigo(pedido, codigo), agora() + CODIGO.minutos * 60_000])
    await correio.enviar({ para: email, ...CARTAS[tipo](codigo, nome) })
  }
  /** Confere o código e o gasta. [conta]: só vale para ela. */
  async function usarCodigo(req, tipo, b, conta = null) {
    barra(`digitar:${redeDe(req)}`, 60, 15 * 60_000)
    const pedido = String(b?.pedido ?? ''), errado = () => new Erro(400, 'codigo_errado', 'Código errado ou vencido. Confira ou peça outro.')
    if (!/^[\w-]{43}$/.test(pedido)) throw errado()
    // Conta a tentativa antes de comparar, num passo só: pedidos ao mesmo tempo não ganham chances a mais.
    const x = await um('UPDATE chua_codigos SET tentativas=tentativas+1 WHERE pedido=$1 AND tipo=$2 AND tentativas<$3 AND expira_em>$4 RETURNING *', [sha(pedido), tipo, CODIGO.erros, agora()])
    if (!x || (conta && x.conta_id !== conta) || !crypto.timingSafeEqual(Buffer.from(x.codigo), Buffer.from(resumoCodigo(pedido, String(b?.codigo ?? '').replace(/\D/g, ''))))) throw errado()
    const c = await um('SELECT id, email, nome FROM chua_contas WHERE id=$1', [x.conta_id])
    if (!c || (tipo !== 'novo' && c.email !== x.email)) throw errado()
    if (!(await um('DELETE FROM chua_codigos WHERE pedido=$1 RETURNING pedido', [sha(pedido)]))) throw errado()
    return { ...c, novo: x.email }
  }
  const novoPedido = () => crypto.randomBytes(32).toString('base64url')
  const avisarTroca = (email, nome, porTecnico = false) => { correio?.enviar({ para: email, ...CARTAS.trocada(nome, porTecnico) }).catch(e => falhaCorreio(e)) }
  /** Conta nova: sai depois da resposta, e uma falha no envio não atrapalha o cadastro. No máximo 2 por dia para o mesmo e-mail (criar, apagar e criar de novo). */
  const avisarCriada = (email, porTecnico = false, nome = '') => { email = limpa(email); if (correio && limite(`criada:${email}`, 2, DIA)) correio.enviar({ para: email, ...CARTAS.criada(porTecnico, nome) }).catch(e => falhaCorreio(e)) }
  /** O que deu errado no último envio, para o master ver no painel. Sem o endereço de quem ia receber. */
  let correioErro = null
  const falhaCorreio = e => { correioErro = { em: agora(), texto: String(e.message).slice(0, 200) }; console.error('e-mail:', e.message) }
  /** Manda uma carta uma vez só por [chave], também com dois servidores no ar durante o Deploy. Se o envio falhar, a chave volta e a próxima passada tenta de novo. */
  async function mandarUmaVez(chave, para, carta) {
    if (!correio) return null
    const vez = crypto.randomUUID(); await q('INSERT INTO chua_avisos_plano(chave, vez, em) VALUES($1,$2,$3) ON CONFLICT (chave) DO NOTHING', [chave, vez, agora()])
    if ((await um('SELECT vez FROM chua_avisos_plano WHERE chave=$1', [chave]))?.vez !== vez) return null // outra passada já cuidou desta
    try { await correio.enviar({ para, ...carta }); return true } catch (e) { falhaCorreio(e); await q('DELETE FROM chua_avisos_plano WHERE chave=$1', [chave]); return false }
  }
  /** Carta de compra: se o correio falhar, tenta de novo daqui a 10 minutos, 1 hora e 6 horas. */
  async function mandarInsistindo(chave, para, carta, esperas = [10, 60, 360]) {
    if (await mandarUmaVez(chave, para, carta) !== false || !esperas.length) return
    setTimeout(() => mandarInsistindo(chave, para, carta, esperas.slice(1)).catch(e => console.error('carta:', e.message)), esperas[0] * 60_000).unref()
  }
  /**
   * Passa por todas as contas com plano e avisa quem vence amanhã, hoje ou venceu há 1, 2 ou 3 dias: uma carta por dia. Rodar de novo no mesmo dia não repete.
   * No quarto dia não há o que fazer aqui: vigente() já responde grátis.
   */
  app.avisarVencimentos = async () => {
    const r = { contas: 0, enviados: 0, falhas: 0 }; if (!correio) return r
    const t = agora(), donos = await q('SELECT DISTINCT conta_id FROM chua_assinaturas WHERE conta_id IS NOT NULL AND vence_em>$1 AND vence_em<$2', [t - 6 * DIA, t + 3 * DIA])
    for (const { conta_id } of donos) { try {
      r.contas++; const x = avisoDeVencimento(await assinaturasDe(conta_id), t); if (!x) continue
      const c = await um('SELECT email, nome FROM chua_contas WHERE id=$1', [conta_id]); if (!c) continue
      const { a, dias } = x, p = PLANOS[a.plano]
      const foi = await mandarUmaVez(`vence:${a.codigo}:${diaDe(a.vence_em)}:${dias}`, c.email, CARTAS.vencimento({ nome: c.nome, plano: p.nome, time: p.tipo === 'TEAM', vence: Number(a.vence_em), dias, acaba: !!p.vip || a.status === 'cancelada', semCobranca: a.codigo.startsWith('manual:') }))
      if (foi) r.enviados++; else if (foi === false) r.falhas++
    } catch (e) { r.falhas++; console.error('aviso de vencimento:', e.message) } }
    return r
  }
  /** Chamada de tempos em tempos: das 6h às 21h de Brasília, faz a varredura do dia uma vez. Se o servidor estava fora do ar às 6h, faz quando voltar. Falha de envio: tenta mais duas vezes em seguida e, depois, uma por hora. */
  let varrido = { dia: 0, vezes: 0, pronto: false, proxima: 0 }, varrendo = false
  app.varreduraDoDia = async () => {
    const t = agora(), dia = diaDe(t), hora = horaDe(t); if (varrendo || hora < 6 || hora > 21) return null
    if (varrido.dia !== dia) varrido = { dia, vezes: 0, pronto: false, proxima: 0 }
    if (varrido.pronto || t < varrido.proxima) return null
    varrendo = true; if (++varrido.vezes >= 3) varrido.proxima = t + 3600_000
    try { const r = await app.avisarVencimentos(); varrido.pronto = !r.falhas; console.log(`Vencimentos: ${r.contas} conta(s) conferida(s), ${r.enviados} aviso(s) enviado(s)${r.falhas ? `, ${r.falhas} falha(s)` : ''}`); return r } finally { varrendo = false }
  }
  const visualOk = v => v == null ? null : String(v).slice(0, 500)
  const alturaOk = a => Math.min(250, Math.max(80, parseInt(a) || 170))

  app.post('/contas', rota(async (req, res) => {
    barra(`contas:${redeDe(req)}`, 30, 3600_000); await podeCriarConta(req); await semTemporario(req, req.body?.email); responsavelDe(req.body)
    const id = await criarConta(req.body ?? {}).catch(e => { if (e.codigo === 'email_em_uso') barra(`existe:${redeDe(req)}`, 10, 3600_000); throw e })
    if (req.body.aceite === true) await aceitar(req, id)
    await registrar(req, 'conta_criada', id, String(req.body.aparelho ?? '').slice(0, 80))
    res.status(201).json({ token: await novoLogin(id, req.body.aparelho), conta: await eu(id) }); avisarCriada(req.body.email, false, req.body.nome)
  }))
  app.post('/entrar', rota(async (req, res) => {
    const id = await conferirSenha(req, limpa(req.body?.email), req.body?.senha)
    if (!id) throw new Erro(401, 'senha_errada', 'E-mail ou senha errados')
    await registrar(req, 'entrou', id, String(req.body.aparelho ?? '').slice(0, 80))
    res.json({ token: await novoLogin(id, req.body.aparelho), conta: await eu(id) })
  }))

  // ---------- esqueci a senha
  app.post('/senha/esqueci', rota(async (req, res) => {
    semCorreio(); const email = limpa(req.body?.email)
    if (!emailOk(email) || email.length > 200) throw new Erro(400, 'email_invalido', 'E-mail inválido')
    await limiteDaSenha(req, email); const pedido = novoPedido()
    // A resposta sai antes de procurar a conta: é igual, e no mesmo tempo, para e-mail com e sem conta.
    res.json({ pedido })
    // A senha do master só muda no Easypanel.
    if (masters.has(email)) return
    const c = await um('SELECT id, nome FROM chua_contas WHERE email=$1', [email]).catch(() => null)
    if (c) await mandarCodigo(pedido, 'senha', c.id, email, c.nome).catch(falhaCorreio)
  }))
  app.post('/senha/nova', rota(async (req, res) => {
    semCorreio(); const b = req.body ?? {}
    barra(`nova:${redeDe(req)}`, 60, 15 * 60_000); await senhaOk(b.nova) // antes de gastar o código
    const c = await usarCodigo(req, 'senha', b), aparelho = String(b.aparelho ?? '').slice(0, 80)
    await q('UPDATE chua_contas SET senha=$2, sem_senha=false, criada_por=NULL WHERE id=$1', [c.id, await hashSenha(String(b.nova))])
    await q('DELETE FROM chua_travas WHERE chave=$1', [chaveTrava(`senha:${redeDe(req)}:${c.email}`)])
    await q('DELETE FROM chua_codigos WHERE conta_id=$1', [c.id])
    await q('DELETE FROM chua_master_sessoes WHERE conta_id=$1', [c.id])
    await confirmarEmail(c.id, c.email) // o código chegou no e-mail: ele é da pessoa
    await registrar(req, 'recuperou_senha', c.id, aparelho); avisarTroca(c.email, c.nome)
    res.json({ token: await novoLogin(c.id, aparelho), conta: await eu(c.id) })
  }))

  // ---------- entrar com Google ou Apple
  /** Bilhetes já conferidos, esperando o app buscar: código → quem é, com o desafio do app que pediu. Valem 10 minutos. */
  const bilhetes = new Map()
  const guardarBilhete = (quem, desafio) => { const t = agora(); for (const [k, v] of bilhetes) if (v.ate < t) bilhetes.delete(k)
    if (bilhetes.size >= 5000) bilhetes.delete(bilhetes.keys().next().value)
    const codigo = crypto.randomBytes(24).toString('base64url'); bilhetes.set(codigo, { quem, desafio, ate: t + 10 * 60_000 }); return codigo }
  /** Página que devolve a pessoa ao app. O botão fica para o navegador que não volta sozinho. */
  const voltarAoApp = (res, consulta) => { const nonce = crypto.randomBytes(16).toString('base64'), link = `chua://entrar?${new URLSearchParams(consulta)}`
    res.type('html').set('Content-Security-Policy', `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`)
      .send(`<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>LABS Mais Basquete</title><style>body{margin:0;min-height:100vh;display:grid;place-content:center;justify-items:center;gap:20px;background:#0d0e10;color:#f2f3f5;font:17px system-ui,sans-serif}a{background:#ff6a1a;color:#14161a;font-weight:650;text-decoration:none;padding:15px 26px;border-radius:12px}</style><p>Voltando para o LABS Mais Basquete…</p><a href="${link}">Abrir o LABS Mais Basquete</a><script nonce="${nonce}">location.href=${JSON.stringify(link)}</script></html>`) }
  app.get('/entrar/opcoes', (_req, res) => res.json({ ...identidade.opcoes(), correio: !!correio }))
  app.get('/entrar/:provedor/ir', rota(async (req, res) => {
    barra(`ir:${redeDe(req)}`, 60, 15 * 60_000)
    if (!identidade.ligado(req.params.provedor)) throw new Erro(404, 'nao_ligado', 'Essa forma de entrar não está ligada')
    const d = String(req.query.desafio ?? ''); if (!DESAFIO.test(d)) throw new Erro(400, 'desafio_invalido', 'Abra pelo app')
    res.redirect(302, identidade.ir(req.params.provedor, d))
  }))
  app.post('/entrar/:provedor/volta', express.urlencoded({ extended: false, limit: '20kb', parameterLimit: 20 }), rota(async (req, res) => {
    const p = req.params.provedor, d = String(req.body?.state ?? ''); barra(`volta:${redeDe(req)}`, 60, 15 * 60_000)
    if (!identidade.ligado(p) || !DESAFIO.test(d) || req.body.error) return voltarAoApp(res, { erro: req.body?.error ? 'cancelado' : 'invalido' })
    const quem = await identidade.conferir(p, req.body.id_token, d).catch(e => { console.error(`entrar com ${p}:`, e.message); return null })
    if (!quem) return voltarAoApp(res, { erro: 'invalido' })
    // A Apple manda o nome só na primeira vez, fora do bilhete: serve de sugestão.
    if (p === 'apple') try { const n = JSON.parse(String(req.body.user ?? '{}')).name ?? {}; quem.nome = `${n.firstName ?? ''} ${n.lastName ?? ''}`.trim().slice(0, 40) } catch {}
    voltarAoApp(res, { codigo: guardarBilhete(quem, d) })
  }))
  // O app troca o código pelo login. Só o celular que começou tem o segredo do desafio.
  app.post('/entrar/conta', rota(async (req, res) => {
    barra(`trocar:${redeDe(req)}`, 60, 15 * 60_000); const b = req.body ?? {}, codigo = String(b.codigo ?? ''), x = bilhetes.get(codigo)
    if (!x || x.ate < agora() || crypto.createHash('sha256').update(String(b.segredo ?? '')).digest('base64url') !== x.desafio) throw new Erro(401, 'bilhete_vencido', 'O tempo para entrar acabou. Tente de novo.')
    const { provedor, sub, email, nome } = x.quem, chave = `${provedor}:${sub}`, aparelho = String(b.aparelho ?? '').slice(0, 80)
    let id = (await um('SELECT conta_id FROM chua_identidades WHERE chave=$1', [chave]))?.conta_id, novo = false
    if (!id) {
      const ja = await um('SELECT id FROM chua_contas WHERE email=$1', [email])
      if (ja) {
        // Já existe conta com esse e-mail, feita com senha, e nós nunca conferimos quem a criou: a senha dela prova que é a mesma pessoa.
        if (!b.senha) throw new Erro(409, 'pede_senha', email)
        id = await conferirSenha(req, email, b.senha); if (!id) throw new Erro(401, 'senha_errada', 'Senha errada')
      } else {
        if (b.aceite !== true) return res.json({ conta_nova: true, email, nome })
        if (masters.has(email)) throw new Erro(400, 'conta_master', 'A conta master é criada no painel')
        barra(`contas:${redeDe(req)}`, 30, 3600_000); await podeCriarConta(req); await semTemporario(req, email); responsavelDe(b)
        id = await criarConta({ email, nome: b.nome || nome, altura: b.altura }, true); await aceitar(req, id); novo = true
      }
      await q('INSERT INTO chua_identidades(chave, conta_id, em) VALUES($1,$2,$3)', [chave, id, agora()])
      const marca = provedor === 'google' ? 'Google' : 'Apple'; await autorizar(req, id, provedor, `Entrar no LABS Mais Basquete com a conta ${marca}: a ${marca} informa o nome e o e-mail.`)
    }
    bilhetes.delete(codigo); await confirmarEmail(id, email) // só marca se o e-mail da conta for o que o Google ou a Apple conferiu
    await registrar(req, novo ? 'conta_criada' : 'entrou', id, aparelho)
    res.status(novo ? 201 : 200).json({ token: await novoLogin(id, aparelho), conta: await eu(id) }); if (novo) avisarCriada(email)
  }))

  /** Apaga a conta, o time dela e os treinos. O registro dos pagamentos fica, pelo prazo fiscal, sem ligação com a conta. */
  // ---------- histórico do plano: o que mudou, quando e por quem (cliente, master ou greenn)
  const planoAgora = async id => resumo(await planoProprio(id), agora())
  /** Compara o plano de agora com o de [antes]. Nada mudou: não anota, a não ser que [sempre]. [oQue] recebe antes e depois. */
  async function anotarPlano(id, quem, antes, oQue, sempre = false) {
    const d = await planoAgora(id)
    if (!sempre && antes.nome === d.nome && antes.vagas === d.vagas && antes.vence_em === d.vence_em) return
    await q('INSERT INTO chua_mudancas_plano(conta_id, quem, o_que, de, de_vagas, para, para_vagas, vence_em, em) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9)',
      [id, quem, typeof oQue === 'function' ? oQue(antes, d) : oQue, antes.nome, antes.vagas, d.nome, d.vagas, d.vence_em || null, agora()])
  }
  const peloMaster = (a, d) => d.tipo === 'FREE' ? 'tirou o plano' : a.tipo === 'FREE' ? 'deu o plano' : a.nome !== d.nome ? 'trocou o plano' : a.vagas !== d.vagas ? 'mudou as vagas' : 'mudou a validade'
  async function mudancasDe(id) {
    const l = (await q('SELECT * FROM chua_mudancas_plano WHERE conta_id=$1 ORDER BY em DESC, id DESC LIMIT 100', [id])).map(r => ({ em: Number(r.em), quem: r.quem, o_que: r.o_que, de: r.de, de_vagas: r.de_vagas, para: r.para, para_vagas: r.para_vagas, vence_em: r.vence_em == null ? null : Number(r.vence_em) }))
    // Vencer não é um aviso que chega: sai da última mudança, se o prazo e a carência já passaram.
    const u = l[0], fim = u?.vence_em ? resumo({ plano: /^VIP/.test(u.para) ? 'vip' : 'pro_mensal', vagas: 1, vence_em: u.vence_em }, agora()).carencia_ate : 0
    if (fim && fim < agora() && (await planoAgora(id)).tipo === 'FREE') l.unshift({ em: fim, quem: 'sistema', o_que: 'venceu', de: u.para, de_vagas: u.para_vagas, para: 'Grátis', para_vagas: 1, vence_em: null })
    return l
  }

  async function apagarConta(id) {
    const t = await timeDe(id)
    if (t) {
      for (const p of await q('SELECT id FROM chua_planos_treino WHERE time_id=$1', [t.id])) await q('DELETE FROM chua_planos_treino_atletas WHERE plano_id=$1', [p.id])
      await q('DELETE FROM chua_planos_treino WHERE time_id=$1', [t.id])
      // Atleta sem conta própria só existe neste time: os treinos dele saem junto.
      for (const m of await q('SELECT id FROM chua_membros WHERE time_id=$1', [t.id])) await q('DELETE FROM chua_treinos WHERE membro_id=$1 AND conta_id IS NULL', [m.id]).then(() => soltarTreinos(m.id))
      await q('DELETE FROM chua_membros WHERE time_id=$1', [t.id])
      await q('DELETE FROM chua_times WHERE id=$1', [t.id])
    }
    // Treinos lançados por esta conta para atletas sem conta, mesmo os que já tinham saído do time: não sobra dono para eles.
    await q('DELETE FROM chua_treinos WHERE enviado_por=$1 AND conta_id IS NULL', [id])
    for (const m of await q('SELECT id FROM chua_membros WHERE conta_id=$1', [id])) await q('DELETE FROM chua_planos_treino_atletas WHERE membro_id=$1', [m.id])
    await q('DELETE FROM chua_planos_treino WHERE dono_id=$1', [id])
    // O uso grátis do aparelho fica pelos 8 dias, sem ligação com a conta: excluir e criar outra não recomeça a semana.
    await q('DELETE FROM chua_usos WHERE conta_id=$1 AND aparelho IS NULL', [id]); await q('UPDATE chua_usos SET conta_id=NULL WHERE conta_id=$1', [id])
    for (const tabela of ['chua_codigos', 'chua_fotos', 'chua_vozes_uso', 'chua_identidades', 'chua_aparelhos', 'chua_mensagens_contas', 'chua_emails_fila', 'chua_regras_envios', 'chua_mudancas_plano', 'chua_membros', 'chua_treinos', 'chua_logins', 'chua_master_sessoes', 'chua_master_2fa']) await q(`DELETE FROM ${tabela} WHERE conta_id=$1`, [id])
    await q('UPDATE chua_consentimentos SET conta_id=NULL, apagada_em=$2 WHERE conta_id=$1', [id, agora()])
    // Plano dado pelo master é da pessoa: acaba com a conta. O comprado fica pelo e-mail, para quem pagou poder voltar.
    await q("DELETE FROM chua_assinaturas WHERE conta_id=$1 AND (codigo LIKE 'vip:%' OR codigo LIKE 'manual:%')", [id])
    for (const tabela of ['chua_assinaturas', 'chua_pagamentos', 'chua_acessos']) await q(`UPDATE ${tabela} SET conta_id=NULL WHERE conta_id=$1`, [id])
    await q('DELETE FROM chua_contas WHERE id=$1', [id])
  }

  // ---------- master: página e rotas para ver e administrar todas as contas.
  // Quem é master vem da variável MASTER_EMAILS (nunca do banco nem do app). A sessão do master
  // é separada da do celular: entrar aqui não derruba o celular.
  // Mesma página e rotas em /master e em /lps (o site chua.maisbasquete.com.br/lps encaminha para cá).
  const painel = express.Router(); painel.param('id', soNumero)
  painel.get('/', (_req, res) => {
    const nonce = crypto.randomBytes(16).toString('base64')
    res.type('html').set('Content-Security-Policy', `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'unsafe-inline'; connect-src 'self'; img-src blob:; media-src blob:; frame-src 'self' https://labs.maisbasquete.com.br; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`)
      .send(PAGINA_MASTER.replaceAll('<script>', `<script nonce="${nonce}">`))
  })
  painel.post('/entrar', rota(async (req, res) => {
    const email = limpa(req.body?.email), senha = req.body?.senha
    if (!masters.size) throw new Erro(503, 'sem_master_configurado', 'O servidor está sem MASTER_EMAILS. Confira a variável no Easypanel, salve e faça o Deploy.')
    // Entrar nunca cria conta: a do master nasce de MASTER_SENHA, que só quem tem acesso ao Easypanel define.
    const id = await conferirSenha(req, email, senha)
    if (!id || !masters.has(email)) throw new Erro(401, 'senha_errada', 'E-mail ou senha errados, ou conta sem acesso master')
    const f = await um('SELECT * FROM chua_master_2fa WHERE conta_id=$1 AND ativo=true', [id])
    if (f) {
      if (!req.body?.codigo) throw new Erro(401, 'pede_codigo', 'Digite o código do aplicativo autenticador')
      barra(`codigo:${id}`, 10, 15 * 60_000)
      const passo = passoTotp(f.segredo, req.body.codigo, agora())
      if (!passo || passo <= Number(f.ultimo_passo)) throw new Erro(401, 'codigo_errado', 'Código errado ou já usado')
      await q('UPDATE chua_master_2fa SET ultimo_passo=$2 WHERE conta_id=$1', [id, passo])
    }
    const token = crypto.randomBytes(32).toString('hex')
    await q('INSERT INTO chua_master_sessoes(token, conta_id, expira_em) VALUES($1,$2,$3)', [sha(token), id, agora() + 12 * 3600_000])
    req.master = id; await anotar(req, 'entrou')
    res.json({ token, email })
  }))
  // Verificação em duas etapas do master (aplicativo autenticador).
  painel.post('/2fa/novo', (req, res, next) => master(async (req, res) => {
    if (await um('SELECT conta_id FROM chua_master_2fa WHERE conta_id=$1 AND ativo=true', [req.master])) throw new Erro(409, 'ja_ativo', 'A verificação em duas etapas já está ligada')
    const segredo = novoSegredo()
    await q('DELETE FROM chua_master_2fa WHERE conta_id=$1', [req.master])
    await q('INSERT INTO chua_master_2fa(conta_id, segredo) VALUES($1,$2)', [req.master, segredo])
    res.json({ segredo, link: `otpauth://totp/LABS%20Mais%20Basquete%20Master?secret=${segredo}&issuer=LABS%20Mais%20Basquete` })
  })(req, res, next))
  painel.post('/2fa/ligar', (req, res, next) => master(async (req, res) => {
    barra(`codigo:${req.master}`, 10, 15 * 60_000)
    const f = await um('SELECT * FROM chua_master_2fa WHERE conta_id=$1', [req.master])
    const passo = f && passoTotp(f.segredo, req.body?.codigo, agora())
    if (!passo) throw new Erro(400, 'codigo_errado', 'Código errado. Confira a hora do celular e tente de novo.')
    await q('UPDATE chua_master_2fa SET ativo=true, ultimo_passo=$2 WHERE conta_id=$1', [req.master, passo])
    await anotar(req, 'ligou_2fa'); res.json({ ok: true })
  })(req, res, next))
  /** Toda ação do master fica registrada. */
  const anotar = (req, acao, alvo = null) => q('INSERT INTO chua_master_acoes(master_id, acao, alvo, ip, em) VALUES($1,$2,$3,$4,$5)', [req.master, acao, alvo, ipDe(req), agora()])
  const master = rota => (req, res, next) => (async () => {
    const t = (req.get('authorization') ?? '').replace(/^Bearer /, '')
    const s = t && await um('SELECT m.conta_id, c.email FROM chua_master_sessoes m JOIN chua_contas c ON c.id=m.conta_id WHERE m.token=$1 AND m.expira_em>$2', [sha(t), agora()])
    if (!s || !masters.has(s.email)) throw new Erro(401, 'sem_master', 'Entre como master')
    req.master = s.conta_id
    await rota(req, res)
  })().catch(next)
  painel.post('/sair', master(async (req, res) => {
    await q('DELETE FROM chua_master_sessoes WHERE token=$1', [sha((req.get('authorization') ?? '').replace(/^Bearer /, ''))])
    res.json({ ok: true })
  }))
  /** Treinos da conta e, se ela tem um time, dos atletas dele. $1 conta, $2 time (0 sem time). */
  const DO_TIME = '(conta_id=$1 OR membro_id IN (SELECT id FROM chua_membros WHERE time_id=$2))'
  async function contaMaster(c) {
    const plano = await planoDaConta(c.id)
    const login = await um('SELECT aparelho, criado_em FROM chua_logins WHERE conta_id=$1 AND ativo=true ORDER BY criado_em DESC LIMIT 1', [c.id])
    const entrou = await um('SELECT criado_em FROM chua_logins WHERE conta_id=$1 ORDER BY criado_em DESC LIMIT 1', [c.id])
    const t = await timeDe(c.id)
    const ms = t ? await q('SELECT ativo, convite FROM chua_membros WHERE time_id=$1', [t.id]) : []
    const atletas = ms.length; const dentro = ms.filter(m => m.convite === 'aceito')
    // Conta de time: os jogadores são os atletas. Conta individual: um só, o dono.
    const daqui = plano.tipo === 'TEAM' || dentro.length > 0
    const tr = await um(`SELECT COUNT(*)::int AS n, MAX(inicio) AS ultimo FROM chua_treinos WHERE ${DO_TIME}`, [c.id, t?.id ?? 0])
    const times = await q("SELECT t.nome, m.ativo, m.convite FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1", [c.id])
    return { id: c.id, email: c.email, nome: c.nome, criada_em: c.criada_em, ultimo_acesso: Math.max(Number(c.usou_em ?? 0), entrou ? new Date(entrou.criado_em).getTime() : 0) || null, plano, treinos: tr?.n ?? 0, ultimo_treino: tr?.ultimo ? Number(tr.ultimo) : null,
      jogadores: daqui ? dentro.length : 1, inativos: daqui ? dentro.filter(m => !m.ativo).length : 0,
      foto: await fotoDe(c.id), celular: login ? login.aparelho || 'celular' : null, time: t ? { nome: t.nome, atletas } : null, times, master: masters.has(c.email), raiox: !!c.raiox, show_drible: !!c.show_drible, um_contra_um: !!c.um_contra_um }
  }
  painel.get('/contas', master(async (req, res) => {
    const busca = limpa(req.query.busca), filtro = String(req.query.filtro ?? ''), POR = 20
    const todas = await q('SELECT id, email, nome, criada_em, raiox, show_drible, um_contra_um, usou_em FROM chua_contas ORDER BY id DESC'), achadas = todas.filter(c => !busca || c.email.toLowerCase().includes(busca) || c.nome.toLowerCase().includes(busca))
    const grupos = await gruposDasContas(), no = f => achadas.filter(c => !f || grupos(c.id).includes(f)), l = no(filtro)
    const paginas = Math.max(1, Math.ceil(l.length / POR)), pagina = Math.min(paginas, Math.max(1, parseInt(req.query.pagina) || 1)) // só as contas da página são lidas por inteiro
    res.json({ total: todas.length, encontradas: l.length, pagina, paginas, numeros: Object.fromEntries(['', 'FREE', 'PRO', 'TEAM', 'ATLETA'].map(f => [f, no(f).length])), contas: await Promise.all(l.slice((pagina - 1) * POR, pagina * POR).map(contaMaster)) })
  }))
  /** Em que filtros da lista cada conta entra: o plano próprio (quem treina pelo plano do time não é Grátis) e ATLETA para quem está ou foi convidado para um time. */
  async function gruposDasContas() {
    const t = agora(), ass = new Map(); for (const a of await q('SELECT * FROM chua_assinaturas WHERE conta_id IS NOT NULL')) ass.set(a.conta_id, [...(ass.get(a.conta_id) ?? []), a])
    const tipo = id => { const v = vigente(ass.get(id) ?? [], t); return v ? PLANOS[v.plano].tipo : null }, atletas = new Set(), pagos = new Set()
    for (const m of await q('SELECT m.conta_id, m.convite, m.ativo, t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id IS NOT NULL')) { atletas.add(m.conta_id); if (m.convite === 'aceito' && m.ativo && tipo(m.admin_id) === 'TEAM') pagos.add(m.conta_id) }
    return id => [tipo(id) ?? (pagos.has(id) ? null : 'FREE'), atletas.has(id) ? 'ATLETA' : null].filter(Boolean)
  }
  const contaOu404 = async id => { const c = await um('SELECT id, email, nome, criada_em, raiox, show_drible, um_contra_um, usou_em FROM chua_contas WHERE id=$1', [id]); if (!c) throw new Erro(404, 'sem_conta', 'Conta não encontrada'); return c }
  painel.get('/contas/:id', master(async (req, res) => {
    const c = await contaOu404(req.params.id)
    const assinaturas = (await assinaturasDe(c.id)).map(a => ({ id: a.id, origem: a.codigo.startsWith('vip:') ? 'vip' : a.codigo.startsWith('manual:') ? 'manual' : 'greenn', plano: a.plano, vagas: a.vagas, status: a.status, vence_em: Number(a.vence_em) }))
    const t = await timeDe(c.id)
    const membros = t ? await Promise.all((await membrosDoTime(t.id)).map(membroPublico)) : []
    const ultimos_treinos = (await q(`SELECT id, exercicio, inicio, cestas, total, pontos, plano_titulo, plano_total, rodada, membro_id FROM chua_treinos WHERE ${DO_TIME} ORDER BY inicio DESC LIMIT 30`, [c.id, t?.id ?? 0])).map(({ membro_id, ...r }) => ({ ...r, inicio: Number(r.inicio), atleta: membros.find(m => m.id === membro_id)?.nome ?? null }))
    res.json({ ...(await contaMaster(c)), assinaturas, membros, ultimos_treinos, pagamentos: await pagamentosDe(c.id), autorizacoes: await autorizacoesDe('conta_id=$1', [c.id]), mudancas: await mudancasDe(c.id) })
  }))
  // Um jogador do time: cadastro, números e treinos dele, tenha conta própria ou não.
  painel.get('/membros/:id', master(async (req, res) => {
    const m = await um('SELECT m.*, t.nome AS time, t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.id=$1', [parseInt(req.params.id) || 0])
    if (!m) throw new Erro(404, 'sem_jogador', 'Jogador não encontrado')
    const dele = '(membro_id=$1 OR conta_id=$2)', quem = [m.id, m.conta_id ?? 0]
    const n = await um(`SELECT COUNT(*)::int AS treinos, COALESCE(SUM(cestas),0)::int AS cestas, COALESCE(SUM(total),0)::int AS arremessos, COALESCE(SUM(segundos),0)::int AS segundos FROM chua_treinos WHERE ${dele}`, quem)
    const ultimos_treinos = (await q(`SELECT id, exercicio, inicio, cestas, total, pontos, plano_titulo, plano_total, rodada FROM chua_treinos WHERE ${dele} ORDER BY inicio DESC LIMIT 30`, quem)).map(r => ({ ...r, inicio: Number(r.inicio) }))
    const { visual, ...p } = await membroPublico({ ...m, paga: m.conta_id ? pagaSozinho(await assinaturasDe(m.conta_id), agora()) : false })
    res.json({ ...p, conta_id: m.conta_id, time: m.time, admin_id: m.admin_id, desde: Number(m.criado_em), ...n, ultimos_treinos })
  }))
  // Dar um plano sem passar pela Greenn (cortesia, teste, acerto). dias=0 tira o plano manual.
  painel.post('/contas/:id/plano', master(async (req, res) => {
    const c = await contaOu404(req.params.id); const b = req.body ?? {}
    const chave = `manual:${c.id}`, antes = await planoAgora(c.id)
    await anotar(req, b.plano ? `deu_plano ${String(b.plano).slice(0, 20)} ${parseInt(b.dias) || 30} dias` : 'tirou_plano', c.id)
    if (!b.plano) {
      await q("UPDATE chua_assinaturas SET vence_em=$2, status='removida' WHERE codigo=$1", [chave, agora() - 4 * DIA])
    } else {
      if (!PLANOS[b.plano] || PLANOS[b.plano].vip) throw new Erro(400, 'plano_invalido', 'Plano inválido')
      const dias = Math.min(3650, Math.max(1, parseInt(b.dias) || 30))
      await q(`INSERT INTO chua_assinaturas(codigo, email, conta_id, plano, vagas, status, vence_em) VALUES($1,$2,$3,$4,$5,'manual',$6)
               ON CONFLICT (codigo) DO UPDATE SET plano=EXCLUDED.plano, vagas=EXCLUDED.vagas, status='manual', vence_em=EXCLUDED.vence_em, atualizada_em=now()`,
        [chave, c.email, c.id, b.plano, Math.max(1, Math.min(500, parseInt(b.vagas) || 1)), agora() + dias * DIA])
      await registrarPagamento({ chave: `manual:${c.id}:${agora()}`, conta_id: c.id, email: c.email, assinatura: chave, evento: 'cortesia', plano: b.plano,
        vagas: PLANOS[b.plano].tipo === 'TEAM' ? Math.max(1, parseInt(b.vagas) || 1) : 1, valor: 0, status: `cortesia de ${dias} dias`, origem: 'manual', em: agora() })
    }
    await anotarPlano(c.id, 'master', antes, peloMaster)
    await reajustar(c.id)
    res.json(await contaMaster(c))
  }))
  // Corrigir os dados da conta. Trocar o e-mail muda o login da pessoa.
  painel.patch('/contas/:id', master(async (req, res) => {
    const c = await contaOu404(req.params.id); const b = req.body ?? {}
    const email = b.email == null ? c.email : limpa(b.email)
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) throw new Erro(400, 'email_invalido', 'E-mail inválido')
    if (email !== c.email) {
      if (masters.has(c.email) || masters.has(email)) throw new Erro(400, 'conta_master', 'O e-mail de uma conta master muda em MASTER_EMAILS')
      if (await um('SELECT id FROM chua_contas WHERE email=$1', [email])) throw new Erro(409, 'email_em_uso', 'Já existe uma conta com esse e-mail')
    }
    await q('UPDATE chua_contas SET email=$2, nome=$3 WHERE id=$1', [c.id, email, corta(b.nome, 40).trim() || c.nome])
    if (email !== c.email) { await q('UPDATE chua_contas SET email_confirmado_em=NULL WHERE id=$1', [c.id]); await q('DELETE FROM chua_codigos WHERE conta_id=$1', [c.id]) }
    await anotar(req, 'editou_conta', c.id); res.json(await contaMaster(await contaOu404(c.id)))
  }))
  // Define o plano que vale: troca qualquer outro. plano 'gratis' encerra todos. Não muda a cobrança na Greenn.
  const prazo = v => { const n = Number(v); if (!Number.isFinite(n) || n < Date.UTC(2020, 0) || n > agora() + 3660 * DIA) throw new Erro(400, 'data_invalida', 'Data inválida'); return Math.round(n) }
  const vagasOk = (plano, v) => PLANOS[plano]?.tipo === 'TEAM' ? Math.max(1, Math.min(500, parseInt(v) || 1)) : 1
  painel.put('/contas/:id/plano', master(async (req, res) => {
    const c = await contaOu404(req.params.id); const b = req.body ?? {}
    if (b.plano !== 'gratis' && !PLANOS[b.plano]) throw new Erro(400, 'plano_invalido', 'Plano inválido')
    if (PLANOS[b.plano]?.vip) return res.json(await darVip(req, c, b))
    const vence = b.plano === 'gratis' ? null : prazo(b.vence_em), antes = await planoAgora(c.id)
    await q("UPDATE chua_assinaturas SET status='encerrada pelo master', vence_em=$2, atualizada_em=now() WHERE conta_id=$1 AND vence_em>$2", [c.id, agora() - 4 * DIA])
    if (vence) await q(`INSERT INTO chua_assinaturas(codigo, email, conta_id, plano, vagas, status, vence_em) VALUES($1,$2,$3,$4,$5,'manual',$6)
        ON CONFLICT (codigo) DO UPDATE SET plano=EXCLUDED.plano, vagas=EXCLUDED.vagas, status='manual', vence_em=EXCLUDED.vence_em, atualizada_em=now()`, [`manual:${c.id}`, c.email, c.id, b.plano, vagasOk(b.plano, b.vagas), vence])
    await anotar(req, `definiu_plano ${b.plano}${vence ? ' até ' + new Date(vence).toISOString().slice(0, 10) : ''}`, c.id)
    await anotarPlano(c.id, 'master', antes, peloMaster)
    await reajustar(c.id); res.json(await contaMaster(c))
  }))
  // VIP: por dias, meses, anos ou para sempre. Fica ao lado do plano que a pessoa já tinha, que volta a valer quando o VIP acaba.
  async function darVip(req, c, b) {
    const vence = fimDoVip(agora(), b.quantidade, b.unidade)
    if (!vence) throw new Erro(400, 'validade_invalida', 'Escolha por quanto tempo o VIP vale')
    const vagas = vagasOk(b.plano, b.vagas), antes = await planoAgora(c.id)
    await q(`INSERT INTO chua_assinaturas(codigo, email, conta_id, plano, vagas, status, vence_em) VALUES($1,$2,$3,$4,$5,'vip',$6)
        ON CONFLICT (codigo) DO UPDATE SET plano=EXCLUDED.plano, vagas=EXCLUDED.vagas, status='vip', vence_em=EXCLUDED.vence_em, atualizada_em=now()`, [`vip:${c.id}`, c.email, c.id, b.plano, vagas, vence])
    await anotar(req, `deu_vip ${b.plano} ${vence >= VITALICIO ? 'vitalício' : 'até ' + new Date(vence).toISOString().slice(0, 10)}`, c.id)
    await anotarPlano(c.id, 'master', antes, peloMaster); await reajustar(c.id)
    return contaMaster(c)
  }
  painel.delete('/contas/:id/vip', master(async (req, res) => {
    const c = await contaOu404(req.params.id), antes = await planoAgora(c.id)
    await q("UPDATE chua_assinaturas SET status='removida', vence_em=$2, atualizada_em=now() WHERE codigo=$1", [`vip:${c.id}`, agora() - 1])
    await anotar(req, 'tirou_vip', c.id); await anotarPlano(c.id, 'master', antes, peloMaster)
    await reajustar(c.id); res.json(await contaMaster(c))
  }))
  async function reajustar(id) {
    await ajustarTime(id)
    for (const r of await q("SELECT t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='aceito'", [id])) await ajustarTime(r.admin_id, id)
  }
  // Histórico de pagamentos: incluir, corrigir e apagar. É só o registro: não cobra nem devolve dinheiro.
  function pagamentoOk(b) {
    if (!PLANOS[b.plano] || PLANOS[b.plano].vip) throw new Erro(400, 'plano_invalido', 'Plano inválido')
    const valor = b.valor_centavos == null || b.valor_centavos === '' ? null : Number(b.valor_centavos)
    if (valor != null && (!Number.isInteger(valor) || Math.abs(valor) > 100_000_000)) throw new Erro(400, 'valor_invalido', 'Valor inválido')
    const status = String(b.status ?? '').trim().slice(0, 40); if (!status) throw new Erro(400, 'sem_situacao', 'Diga a situação do pagamento')
    const forma = b.forma ? String(b.forma) : null; if (forma && !FORMAS.includes(forma)) throw new Erro(400, 'forma_invalida', 'Escolha a forma de pagamento da lista')
    return { plano: b.plano, vagas: vagasOk(b.plano, b.vagas), valor, status, em: prazo(b.em), forma }
  }
  painel.post('/contas/:id/pagamentos', master(async (req, res) => {
    const c = await contaOu404(req.params.id); const p = pagamentoOk(req.body ?? {})
    await registrarPagamento({ ...p, chave: `manual:${c.id}:${crypto.randomUUID()}`, conta_id: c.id, email: c.email, evento: 'manual', origem: 'manual' })
    await anotar(req, 'incluiu_pagamento', c.id); res.json({ ok: true })
  }))
  painel.patch('/pagamentos/:id', master(async (req, res) => {
    const a = await um('SELECT * FROM chua_pagamentos WHERE id=$1', [parseInt(req.params.id) || 0]); if (!a) throw new Erro(404, 'sem_pagamento', 'Pagamento não encontrado')
    const p = pagamentoOk(req.body ?? {})
    await q('UPDATE chua_pagamentos SET plano=$2, vagas=$3, valor_centavos=$4, status=$5, pago_em=$6, forma=$7 WHERE id=$1', [a.id, p.plano, p.vagas, p.valor, p.status, p.em, p.forma])
    await anotar(req, `editou_pagamento ${a.id}: era ${a.plano} ${a.valor_centavos ?? '-'} ${a.status}`.slice(0, 120), a.conta_id); res.json({ ok: true })
  }))
  painel.delete('/pagamentos/:id', master(async (req, res) => {
    const a = await um('SELECT * FROM chua_pagamentos WHERE id=$1', [parseInt(req.params.id) || 0]); if (!a) throw new Erro(404, 'sem_pagamento', 'Pagamento não encontrado')
    await q('DELETE FROM chua_pagamentos WHERE id=$1', [a.id])
    await anotar(req, `apagou_pagamento ${a.id}: ${a.plano} ${a.valor_centavos ?? '-'} ${a.status}`.slice(0, 120), a.conta_id); res.json({ ok: true })
  }))
  painel.post('/contas/:id/senha', master(async (req, res) => {
    const c = await contaOu404(req.params.id)
    await senhaOk(req.body?.senha); await anotar(req, 'trocou_senha', c.id)
    await q('UPDATE chua_contas SET senha=$2, sem_senha=false WHERE id=$1', [c.id, await hashSenha(req.body.senha)])
    await q('UPDATE chua_logins SET ativo=false WHERE conta_id=$1', [c.id]); await q('DELETE FROM chua_aparelhos WHERE conta_id=$1', [c.id])
    if (c.id !== req.master) await q('DELETE FROM chua_master_sessoes WHERE conta_id=$1', [c.id])
    res.json({ ok: true })
  }))
  // Funções em teste: só aparecem no app das contas liberadas aqui. O nome da coluna sai desta lista, nunca do pedido.
  for (const f of EM_TESTE) painel.post(`/contas/:id/${f}`, master(async (req, res) => {
    const c = await contaOu404(req.params.id); if (typeof req.body?.liberar !== 'boolean') throw new Erro(400, 'dados_invalidos', 'Diga se é para liberar ou tirar')
    await q(`UPDATE chua_contas SET ${f}=$2 WHERE id=$1`, [c.id, req.body.liberar]); await anotar(req, `${req.body.liberar ? 'liberou' : 'tirou'}_${f}`, c.id)
    res.json({ ok: true, [f]: req.body.liberar })
  }))
  painel.post('/contas/:id/desconectar', master(async (req, res) => {
    const c = await contaOu404(req.params.id)
    await q('UPDATE chua_logins SET ativo=false WHERE conta_id=$1', [c.id]); await q('DELETE FROM chua_aparelhos WHERE conta_id=$1', [c.id]); await anotar(req, 'desconectou', c.id)
    res.json({ ok: true })
  }))
  // Autorizações de todas as contas, também das já excluídas. Busca por e-mail, nome ou nome do responsável.
  painel.get('/autorizacoes', master(async (req, res) => {
    const b = limpa(req.query.busca).slice(0, 80)
    res.json({ autorizacoes: await autorizacoesDe(b ? "(lower(COALESCE(email,'')) LIKE $1 OR lower(COALESCE(nome,'')) LIKE $1 OR lower(COALESCE(responsavel,'')) LIKE $1)" : '$1=$1', [`%${b}%`]) })
  }))
  // A página Registros: 20 por página, com busca e tipo. parte = autorizacoes, painel (o que o master fez) ou greenn.
  const GRUPOS = { conta: ['editou_conta', 'trocou_senha', ...EM_TESTE.flatMap(f => [`liberou_${f}`, `tirou_${f}`]), 'desconectou', 'apagou_conta', 'tirou_foto', 'criou_conta'], plano: ['definiu_plano', 'deu_plano', 'tirou_plano'], pagamento: ['incluiu_pagamento', 'editou_pagamento', 'apagou_pagamento'], mensagem: ['enviou_mensagem', 'reenviou_mensagem', 'apagou_mensagem', 'criou_regra_de_mensagem', 'editou_regra_de_mensagem', 'ligou_regra_de_mensagem', 'pausou_regra_de_mensagem', 'apagou_regra_de_mensagem'], acesso: ['entrou', 'ligou_2fa'] }
  // ---------- bloqueios: IPs que tentaram e-mail temporário e domínios a mais que o master bloqueou
  const bloqueio = r => ({ id: r.id, ip: r.ip, email: r.email, motivo: r.motivo, em: Number(r.em), liberado_em: r.liberado_em == null ? null : Number(r.liberado_em), liberado_por: r.liberado_por, ativo: r.liberado_em == null && Number(r.em) > agora() - DIA })
  painel.get('/bloqueios', master(async (_req, res) => {
    res.json({ ips: (await q('SELECT * FROM chua_ips_bloqueados ORDER BY em DESC LIMIT 300')).map(bloqueio).sort((a, b) => b.ativo - a.ativo),
      dominios: (await q('SELECT dominio, em FROM chua_emails_bloqueados ORDER BY dominio')).map(r => ({ dominio: r.dominio, em: Number(r.em) })) })
  }))
  painel.post('/bloqueios/:id/liberar', master(async (req, res) => {
    const b = await um('SELECT * FROM chua_ips_bloqueados WHERE id=$1 AND liberado_em IS NULL', [parseInt(req.params.id) || 0])
    if (!b) throw new Erro(404, 'sem_bloqueio', 'Esse bloqueio já foi liberado')
    const por = (await um('SELECT email FROM chua_contas WHERE id=$1', [req.master]))?.email ?? null
    await q('UPDATE chua_ips_bloqueados SET liberado_em=$2, liberado_por=$3 WHERE ip=$1 AND liberado_em IS NULL', [b.ip, agora(), por])
    ipsBloqueados?.delete(rede(b.ip)); await anotar(req, `liberou_ip ${b.ip}`); res.json({ ok: true })
  }))
  painel.post('/bloqueios/dominios', master(async (req, res) => {
    const d = dominioDe(String(req.body?.dominio ?? '').replace(/^https?:\/\//i, '').split('/')[0])
    if (!/^[a-z0-9-]+(\.[a-z0-9-]+)+$/.test(d) || d.length > 100) throw new Erro(400, 'dominio_invalido', 'Escreva só o domínio, como exemplo.com')
    if (['gmail.com', 'hotmail.com', 'outlook.com', 'yahoo.com', 'yahoo.com.br', 'icloud.com', 'live.com', 'bol.com.br', 'uol.com.br', 'terra.com.br', 'privaterelay.appleid.com'].includes(d)) throw new Erro(400, 'dominio_comum', 'Esse é um e-mail comum, usado por muita gente')
    await q('INSERT INTO chua_emails_bloqueados(dominio, em) VALUES($1,$2) ON CONFLICT (dominio) DO NOTHING', [d, agora()]); dominiosExtras.add(d)
    await anotar(req, `bloqueou_dominio ${d}`); res.status(201).json({ ok: true })
  }))
  painel.delete('/bloqueios/dominios/:dominio', master(async (req, res) => {
    const d = dominioDe(req.params.dominio); await q('DELETE FROM chua_emails_bloqueados WHERE dominio=$1', [d]); dominiosExtras.delete(d)
    await anotar(req, `desbloqueou_dominio ${d}`); res.json({ ok: true })
  }))
  painel.get('/registro', master(async (req, res) => {
    const parte = String(req.query.parte ?? 'autorizacoes'), tipo = String(req.query.tipo ?? ''), b = limpa(req.query.busca).slice(0, 80), p = [], onde = [], POR = 20
    const v = x => `$${p.push(x)}`, busca = (...l) => { if (b) { const k = v(`%${b}%`); onde.push(`(${l.map(c => `lower(COALESCE(${c},'')) LIKE ${k}`).join(' OR ')})`) } }
    let de, campos, quando, pronto
    if (parte === 'painel') {
      de = 'chua_master_acoes a LEFT JOIN chua_contas c ON c.id=a.alvo'; campos = 'a.id, a.acao, a.alvo, a.ip, a.em, c.nome, c.email'; quando = 'a.id'; busca('c.nome', 'c.email', 'a.acao')
      if (GRUPOS[tipo]) onde.push(`(${GRUPOS[tipo].map(g => `a.acao LIKE ${v(g + '%')}`).join(' OR ')})`)
      pronto = r => ({ ...r, em: Number(r.em) })
    } else if (parte === 'greenn') {
      de = 'chua_greenn_eventos a'; campos = 'a.id, a.tipo, a.resultado, a.recebido_em'; quando = 'a.id'; busca('a.tipo', 'a.resultado')
      pronto = r => ({ id: r.id, tipo: r.tipo, resultado: r.resultado, em: Number(r.recebido_em) })
    } else {
      de = 'chua_consentimentos a'; campos = 'a.*'; quando = 'a.em DESC, a.id'; busca('a.nome', 'a.email', 'a.responsavel')
      if (tipo === 'menor') onde.push('a.menor=true'); else if (tipo === 'retirou') onde.push('a.permitiu=false'); else if (tipo === 'social') onde.push("a.tipo IN ('google','apple')"); else if (tipo === 'celular') onde.push("a.tipo IN ('camera','avisos','foto')"); else if (tipo) onde.push(`a.tipo=${v(tipo)}`)
      pronto = consentimento
    }
    const filtro = onde.length ? ' WHERE ' + onde.join(' AND ') : '', total = (await um(`SELECT COUNT(*)::int AS n FROM ${de}${filtro}`, p)).n, paginas = Math.max(1, Math.ceil(total / POR)), pagina = Math.min(paginas, Math.max(1, parseInt(req.query.pagina) || 1))
    res.json({ total, pagina, paginas, linhas: (await q(`SELECT ${campos} FROM ${de}${filtro} ORDER BY ${quando} DESC LIMIT ${POR} OFFSET ${(pagina - 1) * POR}`, p)).map(pronto) })
  }))
  // Foto imprópria: o master vê e tira.
  painel.get('/contas/:id/foto', master(async (req, res) => mandarFoto(res, parseInt(req.params.id) || 0)))
  painel.delete('/contas/:id/foto', master(async (req, res) => {
    const c = await contaOu404(req.params.id); await q('DELETE FROM chua_fotos WHERE conta_id=$1', [c.id]); await anotar(req, 'tirou_foto', c.id); res.json({ ok: true })
  }))
  /** Todas as contas com tipo (FREE, PRO, TEAM ou ATLETA de um time), plano e situação do pagamento. */
  async function contasComTipo() {
    const t = agora(), por = (l, k) => { const m = new Map(); for (const x of l) m.set(x[k], [...(m.get(x[k]) ?? []), x]); return m }
    const ass = por(await q('SELECT * FROM chua_assinaturas WHERE conta_id IS NOT NULL'), 'conta_id')
    const times = por(await q("SELECT m.conta_id, t.nome FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id IS NOT NULL AND m.convite='aceito'"), 'conta_id')
    return (await q('SELECT id, email, nome FROM chua_contas ORDER BY nome, email')).map(c => { const a = ass.get(c.id) ?? [], v = vigente(a, t)
      return { ...c, tipo: v ? PLANOS[v.plano].tipo : times.has(c.id) ? 'ATLETA' : 'FREE', plano: v ? PLANOS[v.plano].nome : times.has(c.id) ? `Atleta do ${times.get(c.id)[0].nome}` : 'Grátis', situacao: situacaoDe(a, t) } })
  }
  // Para quem mandar a mensagem: procura por nome ou e-mail e filtra por tipo de conta e pagamento.
  painel.get('/destinatarios', master(async (req, res) => {
    const busca = limpa(req.query.busca), tipo = String(req.query.tipo ?? ''), situacao = String(req.query.situacao ?? '')
    const l = (await contasComTipo())
      .filter(c => (!busca || c.email.includes(busca) || c.nome.toLowerCase().includes(busca)) && (!tipo || c.tipo === tipo) && (!situacao || c.situacao === situacao))
    res.json({ total: l.length, ids: l.slice(0, 5000).map(c => c.id), contas: l.slice(0, 60) })
  }))
  painel.delete('/contas/:id', master(async (req, res) => {
    const c = await contaOu404(req.params.id)
    if (c.id === req.master) throw new Erro(400, 'voce_mesmo', 'Não dá para apagar a própria conta master')
    await apagarConta(c.id); await anotar(req, 'apagou_conta', c.id)
    res.json({ ok: true })
  }))
  painel.get('/visitas', master(visitas.ver)); painel.get('/visitas/mapa', master(visitas.mapa))
  /** Quem baixou num dia: os IPs, do último para o primeiro. sem_ip = toques de antes de o IP ser guardado, ou sem endereço conhecido. */
  painel.get('/downloads/:dia', master(async (req, res) => {
    const t = /^\d{4}-\d{2}-\d{2}$/.test(req.params.dia) ? Date.parse(req.params.dia) : NaN
    if (!Number.isFinite(t)) throw new Erro(400, 'dia_invalido', 'Dia inválido')
    const dia = t / DIA, total = (await um('SELECT toques FROM chua_downloads WHERE dia=$1', [dia]))?.toques ?? 0
    const todos = (await q('SELECT ip, toques, primeiro, ultimo FROM chua_downloads_ips WHERE dia=$1 ORDER BY ultimo DESC', [dia])).map(r => ({ ...r, primeiro: Number(r.primeiro), ultimo: Number(r.ultimo) }))
    res.json({ dia: req.params.dia, quantos: todos.length, sem_ip: Math.max(0, total - todos.reduce((n, r) => n + r.toques, 0)), ips: todos.slice(0, 500) })
  }))
  painel.get('/resumo', master(async (req, res) => {
    const cs = await q('SELECT id FROM chua_contas')
    const por = { FREE: 0, PRO: 0, TEAM: 0 }
    for (const c of cs) { const a = await planoProprio(c.id); por[a ? PLANOS[a.plano].tipo : 'FREE']++ }
    const eventos = (await q('SELECT tipo, resultado, recebido_em FROM chua_greenn_eventos ORDER BY id DESC LIMIT 20')).map(e => ({ ...e, recebido_em: Number(e.recebido_em) }))
    const treinos = (await um('SELECT COUNT(*)::int AS n FROM chua_treinos')).n
    const pagamentos = (await q('SELECT p.*, COALESCE(c.email, p.email) AS email_conta FROM chua_pagamentos p LEFT JOIN chua_contas c ON c.id=p.conta_id ORDER BY p.pago_em DESC, p.id DESC LIMIT 100')).map(r => pagamentoPublico(r))
    const recebido = (await um("SELECT COALESCE(SUM(valor_centavos),0)::int AS v FROM chua_pagamentos WHERE origem='greenn'")).v
    const hoje = diaDe(agora()), baixados = await q('SELECT dia, pessoas, toques FROM chua_downloads ORDER BY dia DESC')
    const pessoas = desde => baixados.reduce((n, d) => n + (d.dia >= desde ? d.pessoas : 0), 0)
    const downloads = { pessoas: pessoas(0), toques: baixados.reduce((n, d) => n + d.toques, 0), hoje: pessoas(hoje), semana: pessoas(hoje - 6),
      dias: baixados.slice(0, 30).map(d => ({ ...d, dia: new Date(d.dia * DIA).toISOString().slice(0, 10) })) }
    res.json({ downloads, contas: cs.length, por_plano: por, treinos, eventos, pagamentos, recebido_centavos: recebido,
      senhas_erradas_24h: (await um("SELECT COUNT(*)::int AS n FROM chua_acessos WHERE acao='senha_errada' AND em>$1", [agora() - DIA])).n,
      acoes: (await q('SELECT a.acao, a.alvo, a.ip, a.em, c.email FROM chua_master_acoes a LEFT JOIN chua_contas c ON c.id=a.master_id ORDER BY a.id DESC LIMIT 30')).map(r => ({ ...r, em: Number(r.em) })),
      correio: !!correio, correio_erro: correioErro, avisos_na_hora: !!opcoes.push, celulares: (await um('SELECT COUNT(*)::int AS n FROM chua_aparelhos')).n,
      duas_etapas: !!(await um('SELECT conta_id FROM chua_master_2fa WHERE conta_id=$1 AND ativo=true', [req.master])) })
  }))

  // ---------- mensagens: o master escreve, o app mostra no sininho e avisa no celular.
  // enviada = está na conta da pessoa; aberta = a pessoa tocou nela; lida = viu até o fim.
  const midiasDe = async id => (await q('SELECT id, tipo, nome, tamanho FROM chua_midias WHERE mensagem_id=$1 ORDER BY id', [id])).map(m => ({ ...m, mostra: ANEXOS[m.tipo] }))
  /** Celulares com o app aberto, esperando mensagem nova: conta → função que acorda o pedido. */
  const esperando = new Map()
  const acordar = contas => { for (const c of contas) esperando.get(c)?.() }
  /** App aberto: acorda o pedido que está esperando. App fechado: aviso pelo Firebase, se estiver ligado. */
  async function avisarCelulares(mensagem, contas) {
    acordar(contas); if (!opcoes.push) return
    const dentro = new Set(contas), ps = (await q('SELECT conta_id, push FROM chua_aparelhos')).filter(a => dentro.has(a.conta_id)).map(a => a.push); if (!ps.length) return
    for (const p of await opcoes.push.avisar(ps, mensagem)) await q('DELETE FROM chua_aparelhos WHERE push=$1', [p])
  }
  /** Uma mensagem numa conta. Se já estava lá, volta a ficar como nova. A que vai só por e-mail fica anotada, mas não aparece no app; se a pessoa já a tinha no app, nada muda lá. */
  async function guardar(mensagem, conta, noApp = true) {
    if (!noApp) { if (!(await q('UPDATE chua_mensagens_contas SET enviada_em=$3 WHERE mensagem_id=$1 AND conta_id=$2 RETURNING id', [mensagem, conta, agora()])).length) await q('INSERT INTO chua_mensagens_contas(mensagem_id, conta_id, enviada_em, no_app) VALUES($1,$2,$3,false)', [mensagem, conta, agora()]); return }
    if (!(await q('UPDATE chua_mensagens_contas SET enviada_em=$3, envios=envios+1, aberta_em=NULL, lida_em=NULL, no_app=true WHERE mensagem_id=$1 AND conta_id=$2 RETURNING id', [mensagem, conta, agora()])).length)
      await q('INSERT INTO chua_mensagens_contas(mensagem_id, conta_id, enviada_em) VALUES($1,$2,$3)', [mensagem, conta, agora()])
  }
  /** Põe a mensagem na conta. Se já estava lá, volta a ficar como nova. */
  async function entregar(mensagem, contas) {
    const ja = new Map((await q('SELECT id, conta_id FROM chua_mensagens_contas WHERE mensagem_id=$1', [mensagem])).map(r => [r.conta_id, r.id]))
    for (const c of contas) {
      if (ja.has(c)) await q('UPDATE chua_mensagens_contas SET enviada_em=$2, envios=envios+1, aberta_em=NULL, lida_em=NULL WHERE id=$1', [ja.get(c), agora()])
      else await q('INSERT INTO chua_mensagens_contas(mensagem_id, conta_id, enviada_em) VALUES($1,$2,$3)', [mensagem, c, agora()])
    }
    avisarCelulares(mensagem, contas).catch(e => console.error('aviso no celular:', e.message)) // a resposta não espera o aviso
    return contas.length
  }
  /** Manda pelos canais da mensagem. Devolve quantos e-mails saem agora e quantos esperam o plano renovar. */
  async function despachar(m, contas) {
    if (m.canal !== 'email') await entregar(m.id, contas); else for (const c of contas) await guardar(m.id, c, false)
    if (m.canal === 'app') return null
    const r = await fila.porNaFila(m.id, contas); mandarFila(); return r
  }
  app.enviarEmails = () => fila.passar()
  const mandarFila = () => { fila.passar().catch(e => console.error('fila de e-mail:', e.message)) }
  painel.get('/emails', master(async (_req, res) => res.json(await fila.resumo())))
  painel.post('/emails/plano', master(async (req, res) => {
    const limite = Number(req.body?.limite), periodo = req.body?.periodo; if (!Number.isInteger(limite) || limite < 1 || limite > 1_000_000 || !['dia', 'mes'].includes(periodo)) throw new Erro(400, 'limite_invalido', 'Escreva quantos e-mails o plano permite, por dia ou por mês')
    await fila.mudarPlano({ limite, periodo }); await anotar(req, `mudou_limite_de_emails ${limite} por ${periodo}`); mandarFila(); res.json(await fila.resumo())
  }))
  async function destino(para) {
    if (para === 'todos') return (await q('SELECT id FROM chua_contas ORDER BY id')).map(c => c.id)
    if (Array.isArray(para)) {
      const quer = new Set(para.slice(0, 5000).map(Number)), ids = (await q('SELECT id FROM chua_contas ORDER BY id')).map(c => c.id).filter(id => quer.has(id))
      if (!ids.length) throw new Erro(400, 'sem_destino', 'Escolha pelo menos uma pessoa'); return ids
    }
    const c = await um('SELECT id FROM chua_contas WHERE email=$1', [limpa(para)])
    if (!c) throw new Erro(404, 'sem_conta', 'Não achamos conta com esse e-mail')
    return [c.id]
  }
  const POR_PAGINA = 10
  const mensagemOu404 = async id => { const m = await um('SELECT * FROM chua_mensagens WHERE id=$1 AND origem=$2 AND oculta=false', [parseInt(id) || 0, 'master']); if (!m) throw new Erro(404, 'sem_mensagem', 'Mensagem não encontrada'); return m }
  /** As mensagens como o painel mostra, com quantas pessoas receberam, abriram e leram. */
  async function mensagensMaster(ms) {
    if (!ms.length) return []
    const desde = Math.min(...ms.map(m => m.id))
    const n = new Map((await q('SELECT mensagem_id, COUNT(*)::int AS enviadas, SUM(CASE WHEN no_app THEN 1 ELSE 0 END)::int AS no_app, COUNT(aberta_em)::int AS abertas, COUNT(lida_em)::int AS lidas FROM chua_mensagens_contas WHERE mensagem_id>=$1 GROUP BY mensagem_id', [desde])).map(r => [r.mensagem_id, r]))
    const porEmail = await fila.contagem(desde)
    const anexos = await q('SELECT id, tipo, nome, tamanho, mensagem_id FROM chua_midias WHERE mensagem_id>=$1 ORDER BY id', [desde])
    // Mensagem para uma pessoa mostra o nome dela.
    const so = ms.filter(m => !m.para_todos && n.get(m.id)?.enviadas === 1).map(m => m.id), quem = new Map()
    if (so.length) for (const r of await q('SELECT mc.mensagem_id, c.nome, c.email FROM chua_mensagens_contas mc JOIN chua_contas c ON c.id=mc.conta_id WHERE mc.mensagem_id>=$1', [desde])) quem.set(r.mensagem_id, r.nome || r.email)
    return ms.map(m => { const { enviadas = 0, no_app = 0, abertas = 0, lidas = 0 } = n.get(m.id) ?? {}
      return { id: m.id, titulo: m.titulo, texto: m.texto, flash: m.flash, link: m.link, para_todos: m.para_todos, para: so.includes(m.id) ? quem.get(m.id) ?? null : null, em: Number(m.criada_em), canal: m.canal, emails: porEmail.get(m.id) ?? null, enviadas, no_app, abertas, lidas, midias: anexos.filter(a => a.mensagem_id === m.id).map(({ mensagem_id, ...a }) => ({ ...a, mostra: ANEXOS[a.tipo] })) } })
  }
  const mensagemMaster = async m => (await mensagensMaster([m]))[0]
  painel.post('/midias', (req, res, next) => master(async (req, res) => {
    barra(`anexo:${req.master}`, 60, 3600_000)
    const tipo = tipoDe(req); if (!ANEXOS[tipo]) throw new Erro(400, 'anexo_invalido', 'Use imagem (JPG, PNG, WebP, GIF), vídeo (MP4, WebM) ou PDF')
    let dados = await corpoInteiro(req, res, LIMITES.anexo[ANEXOS[tipo]])
    if (!Buffer.isBuffer(dados) || !dados.length || !anexoConfere(tipo, dados)) throw new Erro(400, 'anexo_invalido', 'Use imagem (JPG, PNG, WebP, GIF), vídeo (MP4, WebM) ou PDF')
    if (ANEXOS[tipo] === 'imagem' && !cabeNaTela(medidas(tipo, dados), LIMITES.lado)) throw new Erro(400, 'imagem_enorme', `Imagem grande demais. Use até ${LIMITES.lado} pixels de lado.`)
    if (tipo === 'video/mp4' && ladoDoVideo(dados) > LIMITES.ladoVideo) throw new Erro(400, 'video_enorme', 'Vídeo grande demais. Use até Full HD (1920 x 1080).')
    if (tipo === 'application/pdf' && pdfPerigoso(dados)) throw new Erro(400, 'pdf_com_acao', 'Esse PDF tem formulário, código ou arquivo escondido. Salve como PDF simples e tente de novo.')
    const usado = (await um('SELECT COALESCE(SUM(tamanho),0)::bigint AS n FROM chua_midias')).n
    if (Number(usado) + dados.length > LIMITES.espaco) throw new Erro(409, 'sem_espaco', 'Os anexos já ocupam 500 MB. Apague mensagens antigas com vídeo para enviar mais.')
    dados = semRastro(tipo, dados) // sem o lugar onde a foto ou o vídeo foi feito
    const m = await um('INSERT INTO chua_midias(tipo, nome, tamanho, dados, criada_em) VALUES($1,$2,$3,$4,$5) RETURNING id', [tipo, String(req.query.nome ?? 'anexo').replace(/[\\/\x00-\x1f]/g, '').slice(0, 80) || 'anexo', dados.length, dados.toString('base64'), agora()])
    res.status(201).json({ id: m.id })
  })(req, res, next))
  const mandarMidia = (res, m) => { const b = Buffer.from(m.dados, 'base64'); res.type(m.tipo).set({ 'Content-Length': String(b.length), 'Content-Disposition': 'attachment' }).end(b) } // guardado em base64
  painel.get('/midias/:id', master(async (req, res) => {
    const m = await um('SELECT tipo, dados FROM chua_midias WHERE id=$1', [parseInt(req.params.id) || 0]); if (!m) throw new Erro(404, 'sem_anexo', 'Anexo não encontrado')
    mandarMidia(res, m)
  }))
  painel.get('/mensagens', master(async (req, res) => {
    const total = (await um("SELECT COUNT(*)::int AS n FROM chua_mensagens WHERE origem='master' AND oculta=false")).n, paginas = Math.max(1, Math.ceil(total / POR_PAGINA))
    const pagina = Math.min(paginas, Math.max(1, parseInt(req.query.pagina) || 1)) // apagou a última da página: volta para a anterior
    res.json({ total, pagina, paginas, mensagens: await mensagensMaster(await q(`SELECT * FROM chua_mensagens WHERE origem='master' AND oculta=false ORDER BY id DESC LIMIT ${POR_PAGINA} OFFSET ${(pagina - 1) * POR_PAGINA}`)) })
  }))
  /** O endereço que abre ao tocar na imagem. Aceita sem o https:// na frente; só site, nada que abra outro app escondido. */
  const linkDaImagem = x => { const t = typeof x === 'string' ? x.trim() : ''; if (!t) return ''
    let u = null; try { u = new URL(/^[a-z][a-z0-9+.-]*:(?!\d)/i.test(t) ? t : `https://${t}`) } catch {}
    if (!u || !['https:', 'http:'].includes(u.protocol) || u.username || u.password || !/\.[a-z0-9-]{2,}$/i.test(u.hostname) || /\s/.test(t) || u.href.length > 1000) throw new Erro(400, 'link_invalido', 'O link da imagem não parece um endereço. Use algo como https://exemplo.com.br')
    return u.href }
  /** O que o master escreveu, conferido. [dona]: a mensagem que já tem anexos guardados, ao editar uma regra. */
  async function conteudoDe(b, dona = 0) {
    const titulo = String(b.titulo ?? '').trim().slice(0, LIMITES.titulo), texto = String(b.texto ?? '').trim().slice(0, LIMITES.texto)
    if (!titulo) throw new Erro(400, 'sem_titulo', 'Escreva o título')
    const midias = [...new Set((Array.isArray(b.midias) ? b.midias : []).map(Number).filter(n => Number.isInteger(n) && n > 0 && n < 2 ** 31))].slice(0, LIMITES.anexos)
    const achadas = (await Promise.all(midias.map(id => um('SELECT id, tipo FROM chua_midias WHERE id=$1 AND (mensagem_id IS NULL OR mensagem_id=$2)', [id, dona])))).filter(Boolean)
    if (!texto && !achadas.length) throw new Erro(400, 'sem_conteudo', 'Escreva a mensagem ou junte um anexo')
    const link = linkDaImagem(b.link)
    if (link && !achadas.some(x => ANEXOS[x.tipo] === 'imagem')) throw new Erro(400, 'link_sem_imagem', 'Escolha uma imagem para pôr o link')
    const canal = b.canal ?? 'app'; if (!CANAIS.includes(canal)) throw new Erro(400, 'canal_invalido', 'Escolha por onde enviar')
    if (canal !== 'app' && !correio) throw new Erro(409, 'sem_correio', 'O envio de e-mail está desligado. Configure o SMTP no Easypanel.')
    if (canal === 'email' && achadas.some(x => ANEXOS[x.tipo] === 'video')) throw new Erro(400, 'video_no_email', 'Vídeo não vai por e-mail. Tire o vídeo ou envie também no app.')
    return { titulo, texto, midias: achadas.map(x => x.id), link, canal, flash: b.flash === true && canal !== 'email' }
  }
  async function criarMensagem(c, { todos = false, origem = 'master' } = {}) {
    const m = await um('INSERT INTO chua_mensagens(titulo, texto, para_todos, criada_em, flash, link, origem, canal) VALUES($1,$2,$3,$4,$5,$6,$7,$8) RETURNING *', [c.titulo, c.texto, todos, agora(), c.flash, c.link, origem, c.canal])
    for (const id of c.midias) await q('UPDATE chua_midias SET mensagem_id=$1 WHERE id=$2 AND mensagem_id IS NULL', [m.id, id])
    return m
  }
  painel.post('/mensagens', master(async (req, res) => {
    const b = req.body ?? {}, conteudo = await conteudoDe(b), contas = await destino(b.para)
    const m = await criarMensagem(conteudo, { todos: b.para === 'todos' })
    const emails = await despachar(m, contas)
    await anotar(req, `enviou_mensagem ${m.id}${m.flash ? ' flash' : ''}${b.para === 'todos' ? ' para todos' : ''}`, b.para === 'todos' ? null : contas[0])
    res.status(201).json({ ...await mensagemMaster(m), saida: emails })
  }))
  painel.get('/mensagens/:id', master(async (req, res) => {
    const m = await mensagemOu404(req.params.id)
    res.json({ ...(await mensagemMaster(m)), contas: await quemRecebeu(m.id) })
  }))
  const quemRecebeu = async id => { const porEmail = await fila.porConta(id); return (await q('SELECT mc.no_app, mc.conta_id, mc.enviada_em, mc.envios, mc.aberta_em, mc.lida_em, c.email, c.nome FROM chua_mensagens_contas mc JOIN chua_contas c ON c.id=mc.conta_id WHERE mc.mensagem_id=$1 ORDER BY c.nome, c.email', [id]))
      .map(r => ({ conta_id: r.conta_id, no_app: r.no_app, por_email: porEmail.get(r.conta_id) ?? null, nome: r.nome, email: r.email, envios: r.envios, enviada_em: Number(r.enviada_em), aberta_em: r.aberta_em == null ? null : Number(r.aberta_em), lida_em: r.lida_em == null ? null : Number(r.lida_em) })) }
  painel.post('/mensagens/:id/reenviar', master(async (req, res) => {
    const m = await mensagemOu404(req.params.id), contas = await destino(req.body?.para)
    if (m.canal !== 'app' && !correio) throw new Erro(409, 'sem_correio', 'O envio de e-mail está desligado. Configure o SMTP no Easypanel.')
    const saida = await despachar(m, contas)
    if (req.body.para === 'todos') await q('UPDATE chua_mensagens SET para_todos=true WHERE id=$1', [m.id])
    await anotar(req, `reenviou_mensagem ${m.id}${req.body.para === 'todos' ? ' para todos' : ''}`, req.body.para === 'todos' ? null : contas[0])
    res.json({ ok: true, enviadas: contas.length, saida })
  }))
  // Apagar de todo mundo tira a mensagem e os anexos do app de quem recebeu. Só do painel, quem recebeu continua com ela.
  async function apagarMensagem(req, id, soPainel = false) {
    if (soPainel) { await q('UPDATE chua_mensagens SET oculta=true WHERE id=$1', [id]); await anotar(req, `apagou_mensagem_do_painel ${id}`); return }
    const contas = (await q('SELECT conta_id FROM chua_mensagens_contas WHERE mensagem_id=$1', [id])).map(r => r.conta_id); await fila.cancelar(id, true)
    await q('DELETE FROM chua_midias WHERE mensagem_id=$1', [id]); await q('DELETE FROM chua_mensagens_contas WHERE mensagem_id=$1', [id]); await q('DELETE FROM chua_mensagens WHERE id=$1', [id])
    await anotar(req, `apagou_mensagem ${id}`); acordar(contas)
  }
  painel.delete('/mensagens/:id', master(async (req, res) => { const m = await mensagemOu404(req.params.id); await apagarMensagem(req, m.id); res.json({ ok: true, apagadas: 1 }) }))
  painel.post('/mensagens/apagar', master(async (req, res) => {
    const de = req.body?.de ?? 'todos'; if (!['painel', 'todos'].includes(de)) throw new Erro(400, 'de_onde', 'Diga de onde apagar')
    const ids = [...new Set((Array.isArray(req.body?.ids) ? req.body.ids : []).map(Number))].filter(n => Number.isInteger(n) && n > 0 && n < 2 ** 31).slice(0, 200); let n = 0
    for (const id of ids) if (await um('SELECT id FROM chua_mensagens WHERE id=$1 AND origem=$2 AND oculta=false', [id, 'master'])) { await apagarMensagem(req, id, de === 'painel'); n++ }
    res.json({ ok: true, apagadas: n })
  }))

  // ---------- mensagens automáticas (regrasmsg.js). Cada regra tem uma mensagem só dela, de origem 'regra', que não entra na lista das enviadas à mão.
  const regraDe = r => ({ ...r, valendo_desde: Number(r.valendo_desde), criada_em: Number(r.criada_em) })
  /** As contas como as regras precisam: tipo, criação, última vez no app e último treino. [so]: uma conta só. */
  async function contasDasRegras(regras, so = null) {
    const p = so ? [so] : [], onde = so ? ' WHERE id=$1' : '', tipos = regras.some(r => r.tipo) ? new Map((await contasComTipo()).map(c => [c.id, c.tipo])) : null
    const treino = new Map()
    if (regras.some(r => r.gatilho === 'sem_treino')) for (const sql of [ // o treino da pessoa, o lançado pelo técnico para ela e o que o técnico lançou
      `SELECT conta_id AS id, MAX(inicio) AS em FROM chua_treinos WHERE conta_id IS NOT NULL${so ? ' AND conta_id=$1' : ''} GROUP BY conta_id`,
      `SELECT enviado_por AS id, MAX(inicio) AS em FROM chua_treinos WHERE enviado_por IS NOT NULL${so ? ' AND enviado_por=$1' : ''} GROUP BY enviado_por`,
      `SELECT m.conta_id AS id, MAX(t.inicio) AS em FROM chua_treinos t JOIN chua_membros m ON m.id=t.membro_id WHERE m.conta_id IS NOT NULL${so ? ' AND m.conta_id=$1' : ''} GROUP BY m.conta_id`])
      for (const r of await q(sql, p)) treino.set(r.id, Math.max(treino.get(r.id) ?? 0, Math.min(agora(), Number(r.em))))
    return (await q(`SELECT id, nome, email, criada_em, vista_em FROM chua_contas${onde} ORDER BY id`, p)).map(c => ({ id: c.id, nome: c.nome, email: c.email, tipo: tipos?.get(c.id) ?? null, criada: new Date(c.criada_em).getTime(), vista: c.vista_em == null ? null : Number(c.vista_em), treino: treino.get(c.id) ?? null }))
  }
  /** O que já foi enviado. Marcado e sem a mensagem na conta: o servidor caiu no meio. Depois de 10 minutos, vale como não enviado. */
  async function enviosDasRegras(so = null) {
    const p = so ? [so] : [], cond = so ? ' WHERE mc.conta_id=$1' : ''
    const chegou = new Map((await q(`SELECT r.id, mc.conta_id, mc.enviada_em FROM chua_mensagens_contas mc JOIN chua_regras r ON r.mensagem_id=mc.mensagem_id${cond}`, p)).map(x => [`${x.id}:${x.conta_id}`, Number(x.enviada_em)])), vivas = new Set((await q('SELECT id FROM chua_regras')).map(r => r.id))
    return (await q(`SELECT regra_id, conta_id, em FROM chua_regras_envios${so ? ' WHERE conta_id=$1' : ''}`, p)).map(e => { const em = Number(e.em), ok = !vivas.has(e.regra_id) || (chegou.get(`${e.regra_id}:${e.conta_id}`) ?? 0) >= em
      return { regra: e.regra_id, conta: e.conta_id, em, chegou: ok || agora() - em < 10 * 60_000, pendente: !ok } })
  }
  let regrasFeitas = '', enviandoRegras = false
  /**
   * Envia o que as regras mandam agora. Chamada de tempos em tempos e, com [so], na hora em que a conta nasce.
   * No mesmo dia e com as mesmas regras no horário, ninguém novo se encaixa: não lê as contas de novo.
   */
  app.enviarRegras = async (so = null) => {
    const t = agora(), hora = horaDe(t); let regras = (await q('SELECT * FROM chua_regras ORDER BY id')).map(regraDe)
    if (so) { regras = regras.filter(r => r.ativa && r.gatilho === 'conta_nova' && r.dias === 0)
      // A de um tipo de conta espera a próxima conferência: o técnico cria a conta do atleta e só depois a põe no time.
      if (regras.some(r => r.tipo)) { regrasFeitas = ''; regras = regras.filter(r => !r.tipo) } }
    if (!regras.some(r => r.ativa)) return 0
    const chave = JSON.stringify([diaDe(t), regras.map(r => [r, hora >= r.hora && hora <= ULTIMA_HORA])]); if (!so && (enviandoRegras || chave === regrasFeitas)) return 0
    if (so) regrasFeitas = ''; else { enviandoRegras = true; regrasFeitas = chave } // conta que nasce durante a varredura pede outra
    try {
      const envios = await enviosDasRegras(so), lista = aEnviar(regras, await contasDasRegras(regras, so), envios, t); let n = 0
      for (const r of regras) {
        // Marca antes de entregar: dois servidores no ar ao mesmo tempo (troca de versão) não mandam em dobro.
        const contas = [], daVez = lista.filter(x => x.regra === r); if (!daVez.length) continue
        const canal = (await um('SELECT canal FROM chua_mensagens WHERE id=$1', [r.mensagem_id]))?.canal ?? 'app'
        try { for (const { conta, antes } of daVez) {
          const foi = antes == null ? await q('INSERT INTO chua_regras_envios(regra_id, conta_id, em) VALUES($1,$2,$3) ON CONFLICT (regra_id, conta_id) DO NOTHING RETURNING conta_id', [r.id, conta, t])
            : await q('UPDATE chua_regras_envios SET em=$3 WHERE regra_id=$1 AND conta_id=$2 AND em=$4 RETURNING conta_id', [r.id, conta, t, antes])
          if (foi.length) { await guardar(r.mensagem_id, conta, canal !== 'email'); if (canal !== 'app') await fila.porNaFila(r.mensagem_id, [conta]); contas.push(conta) }
        } } finally { if (contas.length && canal !== 'email') avisarCelulares(r.mensagem_id, contas).catch(e => console.error('aviso no celular:', e.message)); if (contas.length && canal !== 'app') mandarFila() }
        n += contas.length
      }
      if (envios.some(e => e.pendente)) regrasFeitas = ''
      if (!so && n) console.log(`Mensagens automáticas: ${n} enviada(s)`)
      return n
    } catch (e) { regrasFeitas = ''; throw e } finally { if (!so) enviandoRegras = false }
  }
  const TIPOS_REGRA = ['', 'FREE', 'PRO', 'TEAM', 'ATLETA']
  function regraOk(b) {
    const inteiroEm = (v, min, max) => { const n = Number(v); return Number.isInteger(n) && n >= min && n <= max ? n : null }
    const g = Object.hasOwn(GATILHOS, String(b.gatilho)) ? GATILHOS[b.gatilho] : null; if (!g) throw new Erro(400, 'gatilho_invalido', 'Escolha quando enviar')
    const dias = inteiroEm(b.dias, g.min, 365); if (dias == null) throw new Erro(400, 'dias_invalidos', `Use de ${g.min} a 365 dias`)
    const hora = inteiroEm(b.hora ?? 10, 6, ULTIMA_HORA); if (hora == null) throw new Erro(400, 'hora_invalida', `Use um horário das 6h às ${ULTIMA_HORA}h`)
    const repetir = b.gatilho === 'conta_nova' ? 0 : inteiroEm(b.repetir ?? 0, 0, 365); if (repetir == null) throw new Erro(400, 'repetir_invalido', 'Escolha de quanto em quanto tempo repetir')
    const tipo = String(b.tipo ?? ''); if (!TIPOS_REGRA.includes(tipo)) throw new Erro(400, 'tipo_invalido', 'Tipo de conta inválido')
    return { gatilho: b.gatilho, dias, hora, repetir, tipo, antigas: b.gatilho !== 'conta_nova' && b.antigas !== false }
  }
  /** Desde quando a regra vale. Mudou quando enviar ou voltou da pausa: a partir de agora, para "só quem chegar ao prazo". A de conta nova guarda a data em que nasceu: quem já esperava continua na fila. */
  const valeDesde = (r, antes, ativa = true) => !antes || r.gatilho !== antes.gatilho || (r.gatilho !== 'conta_nova' && ((ativa && !antes.ativa) || r.dias !== antes.dias)) ? agora() : antes.valendo_desde
  const regraOu404 = async id => { const r = await um('SELECT * FROM chua_regras WHERE id=$1', [parseInt(id) || 0]); if (!r) throw new Erro(404, 'sem_regra', 'Regra não encontrada'); return regraDe(r) }
  async function regrasMaster(rs) {
    const ms = new Map((await mensagensMaster(rs.length ? (await q("SELECT * FROM chua_mensagens WHERE origem='regra' AND oculta=false")).filter(m => rs.some(r => r.mensagem_id === m.id)) : [])).map(m => [m.id, m]))
    return rs.map(r => { const { id, para, para_todos, em, ...m } = ms.get(r.mensagem_id) ?? {}; return { ...m, ...r } })
  }
  painel.get('/regras', master(async (_req, res) => { res.json({ regras: await regrasMaster((await q('SELECT * FROM chua_regras ORDER BY id DESC')).map(regraDe)) }) }))
  /** Antes de ligar ou salvar: quantas contas estão na situação (total), quantas recebem no próximo horário da regra e quantas ficam para depois, por já terem outra na vez. */
  painel.post('/regras/previa', master(async (req, res) => {
    const b = req.body ?? {}, r = regraOk(b), t = agora(), hora = horaDe(t); if (r.gatilho === 'conta_nova') return res.json({ total: 0, nomes: [], recebem: 0, depois: 0, quando: '' })
    const antes = b.id ? await regraOu404(b.id) : null
    Object.assign(r, { id: antes?.id ?? 0, ativa: true, valendo_desde: valeDesde(r, antes) })
    const quando = hora > ULTIMA_HORA ? 'amanha' : hora >= r.hora ? 'agora' : 'hoje', ali = quando === 'agora' ? t : t + ((quando === 'amanha' ? 24 : 0) + r.hora - hora) * 3600_000
    const regras = [...(await q('SELECT * FROM chua_regras')).map(regraDe).filter(x => x.id !== r.id), r], contas = await contasDasRegras(regras), envios = await enviosDasRegras()
    const l = contas.filter(c => encaixa({ ...r, antigas: true }, c, t)), meus = new Map(envios.filter(e => e.regra === r.id && e.chegou).map(e => [e.conta, e.em]))
    const novos = contas.filter(c => encaixa(r, c, ali) && !jaFoi(r, c, meus.get(c.id) ?? null, ali)).length, recebem = aEnviar(regras, contas, envios, ali).filter(x => x.regra === r).length
    res.json({ total: l.length, nomes: l.slice(0, 3).map(c => c.nome || c.email), recebem, depois: Math.max(0, novos - recebem), quando })
  }))
  painel.post('/regras', master(async (req, res) => {
    const b = req.body ?? {}, r = regraOk(b)
    if ((await um('SELECT COUNT(*)::int AS n FROM chua_regras')).n >= 30) throw new Erro(409, 'muitas_regras', 'Já são 30 regras. Apague uma para criar outra.')
    const m = await criarMensagem(await conteudoDe(b), { origem: 'regra' })
    const nova = await um('INSERT INTO chua_regras(mensagem_id, gatilho, dias, tipo, hora, repetir, antigas, ativa, valendo_desde, criada_em) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$9) RETURNING *', [m.id, r.gatilho, r.dias, r.tipo, r.hora, r.repetir, r.antigas, b.ativa !== false, agora()])
    await anotar(req, `criou_regra_de_mensagem ${nova.id}`); res.status(201).json((await regrasMaster([regraDe(nova)]))[0])
  }))
  painel.get('/regras/:id', master(async (req, res) => { const r = await regraOu404(req.params.id); res.json({ ...(await regrasMaster([r]))[0], contas: await quemRecebeu(r.mensagem_id) }) }))
  painel.put('/regras/:id', master(async (req, res) => {
    const b = req.body ?? {}, antes = await regraOu404(req.params.id), r = regraOk(b), c = await conteudoDe(b, antes.mensagem_id), ativa = typeof b.ativa === 'boolean' ? b.ativa : antes.ativa
    const desde = valeDesde(r, antes, ativa)
    await q('UPDATE chua_mensagens SET titulo=$2, texto=$3, flash=$4, link=$5, canal=$6 WHERE id=$1', [antes.mensagem_id, c.titulo, c.texto, c.flash, c.link, c.canal])
    // Passou a ir só no app: quem ainda esperava o e-mail recebe no app. Com a regra pausada, fica como se não tivesse sido enviada.
    const trocar = c.canal === 'app' ? await fila.esperam(antes.mensagem_id) : []; if (c.canal === 'app') await fila.cancelar(antes.mensagem_id)
    for (const m of await midiasDe(antes.mensagem_id)) if (!c.midias.includes(m.id)) await q('DELETE FROM chua_midias WHERE id=$1', [m.id])
    for (const id of c.midias) await q('UPDATE chua_midias SET mensagem_id=$1 WHERE id=$2 AND mensagem_id IS NULL', [antes.mensagem_id, id])
    const nova = await um('UPDATE chua_regras SET gatilho=$2, dias=$3, tipo=$4, hora=$5, repetir=$6, antigas=$7, ativa=$8, valendo_desde=$9 WHERE id=$1 RETURNING *', [antes.id, r.gatilho, r.dias, r.tipo, r.hora, r.repetir, r.antigas, ativa, desde])
    const soEmail = new Set(trocar.length ? (await q('SELECT conta_id FROM chua_mensagens_contas WHERE mensagem_id=$1 AND no_app=false', [antes.mensagem_id])).map(x => x.conta_id) : []), sem = trocar.filter(x => soEmail.has(x))
    if (ativa && sem.length) { for (const x of sem) await guardar(antes.mensagem_id, x); avisarCelulares(antes.mensagem_id, sem).catch(e => console.error('aviso no celular:', e.message)) }
    else for (const x of sem) await q('DELETE FROM chua_mensagens_contas WHERE mensagem_id=$1 AND conta_id=$2', [antes.mensagem_id, x])
    await anotar(req, `editou_regra_de_mensagem ${antes.id}`); res.json((await regrasMaster([regraDe(nova)]))[0])
  }))
  painel.post('/regras/:id/ativa', master(async (req, res) => {
    const r = await regraOu404(req.params.id), ativa = req.body?.ativa === true
    if (ativa !== r.ativa) { await q('UPDATE chua_regras SET ativa=$2, valendo_desde=$3 WHERE id=$1', [r.id, ativa, valeDesde(r, r, ativa)]); await anotar(req, `${ativa ? 'ligou' : 'pausou'}_regra_de_mensagem ${r.id}`) }
    res.json({ ok: true, ativa })
  }))
  // de=todos: some também do app de quem recebeu. Senão, quem recebeu continua com ela por mais um ano.
  painel.delete('/regras/:id', master(async (req, res) => {
    const r = await regraOu404(req.params.id), todos = req.query.de === 'todos'
    await q('DELETE FROM chua_regras WHERE id=$1', [r.id]); await fila.cancelar(r.mensagem_id, todos)
    // As marcas de hoje ficam até a limpeza: apagar a regra não libera outra mensagem no mesmo dia.
    if (r.gatilho === 'conta_nova' && r.dias === 0) await q('DELETE FROM chua_regras_envios WHERE regra_id=$1', [r.id])
    const contas = (await q('SELECT conta_id FROM chua_mensagens_contas WHERE mensagem_id=$1', [r.mensagem_id])).map(x => x.conta_id)
    if (!todos && contas.length) await q('UPDATE chua_mensagens SET oculta=true, criada_em=$2 WHERE id=$1', [r.mensagem_id, agora()])
    else { await q('DELETE FROM chua_midias WHERE mensagem_id=$1', [r.mensagem_id]); await q('DELETE FROM chua_mensagens_contas WHERE mensagem_id=$1', [r.mensagem_id]); await q('DELETE FROM chua_mensagens WHERE id=$1', [r.mensagem_id]); acordar(contas) }
    await anotar(req, `apagou_regra_de_mensagem ${r.id}`); res.json({ ok: true })
  }))

  const vozesLogado = rotasVozes({ app, q, um, rota, agora, Erro, barra, falar: opcoes.falar, gravadas: opcoes.gravadas })
  const relerLoja = rotasLoja({ app, painel, q, um, master, rota, anotar, agora, Erro, barra, ipDe, ler: opcoes.lerLink })
  app.relerLoja = () => relerLoja().catch(e => console.error('lojinha:', e.message))
  app.use('/master', painel); app.use('/lps', painel)

  // Link "parar de receber", no fim de cada mensagem que vai por e-mail. O botão do próprio leitor de e-mail manda o POST sem corpo.
  const contaDoLink = async req => { barra(`sair:${redeDe(req)}`, 60, 3600_000); const c = /^[\w-]{32}$/.test(req.params.chave) ? await um('SELECT id, sem_emails FROM chua_contas WHERE chave_email=$1', [req.params.chave]) : null; if (!c) throw new Erro(404, 'link_invalido', 'Este link não vale mais'); return c }
  const paginaDeSair = (res, ...x) => res.type('html').set('Content-Security-Policy', "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'").send(paginaSair(...x))
  app.get('/emails/:chave', rota(async (req, res) => paginaDeSair(res, (await contaDoLink(req)).sem_emails)))
  app.post('/emails/:chave', express.urlencoded({ extended: false, limit: '1kb' }), rota(async (req, res) => { const c = await contaDoLink(req), para = req.body?.receber !== '1'
    await q('UPDATE chua_contas SET sem_emails=$2 WHERE id=$1', [c.id, para]); if (para) await q("UPDATE chua_emails_fila SET situacao='recusou' WHERE conta_id=$1 AND situacao='espera'", [c.id]); paginaDeSair(res, para, true) }))

  // Excluir a conta sem ter o app instalado (pedido da Play Store e da LGPD).
  app.get('/excluir-conta', (_req, res) => {
    const nonce = crypto.randomBytes(16).toString('base64')
    res.type('html').set('Content-Security-Policy', `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`).send(PAGINA_EXCLUIR.replace('<script>', `<script nonce="${nonce}">`))
  })
  app.post('/excluir-conta', rota(async (req, res) => {
    const email = limpa(req.body?.email), id = await conferirSenha(req, email, req.body?.senha)
    if (!id) throw new Erro(401, 'senha_errada', 'E-mail ou senha errados')
    if (masters.has(email)) throw new Erro(400, 'conta_master', 'A conta master não pode ser excluída por aqui')
    await apagarConta(id); res.json({ ok: true })
  }))

  // Autenticação de tudo que vem abaixo.
  app.use((req, _res, next) => (async () => {
    const t = (req.get('authorization') ?? '').replace(/^Bearer /, '')
    const l = t && await um('SELECT conta_id, ativo FROM chua_logins WHERE token=$1', [sha(t)])
    if (!l) throw new Erro(401, 'sem_login', 'Entre na sua conta')
    if (!l.ativo) throw new Erro(401, 'outro_celular', 'Sua conta foi aberta em outro celular')
    req.conta = l.conta_id
  })().then(() => next(), next))
  vozesLogado()

  app.post('/sair', rota(async (req, res) => {
    await q('UPDATE chua_logins SET ativo=false WHERE token=$1', [sha((req.get('authorization') ?? '').replace(/^Bearer /, ''))])
    await q('DELETE FROM chua_aparelhos WHERE conta_id=$1', [req.conta])
    res.json({ ok: true })
  }))
  // O endereço deste celular no Firebase, para o aviso na hora.
  app.post('/eu/aparelho', rota(async (req, res) => {
    const p = String(req.body?.push ?? ''); if (!/^[\w:-]{20,400}$/.test(p)) throw new Erro(400, 'aparelho_invalido', 'Aparelho inválido')
    await q('DELETE FROM chua_aparelhos WHERE conta_id=$1 OR push=$2', [req.conta, p])
    await q('INSERT INTO chua_aparelhos(conta_id, push, em) VALUES($1,$2,$3)', [req.conta, p, agora()])
    res.json({ ok: true })
  }))
  // Só o app aberto chama /eu; a busca de mensagens com ele fechado não passa por aqui. É a última vez que a pessoa usou o app.
  const vista = conta => q('UPDATE chua_contas SET vista_em=$2, usou_em=$2 WHERE id=$1 AND (vista_em IS NULL OR vista_em<$3)', [conta, agora(), agora() - 10 * 60_000])
  app.get('/eu', rota(async (req, res) => { await vista(req.conta); const r = await eu(req.conta); res.json(r.plano.tipo === 'FREE' ? { ...r, usos_aparelho: await usosDoAparelho(aparelhoDe(req)) } : r) }))
  // Foto do perfil; na conta de time, a foto do time. O app já manda recortada e pequena.
  const fotoDe = async id => { const f = await um('SELECT em FROM chua_fotos WHERE conta_id=$1', [id]); return f ? Number(f.em) : null }
  async function mandarFoto(res, id) { const f = await um('SELECT dados FROM chua_fotos WHERE conta_id=$1', [id]); if (!f) throw new Erro(404, 'sem_foto', 'Sem foto'); mandarMidia(res, { tipo: 'image/jpeg', dados: f.dados }) }
  app.get('/eu/foto', rota(async (req, res) => mandarFoto(res, req.conta)))
  app.put('/eu/foto', rota(async (req, res) => {
    barra(`foto:${req.conta}`, 20, 3600_000); const b = await corpoInteiro(req, res, LIMITES.foto)
    if (tipoDe(req) !== 'image/jpeg' || !Buffer.isBuffer(b) || !anexoConfere('image/jpeg', b) || !cabeNaTela(medidas('image/jpeg', b), LIMITES.ladoFoto)) throw new Erro(400, 'foto_invalida', 'Não deu para usar essa foto. Escolha outra.')
    await q('DELETE FROM chua_fotos WHERE conta_id=$1', [req.conta]); await q('INSERT INTO chua_fotos(conta_id, dados, em) VALUES($1,$2,$3)', [req.conta, semRastro('image/jpeg', b).toString('base64'), agora()])
    await autorizar(req, req.conta, 'foto', 'Guardar a foto do perfil na conta.')
    res.json(await eu(req.conta))
  }))
  app.delete('/eu/foto', rota(async (req, res) => { if (await fotoDe(req.conta)) await autorizar(req, req.conta, 'foto', 'Guardar a foto do perfil na conta.', { permitiu: false }); await q('DELETE FROM chua_fotos WHERE conta_id=$1', [req.conta]); res.json(await eu(req.conta)) }))
  app.patch('/eu', rota(async (req, res) => {
    const b = req.body ?? {}
    await q('UPDATE chua_contas SET nome=COALESCE($2,nome), altura=COALESCE($3,altura), visual=COALESCE($4,visual) WHERE id=$1',
      [req.conta, corta(b.nome, 40).trim() || null, b.altura == null ? null : alturaOk(b.altura), visualOk(b.visual)])
    res.json(await eu(req.conta))
  }))

  // Permissões dadas no celular. Só registra quando muda.
  const DO_CELULAR = { camera: 'Usar a câmera para contar cestas e conferir os movimentos.', avisos: 'Mostrar avisos de mensagens no celular.' }
  app.post('/eu/autorizacoes', rota(async (req, res) => {
    const { tipo, permitiu } = req.body ?? {}; if (!Object.hasOwn(DO_CELULAR, String(tipo)) || typeof permitiu !== 'boolean') throw new Erro(400, 'autorizacao_invalida', 'Autorização inválida')
    barra(`autoriza:${req.conta}`, 60, 3600_000); const u = await um('SELECT permitiu FROM chua_consentimentos WHERE conta_id=$1 AND tipo=$2 ORDER BY id DESC LIMIT 1', [req.conta, tipo])
    if (u ? u.permitiu !== permitiu : permitiu) await autorizar(req, req.conta, tipo, DO_CELULAR[tipo], { permitiu })
    res.json({ ok: true })
  }))
  app.post('/eu/aceite', rota(async (req, res) => { await aceitar(req, req.conta); res.json(await eu(req.conta)) }))
  // Mensagens do master para esta conta, das mais novas para as mais antigas.
  // Com ?marca= (a da última resposta), o pedido espera até mudar alguma coisa: a mensagem chega na hora com o app aberto.
  async function caixa(conta) {
    const l = await q('SELECT m.id, m.titulo, m.texto, m.flash, m.link, mc.enviada_em, mc.envios, mc.aberta_em FROM chua_mensagens_contas mc JOIN chua_mensagens m ON m.id=mc.mensagem_id WHERE mc.conta_id=$1 AND mc.no_app=true ORDER BY mc.enviada_em DESC, m.id DESC LIMIT 100', [conta])
    return { l, marca: sha('2' + l.map(r => `${r.id}:${r.envios}:${r.aberta_em != null}`).join()).slice(0, 16) }
  }
  app.get('/mensagens', rota(async (req, res) => {
    let chegou, c = null
    if (req.query.marca) {
      // Liga o despertador antes de olhar a caixa: o que chegar no meio não se perde. Um pedido por conta.
      esperando.get(req.conta)?.()
      const espera = new Promise(ok => { chegou = ok }); esperando.set(req.conta, chegou)
      const fim = setTimeout(chegou, opcoes.espera ?? 25_000); res.on('close', chegou)
      try { c = await caixa(req.conta); if (c.marca === req.query.marca) { await espera; c = null } } finally { clearTimeout(fim); if (esperando.get(req.conta) === chegou) esperando.delete(req.conta) }
      if (res.destroyed) return
    }
    const { l, marca } = c ?? await caixa(req.conta)
    // Sem link próprio, a imagem leva ao primeiro link escrito na mensagem: quem escreveu lá espera que o toque funcione.
    const doTexto = t => { for (const [x] of String(t ?? '').matchAll(/(?:https?:\/\/|www\.)[^\s<>"']+/gi)) try { return linkDaImagem(x.replace(/[.,;:!?)\]}]+$/, '')) } catch {} return '' }
    res.json({ marca, mensagens: await Promise.all(l.map(async r => { const midias = await midiasDe(r.id)
      return { id: r.id, titulo: r.titulo, texto: r.texto, flash: r.flash, link: r.link || (midias.some(m => m.mostra === 'imagem') ? doTexto(r.texto) : ''), em: Number(r.enviada_em), envio: r.envios, aberta: r.aberta_em != null, midias } })) })
  }))
  app.post('/mensagens/:id/:passo', rota(async (req, res) => {
    const coluna = { aberta: 'aberta_em', lida: 'lida_em' }[req.params.passo]; if (!coluna) throw new Erro(404, 'nao_existe', 'Não existe')
    const id = parseInt(req.params.id) || 0
    await q('UPDATE chua_mensagens_contas SET aberta_em=COALESCE(aberta_em,$3) WHERE mensagem_id=$1 AND conta_id=$2 AND no_app=true', [id, req.conta, agora()])
    if (coluna === 'lida_em') await q('UPDATE chua_mensagens_contas SET lida_em=COALESCE(lida_em,$3) WHERE mensagem_id=$1 AND conta_id=$2 AND no_app=true', [id, req.conta, agora()])
    res.json({ ok: true })
  }))
  // Só quem recebeu a mensagem baixa o anexo dela.
  app.get('/mensagens/midias/:id', rota(async (req, res) => {
    const m = await um('SELECT d.tipo, d.dados FROM chua_midias d JOIN chua_mensagens_contas mc ON mc.mensagem_id=d.mensagem_id WHERE d.id=$1 AND mc.conta_id=$2 AND mc.no_app=true', [parseInt(req.params.id) || 0, req.conta])
    if (!m) throw new Erro(404, 'sem_anexo', 'Anexo não encontrado')
    mandarMidia(res, m)
  }))
  // Direitos do titular (LGPD, art. 18): cópia de tudo e exclusão.
  app.get('/eu/dados', rota(async (req, res) => {
    barra(`dados:${req.conta}`, 10, 3600_000)
    const id = req.conta
    const resto = { gerado_em: new Date(agora()).toISOString(), ...(await eu(id)), ultima_vez_no_app: Number((await um('SELECT vista_em FROM chua_contas WHERE id=$1', [id]))?.vista_em) || null,
      mudancas_de_plano: await mudancasDe(id),
      foto_jpeg_base64: (await um('SELECT dados FROM chua_fotos WHERE conta_id=$1', [id]))?.dados ?? null,
      entra_com: (await q('SELECT chave, em FROM chua_identidades WHERE conta_id=$1', [id])).map(r => ({ com: r.chave.split(':')[0], desde: Number(r.em) })),
      mensagens: await q('SELECT m.titulo, m.texto, m.flash, m.link, mc.enviada_em, mc.aberta_em, mc.lida_em FROM chua_mensagens_contas mc JOIN chua_mensagens m ON m.id=mc.mensagem_id WHERE mc.conta_id=$1 ORDER BY mc.enviada_em', [id]),
      autorizacoes: await autorizacoesDe('conta_id=$1', [id]),
      acessos: await q('SELECT acao, ip, aparelho, em FROM chua_acessos WHERE conta_id=$1 ORDER BY id', [id]) }
    // Os treinos vão aos poucos, para um histórico grande não ocupar a memória do servidor.
    res.type('json').write(`${JSON.stringify(resto).slice(0, -1)},"treinos":[`)
    try {
      for (let desde = 0, l, antes = ''; !res.destroyed && (l = await parteDaConta(id, desde)).length; antes = ',') {
        desde = l.at(-1).recebido_em
        if (!res.write(antes + JSON.stringify(l).slice(1, -1))) await new Promise(ok => { const segue = () => { res.off('drain', segue); res.off('close', segue); ok() }; res.on('drain', segue); res.on('close', segue) })
      }
      res.end(']}')
    } catch (e) { console.error('cópia dos dados:', e.message); res.destroy() } // já começou a responder: corta, em vez de entregar pela metade
  }))
  // Sair de um time: o técnico deixa de ver os treinos, que continuam com o atleta.
  app.delete('/times/:id', rota(async (req, res) => {
    for (const m of await q('SELECT id, time_id, convite FROM chua_membros WHERE time_id=$1 AND conta_id=$2', [req.params.id, req.conta])) {
      const t = await um('SELECT nome FROM chua_times WHERE id=$1', [m.time_id]); if (m.convite === 'aceito') await autorizar(req, req.conta, 'time', `Mostrar nome, altura, e-mail e treinos ao técnico do time ${t?.nome ?? ''}.`, { permitiu: false })
      await q('DELETE FROM chua_planos_treino_atletas WHERE membro_id=$1', [m.id]); await soltarTreinos(m.id)
      await q('UPDATE chua_treinos SET membro_id=NULL WHERE membro_id=$1 AND conta_id=$2', [m.id, req.conta])
      await q('DELETE FROM chua_membros WHERE id=$1', [m.id])
      await q('UPDATE chua_contas SET criada_por=NULL WHERE id=$1', [req.conta]) // saiu do time: a conta é só dele, mesmo se voltar
    }
    res.json(await eu(req.conta))
  }))
  app.post('/eu/senha', rota(async (req, res) => {
    const c = await um('SELECT email, nome, sem_senha FROM chua_contas WHERE id=$1', [req.conta])
    if (!c.sem_senha && await conferirSenha(req, c.email, req.body?.atual) !== req.conta) throw new Erro(403, 'senha_errada', 'A senha atual está errada')
    await senhaOk(req.body?.nova)
    await q('UPDATE chua_contas SET senha=$2, sem_senha=false, criada_por=NULL WHERE id=$1', [req.conta, await hashSenha(String(req.body.nova))])
    await q('DELETE FROM chua_master_sessoes WHERE conta_id=$1', [req.conta])
    await q('DELETE FROM chua_codigos WHERE conta_id=$1', [req.conta])
    await registrar(req, 'trocou_senha', req.conta); avisarTroca(c.email, c.nome)
    res.json({ ok: true })
  }))
  const emUso = () => new Erro(409, 'email_em_uso', 'Já existe uma conta com esse e-mail')
  const emailLivre = async (req, email) => { if (masters.has(email) || await um('SELECT id FROM chua_contas WHERE email=$1', [email])) { barra(`existe:${redeDe(req)}`, 10, 3600_000); throw emUso() } }
  // Confirmar o e-mail da conta: manda o código e confere.
  app.post('/eu/email/codigo', rota(async (req, res) => {
    semCorreio(); const c = await um('SELECT email, nome, email_confirmado_em FROM chua_contas WHERE id=$1', [req.conta])
    if (c.email_confirmado_em != null) return res.json({ confirmado: true })
    limiteDaConta(req, req.conta); const pedido = novoPedido()
    try { await mandarCodigo(pedido, 'email', req.conta, c.email, c.nome) } catch (e) { falhaCorreio(e); throw new Erro(503, 'email_nao_saiu', 'Não deu para enviar o e-mail agora. Confira o endereço e tente de novo.') }
    res.json({ pedido })
  }))
  app.post('/eu/email/confirmar', rota(async (req, res) => {
    semCorreio(); const c = await usarCodigo(req, 'email', req.body, req.conta)
    await confirmarEmail(c.id, c.email); await registrar(req, 'confirmou_email', c.id)
    res.json(await eu(c.id))
  }))
  // Errou o e-mail ao criar a conta: troca enquanto ele não foi confirmado.
  app.post('/eu/email', rota(async (req, res) => {
    semCorreio(); const c = await um('SELECT email, email_confirmado_em FROM chua_contas WHERE id=$1', [req.conta]), email = limpa(req.body?.email)
    if (c.email_confirmado_em != null) throw new Erro(400, 'ja_confirmado', 'O e-mail desta conta já foi confirmado. Para trocar, use Editar jogador na versão nova do app.')
    if (await conferirSenha(req, c.email, req.body?.senha) !== req.conta) throw new Erro(403, 'senha_errada', 'Senha errada')
    if (!emailOk(email) || email.length > 200) throw new Erro(400, 'email_invalido', 'E-mail inválido')
    await semTemporario(req, email, false)
    if (email !== c.email && (masters.has(email) || await um('SELECT id FROM chua_contas WHERE email=$1', [email]))) { barra(`existe:${redeDe(req)}`, 10, 3600_000); throw new Erro(409, 'email_em_uso', 'Já existe uma conta com esse e-mail') }
    await q('UPDATE chua_contas SET email=$2, criada_por=NULL WHERE id=$1', [req.conta, email]); await q('DELETE FROM chua_codigos WHERE conta_id=$1', [req.conta])
    await registrar(req, 'trocou_email', req.conta)
    res.json(await eu(req.conta))
  }))
  // Trocar o e-mail da conta, confirmado ou não: a senha prova quem é, e o código prova que o endereço novo é da pessoa. Só muda no fim.
  app.post('/eu/email/trocar', rota(async (req, res) => {
    semCorreio(); const c = await um('SELECT email, sem_senha FROM chua_contas WHERE id=$1', [req.conta]), email = limpa(req.body?.email)
    if (masters.has(c.email)) throw new Erro(400, 'conta_master', 'O e-mail da conta master muda no servidor')
    if (c.sem_senha) throw new Erro(400, 'crie_senha', 'Você entra com Google ou Apple. Crie uma senha primeiro; depois troque o e-mail.')
    if (await conferirSenha(req, c.email, req.body?.senha) !== req.conta) throw new Erro(403, 'senha_errada', 'Senha errada')
    if (!emailOk(email) || email.length > 200) throw new Erro(400, 'email_invalido', 'E-mail inválido')
    if (email === c.email) throw new Erro(400, 'mesmo_email', 'Esse já é o e-mail da conta')
    limiteDaConta(req, req.conta); barra(`novo:${req.conta}:${email}`, 5, DIA); barra(`novo:${email}`, 40, DIA); await semTemporario(req, email, false); await emailLivre(req, email)
    const pedido = novoPedido(); await q("DELETE FROM chua_codigos WHERE conta_id=$1 AND tipo='novo'", [req.conta])
    try { await mandarCodigo(pedido, 'novo', req.conta, email) } catch (e) { falhaCorreio(e); throw new Erro(503, 'email_nao_saiu', 'Não deu para enviar o e-mail agora. Confira o endereço e tente de novo.') }
    res.json({ pedido })
  }))
  app.post('/eu/email/trocar/confirmar', rota(async (req, res) => {
    semCorreio(); const c = await usarCodigo(req, 'novo', req.body, req.conta); await emailLivre(req, c.novo)
    try { await q('UPDATE chua_contas SET email=$2, email_confirmado_em=$3, criada_por=NULL WHERE id=$1', [c.id, c.novo, agora()]) }
    catch (e) { if (await um('SELECT id FROM chua_contas WHERE email=$1 AND id<>$2', [c.novo, c.id])) throw emUso(); throw e } // outra conta pegou o endereço neste instante
    await q('DELETE FROM chua_codigos WHERE conta_id=$1', [c.id]); await ligarCompras(c.id, c.novo)
    await registrar(req, 'trocou_email', c.id); correio.enviar({ para: c.email, ...CARTAS.emailTrocado(c.nome) }).catch(e => falhaCorreio(e))
    res.json(await eu(c.id))
  }))
  app.post('/eu/excluir', rota(async (req, res) => {
    const c = await um('SELECT email, sem_senha FROM chua_contas WHERE id=$1', [req.conta])
    // Quem entra com Google ou Apple não tem senha: confirma digitando o próprio e-mail.
    if (c.sem_senha ? limpa(req.body?.confirmar) !== c.email : await conferirSenha(req, c.email, req.body?.senha) !== req.conta) throw new Erro(403, 'senha_errada', c.sem_senha ? 'Digite o e-mail da sua conta' : 'Senha errada')
    if (masters.has(c.email)) throw new Erro(400, 'conta_master', 'A conta master não pode ser excluída pelo app')
    await apagarConta(req.conta); res.json({ ok: true })
  }))

  // ---------- planos
  const assinaturasDe = id => q('SELECT * FROM chua_assinaturas WHERE conta_id=$1', [id])
  async function planoProprio(id) { return vigente(await assinaturasDe(id), agora()) }
  async function timeDe(adminId) { return um('SELECT * FROM chua_times WHERE admin_id=$1', [adminId]) }
  async function membrosDoTime(timeId) {
    const ms = await q('SELECT * FROM chua_membros WHERE time_id=$1 ORDER BY criado_em, id', [timeId])
    for (const m of ms) m.paga = m.conta_id ? (await planoProprio(m.conta_id)) !== null : false
    return ms
  }
  /** Vagas do time agora (0 se o admin não tem plano de time valendo). */
  async function vagasDoAdmin(adminId) {
    const a = await planoProprio(adminId)
    return a && PLANOS[a.plano].tipo === 'TEAM' ? a.vagas : 0
  }
  /** Se sobrou gente ativa para as vagas do plano, desativa os mais novos. Sem plano de time, não mexe. */
  async function ajustarTime(adminId, primeiro = null) {
    const t = await timeDe(adminId); if (!t) return
    const a = await planoProprio(adminId); if (!a || PLANOS[a.plano].tipo !== 'TEAM') return
    const ms = await membrosDoTime(t.id)
    let sai = excedentes(ms, a.vagas)
    // Quem acabou de voltar a ocupar vaga (parou de pagar o próprio plano) é quem fica inativo; o admin pode trocar depois.
    const p = primeiro != null && ms.find(m => m.conta_id === primeiro && m.ativo && !m.paga && m.convite === 'aceito')
    if (p && sai.length && !sai.includes(p.id)) sai = [p.id, ...sai.slice(0, -1)]
    for (const id of sai) await q('UPDATE chua_membros SET ativo=false WHERE id=$1', [id])
  }
  /** O plano que vale para a conta: o próprio pago, ou o do time se for atleta ativo, ou grátis. */
  async function planoDaConta(id) {
    const proprio = await planoProprio(id)
    if (proprio) return resumo(proprio, agora())
    for (const m of await q("SELECT m.*, t.admin_id, t.nome AS time_nome FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='aceito' AND m.ativo=true", [id])) {
      await ajustarTime(m.admin_id)
      const ainda = await um('SELECT ativo FROM chua_membros WHERE id=$1', [m.id])
      const doAdmin = await planoProprio(m.admin_id)
      if (ainda?.ativo && doAdmin && PLANOS[doAdmin.plano].tipo === 'TEAM') return { ...resumo(doAdmin, agora(), 'time'), tipo: 'PRO', nome: `Atleta do ${m.time_nome}`, vagas: 1 }
    }
    return resumo(null)
  }

  // ---------- pagamentos
  /** A Greenn manda o valor em reais (99.9 ou "99.90"). */
  const centavos = v => v == null || v === '' || isNaN(Number(v)) ? null : Math.round(Number(v) * 100)
  async function registrarPagamento(p) {
    await q(`INSERT INTO chua_pagamentos(chave, conta_id, email, assinatura, pedido, evento, plano, vagas, valor_centavos, status, origem, pago_em, forma)
             VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13) ON CONFLICT (chave) DO NOTHING`,
      [p.chave, p.conta_id ?? null, p.email, p.assinatura ?? null, p.pedido ?? null, p.evento, p.plano ?? null, p.vagas ?? 1, p.valor ?? null, p.status, p.origem ?? 'greenn', p.em, p.forma ?? null])
  }
  const pagamentoPublico = (r, comValor = true) => ({ id: r.id, em: Number(r.pago_em), evento: r.evento, plano: r.plano, nome: PLANOS[r.plano]?.nome ?? r.plano, vagas: r.vagas,
    status: r.status, origem: r.origem, forma: r.forma ?? null, ...(comValor ? { valor_centavos: r.valor_centavos } : {}), ...(r.email_conta ? { email: r.email_conta } : {}) })
  const pagamentosDe = async contaId => (await q('SELECT * FROM chua_pagamentos WHERE conta_id=$1 ORDER BY pago_em DESC, id DESC LIMIT 100', [contaId])).map(r => pagamentoPublico(r))

  async function eu(id) {
    const c = await um('SELECT id, email, nome, altura, visual, criada_em, sem_senha, email_confirmado_em, raiox, show_drible, um_contra_um FROM chua_contas WHERE id=$1', [id]); c.foto = await fotoDe(id)
    c.criada_em = new Date(c.criada_em).getTime()
    // Sem envio de e-mail não há o que confirmar. Compra esperando: foi paga com este e-mail e só é liberada depois da confirmação.
    c.confirmar_email = !!correio && c.email_confirmado_em == null; delete c.email_confirmado_em
    c.compra_esperando = c.confirmar_email && !!vigente(await q('SELECT * FROM chua_assinaturas WHERE email=$1 AND conta_id IS NULL', [c.email]), agora())
    const plano = await planoDaConta(id)
    let time = null
    if (plano.tipo === 'TEAM') {
      await ajustarTime(id)
      const t = await timeDe(id) ?? await um('INSERT INTO chua_times(admin_id, criado_em) VALUES($1,$2) RETURNING *', [id, new Date(agora())])
      const ms = await membrosDoTime(t.id)
      time = { id: t.id, nome: t.nome, uniforme: t.uniforme ?? null, vagas: plano.vagas, livres: vagasLivres(ms, plano.vagas), membros: await Promise.all(ms.map(membroPublico)) }
    }
    const convites = await q("SELECT m.id, t.nome AS time FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='pendente'", [id])
    const times = await q("SELECT t.id, t.nome, t.uniforme, m.ativo FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='aceito'", [id])
    if (time) time.planos = await planosDoTime(time.id)
    // Treinos que um atleta montou para si no aparelho do técnico. Os que ele monta no próprio celular continuam só dele.
    if (time) time.treinos_dos_atletas = (await q('SELECT p.* FROM chua_planos_treino p JOIN chua_membros m ON m.id=p.dono_membro WHERE m.time_id=$1 ORDER BY p.criado_em DESC', [time.id])).map(p => ({ ...planoPublico(p), autor: 'eu', dono: p.dono_membro }))
    // Treinos que o técnico mandou para esta conta (como atleta).
    const recebidos = (await q(`SELECT p.*, t.nome AS time_nome, c.nome AS autor_nome FROM chua_planos_treino p JOIN chua_planos_treino_atletas a ON a.plano_id=p.id
      JOIN chua_membros m ON m.id=a.membro_id JOIN chua_times t ON t.id=p.time_id LEFT JOIN chua_contas c ON c.id=t.admin_id WHERE m.conta_id=$1 AND m.convite='aceito' AND m.ativo=true AND p.ativo=true AND p.dono_id IS NULL ORDER BY p.criado_em DESC`, [id])).map(p => ({ ...planoPublico(p), autor: 'tecnico', autor_nome: p.autor_nome || null }))
    // Treinos que a própria conta montou: só ela usa e só ela muda.
    const meus = (await q('SELECT * FROM chua_planos_treino WHERE dono_id=$1 ORDER BY criado_em DESC', [id])).map(p => ({ ...planoPublico(p), autor: 'eu' }))
    // Pagamentos: os da própria conta; o atleta vê também os do plano do time (sem valores).
    const pagamentos = await pagamentosDe(id)
    const pagamentos_do_time = []
    for (const t of times) { const adm = await um('SELECT admin_id FROM chua_times WHERE id=$1', [t.id])
      for (const r of await q('SELECT * FROM chua_pagamentos WHERE conta_id=$1 ORDER BY pago_em DESC, id DESC LIMIT 50', [adm.admin_id])) pagamentos_do_time.push({ ...pagamentoPublico(r, false), time: t.nome }) }
    return { ...(plano.tipo === 'FREE' ? { usos: await usosDe(id) } : {}), push: opcoes.push?.publico ?? null, conta: c, plano, time, convites, times, treinos_do_tecnico: recebidos, meus_treinos: meus, pagamentos, pagamentos_do_time,
      termos_pendentes: !(await um('SELECT id FROM chua_consentimentos WHERE conta_id=$1 AND versao=$2 AND tipo=$3 LIMIT 1', [id, VERSAO_TERMOS, 'termos'])) }
  }
  const planoPublico = p => ({ id: p.id, titulo: p.titulo, exercicios: JSON.parse(p.exercicios || '[]'), tempos: JSON.parse(p.tempos || '{}'), criado_em: Number(p.criado_em), vezes: p.vezes, dias: p.dias, ativo: p.ativo, ...(p.cor != null ? { cor: p.cor } : {}), ...(p.time_nome ? { time: p.time_nome } : {}), ...(p.membros ? { membros: p.membros } : {}) })
  async function planosDoTime(timeId) {
    const ps = await q('SELECT * FROM chua_planos_treino WHERE time_id=$1 AND dono_id IS NULL ORDER BY criado_em DESC', [timeId])
    for (const p of ps) p.membros = (await q('SELECT membro_id FROM chua_planos_treino_atletas WHERE plano_id=$1 ORDER BY membro_id', [p.id])).map(r => r.membro_id)
    return ps.map(p => ({ ...planoPublico(p), autor: 'tecnico' }))
  }
  async function membroPublico(m) {
    const c = m.conta_id ? await um('SELECT email, criada_por, email_confirmado_em FROM chua_contas WHERE id=$1', [m.conta_id]) : null, email = c?.email ?? null
    return { id: m.id, nome: m.nome, altura: m.altura, visual: m.visual, ativo: m.ativo, convite: m.convite, email, paga_proprio: m.paga, gerida: !!c && c.criada_por != null && c.email_confirmado_em == null && m.convite === 'aceito' }
  }

  // ---------- time (só o admin com plano de time)
  async function admin(req) {
    const vagas = await vagasDoAdmin(req.conta)
    if (!vagas) throw new Erro(403, 'sem_plano_time', 'Assine um plano de time para gerenciar atletas')
    const t = await timeDe(req.conta) ?? await um('INSERT INTO chua_times(admin_id, criado_em) VALUES($1,$2) RETURNING *', [req.conta, new Date(agora())])
    return { t, vagas }
  }
  const cabeMais = async t => { if ((await um('SELECT COUNT(*)::int AS n FROM chua_membros WHERE time_id=$1', [t.id])).n >= LIMITES.atletas) throw new Erro(409, 'time_cheio', `O time já tem ${LIMITES.atletas} atletas cadastrados. Exclua os que saíram.`) }
  async function temVaga(t, vagas, pagaProprio = false) {
    if (pagaProprio) return true
    return vagasLivres(await membrosDoTime(t.id), vagas) > 0
  }

  app.patch('/time', rota(async (req, res) => {
    const { t } = await admin(req), b = req.body ?? {}
    // Uniforme: as cores da camisa, do detalhe e do tênis. Pele, cabelo e número continuam de cada atleta.
    const u = b.uniforme === undefined ? null : String(b.uniforme ?? '').toLowerCase(); if (u !== null && !/^[0-9a-f]{6}(,[0-9a-f]{6}){2}$/.test(u)) throw new Erro(400, 'uniforme_invalido', 'Uniforme inválido')
    const comNome = u === null || b.nome !== undefined, nome = corta(String(b.nome ?? '').replace(/\s+/g, ' ').trim(), 40); if (comNome && !nome) throw new Erro(400, 'sem_nome', 'Dê um nome ao time')
    await q('UPDATE chua_times SET uniforme=COALESCE($2,uniforme), nome=COALESCE($3,nome) WHERE id=$1', [t.id, u, comNome ? nome : null])
    res.json(await eu(req.conta))
  }))
  // Novo atleta. Com e-mail e senha, ganha uma conta para treinar no próprio celular.
  app.post('/time/membros', rota(async (req, res) => {
    const { t, vagas } = await admin(req); const b = req.body ?? {}
    if (b.email && (masters.has(limpa(b.email)) || await um('SELECT id FROM chua_contas WHERE email=$1', [limpa(b.email)]))) throw new Erro(409, 'ja_tem_conta', 'Esse e-mail já tem conta. Envie um convite.')
    if (!(await temVaga(t, vagas))) throw new Erro(409, 'sem_vaga', 'Todas as vagas do plano estão ocupadas. Desative um atleta primeiro.')
    const responsavel = responsavelDe(b); barra(`atleta:${req.conta}`, 120, 3600_000); await cabeMais(t)
    const nome = corta(String(b.nome ?? '').trim(), 40); if (!nome) throw new Erro(400, 'sem_nome', 'Dê um nome ao atleta')
    let contaId = null
    if (b.email) {
      await semTemporario(req, b.email, false) // o técnico já tem conta: recusa o e-mail sem bloquear
      contaId = await criarConta({ email: b.email, senha: b.senha, nome: b.nome, altura: b.altura })
      await q('UPDATE chua_contas SET criada_por=$2 WHERE id=$1', [contaId, req.conta])
    }
    const m = await um("INSERT INTO chua_membros(time_id, conta_id, nome, altura, visual, convite, criado_em) VALUES($1,$2,$3,$4,$5,'aceito',$6) RETURNING id", [t.id, contaId, nome, alturaOk(b.altura), visualOk(b.visual), agora()])
    // O técnico declara que o atleta (ou o responsável, se for menor) autorizou. Fica na conta do atleta ou, sem conta, na do técnico.
    if (b.autorizado === true || responsavel) await autorizar(req, contaId ?? req.conta, 'cadastro', `O técnico cadastrou o atleta ${nome} no time ${t.nome} e declarou que ${responsavel ? 'ele é menor de 18 anos e o responsável autorizou' : 'ele autorizou'}.`, { responsavel, por: (await um('SELECT email FROM chua_contas WHERE id=$1', [req.conta])).email })
    res.status(201).json({ id: m.id, ...(await eu(req.conta)) }); if (contaId) avisarCriada(b.email, true, nome)
  }))
  // Atleta que já tem conta: chega um pedido para ele aceitar.
  app.post('/time/convites', rota(async (req, res) => {
    const { t, vagas } = await admin(req)
    barra(`convite:${req.conta}`, 60, 3600_000); await cabeMais(t)
    const c = await um('SELECT id, nome, altura, visual FROM chua_contas WHERE email=$1', [limpa(req.body?.email)])
    if (!c) throw new Erro(404, 'sem_conta', 'Não achamos conta com esse e-mail. Crie o atleta com e-mail e senha.')
    if (c.id === req.conta) throw new Erro(400, 'voce_mesmo', 'Esse é o seu e-mail')
    if (await um("SELECT id FROM chua_membros WHERE time_id=$1 AND conta_id=$2 AND convite<>'recusado'", [t.id, c.id])) throw new Erro(409, 'ja_convidado', 'Esse atleta já está no time ou já foi convidado')
    if (!(await temVaga(t, vagas, (await planoProprio(c.id)) !== null))) throw new Erro(409, 'sem_vaga', 'Todas as vagas do plano estão ocupadas. Desative um atleta primeiro.')
    await q("DELETE FROM chua_membros WHERE time_id=$1 AND conta_id=$2 AND convite='recusado'", [t.id, c.id])
    await q("INSERT INTO chua_membros(time_id, conta_id, nome, altura, visual, convite, criado_em) VALUES($1,$2,$3,$4,$5,'pendente',$6)", [t.id, c.id, c.nome || limpa(req.body.email), c.altura, c.visual, agora()])
    const aviso = await um("INSERT INTO chua_mensagens(titulo, texto, criada_em, origem) VALUES($1,$2,$3,'treino') RETURNING id", [`Convite: ${t.nome}`.slice(0, LIMITES.titulo), `O time ${t.nome} convidou você. Para aceitar ou recusar, abra Ajustes, Conta e plano.`, agora()])
    await entregar(aviso.id, [c.id])
    res.status(201).json(await eu(req.conta))
  }))
  app.patch('/time/membros/:id', rota(async (req, res) => {
    const { t, vagas } = await admin(req); const b = req.body ?? {}
    const m = await um('SELECT * FROM chua_membros WHERE id=$1 AND time_id=$2', [req.params.id, t.id])
    if (!m) throw new Erro(404, 'sem_membro', 'Atleta não encontrado')
    if (b.ativo === true && !m.ativo) {
      const paga = m.conta_id ? (await planoProprio(m.conta_id)) !== null : false
      if (!(await temVaga(t, vagas, paga))) throw new Erro(409, 'sem_vaga', 'Sem vaga: desative outro atleta para ativar este.')
    }
    await q('UPDATE chua_membros SET nome=COALESCE($2,nome), altura=COALESCE($3,altura), visual=COALESCE($4,visual), ativo=COALESCE($5,ativo) WHERE id=$1',
      [m.id, corta(b.nome, 40).trim() || null, b.altura == null ? null : alturaOk(b.altura), visualOk(b.visual), typeof b.ativo === 'boolean' ? b.ativo : null])
    if (b.ativo === true && !m.ativo) await avisarQueChegou(t, m.id)
    res.json(await eu(req.conta))
  }))
  // E-mail e senha da conta que o técnico criou para o atleta. Só enquanto o atleta não assumiu a conta: confirmou o e-mail ou trocou a senha,
  // daí em diante só ele muda. Conta que já existia e entrou por convite nunca é do técnico.
  app.patch('/time/membros/:id/conta', rota(async (req, res) => {
    const { t } = await admin(req), b = req.body ?? {}; barra(`atleta:${req.conta}`, 120, 3600_000)
    const m = await um("SELECT * FROM chua_membros WHERE id=$1 AND time_id=$2 AND convite='aceito'", [req.params.id, t.id]); if (!m) throw new Erro(404, 'sem_membro', 'Atleta não encontrado')
    const c = m.conta_id && await um('SELECT id, email, nome FROM chua_contas WHERE id=$1 AND criada_por=$2 AND email_confirmado_em IS NULL AND sem_senha=false', [m.conta_id, req.conta])
    if (!c || masters.has(c.email)) throw new Erro(403, 'conta_do_atleta', 'Esta conta é do atleta. Só ele troca o e-mail e a senha, no celular dele.')
    const email = b.email == null ? c.email : limpa(b.email), muda = email !== c.email, senha = b.senha ? String(b.senha) : null
    if (senha) await senhaOk(senha)
    // Quem pagou (ou ganhou) um plano próprio é dono da conta, mesmo sem confirmar o e-mail: a compra está presa a este endereço.
    if (await um('SELECT id FROM chua_assinaturas WHERE conta_id=$1 OR (conta_id IS NULL AND email=$2) LIMIT 1', [c.id, c.email])) throw new Erro(403, 'conta_do_atleta', 'Este atleta tem um plano próprio. Só ele troca o e-mail e a senha, no celular dele.')
    if (muda) { barra(`troca:membro:${m.id}`, 5, DIA); barra(`troca:tecnico:${req.conta}`, 20, DIA); if (!emailOk(email) || email.length > 200) throw new Erro(400, 'email_invalido', 'E-mail inválido'); await semTemporario(req, email, false); await emailLivre(req, email) }
    // As condições vão de novo na gravação: se o atleta assumiu a conta neste instante, nada muda.
    if ((muda || senha) && !(await um('UPDATE chua_contas SET email=$3, senha=COALESCE($4,senha) WHERE id=$1 AND criada_por=$2 AND email_confirmado_em IS NULL RETURNING id', [c.id, req.conta, email, senha ? await hashSenha(senha) : null]).catch(async e => { if (muda && await um('SELECT id FROM chua_contas WHERE email=$1', [email])) throw emUso(); throw e }))) throw new Erro(403, 'conta_do_atleta', 'Esta conta é do atleta. Só ele troca o e-mail e a senha, no celular dele.')
    if (muda || senha) await q('DELETE FROM chua_codigos WHERE conta_id=$1', [c.id])
    if (muda) { await registrar(req, 'tecnico_trocou_email', c.id); avisarCriada(email, true, c.nome); correio?.enviar({ para: c.email, ...CARTAS.emailTrocado(c.nome) }).catch(e => falhaCorreio(e)) }
    if (senha) { await registrar(req, 'tecnico_trocou_senha', c.id); if (!muda) avisarTroca(email, c.nome, true) }
    res.json(await eu(req.conta))
  }))
  /** Atleta fora do time: os treinos que ele montou continuam na conta dele. Sem conta, somem. */
  const soltarTreinos = async membro => { await q('DELETE FROM chua_planos_treino WHERE dono_membro=$1 AND dono_id IS NULL', [membro]); await q('UPDATE chua_planos_treino SET dono_membro=NULL WHERE dono_membro=$1', [membro]) }
  app.delete('/time/membros/:id', rota(async (req, res) => {
    const { t } = await admin(req)
    const m = await um('SELECT id, conta_id FROM chua_membros WHERE id=$1 AND time_id=$2', [parseInt(req.params.id) || 0, t.id])
    if (m?.conta_id) await q('UPDATE chua_contas SET criada_por=NULL WHERE id=$1 AND criada_por=$2', [m.conta_id, req.conta])
    if (m) { await q('DELETE FROM chua_planos_treino_atletas WHERE membro_id=$1', [req.params.id]); await soltarTreinos(req.params.id) }
    await q('DELETE FROM chua_membros WHERE id=$1 AND time_id=$2', [req.params.id, t.id]) // a conta do atleta e os treinos dele continuam
    res.json(await eu(req.conta))
  }))
  app.post('/convites/:id/:resposta', rota(async (req, res) => {
    if (!['aceitar', 'recusar'].includes(req.params.resposta)) throw new Erro(400, 'resposta_invalida', 'Responda aceitar ou recusar')
    const m = await um("SELECT * FROM chua_membros WHERE id=$1 AND conta_id=$2 AND convite='pendente'", [req.params.id, req.conta])
    if (!m) throw new Erro(404, 'sem_convite', 'Convite não encontrado')
    if (req.params.resposta === 'aceitar') {
      const t = await um('SELECT * FROM chua_times WHERE id=$1', [m.time_id]); const vagas = await vagasDoAdmin(t.admin_id)
      const paga = (await planoProprio(req.conta)) !== null
      await q("UPDATE chua_membros SET convite='aceito', ativo=$2 WHERE id=$1", [m.id, vagas > 0 && await temVaga(t, vagas, paga)])
      await avisarQueChegou(t, m.id)
      await recarimbar(req.conta); await q('UPDATE chua_contas SET criada_por=NULL WHERE id=$1', [req.conta])
      await autorizar(req, req.conta, 'time', `Mostrar nome, altura, e-mail e treinos ao técnico do time ${t.nome}.`)
    } else await q("UPDATE chua_membros SET convite='recusado' WHERE id=$1", [m.id])
    res.json(await eu(req.conta))
  }))

  // ---------- treinos criados pelo técnico: escolhe os exercícios e os atletas que recebem
  /** Tempo de cada exercício só neste treino, em segundos: {codigo: segundos}. O que não vem fica com o tempo do exercício. */
  // Tempo de cada exercício (10 s a 1 h) e, em "<id>:rep", as repetições que o técnico pediu (1 a 500).
  const temposOk = (v, exercicios) => { const r = {}; if (v && typeof v === 'object') for (const id of exercicios) { const n = Math.round(Number(Object.hasOwn(v, id) ? v[id] : NaN)); if (n >= 10 && n <= 3600) r[id] = n
    const k = `${id}:rep`, m = Math.round(Number(Object.hasOwn(v, k) ? v[k] : NaN)); if (m >= 1 && m <= 500) r[k] = m } return JSON.stringify(r) }
  async function planoOk(t, b) {
    const titulo = String(b.titulo ?? '').trim().slice(0, 60) || 'Treino do técnico'
    const exercicios = [...new Set((Array.isArray(b.exercicios) ? b.exercicios : []).map(x => String(x).slice(0, 40)))].slice(0, LIMITES.exercicios)
    if (!exercicios.length) throw new Erro(400, 'sem_exercicios', 'Escolha pelo menos um exercício')
    const doTime = new Set((await q('SELECT id FROM chua_membros WHERE time_id=$1', [t.id])).map(r => r.id))
    const membros = [...new Set((Array.isArray(b.membros) ? b.membros : []).map(Number))].filter(id => doTime.has(id))
    if (!membros.length) throw new Erro(400, 'sem_atletas', 'Escolha pelo menos um atleta')
    return { titulo, exercicios: JSON.stringify(exercicios), tempos: temposOk(b.tempos, exercicios), membros, ...frequencia(b.vezes, b.dias) }
  }
  /** Conta de cada atleta que treina com a própria conta. Quem não tem conta não recebe aviso. */
  const contasDos = async membros => { const tem = new Set(membros); return (await q("SELECT id, conta_id FROM chua_membros WHERE conta_id IS NOT NULL AND convite='aceito' AND ativo=true")).filter(m => tem.has(m.id)).map(m => m.conta_id) }
  /** Aviso no sininho do jogador: treino criado, mudado, desligado ou ligado de novo. */
  async function avisarTreino(t, plano, membros, titulo, abertura, completo = true) {
    const contas = await contasDos(membros), quem = await recebem(membros); if (!contas.length) return quem
    const m = await um("INSERT INTO chua_mensagens(titulo, texto, criada_em, origem) VALUES($1,$2,$3,'treino') RETURNING id", [`${titulo}: ${plano.titulo}`.slice(0, LIMITES.titulo), completo ? `${abertura}\n\n${resumoDoTreino(plano, t.nome)}` : abertura, agora()])
    await entregar(m.id, contas); return quem
  }
  /** Para o técnico saber quem recebe o aviso e quem não recebe, e por quê. */
  async function recebem(membros) {
    const tem = new Set(membros), r = { enviados: [], sem_conta: [], inativos: [], convite: [] }
    if (tem.size) for (const m of await q(`SELECT id, nome, conta_id, ativo, convite FROM chua_membros WHERE id IN (${[...tem].map((_, i) => `$${i + 1}`)})`, [...tem])) (m.conta_id == null ? r.sem_conta : m.convite !== 'aceito' ? r.convite : !m.ativo ? r.inativos : r.enviados).push(m.nome)
    return r
  }
  /** Quem aceitou o convite ou voltou a ficar ativo recebe agora os treinos que já estavam no nome dele. */
  async function avisarQueChegou(t, membro) {
    for (const p of (await planosDoTime(t.id)).filter(p => p.ativo && p.membros.includes(membro)).slice(0, 5)) await avisarTreino(t, p, [membro], 'Treino novo', 'Seu técnico tem um treino para você.')
  }
  /** A cor da capa que a pessoa escolheu: 0 a 11, uma das prontas do app; 0x1000000 + RRGGBB, uma criada por ela. Mudar só a cor não avisa ninguém. */
  const pintar = async (id, b) => { if (Number.isInteger(b?.cor) && (b.cor >= 0 && b.cor < 12 || b.cor >= 0x1000000 && b.cor <= 0x1FFFFFF)) await q('UPDATE chua_planos_treino SET cor=$2 WHERE id=$1', [id, b.cor]) }
  app.post('/time/planos', rota(async (req, res) => {
    const { t } = await admin(req); barra(`plano:${req.conta}`, 60, 3600_000); const n = await planoOk(t, req.body ?? {})
    if ((await um('SELECT COUNT(*)::int AS n FROM chua_planos_treino WHERE time_id=$1', [t.id])).n >= LIMITES.planos) throw new Erro(409, 'muitos_treinos', `O time já tem ${LIMITES.planos} treinos. Apague os que não usa mais.`)
    const p = await um('INSERT INTO chua_planos_treino(time_id, titulo, exercicios, criado_em, vezes, dias, autor_id, tempos) VALUES($1,$2,$3,$4,$5,$6,$7,$8) RETURNING id', [t.id, n.titulo, n.exercicios, agora(), n.vezes, n.dias, req.conta, n.tempos])
    await pintar(p.id, req.body)
    for (const m of n.membros) await q('INSERT INTO chua_planos_treino_atletas(plano_id, membro_id) VALUES($1,$2)', [p.id, m])
    const avisos = await avisarTreino(t, { ...n, exercicios: JSON.parse(n.exercicios), tempos: JSON.parse(n.tempos) }, n.membros, 'Treino novo', 'Seu técnico criou um treino para você.')
    res.status(201).json({ id: p.id, avisos, ...(await eu(req.conta)) })
  }))
  // Corrigir um treino (tudo de uma vez) ou só ligar e desligar com {ativo}. O que os atletas já fizeram não muda.
  app.patch('/time/planos/:id', rota(async (req, res) => {
    const { t } = await admin(req); barra(`plano:${req.conta}`, 60, 3600_000); const b = req.body ?? {}; let avisos = null
    const p = await um('SELECT * FROM chua_planos_treino WHERE id=$1 AND time_id=$2 AND dono_id IS NULL', [parseInt(req.params.id) || 0, t.id]); if (!p) throw new Erro(404, 'sem_treino', 'Treino não encontrado')
    if (['titulo', 'exercicios', 'membros', 'vezes', 'dias', 'tempos'].some(k => b[k] !== undefined)) {
      const antes = new Set((await q('SELECT membro_id FROM chua_planos_treino_atletas WHERE plano_id=$1', [p.id])).map(r => r.membro_id))
      const n = await planoOk(t, { titulo: p.titulo, exercicios: JSON.parse(p.exercicios || '[]'), membros: [...antes], vezes: p.vezes, dias: p.dias, tempos: JSON.parse(p.tempos || '{}'), ...b })
      await q('UPDATE chua_planos_treino SET titulo=$2, exercicios=$3, vezes=$4, dias=$5, tempos=$6 WHERE id=$1', [p.id, n.titulo, n.exercicios, n.vezes, n.dias, n.tempos])
      await q('DELETE FROM chua_planos_treino_atletas WHERE plano_id=$1', [p.id])
      for (const m of n.membros) await q('INSERT INTO chua_planos_treino_atletas(plano_id, membro_id) VALUES($1,$2)', [p.id, m])
      // Quem já tinha o treino só é avisado se o treino mudou; quem entrou agora recebe como novo. Treino desligado não avisa.
      if (p.ativo && b.ativo !== false) {
        const plano = { ...n, exercicios: JSON.parse(n.exercicios), tempos: JSON.parse(n.tempos) }, mudou = (p.tempos || '{}') !== n.tempos || p.titulo !== n.titulo || p.exercicios !== n.exercicios || p.vezes !== n.vezes || p.dias !== n.dias
        const novos = n.membros.filter(m => !antes.has(m)); if (novos.length) avisos = await avisarTreino(t, plano, novos, 'Treino novo', 'Seu técnico criou um treino para você.')
        if (mudou) await avisarTreino(t, plano, n.membros.filter(m => antes.has(m)), 'Treino alterado', 'Seu técnico mudou este treino. Agora ele está assim:')
      }
    }
    if (typeof b.ativo === 'boolean' && b.ativo !== p.ativo) {
      const atual = (await planosDoTime(t.id)).find(x => x.id === p.id)
      if (b.ativo) await avisarTreino(t, atual, atual.membros, 'Treino de volta', 'Seu técnico ligou este treino de novo.'); else await avisarTreino(t, atual, atual.membros, 'Treino pausado', 'Seu técnico desligou este treino. O que você já fez continua no histórico.', false)
    }
    if (typeof b.ativo === 'boolean') await q('UPDATE chua_planos_treino SET ativo=$2 WHERE id=$1', [p.id, b.ativo])
    await pintar(p.id, b)
    res.json({ ...(await eu(req.conta)), ...(avisos ? { avisos } : {}) })
  }))
  // Apagar o treino não apaga o que já foi feito: cada treino feito guarda o título dele.
  app.delete('/time/planos/:id', rota(async (req, res) => {
    const { t } = await admin(req)
    const p = await um('SELECT id FROM chua_planos_treino WHERE id=$1 AND time_id=$2 AND dono_id IS NULL', [parseInt(req.params.id) || 0, t.id])
    if (p) { await q('DELETE FROM chua_planos_treino_atletas WHERE plano_id=$1', [p.id]); await q('DELETE FROM chua_planos_treino WHERE id=$1', [p.id]) }
    res.json(await eu(req.conta))
  }))

  // ---------- treino próprio: o jogador monta para si mesmo. Não vai para mais ninguém e só a própria conta muda ou apaga.
  function treinoProprio(b) {
    const titulo = String(b.titulo ?? '').trim().slice(0, 60) || 'Meu treino'
    const exercicios = [...new Set((Array.isArray(b.exercicios) ? b.exercicios : []).map(x => String(x).slice(0, 40)))].slice(0, LIMITES.exercicios)
    if (!exercicios.length) throw new Erro(400, 'sem_exercicios', 'Escolha pelo menos um exercício')
    return { titulo, exercicios: JSON.stringify(exercicios), tempos: temposOk(b.tempos, exercicios), ...frequencia(b.vezes, b.dias) }
  }
  async function gravarProprio(p, b) { const n = treinoProprio({ titulo: p.titulo, vezes: p.vezes, dias: p.dias, tempos: JSON.parse(p.tempos || '{}'), ...b }); await q('UPDATE chua_planos_treino SET titulo=$2, exercicios=$3, vezes=$4, dias=$5, tempos=$6 WHERE id=$1', [p.id, n.titulo, n.exercicios, n.vezes, n.dias, n.tempos]) }
  // O mesmo no aparelho do técnico, com um atleta escolhido: o treino é só daquele atleta. Se ele tem conta, aparece também no celular dele.
  async function doAtleta(req) { const { t } = await admin(req); const m = await um("SELECT * FROM chua_membros WHERE id=$1 AND time_id=$2 AND convite='aceito'", [parseInt(req.params.membro) || 0, t.id]); if (!m) throw new Erro(404, 'sem_membro', 'Atleta não encontrado'); return m }
  app.post('/time/membros/:membro/planos', rota(async (req, res) => {
    const m = await doAtleta(req); barra(`plano:${req.conta}`, 60, 3600_000); const n = treinoProprio(req.body ?? {})
    if ((await um('SELECT COUNT(*)::int AS n FROM chua_planos_treino WHERE dono_membro=$1', [m.id])).n >= LIMITES.planos) throw new Erro(409, 'muitos_treinos', `${m.nome} já tem ${LIMITES.planos} treinos. Apague os que não usa mais.`)
    const p = await um('INSERT INTO chua_planos_treino(time_id, titulo, exercicios, criado_em, vezes, dias, autor_id, dono_id, dono_membro, tempos) VALUES(0,$1,$2,$3,$4,$5,$6,$7,$8,$9) RETURNING id', [n.titulo, n.exercicios, agora(), n.vezes, n.dias, req.conta, m.conta_id, m.id, n.tempos])
    await pintar(p.id, req.body)
    res.status(201).json({ id: p.id, ...(await eu(req.conta)) })
  }))
  app.patch('/time/membros/:membro/planos/:id', rota(async (req, res) => {
    const m = await doAtleta(req); barra(`plano:${req.conta}`, 60, 3600_000)
    const p = await um('SELECT * FROM chua_planos_treino WHERE id=$1 AND dono_membro=$2', [parseInt(req.params.id) || 0, m.id]); if (!p) throw new Erro(404, 'sem_treino', 'Treino não encontrado')
    if (req.body?.exercicios !== undefined) await gravarProprio(p, req.body)
    await pintar(p.id, req.body)
    res.json(await eu(req.conta))
  }))
  app.delete('/time/membros/:membro/planos/:id', rota(async (req, res) => {
    const m = await doAtleta(req); await q('DELETE FROM chua_planos_treino WHERE id=$1 AND dono_membro=$2', [parseInt(req.params.id) || 0, m.id])
    res.json(await eu(req.conta))
  }))
  app.post('/eu/planos', rota(async (req, res) => {
    barra(`plano:${req.conta}`, 60, 3600_000); const n = treinoProprio(req.body ?? {})
    if ((await um('SELECT COUNT(*)::int AS n FROM chua_planos_treino WHERE dono_id=$1', [req.conta])).n >= LIMITES.planos) throw new Erro(409, 'muitos_treinos', `Você já tem ${LIMITES.planos} treinos. Apague os que não usa mais.`)
    const p = await um('INSERT INTO chua_planos_treino(time_id, titulo, exercicios, criado_em, vezes, dias, autor_id, dono_id, tempos) VALUES(0,$1,$2,$3,$4,$5,$6,$6,$7) RETURNING id', [n.titulo, n.exercicios, agora(), n.vezes, n.dias, req.conta, n.tempos])
    await pintar(p.id, req.body)
    res.status(201).json({ id: p.id, ...(await eu(req.conta)) })
  }))
  app.patch('/eu/planos/:id', rota(async (req, res) => {
    barra(`plano:${req.conta}`, 60, 3600_000); const b = req.body ?? {}
    const p = await um('SELECT * FROM chua_planos_treino WHERE id=$1 AND dono_id=$2', [parseInt(req.params.id) || 0, req.conta]); if (!p) throw new Erro(404, 'sem_treino', 'Treino não encontrado')
    if (b.exercicios !== undefined) { await gravarProprio(p, b) }
    await pintar(p.id, b)
    if (typeof b.ativo === 'boolean') await q('UPDATE chua_planos_treino SET ativo=$2 WHERE id=$1', [p.id, b.ativo])
    res.json(await eu(req.conta))
  }))
  app.delete('/eu/planos/:id', rota(async (req, res) => {
    await q('DELETE FROM chua_planos_treino WHERE id=$1 AND dono_id=$2', [parseInt(req.params.id) || 0, req.conta])
    res.json(await eu(req.conta))
  }))

  // ---------- treinos: o celular manda assim que tem internet; reenviar não duplica
  async function podeLancar(req, membroId, inicio) {
    if (membroId == null) {
      // Conta de time não treina: o treino é sempre de um atleta. Os feitos antes de o time existir continuam entrando.
      const t = await vagasDoAdmin(req.conta) ? await timeDe(req.conta) : null
      if (t && Number(inicio) >= new Date(t.criado_em).getTime()) throw new Erro(409, 'escolha_um_atleta', 'Na conta de time, escolha um atleta para treinar')
      // Atleta inativo no time não lança treino pelo time; na própria conta grátis continua.
      return { conta: req.conta, membro: null }
    }
    const m = await um('SELECT m.*, t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.id=$1', [membroId])
    if (!m || m.admin_id !== req.conta) throw new Erro(403, 'nao_e_seu_atleta', 'Atleta de outro time')
    // Sem o sim do atleta, o técnico não escreve na conta dele.
    if (m.convite !== 'aceito') throw new Erro(403, 'convite_nao_aceito', 'O atleta ainda não aceitou o convite')
    if (!m.ativo) throw new Erro(409, 'atleta_inativo', 'Atleta inativo: ative-o para lançar treinos')
    return { conta: m.conta_id, membro: m.id }
  }
  /**
   * App modificado não fura o plano grátis: o servidor também conta os 7 dias. Vale só para o que com certeza passou do limite:
   * mesmo exercício de novo na semana, ou mais de um por categoria (7). Treino de quando havia plano, ou de antes da conta, entra.
   */
  async function passouDoGratis(conta, x) {
    const inicio = Number(x.inicio), c = await um('SELECT criada_em FROM chua_contas WHERE id=$1', [conta])
    if (inicio < new Date(c.criada_em).getTime() || (await assinaturasDe(conta)).some(a => inicio <= Number(a.vence_em) + 3 * DIA)) return false
    const perto = await q('SELECT exercicio FROM chua_treinos WHERE conta_id=$1 AND id<>$2 AND inicio>$3 AND inicio<$4', [conta, String(x.id), inicio - 6.9 * DIA, inicio + 6.9 * DIA])
    return perto.length >= 7 || perto.some(r => r.exercicio === x.exercicio)
  }
  /**
   * Hora em que o treino chegou, sempre maior que a do anterior. O celular pede "o que chegou depois de X" e recebe em partes:
   * se duas chegadas tivessem a mesma hora, uma podia ficar para trás.
   */
  let ultimoCarimbo = null
  async function carimbo() {
    if (ultimoCarimbo === null) { const r = await um('SELECT MAX(recebido_em) AS m FROM chua_treinos'); ultimoCarimbo ??= Number(r?.m) || 0 }
    return ultimoCarimbo = Math.max(agora(), ultimoCarimbo + 1)
  }
  /** O atleta aceitou o convite: o histórico dele conta como chegado agora, para o celular do técnico baixar. Em grupos pequenos. */
  async function recarimbar(conta) {
    let grupo = [], bytes = 0
    const gravar = async () => { if (grupo.length) await q(`UPDATE chua_treinos SET recebido_em=$1 WHERE id IN (${grupo.map((_, i) => `$${i + 2}`).join(',')})`, [await carimbo(), ...grupo]); grupo = []; bytes = 0 }
    for (const r of await q('SELECT id, octet_length(arremessos) AS tam FROM chua_treinos WHERE conta_id=$1 ORDER BY recebido_em, id', [conta])) {
      if (grupo.length >= 100 || (grupo.length && bytes + r.tam > 1024 * 1024)) await gravar()
      grupo.push(r.id); bytes += r.tam ?? 0
    }
    await gravar()
  }
  /** Até onde vai esta parte do histórico: no máximo LIMITES.pagina treinos ou LIMITES.paginaBytes, sem separar os de mesma hora. */
  function corteDa(linhas) {
    let n = 0, bytes = 0, ate = null
    for (const r of linhas) { const em = Number(r.recebido_em), tam = r.tam ?? 0; if (em !== ate && n && (n >= LIMITES.pagina || bytes + tam > LIMITES.paginaBytes)) break; n++; bytes += tam; ate = em }
    return ate
  }
  /** Uma parte do histórico da conta. A próxima começa no maior recebido_em desta. */
  async function parteDaConta(conta, desde) {
    const ate = corteDa(await q(`SELECT recebido_em, octet_length(arremessos) AS tam FROM chua_treinos WHERE conta_id=$1 AND recebido_em>$2 ORDER BY recebido_em LIMIT ${LIMITES.pagina + 1}`, [conta, desde]))
    return ate === null ? [] : (await q('SELECT * FROM chua_treinos WHERE conta_id=$1 AND recebido_em>$2 AND recebido_em<=$3 ORDER BY recebido_em', [conta, desde, ate])).map(treinoPublico)
  }
  /** Arremessos em JSON, com teto. Passou do tamanho, saem os arcos, que são só o desenho: cortar o texto no meio estragaria o treino. */
  function arremessosOk(v) {
    const l = (Array.isArray(v) ? v : []).slice(0, LIMITES.arremessos), t = JSON.stringify(l); if (t.length <= 200_000) return t
    const s = JSON.stringify(l.map(x => x && typeof x === 'object' ? Object.fromEntries(Object.entries(x).filter(([, y]) => y === null || ['number', 'boolean'].includes(typeof y)).slice(0, 12)) : null)); return s.length <= 200_000 ? s : '[]'
  }
  const inteiro = (v, max) => Math.min(max, Math.max(0, Math.trunc(Number(v)) || 0))
  // ---------- plano grátis: cada treino começado, terminado ou não. Fica aqui para apagar os dados do app não recomeçar a semana.
  const usosDe = async conta => (await q('SELECT exercicio, em FROM chua_usos WHERE conta_id=$1 AND em>$2 ORDER BY em', [conta, agora() - 8 * DIA])).map(r => ({ exercicio: r.exercicio, em: Number(r.em) }))
  /** Código do aparelho: um resumo sem volta, que não identifica a pessoa. */
  const aparelhoDe = req => { const a = String(req.get('x-aparelho') ?? ''); return /^[0-9a-f]{64}$/.test(a) ? a : null }
  const usosDoAparelho = async a => a ? (await q('SELECT exercicio, em FROM chua_usos WHERE aparelho=$1 AND em>$2 ORDER BY em DESC LIMIT 60', [a, agora() - 8 * DIA])).map(r => ({ exercicio: r.exercicio, em: Number(r.em) })) : []
  app.post('/usos', rota(async (req, res) => {
    barra(`usos:${req.conta}`, 60, 3600_000)
    if ((await planoDaConta(req.conta)).tipo === 'FREE') {
      const t = agora(), tem = await usosDe(req.conta)
      for (const x of (Array.isArray(req.body?.usos) ? req.body.usos : []).slice(0, 40)) {
        const id = String(x?.exercicio ?? ''), pedido = Number(x?.em); if (!exercicio(id) || !Number.isFinite(pedido) || pedido < t - 8 * DIA || tem.length >= 60) continue
        const em = Math.round(Math.min(t, pedido)); if (tem.some(u => u.exercicio === id && Math.abs(u.em - em) < 3 * 3600_000)) continue
        await q('INSERT INTO chua_usos(conta_id, aparelho, exercicio, em) VALUES($1,$2,$3,$4)', [req.conta, aparelhoDe(req), id, em]); tem.push({ exercicio: id, em })
      }
      await q('DELETE FROM chua_usos WHERE em<$1', [t - 8 * DIA])
    }
    res.json({ ok: true })
  }))
  app.post('/treinos', rota(async (req, res) => {
    barra(`treinos:${req.conta}`, 240, 3600_000)
    const gratis = (await planoDaConta(req.conta)).tipo === 'FREE'
    const lista = Array.isArray(req.body) ? req.body : [req.body]
    const salvos = [], recusados = []; let uso = null
    for (const x of lista.slice(0, 200)) {
      if (!x?.id || !x.exercicio || !x.inicio) { recusados.push({ id: x?.id, erro: 'incompleto' }); continue }
      try {
        const inicio = Number(x.inicio); if (!Number.isFinite(inicio) || inicio < Date.UTC(2020, 0) || inicio > agora() + 2 * DIA) throw new Erro(400, 'data_invalida')
        // O código do treino vem do celular: quem souber o de outra conta não mexe nele.
        const ja = await um('SELECT conta_id, enviado_por FROM chua_treinos WHERE id=$1', [String(x.id).slice(0, 64)])
        if (ja && ja.enviado_por !== req.conta && ja.conta_id !== req.conta) throw new Erro(403, 'de_outra_conta')
        if (!uso) { const u = await um('SELECT COUNT(*)::int AS n, SUM(octet_length(arremessos)) AS bytes FROM chua_treinos WHERE enviado_por=$1', [req.conta]); uso = { n: u.n, bytes: Number(u.bytes) || 0 } }
        if (!ja && uso.n >= LIMITES.treinos) throw new Erro(409, 'historico_cheio')
        const dono = await podeLancar(req, x.membro_id ?? null, x.inicio)
        if (gratis && dono.membro == null && !ja && await passouDoGratis(req.conta, x)) throw new Erro(403, 'limite_gratis')
        let membro = dono.membro
        if (membro == null) membro = (await um("SELECT id FROM chua_membros WHERE conta_id=$1 AND convite='aceito' AND ativo=true ORDER BY id LIMIT 1", [req.conta]))?.id ?? null
        const arremessos = arremessosOk(x.arremessos), peso = Buffer.byteLength(arremessos)
        if (peso > 2 && uso.bytes + peso > LIMITES.espacoTreinos) throw new Erro(409, 'historico_cheio')
        await q(`INSERT INTO chua_treinos(id, conta_id, membro_id, exercicio, inicio, segundos, pontos, cestas, total, detalhe, arremessos, enviado_por, recebido_em, plano_id, plano_titulo, plano_total, rodada)
                 VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17)
                 ON CONFLICT (id) DO UPDATE SET segundos=EXCLUDED.segundos, pontos=EXCLUDED.pontos, cestas=EXCLUDED.cestas, total=EXCLUDED.total, detalhe=EXCLUDED.detalhe, arremessos=EXCLUDED.arremessos`,
          [String(x.id).slice(0, 64), dono.conta, membro, String(x.exercicio).slice(0, 40), Math.round(inicio), inteiro(x.segundos, 86_400), x.pontos == null || !Number.isFinite(Number(x.pontos)) ? null : Math.min(100_000, Math.max(0, Number(x.pontos))), Math.min(inteiro(x.cestas, 5000), inteiro(x.total, 5000)), inteiro(x.total, 5000),
            String(x.detalhe ?? '').slice(0, 2000), arremessos, req.conta, await carimbo(),
            parseInt(x.plano_id) || null, x.plano_id ? String(x.plano_titulo ?? '').slice(0, 60) : null, x.plano_id ? Math.min(99, parseInt(x.plano_total) || 0) : null, x.plano_id ? String(x.rodada ?? '').slice(0, 64) : null])
        salvos.push(x.id); uso.bytes += peso; if (!ja) uso.n++
      } catch (e) { recusados.push({ id: x.id, erro: e.codigo ?? 'erro' }) }
    }
    res.json({ salvos, recusados })
  }))
  // Apagar do histórico: os da própria conta e, para o técnico, os de atleta que não tem conta. Os de atleta com conta são dele.
  app.post('/treinos/apagar', rota(async (req, res) => {
    const ids = (Array.isArray(req.body?.ids) ? req.body.ids : []).slice(0, 500).map(x => String(x).slice(0, 64)); const t = await timeDe(req.conta)
    for (const id of ids) {
      await q('DELETE FROM chua_treinos WHERE id=$1 AND conta_id=$2', [id, req.conta])
      if (t) await q('DELETE FROM chua_treinos WHERE id=$1 AND conta_id IS NULL AND membro_id IN (SELECT id FROM chua_membros WHERE time_id=$2)', [id, t.id])
    }
    res.json({ ok: true })
  }))
  const treinoPublico = r => ({ ...r, inicio: Number(r.inicio), recebido_em: Number(r.recebido_em), arremessos: lerLista(r.arremessos) })
  const lerLista = t => { try { return JSON.parse(t || '[]') } catch { return [] } } // treino antigo que foi cortado no meio
  const aPartirDe = req => { const n = Number(req.query.desde); return Number.isSafeInteger(n) ? n : 0 }
  // Histórico da própria conta, em partes: ao entrar num celular novo, vem tudo, uma parte a cada sincronização.
  app.get('/treinos', rota(async (req, res) => {
    res.json(await parteDaConta(req.conta, aPartirDe(req)))
  }))
  // O admin vê os treinos dos atletas assim que chegam, só de quem aceitou o convite.
  app.get('/time/treinos', rota(async (req, res) => {
    const { t } = await admin(req); const desde = aPartirDe(req)
    const de = `FROM chua_treinos tr JOIN chua_membros m ON (m.id=tr.membro_id OR (m.conta_id IS NOT NULL AND m.conta_id=tr.conta_id)) WHERE m.time_id=$1 AND m.convite='aceito' AND tr.recebido_em>$2`
    const ate = corteDa(await q(`SELECT tr.recebido_em, octet_length(tr.arremessos) AS tam ${de} ORDER BY tr.recebido_em LIMIT ${LIMITES.pagina + 1}`, [t.id, desde])); if (ate === null) return res.json([])
    const rows = await q(`SELECT tr.*, m.id AS do_membro ${de} AND tr.recebido_em<=$3 ORDER BY tr.recebido_em`, [t.id, desde, ate])
    const vistos = new Set()
    res.json(rows.filter(r => !vistos.has(r.id) && vistos.add(r.id)).map(r => ({ ...treinoPublico(r), membro_id: r.do_membro })))
  }))

  // ---------- Greenn
  // A Greenn não documenta assinatura nos avisos. Por isso o endereço leva uma chave secreta: /greenn/<GREENN_SEGREDO>.
  async function greenn(req, res) {
    const segredo = opcoes.greennSegredo ?? ''
    if (segredo.length < 16 || !crypto.timingSafeEqual(Buffer.from(sha(req.params.segredo)), Buffer.from(sha(segredo)))) {
      barra(`greenn:${redeDe(req)}`, 20, 15 * 60_000)
      return res.status(401).json({ erro: 'chave_invalida' })
    }
    const b = req.body ?? {}
    const venda = b.currentSale ?? b.sale ?? {}
    // Guardamos só o que o plano precisa: o aviso também traz CPF, telefone e endereço, que não usamos.
    const r = { evento: String(b.event ?? b.type ?? 'desconhecido').slice(0, 40), status: String(b.currentStatus ?? '').toLowerCase().slice(0, 40), produto: String(b.product?.id ?? ''), tipo: String(b.product?.type ?? ''),
      contrato: b.contract?.id ? String(b.contract.id) : null, venda: venda.id ? String(venda.id) : null, status_venda: String(venda.status ?? '').toLowerCase(), valor: venda.amount ?? null, parcelas: Math.trunc(Number(venda.installments)) || 1, forma: formaDe(venda.method ?? venda.payment_method),
      vence: b.contract?.current_period_end || null, pago_em: venda.created_at || null, email: limpa(b.client?.email) }
    const chave = [r.evento, r.contrato, r.produto, r.venda, r.status, r.status_venda, r.vence].join(':')
    if (await um('SELECT id FROM chua_greenn_eventos WHERE chave=$1', [chave])) return res.json({ ok: true, repetido: true })
    const resultado = await aplicarGreenn(r)
    // Plano desconhecido não é marcado como recebido: depois de arrumar GREENN_PLANOS, o reenvio funciona.
    const { email, ...semEmail } = r
    await q('INSERT INTO chua_greenn_eventos(chave, tipo, resumo, resultado, recebido_em) VALUES($1,$2,$3,$4,$5) ON CONFLICT (chave) DO NOTHING',
      [resultado === 'plano_nao_configurado' ? `${chave}:${agora()}` : chave, `${r.evento} ${r.status}`, JSON.stringify(semEmail), resultado, agora()])
    res.json({ ok: true, resultado })
  }
  /** "2026-12-18 10:00:00" sem fuso é horário de Brasília; só a data vale até o fim do dia. */
  function quando(v) {
    if (!v) return null
    let t = String(v).trim().replace(' ', 'T')
    if (/^\d{4}-\d{2}-\d{2}$/.test(t)) t += 'T23:59:59'
    if (!/(Z|[+-]\d{2}:?\d{2})$/.test(t)) t += '-03:00'
    const n = Date.parse(t); return isNaN(n) ? null : n
  }
  const DEVOLVIDO = new Set(['refunded', 'chargedback'])
  async function aplicarGreenn(r) {
    const t = agora(), contrato = r.evento === 'contractUpdated'
    if (!contrato && r.evento !== 'saleUpdated') return 'ignorado'
    const devolvido = DEVOLVIDO.has(r.status) ? r.status : DEVOLVIDO.has(r.status_venda) ? r.status_venda : null
    // Produto por assinatura: quem libera é o aviso do contrato. O da venda só interessa se devolver o dinheiro.
    if (!contrato && !devolvido && (r.status !== 'paid' || /subscription/i.test(r.tipo))) return 'ignorado'
    let conhecida = null
    if (contrato && r.contrato) conhecida = await um('SELECT * FROM chua_assinaturas WHERE codigo=$1', [`greenn:${r.contrato}`])
    if (!contrato && r.venda) {
      const pg = await um("SELECT assinatura FROM chua_pagamentos WHERE pedido=$1 AND origem='greenn' ORDER BY id LIMIT 1", [r.venda])
      conhecida = pg ? await um('SELECT * FROM chua_assinaturas WHERE codigo=$1', [pg.assinatura]) : null
    }
    const codigo = conhecida?.codigo ?? (contrato ? r.contrato && `greenn:${r.contrato}` : r.venda && `greenn:venda:${r.venda}`)
    const email = r.email || conhecida?.email
    if (!email || !codigo) return 'sem_email_ou_id'
    const mapa = planosGreenn[r.produto] ?? (conhecida ? { plano: conhecida.plano, vagas: conhecida.vagas } : null)
    if (!mapa || !PLANOS[mapa.plano]) return 'plano_nao_configurado'
    const valor = centavos(r.valor)
    // Vagas: as do produto, ou contadas pelo valor pago (R$ 39,90 + o pacote de jogadores).
    let vagas = 1, conferir = false
    if (PLANOS[mapa.plano].tipo === 'TEAM') {
      vagas = parseInt(mapa.vagas) || vagasPeloValor(mapa.plano, valor, r.parcelas) || conhecida?.vagas || 0
      if (!vagas) { vagas = 1; conferir = true }
    }
    const fim = quando(r.vence), pagoEm = Math.min(quando(r.pago_em) ?? t, t)
    const antes = Number(conhecida?.vence_em ?? fim ?? t)
    let status, vence
    if (devolvido) { status = devolvido === 'refunded' ? 'reembolsada' : 'chargeback'; vence = t - 4 * DIA } // corta na hora, sem carência
    else if (conhecida && ['reembolsada', 'chargeback'].includes(conhecida.status) && r.status !== 'paid') return 'ja_devolvida'
    else switch (r.status) {
      case 'paid': status = 'ativa'; vence = fim && fim > pagoEm + 2 * DIA ? fim : proximoVencimento(pagoEm, mapa.plano); break
      case 'trialing': status = 'teste'; vence = fim ?? t + 7 * DIA; break
      case 'pending_payment': case 'unpaid': status = 'atrasada'; vence = antes; break // a carência conta do vencimento
      case 'canceled': case 'cancelled': case 'ended': status = 'cancelada'; vence = conhecida ? antes : (fim ?? t - 4 * DIA); break // vale até o fim do período pago
      default: return 'ignorado'
    }
    if (status === 'atrasada' && !conhecida) return 'ainda_nao_paga' // primeira cobrança em aberto não libera nada
    // Assinatura já ligada a uma conta continua nela, mesmo que o e-mail da conta tenha mudado.
    const conta = (conhecida?.conta_id && await um('SELECT id FROM chua_contas WHERE id=$1', [conhecida.conta_id])) || await um(`SELECT id FROM chua_contas WHERE email=$1${correio ? ' AND email_confirmado_em IS NOT NULL' : ''}`, [email])
    const planoAntes = conta ? await planoAgora(conta.id) : null
    await q(`INSERT INTO chua_assinaturas(codigo, email, conta_id, plano, vagas, status, vence_em, produto)
             VALUES($1,$2,$3,$4,$5,$6,$7,$8)
             ON CONFLICT (codigo) DO UPDATE SET email=EXCLUDED.email, conta_id=EXCLUDED.conta_id, plano=EXCLUDED.plano, vagas=EXCLUDED.vagas, status=EXCLUDED.status, vence_em=EXCLUDED.vence_em, produto=EXCLUDED.produto, atualizada_em=now()`,
      [codigo, email, conta?.id ?? null, mapa.plano, vagas, status, vence, r.produto])
    if (status === 'ativa' || devolvido) {
      await registrarPagamento({ chave: `greenn:${r.venda ?? `${codigo}:${r.vence ?? ''}`}:${devolvido ?? 'paid'}`, conta_id: conta?.id, email, assinatura: codigo, pedido: r.venda, evento: r.evento, forma: r.forma, plano: mapa.plano, vagas,
        valor: valor == null ? null : devolvido ? -Math.abs(valor) : valor, status: devolvido === 'refunded' ? 'reembolsado' : devolvido ? 'chargeback' : conhecida ? 'renovado' : 'pago', em: devolvido ? t : pagoEm })
      // Aviso antigo que a Greenn reenvia não vira carta nova.
      if (!devolvido && pagoEm > t - 3 * DIA) {
        const dono = conta && await um('SELECT email, nome FROM chua_contas WHERE id=$1', [conta.id])
        mandarInsistindo(`compra:${r.venda ?? `${codigo}:${r.vence ?? ''}`}`, dono?.email ?? email, CARTAS.compra({ nome: dono?.nome, plano: PLANOS[mapa.plano].nome, vagas, valor, forma: r.forma, vence, renovou: !!conhecida && conhecida.status !== 'teste', semConta: !conta })).catch(e => console.error('carta da compra:', e.message))
      }
    }
    if (conta) {
      // Assinar e trocar é o cliente que faz; renovação, atraso, cancelamento e devolução chegam da Greenn sem dizer quem pediu.
      const novo = status === 'ativa' || status === 'teste', comprou = novo && (!conhecida || conhecida.plano !== mapa.plano || conhecida.vagas !== vagas)
      const oQue = { atrasada: 'cobrança em aberto', cancelada: 'assinatura cancelada', reembolsada: 'pagamento devolvido', chargeback: 'pagamento contestado' }[status]
      await anotarPlano(conta.id, comprou ? 'cliente' : 'greenn', planoAntes, oQue ?? (a => !comprou ? 'renovou' : status === 'teste' ? 'começou um teste' : a.tipo === 'FREE' ? 'assinou' : 'trocou o plano'), !!oQue && conhecida?.status !== status)
      await ajustarTime(conta.id)
      // Atleta que deixou de pagar volta a ocupar vaga no time: ajusta os times dele também.
      for (const x of await q("SELECT t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='aceito'", [conta.id])) await ajustarTime(x.admin_id, conta.id)
    }
    return conferir ? `${status}: confira as vagas` : status
  }

  /** Quantos e-mails de MASTER_EMAILS ainda não têm conta. */
  app.mastersSemConta = async () => { let n = 0; for (const e of masters) if (!(await um('SELECT id FROM chua_contas WHERE email=$1', [e]))) n++; return n }
  /** MASTER_SENHA: define (ou recupera) a senha da conta do primeiro e-mail master. */
  app.prepararMaster = async senha => {
    const email = [...masters][0]; if (!email || !senha) return
    await senhaOk(senha, false)
    const c = await um('SELECT id, senha FROM chua_contas WHERE email=$1', [email])
    if (!c) await criarConta({ email, senha, nome: 'Master' }, false, true)
    else if (!(await confere(senha, c.senha))) {
      await q('UPDATE chua_contas SET senha=$2 WHERE id=$1', [c.id, await hashSenha(senha)]); await q('DELETE FROM chua_master_sessoes WHERE conta_id=$1', [c.id])
    }
  }

  app.use((err, _req, res, _next) => {
    if (err instanceof Erro) return res.status(err.status).json({ erro: err.codigo, mensagem: err.message, ...err.mais })
    if (err?.type === 'entity.parse.failed') return res.status(400).json({ erro: 'json_invalido', mensagem: 'Pedido com JSON inválido' })
    if (err?.type === 'entity.too.large') return res.status(413).json({ erro: 'grande_demais', mensagem: 'Pedido grande demais' })
    if (err instanceof URIError || err?.status === 400) return res.status(400).json({ erro: 'pedido_invalido', mensagem: 'Pedido inválido' })
    console.error(err?.stack ?? err)
    if (bancoOcupado(err)) return res.set('Retry-After', '5').status(503).json({ erro: 'ocupado', mensagem: 'Muita gente usando agora. Tente de novo em alguns segundos.' })
    res.status(500).json({ erro: 'interno', mensagem: 'Erro no servidor' })
  })
  return app
}
