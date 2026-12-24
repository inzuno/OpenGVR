# Peau du chien découpée en régions (d'après celles du chat), yeux, gueule, truffe, coussinets, griffes ; strates, longueur du poil, écriture de chien.ana.
import sys, os, pickle, re, collections, numpy as np, trimesh; S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
import chat5 as c5; from chat3 import *; import chien2 as d2; from scipy.sparse.csgraph import connected_components as cc
U = 1.3; K = 2.6     # facteur du fichier ; rapport de taille chien / chat pour le calcul des strates
D, SK, _ = pickle.load(open(S + '/build/chien_b.pkl', 'rb')); C = d2.C
V, F, _ = comp(SK[0], SK[1]); DA = S + '/chien/src/dm_control/suite/dog_assets/'
def voisins(F):
    m = trimesh.Trimesh(np.zeros((F.max() + 1, 3)), F, process=False); a = m.face_adjacency; n = len(F); return sp.coo_matrix((np.ones(2 * len(a)), (np.r_[a[:, 0], a[:, 1]], np.r_[a[:, 1], a[:, 0]])), shape=(n, n)).tocsr()
def lisse(m, A, n=6):
    q = m.astype(float)
    for _ in range(n): q = .4 * q + .6 * (A @ q) / np.maximum(np.asarray(A.sum(1)).ravel(), 1); 
    return q > .5
# 1. yeux : la bosse de l'oeil est retirée de la peau, un globe rond la remplace
yeux = []; ret = np.zeros(len(F), bool); G = V[F].mean(1); FN = trimesh.Trimesh(V, F, process=False).face_normals
for s, q in ((1, 'L'), (2, 'R')):
    e = trimesh.load(DA + f'BONEeye_{q}.stl', process=False).vertices[:, [1, 2, 0]]; e = e if (e[:, 0].mean() > 0) == (s == 1) else e * [-1, 1, 1]; m = cKDTree(e).query(G)[0] < .0016
    n = FN[m].mean(0); n /= np.linalg.norm(n); P = np.unique(F[m & (FN @ n > .3)].ravel()); A_ = np.c_[2 * V[P], np.ones(len(P))]; r = np.linalg.lstsq(A_, (V[P] ** 2).sum(1), rcond=None)[0]; c = r[:3]; R_ = np.sqrt(r[3] + c @ c); yeux.append((s, c, R_, n)); ret |= m
    print('direction ouverture', (lambda q: q / np.linalg.norm(q))((G[m] - c).mean(0)).round(2), (lambda q: q / np.linalg.norm(q))(FN[m].mean(0)).round(2)); print('oeil', s, 'centre', c.round(4), 'rayon', R_.round(4), 'axe', n.round(2), 'ouverture', np.ptp(V[P], axis=0).round(4))
