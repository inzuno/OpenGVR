# Assemble le chat : systèmes, moitiés manquantes, zones, simplification, peau continue, couleurs. -> build/chat_a.pkl
import sys, pickle, re, os, numpy as np
S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
import fast_simplification, scipy.sparse as sp
from scipy.sparse.csgraph import connected_components as cc
from scipy.spatial import cKDTree
T_, M_, B_, J_, V_, NV, DG, RS, UR, RP, LY, EN = range(12)
PLAIN, FIBRE, BONY, HIDE, WET, PIPE, WHITE, FAT, FUR, HAIR, EYE = range(11)
SEC = ('Tendon', 'Cartilage', 'Teeth', 'Ligament', 'Black')
def propre(n):
    n = re.sub(r'\s*\((?:(?:Car|or|fe|ca|Ru|eq|bo|su|ov|cap|cu|un|[, ])+|Appareil digestif|Partie du corps|Régions)\)', '', n)
    n = re.sub(r'^Ganglions? ', lambda m: 'Glandes ' if 's ' in m[0] else 'Glande ', n) if re.search('labiaux|zygomatique|buccaux|molaires|palatins|linguaux|gustatifs|pharyngés|œsophage|oesophage', n) else n
    for a, b in (('Glandes labiaux', 'Glandes labiales'), ('Glandes buccaux ventraux', 'Glandes buccales ventrales'), ('Glandes palatins', 'Glandes palatines'), ('Glandes linguaux', 'Glandes linguales'), ('Glandes gustatifs', 'Glandes gustatives'), ('Glandes pharyngés', 'Glandes pharyngées'), ('diaphragmique', 'diaphragmatique'), (' ventrales caudales', ' ventrales caudales'), ('du/des doigt(s) de la main', 'des doigts de la main'), ('fléchisseur lat.', 'fléchisseur latéral')): n = n.replace(a, b)
    return n.strip()
def comp(V, F):
    q = np.round(V * 2e5).astype(int); _, ix, iv = np.unique(q, axis=0, return_index=True, return_inverse=True); V = V[ix]; F = iv.reshape(-1)[F]
    k = (F[:, 0] != F[:, 1]) & (F[:, 1] != F[:, 2]) & (F[:, 0] != F[:, 2]); return V, F[k], k
def dec(V, F, n):
    if len(F) <= n: return V, F
    c = V.mean(0); s = 1000.; v, f = fast_simplification.simplify(((V - c) * s).astype('f4'), F.astype('i4'), target_count=int(n), agg=5); return v / s + c, f.astype(np.int64)
def merge(L):
    V = []; F = []; W = []; o = 0
    for v, f, w in L: V.append(v); F.append(f + o); W.append(w); o += len(v)
    return np.concatenate(V), np.concatenate(F), np.concatenate(W)
def sysof(x):
    g, n, p = x['g'], x['fr'], ' '.join(x['par'])
    if g == 'Parties du corps': return T_
    if g == 'Fascias' or g == 'Myologie': return M_
    if g == 'Ostéologie': return T_ if n.startswith('Griffe') else B_
    if g == 'Arthrologie': return J_
    if g == 'Artères': return V_
    if g == 'Neurologie': return M_ if n.startswith('Muscle') else NV
    if re.search('onsil|Rate|Lymphon|Follicule', n): return LY
    if 'Système urinaire' in x['par']: return UR      # avant la reproduction : « urogénital » contient « génital »
    if 'Organes génitaux' in p or re.search("ovaire|Utérus|utérus|utérine", n): return RP
    if re.search('Système respiratoire', p) and not re.search('Uret|Urèt', n) or 'Nez' in n: return RS
    if re.search('Système urinaire', p): return UR
    if re.search('larynx|Trach|trach|Poumon|poumon', p + n) and not re.search('oesoph|œsoph|pharyn', n): return RS
    return DG
