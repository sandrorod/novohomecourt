"""Caixas do modelo como no app: imagem inteira sem bordas vazias (.det, a cada 3 quadros) e recorte de 320 em volta do aro (.roi, a cada 2).
venv/bin/python -I det2.py modelo.onnx pasta nome largura altura   (usa pasta/nome.yuv, 30 q/s)"""
import sys,numpy as np,onnxruntime as ort
m,d,nome,w,h=sys.argv[1:6]; w=int(w);h=int(h)
o=ort.SessionOptions();o.intra_op_num_threads=2;s=ort.InferenceSession(m,o,providers=["CPUExecutionProvider"]);K="bja";AN={}
def anc(H,W):
    if (H,W) not in AN:
        a=[];t=[]
        for k in(8,16,32):
            y,x=np.mgrid[0:H//k,0:W//k];a.append(np.stack([x.ravel()+.5,y.ravel()+.5]));t.append(np.full(a[-1].shape[1],k))
        AN[H,W]=(np.concatenate(a,1)[None].astype("f"),np.concatenate(t)[None].astype("f"))
    return AN[H,W]
def boxes(p,x0,y0,cw,ch,N):
    k=N/max(cw,ch);nw,nh=min(N,int(cw*k)),min(N,int(ch*k));W=-(-nw//32)*32;H=-(-nh//32)*32;px=(W-nw)//2;py=(H-nh)//2
    yi=y0+np.minimum(ch-1,(np.arange(nh)/k).astype(int));xi=x0+np.minimum(cw-1,(np.arange(nw)/k).astype(int))
    y,u,v=[q[yi][:,xi].astype("f") for q in p];y=1.164*(y-16);u-=128;v-=128
    img=np.full((1,3,H,W),114/255,"f");img[0,:,py:py+nh,px:px+nw]=np.stack([y+1.793*v,y-.533*v-.213*u,y+2.112*u]).clip(0,255)/255
    a,t=anc(H,W);r=s.run(None,{"images":img,"ancoras":a,"passos":t})[0][0];out=[]
    for c in range(3):
        l=sorted([(float(r[4+c,i]),*[float(z) for z in r[:4,i]]) for i in np.where(r[4+c]>.25)[0]],reverse=True);keep=[]
        for q in l:
            b=(q[1]-q[3]/2,q[2]-q[4]/2,q[1]+q[3]/2,q[2]+q[4]/2)
            def iou(z):
                i=max(0,min(b[2],z[2])-max(b[0],z[0]))*max(0,min(b[3],z[3])-max(b[1],z[1]));return i/((b[2]-b[0])*(b[3]-b[1])+(z[2]-z[0])*(z[3]-z[1])-i)
            if all(iou(z)<=.5 for z in keep): keep.append(b);out.append((K[c],q[0],(b[0]-px)/k+x0,(b[1]-py)/k+y0,(b[2]-px)/k+x0,(b[3]-py)/k+y0))
    return out
def txt(n,l): return " ".join([str(n)]+["%s,%.3f,%.1f,%.1f,%.1f,%.1f"%q for q in l])+"\n"
Y=np.memmap("%s/%s.yuv"%(d,nome),np.uint8,"r").reshape(-1,3,h,w);rim=[];
with open("%s/%s.det"%(d,nome),"w") as fd,open("%s/%s.roi"%(d,nome),"w") as fr:
    for n in range(len(Y)):
        p=Y[n]
        if n%3==0:
            b=boxes(p,0,0,w,h,640);fd.write(txt(n,b));a=[q for q in b if q[0]=="a" and q[1]>=.4]
            if a: q=max(a,key=lambda q:q[1]*(q[4]-q[2]));rim.append(((q[2]+q[4])/2,q[3]+.1*(q[5]-q[3]),min(.85*(q[4]-q[2]),.86*(q[5]-q[3]))));rim=rim[-3:]
        if n%2==0 and rim:
            cx,cy,rw=[sorted(z)[len(z)//2] for z in zip(*rim)];side=min(max(320,9*rw),max(w,h));cw=int(min(side,w));ch=int(min(side,h))
            x0=int(min(max(0,cx-cw/2),w-cw));y0=int(min(max(0,cy-.62*ch),h-ch));l=[]
            for q in boxes(p,x0,y0,cw,ch,320):
                if q[0]=="j" or (x0>0 and q[2]<x0+3) or (y0>0 and q[3]<y0+3) or (x0+cw<w and q[4]>x0+cw-3) or (y0+ch<h and q[5]>y0+ch-3): continue
                l.append(q)
            fr.write(txt(n,l))
print(nome,len(Y))
