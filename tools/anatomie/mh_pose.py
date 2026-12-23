# Pose le corps MakeHuman sur le squelette du modèle, puis l'ajuste à l'enveloppe des muscles. -> build/mh_corps.pkl
import sys, pickle, os; sys.path.insert(0, os.path.expanduser('~/dev/anatomie-src/outils'))
from mh import *; import trimesh, scipy.sparse as sp, scipy.sparse.linalg as sl; from scipy.spatial import cKDTree
A = pickle.load(open(S + '/build/corps.pkl', 'rb')); OUT = {}
OR = {1: 'first', 2: 'second', 3: 'third', 4: 'fourth', 5: 'fifth'}
nz = lambda v: v / np.linalg.norm(v)
def bout(P, ref, f=.12):   # extrémité d'un os la plus proche d'un point de référence, et l'autre
    c = P.mean(0); w, U = np.linalg.eigh((P - c).T @ (P - c)); a = U[:, 2]; a = a if a @ (ref - c) > 0 else -a; t = P @ a; lo, hi = t.min(), t.max(); return P[t > hi - f * (hi - lo)].mean(0), P[t < lo + f * (hi - lo)].mean(0)
def fait(s):
    out = A[s]; sk = next(x for x in out if x['en'] == 'HRA:skin'); c0 = np.array([-.007 if s == 'f' else 0, sk['V'][:, 1].min(), -.05 if s == 'f' else 0]); Z = {}
    for x in out: Z.setdefault((x['en'], x['side']), x['V'] - c0)
    V0 = corps(s) / 10; bones, W = os_(V0); J = {k: b['tete'] for k, b in bones.items()}; E = {k: b['queue'] for k, b in bones.items()}
    T = {}   # articulations cibles
    for q, L in ((1, 'L'), (2, 'R')):
        up = np.array([0, 3., 0]); h = Z['Humerus', q]; a, b = bout(h, up); T['epaule' + L], T['coude' + L] = a, b; r = Z['Radius', q]; a, b = bout(r, T['coude' + L]); T['poignet' + L] = b * .6 + bout(Z['Ulna', q], T['coude' + L])[1] * .4
        f = Z['Femur', q]; T['hanche' + L] = f[f[:, 1] > f[:, 1].max() - .05][:].mean(0) * [1, 1, 1]; hd = f[np.argsort(np.abs(f[:, 0]) - f[:, 1] * .6)[:60]].mean(0); T['hanche' + L] = hd; T['genou' + L] = bout(Z['Tibia', q], up, .06)[0]; T['cheville' + L] = Z['Talus', q].mean(0)
        for i in range(1, 6):
            m = Z[f'{OR[i].capitalize()} metacarpal bone', q]; a, b = bout(m, T['poignet' + L]); T[f'f{i}0{L}'] = a; p = Z[f'Proximal phalanx of {OR[i]} finger of hand', q]; a, b2 = bout(p, a); T[f'f{i}1{L}'] = (a + b) / 2; d = Z[f'Distal phalanx of {OR[i]} finger of hand', q]; a, b = bout(d, a)
            if i > 1: mi = Z[f'Middle phalanx of {OR[i]} finger of hand', q]; T[f'f{i}2{L}'], T[f'f{i}3{L}'] = bout(mi, T[f'f{i}1{L}'])
            else: T[f'f12{L}'] = b2; T[f'f13{L}'] = a
            T[f'f{i}4{L}'] = b
            p = Z[f'Proximal phalanx of {OR[i]} finger of foot', q]; a, _ = bout(p, T['cheville' + L]); T[f'o{i}1{L}'] = a; T[f'o{i}4{L}'] = bout(Z[f'Distal phalanx of {OR[i]} finger of foot', q], a)[1]
    ey = {q: np.concatenate([v for (n, sd), v in Z.items() if sd == q and re.search('Sclera|eyeball|Cornea', n)]) for q in (1, 2)}; T['oeilL'], T['oeilR'] = ey[1].mean(0), ey[2].mean(0)
    # --- segments : (origine, bout, 3e point) source et cible ; rotation, échelle le long de l'os
    seg = {}
    def S_(n, a, b, A_, B_, ref=None, REF=None, k=None):
        u, U = nz(b - a), nz(B_ - A_); v = np.cross(u, U); c = u @ U; K = np.array([[0, -v[2], v[1]], [v[2], 0, -v[0]], [-v[1], v[0], 0]]); R = np.eye(3) + K + K @ K / (1 + c)
        if ref is not None:
            p = R @ ref; p -= U * (p @ U); q = REF - U * (REF @ U); p, q = nz(p), nz(q); an = np.arctan2(np.cross(p, q) @ U, p @ q); K = np.array([[0, -U[2], U[1]], [U[2], 0, -U[0]], [-U[1], U[0], 0]]); R = (np.eye(3) + np.sin(an) * K + (1 - np.cos(an)) * K @ K) @ R
        l = np.linalg.norm(B_ - A_) / np.linalg.norm(b - a); G = (np.eye(3) * k + (l - k) * np.outer(U, U)) @ R; seg[n] = (G, A_ - G @ a)
    g = np.linalg.norm(T['epauleL'] - T['hancheL']) / np.linalg.norm(J['upperarm01.L'] - J['upperleg02.L']); print(s, 'échelle', round(g, 3))
    # tronc : affine par épaules et hanches
    hs, hT = (J['upperleg02.L'] + J['upperleg02.R']) / 2, (T['hancheL'] + T['hancheR']) / 2; es, eT = (J['upperarm01.L'] + J['upperarm01.R']) / 2, (T['epauleL'] + T['epauleR']) / 2; S_('tronc', hs, es, hT, eT, J['upperarm01.L'] - J['upperarm01.R'], T['epauleL'] - T['epauleR'], g)
    os_yeux, oT = (J['eye.L'] + J['eye.R']) / 2, (T['oeilL'] + T['oeilR']) / 2; kt = np.linalg.norm(T['oeilL'] - T['oeilR']) / np.linalg.norm(J['eye.L'] - J['eye.R'])
    hV = [v for (n, sd), v in Z.items() if n in ('Parietal bone', 'Frontal bone', 'Mandible', 'Occipital bone')]; hV = np.concatenate(hV); ub = np.unique(BF[BG == 'body']); vh = V0[ub]; th = hV[:, 1].max() - hV[:, 1].min(); sh = vh[:, 1].max() - .012 - (E['jaw'][1] if 'jaw' in E else 0); kh = max(kt * .97, th / max(sh, .1) * 1.0); kt = min(kt, th / sh * 1.06) if s == 'm' else 1.035; print('tête', round(kt, 3)); G = np.eye(3) * kt; seg['tete'] = (G, oT + np.array([0, 0, .0]) - G @ os_yeux)
    for q, L in ((1, 'L'), (2, 'R')):
        S_('bras' + L, J['upperarm01.' + L], J['lowerarm01.' + L], T['epaule' + L], T['coude' + L], k=g); r, R = J['metacarpal1.' + L] * 0 + J['finger2-1.' + L] - J['finger5-1.' + L], T['f21' + L] - T['f51' + L]
        S_('avb1' + L, J['lowerarm01.' + L], J['wrist.' + L], T['coude' + L], T['poignet' + L], k=g); a1 = seg['avb1' + L]; S_('avb2' + L, J['lowerarm01.' + L], J['wrist.' + L], T['coude' + L], T['poignet' + L], r, R, g)
        kh_ = np.linalg.norm(T['f31' + L] - T['poignet' + L]) / np.linalg.norm(J['finger3-1.' + L] - J['wrist.' + L]); S_('main' + L, J['wrist.' + L], J['finger3-1.' + L], T['poignet' + L], T['f31' + L], r, R, kh_)
        for i in range(1, 6):
            for j in range(1, 4): S_(f'f{i}{j}{L}', J[f'finger{i}-{j}.{L}'], E[f'finger{i}-{j}.{L}'], T[f'f{i}{j}{L}'], T[f'f{i}{j+1}{L}'] + (nz(T[f'f{i}4{L}'] - T[f'f{i}3{L}']) * .004 if j == 3 else 0), r, R, kh_ * .95)
        S_('cuisse' + L, J['upperleg02.' + L], J['lowerleg01.' + L], T['hanche' + L], T['genou' + L], k=g); S_('jambe' + L, J['lowerleg01.' + L], J['foot.' + L], T['genou' + L], T['cheville' + L], k=g)
        fo, FO = J['toe2-1.' + L] - J['foot.' + L], T['o21' + L] - T['cheville' + L]; kf = np.linalg.norm(FO) / np.linalg.norm(fo); r2, R2 = J['toe1-1.' + L] - J['toe5-1.' + L], T['o11' + L] - T['o51' + L]; S_('pied' + L, J['foot.' + L], J['toe2-1.' + L], T['cheville' + L], T['o21' + L], r2, R2, kf)
        for i in range(1, 6): last = 'toe%d-%d.%s' % (i, 2 if i == 1 else 3, L); S_(f'o{i}{L}', J[f'toe{i}-1.{L}'], E[last], T[f'o{i}1{L}'], T[f'o{i}4{L}'], r2, R2, kf)
    def key(b):
        L = b[-1] if b[-2:] in ('.L', '.R') else ''; n = b.split('.')[0]
        if n in ('root', 'breast', 'pelvis', 'upperleg01') or n.startswith(('spine', 'clavicle', 'shoulder', 'neck01')): return [('tronc', 1)] if n != 'upperleg01' else [('tronc', .5), ('cuisse' + L, .5)]
        if n == 'neck02': return [('tronc', .6), ('tete', .4)]
        if n == 'neck03': return [('tronc', .25), ('tete', .75)]
        if n.startswith('upperarm'): return [('bras' + L, 1)]
        if n == 'lowerarm01': return [('avb1' + L, .55), ('avb2' + L, .45)]
        if n == 'lowerarm02': return [('avb2' + L, 1)]
        if n == 'wrist' or n.startswith('metacarpal'): return [('main' + L, 1)]
        if n.startswith('finger'): return [(f'f{n[6]}{n[8]}{L}', 1)]
        if n == 'upperleg02': return [('cuisse' + L, 1)]
        if n.startswith('lowerleg'): return [('jambe' + L, 1)]
        if n == 'foot': return [('pied' + L, 1)]
        if n.startswith('toe'): return [(f'o{n[3]}{L}', 1)]
        return [('tete', 1)]
    N = len(V0); X = np.zeros((N, 3)); sw = np.zeros(N); tw = np.zeros(N)
    for b, L in W.items():
        i = np.array([q[0] for q in L], int); w = np.array([q[1] for q in L], float)
        for k, f in key(b): G, t = seg[k]; X[i] += (w * f)[:, None] * (V0[i] @ G.T + t); sw[i] += w * f; tw[i] += w * f * (k == 'tete')
    X /= np.maximum(sw, 1e-9)[:, None]; tw /= np.maximum(sw, 1e-9); print('sans poids', (sw < 1e-6).sum()); return dict(X=X, V0=V0, T=T, tete=tw, seg=seg, peau=(sk['V'] - c0, sk['F']), c0=c0, Z=Z)
if __name__ == '__main__':
    for s in 'mf': OUT[s] = fait(s)
    pickle.dump(OUT, open(S + '/build/mh_pose.pkl', 'wb'))
    from vues_peau import Vue; from PIL import Image
    r = Vue(700, 900, 1); I = []; b = BG == 'body'
    for s in 'mf':
        o = OUT[s]; F = BF[b]; X = o['X']; n = np.array(trimesh.Trimesh(X, F, process=False).vertex_normals); g = r.mesh(X, n, F, np.zeros(len(X))); V, Fo = o['peau']; g2 = r.mesh(V, np.array(trimesh.Trimesh(V, Fo, process=False).vertex_normals), Fo, np.zeros(len(V))); H = V[:, 1].max()
        for d in ((0, 0, 1), (1, 0, 0)): I += [r.rendu(g2, d, (0, H / 2, 0), H * .53, (.35, .45, .6))[0], r.rendu(g, d, (0, H / 2, 0), H * .53)[0]]
    im = Image.new('RGB', (2800, 1800)); [im.paste(q, (k % 4 * 700, k // 4 * 900)) for k, q in enumerate(I)]; im.resize((1867, 1200)).save('/tmp/pose.png')
