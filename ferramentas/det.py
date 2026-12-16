"""Prepara um vídeo para o AutoTest: quadros 640 px em yuv444p (.yuv) e as caixas do modelo do app (.det).
venv/bin/python -I det.py modelo.onnx video.mp4 saida_sem_extensao [cada=6] [inicio_s] [duracao_s] [--sem-yuv]"""
import sys,subprocess,numpy as np,onnxruntime as ort
m,src,out=sys.argv[1:4]; every=int(sys.argv[4]) if len(sys.argv)>4 and sys.argv[4]!='--sem-yuv' else 6
args=[a for a in sys.argv if a!='--sem-yuv']; ss=args[5:6] and ["-ss",sys.argv[5]] or []; tt=args[6:7] and ["-t",args[6]] or []
F=__import__("os").path.expanduser("~/.ffmpeg-static/node_modules/ffmpeg-static/ffmpeg")
probe=subprocess.run([F,"-i",src],capture_output=True,text=True).stderr
import re; W,H=map(int,re.search(r", (\d{3,5})x(\d{3,5})",probe).groups()); k=640/max(W,H); w=int(W*k)//2*2; h=int(H*k)//2*2
p=subprocess.Popen([F,"-v","error",*ss,"-i",src,*tt,"-vf","fps=30,scale=%d:%d"%(w,h),"-pix_fmt","yuv444p","-f","rawvideo","-"],stdout=subprocess.PIPE)
s=ort.InferenceSession(m,providers=["CPUExecutionProvider"]); N=640; K=["b","j","a"]
def boxes(y,u,v):
    yy=1.164*(y.astype(np.float32)-16); uu=u.astype(np.float32)-128; vv=v.astype(np.float32)-128
    rgb=np.stack([yy+1.793*vv,yy-.533*vv-.213*uu,yy+2.112*uu]).clip(0,255)/255
    sc=N/max(w,h); nw,nh=min(N,int(w*sc)),min(N,int(h*sc)); x0,y0=(N-nw)//2,(N-nh)//2
    yi=np.minimum(h-1,(np.arange(nh)/sc).astype(int)); xi=np.minimum(w-1,(np.arange(nw)/sc).astype(int))
    img=np.full((3,N,N),114/255,np.float32); img[:,y0:y0+nh,x0:x0+nw]=rgb[:,yi][:,:,xi]
    o=s.run(None,{"images":img[None]})[0][0]; r=[]
    for c in range(3):
        idx=np.where(o[4+c]>.25)[0]; l=sorted([(o[4+c,i],o[0,i],o[1,i],o[2,i],o[3,i]) for i in idx],reverse=True); keep=[]
        for q in l:
            a=(q[1]-q[3]/2,q[2]-q[4]/2,q[1]+q[3]/2,q[2]+q[4]/2)
            def iou(b):
                ix=max(0,min(a[2],b[2])-max(a[0],b[0]))*max(0,min(a[3],b[3])-max(a[1],b[1])); return ix/((a[2]-a[0])*(a[3]-a[1])+(b[2]-b[0])*(b[3]-b[1])-ix)
            if all(iou(b)<=.5 for b in keep): keep.append(a); r.append("%s,%.3f,%.1f,%.1f,%.1f,%.1f"%(K[c],q[0],(a[0]-x0)/sc,(a[1]-y0)/sc,(a[2]-x0)/sc,(a[3]-y0)/sc))
    return r
n=0
keep="--sem-yuv" not in sys.argv
with open(out+".yuv" if keep else "/dev/null","wb") as fy, open(out+".det","w") as fd:
    while True:
        b=p.stdout.read(3*w*h)
        if len(b)<3*w*h: break
        fy.write(b)
        if n%every==0:
            a=np.frombuffer(b,np.uint8).reshape(3,h,w); fd.write(" ".join([str(n)]+boxes(a[0],a[1],a[2]))+"\n")
        n+=1
print(out,w,h,n)
