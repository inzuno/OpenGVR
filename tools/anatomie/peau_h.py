# Déformation BodyParts3D -> Z-Anatomy : les mêmes os existent dans les deux modèles, à des positions un peu différentes.
import sys, pickle, glob, numpy as np, re
from multiprocessing import Pool
S = '/home/inzuno/dev/anatomie-src'; sys.path.insert(0, S + '/outils'); from deforme import *
def rd(p):
    V = np.array([l.split()[1:4] for l in open(p) if l.startswith('v ')], float) / 1000; return p, np.stack([V[:, 0], V[:, 2] + .0748, -V[:, 1] - .098], 1) if len(V) > 30 else None
if __name__ == '__main__':
    with Pool(24) as p: B = [x for x in p.map(rd, glob.glob(S + '/bp/**/*.obj', recursive=True), chunksize=20) if x[1] is not None]
    bc = np.array([(v.min(0) + v.max(0)) / 2 for _, v in B]); bs = np.array([np.ptp(v, axis=0) for _, v in B]); z = pickle.load(open(S + '/build/z.pkl', 'rb')); X = []; Y = []; W = []; nb = 0
    for x in z:
        if x[0] != 'skeletal' or re.search('cartilage|Sinus|cells|suture|tooth|incisor|canine|molar', x[1]): continue
        V = x[4]; c = (V.min(0) + V.max(0)) / 2; s = np.ptp(V, axis=0); r = np.abs(bs - s).max(1) / s.max(); d = np.linalg.norm(bc - c, axis=1); q = r * .5 + d; i = int(np.argmin(q))
        if r[i] > .06 or d[i] > .05: continue
        A = B[i][1]; M, e = icp(A, V, 25)
        if e > .0012 or np.linalg.cond(M[:, :3]) > 1.4: continue
        n = 4 if s.max() < .05 else 10; p = sample(A, n); X.append(p); Y.append(p @ M[:, :3].T + M[:, 3]); nb += 1
    X, Y = np.concatenate(X), np.concatenate(Y); print('os appariés', nb, 'décalage médian mm', np.median(np.linalg.norm(X - Y, axis=1)) * 1000, 'max', np.linalg.norm(X - Y, axis=1).max() * 1000)
    pickle.dump((X, Y), open(S + '/build/tps_m.pkl', 'wb'))
