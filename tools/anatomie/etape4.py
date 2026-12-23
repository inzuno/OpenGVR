# Assemble les deux corps, calcule les strates musculaires, écrit les fichiers de l'application.
import sys, pickle, re, json, glob, struct, numpy as np, gzip
S = '/home/inzuno/dev/anatomie-src'; sys.path.insert(0, S + '/outils')
from deforme import *; from hra_noms import N as HN; from repli import repli; from rendu import R
import fast_simplification, trimesh, trimesh.smoothing
from scipy.spatial import cKDTree
T_, M_, B_, J_, V_, NV, DG, RS, UR, RP, LY, EN = range(12)     # systèmes : peau, muscles, os, articulations, vaisseaux, nerfs, digestif, respiratoire, urinaire, reproducteur, lymphatique, endocrinien
SY = {'digestif': DG, 'respiratoire': RS, 'urinaire': UR, 'reproducteur': RP, 'peau': T_, 'lymphatique': LY, 'vaisseaux': V_}
noms = json.load(open(S + '/build/noms.json')); ZW, ZM = pickle.load(open(S + '/build/zones.pkl', 'rb'))
NC = re.compile(r'^(Cochlea|Vestibule|Auditory tube|Tympanic membrane|Incus|Malleus|Stapes|Kidney|Renal pelvis)(\.[lr])?$')      # éléments non libres du modèle d'origine
BAD = re.compile(r'^\?|^Frenula caps')
MALE = re.compile(r'penis|testic|testis|ductus deferens|ejaculat|epididym|prostat|seminal|spermatic|scrot|cremaster|^Urethra', re.I)
FDROP = re.compile(r'bronch|lung$|Trachea|omentum|colon$|taenia|ppendix|Mesocolon|Duodenum|Jejunum|Bile duct|Gallbladder|segment of liver|^Liver|[Pp]ancrea.*duct$|^Pancreas$|^Ureter|^Urinary bladder|lobe of thymus|^Spleen')
base = lambda n: re.sub(r'\.(l|r)$', '', n).strip()
def zsys(g, n, mat):
    if g == 'visceral':
        if re.search(r'bronch|lung|Trachea|Pleura|Epiglottis|nasal', n): return RS
        if re.search(r'Ureter|Urethra|Urinary', n): return UR
        if MALE.search(n): return RP
        if re.search(r'hypophysis|[Tt]hyroid|Pineal|Suprarenal', n): return EN
        return DG
    return dict(skeletal=B_, muscular=M_, joints=J_, cardiovascular=V_, nervous=NV, lymphatic=LY)[g]
def skin_bp():
    p = glob.glob(S + '/bp/**/FJ2810.obj', recursive=True)[0]; V = []; F = []
    for l in open(p):
        if l.startswith('v '): V.append([float(q) for q in l.split()[1:4]])
        elif l.startswith('f '): F.append([int(t.split('/')[0]) - 1 for t in l.split()[1:4]])
    V = np.array(V) / 1000; F = np.array(F)
    # Le modèle est une coque à deux faces : on garde la face extérieure
    import scipy.sparse as sp; from scipy.sparse.csgraph import connected_components as cc
    q = np.round(V * 1e5).astype(int); _, ix, iv = np.unique(q, axis=0, return_index=True, return_inverse=True); V = V[ix]; F = iv.reshape(-1)[F]
    n = len(V); _, lb = cc(sp.coo_matrix((np.ones(len(F) * 2), (np.r_[F[:, 0], F[:, 1]], np.r_[F[:, 1], F[:, 2]])), shape=(n, n)), directed=False); cf = lb[F[:, 0]]
    big = sorted(np.unique(cf), key=lambda c: -np.prod(np.ptp(V[lb == c], axis=0)))[:6]; print('coques', [(int((cf == c).sum()), np.ptp(V[lb == c], axis=0).round(4).tolist()) for c in big]); F = F[cf == big[0]]; u, iv = np.unique(F, return_inverse=True); V = V[u]; F = iv.reshape(-1, 3)
    return np.stack([V[:, 0], V[:, 2] + .0748, -V[:, 1] - .098], 1), F
