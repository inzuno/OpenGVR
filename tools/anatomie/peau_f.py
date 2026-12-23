# Peau féminine : le relevé d'origine est celui d'une personne corpulente, les muscles viennent d'un modèle mince.
# On ramène la peau vers les muscles (et le sein) en gardant une couche de graisse fine et régulière.
import sys, os, pickle, numpy as np
S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
import trimesh, trimesh.smoothing; from scipy.spatial import cKDTree
from rendu import R; from PIL import Image
P = S + '/build/corps.pkl'; A = pickle.load(open(P, 'rb')); out = A['f']; sk = [x for x in out if x['en'] == 'HRA:skin'][0]
if 'Vorig' not in sk: sk['Vorig'] = sk['V'].copy(); sk['Forig'] = sk['F'].copy()
V, F = sk['Vorig'].copy(), sk['Forig']
inn = [x for x in out if x['sys'] in (1, 2) or x['en'].startswith(('HRA:fat', 'HRA:mammary', 'HRA:areola', 'HRA:nipple'))]
Q = np.concatenate([x['V'][x['F']].mean(1) for x in inn] + [x['V'] for x in inn]); K = cKDTree(Q)
tm = trimesh.Trimesh(V, F, process=False); W = trimesh.smoothing.laplacian_calculation(tm, equal_weight=True)
y0, H = V[:, 1].min(), np.ptp(V[:, 1]); t = (V[:, 1] - y0) / H
# Graisse conservée (mm) : fine, davantage aux fesses et aux cuisses
z = V[:, 2]; gras = 7 + 9 * np.exp(-((t - .50) / .075) ** 2); print('avant', np.percentile(K.query(V)[0] * 1000, [10, 50, 75, 90, 99]).round(1))
sein = np.concatenate([x['V'] for x in out if x['en'].startswith(('HRA:fat', 'HRA:mammary', 'HRA:areola', 'HRA:nipple'))]); ds = cKDTree(sein).query(V)[0]
lisse = lambda a, u, v: (lambda q: q * q * (3 - 2 * q))(np.clip((a - u) / (v - u), 0, 1))
free = (1 - lisse(t, .82, .87)) * lisse(t, .05, .13) * lisse(ds, .012, .05); free *= 1 - lisse(np.abs(V[:, 0] - np.median(V[:, 0])), .36, .42)
def flou(D, n):
    for _ in range(n): D = .35 * D + .65 * (W @ D)
    return D
for it in range(10):
    n = flou(trimesh.Trimesh(V, F, process=False).vertex_normals, 25); n /= np.maximum(np.linalg.norm(n, axis=1), 1e-9)[:, None]
    d1 = flou(K.query(V)[0] * 1000, 12); want = np.where(d1 > gras, gras + (d1 - gras) * .15, d1); mv = flou((d1 - want) * free, 60) * .001 * .33 * free; V = V - n * mv[:, None]
V = V + (flou(V, 14) - V) * free[:, None] * .8
# Rien ne dépasse : la peau repasse au-dessus des muscles
Qv = np.concatenate([x['V'] for x in inn]); rng = np.random.default_rng(0); Qv = Qv[rng.choice(len(Qv), min(len(Qv), 400000), False)]
for k in range(8):
    vn = trimesh.Trimesh(V, F, process=False).vertex_normals; d, i = cKDTree(V).query(Qv, 3); h = ((Qv[:, None] - V[i]) * vn[i]).sum(-1).mean(1); bad = (h > -.0012) & (h < .012) & (d[:, 0] < .02)
    print('passe', k, int(bad.sum()), round(h[bad].max() * 1000, 1) if bad.any() else 0)
    if bad.sum() < 50: break
    B = Qv[bad]; push = np.minimum(h[bad] + .002, .004); dd, jj = cKDTree(B).query(V, 6, distance_upper_bound=.025); w = np.where(np.isfinite(dd), np.exp(-(np.where(np.isfinite(dd), dd, 1) / .011) ** 2), 0); V = V + vn * ((np.r_[push, 0][np.minimum(jj, len(B))] * w).max(1) * np.maximum(free, .3))[:, None]
    V = V + (flou(V, 3) - V) * free[:, None] * .6
sk['V'] = V; print('après', np.percentile(K.query(V)[0] * 1000, [10, 50, 75, 90, 99]).round(1)); pickle.dump(A, open(P, 'wb'))
r = R(560, 1100); I = []
for v in (sk['Vorig'], V):
    m = r.mesh(v, F); I += [r.view([(m, (.9, .68, .55))], d, (V[:, 0].mean(), y0 + H / 2, 0), .9) for d in ((.8, .05, .6), (1, 0, 0), (0, 0, 1), (0, 0, -1))]
Image.fromarray(np.vstack([np.hstack(I[:4]), np.hstack(I[4:])])).save('/tmp/pf.png')
