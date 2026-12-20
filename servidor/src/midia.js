// Cuidados com os anexos: tamanho da imagem, lugar onde a foto foi tirada e PDF com ação escondida.

/** Largura e altura da imagem, lidas do cabeçalho, sem abrir a imagem. null se não der para saber. */
export function medidas(tipo, b) {
  try {
    if (tipo === 'image/png') return [b.readUInt32BE(16), b.readUInt32BE(20)]
    if (tipo === 'image/gif') return [b.readUInt16LE(6), b.readUInt16LE(8)]
    if (tipo === 'image/jpeg') {
      for (const s of partesJpeg(b)) if (s.m >= 0xc0 && s.m <= 0xcf && ![0xc4, 0xc8, 0xcc].includes(s.m)) return [b.readUInt16BE(s.i + 7), b.readUInt16BE(s.i + 5)]
      return null
    }
    if (tipo === 'image/webp') {
      const k = b.toString('latin1', 12, 16)
      if (k === 'VP8X') return [1 + b.readUIntLE(24, 3), 1 + b.readUIntLE(27, 3)]
      if (k === 'VP8 ') return [b.readUInt16LE(26) & 0x3fff, b.readUInt16LE(28) & 0x3fff]
      if (k === 'VP8L') { const n = b.readUInt32LE(21); return [(n & 0x3fff) + 1, ((n >>> 14) & 0x3fff) + 1] }
    }
  } catch {}
  return null
}
/** Imagem pequena no arquivo e gigante aberta trava o celular: o maior lado tem limite. */
export const cabeNaTela = (m, lado) => !!m && m[0] > 0 && m[1] > 0 && m[0] <= lado && m[1] <= lado
/** Maior lado da imagem de um MP4 (bloco tkhd de cada faixa). 0 se não der para saber. */
export function ladoDoVideo(b) {
  let maior = 0
  for (let p = b.indexOf('tkhd'); p > 3; p = b.indexOf('tkhd', p + 4)) { const n = b.readUInt32BE(p - 4), fim = p - 4 + n; if ((n === 92 || n === 104) && fim <= b.length) maior = Math.max(maior, b.readUInt32BE(fim - 8) >>> 16, b.readUInt32BE(fim - 4) >>> 16) }
  return maior
}

/** Os blocos de um JPEG até a imagem começar: marcador, início e fim. */
function partesJpeg(b) {
  const l = []
  for (let i = 2; i + 4 <= b.length && b[i] === 0xff;) {
    const m = b[i + 1]; if (m === 0xff) { i++; continue }
    if (m === 0xda) break
    const fim = i + 2 + b.readUInt16BE(i + 2); if (fim > b.length || fim < i + 4) break
    l.push({ m, i, fim }); i = fim
  }
  return l
}
/** Para que lado a foto está virada (1 a 8). Sai do Exif antes de ele ser apagado. */
function giro(b, s) {
  if (b.toString('latin1', s.i + 4, s.i + 10) !== 'Exif\0\0') return 1
  const t = s.i + 10, le = b.toString('latin1', t, t + 2) === 'II', u16 = p => le ? b.readUInt16LE(p) : b.readUInt16BE(p), u32 = p => le ? b.readUInt32LE(p) : b.readUInt32BE(p)
  try { const d = t + u32(t + 4); for (let k = 0; k < u16(d); k++) { const e = d + 2 + 12 * k; if (u16(e) === 0x112) { const v = u16(e + 8); return v >= 1 && v <= 8 ? v : 1 } } } catch {}
  return 1
}
const exifSoGiro = v => Buffer.from([0xff, 0xe1, 0, 34, 0x45, 0x78, 0x69, 0x66, 0, 0, 0x4d, 0x4d, 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, v, 0, 0, 0, 0, 0, 0])

/** Tira do arquivo o lugar, a data e o aparelho (Exif, XMP e afins). A imagem e o vídeo ficam iguais. */
export function semRastro(tipo, b) {
  if (tipo === 'image/jpeg') {
    const ps = partesJpeg(b); if (!ps.length) return b
    let virada = 1; const fica = []
    for (const s of ps) { if (s.m === 0xe1) { const g = giro(b, s); if (g !== 1) virada = g } else if (s.m !== 0xed && s.m !== 0xfe) fica.push(b.subarray(s.i, s.fim)) }
    return Buffer.concat([b.subarray(0, 2), ...(virada === 1 ? [] : [exifSoGiro(virada)]), ...fica, b.subarray(ps.at(-1).fim)])
  }
  if (tipo === 'image/png') {
    const fica = [b.subarray(0, 8)]
    for (let i = 8; i + 12 <= b.length;) { const fim = i + 12 + b.readUInt32BE(i); if (fim > b.length) return b
      if (!['eXIf', 'tEXt', 'iTXt', 'zTXt', 'tIME'].includes(b.toString('latin1', i + 4, i + 8))) fica.push(b.subarray(i, fim)); i = fim }
    return Buffer.concat(fica)
  }
  if (tipo === 'image/webp') {
    const fica = []
    for (let i = 12; i + 8 <= b.length;) { const n = b.readUInt32LE(i + 4), fim = Math.min(b.length, i + 8 + n + (n & 1)), k = b.toString('latin1', i, i + 4)
      if (k !== 'EXIF' && k !== 'XMP ') { const p = Buffer.from(b.subarray(i, fim)); if (k === 'VP8X') p[8] &= ~0x0c; fica.push(p) } i = fim }
    const corpo = Buffer.concat(fica), cab = Buffer.from(b.subarray(0, 12)); cab.writeUInt32LE(corpo.length + 4, 4)
    return Buffer.concat([cab, corpo])
  }
  if (tipo === 'video/mp4') {
    // O lugar fica no bloco "moov", como texto (+00.0000-000.0000/) ou no bloco "loci". Troca por zeros, sem mudar o tamanho.
    const s = Buffer.from(b)
    for (let i = 0; i + 8 <= s.length;) {
      let n = s.readUInt32BE(i); if (n === 1 && i + 16 <= s.length) n = Number(s.readBigUInt64BE(i + 8)); if (n === 0) n = s.length - i; if (n < 8) break
      if (s.toString('latin1', i + 4, i + 8) === 'moov') {
        const fim = Math.min(s.length, i + n), txt = s.toString('latin1', i, fim)
        for (const m of txt.matchAll(/[+-]\d{2,3}(?:\.\d+)?[+-]\d{3}(?:\.\d+)?(?:[+-]\d+(?:\.\d+)?)?(?=[/C])/g)) s.write(m[0].replace(/\d/g, '0'), i + m.index, 'latin1')
        for (const m of txt.matchAll(/loci/g)) { const p = i + m.index - 4, t = p >= 0 ? s.readUInt32BE(p) : 0; if (t >= 12 && t < 600 && p + t <= fim) { s.write('free', p + 4, 'latin1'); s.fill(0, p + 8, p + t) } }
      }
      i += n
    }
    return s
  }
  return b
}
/** PDF que roda código, abre programa, manda formulário ou carrega outro arquivo. */
export const pdfPerigoso = b => /\/(JavaScript|JS|Launch|SubmitForm|ImportData|EmbeddedFile|RichMedia|XFA)\b/.test(b.toString('latin1'))
