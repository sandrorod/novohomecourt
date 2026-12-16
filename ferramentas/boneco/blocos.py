"""Boneco de blocos (estilo bonequinho de montar) animado com capturas reais da CMU, sem Blender.
Desenha caixas 3D com um traçador de raios próprio (numpy), câmera ortográfica em três quartos.
Uso: python -I blocos.py <pasta_mocap> <pasta_assets_atleta> [movimento ...]
Cada movimento vira <assets>/<nome>/NN.webp + meta.json, no mesmo formato que o app já lê."""
import sys, os, json, math
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from multiprocessing import Pool

FPS = 15
W = int(os.environ.get("CHUA_W", "360")); H = W * 5 // 4; SS = 2                 # imagem final e superamostragem
ORTHO = 3.0; ANG = math.radians(22); TILT = math.radians(3.8); SHIFT = .045
CLIPS = [  # nome, captura, início s, fim s, bola, quadro parado
    ("drible", "06_05", 0, 2, "drible", 5), ("crossover", "06_06", 0, 2.4, "drible", 7), ("arremesso", "124_05", 3.0, 5.0, "arremesso", 3),
    ("salto", "13_40", .9, 2.4, "nada", 9), ("defesa", "102_26", .6, 2.6, "nada", 10), ("alcance", "13_30", .2, 2.6, "nada", 12), ("avanco", "102_27", .5, 1.25, "nada", 5)]

# ------------------------------------------------------------------ captura
def rot(ax, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return {"x": np.array([[1, 0, 0], [0, c, -s], [0, s, c]]), "y": np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]]), "z": np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])}[ax.lower()]

class Skel:
    def __init__(s, asf):
        s.b = {}; s.par = {}; s.unit = 1.; sect = ""; cur = None; order = []
        for l in open(asf):
            l = l.strip()
            if not l or l[0] == "#": continue
            if l[0] == ":": sect = l.split()[0]; continue
            t = l.split()
            if sect == ":units" and t[0] == "length": s.unit = float(t[1])
            elif sect == ":bonedata":
                if t[0] == "begin": cur = {"dof": []}
                elif t[0] == "end": s.b[cur["name"]] = cur; order.append(cur["name"])
                elif t[0] == "name": cur["name"] = t[1]
                elif t[0] == "direction": cur["dir"] = np.array(list(map(float, t[1:4])))
                elif t[0] == "length": cur["len"] = float(t[1])
                elif t[0] == "axis": cur["axis"] = (list(map(float, t[1:4])), t[4])
                elif t[0] == "dof": cur["dof"] = t[1:]
            elif sect == ":hierarchy" and t[0] not in ("begin", "end"):
                for c in t[1:]: s.par[c] = t[0]
        for b in s.b.values():
            a, o = b["axis"]; C = np.eye(3)
            for k, ch in enumerate(o): C = rot(ch, a[k]) @ C
            b["C"] = C; b["Ci"] = C.T
        done = ["root"]; rest = list(order)
        while rest:
            for n in list(rest):
                if s.par.get(n) in done: done.append(n); rest.remove(n)
        s.order = done[1:]; s.k = .0254 / s.unit

def amc(path):
    fr = []; cur = None
    for l in open(path):
        t = l.split()
        if not t or t[0][0] in "#:": continue
        if len(t) == 1 and t[0].isdigit(): cur = {}; fr.append(cur); continue
        cur[t[0]] = list(map(float, t[1:]))
    return fr

