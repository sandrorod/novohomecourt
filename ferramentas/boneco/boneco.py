"""Boneco de brinquedo em blocos, animado à mão para o corpo dele (sem captura de gente, que entorta um boneco cabeçudo).
Mãos e pés têm alvo; cotovelos e joelhos saem de cinemática inversa, então a bola está sempre na mão e o pé sempre no chão.
Uso: python -I boneco.py <pasta_assets_atleta> [movimento ...]   (CHUA_W = largura, CHUA_QUADROS = 0,5,9 para prévia)
Os closes do aquecimento (maos, punhos, tornozelo_d, tornozelo_e) saem com CHUA_W=600; os outros, com a largura padrão."""
import enxuga
import sys, os, json, math
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from multiprocessing import Pool

W = int(os.environ.get("CHUA_W", "360")); H = W * 5 // 4; SS = 2; ORTHO = 2.75; SHIFT = .045; FPS = 24; R_BALL = .135
# ------------------------------------------------------------------ cores e desenhos colados
def lin(c): c = np.array(c, float) / 255; return np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)
# Técnico (clipes *_tecnico): terno e calça cinza, camisa branca, gravata cinza mais escura e sapato preto. Sem máscara: as cores ficam fixas.
SUIT = False; GRAY = lin((122, 125, 132)); GRAY2 = lin((92, 95, 102)); TIE = lin((74, 76, 82)); SHIRT = lin((246, 246, 244)); SHOE = lin((22, 22, 26)); SOLE = lin((10, 10, 12))
SKIN = lin((242, 190, 150)); BLACK = lin((30, 31, 38)); ORANGE = lin((255, 106, 22)); WHITE = lin((240, 240, 236)); HAIR = lin((74, 38, 24)); HAIR2 = lin((98, 54, 34))
def decal(fn, n=256):
    im = Image.new("RGBA", (n, n), (0, 0, 0, 0)); fn(ImageDraw.Draw(im), n / 100); a = np.asarray(im).astype(float) / 255; return lin(a[..., :3] * 255), a[..., 3]
def face(blink):
    def f(d, k):
        s = lambda *v: [q * k for q in v]
        for x, m in ((30, 1), (70, -1)):
            d.line(s(x - 10, 33 - m * 2.2, x + 10, 33 + m * 2.2), fill=(58, 30, 18, 255), width=int(4.6 * k))
            if blink: d.line(s(x - 7, 52, x + 7, 52), fill=(24, 18, 18, 255), width=int(3.4 * k))
            else:
                d.ellipse(s(x - 7, 42, x + 7, 62), fill=(24, 18, 18, 255)); d.ellipse(s(x - 4.5, 45, x + .5, 51), fill=(255, 255, 255, 255))
        for x in (19, 81): d.ellipse(s(x - 7, 62, x + 7, 71), fill=(255, 130, 100, 70))
        d.chord(s(34, 58, 66, 84), 0, 180, fill=(92, 26, 24, 255)); d.rectangle(s(37.5, 71, 62.5, 74.5), fill=(255, 255, 255, 255))
    return decal(f)
FACES = (face(False), face(True))
def number(size):
    def f(d, k):
        try: font = ImageFont.truetype("/System/Library/Fonts/Supplemental/Arial Black.ttf", int(size * k))
        except OSError: font = ImageFont.load_default()
        d.text((50 * k, 52 * k), "9", font=font, fill=(255, 255, 255, 255), anchor="mm", stroke_width=int(3 * k), stroke_fill=(255, 106, 22, 255))
    return decal(f)
NUM = number(86)
def stick(c, tex, u, v, m):
    m = m & (u > 0) & (u < 1) & (v > 0) & (v < 1)
    if m.any(): t, a = tex; n = a.shape[0]; i = (v[m] * n).astype(int); j = (u[m] * n).astype(int); c[m] = c[m] * (1 - a[i, j][:, None]) + t[i, j] * a[i, j][:, None]

# ------------------------------------------------------------------ câmera (eixos: x direita da tela, y para longe, z para cima)
TILT = math.radians(5); right = np.array([1., 0, 0]); fwd = np.array([0, math.cos(TILT), -math.sin(TILT)]); up = np.cross(right, fwd); CAM = np.array([0, -8, 1.45 + 8 * math.sin(TILT) * .55])
SW, SH = W * SS, H * SS; PIX = ORTHO / SH; ys, xs = np.mgrid[0:SH, 0:SW]; U = (xs + .5 - SW / 2) * PIX; V = (SH / 2 - ys - .5) * PIX + SHIFT * ORTHO
def unit(v): v = np.asarray(v, float); return v / np.linalg.norm(v)
KEY = unit((.45, -.75, .95)); FILL = unit((-.9, -.5, .25)); BACK = unit((-.6, .8, .6))
def project(p): q = p - CAM; return q @ right, q @ up
# Clipes com percurso: imagem larga e câmera quase na altura do chão. O chão é uma linha só: longe ou perto, o jogador fica no mesmo nível.
# (altura da cena em metros, inclinação, altura do centro, largura da imagem em pixels, largura / altura)
VIEW = dict(cone_volta=(2.35, 2, 1., 560, 1.25), cone_volta_e=(2.35, 2, 1., 560, 1.25), ziguezague=(2.35, 2, 1., 1000, 2.3))
NOW = None
def view(name):
    global ORTHO, SHIFT, TILT, fwd, up, CAM, W, H, SW, SH, PIX, U, V, NOW
    if name not in VIEW or NOW == name: return
    ORTHO, t, mid, W, wide = VIEW[name]; H = round(W / wide / 2) * 2; SHIFT = 0.; TILT = math.radians(t); fwd = np.array([0, math.cos(TILT), -math.sin(TILT)]); up = np.cross(right, fwd); CAM = np.array([0, 0, mid]) - 8 * fwd
    SW, SH = W * SS, H * SS; PIX = ORTHO / SH; y, x = np.mgrid[0:SH, 0:SW]; U = (x + .5 - SW / 2) * PIX; V = (SH / 2 - y - .5) * PIX; NOW = name

class Box:
    """Caixa de cantos arredondados: centro, eixos (colunas x, y, z), meias medidas, pintura(ponto local, normal local)."""
    def __init__(s, c, R, h, paint, r=.04): s.c = np.asarray(c, float); s.R = R; s.h = np.asarray(h, float); s.r = min(r, min(s.h) * .98); s.paint = paint if callable(paint) else (lambda p, n, col=paint: np.broadcast_to(col, p.shape).copy())

# Materiais da máscara que o app usa para trocar as cores (pele, cabelo, roupa, tênis) e pôr o número.
MATS = None
def classify(b, p, n, c):
    global MATS
    if MATS is None: MATS = [(SKIN, 1), (HAIR, 2), (HAIR2, 3), (BLACK, 4), (ORANGE, 5), (WHITE, 6), (lin((46, 22, 12)), 10), (lin((238, 112, 34)), 10)]
    m = np.full(len(c), 15, np.uint8); w = np.ones(len(c)); u = np.zeros(len(c)); v = np.zeros(len(c))
    for C, k in MATS: m[np.all(np.abs(c - C) < 1e-6, axis=1)] = k
    kind = getattr(b, "kind", None)
    # Materiais a mais só para o app vestir o técnico de terno (no jogador valem pele e camisa, como antes):
    # 13 pele do braço, 14 pele da canela, 16 pele do decote, 17 decote onde fica a gravata, 18 número das costas.
    if kind == "prop": m[:] = 10; w[:] = 0                          # cone: nunca muda de cor
    elif kind == "shoe": m[m == 4] = 7; m[m == 5] = 8; m[m == 6] = 9
    elif kind == "arm": m[m == 1] = 13
    elif kind == "shin": m[m == 1] = 14
    elif kind == "head":
        f = n[:, 2] > .5; uu = (p[:, 0] + HS) / (2 * HS); vv = (HS - p[:, 1]) / (2 * HS); t, a = FACES[getattr(b, "blink", 0)]; N = a.shape[0]
        ok = f & (uu > 0) & (uu < 1) & (vv > 0) & (vv < 1); al = np.zeros(len(c)); al[ok] = a[(vv[ok] * N).astype(int), (uu[ok] * N).astype(int)]
        face = (m == 15) | ((m == 1) & ok); m[face] = 1; w[face] = 1 - al[face]
    elif kind == "jersey":
        hy = b.hy; x, y = p[:, 0], p[:, 1]
        for back, (side, uu, vv) in enumerate(((n[:, 2] > .6, (x + .14) / .28, (hy - .15 - y) / .28), (n[:, 2] < -.6, (-x + .17) / .34, (hy - .08 - y) / .34))):
            k = side & (m == 4) & (uu > 0) & (uu < 1) & (vv > 0) & (vv < 1); m[k] = 18 if back else 12; u[k] = uu[k]; v[k] = vv[k]
        edge = hy - y; tw = .021 + .014 * np.clip((edge - .05) / .25, 0, 1); dec = m == 1; m[dec] = 16; m[dec & (n[:, 2] > .5) & (np.abs(x) < tw) & (edge > .035)] = 17
    w[m == 15] = 0; return m, w, u, v

