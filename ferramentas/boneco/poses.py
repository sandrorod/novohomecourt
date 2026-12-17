"""Uma pose grande de cada movimento, para o story e a página. Uso: CHUA_W=840 python -I poses.py pasta_saida"""
import sys, os, tempfile; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); os.environ.setdefault("CHUA_W", "840")
import boneco as b
from PIL import Image
from multiprocessing import Pool
AT = dict(arremesso=.85, rapido=.6, lance_livre=.8, rack=1.6, passo=1.35, finta=1.5, festa=2.3)      # no arremesso, o instante da soltura
def one(a):
    n, tmp, out = a; i = round(AT.get(n, b.CLIPS[n][2]) * b.FPS); os.makedirs(tmp + "/" + n, exist_ok=True); b.frame((n, i, tmp)); im = Image.open("%s/%s/%02d.webp" % (tmp, n, i)).convert("RGBA")
    im.crop(im.split()[3].point(lambda v: 255 if v > 90 else 0).getbbox()).save("%s/%s.webp" % (out, n), "WEBP", quality=82, method=5); return n
if __name__ == "__main__":
    os.makedirs(sys.argv[1], exist_ok=True)
    with tempfile.TemporaryDirectory() as t, Pool(int(os.environ.get("CHUA_NUCLEOS", os.cpu_count()))) as p: print(len(p.map(one, [(n, t, sys.argv[1]) for n in b.CLIPS], chunksize=1)), "poses")
