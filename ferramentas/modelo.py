"""Solta o tamanho de entrada do modelo de visão: python -I modelo.py entrada.onnx saida.onnx
As âncoras e os passos, fixos para 640x640 no original, viram entradas; o app as calcula para cada tamanho (múltiplos de 32)."""
import sys,onnx,numpy as np
from onnx import numpy_helper as nh,helper as oh,TensorProto as T
m=onnx.load(sys.argv[1]); g=m.graph; c={n.output[0]:n for n in g.node if n.op_type=="Constant"}; drop=[]
def swap(node,i,name):
    old=node.input[i]; node.input[i]=name; drop.append(old)
for n in g.node:
    if n.op_type=="Reshape":
        k=c[n.input[1]]; a=nh.to_array(k.attribute[0].t).copy(); a[a==8400]=-1
        if (a==-1).sum()>1: raise SystemExit("duas dimensões soltas em "+n.name)
        k.attribute[0].t.CopyFrom(nh.from_array(a,k.attribute[0].t.name))
    if n.name in("/model.22/Sub","/model.22/Add_1"): swap(n,0,"ancoras")
    if n.name=="/model.22/Mul_2": swap(n,1,"passos")
for n in [x for x in g.node if x.op_type=="Constant" and x.output[0] in drop]: g.node.remove(n)
def free(v,dims):
    for d,x in zip(v.type.tensor_type.shape.dim,dims):
        if isinstance(x,str): d.ClearField("dim_value"); d.dim_param=x
free(g.input[0],[1,3,"h","w"]); free(g.output[0],[1,7,"n"]); del g.value_info[:]
g.input.extend([oh.make_tensor_value_info("ancoras",T.FLOAT,[1,2,"n"]),oh.make_tensor_value_info("passos",T.FLOAT,[1,"n"])])
onnx.checker.check_model(m); onnx.save(m,sys.argv[2])
