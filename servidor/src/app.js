import express from 'express'
import crypto from 'node:crypto'
import { promisify } from 'node:util'
import { DIA, PLANOS, vigente, resumo, excedentes, vagasLivres, proximoVencimento } from './regras.js'

const scrypt = promisify(crypto.scrypt)
const sha = s => crypto.createHash('sha256').update(s).digest('hex')
const limpa = e => String(e ?? '').trim().toLowerCase()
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

class Erro extends Error { constructor(status, codigo, msg) { super(msg ?? codigo); this.status = status; this.codigo = codigo } }

/**
 * Servidor do Chuá.
 * db: objeto com query(sql, params) -> { rows } (pg.Pool ou pg-mem).
 * opcoes: { kiwifyToken, kiwifyPlanos: { [id do plano ou produto]: { plano, vagas } }, agora: () => ms }
 */
export function criarApp(db, opcoes = {}) {
  const agora = opcoes.agora ?? (() => Date.now())
  const planosKiwify = opcoes.kiwifyPlanos ?? {}
  const q = async (sql, p = []) => (await db.query(sql, p)).rows
  const um = async (sql, p) => (await q(sql, p))[0]
  const app = express()

  // A Kiwify assina o corpo cru: ler antes de interpretar o JSON.
  app.post('/kiwify', express.raw({ type: '*/*', limit: '1mb' }), (req, res, next) => kiwify(req, res).catch(next))
  app.use(express.json({ limit: '5mb' }))

  const rota = f => (req, res, next) => f(req, res).catch(next)
  app.get('/', (_req, res) => res.json({ ok: true, servico: 'chua' }))

  // ---------- contas
  async function novoLogin(contaId, aparelho) {
    // Um celular por vez: entrar em outro derruba o anterior.
    await q('UPDATE chua_logins SET ativo=false WHERE conta_id=$1 AND ativo=true', [contaId])
    const token = crypto.randomBytes(32).toString('hex')
    await q('INSERT INTO chua_logins(token, conta_id, aparelho) VALUES($1,$2,$3)', [sha(token), contaId, String(aparelho ?? '').slice(0, 80)])
    return token
  }
  async function criarConta({ email, senha, nome, altura }) {
    email = limpa(email)
    if (!emailOk(email)) throw new Erro(400, 'email_invalido', 'E-mail inválido')
    if (String(senha ?? '').length < 6) throw new Erro(400, 'senha_curta', 'A senha precisa ter pelo menos 6 caracteres')
    if (await um('SELECT id FROM chua_contas WHERE email=$1', [email])) throw new Erro(409, 'email_em_uso', 'Já existe uma conta com esse e-mail')
    const c = await um('INSERT INTO chua_contas(email, senha, nome, altura) VALUES($1,$2,$3,$4) RETURNING id', [email, await hashSenha(senha), String(nome ?? '').slice(0, 40), alturaOk(altura)])
    await q('UPDATE chua_assinaturas SET conta_id=$1 WHERE email=$2', [c.id, email]) // comprou antes de criar a conta
    return c.id
  }
  const alturaOk = a => Math.min(250, Math.max(80, parseInt(a) || 170))

  app.post('/contas', rota(async (req, res) => {
    const id = await criarConta(req.body ?? {})
    res.status(201).json({ token: await novoLogin(id, req.body.aparelho), conta: await eu(id) })
  }))
  app.post('/entrar', rota(async (req, res) => {
    const c = await um('SELECT id, senha FROM chua_contas WHERE email=$1', [limpa(req.body?.email)])
    if (!c || !(await confere(String(req.body?.senha ?? ''), c.senha))) throw new Erro(401, 'senha_errada', 'E-mail ou senha errados')
    res.json({ token: await novoLogin(c.id, req.body.aparelho), conta: await eu(c.id) })
  }))

  // Autenticação de tudo que vem abaixo.
  app.use((req, _res, next) => (async () => {
    const t = (req.get('authorization') ?? '').replace(/^Bearer /, '')
    const l = t && await um('SELECT conta_id, ativo FROM chua_logins WHERE token=$1', [sha(t)])
    if (!l) throw new Erro(401, 'sem_login', 'Entre na sua conta')
    if (!l.ativo) throw new Erro(401, 'outro_celular', 'Sua conta foi aberta em outro celular')
    req.conta = l.conta_id
  })().then(() => next(), next))

  app.post('/sair', rota(async (req, res) => {
    await q('UPDATE chua_logins SET ativo=false WHERE token=$1', [sha((req.get('authorization') ?? '').replace(/^Bearer /, ''))])
    res.json({ ok: true })
  }))
  app.get('/eu', rota(async (req, res) => res.json(await eu(req.conta))))
  app.patch('/eu', rota(async (req, res) => {
    const b = req.body ?? {}
    await q('UPDATE chua_contas SET nome=COALESCE($2,nome), altura=COALESCE($3,altura), visual=COALESCE($4,visual) WHERE id=$1',
      [req.conta, b.nome == null ? null : String(b.nome).slice(0, 40), b.altura == null ? null : alturaOk(b.altura), b.visual ?? null])
    res.json(await eu(req.conta))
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

  async function eu(id) {
    const c = await um('SELECT id, email, nome, altura, visual FROM chua_contas WHERE id=$1', [id])
    const plano = await planoDaConta(id)
    let time = null
    if (plano.tipo === 'TEAM') {
      await ajustarTime(id)
      const t = await timeDe(id) ?? await um('INSERT INTO chua_times(admin_id) VALUES($1) RETURNING *', [id])
      const ms = await membrosDoTime(t.id)
      time = { id: t.id, nome: t.nome, vagas: plano.vagas, livres: vagasLivres(ms, plano.vagas), membros: await Promise.all(ms.map(membroPublico)) }
    }
    const convites = await q("SELECT m.id, t.nome AS time FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='pendente'", [id])
    const times = await q("SELECT t.id, t.nome, m.ativo FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='aceito'", [id])
    return { conta: c, plano, time, convites, times }
  }
  async function membroPublico(m) {
    const email = m.conta_id ? (await um('SELECT email FROM chua_contas WHERE id=$1', [m.conta_id]))?.email : null
    return { id: m.id, nome: m.nome, altura: m.altura, visual: m.visual, ativo: m.ativo, convite: m.convite, email, paga_proprio: m.paga }
  }

  // ---------- time (só o admin com plano de time)
  async function admin(req) {
    const vagas = await vagasDoAdmin(req.conta)
    if (!vagas) throw new Erro(403, 'sem_plano_time', 'Assine um plano de time para gerenciar atletas')
    const t = await timeDe(req.conta) ?? await um('INSERT INTO chua_times(admin_id) VALUES($1) RETURNING *', [req.conta])
    return { t, vagas }
  }
  async function temVaga(t, vagas, pagaProprio = false) {
    if (pagaProprio) return true
    return vagasLivres(await membrosDoTime(t.id), vagas) > 0
  }

  app.patch('/time', rota(async (req, res) => {
    const { t } = await admin(req)
    await q('UPDATE chua_times SET nome=$2 WHERE id=$1', [t.id, String(req.body?.nome ?? 'Meu time').slice(0, 40)])
    res.json(await eu(req.conta))
  }))
  // Novo atleta. Com e-mail e senha, ganha uma conta para treinar no próprio celular.
  app.post('/time/membros', rota(async (req, res) => {
    const { t, vagas } = await admin(req); const b = req.body ?? {}
    if (b.email && await um('SELECT id FROM chua_contas WHERE email=$1', [limpa(b.email)])) throw new Erro(409, 'ja_tem_conta', 'Esse e-mail já tem conta. Envie um convite.')
    if (!(await temVaga(t, vagas))) throw new Erro(409, 'sem_vaga', 'Todas as vagas do plano estão ocupadas. Desative um atleta primeiro.')
    let contaId = null
    if (b.email) {
      contaId = await criarConta({ email: b.email, senha: b.senha, nome: b.nome, altura: b.altura })
    }
    const nome = String(b.nome ?? '').trim().slice(0, 40); if (!nome) throw new Erro(400, 'sem_nome', 'Dê um nome ao atleta')
    const m = await um("INSERT INTO chua_membros(time_id, conta_id, nome, altura, visual, convite, criado_em) VALUES($1,$2,$3,$4,$5,'aceito',$6) RETURNING id", [t.id, contaId, nome, alturaOk(b.altura), b.visual ?? null, agora()])
    res.status(201).json({ id: m.id, ...(await eu(req.conta)) })
  }))
  // Atleta que já tem conta: chega um pedido para ele aceitar.
  app.post('/time/convites', rota(async (req, res) => {
    const { t, vagas } = await admin(req)
    const c = await um('SELECT id, nome, altura, visual FROM chua_contas WHERE email=$1', [limpa(req.body?.email)])
    if (!c) throw new Erro(404, 'sem_conta', 'Não achamos conta com esse e-mail. Crie o atleta com e-mail e senha.')
    if (c.id === req.conta) throw new Erro(400, 'voce_mesmo', 'Esse é o seu e-mail')
    if (await um("SELECT id FROM chua_membros WHERE time_id=$1 AND conta_id=$2 AND convite<>'recusado'", [t.id, c.id])) throw new Erro(409, 'ja_convidado', 'Esse atleta já está no time ou já foi convidado')
    if (!(await temVaga(t, vagas, (await planoProprio(c.id)) !== null))) throw new Erro(409, 'sem_vaga', 'Todas as vagas do plano estão ocupadas. Desative um atleta primeiro.')
    await q("INSERT INTO chua_membros(time_id, conta_id, nome, altura, visual, convite, criado_em) VALUES($1,$2,$3,$4,$5,'pendente',$6)", [t.id, c.id, c.nome || limpa(req.body.email), c.altura, c.visual, agora()])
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
      [m.id, b.nome == null ? null : String(b.nome).slice(0, 40), b.altura == null ? null : alturaOk(b.altura), b.visual ?? null, typeof b.ativo === 'boolean' ? b.ativo : null])
    res.json(await eu(req.conta))
  }))
  app.delete('/time/membros/:id', rota(async (req, res) => {
    const { t } = await admin(req)
    await q('DELETE FROM chua_membros WHERE id=$1 AND time_id=$2', [req.params.id, t.id]) // a conta do atleta e os treinos dele continuam
    res.json(await eu(req.conta))
  }))
  app.post('/convites/:id/:resposta', rota(async (req, res) => {
    const m = await um("SELECT * FROM chua_membros WHERE id=$1 AND conta_id=$2 AND convite='pendente'", [req.params.id, req.conta])
    if (!m) throw new Erro(404, 'sem_convite', 'Convite não encontrado')
    if (req.params.resposta === 'aceitar') {
      const t = await um('SELECT * FROM chua_times WHERE id=$1', [m.time_id]); const vagas = await vagasDoAdmin(t.admin_id)
      const paga = (await planoProprio(req.conta)) !== null
      await q("UPDATE chua_membros SET convite='aceito', ativo=$2 WHERE id=$1", [m.id, vagas > 0 && await temVaga(t, vagas, paga)])
    } else await q("UPDATE chua_membros SET convite='recusado' WHERE id=$1", [m.id])
    res.json(await eu(req.conta))
  }))

  // ---------- treinos: o celular manda assim que tem internet; reenviar não duplica
  async function podeLancar(req, membroId) {
    if (membroId == null) {
      // Atleta inativo no time não lança treino pelo time; na própria conta grátis continua.
      return { conta: req.conta, membro: null }
    }
    const m = await um('SELECT m.*, t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.id=$1', [membroId])
    if (!m || m.admin_id !== req.conta) throw new Erro(403, 'nao_e_seu_atleta', 'Atleta de outro time')
    if (!m.ativo) throw new Erro(409, 'atleta_inativo', 'Atleta inativo: ative-o para lançar treinos')
    return { conta: m.conta_id, membro: m.id }
  }
  app.post('/treinos', rota(async (req, res) => {
    const lista = Array.isArray(req.body) ? req.body : [req.body]
    const salvos = [], recusados = []
    for (const x of lista.slice(0, 200)) {
      if (!x?.id || !x.exercicio || !x.inicio) { recusados.push({ id: x?.id, erro: 'incompleto' }); continue }
      try {
        const dono = await podeLancar(req, x.membro_id ?? null)
        let membro = dono.membro
        if (membro == null) membro = (await um("SELECT id FROM chua_membros WHERE conta_id=$1 AND convite='aceito' AND ativo=true ORDER BY id LIMIT 1", [req.conta]))?.id ?? null
        await q(`INSERT INTO chua_treinos(id, conta_id, membro_id, exercicio, inicio, segundos, pontos, cestas, total, detalhe, arremessos, enviado_por, recebido_em)
                 VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13)
                 ON CONFLICT (id) DO UPDATE SET segundos=EXCLUDED.segundos, pontos=EXCLUDED.pontos, cestas=EXCLUDED.cestas, total=EXCLUDED.total, detalhe=EXCLUDED.detalhe, arremessos=EXCLUDED.arremessos`,
          [String(x.id).slice(0, 64), dono.conta, membro, String(x.exercicio).slice(0, 40), Number(x.inicio), x.segundos | 0, x.pontos ?? null, x.cestas | 0, x.total | 0,
            String(x.detalhe ?? '').slice(0, 2000), JSON.stringify(x.arremessos ?? []).slice(0, 200_000), req.conta, agora()])
        salvos.push(x.id)
      } catch (e) { recusados.push({ id: x.id, erro: e.codigo ?? 'erro' }) }
    }
    res.json({ salvos, recusados })
  }))
  const treinoPublico = r => ({ ...r, inicio: Number(r.inicio), recebido_em: Number(r.recebido_em), arremessos: JSON.parse(r.arremessos || '[]') })
  // Histórico da própria conta: ao entrar num celular novo, vem tudo.
  app.get('/treinos', rota(async (req, res) => {
    const desde = Number(req.query.desde ?? 0)
    res.json((await q('SELECT * FROM chua_treinos WHERE conta_id=$1 AND recebido_em>$2 ORDER BY recebido_em', [req.conta, desde])).map(treinoPublico))
  }))
  // O admin vê os treinos dos atletas assim que chegam.
  app.get('/time/treinos', rota(async (req, res) => {
    const { t } = await admin(req); const desde = Number(req.query.desde ?? 0)
    const rows = await q(`SELECT tr.*, m.id AS do_membro FROM chua_treinos tr JOIN chua_membros m ON (m.id=tr.membro_id OR (m.conta_id IS NOT NULL AND m.conta_id=tr.conta_id))
                          WHERE m.time_id=$1 AND tr.recebido_em>$2 ORDER BY tr.recebido_em`, [t.id, desde])
    const vistos = new Set()
    res.json(rows.filter(r => !vistos.has(r.id) && vistos.add(r.id)).map(r => ({ ...treinoPublico(r), membro_id: r.do_membro })))
  }))

  // ---------- Kiwify
  function planoDoPedido(b) {
    const chaves = [b?.Subscription?.plan?.id, b?.Product?.product_id, b?.Product?.id, b?.product_id, b?.Product?.product_name, b?.Subscription?.plan?.name].filter(Boolean).map(String)
    for (const k of chaves) if (planosKiwify[k]) return planosKiwify[k]
    return null
  }
  async function kiwify(req, res) {
    const cru = Buffer.isBuffer(req.body) ? req.body : Buffer.from('')
    const assinatura = String(req.query.signature ?? '')
    const esperado = crypto.createHmac('sha1', opcoes.kiwifyToken ?? '').update(cru).digest('hex')
    if (!opcoes.kiwifyToken || assinatura.length !== esperado.length || !crypto.timingSafeEqual(Buffer.from(assinatura), Buffer.from(esperado)))
      return res.status(401).json({ erro: 'assinatura_invalida' })
    let b; try { b = JSON.parse(cru.toString('utf8')) } catch { return res.status(400).json({ erro: 'json_invalido' }) }
    const tipo = b.webhook_event_type ?? 'desconhecido'
    const chave = `${b.order_id ?? ''}:${b.subscription_id ?? b?.Subscription?.id ?? ''}:${tipo}:${b?.Subscription?.next_payment ?? ''}`
    if (await um('SELECT id FROM chua_kiwify_eventos WHERE chave=$1', [chave])) return res.json({ ok: true, repetido: true })
    const resultado = await aplicarKiwify(b, tipo)
    await q('INSERT INTO chua_kiwify_eventos(chave, tipo, corpo, resultado) VALUES($1,$2,$3,$4)', [chave, tipo, cru.toString('utf8').slice(0, 100_000), resultado])
    res.json({ ok: true, resultado })
  }
  async function aplicarKiwify(b, tipo) {
    const email = limpa(b?.Customer?.email ?? b?.Customer?.Email ?? b?.customer?.email)
    const idAss = String(b.subscription_id ?? b?.Subscription?.id ?? b.order_id ?? '')
    if (!email || !idAss) return 'sem_email_ou_id'
    const conhecido = await um('SELECT * FROM chua_assinaturas WHERE kiwify_assinatura=$1', [idAss])
    const mapa = planoDoPedido(b) ?? (conhecido ? { plano: conhecido.plano, vagas: conhecido.vagas } : null)
    if (!mapa || !PLANOS[mapa.plano]) return 'plano_nao_configurado'
    const t = agora()
    const prox = b?.Subscription?.next_payment ? Date.parse(b.Subscription.next_payment) : null
    const aprovado = b.approved_date ? Date.parse(String(b.approved_date).replace(' ', 'T')) : t
    let status, vence
    switch (tipo) {
      case 'order_approved': case 'subscription_renewed':
        status = 'ativa'; vence = prox ?? proximoVencimento(isNaN(aprovado) ? t : aprovado, b?.Subscription?.plan?.frequency ?? (mapa.plano.endsWith('anual') ? 'annually' : 'monthly')); break
      case 'subscription_late': status = 'atrasada'; vence = Number(conhecido?.vence_em ?? t); break // a carência conta do vencimento
      case 'subscription_canceled': status = 'cancelada'; vence = prox ?? Number(conhecido?.vence_em ?? t); break // vale até o fim do período pago
      case 'order_refunded': case 'chargeback': status = tipo === 'chargeback' ? 'chargeback' : 'reembolsada'; vence = t - 4 * DIA; break // corta na hora, sem carência
      default: return 'ignorado'
    }
    const conta = await um('SELECT id FROM chua_contas WHERE email=$1', [email])
    await q(`INSERT INTO chua_assinaturas(kiwify_assinatura, email, conta_id, plano, vagas, status, vence_em, kiwify_plano)
             VALUES($1,$2,$3,$4,$5,$6,$7,$8)
             ON CONFLICT (kiwify_assinatura) DO UPDATE SET email=EXCLUDED.email, conta_id=EXCLUDED.conta_id, plano=EXCLUDED.plano, vagas=EXCLUDED.vagas, status=EXCLUDED.status, vence_em=EXCLUDED.vence_em, kiwify_plano=EXCLUDED.kiwify_plano, atualizada_em=now()`,
      [idAss, email, conta?.id ?? null, mapa.plano, Math.max(1, mapa.vagas | 0 || 1), status, vence, String(b?.Subscription?.plan?.id ?? '')])
    if (conta) {
      await ajustarTime(conta.id)
      // Atleta que deixou de pagar volta a ocupar vaga no time: ajusta os times dele também.
      for (const r of await q("SELECT t.admin_id FROM chua_membros m JOIN chua_times t ON t.id=m.time_id WHERE m.conta_id=$1 AND m.convite='aceito'", [conta.id])) await ajustarTime(r.admin_id, conta.id)
    }
    return status
  }

  app.use((err, _req, res, _next) => {
    if (err instanceof Erro) return res.status(err.status).json({ erro: err.codigo, mensagem: err.message })
    console.error(err)
    res.status(500).json({ erro: 'interno', mensagem: 'Erro no servidor' })
  })
  return app
}