def hnorm(n):
    n = re.sub(r'^(VH_[FM]|Yao|Allen)_', '', n).rstrip('_'); n = re.sub(r'_[a-k]$', '', n); n = re.sub(r'_(L|R)(_[a-k])?$', '', n); n = re.sub(r'(base|process)1$', r'\1', n); return n
def merge(L):
    V = []; F = []; o = 0
    for v, f in L: V.append(v); F.append(f + o); o += len(v)
    return np.concatenate(V), np.concatenate(F)
def dec(V, F, n):
    if len(F) <= n: return V, F
    c = V.mean(0); v, f = fast_simplification.simplify(((V - c) * 1000).astype('f4'), F.astype('i4'), target_count=int(n), agg=4); return v / 1000 + c, f
CAP = [(r'^White matter of tel', 24000), (r'HRA:skin', 84000), (r'HRA:(fat|mammary)', 15000), (r'Pleura', 15000), (r'cartilage_of_tertiary', 9000), (r'jejenum|ileum|Jejunum|omentum', 12000), (r'ntercostal', 9000)]
def capped(out):
    for x in out:
        c = next((n for r_, n in CAP if re.search(r_, x['en'])), 5200); n = len(x['F'])
        if c < 80000 and n > 2600: x['V'], x['F'] = dec(x['V'], x['F'], min(c, 2600 + (n - 2600) * .55))
    return out
