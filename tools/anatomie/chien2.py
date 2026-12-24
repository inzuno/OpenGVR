# Reporte sur le chien ce que son modèle n'a pas (organes, vaisseaux, nerfs, ligaments...), à partir du chat : déformation guidée par les os communs. -> build/chien_b.pkl
import sys, os, pickle, numpy as np, trimesh; S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
from chat3 import *; from chien1 import ORF, ORD; from deforme import TPS
C = pickle.load(open(S + '/build/chat_c.pkl', 'rb')); (D, SK) = pickle.load(open(S + '/build/chien_tri.pkl', 'rb'))
ci = {}
for x in C: ci.setdefault((x['id'], x['side']), x['V'])
di = {(x['fr'], x['side']): x['V'] for x in D}
nz = lambda v: v / np.linalg.norm(v)
def repere(P, a, l):   # a : grand axe voulu ; l : direction latérale ; renvoie base, origine, étendues
    a = nz(a); l = nz(l - a * (l @ a)); d = np.cross(a, l); B = np.stack([a, l, d]); q = P @ B.T; lo, hi = np.percentile(q, [1, 99], axis=0); return B, lo, hi
X, Y, W = [], [], []
def paire(Pc, Pd, ac, ad, n, w=2e-5, lat=(1, 0, 0)):
    lat = np.array(lat, float); Bc, l0, h0 = repere(Pc, ac, lat); Bd, l1, h1 = repere(Pd, ad, lat); rng = np.random.default_rng(len(X)); f = [rng.integers(len(Pc))]; d = np.linalg.norm(Pc - Pc[f[0]], axis=1)
    for _ in range(n - 1): k = d.argmax(); f.append(k); d = np.minimum(d, np.linalg.norm(Pc - Pc[k], axis=1))
    p = Pc[f]; u = ((p @ Bc.T) - l0) / np.maximum(h0 - l0, 1e-5); X.append(p); Y.append((u * (h1 - l1) + l1) @ Bd); W.append(np.full(n, w))
PM, PC_ = [], []
def pt(a, b, w=1e-6): X.append(np.atleast_2d(np.array(a, float))); Y.append(np.atleast_2d(np.array(b, float))); W.append(np.full(len(X[-1]), w))
def pca(P, ref): c = P.mean(0); _, U = np.linalg.eigh((P - c).T @ (P - c)); a = U[:, 2]; return a if a @ ref > 0 else -a
AV = np.array([0, 0, 1.]); BAS = np.array([0, -1., 0]); rac = [(str(1224 + k), f'Vertèbre C{k}' + {1: ' (Atlas)', 2: ' (Axis)'}.get(k, '')) for k in range(1, 8)] + [(str(1232 + k), f'Vertèbre T{k}') for k in range(1, 14)] + [(str(1250 + k), f'Vertèbre L{k}') for k in range(1, 8)] + [('306', 'Sacrum')] + [(str(7596 + k), f'Vertèbre caudale {k}') for k in range(1, 20)]
cc_ = [ci[a, 0].mean(0) for a, _ in rac]; cd = [di[b, 0].mean(0) for _, b in rac]
for k, (a, b) in enumerate(rac):
    t = lambda c: c[max(0, k - 1)] - c[min(len(c) - 1, k + 1)]; paire(ci[a, 0], di[b, 0], t(cc_), t(cd), 14 if k < 28 else 5)
