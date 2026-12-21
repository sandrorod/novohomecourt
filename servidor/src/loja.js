// Lojinha: produtos com link de parceiro, separados por categoria. O master cadastra no painel; o app mostra.
// Nome, imagem e preço podem vir da própria página do produto, e o preço é relido de tempos em tempos.
import https from 'node:https'
import dns from 'node:dns'
import net from 'node:net'
import zlib from 'node:zlib'
import { medidas, cabeNaTela, semRastro } from './midia.js'
import { anexoConfere } from './regras.js'

export const LOJA = { nome: 80, categoria: 40, link: 600, pagina: 3_000_000, imagem: 1_200_000, ladoImagem: 2400, redirecionamentos: 5, espera: 10_000, releitura: 6 * 3600_000 }
const IMAGENS = ['image/jpeg', 'image/png', 'image/webp']
// Várias lojas (a Shopee, por exemplo) só mostram nome e foto do produto para quem se apresenta como navegador.
const NAVEGADOR = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36'

/** Endereço da rede interna, do próprio servidor ou reservado: a lojinha nunca busca nada lá. */
export function enderecoInterno(ip) {
  if (net.isIPv4(ip)) {
    const [a, b] = ip.split('.').map(Number)
    return a === 0 || a === 10 || a === 127 || a >= 224 || (a === 100 && b >= 64 && b <= 127) || (a === 169 && b === 254) || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168) || (a === 192 && b === 0) || (a === 198 && (b === 18 || b === 19))
  }
  const v = ip.toLowerCase()
  if (v.startsWith('::ffff:')) return enderecoInterno(v.slice(7))
  return v === '::' || v === '::1' || /^f[cd]/.test(v) || /^fe[89ab]/.test(v) || v.startsWith('ff') || v.startsWith('64:ff9b') || v.startsWith('2001:db8')
}

/** Link aceito: https, sem usuário e senha na frente, porta padrão, nome de site (não número de IP). */
export function linkOk(texto) {
  let u; try { u = new URL(String(texto ?? '').trim()) } catch { return null }
  if (u.protocol !== 'https:' || u.username || u.password || (u.port && u.port !== '443') || net.isIP(u.hostname.replace(/^\[|\]$/g, '')) || !u.hostname.includes('.') || u.href.length > LOJA.link) return null
  return u
}

// Confere o endereço na hora de conectar (não antes), para o nome não trocar de IP no meio do caminho.
function procurar(host, opcoes, cb) {
  dns.lookup(host, { all: true }, (e, l) => {
    if (e) return cb(e)
    if (!l.length || l.some(x => enderecoInterno(x.address))) return cb(Object.assign(new Error('endereço interno'), { code: 'EINTERNO' }))
    opcoes?.all ? cb(null, l) : cb(null, l[0].address, l[0].family)
  })
}

/** Busca um endereço público por https, seguindo poucos redirecionamentos e lendo no máximo [max] bytes. */
export async function buscar(endereco, max, aceita = () => true) {
  let u = linkOk(endereco); if (!u) throw new Error('link inválido')
  for (let i = 0; i <= LOJA.redirecionamentos; i++) {
    const r = await new Promise((ok, erro) => {
      const req = https.get(u, { lookup: procurar, timeout: LOJA.espera, headers: { 'user-agent': NAVEGADOR, accept: 'text/html,application/xhtml+xml,image/avif,image/webp,image/*;q=0.8,*/*;q=0.5', 'accept-language': 'pt-BR,pt;q=0.9', 'accept-encoding': 'gzip, deflate, br' } }, res => {
        if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location) { res.resume(); return ok({ ir: res.headers.location }) }
        if (res.statusCode !== 200) { res.resume(); return erro(new Error(`a loja respondeu ${res.statusCode}`)) }
        const tipo = String(res.headers['content-type'] ?? '').split(';')[0].trim().toLowerCase()
        if (!aceita(tipo)) { res.resume(); return erro(new Error(`tipo ${tipo || 'desconhecido'}`)) }
        const z = { gzip: zlib.createGunzip, deflate: zlib.createInflate, br: zlib.createBrotliDecompress }[String(res.headers['content-encoding'] ?? '').trim()]
        const fluxo = z ? res.pipe(z()) : res; const partes = []; let n = 0, fim = false
        const acabar = () => { if (fim) return; fim = true; ok({ tipo, dados: Buffer.concat(partes), url: u.href }) }
        fluxo.on('data', b => { if (fim) return; partes.push(b); n += b.length; if (n >= max) { acabar(); req.destroy() } })
        fluxo.on('end', acabar); fluxo.on('error', e => fim ? null : (fim = true, erro(e)))
      })
      req.on('timeout', () => req.destroy(new Error('a loja demorou para responder')))
      req.on('error', e => erro(e.code === 'EINTERNO' ? new Error('link não aceito') : e))
    })
    if (!r.ir) return r
    u = linkOk(new URL(r.ir, u).href); if (!u) throw new Error('a loja mandou para um link não aceito')
  }
  throw new Error('redirecionamentos demais')
}

