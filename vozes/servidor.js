// As vozes do gerador de vídeo no LABS Mais Basquete: Amigo ágil, Narrador e Alegre.
// O Pocket TTS (Kyutai, código MIT, modelo CC-BY-4.0) roda aqui dentro, só no processador, e este arquivo
// atende no mesmo formato do Kokoro: POST /v1/audio/speech {voice, input} devolve MP3.
import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'
import { spawn } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const PASTA = process.env.VOZES_PASTA ?? path.join(path.dirname(fileURLToPath(import.meta.url)), 'vozes')
const PORTA = +(process.env.PORT ?? 8880), DENTRO = +(process.env.PORTA_DENTRO ?? 8000), MAIOR = 4000
const PROGRAMA = process.env.POCKET ?? 'pocket-tts', FFMPEG = process.env.FFMPEG ?? 'ffmpeg'

// Cada voz é um arquivo <id>.safetensors, feito uma vez com "pocket-tts export-voice".
const vozes = new Map(fs.existsSync(PASTA) ? fs.readdirSync(PASTA).filter(f => /^[a-z0-9_-]+\.safetensors$/.test(f)).map(f => [f.replace('.safetensors', ''), fs.readFileSync(path.join(PASTA, f))]) : [])
if (!vozes.size) { console.error(`Nenhuma voz em ${PASTA}. Veja o LEIA-ME.md desta pasta.`); process.exit(1) }

const primeira = path.join(PASTA, `${[...vozes.keys()][0]}.safetensors`)
const motor = spawn(PROGRAMA, ['serve', '--host', '127.0.0.1', '--port', `${DENTRO}`, '--language', 'portuguese', '--quantize', '--default-voice', primeira], { stdio: 'inherit' })
motor.on('error', e => { console.error('O Pocket TTS não abriu:', e.message); process.exit(1) })
motor.on('exit', c => { console.error('O Pocket TTS parou', c); process.exit(1) }) // o Easypanel liga de novo
for (const s of ['SIGTERM', 'SIGINT']) process.on(s, () => { motor.removeAllListeners('exit'); motor.kill(); process.exit(0) })

const mp3 = wav => new Promise((ok, ruim) => {
  const f = spawn(FFMPEG, ['-v', 'error', '-i', 'pipe:0', '-ac', '1', '-b:a', '64k', '-f', 'mp3', 'pipe:1']); const l = []
  f.stdout.on('data', d => l.push(d)); f.stderr.on('data', d => console.error(`${d}`)); f.on('error', ruim); f.stdin.on('error', () => {})
  f.on('close', c => c === 0 ? ok(Buffer.concat(l)) : ruim(new Error(`ffmpeg ${c}`))); f.stdin.end(wav) })

async function falar(voz, texto) {
  const form = new FormData(); form.set('text', texto); form.set('voice_wav', new Blob([vozes.get(voz)]), `${voz}.safetensors`)
  const r = await fetch(`http://127.0.0.1:${DENTRO}/tts`, { method: 'POST', body: form, signal: AbortSignal.timeout(90000) })
  if (!r.ok) throw new Error(`Pocket TTS ${r.status}`)
  return mp3(Buffer.from(await r.arrayBuffer()))
}

let fila = Promise.resolve() // uma frase por vez: assim o servidor não fica sem processador para o resto
const manda = (res, k, corpo, tipo = 'application/json') => { res.writeHead(k, { 'content-type': tipo }); res.end(tipo === 'application/json' ? JSON.stringify(corpo) : corpo) }
http.createServer(async (req, res) => { try {
  if (req.method === 'GET' && req.url === '/health') { const r = await fetch(`http://127.0.0.1:${DENTRO}/health`).catch(() => null); return manda(res, r?.ok ? 200 : 503, { pronto: !!r?.ok, vozes: [...vozes.keys()] }) }
  if (req.method !== 'POST' || req.url !== '/v1/audio/speech') return manda(res, 404, { erro: 'nao_existe' })
  const l = []; let n = 0; for await (const d of req) { n += d.length; if (n > 40000) return manda(res, 413, { erro: 'grande' }); l.push(d) }
  let c; try { c = JSON.parse(Buffer.concat(l)) } catch { return manda(res, 400, { erro: 'json' }) }
  const voz = String(c?.voice ?? ''), texto = String(c?.input ?? '').trim()
  if (!vozes.has(voz)) return manda(res, 400, { erro: 'voz_invalida' })
  if (!texto || texto.length > MAIOR) return manda(res, 400, { erro: 'texto_invalido' })
  const vez = fila.then(() => res.destroyed ? null : falar(voz, texto)); fila = vez.catch(() => {})
  const som = await vez; if (som) manda(res, 200, som, 'audio/mpeg')
} catch (e) { console.error('voz', e.message); if (!res.headersSent) manda(res, 502, { erro: 'falhou' }) } }).listen(PORTA, () => console.log(`Vozes na porta ${PORTA}: ${[...vozes.keys()].join(', ')}`))
