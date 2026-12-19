// Servidor de teste com banco em memória: node test/dev.js (porta 3000, token da Kiwify "dev").
import { newDb } from 'pg-mem'
import { criarApp } from '../src/app.js'
import { migrate } from '../src/db.js'
const { Pool } = newDb().adapters.createPg(); const db = new Pool()
await migrate(db)
criarApp(db, { kiwifyToken: 'dev', kiwifyPlanos: { pro: { plano: 'pro_mensal' }, time2: { plano: 'time_mensal', vagas: 2 }, time1: { plano: 'time_mensal', vagas: 1 } }, masters: ['master@teste.dev'] })
  .listen(3000, () => console.log('dev na porta 3000'))
