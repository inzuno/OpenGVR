import json, struct, numpy as np
CT = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
NC = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}

def quat(q):
    x, y, z, w = q
    return np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)], [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)], [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]])

def local(n):
    if 'matrix' in n: return np.array(n['matrix'], float).reshape(4, 4).T
    m = np.eye(4)
    if 'rotation' in n: m[:3, :3] = quat(n['rotation'])
    if 'scale' in n: m[:3, :3] = m[:3, :3] * np.array(n['scale'])
    if 'translation' in n: m[:3, 3] = n['translation']
    return m

def load(path):
    """Rend la liste (nom, chemin des parents, matière, sommets monde, triangles)."""
    with open(path, 'rb') as f:
        h = f.read(20); n = struct.unpack('<I', h[12:16])[0]; j = json.loads(f.read(n)); f.read(8); b = f.read()
    N = j['nodes']; par = {c: i for i, x in enumerate(N) for c in x.get('children', [])}
    W = {}
    def world(i):
        if i not in W: W[i] = (world(par[i]) if i in par else np.eye(4)) @ local(N[i])
        return W[i]
    def acc(i):
        a = j['accessors'][i]; bv = j['bufferViews'][a['bufferView']]; t = CT[a['componentType']]; k = NC[a['type']]
        o = bv.get('byteOffset', 0) + a.get('byteOffset', 0); st = bv.get('byteStride', 0); sz = np.dtype(t).itemsize * k
        if st and st != sz:
            r = np.frombuffer(b, np.uint8, a['count'] * st - (st - sz), o)
            r = np.lib.stride_tricks.as_strided(r, (a['count'], sz), (st, 1)).copy().view(t).reshape(-1, k)
        else: r = np.frombuffer(b, t, a['count'] * k, o).reshape(-1, k)
        if a.get('normalized') and t != np.float32: r = r / np.iinfo(t).max
        return r
    out = []
    for i, x in enumerate(N):
        if 'mesh' not in x: continue
        V = []; F = []; o = 0; mat = None
        for p in j['meshes'][x['mesh']]['primitives']:
            if p.get('mode', 4) != 4: continue
            d = p.get('extensions', {}).get('KHR_draco_mesh_compression')
            if d:
                import DracoPy
                bv = j['bufferViews'][d['bufferView']]; m = DracoPy.decode(b[bv.get('byteOffset', 0):bv.get('byteOffset', 0) + bv['byteLength']])
                v = np.asarray(m.points, float).reshape(-1, 3); f_ = np.asarray(m.faces).reshape(-1, 3)
            else:
                v = acc(p['attributes']['POSITION']).astype(float); f_ = acc(p['indices']).reshape(-1, 3).astype(np.int64) if 'indices' in p else np.arange(len(v)).reshape(-1, 3)
            V.append(v); F.append(f_ + o); o += len(v)
            if 'material' in p: mat = j['materials'][p['material']].get('name')
        if not V: continue
        v = np.concatenate(V); m = world(i); v = v @ m[:3, :3].T + m[:3, 3]; f_ = np.concatenate(F)
        if np.linalg.det(m[:3, :3]) < 0: f_ = f_[:, ::-1]
        # Sommets confondus soudés
        q = np.round(v * 2e5).astype(np.int64); _, ix, inv = np.unique(q, axis=0, return_index=True, return_inverse=True); inv = inv.reshape(-1)
        v = v[ix]; f_ = inv[f_]; f_ = f_[(f_[:, 0] != f_[:, 1]) & (f_[:, 1] != f_[:, 2]) & (f_[:, 0] != f_[:, 2])]
        path_ = []; k = i
        while k in par: k = par[k]; path_.append(N[k].get('name', ''))
        out.append((x.get('extras', {}).get('za_name') or x.get('name'), path_, mat, v, f_.astype(np.int32)))
    return out
