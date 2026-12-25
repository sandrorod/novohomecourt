// Mapa de calor do painel master: só carrega com ?mapa=1, dentro do painel. Desenha por cima da página os números que o painel manda.
(() => {
  const css = document.createElement('style')
  css.textContent = `html{overflow-y:scroll}::-webkit-scrollbar{width:${innerWidth > 860 ? 34 : 16}px;background:#1d1d1f}::-webkit-scrollbar-thumb{background:#8b8b90;border:${innerWidth > 860 ? 7 : 3}px solid #1d1d1f;border-radius:17px;min-height:${innerWidth > 860 ? 110 : 60}px}::-webkit-scrollbar-thumb:hover{background:#c4c4c8}html{scroll-snap-type:none!important;scroll-behavior:auto!important}header{position:relative!important}.fixa{display:none!important}body{position:relative;padding-bottom:0!important}#calor{position:absolute;left:0;top:0;pointer-events:none;z-index:40}.calor-n{position:absolute;z-index:41;right:8px;pointer-events:none;background:#141414;color:#fff;font:600 ${innerWidth > 860 ? 26 : 15}px/1 system-ui,sans-serif;padding:7px 10px;border-radius:8px;white-space:nowrap}`
  document.head.append(css)
  for (const n of ['click', 'submit']) addEventListener(n, e => { e.preventDefault(); e.stopPropagation() }, true)
  document.querySelectorAll('img[loading=lazy]').forEach(i => i.loading = 'eager')
  const tela = document.createElement('canvas'); tela.id = 'calor'; document.body.append(tela)
  // Do pouco para o muito: amarelo claro, laranja, vermelho escuro.
  const cores = (() => { const c = document.createElement('canvas'); c.width = 256; c.height = 1; const x = c.getContext('2d', { willReadFrequently: true }), g = x.createLinearGradient(0, 0, 256, 0); [[0, '#ffe98a'], [.35, '#ffb52e'], [.65, '#f4511e'], [1, '#9c0012']].forEach(p => g.addColorStop(...p)); x.fillStyle = g; x.fillRect(0, 0, 256, 1); return x.getImageData(0, 0, 256, 1).data })()
  const cor = (f, a) => { const i = Math.min(255, Math.round(f * 255)) * 4; return `rgba(${cores[i]},${cores[i + 1]},${cores[i + 2]},${a})` }
  const caixa = p => { const e = p === 'menu' ? document.querySelector('header') : p === 'rodape' ? document.querySelector('footer') : document.getElementById(p); if (!e) return null; const r = e.getBoundingClientRect(); return { x: r.left + scrollX, y: r.top + scrollY, w: r.width, h: r.height } }
  let d = null
  function desenha() {
    if (!d) return
    document.querySelectorAll('.calor-n').forEach(e => e.remove()); tela.width = tela.height = 0
    const L = document.documentElement.clientWidth, A = Math.min(16000, document.documentElement.scrollHeight); tela.width = L; tela.height = A
    const x = tela.getContext('2d')
    if (d.modo === 'tempo') {
      const p = d.pontos.map(([parte, , y, n]) => { const c = caixa(parte); return c && { y: c.y + c.h * (y + .5) / 10, n } }).filter(Boolean).sort((a, b) => a.y - b.y), max = Math.max(1, ...p.map(q => q.n)); if (!p.length) return
      const g = x.createLinearGradient(0, 0, 0, A); for (const q of p) { const f = q.n / max; g.addColorStop(Math.min(1, Math.max(0, q.y / A)), cor(f, .12 + f * .56)) }
      x.fillStyle = g; x.fillRect(0, 0, L, A)
      for (const { parte, texto } of d.partes) { const c = caixa(parte); if (!c) continue; const e = document.createElement('div'); e.className = 'calor-n'; e.textContent = texto; e.style.top = c.y + (parte === 'topo' ? 76 : 10) + 'px'; document.body.append(e) }
    } else {
      const r = L < 700 ? 24 : 32, max = Math.max(1, ...d.pontos.map(q => q[3])), bola = document.createElement('canvas'); bola.width = bola.height = r * 2
      const b = bola.getContext('2d'), g = b.createRadialGradient(r, r, 0, r, r, r); g.addColorStop(0, 'rgba(0,0,0,1)'); g.addColorStop(1, 'rgba(0,0,0,0)'); b.fillStyle = g; b.fillRect(0, 0, r * 2, r * 2)
      for (const [parte, px, py, n] of d.pontos) { const c = caixa(parte); if (!c) continue; x.globalAlpha = Math.max(.22, Math.sqrt(n / max)); x.drawImage(bola, c.x + c.w * (px + .5) / 50 - r, c.y + c.h * (py + .5) / 100 - r) }
      x.globalAlpha = 1
      for (let y = 0; y < A; y += 1000) { const i = x.getImageData(0, y, L, Math.min(1000, A - y)), v = i.data; for (let k = 0; k < v.length; k += 4) { const a = v[k + 3]; if (!a) continue; v[k] = cores[a * 4]; v[k + 1] = cores[a * 4 + 1]; v[k + 2] = cores[a * 4 + 2]; v[k + 3] = Math.min(225, a * 1.6 + 30) } x.putImageData(i, 0, y) }
    }
  }
  addEventListener('message', e => { if (e.source !== parent || !e.data || e.data.labs !== 'mapa' || !Array.isArray(e.data.pontos) || !Array.isArray(e.data.partes)) return; d = e.data; desenha() })
  let espera; new ResizeObserver(() => { clearTimeout(espera); espera = setTimeout(desenha, 150) }).observe(document.querySelector('main'))
  parent.postMessage({ labs: 'pronto' }, '*')
})()
