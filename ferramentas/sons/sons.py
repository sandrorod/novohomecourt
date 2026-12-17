"""Cria os sons do app por síntese, sem gravações de terceiros. Uso: python -I sons.py pasta_res_raw"""
import sys, wave, numpy as np
R = 44100; rng = np.random.default_rng(9)
def T(d): return np.arange(int(d * R)) / R
def noise(d, lo, hi, tilt=0.):
    """Ruído só entre lo e hi Hz."""
    n = int(d * R); f = np.fft.rfftfreq(n, 1 / R); s = np.fft.rfft(rng.standard_normal(n)); g = 1 / (1 + (lo / np.maximum(f, 1)) ** 6) / (1 + (f / hi) ** 6) * np.maximum(f, 50) ** tilt; x = np.fft.irfft(s * g, n); return x / np.abs(x).max()
def env(t, a, d): return np.minimum(1, t / a) * np.exp(-np.maximum(0, t - a) / d)
def mix(d, *parts):
    o = np.zeros(int(d * R))
    for at, x in parts: i = int(at * R); x = x[:len(o) - i]; o[i:i + len(x)] += x
    return o
def save(name, x, peak=.9):
    x = np.tanh(x / np.abs(x).max() * 1.15); x = x / np.abs(x).max() * peak; k = int(.012 * R); x[-k:] *= np.linspace(1, 0, k)
    with wave.open("%s/%s.wav" % (sys.argv[1], name), "wb") as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes((x * 32767).astype("<i2").tobytes())
def swish():
    """Chuá: a bola raspa na rede. Chiado que abre rápido, com os fios estalando e o fundo da rede batendo."""
    t = T(.55); a = noise(.55, 1800, 9000) * env(t, .05, .10) * (1 + .5 * np.sin(2 * np.pi * 38 * t) * np.exp(-t / .12)); b = noise(.4, 500, 2200) * env(T(.4), .03, .07) * .55
    return mix(.62, (0, a), (.05, b), (.17, noise(.2, 900, 4000) * env(T(.2), .008, .04) * .6))
def clang(f=1., ring=.28):
    """Aro de ferro: parciais que não se afinam entre si, batida seca no começo e a tabela tremendo."""
    t = T(.9); x = sum(a * np.sin(2 * np.pi * f * h * t + p) * np.exp(-t / (ring * k)) for h, a, k, p in ((392, 1., 1., 0), (655, .8, .8, 1), (1043, .65, .6, 2), (1571, .5, .42, .5), (2290, .34, .3, 1.5), (3210, .2, .2, .7)))
    return mix(.9, (0, x), (0, noise(.03, 800, 6000) * env(T(.03), .001, .008) * 1.6), (0, np.sin(2 * np.pi * 118 * T(.25)) * np.exp(-T(.25) / .06) * 1.3))
def whoosh(d, up):
    """Vento: o centro do chiado sobe ou desce."""
    t = T(d); o = np.zeros_like(t); c = np.linspace(0, 1, 7)
    for k in range(7): f = (350 * 6 ** c[k]) if up else (2100 / 6 ** c[k]); o += noise(d, f * .7, f * 1.5) * np.exp(-((t / d - .12 - .72 * c[k]) / .14) ** 2)
    return o
def bounce(at=0., vol=1.): t = T(.16); return np.sin(2 * np.pi * (165 * t + 10 * np.exp(-t / .02) * .4)) * np.exp(-t / .045) * vol
def bell(f, d=.6): t = T(d); return sum(a * np.sin(2 * np.pi * f * h * t) * np.exp(-t / (d * k)) for h, a, k in ((1, 1, .4), (2.01, .5, .25), (3.02, .25, .15)))
def horn(d=1.1): t = T(d); x = sum(np.sign(np.sin(2 * np.pi * f * t)) * a for f, a in ((233, .5), (236, .5), (350, .35))); s = np.fft.rfft(x); f = np.fft.rfftfreq(len(x), 1 / R); return np.fft.irfft(s / (1 + (f / 1500) ** 4), len(x)) * np.minimum(1, t / .02) * np.minimum(1, (d - t) / .12)
def whistle(d=.42): t = T(d); w = 2 * np.pi * 2350 * t + 5 * np.sin(2 * np.pi * 31 * t); return (np.sin(w) + .4 * np.sin(w * 1.12) + .25 * noise(d, 1800, 5000)) * np.minimum(1, t / .015) * np.minimum(1, (d - t) / .05) * (.75 + .25 * np.sin(2 * np.pi * 31 * t))
save("cesta", swish())
save("cesta_ouro", mix(1., (0, swish()), (.12, bell(1318) * .5), (.2, bell(1976, .7) * .5)))
save("aro", mix(1., (0, clang()), (.16, clang(1.06, .16) * .45), (.42, bounce() * .7)), .85)
save("passou_longe", mix(1., (0, whoosh(.38, False)), (.46, bounce() * .9), (.72, bounce() * .5)), .8)
save("fogo", mix(1.2, (0, whoosh(.5, True)), (.28, noise(.85, 120, 1600) * env(T(.85), .08, .28) * (1 + .6 * (rng.random(int(.85 * R)) > .9994).astype(float))), (.02, swish() * .9)))
save("apagou", mix(1.1, (0, clang()), (.18, noise(.85, 2500, 11000) * env(T(.85), .04, .26) * .9)), .85)
save("troca", whistle(), .6)
save("fim", horn(), .8)
