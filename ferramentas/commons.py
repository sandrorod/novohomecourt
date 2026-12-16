"""Lista os vídeos de basquete livres do Wikimedia Commons usados nos testes: python3 -I commons.py saida.tsv"""
import json,urllib.request,urllib.parse,time,sys
def q(**k):
    u="https://commons.wikimedia.org/w/api.php?"+urllib.parse.urlencode(dict(k,format="json"))
    for a in range(4):
        try: return json.load(urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":"generic-client/1.0"})))
        except Exception as e: print(e); time.sleep(30)
t=[]
for s in ["Boys Varsity Basketball","Basketball shot types success"]:
    r=q(action="query",list="search",srsearch=s+" filetype:video",srnamespace=6,srlimit=50); time.sleep(5); t+=[x["title"] for x in r["query"]["search"]]
t=list(dict.fromkeys(x for x in t if "asketball" in x))
with open(sys.argv[1],"w") as o:
    for i in range(0,len(t),20):
        for p in q(action="query",vilimit=1,titles="|".join(t[i:i+20]),prop="videoinfo",viprop="url|size|derivatives")["query"]["pages"].values():
            if "videoinfo" not in p: continue
            v=p["videoinfo"][0]; u={d.get("transcodekey") or "orig":d["src"] for d in v["derivatives"]}
            print(p["title"][5:],v["duration"],u.get("720p.vp9.webm") or u.get("1080p.vp9.webm") or u.get("480p.vp9.webm"),"|".join(u),sep="\t",file=o); time.sleep(0)
        time.sleep(5)
