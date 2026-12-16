"""Monta o atleta: corpo do MPFB (CC0), uniforme, tênis e cabelo feitos aqui, esqueleto cmu_mb."""
import bpy, bmesh, addon_utils
from mathutils import Vector
addon_utils.enable("bl_ext.user_default.mpfb", default_set=True)
from bl_ext.user_default.mpfb.services.humanservice import HumanService
from bl_ext.user_default.mpfb.services.targetservice import TargetService

def mat(name, rgb, rough=.6, sheen=0.0, sss=0.0):
    m = bpy.data.materials.new(name); m.use_nodes = True; p = m.node_tree.nodes["Principled BSDF"]
    p.inputs["Base Color"].default_value = (*rgb, 1); p.inputs["Roughness"].default_value = rough
    if sheen: p.inputs["Sheen Weight"].default_value = sheen
    if sss: p.inputs["Subsurface Weight"].default_value = sss; p.inputs["Subsurface Radius"].default_value = (.9, .4, .25)
    return m

def piece(h, name, keep, push, m, solid=0.0, smooth=0):
    """Cópia do corpo só com os vértices em [keep], afastada [push] metros da pele, presa ao mesmo esqueleto."""
    o = h.copy(); o.data = h.data.copy(); o.name = name; bpy.context.collection.objects.link(o)
    for md in list(o.modifiers):
        if md.type == "MASK": o.modifiers.remove(md)
    o.shape_key_clear() if False else None
    bpy.context.view_layer.objects.active = o
    if o.data.shape_keys:
        o.shape_key_add(name="mix", from_mix=True)
        for kb in list(o.data.shape_keys.key_blocks): 
            if kb.name != "mix": o.shape_key_remove(kb)
        o.shape_key_remove(o.data.shape_keys.key_blocks["mix"])
    bm = bmesh.new(); bm.from_mesh(o.data); bm.verts.ensure_lookup_table()
    dl = bm.verts.layers.deform.active
    kill = [v for v in bm.verts if not keep(v, v[dl] if dl else {})]
    bmesh.ops.delete(bm, geom=kill, context="VERTS"); bm.to_mesh(o.data); bm.free()
    o.data.materials.clear(); o.data.materials.append(m)
    d = o.modifiers.new("afasta", "DISPLACE"); d.strength = push; d.mid_level = 0
    # pano não copia músculo: alisa o relevo do corpo
    ls = None
    if smooth: ls = o.modifiers.new("alisa", "LAPLACIANSMOOTH"); ls.iterations = smooth; ls.lambda_factor = 2.0; ls.use_volume_preserve = True; ls.use_normalized = True
    if solid: s = o.modifiers.new("espessura", "SOLIDIFY"); s.thickness = solid; s.offset = 1
    for md in [d] + ([ls] if ls else []) + ([s] if solid else []):
        while o.modifiers[0] != md: bpy.ops.object.modifier_move_up(modifier=md.name)
    sm = o.modifiers.new("suave", "SUBSURF"); sm.levels = 1; sm.render_levels = 1
    return o

