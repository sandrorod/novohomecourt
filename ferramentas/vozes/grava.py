#!/usr/bin/env python3
"""Grava as frases do app nas vozes do gerador de vídeo, no estúdio audio.cpp do Google Colab (VoxCPM2).

  python3 -I grava.py grava   URL REFS TRABALHO [voz ...]   grava o que falta (pode parar e continuar)
  python3 -I grava.py confere URL REFS TRABALHO [voz ...]   transcreve e aponta o que saiu diferente do texto
  (com --sem-placa no fim, usa o modelo leve, para um estúdio sem placa de vídeo)
  python3 -I grava.py entrega -   REFS TRABALHO [voz ...]   corta silêncios, iguala o volume e põe em servidor/vozes

URL é o endereço que o Colab mostra. REFS é a pasta com padrao-amigo-agil.wav, padrao-narrador.wav e padrao-alegre.wav.
As frases vêm de app/build/falas.txt, escrito pelo teste FalasTest do app. Só usa a biblioteca do Python e o afconvert do Mac.
"""
import array, base64, difflib, hashlib, io, json, pathlib, re, shutil, subprocess, sys, tempfile, time, unicodedata, wave

RAIZ = pathlib.Path(__file__).resolve().parents[2]
FALAS, SAIDA = RAIZ / 'app/build/falas.txt', RAIZ / 'servidor/vozes'
# Estilo sempre em português: em inglês, as frases curtas saem com sotaque e os números em inglês.
ESTILO = {
    'amigo-agil': ('voz masculina brasileira, natural, simpática, tom médio-grave, ritmo ágil', 41),
    'narrador': ('voz masculina brasileira, animada, de contador de histórias carismático', 71),
    'alegre': ('voz feminina brasileira, alegre, clara, cheia de energia, ritmo rápido', 71),
}
SEMENTES = [0, 7, 123, 205, 311, 18, 999, 64, 2024, 512]  # 0 = a da voz; as outras, quando a frase não sai certa
VOZ, OUVE, PARTE = 'voxcpm2_bf16', 'whisper_large_v3_turbo_q8_0', 200
if '--sem-placa' in sys.argv:  # processador comum: 8 s por segundo de fala, então partes curtas, por causa dos 100 s do túnel
    sys.argv.remove('--sem-placa'); VOZ, PARTE = 'voxcpm2_q8_0', 100

nome = lambda t: hashlib.sha256(re.sub(r'\s+', ' ', t).strip().encode()).hexdigest()[:24]  # igual a arquivoFala, em servidor/src/vozes.js

def curl(*a, corpo=None, tempo='100'):
    return subprocess.run(['curl', '-sS', '--max-time', tempo, *a], input=corpo, capture_output=True)

def manda(url, dados, tempo='100', saida=None):
    a = ['-w', '\n%{http_code}', '-X', 'POST', '-H', 'Content-Type: application/json', '--data-binary', '@-']
    if saida: a += ['-o', str(saida)]
    r = curl(*a, url, corpo=json.dumps(dados).encode(), tempo=tempo).stdout.decode(errors='replace').rsplit('\n', 1)
    return r[-1], r[0]

def prepara(url, pacote, corpo):
    manda(url + '/v1/ui/models/install', {'id': pacote})
    for _ in range(200):
        try: estado = {x['id']: x['state'] for x in json.loads(curl(url + '/v1/ui/models/install-status', tempo='15').stdout)['data']}
        except Exception: estado = {}
        if estado.get(pacote) == 'complete': break
        time.sleep(4)
    else: raise SystemExit(f'{pacote} não instalou')
    print('modelo:', *manda(url + '/v1/models/load', {'package_id': pacote, **corpo}, tempo='100')[:1], flush=True)

def pedacos(t, maximo=0):
    """Texto longo vai em partes, sempre no fim de uma frase: o túnel do Colab corta pedidos de mais de 100 s."""
    r, maximo = [''], maximo or PARTE
    # Frase que sozinha passa do limite (listas longas) quebra nas vírgulas.
    for f in (x for g in re.split(r'(?<=[.!?:])\s+', t) for x in (re.split(r'(?<=,)\s+', g) if len(g) > maximo else [g])):
        if r[-1] and len(r[-1]) + len(f) > maximo: r.append('')
        r[-1] = (r[-1] + ' ' + f).strip()
    return r

def referencia(refs, voz):
    with wave.open(str(refs / f'padrao-{voz}.wav')) as w:
        b = io.BytesIO(); k = wave.open(b, 'wb'); k.setparams(w.getparams()); k.writeframes(w.readframes(12 * w.getframerate())); k.close()
    return base64.b64encode(b.getvalue()).decode()

