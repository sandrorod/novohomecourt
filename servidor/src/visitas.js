import express from 'express'
import { rede, visitanteDe } from './seguranca.js'
import { DIA, diaDe } from './regras.js'

/** Partes da página de vendas, na ordem em que aparecem. O id é o da seção na LP. */
export const PARTES = { topo: 'Capa', passos: 'Passo a passo', app: 'Telas do app', treino: 'Meia hora de quadra', como: 'Como conta', mapa: 'Mapa', treinos: 'Treinos', desafio: 'Desafios', gravar: 'Gravação', story: 'Stories', planos: 'Planos', duvidas: 'Dúvidas', baixar: 'Baixar' }
const SOME = 50_000 // a página avisa a cada 20 s; sem aviso por 50 s, a pessoa saiu
const TETO = 5000, MIN = 60_000
// Mapa de calor: tudo somado em blocos de 10 minutos, por 8 dias. tempo = segundos em cada décimo da parte; toque = lugar; alvo = nome do botão.
const BLOCO = 10 * MIN, CABE = 4000
const PERIODOS = { hora: 60 * MIN, dia: DIA, semana: 7 * DIA }
const FORA = { menu: 'Menu do topo', fixa: 'Botão fixo', rodape: 'Rodapé' }
const inteiro = (v, max) => Number.isInteger(v) && v >= 0 && v < max
const ROBO = /bot|crawl|spider|slurp|preview|externalhit|curl|wget|python|headless/i

/** De onde a pessoa veio: o site que tinha o link ou o app em que a página abriu. Só a categoria é guardada. */
export function origemDe(link, ua) {
  link = String(link ?? '').toLowerCase().slice(0, 100); const tem = (r, u = r) => r.test(link) || u.test(ua)
  if (tem(/instagram|\big\b/, /instagram/i)) return 'Instagram'
  if (tem(/facebook|\bfb\b|messenger/, /FBA[NV]|FB_IAB/)) return 'Facebook'
  if (tem(/tiktok/, /tiktok|musical_ly|bytedance/i)) return 'TikTok'
  if (tem(/whatsapp|wa\.me/, /whatsapp/i)) return 'WhatsApp'
  if (/youtube|youtu\.be/.test(link)) return 'YouTube'
  if (/google|bing|duckduckgo|yahoo/.test(link)) return 'Busca'
  return link ? 'Outro site' : 'Direto'
}

/**
 * Quem está na página de vendas agora. Fica na memória: cada página aberta manda um código sorteado, que some quando ela fecha.
 * No banco vão só os totais do dia por origem. Não guarda IP, nem nada que diga quem é a pessoa.
 */
