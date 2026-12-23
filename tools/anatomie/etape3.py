# Adapte le modèle masculin Z-Anatomy (os, muscles, vaisseaux, nerfs) au corps féminin HRA.
import sys, pickle, re, numpy as np
S = '/home/inzuno/dev/anatomie-src'; sys.path.insert(0, S + '/outils')
from deforme import *; import trimesh
z = pickle.load(open(S + '/build/z_e.pkl', 'rb')); f = pickle.load(open(S + '/build/hf_e.pkl', 'rb'))
Z = {}
for x in z: Z.setdefault(x[1], x[4])
H = {x[0]: x[3] for x in f}; hp = {x[0]: x[1] for x in f}
U = lambda d, ns: np.concatenate([d[n] for n in ns])
under = lambda k: U(H, [n for n in H if any(k in p for p in hp[n])])
X, Y, W = [], [], []
def pair(a, b, n, w=1e-4, name=''):
    M, e = icp(a, b); p = sample(a, n); X.append(p); Y.append(p @ M[:, :3].T + M[:, 3]); W.append(np.full(len(p), w)); print(f'{name:28s} écart {e*1000:.1f} mm  éch {np.linalg.svd(M[:, :3])[1].round(2)}')
def pts(a, b, w=1e-5): X.append(np.array(a, float)); Y.append(np.array(b, float)); W.append(np.full(len(a), w))
for i in range(1, 8): pair(Z['Atlas (C1)' if i == 1 else 'Axis (C2)' if i == 2 else f'Vertebra C{i}'], H[f'VH_F_cervical_vertebra_{i}'], 8, name=f'C{i}')
for i in range(1, 13): pair(Z[f'Vertebra T{i}'], H[f'VH_F_thoracic_vertebra_{i}'], 8, name=f'T{i}')
L = [H[f'VH_F_lumbar_vertebra_{i}'] for i in range(1, 7)]
# Le sujet a six lombaires : les cinq du modèle sont réparties sur la même hauteur
tgt = {1: L[0], 2: L[1], 4: L[4], 5: L[5]}
for i, t in tgt.items(): pair(Z[f'Vertebra L{i}'], t, 8, name=f'L{i}')
for s, q in (('l', 'L'), ('r', 'R')):
    hb = Z['Hip bone.' + s]; pair(hb[hb[:, 1] > Z['Femur.' + s][:, 1].max() - .022], H[f'VH_F_ilium_compact_bone_{q}'], 34, name='aile iliaque ' + s)
    for a, b, n in (('Femur', 'femur', 34), ('Tibia', 'tibia', 26), ('Fibula', 'fibula', 12), ('Patella', 'patella', 6)): pair(Z[a + '.' + s], H[f'VH_F_{b}_{q}'], n, name=a + s)
pair(Z['Sacrum'], H['VH_F_sacrum'], 14, name='sacrum'); pair(Z['Coccyx'], H['VH_F_coccyx'], 4, name='coccyx')
pair(np.vstack([Z['Body of sternum']]), H['VH_F_sternum'], 10, name='sternum'); pair(Z['Manubrium of sternum'], H['VH_F_manubrium'], 8, name='manubrium')
lung = lambda s: [n for n in Z if re.search(r'lobe of ' + s + ' lung$', n)]
pair(U(Z, lung('left')), under('VH_F_left_lungs_L'), 34, 3e-4, 'poumon g'); pair(U(Z, lung('right')), under('VH_F_lungs_R'), 34, 3e-4, 'poumon d')
br = re.compile('gyr|cuneus|lobul|pole|hippocamp|cerebell|White matter of tel')
for s, q in (('l', 'L'), ('r', 'R')): pair(Z['White matter of telencephalon.' + s], H[f'Allen_white_matter_of_forebrain_' + ('R' if q == 'L' else 'L')], 26, 2e-4, 'cerveau ' + s)
for s, q in (('l', 'L'), ('r', 'R')): pair(Z['Sclera.' + s], H[f'VH_F_sclera_{q}'], 8, name='oeil ' + s)
hz = [n for n in Z if n in ('Left atrium', 'Right atrium', 'Left ventricle', 'Right ventricle')]
pair(U(Z, hz), under('VH_F_cardiac_chamber'), 18, 5e-4, 'coeur')
lz = [n for n in Z if 'segment of liver' in n]; pair(U(Z, lz), H['VH_F_capsule_of_the_liver'], 16, 1e-3, 'foie')
for a, b in (('Thyroid cartilage', 'VH_F_thyroid_cartilage'), ('Cricoid cartilage', 'VH_F_cricoid_cartilage')):
    if a in Z: pair(Z[a], H[b], 6, name=a)