ret = lisse(ret, voisins(F), 3) | (ret & (cKDTree(V[np.unique(F[ret])]).query(G)[0] < .001) & False)
# 2. gueule : ce qui, le long de sa normale, rencontre vite la paroi d'en face
z = np.flatnonzero((G[:, 2] > .30) & (G[:, 1] < .72) & (np.abs(G[:, 0]) < .05)); o = G[z] + FN[z] * 1e-4; m_ = trimesh.Trimesh(V, F, process=False); loc, ri, _ = m_.ray.intersects_location(o, FN[z], multiple_hits=False); h = np.full(len(z), 9.); h[ri] = np.linalg.norm(loc - o[ri], axis=1)
GU = np.zeros(len(F), bool); GU[z[h < .07]] = True; GU &= ~((G[:, 2] > .435) & (G[:, 1] > .655)); GU = lisse(GU, voisins(F), 10)
k, lb = cc(voisins(F)[GU][:, GU], directed=False); g = np.flatnonzero(GU); big = np.bincount(lb).argmax(); GU[:] = False; GU[g[lb == big]] = True
k, lb = cc(voisins(F)[~GU][:, ~GU], directed=False); g = np.flatnonzero(~GU); big = np.bincount(lb).argmax(); GU[g[lb != big]] = True
# 3. peau affinée (subdivision de Loop) puis allégée
F1, GU1, G1 = F[~ret], GU[~ret], G[~ret]; u_, iv = np.unique(F1.ravel(), return_inverse=True); V1, F1 = V[u_], iv.reshape(-1, 3); V2, F2 = trimesh.remesh.subdivide_loop(V1, F1, iterations=1); V2, F2 = np.array(V2), np.array(F2)
m = trimesh.Trimesh(V2, F2, process=True); V2, F2 = np.array(m.vertices), np.array(m.faces); G2 = V2[F2].mean(1); N2 = m.face_normals; VN = np.array(m.vertex_normals)
A = voisins(F2); d, i = cKDTree(np.c_[G1, .004 * trimesh.Trimesh(V1, F1, process=False).face_normals]).query(np.c_[G2, .004 * N2]); GU2 = lisse(GU1[i], A, 3)
# 4. régions du chat, reportées
kC = [x for x in C if x['kind'] == FUR]; P = np.concatenate([d2.report(x['V']) for x in kC]); PN = np.concatenate([x['N'] for x in kC]); L = np.concatenate([np.full(len(x['V']), j) for j, x in enumerate(kC)]); names = [(x['fr'], x['side'], x.get('lat')) for x in kC]
d, i = cKDTree(np.c_[P, .02 * PN]).query(np.c_[G2, .02 * N2], 5); print('écart peau chat reportée / chien mm', np.percentile(d[:, 0], [50, 90, 99]) * 1000)
def vote(H): return np.asarray(H.argmax(1)).ravel()
n = len(kC); H = np.zeros((len(G2), n), np.float32)
for q in range(5): H[np.arange(len(G2)), L[i[:, q]]] += 1
sd = np.array([a[1] for a in names]); H[np.ix_(G2[:, 0] > .004, np.flatnonzero(sd == 2))] = 0; H[np.ix_(G2[:, 0] < -.004, np.flatnonzero(sd == 1))] = 0
for _ in range(14): H = .4 * H + .6 * (A @ H) / 3
lab = vote(H); T = [(a, b, c) for a, b, c in names]
def add(nm, side, lat): T.append((nm, side, lat)); return len(T) - 1
lab[GU2] = add('Muqueuse de la bouche et langue', 0, 'Tunica mucosa oris, lingua')
e = ((G2 - [0, .672, .4605]) / [.0235, .0155, .0225]); tr = lisse((np.linalg.norm(e, axis=1) < 1) & ~GU2, A, 4); lab[tr] = add('Truffe', 0, 'Planum nasale')
for s in (1, 2): 
    for av, nm, lt in ((True, 'Coussinets de la main', 'Tori digitales et metacarpei'), (False, 'Coussinets du pied', 'Tori digitales et metatarsei')):
        q = lisse((G2[:, 1] < .016) & (N2[:, 1] < -.35) & ((G2[:, 0] > 0) == (s == 1)) & ((G2[:, 2] > -.1) == av), A, 3); lab[q] = add(nm, s, lt)
# petits îlots rattachés au voisin
for _ in range(5):
    co = A.tocoo(); same = lab[co.row] == lab[co.col]; n_, q = cc(sp.coo_matrix((np.ones(same.sum()), (co.row[same], co.col[same])), shape=A.shape), directed=False); sz = np.bincount(q, m.area_faces); sm = np.flatnonzero(sz[q] < np.where(G2[:, 2] > .28, 4e-5, 2.5e-4)[...])
    for f in sm:
        nb = lab[A[f].indices]; nb = nb[nb != lab[f]]
        if len(nb): lab[f] = collections.Counter(nb).most_common(1)[0][0]
# régions minuscules : données à la région voisine, sinon la peau aurait un trou
nb_ = np.bincount(lab, minlength=len(T)); gr = nb_[lab] >= 40; _, pr = cKDTree(np.c_[G2[gr], .01 * N2[gr]]).query(np.c_[G2[~gr], .01 * N2[~gr]]); lab[~gr] = lab[gr][pr]
out = []; 
for j, (nm, s, lat) in enumerate(T):
    f = F2[lab == j]
    if len(f) < 12: print('région vide', nm, s, len(f)); continue
    u, inv = np.unique(f.ravel(), return_inverse=True); kd, rgb = (WET, 0xC8686C) if nm.startswith('Muqueuse') else (HIDE, 0x33292A) if nm.startswith(('Truffe', 'Coussinets')) else (FUR, 0xD8A998)
    out.append(dict(g='Peau', id='D:peau ' + nm, suf='', fr=nm, lat=lat, par=[], side=s, mats=['Peau'], sys=T_, V=V2[u], F=inv.reshape(-1, 3), N=VN[u], W=np.zeros(len(u), np.uint8), rgb=rgb, kind=kd))
print('régions', len(out), 'triangles', len(F2))
for s, c, r, ax in yeux:
    b = trimesh.creation.icosphere(4); v = np.array(b.vertices); bo = v @ ax; R_ = r * 1.0; v = v * R_ + c; w = np.where(bo > .72, 255, 0).astype(np.uint8)
    out.append(dict(g='Oeil', id='D:Bulbe oculaire', suf='', fr='Bulbe oculaire', lat='Bulbus oculi', par=[], side=s, mats=['Oeil'], sys=NV, V=v, F=np.array(b.faces), W=w, rgb=0xF0ECE4, kind=EYE))