for s in (1, 2):
    for k in range(1, 14): paire(np.vstack([ci[str(1281 + k), s], ci[f'1299*{k}', s]]) if (f'1299*{k}', s) in ci else ci[str(1281 + k), s], di[ORF[k] + ' côte', s], BAS, BAS, 16)
    for a, b, n in (('1332', 'Scapula', 14), ('1360', 'Humérus', 16), ('1397', 'Radius', 12), ('1415', 'Ulna', 12), ('1611', 'Fémur', 16), ('1655', 'Tibia', 14), ('1684', 'Fibula', 8), ('1648', 'Patella', 4), ('1705', 'Talus', 5), ('1716', 'Calcanéus', 6)):
        P, Q = ci[a, s], di[b, s]; r = BAS if b not in ('Calcanéus',) else np.array([0, 1., -.3]); paire(P, Q, pca(P, r), pca(Q, r), n)
    for i in range(2, 6):
        for a, b, n in ((f'1454*{i}', f'{ORD[i]} métacarpien', 6), (f'1735*{i}', f'{ORD[i]} métatarsien', 6), (f'1471*{i}', f'Phalange proximale du {ORD[i].lower()} doigt', 4), (f'1479*{i}', f'Phalange moyenne du {ORD[i].lower()} doigt', 3), (f'1486*{i}', f'Phalange distale du {ORD[i].lower()} doigt', 3), (f'1471*{i+5}', f'Phalange proximale du {ORD[i].lower()} orteil', 4), (f'1479*{i+5}', f'Phalange moyenne du {ORD[i].lower()} orteil', 3), (f'1486*{i+5}', f'Phalange distale du {ORD[i].lower()} orteil', 3)):
            P, Q = ci[a, s], di[b, s]; r = np.array([0, -1, .25]) if 'méta' in b else np.array([0, -.6, 1.]); paire(P, Q, pca(P, r), pca(Q, r), n)
    q = di['Os coxal', 0]; q = q[(q[:, 0] > .001) == (s == 1)]; P = ci['1542', s]; paire(P, q, pca(P, np.array([0, .3, 1.])), pca(q, np.array([0, .3, 1.])), 16)
    # tête : dents, orbites, arcades, mandibule
    for a, b in (('2850*1', 'Canine supérieure'), ('2850*2', 'Canine inférieure'), ('2849*2', 'Incisive supérieure 2'), ('2849*5', 'Incisive inférieure 2'), ('2851*2', 'Prémolaire supérieure 3'), ('2853*4', 'Molaire inférieure 1 (carnassière)'), ('2854', 'Prémolaire supérieure 4 (carnassière)')):
        if (a, s) in ci and (b, s) in di: (PM if 'inf' in b else PC_).append((ci[a, s].mean(0), di[b, s].mean(0))); pt(ci[a, s].mean(0), di[b, s].mean(0))
        else: print('sans paire', a, b, s, (a, s) in ci, (b, s) in di)
    L = -1 if s == 2 else 1; eye = trimesh.load(S + f'/chien/src/dm_control/suite/dog_assets/BONEeye_{"LR"[s-1]}.stl', process=False).vertices[:, [1, 2, 0]]; e0 = ci['401', s]; m0, m1 = e0.mean(0), eye.mean(0); r0, r1 = np.ptp(e0[:, 1]) / 2, np.ptp(eye[:, 1]) / 2
    for v in ((0, 0, 0), (1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)): pt(m0 + np.array(v) * r0, m1 + np.array(v) * r1)
def coupe(P, z, dz): return P[np.abs(P[:, 2] - z) < dz]
# boîte crânienne, museau et mandibule : profils à des distances relatives entre l'atlas, l'œil et le bout du nez
ech = lambda L, n=60000: (lambda T: (lambda a, r: (lambda i, u: T[i, 0] + (T[i, 1] - T[i, 0]) * np.minimum(u, 1 - u[:, ::-1])[:, :1] + (T[i, 2] - T[i, 0]) * np.minimum(u, 1 - u[:, ::-1])[:, 1:])(r.choice(len(T), n, p=a / a.sum()), r.random((n, 2))))(np.linalg.norm(np.cross(T[:, 1] - T[:, 0], T[:, 2] - T[:, 0]), axis=1), np.random.default_rng(0)))(np.concatenate([x['V'][x['F']] for x in L]))
crC = ech([x for x in C if x['g'] == 'Ostéologie' and re.search('Os (occ|par|fro|interp|nas|max|inc|zyg|basis)|squameuse|tympan', x['fr']) and x['V'][:, 2].min() > .16]); crD = ech([x for x in D if x['fr'] == 'Crâne']); eC, eD = ci['401', 1].mean(0), np.array(m1) * [-1, 1, 1]
zC = [crC[:, 2].min(), eC[2], crC[:, 2].max()]; zD = [crD[:, 2].min(), eD[2], crD[:, 2].max()]
print('z', np.round(zC, 3), np.round(zD, 3), len(crC), len(crD))
for a, b, fr in ((0, 1, (.04, .2, .38, .56, .74)), (1, 2, (.3, .6, .92))):
    for f in fr:
        P = coupe(crC, zC[a] + f * (zC[b] - zC[a]), .004); Q = coupe(crD, zD[a] + f * (zD[b] - zD[a]), .007); pt([0, P[:, 1].max(), P[P[:, 1].argmax(), 2]], [0, Q[:, 1].max(), Q[Q[:, 1].argmax(), 2]], 4e-6)
        for w_ in (.004,):
            p_, q_ = P[np.abs(P[:, 0]) < .004], Q[np.abs(Q[:, 0]) < .007]
            if len(p_) > 5 and len(q_) > 5 and f < .6: pt([0, np.percentile(p_[:, 1], 2), P[:, 2].mean()], [0, np.percentile(q_[:, 1], 2), Q[:, 2].mean()], 6e-6)
        for g in (1, -1): p, q = P[(P[:, 0] * g).argmax()], Q[(Q[:, 0] * g).argmax()]; pt(p, q, 4e-6)
