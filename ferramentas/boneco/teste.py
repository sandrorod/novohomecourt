import bpy, sys, os, math
sys.path.insert(0, os.path.dirname(__file__))
import atleta, retarget
from mathutils import Vector
M = sys.argv[sys.argv.index("--") + 1]; out = sys.argv[sys.argv.index("--") + 2]
h, rig, parts = atleta.build()
n = retarget.retarget(rig, M + "/06.asf", M + "/06_14.amc", step=4, turn=180)
sc = bpy.context.scene; sc.render.engine = "BLENDER_EEVEE_NEXT"; sc.render.resolution_x = 512; sc.render.resolution_y = 640; sc.render.film_transparent = True
cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); sc.collection.objects.link(cam); sc.camera = cam
cam.location = (2.6, -5.5, 1.2); cam.rotation_euler = (math.radians(88), 0, math.radians(25)); cam.data.lens = 50
for nm, loc, e, col in [("key", (3, -3, 4), 900, (1, .96, .9)), ("rim", (-3, 2, 3), 1500, (1, .55, .25)), ("fill", (-3, -4, 1.5), 250, (.6, .7, 1))]:
    L = bpy.data.objects.new(nm, bpy.data.lights.new(nm, "AREA")); L.data.energy = e; L.data.color = col; L.data.size = 2; L.location = loc; sc.collection.objects.link(L)
    L.rotation_euler = (Vector((0, 0, 1)) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True; w.node_tree.nodes["Background"].inputs[0].default_value = (.15, .16, .18, 1)
for f in (1, n // 4, n // 2, 3 * n // 4, n - 2):
    sc.frame_set(f); sc.render.filepath = "%s_%03d.png" % (out, f); bpy.ops.render.render(write_still=True)
print("QUADROS", n)