const ENTIDADES = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ' }
const texto = s => String(s ?? '').replace(/&(#x[\da-f]+|#\d+|\w+);/gi, (t, c) => c[0] === '#' ? String.fromCodePoint(parseInt(c[1].toLowerCase() === 'x' ? c.slice(2) : c.slice(1), c[1].toLowerCase() === 'x' ? 16 : 10) || 32) : ENTIDADES[c.toLowerCase()] ?? t).replace(/\s+/g, ' ').trim()

/** "1.299,90", "1299.90", "R$ 49,9" ou 1299.9 viram centavos. */
export function centavos(v) {
  if (typeof v === 'number') return Number.isFinite(v) && v > 0 ? Math.round(v * 100) : null
  let s = String(v ?? '').replace(/[^\d.,]/g, ''); if (!s) return null
  const p = s.lastIndexOf('.'), c = s.lastIndexOf(',')
  if (p >= 0 && c >= 0) s = p > c ? s.replace(/,/g, '') : s.replace(/\./g, '').replace(',', '.')
  else if (c >= 0) s = s.replace(/\./g, '').replace(',', '.')
  else if (p >= 0 && s.length - p - 1 === 3 && s.split('.').length >= 2) s = s.replace(/\./g, '')
  const n = Number(s); return Number.isFinite(n) && n > 0 && n < 10_000_000 ? Math.round(n * 100) : null
}

/** Nome longo cortado no fim de uma palavra, sem deixar barra ou traço solto no fim. */
const cortar = t => { t = String(t ?? '').replace(/\s+/g, ' ').trim(); if (t.length <= LOJA.nome) return t; const c = t.slice(0, LOJA.nome + 1); return c.slice(0, Math.max(c.lastIndexOf(' '), 40)).replace(/[\s/|,;:–—-]+$/, '') }
const hostDe = base => { try { return new URL(base).hostname.toLowerCase() } catch { return '' } }

/** Tira do título o nome da loja no fim ("Bola oficial | Shopee Brasil" vira "Bola oficial"). */
export function semSite(t, site, base) {
  const nome = String(t ?? '').replace(/\s+/g, ' ').trim(), m = nome.match(/^(.{6,}?)\s+[|–—-]\s+([^|–—]{2,40})$/)
  if (!m) return nome
  const marca = hostDe(base).replace(/^(www|m|br)\./, '').split('.')[0], fim = m[2].toLowerCase()
  return (marca && fim.includes(marca)) || (site && fim.includes(String(site).toLowerCase())) ? m[1].trim() : nome
}

/** Link curto que abre o produto por script (o br.shp.ee da Shopee) ou por meta refresh: para onde ele leva. */
export function proximoLink(html, base) {
  const h = String(html).slice(0, 200_000)
  const v = (h.match(/httpUrl\s*:\s*"((?:[^"\\]|\\.)+)"/) ?? [])[1] ?? (h.match(/<meta[^>]+http-equiv=["']refresh["'][^>]*content=["'][^"']*url=([^"'>\s]+)/i) ?? [])[1]
  if (!v) return null
  try { return linkOk(new URL(JSON.parse(`"${v.replace(/"/g, '\\"')}"`), base).href)?.href ?? null } catch { return null }
}

