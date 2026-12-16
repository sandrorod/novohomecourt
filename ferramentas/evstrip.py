"""Faixa densa (12 q/s) da região do aro em volta de cada momento: python3 -I evstrip.py video.mp4 caixas.det prefixo t1 t2 ..."""
import sys,subprocess,os,re
from PIL import Image,ImageDraw
src,det,out=sys.argv[1:4]; ts=[float(x) for x in sys.argv[4:]]
F=os.path.expanduser("~/.ffmpeg-static/node_modules/ffmpeg-static/ffmpeg")
W,H=map(int,re.search(r", (\d{3,5})x(\d{3,5})",subprocess.run([F,"-i",src],capture_output=True,text=True).stderr).groups()); k=W/640
rims={}
for l in open(det):
    r=l.split(); a=[list(map(float,b.split(",")[1:])) for b in r[1:] if b[0]=="a"]; a=[x for x in a if x[0]>=.4]
    if a: s,x0,y0,x1,y1=max(a,key=lambda x:x[0]*(x[3]-x[1])); rims[int(r[0])]=((x0+x1)/2*k,(y0+.1*(y1-y0))*k,(x1-x0)*k)
for t in ts:
    n0=int((t-1.2)*30); near=sorted([f for f in rims if abs(f-n0-30)<60],key=lambda f:abs(f-n0-30))[:5]
    if not near: print(t,"sem aro"); continue
    cx,cy,w=[sorted(rims[f][i] for f in near)[len(near)//2] for i in range(3)]; s=max(140,int(7*w)); x0=int(min(max(0,cx-s/2),W-s)); y0=int(min(max(0,cy-.6*s),H-s))
    raw=subprocess.run([F,"-v","error","-ss","%.2f"%(n0/30),"-i",src,"-t","3","-vf","fps=12,crop=%d:%d:%d:%d,scale=180:180"%(s,s,x0,y0),"-pix_fmt","rgb24","-f","rawvideo","-"],capture_output=True).stdout
    fr=[Image.frombuffer("RGB",(180,180),raw[i:i+180*180*3]) for i in range(0,len(raw)-180*180*3+1,180*180*3)]
    im=Image.new("RGB",(12*180,3*180))
    for i,f in enumerate(fr[:36]): ImageDraw.Draw(f).text((3,2),"%.2f"%(n0/30+i/12),fill=(255,255,0)); im.paste(f,(i%12*180,i//12*180))
    im.save("%s_%05.1f.jpg"%(out,t),quality=82)