def render(boxes, ball, shadows, mask=None):
    depth = np.full((SH, SW), np.inf); col = np.zeros((SH, SW, 3)); nrm = np.zeros((SH, SW, 3))
    mat = np.zeros((SH, SW), np.uint8); wgt = np.zeros((SH, SW)); uu = np.zeros((SH, SW)); vv = np.zeros((SH, SW))
    for b in boxes:
        cs = np.array([[i, j, k] for i in (-1, 1) for j in (-1, 1) for k in (-1, 1)]) * b.h; u, v = project(b.c + cs @ b.R.T)
        j0 = max(0, int(u.min() / PIX + SW / 2) - 2); j1 = min(SW, int(u.max() / PIX + SW / 2) + 3); i0 = max(0, int(SH / 2 - (v.max() - SHIFT * ORTHO) / PIX) - 2); i1 = min(SH, int(SH / 2 - (v.min() - SHIFT * ORTHO) / PIX) + 3)
        if j1 <= j0 or i1 <= i0: continue
        o = (CAM + U[i0:i1, j0:j1, None] * right + V[i0:i1, j0:j1, None] * up - b.c) @ b.R; d = fwd @ b.R; d = np.where(np.abs(d) < 1e-9, 1e-9, d)
        t1 = (-b.h - o) / d; t2 = (b.h - o) / d; a = np.minimum(t1, t2).max(-1); z = np.maximum(t1, t2).min(-1); I = np.argwhere((a <= z) & (a < depth[i0:i1, j0:j1]))
        if not len(I): continue
        oo = o[I[:, 0], I[:, 1]]; t = a[I[:, 0], I[:, 1]]; end = z[I[:, 0], I[:, 1]]; core = b.h - b.r
        dist = np.zeros(len(t)); act = np.arange(len(t))          # só continua andando o raio que ainda não encostou
        for _ in range(28):
            q = np.abs(oo[act] + t[act, None] * d) - core; m = np.maximum(q, 0); ds = np.sqrt((m * m).sum(1)) + np.minimum(q.max(1), 0) - b.r; dist[act] = ds; t[act] += np.maximum(ds, 0); act = act[(ds > 2e-4) & (t[act] <= end[act] + .02)]
            if not len(act): break
        p = oo + t[:, None] * d; q = np.abs(p) - core; ok = (dist < .0015) & (t <= end + .01)
        n = np.maximum(q, 0) * np.sign(p); l = np.linalg.norm(n, axis=1); flat = l < 1e-6
        if flat.any(): k = q[flat].argmax(1); n[flat] = 0; n[np.flatnonzero(flat), k] = np.sign(p[flat, k]); l[flat] = 1
        n /= l[:, None]; y = I[:, 0] + i0; x = I[:, 1] + j0; ok &= t < depth[y, x]; y, x = y[ok], x[ok]
        depth[y, x] = t[ok]; cc = b.paint(p[ok], n[ok]); col[y, x] = cc; nrm[y, x] = n[ok] @ b.R.T
        mm, ww, u1, v1 = classify(b, p[ok], n[ok], cc); mat[y, x] = mm; wgt[y, x] = ww; uu[y, x] = u1; vv[y, x] = v1
    for c, spin in ball or ():
        O = CAM + U[..., None] * right + V[..., None] * up - c; bb = O @ fwd; disc = bb * bb - (O * O).sum(-1) + R_BALL ** 2; t = -bb - np.sqrt(np.maximum(disc, 0)); hit = (disc > 0) & (t < depth)
        n = (O[hit] + t[hit][:, None] * fwd) / R_BALL; q = n @ spin
        seam = (np.abs(q[:, 0]) < .05) | (np.abs(q[:, 2]) < .05) | (np.abs(np.hypot(q[:, 0], q[:, 1] - .95) - .78) < .05) | (np.abs(np.hypot(q[:, 0], q[:, 1] + .95) - .78) < .05)
        depth[hit] = t[hit]; col[hit] = np.where(seam[:, None], lin((46, 22, 12)), lin((238, 112, 34))); nrm[hit] = n; mat[hit] = 10; wgt[hit] = 0
    # Daqui em diante só a parte da imagem com boneco, bola ou sombra: o resto fica transparente.
    full = np.isfinite(depth); ii = np.flatnonzero(full.any(1)); jj = np.flatnonzero(full.any(0)); e = 16 * SW // 720 + 2; i0, i1, j0, j1 = ii[0] - e, ii[-1] + e, jj[0] - e, jj[-1] + e
    for x, y, r_, a in shadows:
        u, v = project(np.array([x, y, 0.])); cj = u / PIX + SW / 2; ci = SH / 2 - (v - SHIFT * ORTHO) / PIX; k = 2.5 * r_ / PIX; j0 = min(j0, cj - k); j1 = max(j1, cj + k); i0 = min(i0, ci - k * .2); i1 = max(i1, ci + k * .2)
    i0 = max(0, int(i0)) // 2 * 2; j0 = max(0, int(j0)) // 2 * 2; i1 = min(SH, int(i1) // 2 * 2 + 2); j1 = min(SW, int(j1) // 2 * 2 + 2); cut = (slice(i0, i1), slice(j0, j1)); depth, col, nrm, on = depth[cut], col[cut], nrm[cut], full[cut]; mat, wgt, uu, vv = mat[cut], wgt[cut], uu[cut], vv[cut]; U_, V_ = U[cut], V[cut]; ch, cw = on.shape
    # Sombra de contato: perto de algo que está mais à frente, escurece um pouco; separa braço do corpo e cabeça do peito.
    ao = np.zeros((ch, cw)); dd = np.where(on, depth, 99.)
    for rad in (4, 9, 15):
        s = max(1, rad * SW // 720)
        for ax, ay in ((0, -1), (.7, -.7), (-.7, -.7), (1, 0), (-1, 0), (0, 1)): dz = dd - np.roll(dd, (int(-ay * s), int(-ax * s)), (0, 1)); ao += ((dz > .02) & (dz < .6)) * np.clip(1 - dz / .6, 0, 1)
    ao = np.clip(ao / 18 * 1.1, 0, .5)
    light = lin((150, 152, 164)) * .62 + (np.clip(nrm @ KEY * .85 + .15, 0, 1) ** 1.2)[..., None] * lin((255, 248, 238)) * .78 + np.clip(nrm @ FILL, 0, 1)[..., None] * lin((170, 190, 255)) * .3
    rimv = np.clip(nrm @ BACK, 0, 1) ** 1.5 * np.clip(1 + (nrm @ fwd) * 1.1, 0, 1); spec = np.clip(nrm @ unit(KEY - fwd), 0, 1) ** 40 * .10
    rgb = col * light * (1 - ao)[..., None] + (rimv * .32)[..., None] * lin((255, 170, 110)) + spec[..., None]
    t = -(CAM[2] + V_ * up[2]) / fwd[2]; gx = U_ + CAM[0]; gy = CAM[1] + V_ * up[1] + t * fwd[1]; sh = np.zeros((ch, cw))
    for x, y, r, a in shadows: sh = 1 - (1 - sh) * (1 - a * np.exp(-((gx - x) ** 2 + (gy - y) ** 2) / (r * r)))
    rgb = np.clip(rgb, 0, 1); s = np.where(rgb <= .0031308, rgb * 12.92, 1.055 * rgb ** (1 / 2.4) - .055); al = np.where(on, 1., sh * .6); s = np.where(on[..., None], s, 0)
    q = np.dstack([s * al[..., None], al]).reshape(ch // SS, SS, cw // SS, SS, 4).mean((1, 3)); a = q[..., 3:]; c = np.where(a > 1e-4, q[..., :3] / np.maximum(a, 1e-4), 0)
    im = np.zeros((H, W, 4), np.uint8); im[i0 // SS:i1 // SS, j0 // SS:j1 // SS] = (np.dstack([c, a]) * 255 + .5).clip(0, 255)
    if mask is not None:
        # Por pixel final: o material que mais aparece nos 2x2, quanto dele há (peso), a luz que ele recebe (só nas cores escuras,
        # onde o app não consegue tirar a luz da própria imagem; 32 níveis para a máscara ficar leve) e, no número, onde cai no adesivo.
        shade = (light.mean(-1) * (1 - ao)) * on; R = lambda z: z.reshape(ch // SS, SS, cw // SS, SS).transpose(0, 2, 1, 3).reshape(ch // SS, cw // SS, SS * SS)
        M = R(np.where(on, mat, 0)); cnt = np.stack([(M == k).sum(-1) for k in range(20)], -1); top = cnt.argmax(-1); same = M == top[..., None]; k = np.maximum(same.sum(-1), 1)
        L = (R(shade) * same).sum(-1) / k; Wt = (R(wgt) * same).sum(-1) / (SS * SS); Uu = (R(uu) * same).sum(-1) / k; Vv = (R(vv) * same).sum(-1) / k
        top = np.where(cnt[..., 0] == SS * SS, 0, top); num = np.isin(top, (12, 18))
        out = np.zeros((H, W, 4), np.uint8); out[..., 3] = 255
        out[i0 // SS:i1 // SS, j0 // SS:j1 // SS] = np.dstack([top, np.where(np.isin(top, (4, 7, 12, 18)), np.round(np.clip(L / 2, 0, 1) * 31) * (255 / 31), 0), np.where(num, Uu, Wt) * 255 + .5, np.where(num, Vv * 255 + .5, 255)]).clip(0, 255)
        mask.append(Image.fromarray(out, "RGBA"))
    return Image.fromarray(im, "RGBA")

# ------------------------------------------------------------------ o corpo (metros; +x = esquerda dele, +y = cima, +z = frente)
THIGH, SHIN, ANK = .27, .27, .12; HIPX = .125; TORSO = .50; SHX = .315; UARM, FARM = .245, .235; HS = .228
def Rx(a): c, s = math.cos(a), math.sin(a); return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
def Ry(a): c, s = math.cos(a), math.sin(a); return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
def Rz(a): c, s = math.cos(a), math.sin(a); return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])
def ik(a, t, l1, l2, pole):
    """Junta do meio e ponta alcançável."""
    v = t - a; d = np.linalg.norm(v); m = (l1 + l2) * .985; t = a + v / d * min(d, m); d = min(d, m); d = max(d, abs(l1 - l2) + .03); x = v / np.linalg.norm(v)
    k = (l1 * l1 - l2 * l2 + d * d) / (2 * d); h = math.sqrt(max(0, l1 * l1 - k * k)); p = pole - x * (pole @ x); return a + x * k + unit(p) * h, a + x * d
def axes(y, x): y = unit(y); x = unit(x - y * (x @ y)); return np.stack([x, y, np.cross(x, y)], 1)
def limb(a, b, side, w, d, paint, ext, r): return Box((a + b) / 2, axes(b - a, side), (w / 2, np.linalg.norm(b - a) / 2 + ext, d / 2), paint, r)

rng = np.random.default_rng(4); CURLS = []
def curl(x, y, z, s): CURLS.append((np.array([x, y, z]) + rng.uniform(-.04, .04, 3), s * rng.uniform(.92, 1.1), rng.uniform(-.25, .25, 3), rng.random() < .4))
for x in np.linspace(-.8, .8, 5):
    for z in np.linspace(-.8, .8, 5): curl(x, 1.0 + .12 * (1 - x * x) * (1 - z * z), z, .27)
for q in (-1, 1):
    for y in (.3, .72):
        for z in np.linspace(-.8, .25, 3): curl(q * .98, y, z, .24)
for x in np.linspace(-.7, .7, 4):
    for y in (-.1, .35, .78): curl(x, y, -.98, .27)

def body(P):
    """P: dicionário da pose. Devolve caixas no espaço do mundo e o ponto entre as mãos."""
    bx = []; yaw = Ry(P["yaw"]); root = np.array([P["x"], P["hip"], P["z"]])
    Rp = yaw @ Rz(P["sway"] * .5) @ Rx(P["lean"] * .35) @ Ry(P["twist"] * .3); Rt = yaw @ Rz(P["sway"]) @ Rx(P["lean"]) @ Ry(P["twist"])
    chest = root + Rp[:, 1] * .07 + Rt[:, 1] * (TORSO / 2 + .03)
    def shorts(p, n):
        if SUIT: c = np.broadcast_to(GRAY, p.shape).copy(); c[p[:, 1] > .085] = GRAY2; return c  # cinto
        c = np.broadcast_to(BLACK, p.shape).copy(); c[p[:, 1] > .075] = ORANGE; return c
    bx.append(Box(root + Rp[:, 1] * .03, Rp, (.245, .115, .165), shorts, .06)); hy = TORSO / 2
    def jersey(p, n):
        if SUIT:
            c = np.broadcast_to(GRAY, p.shape).copy(); x, y, z = p.T; edge = hy - y; f = z > 0; ax = np.abs(x)
            vw = .125 - edge * .30                                      # decote do paletó: fecha mais embaixo
            c[f & (ax < vw) & (ax >= vw - .022)] = GRAY2                 # lapela
            c[f & (ax < vw - .022)] = SHIRT                              # camisa branca
            c[f & (edge < .03) & (ax < .11)] = SHIRT                     # colarinho
            tw = .021 + .014 * np.clip((edge - .05) / .25, 0, 1)
            c[f & (ax < tw) & (edge > .035) & (edge < .40)] = TIE        # gravata
            c[f & (ax < .028) & (edge > .022) & (edge <= .055)] = TIE    # nó
            c[f & (np.abs(x + .012) < .012) & (np.abs(edge - .43) < .012)] = GRAY2; c[f & (np.abs(x + .012) < .012) & (np.abs(edge - .30) < .012) & (ax > tw)] = GRAY2  # botões
            return c
        c = np.broadcast_to(BLACK, p.shape).copy(); x, y, z = p.T; edge = hy - y
        v = (z > 0) & (np.abs(x) < .115 - edge * .95); c[(z > 0) & (np.abs(x) < .145 - edge * .95)] = ORANGE; c[v] = SKIN
        side = (np.abs(n[:, 0]) > .6) & (np.abs(z) < .05) & (edge > .2); c[side] = ORANGE
        return c
    bx.append(Box(chest, Rt, (.262, hy, .17), jersey, .075)); bx[-1].kind = "jersey"; bx[-1].hy = hy
    neck = chest + Rt[:, 1] * hy; Rh = yaw @ Rz(P["sway"] * .4 + P.get("tilt", 0.)) @ Ry(P["look"] + P["twist"] * .5) @ Rx(P["nod"] + P["lean"] * .25); hc = neck + Rt[:, 1] * .02 + Rh[:, 1] * (HS + .005)
    def head(p, n): c = np.broadcast_to(SKIN, p.shape).copy(); stick(c, FACES[int(P.get("blink", 0) > .5)], (p[:, 0] + HS) / (2 * HS), (HS - p[:, 1]) / (2 * HS), n[:, 2] > .5); return c
    bx.append(Box(neck + Rt[:, 1] * .0, Rt, (.09, .06, .085), SKIN, .04)); bx.append(Box(hc, Rh, (HS * 1.03, HS, HS * .95), head, .075)); bx[-1].kind = "head"; bx[-1].blink = int(P.get("blink", 0) > .5)
    for s in (-1, 1): bx.append(Box(hc + Rh @ np.array([s * HS * 1.05, -.02, 0]), Rh, (.03, .05, .045), SKIN, .028))
    for q, s, e, alt in CURLS: s *= HS; bx.append(Box(hc + Rh @ (q * np.array([1.03, 1, .95]) * HS), Rh @ Rx(e[0]) @ Ry(e[1]) @ Rz(e[2]), (s, s, s), HAIR2 if alt else HAIR, .022))
    out = {}; J = out["j"] = dict(topo=hc + Rh[:, 1] * HS, nariz=hc + Rh[:, 2] * HS, quadril=root)
    for k, s in (("l", 1), ("r", -1)):
        lat = Rt[:, 0] * s; sg = P.get("shrug", (0., 0.)); sh = chest + Rt @ np.array([s * SHX, hy - .085 + sg[0], sg[1]]); tg = np.array(P["hand_" + k], float)
        # alvo da mão no espaço do boneco: x para fora do corpo, y altura no mundo, z para a frente
        tg = root * np.array([1, 0, 1]) + yaw @ np.array([tg[0], 0, tg[2]]) + np.array([0, tg[1], 0]); pole = np.array(P["epole"], float) if "epole" in P else Rt @ np.array([s * 1., .9 * P["fold"][1], .9 * P["fold"][0]]) if "fold" in P else Rt @ np.array([s * P["flare_" + k], -1., -.55])
        # braço de brinquedo: estica um pouco quando vai bem para o alto, senão a mão para na altura do rosto
        g = min(1.42, max(1., np.linalg.norm(tg - sh) / ((UARM + FARM) * .97))) if tg[1] > sh[1] or "reach" in P else 1.; g = min(g, P.get("reach", 1.42))
        el, wr = ik(sh, tg, UARM * g, FARM * g, pole); ax = unit(wr - el)
        bx.append(limb(sh, el, lat, .155 if SUIT else .15, .16 if SUIT else .155, GRAY if SUIT else SKIN, .055, .062)); bx[-1].kind = "arm"
        ln = np.linalg.norm(wr - el)
        def fore(p, n, ln=ln, s=s):
            if SUIT: c = np.broadcast_to(GRAY, p.shape).copy(); c[p[:, 1] > ln / 2 + .005] = SHIRT; return c  # punho da camisa
            c = np.broadcast_to(SKIN, p.shape).copy(); m = np.abs(p[:, 1] - (ln / 2 - .055)) < .035; c[m] = ORANGE if s > 0 else BLACK; return c
        bx.append(limb(el, wr, lat, .135, .14, fore, .045, .058)); bx[-1].kind = "arm"
        # mão com polegar; dobra do punho em relação ao antebraço
        Ra = axes(ax, lat) @ Ry(s * P.get("roll", 0.)); Rm = Ra @ Rz(P.get("bend", 0.)) @ Rx(P["wrist_" + k]); m = wr + Rm[:, 1] * .085
        if "grip" in P:                                              # mão com dedos: 0 aberta, 1 fechada
            g_ = P["grip"]; bx.append(Box(wr + Rm @ np.array([0, .055, 0]), Rm, (.078, .062, .042), SKIN, .036))
            for i in range(4):
                b0 = wr + Rm @ np.array([(i - 1.5) * .039, .108, 0]); F = Rm @ Rx(s * g_ * 1.35); e0 = b0 + F[:, 1] * .046; F2 = Rm @ Rx(s * g_ * 2.9); bx.append(Box(b0 + F[:, 1] * .022, F, (.0185, .036, .02), SKIN, .018)); bx.append(Box(e0 + F2[:, 1] * .018, F2, (.0175, .032, .019), SKIN, .017))
            bx.append(Box(wr + Rm @ np.array([-.092 + .035 * g_, .062, s * (.012 + .04 * g_)]), Rm @ Rz(.75 - 1.1 * g_), (.02, .046, .022), SKIN, .02))
        else: bx.append(Box(m, Rm, (.075, .088, .05), SKIN, .042)); bx.append(Box(wr + Rm @ np.array([-s * .078, .06, .012]), Rm @ Rz(s * .5), (.028, .05, .03), SKIN, .027))
        out[k] = (m, Rm); J.update({"ombro_" + k: sh, "cotovelo_" + k: el, "punho_" + k: wr, "mao_" + k: wr + Rm[:, 1] * .16})
        ft = np.array(P["foot_" + k], float); tip = P["toe_" + k]; Ry_ = Ry(P["yaw"] + P["turn_" + k]); Rf = Ry_ @ Rx(tip)
        base = np.array([P["x"] * 0, 0, 0]) + yaw @ np.array([ft[0], 0, ft[2]]) + np.array([0, ft[1], 0])
        an = base + np.array([0, ANK, 0]); hp = root + Rp @ np.array([s * HIPX, -.03, 0]); kn, an = ik(hp, an, THIGH, SHIN, yaw @ (np.array([s * .28, .1, 1.]) if "kpole" not in P else np.array(P["kpole"], float) * np.array([s, 1, 1])))
        tl = np.linalg.norm(kn - hp)
        def thigh(p, n, s=s, tl=tl):
            if SUIT: return np.broadcast_to(GRAY, p.shape).copy()
            c = np.broadcast_to(BLACK, p.shape).copy(); e = tl / 2 + .035 - p[:, 1]; c[(e > .0) & (e < .035)] = ORANGE; c[(n[:, 0] * s > .6) & (np.abs(p[:, 2]) < .028) & (e > .035)] = WHITE; return c
        bx.append(limb(hp, kn, Rp[:, 0], .205, .215, thigh, .035, .07)); sl = np.linalg.norm(an - kn)
        def shin(p, n, sl=sl):
            if SUIT: return np.broadcast_to(GRAY, p.shape).copy()
            c = np.broadcast_to(SKIN, p.shape).copy(); c[p[:, 1] > sl / 2 - .135] = WHITE; c[np.abs(p[:, 1] - sl / 2 + .115) < .012] = ORANGE; return c
        bx.append(limb(kn, an, Rp[:, 0], .155, .16, shin, .04, .065)); bx[-1].kind = "shin"
        def shoe(p, n):
            x, y, z = p.T
            if SUIT: c = np.broadcast_to(SHOE, p.shape).copy(); c[y < -.06] = SOLE; return c
            c = np.broadcast_to(BLACK, p.shape).copy(); c[y < -.035] = WHITE; c[y < -.062] = ORANGE; c[(y > -.035) & (z > .1) & (y < .03)] = ORANGE; c[(n[:, 1] > .6) & (np.abs(x) < .045) & (z > -.01) & (z < .1)] = WHITE; return c
        bx.append(Box(an + Rf @ np.array([0, -ANK + .085, .05]), Rf, (.093, .085, .175), shoe, .05)); bx[-1].kind = "shoe"; J.update({"joelho_" + k: kn, "tornozelo_" + k: an, "ponta_" + k: an + Rf @ np.array([0, -ANK, .2]), "calcanhar_" + k: an + Rf @ np.array([0, -ANK + .03, -.11])})
    return bx, out, root

# ------------------------------------------------------------------ quadros-chave
BASE = dict(yaw=.0, x=0., z=0., hip=.63, sway=0., lean=.10, twist=0., look=0., nod=0., blink=0., hand_l=(.46, .72, .12), hand_r=(-.46, .72, .12), flare_l=.5, flare_r=.5, wrist_l=0., wrist_r=0.,
            foot_l=(.17, 0, 0), foot_r=(-.17, 0, 0), toe_l=0., toe_r=0., turn_l=.2, turn_r=-.2)
def curve(keys, t, T, loop):
    """Curva suave sem passar do ponto (Hermite monótona), fechada quando o movimento se repete."""
    ts = [k[0] for k in keys]; vs = np.array([k[1] for k in keys], float)
    if len(ts) == 1: return vs[0]
    if loop: ts = [ts[-1] - T] + ts + [ts[0] + T]; vs = np.concatenate([vs[-1:], vs, vs[:1]])
    t = min(max(t, ts[0]), ts[-1]); i = max(0, min(len(ts) - 2, int(np.searchsorted(ts, t, "right")) - 1)); h = np.diff(ts); sl = (vs[1:] - vs[:-1]) / h.reshape((-1,) + (1,) * (vs.ndim - 1))
    def m(j):
        if j == 0 or j == len(ts) - 1: return np.zeros_like(vs[0])
        a, b = sl[j - 1], sl[j]; return np.where(a * b > 0, 2 * a * b / np.where(np.abs(a + b) < 1e-9, 1, a + b), 0.)
    u = (t - ts[i]) / h[i]; return vs[i] * (2 * u ** 3 - 3 * u * u + 1) + m(i) * h[i] * (u ** 3 - 2 * u * u + u) + vs[i + 1] * (3 * u * u - 2 * u ** 3) + m(i + 1) * h[i] * (u ** 3 - u * u)
def animate(T, K, base, t, loop=True):
    """K: lista de (tempo, {campo: valor}); cada campo só tem chave onde muda."""
    P = dict(BASE); P.update(base)
    for f in {k for _, d in K for k in d}: v = curve([(a, d[f]) for a, d in K if f in d], t, T, loop); P[f] = v if np.ndim(v) else float(v)
    return P

def drible(t):
    T = 1.4; b = T / 2; u = (t % b) / b                                  # duas batidas por volta
    d = math.cos(2 * math.pi * u)                                        # 1 = mão em cima, -1 = bola no chão
    P = animate(T, [(0, dict(sway=.035, look=-.10)), (T / 2, dict(sway=-.02, look=.12))], dict(yaw=.42, lean=.26, hip=.55, foot_l=(.24, 0, .10), foot_r=(-.22, 0, -.10), hand_l=(.40, .74, .30), flare_l=.9, wrist_l=.3, flare_r=.7), t)
    P["hip"] += .018 * d; k = max(0., d) ** 1. if d > 0 else 0; down = .13 * (1 - (d + 1) / 2) if u < .5 else .13 * (1 - (d + 1) / 2)
    P["hand_r"] = (-.40, .80 - down, .30); P["wrist_r"] = .75 + .35 * (1 - (d + 1) / 2); P["twist"] = .05 * d; P["nod"] = .04 - .03 * d; P["blink"] = float(.62 < t / T < .70)
    s = abs(1 - 2 * u); return P, ("solto", -.40, R_BALL + (.80 - .13 * 0 - .20 - R_BALL) * (1 - (1 - s) ** 2 * 1.0) if False else R_BALL + (.585 - R_BALL) * (1 - (1 - s) ** 1.6), .40)
def crossover(t):
    T = 1.4; h = T / 2; side = -1 if t % T < h else 1; u = (t % h) / h   # bola sai de um lado e chega no outro
    e = u * u * (3 - 2 * u); x = side * (.40 - .80 * e)
    P = animate(T, [(0, dict(x=-.07, sway=.10, twist=-.22, look=.16, hip=.50)), (h * .5, dict(hip=.54)), (h, dict(x=.07, sway=-.10, twist=.22, look=-.16, hip=.50)), (h * 1.5, dict(hip=.54))], dict(yaw=.16, lean=.34, nod=-.06, foot_l=(.31, 0, .02), foot_r=(-.31, 0, .02), turn_l=.35, turn_r=-.35, flare_l=.8, flare_r=.8), t)
    for k, s in (("l", 1), ("r", -1)):
        near = max(0., 1 - abs(x - s * .40) / .42); near = near * near * (3 - 2 * near); P["hand_" + k] = (s * .47 * (1 - near) + s * .40 * near, .66 + .05 * near, .30 + .05 * near); P["wrist_" + k] = .5 + .5 * near
    P["blink"] = float(.2 < t / T < .27); v = abs(1 - 2 * u); return P, ("solto", x - P["x"], R_BALL + (.45 - R_BALL) * (1 - (1 - v) ** 1.5), .40)
SHOT = [(0., dict(hip=.60, lean=.12, hand_l=(.08, .86, .30), hand_r=(-.13, .84, .25), wrist_r=.5, wrist_l=0., nod=-.05, foot_l=(.15, 0, -.03), foot_r=(-.15, 0, .05), toe_l=0., toe_r=0., z=0.)),
        (.35, dict(hip=.47, lean=.30, hand_l=(.08, .74, .34), hand_r=(-.13, .72, .30), wrist_r=.6, nod=-.16)),
        (.60, dict(hip=.60, lean=.08, hand_l=(.10, 1.40, .34), hand_r=(-.16, 1.38, .30), wrist_r=-.7, nod=-.2, foot_l=(.15, 0, -.03), foot_r=(-.15, 0, .05), toe_l=0., toe_r=0.)),
        (.78, dict(hip=.88, lean=.0, hand_l=(.06, 1.98, .24), hand_r=(-.24, 1.98, .14), wrist_r=-.95, wrist_l=0., nod=-.24, foot_l=(.14, .22, -.06), foot_r=(-.14, .22, .02), toe_l=.6, toe_r=.6)),
        (.90, dict(hip=.95, lean=-.02, hand_l=(.22, 1.98, .24), hand_r=(-.25, 2.13, .24), wrist_r=1.05, nod=-.24, foot_l=(.14, .29, -.08), foot_r=(-.14, .29, .0), toe_l=.7, toe_r=.7)),
        (1.08, dict(hip=.80, hand_l=(.34, 1.66, .26), hand_r=(-.27, 1.97, .30), wrist_r=1.2, foot_l=(.15, .13, -.05), foot_r=(-.15, .13, .03), toe_l=.35, toe_r=.35)),
        (1.22, dict(hip=.57, lean=.14, hand_l=(.34, 1.28, .30), hand_r=(-.29, 1.73, .30), wrist_r=1.2, nod=-.2, foot_l=(.17, 0, -.03), foot_r=(-.17, 0, .05), toe_l=0., toe_r=0.)),
        (1.45, dict(hip=.62, lean=.06, hand_l=(.40, .95, .22), hand_r=(-.30, 1.74, .30), wrist_r=1.2, nod=-.18)),
        (1.75, dict(hip=.62, hand_l=(.42, .74, .12), hand_r=(-.33, 1.66, .28), wrist_r=1.1, nod=-.14)),
        (2.2, dict(hip=.63, lean=.08, hand_l=(.42, .72, .10), hand_r=(-.42, .72, .10), wrist_r=0., nod=-.05))]
def arremesso(t): return animate(2.25, SHOT, dict(yaw=.62, flare_l=.75, flare_r=.15, turn_l=.05, turn_r=-.05), t, False), ("maos", 0.) if t <= .86 else (None,)
JUMP = [(0., dict(hip=.62, lean=.10, hand_l=(.42, .74, .08), hand_r=(-.42, .74, .08), foot_l=(.16, 0, 0), foot_r=(-.16, 0, 0), toe_l=0., toe_r=0., nod=0.)),
        (.30, dict(hip=.42, lean=.48, hand_l=(.46, .62, -.26), hand_r=(-.46, .62, -.26), nod=-.25, foot_l=(.16, 0, 0), foot_r=(-.16, 0, 0), toe_l=0., toe_r=0.)),
        (.46, dict(hip=.66, lean=.06, hand_l=(.44, 1.50, .22), hand_r=(-.44, 1.50, .22), foot_l=(.16, .02, 0), foot_r=(-.16, .02, 0), toe_l=.5, toe_r=.5, nod=-.2)),
        (.68, dict(hip=1.03, lean=-.04, hand_l=(.38, 2.16, .06), hand_r=(-.38, 2.16, .06), foot_l=(.15, .42, -.14), foot_r=(-.15, .42, -.14), toe_l=.8, toe_r=.8, nod=-.28)),
        (.90, dict(hip=.70, lean=.05, hand_l=(.52, 1.56, .14), hand_r=(-.52, 1.56, .14), foot_l=(.17, .07, 0), foot_r=(-.17, .07, 0), toe_l=.3, toe_r=.3, nod=-.12)),
        (1.04, dict(hip=.47, lean=.36, hand_l=(.50, .86, .16), hand_r=(-.50, .86, .16), foot_l=(.19, 0, 0), foot_r=(-.19, 0, 0), toe_l=0., toe_r=0., nod=-.1)),
        (1.35, dict(hip=.62, lean=.10, hand_l=(.42, .74, .08), hand_r=(-.42, .74, .08), foot_l=(.16, 0, 0), foot_r=(-.16, 0, 0), nod=0.))]
def salto(t): return animate(1.6, JUMP, dict(yaw=.35), t), (None,)
def defesa(t):
    T = 1.6; K = [(0., dict(x=-.22, hip=.46, sway=.05, foot_l=(.06, 0, .0), foot_r=(-.50, 0, .0))), (.2, dict(hip=.49, foot_l=(-.02, .05, 0))), (.4, dict(x=-.10, hip=.47, foot_l=(.16, 0, 0), foot_r=(-.50, 0, 0))),
        (.6, dict(foot_r=(-.28, .05, 0), hip=.49)), (.8, dict(x=.22, hip=.46, sway=-.05, foot_l=(.50, 0, 0), foot_r=(-.06, 0, 0))), (1.0, dict(hip=.49, foot_r=(.02, .05, 0))), (1.2, dict(x=.10, hip=.47, foot_r=(-.16, 0, 0), foot_l=(.50, 0, 0))), (1.4, dict(foot_l=(.28, .05, 0), hip=.49))]
    P = animate(T, K, dict(yaw=.0, lean=.34, nod=-.16, flare_l=.9, flare_r=.9, turn_l=.45, turn_r=-.45, wrist_l=-.5, wrist_r=-.5), t); w = math.sin(2 * math.pi * t / T * 2)
    P["hand_l"] = (.60, .98 + .07 * w, .26); P["hand_r"] = (-.60, .98 - .07 * w, .26); P["look"] = P["x"] * .5; P["blink"] = float(.45 < t / T < .52); return P, (None,)
REACH = [(0., dict(x=0., hip=.56, sway=0., twist=0., look=0., nod=-.08, hand_l=(.48, .86, .24), hand_r=(-.48, .86, .24))),
         (.45, dict(x=.09, hip=.64, sway=-.14, twist=.22, look=.30, nod=-.26, hand_l=(.56, 1.60, .24), hand_r=(-.46, .84, .16))), (.62, dict(x=.09, hip=.64, sway=-.14, twist=.22, look=.30, nod=-.26, hand_l=(.56, 1.62, .24), hand_r=(-.46, .84, .16))),
         (1.0, dict(x=0., hip=.55, sway=0., twist=0., look=0., nod=-.08, hand_l=(.48, .86, .24), hand_r=(-.48, .86, .24))),
         (1.45, dict(x=-.09, hip=.64, sway=.14, twist=-.22, look=-.30, nod=-.26, hand_l=(.46, .84, .16), hand_r=(-.56, 1.60, .24))), (1.62, dict(x=-.09, hip=.64, sway=.14, twist=-.22, look=-.30, nod=-.26, hand_l=(.46, .84, .16), hand_r=(-.56, 1.62, .24)))]
def alcance(t): P = animate(2., REACH, dict(yaw=.0, lean=.16, foot_l=(.25, 0, .02), foot_r=(-.25, 0, .02), wrist_l=-.35, wrist_r=-.35, flare_l=.8, flare_r=.8, turn_l=.3, turn_r=-.3), t); P["blink"] = float(.48 < t / 2 < .54); return P, (None,)
STEP = [(0., dict(x=0., hip=.58, sway=0., foot_l=(.17, 0, 0), foot_r=(-.17, 0, 0), look=0.)), (.22, dict(hip=.56, foot_l=(.34, .10, .06))), (.45, dict(x=.15, hip=.44, sway=-.07, look=.25, foot_l=(.50, 0, .10), foot_r=(-.17, 0, 0))), (.60, dict(x=.15, hip=.45, foot_l=(.50, 0, .10))),
        (.80, dict(hip=.56, foot_l=(.32, .08, .04))), (1.0, dict(x=0., hip=.58, sway=0., foot_l=(.17, 0, 0), foot_r=(-.17, 0, 0), look=0.)), (1.22, dict(hip=.56, foot_r=(-.34, .10, .06))), (1.45, dict(x=-.15, hip=.44, sway=.07, look=-.25, foot_r=(-.50, 0, .10), foot_l=(.17, 0, 0))), (1.60, dict(x=-.15, hip=.45, foot_r=(-.50, 0, .10))), (1.80, dict(hip=.56, foot_r=(-.32, .08, .04)))]
def avanco(t): P = animate(2., STEP, dict(yaw=.0, lean=.22, nod=-.08, turn_l=.3, turn_r=-.3, flare_l=.8, flare_r=.8), t); s = P["x"] / .15; P["hand_l"] = (.50, .86 - .05 * s, .20 - .14 * s); P["hand_r"] = (-.50, .86 + .05 * s, .20 + .14 * s); return P, (None,)
# ------------------------------------------------------------------ um movimento para cada exercício
def swap(d):
    """A mesma pose vista no espelho: serve para repetir o movimento do outro lado."""
    o = {}
    for k, v in d.items():
        if k in ("x", "sway", "twist", "look", "yaw"): o[k] = -v
        elif k[-2:] == "_l" or k[-2:] == "_r":
            q = k[:-1] + ("r" if k[-1] == "l" else "l"); o[q] = (-v[0], v[1], v[2]) if np.ndim(v) else (-v if k[:4] == "turn" else v)
        else: o[k] = v
    return o
def sides(half, T): return half + [(t + T / 2, swap(d)) for t, d in half]
def bump(t, a, b): return math.sin(math.pi * (t - a) / (b - a)) if a < t < b else 0.
def lids(P, t, T, at=.5): P["blink"] = float(at < t / T < at + .06); return P
def polichinelo(t):
    T = 1.; k = .5 - .5 * math.cos(2 * math.pi * t / T); h = abs(math.sin(2 * math.pi * t / T)); P = dict(BASE); a = .12 + k * 2.75
    P.update(hip=.60 + .07 * h, lean=.05, nod=-.06 - .08 * k, flare_l=1.2, flare_r=1.2, turn_l=.3, turn_r=-.3)
    for s, q in ((1, "l"), (-1, "r")): P["hand_" + q] = (s * (.33 + .62 * math.sin(a)), 1.16 - .62 * math.cos(a) * (1 if a < 1.57 else 1.35), .10); P["foot_" + q] = (s * (.13 + .30 * k), .075 * h, 0); P["toe_" + q] = .45 * h; P["wrist_" + q] = -.2
    return lids(P, t, T), (None,)
def corrida(t, T, lift, hip, lean, arm, yaw):
    P = dict(BASE); w = 2 * math.pi * t / T; P.update(yaw=yaw, hip=hip + .035 * abs(math.sin(w)), lean=lean, twist=.16 * math.sin(w), look=-.1 * math.sin(w), nod=-.05, flare_l=.45, flare_r=.45)
    for s, q in ((1, "l"), (-1, "r")):
        u = max(0., s * math.sin(w)) ** .8; v = s * math.sin(w); P["foot_" + q] = (s * .14, lift * u, .30 * lift / .4 * u); P["toe_" + q] = .5 * u
        P["hand_" + q] = (s * .40, .98 - arm * v * .9, .20 - arm * v * 1.5); P["wrist_" + q] = -.2
    return lids(P, t, T, .2), (None,)
def joelhos(t): return corrida(t, .7, .46, .64, .06, .17, .38)
def pes_rapidos(t): return corrida(t, .42, .13, .52, .30, .09, .0)
SQ = [(0., dict(hip=.62, lean=.10, hand_l=(.36, .95, .30), hand_r=(-.36, .95, .30), foot_l=(.21, 0, 0), foot_r=(-.21, 0, 0), toe_l=0., toe_r=0., nod=-.05)),
      (.42, dict(hip=.385, lean=.50, hand_l=(.24, .84, .46), hand_r=(-.24, .84, .46), nod=-.28)), (.58, dict(hip=.385, lean=.48, hand_l=(.36, .66, .10), hand_r=(-.36, .66, .10), nod=-.26, foot_l=(.21, 0, 0), foot_r=(-.21, 0, 0), toe_l=0., toe_r=0.)),
      (.74, dict(hip=.68, lean=.04, hand_l=(.42, 1.60, .20), hand_r=(-.42, 1.60, .20), foot_l=(.20, .03, 0), foot_r=(-.20, .03, 0), toe_l=.6, toe_r=.6)),
      (.98, dict(hip=1.08, lean=-.05, hand_l=(.36, 2.24, .05), hand_r=(-.36, 2.24, .05), foot_l=(.17, .48, -.10), foot_r=(-.17, .48, -.10), toe_l=.9, toe_r=.9, nod=-.25)),
      (1.22, dict(hip=.68, lean=.08, hand_l=(.52, 1.50, .16), hand_r=(-.52, 1.50, .16), foot_l=(.21, .03, 0), foot_r=(-.21, .03, 0), toe_l=.2, toe_r=.2)),
      (1.36, dict(hip=.47, lean=.36, hand_l=(.46, .95, .28), hand_r=(-.46, .95, .28), foot_l=(.21, 0, 0), foot_r=(-.21, 0, 0), toe_l=0., toe_r=0.))]
def agacha_salta(t): return lids(animate(1.75, SQ, dict(yaw=.30, turn_l=.35, turn_r=-.35, flare_l=.7, flare_r=.7), t), t, 1.75, .1), (None,)
F0 = dict(foot_l=(.17, 0, .02), foot_r=(-.17, 0, .02), toe_l=0., toe_r=0.); FB = dict(foot_l=(.17, 0, -.66), foot_r=(-.17, 0, -.66), toe_l=1.0, toe_r=1.0); DN = dict(hand_l=(.26, .16, .50), hand_r=(-.26, .16, .50), wrist_l=-1.2, wrist_r=-1.2)
BURP = [(0., dict(hip=.62, lean=.10, hand_l=(.42, .74, .10), hand_r=(-.42, .74, .10), wrist_l=0., wrist_r=0., nod=-.05, z=0., **F0)), (.38, dict(hip=.36, lean=1.02, nod=-.5, z=.02, **F0, **DN)), (.50, dict(hip=.38, lean=1.10, **F0, **DN)),
        (.74, dict(hip=.40, lean=1.36, z=-.14, nod=-.75, **FB, **DN)), (1.02, dict(hip=.36, lean=1.36, z=-.14, nod=-.75, **FB, **DN)), (1.26, dict(hip=.38, lean=1.06, z=.02, nod=-.5, **F0, **DN)),
        (1.48, dict(hip=.66, lean=.10, hand_l=(.42, 1.50, .22), hand_r=(-.42, 1.50, .22), wrist_l=0., wrist_r=0., nod=-.15, foot_l=(.17, .02, 0), foot_r=(-.17, .02, 0), toe_l=.5, toe_r=.5)),
        (1.70, dict(hip=1.03, lean=-.05, hand_l=(.34, 2.22, .05), hand_r=(-.34, 2.22, .05), foot_l=(.16, .43, -.12), foot_r=(-.16, .43, -.12), toe_l=.9, toe_r=.9, nod=-.25)), (1.92, dict(hip=.66, lean=.10, hand_l=(.50, 1.45, .16), hand_r=(-.50, 1.45, .16), foot_l=(.17, .03, 0), foot_r=(-.17, .03, 0), toe_l=.2, toe_r=.2)), (2.06, dict(hip=.50, lean=.32, hand_l=(.46, .90, .2), hand_r=(-.46, .90, .2), **F0))]
def burpee(t): return lids(animate(2.4, BURP, dict(yaw=.95, turn_l=.1, turn_r=-.1), t), t, 2.4, .05), (None,)
def vai_volta(t):
    T = 2.4; H = [(0., dict(x=.30, hip=.42, sway=-.30, lean=.92, look=.15, nod=-.35, hand_l=(.30, .13, .32), hand_r=(-.50, .80, -.12), foot_l=(.56, 0, .06), foot_r=(-.02, 0, -.06))), (.16, dict(x=.30, hip=.42, sway=-.30, lean=.92, look=.15, nod=-.35, hand_l=(.30, .12, .32), hand_r=(-.50, .80, -.12), foot_l=(.56, 0, .06), foot_r=(-.02, 0, -.06))),
        (.46, dict(x=.14, hip=.56, sway=.08, lean=.34, look=-.45, nod=-.1, hand_l=(.42, 1.02, .28), hand_r=(-.44, .86, -.16), foot_l=(.40, .10, 0), foot_r=(-.16, 0, 0))), (.76, dict(x=-.06, hip=.59, sway=.10, lean=.32, look=-.45, hand_l=(.44, .84, -.16), hand_r=(-.42, 1.02, .28), foot_l=(.12, 0, 0), foot_r=(-.34, .14, 0))), (1.0, dict(foot_r=(-.56, 0, .06)))]
    return lids(animate(T, sides(H, T), dict(turn_l=.35, turn_r=-.35, flare_l=.6, flare_r=.6), t), t, T, .3), (None,)
def patinador(t):
    T = 1.9; H = [(0., dict(x=.34, hip=.48, sway=-.16, twist=-.35, lean=.42, look=.10, nod=-.2, hand_r=(.06, .62, .42), hand_l=(.52, .92, -.22), foot_l=(.42, 0, .04), foot_r=(.14, .16, -.34), toe_r=.7, toe_l=0.)), (.18, dict(x=.35, hip=.45, sway=-.16, twist=-.35, hand_r=(.06, .58, .42), hand_l=(.52, .92, -.22), foot_l=(.42, 0, .04), foot_r=(.16, .18, -.34))),
        (.48, dict(x=.10, hip=.72, sway=.10, twist=.0, lean=.20, look=-.2, hand_r=(-.50, 1.05, .12), hand_l=(.50, 1.05, .12), foot_l=(.24, .16, -.06), foot_r=(-.12, .18, 0), toe_l=.6, toe_r=.2)), (.80, dict(x=-.24, hip=.60, foot_r=(-.42, .02, .04), foot_l=(-.02, .18, -.22)))]
    return lids(animate(T, sides(H, T), dict(turn_l=.15, turn_r=-.15, flare_l=.7, flare_r=.7), t), t, T, .28), (None,)
def rebote(t):
    T = 1.9; K = [(0., dict(hip=.56, lean=.16, hand_l=(.46, .98, .22), hand_r=(-.46, .98, .22), nod=-.35, **F0)), (.34, dict(hip=.41, lean=.42, hand_l=(.46, .72, -.12), hand_r=(-.46, .72, -.12), nod=-.5, **F0)), (.50, dict(hip=.70, lean=.02, hand_l=(.34, 1.70, .18), hand_r=(-.34, 1.70, .18), foot_l=(.17, .04, 0), foot_r=(-.17, .04, 0), toe_l=.6, toe_r=.6)),
        (.74, dict(hip=1.02, lean=-.04, hand_l=(.15, 2.10, .16), hand_r=(-.15, 2.10, .16), nod=-.45, foot_l=(.17, .42, -.14), foot_r=(-.17, .42, -.14), toe_l=.9, toe_r=.9)), (.98, dict(hip=.66, lean=.08, hand_l=(.17, 1.66, .30), hand_r=(-.17, 1.66, .30), nod=-.2, foot_l=(.23, .03, 0), foot_r=(-.23, .03, 0), toe_l=.2, toe_r=.2)), (1.14, dict(hip=.46, lean=.30, hand_l=(.17, 1.02, .34), hand_r=(-.17, 1.02, .34), nod=-.1, foot_l=(.25, 0, 0), foot_r=(-.25, 0, 0), toe_l=0., toe_r=0.)), (1.55, dict(hip=.56, lean=.18, hand_l=(.17, 1.00, .34), hand_r=(-.17, 1.00, .34), foot_l=(.22, 0, 0), foot_r=(-.22, 0, 0)))]
    P = animate(T, K, dict(yaw=.0, flare_l=.9, flare_r=.9, wrist_l=-.3, wrist_r=-.3), t); P = lids(P, t, T, .75)
    if t < .74: return P, ("solto", 0., 2.36 - .10 * (t / .74) ** 2, .20)
    return P, (("solto", 0., (P["hand_l"][1] + .05 + .10 * max(0., 1 - (t - .74) / .3)), P["hand_l"][2] + .06) if t < 1.62 else None,) if t >= 1.62 else ("solto", 0., P["hand_l"][1] + .05 + .10 * max(0., 1 - (t - .74) / .3), P["hand_l"][2] + .06)
def cantos(t):
    T = 3.2; LOW = dict(x=-.16, hip=.41, sway=.26, lean=.86, look=-.2, nod=-.35, hand_r=(-.38, .20, .32), hand_l=(.46, .80, -.1), foot_r=(-.44, 0, .06), foot_l=(.16, 0, -.05), toe_l=0., toe_r=0.); HI = dict(x=.14, hip=.80, sway=-.16, lean=.0, look=.3, nod=-.35, hand_l=(.50, 1.98, .16), hand_r=(-.44, .86, .0), foot_l=(.28, .14, 0), foot_r=(-.04, .22, -.12), toe_l=.6, toe_r=.8)
    MID = dict(x=.0, hip=.56, sway=0., lean=.26, look=.2, nod=-.15, hand_l=(.46, .98, .24), hand_r=(-.46, .90, .20), foot_l=(.26, 0, 0), foot_r=(-.22, 0, 0), toe_l=0., toe_r=0.)
    H = [(0., LOW), (.14, LOW), (.44, MID), (.74, HI), (1.02, dict(MID, x=.12, foot_l=(.30, 0, 0), foot_r=(.0, 0, 0))), (1.30, dict(x=.14, hip=.52))]
    return lids(animate(T, sides(H, T), dict(turn_l=.3, turn_r=-.3, flare_l=.7, flare_r=.7), t), t, T, .12), (None,)
def quatro(t):
    G = dict(hand_l=(.46, .98, .24), hand_r=(-.46, .98, .24)); C = dict(x=0., hip=.57, sway=0., lean=.20, look=0., nod=-.1, **G, **F0); T = 3.6
    K = [(0., C), (.18, dict(hip=.45, lean=.36, hand_l=(.46, .70, -.1), hand_r=(-.46, .70, -.1), **F0)), (.46, dict(hip=.98, lean=-.03, hand_l=(.36, 2.12, .08), hand_r=(-.36, 2.12, .08), foot_l=(.16, .38, -.1), foot_r=(-.16, .38, -.1), toe_l=.8, toe_r=.8)), (.74, dict(hip=.50, lean=.30, **G, **F0)), (.90, C),
         (1.16, dict(hip=.375, lean=.48, nod=-.3, hand_l=(.22, .84, .44), hand_r=(-.22, .84, .44))), (1.40, dict(hip=.375, lean=.48, hand_l=(.22, .84, .44), hand_r=(-.22, .84, .44))), (1.66, C), (1.84, dict(foot_l=(.34, .10, 0), foot_r=(-.17, 0, .02))), (2.02, dict(x=.28, hip=.46, sway=-.10, look=.3, foot_l=(.56, 0, .04), foot_r=(-.10, 0, .02))), (2.20, dict(x=.28, hip=.46, sway=-.10, foot_l=(.56, 0, .04))), (2.52, C),
         (2.72, dict(foot_r=(-.34, .10, 0), foot_l=(.17, 0, .02))), (2.90, dict(x=-.28, hip=.46, sway=.10, look=-.3, foot_r=(-.56, 0, .04), foot_l=(.10, 0, .02))), (3.08, dict(x=-.28, hip=.46, sway=.10, foot_r=(-.56, 0, .04), foot_l=(.10, 0, .02)))]
    return lids(animate(T, K, dict(turn_l=.3, turn_r=-.3, flare_l=.8, flare_r=.8), t), t, T, .44), (None,)
def laser(t):
    G = dict(hand_l=(.46, .98, .24), hand_r=(-.46, .98, .24)); C = dict(hip=.57, lean=.20, nod=-.1, **G, **F0); T = 2.4
    K = [(0., C), (.20, dict(hip=.44, lean=.38, hand_l=(.48, .72, -.12), hand_r=(-.48, .72, -.12), **F0)), (.52, dict(hip=1.0, lean=.22, nod=-.05, hand_l=(.60, 1.40, .22), hand_r=(-.60, 1.40, .22), foot_l=(.20, .62, .10), foot_r=(-.20, .62, .10), toe_l=.4, toe_r=.4)), (.84, dict(hip=.48, lean=.34, **G, **F0)), (1.04, C), (1.36, dict(hip=.335, lean=.74, nod=.06, hand_l=(.36, .86, .40), hand_r=(-.36, .86, .40))), (1.74, dict(hip=.335, lean=.74, nod=.06, hand_l=(.36, .86, .40), hand_r=(-.36, .86, .40))), (2.10, C)]
    return lids(animate(T, K, dict(yaw=.2, turn_l=.3, turn_r=-.3, flare_l=.8, flare_r=.8), t), t, T, .44), (None,)
def conduz(t):
    """Corre de um lado ao outro quicando a bola com a mão de fora."""
    T = 2.4; h = T / 2; go = 1 if t < h else -1; u = (t % h) / h; e = u * u * (3 - 2 * u); P = dict(BASE); w = 2 * math.pi * t / .6
    turn = max(0., abs(2 * u - 1) * 2 - 1); P.update(x=go * (-.34 + .68 * e), yaw=go * .75 * (1 - .75 * turn ** 2), hip=.54 + .03 * abs(math.sin(w)) - .06 * turn, lean=.34, sway=-go * .06, look=go * .1, nod=-.12, flare_l=.8, flare_r=.8)
    s = -1 if go > 0 else 1; k = "r" if s < 0 else "l"; o = "l" if s < 0 else "r"; b = .4; d = math.cos(2 * math.pi * (t % b) / b); P["hand_" + k] = (s * .38, .74 + .065 * d, .34); P["wrist_" + k] = .9 - .18 * d; P["hand_" + o] = (-s * .42, .98, .22)
    c, n = math.cos(P["yaw"]), math.sin(P["yaw"])
    for q, m in (("l", 1), ("r", -1)): v = m * math.sin(w); up_ = max(0., v); z = .16 * math.cos(w) * m * (1 - turn); x = P["x"] * 1. + m * .16; P["foot_" + q] = (x * c - 0 * n, .12 * up_ * (1 - turn), x * n + z); P["toe_" + q] = .4 * up_ * (1 - turn)
    v = abs(1 - 2 * ((t % b) / b)); return lids(P, t, T, .1), ("solto", s * .38, R_BALL + (.53 - R_BALL) * (1 - (1 - v) ** 1.6), .44)
def niveis(t):
    """Dois dribles altos em pé, quatro baixos agachado."""
    T = 2.8; low = t >= 1.2; b = .6 if not low else .4; u = ((t - 1.2) if low else t) % b / b; d = math.cos(2 * math.pi * u)
    P = animate(T, [(0, dict(hip=.60, lean=.18, hand_l=(.44, .90, .22), nod=-.04, g=.86)), (1.0, dict(hip=.60, lean=.18, hand_l=(.44, .90, .22), nod=-.04, g=.86)), (1.3, dict(hip=.40, lean=.52, hand_l=(.46, .74, .34), nod=-.3, g=.56)), (2.6, dict(hip=.40, lean=.52, hand_l=(.46, .74, .34), nod=-.3, g=.56))], dict(yaw=.40, foot_l=(.27, 0, .08), foot_r=(-.25, 0, -.08), flare_l=.9, flare_r=.8), t)
    g = P.pop("g"); P["hand_r"] = (-.42, g - .05 * (1 - d), .34); P["wrist_r"] = .85 - .2 * d; v = abs(1 - 2 * u); top = g - .215; return lids(P, t, T, .3), ("solto", -.42, R_BALL + (top - R_BALL) * (1 - (1 - v) ** 1.6), .44)
def alturas(t):
    """Joelhos dobrados o tempo todo: três dribles baixos, dois na altura da cintura e dois acima dela."""
    T = 3.2; k = 0 if t < 1.08 else 1 if t < 2.08 else 2; b = (.36, .5, .56)[k]; u = ((t - (0., 1.08, 2.08)[k]) % b) / b; d = math.cos(2 * math.pi * u)
    P = animate(T, [(0, dict(hip=.42, lean=.46, hand_l=(.46, .74, .32), nod=-.24, g=.54)), (.95, dict(hip=.42, lean=.46, hand_l=(.46, .74, .32), nod=-.24, g=.54)), (1.22, dict(hip=.475, lean=.30, hand_l=(.46, .82, .28), nod=-.12, g=.76)), (1.95, dict(hip=.475, lean=.30, hand_l=(.46, .82, .28), nod=-.12, g=.76)), (2.22, dict(hip=.49, lean=.20, hand_l=(.45, .88, .24), nod=-.04, g=1.0)), (2.98, dict(hip=.49, lean=.20, hand_l=(.45, .88, .24), nod=-.04, g=1.0))], dict(yaw=.40, foot_l=(.28, 0, .08), foot_r=(-.26, 0, -.08), flare_l=.9, flare_r=.8), t)
    g = P.pop("g"); P["hip"] += .010 * d; P["hand_r"] = (-.42, g - .05 * (1 - d), .34); P["wrist_r"] = .85 - .2 * d; v = abs(1 - 2 * u); top = g - .215; return lids(P, t, T, .3), ("solto", -.42, R_BALL + (top - R_BALL) * (1 - (1 - v) ** 1.6), .44)
def toque(t):
    """Dribla com uma mão e a outra vai a dois alvos: um no alto, outro embaixo."""
    T = 2.8; P, ball = drible(t % 1.4); q = animate(T, [(0., dict(hand_l=(.42, .84, .30), dx=0., dh=0., sw=0., wr=.2)), (.45, dict(hand_l=(.62, 1.66, .22), dx=.07, dh=.05, sw=-.10, wr=-.4)), (.62, dict(hand_l=(.62, 1.68, .22), dx=.07, dh=.05, sw=-.10, wr=-.4)), (1.1, dict(hand_l=(.42, .84, .30), dx=0., dh=0., sw=0., wr=.2)), (1.4, dict(hand_l=(.42, .84, .30), dh=0., sw=0.)), (1.85, dict(hand_l=(.70, .62, .30), dx=.10, dh=-.11, sw=-.16, wr=-.2)), (2.02, dict(hand_l=(.70, .60, .30), dx=.10, dh=-.11, sw=-.16, wr=-.2)), (2.5, dict(hand_l=(.42, .84, .30), dx=0., dh=0., sw=0., wr=.2))], {}, t)
    P["hand_l"] = q["hand_l"]; P["hip"] += q["dh"]; P["sway"] += q["sw"]; P["wrist_l"] = q["wr"]; P["look"] += .25 * bump(t, .1, 1.0) + .3 * bump(t, 1.5, 2.4); P["x"] = q["dx"]; P["hand_r"] = (P["hand_r"][0] - q["dx"], P["hand_r"][1], P["hand_r"][2]); P["yaw"] = .16; return P, ("solto", ball[1] - q["dx"], ball[2], ball[3])
def corte(t):
    T = 1.5; H = [(0., dict(x=-.04, hip=.54, twist=-.35, sway=.05, look=.0, nod=-.15, hand_r=(-.58, 1.70, .12), hand_l=(.44, .92, .20), wrist_r=-.5)), (.22, dict(x=.10, hip=.47, twist=.45, sway=-.06, hand_r=(.22, .80, .46), hand_l=(.50, 1.04, .02), wrist_r=.2, foot_l=(.34, 0, .04), foot_r=(-.24, 0, -.04))), (.46, dict(x=.06, hip=.52, twist=.40, hand_r=(-.10, .86, .40), hand_l=(.56, 1.52, .10)))]
    return lids(animate(T, sides(H, T), dict(lean=.20, turn_l=.3, turn_r=-.3, flare_l=.8, flare_r=.8), t), t, T, .4), (None,)
def pegar(t):
    """Dois passos para o lado, salto curto e a bola na ponta dos dedos."""
    T = 2.4; H = [(0., dict(x=0., hip=.54, sway=0., lean=.24, look=0., nod=-.15, hand_l=(.46, .96, .24), hand_r=(-.46, .96, .24), foot_l=(.20, 0, 0), foot_r=(-.20, 0, 0), toe_l=0., toe_r=0.)), (.20, dict(hip=.52, look=.2, foot_l=(.36, .09, .02), foot_r=(-.20, 0, 0))), (.36, dict(x=.16, hip=.48, lean=.28, hand_l=(.44, .86, .20), hand_r=(-.46, .90, .20), foot_l=(.44, 0, 0), foot_r=(-.06, .05, 0))),
        (.62, dict(x=.26, hip=.80, sway=-.14, lean=.0, look=.28, nod=-.42, hand_l=(.36, 2.02, .16), hand_r=(-.46, .98, .02), foot_l=(.40, .16, -.04), foot_r=(.02, .26, -.16), toe_l=.7, toe_r=.8)), (.86, dict(x=.24, hip=.52, sway=-.04, lean=.22, look=.1, nod=-.15, hand_l=(.42, 1.34, .26), hand_r=(-.46, .92, .20), foot_l=(.42, 0, 0), foot_r=(.04, 0, 0), toe_l=0., toe_r=0.)), (1.04, dict(x=.12, hip=.55, hand_l=(.46, .98, .24), foot_l=(.32, .06, 0), foot_r=(-.10, 0, 0)))]
    return lids(animate(T, sides(H, T), dict(turn_l=.3, turn_r=-.3, flare_l=.8, flare_r=.8, wrist_l=-.3, wrist_r=-.3), t), t, T, .45), (None,)
def desvio(t):
    T = 2.2; H = [(0., dict(x=0., hip=.54, sway=0., lean=.26, look=0., nod=-.30, hand_l=(.46, 1.02, .24), hand_r=(-.46, 1.02, .24), foot_l=(.20, 0, 0), foot_r=(-.20, 0, 0))), (.16, dict(hip=.50, foot_l=(.40, .10, 0), foot_r=(-.20, 0, 0))), (.36, dict(x=.30, hip=.42, sway=-.22, lean=.34, look=-.35, nod=-.35, hand_l=(.52, .90, .10), hand_r=(-.36, 1.34, .30), foot_l=(.56, 0, .04), foot_r=(.0, 0, 0))), (.62, dict(x=.30, hip=.42, sway=-.22, look=-.35, hand_l=(.52, .90, .10), hand_r=(-.36, 1.34, .30), foot_l=(.56, 0, .04), foot_r=(.0, 0, 0))), (.86, dict(x=.14, hip=.50, foot_l=(.40, .06, 0), foot_r=(-.08, 0, 0)))]
    return lids(animate(T, sides(H, T), dict(turn_l=.35, turn_r=-.35, flare_l=.9, flare_r=.9), t), t, T, .05), (None,)
def barreiras(t):
    T = 2.4; H = [(0., dict(x=-.30, hip=.58, sway=0., foot_l=(-.14, 0, 0), foot_r=(-.46, 0, 0), look=.2, hand_l=(.46, .98, .20), hand_r=(-.46, .98, .20))), (.24, dict(x=-.16, hip=.66, sway=.06, foot_l=(.04, .40, .10), foot_r=(-.40, 0, 0), hand_l=(.56, 1.20, .10), hand_r=(-.50, 1.10, .14))), (.46, dict(x=.06, hip=.60, foot_l=(.26, 0, 0), foot_r=(-.32, .04, 0))), (.70, dict(x=.22, hip=.66, sway=-.06, foot_r=(-.02, .40, .10), foot_l=(.40, 0, 0), hand_l=(.50, 1.10, .14), hand_r=(-.56, 1.20, .10))), (.94, dict(x=.30, hip=.56, sway=0., foot_r=(.14, 0, 0), foot_l=(.46, 0, 0), hand_l=(.46, .98, .20), hand_r=(-.46, .98, .20)))]
    return lids(animate(T, sides(H, T), dict(lean=.14, nod=.05, turn_l=.2, turn_r=-.2, flare_l=.8, flare_r=.8), t), t, T, .2), (None,)
def resposta(t):
    """Corre até a resposta de um lado e toca com a palma; volta e toca a do outro."""
    T = 2.6; H = [(0., dict(x=0., hip=.56, sway=0., lean=.20, look=0., nod=-.1, twist=0., hand_l=(.46, .94, .24), hand_r=(-.46, .94, .24), foot_l=(.18, 0, 0), foot_r=(-.18, 0, 0))), (.20, dict(hip=.54, look=.35, foot_l=(.36, .11, .02), foot_r=(-.18, 0, 0))), (.46, dict(x=.26, hip=.50, sway=-.08, twist=.15, look=.3, hand_l=(.58, 1.34, .26), hand_r=(-.46, .84, -.06), foot_l=(.52, 0, .04), foot_r=(-.06, 0, 0))), (.72, dict(x=.27, hip=.49, sway=-.08, twist=.15, look=.3, hand_l=(.60, 1.34, .26), hand_r=(-.46, .84, -.06), foot_l=(.52, 0, .04), foot_r=(-.06, 0, 0))), (.98, dict(x=.10, hip=.54, foot_l=(.32, .09, .02), foot_r=(-.14, 0, 0)))]
    return lids(animate(T, sides(H, T), dict(turn_l=.3, turn_r=-.3, flare_l=.8, flare_r=.8, wrist_l=-.5, wrist_r=-.5), t), t, T, .4), (None,)
# ------------------------------------------------------------------ abdominais (deitado: a frente do corpo aponta para cima; yaw vira o boneco de lado para a câmera)
SIDE = 1.12
def abdominal(t):
    T = 2.0; LIE = dict(lean=-1.42, nod=-.72, hand_l=(.25, .40, -.78), hand_r=(-.25, .40, -.78)); UP = dict(lean=.16, nod=-.12, hand_l=(.27, .98, .10), hand_r=(-.27, .98, .10))
    P = animate(T, [(0., LIE), (.12, LIE), (.48, dict(lean=-.72, nod=-.45, hand_l=(.26, .86, -.50), hand_r=(-.26, .86, -.50))), (.85, UP), (1.02, UP), (1.45, dict(lean=-.72, nod=-.45, hand_l=(.26, .86, -.50), hand_r=(-.26, .86, -.50))), (1.88, LIE)], dict(dx=.15, yaw=SIDE, hip=.20, x=-.06, flare_l=3., flare_r=3., kpole=(.1, 1, .3), foot_l=(.15, 0, .36), foot_r=(-.15, 0, .36), turn_l=0., turn_r=0.), t)
    return lids(P, t, T, .42), (None,)
def bicicleta(t):
    """Ombros fora do chão; um joelho vem ao cotovelo contrário enquanto a outra perna estica."""
    T = 1.5; H = [(0., dict(twist=.42, sway=.0, foot_l=(.12, .02, .60), foot_r=(-.13, .40, .16), hand_l=(.20, .74, -.26), hand_r=(-.36, .62, -.50), look=.2)), (.10, dict(twist=.42, foot_l=(.12, .02, .60), foot_r=(-.13, .40, .16))), (.38, dict(twist=0., foot_l=(.13, .26, .36), foot_r=(-.13, .26, .36)))]
    P = animate(T, sides(H, T), dict(yaw=SIDE, hip=.20, x=-.06, lean=-.92, nod=-.45, flare_l=3., flare_r=3., kpole=(.1, 1, -.25), toe_l=-.5, toe_r=-.5, turn_l=0., turn_r=0.), t); return lids(P, t, T, .3), (None,)
def canivete(t):
    T = 2.0; LIE = dict(lean=-1.42, nod=-.75, hand_l=(.20, .22, -1.02), hand_r=(-.20, .22, -1.02), foot_l=(.10, .03, .58), foot_r=(-.10, .03, .58)); UP = dict(lean=-.52, nod=-.30, hand_l=(.14, .74, .20), hand_r=(-.14, .74, .20), foot_l=(.10, .46, .36), foot_r=(-.10, .46, .36))
    MID = dict(lean=-1.0, nod=-.55, hand_l=(.24, .98, -.50), hand_r=(-.24, .98, -.50), foot_l=(.10, .27, .51), foot_r=(-.10, .27, .51))
    P = animate(T, [(0., LIE), (.18, LIE), (.50, MID), (.82, UP), (1.0, UP), (1.42, MID), (1.82, LIE)], dict(dx=.17, yaw=SIDE, hip=.20, x=-.02, flare_l=.6, flare_r=.6, kpole=(.1, 1, .1), toe_l=-.9, toe_r=-.9, turn_l=0., turn_r=0.), t); return lids(P, t, T, .45), (None,)
def escalador(t):
    T = .9; H = [(0., dict(foot_l=(.13, .05, .02), foot_r=(-.16, 0, -.70), toe_l=.5, toe_r=1.0, hip=.43)), (.10, dict(foot_l=(.13, .05, .02), foot_r=(-.16, 0, -.70), hip=.43)), (.225, dict(foot_l=(.15, .12, -.34), foot_r=(-.15, .06, -.38), hip=.47))]
    return lids(animate(T, sides(H, T), dict(yaw=SIDE, lean=1.34, nod=-.80, z=-.10, x=-.10, flare_l=.6, flare_r=.6, hand_l=(.25, .16, .54), hand_r=(-.25, .16, .54), wrist_l=-1.2, wrist_r=-1.2, turn_l=0., turn_r=0.), t), t, T, .3), (None,)
def prancha(t):
    """Parado na posição: só a respiração e um leve tremor de esforço."""
    T = 2.; w = math.sin(2 * math.pi * t / T); P = dict(BASE); P.update(yaw=SIDE, hip=.30 + .012 * w, lean=1.40 + .012 * w, nod=-.78 - .05 * w, x=-.08, z=-.08, sway=.008 * math.sin(6 * math.pi * t / T), epole=(0, -1, 0), hand_l=(.20, .085, .66), hand_r=(-.20, .085, .66), wrist_l=0., wrist_r=0., foot_l=(.12, 0, -.74), foot_r=(-.12, 0, -.74), toe_l=1.0, toe_r=1.0, turn_l=0., turn_r=0.)
    return lids(P, t, T, .6), (None,)
def flexao(t):
    """Mãos no chão um pouco além dos ombros, corpo reto: desce o peito até perto do chão e empurra de volta."""
    T = 2.0; UP = dict(hip=.40, lean=1.36, nod=-.72); DOWN = dict(hip=.17, lean=1.50, nod=-.50)
    P = animate(T, [(0., UP), (.22, UP), (.92, DOWN), (1.08, DOWN), (1.72, UP)], dict(yaw=SIDE, x=-.10, z=-.10, flare_l=.6, flare_r=.6, hand_l=(.30, .16, .52), hand_r=(-.30, .16, .52),
        wrist_l=-1.2, wrist_r=-1.2, epole=(0, .6, -1), foot_l=(.10, 0, -.76), foot_r=(-.10, 0, -.76), toe_l=1.0, toe_r=1.0, turn_l=0., turn_r=0.), t)
    return lids(P, t, T, .6), (None,)
# ------------------------------------------------------------------ um gesto próprio para os exercícios que dividiam o mesmo boneco
def hesita(t):
    """Dois dribles, para a bola na mão e os ombros sobem, toca com a outra."""
    if t < 1.4: return drible(t)
    u = t - 1.4; P, _ = drible(0.); q = animate(1.0, [(0., dict(h=0., n=0., hand_l=(.40, .74, .30), w=.3)), (.20, dict(h=.07, n=-.16, hand_l=(.46, .96, .28), w=.0)), (.42, dict(h=.08, n=-.18, hand_l=(.62, 1.62, .24), w=-.4)), (.60, dict(h=.08, n=-.18, hand_l=(.62, 1.64, .24), w=-.4)), (1., dict(h=0., n=0., hand_l=(.40, .74, .30), w=.3))], {}, u, False)
    P["hip"] += q["h"]; P["nod"] += q["n"]; P["hand_l"] = q["hand_l"]; P["wrist_l"] = q["w"]; P["look"] = .28 * bump(u, 0, 1); P["hand_r"] = (-.40, .80 + q["h"] * 1.6, .30); return P, ("solto", -.40, .585 + q["h"] * 1.6, .40)
def pega_drible(t):
    """Dribla sem parar e a mão livre pega as bolas que caem, uma de cada lado da cabeça."""
    T = 2.8; P, ball = drible(t % 1.4); q = animate(T, [(0., dict(hand_l=(.42, .90, .30), h=0., l=0.)), (.42, dict(hand_l=(.54, 1.84, .20), h=.08, l=.3)), (.60, dict(hand_l=(.52, 1.74, .24), h=.05, l=.3)), (1.05, dict(hand_l=(.42, .90, .30), h=0., l=0.)), (1.5, dict(hand_l=(.42, .90, .30), h=0., l=0.)), (1.86, dict(hand_l=(.20, 1.96, .22), h=.09, l=-.1)), (2.04, dict(hand_l=(.22, 1.86, .26), h=.06, l=-.1)), (2.5, dict(hand_l=(.42, .90, .30), h=0., l=0.))], {}, t)
    P["hand_l"] = q["hand_l"]; P["hip"] += q["h"]; P["nod"] -= q["h"] * 3; P["look"] += q["l"]; P["wrist_l"] = -.5; P["yaw"] = .16; return P, ball
def duplo(t):
    """Toca de um lado, troca a bola de mão no meio e toca do outro."""
    def half(u):
        if u >= .7: return crossover(u - .7)
        P, _ = crossover(0.); v = u / .7; d = math.cos(2 * math.pi * v); q = animate(.7, [(0., dict(h=(.47, .66, .30), w=.5)), (.30, dict(h=(.60, 1.34, .26), w=-.4)), (.42, dict(h=(.60, 1.34, .26), w=-.4)), (.7, dict(h=(.47, .66, .30), w=.5))], {}, u, False)
        P["hand_l"] = q["h"]; P["wrist_l"] = q["w"]; P["hand_r"] = (-.40, .71 - .05 * (1 - d), .35); P["look"] += .25 * bump(u, 0, .7); s = abs(1 - 2 * v); return P, ("solto", -.40 - P["x"], R_BALL + (.45 - R_BALL) * (1 - (1 - s) ** 1.5), .40)
    if t < 1.4: return half(t)
    P, b = half(t - 1.4); bl = P["blink"]; P = swap(P); P["blink"] = bl; return P, (b[0], -b[1], b[2], b[3])
def turbo(t): P, b = crossover(t * 1.4 / .84); P["hip"] -= .05; P["lean"] += .08; P["blink"] = 0.; return P, b
def sombra(t):
    P, b = defesa(t); P = dict(P); s = P["x"] / .22; P["hip"] -= .03; P["yaw"] = .22 * s; P["hand_l"] = (.62, .98 - .34 * s, .26); P["hand_r"] = (-.62, .98 + .34 * s, .26); P["wrist_l"] = P["wrist_r"] = -.6; return P, b
N0 = dict(x=0., hip=.56, sway=0., lean=.22, twist=0., look=0., nod=-.1, hand_l=(.46, .94, .24), hand_r=(-.46, .94, .24), foot_l=(.20, 0, 0), foot_r=(-.20, 0, 0), toe_l=0., toe_r=0.)
HIL = dict(x=.22, hip=.66, sway=-.14, lean=.06, look=.3, nod=-.3, hand_l=(.46, 1.82, .18), hand_r=(-.46, .90, .06), foot_l=(.46, 0, .02), foot_r=(-.04, .10, -.08), toe_r=.6)
MDR = dict(x=-.26, hip=.49, sway=.10, twist=-.15, look=-.3, hand_r=(-.62, 1.16, .26), hand_l=(.46, .84, -.08), foot_r=(-.54, 0, .04), foot_l=(.06, 0, 0))
LOW = dict(x=0., hip=.385, lean=.80, look=0., nod=-.3, hand_l=(.16, .30, .46), hand_r=(-.44, .74, .0), foot_l=(.28, 0, 0), foot_r=(-.28, 0, 0))
BASEF = dict(turn_l=.3, turn_r=-.3, flare_l=.8, flare_r=.8, wrist_l=-.4, wrist_r=-.4)
def reacao(t): return lids(animate(3., [(0., N0), (.42, HIL), (.56, HIL), (1., N0), (1.42, MDR), (1.56, MDR), (2., N0), (2.42, LOW), (2.56, LOW)], BASEF, t), t, 3., .33), (None,)
def soletra(t):
    """Três letras em sequência: uma ponta, embaixo, a outra ponta."""
    a = dict(MDR, hand_r=(-.62, 1.34, .26)); return lids(animate(3., [(0., N0), (.42, a), (.60, a), (1., N0), (1.42, LOW), (1.60, LOW), (2., N0), (2.42, swap(a)), (2.60, swap(a))], BASEF, t), t, 3., .33), (None,)
def conta(t):
    """Pensa com a mão no queixo e dispara para a resposta."""
    K = dict(N0, hip=.60, lean=.06, look=-.2, nod=-.16, hand_r=(-.10, 1.12, .34), hand_l=(.16, .84, .30)); R = dict(x=.28, hip=.49, sway=-.08, twist=.15, look=.3, nod=-.1, lean=.22, hand_l=(.60, 1.34, .26), hand_r=(-.46, .84, -.06), foot_l=(.54, 0, .04), foot_r=(-.04, 0, 0))
    return lids(animate(2.8, [(0., K), (.30, dict(K, look=.15)), (.75, dict(K, look=.0)), (1.02, dict(hip=.53, lean=.24, hand_r=(-.44, .9, .2), hand_l=(.46, .96, .2), foot_l=(.38, .11, .02), foot_r=(-.20, 0, 0))), (1.36, R), (1.62, R), (2.05, dict(x=.10, hip=.54, foot_l=(.34, .09, .02), foot_r=(-.14, 0, 0))), (2.40, K)], BASEF, t), t, 2.8, .1), (None,)
def soma(t):
    """Olha as respostas caindo, passa a primeira e salta na certa."""
    UPR = dict(x=-.16, hip=.84, sway=.10, lean=.0, look=-.15, nod=-.42, hand_r=(-.26, 2.02, .18), hand_l=(.46, .96, .02), foot_l=(.06, .20, -.10), foot_r=(-.30, .20, -.04), toe_l=.8, toe_r=.8)
    return lids(animate(2.4, [(0., dict(N0, nod=-.4)), (.35, dict(look=.35, nod=-.42)), (.70, dict(N0, look=-.2, nod=-.42)), (.90, dict(x=-.10, hip=.44, lean=.34, hand_r=(-.46, .74, .0), hand_l=(.46, .74, .0), foot_r=(-.34, 0, 0), foot_l=(.10, 0, 0))), (1.20, UPR), (1.48, dict(x=-.14, hip=.50, lean=.30, hand_r=(-.40, 1.2, .3), foot_l=(.08, 0, 0), foot_r=(-.36, 0, 0), toe_l=0., toe_r=0.)), (1.90, dict(x=-.04, hip=.54, foot_r=(-.26, .07, 0), foot_l=(.16, 0, 0)))], BASEF, t), t, 2.4, .1), (None,)
def salva(t):
    """Afunda de um lado ao outro para salvar a bola antes do chão."""
    T = 2.2; H = [(0., dict(N0, hip=.52)), (.18, dict(hip=.50, look=.25, foot_l=(.40, .09, .02), foot_r=(-.20, 0, 0))), (.40, dict(x=.30, hip=.375, sway=-.34, lean=.62, look=.2, nod=-.25, hand_l=(.50, .36, .30), hand_r=(.06, .46, .42), foot_l=(.60, 0, .06), foot_r=(-.12, 0, -.06))), (.58, dict(x=.30, hip=.375, sway=-.34, lean=.62, hand_l=(.50, .38, .30), hand_r=(.06, .48, .42), foot_l=(.60, 0, .06), foot_r=(-.12, 0, -.06))), (.86, dict(x=.12, hip=.50, foot_l=(.36, .06, 0), foot_r=(-.16, 0, 0)))]
    return lids(animate(T, sides(H, T), BASEF, t), t, T, .45), (None,)
def maluca(t):
    """Uma bola baixa de um lado, gira e salta na que fugiu para o alto do outro."""
    return lids(animate(2.4, [(0., N0), (.40, dict(x=.24, hip=.44, sway=-.18, lean=.46, look=.3, hand_l=(.58, .62, .28), hand_r=(-.46, .86, .0), foot_l=(.52, 0, .04), foot_r=(-.06, 0, 0))), (.55, dict(x=.24, hip=.44, hand_l=(.58, .64, .28), foot_l=(.52, 0, .04), foot_r=(-.06, 0, 0))), (.95, dict(N0, twist=-.4, look=-.4)), (1.32, dict(x=-.20, hip=.86, sway=.14, twist=-.2, lean=.0, look=-.3, nod=-.4, hand_r=(-.40, 2.0, .16), hand_l=(.46, 1.0, .0), foot_r=(-.34, .24, -.04), foot_l=(.04, .30, -.16), toe_l=.8, toe_r=.8)), (1.66, dict(x=-.18, hip=.48, sway=0., twist=0., lean=.32, hand_r=(-.46, 1.2, .26), foot_r=(-.38, 0, 0), foot_l=(.06, 0, 0), toe_l=0., toe_r=0.)), (2.05, dict(x=-.06, hip=.54, foot_r=(-.28, .07, 0), foot_l=(.16, 0, 0)))], BASEF, t), t, 2.4, .4), (None,)
# ---- arremessos: cada treino com o seu jeito. A bola sai da mão em t0 + 0,86.
AIM = dict(yaw=.62, flare_l=.75, flare_r=.15, turn_l=.05, turn_r=-.05)
def later(K, d): return [(t + d, v) for t, v in K]
def thrown(t, t0): return ("maos", t0) if t <= t0 + .86 else (None,)
CALM = [(t, {**d, **({"hip": min(d["hip"], .70)} if "hip" in d else {}), **{k: (d[k][0], d[k][1] * .12, d[k][2] * .3) for k in ("foot_l", "foot_r") if k in d}, **{k: (d[k][0], d[k][1] - .16 * min(1, max(0, d[k][1] - 1.2) / .5), d[k][2]) for k in ("hand_l", "hand_r") if k in d}}) for t, d in SHOT]
def lance_livre(t): return animate(2.25, CALM, AIM, t, False), thrown(t, 0.)
FIST = [(1.85, dict(hip=.60, lean=.10, hand_l=(.42, .80, .12), hand_r=(-.40, 1.50, .24), wrist_r=0., nod=-.1)), (2.10, dict(hip=.48, lean=.22, hand_l=(.46, .90, .22), hand_r=(-.36, .86, .34), twist=.25, nod=.05)), (2.30, dict(hip=.60, lean=.02, hand_r=(-.40, 1.56, .22), twist=-.05, nod=-.25)), (2.50, dict(hip=.50, lean=.18, hand_r=(-.36, .90, .34), twist=.22, nod=.0)), (2.80, dict(hip=.62, lean=.08, hand_l=(.42, .72, .10), hand_r=(-.42, .80, .10), twist=0., nod=-.05))]
def festa(t): return animate(2.85, [k for k in SHOT if k[0] < 1.6] + FIST, dict(AIM, twist=0.), t, False), thrown(t, 0.)
def rack(t):
    """Vira para o carrinho, pega a bola, gira e arremessa."""
    G = dict(twist=.45, sway=-.10, look=.35, nod=.02, hip=.55, lean=.30, hand_l=(.62, .86, .16), hand_r=(.34, .86, .34), wrist_l=-.3, wrist_r=-.3, foot_l=(.15, 0, -.03), foot_r=(-.15, 0, .05), toe_l=0., toe_r=0.)
    return animate(3.1, [(0., dict(G, twist=.2, hand_l=(.46, .96, .24), hand_r=(-.30, .92, .30))), (.36, G), (.46, G)] + later([(a, dict(d, **({"twist": 0., "sway": 0., "look": 0.} if a == 0. else {}))) for a, d in SHOT], .85), AIM, t, False), thrown(t, .85) if t >= .40 else (None,)
def passo(t):
    """Passo lateral para o próximo ponto e arremesso."""
    return animate(2.8, [(0., dict(x=-.34, hip=.56, foot_l=(-.12, 0, -.03), foot_r=(-.44, 0, .05), hand_l=(.08, .90, .30), hand_r=(-.13, .88, .25), wrist_l=0., wrist_r=.5, lean=.2, nod=-.05, toe_l=0., toe_r=0.)), (.18, dict(x=-.26, hip=.53, foot_l=(.06, .10, -.03), foot_r=(-.44, 0, .05))), (.36, dict(x=-.12, hip=.57, foot_l=(.15, 0, -.03), foot_r=(-.34, .08, .05)))] + later([(a, dict(d, **({"x": 0.} if a == 0. else {}))) for a, d in SHOT], .55), AIM, t, False), thrown(t, .55)
def finta(t):
    """Finge que vai, desce e aí sim sobe."""
    return animate(3., [(0., dict(SHOT[0][1])), (.20, dict(hip=.52, lean=.22, hand_l=(.08, .80, .32), hand_r=(-.13, .78, .28))), (.42, dict(hip=.69, lean=.02, hand_l=(.10, 1.30, .34), hand_r=(-.16, 1.28, .30), wrist_r=.0, nod=-.24, toe_l=.25, toe_r=.25)), (.54, dict(hip=.69, lean=.02, hand_l=(.10, 1.30, .34), hand_r=(-.16, 1.28, .30)))] + later(SHOT, .75), AIM, t, False), thrown(t, .75)
def rapido(t): P, b = arremesso(t * 1.35); return P, ("maos", 0., 1.35) if b[0] else b
# ---- aquecimento: devagar e com o corpo inteiro; o app toca de trás para a frente quando o giro muda de lado.
def wave(t, T): w = 2 * math.pi * t / T; return math.sin(w), math.cos(w)
def hold(t, T):
    """Vai para um lado, segura, volta, vai para o outro: -1 a 1 com paradas."""
    return float(curve([(0., 0.), (T * .16, 1.), (T * .34, 1.), (T * .5, 0.), (T * .66, -1.), (T * .84, -1.)], t, T, True))
WAIST = dict(hand_l=(.285, .735, .05), hand_r=(-.285, .735, .05), wrist_l=-.5, wrist_r=-.5, flare_l=2.6, flare_r=2.6)
STAND = dict(hip=.64, lean=.03, foot_l=(.16, 0, 0), foot_r=(-.16, 0, 0))
def pose(**k): return dict(BASE, **{**STAND, **k})
def pescoco_inclina(t): h = hold(t, 3.2); return lids(pose(tilt=-.42 * h), t, 3.2, .48), (None,)
def pescoco_gira(t): h = hold(t, 3.2); return lids(pose(look=.85 * h), t, 3.2, .48), (None,)
def ombros(t): a, c = wave(t, 1.6); return lids(pose(yaw=.22, shrug=(.045 + .075 * c, .075 * a), hand_l=(.43, .72 + .06 * c, .06 + .05 * a), hand_r=(-.43, .72 + .06 * c, .06 + .05 * a)), t, 1.6), (None,)
def arms_out(t, T, r):
    a, c = wave(t, T); P = pose(yaw=.16, epole=(0., -1., -.3)); 
    for s, q in ((1, "l"), (-1, "r")): P["hand_" + q] = (s * .80, 1.17 + r * c, .02 + r * a)
    return lids(P, t, T), (None,)
def bracos_pequeno(t): return arms_out(t, 1., .085)
def bracos_grande(t):
    a, c = wave(t, 1.8); P = pose(yaw=.30, lean=.03 - .04 * c, z=-.0); up_ = max(0., c)
    for s, q in ((1, "l"), (-1, "r")): P["hand_" + q] = (s * (.50 + .14 * (1 - abs(c))), 1.16 + (.47 + .33 * up_) * c, .47 * a)
    P["flare_l"] = P["flare_r"] = 1.; return lids(P, t, 1.8), (None,)
def cotovelos(t):
    a, c = wave(t, 1.5); P = pose(yaw=.12, shrug=(.03 * c, .02 * a), wrist_l=.4, wrist_r=.4, hand_l=(.36, 1.19, .13), hand_r=(-.36, 1.19, .13)); P["fold"] = (a, c); return lids(P, t, 1.5), (None,)
def punhos(t):
    a, c = wave(t, 1.); P = pose(yaw=.38, hand_l=(.24, 1.10, .50), hand_r=(-.24, 1.10, .50), grip=.3, wrist_l=-.3 + .55 * c, wrist_r=.3 - .55 * c, bend=.6 * a, flare_l=.9, flare_r=.9); return lids(P, t, 1., .4), (None,)
def maos(t): g = .5 - .5 * math.cos(2 * math.pi * t / 1.2); g = g * g * (3 - 2 * g); return lids(pose(yaw=.38, hand_l=(.24, 1.10, .50), hand_r=(-.24, 1.10, .50), grip=g, bend=0., wrist_l=-1.15, wrist_r=1.15, flare_l=.9, flare_r=.9), t, 1.2, .3), (None,)
def quadril(t, yaw): a, c = wave(t, 2.); return lids(pose(yaw=yaw, x=.11 * a * math.cos(yaw) + .10 * c * math.sin(yaw), z=.10 * c * math.cos(yaw) - .11 * a * math.sin(yaw), hip=.625, sway=.20 * a, lean=.03 - .20 * c, nod=.10 * c, tilt=-.08 * a, foot_l=(.23, 0, 0), foot_r=(-.23, 0, 0), **WAIST), t, 2.), (None,)
def quadril_frente(t): return quadril(t, .0)
def quadril_lado(t): return quadril(t, 1.2)
def agacha(t, yaw):
    k = float(curve([(0., 0.), (.95, 1.), (1.15, 1.), (2.0, 0.)], t, 2.2, True)); y = 1.02 + .06 * (1 - k) - .18 * k
    # o quadril vai para trás e o tronco inclina pouco; joelho na linha do pé
    return lids(pose(yaw=yaw, hip=.64 - .25 * k, x=-.13 * k * math.sin(yaw), z=-.13 * k * math.cos(yaw), lean=.04 + .42 * k, nod=-.02 - .26 * k, hand_l=(.20, y, .30 + .24 * k), hand_r=(-.20, y, .30 + .24 * k), foot_l=(.21, 0, .02), foot_r=(-.21, 0, .02), turn_l=.28, turn_r=-.28, flare_l=.4, flare_r=.4), t, 2.2, .85), (None,)
def agachamento_lado(t): return agacha(t, 1.15)
def agachamento_frente(t): return agacha(t, .0)
def joelho(t, yaw): k = .5 - .5 * math.cos(2 * math.pi * t / 1.8); return lids(pose(yaw=yaw, hip=.565 - .09 * k, lean=.52 + .10 * k, nod=-.30, x=-.06 * math.sin(yaw), z=-.06 * math.cos(yaw), hand_l=(.17, .50 - .05 * k, .27 + .02 * k), hand_r=(-.17, .50 - .05 * k, .27 + .02 * k), wrist_l=-.3, wrist_r=-.3, foot_l=(.15, 0, .02), foot_r=(-.15, 0, .02), flare_l=1., flare_r=1.), t, 1.8, .7), (None,)
def joelhos_frente(t): return joelho(t, .0)
def joelhos_lado(t): return joelho(t, 1.15)
def tornozelo_d(t): a, c = wave(t, 1.4); return lids(pose(yaw=.45, x=.07, sway=-.04, foot_l=(.12, 0, -.02), foot_r=(-.22, .055 + .012 * c, .10), toe_r=.78 + .26 * c, turn_r=-.15 + .50 * a, nod=.12, look=-.15, **WAIST), t, 1.4), (None,)
def tornozelo_e(t): P, b = tornozelo_d(t); return mirror(P), b
def panturrilha(t): k = float(curve([(0., 0.), (.6, 1.), (.95, 1.), (1.6, 0.)], t, 1.8, True)); return lids(pose(yaw=1.05, hip=.64 + .085 * k, foot_l=(.14, .075 * k, 0), foot_r=(-.14, .075 * k, 0), toe_l=.62 * k, toe_r=.62 * k, lean=.03, **WAIST), t, 1.8, .9), (None,)
def mirror(P): return {**swap(P), "yaw": -P["yaw"]}
def gait(t, T, lift, step, hip, lean, arm, yaw, bob):
    """Passada no lugar: o pé no chão volta para trás, o outro avança no ar."""
    P = pose(yaw=yaw, lean=lean, nod=-.04); w = 2 * math.pi * t / T; P.update(hip=hip + bob * abs(math.sin(w)), twist=.12 * math.cos(w), look=-.08 * math.cos(w))
    for s, q in ((1, "l"), (-1, "r")):
        c = s * math.cos(w); v = -s * math.sin(w); u = max(0., -v); P["foot_" + q] = (s * .12, lift * u ** .9, step * c); P["toe_" + q] = .75 * max(0., -c) * (.4 + .6 * u) + .25 * u
        P["hand_" + q] = (s * .40, .84 + arm * .35 - arm * .5 * c, .12 - arm * 1.5 * c); P["wrist_" + q] = -.2
    return lids(P, t, T, .2), (None,)
def caminhada(t): return gait(t, 1.1, .085, .19, .62, .06, .13, .80, .012)
def trote(t): return gait(t, .75, .20, .20, .60, .17, .19, .80, .035)
def lateral(t):
    """Dois deslizes para cada lado, na base: o pé da frente abre, o de trás encosta sem cruzar."""
    T = 2.; h = T / 2; go = 1 if t < h else -1; u = (t % h) / h; X = -.28; P = pose(hip=.49, lean=.32, nod=-.16, flare_l=.9, flare_r=.9, turn_l=.35, turn_r=-.35, wrist_l=-.4, wrist_r=-.4)
    n = u * 2; i = min(1, int(n)); f = n - i; sm = lambda z: (lambda q: q * q * (3 - 2 * q))(min(1., max(0., z)))
    lead = -.28 + .28 * (i + sm(f / .5)) ; trail = -.28 + .28 * (i + sm((f - .45) / .55)); P["x"] = go * (lead + trail) / 2; a, b = go * lead + go * .23, go * trail - go * .23
    la, lb = .06 * bump(f, 0., .5), .05 * bump(f, .45, 1.); P["foot_l"], P["foot_r"] = ((a, la, 0), (b, lb, 0)) if go > 0 else ((b, lb, 0), (a, la, 0))
    P["hip"] += .02 * math.sin(math.pi * f); P["hand_l"] = (.52, .92, .28); P["hand_r"] = (-.52, .92, .28); P["look"] = go * .25 * math.sin(math.pi * u); return lids(P, t, T, .46), (None,)
def eleva_joelho(t):
    T = 1.; P = pose(yaw=.42, lean=.04, nod=-.04); w = 2 * math.pi * t / T; P.update(hip=.63 + .03 * abs(math.sin(w)), twist=.14 * math.sin(w))
    for s, q in ((1, "l"), (-1, "r")): v = s * math.sin(w); u = max(0., v) ** .75; P["foot_" + q] = (s * .13, .40 * u, .27 * u); P["toe_" + q] = .35 * u; P["hand_" + q] = (s * .39, .98 - .17 * v, .20 - .24 * v); P["wrist_" + q] = -.2
    return lids(P, t, T, .22), (None,)
def defensiva(t):
    T = .5; P = pose(yaw=.12, hip=.455, lean=.36, nod=-.20, flare_l=.9, flare_r=.9, turn_l=.35, turn_r=-.35, wrist_l=-.6, wrist_r=-.6); w = 2 * math.pi * t / T; P["hip"] += .008 * math.cos(2 * w); P["sway"] = .02 * math.sin(w)
    for s, q in ((1, "l"), (-1, "r")): u = max(0., s * math.sin(w)); P["foot_" + q] = (s * .29, .065 * u, .02); P["toe_" + q] = .3 * u; P["hand_" + q] = (s * .54, .94 + .02 * math.sin(w + s), .30)
    return P, (None,)
def drible_e(t): P, b = drible(t); return mirror(P), (b[0], -b[1], b[2], b[3])
def anda_drible(t):
    """Caminha quicando a bola ao lado do corpo, cabeça erguida."""
    T = 1.2; P, _ = gait(t, T, .08, .18, .59, .16, .12, .72, .012); b = .6; u = (t % b) / b; d = math.cos(2 * math.pi * u); P["hand_r"] = (-.40, .735 + .065 * d, .26); P["wrist_r"] = .9 - .18 * d; P["flare_r"] = .7; P["nod"] = -.02; s = abs(1 - 2 * u)
    return P, ("solto", -.40, R_BALL + (.585 - R_BALL) * (1 - (1 - s) ** 1.6), .36)
def anda_drible_e(t): P, b = anda_drible(t); return mirror(P), (b[0], -b[1], b[2], b[3])
WARM = dict(anda_drible_e=(anda_drible_e, 1.2, 0.), pescoco_inclina=(pescoco_inclina, 3.2, .8), pescoco_gira=(pescoco_gira, 3.2, .8), ombros=(ombros, 1.6, .0), bracos_pequeno=(bracos_pequeno, 1., .25), bracos_grande=(bracos_grande, 1.8, .3), cotovelos=(cotovelos, 1.5, .1),
    punhos=(punhos, 1., .2), maos=(maos, 1.2, .1), quadril_frente=(quadril_frente, 2., .5), quadril_lado=(quadril_lado, 2., 0.), agachamento_lado=(agachamento_lado, 2.2, 1.), agachamento_frente=(agachamento_frente, 2.2, 1.), joelhos_frente=(joelhos_frente, 1.8, .9), joelhos_lado=(joelhos_lado, 1.8, .9),
    tornozelo_d=(tornozelo_d, 1.4, .35), tornozelo_e=(tornozelo_e, 1.4, .35), panturrilha=(panturrilha, 1.8, .8), caminhada=(caminhada, 1.1, .0), trote=(trote, .75, .1), lateral=(lateral, 2., .25), eleva_joelho=(eleva_joelho, 1., .25), defensiva=(defensiva, .5, .12), drible_e=(drible_e, 1.4, 0.), anda_drible=(anda_drible, 1.2, 0.))
SHOTS = {"arremesso", "arremesso_tecnico", "lance_livre", "festa", "rack", "passo", "finta", "rapido"}
CLIPS = dict(drible=(drible, 1.4, 0.), crossover=(crossover, 1.4, .35), arremesso=(arremesso, 2.25, .7), arremesso_tecnico=(arremesso, 2.25, .7), salto=(salto, 1.6, .65), defesa=(defesa, 1.6, .8), avanco=(avanco, 2., .5),
    polichinelo=(polichinelo, 1., .42), joelhos=(joelhos, .7, .175), pes_rapidos=(pes_rapidos, .42, .1), agacha_salta=(agacha_salta, 1.75, .95), burpee=(burpee, 2.4, .9), vai_volta=(vai_volta, 2.4, .08), patinador=(patinador, 1.9, .1), rebote=(rebote, 1.9, .72), cantos=(cantos, 3.2, .74),
    quatro=(quatro, 3.6, 1.3), laser=(laser, 2.4, .5), conduz=(conduz, 2.4, .5), niveis=(niveis, 2.8, 2.), alturas=(alturas, 3.2, 1.4), toque=(toque, 2.8, .5), corte=(corte, 1.5, .0), pegar=(pegar, 2.4, .62), desvio=(desvio, 2.2, .5), barreiras=(barreiras, 2.4, .24), resposta=(resposta, 2.6, .6),
    abdominal=(abdominal, 2., .62), flexao=(flexao, 2., .95), bicicleta=(bicicleta, 1.5, .05), canivete=(canivete, 2., .85), escalador=(escalador, .9, .05), prancha=(prancha, 2., .2),
    hesita=(hesita, 2.4, 1.9), pega_drible=(pega_drible, 2.8, .42), duplo=(duplo, 2.8, .32), turbo=(turbo, .84, .2), sombra=(sombra, 1.6, .8), reacao=(reacao, 3., .45), soletra=(soletra, 3., .5), conta=(conta, 2.8, .25), soma=(soma, 2.4, 1.2), salva=(salva, 2.2, .45), cores=(alcance, 2., .5), maluca=(maluca, 2.4, 1.3),
    lance_livre=(lance_livre, 2.25, .7), festa=(festa, 2.85, 2.2), rack=(rack, 3.1, .5), passo=(passo, 2.8, 1.2), finta=(finta, 3., 1.4), rapido=(rapido, 1.7, .5), **WARM)

# ---- controle de bola: cada exercício mostra a técnica inteira. A bola na mão segue a mão; solta, quica no chão.
def mira(P, k, q, n=4):
    """Põe o meio da mão no ponto q (mesmo espaço da bola), sem mexer no resto do corpo."""
    for _ in range(n): d = Ry(-P["yaw"]) @ (place(P, ("solto", *q)) - body(P)[1][k][0]); h = P["hand_" + k]; P["hand_" + k] = (h[0] + d[0], h[1] + d[1], h[2] + d[2])
def quica(u, top): v = abs(1 - 2 * u); return R_BALL + (top - R_BALL) * (1 - (1 - v) ** 1.6)
def rola(t, k=1.): return Ry(k * t) @ Rx(.5)
def volta(P, t, T, caminho, fora=.165, sobe=0.):
    """A bola dá a volta no corpo: a direita leva da frente até atrás, a esquerda traz de volta. Na frente e atrás as duas mãos se encontram nela."""
    f = 2 * math.pi * (t % T) / T; c = np.array(caminho(f)); w = min(f, 2 * math.pi - f)
    for k, s in (("r", -1), ("l", 1)):
        held = f <= math.pi if s < 0 else f >= math.pi; q = np.array(caminho(w if s < 0 else 2 * math.pi - w)); away = 0. if held else .07 * math.sin(w) ** 2
        P["hand_" + k] = (q[0] + s * .2, q[1] + .05, q[2]); mira(P, k, (q[0] + s * (fora + away), q[1] + sobe, q[2]))
    return ("solto", *c, rola(-f))
K = dict(cf=3., cx=.50, cy=.755, co=.19, cs=0., pf=2.5, py=.34, po=.18, ps=0., eb=.58, ez=-.18, ex=.52, et=.42, eh=.585)
def pontas(t):
    """Toques curtos com a ponta dos dedos: a bola vai e volta entre as mãos, na frente do peito."""
    T = .5; w = 2 * math.pi * t / T; x = -.075 * math.cos(w); y = 1.03 + .012 * math.cos(2 * w)
    P = pose(yaw=.34, hip=.585, lean=.10, nod=-.02, foot_l=(.23, 0, 0), foot_r=(-.23, 0, 0), grip=.22, bend=0., roll=1.25, wrist_l=0., wrist_r=0., flare_l=1.5, flare_r=1.5, hand_l=(.26, 1.0, .34), hand_r=(-.26, 1.0, .34))
    for k, s in (("r", -1), ("l", 1)): e = max(s * x, .028); mira(P, k, (s * (e + R_BALL + .022), y - .015, .385))
    return lids(P, t, 2., .4), ("solto", x, y, .47, Ry(.35 * math.cos(w)) @ Rx(.5))
def cintura(t):
    T = 1.625; f = 2 * math.pi * t / T; P = pose(yaw=.38, hip=.60, lean=.06, nod=-.03, twist=.10 * math.cos(f + 1.57), sway=.025 * math.sin(f), foot_l=(.21, 0, 0), foot_r=(-.21, 0, 0), roll=.9, flare_l=K['cf'], flare_r=K['cf'], wrist_l=0., wrist_r=0.)
    return lids(P, t, T, .5), volta(P, t, T, lambda a: (-K['cx'] * math.sin(a), K['cy'], .02 + .385 * math.cos(a)), fora=K['co'], sobe=K['cs'])
def cabeca(t):
    T = 1.75; f = 2 * math.pi * t / T; P = pose(yaw=.32, hip=.60, lean=.02, nod=.02, sway=.02 * math.sin(f), foot_l=(.21, 0, 0), foot_r=(-.21, 0, 0), roll=.9, flare_l=1.6, flare_r=1.6, wrist_l=0., wrist_r=0.)
    return lids(P, t, T, .2), volta(P, t, T, lambda a: (-.50 * math.sin(a), 1.40 - .23 * max(0., math.cos(a)) ** 1.5, -.01 + .455 * math.cos(a)), fora=.175, sobe=-.03)
def pernas(t):
    T = 1.75; f = 2 * math.pi * t / T; P = pose(yaw=.62, hip=.44, lean=.62, nod=-.38, twist=.22 * math.cos(f + 1.57), foot_l=(.12, 0, 0), foot_r=(-.12, 0, 0), turn_l=.05, turn_r=-.05, reach=1.42, roll=.9, flare_l=K['pf'], flare_r=K['pf'], wrist_l=0., wrist_r=0., kpole=(.05, .1, 1.))
    return lids(P, t, T, .5), volta(P, t, T, lambda a: (-.42 * math.sin(a), K['py'], .075 + .45 * math.cos(a)), fora=K['po'], sobe=K['ps'])
def oito(t):
    """Oito: sai do meio para a frente, contorna uma perna por fora, volta por trás e passa no meio de novo."""
    T = 2.625; f = 2 * math.pi * (t % T) / T; Y = .215
    def path(a):
        z = math.sin(2 * a); return (.60 * math.sin(a) * abs(math.sin(a)) ** .35, Y, .02 + .37 * z)
    P = pose(yaw=.30, hip=.475, lean=.74, nod=-.36, twist=.0, foot_l=(.35, 0, 0), foot_r=(-.35, 0, 0), turn_l=.4, turn_r=-.4, reach=1.42, roll=.9, flare_l=1.2, flare_r=1.2, wrist_l=0., wrist_r=0., kpole=(.55, .1, 1.))
    P["twist"] = .30 * math.sin(f + .6); c = path(f)
    for k, s, a0 in (("l", 1, 0.), ("r", -1, math.pi)):
        a = (f - a0) % (2 * math.pi)                                       # a mão recebe no meio (0), leva por fora e entrega atrás (pi)
        if a <= math.pi: q = path(a0 + a); m = 1 - math.sin(a) if a < math.pi / 2 else 0.; o = (s * .165 * (1 - .0 * m), .02, .0)
        else:                                                               # volta livre, por fora, para esperar na frente
            v = (a - math.pi) / math.pi; e = v * v * (3 - 2 * v); q0, q1 = np.array(path(a0 + math.pi)), np.array(path(a0)); q = q0 * (1 - e) + q1 * e; b = math.sin(math.pi * v); q = (q[0] + s * .46 * b, q[1] + .16 * b, q[2] + .22 * b); o = (s * .165, .02, 0.)
        P["hand_" + k] = (q[0] + o[0], q[1] + .1, q[2]); mira(P, k, (q[0] + o[0], q[1] + o[1], q[2] + o[2]))
    return lids(P, t, T, .5), ("solto", *c, rola(f))
def palma(P, k, c, peso=1.):
    """Mão aberta por cima da bola, na horizontal; [peso] menor que 1 mistura com a posição de espera."""
    w = P["hand_" + k]; P["wrist_" + k] = (1 if k == "r" else -1) * (.35 + .45 * peso); P["hand_" + k] = (c[0], c[1] + .25, c[2] - .12); mira(P, k, (c[0], c[1] + R_BALL + .045, c[2] - .015))
    P["hand_" + k] = tuple(np.array(w) * (1 - peso) + np.array(P["hand_" + k]) * peso)
def mao_drible(P, k, u, top, x, z=.30):
    """A mão desce com a bola até soltar, espera um pouco acima e a recebe na subida."""
    P["flare_" + k] = .8; y = max(quica(u, top), top - .10); d = min(1., max(0., (top - .10 - quica(u, top)) / .25)); palma(P, k, (x, y + .025 * d, z))
def troca(P): P = swap(P); P["wrist_l"], P["wrist_r"] = -P["wrist_l"], -P["wrist_r"]; return P
def quica_em(u, top, b): v = (b - u) / b if u < b else (u - b) / (1 - b); return R_BALL + (top - R_BALL) * v ** 1.12  # empurrada com força: quase em linha reta
def duas(t, atraso):
    b = .625; P = pose(yaw=.16, hip=.53, lean=.30, nod=-.10, foot_l=(.23, 0, .02), foot_r=(-.23, 0, .02), turn_l=.25, turn_r=-.25); ur, ul = (t % b) / b, ((t + atraso * b) % b) / b
    P["hip"] += .010 * (math.cos(2 * math.pi * ur) + math.cos(2 * math.pi * ul)) / 2; P["sway"] = .03 * (math.cos(2 * math.pi * ur) - math.cos(2 * math.pi * ul)) / 2
    mao_drible(P, "r", ur, .56, -.46, .40); mao_drible(P, "l", ul, .56, .46, .40)
    return lids(P, t, 1.25, .5), [("solto", -.46, quica(ur, .56), .40), ("solto", .46, quica(ul, .56), .40)]
def duas_juntas(t): return duas(t, 0.)
def duas_alternadas(t): return duas(t, .5)
def drible_tras(t):
    """Passos curtos para trás, olhando para a frente, com a bola ao lado."""
    T = 1.25; P, _ = gait((T - t) % T, T, .07, .13, .55, .24, .08, .80, .010); u = (t % .625) / .625; P["nod"] = -.10; P["foot_l"] = (.16, *P["foot_l"][1:]); P["foot_r"] = (-.16, *P["foot_r"][1:]); mao_drible(P, "r", u, .55, -.42, .36); P["hand_l"] = (.47, .80, .16); P["wrist_l"] = -.3; return P, ("solto", -.42, quica(u, .55), .36)
def cruza(P, u, top, de, z=.42, larg=.44):
    """Um drible que sai da mão [de] (-1 direita), toca o chão no meio e chega à outra."""
    x = de * larg * (1 - 2 * u)
    for k, s in (("l", 1), ("r", -1)):
        near = max(0., 1 - abs(x - s * larg) / .40); near = near * near * (3 - 2 * near); P["hand_" + k] = (s * .47, .76, .24); palma(P, k, (s * larg, max(quica(u, top), top - .08), z), near)
    return ("solto", x - P["x"] if "go" not in P else x, quica(u, top), z)
def drible_lado(t):
    """Na base, desliza para a direita driblando com a direita, troca de mão na frente e volta com a esquerda."""
    T = 3.25; h = T / 2; second = t >= h; t0 = t % h; b = h / 4; n = min(3, int(t0 / b)); u = (t0 - n * b) / b; X = .30; sm = lambda q: (lambda c: c * c * (3 - 2 * c))(min(1., max(0., q)))
    P = pose(yaw=0., hip=.47, lean=.34, nod=-.20, turn_l=.35, turn_r=-.35, wrist_l=-.3, wrist_r=-.3, flare_l=.9, flare_r=.9); i = min(1, int(t0 / .6)); f = t0 / .6 - i if t0 < 1.2 else 1.
    lead = X - X * (i + sm(f / .5)); trail = X - X * (i + sm((f - .45) / .55)); P["x"] = (lead + trail) / 2; P["foot_r"] = (lead - .25, .055 * bump(f, 0., .5), 0); P["foot_l"] = (trail + .25, .045 * bump(f, .45, 1.), 0)
    P["hip"] += .015 * math.sin(math.pi * f); P["look"] = -.22 * math.sin(math.pi * t0 / h); P["hand_l"] = (.52, .90, .26); top = .44
    if n < 3:
        mao_drible(P, "r", u, top, -.44, .42); ball = ("solto", -.44, quica(u, top), .42)
        if t0 < b: k = sm(t0 / .3); palma(P, "l", (.44, top, .42), 1 - k)  # a mão que acabou de trocar sai aos poucos
    else: ball = cruza(P, u, top, -1); ball = ("solto", -.44 * (1 - 2 * u), ball[2], ball[3]); q = (1 - u) ** 2; P["hand_l"] = tuple(np.array(P["hand_l"]) * (1 - q) + np.array([.52, .90, .26]) * q)
    if second: P = troca(P); ball = ("solto", -ball[1], ball[2], ball[3])
    return lids(P, t, T, .3), ball
ZGAP = .85                                                                 # distância entre os cones
CONES = dict(cone_volta=[(0., 0.)], cone_volta_e=[(0., 0.)], ziguezague=[((i - 2) * ZGAP, -(-1) ** i * .12) for i in range(5)])
def props(name):
    """Cones de treino em blocos, no estilo do boneco: laranja com faixa branca."""
    o = []
    for x, z in CONES.get(name, ()):
        for y, w, h, c in ((.018, .15, .018, ORANGE), (.075, .095, .045, ORANGE), (.155, .076, .040, WHITE), (.230, .058, .040, ORANGE), (.300, .040, .036, ORANGE)): o.append(Box((x, y, z), np.eye(3), (w, h, w), c, .016)); o[-1].kind = "prop"
    return o
def anda_no_chao(P, x, z, yaw): P["go"] = (x, z); P["yaw"] = yaw; return P
def cone_volta(t):
    """Uma volta completa no cone, com a bola na mão de fora."""
    T = 4.; n = 5; a = 2 * math.pi * t / T + .6; R = .80; P, _ = gait((t * n / T % 1.) * .8, .8, .10, .25, .55, .22, .12, 0., .015); u = (t * 2 * n / T) % 1.; P["sway"] = .06; P["look"] = .10; P["nod"] = -.10
    mao_drible(P, "r", u, .54, -.42, .36); P["hand_l"] = (.46, .82, .14); P["wrist_l"] = -.3; return anda_no_chao(P, R * math.sin(a), R * math.cos(a), a + math.pi / 2), ("solto", -.42, quica(u, .54), .36)
def cone_volta_e(t): P, b = cone_volta(t); g = P["go"]; y = P["yaw"]; P = troca(P); P["yaw"] = -y; P["go"] = (-g[0], g[1]); return P, ("solto", -b[1], b[2], b[3])
ZT, ZP = 5.625, .35                                                          # duração e pausa em cada ponta
def zig(q):
    """Caminho pelos cones: q de 0 a 6; nos inteiros 1 a 5 está ao lado do cone, por fora dele."""
    end = min(1., q / .8 if q < .8 else 1., (6 - q) / .8 if q > 5.2 else 1.); return .80 * math.tanh(2.2 * math.sin(math.pi * (q - .5))) / math.tanh(2.2) * end, (q - 3) * ZGAP
def ziguezague(t):
    """Sai de trás do primeiro cone, contorna os cinco trocando de mão a cada mudança de direção e para depois do último."""
    go = min(1., max(0., (t - ZP) / (ZT - 2 * ZP))); e = go + (-math.sin(2 * math.pi * go) / (2 * math.pi)) * .18; q = .35 + 5.3 * e; x, z = zig(q); x1, z1 = zig(q + .02); x0, z0 = zig(q - .02); yaw = math.atan2(x1 - x0, z1 - z0) * .8
    moving = min(1., go / .06, (1 - go) / .06); D = ZDIST; d = float(np.interp(q, D[0], D[1])); stride = round(D[1][-1] / .80); ph = d / D[1][-1] * stride % 1.
    P, _ = gait(ph * .8, .8, .11 * moving, .20 * moving, .54, .20 + .06 * moving, .10, 0., .015); P["nod"] = -.10
    # três dribles por cone: dois na mão de fora e um cruzando no meio, quando muda de direção
    c = q * 2.; n = int(math.floor(c + .5)); u = c + .5 - n; cone = q; mid = n % 2 == 0; k = n // 2          # n par: cruza entre os cones k e k+1
    lado = lambda j: 1 if (-1) ** (j - 1) * 1 > 0 else -1                   # lado (x) em que passa pelo cone j
    top = .50
    if mid and 1 <= k <= 4: ball = cruza(P, u, top, lado(k), .52, .42)
    else:
        s = lado(max(1, min(5, k + (0 if mid else 1)))) if not mid else lado(1 if k < 1 else 5); m = "l" if s > 0 else "r"; o = "r" if s > 0 else "l"; P["hand_" + o] = (-s * .47, .74, .24); mao_drible(P, m, u, top, s * .42, .40); ball = ("solto", s * .42, quica(u, top), .40)
    return anda_no_chao(P, z, -x, yaw + math.pi / 2), ball               # da esquerda para a direita da tela
_q = np.linspace(.35, 5.65, 600); _p = np.array([zig(a) for a in _q]); ZDIST = (_q, np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(_p, axis=0), axis=1))]))
VT = 6.
def ritmo(t): return float(curve([(0., 0.), (1.2, 0.), (2.6, 1.), (3.9, 1.), (5.2, 0.)], t, VT, True))
_t = np.linspace(0, VT, 1201); _r = np.array([ritmo(a) for a in _t]); _f = 1 / (1.2 - .48 * _r); _c = np.concatenate([[0], np.cumsum((_f[1:] + _f[:-1]) / 2 * np.diff(_t))]); _n = round(_c[-1]); _v = 4 * (.165 + .141 * _r) * _f * (_n / _c[-1]); _d = np.concatenate([[0], np.cumsum((_v[1:] + _v[:-1]) / 2 * np.diff(_t))])
def travel(t): return float(np.interp(t, _t, _c) * _n / _c[-1]), float(np.interp(t, _t, _d))
def ritmo_muda(t):
    """Anda, acelera até uma corrida leve, reduz e volta a andar; cada passo com o seu drible."""
    k = ritmo(t); ph = travel(t)[0]; P, _ = gait(ph % 1., 1., .08 + .11 * k, .165 + .141 * k, .58 - .015 * k, .15 + .14 * k, .12 + .06 * k, .80, .012 + .022 * k); u = ph * 2 % 1.; P["nod"] = -.04 - .06 * k
    mao_drible(P, "r", u, .57 - .03 * k, -.42, .37 + .05 * k); return lids(P, t, VT, .1), ("solto", -.42, quica(u, .57 - .03 * k), .37 + .05 * k)
