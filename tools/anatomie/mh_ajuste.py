# Ajuste le corps posé à l'enveloppe (peau d'origine, muscles, os), subdivise, garde les UV. -> build/mh_corps.pkl
import sys, os; sys.path.insert(0, os.path.expanduser('~/dev/anatomie-src/outils'))
from mh_pose import *
P_ = pickle.load(open(S + '/build/mh_pose.pkl', 'rb')); b = BG == 'body'; F0, FT0 = BF[b], BFT[b]
def lap(F, n):
    e = np.vstack([F[:, [0, 1]], F[:, [1, 2]], F[:, [2, 0]]]); W = sp.coo_matrix((np.ones(len(e) * 2), (np.r_[e[:, 0], e[:, 1]], np.r_[e[:, 1], e[:, 0]])), shape=(n, n)).tocsr(); W.data[:] = 1; d = np.asarray(W.sum(1)).ravel(); return sp.eye(n) - sp.diags(1 / np.maximum(d, 1)) @ W, W, d
nor = lambda V, F: np.array(trimesh.Trimesh(V, F, process=False).vertex_normals)
lis = lambda a, u, v: (lambda q: q * q * (3 - 2 * q))(np.clip((a - u) / (v - u), 0, 1))
def loop(V, F, FT, T):
    e = np.sort(np.vstack([F[:, [0, 1]], F[:, [1, 2]], F[:, [2, 0]]]), 1); u, iv = np.unique(e, axis=0, return_inverse=True); iv = iv.reshape(-1); n, m = len(V), len(F); op = np.concatenate([F[:, 2], F[:, 0], F[:, 1]]); s = np.zeros((len(u), 3)); c = np.zeros(len(u)); np.add.at(s, iv, V[op]); np.add.at(c, iv, 1)
    mid = (V[u[:, 0]] + V[u[:, 1]]) / 2; E = np.where((c == 2)[:, None], .375 * (V[u[:, 0]] + V[u[:, 1]]) + .125 * s, mid); _, W, d = lap(F, n); be = .625 - (.375 + .25 * np.cos(2 * np.pi / np.maximum(d, 3))) ** 2; Vn = V * (1 - be)[:, None] + (W @ V) / np.maximum(d, 1)[:, None] * be[:, None]; bd = np.unique(u[c < 2]); Vn[bd] = V[bd]; k = iv.reshape(3, m).T + n
    q = lambda f, k: np.vstack([np.stack([f[:, 0], k[:, 0], k[:, 2]], 1), np.stack([k[:, 0], f[:, 1], k[:, 1]], 1), np.stack([k[:, 2], k[:, 1], f[:, 2]], 1), k])
    et = np.sort(np.vstack([FT[:, [0, 1]], FT[:, [1, 2]], FT[:, [2, 0]]]), 1); ut, it = np.unique(et, axis=0, return_inverse=True); kt = it.reshape(-1).reshape(3, m).T + len(T); return np.vstack([Vn, E]), q(F, k), q(FT, kt), np.vstack([T, (T[ut[:, 0]] + T[ut[:, 1]]) / 2])
