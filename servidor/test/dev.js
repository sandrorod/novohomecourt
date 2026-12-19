// Servidor de teste com banco em memória: node test/dev.js (porta 3000, chave da Greenn "chave-de-teste-dev").
import { newDb } from 'pg-mem'
import { criarApp } from '../src/app.js'
import { migrate } from '../src/db.js'
const { Pool } = newDb().adapters.createPg(); const db = new Pool()
await migrate(db)
criarApp(db, { greennSegredo: 'chave-de-teste-dev', greennPlanos: { 1: { plano: 'pro_mensal' }, 2: { plano: 'time_mensal' } }, masters: ['master@teste.dev'] })
  .listen(3000, () => console.log('dev na porta 3000'))