def entre_pernas(t):
    """Um drible de cada lado e a bola passa no meio das pernas, tocando o chão entre os pés."""
    T = 2.25; b = T / 4; n = min(3, int(t / b)); u = (t - n * b) / b; top = K['et']
    P = pose(yaw=.22, hip=K['eh'], lean=.46, nod=-.24, foot_l=(.24, 0, .30), foot_r=(-.24, 0, -.30), turn_l=.10, turn_r=-.35, toe_r=.25, kpole=(.45, .1, 1.), flare_l=.9, flare_r=.9, reach=1.2)
    R_, L_ = (-.46, .22), (K['ex'], K['ez'])
    if n in (0, 2): x, z = R_ if n == 0 else L_; y = quica(u, top)
    else: a, c = (R_, L_) if n == 1 else (L_, R_); x = a[0] + (c[0] - a[0]) * u; z = a[1] + (c[1] - a[1]) * u; y = quica_em(u, top, K['eb'] if n == 1 else 1 - K['eb'])
    P["twist"] = -.25 * x; P["sway"] = -.05 * x
    for k, s, h in (("r", -1, R_), ("l", 1, L_)):
        near = max(0., 1 - abs(x - h[0]) / .42); near = near * near * (3 - 2 * near); P["hand_" + k] = (s * .50, .80, h[1] - .02); palma(P, k, (h[0], max(y, top - .10), h[1]), near)
    return lids(P, t, T, .35), ("solto", x, y, z)
