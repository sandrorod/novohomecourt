import crypto from 'node:crypto'

/**
 * Aviso na hora no celular, pelo Firebase (Google). Só vai o número da mensagem: título, texto e anexos
 * o app busca direto no nosso servidor.
 * conta: JSON da conta de serviço (secreto). app: conteúdo do google-services.json (não é secreto).
 * Devolve null se faltar alguma coisa; aí o app procura mensagens de tempos em tempos.
 */
export function criarPush(conta, app, { buscar = fetch, agora = Date.now } = {}) {
  const c = app?.client?.find(x => x?.client_info?.android_client_info?.package_name === 'app.chua.basquete')
  const publico = c && { projeto: app.project_info?.project_id, remetente: app.project_info?.project_number, app_id: c.client_info?.mobilesdk_app_id, chave: c.api_key?.[0]?.current_key }
  if (!conta?.private_key || !conta.client_email || !conta.project_id || !publico || Object.values(publico).some(v => !v) || publico.projeto !== conta.project_id) return null
  let acesso = null, pedindo = null
  const b64 = o => Buffer.from(JSON.stringify(o)).toString('base64url')
  async function novoAcesso() {
    const t = Math.floor(agora() / 1000)
    const corpo = `${b64({ alg: 'RS256', typ: 'JWT' })}.${b64({ iss: conta.client_email, scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: 'https://oauth2.googleapis.com/token', iat: t, exp: t + 3600 })}`
    const jwt = `${corpo}.${crypto.sign('RSA-SHA256', Buffer.from(corpo), conta.private_key).toString('base64url')}`
    const r = await buscar('https://oauth2.googleapis.com/token', { method: 'POST', body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: jwt }), signal: AbortSignal.timeout(10_000) })
    if (!r.ok) throw new Error(`Firebase recusou a conta de serviço (${r.status})`)
    const j = await r.json()
    acesso = { token: j.access_token, ate: agora() + (j.expires_in - 120) * 1000 }
    return acesso.token
  }
  const token = () => acesso && acesso.ate > agora() ? acesso.token : (pedindo ??= novoAcesso().finally(() => { pedindo = null }))
  /** Avisa os celulares. Devolve os que não existem mais (app desinstalado), para apagar. */
  async function avisar(celulares, mensagem) {
    const mortos = [], fila = [...celulares]
    const t = await token()
    const um = async () => { for (let p; (p = fila.pop());) {
      const r = await buscar(`https://fcm.googleapis.com/v1/projects/${conta.project_id}/messages:send`, { method: 'POST', headers: { authorization: `Bearer ${t}`, 'content-type': 'application/json' }, signal: AbortSignal.timeout(10_000),
        body: JSON.stringify({ message: { token: p, data: { mensagem: String(mensagem) }, android: { priority: 'HIGH', ttl: '86400s' } } }) }).catch(() => null)
      if (r?.status === 404) mortos.push(p); else if (!r?.ok) console.error('aviso no celular:', r?.status ?? 'sem resposta')
    } }
    await Promise.all(Array.from({ length: 20 }, um))
    return mortos
  }
  return { publico, avisar }
}
