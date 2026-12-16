"""Boneco de brinquedo em blocos, animado à mão para o corpo dele (sem captura de gente, que entorta um boneco cabeçudo).
Mãos e pés têm alvo; cotovelos e joelhos saem de cinemática inversa, então a bola está sempre na mão e o pé sempre no chão.
Uso: python -I boneco.py <pasta_assets_atleta> [movimento ...]   (CHUA_W = largura, CHUA_QUADROS = 0,5,9 para prévia)"""
import sys, os, json, math
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from multiprocessing import Pool

W = int(os.environ.get("CHUA_W", "360")); H = W * 5 // 4; SS = 2; ORTHO = 2.75; SHIFT = .045; FPS = 20; R_BALL = .135
# ------------------------------------------------------------------ cores e desenhos colados
def lin(c): c = np.array(c, float) / 255; return np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)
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

class Box:
    """Caixa de cantos arredondados: centro, eixos (colunas x, y, z), meias medidas, pintura(ponto local, normal local)."""
    def __init__(s, c, R, h, paint, r=.04): s.c = np.asarray(c, float); s.R = R; s.h = np.asarray(h, float); s.r = min(r, min(s.h) * .98); s.paint = paint if callable(paint) else (lambda p, n, col=paint: np.broadcast_to(col, p.shape).copy())