HELD = {"pontas", "cintura", "cabeca", "pernas", "oito"}; RATE = dict(cone_volta=16, cone_volta_e=16, ziguezague=16, ritmo_muda=16)
CONTROL = dict(pontas=(pontas, 2., .0), cintura=(cintura, 1.625, .35), cabeca=(cabeca, 1.75, .4), pernas=(pernas, 1.75, .4), oito=(oito, 2.625, .6), duas_juntas=(duas_juntas, 1.25, .1), duas_alternadas=(duas_alternadas, 1.25, .05), drible_tras=(drible_tras, 1.25, .0), drible_lado=(drible_lado, 3.25, .45),
    ziguezague=(ziguezague, ZT, 2.8), ritmo_muda=(ritmo_muda, VT, 3.2), cone_volta=(cone_volta, 4., 3.4), cone_volta_e=(cone_volta_e, 4., 3.4), entre_pernas=(entre_pernas, 2.25, .72))
CLIPS.update(CONTROL)

def world(p): return np.array([p[0], -p[2], p[1]])            # corpo (x, cima, frente) -> mundo (frente = para a câmera)
M = np.array([[1, 0, 0], [0, 0, -1], [0, 1, 0]], float)
def joints(name):
    """Onde cada junta aparece em cada quadro, em metros a partir do meio dos pés: o app desenha as setas e os destaques por cima."""
    _, v0 = project(np.zeros(3)); o = {}
    for i in range(round(CLIPS[name][1] * rate(name))):
        P, ball = CLIPS[name][0](i / rate(name)); J = body(P)[1]["j"]
        if isinstance(ball, tuple) and ball[0] == "solto" and name in CONTROL: J = dict(J, bola=place(P, ball))
        for k, q in J.items(): u, v = project(M @ q); o.setdefault(k, []).append([round(float(u), 3), round(float(v - v0), 3)])
    return o
