# Tracés schématiques absents du modèle d'origine : vaisseaux, nerfs, moelle, nœuds lymphatiques, glandes hormonales.
# Chaque trajet suit des repères pris sur les os et organes du modèle, puis est écarté des os et gardé sous la peau.
import sys, pickle, os, re, numpy as np
S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
from chat3 import *
import trimesh
A = pickle.load(open(S + '/build/chat_a.pkl', 'rb')); I = {}
for x in A: I.setdefault((x['id'], x['side']), x)
mm = .001
def V(i, s=0): return I[i, s]['V']
def axis(P, prox):
    c = P.mean(0); w, U = np.linalg.eigh((P - c).T @ (P - c)); a = U[:, 2]; return a if np.dot(prox - c, a) < 0 else -a
def slices(P, prox):
    a = axis(P, prox); t = P @ a; lo, hi = np.percentile(t, [1, 99])
    def at(u):
        q = lo + (hi - lo) * np.clip(u, 0, 1); m = np.abs(t - q) < (hi - lo) * .06; return P[m].mean(0) + a * (q - (P[m] @ a).mean())
    return at
TOP = np.array([0, .5, 0.])
B = {}
for s in (1, 2):
    for n, i in dict(H='1360', R='1397', U='1415', F='1611', T='1655', P='1684', S='1332').items(): B[n, s] = slices(V(i, s), TOP)
    for k in (1, 2, 3, 4, 5): B[f'MC{k}', s] = slices(V(f'1454*{k}', s), TOP)
    for k in (2, 3, 4, 5): B[f'MT{k}', s] = slices(V(f'1735*{k}', s), TOP)
    for k in (2, 3, 4, 5):
        B[f'D{k}', s] = slices(np.vstack([V(f'1471*{k}', s), V(f'1479*{k}', s)]), np.array([0, .05, -.5])); B[f'O{k}', s] = slices(np.vstack([V(f'1471*{k+5}', s), V(f'1479*{k+5}', s)]), np.array([0, .05, -.5]))
VE = {}
for i, r in (('C', range(1225, 1232)), ('T', range(1233, 1246)), ('L', range(1251, 1258)), ('Q', range(7597, 7616))):
    for k, q in enumerate(r): VE[f'{i}{k+1}'] = V(str(q))
VE['S1'] = V('306')
def bas(k):       # face ventrale du corps vertébral
    P = VE[k]; m = np.abs(P[:, 0] - np.median(P[:, 0])) < .0025; z = np.median(P[:, 2]); return np.array([0, P[m][:, 1].min(), z])
CA = {}
def canal(k):     # centre du canal vertébral : vide entre le corps et l'arc, trouvé par des rayons verticaux
    if k in CA: return CA[k]
    x = next(q for q in A if q['V'] is VE[k]); m = trimesh.Trimesh(x['V'], x['F'], process=False); P = VE[k]; x0 = np.median(P[:, 0]); best = []
    for z in np.linspace(P[:, 2].min(), P[:, 2].max(), 25)[2:-2]:
        for dx in (0, .0004, -.0004):
            q, _, _ = m.ray.intersects_location([[x0 + dx, .4, z]], [[0, -1., 0]]); y = np.sort(np.reshape(q, (-1, 3))[:, 1]); g = np.diff(y)
            for i in np.flatnonzero((g > .0022) & (g < .0085)):
                c = np.array([x0, (y[i] + y[i + 1]) / 2, z])
                if np.linalg.norm(P - c, axis=1).min() > .0012: best.append((g[i], *c))
    if not best: CA[k] = (np.array([0, P[:, 1].mean() + .001, P[:, 2].mean()]), 0); return CA[k]
    b_ = np.array(best); CA[k] = (np.median(b_[:, 1:], axis=0), float(np.median(b_[:, 0]))); return CA[k]
def p(x, y, z): return np.array([x, y, z]) * mm
def off(q, s, med=0, cran=0, up=0): return q + np.array([(-1 if s == 1 else 1) * med, up, cran]) * mm
BO = np.concatenate([x['V'] for x in A if x['sys'] == B_]); BN = np.concatenate([trimesh.Trimesh(x['V'], x['F'], process=False).vertex_normals for x in A if x['sys'] == B_]); KB = cKDTree(BO)
SK = [x for x in A if x['kind'] == FUR]; SO = np.concatenate([x['V'] for x in SK]); SN = np.concatenate([x['N'] for x in SK]); KS = cKDTree(SO)
def courbe(P, step=.0022):
    P = np.array(P, float); Q = np.vstack([2 * P[0] - P[1], P, 2 * P[-1] - P[-2]]); out = []
    for i in range(1, len(Q) - 2):
        n = max(2, int(np.linalg.norm(Q[i + 1] - Q[i]) / step)); t = np.linspace(0, 1, n, endpoint=False)[:, None]; a, b, c, d = Q[i - 1:i + 3]
        out.append(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t ** 2 + (3 * b - a - 3 * c + d) * t ** 3))
    return np.vstack(out + [P[-1:]])
