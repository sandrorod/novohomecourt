import pg from 'pg'
import { criarApp } from './app.js'
import { migrate } from './db.js'

const db = new pg.Pool({ connectionString: process.env.DATABASE_URL, ssl: process.env.DATABASE_SSL === '1' ? { rejectUnauthorized: false } : undefined })
await migrate(db)
let kiwifyPlanos = {}
try { kiwifyPlanos = JSON.parse(process.env.KIWIFY_PLANOS || '{}') } catch { console.error('KIWIFY_PLANOS não é um JSON válido') }
const masters = String(process.env.MASTER_EMAILS ?? '').split(',').map(s => s.trim()).filter(Boolean)
const app = criarApp(db, { kiwifyToken: process.env.KIWIFY_TOKEN, kiwifyPlanos, masters })
const porta = Number(process.env.PORT || 3000)
app.listen(porta, () => console.log(`Chuá servidor na porta ${porta}`))
