import crypto from 'node:crypto'

/** Endereço de quem chamou, já contando o proxy do Easypanel. */
export const ipDe = req => String(req.ip ?? req.socket?.remoteAddress ?? '').replace(/^::ffff:/, '').slice(0, 45)

/** Conta chamadas por chave numa janela de tempo. Fica na memória: zera quando o servidor reinicia. */
export function limitador(agora = Date.now) {
  const m = new Map()
  const pode = (chave, max, janela) => {
    const t = agora()
    if (m.size > 20_000) for (const [k, v] of m) if (v.ate <= t) m.delete(k)
    let v = m.get(chave)
    if (!v || v.ate <= t) m.set(chave, v = { n: 0, ate: t + janela })
    return ++v.n <= max
  }
  pode.zerar = chave => m.delete(chave)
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
