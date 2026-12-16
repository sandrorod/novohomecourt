"""Lê capturas de movimento da CMU (.asf/.amc) e devolve, por quadro, a rotação de cada osso no mundo.
Funciona dentro do Blender (mathutils)."""
from mathutils import Matrix, Euler, Vector
import math

def _rot(axis, deg):
    return Matrix.Rotation(math.radians(deg), 3, axis.upper())

class Skeleton:
    def __init__(self, asf):
        self.bones = {}; self.parent = {}; self.order = []; self.unit = 1.0
        lines = open(asf).read().split("\n"); i = 0; sect = ""
        cur = None
        for raw in lines:
            l = raw.strip()
            if not l or l.startswith("#"): continue
            if l.startswith(":"):
                sect = l.split()[0]
                if sect == ":units": pass
                continue
            t = l.split()
            if sect == ":units" and t[0] == "length": self.unit = float(t[1])
            elif sect == ":bonedata":
                if t[0] == "begin": cur = {"dof": []}
                elif t[0] == "end": self.bones[cur["name"]] = cur; self.order.append(cur["name"]); cur = None
                elif cur is not None:
                    if t[0] == "name": cur["name"] = t[1]
                    elif t[0] == "direction": cur["dir"] = Vector(map(float, t[1:4]))
                    elif t[0] == "length": cur["len"] = float(t[1])
                    elif t[0] == "axis": cur["axis"] = (list(map(float, t[1:4])), t[4])
                    elif t[0] == "dof": cur["dof"] = t[1:]
            elif sect == ":hierarchy":
                if t[0] in ("begin", "end"): continue
                for c in t[1:]: self.parent[c] = t[0]
        for n, b in self.bones.items():
            a, o = b["axis"]; C = Matrix.Identity(3)
            for k, ch in enumerate(o): C = _rot(ch, a[k]) @ C
            b["C"] = C; b["Ci"] = C.inverted()
        # ordem de pai para filho
        done = ["root"]; rest = list(self.order)
        while rest:
            for n in list(rest):
                if self.parent.get(n) in done: done.append(n); rest.remove(n)
        self.order = done[1:]

    def meters(self, v):  # unidades da captura -> metros
        return v * (1.0 / self.unit) * 0.0254

def read_amc(path):
    frames = []; cur = None
    for raw in open(path):
        l = raw.strip()
        if not l or l.startswith("#") or l.startswith(":"): continue
        t = l.split()
        if len(t) == 1 and t[0].isdigit(): cur = {}; frames.append(cur); continue
        cur[t[0]] = list(map(float, t[1:]))
    return frames

def world(sk, fr):
    """Rotação de cada osso no mundo (sistema da captura: Y para cima) e posição da raiz."""
    r = fr["root"]; R = Matrix.Identity(3)
    for ch, v in zip("xyz", r[3:6]): R = _rot(ch, v) @ R
    W = {"root": R}
    for n in sk.order:
        b = sk.bones[n]; M = Matrix.Identity(3); vals = fr.get(n, [])
        for k, d in enumerate(b["dof"]):
            if d.startswith("r") and k < len(vals): M = _rot(d[1], vals[k]) @ M
        W[n] = W[sk.parent[n]] @ (b["C"] @ M @ b["Ci"])
    return W, Vector(r[0:3])

def positions(sk, W, root):
    """Ponta de cada osso no mundo, nas unidades da captura."""
    P = {"root": root.copy()}
    for n in sk.order:
        b = sk.bones[n]; P[n] = P[sk.parent[n]] + W[n] @ (b["dir"] * b["len"])
    return P

# nomes do esqueleto cmu_mb do MPFB
MAP = {"Hips": "root", "LHipJoint": "lhipjoint", "LeftUpLeg": "lfemur", "LeftLeg": "ltibia", "LeftFoot": "lfoot", "LeftToeBase": "ltoes",
       "RHipJoint": "rhipjoint", "RightUpLeg": "rfemur", "RightLeg": "rtibia", "RightFoot": "rfoot", "RightToeBase": "rtoes",
       "LowerBack": "lowerback", "Spine": "upperback", "Spine1": "thorax", "Neck": "lowerneck", "Neck1": "upperneck", "Head": "head",
       "LeftShoulder": "lclavicle", "LeftArm": "lhumerus", "LeftForeArm": "lradius", "LeftHand": "lwrist", "LeftFingerBase": "lhand", "LeftHandFinger1": "lfingers", "LThumb": "lthumb",
       "RightShoulder": "rclavicle", "RightArm": "rhumerus", "RightForeArm": "rradius", "RightHand": "rwrist", "RightFingerBase": "rhand", "RightHandFinger1": "rfingers", "RThumb": "rthumb"}
P = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))  # captura (Y para cima) -> Blender (Z para cima)
Pi = P.inverted()