mC, mD = ech([x for x in C if x['id'] == '1156']), ech([x for x in D if x['fr'] == 'Mandibule']); print('crâne', np.round(zC, 3), np.round(zD, 3))
for f in (.03, .2, .45, .75, .97):
    for g in (1, -1):
        P = mC[mC[:, 0] * g > 0]; Q = mD[mD[:, 0] * g > 0]; aC, aD = pca(mC, AV), pca(mD, AV); tP, tQ = P @ aC, Q @ aD; k0 = np.abs(tP - np.quantile(tP, f)) < .003; k1 = np.abs(tQ - np.quantile(tQ, f)) < .006; pt(P[k0].mean(0), Q[k1].mean(0), 1e-5); PM.append((P[k0].mean(0), Q[k1].mean(0)))
# sternum
st = [('1316', 'Manubrium sternal')] + [(f'1320*{k}', ORF[k] + ' sternèbre') for k in range(2, 8)] + [('1321', 'Processus xiphoïde')]
for a, b in st: paire(ci[a, 0], di[b, 0], AV, AV, 6)
# ventre, flancs, cou, membres : surface de la peau, à hauteur de chaque vertèbre
kC = [x for x in C if x['kind'] == FUR]; Vk = np.concatenate([x['V'] for x in kC]); of = np.cumsum([0] + [len(x['V']) for x in kC]); Fk = np.concatenate([x['F'] + of[i] for i, x in enumerate(kC)]); tC = trimesh.Trimesh(Vk, Fk, process=False); tD = trimesh.Trimesh(*SK, process=False)
def rayon(t, o, d):
    q, _, _ = t.ray.intersects_location([o], [d]); return None if len(q) == 0 else q[np.linalg.norm(q - o, axis=1).argmin()]
for k, (a, b) in enumerate(rac[:28]):
    if k < 1: continue
    if 8 <= k < 13: continue
    o0, o1 = cc_[k] - [0, .018, 0], cd[k] - [0, .045, 0]
    for an in np.radians([-90, -55, -20, 200, 235] if k > 12 else [-90, -40, 220]):
        v = np.array([np.cos(an), np.sin(an), 0]); p, q = rayon(tC, o0, v), rayon(tD, o1, v)
        if p is not None and q is not None and np.linalg.norm(p - o0) < .125 and np.linalg.norm(q - o1) < .27: pt(p, q, 3e-5)
X, Y, W = np.vstack(X), np.vstack(Y), np.concatenate(W); u = np.unique(np.round(X, 5), axis=0, return_index=True)[1]; X, Y, W = X[u], Y[u], W[u]; print('repères', len(X)); f = TPS(X, Y, W); r = np.linalg.norm(f(X) - Y, axis=1) * 1000; print('écart mm', np.percentile(r, [50, 90, 99]).round(1))
def report(V, n=40000): return np.vstack([f(V[i:i + n]) for i in range(0, len(V), n)])
def affine(L):
    a, b = np.array([p for p, _ in L]), np.array([q for _, q in L]); A_ = np.hstack([a, np.ones((len(a), 1))]); M_ = np.linalg.solve(A_.T @ A_ + 1e-9 * np.eye(4), A_.T @ b); return lambda V: np.hstack([V, np.ones((len(V), 1))]) @ M_
def dedans(V, F, marge=.0022, n=14, fil=False):
    # Ramène sous la peau du chien ce qui en dépasse, en douceur
    K = cKDTree(SK[0]); N = np.array(tD.vertex_normals); V = V.copy(); e = np.vstack([F[:, [0, 1]], F[:, [1, 2]], F[:, [2, 0]]]); m = len(V); W_ = sp.coo_matrix((np.ones(len(e) * 2), (np.r_[e[:, 0], e[:, 1]], np.r_[e[:, 1], e[:, 0]])), shape=(m, m)).tocsr(); dg = np.maximum(np.asarray(W_.sum(1)).ravel(), 1)[:, None]
    for _ in range(n):
        d, i = K.query(V, 4); w = 1 / np.maximum(d, 1e-5); w /= w.sum(1)[:, None]; nn = (N[i] * w[..., None]).sum(1); nn /= np.maximum(np.linalg.norm(nn, axis=1), 1e-9)[:, None]; h = (((V[:, None] - SK[0][i]) * N[i]).sum(-1) * w).sum(1) + marge; D_ = -nn * np.clip(np.where(d[:, 0] < .09, h, 0), 0, .03)[:, None]
        if (h > .0003).sum() == 0: break
        for _ in range(10 if fil else 3): D_ = .4 * D_ + .6 * (W_ @ D_) / dg if fil else np.where((h > 0)[:, None], D_, .5 * D_ + .5 * (W_ @ D_) / dg)
        V = V + D_
    return V
