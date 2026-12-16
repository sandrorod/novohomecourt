"""Momentos em que o modelo viu a bola perto do aro (candidatos a arremesso): python3 -I events.py caixas.det"""
import sys
near=[]
for l in open(sys.argv[1]):
    r=l.split(); f=int(r[0]); bs=[b.split(",") for b in r[1:]]
    a=[list(map(float,b[1:])) for b in bs if b[0]=="a" and float(b[1])>=.4]; bl=[list(map(float,b[1:])) for b in bs if b[0]=="b"]
    for s,ax0,ay0,ax1,ay1 in a:
        w=ax1-ax0
        for _,bx0,by0,bx1,by1 in bl:
            if abs((bx0+bx1)/2-(ax0+ax1)/2)<2*w and -4*w<(by0+by1)/2-ay0<1.5*w: near.append(f)
ev=[]
for f in sorted(set(near)):
    if ev and f-ev[-1][-1]<=45: ev[-1].append(f)
    else: ev.append([f])
print(" ".join("%.1f"%(e[0]/30) for e in ev))
