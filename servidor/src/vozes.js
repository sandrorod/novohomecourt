// Vozes naturais do treino, grátis: o Kokoro (modelo aberto, licença Apache 2.0) roda como outro app no Easypanel
// e o endereço dele vai em VOZ_URL. Cada frase é gerada uma vez por voz e guardada em chua_vozes.
import crypto from 'node:crypto'

/** As vozes do Kokoro que falam português do Brasil. */
export const VOZES = [
  { id: 'pf_dora', nome: 'Dora', tipo: 'feminina', estilo: 'Natural e clara' },
  { id: 'pm_alex', nome: 'Alex', tipo: 'masculina', estilo: 'Firme' },
  { id: 'pm_santa', nome: 'Santa', tipo: 'masculina', estilo: 'Grave e calma' },
]
export const VOZ = { texto: 4000, porDia: 40000, modelo: 'kokoro', espera: 60000 }

/** O texto como é guardado: sem espaços sobrando. Frases iguais com espaços diferentes são a mesma. */
export const limparFala = t => String(t ?? '').replace(/\s+/g, ' ').trim()
export const chaveFala = (voz, texto) => crypto.createHash('sha256').update(`${voz}|${VOZ.modelo}|${texto}`).digest('hex')

/** Pede o áudio ao Kokoro (API no formato da OpenAI). Devolve o MP3. */
async function kokoro(voz, texto) {
  const r = await fetch(`${process.env.VOZ_URL.replace(/\/+$/, '')}/v1/audio/speech`, {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ model: 'kokoro', input: texto, voice: voz, response_format: 'mp3', speed: 1, lang_code: 'p' }), signal: AbortSignal.timeout(VOZ.espera) })
  if (!r.ok) throw new Error(`Kokoro ${r.status}`)
  const b = Buffer.from(await r.arrayBuffer()); if (b.length < 200) throw new Error('áudio vazio'); return b
}

export function rotasVozes({ app, q, um, rota, agora, Erro, barra, falar }) {
  const gerar = falar ?? kokoro
  const ligado = () => !!(falar || process.env.VOZ_URL)
  const fazendo = new Map() // a mesma frase pedida ao mesmo tempo por dois celulares é gerada uma vez só

  // Lista pública: a tela de Ajustes mostra as vozes mesmo antes de entrar na conta.
  app.get('/vozes', rota(async (_req, res) => res.json({ ativo: ligado(), vozes: VOZES.map(({ id, nome, tipo, estilo }) => ({ id, nome, tipo, estilo })) })))

  return function depoisDoLogin() {
    app.post('/voz', rota(async (req, res) => {
      if (!ligado()) throw new Erro(503, 'voz_desligada', 'As vozes estão desligadas no servidor')
      const voz = String(req.body?.voz ?? ''); if (!VOZES.some(v => v.id === voz)) throw new Erro(400, 'voz_invalida', 'Voz inválida')
      const texto = limparFala(req.body?.texto); if (!texto || texto.length > VOZ.texto) throw new Erro(400, 'texto_invalido', 'Frase vazia ou longa demais')
      barra(`voz:${req.conta}`, 900, 3600_000)
      const chave = chaveFala(voz, texto)
      let achado = await um('SELECT audio FROM chua_vozes WHERE chave=$1', [chave])
      if (!achado) {
        // Só frase nova ocupa o servidor de voz: cada conta tem um limite de letras por dia.
        const dia = new Date(agora()).toISOString().slice(0, 10)
        const uso = await um('SELECT letras FROM chua_vozes_uso WHERE conta_id=$1 AND dia=$2', [req.conta, dia])
        if ((uso?.letras ?? 0) + texto.length > VOZ.porDia) throw new Erro(429, 'voz_limite', 'Limite de frases novas de hoje. A voz do celular fala até amanhã.')
        let p = fazendo.get(chave)
        if (!p) { p = (async () => { const mp3 = await gerar(voz, texto)
            await q('INSERT INTO chua_vozes(chave, voz, letras, audio, em) VALUES($1,$2,$3,$4,$5) ON CONFLICT (chave) DO NOTHING', [chave, voz, texto.length, mp3.toString('base64'), agora()])
            await q(`INSERT INTO chua_vozes_uso(conta_id, dia, letras) VALUES($1,$2,$3) ON CONFLICT (conta_id, dia) DO UPDATE SET letras = chua_vozes_uso.letras + EXCLUDED.letras`, [req.conta, dia, texto.length])
            return { audio: mp3.toString('base64') } })().finally(() => fazendo.delete(chave)); fazendo.set(chave, p) }
        try { achado = await p } catch (e) { throw new Erro(502, 'voz_falhou', `A voz não respondeu (${e.message})`) }
      }
      res.set('content-type', 'audio/mpeg').set('cache-control', 'private, max-age=31536000, immutable').send(Buffer.from(achado.audio, 'base64'))
    }))
  }
}