if __name__ == '__main__':
    out = []; NO = re.compile("^(Osselets|Vestibule$|Cartilage (scut|de l.auric)|Conque|Nez|Cavité nasale|Cartilage du septum|Lèvre|Frein de la lèvre|Muqueuse de la bouche|Gencive|Corps adipeux|Papille (zyg|par|inc)|Glandes (labiales|molaires|buccales)|Moelle|Queue de|Tronc cérébral|Ligament orbitaire|Raphé palatin|Palais dur|Petit canal|Grand canal)")
    for x in C:
        s = x['sys']; n = x['fr']
        if s in (T_, B_) or NO.search(n): continue
        if s == M_ and not (x['g'] == 'Neurologie'): continue
        y = {k: v for k, v in x.items() if k not in ('gl', 'str', 'N', 'Z2')}; y['V'] = report(x['V'])
        if re.search('^Langue|lingu|glosse|^Fibres|Lyssa|Frein de la langue|circumval|foliées|subling|Caroncule', n): y['V'] = affine(PM)(x['V'])      # suit la mandibule, gueule ouverte
        y['V'] = dedans(y['V'], x['F'], .004, 40, True) if x['id'].startswith('T:') and s in (V_, NV, LY) else dedans(y['V'], x['F']); y['chat'] = 1; y['tr'] = 1; y['idc'] = x['id']; y['id'] = 'D:' + x['id']; out.append(y)
    for x in D: x['W'] = np.zeros(len(x['V']), np.uint8); x['rgb'], x['kind'] = look(x) if x['mats'][0] != 'Coussinet' else (0x3A3032, HIDE)
    # Moelle, tronc cérébral et queue de cheval : dans le canal vertébral du chien
    import chat4 as c4
    c4.VE = {('Q%d' % (k - 27) if k > 27 else 'S1' if k == 27 else b.split()[1]): di[b, 0] for k, (_, b) in enumerate(rac)}; c4.CA.clear(); c4.A = D; can = {}
    def canal(k):
        P = c4.VE[k]; x = next(q for q in D if q['V'] is P); m = trimesh.Trimesh(x['V'], x['F'], process=False); best = []
        for z in np.linspace(P[:, 2].min(), P[:, 2].max(), 31)[2:-2]:
            q, _, _ = m.ray.intersects_location([[.0003, 1.5, z]], [[0, -1., 0]]); y = np.sort(np.reshape(q, (-1, 3))[:, 1]); g = np.diff(y)
            for i in np.flatnonzero((g > .005) & (g < .024)):
                c = np.array([0, (y[i] + y[i + 1]) / 2, z])
                if np.linalg.norm(P - c, axis=1).min() > .0025: best.append((g[i], *c))
        return (np.median(np.array(best)[:, 1:], 0), float(np.median(np.array(best)[:, 0]))) if best else (None, 0)
    ks = [f'C{k}' for k in range(1, 8)] + [f'T{k}' for k in range(1, 14)] + [f'L{k}' for k in range(1, 8)]; P = {k: canal(k) for k in ks + ['S1', 'Q1', 'Q2', 'Q3']}; print('canal', {k: round(v[1] * 1000, 1) for k, v in P.items()})
    pts = [P[k][0] for k in ks if P[k][0] is not None]; cr = di['Crâne', 0]; fo = np.array([0, pts[0][1] + .006, cr[:, 2].min() + .006]); mm = .001
    def T(fr, L, lat, rgb, kind=WHITE):
        V_a = [c4.tube(c4.courbe(np.array(p_), .006), a * mm, b_ * mm, 10) for p_, a, b_ in L]; V, F, _ = merge([(a, b_, np.zeros(1)) for a, b_ in V_a]); out.append(dict(g='Tracé', id='D:T:' + fr, suf='', fr=fr, lat=lat, par=[], side=0, mats=['Tracé'], V=V, F=F, W=np.zeros(len(V), np.uint8), sys=NV, rgb=rgb, kind=kind, tr=1, chat=1, idc='T:' + fr))
    T('Moelle épinière', [([fo] + pts[:6], 5.2, 5.4), (pts[5:9], 5.4, 4.2), (pts[8:-1], 4.2, 3.4)], 'Medulla spinalis', 0xEFE4D2); br = report(np.array([[0, .252, .190], [0, .249, .198], [0, .248, .208]])); T('Tronc cérébral', [([fo, *br], 5.4, 8.5)], 'Truncus encephali', 0xEFE4D2)
    q = [P[k][0] for k in ('L6', 'L7', 'S1', 'Q1', 'Q2') if P[k][0] is not None]; T('Queue de cheval', [([v + [e * mm, 0, 0] for v in q], .8, .5) for e in (-2.4, -.8, .8, 2.4)], 'Cauda equina', 0xE8C84C)
    print(len(out), 'reportées'); pickle.dump((D + out, SK, dict(eyeL=np.array(m1) * [-1, 1, 1])), open(S + '/build/chien_b.pkl', 'wb'))
