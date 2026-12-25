import crypto from 'node:crypto'
import { isIP } from 'node:net'

/** Endereço de quem chamou, já contando o proxy do Easypanel. */
export const ipDe = req => String(req.ip ?? req.socket?.remoteAddress ?? '').replace(/^::ffff:/, '').slice(0, 45)

/** A rede de um endereço: o próprio IPv4, ou o bloco /64 do IPv6 (uma casa só tem milhões de endereços IPv6). */
export function rede(ip) {
  ip = String(ip).split('%')[0]; if (!ip.includes(':')) return ip
  const [a, b] = ip.split('::'), ini = a ? a.split(':') : [], fim = b ? b.split(':') : []
  const g = b === undefined ? ini : [...ini, ...Array(Math.max(0, 8 - ini.length - fim.length)).fill('0'), ...fim]
  return `${g.slice(0, 4).map(x => x.toLowerCase().replace(/^0+(?=.)/, '')).join(':')}::/64`
}
export const redeDe = req => rede(ipDe(req))

const interno = ip => /^(10\.|127\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|169\.254\.|100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.|::1$|f[cd]|fe80)/i.test(ip)
/**
 * Quem está do outro lado da página de vendas. O pedido chega aqui pela própria página, que manda o endereço da pessoa em
 * X-Visitante; só vale se veio de dentro do servidor ([meu] = o endereço dele), senão qualquer um inventaria um.
 * Vazio quando não dá para saber.
 */
export function visitanteDe(req, meu) {
  const ip = ipDe(req); if (!interno(ip) && ip !== meu) return ip
  const v = String(req.get('x-visitante') ?? '').split(',').pop().trim().replace(/^::ffff:/i, '').toLowerCase()
  return isIP(v) && !interno(v) && v !== meu ? v : ''
}

/**
 * Conta chamadas por chave numa janela de tempo. Fica na memória: zera quando o servidor reinicia.
 * A memória tem teto: chave comprida vira resumo e, com [teto] chaves, sai a mais antiga.
 */
export function limitador(agora = Date.now, teto = 50_000) {
  const m = new Map(), curta = c => c.length > 80 ? crypto.createHash('sha256').update(c).digest('base64') : c
  let varrido = 0
  const pode = (chave, max, janela) => {
    const t = agora(); chave = curta(chave)
    if (m.size > teto / 2 && t - varrido > 10_000) { varrido = t; for (const [k, v] of m) if (v.ate <= t) m.delete(k) }
    let v = m.get(chave)
    if (!v || v.ate <= t) { m.delete(chave); if (m.size >= teto) m.delete(m.keys().next().value); m.set(chave, v = { n: 0, ate: t + janela }) }
    return ++v.n <= max
  }
  pode.zerar = chave => m.delete(curta(chave))
  pode.total = () => m.size
  return pode
}

// Código de 6 números dos aplicativos autenticadores (TOTP, RFC 6238).
const B32 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'
export const novoSegredo = () => [...crypto.randomBytes(32)].map(b => B32[b & 31]).join('')
function chaveDe(segredo) {
  let bits = ''
  for (const c of segredo) bits += B32.indexOf(c).toString(2).padStart(5, '0')
  return Buffer.from(bits.match(/.{8}/g).map(b => parseInt(b, 2)))
}
export function codigoTotp(segredo, passo) {
  const n = Buffer.alloc(8); n.writeBigUInt64BE(BigInt(passo))
  const h = crypto.createHmac('sha1', chaveDe(segredo)).update(n).digest()
  return String((h.readUInt32BE(h[19] & 15) & 0x7fffffff) % 1_000_000).padStart(6, '0')
}
/** O passo de 30 s em que o código vale (aceita um antes e um depois), ou null. */
export function passoTotp(segredo, codigo, agora) {
  const c = String(codigo ?? '').replace(/\D/g, ''); if (c.length !== 6) return null
  const atual = Math.floor(agora / 30_000)
  for (const p of [atual, atual - 1, atual + 1]) if (crypto.timingSafeEqual(Buffer.from(codigoTotp(segredo, p)), Buffer.from(c))) return p
  return null
}

/**
 * A senha já apareceu em vazamentos de outros sites? Consulta o Have I Been Pwned mandando só os 5 primeiros
 * caracteres do resumo da senha: nem a senha nem de quem ela é saem daqui. Sem resposta, deixa passar.
 */
export async function senhaVazada(senha, buscar = fetch) {
  const h = crypto.createHash('sha1').update(String(senha)).digest('hex').toUpperCase()
  try {
    const r = await buscar(`https://api.pwnedpasswords.com/range/${h.slice(0, 5)}`, { headers: { 'Add-Padding': 'true' }, signal: AbortSignal.timeout(2500) })
    return r.ok && (await r.text()).split('\n').some(l => { const [fim, n] = l.trim().split(':'); return fim === h.slice(5) && Number(n) > 0 })
  } catch { return false }
}
