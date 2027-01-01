# Junta os quadros do personagem num vídeo para testar a contagem: video_teste.py saida.mp4 LxA clip:seg,clip:seg [altura]
import sys,json,subprocess,pathlib
from PIL import Image
A=str(pathlib.Path(__file__).resolve().parents[2]/'app/src/main/assets/atleta')+'/'
out,size,seq=sys.argv[1:4]; W,H=map(int,size.split('x')); tall=float(sys.argv[4]) if len(sys.argv)>4 else .62
p=subprocess.Popen(['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}','-r','15','-i','-','-c:v','libx264','-preset','veryfast','-pix_fmt','yuv420p','-g','15',out],stdin=subprocess.PIPE)
bg=Image.new('RGB',(W,H),(176,182,188)); bg.paste((120,92,66),(0,int(H*.84),W,H))
import glob
for part in seq.split(','):
    c,s=part.split(':'); m=json.load(open(A+c+'/meta.json')); f=sorted(x for x in glob.glob(A+c+'/[0-9]*.webp')); lap=float(m.get('lap') or m.get('t') or m.get('dur') or len(f)/24)
    im=[Image.open(x).convert('RGBA') for x in f]; k=H*tall/.62/im[0].height
    im=[i.resize((int(i.width*k),int(i.height*k))) for i in im]; fr=[]
    for i in im: b=bg.copy(); b.paste(i,((W-i.width)//2,int(H*.97)-i.height),i); fr.append(b.tobytes())
    print(c,len(f),lap,im[0].size)
    for n in range(int(float(s)*15)): p.stdin.write(fr[int(n/15/lap*len(fr))%len(fr)])
p.stdin.close(); p.wait()
