"""Uma pose grande de cada movimento, para o story e a página. Uso: CHUA_W=840 python -I poses.py pasta_saida"""
import sys, os, tempfile; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); os.environ.setdefault("CHUA_W", "840")
import boneco as b
from PIL import Image
from multiprocessing import Pool
AT = dict(arremesso=.85, rapido=.6, lance_livre=.8, rack=1.6, passo=1.35, finta=1.5, festa=2.3)      # no arremesso, o instante da soltura
def one(a):
    n, tmp, out = a; i = round(AT.get(n, b.CLIPS[n][2]) * b.FPS); os.makedirs(tmp + "/" + n, exist_ok=True); b.frame((n, i, tmp)); im = Image.open("%s/%s/%02d.webp" % (tmp, n, i)).convert("RGBA")
    box = im.split()[3].point(lambda v: 255 if v > 90 else 0).getbbox(); im.crop(box).save("%s/%s.webp" % (out, n), "WEBP", quality=80, method=6)
    # A máscara, no mesmo recorte: com ela o app veste a pose com as cores e o número do jogador.
    m = Image.open("%s/%s/m%02d.webp" % (tmp, n, i)); k = m.width // im.width; m.crop([v * k for v in box]).save("%s/%s.m.webp" % (out, n), "WEBP", lossless=True, exact=True, quality=70, method=6); return n
if __name__ == "__main__":
    os.makedirs(sys.argv[1], exist_ok=True)
    with tempfile.TemporaryDirectory() as t, Pool(int(os.environ.get("CHUA_NUCLEOS", os.cpu_count()))) as p: print(len(p.map(one, [(n, t, sys.argv[1]) for n in (sys.argv[2:] or b.CLIPS)], chunksize=1)), "poses")
