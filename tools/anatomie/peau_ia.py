# Enrichit la texture de peau avec des images générées : on rend une vue, le modèle la rend réaliste, et le rapport des deux images est reporté sur la texture.
#   peau_ia.py vues : écrit les vues dans build/ia/ ; peau_ia.py report : reporte les images build/ia/*_gen.png -> build/peau_tex_{m,f}.png
import sys, os; sys.path.insert(0, os.path.expanduser('~/dev/anatomie-src/outils'))
from mh_vue import *; from peau_app import CH, accessoire; from vues_peau import habit; from scipy.ndimage import gaussian_filter as gf, map_coordinates as mc
O = S + '/build/ia'; os.makedirs(O, exist_ok=True); N_ = 2048
class Bake:
    def __init__(s, sexe, c):
        o = R[sexe]; s.V, F, FT, T = o['V'], o['F'], o['FT'], o['T']; Nn = np.array(trimesh.Trimesh(s.V, F, process=False).vertex_normals); s.F = F
        p = c.program(vertex_shader='#version 330\nin vec2 t;in vec3 p;in vec3 n;out vec3 P,N;void main(){P=p;N=n;gl_Position=vec4(t*2.-1.,0,1);}', fragment_shader='#version 330\nin vec3 P,N;layout(location=0) out vec4 a;layout(location=1) out vec4 b;void main(){a=vec4(P,1);b=vec4(normalize(N),1);}')
        i, j = F.ravel(), FT.ravel(); va = c.vertex_array(p, [(c.buffer(np.hstack([T[j], s.V[i], Nn[i]]).astype('f4').tobytes()), '2f 3f 3f', 't', 'p', 'n')]); t = [c.texture((N_, N_), 4, dtype='f4') for _ in (0, 1)]; f = c.framebuffer(t); f.use(); c.disable(moderngl.DEPTH_TEST); f.clear(); va.render()
        rd = lambda k: np.frombuffer(t[k].read(), 'f4').reshape(N_, N_, 4)[::-1]; s.P, s.N = rd(0), rd(1); s.ok = s.P[..., 3] > 0
def cadres(s):
    H = R[s]['V'][np.unique(R[s]['F'])][:, 1].max(); T = R[s]['T_']; a = np.radians; W = {}
    for n, g in (('face', 0), ('tq_g', 42), ('tq_d', -42), ('prof_g', 88), ('prof_d', -88)): W['tete_' + n] = ((np.sin(a(g)), .02, np.cos(a(g))), (0, H * .925, .02), H * .082)
    W['nuque'] = ((0, 0, -1), (0, H * .90, 0), H * .11)
    for n, d in (('face', 1), ('dos', -1)):
        W['buste_' + n] = ((0, 0, d), (0, H * .74, 0), H * .15); W['jambes_' + n] = ((0, 0, d), (0, H * .25, 0), H * .27)
        for q, L in ((1, 'L'), (-1, 'R')): m = (T['coude' + L] + T['f34' + L]) / 2; W[f'bras{L}_{n}'] = ((0, 0, d), m, .27); W[f'main{L}_{n}'] = ((0, 0, d), (T['poignet' + L] + T['f34' + L]) / 2, .125)
    return W
def base(s): return Image.open(glob.glob(TEX[s] + '/*.png')[0]).convert('RGB')
def couvre(b, s): m = np.zeros((N_, N_)); m[b.ok] = habit(b.P[b.ok][:, :3], s); return m
def loin(b, s):   # 0 près des vêtements, 1 à partir de 7 cm
    w = np.zeros((N_, N_)); p = b.P[b.ok][:, :3].astype(float); a = np.ones(len(p)); H = p[:, 1].max()
    for e in np.linspace(.0, .07, 15)[::-1]:
        for g in (e, -e): q = p + [0, g, 0]; q[np.argmax(p[:, 1]), 1] = H; a = np.where(habit(q, s), np.minimum(a, e / .07), a)
    w[b.ok] = a * a * (3 - 2 * a); return w