def build(sex):
    out = []; fem = sex == 'f'; z = pickle.load(open(S + ('/build/zf_e.pkl' if fem else '/build/z_e.pkl'), 'rb')); Z = {x[1]: x for x in z}
    for g, n, _, mat, V, F in z:
        mat = ZM.get(n, mat)
        if NC.search(n) or BAD.search(n): continue
        if fem and (MALE.search(n) or g in ('visceral', 'lymphatic') and FDROP.search(base(n))): continue
        if not fem and n == 'Prostate': continue
        s = zsys(g, n, mat); out.append(dict(en=base(n), side={'l': 1, 'r': 2}.get(n[-1], 0) if n[-2:] in ('.l', '.r') else 0, sys=s, mat=mat or '', V=V, F=F, src='z', V0=V, W=ZW.get(n)))
    h = pickle.load(open(f'{S}/build/h{sex}_e.pkl', 'rb')); G = {}
    for n, path, mat, V, F in h:
        p = ' '.join(path); k = hnorm(n)
        if any(q in p for q in ('Allen', 'skeletal', 'nervous', 'lower_limb', 'vasculature', 'Yao', 'placenta', 'muscular', 'mouth', 'heart', 'cardiac', 'larynx')) or k not in HN or HN[k] is None: continue
        if len(F) < 8: continue
        mid = V.mean(0)[0] + .007; sd = 0
        if re.search(r'_(L|R)(_[a-k])?$', n) or re.match(r'(left|right)_', k): sd = 1 if mid > 0 else 2
        if re.match(r'(left|right)_', k) and ('segment' in k or 'bronch' in k or 'hepatic' in k): sd = 0
        G.setdefault((HN[k], sd), []).append((k, V, F))
    if not fem:
        # Reins et prostate détaillés, posés à la place des organes correspondants du modèle masculin
        cap = {sd: np.concatenate([q[1] for q in v]) for (d, sd), v in G.items() if d[0] == 'Capsule du rein'}; Mk = {sd: icp(c, Z['Kidney.' + ('l' if sd == 1 else 'r')][4])[0] for sd, c in cap.items()}
        pz = {k: v for k, v in G.items() if 'prostate' in k[0][0].lower() or 'Stroma' in k[0][0] or 'séminal (' in k[0][0] or 'Utricule' in k[0][0]}
        Mp, e = icp(np.concatenate([q[1] for v in pz.values() for q in v]), Z['Prostate'][4]); print('prostate', e)
        G2 = {}
        for k, v in G.items():
            M = Mk.get(k[1]) if k[0][2] == 'urinaire' and re.search('rein|rénal|calice|bassinet', k[0][0]) else Mp if k in pz else None
            if M is not None: G2[k] = [(a, V @ M[:, :3].T + M[:, 3], F) for a, V, F in v]
        G = G2
    for (d, sd), v in G.items():
        V, F = merge([(a, b) for _, a, b in v]); out.append(dict(en='HRA:' + v[0][0], fr=d[0], page=d[1], side=sd, sys=SY[d[2]], mat='sein' if d[0].startswith(('Tissu', 'Lobes', 'Conduits lact', 'Sinus', 'Ligaments susp')) else '', V=V, F=F, src='h'))
    if not fem:
        V, F = skin_bp(); mv = np.concatenate([x['V'] for x in out if x['sys'] in (M_, B_)]); kt = cKDTree(mv)
        # Coque à deux faces : on garde les facettes visibles de l'extérieur
        import moderngl; r = R(1100, 1100); pr = r.c.program(vertex_shader='#version 330\nin vec3 p;uniform mat4 m;void main(){gl_Position=m*vec4(p,1);}', fragment_shader='#version 330\nout vec4 o;void main(){int i=gl_FrontFacing?gl_PrimitiveID+1:0;o=vec4(float(i&255)/255.,float((i>>8)&255)/255.,float(i>>16)/255.,1);}')
        g = r.c.vertex_array(pr, [(r.c.buffer(V.astype('f4').tobytes()), '3f', 'p')], r.c.buffer(F.astype('i4').tobytes())); seen = np.zeros(len(F) + 1); r.p = pr; rng = np.random.default_rng(1)
        class P2:
            def __getitem__(s, k): return pr['m'] if k == 'm' else type('u', (), {'value': 0})()
        r.p = P2(); g_ = [(g, (0, 0, 0))]
        for _ in range(260):
            d = rng.normal(size=3); d[1] *= .7; y = rng.uniform(V[:, 1].min(), V[:, 1].max()); im = r.view(g_, d, (rng.uniform(-.25, .25), y, 0), rng.choice([.12, .25, .5]), True).astype(int); i = im[..., 0] + 256 * im[..., 1] + 65536 * im[..., 2]; seen += np.bincount(i.ravel(), minlength=len(F) + 1)[:len(F) + 1]
        import scipy.sparse as sp; from scipy.sparse.csgraph import connected_components as cc
        tm = trimesh.Trimesh(V, F, process=False); ad = tm.face_adjacency; ad = ad[tm.face_adjacency_angles < 1.35]; n = len(F); W = sp.coo_matrix((np.ones(2 * len(ad)), (np.r_[ad[:, 0], ad[:, 1]], np.r_[ad[:, 1], ad[:, 0]])), shape=(n, n)).tocsr()
        s_ = np.where(seen[1:] > 2, 1., -.25)
        for _ in range(25): s_ = .5 * s_ + .5 * (W @ s_) / np.maximum(np.asarray(W.sum(1)).ravel(), 1)
        k = np.flatnonzero(s_ > .1); _, lb = cc(W[k][:, k]); b = np.bincount(lb); keep = k[lb == b.argmax()]; print('vues', int((seen[1:] > 2).sum()), 'gardées', len(keep), 'sur', n)
        F = F[keep]; u, iv = np.unique(F, return_inverse=True); V = V[u]; F = iv.reshape(-1, 3); V, F = dec(V, F, 84000); X_, Y_ = pickle.load(open(S + '/build/tps_m.pkl', 'rb')); V = TPS(X_, Y_, np.full(len(X_), 2e-4))(V); out.append(dict(en='HRA:skin', fr='Peau', page='Peau', side=0, sys=T_, mat='', V=V, F=F, src='b'))
    # La peau passe toujours au-dessus des muscles
    sk = [x for x in out if x['en'] == 'HRA:skin'][0]; mv = np.concatenate([x['V'] for x in out if x['sys'] in (M_, B_)]); rng = np.random.default_rng(0); mv = mv[rng.choice(len(mv), 90000, False)]
    for k in range(3):
        tm = trimesh.Trimesh(sk['V'], sk['F'], process=False); vn = tm.vertex_normals; d, i = cKDTree(sk['V']).query(mv, 3); h_ = ((mv[:, None] - sk['V'][i]) * vn[i]).sum(-1).mean(1); bad = (h_ > -.0012) & (h_ < .008); print('peau', k, int(bad.sum()), round(h_[bad].max() * 1000, 1) if bad.any() else 0)
        if not bad.any(): break
        P = mv[bad]; push = np.minimum(h_[bad] + .0015, .003); dd, jj = cKDTree(P).query(sk['V'], 6, distance_upper_bound=.03); w = np.where(np.isfinite(dd), np.exp(-(np.where(np.isfinite(dd), dd, 1) / .012) ** 2), 0); a = np.r_[push, 0][np.minimum(jj, len(P))]
        sk['V'] = sk['V'] + vn * (a * w).max(1)[:, None]
    if not fem: tm = trimesh.Trimesh(sk['V'], sk['F'], process=False); trimesh.smoothing.filter_taubin(tm, iterations=10); sk['V'] = np.array(tm.vertices)
    return capped(out)
