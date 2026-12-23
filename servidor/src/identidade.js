import crypto from 'node:crypto'

/**
 * Entrar com a conta Google ou Apple.
 * O app abre /entrar/<provedor>/ir no navegador; a pessoa entra no site do Google ou da Apple, que manda para cá
 * um bilhete assinado (id_token). Aqui conferimos a assinatura, para quem ele foi feito, o prazo e o desafio do app.
 * Nenhuma senha do Google ou da Apple passa pelo LABS Mais Basquete.
 */
const PROVEDORES = {
  google: { nome: 'Google', emissor: ['https://accounts.google.com', 'accounts.google.com'], chaves: 'https://www.googleapis.com/oauth2/v3/certs', porta: 'https://accounts.google.com/o/oauth2/v2/auth',
    mais: { response_type: 'id_token', scope: 'openid email profile', prompt: 'select_account' } },
  apple: { nome: 'Apple', emissor: ['https://appleid.apple.com'], chaves: 'https://appleid.apple.com/auth/keys', porta: 'https://appleid.apple.com/auth/authorize',
    mais: { response_type: 'code id_token', scope: 'name email' } },
}
const ok = v => v === true || v === 'true'
export const DESAFIO = /^[\w-]{43}$/

/** clientes: { google: client_id ou vazio, apple: service id ou vazio }. url: endereço público deste servidor. */
export function criarIdentidade({ clientes = {}, url = '', buscar = fetch, agora = Date.now } = {}) {
  const base = String(url).replace(/\/+$/, ''), guardadas = {}
  const ligado = p => Object.hasOwn(PROVEDORES, p) && !!clientes[p] && /^https?:\/\//.test(base)
  const volta = p => `${base}/entrar/${p}/volta`
  async function chave(p, kid) {
    const g = guardadas[p]
    // Chave desconhecida: busca de novo, mas no máximo uma vez por minuto.
    if (!g || (!g.l.some(k => k.kid === kid) && agora() - g.em > 60_000) || agora() - g.em > 12 * 3600_000) {
      const r = await buscar(PROVEDORES[p].chaves, { signal: AbortSignal.timeout(10_000) }); if (!r.ok) throw new Error(`chaves do ${p}: ${r.status}`)
      guardadas[p] = { em: agora(), l: (await r.json()).keys ?? [] }
    }
    return guardadas[p].l.find(k => k.kid === kid && k.kty === 'RSA') ?? null
  }
  /** Devolve { sub, email, nome } ou null se o bilhete não vale. */
  async function conferir(p, bilhete, desafio) {
    const partes = String(bilhete ?? '').split('.'); if (!ligado(p) || partes.length !== 3 || bilhete.length > 8000) return null
    let cab, c; try { [cab, c] = partes.slice(0, 2).map(x => JSON.parse(Buffer.from(x, 'base64url').toString())) } catch { return null }
    if (cab?.alg !== 'RS256' || typeof cab.kid !== 'string') return null
    const k = await chave(p, cab.kid); if (!k) return null
    if (!crypto.verify('RSA-SHA256', Buffer.from(`${partes[0]}.${partes[1]}`), crypto.createPublicKey({ key: k, format: 'jwk' }), Buffer.from(partes[2], 'base64url'))) return null
    const t = agora() / 1000
    if (!PROVEDORES[p].emissor.includes(c.iss) || c.aud !== clientes[p] || !(c.exp > t) || c.iat > t + 300 || c.nonce !== desafio || !c.sub || !c.email || !ok(c.email_verified)) return null
    return { provedor: p, sub: String(c.sub).slice(0, 200), email: String(c.email).trim().toLowerCase(), nome: String(c.name ?? '').slice(0, 40) }
  }
  const ir = (p, desafio) => `${PROVEDORES[p].porta}?${new URLSearchParams({ client_id: clientes[p], redirect_uri: volta(p), response_mode: 'form_post', state: desafio, nonce: desafio, ...PROVEDORES[p].mais })}`
  return { ligado, ir, conferir, opcoes: () => ({ google: ligado('google'), apple: ligado('apple') }) }
}
