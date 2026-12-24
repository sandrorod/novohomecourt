"""Mede cada animação e guarda no meta.json: "alto" (metros do chão ao ponto mais alto em qualquer quadro),
"alto0" e "largo0" (altura e largura, em metros, do quadro que aparece parado nas miniaturas).
O app usa essas medidas para enquadrar o boneco sem cortar. Rodar depois de gerar animações novas."""
import glob, json, os, sys
from concurrent.futures import ProcessPoolExecutor
from PIL import Image
RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../app/src/main/assets/atleta')
def caixa(p):
    with Image.open(p) as im:
        a = im.convert('RGBA').getchannel('A').point(lambda v: 255 if v > 40 else 0); return a.getbbox(), im.size
def mede(d):
    f = os.path.join(d, 'meta.json'); o = json.load(open(f)); n = o['n']; orto = o.get('ortho', 2.75); chao = o.get('floor', .913)
    def alto(i):
        b, (w, h) = caixa(os.path.join(d, '%02d.webp' % i)); return ((chao - b[1] / h) * orto, 2 * max(w / 2 - b[0], b[2] - w / 2) / h * orto) if b else (0, 0)
    parado = min(o['release'] + 2, n - 1) if 'release' in o else o.get('still', n // 2)
    a0, l0 = alto(parado); o['alto'] = round(max(alto(i)[0] for i in range(0, n)), 3); o['alto0'] = round(a0, 3); o['largo0'] = round(l0, 3)
    json.dump(o, open(f, 'w'), separators=(',', ':'), ensure_ascii=False); return os.path.basename(d), o['alto'], o['alto0'], o['largo0']
if __name__ == '__main__':
    with ProcessPoolExecutor(4) as ex:
        for r in ex.map(mede, sorted(os.path.dirname(f) for f in glob.glob(RAIZ + '/*/meta.json'))): print(*r)