if __name__ == '__main__':
    mode = sys.argv[1]; r = T3(1024, 1024, 2)
    for s in 'mf':
        b = Bake(s, r.c); cv = couvre(b, s); lo_ = loin(b, s); t0 = np.asarray(base(s)).astype(float); t1 = np.where(cv[..., None] > 0, (92, 98, 108), t0).astype(np.uint8); hair, brow, eye, lash = CH[s]
        avec = pieces(r, s, hair, brow, lash, retouche=accessoire, tex=Image.fromarray(t1).convert('RGBA')); C = cadres(s)
        if mode == 'vues':
            for n, (d, c, h) in C.items(): im, m = r.rendu(avec, d, c, h); im.save(f'{O}/{s}_{n}.png')
            continue
        ac = np.zeros((N_, N_, 3)); aw = np.zeros((N_, N_)); F = b.F; g = r.objet(b.V, R[s]['T'], F, R[s]['FT'], Image.fromarray(t1).convert('RGBA'), cut=-1)
        for n, (d, c, h) in C.items():
            fg = f'{O}/{s}_{n}_gen.png'
            if not os.path.exists(fg): continue
            _, m = r.rendu(avec, d, c, h); dz = np.frombuffer(r.f.read(attachment=-1, components=1, dtype='f4'), 'f4').reshape(r.h, r.w)[::-1]; A_ = np.asarray(Image.open(f'{O}/{s}_{n}.png').convert('RGB')).astype(float) / 255; G_ = np.asarray(Image.open(fg).convert('RGB').resize((1024, 1024), Image.LANCZOS)).astype(float) / 255
            la, lg = A_ ** 2.2 + .004, G_ ** 2.2 + .004; q = np.log(lg / la); peau = (A_[..., 0] - A_[..., 2] > .10) & (A_.mean(-1) > .47) & (G_[..., 0] - G_[..., 2] > .07) & (G_.mean(-1) > .36); q = np.where(peau[..., None], q, 0); pw = gf(peau.astype(float), 26) + 1e-3; bas = np.stack([gf(q[..., k], 26) / pw for k in range(3)], -1); q = (q - bas) + .35 * (bas - bas.mean((0, 1))); q = np.clip(q, -.75, .6) if n.startswith(('tete', 'main')) else np.clip(q * .38, -.16, .12)      # détail fin entier, grandes variations adoucies
            ec = np.abs(gf(q.mean(-1), 5) + bas.mean(-1) - np.median(bas.mean(-1))); fi = np.clip((.62 - gf(ec, 6)) / .25, 0, 1); from scipy.ndimage import binary_erosion as be; pe = be(gf(peau.astype(float), 2) > .6, iterations=15 if n.startswith(('tete', 'nuque')) else 5); fi = fi * gf(pe.astype(float), 5) ** 1.5
            P4 = np.concatenate([b.P[..., :3], np.ones((N_, N_, 1))], -1) @ m.T; x = (P4[..., 0] * .5 + .5) * 1023; y = (.5 - P4[..., 1] * .5) * 1023; z = P4[..., 2] * .5 + .5; dn = np.array(d, float) / np.linalg.norm(d); w = np.clip(b.N[..., :3] @ dn, 0, 1); dv = mc(dz, [y * r.ss, x * r.ss], order=1, mode='nearest'); vis = b.ok & (np.abs(P4[..., :2]).max(-1) < .97) & (z < dv + .0012) & (cv == 0)
            w = lo_ * np.where(vis, np.clip((w - .28) / .72, 0, 1) ** 2.2, 0) * np.clip((.97 - np.abs(P4[..., :2]).max(-1)) / .15, 0, 1) * (3 if n.startswith(('tete', 'main')) else 1) * (1.6 if n == 'tete_face' else 1); w = gf(w, 1.5) * (w > 0) * mc(fi * peau, [y, x], order=1, mode='nearest')
            for k in range(3): ac[..., k] += w * mc(q[..., k], [y, x], order=1, mode='nearest')
            aw += w; print(s, n, 'texels', int((w > 0).sum()))
        q = ac / np.maximum(aw, 1e-6)[..., None] * np.clip(aw / .10, 0, 1)[..., None]; out = ((t0 / 255) ** 2.2 * np.exp(q)).clip(0, 1) ** (1 / 2.2); im = Image.fromarray((out * 255).astype(np.uint8)); im.save(f'{S}/build/peau_tex_{s}.png'); im.resize((900, 900)).save(f'/tmp/tex_{s}.png')
