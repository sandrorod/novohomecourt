"""Aplica uma captura da CMU ao esqueleto cmu_mb de um humano do MPFB."""
import bpy, math
from mathutils import Matrix, Vector, Quaternion
import mocap

def rest_info(arm):
    info = {}
    for b in arm.data.bones:
        info[b.name] = dict(rot=b.matrix_local.to_3x3(), head=b.head_local.copy(), dir=(b.tail_local - b.head_local).normalized(), parent=b.parent.name if b.parent else None)
    return info

def retarget(arm, asf, amc, start=0, end=None, step=4, frame0=1, ground=True, turn=0.0):
    """Captura a 120 q/s; [step]=4 dá 30 q/s. [turn]: giro em graus em volta do eixo vertical."""
    sk = mocap.Skeleton(asf); frames = mocap.read_amc(amc)[start:end:step]
    info = rest_info(arm); T = mocap.P; arm.rotation_euler.z = math.radians(turn)
    # alinha a direção de repouso de cada osso do humano com a da captura
    off = {}
    for mb, cb in mocap.MAP.items():
        if mb not in info: continue
        if cb == "root": off[mb] = Matrix.Identity(3); continue
        want = (T @ sk.bones[cb]["dir"]).normalized()
        off[mb] = info[mb]["dir"].rotation_difference(want).to_matrix()
    # escala: comprimento da perna
    legc = sk.meters(sk.bones["lfemur"]["len"] + sk.bones["ltibia"]["len"])
    legm = (info["LeftUpLeg"]["head"] - arm.data.bones["LeftFoot"].head_local).length
    k = legm / legc
    order = [b.name for b in arm.data.bones]  # já vem de pai para filho
    pbs = arm.pose.bones
    for pb in pbs: pb.rotation_mode = "QUATERNION"
    root0 = None; lows = []
    for fi, fr in enumerate(frames):
        W, root = mocap.world(sk, fr)
        pos = sk.meters(root) * k
        if root0 is None: root0 = pos.copy()
        pose = {}
        for name in order:
            if name not in mocap.MAP: 
                par = info[name]["parent"]; pose[name] = (pose[par] @ info[par]["rot"].inverted() @ info[name]["rot"]) if par else info[name]["rot"]
                continue
            cb = mocap.MAP[name]
            Wb = W[cb] if cb != "root" else W["root"]
            target = T @ Wb @ T.inverted() @ off[name] @ info[name]["rot"]
            par = info[name]["parent"]
            base = (pose[par] @ info[par]["rot"].inverted() @ info[name]["rot"]) if par else info[name]["rot"]
            basis = base.inverted() @ target
            pbs[name].rotation_quaternion = basis.to_quaternion()
            pose[name] = target
            pbs[name].keyframe_insert("rotation_quaternion", frame=frame0 + fi)
        hp = T @ Vector((pos.x, pos.y, pos.z))
        h0 = T @ Vector((root0.x, root0.y, root0.z))
        hips = pbs["Hips"]; rest = info["Hips"]
        want = Vector((hp.x - h0.x, hp.y - h0.y, hp.z)) 
        hips.location = rest["rot"].inverted() @ (want - rest["head"]) if False else rest["rot"].inverted() @ (Vector((want.x, want.y, 0)) + Vector((0, 0, want.z - h0.z)))
        hips.keyframe_insert("location", frame=frame0 + fi)
    return len(frames)