def peau():      # aperçu
    return out, V2, F2, lab, T
if __name__ == '__main__':
    B = []
    for x in D:
        if x['fr'] == 'Bulbe oculaire': continue
        if x['fr'] == 'Truffe': x = dict(x, fr='Cartilages du nez', id='D:Cartilages du nez', lat='Cartilagines nasi', rgb=0xBCD0DA, kind=WHITE)
        B.append(x)
    tS = trimesh.Trimesh(V2, F2, process=False); KS = cKDTree(V2)
    # griffes : cornet courbe posé au bout de chaque doigt
    di = {(x['fr'], x['side']): x['V'] for x in D}
    for s in (1, 2):
        for i in range(2, 6):
            for w_, lt in (('doigt', 'manus'), ('orteil', 'pedis')):
                P_ = di[f'Phalange distale du {d2.ORD[i].lower()} {w_}', s]; c = P_.mean(0); dr = np.array([0, -.22, 1.]); dr /= np.linalg.norm(dr); q, _, _ = tS.ray.intersects_location([c], [dr])
                if not len(q): print('griffe sans peau', i, w_); continue
                b = q[np.linalg.norm(q - c, axis=1).argmin()] - dr * .003; n = 9; t = np.linspace(0, 1, n); a_ = t * .9; ln = .0145; Q = [b]
                for k in range(1, n): Q.append(Q[-1] + ln / (n - 1) * np.array([0, dr[1] * np.cos(a_[k]) - np.sin(a_[k]) * .8, dr[2] * np.cos(a_[k])]))
                Q = np.array(Q); Q[:, 1] = np.maximum(Q[:, 1], .0012); Vg, Fg = [], []; m_n = 12
                for k in range(n):
                    r_ = .0034 * (1 - t[k] ** 1.6 * .88); Tg = Q[min(k + 1, n - 1)] - Q[max(k - 1, 0)]; Tg /= np.linalg.norm(Tg); u = np.array([1., 0, 0]); w2 = np.cross(Tg, u); an = np.arange(m_n) * 2 * np.pi / m_n; Vg.append(Q[k] + r_ * (.72 * np.cos(an)[:, None] * u + 1.15 * np.sin(an)[:, None] * w2))
                for k in range(n - 1):
                    for j in range(m_n): e0, e1, e2, e3 = k * m_n + j, k * m_n + (j + 1) % m_n, (k + 1) * m_n + (j + 1) % m_n, (k + 1) * m_n + j; Fg += [(e0, e1, e2), (e0, e2, e3)]
                Vg.append(Q[-1:] + Tg * .0006); Fg += [((n - 1) * m_n + j, (n - 1) * m_n + (j + 1) % m_n, n * m_n) for j in range(m_n)]
                fr = f'Griffe du {d2.ORD[i].lower()} ' + ('doigt de la main' if w_ == 'doigt' else 'orteil'); Vg = np.vstack(Vg); B.append(dict(g='Peau', id='D:' + fr, suf='', fr=fr, lat='Unguicula digiti ' + ['', 'I', 'II', 'III', 'IV', 'V'][i] + ' ' + lt, par=[], side=s, mats=['Griffe'], sys=T_, V=Vg, F=np.array(Fg), W=np.zeros(len(Vg), np.uint8), rgb=0x40342E, kind=WET))
    # moustaches : celles du chat, plus courtes, racine sur la peau
    x = next(x for x in C if x['fr'] == 'Vibrisses'); Vv = d2.report(x['V']); k_, lb = cc(sp.coo_matrix((np.ones(3 * len(x['F'])), (x['F'].ravel(), np.roll(x['F'], 1, 1).ravel())), shape=(len(Vv),) * 2), directed=False)
    for j in range(k_):
        q = lb == j; w_ = Vv[q]; r_ = w_[np.abs(w_[:, 0]).argmin()]; h_, i_ = KS.query(r_); Vv[q] = V2[i_] + (w_ - r_) * .42
    B.append(dict(g='Peau', id='D:Vibrisses', suf='', fr='Vibrisses', lat='Vibrissae', par=[], side=0, mats=['Poils'], sys=T_, V=Vv, F=x['F'], W=x['W'], rgb=0x8A8078, kind=HAIR))
    for x in B:
        if x['sys'] == M_ : x.setdefault('g', 'Chien')
        x['V'] = x['V'] / K
    c5.strates(B)
    for x in B: x['V'] = x['V'] * K
    o_ = [x for x in out if x['kind'] == FUR]; tmp = c5.cKDTree
    for x in o_: x['V'] = x['V'] / K + [0, 0, 0]
    c5.pelage(o_)
    for x in o_: x['V'] = x['V'] * K
    # poil ras au bord de la truffe, des lèvres et des coussinets
    bo = np.concatenate([x['V'] for x in out if x['kind'] == WET]); kb = cKDTree(bo); pa = cKDTree(np.concatenate([x['V'] for x in out if x['fr'].startswith('Coussinets')])); st = lambda a, b, v: (lambda t: t * t * (3 - 2 * t))(np.clip((v - a) / (b - a), 0, 1))
    for x in o_:
        w = st(1.10, 1.5, np.linalg.norm((x['V'] - [0, .672, .4605]) / [.0235, .0155, .0225], axis=1)) * st(.0008, .007, kb.query(x['V'])[0]) * st(.0005, .006, pa.query(x['V'])[0]); x['W'] = np.round(x['W'] * w).astype(np.uint8)
    # bord des lèvres : la muqueuse y devient foncée
    fv = cKDTree(np.concatenate([x['V'] for x in o_]))
    for x in out:
        if x['fr'].startswith('Muqueuse'): x['W'] = np.round(255 * (1 - st(.0005, .006, fv.query(x['V'])[0]))).astype(np.uint8)
    # oreille : intérieur presque nu
    for x in o_:
        if x['fr'].endswith('auriculaire'):
            s = 1 if x['side'] == 1 else -1; X = x['V']; q = ((x['N'] @ np.array([s * .35, -.05, .93])) > .35) & (np.abs(X[:, 0]) > .046 + .3 * np.maximum(0, .745 - X[:, 1])) & (X[:, 1] > .720) & (X[:, 2] < .328)
            # pavillon : feuille mince ; la face avant (l'intérieur) est celle qui est devant le milieu de la feuille
            te = cKDTree(X[:, :2]); vo = te.query_ball_point(X[:, :2], .004); mi = np.array([(X[k, 2].min() + X[k, 2].max()) / 2 for k in vo]); ep = np.array([np.ptp(X[k, 2]) for k in vo]); bord = np.array([np.linalg.norm(X[k, :2].mean(0) - X[n, :2]) for n, k in enumerate(vo)])
            hau = X[:, 1] > .742; q = np.where(hau, (X[:, 2] > mi) & (bord < .0009) & (x['N'][:, 2] > -.2), q); x['W'][q] = 4; x['W'][~q & hau] = np.maximum(x['W'][~q & hau], 34); td = cKDTree(np.c_[x['V'], .012 * x['N']]); h_, i_ = td.query(np.c_[x['V'], .012 * x['N']], 10); w = x['W'].astype(float)
            for _ in range(2): w = w[i_].mean(1)
            x['W'] = np.round(w).astype(np.uint8)
    A_ = B + out; pickle.dump(A_, open(S + '/build/chien_c.pkl', 'wb')); c5.U = U; c5.CHIEN = True
    # gueule presque refermée : tout ce qui est sous la ligne des lèvres tourne autour de l'articulation de la mâchoire
    def machoire(V, al=.15):
        x, y, z = V.T.copy(); dy, dz = y - .672, z - .298; th = np.arctan2(dy, dz); av = st(.055, .085, dz); de = .45 * (1 - av) + .07 * av; a = al * st(-.40 + de * .35, -.40 - de, th) * st(.010, .045, dz) * st(.52, .575, y)
        c, s = np.cos(a), np.sin(a); return np.c_[x, .672 + dy * c + dz * s, .298 + dz * c - dy * s]
    for x in A_:
        V0 = x['V']
        if V0[:, 2].max() < .30: continue
        if 'N' in x:
            N = x['N'] / np.maximum(np.linalg.norm(x['N'], axis=1), 1e-9)[:, None]; u = np.cross(N, np.where(np.abs(N[:, :1]) < .7, [[1., 0, 0]], [[0, 1., 0]])); u /= np.linalg.norm(u, axis=1)[:, None]; w = np.cross(N, u); m0 = machoire(V0); M = np.cross(machoire(V0 + u * 5e-4) - m0, machoire(V0 + w * 5e-4) - m0); x['N'] = M / np.maximum(np.linalg.norm(M, axis=1), 1e-12)[:, None]
        x['V'] = machoire(V0)
    for x in A_: x['id'] = x['id'][2:] if x['id'].startswith('D:') else x['id']
    c5.write(A_, S + '/build/chien.ana', 'CHIEN:')
