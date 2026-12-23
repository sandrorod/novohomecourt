"""Diminui as máscaras (e, com nomes de clipes, também os quadros) sem mudar o que aparece.
A luz da máscara (verde) só é lida nas cores escuras: camisa, tênis e número; nas outras vira zero.
Uso: python3 enxuga.py <pasta atleta> [clipes cujos quadros também encolhem]"""
import glob, io, os, sys
from multiprocessing import Pool
import numpy as np
from PIL import Image

DARK = (4, 7, 12, 18)
def mask(im):
    a = np.array(im.convert("RGBA")); g = a[..., 1]
    a[..., 1] = np.where(np.isin(a[..., 0], DARK), np.minimum(255, (g.astype(int) + 1) // 2 * 2), 0)
    return Image.fromarray(a, "RGBA")
def one(j):
    p, frame = j; o = io.BytesIO(); im = Image.open(p); im.load()
    if frame: im.save(o, "WEBP", quality=80, alpha_quality=60, method=6)
    else: mask(im).save(o, "WEBP", lossless=True, exact=True, quality=50, method=4)
    old = os.path.getsize(p); new = o.tell()
    if new < old: open(p, "wb").write(o.getvalue())
    return old, min(old, new)
if __name__ == "__main__":
    d = sys.argv[1]; J = [(p, False) for p in glob.glob(d + "/*/m*.webp")] + [(p, True) for c in sys.argv[2:] for p in glob.glob(d + "/" + c + "/[0-9]*.webp")]
    with Pool(int(os.environ.get("CHUA_NUCLEOS", 4))) as P: r = P.map(one, J, 16)
    print(len(J), "arquivos:", sum(a for a, _ in r), "->", sum(b for _, b in r))