pair(Z['Trachea'], H['VH_F_trachea'], 8, name='trachée')
tz = [n for n in Z if re.search(r'(incisor|canine|molar|premolar) tooth', n)]
print('dents', len(tz), tz[:4])
low, up = [n for n in tz if re.search('lower|mandib', n, re.I)], [n for n in tz if re.search('upper|maxil', n, re.I)]
if low: pair(U(Z, low), H['VH_F_set_of_lower_jaw_teeth'], 10, name='dents bas'); pair(U(Z, up), H['VH_F_set_of_upper_jaw_teeth'], 10, name='dents haut')
skin = [x for x in f if x[0] == 'VH_F_skin'][0]; sm = trimesh.Trimesh(skin[3], skin[4], process=False); ray = trimesh.ray.ray_triangle.RayMeshIntersector(sm)
def midz(x, y):
    l = ray.intersects_location([[x, y, 1.]], [[0, 0, -1.]], multiple_hits=True)[0]; q = np.sort(l[:, 2])[::-1]; return (q[0] + q[1]) / 2
bones = np.concatenate([x[4] for x in z if x[0] == 'skeletal'])
def zb(x, y, r=.006):
    s = np.sign(x); m = np.hypot(bones[:, 0] - x, bones[:, 1] - y) < r; return bones[m, 2].mean()
hand = {'pouce': ((.3328, .768), (.458, .070)), 'index': ((.318, .710), (.473, -.012)), 'majeur': ((.2868, .7012), (.447, -.047)), 'annulaire': ((.258, .7124), (.416, -.061)), 'auric': ((.2292, .7248), (.381, -.040)),
        'mp1': ((.3132, .816), (.416, .092)), 'mp2': ((.2948, .774), (.425, .035)), 'mp3': ((.2748, .780), (.409, .027)), 'mp4': ((.2548, .782), (.392, .015)), 'mp5': ((.2368, .780), (.377, .010)),
        'poignet r': ((.276, .864), (.366, .108)), 'poignet u': ((.246, .862), (.340, .100))}
tip = {'pouce', 'index', 'majeur', 'annulaire', 'auric'}
for sg in (1, -1):
    a, b = [], []
    for n, ((x0, y0), (x1, y1)) in hand.items():
        xz = x0 * sg; xs = x1 if sg > 0 else -x1 - .013
        if n in tip:   # la pulpe dépasse l'os de 4 mm
            m = hand[{'pouce': 'mp1', 'index': 'mp2', 'majeur': 'mp3', 'annulaire': 'mp4', 'auric': 'mp5'}[n]][1]; d = np.array([x1 - m[0], y1 - m[1]]); d /= np.linalg.norm(d); xs -= sg * d[0] * .005; y1 -= d[1] * .005
        a.append((xz, y0, zb(xz, y0))); b.append((xs, y1, midz(xs, y1)))
    # Bras : épaule, coude, ligne médiane de l'avant-bras
    s = 'l' if sg > 0 else 'r'; hu, ra, ul = Z['Humerus.' + s], Z['Radius.' + s], Z['Ulna.' + s]
    top = hu[hu[:, 1] > hu[:, 1].max() - .035].mean(0); bot = hu[hu[:, 1] < hu[:, 1].min() + .02].mean(0); wz = (np.array(a[-1]) + a[-2]) / 2; wf = (np.array(b[-1]) + b[-2]) / 2
    ys = .525; hit = [ray.intersects_location([[sg * .6, ys, zz]], [[-sg, 0, 0]], multiple_hits=False)[0] for zz in np.arange(-.14, 0, .01)]; hit = np.array([h[0] for h in hit if len(h)])
    lat = hit[np.argmax(hit[:, 0] * sg)]; sh = np.array([lat[0] - sg * .042, ys, lat[2]]); a.append(top); b.append(sh)
    t = np.linalg.norm(top - bot) / (np.linalg.norm(top - bot) + np.linalg.norm(bot - wz))
    def axis(p, c):   # recentre un point sur l'axe du bras : section de la peau perpendiculaire à c
        for _ in range(3):
            sec = sm.section(plane_origin=p, plane_normal=c)
            if sec is None: return p
            loops = [np.array(sec.vertices)[e.points] for e in sec.entities]; g = min(loops, key=lambda q: np.linalg.norm((q.max(0) + q.min(0)) / 2 - p)); p = p * .3 + (g.max(0) + g.min(0)) / 2 * .7
        return p
    el = axis(sh + (wf - sh) * t, wf - sh); a.append(bot); b.append(el); print('épaule', sh.round(3), 'coude', el.round(3), 'poignet', wf.round(3), 'z:', top.round(3), bot.round(3), wz.round(3))
    for k in (.3, .6, .8):
        o = sh + (el - sh) * k; m = axis(o, el - sh); a.append(top + (bot - top) * k); b.append(m if np.linalg.norm(m - o) < .015 else o)
    for k in (.35, .7): a.append(bot + (wz - bot) * k); b.append(axis(el + (wf - el) * k, wf - el))
    pts(a, b)
    # Pied : boîte des os -> boîte de la peau, moins l'épaisseur des parties molles
    foot = np.concatenate([x[4] for x in z if x[0] == 'skeletal' and x[1].endswith('.' + s) and x[4][:, 1].max() < .1]); sf = skin[3]; sf = sf[(sf[:, 0] * sg > 0) & (sf[:, 1] < -.725)]
    l0, h0, l1, h1 = foot.min(0), foot.max(0), sf.min(0) + [.007, .008, .008], sf.max(0) - [.006, 0, .007]; h1[1] = -.69
    p = sample(foot, 26); pts(p, l1 + (p - l0) / (h0 - l0) * (h1 - l1), 1e-4); print('pied', l0.round(3), h0.round(3), l1.round(3), h1.round(3))
