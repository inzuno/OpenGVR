# Remplace la peau des deux corps par les nouveaux corps texturés (peau, yeux, sourcils, cils, cheveux) et écrit textures et .ana.
import sys, os; sys.path.insert(0, os.path.expanduser('~/dev/anatomie-src/outils'))
from mh_vue import *; import etape4; from scipy.spatial import cKDTree
AS = os.path.expanduser('~/dev/opengvr/OpenGVR/anato/src/main/assets'); CH = {'m': ('short02', 'eyebrow001', 'brown', 'eyelashes01'), 'f': ('ponytail01', 'eyebrow001', 'green', 'eyelashes02')}
def coud(V, T, F, FT, N):   # sommets dédoublés aux coutures de la texture
    k = np.stack([F.ravel(), FT.ravel()], 1); u, iv = np.unique(k, axis=0, return_inverse=True); return V[u[:, 0]], T[u[:, 1]], N[u[:, 0]], iv.reshape(-1).reshape(-1, 3)
def teinte(im, c, f):
    a = np.asarray(im).astype(float); g = a[..., :3].mean(-1, keepdims=True) / 255; a[..., :3] = a[..., :3] * (1 - f) + (np.array(c) * (.55 + 1.6 * g)) * f; return Image.fromarray(a.clip(0, 255).astype(np.uint8), 'RGBA')
def accessoire(im, key, s):
    # Sourcils bruns et plus légers, cils bruns, iris moins saturé
    if key == 'sourcils':
        im = teinte(im, (112, 84, 60) if s == 'm' else (128, 92, 66), .95); a = np.asarray(im).copy(); a[..., 3] = (a[..., 3] * (.86 if s == 'm' else .72)).astype(np.uint8); return Image.fromarray(a, 'RGBA')
    if key == 'cils': im = teinte(im, (70, 52, 42), .85); a = np.asarray(im).copy(); a[..., 3] = (a[..., 3] * .8).astype(np.uint8); return Image.fromarray(a, 'RGBA')
    if key == 'yeux': return teinte(im, (150, 128, 108), .45) if s == 'm' else teinte(im, (132, 142, 120), .5)
    return im
def fait(s):
    o = R[s]; c0 = o['c0']; X = o['X'] * 10; nor = lambda V, F: np.array(trimesh.Trimesh(V, F, process=False).vertex_normals); out = []; hair, brow, eye, lash = CH[s]; V, T, N, F = coud(o['V'], o['T'], o['F'], o['FT'], nor(o['V'], o['F']))
    if s == 'm':   # partie du relief d'origine que le nouveau corps n'a pas, teinte unie de la peau
        pV, pF = o['peau0']; H = o['V'][np.unique(o['F'])][:, 1].max(); K = cKDTree(V); d, i = K.query(pV); h = ((pV - V[i]) * N[i]).sum(1); z = (np.abs(pV[:, 0]) < .05) & (pV[:, 1] > .43 * H) & (pV[:, 1] < .55 * H) & (pV[:, 2] > .03); k = z & (h > .0012); f = pF[k[pF].all(1)]; tm = trimesh.Trimesh(pV, f, process=False); u, iv = np.unique(f, return_inverse=True); pn = nor(pV, pF); ref = V[np.argmin(np.abs(V - [.09, .47 * H, V[:, 2].max()]).sum(1))]; cu = T[np.argmin(np.linalg.norm(V - np.array([.09, .44 * H, .08]), axis=1))]; F = np.vstack([F, iv.reshape(-1, 3) + len(V)]); V = np.vstack([V, pV[u]]); N = np.vstack([N, pn[u]]); T = np.vstack([T, np.tile(cu, (len(u), 1)) + (pV[u][:, :2] - pV[u][:, :2].mean(0)) * .15])
    out.append(dict(en='HRA:skin', fr='Peau', side=0, sys=0, mat='', V=V + c0, F=F, N=N, UV=T, tex=1))
    AT = Image.new('RGBA', (2048, 2048))
    def pose(im, x, y, w, h):
        # Couleur prolongée sous les parties transparentes : pas de liseré sombre autour des mèches
        from scipy.ndimage import distance_transform_edt as dt
        a = np.asarray(im.resize((w, h), Image.LANCZOS)).copy(); _, (i, j) = dt(a[..., 3] < 150, return_indices=True); a[..., :3] = np.where((a[..., 3] < 150)[..., None], a[i, j, :3], a[..., :3]); AT.paste(Image.fromarray(a, 'RGBA'), (x, y))
    def place(T, x, y, w, h): T = np.clip(T, .001, .999); return np.stack([(x + T[:, 0] * w) / 2048, 1 - (y + (1 - T[:, 1]) * h) / 2048], 1)
    for nom, fr, key, box, col in ((hair, 'Cheveux', 'cheveux', (0, 0, 2048, 1400), None), (brow, 'Sourcils', 'sourcils', (0, 1410, 636, 636), (104, 78, 56) if s == 'm' else (122, 84, 58)), (lash, 'Cils', 'cils', (706, 1410, 636, 636), None), (None, 'Yeux', 'yeux', (1410, 1410, 636, 636), None)):
        if nom: v, t, f, ft, m = mhclo(trouve(nom), X); im = img(texture(m))
        else: v, t, f, ft, m = mhclo(SA + 'eyes/high-poly/high-poly.mhclo', X); im = img(f'{SA}eyes/materials/{eye}_eye.png'); a = np.asarray(im)[..., 3]; q = t[ft].mean(1); al = a[((1 - q[:, 1]) * (im.height - 1)).clip(0, im.height - 1).astype(int), (q[:, 0] * (im.width - 1)).clip(0, im.width - 1).astype(int)]; f, ft = f[al > 200], ft[al > 200]
        im = accessoire(im, key, s)
        print(s, key, len(f), im.size, 'uv', t.min(0).round(2), t.max(0).round(2)); pose(im, *box); v = v / 10; V, T, N, F = coud(v, place(t, *box), f, ft, nor(v, f)); out.append(dict(en='HRA:' + key, fr=fr, side=0, sys=0, mat='', V=V + c0, F=F, N=N, UV=T, tex=3 if key == 'yeux' else 2))
    AT.save(f'{S}/build/poils_{s}.png'); AT.save(f'{AS}/poils_{"homme" if s == "m" else "femme"}.webp', quality=90, method=6, exact=True); return out
if __name__ == '__main__':
    A = pickle.load(open(S + '/build/corps.pkl', 'rb'))
    for s in 'mf':
        L = [x for x in A[s] if x['en'] != 'HRA:skin'] + fait(s); etape4.write(L, s, None, None); n = 'homme' if s == 'm' else 'femme'; os.replace(f'{S}/build/{n}.ana', f'{AS}/{n}.ana')
        t = f'{S}/build/peau_tex_{s}.png'; im = Image.open(t if os.path.exists(t) else glob.glob(TEX[s] + '/*.png')[0]).convert('RGB'); im.save(f'{AS}/peau_{n}.webp', quality=90, method=6); print(n, im.size, os.path.getsize(f'{AS}/peau_{n}.webp') // 1000, 'ko')
