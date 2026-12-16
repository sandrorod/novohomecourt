"""Blender: renderiza um movimento da CMU no atleta, com bola quando faz sentido.
Uso: render.sh anima.py <saída> -- e as opções em CHUA_CLIP: nome,inicio_s,fim_s,bola(nada|drible|arremesso)"""
import bpy, sys, os, math
sys.path.insert(0, os.path.dirname(__file__))
import atleta, retarget
from mathutils import Vector
M = sys.argv[sys.argv.index("--") + 1]; out = sys.argv[sys.argv.index("--") + 2]
clip, a, b, ball = os.environ["CHUA_CLIP"].split(","); a = float(a); b = float(b)
FPS = 12; step = 120 // FPS
h, rig, parts = atleta.build()
n = retarget.retarget(rig, M + "/" + clip.split("_")[0] + ".asf", M + "/" + clip + ".amc", start=int(a * 120), end=int(b * 120), step=step, turn=180)
sc = bpy.context.scene; sc.frame_start = 1; sc.frame_end = n
def wp(bone, tail=True):
    pb = rig.pose.bones[bone]; return rig.matrix_world @ (pb.tail if tail else pb.head)
# vira o corpo para a câmera (a captura pode estar de qualquer lado): frente média dos quadris
fw = Vector()
for f in range(1, n + 1):
    sc.frame_set(f); rt = wp("RightUpLeg", False) - wp("LeftUpLeg", False); fw += Vector((0, 0, 1)).cross(Vector((rt.x, rt.y, 0))).normalized()
want = math.atan2(-math.cos(math.radians(22)) * -1, math.sin(math.radians(22)) * -1)  # direção que aponta para a câmera
cur = math.atan2(fw.y, fw.x); cam_dir = math.atan2(-math.cos(math.radians(22)), math.sin(math.radians(22)))
rig.rotation_euler.z += cam_dir - cur + float(os.environ.get("CHUA_GIRO", "0")) * math.pi / 180
bpy.context.view_layer.update()
# centra o movimento no quadro
xs = []; 
for f in range(1, n + 1): sc.frame_set(f); xs.append(wp("Hips", False))
mid = sum(xs, Vector()) / len(xs); rig.location.x -= mid.x; rig.location.y -= mid.y
# pés no chão: o ponto mais baixo dos dedos no quadro mais baixo vai a z=0
low = 9.0
for f in range(1, n + 1):
    sc.frame_set(f); low = min(low, wp("LeftToeBase").z, wp("RightToeBase").z, wp("LeftFoot", False).z, wp("RightFoot", False).z)
rig.location.z -= low - .035
# bola
R = .12
if ball != "nada":
    bpy.ops.mesh.primitive_uv_sphere_add(radius=R, segments=48, ring_count=24); bo = bpy.context.object; bo.name = "bola"
    bpy.ops.object.shade_smooth()
    m = bpy.data.materials.new("bola"); m.use_nodes = True; nt = m.node_tree; p = nt.nodes["Principled BSDF"]
    p.inputs["Roughness"].default_value = .55
    # gomos escuros: faixas pela coordenada do objeto
    tc = nt.nodes.new("ShaderNodeTexCoord"); sep = nt.nodes.new("ShaderNodeSeparateXYZ"); nt.links.new(tc.outputs["Object"], sep.inputs[0])
    def band(sock):
        ab = nt.nodes.new("ShaderNodeMath"); ab.operation = "ABSOLUTE"; nt.links.new(sock, ab.inputs[0])
        lt = nt.nodes.new("ShaderNodeMath"); lt.operation = "LESS_THAN"; lt.inputs[1].default_value = .006; nt.links.new(ab.outputs[0], lt.inputs[0]); return lt.outputs[0]
    mx = nt.nodes.new("ShaderNodeMath"); mx.operation = "MAXIMUM"; nt.links.new(band(sep.outputs[0]), mx.inputs[0]); nt.links.new(band(sep.outputs[2]), mx.inputs[1])
    mix = nt.nodes.new("ShaderNodeMix"); mix.data_type = "RGBA"; mix.inputs[6].default_value = (.62, .16, .03, 1); mix.inputs[7].default_value = (.03, .02, .02, 1)
    nt.links.new(mx.outputs[0], mix.inputs[0]); nt.links.new(mix.outputs[2], p.inputs["Base Color"])
    bo.data.materials.append(m)
    hands = {}
    for f in range(1, n + 1): sc.frame_set(f); hands[f] = (wp("LeftHand"), wp("RightHand"))
    if ball == "drible":
        side = max((0, 1), key=lambda i: max(hands[f][i].z for f in hands) - min(hands[f][i].z for f in hands))
        hz = [hands[f][side].z for f in range(1, n + 1)]
        tops = [i for i in range(1, n - 1) if hz[i] >= hz[i - 1] and hz[i] > hz[i + 1]] or [0, n - 1]
        if tops[0] != 0: tops = [0] + tops
        if tops[-1] != n - 1: tops = tops + [n - 1]
        for k in range(len(tops) - 1):
            ta, tb = tops[k], tops[k + 1]
            for i in range(ta, tb + 1):
                s = (i - ta) / max(1, tb - ta); pa = hands[ta + 1][side]; pb_ = hands[tb + 1][side]; hp = pa.lerp(pb_, s)
                top = min(pa.z, pb_.z) - R - .02
                bo.location = (hp.x, hp.y - .05, R + (top - R) * abs(1 - 2 * s)); bo.keyframe_insert("location", frame=i + 1)
    else:  # arremesso: entre as mãos até a mão de cima parar de subir, depois voa
        rz = [hands[f][1].z for f in range(1, n + 1)]; rel = max(range(n), key=lambda i: rz[i])
        for i in range(n):
            if i <= rel:
                l, r_ = hands[i + 1]; c = (l + r_) / 2; bo.location = (c.x, c.y - .06, c.z + .05)
            else:  # depois de solta, a bola é desenhada pelo app (vai até o aro da cena)
                bo.location = (0, 0, -5)
            bo.keyframe_insert("location", frame=i + 1)
        RELEASE = rel
    for fc in (bo.animation_data.action.fcurves if bo.animation_data else []):
        for kp in fc.keyframe_points: kp.interpolation = "LINEAR"
