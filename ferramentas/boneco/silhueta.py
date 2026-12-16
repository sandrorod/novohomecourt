"""Transforma os quadros renderizados do atleta em silhueta esportiva.

Uso: python silhueta.py <origem> <destino>
Origem e destino têm uma pasta por movimento com NN.webp (e meta.json, copiado).
A figura vira um corpo escuro com volume leve, contorno de luz laranja do lado
direito/alto e um fio frio do outro lado; a bola continua com a cor dela.
"""
import json, shutil, sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

BASE = np.array([34, 38, 45], float)      # corpo
SHADE = np.array([70, 76, 86], float)     # luz máxima no corpo
RIM = np.array([255, 122, 40], float)     # contorno quente
COLD = np.array([150, 170, 200], float)   # contorno frio, discreto


def shift(a, dx, dy):
    out = np.zeros_like(a)
    h, w = a.shape
    xs, xd = (slice(0, w - dx), slice(dx, w)) if dx >= 0 else (slice(-dx, w), slice(0, w + dx))
    ys, yd = (slice(0, h - dy), slice(dy, h)) if dy >= 0 else (slice(-dy, h), slice(0, h + dy))
    out[yd, xd] = a[ys, xs]
    return out


def blur(a, r):
    im = Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8))
    return np.asarray(im.filter(ImageFilter.GaussianBlur(r)), float) / 255


def frame(src: Path, dst: Path):
    im = np.asarray(Image.open(src).convert("RGBA"), float)
    rgb, a = im[..., :3], im[..., 3] / 255
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    mx, mn = rgb.max(-1), rgb.min(-1)
    sat = (mx - mn) / np.maximum(mx, 1)
    # Bola: laranja saturado (pele é bem menos saturada).
    ball = (a > .5) & (sat > .55) & (r > 150) & (r > g * 1.35) & (g > b * 1.2)
    # Fecha a bola (as costuras escuras ficam de fora da cor) e corta pelo que é opaco.
    ball = (blur(ball.astype(float), 3) > .2) & (a > .5)
    # Corpo: o que é opaco e não é bola. A sombra do chão é a parte pouco opaca e escura.
    body = np.where(ball, 0, a)
    solid = np.clip((body - .55) / .3, 0, 1)
    # Contorno macio: some com os degraus da roupa.
    solid = np.clip((blur(solid, 2.6) - .5) * 3.5 + .5, 0, 1)
    shadow = np.where(a < .6, body, 0) * (1 - solid)
    # Volume leve: a luminância original vira um pouco de luz no corpo.
    lum = (0.3 * r + 0.59 * g + 0.11 * b) / 255
    lum = blur(lum * solid, 3) / np.maximum(blur(solid, 3), 1e-3)
    k = np.clip((lum - .25) / .6, 0, 1)[..., None] ** 1.4 * .35
    col = BASE * (1 - k) + SHADE * k
    # Contornos: borda do lado da luz (direita e alto) e um fio frio do lado oposto.
    warm = np.clip(solid - shift(solid, -3, 3), 0, 1)
    warm = np.clip(warm + .6 * blur(warm, 1.5), 0, 1)
    cold = np.clip(solid - shift(solid, 2, -1), 0, 1) * .45
    col = col * (1 - warm[..., None]) + RIM * warm[..., None]
    col = col * (1 - cold[..., None]) + COLD * cold[..., None]
    out_rgb = col * solid[..., None]
    out_a = solid + shadow * .55
    # Brilho laranja suave atrás do contorno.
    glow = blur(warm, 5) * .35 * (1 - solid)
    out_rgb = out_rgb + RIM * glow[..., None]
    out_a = np.clip(out_a + glow, 0, 1)
    # Bola por cima, com a cor original.
    bm = ball.astype(float)
    out_rgb = out_rgb * (1 - bm[..., None]) + rgb * bm[..., None]
    out_a = np.maximum(out_a, bm * a)
    safe = np.maximum(out_a, 1e-4)[..., None]
    pix = np.dstack([np.clip(out_rgb / safe, 0, 255), out_a * 255]).astype(np.uint8)
    Image.fromarray(pix).save(dst, "WEBP", quality=82, method=4)


def main(src, dst):
    src, dst = Path(src), Path(dst)
    for d in sorted(p for p in src.iterdir() if p.is_dir()):
        (dst / d.name).mkdir(parents=True, exist_ok=True)
        for f in sorted(d.glob("*.webp")):
            frame(f, dst / d.name / f.name)
        if (d / "meta.json").exists():
            shutil.copy(d / "meta.json", dst / d.name / "meta.json")
        print(d.name, sum(f.stat().st_size for f in (dst / d.name).glob("*.webp")) // 1024, "KB")


if __name__ == "__main__":
    main(*sys.argv[1:3])