/** Nome, imagem e preço que a página do produto declara (dados estruturados primeiro, depois as etiquetas meta). */
export function lerPagina(html, base) {
  const h = String(html).slice(0, LOJA.pagina), achado = { nome: null, imagem: null, preco: null }
  const url = v => { try { const u = new URL(texto(v), base); return u.protocol === 'https:' ? u.href : null } catch { return null } }
  const visitar = o => {
    if (!o || typeof o !== 'object') return
    if (Array.isArray(o)) return o.forEach(visitar)
    const tipo = [].concat(o['@type'] ?? []).map(String)
    if (tipo.some(t => /product/i.test(t)) || o.offers) {
      achado.nome ??= o.name ? cortar(texto(o.name)) : null
      const im = [].concat(o.image ?? [])[0]; achado.imagem ??= im ? url(typeof im === 'object' ? im.url ?? im.contentUrl : im) : null
      for (const of of [].concat(o.offers ?? [])) achado.preco ??= centavos(of?.price ?? of?.lowPrice ?? of?.priceSpecification?.price ?? [].concat(of?.priceSpecification ?? [])[0]?.price)
    }
    for (const k of ['@graph', 'mainEntity', 'itemListElement', 'item']) if (o[k]) visitar(o[k])
  }
  for (const [, j] of h.matchAll(/<script[^>]+application\/ld\+json[^>]*>([\s\S]*?)<\/script>/gi)) { try { visitar(JSON.parse(j.trim())) } catch {} }
  const metas = {}
  for (const [t] of h.matchAll(/<meta\b[^>]*>/gi)) {
    const k = (t.match(/\b(?:property|name|itemprop)\s*=\s*["']([^"']+)["']/i) ?? [])[1]?.toLowerCase(), v = (t.match(/\bcontent\s*=\s*["']([^"']*)["']/i) ?? [])[1]
    if (k && v != null && !(k in metas)) metas[k] = v
  }
  achado.nome ??= cortar(semSite(texto(metas['og:title'] ?? metas['twitter:title'] ?? (h.match(/<title[^>]*>([^<]*)<\/title>/i) ?? [])[1] ?? ''), metas['og:site_name'], base)) || null
  achado.imagem ??= url(metas['og:image:secure_url'] ?? metas['og:image'] ?? metas['twitter:image'] ?? '')
  // Shopee: o preço vem nos dados da página multiplicado por 100 000 (quando ela mostra; para visitante às vezes vem vazio).
  if (/(^|\.)shopee\./.test(hostDe(base))) achado.preco ??= (n => n ? Math.round(n / 1000) : null)(Number((h.match(/"price_min":(\d{6,})/) ?? h.match(/"price":(\d{6,})/) ?? [])[1]))
  achado.preco ??= centavos(metas['product:price:amount'] ?? metas['og:price:amount'] ?? metas['price'] ?? metas['twitter:data1'] ?? (h.match(/itemprop=["']price["'][^>]*content=["']([^"']+)["']/i) ?? [])[1])
  return achado
}

/** Lê o produto no link: nome, preço e a imagem já baixada (se for imagem aceita e de tamanho razoável). */
export async function lerLink(link) {
  const html = t => t === 'text/html' || t === 'application/xhtml+xml'
  let p = await buscar(link, LOJA.pagina, html)
  const outro = proximoLink(p.dados.toString('utf8'), p.url)
  if (outro && outro !== p.url) p = await buscar(outro, LOJA.pagina, html)
  const d = lerPagina(p.dados.toString('utf8'), p.url); let imagem = null
  if (d.imagem) try {
    const i = await buscar(d.imagem, LOJA.imagem + 1, t => IMAGENS.includes(t))
    if (i.dados.length <= LOJA.imagem && anexoConfere(i.tipo, i.dados) && cabeNaTela(medidas(i.tipo, i.dados), LOJA.ladoImagem)) imagem = { tipo: i.tipo, dados: semRastro(i.tipo, i.dados) }
  } catch {}
  return { nome: d.nome, preco: d.preco, imagem }
}

/** Rotas da lojinha: /loja para o app, /lps/loja (pelo painel) para o master. */
export function rotasLoja({ app, painel, q, um, master, rota, anotar, agora, Erro, barra, ipDe, ler }) {
  ler ??= lerLink
  const n = v => v == null ? null : Number(v)
  const produto = r => ({ id: r.id, categoria_id: r.categoria_id, nome: r.nome, preco: n(r.preco), preco_em: n(r.preco_em), auto: r.auto, ativo: r.ativo, imagem_em: n(r.imagem_em), loja: (() => { try { return new URL(r.link).hostname.replace(/^www\./, '') } catch { return '' } })(), ordem: r.ordem })
  const categorias = () => q('SELECT id, nome, ordem FROM chua_loja_categorias ORDER BY ordem, nome')
  const nome = (v, max) => String(v ?? '').replace(/\s+/g, ' ').trim().slice(0, max)

  // ---------- app: produtos ativos, a imagem e o clique (conta e manda para a loja)
  app.get('/loja', rota(async (_req, res) => {
    const ps = (await q('SELECT * FROM chua_loja_produtos WHERE ativo=true ORDER BY ordem, nome')).map(produto).map(({ auto, ativo, ...p }) => p)
    const usadas = new Set(ps.map(p => p.categoria_id))
    res.json({ categorias: (await categorias()).filter(c => usadas.has(c.id)), produtos: ps })
  }))
  app.get('/loja/imagens/:id', rota(async (req, res) => {
    const r = await um('SELECT imagem_tipo, imagem FROM chua_loja_produtos WHERE id=$1 AND imagem IS NOT NULL', [parseInt(req.params.id) || 0])
    if (!r) throw new Erro(404, 'sem_imagem', 'Sem imagem')
    const b = Buffer.from(r.imagem, 'base64'); res.type(r.imagem_tipo).set({ 'Content-Length': String(b.length), 'Cache-Control': 'public, max-age=86400' }).end(b)
  }))
  app.get('/loja/ir/:id', rota(async (req, res) => {
    const r = await um('SELECT id, link FROM chua_loja_produtos WHERE id=$1 AND ativo=true', [parseInt(req.params.id) || 0])
    if (!r || !linkOk(r.link)) throw new Erro(404, 'sem_produto', 'Produto não encontrado')
    try { barra(`loja:${ipDe(req)}:${r.id}`, 1, 60_000); await q('UPDATE chua_loja_produtos SET cliques=cliques+1 WHERE id=$1', [r.id]) } catch {} // um clique por minuto de cada lugar
    res.redirect(302, r.link)
  }))

  // ---------- painel
  painel.get('/loja', master(async (_req, res) => {
    const ps = (await q('SELECT * FROM chua_loja_produtos ORDER BY ordem, nome')).map(r => ({ ...produto(r), link: r.link, cliques: r.cliques, leitura: r.leitura }))
    res.json({ categorias: await categorias(), produtos: ps })
  }))
  painel.post('/loja/categorias', master(async (req, res) => {
    const t = nome(req.body?.nome, LOJA.categoria); if (!t) throw new Erro(400, 'sem_nome', 'Dê um nome à categoria')
    if (await um('SELECT id FROM chua_loja_categorias WHERE lower(nome)=lower($1)', [t])) throw new Erro(409, 'categoria_existe', 'Já existe uma categoria com esse nome')
    const o = Number((await um('SELECT COALESCE(MAX(ordem), 0) AS m FROM chua_loja_categorias')).m) + 1
    const c = await um('INSERT INTO chua_loja_categorias(nome, ordem) VALUES($1,$2) RETURNING id, nome, ordem', [t, o]); await anotar(req, `loja: criou categoria ${c.id}`); res.status(201).json(c)
  }))
  painel.patch('/loja/categorias/:id', master(async (req, res) => {
    const c = await um('SELECT * FROM chua_loja_categorias WHERE id=$1', [parseInt(req.params.id) || 0]); if (!c) throw new Erro(404, 'sem_categoria', 'Categoria não encontrada')
    const t = req.body?.nome === undefined ? c.nome : nome(req.body.nome, LOJA.categoria); if (!t) throw new Erro(400, 'sem_nome', 'Dê um nome à categoria')
    if (await um('SELECT id FROM chua_loja_categorias WHERE lower(nome)=lower($1) AND id<>$2', [t, c.id])) throw new Erro(409, 'categoria_existe', 'Já existe uma categoria com esse nome')
    const o = Number.isInteger(req.body?.ordem) ? req.body.ordem : c.ordem
    await q('UPDATE chua_loja_categorias SET nome=$2, ordem=$3 WHERE id=$1', [c.id, t, o]); await anotar(req, `loja: mudou categoria ${c.id}`); res.json({ id: c.id, nome: t, ordem: o })
  }))
  painel.delete('/loja/categorias/:id', master(async (req, res) => {
    const id = parseInt(req.params.id) || 0
    if (await um('SELECT id FROM chua_loja_produtos WHERE categoria_id=$1 LIMIT 1', [id])) throw new Erro(409, 'categoria_com_produtos', 'Tire ou mude os produtos desta categoria antes de apagá-la')
    await q('DELETE FROM chua_loja_categorias WHERE id=$1', [id]); await anotar(req, `loja: apagou categoria ${id}`); res.json({ ok: true })
  }))
  // Ler o link sem salvar: o master confere nome, preço e imagem antes de cadastrar.
  painel.post('/loja/ler', master(async (req, res) => {
    barra(`lerloja:${req.master}`, 30, 10 * 60_000)
    if (!linkOk(req.body?.link)) throw new Erro(400, 'link_invalido', 'Use um link completo, começando com https://')
    let d; try { d = await ler(String(req.body.link).trim()) } catch (e) { throw new Erro(422, 'link_sem_dados', `Não deu para ler a página (${e.message}). Preencha à mão.`) }
    res.json({ nome: d.nome, preco: d.preco, imagem: d.imagem ? { tipo: d.imagem.tipo, dados: d.imagem.dados.toString('base64') } : null })
  }))
  const campos = async (b, antes = {}) => {
    const link = b.link === undefined ? antes.link : linkOk(b.link)?.href; if (!link) throw new Erro(400, 'link_invalido', 'Use um link completo, começando com https://')
    const t = b.nome === undefined ? antes.nome : nome(b.nome, LOJA.nome); if (!t) throw new Erro(400, 'sem_nome', 'Dê um nome ao produto')
    const cat = b.categoria_id === undefined ? antes.categoria_id : parseInt(b.categoria_id) || 0
    if (!(await um('SELECT id FROM chua_loja_categorias WHERE id=$1', [cat]))) throw new Erro(400, 'sem_categoria', 'Escolha a categoria')
    const preco = b.preco === undefined ? n(antes.preco) : b.preco === null || b.preco === '' ? null : centavos(b.preco)
    if (b.preco != null && b.preco !== '' && preco == null) throw new Erro(400, 'preco_invalido', 'Confira o preço')
    return { link, nome: t, categoria_id: cat, preco, auto: b.auto === undefined ? antes.auto ?? true : !!b.auto, ativo: b.ativo === undefined ? antes.ativo ?? true : !!b.ativo, ordem: Number.isInteger(b.ordem) ? b.ordem : antes.ordem ?? 0 }
  }
  // A imagem vem do painel em base64 (escolhida pelo master e já reduzida, ou a lida do link).
  const imagemDe = im => {
    if (im == null) return undefined
    if (im === false) return null
    const tipo = String(im.tipo ?? ''), b = Buffer.from(String(im.dados ?? ''), 'base64')
    if (!IMAGENS.includes(tipo) || !b.length || b.length > LOJA.imagem || !anexoConfere(tipo, b) || !cabeNaTela(medidas(tipo, b), LOJA.ladoImagem)) throw new Erro(400, 'imagem_invalida', 'Use uma imagem JPG, PNG ou WebP de até 1,2 MB')
    return { tipo, dados: semRastro(tipo, b).toString('base64') }
  }
  painel.post('/loja/produtos', master(async (req, res) => {
    const c = await campos(req.body ?? {}), im = imagemDe(req.body?.imagem), t = agora()
    const r = await um('INSERT INTO chua_loja_produtos(categoria_id, nome, link, preco, preco_em, auto, ativo, ordem, imagem_tipo, imagem, imagem_em, cliques, criado_em) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,0,$12) RETURNING *',
      [c.categoria_id, c.nome, c.link, c.preco, c.preco == null ? null : t, c.auto, c.ativo, c.ordem, im?.tipo ?? null, im?.dados ?? null, im ? t : null, t])
    await anotar(req, `loja: cadastrou produto ${r.id}`); res.status(201).json({ ...produto(r), link: r.link, cliques: 0 })
  }))
  painel.patch('/loja/produtos/:id', master(async (req, res) => {
    const a = await um('SELECT * FROM chua_loja_produtos WHERE id=$1', [parseInt(req.params.id) || 0]); if (!a) throw new Erro(404, 'sem_produto', 'Produto não encontrado')
    const c = await campos(req.body ?? {}, a), im = imagemDe(req.body?.imagem), t = agora()
    const precoEm = c.preco === n(a.preco) ? a.preco_em : c.preco == null ? null : t
    const r = await um('UPDATE chua_loja_produtos SET categoria_id=$2, nome=$3, link=$4, preco=$5, preco_em=$6, auto=$7, ativo=$8, ordem=$9, imagem_tipo=$10, imagem=$11, imagem_em=$12 WHERE id=$1 RETURNING *',
      [a.id, c.categoria_id, c.nome, c.link, c.preco, precoEm, c.auto, c.ativo, c.ordem, im === undefined ? a.imagem_tipo : im?.tipo ?? null, im === undefined ? a.imagem : im?.dados ?? null, im === undefined ? a.imagem_em : im ? t : null])
    await anotar(req, `loja: mudou produto ${a.id}`); res.json({ ...produto(r), link: r.link, cliques: r.cliques, leitura: r.leitura })
  }))
  painel.delete('/loja/produtos/:id', master(async (req, res) => {
    const id = parseInt(req.params.id) || 0; await q('DELETE FROM chua_loja_produtos WHERE id=$1', [id]); await anotar(req, `loja: apagou produto ${id}`); res.json({ ok: true })
  }))
  painel.get('/loja/produtos/:id/imagem', master(async (req, res) => {
    const r = await um('SELECT imagem_tipo, imagem FROM chua_loja_produtos WHERE id=$1 AND imagem IS NOT NULL', [parseInt(req.params.id) || 0]); if (!r) throw new Erro(404, 'sem_imagem', 'Sem imagem')
    const b = Buffer.from(r.imagem, 'base64'); res.type(r.imagem_tipo).set('Content-Length', String(b.length)).end(b)
  }))
  painel.post('/loja/produtos/:id/atualizar', master(async (req, res) => {
    barra(`lerloja:${req.master}`, 30, 10 * 60_000)
    const a = await um('SELECT id FROM chua_loja_produtos WHERE id=$1', [parseInt(req.params.id) || 0]); if (!a) throw new Erro(404, 'sem_produto', 'Produto não encontrado')
    await atualizar(a.id, true); const r = await um('SELECT * FROM chua_loja_produtos WHERE id=$1', [a.id]); res.json({ ...produto(r), link: r.link, cliques: r.cliques, leitura: r.leitura })
  }))

  /** Relê o preço de um produto (e a imagem, se ele não tem). Erro de leitura fica anotado e o preço de antes continua. */
  async function atualizar(id, forcar = false) {
    const p = await um('SELECT id, link, preco, imagem, auto FROM chua_loja_produtos WHERE id=$1', [id]); if (!p || (!p.auto && !forcar)) return
    try {
      const d = await ler(p.link), t = agora()
      if (d.preco != null) await q('UPDATE chua_loja_produtos SET preco=$2, preco_em=$3, leitura=$4 WHERE id=$1', [p.id, d.preco, t, 'ok'])
      else await q('UPDATE chua_loja_produtos SET leitura=$2 WHERE id=$1', [p.id, 'a página não mostrou o preço'])
      if (!p.imagem && d.imagem) await q('UPDATE chua_loja_produtos SET imagem_tipo=$2, imagem=$3, imagem_em=$4 WHERE id=$1', [p.id, d.imagem.tipo, d.imagem.dados.toString('base64'), t])
    } catch (e) { await q('UPDATE chua_loja_produtos SET leitura=$2 WHERE id=$1', [p.id, String(e.message).slice(0, 120)]) }
  }
  /** Chamado de tempos em tempos: relê os preços mais antigos, um por vez, sem pressa. */
  return async () => {
    const velhos = await q('SELECT id FROM chua_loja_produtos WHERE auto=true AND ativo=true AND (preco_em IS NULL OR preco_em<$1) ORDER BY COALESCE(preco_em, 0) LIMIT 200', [agora() - LOJA.releitura + 60_000])
    for (const { id } of velhos) await atualizar(id)
  }
}
