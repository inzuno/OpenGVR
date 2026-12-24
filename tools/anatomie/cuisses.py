# Redonne aux cuisses leur épaisseur d'avant en arrière : gonflement autour du fémur, nul à la hanche et au genou. À lancer une seule fois (sauvegarde *_avant_cuisses).
import sys, os, pickle, shutil, numpy as np; S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
PC, PM = S + '/build/corps.pkl', S + '/build/mh_corps.pkl'
for p in (PC, PM):
    b = p.replace('.pkl', '_avant_cuisses.pkl')
    if not os.path.exists(b): shutil.copy(p, b)
    else: shutil.copy(b, p)
A, M = pickle.load(open(PC, 'rb')), pickle.load(open(PM, 'rb')); lis = lambda a, u, v: (lambda q: q * q * (3 - 2 * q))(np.clip((a - u) / (v - u), 0, 1))
K = {'m': (.24, .06, .03, .0), 'f': (.42, .02, .40, .02)}      # muscles (profondeur, largeur), peau (profondeur, largeur)
for s in 'mf':
    c0 = M[s]['c0']; T = M[s]['T_']; ax = {}
    for q, L in ((1, 'L'), (2, 'R')):
        f = next(x for x in A[s] if x['en'] == 'Femur' and x['side'] == q)['V'] - c0; h, g = T['hanche' + L], T['genou' + L]; t = np.linspace(.12, .92, 12); y = h[1] + (g[1] - h[1]) * t; c = np.array([f[np.abs(f[:, 1] - k) < .012].mean(0) for k in y]); ax[q] = (h, g, y[::-1], c[::-1])
    def gonfle(V, kz, kx):
        V = V.copy()
        for q in (1, 2):
            h, g, y, c = ax[q]; m = (V[:, 0] > 0) == (q == 1); p = V[m]; t = (h[1] - p[:, 1]) / (h[1] - g[1]); cx, cz = np.interp(p[:, 1], y, c[:, 0]), np.interp(p[:, 1], y, c[:, 2]); dx, dz = p[:, 0] - cx, p[:, 2] - cz; r = np.hypot(dx, dz)
            w = lis(t, -.10, .30) * (1 - lis(t, .58, 1.02)) * lis(r, .010, .034) * (1 - lis(r, .15, .21)) * (np.abs(p[:, 0]) < .30)
            # la main, plus loin sur le côté, ne bouge pas
            w *= 1 - lis(np.abs(dx), .105, .135); p[:, 2] += dz * kz * w; p[:, 0] += dx * kx * w; V[m] = p
        return V
    mz, mx, pz, px = K[s]
    for x in A[s]:
        if x['sys'] == 2 or x['en'].startswith('HRA:') and x['en'] != 'HRA:skin': continue
        v = x['V'] - c0; 
        if v[:, 1].min() > ax[1][0][1] + .06 or v[:, 1].max() < ax[1][1][1] - .02: continue
        sk = x['en'] == 'HRA:skin'; x['V'] = gonfle(v, pz if sk else mz, px if sk else mx) + c0
    for k in ('V', 'X'): M[s][k] = gonfle(M[s][k], pz, px)
pickle.dump(A, open(PC, 'wb')); pickle.dump(M, open(PM, 'wb')); print('ok')
