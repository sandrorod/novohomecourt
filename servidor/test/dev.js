// Servidor de teste com banco em memória: node test/dev.js (porta 3000, chave da Greenn "chave-de-teste-dev").
import { newDb } from 'pg-mem'
import { criarApp } from '../src/app.js'
import { migrate } from '../src/db.js'
const { Pool } = newDb().adapters.createPg(); const db = new Pool()
await migrate(db)
criarApp(db, { greennSegredo: 'chave-de-teste-dev', greennPlanos: { 1: { plano: 'pro_mensal' }, 2: { plano: 'time_mensal' } }, greennLinks: { pro_mensal: 'https://example.com/pro-mensal', time_mensal: { 5: 'https://example.com/time-5', 10: 'https://example.com/time-10' } }, masters: ['master@teste.dev'],
  // PUSH=1: Firebase de mentira, para ver se o app liga com a configuração que vem daqui.
  push: process.env.PUSH ? { publico: { projeto: 'teste', remetente: '123456789012', app_id: '1:123456789012:android:abcdef0123456789', chave: 'AIza' + 'x'.repeat(35) }, avisar: async () => [] } : null })
  .listen(3000, () => console.log('dev na porta 3000'))
