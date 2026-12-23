// Lojinha: produtos com link de parceiro, separados por categoria. O master cadastra no painel; o app mostra.
// Nome, imagem e preço podem vir da própria página do produto, e o preço é relido de tempos em tempos.
import https from 'node:https'
import dns from 'node:dns'
import net from 'node:net'
import zlib from 'node:zlib'
import crypto from 'node:crypto'
import { medidas, cabeNaTela, semRastro } from './midia.js'
import { anexoConfere } from './regras.js'

export const LOJA = { nome: 80, categoria: 40, descricao: 400, link: 2000, caminho: 8000, colado: 4000, pagina: 3_000_000, imagem: 1_200_000, ladoImagem: 2400, redirecionamentos: 8, espera: 10_000, releitura: 6 * 3600_000 }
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
export function linkOk(texto, max = LOJA.link) {
  let u; try { u = new URL(String(texto ?? '').trim()) } catch { return null }
  if (u.protocol !== 'https:' || u.username || u.password || (u.port && u.port !== '443') || net.isIP(u.hostname.replace(/^\[|\]$/g, '')) || !u.hostname.includes('.') || u.href.length > max) return null
  return u
}

/** O texto colado pode ser só o link, o link sem https:// ou a mensagem inteira do botão "Compartilhar" da loja. */
export function acharLink(texto) {
  const t = String(texto ?? '').slice(0, LOJA.colado).trim()
  const v = /^\S+$/.test(t) && !/^[a-z][a-z\d+.-]*:/i.test(t) ? `https://${t}` : (t.match(/https:\/\/[^\s"'<>]+/i) ?? [])[0]?.replace(/[.,;:!?)\]]+$/, '')
  return v ? linkOk(v)?.href ?? null : null
}

/** Nome e preço escritos em volta do link na mensagem de compartilhar ("Olha só: Bola X por R$ 99,90 https://…"). */
export function dadosDoTexto(texto) {
  const t = String(texto ?? '').slice(0, LOJA.colado).replace(/https?:\/\/\S+/gi, '\n'), preco = centavos((t.match(/R\$\s?(\d(?:[\d.,]*\d)?)/) ?? [])[1])
  const linhas = t.split('\n').map(l => l.replace(/\s+/g, ' ').replace(/^(d[êe] uma olhada em|confira|olha só|olha o que eu encontrei|veja|gostei desse produto e acho que você também vai gostar)\s*[:!,-]?\s*/i, '')
    .replace(/\s*(por|a partir de|de|-|–|:)?\s*R\$\s?\d.*$/i, '').replace(/\s*(compre|encontre|no|na) (na |no |agora )?(shopee|mercado livre|amazon|magalu|aliexpress)\b.*$/i, '').replace(/^[^\p{L}\d]+|[\s!:,;–-]+$/gu, '').trim())
  return { nome: cortar(linhas.find(l => l.length >= 8 && /\s/.test(l)) ?? '') || null, preco }
}

// Redes de afiliados que levam o endereço da loja dentro do próprio link: vai direto ao produto, sem contar clique falso.
const REDES = [
  [/(^|\.)awin1\.com$/, ['ued', 'p']], [/(^|\.)linksynergy\.com$/, ['murl', 'RD_PARM1']], [/(^|\.)(anrdoezrs\.net|dpbolvw\.net|jdoqocy\.com|tkqlhce\.com|kqzyfj\.com)$/, ['url']],
  [/(^|\.)(lomadee\.com|lmdee\.link|socialsoul\.com\.vc|afilio\.com\.br|zanox\.com|tradetracker\.net|admitad\.com|alitems\.\w+|prf\.hn|skimresources\.com|viglink\.com)$/, ['url', 'u', 'ulp', 'r', 'destination', 'link']],
  [/(^|\.)aliexpress\.com$/, ['dl_target_url']], [/(^|\.)(shopee\.com\.br|shope\.ee|shp\.ee)$/, ['origin_link']]]

/** O endereço da página do produto por trás de um link de afiliado ou de uma página de campanha. */
export function direto(u) {
  const h = u.hostname.toLowerCase()
  for (const [host, chaves] of REDES) if (host.test(h)) for (const k of chaves) { const v = linkOk(u.searchParams.get(k), LOJA.caminho); if (v && v.hostname !== h) return direto(v); if (v) { u = v; break } }
  if (/(^|\.)shopee\.com\.br$/.test(h)) {
    // Página de afiliado (opaanlp), link universal, "nome-i.loja.item" e afins: todas têm a loja e o item.
    const m = u.pathname.match(/^\/(?:universal-link\/)?(?:product|opaanlp|[\w.-]+)\/(\d{4,})\/(\d{4,})\/?$/) ?? u.pathname.match(/-i\.(\d+)\.(\d+)\/?$/)
    if (m) return new URL(`https://shopee.com.br/product/${m[1]}/${m[2]}`)
  }
  if (/(^|\.)aliexpress\.com$/.test(h) && !/\/item\//.test(u.pathname)) { const id = (u.searchParams.get('productIds') ?? '').match(/^\d{8,}/)?.[0]; if (id) return new URL(`https://pt.aliexpress.com/item/${id}.html`) }
  if (/(^|\.)amazon\.com(\.br)?$/.test(h)) { const a = u.pathname.match(/\/(?:dp|gp\/product|gp\/aw\/d|d)\/([A-Z0-9]{10})(?:\/|$)/); if (a) return new URL(`https://${u.hostname}/dp/${a[1]}`) }
  return u
}

/** Nome tirado do endereço ("/bola-de-basquete-wilson/p/123" vira "Bola de basquete wilson"), para loja que não deixa ler a página. */
export function nomeDoLink(endereco) {
  let u; try { u = new URL(endereco) } catch { return null }
  const partes = u.pathname.split('/').map(p => { try { return decodeURIComponent(p) } catch { return p } })
    .map(p => p.replace(/\.html?$/i, '').replace(/^MLB-?\d+-/i, '').replace(/-?_JM$/i, '').replace(/-i\.\d+\.\d+$/, '').replace(/(-[A-Z0-9]{2,}){1,4}$/, '').replace(/(-[\dA-Z]*\d{4,}[\dA-Z]*)+$/i, ''))
    .filter(p => /^[\p{L}\d]+([-_+ ][\p{L}\d.,%]+)+$/u.test(p) && /\p{L}{3}/u.test(p))
  const m = partes.sort((a, b) => b.length - a.length)[0]; if (!m || m.length < 8) return null
  const n = cortar(m.replace(/[-_+]+/g, ' ')); return n[0].toUpperCase() + n.slice(1)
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
  let u = linkOk(endereco, LOJA.caminho); if (!u) throw new Error('link inválido')
  const falha = (m, url) => Object.assign(new Error(m), { url })
  for (let i = 0; i <= LOJA.redirecionamentos; i++) {
    u = direto(u)
    const r = await new Promise((ok, erro) => {
      const req = https.get(u, { lookup: procurar, timeout: LOJA.espera, headers: { 'user-agent': NAVEGADOR, accept: 'text/html,application/xhtml+xml,image/webp,image/*;q=0.8,*/*;q=0.5', 'accept-language': 'pt-BR,pt;q=0.9', 'accept-encoding': 'gzip, deflate, br' } }, res => {
        if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location) { res.resume(); return ok({ ir: res.headers.location }) }
        if (res.statusCode !== 200) { res.resume(); return erro(falha(`a loja respondeu ${res.statusCode}`, u.href)) }
        const tipo = String(res.headers['content-type'] ?? '').split(';')[0].trim().toLowerCase()
        if (!aceita(tipo)) { res.resume(); return erro(new Error(`tipo ${tipo || 'desconhecido'}`)) }
        const z = { gzip: zlib.createGunzip, deflate: zlib.createInflate, br: zlib.createBrotliDecompress }[String(res.headers['content-encoding'] ?? '').trim()]
        const fluxo = z ? res.pipe(z()) : res; const partes = []; let n = 0, fim = false
        const acabar = () => { if (fim) return; fim = true; ok({ tipo, dados: Buffer.concat(partes), url: u.href }) }
        fluxo.on('data', b => { if (fim) return; partes.push(b); n += b.length; if (n >= max) { acabar(); req.destroy() } })
        fluxo.on('end', acabar); fluxo.on('error', e => fim ? null : (fim = true, erro(e)))
      })
      req.on('timeout', () => req.destroy(falha('a loja demorou para responder', u.href)))
      req.on('error', e => erro(e.code === 'EINTERNO' ? new Error('link não aceito') : e))
    })
    if (!r.ir) return r
    u = linkOk(new URL(r.ir.replace(/^http:/i, 'https:'), u).href, LOJA.caminho); if (!u) throw new Error('a loja mandou para um link não aceito')
  }
  throw new Error('redirecionamentos demais')
}

const ENTIDADES = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ' }
const texto = s => String(s ?? '').replace(/&(#x[\da-f]+|#\d+|\w+);/gi, (t, c) => c[0] === '#' ? String.fromCodePoint(parseInt(c[1].toLowerCase() === 'x' ? c.slice(2) : c.slice(1), c[1].toLowerCase() === 'x' ? 16 : 10) || 32) : ENTIDADES[c.toLowerCase()] ?? t).replace(/\s+/g, ' ').trim()

/** "1.299,90", "1299.90", "R$ 49,9" ou 1299.9 viram centavos. */
export function centavos(v) {
  if (typeof v === 'number') return Number.isFinite(v) && v > 0 ? Math.round(v * 100) : null
  if (/^\D*-\s*\d/.test(String(v ?? ''))) return null // preço negativo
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

// Título de página de entrada, de erro ou de verificação: não é o nome de produto nenhum.
const GENERICO = /^(shopee brasil|mercado li[bv]re|amazon\.com|magazine luiza|magalu$|access denied|acesso negado|aliexpress|just a moment|attention required|robot|captcha|p[áa]gina n[ãa]o encontrada|p[áa]gina de busca|perfil social|entrar|login|404|error|mkt single)/i

/** Descrição sem código, sem a frase pronta da loja e cortada no fim de uma palavra. */
export function resumo(v, nome) {
  let t = texto(texto(v).replace(/<[^<>]{0,300}>/g, ' ').replace(/\\[nr]/g, ' '))
  t = t.replace(/^Compre .{3,300}? na Shopee Brasil!\s*/i, '').replace(/^Olha o que eu encontrei!.*$/i, '').replace(/^Compre online .{3,300}? na Amazon\..*$/i, '').trim()
  if (nome && t.toLowerCase().startsWith(nome.toLowerCase())) t = t.slice(nome.length).replace(/^[\s.:|–-]+/, '')
  if (/^(encontre as melhores ofertas|confira as melhores ofertas|descubra a plataforma)/i.test(t) || t.length < 12) return null
  if (t.length <= LOJA.descricao) return t
  const c = t.slice(0, LOJA.descricao - 1); return c.slice(0, Math.max(c.lastIndexOf(' '), 200)).replace(/[\s,;:–-]+$/, '') + '…'
}

/** Link curto que abre o produto por script (o br.shp.ee da Shopee) ou por meta refresh: para onde ele leva. */
export function proximoLink(html, base) {
  const h = String(html).slice(0, 200_000)
  const v = (h.match(/httpUrl\s*:\s*"((?:[^"\\]|\\.)+)"/) ?? [])[1] ?? (h.match(/<meta[^>]+http-equiv=["']refresh["'][^>]*content=["'][^"']*url=([^"'>\s]+)/i) ?? [])[1]
    ?? (h.length < 20_000 ? (h.match(/location(?:\.href)?\s*(?:=|\.(?:replace|assign)\()\s*["'](https:[^"'\s]+)["']/) ?? [])[1] : null)
  if (!v) return null
  try { return linkOk(new URL(JSON.parse(`"${v.replace(/"/g, '\\"')}"`), base).href, LOJA.caminho)?.href ?? null } catch { return null }
}

/** Nome, imagem e preço que a página do produto declara (dados estruturados primeiro, depois as etiquetas meta). */
export function lerPagina(html, base) {
  const h = String(html).slice(0, LOJA.pagina), achado = { nome: null, imagem: null, preco: null, descricao: null }, casa = hostDe(base)
  const url = v => { try { const u = new URL(texto(v), base); return u.protocol === 'https:' ? u.href : null } catch { return null } }
  // Todas as fotos do produto que a página declara, na ordem em que aparecem, para o master escolher.
  const imagens = [], foto = v => { const u = v && url(typeof v === 'object' ? v.url ?? v.contentUrl ?? '' : v); if (u && !imagens.includes(u) && imagens.length < 12) imagens.push(u) }
  const visitar = o => {
    if (!o || typeof o !== 'object') return
    if (Array.isArray(o)) return o.forEach(visitar)
    const tipo = [].concat(o['@type'] ?? []).map(String)
    if (tipo.some(t => /product/i.test(t)) || o.offers) {
      achado.nome ??= o.name ? cortar(texto(o.name)) : null
      const im = [].concat(o.image ?? [])[0]; achado.imagem ??= im ? url(typeof im === 'object' ? im.url ?? im.contentUrl : im) : null
      for (const x of [].concat(o.image ?? [])) foto(x)
      achado.descricao ??= o.description ? String(o.description) : null
      for (const of of [].concat(o.offers ?? [])) achado.preco ??= centavos(of?.price ?? of?.lowPrice ?? of?.priceSpecification?.price ?? [].concat(of?.priceSpecification ?? [])[0]?.price)
    }
    for (const k of ['@graph', 'mainEntity']) // listas ficam de fora: são outros produtos da página
      if (o[k]) visitar(o[k])
  }
  // Na página de afiliado do Mercado Livre os dados estruturados são de outros produtos; o divulgado está nas etiquetas.
  const social = /(^|\.)mercadoli[bv]re\./.test(casa) && /^\/social\//.test(new URL(base).pathname)
  if (!social) for (const [, j] of h.matchAll(/<script[^>]+application\/ld\+json[^>]*>([\s\S]*?)<\/script>/gi)) { try { visitar(JSON.parse(j.trim())) } catch {} }
  const metas = {}
  for (const [t] of h.matchAll(/<meta\b[^>]*>/gi)) {
    const k = (t.match(/\b(?:property|name|itemprop)\s*=\s*["']([^"']+)["']/i) ?? [])[1]?.toLowerCase(), v = (t.match(/\bcontent\s*=\s*["']([^"']*)["']/i) ?? [])[1]
    if (k && v != null && !(k in metas)) metas[k] = v
  }
  // Vídeo da Shopee: o título é o de quem postou; o produto está na descrição, antes das hashtags.
  if (/^sv\.shopee\./.test(casa)) { const v = texto(metas['og:description']).split(/\s*\|\s*\d+ likes|#/)[0].replace(/[\s.]+$/, ''); achado.nome = cortar(v) || null; achado.descricao = ''; metas['og:title'] = metas['og:description'] = '' ; achado.imagem = url(metas['og:image'] ?? '') }
  // Amazon: não usa etiquetas; o nome está no título, a foto e o preço nos dados da compra.
  if (/(^|\.)amazon\./.test(casa)) {
    achado.nome ??= cortar(texto((h.match(/<title[^>]*>([^<]*)<\/title>/i) ?? [])[1]).replace(/^Amazon\.com(\.br)?\s*:\s*/i, '').replace(/\s*[|:]\s*Amazon\.com.*$/i, '')) || null
    achado.imagem ??= url((h.match(/data-a-hires="(https:[^"]+)"/) ?? h.match(/data-old-hires="(https:[^"]+)"/) ?? h.match(/"(?:hiRes|large)":"(https:[^"]+)"/) ?? [])[1] ?? '')
    achado.preco ??= centavos((h.match(/buying-options-price-data[^>]{0,80}>[^<]{0,200}?"priceAmount":([\d.]+)/) ?? [])[1] && Number(h.match(/buying-options-price-data[^>]{0,80}>[^<]{0,200}?"priceAmount":([\d.]+)/)[1]))
    const i = h.indexOf('id="feature-bullets"'); if (i > 0) achado.descricao ??= [...h.slice(i, i + 12_000).split('</ul>')[0].matchAll(/<span class="a-list-item">([^<]+)<\/span>/g)].map(m => texto(m[1]).replace(/[.;]$/, '')).filter(Boolean).join('. ')
  }
  achado.nome ??= cortar(semSite(texto(metas['og:title'] ?? metas['twitter:title'] ?? (h.match(/<title[^>]*>([^<]*)<\/title>/i) ?? [])[1] ?? ''), metas['og:site_name'], base)) || null
  if (social && metas['og:image']) metas['og:image'] = metas['og:image'].replace(/-[A-Z](\.\w+)$/, '-O$1') // foto maior que a miniatura
  achado.imagem ??= url(metas['og:image:secure_url'] ?? metas['og:image'] ?? metas['twitter:image'] ?? '')
  if (achado.imagem) imagens.unshift(...[achado.imagem].filter(u => !imagens.includes(u)))
  for (const [t] of h.matchAll(/<meta\b[^>]*>/gi)) if (/\b(?:property|name|itemprop)\s*=\s*["'](?:og:image(?::secure_url|:url)?|twitter:image(?::src)?|image)["']/i.test(t)) foto((t.match(/\bcontent\s*=\s*["']([^"']+)["']/i) ?? [])[1])
  for (const [, u] of h.matchAll(/<link\b[^>]*rel=["']image_src["'][^>]*href=["']([^"']+)["']/gi)) foto(u)
  for (const [, u] of h.matchAll(/data-(?:zoom(?:-image)?|old-hires|a-hires|large-img)\s*=\s*["'](https:[^"']+)["']/gi)) foto(u)
  if (/(^|\.)amazon\./.test(casa)) for (const [, u] of h.matchAll(/"hiRes":"(https:[^"]+)"/g)) foto(u)
  if (/(^|\.)shopee\./.test(casa)) for (const [, l] of h.matchAll(/"images":\[((?:"[\w-]{20,60}",?){1,12})\]/g)) for (const [, k] of l.matchAll(/"([\w-]+)"/g)) foto(`https://down-br.img.susercontent.com/file/${k}`)
  // Shopee: o preço vem nos dados da página multiplicado por 100 000 (quando ela mostra; para visitante às vezes vem vazio).
  if (/(^|\.)shopee\./.test(hostDe(base))) achado.preco ??= (n => n ? Math.round(n / 1000) : null)(Number((h.match(/"price_min":(\d{6,})/) ?? h.match(/"price":(\d{6,})/) ?? [])[1]))
  // Página de afiliado do Mercado Livre: "Nome do produto - R$ 607,05".
  const fim = achado.nome && texto(metas['og:title']).match(/^(.*?)\s+-\s+R\$\s?([\d.,]+)$/)
  if (fim) { achado.nome = cortar(fim[1]); achado.preco ??= centavos(fim[2]) }
  achado.preco ??= centavos(metas['product:price:amount'] ?? metas['og:price:amount'] ?? metas['price'] ?? metas['twitter:data1'] ?? (h.match(/itemprop=["']price["'][^>]*content=["']([^"']+)["']/i) ?? [])[1])
  // Qualquer loja: oferta em JSON dentro de outro script (dados da página, Next.js e parecidos).
  achado.preco ??= centavos((h.match(/"offers"\s*:\s*\{[^{}]{0,600}?"(?:price|lowPrice)"\s*:\s*"?(\d[\d.,]*)/) ?? [])[1])
  achado.preco ??= centavos((h.match(/<[^>]+itemprop=["']price["'][^>]*>\s*(?:R\$\s*)?(\d[\d.,]*)\s*</i) ?? [])[1])
  if (achado.nome && GENERICO.test(achado.nome)) return { nome: null, imagem: null, preco: null, descricao: null }
  achado.descricao = resumo(achado.descricao ?? metas['og:description'] ?? metas.description ?? '', achado.nome)
  achado.imagens = social ? [...new Set(imagens.map(u => u.replace(/-[A-Z](\.\w+)$/, '-O$1')))] : imagens // Mercado Livre: a foto grande no lugar da miniatura
  return achado
}

const LOJAS = [[/shopee\.|shp\.ee/, 'A Shopee'], [/mercadoli[bv]re\.|meli\.la/, 'O Mercado Livre'], [/amazon\.|amzn\./, 'A Amazon'], [/aliexpress\./, 'O AliExpress'], [/magazinevoce|magazineluiza|magalu/, 'A Magalu'], [/netshoes/, 'A Netshoes'], [/centauro/, 'A Centauro'], [/nike\./, 'A Nike'], [/casasbahia/, 'A Casas Bahia'], [/kabum/, 'A KaBuM']]
/** "A Shopee", "O Mercado Livre"... ou "A loja (site.com)". */
export function nomeDaLoja(url) { const h = hostDe(url); return (LOJAS.find(([r]) => r.test(h)) ?? [])[1] ?? `A loja (${h.replace(/^www\./, '') || 'link'})` }

// Mercado Livre: a página bloqueia leitura automática; a API oficial responde com a chave de um aplicativo do próprio master
// (developers.mercadolivre.com.br). Sem ML_CLIENT_ID e ML_CLIENT_SECRET no Easypanel, fica só o que dá para ler.
let chaveMl = null
async function tokenMl() {
  const id = process.env.ML_CLIENT_ID, segredo = process.env.ML_CLIENT_SECRET; if (!id || !segredo) return null
  if (chaveMl && chaveMl.ate > Date.now()) return chaveMl.token
  const r = await fetch('https://api.mercadolibre.com/oauth/token', { method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded', accept: 'application/json' }, body: new URLSearchParams({ grant_type: 'client_credentials', client_id: id, client_secret: segredo }), signal: AbortSignal.timeout(LOJA.espera) })
  const j = await r.json().catch(() => ({})); if (!r.ok || !j.access_token) throw new Error(`o Mercado Livre recusou a chave (${r.status})`)
  chaveMl = { token: j.access_token, ate: Date.now() + Math.max(60, (j.expires_in ?? 3600) - 300) * 1000 }; return chaveMl.token
}
/** Código do anúncio (MLB123…) ou do produto de catálogo (/p/MLB123…) no endereço do Mercado Livre. */
export function codigoMl(endereco) {
  let u; try { u = new URL(endereco) } catch { return null }
  if (!/(^|\.)mercadoli[bv]re\.com(\.br)?$/.test(u.hostname)) return null
  const t = decodeURIComponent(u.pathname + ' ' + [...u.searchParams.values()].join(' '))
  const cat = t.match(/\/p\/(MLB\d{5,})/i); if (cat) return { tipo: 'products', id: cat[1].toUpperCase() }
  const it = t.match(/\bMLB-?(\d{6,})/i); return it ? { tipo: 'items', id: `MLB${it[1]}` } : null
}
async function lerMl(endereco) {
  const c = codigoMl(endereco); if (!c) return null
  const token = await tokenMl(); if (!token) return null
  const get = async caminho => { const r = await fetch(`https://api.mercadolibre.com/${caminho}`, { headers: { authorization: `Bearer ${token}`, accept: 'application/json' }, signal: AbortSignal.timeout(LOJA.espera) }); return r.ok ? r.json() : null }
  const o = await get(`${c.tipo}/${c.id}`); if (!o) return null
  const fotos = (o.pictures ?? []).map(f => f.secure_url ?? f.url).filter(u => /^https:/.test(u ?? '')).slice(0, 12)
  const preco = c.tipo === 'items' ? o.price : o.buy_box_winner?.price
  const desc = c.tipo === 'items' ? (await get(`items/${c.id}/description`).catch(() => null))?.plain_text : o.short_description?.content
  return { nome: o.title ?? o.name ? cortar(texto(o.title ?? o.name)) : null, preco: centavos(preco), descricao: desc ? resumo(desc, o.title ?? o.name) : null, imagem: fotos[0] ?? null, imagens: fotos }
}

// Shopee: a página não mostra o preço para leitura automática. A API de afiliados (affiliate.shopee.com.br, menu Open API)
// mostra, com SHOPEE_APP_ID e SHOPEE_SECRET no Easypanel.
export function codigoShopee(endereco) { const m = String(endereco).match(/^https:\/\/shopee\.com\.br\/product\/(\d+)\/(\d+)/); return m ? { loja: m[1], item: m[2] } : null }
async function lerShopee(endereco) {
  const id = process.env.SHOPEE_APP_ID, segredo = process.env.SHOPEE_SECRET, c = codigoShopee(endereco); if (!id || !segredo || !c) return null
  const corpo = JSON.stringify({ query: `{productOfferV2(itemId:${Number(c.item)},shopId:${Number(c.loja)},limit:1){nodes{productName priceMin priceMax imageUrl}}}` })
  const t = Math.floor(Date.now() / 1000), assinatura = crypto.createHash('sha256').update(`${id}${t}${corpo}${segredo}`).digest('hex')
  const r = await fetch('https://open-api.affiliate.shopee.com.br/graphql', { method: 'POST', headers: { 'content-type': 'application/json', authorization: `SHA256 Credential=${id}, Timestamp=${t}, Signature=${assinatura}` }, body: corpo, signal: AbortSignal.timeout(LOJA.espera) })
  const j = await r.json().catch(() => ({})); if (!r.ok || j.errors?.length) throw new Error(`a Shopee recusou a chave (${j.errors?.[0]?.message ?? r.status})`)
  const n = j.data?.productOfferV2?.nodes?.[0]; if (!n) return null
  return { nome: n.productName ? cortar(texto(n.productName)) : null, preco: centavos(Number(n.priceMin ?? n.priceMax)), imagem: n.imageUrl ?? null }
}

/** Foto que o próprio link da Shopee carrega (image_ids=…): serve quando a página não abre para o servidor. */
export function fotoDoLink(endereco) {
  try { const u = new URL(endereco); if (!/(^|\.)shopee\.com\.br$/.test(u.hostname)) return null
    const id = (u.searchParams.get('image_ids') ?? '').split(',')[0].trim(); return /^[\w-]{10,80}$/.test(id) ? `https://down-br.img.susercontent.com/file/${id}` : null } catch { return null }
}

/** Vídeo da Shopee (sv.shopee.com.br): não diz qual é o produto nem o preço. Traz a legenda (sem as hashtags) e a capa. */
export function lerVideoShopee(html) {
  const m = String(html).match(/<script id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/); let v = null
  try { v = JSON.parse(m?.[1] ?? 'null')?.props?.pageProps?.mediaInfo?.video } catch {}
  const legenda = texto(String(v?.caption ?? '').replace(/#[\p{L}\p{N}_]+/gu, ' ')).replace(/[\s.,;:!-]+$/, '')
  return { nome: legenda ? cortar(legenda) : null, imagem: v?.watermarkCoverUrl ?? null, imagens: v?.watermarkCoverUrl ? [v.watermarkCoverUrl] : [], preco: null, descricao: null,
    aviso: 'Este é um link de vídeo da Shopee: o vídeo não diz qual produto é nem o preço. Trouxe a legenda e a capa. Para o produto certo, abra o produto no app da Shopee e toque em Compartilhar, Copiar link. Ou abra o produto no navegador e use o botão Enviar ao LABS.' }
}

/** Baixa uma foto de produto e confere: tipo de verdade, tamanho e medidas; tira os dados escondidos. */
async function baixarFoto(u) { try {
  const i = await buscar(u, LOJA.imagem + 1, t => IMAGENS.includes(t))
  if (i.dados.length <= LOJA.imagem && anexoConfere(i.tipo, i.dados) && cabeNaTela(medidas(i.tipo, i.dados), LOJA.ladoImagem)) return { tipo: i.tipo, dados: semRastro(i.tipo, i.dados) }
} catch {} return null }

/** Lê o produto no link: nome, descrição, preço e a imagem já baixada. Com [todas], baixa também as outras fotos da página. */
export async function lerLink(link, { todas = false } = {}) {
  const html = t => t === 'text/html' || t === 'application/xhtml+xml', nada = { nome: null, imagem: null, preco: null, descricao: null }
  const fechada = (url, e) => {
    const nome = /error|\/404/i.test(new URL(url).pathname) ? null : nomeDoLink(url); if (!nome) throw e
    return { ...nada, nome, aviso: `${nomeDaLoja(url)} não deixou o servidor ler a página (${e?.message ?? 'recusou'}). O nome veio do link. Para trazer foto e preço, abra o produto no seu navegador e use o botão Enviar ao LABS; ou coloque a foto e o preço à mão.` }
  }
  let p, d = nada, visto = new Set(), fim = link
  try {
    p = await buscar(link, LOJA.pagina, html)
    for (let i = 0; i < 3; i++) { // link curto que abre a loja por script, às vezes mais de um
      const outro = proximoLink(p.dados.toString('utf8'), p.url); if (!outro || visto.has(outro)) break
      visto.add(outro); p = await buscar(outro, LOJA.pagina, html)
    }
    fim = new URL(p.url).searchParams.get('go') ?? p.url
    if (/account-verification|\/(captcha|punish|verify)\b/i.test(new URL(p.url).pathname)) d = fechada(new URL(p.url).searchParams.get('go') ?? p.url, new Error(/mercadoli[bv]re/.test(p.url) ? 'o Mercado Livre pede verificação a qualquer leitura automática' : 'a loja pediu uma verificação'))
    else if (/^\/social\//.test(new URL(p.url).pathname)) {
      // Mercado Livre: quando o produto do link acabou, a página mostra outro a cada abertura. Só vale o que se repete.
      d = lerPagina(p.dados.toString('utf8'), p.url); const p2 = await buscar(p.url, LOJA.pagina, html), d2 = lerPagina(p2.dados.toString('utf8'), p2.url)
      if (!d.nome || d.nome !== d2.nome) d = { ...nada, aviso: 'Este link do Mercado Livre não leva mais a um produto certo: a cada abertura aparece um diferente. O anúncio deve ter acabado. Gere um link novo, na página do produto.' }
    } else if (/(^|\.)sv\.shopee\./.test(new URL(p.url).hostname)) d = lerVideoShopee(p.dados.toString('utf8'))
    else { d = lerPagina(p.dados.toString('utf8'), p.url); if (!d.nome) d = { ...fechada(p.url, new Error('a página não mostrou o produto')), imagem: d.imagem, preco: d.preco } }
  } catch (e) { if (!e.url) throw e; fim = e.url; d = fechada(e.url, e) }
  const doLink = fotoDoLink(link); if (doLink) d = { ...d, imagem: d.imagem ?? doLink, imagens: [...new Set([...(d.imagens ?? []), doLink])] }
  // Mercado Livre com a chave do aplicativo: a API traz nome, preço, descrição e as fotos, mesmo quando a página bloqueia.
  try { const m = await lerMl(fim); if (m?.nome) d = { ...m, nome: m.nome, preco: m.preco ?? d.preco } } catch (e) { if (d.aviso) d = { ...d, aviso: `${d.aviso} (${e.message})` } }
  try { const sp = await lerShopee(fim); if (sp?.preco != null) d = { ...d, nome: d.nome ?? sp.nome, preco: sp.preco, imagem: d.imagem ?? sp.imagem, imagens: [...new Set([...(d.imagens ?? []), sp.imagem].filter(Boolean))] } } catch (e) { d = { ...d, aviso: d.aviso ? `${d.aviso} (${e.message})` : `Preço não lido: ${e.message}.` } }
  const baixar = baixarFoto
  const lista = todas ? [...new Set([d.imagem, ...(d.imagens ?? [])].filter(Boolean))].slice(0, 10) : [d.imagem].filter(Boolean)
  let soma = 0; const imagens = (await Promise.all(lista.map(baixar))).filter(i => i && (soma += i.dados.length) <= 6_000_000) // a resposta ao painel fica leve
  return { nome: d.nome, preco: d.preco, descricao: d.descricao, imagem: imagens[0] ?? null, ...(todas ? { imagens } : {}), ...(d.aviso ? { aviso: d.aviso } : {}) }
}

/** Rotas da lojinha: /loja para o app, /lps/loja (pelo painel) para o master. */
export function rotasLoja({ app, painel, q, um, master, rota, anotar, agora, Erro, barra, ipDe, ler }) {
  ler ??= lerLink
  const n = v => v == null ? null : Number(v)
  const produto = r => ({ id: r.id, categoria_id: r.categoria_id, nome: r.nome, descricao: r.descricao || null, preco: n(r.preco), preco_em: n(r.preco_em), mostra_nome: r.mostra_nome, mostra_preco: r.mostra_preco, mostra_descricao: r.mostra_descricao, auto: r.auto, ativo: r.ativo, imagem_em: n(r.imagem_em), loja: (() => { try { return new URL(r.link).hostname.replace(/^www\./, '') } catch { return '' } })(), ordem: r.ordem })
  const categorias = () => q('SELECT id, nome, ordem FROM chua_loja_categorias ORDER BY ordem, nome')
  const nome = (v, max) => String(v ?? '').replace(/\s+/g, ' ').trim().slice(0, max)

  // ---------- app: produtos ativos, a imagem e o clique (conta e manda para a loja)
  app.get('/loja', rota(async (_req, res) => {
    const ps = (await q('SELECT * FROM chua_loja_produtos WHERE ativo=true ORDER BY ordem, nome')).map(produto).map(({ auto, ativo, mostra_nome, mostra_preco, mostra_descricao, ...p }) =>
      // O que o master escondeu nem sai do servidor. Nome vazio, e não nulo, por causa das versões antigas do app.
      ({ ...p, nome: mostra_nome ? p.nome : '', preco: mostra_preco ? p.preco : null, preco_em: mostra_preco ? p.preco_em : null, descricao: mostra_descricao ? p.descricao : null }))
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
    const colado = String(req.body?.link ?? ''), link = acharLink(colado)
    if (!link) throw new Erro(400, 'link_invalido', 'Não achei um link aí. Cole o link do produto ou a mensagem de compartilhar da loja.')
    const t = dadosDoTexto(colado); let d
    try { d = await ler(link, { todas: true }) } catch (e) {
      if (!t.nome && t.preco == null) throw new Erro(422, 'link_sem_dados', `Não deu para ler esta página (${e.message}). O link vale mesmo assim: escreva o nome, o preço e escolha a foto. Se a loja tiver o botão Compartilhar, cole aqui a mensagem inteira.`)
      d = { nome: null, preco: null, imagem: null, aviso: 'A loja não deixou ler a página. Usei o que estava na mensagem colada; falta a foto.' }
    }
    // O nome da mensagem só vale quando a página não disse o nome dela; o preço também.
    const doLink = d.aviso && t.nome
    res.json({ link, nome: doLink ? t.nome : d.nome ?? t.nome, preco: d.preco ?? t.preco, descricao: d.descricao ?? null, aviso: d.aviso ?? null, imagem: d.imagem ? { tipo: d.imagem.tipo, dados: d.imagem.dados.toString('base64') } : null,
      imagens: (d.imagens ?? (d.imagem ? [d.imagem] : [])).map(i => ({ tipo: i.tipo, dados: i.dados.toString('base64') })) })
  }))
  // Botão Enviar ao LABS: o navegador do master mandou os endereços das fotos; o servidor baixa e confere cada uma.
  painel.post('/loja/fotos', master(async (req, res) => {
    barra(`lerloja:${req.master}`, 30, 10 * 60_000)
    const urls = [...new Set((Array.isArray(req.body?.urls) ? req.body.urls : []).map(u => linkOk(String(u), LOJA.link)?.href).filter(Boolean))].slice(0, 10)
    let soma = 0; const fotos = (await Promise.all(urls.map(baixarFoto))).filter(i => i && (soma += i.dados.length) <= 6_000_000)
    res.json({ imagens: fotos.map(i => ({ tipo: i.tipo, dados: i.dados.toString('base64') })) })
  }))
  const campos = async (b, antes = {}) => {
    const link = b.link === undefined ? antes.link : acharLink(b.link); if (!link) throw new Erro(400, 'link_invalido', 'Use um link completo, começando com https://')
    const t = b.nome === undefined ? antes.nome : nome(b.nome, LOJA.nome); if (!t) throw new Erro(400, 'sem_nome', 'Dê um nome ao produto')
    const cat = b.categoria_id === undefined ? antes.categoria_id : parseInt(b.categoria_id) || 0
    if (!(await um('SELECT id FROM chua_loja_categorias WHERE id=$1', [cat]))) throw new Erro(400, 'sem_categoria', 'Escolha a categoria')
    const preco = b.preco === undefined ? n(antes.preco) : b.preco === null || b.preco === '' ? null : centavos(b.preco)
    if (b.preco != null && b.preco !== '' && preco == null) throw new Erro(400, 'preco_invalido', 'Confira o preço')
    const liga = k => b[k] === undefined ? antes[k] ?? true : !!b[k], descricao = b.descricao === undefined ? antes.descricao ?? null : nome(b.descricao, LOJA.descricao) || null
    return { link, nome: t, descricao, mostra_nome: liga('mostra_nome'), mostra_preco: liga('mostra_preco'), mostra_descricao: liga('mostra_descricao'), categoria_id: cat, preco, auto: b.auto === undefined ? antes.auto ?? true : !!b.auto, ativo: b.ativo === undefined ? antes.ativo ?? true : !!b.ativo, ordem: Number.isInteger(b.ordem) ? b.ordem : antes.ordem ?? 0 }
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
    const r = await um('INSERT INTO chua_loja_produtos(categoria_id, nome, link, preco, preco_em, auto, ativo, ordem, imagem_tipo, imagem, imagem_em, cliques, criado_em, descricao, mostra_nome, mostra_preco, mostra_descricao) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,0,$12,$13,$14,$15,$16) RETURNING *',
      [c.categoria_id, c.nome, c.link, c.preco, c.preco == null ? null : t, c.auto, c.ativo, c.ordem, im?.tipo ?? null, im?.dados ?? null, im ? t : null, t, c.descricao, c.mostra_nome, c.mostra_preco, c.mostra_descricao])
    await anotar(req, `loja: cadastrou produto ${r.id}`); res.status(201).json({ ...produto(r), link: r.link, cliques: 0 })
  }))
  painel.patch('/loja/produtos/:id', master(async (req, res) => {
    const a = await um('SELECT * FROM chua_loja_produtos WHERE id=$1', [parseInt(req.params.id) || 0]); if (!a) throw new Erro(404, 'sem_produto', 'Produto não encontrado')
    const c = await campos(req.body ?? {}, a), im = imagemDe(req.body?.imagem), t = agora()
    const precoEm = c.preco === n(a.preco) ? a.preco_em : c.preco == null ? null : t
    const r = await um('UPDATE chua_loja_produtos SET categoria_id=$2, nome=$3, link=$4, preco=$5, preco_em=$6, auto=$7, ativo=$8, ordem=$9, imagem_tipo=$10, imagem=$11, imagem_em=$12, descricao=$13, mostra_nome=$14, mostra_preco=$15, mostra_descricao=$16 WHERE id=$1 RETURNING *',
      [a.id, c.categoria_id, c.nome, c.link, c.preco, precoEm, c.auto, c.ativo, c.ordem, im === undefined ? a.imagem_tipo : im?.tipo ?? null, im === undefined ? a.imagem : im?.dados ?? null, im === undefined ? a.imagem_em : im ? t : null, c.descricao, c.mostra_nome, c.mostra_preco, c.mostra_descricao])
    await anotar(req, `loja: mudou produto ${a.id}`); res.json({ ...produto(r), link: r.link, cliques: r.cliques, leitura: r.leitura })
  }))
  painel.delete('/loja/produtos/:id', master(async (req, res) => {
    const id = parseInt(req.params.id) || 0, a = await um('SELECT * FROM chua_loja_produtos WHERE id=$1', [id]); await q('DELETE FROM chua_loja_produtos WHERE id=$1', [id]); if (a) await anotar(req, `loja: apagou produto ${id} (${a.nome})`.slice(0, 120)); res.json({ ok: true })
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
      else await q('UPDATE chua_loja_produtos SET leitura=$2 WHERE id=$1', [p.id, d.aviso ? d.aviso.slice(0, 120) : 'a página não mostrou o preço'])
      if (!p.imagem && d.imagem) await q('UPDATE chua_loja_produtos SET imagem_tipo=$2, imagem=$3, imagem_em=$4 WHERE id=$1', [p.id, d.imagem.tipo, d.imagem.dados.toString('base64'), t])
    } catch (e) { await q('UPDATE chua_loja_produtos SET leitura=$2 WHERE id=$1', [p.id, String(e.message).slice(0, 120)]) }
  }
  /** Chamado de tempos em tempos: relê os preços mais antigos, um por vez, sem pressa. */
  return async () => {
    const velhos = await q('SELECT id FROM chua_loja_produtos WHERE auto=true AND ativo=true AND (preco_em IS NULL OR preco_em<$1) ORDER BY COALESCE(preco_em, 0) LIMIT 200', [agora() - LOJA.releitura + 60_000])
    for (const { id } of velhos) await atualizar(id)
  }
}