def look(x):
    s, n, m = x['sys'], x['fr'], x['mats'][0] if x['mats'] else ''
    h = lambda c, k: (c, k)
    if s == T_:
        if m == 'Poils': return h(0x4A3E36 if n == 'Cils' else 0xE8E4DC, HAIR)
        if n.startswith('Griffe'): return h(0xE6D8C4, WET)
        return h(0x8A5A54, HIDE) if m == 'Coussinet' else h(0xD8A998, FUR)
    if s == M_:
        if m == 'Fat': return h(0xE8C878, FAT)
        if m == 'Bursa' or 'Bourse' in n: return h(0x9FC8DC, WET)
        if m in ('Tendon', 'Fascia', 'Ligament', 'Articular capsule') or re.search('^(Gaine|Rétinac|Aponév|Fascia|Tendon)', n): return h(0xDDD3C2, WHITE)
        return h(0xBFD2DA, WHITE) if m == 'Cartilage' else h(0xAE382E, FIBRE)
    if s == B_:
        if re.search('[Ii]ncisive|Canine|molaire|Dent |[Dd]entaire|Dentine|dent$', n): return h(0xF4F0E6, WET)
        if 'Pulpe' in n: return h(0xC05048, WET)
        return h(0xBFD2DA, WHITE) if m == 'Cartilage' else h(0xE4D8BA, BONY)
    if s == J_: return h(0xAFCBD8, WHITE) if m == 'Cartilage' else h(0xE8C878, FAT) if m == 'Fat' else h(0xD8D2BE, WHITE)
    if s == V_: return h(0xEEDCC8, WHITE) if 'Valve' in n else h(0x9C2C2A if 'droit' not in n else 0x8A3034, FIBRE)
    if s == NV:
        if 'Bulbe' in n: return h(0xF0ECE4, EYE)
        if 'encéphale' in n or 'Cervelet' in n: return h(0xD9A39A, WET)
        if 'Faux' in n: return h(0xCFC4B4, WHITE)
        return h(0xBCD0DA, WHITE) if 'artilage' in n or 'Conque' in n else h(0xE4D8BA, BONY)
    R = [('poumon|Poumon', 0xDC8E8E, WET), ('Cartilage|Epiglotte', 0xBCD0DA, WHITE), ('Trachée|bronch', 0xE6C2B4, WET), ('[Mm]uscle|[Ss]phincter|Fibres', 0xB0443A, FIBRE), ('Cavité nasale', 0xD88880, WET), ('Nez', 0x9A5E58, HIDE), ('Rein', 0x8E3A30, WET), ('Uret|Urèt|Vessie', 0xE0BE96, WET), ('Lobe|Foie', 0x8E3A2C, WET), ('Vésicule', 0x5E8A3A, WET), ('Pancréas', 0xE2B878, WET),
         ('Ligament|Raphé|Septum|Aponév|Fascia|Tendon', 0xE0D4C0, WHITE), ('Estomac', 0xD98878, WET), ('Gros|Caecum', 0xC98A70, WET), ('Duod|Jéju|Ilé', 0xE0A08A, WET), ('Glande|Condui|canal|Ganglion|Papille par', 0xE0AE7C, WET), ('Ovaire', 0xF0DCC8, WET), ('Utér|utér', 0xD87C84, WET), ('Rate', 0x7A2A3A, WET), ('onsil', 0xD07A70, WET), ('adipeux', 0xE8C878, FAT), ('', 0xCF6A66, WET)]
    for r, c, k in R:
        if re.search(r, n): return h(c, k)
DROP = re.compile(r'^(Capsule tonsillaire|Follicule|Fossules|Cryptes|Ligne terminale|Ouverture c|Cavité coronale|Corne de la cavité|Canal de la racine|Pulpe|Dentine|Graisse extrapér|Grand diam|Muscle rotateur$)')
def cap(x):
    n = x['fr']
    if x['kind'] == HAIR: return {'Tragi': 9000, 'Cils': 1500, 'Vibrisses': 7104}.get(n, 5000)
    if n.startswith('Télenc'): return 24000
    if 'Cervelet' in n: return 12000
    if 'Bulbe' in n: return 7000
    if x['g'] == 'Artères': return 9000
    if n in ('Diaphragme', 'Mandibule', 'Os frontal', 'Os maxillaire', 'Estomac') or n.startswith(('Jéj', 'Ilé', 'Gros')): return 9000
    if n.startswith(('Lobe', 'Rate', 'Rein', 'Duo', 'Cartilages tr', 'Pharynx', 'Os ', 'Vertèbre', 'Sacrum')): return 5200
    return 4200
