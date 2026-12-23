# Simplifie chaque structure tant que l'écart au modèle d'origine reste sous une tolérance.
import sys, pickle, numpy as np, os
from multiprocessing import Pool
S = '/home/inzuno/dev/anatomie-src'
import fast_simplification
from scipy.spatial import cKDTree

def ptri(P, A, B, C):
    # distance point-triangle (vectorisée)
    ab, ac, ap = B - A, C - A, P - A
    d1, d2 = (ab * ap).sum(-1), (ac * ap).sum(-1); bp = P - B; d3, d4 = (ab * bp).sum(-1), (ac * bp).sum(-1); cp = P - C; d5, d6 = (ab * cp).sum(-1), (ac * cp).sum(-1)
    va, vb, vc = d3 * d6 - d5 * d4, d5 * d2 - d1 * d6, d1 * d4 - d3 * d2; e = 1e-18
    den = va + vb + vc; den = np.where(abs(den) < e, 1, den); v, w = vb / den, vc / den
    inside = (v >= 0) & (w >= 0) & (v + w <= 1); Q = A + ab * v[..., None] + ac * w[..., None]; D = np.where(inside, np.linalg.norm(P - Q, axis=-1), 9)
    for X, Y in ((A, B), (B, C), (C, A)):
        t = np.clip(((P - X) * (Y - X)).sum(-1) / np.maximum(((Y - X) ** 2).sum(-1), e), 0, 1); D = np.minimum(D, np.linalg.norm(P - X - (Y - X) * t[..., None], axis=-1))
    return D

def err(P, V, F):
    T = V[F]; k = min(12, len(F)); _, ix = cKDTree(T.mean(1)).query(P, k); ix = ix.reshape(len(P), k)
    t = T[ix]; return np.percentile(ptri(P[:, None], t[..., 0, :], t[..., 1, :], t[..., 2, :]).min(1), 98)

def work(a):
    V, F, tol, cap = a
    if len(F) < 60: return V, F
    rng = np.random.default_rng(1); P = V[rng.choice(len(V), min(1500, len(V)), False)]
    best = (V, F)
    c = V.mean(0); W = (V - c) * 1000
    for r in (.7, .5, .35, .25, .18, .125, .09, .06, .04, .028, .02, .014, .01, .007):
        n = int(len(F) * r)
        if n < 40: break
        try: v, f = fast_simplification.simplify(W.astype('f4'), F.astype('i4'), target_count=n, agg=4)
        except Exception: break
        if len(f) < 20: break
        v = v / 1000 + c
        if err(P, v, f) > tol and len(best[1]) <= cap: break
        best = (v, f)
        if len(f) > n * 1.6: break
    return best

if __name__ == '__main__':
    tz = float(sys.argv[1]) / 1000; out = sys.argv[2]
    z = pickle.load(open(S + '/build/z.pkl', 'rb')); r = {'f': pickle.load(open(S + '/build/hf.pkl', 'rb')), 'm': pickle.load(open(S + '/build/hm.pkl', 'rb'))}
    with Pool(24) as p:
        fine = lambda s, n: tz * (.55 if s in ('nervous', 'cardiovascular') else 1)
        o = p.map(work, [(x[4], x[5], fine(x[0], x[1]), 40000) for x in z], chunksize=4)
        zz = [x[:4] + q for x, q in zip(z, o)]; pickle.dump(zz, open(f'{S}/build/z_{out}.pkl', 'wb'))
        tot = {}
        for x in zz: tot[x[0]] = tot.get(x[0], 0) + len(x[5])
        print('Z', sum(tot.values()), tot)
        for k in 'fm':
            o = p.map(work, [(x[3], x[4], tz * (.6 if 'skin' not in x[0] else .9), 90000 if 'skin' in x[0] else 25000) for x in r[k]], chunksize=4)
            q = [x[:3] + y for x, y in zip(r[k], o)]; pickle.dump(q, open(f'{S}/build/h{k}_{out}.pkl', 'wb')); print(k, sum(len(x[4]) for x in q), sorted(((len(x[4]), x[0]) for x in q), reverse=True)[:8])