def amostras(f):
    with wave.open(str(f)) as w:
        a = array.array('h', w.readframes(w.getnframes())); return (a[::w.getnchannels()] if w.getnchannels() > 1 else a), w.getframerate()

def corta(a, taxa, folga=.06):
    """Tira o silêncio das pontas."""
    j = taxa // 100; alto = [max(map(abs, a[i:i + j]), default=0) > 500 for i in range(0, len(a), j)]
    if True not in alto: return a
    ini, fim = alto.index(True), len(alto) - alto[::-1].index(True); g = int(folga * 100)
    return a[max(0, ini - g) * j:(fim + g) * j]

def falado(t):
    """O texto como vai para a voz: número antes de palavra masculina vai por extenso."""
    return re.sub(r'\b(\d{1,2})(?= (?:centímetros|segundos|minutos|exercícios|pontos|lugares|arremessos|abdominais)\b)', lambda m: extenso(int(m[1])), t)

def nota(texto, ouvi):
    """1 = ouviu exatamente o texto. Cesta e sexta soam iguais."""
    a, b = (re.sub(r'\b(sexta|sesta)\b', 'cesta', liso(x)) for x in (texto, ouvi)); return difflib.SequenceMatcher(None, a, b, autojunk=False).ratio()

def ouve(url, f):
    for _ in range(3):
        try: return json.loads(curl('--form-string', 'model=ouve', '--form-string', 'language=pt', '-F', f'file=@{f}', url + '/v1/audio/transcriptions').stdout)['text']
        except Exception: time.sleep(3)
    return None