def place(P, b): return np.array([P["x"], 0, 0]) + Ry(P["yaw"]) @ np.array([b[1], 0, b[3]]) + np.array([0, b[2], 0])
def rate(name): return RATE.get(name, FPS)
def frame(job):
    global SUIT; name, i, out = job; SUIT = name.endswith("_tecnico"); view(name); fn = CLIPS[name][0]; t = i / rate(name); P, ball = fn(t); bx, hands, root = body(P)
    many = [q for q in (ball if isinstance(ball, list) else [ball]) if q[0] == "solto"]; go = np.array([P["go"][0], 0., P["go"][1]]) if "go" in P else np.zeros(3)
    if many: cs = [place(P, q) for q in many]
    elif ball[0] == "maos":
        l, r = hands["l"], hands["r"]; u = (t - ball[1]) * (ball[2] if len(ball) > 2 else 1.); a = min(1, max(0, (u - .42) / .2)); low = (l[0] + r[0]) / 2 + Ry(P["yaw"]) @ np.array([0, .05, .10]); high = r[0] + np.array([0, .165, 0]) + Ry(P["yaw"]) @ np.array([.05, 0, .03]); a = a * a * (3 - 2 * a); cs = [low * (1 - a) + high * a]
    else: cs = []
    g = np.array([P.get('dx', 0.), 0, 0])                            # corpo deitado: centraliza a figura inteira
    bx += props(name)
    for b in bx: b.c = M @ (b.c + g + (go if getattr(b, "kind", None) != "prop" else 0)); b.R = M @ b.R
    sh = [(root[0], -root[2], .36, .5 * math.exp(-max(0, P["hip"] - .63) * 2))]
    if P["hip"] < .45 and abs(P["lean"]) > .7: e = Ry(P["yaw"]) @ np.array([0, 0, math.sin(P["lean"])]); sh += [(root[0] + e[0] * q, -(root[2] + e[2] * q), .26, .5) for q in (.3, .62)]
    for k in "lr": f = Ry(P["yaw"]) @ np.array([P["foot_" + k][0], 0, P["foot_" + k][2] + .05]); sh.append((f[0], -f[2], .15, .7 * math.exp(-max(0, P["foot_" + k][1]) * 6)))
    sh = [(a + g[0] + go[0], b - go[2], r_, k) for a, b, r_, k in sh] + [(q[0], -q[1], .2, .5) for q in CONES.get(name, ())]; wb = []
    for q, c in zip(many or [None], cs): c = c + go; wb.append((M @ c, M @ q[4] if q is not None and len(q) > 4 else Rx(t * 7) @ Ry(.5))); sh.append((c[0], -c[2], .12, .6 * math.exp(-max(0, c[1] - R_BALL) * 2)))
    mk = []; render(bx, wb, sh, mk).save("%s/%s/%02d.webp" % (out, name, i), "WEBP", quality=80, alpha_quality=60, method=6)
    if not SUIT: enxuga.mask(mk[0]).save("%s/%s/m%02d.webp" % (out, name, i), "WEBP", lossless=True, exact=True, quality=50, method=4)  # terno: cores fixas, sem máscara
    return name, i, [float(q) for q in project(wb[0][0])] if wb else None