def render(boxes, ball, shadows):
    depth = np.full((SH, SW), np.inf); col = np.zeros((SH, SW, 3)); nrm = np.zeros((SH, SW, 3))
    for b in boxes:
        cs = np.array([[i, j, k] for i in (-1, 1) for j in (-1, 1) for k in (-1, 1)]) * b.h; u, v = project(b.c + cs @ b.R.T)
        j0 = max(0, int(u.min() / PIX + SW / 2) - 2); j1 = min(SW, int(u.max() / PIX + SW / 2) + 3); i0 = max(0, int(SH / 2 - (v.max() - SHIFT * ORTHO) / PIX) - 2); i1 = min(SH, int(SH / 2 - (v.min() - SHIFT * ORTHO) / PIX) + 3)
        if j1 <= j0 or i1 <= i0: continue
        o = (CAM + U[i0:i1, j0:j1, None] * right + V[i0:i1, j0:j1, None] * up - b.c) @ b.R; d = fwd @ b.R; d = np.where(np.abs(d) < 1e-9, 1e-9, d)
        t1 = (-b.h - o) / d; t2 = (b.h - o) / d; a = np.minimum(t1, t2).max(-1); z = np.maximum(t1, t2).min(-1); I = np.argwhere((a <= z) & (a < depth[i0:i1, j0:j1]))
        if not len(I): continue
        oo = o[I[:, 0], I[:, 1]]; t = a[I[:, 0], I[:, 1]]; end = z[I[:, 0], I[:, 1]]; core = b.h - b.r
        for _ in range(28):
            q = np.abs(oo + t[:, None] * d) - core; dist = np.linalg.norm(np.maximum(q, 0), axis=1) + np.minimum(q.max(1), 0) - b.r; t = t + np.maximum(dist, 0)
        p = oo + t[:, None] * d; q = np.abs(p) - core; ok = (dist < .0015) & (t <= end + .01)
        n = np.maximum(q, 0) * np.sign(p); l = np.linalg.norm(n, axis=1); flat = l < 1e-6
        if flat.any(): k = q[flat].argmax(1); n[flat] = 0; n[np.flatnonzero(flat), k] = np.sign(p[flat, k]); l[flat] = 1
        n /= l[:, None]; y = I[:, 0] + i0; x = I[:, 1] + j0; ok &= t < depth[y, x]; y, x = y[ok], x[ok]
        depth[y, x] = t[ok]; col[y, x] = b.paint(p[ok], n[ok]); nrm[y, x] = n[ok] @ b.R.T
    if ball is not None:
        c, spin = ball; O = CAM + U[..., None] * right + V[..., None] * up - c; bb = O @ fwd; disc = bb * bb - (O * O).sum(-1) + R_BALL ** 2; t = -bb - np.sqrt(np.maximum(disc, 0)); hit = (disc > 0) & (t < depth)
        n = (O[hit] + t[hit][:, None] * fwd) / R_BALL; q = n @ spin
        seam = (np.abs(q[:, 0]) < .05) | (np.abs(q[:, 2]) < .05) | (np.abs(np.hypot(q[:, 0], q[:, 1] - .95) - .78) < .05) | (np.abs(np.hypot(q[:, 0], q[:, 1] + .95) - .78) < .05)
        depth[hit] = t[hit]; col[hit] = np.where(seam[:, None], lin((46, 22, 12)), lin((238, 112, 34))); nrm[hit] = n
    on = np.isfinite(depth)
    # Sombra de contato: perto de algo que está mais à frente, escurece um pouco; separa braço do corpo e cabeça do peito.
    ao = np.zeros((SH, SW)); dd = np.where(on, depth, 99.)
    for rad in (4, 9, 15):
        s = max(1, rad * SW // 720)
        for ax, ay in ((0, -1), (.7, -.7), (-.7, -.7), (1, 0), (-1, 0), (0, 1)): dz = dd - np.roll(dd, (int(-ay * s), int(-ax * s)), (0, 1)); ao += ((dz > .02) & (dz < .6)) * np.clip(1 - dz / .6, 0, 1)
    ao = np.clip(ao / 18 * 1.1, 0, .5)
    light = lin((150, 152, 164)) * .62 + (np.clip(nrm @ KEY * .85 + .15, 0, 1) ** 1.2)[..., None] * lin((255, 248, 238)) * .78 + np.clip(nrm @ FILL, 0, 1)[..., None] * lin((170, 190, 255)) * .3
    rimv = np.clip(nrm @ BACK, 0, 1) ** 1.5 * np.clip(1 + (nrm @ fwd) * 1.1, 0, 1); spec = np.clip(nrm @ unit(KEY - fwd), 0, 1) ** 40 * .10
    rgb = col * light * (1 - ao)[..., None] + (rimv * .32)[..., None] * lin((255, 170, 110)) + spec[..., None]
    t = -(CAM[2] + V * up[2]) / fwd[2]; gx = U + CAM[0]; gy = CAM[1] + V * up[1] + t * fwd[1]; sh = np.zeros((SH, SW))
    for x, y, r, a in shadows: sh = 1 - (1 - sh) * (1 - a * np.exp(-((gx - x) ** 2 + (gy - y) ** 2) / (r * r)))
    rgb = np.clip(rgb, 0, 1); s = np.where(rgb <= .0031308, rgb * 12.92, 1.055 * rgb ** (1 / 2.4) - .055); al = np.where(on, 1., sh * .6); s = np.where(on[..., None], s, 0)
    q = np.dstack([s * al[..., None], al]).reshape(H, SS, W, SS, 4).mean((1, 3)); a = q[..., 3:]; c = np.where(a > 1e-4, q[..., :3] / np.maximum(a, 1e-4), 0)
    return Image.fromarray((np.dstack([c, a]) * 255 + .5).clip(0, 255).astype(np.uint8), "RGBA")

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
    def shorts(p, n): c = np.broadcast_to(BLACK, p.shape).copy(); c[p[:, 1] > .075] = ORANGE; return c
    bx.append(Box(root + Rp[:, 1] * .03, Rp, (.245, .115, .165), shorts, .06)); hy = TORSO / 2
    def jersey(p, n):
        c = np.broadcast_to(BLACK, p.shape).copy(); x, y, z = p.T; edge = hy - y
        v = (z > 0) & (np.abs(x) < .115 - edge * .95); c[(z > 0) & (np.abs(x) < .145 - edge * .95)] = ORANGE; c[v] = SKIN
        side = (np.abs(n[:, 0]) > .6) & (np.abs(z) < .05) & (edge > .2); c[side] = ORANGE
        stick(c, NUM, (x + .14) / .28, (hy - .15 - y) / .28, n[:, 2] > .6); stick(c, NUM, (-x + .17) / .34, (hy - .08 - y) / .34, n[:, 2] < -.6); return c
    bx.append(Box(chest, Rt, (.262, hy, .17), jersey, .075))
    neck = chest + Rt[:, 1] * hy; Rh = yaw @ Rz(P["sway"] * .4) @ Ry(P["look"] + P["twist"] * .5) @ Rx(P["nod"] + P["lean"] * .25); hc = neck + Rt[:, 1] * .02 + Rh[:, 1] * (HS + .005)
    def head(p, n): c = np.broadcast_to(SKIN, p.shape).copy(); stick(c, FACES[int(P.get("blink", 0) > .5)], (p[:, 0] + HS) / (2 * HS), (HS - p[:, 1]) / (2 * HS), n[:, 2] > .5); return c
    bx.append(Box(neck + Rt[:, 1] * .0, Rt, (.09, .06, .085), SKIN, .04)); bx.append(Box(hc, Rh, (HS * 1.03, HS, HS * .95), head, .075))
    for s in (-1, 1): bx.append(Box(hc + Rh @ np.array([s * HS * 1.05, -.02, 0]), Rh, (.03, .05, .045), SKIN, .028))
    for q, s, e, alt in CURLS: s *= HS; bx.append(Box(hc + Rh @ (q * np.array([1.03, 1, .95]) * HS), Rh @ Rx(e[0]) @ Ry(e[1]) @ Rz(e[2]), (s, s, s), HAIR2 if alt else HAIR, .022))
    out = {}
    for k, s in (("l", 1), ("r", -1)):
        lat = Rt[:, 0] * s; sh = chest + Rt @ np.array([s * SHX, hy - .085, 0]); tg = np.array(P["hand_" + k], float)
        # alvo da mão no espaço do boneco: x para fora do corpo, y altura no mundo, z para a frente
        tg = root * np.array([1, 0, 1]) + yaw @ np.array([tg[0], 0, tg[2]]) + np.array([0, tg[1], 0]); pole = Rt @ np.array([s * P["flare_" + k], -1., -.55])
        # braço de brinquedo: estica um pouco quando vai bem para o alto, senão a mão para na altura do rosto
        g = min(1.42, max(1., np.linalg.norm(tg - sh) / ((UARM + FARM) * .97))) if tg[1] > sh[1] else 1.
        el, wr = ik(sh, tg, UARM * g, FARM * g, pole); ax = unit(wr - el)
        bx.append(limb(sh, el, lat, .15, .155, SKIN, .055, .062))
        ln = np.linalg.norm(wr - el)
        def fore(p, n, ln=ln, s=s): c = np.broadcast_to(SKIN, p.shape).copy(); m = np.abs(p[:, 1] - (ln / 2 - .055)) < .035; c[m] = ORANGE if s > 0 else BLACK; return c
        bx.append(limb(el, wr, lat, .135, .14, fore, .045, .058))
        # mão com polegar; dobra do punho em relação ao antebraço
        Ra = axes(ax, lat); Rm = Ra @ Rx(P["wrist_" + k]); m = wr + Rm[:, 1] * .085
        bx.append(Box(m, Rm, (.075, .088, .05), SKIN, .042)); bx.append(Box(wr + Rm @ np.array([-s * .078, .06, .012]), Rm @ Rz(s * .5), (.028, .05, .03), SKIN, .027)); out[k] = (m, Rm)
        ft = np.array(P["foot_" + k], float); tip = P["toe_" + k]; Ry_ = Ry(P["yaw"] + P["turn_" + k]); Rf = Ry_ @ Rx(tip)
        base = np.array([P["x"] * 0, 0, 0]) + yaw @ np.array([ft[0], 0, ft[2]]) + np.array([0, ft[1], 0])
        an = base + np.array([0, ANK, 0]); hp = root + Rp @ np.array([s * HIPX, -.03, 0]); kn, an = ik(hp, an, THIGH, SHIN, yaw @ np.array([s * .28, .1, 1.]))
        tl = np.linalg.norm(kn - hp)
        def thigh(p, n, s=s, tl=tl): c = np.broadcast_to(BLACK, p.shape).copy(); e = tl / 2 + .035 - p[:, 1]; c[(e > .0) & (e < .035)] = ORANGE; c[(n[:, 0] * s > .6) & (np.abs(p[:, 2]) < .028) & (e > .035)] = WHITE; return c
        bx.append(limb(hp, kn, Rp[:, 0], .205, .215, thigh, .035, .07)); sl = np.linalg.norm(an - kn)
        def shin(p, n, sl=sl): c = np.broadcast_to(SKIN, p.shape).copy(); c[p[:, 1] > sl / 2 - .135] = WHITE; c[np.abs(p[:, 1] - sl / 2 + .115) < .012] = ORANGE; return c
        bx.append(limb(kn, an, Rp[:, 0], .155, .16, shin, .04, .065))
        def shoe(p, n): x, y, z = p.T; c = np.broadcast_to(BLACK, p.shape).copy(); c[y < -.035] = WHITE; c[y < -.062] = ORANGE; c[(y > -.035) & (z > .1) & (y < .03)] = ORANGE; c[(n[:, 1] > .6) & (np.abs(x) < .045) & (z > -.01) & (z < .1)] = WHITE; return c
        bx.append(Box(an + Rf @ np.array([0, -ANK + .085, .05]), Rf, (.093, .085, .175), shoe, .05))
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
def arremesso(t): return animate(2.25, SHOT, dict(yaw=.62, flare_l=.75, flare_r=.15, turn_l=.05, turn_r=-.05), t, False), ("maos" if t <= .86 else None,)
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
CLIPS = dict(drible=(drible, 1.4, 0.), crossover=(crossover, 1.4, .35), arremesso=(arremesso, 2.25, .7), salto=(salto, 1.6, .65), defesa=(defesa, 1.6, .8), alcance=(alcance, 2., .5), avanco=(avanco, 2., .5))

def world(p): return np.array([p[0], -p[2], p[1]])            # corpo (x, cima, frente) -> mundo (frente = para a câmera)
M = np.array([[1, 0, 0], [0, 0, -1], [0, 1, 0]], float)
def frame(job):
    name, i, out = job; fn = CLIPS[name][0]; t = i / FPS; P, ball = fn(t); bx, hands, root = body(P); c = None
    if ball[0] == "solto": c = np.array([P["x"], 0, 0]) * np.array([1, 0, 1]) + Ry(P["yaw"]) @ np.array([ball[1], 0, ball[3]]) + np.array([0, ball[2], 0])
    elif ball[0] == "maos":
        l, r = hands["l"], hands["r"]; a = min(1, max(0, (t - .42) / .2)); low = (l[0] + r[0]) / 2 + Ry(P["yaw"]) @ np.array([0, .05, .10]); high = r[0] + np.array([0, .165, 0]) + Ry(P["yaw"]) @ np.array([.05, 0, .03]); a = a * a * (3 - 2 * a); c = low * (1 - a) + high * a
    for b in bx: b.c = M @ b.c; b.R = M @ b.R
    sh = [(root[0], -root[2], .36, .5 * math.exp(-max(0, P["hip"] - .63) * 2))]
    for k in "lr": f = Ry(P["yaw"]) @ np.array([P["foot_" + k][0], 0, P["foot_" + k][2] + .05]); sh.append((f[0], -f[2], .15, .7 * math.exp(-max(0, P["foot_" + k][1]) * 6)))
    wb = None
    if c is not None: wb = (M @ c, Rx(t * 7) @ Ry(.5)); sh.append((c[0], -c[2], .12, .6 * math.exp(-max(0, c[1] - R_BALL) * 2)))
    render(bx, wb, sh).save("%s/%s/%02d.webp" % (out, name, i), "WEBP", quality=84, method=5)
    return name, i, None if wb is None else [float(q) for q in project(wb[0])]

if __name__ == "__main__":
    out = sys.argv[1]; names = sys.argv[2:] or list(CLIPS); only = [int(x) for x in os.environ.get("CHUA_QUADROS", "").split(",") if x]; jobs = []
    for n in names:
        os.makedirs(out + "/" + n, exist_ok=True); N = round(CLIPS[n][1] * FPS); jobs += [(n, i, out) for i in range(N) if not only or i in only]
        if not only:
            for f in os.listdir(out + "/" + n):
                if f.endswith(".webp") and int(f[:2]) >= N: os.remove(out + "/" + n + "/" + f)
    last = {}
    with Pool(os.cpu_count()) as pool:
        for n, i, b in pool.imap_unordered(frame, jobs, chunksize=2):
            if b: last[n] = max(last.get(n, (-1, None)), (i, b))
    for n in names:
        N = round(CLIPS[n][1] * FPS); _, v = project(np.zeros(3)); meta = dict(n=N, fps=FPS, ortho=ORTHO, floor=round(.5 - (v - SHIFT * ORTHO) / ORTHO, 3), still=round(CLIPS[n][2] * FPS) % N)
        if n == "arremesso" and n in last: i, (a, b) = last[n]; meta.update(release=i, x=round(a / (ORTHO * W / H) + .5, 3), y=round(.5 - (b - SHIFT * ORTHO) / ORTHO, 3))
        json.dump(meta, open(out + "/" + n + "/meta.json", "w"))
    print(len(jobs), "quadros")