def strates(out):
    # Pelage : un muscle appartient à la strate où il devient visible de l'extérieur
    r = R(900, 900); mus = [x for x in out if x['sys'] == M_]; fasc = lambda x: x['mat'] in ('Fascia', 'Bursa') or re.search(r'fascia|retinac|iliotibial|bursa|sheath|septum', x['en'], re.I)
    cand = [x for x in mus if not fasc(x)]; bones = [x for x in out if x['sys'] == B_]
    for x in mus: x['str'] = 1 if fasc(x) and not re.search('bursa|sheath|septum', x['en'], re.I) else 4
    allV = np.concatenate([x['V'] for x in cand]); lo, hi = allV.min(0), allV.max(0); GB = [(r.mesh(x['V'], x['F']), (0, 0, 0)) for x in bones]
    for x in cand: x['g'] = r.mesh(x['V'], x['F'])
    dirs = [(np.sin(a), e, np.cos(a)) for a in np.arange(0, 6.28, np.pi / 5) for e in (-.45, .05, .5)]; tiles = [(lo[1] + .24 * k + .1) for k in range(int((hi[1] - lo[1]) / .24) + 1)]
    own = np.zeros(len(cand)); 
    def count(items):
        c = np.zeros(len(cand))
        for d in dirs:
            for y in tiles:
                for cx in (0,) if y > lo[1] + 1.45 else (-.2, .2):
                    im = r.view(items, d, (cx * d[2], y, -cx * d[0]), .24, True).astype(int); i = im[..., 0] + 256 * im[..., 1] - 1; i = i[i >= 0]; c += np.bincount(i, minlength=len(cand))[:len(cand)]
        return c
    col = lambda i: (((i + 1) % 256) / 255, ((i + 1) // 256) / 255, 0)
    for i, x in enumerate(cand):
        # Surface projetée moyenne : aire / 4 (formule de Cauchy), en pixels
        a = np.linalg.norm(np.cross(x['V'][x['F'][:, 1]] - x['V'][x['F'][:, 0]], x['V'][x['F'][:, 2]] - x['V'][x['F'][:, 0]]), axis=1).sum() / 2; own[i] = a / 4 / (.48 / 900) ** 2 * len(dirs)
    left = list(range(len(cand)))
    for lev in (2, 3):
        c = count(GB + [(cand[i]['g'], col(i)) for i in left]); fr = c / own; take = [i for i in left if fr[i] > (.30 if lev == 2 else .26)]
        nm = {cand[i]['en'] for i in take}; take = [i for i in left if cand[i]['en'] in nm]
        for i in take: cand[i]['str'] = lev
        left = [i for i in left if i not in set(take)]
        print('strate', lev, len(take), sorted(nm)[:12])
    print('profonds', len(left))
    for x in cand: del x['g']; x.setdefault('str', 4)
def normals(V, F):
    n = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]]); N = np.zeros_like(V)
    for k in range(3): np.add.at(N, F[:, k], n)
    return N / np.maximum(np.linalg.norm(N, axis=1), 1e-20)[:, None]