def confere(names):
    """A bola não pode entrar no corpo, no chão nem no cone; na posse, a mão tem de estar nela. Medidas em cm."""
    def far(b, c): q = np.abs((c - b.c) @ b.R) - (b.h - b.r); return float(np.linalg.norm(np.maximum(q, 0)) + min(q.max(), 0) - b.r)
    for n in names:
        cone = 9.; worst = (9., 0, ""); low = 9.; gap = []; jump = 0.; last = None; N = round(CLIPS[n][1] * rate(n))
        for i in range(N):
            P, ball = CLIPS[n][0](i / rate(n)); bx, hands, _ = body(P); go = np.array([P["go"][0], 0., P["go"][1]]) if "go" in P else np.zeros(3); cs = [place(P, b) for b in (ball if isinstance(ball, list) else [ball])]
            hs = [hands["l"][0], hands["r"][0]]
            for c in cs:
                low = min(low, c[1] - R_BALL); gap.append((round(100 * (min(np.linalg.norm(c - h) for h in hs) - R_BALL), 1), round(c[1], 2)))
                for b in bx + [Box(q.c - go, q.R, q.h, q.paint, q.r) for q in props(n)]:
                    if min(np.linalg.norm(b.c - h) for h in hs) < .13: continue        # a própria mão
                    d = far(b, c) - R_BALL
                    if d < worst[0]: worst = (d, i, "%s %s" % (getattr(b, "kind", "tronco/perna"), np.round(b.h, 2)))
            for x, z in CONES.get(n, ()):
                for k in "lr": f = Ry(P["yaw"]) @ np.array([P["foot_" + k][0], 0, P["foot_" + k][2] + .05]) + go; cone = min(cone, math.hypot(f[0] - x, f[2] - z) - .15 - .13)
            w = [c + go for c in cs]
            if last is not None: jump = max(jump, max(float(np.linalg.norm(a - b)) for a, b in zip(w, last)) * rate(n))
            last = w
        top = max(h for _, h in gap); near = [g for g, h in gap if h > top - .03] if n not in HELD else [g for g, _ in gap]
        print("%-14s folga do corpo %5.1f cm (quadro %d, %s)  chão %.1f cm  mão-bola na posse: %.1f a %.1f cm  bola até %.1f m/s%s" % (n, 100 * worst[0], worst[1], worst[2], 100 * low, min(near), max(near), jump, "  pé-cone %.0f cm" % (100 * cone) if cone < 9 else ""))