export function criarVisitas({ q, agora, limite, meuIp }) {
  const vivos = new Map(), minutos = new Map(), somas = new Map(), vistos = new Map()
  const soma = (chave, n) => {
    // Teto de linhas novas por bloco: ninguém enche o banco inventando toques.
    const bloco = Math.floor(agora() / BLOCO), k = JSON.stringify([bloco, ...chave]); if (vistos.get('bloco') !== bloco) { vistos.clear(); vistos.set('bloco', bloco) }
    if (!vistos.has(k)) { if (vistos.size > CABE) return; vistos.set(k, true) }
    somas.set(k, (somas.get(k) ?? 0) + n)
  }
  /** O que chegou vai para o banco de tempos em tempos, e não a cada aviso. */
  const gravar = async () => {
    const l = [...somas]; somas.clear()
    for (const [k, n] of l) await q('INSERT INTO chua_mapa(bloco, tela, tipo, parte, x, y, nome, n) VALUES($1,$2,$3,$4,$5,$6,$7,$8) ON CONFLICT (bloco, tela, tipo, parte, x, y, nome) DO UPDATE SET n=chua_mapa.n+$8', [...JSON.parse(k), n])
  }
  setInterval(() => gravar().catch(e => console.error('mapa não gravado:', e.message)), 15_000).unref()
  /** Só vale para quem já estava na página, e nunca mais tempo do que passou desde o último aviso. */
  function anotarMapa(b, antes) {
    const tela = b.tela === 'c' ? 'c' : b.tela === 'p' ? 'p' : null; if (!tela) return
    const max = Math.min(60, Math.ceil((agora() - antes.em) / 1000) + 2)
    for (const [k, s] of Object.entries(b.t ?? {}).slice(0, 130)) { const [p, y] = k.split('.'); if (Object.hasOwn(PARTES, p) && inteiro(Number(y), 10) && Number.isInteger(s) && s > 0) soma([tela, 'tempo', p, 0, Number(y), ''], Math.min(s, max)) }
    for (const c of (Array.isArray(b.k) ? b.k : []).slice(0, 20)) {
      const [p, x, y, nome] = Array.isArray(c) ? c : []; if (!(Object.hasOwn(PARTES, p) || Object.hasOwn(FORA, p)) || !inteiro(x, 50) || !inteiro(y, 100)) continue
      soma([tela, 'toque', p, x, y, ''], 1); const n = String(nome ?? '').replace(/[\p{C}\s]+/gu, ' ').trim().slice(0, 40); if (n) soma([tela, 'alvo', p, 0, 0, n], 1)
    }
  }
  const limpar = () => { const t = agora(); for (const [k, v] of vivos) if (v.em < t - SOME) vivos.delete(k); for (const m of minutos.keys()) if (m < Math.floor(t / MIN) - 30) minutos.delete(m) }
  const receber = async (req, res) => {
    res.status(204).end()
    try {
      const b = req.body ?? {}, id = String(b.id ?? ''), ua = req.get('user-agent') ?? ''
      if (!/^[a-z0-9]{10,24}$/.test(id) || ROBO.test(ua)) return
      const ip = visitanteDe(req, await meuIp()); if (!limite(`visita:${ip ? rede(ip) : 'sem'}`, ip ? 300 : 6000, MIN)) return
      const antes = vivos.get(id); if (antes) anotarMapa(b, antes)
      if (b.fim) { vivos.delete(id); return }
      limpar(); if (!antes && vivos.size >= TETO) return
      const origem = antes?.origem ?? origemDe(b.de, ua)
      vivos.set(id, { em: agora(), parte: Object.hasOwn(PARTES, b.parte) ? b.parte : 'topo', celular: /android|iphone|ipad|mobile/i.test(ua), origem })
      const m = Math.floor(agora() / MIN); minutos.set(m, Math.max(minutos.get(m) ?? 0, vivos.size))
      if (!antes && b.v === 1) await q('INSERT INTO chua_visitas(dia, origem, pessoas, visitas) VALUES($1,$2,$3,1) ON CONFLICT (dia, origem) DO UPDATE SET pessoas=chua_visitas.pessoas+$3, visitas=chua_visitas.visitas+1', [diaDe(agora()), origem, b.novo === 1 ? 1 : 0])
    } catch (e) { console.error('visita não contada:', e.message) }
  }
  const ver = async (_req, res) => {
    limpar(); const l = [...vivos.values()], hoje = diaDe(agora()), m = Math.floor(agora() / MIN)
    const conta = f => Object.entries(l.reduce((s, v) => (s[f(v)] = (s[f(v)] ?? 0) + 1, s), {}))
    const partes = Object.keys(PARTES), linhas = await q('SELECT dia, origem, pessoas, visitas FROM chua_visitas WHERE dia>$1 ORDER BY dia DESC', [hoje - 30])
    const baixas = await q('SELECT dia, pessoas, toques FROM chua_downloads'), baixou = new Map(baixas.map(d => [d.dia, d])), desde = n => baixas.reduce((s, d) => s + (d.dia >= n ? d.pessoas : 0), 0)
    // Contas que existem hoje, pelo dia em que nasceram: a excluída sai da conta.
    const criadas = new Map(); for (const c of await q('SELECT criada_em FROM chua_contas')) { const d = diaDe(new Date(c.criada_em).getTime()); criadas.set(d, (criadas.get(d) ?? 0) + 1) }
    const nasceram = n => [...criadas].reduce((s, [d, k]) => s + (d >= n ? k : 0), 0)
    const dias = new Map(), semana = {}
    for (const r of linhas) {
      const d = dias.get(r.dia) ?? { pessoas: 0, visitas: 0 }; d.pessoas += r.pessoas; d.visitas += r.visitas; dias.set(r.dia, d)
      if (r.dia > hoje - 7) semana[r.origem] = (semana[r.origem] ?? 0) + r.visitas
    }
    for (const d of [...baixou.keys(), ...criadas.keys()]) if (d > hoje - 30 && !dias.has(d)) dias.set(d, { pessoas: 0, visitas: 0 }) // dia sem visita contada
    res.json({ agora: l.length, baixados: { hoje: desde(hoje), semana: desde(hoje - 6), total: desde(0) }, contas: { hoje: nasceram(hoje), semana: nasceram(hoje - 6), total: nasceram(0) }, celular: l.filter(v => v.celular).length,
      partes: conta(v => v.parte).sort((a, b) => partes.indexOf(a[0]) - partes.indexOf(b[0])).map(([k, n]) => ({ nome: PARTES[k], n })),
      origens: conta(v => v.origem).sort((a, b) => b[1] - a[1]).map(([nome, n]) => ({ nome, n })),
      minutos: Array.from({ length: 30 }, (_, i) => i === 29 ? Math.max(l.length, minutos.get(m) ?? 0) : minutos.get(m - 29 + i) ?? 0),
      semana: Object.entries(semana).sort((a, b) => b[1] - a[1]).map(([nome, n]) => ({ nome, n })),
      dias: [...dias].sort((a, b) => b[0] - a[0]).map(([dia, d]) => ({ dia: new Date(dia * DIA).toISOString().slice(0, 10), ...d, baixaram: baixou.get(dia)?.pessoas ?? 0, toques: baixou.get(dia)?.toques ?? 0, contas: criadas.get(dia) ?? 0 })) })
  }
  /** Mapa de calor: onde ficam mais tempo e onde mais tocam, na última hora, no último dia ou na última semana. */
  const mapa = async (req, res) => {
    const periodo = Object.hasOwn(PERIODOS, req.query.periodo) ? req.query.periodo : 'dia', tela = req.query.tela === 'p' ? 'p' : 'c'
    await gravar(); const de = Math.floor((agora() - PERIODOS[periodo]) / BLOCO)
    const l = await q('SELECT tipo, parte, x, y, nome, SUM(n)::int AS n FROM chua_mapa WHERE bloco>=$1 AND tela=$2 GROUP BY tipo, parte, x, y, nome', [de, tela])
    const tipo = t => l.filter(r => r.tipo === t), pontos = t => tipo(t).map(r => [r.parte, r.x, r.y, r.n]), nome = p => PARTES[p] ?? FORA[p]
    // Tempo da parte: a faixa mais vista dela. Somar as dez contaria o mesmo segundo várias vezes.
    const partes = Object.keys(PARTES).map(parte => ({ parte, nome: nome(parte), n: Math.max(0, ...tipo('tempo').filter(r => r.parte === parte).map(r => r.n)) })).filter(p => p.n).sort((a, b) => b.n - a.n)
    res.json({ periodo, tela, tempo: pontos('tempo'), toques: pontos('toque'), partes, total: tipo('toque').reduce((s, r) => s + r.n, 0),
      alvos: tipo('alvo').sort((a, b) => b.n - a.n).slice(0, 12).map(r => ({ nome: r.nome, onde: nome(r.parte), n: r.n })) })
  }
  const apagarVelhos = () => q('DELETE FROM chua_mapa WHERE bloco<$1', [Math.floor((agora() - 8 * DIA) / BLOCO)])
  return { ler: express.json({ limit: '6kb', type: () => true }), receber, ver, mapa, apagarVelhos }
}