def split(V, F, ang=52):
    # Arêtes vives : sommets dédoublés par groupes de facettes d'orientation voisine
    fn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]]); a = np.linalg.norm(fn, axis=1); fn = fn / np.maximum(a, 1e-20)[:, None]; vn = normals(V, F); c = np.cos(np.radians(ang))
    bad = (fn[:, None] * vn[F]).sum(-1) < c; F = F.copy()
    if not bad.any(): return V, F, vn
    corners = np.argwhere(bad); key = {}; nv = []; nn = []; o = len(V)
    for f, k in corners:
        v = F[f, k]; q = (v,) + tuple(np.round(fn[f] * 1.6).astype(int))
        if q not in key: key[q] = o + len(nv); nv.append(V[v]); nn.append(np.zeros(3))
        nn[key[q] - o] += fn[f] * a[f]; F[f, k] = key[q]
    nn = np.array(nn); nn /= np.maximum(np.linalg.norm(nn, axis=1), 1e-20)[:, None]; return np.vstack([V, nv]), F, np.vstack([vn, nn])
def octa(n):
    n = n / np.maximum(np.abs(n).sum(1), 1e-20)[:, None]; x, y = n[:, 0].copy(), n[:, 1].copy(); m = n[:, 2] < 0
    x2 = (1 - np.abs(y)) * np.where(x >= 0, 1, -1); y2 = (1 - np.abs(x)) * np.where(y >= 0, 1, -1); x[m], y[m] = x2[m], y2[m]; return np.round(np.stack([x, y], 1) * 127).astype(np.int8)