def build(skin=(.36, .21, .13), jersey=(.025, .07, .26), trim=(1, .35, .12), shorts=None, shoes=(.92, .92, .9), hair=(.03, .025, .02), body=None):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    d = TargetService.get_default_macro_info_dict()
    d.update(gender=1.0, age=0.45, muscle=0.75, weight=0.45, height=0.6, proportions=0.9); d["race"] = {"african": .55, "caucasian": .35, "asian": .1}
    if body: d.update(body)
    h = HumanService.create_human(macro_detail_dict=d); h.name = "corpo"
    rig = HumanService.add_builtin_rig(h, "cmu_mb"); rig.name = "esqueleto"
    g = {vg.name: vg.index for vg in h.vertex_groups}
    me = h.data
    # posições com as formas do corpo aplicadas
    co = [v.co.copy() for v in me.vertices]
    if me.shape_keys:
        import numpy as np
        acc = [Vector() for _ in co]
        basis = me.shape_keys.key_blocks[0]
        for kb in me.shape_keys.key_blocks[1:]:
            if kb.value == 0: continue
            for i, p in enumerate(kb.data): acc[i] += (p.co - basis.data[i].co) * kb.value
        co = [basis.data[i].co + acc[i] for i in range(len(co))]
    zs = {n: max(1e-3, max((co[v.index].z for v in me.vertices for gg in v.groups if gg.group == g[n]), default=0)) for n in ("joint-l-knee", "joint-l-ankle", "joint-pelvis", "joint-neck", "joint-l-shoulder", "joint-l-elbow")}
    def zof(n): return zs[n]
    knee, ankle, pelvis, neck, shoulder = zof("joint-l-knee"), zof("joint-l-ankle"), zof("joint-pelvis"), zof("joint-neck"), zof("joint-l-shoulder")
    sx = max(abs(co[v.index].x) for v in me.vertices for gg in v.groups if gg.group == g["joint-l-shoulder"])
    g = {vg.name: vg.index for vg in h.vertex_groups}
    def ing(dv, n): return g[n] in dv and dv[g[n]] > .5
    def wsum(dv, names): return sum(dv.get(g[n], 0) for n in names if n in g)
    TORSO = ("LowerBack", "Spine", "Spine1", "Neck", "LeftShoulder", "RightShoulder", "Hips")
    LEGS = ("Hips", "LHipJoint", "RHipJoint", "LeftUpLeg", "RightUpLeg", "LowerBack")
    FEET = ("LeftFoot", "LeftToeBase", "RightFoot", "RightToeBase")
    ARMS = tuple(n for n in g if any(n.startswith(p) for p in ("LeftArm", "RightArm", "LeftForeArm", "RightForeArm", "LeftHand", "RightHand", "LThumb", "RThumb", "LeftFinger", "RightFinger")))
    def inbody(dv): return ing(dv, "body")
    def c(v): return co[v.index]
    def TOP(v, dv, m=0.0): return pelvis < c(v).z < neck - .05 - m and c(v).z < neck - (.15 if c(v).y < 0 else .08) - m + 1.6 * abs(c(v).x) and wsum(dv, ARMS) < .12 and (abs(c(v).x) < sx * (.6 - m * 2) or c(v).z < shoulder - .19 - m)
    def BOT(v, dv): return knee + .06 < c(v).z < pelvis + .1 and wsum(dv, ARMS) < .15
    def SHOE(v, dv): return c(v).z < ankle + .05 and wsum(dv, FEET) > .3
    # o uniforme também vai pintado na pele: fresta entre pano e corpo mostra pano
    skinm = mat("pele", skin, .45, sss=.15)
    ca = me.color_attributes.new("roupa", "FLOAT_COLOR", "POINT")
    vg_of = lambda v: {gg.group: gg.weight for gg in v.groups}
    for v in me.vertices:
        dv = vg_of(v)
        col = (*(shorts or jersey), 1) if BOT(v, dv) else (*jersey, 1) if TOP(v, dv, .025) else (*shoes, 1) if SHOE(v, dv) else (*skin, 1)
        ca.data[v.index].color = col
    nt = skinm.node_tree; at = nt.nodes.new("ShaderNodeAttribute"); at.attribute_name = "roupa"
    nt.links.new(at.outputs["Color"], nt.nodes["Principled BSDF"].inputs["Base Color"])
    h.data.materials.clear(); h.data.materials.append(skinm)
    jm = mat("camisa", jersey, .75); sm = mat("calção", shorts or jersey, .6); tm = mat("tênis", shoes, .4); hm = mat("cabelo", hair, .9)
    # regata: tronco entre a cintura e o pescoço, cava larga
    top = piece(h, "regata", lambda v, dv: inbody(dv) and TOP(v, dv), .01, jm, 0, smooth=20)
    # calção: dos quadris até acima do joelho, folgado
    bot = piece(h, "calção", lambda v, dv: inbody(dv) and BOT(v, dv), .022, sm, .004, smooth=8)
    # tênis
    sh = piece(h, "tênis", lambda v, dv: inbody(dv) and c(v).z < ankle + .05 and wsum(dv, FEET) > .3, .014, tm, .004)
    # cabelo curto
    hr = piece(h, "cabelo", lambda v, dv: ing(dv, "scalp"), .006, hm)
    return h, rig, [top, bot, sh, hr]