def grava(url, refs, tr, vozes, falas):
    """Grava e ouve cada trecho na hora: se não saiu igual ao texto, tenta de novo com outra semente e fica com o melhor."""
    prepara(url, VOZ, {'id': 'vox', 'family': 'voxcpm2', 'task': 'tts'}); prepara(url, OUVE, {'id': 'ouve', 'task': 'asr'}); inicio = time.time()
    fn = tr / 'notas.json'; notas = json.loads(fn.read_text()) if fn.exists() else {}
    lista = [(v, t) for v in vozes for t in falas if not (tr / v / f'{nome(t)}.wav').exists()]
    for n, (v, t) in enumerate(lista):
        (tr / v).mkdir(parents=True, exist_ok=True); estilo, base = ESTILO[v]
        if v not in REF: REF[v] = referencia(refs, v)
        tudo, taxa, pior = array.array('h'), 0, (1, '')
        for p in pedacos(t):
            diz = falado(p); diz = diz[0].upper() + diz[1:]; diz = diz if diz[-1] in '.!?' else diz.rstrip(':,;') + '.'
            tmp, melhor, erros = tr / 'parte.wav', None, 0
            for vez, extra in enumerate(SEMENTES):
                while True:
                    cod, _ = manda(url + '/v1/audio/speech', {'model': 'vox', 'input': f'({estilo})' + (diz[:-1] + '!' if vez % 2 and len(p) < 40 else diz), 'seed': extra or base, 'voice_ref': {'type': 'base64', 'data': REF[v]}}, saida=tmp)
                    if cod == '200': break
                    erros += 1; print('  erro', cod, t[:40], flush=True); time.sleep(5 * erros)
                    if erros > 3: raise SystemExit('O estúdio caiu. Ligue de novo e rode o mesmo comando: ele continua.')
                ouvi = ouve(url, tmp)
                if ouvi is None: raise SystemExit('O estúdio parou de ouvir. Ligue de novo e rode o mesmo comando: ele continua.')
                a, tx = amostras(tmp); a = corta(a, tx); x = nota(p, ouvi)
                if melhor is None or x > melhor[0]: melhor = (x, ouvi, a, tx)
                if x >= (.99 if len(p) < 40 else .95) or (vez >= 4 and melhor[0] >= .93): break
            x, ouvi, a, taxa = melhor; pior = min(pior, (x, ouvi))
            if tudo: tudo.extend([0] * int(.32 * taxa))
            tudo.extend(a)
        with wave.open(str(tr / 'inteira.wav'), 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(taxa); w.writeframes(tudo.tobytes())
        (tr / 'inteira.wav').rename(tr / v / f'{nome(t)}.wav'); notas[f'{v}/{nome(t)}'] = {'texto': t, 'nota': round(pior[0], 3), 'ouvi': pior[1]}; fn.write_text(json.dumps(notas, ensure_ascii=False))
        (tr / 'andamento.json').write_text(json.dumps({'feitas': n + 1, 'total': len(lista), 'voz': v, 'segundos': round(time.time() - inicio)}))
        if (n + 1) % 20 == 0: print(f'{n + 1} de {len(lista)} ({v}), {round(time.time() - inicio)} s', flush=True)
    print('gravado', flush=True)

NUM = ['zero','um','dois','três','quatro','cinco','seis','sete','oito','nove','dez','onze','doze','treze','quatorze','quinze','dezesseis','dezessete','dezoito','dezenove']
DEZ = ['', '', 'vinte','trinta','quarenta','cinquenta','sessenta','setenta','oitenta','noventa']
def extenso(n): return NUM[n] if n < 20 else DEZ[n // 10] + (f' e {NUM[n % 10]}' if n % 10 else '') if n < 100 else str(n)
def liso(t):
    t = re.sub(r'\bcm\b', 'centímetros', t.lower()); t = re.sub(r'\d+', lambda m: extenso(int(m[0])), t).replace('catorze', 'quatorze')
    return re.sub(r'[^a-z]+', ' ', unicodedata.normalize('NFD', t).encode('ascii', 'ignore').decode()).strip()

def confere(url, refs, tr, vozes, falas):
    prepara(url, OUVE, {'id': 'ouve', 'task': 'asr'}); f = tr / 'ouvidas.json'; ouvidas = json.loads(f.read_text()) if f.exists() else {}
    for v in vozes:
        for t in falas:
            k = f'{v}/{nome(t)}'; w = tr / f'{k}.wav'
            if not w.exists() or ouvidas.get(k, {}).get('tam') == w.stat().st_size: continue
            r = curl('--form-string', 'model=ouve', '--form-string', 'language=pt', '-F', f'file=@{w}', url + '/v1/audio/transcriptions')
            try: ouvi = json.loads(r.stdout)['text']
            except Exception: print('  sem resposta', k, r.stdout[:120], flush=True); continue
            a, taxa = amostras(w); ouvidas[k] = {'tam': w.stat().st_size, 'texto': t, 'ouvi': ouvi, 'igual': round(difflib.SequenceMatcher(None, liso(t), liso(ouvi), autojunk=False).ratio(), 3), 'dur': round(len(a) / taxa, 2)}
            if len(ouvidas) % 20 == 0: f.write_text(json.dumps(ouvidas, ensure_ascii=False))
    f.write_text(json.dumps(ouvidas, ensure_ascii=False)); manda(url + '/v1/models/unload', {'id': 'ouve'}); print('conferido', len(ouvidas), flush=True)

def entrega(url, refs, tr, vozes, falas):
    for v in vozes:
        d = SAIDA / v; d.mkdir(parents=True, exist_ok=True); falta = 0
        for t in falas:
            w = tr / v / f'{nome(t)}.wav'; m = d / f'{nome(t)}.m4a'
            if not w.exists(): falta += not m.exists(); continue
            if m.exists() and m.stat().st_mtime > w.stat().st_mtime: continue
            a, taxa = amostras(w); a = corta(a, taxa); pico = sorted(map(abs, a))[int(len(a) * .995)] or 1; g = min(4, 17000 / pico)
            with tempfile.TemporaryDirectory() as tmp:
                x = pathlib.Path(tmp) / 'x.wav'
                with wave.open(str(x), 'wb') as o: o.setnchannels(1); o.setsampwidth(2); o.setframerate(taxa); o.writeframes(array.array('h', [max(-32000, min(32000, int(s * g))) for s in a]).tobytes())
                subprocess.run(['afconvert', '-f', 'm4af', '-d', 'aac@24000', '-b', '40000', '-q', '127', str(x), str(m)], check=True)
        ficam = {f'{nome(t)}.m4a' for t in falas}
        for m in d.glob('*.m4a'):
            if m.name not in ficam: m.unlink()  # frase que o app não fala mais
        print(v, len(list(d.glob('*.m4a'))), 'prontas, faltam', falta, flush=True)
    shutil.copy(FALAS, SAIDA / 'falas.txt')

REF = {}
if __name__ == '__main__':
    if len(sys.argv) < 5: raise SystemExit(__doc__)
    oq, url, refs, tr, *vozes = sys.argv[1:]; tr = pathlib.Path(tr); tr.mkdir(parents=True, exist_ok=True)
    {'grava': grava, 'confere': confere, 'entrega': entrega}[oq](url.rstrip('/'), pathlib.Path(refs), tr, vozes or ['amigo-agil'], FALAS.read_text(encoding='utf8').split('\n'))
