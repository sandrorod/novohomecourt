import pg from 'pg'
import { criarApp } from './app.js'
import { migrate } from './db.js'
import { criarPush } from './push.js'
import { criarIdentidade } from './identidade.js'
import { criarCorreio } from './correio.js'
import { saldoDoBrevo } from './fila.js'
import { configurarGreenn } from './greenn.js'
import { senhaVazada } from './seguranca.js'

// Aceita aspas, ponto e vírgula e espaços que costumam vir junto ao colar no painel.
const semAspas = v => String(v ?? '').trim().replace(/^["']+|["']+$/g, '').trim()
// Um conjunto só de conexões, reaproveitadas por todos os pedidos: nunca passa de [max], por mais gente que use. Sem conexão livre em 8 s, o pedido
// recebe "tente de novo" em vez de ficar preso, e consulta travada é cortada em 20 s para devolver a conexão.
const db = new pg.Pool({ connectionString: process.env.DATABASE_URL, ssl: process.env.DATABASE_SSL === '1' ? { rejectUnauthorized: false } : undefined,
  max: Math.min(80, Math.max(2, parseInt(process.env.DATABASE_CONEXOES) || 20)), connectionTimeoutMillis: 8000, idleTimeoutMillis: 30_000, statement_timeout: 20_000, idle_in_transaction_session_timeout: 20_000, keepAlive: true })
db.on('error', e => console.error('banco: uma conexão parada caiu:', e.message)) // sem isto, a queda de uma conexão derruba o servidor inteiro
await migrate(db)
let greennPlanos = {}
try { greennPlanos = JSON.parse(semAspas(process.env.GREENN_PLANOS) || '{}') } catch { console.error('GREENN_PLANOS não é um JSON válido') }
let greennLinks = {}
try { greennLinks = JSON.parse(semAspas(process.env.GREENN_LINKS) || '{}') } catch { console.error('GREENN_LINKS não é um JSON válido') }
const greennSegredo = semAspas(process.env.GREENN_SEGREDO);
({ greennPlanos, greennLinks } = configurarGreenn({ segredo: greennSegredo, planos: greennPlanos, links: greennLinks }))
const masters = String(process.env.MASTER_EMAILS ?? '').split(/[,;\s]+/).map(semAspas).filter(Boolean)
const json = nome => { const t = String(process.env[nome] ?? '').trim().replace(/^'+|'+$/g, ''); if (!t) return null; try { return JSON.parse(t) } catch { console.error(`${nome} não é um JSON válido`); return null } }
const firebase = [json('FIREBASE_CONTA'), json('FIREBASE_APP')], push = criarPush(...firebase)
console.log(push ? 'Avisos na hora: ligados (Firebase)' : firebase.some(Boolean) ? 'Avisos na hora: desligados. Confira FIREBASE_CONTA e FIREBASE_APP: os dois precisam ser do mesmo projeto, com o app app.chua.basquete' : 'Avisos na hora: desligados (faltam FIREBASE_CONTA e FIREBASE_APP)')
const endereco = (semAspas(process.env.URL_PUBLICA) || 'https://dominios-chua-api.ijtffp.easypanel.host').replace(/\/+$/, '')
const identidade = criarIdentidade({ clientes: { google: semAspas(process.env.GOOGLE_CLIENT_ID), apple: semAspas(process.env.APPLE_SERVICE_ID) }, url: endereco })
const correio = criarCorreio({ servidor: semAspas(process.env.SMTP_SERVIDOR), porta: semAspas(process.env.SMTP_PORTA), usuario: semAspas(process.env.SMTP_USUARIO), senha: semAspas(process.env.SMTP_SENHA), remetente: semAspas(process.env.SMTP_REMETENTE) })
if (correio) correio.conferir().then(() => console.log('E-mail: ligado e a senha funciona'), e => console.error('E-mail: configurado, mas não funcionou.', e.message))
else console.log('E-mail: desligado (faltam SMTP_SERVIDOR, SMTP_USUARIO e SMTP_SENHA). Sem ele não há confirmação de e-mail nem "Esqueci a senha"')
const app = criarApp(db, { greennSegredo, greennPlanos, greennLinks, masters, push, senhaVazada, identidade, correio, endereco, saldo: saldoDoBrevo(semAspas(process.env.BREVO_CHAVE_API)) })
console.log(`Entrar com Google: ${identidade.ligado('google') ? 'ligado' : 'desligado (GOOGLE_CLIENT_ID)'}. Com Apple: ${identidade.ligado('apple') ? 'ligado' : 'desligado (APPLE_SERVICE_ID)'}`)
console.log(masters.length ? `Master: ${masters.map(e => e.replace(/^(.).*(@.*)$/, '$1***$2')).join(', ')}` : 'Master: nenhum e-mail em MASTER_EMAILS')
console.log(greennSegredo.length >= 16 ? `Greenn: ligada, ${Object.keys(greennPlanos).length} produto(s)` : 'Greenn: desligada (GREENN_SEGREDO precisa de 16 caracteres ou mais)')
try { await app.prepararMaster(semAspas(process.env.MASTER_SENHA)) } catch (e) { console.error('MASTER_SENHA não usada:', e.message) }
try { const n = await app.mastersSemConta(); if (n) console.log(`Master: ${n} e-mail(s) sem conta. Coloque o e-mail em primeiro em MASTER_EMAILS, defina MASTER_SENHA e faça o Deploy`) } catch (e) { console.error('masters:', e.message) }
const limpar = () => app.limpar().catch(e => console.error('limpeza:', e.message))
limpar(); setInterval(limpar, 86_400_000).unref()
// Todo dia às 6h de Brasília: avisa por e-mail quem está com o plano vencendo ou vencido.
const varrer = () => app.varreduraDoDia().catch(e => console.error('vencimentos:', e.message))
setTimeout(varrer, 30_000).unref(); setInterval(varrer, 5 * 60_000).unref()
// Mensagens automáticas: confere as regras a cada 5 minutos e envia para quem chegou no dia.
const automaticas = () => app.enviarRegras().catch(e => console.error('mensagens automáticas:', e.message))
setTimeout(automaticas, 45_000).unref(); setInterval(automaticas, 5 * 60_000).unref()
// E-mails das mensagens: a cada minuto sai o que cabe no plano do provedor.
const emails = () => app.enviarEmails().catch(e => console.error('fila de e-mail:', e.message))
setTimeout(emails, 20_000).unref(); setInterval(emails, 60_000).unref()
// Preços da lojinha: relidos na página de cada produto a cada 6 horas.
setTimeout(app.relerLoja, 60_000).unref(); setInterval(app.relerLoja, 6 * 3600_000).unref()
// Parcelamento do Pro Anual: relido no checkout da Greenn a cada 10 minutos.
app.relerParcelas(); setInterval(app.relerParcelas, 10 * 60_000).unref()
const porta = Number(process.env.PORT || 3000)
app.listen(porta, () => console.log(`LABS Mais Basquete servidor na porta ${porta}`))