def main():
    L = pickle.load(open(S + '/build/chat_tri.pkl', 'rb')); out = []; skin = []
    for x in L:
        x['fr'] = propre(x['fr']); n = x['fr']
        if DROP.search(n) or re.search('Ganglions de l|Glandes de l', n) and len(x['F']) > 1e5: continue
        if n == 'Lymphonoeuds [Noeuds lymphatiques]': n = x['fr'] = 'Tonsille palatine'; x['id'] = '2911'
        V, F, k = comp(x['V'], x['F']); mi = x['mi'][k]
        if len(F) < 12: continue
        x['sys'] = sysof(x); x['rgb'], x['kind'] = look(x)
        # Zone secondaire : tendon d'un muscle, cartilage d'un os, iris d'un œil
        ms = x['mats']; prim = ms[0] if ms else ''; sec = np.array([m in SEC and i > 0 for i, m in enumerate(ms)] or [False]); W = np.zeros(len(V), np.uint8)
        if x['sys'] == B_: sec = np.array([m == 'Cartilage' and prim != 'Cartilage' or m == 'Teeth' and prim != 'Teeth' for m in ms] or [False])
        f2 = sec[np.minimum(mi, len(sec) - 1)]
        teeth = np.array([m == 'Teeth' for m in ms] or [False])[np.minimum(mi, max(0, len(ms) - 1))] if x['sys'] == B_ and x['kind'] == BONY else np.zeros(len(F), bool)
        x['V0'], x['F0'], x['f2'] = V, F, f2; x['V'], x['F'] = V, F
        cx = V[:, 0].mean(); head = V[:, 2].mean() > .165
        if x['side'] or cx > .008 and x['suf'] == '' and False: x['side'] = 1 if cx > 0 else 2
        out.append(x)
    # Côtés et moitiés manquantes
    from collections import defaultdict
    G = defaultdict(list)
    for x in out: G[x['fr'], x['id']].append(x)
    add = []
    for k, v in G.items():
        for x in v:
            cx = x['V'][:, 0].mean(); lo, hi = x['V'][:, 0].min(), x['V'][:, 0].max(); head = x['V'][:, 2].mean() > .165 and x['V'][:, 1].mean() > .1
            if x['side'] == 0 and len(v) > 1 and abs(cx) > .0015: x['side'] = 1 if cx > 0 else 2
            elif x['side'] == 0 and (head or x['fr'].startswith(('Vessie', 'Urètre'))) and abs(cx) > .0008 and len(v) == 1 and lo * hi > -(.0025 * max(abs(lo), abs(hi))):
                Vm = x['V'] * [-1, 1, 1]; Fm = x['F'][:, ::-1]
                if min(abs(lo), abs(hi)) < .0009:
                    V, F, _ = comp(np.vstack([x['V'], Vm]), np.vstack([x['F'], Fm + len(Vm)])); x['f2'] = np.r_[x['f2'], x['f2']] ; x['V0'] = np.vstack([x['V0'], Vm]); x['F0'] = np.vstack([x['F0'], x['F0'][:, ::-1] + len(Vm)]); x['V'], x['F'] = V, F
                else:
                    y = dict(x); y['V'] = Vm; y['F'] = Fm; y['V0'] = x['V0'] * [-1, 1, 1]; y['F0'] = x['F0'][:, ::-1]; x['side'] = 1 if cx > 0 else 2; y['side'] = 3 - x['side']; add.append(y); print('miroir', x['fr'])
            elif x['side'] == 0 and abs(cx) > .012 and x['g'] in ('Ostéologie', 'Arthrologie') and len(x['par']) and not x['fr'].startswith('Vert') and 'supra' not in x['fr']: x['side'] = 1 if cx > 0 else 2
    out += add
    # Même nom, même côté : une seule structure
    H = defaultdict(list)
    for x in out: H[x['id'], x['fr'], x['side'], x['kind']].append(x)
    out = []
    for v in H.values():
        x = v[0]
        if len(v) > 1:
            x['V'], x['F'], _ = merge([(y['V'], y['F'], np.zeros(1)) for y in v]); o = 0; A = []; 
            for y in v: A.append(y['F0'] + o); o += len(y['V0'])
            x['V0'] = np.concatenate([y['V0'] for y in v]); x['F0'] = np.concatenate(A); x['f2'] = np.concatenate([y['f2'] for y in v])
        out.append(x)
    # Peau : soudée d'une région à l'autre, simplifiée d'un bloc, puis rendue à chaque région
    sk = [x for x in out if x['kind'] == FUR]; out = [x for x in out if x['kind'] != FUR]
    from chat_peau import exterieur
    for x, k in zip(sk, exterieur([(x['V'], x['F']) for x in sk])): x['F'] = x['F'][k]
    V = np.concatenate([x['V'] for x in sk]); o = np.cumsum([0] + [len(x['V']) for x in sk]); F = np.concatenate([x['F'] + o[i] for i, x in enumerate(sk)]); lab = np.concatenate([np.full(len(x['F']), i) for i, x in enumerate(sk)])
    d = cKDTree(V).query_pairs(1.2e-4, output_type='ndarray'); n = len(V); _, lb = cc(sp.coo_matrix((np.ones(len(d)), (d[:, 0], d[:, 1])), shape=(n, n)), directed=False); m = lb.max() + 1; cnt = np.bincount(lb); Vw = np.stack([np.bincount(lb, V[:, k]) / cnt for k in range(3)], 1); Fw = lb[F]; k = (Fw[:, 0] != Fw[:, 1]) & (Fw[:, 1] != Fw[:, 2]) & (Fw[:, 0] != Fw[:, 2]); Fw = Fw[k]; lab = lab[k]
    print('peau soudée', n, '->', m, len(Fw)); cen = cKDTree(Vw[Fw].mean(1)); Vs, Fs = dec(Vw, Fw, 120000); _, near = cen.query(Vs[Fs].mean(1)); ls = lab[near]
    fn = np.cross(Vs[Fs[:, 1]] - Vs[Fs[:, 0]], Vs[Fs[:, 2]] - Vs[Fs[:, 0]]); N = np.zeros_like(Vs)
    for q in range(3): np.add.at(N, Fs[:, q], fn)
    N /= np.maximum(np.linalg.norm(N, axis=1), 1e-20)[:, None]
    for i, x in enumerate(sk):
        f = Fs[ls == i]
        if len(f) < 4: continue
        u, iv = np.unique(f, return_inverse=True); x['V'] = Vs[u]; x['F'] = iv.reshape(-1, 3); x['N'] = N[u]; x['W'] = np.zeros(len(u), np.uint8); x['final'] = 1; out.append(x)
    for x in out:
        if x.get('final'): continue
        n = len(x['F']); c = cap(x); t = min(c, 900 + (n - 900) * .3) if n > 900 else n
        if x['kind'] == HAIR: t = c
        x['V'], x['F'] = dec(x['V'], x['F'], t)
        # Zones reportées par proximité
        W = np.zeros(len(x['V']), np.uint8)
        if x['f2'].any() and not x['f2'].all():
            C = x['V0'][x['F0']].mean(1); d1 = cKDTree(C[x['f2']]).query(x['V'])[0]; d0 = cKDTree(C[~x['f2']]).query(x['V'])[0]; W = np.round(255 * np.clip(.5 + (d0 - d1) / (d0 + d1 + 1e-9) * 1.2, 0, 1)).astype(np.uint8)
        x['W'] = W
    for x in out:
        for k in ('V0', 'F0', 'f2', 'mi'): x.pop(k, None)
    print(len(out), 'structures', sum(len(x['F']) for x in out), 'triangles'); import collections; print(collections.Counter(x['sys'] for x in out)); pickle.dump(out, open(S + '/build/chat_a.pkl', 'wb'))
if __name__ == '__main__': main()
