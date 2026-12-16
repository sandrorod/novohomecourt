"""Lê só os arquivos pedidos de um pacote do MakeHuman (CC0), sem baixar o pacote inteiro.
python3 -I rz.py pacote            lista
python3 -I rz.py pacote saida trecho...   extrai os arquivos cujo nome contém algum trecho"""
import zipfile,io,urllib.request,sys,os
class R(io.RawIOBase):
    def __init__(s,u): s.u=u; s.p=0; s.n=int(urllib.request.urlopen(urllib.request.Request(u,method="HEAD")).headers["Content-Length"])
    def seekable(s): return True
    def readable(s): return True
    def tell(s): return s.p
    def seek(s,o,w=0): s.p={0:0,1:s.p,2:s.n}[w]+o; return s.p
    def readinto(s,b):
        if s.p>=s.n: return 0
        e=min(s.n,s.p+len(b)); d=urllib.request.urlopen(urllib.request.Request(s.u,headers={"Range":"bytes=%d-%d"%(s.p,e-1)})).read(); b[:len(d)]=d; s.p+=len(d); return len(d)
z=zipfile.ZipFile(io.BufferedReader(R("https://files2.makehumancommunity.org/asset_packs/%s/%s_cc0.zip"%(sys.argv[1],sys.argv[1])),1<<22))
if len(sys.argv)==2:
    for i in z.infolist(): print(i.filename,i.file_size//1000)
else:
    out=os.path.realpath(sys.argv[2])
    for i in z.infolist():
        if any(k in i.filename for k in sys.argv[3:]):
            assert os.path.realpath(os.path.join(out,i.filename)).startswith(out+os.sep); z.extract(i,out); print(i.filename,i.file_size//1000)