def ecarte(C, r, os_=True, peau=.0016):
    for it in range(16):
        if os_:
            d, i = KB.query(C, 3); h = ((C[:, None] - BO[i]) * BN[i]).sum(-1).mean(1); n = BN[i].mean(1); n /= np.maximum(np.linalg.norm(n, axis=1), 1e-9)[:, None]; k = (d[:, 0] < .006) & (h < r + .0003); C = C + n * (np.where(k, np.clip(r + .0003 - h, 0, .0025), 0) * .7)[:, None]
        d, i = KS.query(C, 3); h = ((C[:, None] - SO[i]) * SN[i]).sum(-1).mean(1); n = SN[i].mean(1); n /= np.maximum(np.linalg.norm(n, axis=1), 1e-9)[:, None]; e = h + r + peau; C = C - n * np.where((d[:, 0] < .02) & (e > 0), np.clip(e, 0, .006), 0)[:, None]
        for _ in range(3 if it < 13 else 1):
            if len(C) > 4: C[1:-1] = .5 * C[1:-1] + .25 * (C[:-2] + C[2:])
    return C
def tube(C, r0, r1, k=8, chap=True):
    n = len(C); r = np.linspace(r0, r1, n); T = np.gradient(C, axis=0); T /= np.maximum(np.linalg.norm(T, axis=1), 1e-12)[:, None]; u = np.cross(T[0], [0.3, .5, .8]); u /= np.linalg.norm(u); Vs = []
    for i in range(n):
        u = u - T[i] * (u @ T[i]); u /= np.linalg.norm(u); w = np.cross(T[i], u); a = np.arange(k) * 2 * np.pi / k; Vs.append(C[i] + r[i] * (np.cos(a)[:, None] * u + np.sin(a)[:, None] * w))
    Vs.append(C[:1] - T[:1] * r0 * .5); Vs.append(C[-1:] + T[-1:] * r1 * .5); Vs = np.vstack(Vs); F = []
    for i in range(n - 1):
        for j in range(k): a, b, c, d = i * k + j, i * k + (j + 1) % k, (i + 1) * k + (j + 1) % k, (i + 1) * k + j; F += [(a, b, c), (a, c, d)]
    for j in range(k): F += [(n * k, (j + 1) % k, j), (n * k + 1, (n - 1) * k + j, (n - 1) * k + (j + 1) % k)]
    return Vs, np.array(F)
OUT = []
ART, VEI, NER, LYM = 0xC02A24, 0x3C5AA8, 0xE8C84C, 0x7DB85A
def add(fr, sys, rgb, kind, parts, side=0, lat=None, key=None):
    Vv, Ff, _ = merge([(a, b, np.zeros(1)) for a, b in parts]); OUT.append(dict(g='Tracé', id='T:' + (key or fr), suf='', fr=fr, lat=lat, par=[], side=side, mats=['Tracé'], V=Vv, F=Ff, W=np.zeros(len(Vv), np.uint8), sys=sys, rgb=rgb, kind=kind, tr=1))
def T(fr, sys, rgb, L, side=0, lat=None, os_=True):   # L : liste de (points, rayon début, rayon fin en mm)
    pr = []
    for q in L:
        P, a, b = q[:3]; o = q[3] if len(q) > 3 else os_; C = courbe(P); C = ecarte(C, max(a, b) * mm, o); pr.append(tube(C, a * mm, b * mm, 10 if a > 1.5 else 7))
    add(fr, sys, rgb, PIPE if sys == V_ else WHITE, pr, side, lat); return pr
def boule(c, r, d=None):   # ellipsoïde ; c centre, r rayons (m)
    m = trimesh.creation.icosphere(3 if max(r) > .003 else 2); return np.array(m.vertices) * r + c, np.array(m.faces)
