import sys, pickle, numpy as np
sys.path.insert(0, sys.argv[1]); from glb import load
S = sys.argv[2]
z = []
for s in 'skeletal muscular joints cardiovascular nervous lymphatic visceral'.split():
    for r in load(f'{S}/nq/{s}.glb'): z.append((s,) + r)
pickle.dump(z, open(f'{S}/build/z.pkl', 'wb'))
a = np.concatenate([r[4] for r in z]); print('Z', len(z), a.min(0), a.max(0), sum(len(r[5]) for r in z))
for k in 'fm':
    h = load(f'{S}/3d-vh-{k}-united.glb'); pickle.dump(h, open(f'{S}/build/h{k}.pkl', 'wb')); print(k, len(h), sum(len(r[4]) for r in h))