# chão que só recebe sombra
bpy.ops.mesh.primitive_plane_add(size=12); fl = bpy.context.object; fl.is_shadow_catcher = True
# câmera ortográfica fixa (mesma escala em todos os movimentos), três quartos de frente
cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); sc.collection.objects.link(cam); sc.camera = cam
ORTHO = 3.3; cam.data.type = "ORTHO"; cam.data.ortho_scale = ORTHO
ang = math.radians(22); cam.location = (8 * math.sin(ang), -8 * math.cos(ang), 1.75); cam.rotation_euler = (math.radians(86.2), 0, ang)
cam.data.shift_y = .07
for nm, loc, e, col, sz in [("key", (3.5, -3, 4.5), 1100, (1, .97, .92), 3), ("rim", (-3.5, 2.5, 3), 1300, (1, .62, .35), 1.5), ("fill", (-4, -4, 1.8), 220, (.7, .78, 1), 4), ("top", (0, 0, 6), 250, (1, 1, 1), 5)]:
    L = bpy.data.objects.new(nm, bpy.data.lights.new(nm, "AREA")); L.data.energy = e; L.data.color = col; L.data.size = sz; L.location = loc; sc.collection.objects.link(L)
    L.rotation_euler = (Vector((0, 0, 1)) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True; w.node_tree.nodes["Background"].inputs[0].default_value = (.05, .055, .06, 1)
sc.render.engine = "CYCLES"; sc.cycles.samples = int(os.environ.get("CHUA_SPP", "16")); sc.cycles.use_denoising = True; sc.cycles.device = "CPU"
sc.render.resolution_x = int(os.environ.get("CHUA_W", "360")); sc.render.resolution_y = int(sc.render.resolution_x * 1.25); sc.render.film_transparent = True
sc.view_settings.view_transform = "Standard"; sc.view_settings.look = "None"; sc.view_settings.exposure = -.35
# dados para o app: quadro em que a bola sai e onde (fração da imagem)
import json
from bpy_extras.object_utils import world_to_camera_view
bpy.context.view_layer.update()
meta = {"n": n, "fps": FPS, "ortho": ORTHO}
if ball == "arremesso":
    sc.frame_set(RELEASE + 1); l, r_ = wp("LeftHand"), wp("RightHand"); q = world_to_camera_view(sc, cam, (l + r_) / 2 + Vector((0, 0, .1)))
    meta.update(release=RELEASE, x=round(q.x, 3), y=round(1 - q.y, 3))
sc.frame_set(1); q = world_to_camera_view(sc, cam, Vector((0, 0, 0))); meta["floor"] = round(1 - q.y, 3)
os.makedirs(out, exist_ok=True); json.dump(meta, open(out + "/meta.json", "w"))
only = os.environ.get("CHUA_SO")
frames = [int(x) for x in only.split()] if only else range(1, n + 1)
for f in frames:
    sc.frame_set(f); sc.render.filepath = "%s/%02d.png" % (out, f - 1); bpy.ops.render.render(write_still=True)
print("QUADROS", n)