# --- repères du tronc
hv = V('4188').mean(0); ra = V('4159'); la = V('4185'); pv = V('4174').mean(0); kid = {s: V('3575', s).mean(0) for s in (1, 2)}
ao = lambda k, x=0, dy=4.: bas(k) + p(x, -dy, 0)
print('oreillette D', ra.min(0), ra.max(0), 'G', la.min(0), la.max(0)); print('canal', {k: round(canal(k)[1] * 1000, 1) for k in VE})
TR = V('3473'); tz = lambda z: TR[np.abs(TR[:, 2] - z) < .004].mean(0) if (np.abs(TR[:, 2] - z) < .004).any() else p(0, 215, z * 1000)
sd = lambda s: 1 if s == 1 else -1
arc = ao('T4', 2.5, 5.5); root = p(1, 192, 82)
def main():
    T('Aorte ascendante et arc aortique', V_, ART, [([root, p(1, 200, 89), p(2, 208, 92), arc * [1, 1, 0] + p(0, 0, 90), ao('T5', 3, 4)], 3.3, 2.9)], lat='Aorta ascendens et arcus aortae')
    T('Aorte thoracique', V_, ART, [([ao('T5', 3)] + [ao(f'T{k}', 2.6, 3.4) for k in range(6, 14)], 2.9, 2.5)], lat='Aorta thoracica')
    T('Aorte abdominale', V_, ART, [([ao('T13', 2.6, 3.4)] + [ao(f'L{k}', 1.6, 3.) for k in range(1, 8)], 2.5, 1.9)], lat='Aorta abdominalis')
    T('Tronc pulmonaire et artères pulmonaires', V_, VEI, [([pv, p(0, 194, 87), p(1, 205, 84)], 2.8, 2.6), ([p(1, 205, 84), p(8, 210, 76), p(15, 214, 62), p(18, 218, 48)], 2.1, .9), ([p(1, 205, 84), p(-7, 210, 76), p(-14, 214, 62), p(-17, 219, 46)], 2.1, .9), ([p(9, 210, 76), p(14, 206, 92), p(15, 203, 108)], 1.4, .7), ([p(-8, 210, 76), p(-13, 206, 92), p(-14, 204, 108)], 1.4, .7)], lat='Truncus pulmonalis', os_=False)
    T('Veines pulmonaires', V_, ART, [([la.mean(0) + p(1, 6, -5), p(11, 207, 66), p(17, 211, 50)], 1.8, .8), ([la.mean(0) + p(-1, 6, -5), p(-9, 207, 66), p(-16, 212, 50)], 1.8, .8), ([la.mean(0) + p(4, 4, 3), p(13, 199, 98), p(15, 197, 110)], 1.4, .7), ([la.mean(0) + p(-4, 6, 2), p(-11, 201, 98), p(-14, 199, 109)], 1.4, .7)], lat='Venae pulmonales', os_=False)
    cv = [ra.mean(0) + p(0, 4, -8), p(-5, 212, 60), p(-5, 214, 40), p(-5, 221, 22), p(-4.5, 232, 4)] + [ao(f'L{k}', -3.2, 3.6) for k in range(2, 8)]
    T('Veine cave caudale', V_, VEI, [(cv, 3.0, 2.1)], lat='Vena cava caudalis')
    T('Veine cave crâniale', V_, VEI, [([ra.mean(0) + p(0, 6, 5), p(-5, 206, 106), p(-3, 203, 122), p(-1, 201, 136)], 2.9, 2.5)], lat='Vena cava cranialis')
    T('Veine azygos droite', V_, VEI, [([p(-5, 208, 100), p(-6, 222, 92)] + [ao(f'T{k}', -2.6, 2.4) for k in range(6, 14)], 1.0, .7)], lat='Vena azygos dextra')
    T('Tronc cœliaque', V_, ART, [([ao('L1', 1.6, 4), p(3, 236, 13), p(2, 228, 14)], 1.3, 1.1), ([p(2, 228, 14), p(8, 224, 14), p(15, 219, 8)], .9, .6), ([p(2, 228, 14), p(-4, 223, 20), p(-6, 214, 28)], .9, .6), ([p(2, 228, 14), p(-1, 224, 24)], .8, .5)], lat='Truncus coeliacus')
    T('Artère mésentérique crâniale', V_, ART, [([ao('L1', 1.6, 4) + p(0, 0, -5), p(1, 230, 0), p(1, 216, -22), p(1, 205, -45), p(0, 196, -62)], 1.4, .8)] + [([p(1, 213 - 4 * i, -27 - 9 * i), p(j * 9, 205 - 4 * i, -30 - 11 * i), p(j * 15, 194 - 2 * i, -33 - 11 * i)], .7, .4) for i in range(4) for j in (-1, 1)], lat='Arteria mesenterica cranialis')
    T('Artère mésentérique caudale', V_, ART, [([ao('L5', 1.6, 4), p(2, 233, -62), p(1, 226, -85), p(1, 227, -110)], .9, .5)], lat='Arteria mesenterica caudalis')
    T('Veine porte', V_, VEI, [([p(-1, 205, -45), p(-2, 215, -20), p(-4, 220, 2), p(-5, 219, 20), p(-7, 214, 32)], 1.6, 1.9)] + [([p(-2, 212 - 4 * i, -27 - 8 * i), p(j * 8, 202 - 4 * i, -33 - 10 * i), p(j * 13, 192 - 2 * i, -37 - 11 * i)], .8, .5) for i in range(3) for j in (-1, 1)] + [([p(-4, 219, 4), p(6, 217, 4), p(16, 210, 2)], 1., .6)], lat='Vena portae')
    T('Artères et veines rénales', V_, ART, [([[0, 0, 0] + np.array([sd(s) * .001, ao('L2')[1], kid[s][2]]), (kid[s] + np.array([sd(s) * .003, ao('L2')[1] + .001, kid[s][2]])) / 2, kid[s]], 1.1, .8) for s in (1, 2)], lat='Arteriae et venae renales')
    T('Artère sacrale médiane et artère caudale médiane', V_, ART, [([ao('L7', 1.2, 3), bas('S1') + p(0, -2, 0)] + [np.array([np.median(VE[f'Q{k}'][:, 0]), VE[f'Q{k}'][:, 1].min() - .0012, np.median(VE[f'Q{k}'][:, 2]) + .002]) for k in range(1, 18)], 1.0, .4)], lat='Arteria sacralis mediana, arteria caudalis mediana')
    # --- moelle et cerveau
    cn = [canal(f'C{k}')[0] for k in range(1, 8)] + [canal(f'T{k}')[0] for k in range(1, 14)] + [canal(f'L{k}')[0] for k in range(1, 8)]
    T('Moelle épinière', NV, 0xEFE4D2, [(cn[:6], 2.8, 2.9), (cn[5:9], 2.9, 2.3), (cn[8:22], 2.3, 2.3), (cn[21:], 2.4, 1.5)], lat='Medulla spinalis', os_=False)
    sa = VE['S1']; s1 = np.array([0, np.percentile(sa[:, 1], 62), sa[:, 2].max() - .008]); T('Queue de cheval', NV, NER, [([cn[-1] + p(q, 0, 0), s1 + p(q, 0, 0), s1 + p(q, -3, -14), np.r_[0, 0, 0] + canal('Q1')[0] + p(q, 0, 0), canal('Q3')[0] + p(q, 0, 0)], .45, .3) for q in (-1.4, -.5, .5, 1.4)], lat='Cauda equina', os_=False)
    T('Tronc cérébral', NV, 0xEFE4D2, [([cn[0], p(0, 252, 190), p(0, 249, 198), p(0, 248, 208)], 2.9, 4.2)], lat='Truncus encephali', os_=False)
    for s in (1, 2):
        g = sd(s); X = lambda x, y, z: p(g * x, y, z); G = lambda n, u, med=0, cran=0, up=0: off(B[n, s](u), s, med, cran, up)
        cc_ = [X(2.5, 203, 122), X(3.5, 203, 140), X(6.5, 210, 158), X(8, 220, 172), X(9.5, 232, 185), X(10, 238, 192)]
        if s == 1: T('Tronc brachiocéphalique', V_, ART, [([p(2, 208, 92), p(1, 206, 108), p(0, 203, 124)], 2.0, 1.7)], lat='Truncus brachiocephalicus')
        T('Artère carotide commune', V_, ART, [(cc_, 1.3, 1.1)], s, 'Arteria carotis communis')
        T('Artère carotide externe et artère maxillaire', V_, ART, [([X(10, 238, 192), X(16, 238, 196), X(21, 239, 205), X(17, 234, 216), X(17, 230, 228)], 1., .6), ([X(16, 236, 197), X(24, 222, 206), X(30, 218, 216), X(26, 216, 228), X(16, 212, 240)], .7, .4)], s, 'Arteria carotis externa, arteria maxillaris')
        T('Veine jugulaire externe', V_, VEI, [([X(27, 235, 194), X(24, 226, 184), X(19, 211, 168), X(13, 201, 152), X(5, 201, 138), X(0, 201, 134)], 1.5, 1.9), ([X(27, 235, 194), X(28, 222, 205), X(26, 215, 220), X(17, 213, 238)], 1., .5), ([X(27, 235, 194), X(29, 247, 197), X(25, 262, 200)], .9, .5)], s, 'Vena jugularis externa')
        r1 = V('1282', s); lat1 = r1[(g * r1[:, 0]).argmax()]
        axi = X(20, 197, 128) * [1, 1, 0] + np.array([0, 0, max(.122, B['H', s](0)[2] - .004)]) if s == 1 else X(20, 197, 134)
        up_ = [X(2.5, 203, 122), X(7, 200, 141), X(14, 197, 139), axi, G('H', .12, 9, -2)]
        br = [G('H', .12, 9, -2), G('H', .35, 7, -3), G('H', .6, 5.5, -1), G('H', .84, 5, 1), G('R', .02, 3, 5)]
        T('Artère subclavière et artère axillaire', V_, ART, [(up_, 1.5, 1.2)], s, 'Arteria subclavia, arteria axillaris')
        T('Artère brachiale', V_, ART, [(br, 1.2, 1.)], s, 'Arteria brachialis')
        dg = lambda D, M, side_: [([G(M + '3', .3, 0, -3 if side_ < 0 else 3), G(f'{M}{k}', .75, 0, -3 if side_ < 0 else 3), G(f'{D}{k}', .1, 0, 0, 3 * side_), G(f'{D}{k}', .9, 0, 0, 3 * side_)], .4, .25) for k in (2, 3, 4, 5)]
        T('Artère médiane et artères de la main', V_, ART, [([G('R', .02, 3, 5), G('R', .2, 4, -2), G('R', .55, 3, -4), G('R', .97, 1, -5), G('MC3', .3, 0, -3)], .9, .6)] + dg('D', 'MC', -1), s, 'Arteria mediana')
        T('Veine axillaire et veine brachiale', V_, VEI, [([X(0, 201, 134)] + [q + np.array([0, -.002, -.0026]) for q in up_[1:]] + [q + np.array([0, 0, -.0026]) for q in br[1:]], 1.7, .9)], s, 'Vena axillaris, vena brachialis')
        T('Veine céphalique', V_, VEI, [([G('MC3', .6, 0, 4), G('R', .97, 3, 6), G('R', .65, 2, 9), G('R', .25, 0, 13), G('H', .85, -3, 14), G('H', .45, -4, 16), G('H', .1, 0, 15), X(15, 202, 153)], .8, 1.2)] + [([G('MC3', .5, 0, 4), G(f'MC{k}', .8, 0, 4), G(f'D{k}', .5, 0, 0, 4)], .5, .3) for k in (2, 3, 4, 5)], s, 'Vena cephalica')
        # Membre pelvien
        l7 = ao('L7', 1.6, 3); aine = X(14, 209, -108)
        ie = [l7, l7 * [0, 1, 1] + X(5, -5, -4), X(10, 221, -101), aine]
        fe = [aine, G('F', .3, 10, 2), G('F', .6, 8, -1), G('F', .82, 6, -6), G('F', .97, 0, -9)]
        T('Artères iliaques', V_, ART, [(ie, 1.5, 1.4), ([l7 + p(0, 0, -5), l7 * [0, 1, 1] + X(4, -3, -14), X(8, 226, -122), X(10, 220, -138)], 1., .6)], s, 'Arteria iliaca externa, arteria iliaca interna')
        T('Artère fémorale', V_, ART, [(fe, 1.4, 1.1)], s, 'Arteria femoralis')
        T('Artère poplitée et artère tibiale crâniale', V_, ART, [([G('F', .97, 0, -9), G('T', .1, 0, -8), G('T', .25, -5, -1), G('T', .5, -4, 4), G('T', .97, -1, 6), G('MT3', .2, 0, 4), G('MT3', .6, 0, 4)], 1., .5)] + [([G('MT3', .55, 0, 4), G(f'MT{k}', .85, 0, 4), G(f'O{k}', .8, 0, 0, 3)], .4, .25) for k in (2, 3, 4, 5)], s, 'Arteria poplitea, arteria tibialis cranialis')
        T('Artère saphène', V_, ART, [([G('F', .75, 7, -4), G('T', .05, 8, -5), G('T', .5, 7, -4), G('T', .95, 4, -7), G('MT3', .3, 0, -4)], .8, .4)] + [([G('MT3', .3, 0, -4), G(f'MT{k}', .85, 0, -4), G(f'O{k}', .8, 0, 0, -3)], .35, .25) for k in (2, 3, 4, 5)], s, 'Arteria saphena')
        cvl = np.array([-.003, ao('L7')[1], ao('L7')[2]])
        T('Veines iliaques et veine fémorale', V_, VEI, [([cvl] + [q + np.array([0, -.001, -.003]) for q in ie[1:]] + [q + np.array([0, 0, -.003]) for q in fe[1:]], 1.8, 1.1)], s, 'Vena iliaca externa, vena femoralis')
        T('Veine saphène médiale', V_, VEI, [([G('F', .5, 11, -3), G('F', .8, 11, -5), G('T', .05, 11, -5), G('T', .5, 9, -2), G('T', .95, 5, 4), G('MT3', .4, 3, 5)], .9, .6)], s, 'Vena saphena medialis')
        T('Veine saphène latérale', V_, VEI, [([G('F', .92, 0, -13), G('T', .3, 0, -14), G('T', .65, -5, -9), G('T', .95, -4, 1), G('MT4', .4, -2, 5)], .8, .5)], s, 'Vena saphena lateralis')
        # --- nerfs
        T('Nerf optique', NV, NER, [([V('401', s)[V('401', s)[:, 2].argmin()] + p(0, 0, 1), X(6, 244, 218), X(1, 246, 214)], 1.1, 1.1, False)], s, 'Nervus opticus')
        T('Nerf facial', NV, NER, [([X(26, 243, 200), X(33, 240, 207), X(36, 236, 214)], .8, .7)] + [([X(35, 237, 213), X(*a), X(*b)], .5, .3) for a, b in (((33, 250, 224), (26, 256, 236)), ((33, 229, 226), (18, 216, 244)), ((30, 219, 222), (15, 206, 238)), ((30, 254, 212), (27, 268, 206)))], s, 'Nervus facialis')
        T('Nerf trijumeau', NV, NER, [([X(7, 247, 204), X(11, 242, 209), X(14, 236, 218), X(17, 231, 230), X(16, 222, 238)], .9, .7)] + [([X(16, 222, 238), X(15, 214 + d, 243), X(11, 208 + d, 250)], .4, .25) for d in (-3, 0, 3)] + [([X(10, 243, 207), X(15, 240, 219), X(12, 254, 238), X(9, 262, 238)], .5, .3), ([X(11, 241, 207), X(19, 226, 208), X(15, 213, 222), X(8, 205, 236)], .7, .4)], s, 'Nervus trigeminus')
        T('Nerf vague', NV, NER, [([q + X(1.6, 0, 0) - (0, 0, 0) + p(0, 0, -2) for q in cc_[::-1][:-1]] + [X(4, 208, 112), X(5, 213, 92), X(4, 221, 70), X(3, 222, 48), X(3, 226, 30), X(5, 220, 20)], .6, .4)], s, 'Nervus vagus')
        T('Nerf phrénique', NV, NER, [([canal('C5')[0] + X(5, -3, 0), X(7, 212, 146), X(6, 202, 122), X(14, 200, 96), X(15, 198, 72), X(12, 205, 48)], .45, .35)], s, 'Nervus phrenicus')
        ax = G('H', .1, 9, -3)
        T('Plexus brachial', NV, NER, [([canal(c)[0] + X(5, -2, 0), canal(c)[0] * [0, 1, 1] + X(11, -12, -2), ax + p(0, 4, 5)], .7, .6) for c in ('C6', 'C7')] + [([canal(c)[0] + X(5, -2, 0), X(13, 203, 137), ax + p(0, 3, 2)], .7, .6) for c in ('T1',)], s, 'Plexus brachialis')
        T('Nerf radial', NV, NER, [([ax + p(0, 4, 3), G('H', .3, 3, -8), G('H', .5, -3, -7), G('H', .72, -7, 0), G('H', .92, -6, 6), G('R', .3, -4, 6), G('R', .95, 0, 6), G('MC3', .5, 0, 4)], .8, .45)] + [([G('MC3', .4, 0, 4), G(f'MC{k}', .8, 0, 3.5), G(f'D{k}', .7, 0, 0, 3)], .3, .2) for k in (2, 3, 4)], s, 'Nervus radialis')
        T('Nerf médian', NV, NER, [([ax + p(0, 3, 2)] + [q + np.array([0, 0, .002]) for q in br[1:]] + [G('R', .25, 3, -4), G('R', .6, 3, -6), G('R', .97, 1, -7), G('MC3', .4, 0, -4)], .65, .4)], s, 'Nervus medianus')
        T('Nerf ulnaire', NV, NER, [([ax + p(0, 2, -1), G('H', .5, 6, -7), G('H', .92, 5, -7), G('U', .35, 2, -5), G('U', .7, -1, -5), G('MC5', .1, -1, -4), G('MC5', .7, 0, -4)], .65, .35)], s, 'Nervus ulnaris')
        fh = B['F', s](0); sc = [canal('L7')[0] * [0, 1, 1] + X(6, -4, -4), X(10, 240, -118), fh + np.array([-g * .002, .006, -.014]), G('F', .3, -1, -13), G('F', .65, -2, -13), G('F', .88, -2, -13)]
        T('Nerf ischiatique', NV, NER, [(sc, 1.2, 1.0)], s, 'Nervus ischiadicus')
        T('Nerf tibial', NV, NER, [([sc[-1], G('T', .08, 1, -12), G('T', .5, 3, -9), G('T', .93, 3, -9), G('MT3', .25, 1, -5), G('MT3', .8, 0, -4)], .8, .45)], s, 'Nervus tibialis')
        T('Nerf fibulaire commun', NV, NER, [([sc[-1], G('P', .03, -4, -4), G('P', .2, -4, 1), G('T', .6, -5, 3), G('T', .95, -2, 7), G('MT3', .6, 0, 5)], .7, .35)], s, 'Nervus fibularis communis')
        T('Nerf fémoral', NV, NER, [([canal('L5')[0] + X(6, -3, -3), canal('L6')[0] * [0, 1, 1] + X(9, -12, -8), X(13, 219, -99), G('F', .2, 5, 9), G('F', .45, 3, 9)], .9, .5)], s, 'Nervus femoralis')
            # --- lymphe
        N_ = lambda fr, c, r, lat: add(fr, LY, LYM, WET, [boule(ecarte(np.array([c]), max(r) * .6 * mm)[0], np.array(r) * mm)], s, lat)
        N_('Nœuds lymphatiques mandibulaires', X(25, 221, 205), (2.2, 3, 4), 'Lymphonodi mandibulares'); N_('Nœud lymphatique rétropharyngien médial', X(12, 232, 184), (2, 3, 5.5), 'Lymphonodus retropharyngeus medialis')
        N_('Nœuds lymphatiques cervicaux superficiels', X(25, 213, 151), (2.2, 5, 3.4), 'Lymphonodi cervicales superficiales'); N_('Nœud lymphatique axillaire', G('H', .15, 10, -12), (2, 3, 4), 'Lymphonodus axillaris proprius')
        N_('Nœuds lymphatiques inguinaux superficiels', X(12, 172, -78), (2.6, 2.6, 5), 'Lymphonodi inguinales superficiales'); N_('Nœud lymphatique poplité', G('F', .97, 0, -17), (2.4, 4, 2.6), 'Lymphonodus popliteus'); N_('Nœuds lymphatiques iliaques médiaux', X(5.5, 236, -92), (1.8, 2, 5), 'Lymphonodi iliaci mediales')
        nd = lambda n: [x for x in OUT if x['fr'] == n and x['side'] == s][0]['V'].mean(0)
        po, ig, il = nd('Nœud lymphatique poplité'), nd('Nœuds lymphatiques inguinaux superficiels'), nd('Nœuds lymphatiques iliaques médiaux'); ce, xa = nd('Nœuds lymphatiques cervicaux superficiels'), nd('Nœud lymphatique axillaire'); ma, rp = nd('Nœuds lymphatiques mandibulaires'), nd('Nœud lymphatique rétropharyngien médial')
        T('Vaisseaux lymphatiques collecteurs', LY, 0x9CCB84, [([G('MT4', .5, -2, 4), G('T', .8, -4, 3), G('T', .3, -2, -13), po], .4, .5), ([po, G('F', .6, 6, -9), X(13, 214, -112), il], .5, .6), ([ig, X(12, 196, -100), X(11, 218, -104), il], .5, .6), ([G('MC3', .5, 0, 5), G('R', .6, 0, 9), G('H', .8, -3, 13), ce], .4, .5), ([ce, X(12, 203, 146), X(5, 201, 138)], .5, .7), ([xa, X(14, 197, 136), X(5, 201, 138)], .5, .6), ([ma, X(18, 226, 194), rp], .4, .5), ([rp, X(10, 215, 166), X(6, 203, 142)], .6, .7)], s, 'Vasa lymphatica')
        # --- glandes hormonales
        t = tz(.168); add('Thyroïde', EN, 0xA84838, WET, [boule(t + X(6.2, 0, 0), np.array([1.6, 3., 7.5]) * mm)], s, 'Glandula thyroidea'); add('Glande parathyroïde externe', EN, 0xE8C8A0, WET, [boule(t + X(7.4, 2.2, 5), np.array([.9, 1.1, 1.5]) * mm)], s, 'Glandula parathyroidea externa')
        k = V('3575', s); add('Glande surrénale', EN, 0xE6C070, WET, [boule(np.array([g * .0055, ao('L2')[1] - .001, k[:, 2].max() + .002]), np.array([2., 2.4, 5]) * mm)], s, 'Glandula adrenalis')
    add('Hypophyse', EN, 0xE0A070, WET, [boule(p(0, 243.5, 207.5), np.array([1.6, 1.2, 1.8]) * mm)], 0, 'Hypophysis')
    add('Nœuds lymphatiques jéjunaux', LY, LYM, WET, [boule(p(x, y, z), np.array([2, 2.4, 9]) * mm) for x, y, z in ((3, 207, -38), (-4, 203, -46))], 0, 'Lymphonodi jejunales'); add('Nœuds lymphatiques trachéobronchiques', LY, LYM, WET, [boule(p(x, y, z), np.array([2, 1.8, 3]) * mm) for x, y, z in ((6, 214, 82), (-6, 214, 82), (0, 213, 73))], 0, 'Lymphonodi tracheobronchales')
    add('Nœuds lymphatiques médiastinaux crâniaux', LY, LYM, WET, [boule(p(x, y, z), np.array([1.6, 1.6, 3.2]) * mm) for x, y, z in ((4, 198, 120), (-5, 197, 114))], 0, 'Lymphonodi mediastinales craniales'); add('Nœud lymphatique sternal', LY, LYM, WET, [boule(p(0, 184, 118), np.array([1.6, 1.6, 3.2]) * mm)], 0, 'Lymphonodus sternalis')
    # Retour de la lymphe du bassin et de l'intestin vers la citerne, puis ganglions du thorax vers le conduit
    aol = [ao(f'L{k}', 0, 2.2) for k in (3, 4, 5, 6)]
    add('Nœuds lymphatiques lombaux aortiques', LY, LYM, WET, [boule(q * [0, 1, 1] + p(x, 0, dz), np.array([1.2, 1.4, 2.8]) * mm) for q in aol for x, dz in ((5.2, 3), (-6.8, -4))], 0, 'Lymphonodi lumbales aortici')
    add('Nœuds lymphatiques hépatiques', LY, LYM, WET, [boule(p(x, y, z), np.array([1.6, 1.8, 3]) * mm) for x, y, z in ((-7, 222, 14), (0, 224, 11))], 0, 'Lymphonodi hepatici [portales]')
    ci = ao('L4', -1, 1.4); ci2 = ao('L2', -1, 1.4)
    T('Troncs lymphatiques lombaires', LY, 0x9CCB84, [([p(g * 5.5, 236, -88)] + [q * [0, 1, 1] + p(5.2 if g > 0 else -6.8, 0, 0) for q in aol[::-1][:3]] + [ci], .7, .9) for g in (1, -1)], 0, 'Trunci lumbales')
    T('Tronc lymphatique intestinal', LY, 0x9CCB84, [([p(0, 196, -62), p(3, 206, -40), p(1, 216, -24), p(0, 230, -10), ci2], .6, .9), ([p(-4, 203, -46), p(0, 212, -30), p(1, 218, -21)], .5, .6), ([p(-3, 223, 13), p(0, 232, 4), ci2], .5, .6)] + [([p(j * 14, 194 - 2 * i, -34 - 11 * i), p(j * 8, 202 - 3 * i, -32 - 9 * i), p(j * 2, 207 - 3 * i, -36 - 7 * i)], .3, .5) for i in range(3) for j in (-1, 1)], 0, 'Truncus intestinalis')
    T('Vaisseaux lymphatiques du thorax', LY, 0x9CCB84, [([p(6, 214, 82), p(7, 218, 95), p(6, 212, 118), p(5, 203, 136)], .5, .6), ([p(-6, 214, 82), p(-7, 214, 96), p(-6, 200, 116), p(-4, 200, 134)], .5, .6), ([p(0, 213, 73), p(4, 215, 79)], .4, .4), ([p(0, 184, 118), p(3, 191, 121), p(4, 198, 122), p(5, 202, 136)], .4, .5), ([p(-5, 197, 114), p(-5, 200, 124), p(-4, 201, 134)], .4, .5)], 0, 'Vasa lymphatica thoracis', os_=False)
    add('Thymus', LY, 0xE0A890, WET, [boule(p(x, 190, 113), np.array([3.6, 5, 9]) * mm) for x in (3, -3)], 0, 'Thymus')
    T('Conduit thoracique et citerne du chyle', LY, 0x9CCB84, [([ao(f'L{k}', -1, 1.4) for k in (4, 3, 2, 1)], 1.3, 1.5), ([ao('L1', -1, 1.4)] + [ao(f'T{k}', -.6, 1.2) for k in range(13, 5, -1)] + [p(4, 219, 104), p(6, 210, 126), p(5, 202, 138)], .7, .8)], 0, 'Ductus thoracicus, cisterna chyli')
    print(len(OUT), sum(len(x['F']) for x in OUT)); pickle.dump(A + OUT, open(S + '/build/chat_b.pkl', 'wb'))
if __name__ == '__main__': main()
