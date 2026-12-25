import express from 'express'
import { rede, visitanteDe } from './seguranca.js'
import { DIA, diaDe } from './regras.js'

/** Partes da página de vendas, na ordem em que aparecem. O id é o da seção na LP. */
export const PARTES = { topo: 'Capa', passos: 'Passo a passo', app: 'Telas do app', treino: 'Meia hora de quadra', como: 'Como conta', mapa: 'Mapa', treinos: 'Treinos', desafio: 'Desafios', gravar: 'Gravação', story: 'Stories', planos: 'Planos', duvidas: 'Dúvidas', baixar: 'Baixar' }
const SOME = 50_000 // a página avisa a cada 20 s; sem aviso por 50 s, a pessoa saiu
const TETO = 5000, MIN = 60_000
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
  const vivos = new Map(), minutos = new Map()
  const limpar = () => { const t = agora(); for (const [k, v] of vivos) if (v.em < t - SOME) vivos.delete(k); for (const m of minutos.keys()) if (m < Math.floor(t / MIN) - 30) minutos.delete(m) }
  const receber = async (req, res) => {
    res.status(204).end()
    try {
      const b = req.body ?? {}, id = String(b.id ?? ''), ua = req.get('user-agent') ?? ''
      if (!/^[a-z0-9]{10,24}$/.test(id) || ROBO.test(ua)) return
      const ip = visitanteDe(req, await meuIp()); if (!limite(`visita:${ip ? rede(ip) : 'sem'}`, ip ? 300 : 6000, MIN)) return
      if (b.fim) { vivos.delete(id); return }
      limpar(); const antes = vivos.get(id); if (!antes && vivos.size >= TETO) return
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
    const baixou = new Map((await q('SELECT dia, pessoas FROM chua_downloads WHERE dia>$1', [hoje - 30])).map(d => [d.dia, d.pessoas]))
    const dias = new Map(), semana = {}
    for (const r of linhas) {
      const d = dias.get(r.dia) ?? { pessoas: 0, visitas: 0 }; d.pessoas += r.pessoas; d.visitas += r.visitas; dias.set(r.dia, d)
      if (r.dia > hoje - 7) semana[r.origem] = (semana[r.origem] ?? 0) + r.visitas
    }
    res.json({ agora: l.length, celular: l.filter(v => v.celular).length,
      partes: conta(v => v.parte).sort((a, b) => partes.indexOf(a[0]) - partes.indexOf(b[0])).map(([k, n]) => ({ nome: PARTES[k], n })),
      origens: conta(v => v.origem).sort((a, b) => b[1] - a[1]).map(([nome, n]) => ({ nome, n })),
      minutos: Array.from({ length: 30 }, (_, i) => i === 29 ? Math.max(l.length, minutos.get(m) ?? 0) : minutos.get(m - 29 + i) ?? 0),
      semana: Object.entries(semana).sort((a, b) => b[1] - a[1]).map(([nome, n]) => ({ nome, n })),
      dias: [...dias].map(([dia, d]) => ({ dia: new Date(dia * DIA).toISOString().slice(0, 10), ...d, baixaram: baixou.get(dia) ?? 0 })) })
  }
  return { ler: express.json({ limit: '1kb', type: () => true }), receber, ver }
}
