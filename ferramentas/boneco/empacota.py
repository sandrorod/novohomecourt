"""Converte os quadros renderizados (PNG) em WebP para o app: app/src/main/assets/atleta/<movimento>/NN.webp + meta.json.
Uso: python -I empacota.py pasta_dos_renders pasta_assets"""
import sys, os, json, glob
from PIL import Image
src, dst = sys.argv[1], sys.argv[2]
# quadro que melhor mostra cada movimento parado (miniaturas)
STILL = {"drible": 4, "crossover": 6, "arremesso": 2, "salto": 7, "defesa": 8, "alcance": 10, "avanco": 4}
for d in sorted(glob.glob(src + "/*/")):
    name = os.path.basename(d.rstrip("/")); fr = sorted(glob.glob(d + "*.png"))
    if not fr: continue
    os.makedirs(dst + "/" + name, exist_ok=True); tot = 0
    for f in fr:
        im = Image.open(f).convert("RGBA"); o = "%s/%s/%s.webp" % (dst, name, os.path.basename(f)[:-4])
        im.save(o, "WEBP", quality=80, method=4); tot += os.path.getsize(o)
    meta = json.load(open(d + "meta.json")) if os.path.exists(d + "meta.json") else {"n": len(fr), "fps": 12, "floor": .913}
    meta["n"] = len(fr); meta["still"] = min(STILL.get(name, len(fr) // 2), len(fr) - 1)
    json.dump(meta, open(dst + "/" + name + "/meta.json", "w"))
    print(name, len(fr), "quadros", tot // 1024, "KB")
