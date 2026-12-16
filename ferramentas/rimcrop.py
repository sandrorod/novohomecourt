"""Para rotular arremessos: recorta a região do aro (seguindo as caixas do .det) em mosaicos numerados.
python3 -I rimcrop.py video.mp4 caixas.det saida_prefixo [quadros_por_s=6]"""
import sys,subprocess,os,re
src,det,out=sys.argv[1:4]; fps=int(sys.argv[4]) if len(sys.argv)>4 else 6
F=os.path.expanduser("~/.ffmpeg-static/node_modules/ffmpeg-static/ffmpeg")
W,H=map(int,re.search(r", (\d{3,5})x(\d{3,5})",subprocess.run([F,"-i",src],capture_output=True,text=True).stderr).groups()); k=W/640
rims={}
for l in open(det):
    r=l.split(); a=[list(map(float,b.split(",")[1:])) for b in r[1:] if b[0]=="a"]
    a=[x for x in a if x[0]>=.4]
    if a: s,x0,y0,x1,y1=max(a,key=lambda x:x[0]*(x[3]-x[1])); rims[int(r[0])]=((x0+x1)/2*k,(y0+.1*(y1-y0))*k,(x1-x0)*k)
fr=sorted(rims); C=240
def at(n):
    # aro mais próximo no tempo (até 1 s), suavizado
    near=[f for f in fr if abs(f-n)<=30]
    if not near: return None
    near.sort(key=lambda f:abs(f-n)); near=near[:3]; return [sum(rims[f][i] for f in near)/len(near) for i in range(3)]
step=30//fps; frames=[]
p=subprocess.Popen([F,"-v","error","-i",src,"-vf","fps=30","-pix_fmt","rgb24","-f","rawvideo","-"],stdout=subprocess.PIPE)
from PIL import Image,ImageDraw
n=0; tiles=[]; page=0
def flush():
    global tiles,page
    if not tiles: return
    cols=12; rows=(len(tiles)+cols-1)//cols; im=Image.new("RGB",(cols*160,rows*160))
    for i,t in enumerate(tiles): im.paste(t,(i%cols*160,i//cols*160))
    im.save("%s_%02d.jpg"%(out,page),quality=80); page+=1; tiles=[]
while True:
    b=p.stdout.read(W*H*3)
    if len(b)<W*H*3: break
    if n%step==0:
        r=at(n)
        if r:
            cx,cy,w=r; s=max(120,int(6*w)); x0=int(min(max(0,cx-s/2),W-s)); y0=int(min(max(0,cy-.55*s),H-s))
            im=Image.frombuffer("RGB",(W,H),b).crop((x0,y0,x0+s,y0+s)).resize((160,160)); d=ImageDraw.Draw(im); d.text((3,2),"%.1f"%(n/30),fill=(255,255,0)); tiles.append(im)
            if len(tiles)==96: flush()
    n+=1
flush(); print(page,"páginas")
