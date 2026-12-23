# Lit les FBX du chat (Z-Anatomy) avec bpy et range les maillages, en coordonnées monde, dans build/chat_brut.pkl.
import bpy, sys, glob, os, pickle, numpy as np
S = os.path.expanduser('~/dev/anatomie-src'); out = []
for f in sorted(glob.glob(S + '/chat/Models/Fbx chat/*.fbx')):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.fbx(filepath=f, use_anim=False, use_custom_normals=False); g = os.path.basename(f)[:-4]; k = 0
    dg = bpy.context.evaluated_depsgraph_get()
    for o in bpy.data.objects:
        path = []; p = o
        while p: path.append(p.name); p = p.parent
        if o.type != 'MESH':
            out.append((g, path[::-1], o.type, [], None, None, None)); continue
        me = o.data; me.calc_loop_triangles(); n = len(me.vertices); V = np.zeros(n * 3); me.vertices.foreach_get('co', V); V = V.reshape(-1, 3); M = np.array(o.matrix_world); V = V @ M[:3, :3].T + M[:3, 3]
        t = len(me.loop_triangles); F = np.zeros(t * 3, int); me.loop_triangles.foreach_get('vertices', F); mi = np.zeros(t, int); me.loop_triangles.foreach_get('material_index', mi); F = F.reshape(-1, 3)
        if np.linalg.det(M[:3, :3]) < 0: F = F[:, ::-1]
        out.append((g, path[::-1], 'MESH', [m.name if m else '' for m in me.materials], V.astype('f4'), F.astype('i4'), mi.astype('i2'))); k += 1
    print(g, len(bpy.data.objects), k, flush=True)
pickle.dump(out, open(S + '/build/chat_brut.pkl', 'wb'))
