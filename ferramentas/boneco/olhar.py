"""Blender: grava as posições das juntas de cada captura (a cada 15 quadros) em JSON, para escolher movimentos."""
import sys, os, json, glob
sys.path.insert(0, os.path.dirname(__file__))
import mocap
M = sys.argv[sys.argv.index("--") + 1]; out = sys.argv[sys.argv.index("--") + 2]
res = {}
for amc in sorted(glob.glob(M + "/*.amc")):
    n = os.path.basename(amc)[:-4]; sk = mocap.Skeleton(M + "/" + n.split("_")[0] + ".asf"); fr = mocap.read_amc(amc)
    seq = []
    for i in range(0, len(fr), 15):
        W, root = mocap.world(sk, fr[i]); P = mocap.positions(sk, W, root)
        seq.append({k: [v.x * sk.unit, v.y * sk.unit, v.z * sk.unit] for k, v in P.items()})
    res[n] = {"n": len(fr), "parent": sk.parent, "seq": seq}
json.dump(res, open(out, "w")); print("PRONTO", len(res))