if __name__ == "__main__":
    if sys.argv[1] == "confere": confere(sys.argv[2:] or list(CONTROL)); sys.exit()
    out = sys.argv[1]; names = sys.argv[2:] or list(CLIPS); only = [int(x) for x in os.environ.get("CHUA_QUADROS", "").split(",") if x]; jobs = []
    for n in names:
        os.makedirs(out + "/" + n, exist_ok=True); N = round(CLIPS[n][1] * rate(n)); jobs += [(n, i, out) for i in range(N) if (not only or i in only) and not (os.environ.get("CHUA_RETOMA") and os.path.exists("%s/%s/m%02d.webp" % (out, n, i)))]
        if not only:
            for f in os.listdir(out + "/" + n):
                if f.endswith(".webp") and int(f.lstrip("m")[:2]) >= N: os.remove(out + "/" + n + "/" + f)
    if os.environ.get("CHUA_JUNTAS"): jobs = []                      # só refaz o meta.json
    last = {}
    with Pool(int(os.environ.get("CHUA_NUCLEOS", os.cpu_count()))) as pool:
        for n, i, b in pool.imap_unordered(frame, jobs, chunksize=2):
            if b: last[n] = max(last.get(n, (-1, None)), (i, b))
    for n in names:
        N = round(CLIPS[n][1] * rate(n)); _, v = project(np.zeros(3)); meta = dict(n=N, fps=rate(n), ortho=ORTHO, floor=round(.5 - (v - SHIFT * ORTHO) / ORTHO, 3), still=round(CLIPS[n][2] * rate(n)) % N)
        if n in VIEW: o, t, mid, w, a = VIEW[n]; h = round(w / a / 2) * 2; meta.update(ortho=o, floor=round(.5 + mid * math.cos(math.radians(t)) / o, 4), span=round(o * w / h, 3))
        if n in SHOTS and n in last: i, (a, b) = last[n]; meta.update(release=i, x=round(a / (ORTHO * W / H) + .5, 3), y=round(.5 - (b - SHIFT * ORTHO) / ORTHO, 3))
        if n in WARM or n in CONTROL and n not in VIEW: meta["joints"] = joints(n)
        json.dump(meta, open(out + "/" + n + "/meta.json", "w"))
    print(len(jobs), "quadros")