# Symphyse pubienne : les deux os se rejoignent sur la ligne médiane
hl, hr = Z['Hip bone.l'], Z['Hip bone.r']; low = hl[hl[:, 0] < hl[:, 0].min() + .004]; sy = low[np.argsort(low[:, 1])[[len(low) // 8, len(low) // 2, -len(low) // 8]]]
fy = H['VH_F_urinary_bladder_neck_smooth_muscle'].mean(0); print('symphyse', sy.round(3), 'col vésical', fy.round(3))
for q in sy: d = q - sy[1]; c = np.array([-.008, fy[1] + .006, fy[2] + .034]); pts([q, q * [-1, 1, 1]], [c + d * [0, .9, .9] + [.0025, 0, 0], c + d * [0, .9, .9] - [.0025, 0, 0]], 2e-4)
# Menton et sommet du crâne
md = Z['Mandible']; q = md[np.argmin(md[:, 1] - md[:, 2] * .4)]; sk = skin[3]; hd = sk[sk[:, 1] > .6]
c = hd[(abs(hd[:, 0] + .007) < .02) & (hd[:, 1] < .67) & (hd[:, 1] > .635)]; ch = c[np.argmax(c[:, 2])]; pts([q], [[-.007, ch[1] + .002, ch[2] - .012]], 1e-4)
sc = np.concatenate([Z[n] for n in ('Frontal bone', 'Occipital bone', 'Parietal bone.l', 'Parietal bone.r')]); t = sc[np.argmax(sc[:, 1])]; tp = hd[np.argmax(hd[:, 1])]; pts([t], [[-.007, tp[1] - .007, tp[2]]], 1e-4)
X, Y, W = map(np.concatenate, (X, Y, W)); print('points', len(X))
# Garder les tissus sous la peau : les points qui dépassent deviennent des contraintes
tree_n = sm.vertex_normals; kt = cKDTree(skin[3])
allv = np.concatenate([x[4] for x in z if x[0] in ('muscular', 'skeletal') and x[2] is not None]); rng = np.random.default_rng(0); test = allv[rng.choice(len(allv), 60000, False)]
def depth(P):
    d, i = kt.query(P, 4); n = tree_n[i]; return ((P[:, None] - skin[3][i]) * n).sum(-1).mean(1), n.mean(1)
for k in range(7):
    T = TPS(X, Y, W); P = T(test); d, n = depth(P); out = d > -.0025; print('hors peau', k, int(out.sum()), f'{d.max()*1000:.1f} mm')
    if out.sum() < 60: break
    c = test[out]; p, dd, nn = P[out], d[out], n[out]; ix = []; o = np.argsort(-dd); taken = np.zeros(len(c), bool)
    for i in o:
        if taken[i]: continue
        ix.append(i); taken |= np.linalg.norm(c - c[i], axis=1) < .022
        if len(ix) > 160: break
    X = np.vstack([X, c[ix]]); Y = np.vstack([Y, p[ix] - nn[ix] / np.linalg.norm(nn[ix], axis=1)[:, None] * (dd[ix] + .005)[:, None]]); W = np.r_[W, np.full(len(ix), 3e-4)]
pickle.dump((X, Y, W), open(S + '/build/tps_f.pkl', 'wb')); T = TPS(X, Y, W)
zf = [x[:4] + (T(x[4]), x[5]) for x in z]; pickle.dump(zf, open(S + '/build/zf_e.pkl', 'wb'))
