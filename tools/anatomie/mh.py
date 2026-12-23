# Corps, coiffures et accessoires MakeHuman (CC0) : maillage de base, cibles, squelette, objets ajustés.
import os, re, json, glob, numpy as np
S = os.path.expanduser('~/dev/anatomie-src'); M = S + '/mh/src/makehuman/data'; P = S + '/mh'
def obj(p):
    V, T, F, FT, G, g = [], [], [], [], [], ''
    for l in open(p, errors='replace'):
        a = l.split()
        if not a: continue
        if a[0] == 'v': V.append([float(q) for q in a[1:4]])
        elif a[0] == 'vt': T.append([float(q) for q in a[1:3]])
        elif a[0] == 'g': g = a[1] if len(a) > 1 else ''
        elif a[0] == 'f':
            q = [t.split('/') for t in a[1:]]; i = [int(t[0]) - 1 for t in q]; j = [int(t[1]) - 1 if len(t) > 1 and t[1] else 0 for t in q]
            for k in range(1, len(i) - 1): F.append((i[0], i[k], i[k + 1])); FT.append((j[0], j[k], j[k + 1])); G.append(g)
    return np.array(V), np.array(T) if T else np.zeros((1, 2)), np.array(F), np.array(FT), np.array(G)
BV, BT, BF, BFT, BG = obj(M + '/3dobjs/base.obj')
def cible(f, V, w=1.):
    if not os.path.exists(f): print('absent', f); return
    for l in open(f, errors='replace'):
        if l[0] == '#' or not l.strip(): continue
        a = l.split(); V[int(a[0])] += w * np.array([float(q) for q in a[1:4]])
def corps(sexe, extra=()):
    g = 'male' if sexe == 'm' else 'female'; V = BV.copy(); D = M + '/targets/macrodetails/'
    cible(f'{D}caucasian-{g}-young.target', V); cible(f'{D}universal-{g}-young-averagemuscle-averageweight.target', V)
    cible(f'{D}proportions/{g}-young-averagemuscle-averageweight-idealproportions.target', V, .5)
    for f, w in extra: cible(f'{M}/targets/{f}.target', V, w)
    return V
def os_(V):
    j = json.load(open(M + '/rigs/default.mhskel')); J = {k: V[v].mean(0) for k, v in j['joints'].items()}; w = json.load(open(M + '/rigs/' + os.path.basename(j.get('weights_file', 'default_weights.mhw'))))['weights']
    return {k: dict(tete=J[b['head']], queue=J[b['tail']], parent=b['parent']) for k, b in j['bones'].items()}, w
def mhclo(p, V):
    # Objet attaché au corps : chaque sommet suit un triangle du corps, avec un décalage mis à l'échelle
    L = open(p, errors='replace').read().splitlines(); sc = {}; R = []; on = False; o = None; mat = None; dels = []
    for l in L:
        a = l.split()
        if not a or a[0][0] == '#': continue
        if a[0] in ('x_scale', 'y_scale', 'z_scale'): sc['xyz'.index(a[0][0])] = (int(a[1]), int(a[2]), float(a[3]))
        elif a[0] == 'obj_file': o = a[1]
        elif a[0] == 'material': mat = a[1]
        elif a[0] in ('verts',): on = True
        elif on and re.match(r'^-?\d', a[0]):
            if len(a) >= 9: R.append(([int(q) for q in a[:3]], [float(q) for q in a[3:6]], [float(q) for q in a[6:9]]))
            elif len(a) == 1: R.append(([int(a[0])] * 3, [1, 0, 0], [0, 0, 0]))
            else: on = False
        elif on: on = False
    s = np.array([abs(V[sc[k][0], k] - V[sc[k][1], k]) / sc[k][2] if k in sc else 1. for k in range(3)])
    i = np.array([r[0] for r in R]); w = np.array([r[1] for r in R]); d = np.array([r[2] for r in R]); X = (V[i] * w[..., None]).sum(1) + d * s
    v, t, F, FT, _ = obj(os.path.join(os.path.dirname(p), o)); return X, t, F, FT, os.path.join(os.path.dirname(p), mat) if mat else None
def texture(mh):
    for l in open(mh, errors='replace'):
        a = l.split()
        if len(a) > 1 and a[0] == 'diffuseTexture': return os.path.normpath(os.path.join(os.path.dirname(mh), ' '.join(a[1:])))