P = np.array([[1, 0, 0], [0, 0, -1], [0, 1, 0]], float)   # captura (Y para cima) -> mundo (Z para cima)
def pose(sk, f):
    """Rotação no mundo e ponta de cada osso, em metros, Z para cima."""
    r = f["root"]; R = np.eye(3)
    for ch, v in zip("xyz", r[3:6]): R = rot(ch, v) @ R
    Wr = {"root": R}; pos = {"root": np.array(r[:3]) * sk.k}
    for n in sk.order:
        b = sk.b[n]; M = np.eye(3); vals = f.get(n, [])
        for k, d in enumerate(b["dof"]):
            if d[0] == "r" and k < len(vals): M = rot(d[1], vals[k]) @ M
        Wr[n] = Wr[sk.par[n]] @ (b["C"] @ M @ b["Ci"]); pos[n] = pos[sk.par[n]] + Wr[n] @ (b["dir"] * b["len"] * sk.k)
    return {n: P @ m @ P.T for n, m in Wr.items()}, {n: P @ p for n, p in pos.items()}

# ------------------------------------------------------------------ cores
def lin(c): c = np.array(c, float) / 255; return np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)
SKIN = lin((240, 196, 160)); BLACK = lin((24, 24, 28)); ORANGE = lin((255, 110, 20)); WHITE = lin((236, 236, 232)); HAIR = lin((70, 34, 22)); HAIR2 = lin((96, 50, 32))
SOLE = lin((255, 96, 18)); SOCK = lin((240, 240, 236))

def decal(draw_fn, n=128):
    im = Image.new("RGBA", (n, n), (0, 0, 0, 0)); draw_fn(ImageDraw.Draw(im), n)
    a = np.asarray(im).astype(float) / 255; return lin(a[..., :3] * 255), a[..., 3]

def face_art(d, n):
    k = n / 100
    brow = (55, 30, 20, 255)
    d.polygon([(22 * k, 33 * k), (43 * k, 37 * k), (43 * k, 43 * k), (21 * k, 39 * k)], fill=brow)      # sobrancelhas firmes
    d.polygon([(78 * k, 33 * k), (57 * k, 37 * k), (57 * k, 43 * k), (79 * k, 39 * k)], fill=brow)
    for x in (33, 67):
        d.rounded_rectangle([(x - 6) * k, 46 * k, (x + 6) * k, 62 * k], radius=6 * k, fill=(20, 16, 16, 255))
        d.ellipse([(x - 3) * k, 48 * k, (x + 1) * k, 52 * k], fill=(255, 255, 255, 255))
    d.chord([30 * k, 58 * k, 74 * k, 84 * k], 0, 180, fill=(60, 22, 18, 255))                              # sorriso confiante
    d.rectangle([36 * k, 71 * k, 68 * k, 74.5 * k], fill=(255, 255, 255, 255))
FACE = decal(face_art)

