import numpy as np
from scipy.spatial import cKDTree
def icp(A, B, it=40, affine=True, seed=0):
    """Affine (régularisée) qui amène le nuage A sur B. Rend M (3x4)."""
    rng = np.random.default_rng(seed); A = A[rng.choice(len(A), min(2500, len(A)), False)]; B = B[rng.choice(len(B), min(4000, len(B)), False)]
    s = (B.max(0) - B.min(0)) / np.maximum(A.max(0) - A.min(0), 1e-6); ca, cb = (A.max(0) + A.min(0)) / 2, (B.max(0) + B.min(0)) / 2
    s = s ** .5 * np.median(s) ** .5; M = np.hstack([np.diag(s), (cb - s * ca)[:, None]]); T = cKDTree(B)
    for k in range(it):
        P = A @ M[:, :3].T + M[:, 3]; d, i = T.query(P); d2, j = cKDTree(P).query(B)
        X = np.vstack([A, A[j]]); Y = np.vstack([B[i], B]); w = np.r_[np.exp(-(d / (2 * np.median(d) + 1e-9)) ** 2), np.exp(-(d2 / (2 * np.median(d2) + 1e-9)) ** 2)]
        c, e = np.average(X, 0, w), np.average(Y, 0, w); Xc = X - c; H = (Xc * w[:, None]).T @ Xc; lam = .02 * np.trace(H) / 3
        L = np.linalg.solve(H + lam * np.eye(3), (Xc * w[:, None]).T @ (Y - e) + lam * M[:, :3].T).T
        M = np.hstack([L, (e - L @ c)[:, None]])
    P = A @ M[:, :3].T + M[:, 3]; return M, float(np.median(cKDTree(B).query(P)[0]))
class TPS:
    def __init__(s, X, Y, lam=1e-5):
        n = len(X); K = np.linalg.norm(X[:, None] - X[None], axis=-1); P = np.hstack([np.ones((n, 1)), X])
        l = lam if np.ndim(lam) else np.full(n, lam)
        A = np.zeros((n + 4, n + 4)); A[:n, :n] = K - np.diag(l); A[:n, n:] = P; A[n:, :n] = P.T
        s.X = X; s.W = np.linalg.solve(A, np.vstack([Y, np.zeros((4, 3))]))
    def __call__(s, V):
        o = np.empty_like(V, float); n = len(s.X)
        for i in range(0, len(V), 20000):
            v = V[i:i + 20000]; K = np.sqrt(np.maximum((v ** 2).sum(1)[:, None] + (s.X ** 2).sum(1)[None] - 2 * v @ s.X.T, 0)); o[i:i + 20000] = K @ s.W[:n] + s.W[n] + v @ s.W[n + 1:]
        return o
def sample(V, n, seed=0):
    """Points bien répartis (le plus éloigné d'abord)."""
    rng = np.random.default_rng(seed); V = V[rng.choice(len(V), min(4000, len(V)), False)]; i = [int(np.argmax(np.linalg.norm(V - V.mean(0), axis=1)))]; d = np.linalg.norm(V - V[i[0]], axis=1)
    for _ in range(min(n, len(V)) - 1): k = int(np.argmax(d)); i.append(k); d = np.minimum(d, np.linalg.norm(V - V[k], axis=1))
    return V[i]
