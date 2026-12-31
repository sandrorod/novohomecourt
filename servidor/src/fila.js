import crypto from 'node:crypto'
import { DIA } from './regras.js'
import { cartaDaMensagem } from './correio.js'

/** Por onde a mensagem vai: só no app, nos dois ou só por e-mail. */
export const CANAIS = ['app', 'ambos', 'email']
const PADRAO = { limite: 300, periodo: 'dia' }, JANELA = { dia: DIA, mes: 30 * DIA }, POR_VEZ = 60
/** Parte do plano que as mensagens nunca usam: códigos, senha e compras saem mesmo no dia de uma mensagem para todo mundo. */
export const reservaDe = limite => Math.min(30, Math.ceil(limite * .1))

/**
 * Fila dos e-mails das mensagens. Só sai o que cabe no plano do provedor; o resto espera o plano renovar.
 * O uso é contado em janela corrida (24 horas ou 30 dias): assim o limite vale em qualquer fuso em que o provedor vire o dia.
 * [saldo]: async () => créditos que restam no provedor, ou null. Com ele vale o número do provedor. [falhou]: avisa o painel.
 */
export function criarFila({ q, um, agora, correio, saldo, falhou, endereco }) {
  const usou = () => q('INSERT INTO chua_emails_uso(em) VALUES($1)', [agora()]).catch(e => console.error('uso do e-mail:', e.message))
  const usadosDesde = async t => (await um('SELECT COUNT(*)::int AS n FROM chua_emails_uso WHERE em>$1', [t])).n
  const naFila = async () => (await um("SELECT COUNT(*)::int AS n FROM chua_emails_fila WHERE situacao IN ('espera','enviando')")).n
  async function plano() { try { const v = JSON.parse((await um("SELECT valor FROM chua_ajustes WHERE chave='emails'"))?.valor ?? '{}'); return { ...PADRAO, ...v } } catch { return PADRAO } }
  async function mudarPlano(v) { if (!(await q("UPDATE chua_ajustes SET valor=$1 WHERE chave='emails' RETURNING chave", [JSON.stringify(v)])).length) await q("INSERT INTO chua_ajustes(chave, valor) VALUES('emails',$1)", [JSON.stringify(v)]); pausa = 0 }
  let lido = null
  /** O saldo do provedor, relido a cada 10 minutos. Se ele não responder, vale a nossa conta. */
  async function doProvedor() {
    if (!saldo) return null
    if (!lido || agora() - lido.em >= 10 * 60_000) { const em = agora(); let n = null; try { n = await saldo() } catch (e) { console.error('saldo do e-mail:', e.message) } lido = { em, n: Number.isFinite(n) ? n : null } }
    return lido.n == null ? null : Math.max(0, lido.n - await usadosDesde(lido.em - 1))
  }
  /** Quanto do plano já foi, quanto as mensagens ainda podem usar e quando abre a próxima vaga. */
  async function capacidade() {
    const { limite, periodo } = await plano(), t = agora(), janela = JANELA[periodo], usados = await usadosDesde(t - janela), reserva = reservaDe(limite), resta = await doProvedor()
    const livres = Math.max(0, (resta ?? limite - usados) - reserva); let proximo = null
    // A vaga abre quando o envio mais antigo que ainda ocupa lugar sai da janela.
    if (!livres && resta == null) { const x = (await q(`SELECT em FROM chua_emails_uso WHERE em>$1 ORDER BY em LIMIT 1 OFFSET ${Math.max(0, usados - (limite - reserva))}`, [t - janela]))[0]; if (x) proximo = Number(x.em) + janela }
    return { limite, periodo, usados, reserva, livres, proximo, provedor: resta }
  }
  const resumo = async () => ({ ligado: !!correio, ...await capacidade(), fila: await naFila() })

  /** Põe na fila um e-mail por conta. Quem já espera a mesma mensagem não recebe duas, e quem pediu para parar fica de fora. */
  async function porNaFila(mensagem, contas) {
    const r = { agora: 0, depois: 0, recusou: 0, proximo: null }; if (!correio || !contas.length) return r
    const antes = await naFila(), fora = new Set((await q('SELECT id FROM chua_contas WHERE sem_emails=true')).map(c => c.id)), ja = new Set((await q("SELECT conta_id FROM chua_emails_fila WHERE mensagem_id=$1 AND situacao='espera'", [mensagem])).map(x => x.conta_id)); let n = 0
    for (const c of contas) { if (ja.has(c)) continue
      if (fora.has(c)) await q("DELETE FROM chua_emails_fila WHERE mensagem_id=$1 AND conta_id=$2 AND situacao='recusou'", [mensagem, c]) // reenvio: a mesma pessoa conta uma vez
      await q('INSERT INTO chua_emails_fila(mensagem_id, conta_id, situacao, criado_em, tentar_em) VALUES($1,$2,$3,$4,$4)', [mensagem, c, fora.has(c) ? 'recusou' : 'espera', agora()]); fora.has(c) ? r.recusou++ : n++ }
    const c = await capacidade(); r.agora = Math.min(n, Math.max(0, c.livres - antes)); r.depois = n - r.agora; r.proximo = c.proximo; return r
  }
  /** O endereço para parar de receber, só daquela conta. */
  async function linkDeSair(conta) {
    let k = conta.chave_email; if (!k) { k = crypto.randomBytes(24).toString('base64url'); k = (await um('UPDATE chua_contas SET chave_email=COALESCE(chave_email,$2) WHERE id=$1 RETURNING chave_email', [conta.id, k])).chave_email }
    return `${endereco}/emails/${k}`
  }
  let passando = false, pausa = 0
  /** Manda o que cabe agora. Os e-mails de uma regra pausada esperam ela ser ligada de novo. Chamada a cada minuto e logo depois de uma mensagem nova. */
  async function passar() {
    if (!correio || passando || agora() < pausa) return 0
    passando = true; let n = 0; const prontas = new Map()
    try {
      await q("UPDATE chua_emails_fila SET situacao='espera' WHERE situacao='enviando' AND tentar_em<$1", [agora() - 15 * 60_000]) // o servidor caiu no meio do envio
      while (n < POR_VEZ) {
        const x = await um("SELECT * FROM chua_emails_fila WHERE situacao='espera' AND tentar_em<=$1 AND mensagem_id NOT IN (SELECT mensagem_id FROM chua_regras WHERE ativa=false) ORDER BY id LIMIT 1", [agora()]); if (!x || !(await capacidade()).livres) break
        // Marca antes de mandar: com dois servidores no ar, só um deles manda.
        if (!(await q("UPDATE chua_emails_fila SET situacao='enviando', tentar_em=$2 WHERE id=$1 AND situacao='espera' RETURNING id", [x.id, agora()])).length) continue
        const fica = (situacao, em = null) => q('UPDATE chua_emails_fila SET situacao=$2, enviado_em=$3 WHERE id=$1', [x.id, situacao, em])
        const c = await um('SELECT id, email, sem_emails, chave_email FROM chua_contas WHERE id=$1', [x.conta_id])
        if (!prontas.has(x.mensagem_id)) { const m = await um('SELECT id, titulo, texto, link, canal FROM chua_mensagens WHERE id=$1', [x.mensagem_id]); prontas.clear(); prontas.set(x.mensagem_id, m && { ...m, midias: await q('SELECT tipo, nome, dados FROM chua_midias WHERE mensagem_id=$1 ORDER BY id', [m.id]) }) }
        const m = prontas.get(x.mensagem_id); if (!c || !m) { await q('DELETE FROM chua_emails_fila WHERE id=$1', [x.id]); continue }
        if (c.sem_emails) { await fica('recusou'); continue }
        try { await correio.enviar({ para: c.email, ...cartaDaMensagem(m, await linkDeSair(c)) }); await fica('enviado', agora()); n++ }
        catch (e) {
          falhou(e); const pessoa = /^(destinatário|endereço)/.test(e.message), conta = pessoa || /^envio/.test(e.message), vezes = x.tentativas + (conta ? 1 : 0)
          // Endereço que não existe: 3 tentativas. Recusa no envio pode ser o limite do provedor: 8, em 2 dias. Correio fora do ar não gasta tentativa.
          await q('UPDATE chua_emails_fila SET situacao=$2, tentativas=$3, tentar_em=$4 WHERE id=$1', [x.id, vezes >= (pessoa ? 3 : 8) ? 'falhou' : 'espera', vezes, agora() + (conta ? 6 * 3600_000 : 0)])
          if (!pessoa) { pausa = agora() + 10 * 60_000; break }
        }
      }
    } finally { passando = false }
    return n
  }
  const contagem = async desde => { const r = new Map(); for (const x of await q('SELECT mensagem_id, situacao, COUNT(*)::int AS n FROM chua_emails_fila WHERE mensagem_id>=$1 GROUP BY mensagem_id, situacao', [desde])) { const m = r.get(x.mensagem_id) ?? { enviados: 0, espera: 0, falhas: 0, recusou: 0 }; m[{ enviado: 'enviados', falhou: 'falhas', recusou: 'recusou' }[x.situacao] ?? 'espera'] += x.n; r.set(x.mensagem_id, m) } return r }
  /** Como está o e-mail de cada conta que recebeu a mensagem: o mais novo de cada uma. */
  const porConta = async mensagem => new Map((await q('SELECT conta_id, situacao, enviado_em FROM chua_emails_fila WHERE mensagem_id=$1 ORDER BY id', [mensagem])).map(x => [x.conta_id, { situacao: x.situacao === 'enviando' ? 'espera' : x.situacao, em: x.enviado_em == null ? null : Number(x.enviado_em) }]))
  /** Contas que ainda esperam o e-mail desta mensagem. */
  const esperam = async mensagem => (await q("SELECT conta_id FROM chua_emails_fila WHERE mensagem_id=$1 AND situacao='espera'", [mensagem])).map(x => x.conta_id)
  const cancelar = (mensagem, tudo = false) => q(`DELETE FROM chua_emails_fila WHERE mensagem_id=$1${tudo ? '' : " AND situacao='espera'"}`, [mensagem])
  const limpar = async () => { const t = agora(); await q('DELETE FROM chua_emails_uso WHERE em<$1', [t - 31 * DIA]); await q("DELETE FROM chua_emails_fila WHERE criado_em<$1 AND situacao<>'espera'", [t - 183 * DIA]) }
  return { usou, resumo, mudarPlano, porNaFila, passar, contagem, porConta, esperam, cancelar, limpar }
}