def num_art(big):
    def f(d, n):
        try: font = ImageFont.truetype("/System/Library/Fonts/Supplemental/Arial Black.ttf", int(n * (.62 if big else .5)))
        except OSError: font = ImageFont.load_default()
        d.text((n / 2, n * .55), "9", font=font, fill=(255, 255, 255, 255), anchor="mm", stroke_width=max(1, n // 40), stroke_fill=(255, 110, 20, 255))
    return decal(f)
NUM = num_art(True); NUM_SM = num_art(False)

def sample(tex, u, v):
    c, a = tex; n = a.shape[0]; i = np.clip((v * n).astype(int), 0, n - 1); j = np.clip((u * n).astype(int), 0, n - 1)
    return c[i, j], a[i, j]

# ------------------------------------------------------------------ caixas
class Box:
    """Caixa orientada: centro c, eixos R (colunas: largura, altura, profundidade), meias medidas h, pintura paint(p_local, face)."""
    def __init__(s, c, R, h, paint, round_=.018):
        s.c = np.asarray(c, float); s.R = np.asarray(R, float); s.h = np.asarray(h, float); s.paint = paint; s.r = round_

def frame_from(up, side):
    """Eixos (x lado, y cima, z frente) a partir de uma direção de comprimento e uma lateral aproximada."""
    y = up / np.linalg.norm(up); x = side - y * (side @ y); x /= np.linalg.norm(x); z = np.cross(x, y); return np.stack([x, y, z], 1)

def solid(col): return lambda p, f: np.broadcast_to(col, p.shape).copy()

def limb(a, b, side, w, d, paint, ext=.0, out=None):
    L = b - a; ln = np.linalg.norm(L); R = frame_from(L, side)
    c = (a + b) / 2; return Box(c, R, (w / 2, ln / 2 + ext, d / 2), paint)

# ------------------------------------------------------------------ câmera e traçado
right = np.array([math.cos(ANG), math.sin(ANG), 0.])
fwd = np.array([-math.sin(ANG) * math.cos(TILT), math.cos(ANG) * math.cos(TILT), -math.sin(TILT)])
up = np.cross(right, fwd)
CAM = np.array([8 * math.sin(ANG), -8 * math.cos(ANG), 1.75])
SW, SH = W * SS, H * SS; PIX = ORTHO / SH
ys, xs = np.mgrid[0:SH, 0:SW]
U = (xs + .5 - SW / 2) * PIX; V = (SH / 2 - ys - .5) * PIX + SHIFT * ORTHO
# luz de estúdio de brinquedo: principal de frente e do alto, enchimento do outro lado, quase sem sombra dura
LIGHTS = [(np.array([2.5, -6, 5.5]), lin((255, 250, 242)) * 1.0), (np.array([-5, -3, 2.]), lin((210, 220, 255)) * .45), (np.array([0, 0, 6]), np.ones(3) * .25)]
RIM = (np.array([-3.5, 2.5, 3.]), lin((255, 150, 80)) * 1.2)
AMB = lin((120, 124, 134)) * .62

def project(p): q = p - CAM; return (q @ right, q @ up)

def render(boxes, sphere, shadows):
    depth = np.full((SH, SW), np.inf); col = np.zeros((SH, SW, 3)); nrm = np.zeros((SH, SW, 3))
    for bx in boxes:
        cs = np.array([[sx, sy, sz] for sx in (-1, 1) for sy in (-1, 1) for sz in (-1, 1)]) * bx.h
        pts = bx.c + cs @ bx.R.T; u, v = project(pts)
        j0 = max(0, int((u.min() - .01) / PIX + SW / 2)); j1 = min(SW, int((u.max() + .01) / PIX + SW / 2) + 1)
        i0 = max(0, int(SH / 2 - (v.max() + .01 - SHIFT * ORTHO) / PIX)); i1 = min(SH, int(SH / 2 - (v.min() - .01 - SHIFT * ORTHO) / PIX) + 1)
        if j1 <= j0 or i1 <= i0: continue
        uu = U[i0:i1, j0:j1]; vv = V[i0:i1, j0:j1]
        O = CAM + uu[..., None] * right + vv[..., None] * up - bx.c
        o = O @ bx.R; d = fwd @ bx.R; d = np.where(np.abs(d) < 1e-9, 1e-9, d)
        t1 = (-bx.h - o) / d; t2 = (bx.h - o) / d; tn = np.minimum(t1, t2); tf = np.maximum(t1, t2)
        tnear = tn.max(-1); tfar = tf.min(-1); hit = (tnear <= tfar) & (tfar > 0)
        sub = depth[i0:i1, j0:j1]; hit &= tnear < sub
        if not hit.any(): continue
        ax = tn.argmax(-1); p = o + tnear[..., None] * d
        nl = np.zeros_like(p); idx = np.indices(ax.shape)
        nl[idx[0], idx[1], ax] = -np.sign(d[ax])
        # quinas arredondadas: a normal vira para a face vizinha perto da borda
        marg = bx.h - np.abs(p); marg[idx[0], idx[1], ax] = 9
        k2 = marg.argmin(-1); m2 = marg.min(-1); wgt = np.clip(1 - m2 / bx.r, 0, 1) ** 1.5
        nb = np.zeros_like(p); nb[idx[0], idx[1], k2] = np.sign(p[idx[0], idx[1], k2]); nl = nl + nb * wgt[..., None] * .9
        nl /= np.linalg.norm(nl, axis=-1, keepdims=True)
        face = ax * 2 + (nl[idx[0], idx[1], ax] > 0)
        c = bx.paint(p, face)
        nw = nl @ bx.R.T
        sub[hit] = tnear[hit]; col[i0:i1, j0:j1][hit] = c[hit]; nrm[i0:i1, j0:j1][hit] = nw[hit]
    if sphere is not None:
        sc, sr, srot = sphere
        O = CAM + U[..., None] * right + V[..., None] * up - sc; b = O @ fwd; cc = (O * O).sum(-1) - sr * sr; disc = b * b - cc
        t = -b - np.sqrt(np.maximum(disc, 0)); hit = (disc > 0) & (t < depth)
        if hit.any():
            p = O[hit] + t[hit][:, None] * fwd; n = p / sr; q = n @ srot
            seam = (np.abs(q[:, 0]) < .045) | (np.abs(q[:, 2]) < .045) | (np.abs(np.hypot(q[:, 0], q[:, 1] - .9) - .75) < .045) | (np.abs(np.hypot(q[:, 0], q[:, 1] + .9) - .75) < .045)
            c = np.where(seam[:, None], lin((30, 16, 10)), lin((228, 104, 30)))
            depth[hit] = t[hit]; col[hit] = c; nrm[hit] = n
    on = np.isfinite(depth)
    # luz: difusa suave + recorte laranja por trás + um brilho de plástico
    light = np.broadcast_to(AMB, col.shape).copy()
    for pos, lc in LIGHTS:
        L = pos / np.linalg.norm(pos); light += np.clip(nrm @ L, 0, 1)[..., None] * lc
    Lr = RIM[0] / np.linalg.norm(RIM[0]); rim = np.clip(nrm @ Lr, 0, 1) ** 2 * np.clip(1 - np.abs(nrm @ -fwd), 0, 1) ** .5
    hv = LIGHTS[0][0] / np.linalg.norm(LIGHTS[0][0]) - fwd; hv /= np.linalg.norm(hv); spec = np.clip(nrm @ hv, 0, 1) ** 30 * .22
    rgb = col * light + rim[..., None] * RIM[1] * .3 + spec[..., None]
    # sombra no chão (só onde não há boneco)
    t = (0 - (CAM[2] + U * right[2] + V * up[2])) / fwd[2]
    gx = CAM[0] + U * right[0] + V * up[0] + t * fwd[0]; gy = CAM[1] + U * right[1] + V * up[1] + t * fwd[1]
    sh = np.zeros((SH, SW))
    for (x, y, r, a) in shadows: sh = 1 - (1 - sh) * (1 - a * np.exp(-((gx - x) ** 2 + (gy - y) ** 2) / (r * r)))
    rgb = np.clip(rgb, 0, 1); srgb = np.where(rgb <= .0031308, rgb * 12.92, 1.055 * rgb ** (1 / 2.4) - .055)
    alpha = np.where(on, 1., sh * .55); srgb = np.where(on[..., None], srgb, 0)
    img = np.dstack([srgb * alpha[..., None], alpha])          # pré-multiplicado para reduzir sem borda escura
    small = img.reshape(H, SS, W, SS, 4).mean((1, 3))
    a = small[..., 3:]; c = np.where(a > 1e-4, small[..., :3] / np.maximum(a, 1e-4), 0)
    return Image.fromarray((np.dstack([c, a]) * 255 + .5).clip(0, 255).astype(np.uint8), "RGBA")

# ------------------------------------------------------------------ o boneco
rng = np.random.default_rng(9)
CURLS = []   # cachos em blocos, arrumados sobre a cabeça: (posição em meias medidas da cabeça, meia medida, giro, tom)
def curl(x, y, z, sz):
    CURLS.append((np.array([x, y, z]) + rng.uniform(-.05, .05, 3), sz * rng.uniform(.9, 1.1), rng.uniform(-.12, .12, 3), rng.random() < .4))
for x in np.linspace(-.78, .78, 5):
    for z in np.linspace(-.78, .7, 5): curl(x, 1.08 + rng.uniform(0, .1), z, .25)
for sx in (-1, 1):
    for y in (.45, .8):
        for z in np.linspace(-.75, .45, 4): curl(sx * 1.04, y, z, .22)
for x in np.linspace(-.75, .75, 5):
    for y in (-.05, .38, .78): curl(x, y, -1.04, .24)
for x in np.linspace(-.8, .8, 6): curl(x, .9, .98, .2)     # franja curta sobre a testa
CURLS.sort(key=lambda c: c[0][1])

def rmat(e): return rot("x", math.degrees(e[0])) @ rot("y", math.degrees(e[1])) @ rot("z", math.degrees(e[2]))

def figure(Wr, pos, side_push=.055):
    bx = []
    hipL, hipR = pos["lhipjoint"], pos["rhipjoint"]; root = pos["root"]
    # tronco em duas partes, como os bonecos de montar: quadril (calção) e peito (regata)
    Rr = frame_from(pos["lowerback"] - root, hipL - hipR)
    def shorts(p, f):
        c = np.broadcast_to(BLACK, p.shape).copy(); band = (f // 2 == 0) & (np.abs(p[..., 2]) < .03)
        c[band] = ORANGE; return c
    bx.append(Box(root + Rr[:, 1] * .02, Rr, (.26, .13, .15), shorts))
    chest_lo = pos["lowerback"]; chest_hi = pos["thorax"]
    Rc = frame_from(chest_hi - chest_lo, pos["lclavicle"] - pos["rclavicle"])
    ch = np.linalg.norm(chest_hi - chest_lo)
    cc = (chest_lo + chest_hi) / 2 + Rc[:, 1] * .0
    hy = ch / 2 + .03
    def jersey(p, f):
        c = np.broadcast_to(BLACK, p.shape).copy()
        top = p[..., 1] > hy - .035
        v_neck = (f == 5) & (np.abs(p[..., 0]) < .09 - (hy - p[..., 1]) * .9) & (p[..., 1] > hy - .11)
        c[v_neck] = SKIN
        trim = (f == 5) & (np.abs(np.abs(p[..., 0]) - (.09 - (hy - p[..., 1]) * .9)) < .018) & (p[..., 1] > hy - .12) & ~v_neck
        c[trim] = ORANGE
        arm = (f // 2 == 0) & (p[..., 1] > hy - .16) & (np.abs(p[..., 2]) < .1)
        c[arm] = ORANGE
        c[(f // 2 == 0) & (p[..., 1] > hy - .14) & (np.abs(p[..., 2]) < .075)] = BLACK
        c[top & (f == 3) & (np.abs(p[..., 0]) > .1)] = ORANGE
        hem = p[..., 1] < -hy + .025; c[hem & (f // 2 != 1)] = ORANGE
        for fc, tex in ((5, NUM), (4, NUM_SM)):
            m = f == fc; u = (p[..., 0] * (1 if fc == 5 else -1) + .14) / .28; v = (hy - .045 - p[..., 1]) / .28
            m &= (u > 0) & (u < 1) & (v > 0) & (v < 1)
            if m.any(): tc, ta = sample(tex, u[m], v[m]); c[m] = c[m] * (1 - ta[:, None]) + tc * ta[:, None]
        return c
    bx.append(Box(cc + Rc[:, 1] * .02, Rc, (.26, hy, .15), jersey))
    # pescoço e cabeça
    neck_a = pos["thorax"]; neck_b = pos["upperneck"]
    bx.append(Box(cc + Rc[:, 1] * (hy + .03), Rc, (.075, .05, .07), solid(SKIN)))
    # cabeça firme: segue o peito e só um pouco a captura (cabeça grande balançando fica esquisita)
    Hm = Wr["head"]; hu = .2 * (Hm @ np.array([0, 0, 1.])) + .4 * Rc[:, 1] + .4 * np.array([0, 0, 1.]); hx = .3 * (Hm @ np.array([1., 0, 0])) + .7 * Rc[:, 0]
    Rh = frame_from(hu, hx)
    # apoiada no alto do peito, sem pescoço comprido
    hs = .205; top = cc + Rc[:, 1] * (hy + .02); hc = top + Rh[:, 1] * (hs + .015)
    def head(p, f):
        c = np.broadcast_to(SKIN, p.shape).copy(); m = f == 5
        u = (p[..., 0] + hs) / (2 * hs); v = (hs - p[..., 1]) / (2 * hs)
        if m.any(): tc, ta = sample(FACE, u[m], v[m]); c[m] = c[m] * (1 - ta[:, None]) + tc * ta[:, None]
        hair = (p[..., 1] > hs * .72) | ((f == 4) & (p[..., 1] > -hs * .3)) | ((f // 2 == 0) & (p[..., 1] > hs * .3) & (p[..., 2] < hs * .5))
        c[hair] = HAIR; return c
    bx.append(Box(hc, Rh, (hs * 1.04, hs, hs * .96), head, .04))
    for (q, s, e, alt) in CURLS:
        R = Rh @ rmat(e); s = s * hs; bx.append(Box(hc + Rh @ (q * hs), R, (s, s, s), solid(HAIR2 if alt else HAIR), .016))
    # braços para fora do peito, pele à mostra; munhequeira preta na esquerda
    for sd, s in (("l", 1), ("r", -1)):
        push = Rc[:, 0] * s * max(0, .33 - (pos[sd + "clavicle"] - cc) @ Rc[:, 0] * s)
        sh = pos[sd + "clavicle"] + push; el = pos[sd + "humerus"] + push; wr = pos[sd + "radius"] + push; hd = pos[sd + "hand"] + push
        FW = np.array([0, -1., 0])
        bx.append(limb(sh - (el - sh) / np.linalg.norm(el - sh) * .04, el, Wr[sd + "humerus"] @ FW, .165, .165, solid(SKIN), ext=.04))
        # antebraço e mão numa peça só, como nos bonecos de montar
        hdir = (hd - wr) / np.linalg.norm(hd - wr); tip = wr + hdir * .09; L2 = np.linalg.norm(tip - el); yw = -L2 / 2 + np.linalg.norm(wr - el)
        def fore(p, f, s=s, yw=yw):
            c = np.broadcast_to(SKIN, p.shape).copy()
            if s == 1: c[(p[..., 1] > yw - .1) & (p[..., 1] < yw - .01)] = BLACK
            return c
        bx.append(limb(el, tip, Wr[sd + "radius"] @ FW, .155, .155, fore, ext=.03))
        # perna: calção até perto do joelho, meia branca e tênis preto com sola laranja
        lp = Rr[:, 0] * s * max(0, .125 - (pos[sd + "hipjoint"] - root) @ Rr[:, 0] * s)
        hp, kn, an, ft, toe = (pos[sd + k] + lp for k in ("hipjoint", "femur", "tibia", "foot", "toes"))
        tl = np.linalg.norm(kn - hp)
        def thigh(p, f, tl=tl, s=s):
            c = np.broadcast_to(BLACK, p.shape).copy(); low = p[..., 1] > tl / 2 - .07
            c[low] = SKIN; c[(np.abs(p[..., 1] - (tl / 2 - .085)) < .016)] = ORANGE
            stripe = (f // 2 == 2) & ((p[..., 2] * s) > 0) & (np.abs(p[..., 0]) < .03) & ~low; c[stripe] = WHITE
            return c
        bx.append(limb(hp, kn, Wr[sd + "femur"] @ FW, .22, .22, thigh, ext=.05))
        sl = np.linalg.norm(an - kn)
        def shin(p, f, sl=sl):
            c = np.broadcast_to(SKIN, p.shape).copy(); c[p[..., 1] > sl / 2 - .1] = SOCK; return c
        bx.append(limb(kn, an, Wr[sd + "tibia"] @ FW, .19, .19, shin, ext=.03))
        # tênis: comprido para a frente, alto o bastante para ser lido de longe
        L = toe - an; z = L / np.linalg.norm(L); y = np.array([0, 0, 1.]) - z * z[2]; y /= np.linalg.norm(y); Rf = np.stack([np.cross(y, z), y, z], 1)
        ln = np.linalg.norm(L) + .16; c = an + L / 2 - y * .05 + z * .03
        def shoe(p, f, hh=.09, ln=ln):
            col = np.broadcast_to(BLACK, p.shape).copy(); y = p[..., 1]
            col[y < -hh + .034] = SOLE; col[(y >= -hh + .034) & (y < -hh + .05)] = WHITE
            col[(p[..., 2] > ln / 2 - .09) & (y >= -hh + .05) & (y < hh - .03)] = ORANGE
            col[(f // 2 == 0) & (np.abs(y - .0) < .018) & (p[..., 2] < ln / 2 - .09) & (p[..., 2] > -ln / 2 + .05)] = ORANGE
            col[(f == 3) & (p[..., 2] < ln / 2 - .1)] = WHITE * .9   # cadarço
            return col
        bx.append(Box(c, Rf, (.105, .09, ln / 2), shoe, .025))
    return bx

# ------------------------------------------------------------------ cada movimento
def run(args):
    name, clip, a, b, ball, still, M, out = args
    sk = Skel("%s/%s.asf" % (M, clip.split("_")[0])); fr = amc("%s/%s.amc" % (M, clip))[int(a * 120):int(b * 120):120 // FPS]
    poses = [pose(sk, f) for f in fr]; n = len(poses)
    # vira o corpo para a câmera e centra o movimento
    fw = np.zeros(3)
    for Wr, p in poses: r = p["rhipjoint"] - p["lhipjoint"]; v = np.cross(np.array([0, 0, 1.]), np.array([r[0], r[1], 0])); fw += v / (np.linalg.norm(v) + 1e-9)
    want = math.atan2(-math.cos(ANG), math.sin(ANG)) + math.radians(float(os.environ.get("CHUA_GIRO", "0")))
    turn = want - math.atan2(fw[1], fw[0]); Rz = rot("z", math.degrees(turn))
    rs = np.array([p["root"] for _, p in poses]); mid = (rs.min(0) + rs.max(0)) / 2
    # quem anda muito (avanço) fica mais no lugar: tira parte do deslocamento para caber no quadro
    drift = (poses[-1][1]["root"] - poses[0][1]["root"]) * np.array([1, 1, 0]); keep = .45 if np.linalg.norm(drift) > .7 else 1.
    if keep < 1: poses = [(Wr, {k: v - drift * (1 - keep) * (i / max(1, n - 1) - .5) for k, v in p.items()}) for i, (Wr, p) in enumerate(poses)]
    poses = [({k: Rz @ m for k, m in Wr.items()}, {k: Rz @ (v - np.array([mid[0], mid[1], 0])) for k, v in p.items()}) for Wr, p in poses]
    low = min(min(p["ltoes"][2] - .06, p["rtoes"][2] - .06, p["ltibia"][2] - .14, p["rtibia"][2] - .14) for _, p in poses) + .02
    poses = [(Wr, {k: v - np.array([0, 0, low - .02]) for k, v in p.items()}) for Wr, p in poses]
    # emenda suave: os últimos quadros vão chegando à pose do primeiro, e a volta ao início não dá pulo
    if ball != "arremesso":
        K = min(5, n // 4); W0, p0 = poses[0]
        for j in range(K):
            i = n - K + j; w = ((j + 1) / (K + 1)) ** 1.3; Wi, pi_ = poses[i]
            poses[i] = ({k: Wi[k] * (1 - w) + W0[k] * w for k in Wi}, {k: pi_[k] * (1 - w) + p0[k] * w for k in pi_})
    hands = [((p["lhand"] + p["lradius"]) / 2, (p["rhand"] + p["rradius"]) / 2) for _, p in poses]
    balls = [None] * n; R_ = .12; meta = {"n": n, "fps": FPS, "ortho": ORTHO}
    if ball == "drible":
        sd = max((0, 1), key=lambda i: np.ptp([h[i][2] for h in hands])); hz = [h[sd][2] for h in hands]
        tops = [i for i in range(1, n - 1) if hz[i] >= hz[i - 1] and hz[i] > hz[i + 1]]
        tops = sorted(set([0] + tops + [n - 1]))
        for k in range(len(tops) - 1):
            ta, tb = tops[k], tops[k + 1]
            for i in range(ta, tb + 1):
                s = (i - ta) / max(1, tb - ta); hp = hands[ta][sd] * (1 - s) + hands[tb][sd] * s
                top = min(hands[ta][sd][2], hands[tb][sd][2]) - R_ - .03; fwdv = poses[i][0]["root"] @ np.array([0, -1., 0])
                balls[i] = np.array([hp[0], hp[1], R_ + (top - R_) * abs(1 - 2 * s)]) + np.array([fwdv[0], fwdv[1], 0]) * .06
    elif ball == "arremesso":
        rz = [h[1][2] for h in hands]; rel = int(np.argmax(rz))
        for i in range(n):
            if i <= rel: c = (hands[i][0] + hands[i][1]) / 2; balls[i] = c + np.array([0, 0, .1])
        meta["release"] = rel
    os.makedirs(out + "/" + name, exist_ok=True)
    only = [int(x) for x in os.environ.get("CHUA_QUADROS", "").split(",") if x]
    for i, (Wr, p) in enumerate(poses):
        if only and i not in only: continue
        boxes = figure(Wr, p)
        sp = (balls[i], R_, rot("z", i * 40) @ rot("x", i * 25)) if balls[i] is not None else None
        shadows = [(p["root"][0], p["root"][1], .38, .35)]
        for sd in "lr": f = (p[sd + "tibia"] + p[sd + "toes"]) / 2; shadows.append((f[0], f[1], .13, .6 * math.exp(-max(0, f[2] - .05) * 6)))
        if balls[i] is not None: shadows.append((balls[i][0], balls[i][1], .1, .5 * math.exp(-balls[i][2] * 2)))
        render(boxes, sp, shadows).save("%s/%s/%02d.webp" % (out, name, i), "WEBP", quality=82, method=4)
    if ball == "arremesso":
        c = (hands[rel][0] + hands[rel][1]) / 2 + np.array([0, 0, .1]); u, v = project(c)
        meta.update(x=round(u / (ORTHO * W / H) + .5, 3), y=round(.5 - (v - SHIFT * ORTHO) / ORTHO, 3))
    u, v = project(np.zeros(3)); meta["floor"] = round(.5 - (v - SHIFT * ORTHO) / ORTHO, 3); meta["still"] = min(still, n - 1)
    for old in os.listdir(out + "/" + name):
        if old.endswith(".webp") and int(old[:2]) >= n: os.remove(out + "/" + name + "/" + old)
    json.dump(meta, open(out + "/" + name + "/meta.json", "w")); return name, n

if __name__ == "__main__":
    M, out = sys.argv[1], sys.argv[2]; only = sys.argv[3:]
    jobs = [c + (M, out) for c in CLIPS if not only or c[0] in only]
    with Pool(min(8, len(jobs))) as pool:
        for name, n in pool.imap_unordered(run, jobs): print(name, n, "quadros")
