// Servidor de teste com banco em memória: node test/dev.js (porta 3000, chave da Greenn "chave-de-teste-dev").
import http from 'node:http'
import { newDb } from 'pg-mem'
import { criarApp } from '../src/app.js'
import { migrate } from '../src/db.js'
const mem = newDb(); mem.public.registerFunction({ name: 'octet_length', args: ['text'], returns: 'integer', implementation: s => Buffer.byteLength(s) })
const { Pool } = mem.adapters.createPg(); const db = new Pool()
await migrate(db)
// SOCIAL=1: Google e Apple de mentira, numa página local com um botão, para testar a ida e a volta do app.
const falso = p => ({ provedor: p, sub: `teste-${p}`, email: `${p}@teste.dev`, nome: p === 'google' ? 'Gabi Teste' : 'Ari Teste' })
const social = process.env.SOCIAL && { ligado: p => ['google', 'apple'].includes(p), opcoes: () => ({ google: true, apple: true }), ir: (p, d) => `http://${process.env.SOCIAL}:3001/?p=${p}&d=${d}`, conferir: async p => falso(p) }
if (social) http.createServer((req, res) => { const u = new URL(req.url, 'http://x'), p = u.searchParams.get('p') === 'apple' ? 'apple' : 'google', d = (u.searchParams.get('d') ?? '').replace(/[^\w-]/g, '')
  res.setHeader('content-type', 'text/html; charset=utf-8'); res.end(`<meta name=viewport content="width=device-width"><form method=post action="http://${process.env.SOCIAL}:3000/entrar/${p}/volta"><input type=hidden name=state value="${d}"><input type=hidden name=id_token value=x><button style="font-size:24px;margin:80px 20px">Continuar como teste (${p})</button></form>`) }).listen(3001)
const app = criarApp(db, { ...(social ? { identidade: social } : {}), greennSegredo: 'chave-de-teste-dev', greennPlanos: { 1: { plano: 'pro_mensal' }, 2: { plano: 'time_mensal' } }, greennLinks: { pro_mensal: 'https://example.com/pro-mensal', time_mensal: { 5: 'https://example.com/time-5', 10: 'https://example.com/time-10' } }, masters: ['master@teste.dev'],
  // CORREIO=1: em vez de mandar e-mail, escreve no terminal.
  correio: process.env.CORREIO ? { enviar: async c => console.log(`e-mail para ${c.para}: ${c.assunto} ${c.texto.match(/\d{6}/)?.[0] ?? ''}`) } : null,
  // PUSH=1: Firebase de mentira, para ver se o app liga com a configuração que vem daqui.
  push: process.env.PUSH ? { publico: { projeto: 'teste', remetente: '123456789012', app_id: '1:123456789012:android:abcdef0123456789', chave: 'AIza' + 'x'.repeat(35) }, avisar: async () => [] } : null })
await app.prepararMaster('master123')
const porta = Number(process.env.PORT) || 3000; app.listen(porta, () => console.log(`dev na porta ${porta}`))
