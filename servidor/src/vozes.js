// Vozes naturais do treino, grátis, cada família em um app do Easypanel: as do gerador de vídeo (pasta vozes/, Pocket TTS)
// em VOZES_URL e o Kokoro (modelo aberto, licença Apache 2.0) em VOZ_URL. Só aparecem as que estão ligadas. Cada frase é gerada uma vez por voz e guardada em chua_vozes.
import crypto from 'node:crypto'
import { readdirSync } from 'node:fs'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'

/** As do gerador de vídeo vêm primeiro; depois, as do Kokoro que falam português do Brasil. */
export const VOZES = [
  { id: 'amigo-agil', nome: 'Amigo ágil', tipo: 'masculina', estilo: 'Jovem, simpático e rápido', modelo: 'pocket' },
  { id: 'narrador', nome: 'Narrador', tipo: 'masculina', estilo: 'Conta como uma história', modelo: 'pocket' },
  { id: 'alegre', nome: 'Alegre', tipo: 'feminina', estilo: 'Animada', modelo: 'pocket' },
  { id: 'pf_dora', nome: 'Dora', tipo: 'feminina', estilo: 'Natural e clara' },
  { id: 'pm_alex', nome: 'Alex', tipo: 'masculina', estilo: 'Firme' },
  { id: 'pm_santa', nome: 'Santa', tipo: 'masculina', estilo: 'Grave e calma' },
]
export const VOZ = { texto: 4000, porDia: 40000, espera: 60000 }
const modeloDe = voz => VOZES.find(v => v.id === voz)?.modelo ?? 'kokoro'
const enderecoDe = voz => modeloDe(voz) === 'pocket' ? process.env.VOZES_URL : process.env.VOZ_URL

/** O texto como é guardado: sem espaços sobrando. Frases iguais com espaços diferentes são a mesma. */
export const limparFala = t => String(t ?? '').replace(/\s+/g, ' ').trim()
export const chaveFala = (voz, texto) => crypto.createHash('sha256').update(`${voz}|${modeloDe(voz)}|${texto}`).digest('hex')

/** O nome do áudio gravado de uma frase, em servidor/vozes/<voz>/ (ferramentas/vozes grava e dá o mesmo nome). */
export const arquivoFala = texto => `${crypto.createHash('sha256').update(limparFala(texto)).digest('hex').slice(0, 24)}.m4a`
const PASTA = fileURLToPath(new URL('../vozes', import.meta.url))
/** As frases já gravadas no estúdio do gerador: voz → nomes dos arquivos. */
function lerGravadas(pasta) { const m = new Map(); if (!pasta) return m
  for (const { id } of VOZES) try { const l = readdirSync(`${pasta}/${id}`).filter(f => f.endsWith('.m4a')); if (l.length) m.set(id, new Set(l)) } catch {}
  return m }

/** Pede o áudio ao serviço da voz (os dois atendem no formato da OpenAI). Devolve o MP3. */
async function pedirFala(voz, texto) {
  const r = await fetch(`${enderecoDe(voz).replace(/\/+$/, '')}/v1/audio/speech`, {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ model: modeloDe(voz), input: texto, voice: voz, response_format: 'mp3', speed: 1, lang_code: 'p' }), signal: AbortSignal.timeout(VOZ.espera) })
  if (!r.ok) throw new Error(`${modeloDe(voz)} ${r.status}`)
  const b = Buffer.from(await r.arrayBuffer()); if (b.length < 200) throw new Error('áudio vazio'); return b
}

export function rotasVozes({ app, q, um, rota, agora, Erro, barra, falar, gravadas: pasta = PASTA }) {
  const gerar = falar ?? pedirFala
  const gravadas = lerGravadas(pasta), viva = v => !!(falar || enderecoDe(v.id)), ligada = v => gravadas.has(v.id) || viva(v), ligado = () => VOZES.some(ligada)
  const fazendo = new Map() // a mesma frase pedida ao mesmo tempo por dois celulares é gerada uma vez só

  // Lista pública: a tela de Ajustes mostra as vozes mesmo antes de entrar na conta.
  app.get('/vozes', rota(async (_req, res) => res.json({ ativo: ligado(), vozes: VOZES.filter(v => !ligado() || ligada(v)).map(({ id, nome, tipo, estilo }) => ({ id, nome, tipo, estilo })) })))

  return function depoisDoLogin() {
    app.post('/voz', rota(async (req, res) => {
      if (!ligado()) throw new Erro(503, 'voz_desligada', 'As vozes estão desligadas no servidor')
      const voz = typeof req.body?.voz === 'string' ? req.body.voz : ''; if (!VOZES.some(v => v.id === voz)) throw new Erro(400, 'voz_invalida', 'Voz inválida')
      if (!ligada({ id: voz })) throw new Erro(503, 'voz_desligada', 'Esta voz está desligada no servidor')
      const texto = limparFala(typeof req.body?.texto === 'string' ? req.body.texto : ''); if (!texto || texto.length > VOZ.texto) throw new Erro(400, 'texto_invalido', 'Frase vazia ou longa demais')
      barra(`voz:${req.conta}`, 900, 3600_000)
      const f = arquivoFala(texto)
      if (gravadas.get(voz)?.has(f)) return res.set('content-type', 'audio/mp4').set('cache-control', 'private, max-age=31536000, immutable').send(await readFile(`${pasta}/${voz}/${f}`))
      if (!viva({ id: voz })) throw new Erro(503, 'voz_sem_frase', 'Esta frase não está gravada: fica com a voz do celular')
      const chave = chaveFala(voz, texto)
      let achado = await um('SELECT audio FROM chua_vozes WHERE chave=$1', [chave])
      if (!achado) {
        // Só frase nova ocupa o servidor de voz: cada conta tem um limite de letras por dia.
        const dia = new Date(agora()).toISOString().slice(0, 10)
        let p = fazendo.get(chave)
        if (!p) { p = (async () => {
            // Reserva as letras antes de gerar, num passo só: muitos pedidos ao mesmo tempo não passam do limite. Se a voz falhar, devolve.
            await q('INSERT INTO chua_vozes_uso(conta_id, dia, letras) VALUES($1,$2,0) ON CONFLICT (conta_id, dia) DO NOTHING', [req.conta, dia])
            if (!(await um('UPDATE chua_vozes_uso SET letras=letras+$3 WHERE conta_id=$1 AND dia=$2 AND letras+$3<=$4 RETURNING letras', [req.conta, dia, texto.length, VOZ.porDia]))) throw new Erro(429, 'voz_limite', 'Limite de frases novas de hoje. A voz do celular fala até amanhã.')
            const mp3 = await gerar(voz, texto).catch(async e => { await q('UPDATE chua_vozes_uso SET letras=letras-$3 WHERE conta_id=$1 AND dia=$2', [req.conta, dia, texto.length]); throw e })
            await q('INSERT INTO chua_vozes(chave, voz, letras, audio, em) VALUES($1,$2,$3,$4,$5) ON CONFLICT (chave) DO NOTHING', [chave, voz, texto.length, mp3.toString('base64'), agora()])
            return { audio: mp3.toString('base64') } })().finally(() => fazendo.delete(chave)); fazendo.set(chave, p) }
        try { achado = await p } catch (e) { if (e instanceof Erro) throw e; throw new Erro(502, 'voz_falhou', `A voz não respondeu (${e.message})`) }
      }
      res.set('content-type', 'audio/mpeg').set('cache-control', 'private, max-age=31536000, immutable').send(Buffer.from(achado.audio, 'base64'))
    }))
  }
}
