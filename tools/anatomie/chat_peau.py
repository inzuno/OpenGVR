# La peau du modèle est une coque épaisse découpée en régions fermées : on ne garde que la face extérieure.
import sys, os, numpy as np
S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
import trimesh, scipy.sparse as sp
from scipy.sparse.csgraph import connected_components as cc
from rendu import R
def vues(V, F, n=420):
    r = R(1400, 1400); pr = r.c.program(vertex_shader='#version 330\nin vec3 p;uniform mat4 m;void main(){gl_Position=m*vec4(p,1);}', fragment_shader='#version 330\nout vec4 o;void main(){int i=gl_FrontFacing?gl_PrimitiveID+1:0;o=vec4(float(i&255)/255.,float((i>>8)&255)/255.,float(i>>16)/255.,1);}')
    g = r.c.vertex_array(pr, [(r.c.buffer(V.astype('f4').tobytes()), '3f', 'p')], r.c.buffer(F.astype('i4').tobytes())); seen = np.zeros(len(F) + 1); rng = np.random.default_rng(1)
    class P2:
        def __getitem__(s, k): return pr['m'] if k == 'm' else type('u', (), {'value': 0})()
    r.p = P2()
    for i in range(n):
        d = rng.normal(size=3); c = V[rng.integers(len(V))] if i > 60 else V.mean(0); im = r.view([(g, (0, 0, 0))], d, c, .02 if i % 3 == 0 else .05 if i > 60 else .3, True).astype(int); q = im[..., 0] + 256 * im[..., 1] + 65536 * im[..., 2]; seen += np.bincount(q.ravel(), minlength=len(F) + 1)[:len(F) + 1]
    return seen[1:]
def exterieur(sk, ang=58):
    # sk : liste de (V, F) fermés ; renvoie un masque de faces par région
    V = np.concatenate([v for v, _ in sk]); o = np.cumsum([0] + [len(v) for v, _ in sk]); F = np.concatenate([f + o[i] for i, (_, f) in enumerate(sk)]); s = vues(V, F); out = []; k = 0; tot = 0
    for v, f in sk:
        se = s[k:k + len(f)] > 0; k += len(f); m = trimesh.Trimesh(v, f, process=False); ar = m.area_faces; ad = m.face_adjacency[m.face_adjacency_angles < np.radians(ang)]; n = len(f); _, lb = cc(sp.coo_matrix((np.ones(len(ad)), (ad[:, 0], ad[:, 1])), shape=(n, n)), directed=False)
        A = np.bincount(lb, ar); B = np.bincount(lb, ar * se); fr = B / np.maximum(A, 1e-20); keep = fr[lb] > .3
        # coque dont les deux faces communiquent : décision locale, lissée
        big = A.argmax()
        if fr[big] < .75 and A[big] > .6 * A.sum():
            W = sp.coo_matrix((np.ones(2 * len(ad)), (np.r_[ad[:, 0], ad[:, 1]], np.r_[ad[:, 1], ad[:, 0]])), shape=(n, n)).tocsr(); q = np.where(se, 1., -.35)
            for _ in range(14): q = .5 * q + .5 * (W @ q) / np.maximum(np.asarray(W.sum(1)).ravel(), 1)
            keep = np.where(lb == big, q > .08, keep); tot += 1
        out.append(keep)
    print('peau extérieure', int(sum(q.sum() for q in out)), 'sur', len(F), '; régions à décision locale', tot); return out