/** A página do link "parar de receber". O leitor de e-mail abre os links sozinho para conferir: por isso só o toque no botão muda alguma coisa. */
export const paginaSair = (parou, feito = false) => `<!doctype html><html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>E-mails do LABS Mais Basquete</title><style>body{margin:0;background:#eceef1;color:#14161a;font:16px/1.5 system-ui,Arial,sans-serif;display:grid;place-items:center;min-height:100vh}main{background:#fff;border-radius:16px;padding:32px;max-width:400px;margin:16px}h1{font-size:24px;line-height:1.25;margin:0 0 12px}p{margin:0 0 24px;color:#4b515b}button{font:600 16px system-ui,Arial,sans-serif;min-height:48px;padding:0 24px;border:0;border-radius:10px;background:#ff6a16;color:#14161a;cursor:pointer}</style></head><body><main>
<h1>${parou ? feito ? 'Pronto, você não recebe mais' : 'Você não recebe mensagens por e-mail' : feito ? 'Pronto, os e-mails voltaram' : 'Parar de receber mensagens por e-mail?'}</h1><p>${parou ? 'As mensagens continuam no sininho do app. Códigos, compras e avisos da conta ainda chegam por e-mail.' : 'Você continua vendo as mensagens no sininho do app. Códigos, compras e avisos da conta ainda chegam por e-mail.'}</p>
<form method="post"><input type="hidden" name="receber" value="${parou ? 1 : 0}"><button>${parou ? 'Voltar a receber' : 'Parar de receber'}</button></form></main></body></html>`

/** Lê no Brevo quantos e-mails o plano ainda deixa mandar. [chave]: a chave de API, que é outra, diferente da senha do SMTP. */
export const saldoDoBrevo = chave => !chave ? null : async () => {
  const r = await fetch('https://api.brevo.com/v3/account', { headers: { 'api-key': chave, accept: 'application/json' }, signal: AbortSignal.timeout(10_000) }); if (!r.ok) throw new Error(`o Brevo respondeu ${r.status}`)
  const l = ((await r.json()).plan ?? []).filter(p => p.creditsType === 'sendLimit' && Number.isFinite(Number(p.credits))); return l.length ? l.reduce((n, p) => n + Number(p.credits), 0) : null
}
