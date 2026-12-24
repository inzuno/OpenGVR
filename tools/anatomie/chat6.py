# Retouche du pelage du chat : intérieur d'oreille sans accrocs, relief du corps adouci sous le poil. Réécrit chat.ana.
import sys, os, pickle, numpy as np; S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
import chat5 as c5; from chat3 import *
P = S + '/build/chat_c.pkl'; A = pickle.load(open(P, 'rb')); sk = [x for x in A if x['kind'] == FUR]
for x in sk:
    if not x['fr'].endswith('auriculaire'): continue
    X, N = x['V'], x['N']; te = cKDTree(X[:, :2]); hau = X[:, 1] > .279; vo = te.query_ball_point(X[:, :2], .0016); mi = np.array([(X[k, 2].min() + X[k, 2].max()) / 2 for k in vo]); ec = np.array([np.linalg.norm(X[k, :2].mean(0) - X[n, :2]) for n, k in enumerate(vo)])
    q = np.where(hau, (X[:, 2] > mi) & (N[:, 2] > -.1) & (ec < .0006), (x['W'] < 22) & (N[:, 2] > .2)); w = np.where(q, 6., np.maximum(x['W'], 40.)); t = cKDTree(np.c_[X, .005 * N]); _, i = t.query(np.c_[X, .005 * N], 10)
    for _ in range(3): w = w[i].mean(1)
    x['W'] = np.round(w).astype(np.uint8)
V = np.concatenate([x['V'] for x in sk]); N = np.concatenate([x['N'] for x in sk]); N0 = N.copy(); k = np.clip((.165 - V[:, 2]) / .03, 0, 1) * np.clip((V[:, 1] - .045) / .03, 0, 1) * (V[:, 2] > -.16); t = cKDTree(V); d, i = t.query(V, 28); w = np.exp(-(d / .009) ** 2)
for _ in range(7): M = (N[i] * (w * ((N[i] * N[:, None]).sum(-1) > .1))[..., None]).sum(1); N = M / np.maximum(np.linalg.norm(M, axis=1), 1e-9)[:, None]
N = N0 * (1 - k[:, None]) + N * k[:, None]; N /= np.maximum(np.linalg.norm(N, axis=1), 1e-9)[:, None]; o = 0
for x in sk: x['N'] = N[o:o + len(x['V'])]; o += len(x['V'])
c5.write(A, S + '/build/chat.ana')