def write(out, sex, wiki, trad):
    # Sommets et indices rangés par composante, en différences successives : bien plus compressible
    L = []; Q = []; O = []; Z_ = []; I = []; LX = []; TU = []; nv = 0; ni = 0
    ctr = np.array([-.007 if sex == 'f' else 0, min(x['V'][:, 1].min() for x in out if x['en'] == 'HRA:skin'), -.05 if sex == 'f' else 0])
    for x in sorted(out, key=lambda x: (x['sys'], x.get('str', 0), x['en'], x['side'])):
        V, F = x['V'] - ctr, x['F']; V, F, Nn = (V, F, x['N']) if 'N' in x else (V, F, normals(V, F)) if x['en'] == 'HRA:skin' else split(V, F)
        import meshoptimizer as mo
        F = F.astype(np.uint32); G_ = np.zeros_like(F.ravel()); mo.optimize_vertex_cache(G_, F.ravel().copy(), len(F) * 3, len(V)); F = G_.reshape(-1, 3).astype(np.int64)
        u, first = np.unique(F.ravel(), return_index=True); order = u[np.argsort(first)]; re_ = np.zeros(len(V), int); re_[order] = np.arange(len(order)); V, Nn, F = V[order], Nn[order], re_[F]
        if 'UV' in x: TU.append(x['UV'][order])
        if len(V) > 65535: raise SystemExit('trop de sommets ' + x['en'])
        # Deux versions allégées : mêmes sommets, moins de triangles ; e = écart en millimètres
        # (calculées sans tenir compte des arêtes vives, qui bloqueraient la simplification)
        lods = []; Vf = np.ascontiguousarray(V.astype(np.float32)); prev = len(F); _, iv = np.unique(Vf, axis=0, return_inverse=True); iv = iv.reshape(-1); rep = np.arange(len(V)); od = np.argsort(iv, kind='stable'); seen = {}
        for i in od:
            # deux faces d'une même lame se touchent parfois : on ne confond que les sommets orientés pareil
            for q in seen.setdefault(iv[i], []):
                if Nn[q] @ Nn[i] > .25: rep[i] = q; break
            else: seen[iv[i]].append(i)
        Fw = rep[F]; Fw = Fw[(Fw[:, 0] != Fw[:, 1]) & (Fw[:, 1] != Fw[:, 2]) & (Fw[:, 0] != Fw[:, 2])].astype(np.uint32)
        size = float(np.ptp(V, axis=0).max())
        if x.get('tex') == 1: Fw = F.astype(np.uint32)          # coutures de la texture respectées
        for ratio, lim in ((.25, .03), (.06, .12)):
            if prev < 60 or len(Fw) < 60 or x.get('tex', 0) > 1: break
            goal = max(24, int(len(F) * ratio)) * 3; best = None
            for sloppy in (False,) if x.get('tex') else (False, True):
                D = np.zeros(len(Fw) * 3, np.uint32); er = np.zeros(1, np.float32)
                m = mo.simplify_sloppy(D, Fw.ravel(), Vf, target_index_count=goal, target_error=lim, result_error=er) if sloppy else mo.simplify(D, Fw.ravel(), Vf, target_index_count=goal, target_error=lim, result_error=er, options=mo.SIMPLIFY_PRUNE)
                if m >= 24 and (best is None or m < best[1]): best = (D[:m].copy(), m, float(er[0]))
                if best and best[1] < goal * 1.6: break
            if not best or best[1] / 3 > prev * .7: break
            D, m, e_ = best; G_ = np.zeros_like(D); mo.optimize_vertex_cache(G_, D, m, len(V)); lods.append((G_.astype(np.int64), e_ * size * 1000)); prev = m // 3
        lo, hi = V.min(0), V.max(0); ext = np.maximum(hi - lo, 1e-6); Q.append(np.round((V - lo) / ext * 65535).astype(np.int64)); O.append(octa(Nn).astype(np.int64)); Z_.append(x['W'][cKDTree(x['V0'] - ctr).query(V)[1]] if x.get('W') is not None else np.zeros(len(V), np.uint8)); I.append(F.ravel().astype(np.int64))
        c = V - V.mean(0); w, U = np.linalg.eigh(c.T @ c); ax = U[:, 2]
        d = dict(e=x['en'], c=x['side'], s=x['sys'], m=x['mat'], o=nv, n=len(V), i=ni, t=len(F), lo=lo.round(5).tolist(), hi=(lo + ext).round(5).tolist(), ax=ax.round(3).tolist()); nv += len(V); ni += len(F) * 3
        if x.get('tex'): d['u'] = x['tex']
        LX.append((d, lods))
        if 'str' in x: d['k'] = x['str']
        L.append(d)
    # Indices allégés à la suite des autres, regroupés par niveau
    full = ni
    for k in (0, 1):
        for d, l in LX:
            if len(l) > k: d.setdefault('l', []).append([ni, len(l[k][0]) // 3, round(l[k][1], 3)]); I.append(l[k][0]); ni += len(l[k][0])
    print('niveaux', [sum(d['l'][k][1] for d, _ in LX if len(d.get('l', [])) > k) for k in (0, 1)])
    def zz(a): a = np.diff(a, prepend=0); a = ((a << 1) ^ (a >> 63)) & 0x1FFFF; return (a & 255).astype(np.uint8).tobytes(), ((a >> 8) & 255).astype(np.uint8).tobytes(), np.packbits((a >> 16).astype(np.uint8), bitorder='little').tobytes()
    Q, O, I = np.concatenate(Q), np.concatenate(O), np.concatenate(I); parts = []
    for k in range(3): parts += zz(Q[:, k])
    for k in range(2): parts.append(np.diff(O[:, k], prepend=0).astype(np.int8).tobytes())
    parts.append(np.diff(np.concatenate(Z_).astype(np.int64), prepend=0).astype(np.int8).tobytes())
    parts += zz(I)
    if TU:
        T = np.round(np.clip(np.concatenate(TU), 0, 1) * 65535).astype(np.int64)
        for k in range(2): parts += zz(T[:, k])
    h = json.dumps(L, ensure_ascii=False, separators=(',', ':')).encode(); raw = struct.pack('<4sIII', b'ANA6' if TU else b'ANA4', len(h), nv, ni) + h + b''.join(parts); z_ = gzip.compress(raw, 9); print(sex, len(L), 'structures', full // 3, 'triangles', nv, 'sommets', len(raw) / 1e6, '->', len(z_) / 1e6, 'Mo')
    open(f'{S}/build/{"femme" if sex == "f" else "homme"}.ana', 'wb').write(z_); return L
if __name__ == '__main__':
    A = {}
    for s in 'fm': A[s] = build(s); strates(A[s])
    pickle.dump(A, open(S + '/build/corps.pkl', 'wb'))
    for s in 'fm': write(A[s], s, None, None)
