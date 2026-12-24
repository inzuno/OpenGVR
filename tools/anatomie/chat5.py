# Strates musculaires, pelage (longueur, extrémités), écriture de chat.ana (longueurs multipliées par U).
import sys, os, re, json, struct, gzip, pickle, numpy as np
S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
from chat3 import *
from etape4 import split, normals, octa
from rendu import R
import meshoptimizer as mo
U = 3.2
CAGE, GREAT, COVER, CENTRAL, KEEP, DEHORS, SCHEMA = 1, 2, 4, 8, 32, 64, 128
def strates(out):
    r = R(900, 900); mus = [x for x in out if x['sys'] == M_]; thin = lambda x: x['g'] == 'Fascias' or x['mats'][:1] in (['Fascia'], ['Fat']) or 'Muscles cutanés' in x['par'] or x['fr'].startswith(('Platysma', 'Muscle cutané'))
    cand = []
    for x in mus:
        if thin(x): x['str'] = 1
        elif x['mats'][:1] == ['Bursa'] or re.search('^(Gaine|Bourse|Capsule)', x['fr']): x['str'] = 4
        else: cand.append(x)
    GB = [(r.mesh(x['V'], x['F']), (0, 0, 0)) for x in out if x['sys'] == B_]
    for x in cand: x['gl'] = r.mesh(x['V'], x['F'])
    rng = np.random.default_rng(3); allV = np.concatenate([x['V'] for x in cand]); D = [(rng.normal(size=3), allV[rng.integers(len(allV))]) for _ in range(150)]; h = .05
    own = np.array([np.linalg.norm(np.cross(x['V'][x['F'][:, 1]] - x['V'][x['F'][:, 0]], x['V'][x['F'][:, 2]] - x['V'][x['F'][:, 0]]), axis=1).sum() / 8 for x in cand])
    col = lambda i: (((i + 1) % 256) / 255, ((i + 1) // 256) / 255, 0); left = list(range(len(cand)))
    # Part visible : pixels vus rapportés aux pixels vus si la structure était seule (mêmes vues)
    def count(ids, bones=True):
        c = np.zeros(len(cand)); it = (GB if bones else []) + [(cand[i]['gl'], col(i)) for i in ids]
        for d, o in D:
            im = r.view(it, d, o, h, True).astype(int); i = im[..., 0] + 256 * im[..., 1] - 1; c += np.bincount(i[i >= 0], minlength=len(cand))[:len(cand)]
        return c
    alone = np.zeros(len(cand))
    for i in left: 
        for d, o in D[::3]: alone[i] += 0 if np.linalg.norm(cand[i]['V'].mean(0) - o) > .12 else (r.view([(cand[i]['gl'], (1, 1, 1))], d, o, h, True)[..., 0] > 0).sum() * 3
    for lev in (2, 3):
        fr = count(left) / np.maximum(alone, 60); nm = {cand[i]['fr'] for i in left if fr[i] > (.36 if lev == 2 else .3)}
        for i in left:
            if cand[i]['fr'] in nm: cand[i]['str'] = lev
        left = [i for i in left if cand[i]['fr'] not in nm]; print('strate', lev, len(nm), sorted(nm)[:14])
    print('profonds', len(left))
    for x in cand: del x['gl']; x.setdefault('str', 4)
def pelage(out):
    sk = [x for x in out if x['kind'] == FUR]; LEN = [(r'narine', 0), ('palpébrale', .26), ('labiale|mentonn', .22), ('nasale', .16), ('auriculaire$', .3), ('infra-orbit|maxillaire$|buccale', .4), ('frontale|supra-orb|temporale|zygom|articulation temporo|massét', .5), ('pariétale|occipitale|mandibulaire|parotid|rétro', .8), ('phalange|doigts|interphal|métacarpoph|métatarsoph|du pied', .28), ('métacarpienne|métatars|carpienne|tarse|calcané', .34), ("avant-bras|jambe", .5), ('coude|olécr|genou|patell|poplit', .7), ('queue$', 1.35), ('racine de la queue|cluniale', 1.25), ('cou$|trachéale|sterno|brachioc|préscap|pectorales|pharyng|infrahy', 1.2), ('mammaire|xipho|inguinale|sternale|hypoch|abdominale', 1.1), ('anale|uro', .3), ('', 1.)]
    PT = [('auriculaire$', 1), ('narine|labiale|nasale|palpéb|infra-orb|mentonn', 1), ('maxillaire$|buccale|frontale|supra-orb|zygom', .7), ('queue$', 1), ('phalange|doigts|interphal|métacarp|métatars|carpienne|tarse|calcané|du pied', 1), ('avant-bras|jambe', .55), ('racine de la queue', .45), ('', 0)]
    V = np.concatenate([x['V'] for x in sk]); N = np.concatenate([x['N'] for x in sk]); a = []; b = []
    for x in sk:
        n = x['fr']; l = next(v for r_, v in LEN if re.search(r_, n)); q = next(v for r_, v in PT if re.search(r_, n)); L = np.full(len(x['V']), l, float); Q = np.full(len(x['V']), q, float)
        if n.endswith('auriculaire'):
            side = 1 if x['side'] == 1 else -1; inn = ((x['N'] @ np.array([side * .35, -.05, .93])) > .35) & (x['V'][:, 1] > .273) & (np.abs(x['V'][:, 0]) > .027); L[inn] = .04
            # bord du pavillon et avant de sa base : poil ras
            out_ = cKDTree(x['V'][~inn]).query(x['V'])[0]; L[inn & (out_ < .0035)] = .14
        a.append(L); b.append(Q)
    a, b = np.concatenate(a), np.concatenate(b); t = cKDTree(V); d, i = t.query(V, 9)
    nul = np.linalg.norm(N, axis=1) < .5; print('normales nulles', int(nul.sum())); M = N[i].sum(1); N = np.where(nul[:, None], M / np.maximum(np.linalg.norm(M, axis=1), 1e-9)[:, None], N); q = 0
    for x in sk: x['N'] = N[q:q + len(x['V'])]; q += len(x['V'])
    ok = (N[i] * N[:, None]).sum(-1) > .3; ok[np.arange(len(V)), 0] = True; w = ok * np.exp(-(d / .004) ** 2); w = np.maximum(w, 0); w[:, 0] = np.maximum(w[:, 0], 1e-6); w /= w.sum(1)[:, None]; fixed = a < .05
    for k in range(14):
        a2 = (a[i] * w).sum(1); a = np.where(fixed, a, a2); b = (b[i] * w).sum(1)
    o = 0
    for x in sk: n = len(x['V']); x['W'] = np.round(np.clip(a[o:o + n] / 1.5, 0, 1) * 255).astype(np.uint8); x['Z2'] = np.round(np.clip(b[o:o + n], 0, 1) * 255).astype(np.uint8); o += n
def drapeaux(x):
    n, s = x['fr'], x['sys']; g = 0
    if s == B_ and re.search('côte|ternèbre|sternal|xipho|Scapula|Clavicule|frontal|pariétal|occipital|temporal|coxal|sphénoïde|ethmoïde|maxillaire|Mandibule|zygomatique|nasal|squameuse|manubrium|interpariétal|incisif|palatin|lacrymal|tympanique', n): g |= CAGE
    if s == V_ and (x['g'] == 'Artères' or re.search('^Aorte|cave|pulmonaire|brachiocéphal', n)): g |= GREAT
    if s in (DG, RS) and re.search('falciforme|coronaire', n): g |= COVER
    if s == NV and (x['g'] == 'Neurologie' or re.search('Moelle|Tronc', n)): g |= CENTRAL
    if n.startswith('Griffe'): g |= KEEP
    if n.startswith(('Bulbe', 'Nez externe')): g |= DEHORS
    if x.get('tr'): g |= SCHEMA
    return g
def write(out, path, prefixe='CHAT:'):
    L = []; Q = []; O = []; Z_ = []; Y_ = []; I = []; LX = []; nv = ni = 0; y0 = min(x['V'][:, 1].min() for x in out)
    for x in sorted(out, key=lambda x: (x['sys'], x['kind'], x.get('str', 0), x['fr'], x['side'])):
        V = (x['V'] - [0, y0, 0]) * U; F = x['F']; W = x['W']; Z2 = x.get('Z2', np.zeros(len(V), np.uint8)); fur = x['kind'] == FUR
        if fur: Nn = x['N']
        else:
            n0 = len(V); V2, F, Nn = split(V, F); k = cKDTree(V).query(V2[n0:])[1] if len(V2) > n0 else np.zeros(0, int); W = np.r_[W, W[k]]; Z2 = np.r_[Z2, Z2[k]]; V = V2
        F = F.astype(np.uint32); G_ = np.zeros_like(F.ravel()); mo.optimize_vertex_cache(G_, F.ravel().copy(), len(F) * 3, len(V)); F = G_.reshape(-1, 3).astype(np.int64)
        u, first = np.unique(F.ravel(), return_index=True); order = u[np.argsort(first)]; re_ = np.zeros(len(V), int); re_[order] = np.arange(len(order)); V, Nn, W, Z2, F = V[order], Nn[order], W[order], Z2[order], re_[F]
        if len(V) > 65535: raise SystemExit('trop de sommets ' + x['fr'])
        lods = []; Vf = np.ascontiguousarray(V.astype(np.float32)); prev = len(F); size = float(np.ptp(V, axis=0).max())
        if fur: Fw = F.astype(np.uint32)
        else:
            _, iv = np.unique(Vf, axis=0, return_inverse=True); iv = iv.reshape(-1); rep = np.arange(len(V)); od = np.argsort(iv, kind='stable'); seen = {}
            for i in od:
                for q in seen.setdefault(iv[i], []):
                    if Nn[q] @ Nn[i] > .25: rep[i] = q; break
                else: seen[iv[i]].append(i)
            Fw = rep[F]; Fw = Fw[(Fw[:, 0] != Fw[:, 1]) & (Fw[:, 1] != Fw[:, 2]) & (Fw[:, 0] != Fw[:, 2])].astype(np.uint32)
        for ratio, lim in ((.3, .02), (.1, .06)) if fur else ((.25, .03), (.06, .12)):
            if prev < 60 or len(Fw) < 60 or x['kind'] in (HAIR, EYE): break
            goal = max(24, int(len(F) * ratio)) * 3; best = None
            for sloppy in (False,) if fur else (False, True):
                D = np.zeros(len(Fw) * 3, np.uint32); er = np.zeros(1, np.float32)
                m = mo.simplify_sloppy(D, Fw.ravel(), Vf, target_index_count=goal, target_error=lim, result_error=er) if sloppy else mo.simplify(D, Fw.ravel(), Vf, target_index_count=goal, target_error=lim, result_error=er, options=mo.SIMPLIFY_LOCK_BORDER if fur else mo.SIMPLIFY_PRUNE)
                if m >= 24 and (best is None or m < best[1]): best = (D[:m].copy(), m, float(er[0]))
                if best and best[1] < goal * 1.6: break
            if not best or best[1] / 3 > prev * .75: break
            D, m, e_ = best; G_ = np.zeros_like(D); mo.optimize_vertex_cache(G_, D, m, len(V)); lods.append((G_.astype(np.int64), e_ * size * 1000)); prev = m // 3
        lo, hi = V.min(0), V.max(0); ext = np.maximum(hi - lo, 1e-6); Q.append(np.round((V - lo) / ext * 65535).astype(np.int64)); O.append(octa(Nn).astype(np.int64)); Z_.append(W); Y_.append(Z2); I.append(F.ravel().astype(np.int64))
        c = V - V.mean(0); w, E = np.linalg.eigh(c.T @ c)
        ax = E[:, 2]
        if x['kind'] == EYE: q = V[W > 140].mean(0) - (lo + hi) / 2; ax = q / np.linalg.norm(q); print('œil', x['side'], ax.round(3), np.degrees(np.arccos(np.clip(((V[W > 140] - (lo + hi) / 2) / np.linalg.norm(V[W > 140] - (lo + hi) / 2, axis=1)[:, None]) @ ax, -1, 1))).max())
        d = dict(e=prefixe + x['id'], c=x['side'], s=x['sys'], m=x['mats'][0] if x['mats'] else '', o=nv, n=len(V), i=ni, t=len(F), lo=lo.round(5).tolist(), hi=(lo + ext).round(5).tolist(), ax=ax.round(3).tolist(), q=x['rgb'], h=x['kind'], g=drapeaux(x)); nv += len(V); ni += len(F) * 3
        if 'str' in x: d['k'] = x['str']
        LX.append((d, lods)); L.append(d)
    full = ni
    for k in (0, 1):
        for d, l in LX:
            if len(l) > k: d.setdefault('l', []).append([ni, len(l[k][0]) // 3, round(l[k][1], 3)]); I.append(l[k][0]); ni += len(l[k][0])
    print('niveaux', [sum(d['l'][k][1] for d, _ in LX if len(d.get('l', [])) > k) for k in (0, 1)])
    def zz(a): a = np.diff(a, prepend=0); a = ((a << 1) ^ (a >> 63)) & 0x1FFFF; return (a & 255).astype(np.uint8).tobytes(), ((a >> 8) & 255).astype(np.uint8).tobytes(), np.packbits((a >> 16).astype(np.uint8), bitorder='little').tobytes()
    Q, O, I = np.concatenate(Q), np.concatenate(O), np.concatenate(I); parts = []
    for k in range(3): parts += zz(Q[:, k])
    for k in range(2): parts.append(np.diff(O[:, k], prepend=0).astype(np.int8).tobytes())
    for z in (Z_, Y_): parts.append(np.diff(np.concatenate(z).astype(np.int64), prepend=0).astype(np.int8).tobytes())
    parts += zz(I); h = json.dumps(L, ensure_ascii=False, separators=(',', ':')).encode(); raw = struct.pack('<4sIII', b'ANA5', len(h), nv, ni) + h + b''.join(parts); z_ = gzip.compress(raw, 9)
    print(len(L), 'structures', full // 3, 'triangles', nv, 'sommets', len(z_) / 1e6, 'Mo'); open(path, 'wb').write(z_)
if __name__ == '__main__':
    A = pickle.load(open(S + '/build/chat_b.pkl', 'rb')); 
    if '-r' in sys.argv: A = pickle.load(open(S + '/build/chat_c.pkl', 'rb'))
    else: A = [x for x in A if x['fr'] != 'Cils']; strates(A); pelage(A); pickle.dump(A, open(S + '/build/chat_c.pkl', 'wb'))
    write(A, S + '/build/chat.ana')
