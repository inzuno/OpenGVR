# Zones secondaires (tendon d'un muscle, cartilage d'un os, substance blanche, racine d'une dent) reportées sur les sommets simplifiés.
import sys, json, struct, pickle, numpy as np
S = '/home/inzuno/dev/anatomie-src'; sys.path.insert(0, S + '/outils'); import DracoPy; from scipy.spatial import cKDTree; import glb
SEC = {'Tendon', 'Cartilage', 'Brain-Inner', 'Teeth-roots', 'Dentine'}
ze = {x[1]: x for x in pickle.load(open(S + '/build/z_e.pkl', 'rb'))}; W = {}; M = {}
for s in 'skeletal muscular joints cardiovascular nervous lymphatic visceral'.split():
    f = open(f'{S}/nq/{s}.glb', 'rb'); h = f.read(20); j = json.loads(f.read(struct.unpack('<I', h[12:16])[0])); f.read(8); b = f.read(); N = j['nodes']; par = {c: i for i, x in enumerate(N) for c in x.get('children', [])}
    def world(i): return (world(par[i]) if i in par else np.eye(4)) @ glb.local(N[i])
    for i, x in enumerate(N):
        if 'mesh' not in x: continue
        P = j['meshes'][x['mesh']]['primitives']; ms = [j['materials'][p['material']]['name'] if 'material' in p else '' for p in P]; n = x['extras']['za_name']; M[n] = ms[0]
        if not any(m in SEC for m in ms[1:]) or n not in ze: continue
        m = world(i); A = [[], []]
        for p, q in zip(P, ms):
            d = p['extensions']['KHR_draco_mesh_compression']; bv = j['bufferViews'][d['bufferView']]; g = DracoPy.decode(b[bv.get('byteOffset', 0):bv.get('byteOffset', 0) + bv['byteLength']]); v = np.asarray(g.points, float).reshape(-1, 3) @ m[:3, :3].T + m[:3, 3]; F = np.asarray(g.faces).reshape(-1, 3)
            A[1 if q in SEC and p is not P[0] else 0].append(v[F].mean(1))
        if not A[0] or not A[1]: continue
        V = ze[n][4]; d0 = cKDTree(np.concatenate(A[0])).query(V)[0]; d1 = cKDTree(np.concatenate(A[1])).query(V)[0]; W[n] = np.round(255 * np.clip(.5 + (d0 - d1) / (d0 + d1 + 1e-9) * 1.2, 0, 1)).astype(np.uint8)
pickle.dump((W, M), open(S + '/build/zones.pkl', 'wb')); print(len(W), 'structures à deux zones')