def ajuste(s):
    o = P_[s]; ub, iv = np.unique(F0, return_inverse=True); F = iv.reshape(-1, 3); V = o['X'][ub].copy(); hd = o['tete'][ub]; n = len(V); L, W, d = lap(F, n); LL = L.T @ L; pV, pF = o['peau']; H = pV[:, 1].max(); pN = nor(pV, pF); keep = np.ones(len(pV), bool)
    if s == 'm': keep = ~((np.abs(pV[:, 0]) < .055) & (pV[:, 1] > .43 * H) & (pV[:, 1] < .545 * H) & (pV[:, 2] > .045))
    K0 = cKDTree(pV); K = cKDTree(pV[keep]); kv, kn = pV[keep], pN[keep]; T = o['T']; ex = np.min([np.linalg.norm(V - T[f'f{i}2{q}'], axis=1) for i in range(1, 6) for q in 'LR'] + [np.linalg.norm(V - T[f'f{i}4{q}'], axis=1) for i in range(1, 6) for q in 'LR'], 0); pied = V[:, 1] < .075
    wt = (1 - lis(hd, .15, .75)) * lis(ex, .02, .06) * np.where(pied, .25, 1); wt = np.maximum(wt, .015); ey0 = (T['oeilL'] + T['oeilR']) / 2; vis0 = lis(hd, .12, .3) * lis(V[:, 2], ey0[2] - .115, ey0[2] - .085) * (1 - lis(V[:, 1], ey0[1] + .045, ey0[1] + .075)); oreille = lis(hd, .5, .8) * lis(np.abs(V[:, 0]), .062, .070); wt = wt * (1 - vis0) * (1 - oreille) * (1 if s == 'm' else 1 - lis(hd, .2, .5))
    A_ = o.get('inner')
    mus = [x for x in A[s] if x['sys'] in (1, 2) or x['en'].startswith(('HRA:fat', 'HRA:mammary'))]; Q = []; QN = []
    for x in mus:
        t = x['V'][x['F']]; f = np.cross(t[:, 1] - t[:, 0], t[:, 2] - t[:, 0]); a = np.linalg.norm(f, axis=1); k = a > 1e-10; Q.append(t[k].mean(1) - o['c0']); QN.append(f[k] / a[k][:, None])
    Q, QN = np.concatenate(Q), np.concatenate(QN); eye = (T['oeilL'] + T['oeilR']) / 2
    # Le visage garde sa forme propre : seules la voûte du crâne et la nuque poussent la peau
    k = ~((Q[:, 1] > eye[1] - .115) & (Q[:, 1] < eye[1] + .022) & (Q[:, 2] > eye[2] - .075)); k &= ~((np.abs(Q[:, 0]) > .058) & (np.abs(Q[:, 1] - eye[1] + .015) < .05) & (Q[:, 1] > .85 * H))
    if s == 'm': k &= ~((np.abs(Q[:, 0]) < .05) & (Q[:, 1] > .43 * H) & (Q[:, 1] < .54 * H) & (Q[:, 2] > .05))
    Q, QN = Q[k], QN[k]; rng = np.random.default_rng(0); pk = K0.query(Q)[0] < .05; Q, QN = Q[pk], QN[pk]; z = rng.permutation(len(Q))[:260000]; Q, QN = Q[z], QN[z]
    for it, al in enumerate(np.geomspace(60, 1.2, 16)):
        N = nor(V, F); dd, i = K.query(V, 12, workers=12); ok = (kn[i] * N[:, None]).sum(-1) > .35; dd = np.where(ok, dd, 9); j = dd.argmin(1); q = i[np.arange(n), j]; g = dd[np.arange(n), j] < (.09 if it < 6 else .05); tg = V + N * ((kv[q] - V) * N).sum(-1)[:, None] * .6 + (kv[q] - V) * .4; w = wt * g; ho = lis(hd, .25, .55) * (.6 if s == 'f' else 0) ; M_ = sp.diags(w + ho) + al * LL + 1e-4 * sp.eye(n); D = sl.splu(M_.tocsc()).solve((tg - V) * w[:, None]); V = V + D
    # Lissage léger puis contrainte : rien ne traverse la peau
    lisse = lambda D, k: [D := D - .6 * (L @ D) for _ in range(k)][-1]
    ep = np.where(hd > .5, .0022, .0028) ; ep = np.where(ex < .03, .0009, ep)
    NP = int(os.environ.get('POUSSE', 0)); cum = np.zeros(n); vis = (hd > .5) & (V[:, 2] > eye[2] - .075) & (V[:, 1] > eye[1] - .125) & (V[:, 1] < eye[1] + .03)
    for it in range(NP):
        N = nor(V, F); dd, i = cKDTree(V).query(Q, 3, workers=12); w = 1 / np.maximum(dd, 1e-5); w /= w.sum(1)[:, None]; h = (((Q[:, None] - V[i]) * N[i]).sum(-1) * w).sum(1) + (ep[i] * w).sum(1); bad = (h > 0) & (h < .016) & (dd[:, 0] < .022) & ((N[i[:, 0]] * QN).sum(1) > .45)
        if it % 5 == 0: print(s, 'traverse', int(bad.sum()), round(float(h[bad].max() * 1000), 1) if bad.any() else 0)
        if bad.sum() < 30: break
        psh = np.zeros(n); np.maximum.at(psh, i[bad].ravel(), np.repeat(h[bad], 3) * np.minimum(1, w[bad].ravel() * 2)); k = max(1, 7 - it // 3); sm = lisse(psh, k); psh = np.maximum(sm, psh * (.3 + .03 * it)); psh = np.where(vis, 0, np.minimum(np.minimum(psh, .004), np.maximum(0, .014 - cum))) * .8; cum += psh; V = V + N * psh[:, None]
        if it < 20: V = V - (.10 * (1 - lis(hd, .3, .8)) * lis(ex, .015, .04))[:, None] * (L @ V)
    X = o['X'].copy(); X[ub] = V; return dict(X=X, ub=ub, F=F, hd=hd)
if __name__ == '__main__':
    R = {}
    for s in 'mf':
        a = ajuste(s); V2, F2, FT2, T2 = loop(a['X'], F0, FT0, BT); R[s] = dict(X=a['X'], V=V2, F=F2, FT=FT2, T=T2, c0=P_[s]['c0'], T_=P_[s]['T'], tete=P_[s]['tete'], peau0=P_[s]['peau']); print(s, len(np.unique(F2)), len(F2))
    pickle.dump(R, open(S + '/build/mh_corps.pkl', 'wb'))
    from vues_peau import Vue; from PIL import Image
    r = Vue(700, 900, 1); I = []
    for s in 'mf':
        V, F = R[s]['V'], R[s]['F']; g = r.mesh(V, nor(V, F), F, np.zeros(len(V))); H = V[np.unique(F)][:, 1].max(); yh = H * .925
        I += [r.rendu(g, (0, 0, 1), (0, H / 2, 0), H * .53)[0], r.rendu(g, (1, 0, 0), (0, H / 2, 0), H * .53)[0], r.rendu(g, (.5, 0, 1), (0, yh, .02), .17)[0], r.rendu(g, (0, 0, -1), (0, H / 2, 0), H * .53)[0]]
    im = Image.new('RGB', (2800, 1800)); [im.paste(q, (k % 4 * 700, k // 4 * 900)) for k, q in enumerate(I)]; im.resize((1867, 1200)).save('/tmp/pose.png')
