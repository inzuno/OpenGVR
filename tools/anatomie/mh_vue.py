# Aperçu texturé (peau, yeux, sourcils, cils, cheveux) du corps ajusté.
import sys, os; sys.path.insert(0, os.path.expanduser('~/dev/anatomie-src/outils'))
from mh import *; import pickle, moderngl, trimesh; from PIL import Image; from functools import lru_cache
R = pickle.load(open(S + '/build/mh_corps.pkl', 'rb')); SA = P + '/makehuman_system_assets/'
TEX = {'m': SA + 'skins/young_caucasian_male', 'f': SA + 'skins/young_caucasian_female'}
def img(p, n=None):
    im = Image.open(p); im = im.convert('RGBA'); return im if not n else im.resize((n, n))
class T3:
    def __init__(s, w, h, ss=2):
        s.w, s.h, s.ss = w * ss, h * ss, ss; s.c = moderngl.create_context(standalone=True, backend='egl'); s.p = s.c.program(vertex_shader='#version 330\nin vec3 p;in vec3 n;in vec2 t;uniform mat4 m;out vec3 N;out vec2 T;void main(){N=n;T=t;gl_Position=m*vec4(p,1);}',
          fragment_shader='''#version 330
in vec3 N;in vec2 T;out vec4 o;uniform vec3 e;uniform sampler2D k;uniform float plat,cut;
void main(){vec4 q=texture(k,vec2(T.x,1.-T.y));if(q.a<cut)discard;vec3 n=normalize(N);if(dot(n,e)<0.)n=-n;vec3 r=normalize(cross(vec3(0,1,0),e));
vec3 a=normalize(e+vec3(0,.6,0)+.5*r),b=normalize(e*.6-r);float l=.34+.60*max((dot(n,a)+.2)/1.2,0.)+.22*max(dot(n,b),0.);vec3 h=normalize(a+e);float s=pow(max(dot(n,h),0.),22.)*.05;
vec3 c=pow(q.rgb,vec3(2.2))*mix(l,1.,plat)+s*(1.-plat);o=vec4(pow(clamp(c,0.,1.),vec3(.4545)),1.);}''')
        t = s.c.texture((s.w, s.h), 4, dtype='f4'); s.f = s.c.framebuffer([t], s.c.depth_renderbuffer((s.w, s.h)))
    def objet(s, V, Tc, F, FT, im, N=None, cut=.35, plat=0.):
        N = np.array(trimesh.Trimesh(V, F, process=False).vertex_normals) if N is None else N; i, j = F.ravel(), FT.ravel(); D = np.hstack([V[i], N[i], Tc[j]]).astype('f4'); t = s.c.texture(im.size, 4, im.tobytes()); t.build_mipmaps(); t.anisotropy = 8; return s.c.vertex_array(s.p, [(s.c.buffer(D.tobytes()), '3f 3f 2f', 'p', 'n', 't')]), t, cut, plat
    def rendu(s, L, d, ctr, half, fond=(.62, .62, .62)):
        d = np.array(d, float); d /= np.linalg.norm(d); r = np.cross((0, 1, 0), d); r /= np.linalg.norm(r); u = np.cross(d, r); m = np.eye(4); m[0, :3] = r / (half * s.w / s.h); m[1, :3] = u / half; m[2, :3] = -d / 3; m[:3, 3] = -m[:3, :3] @ np.array(ctr, float)
        s.f.use(); s.c.enable(moderngl.DEPTH_TEST); s.f.clear(*fond, 1); s.p['m'].write(m.T.astype('f4').tobytes()); s.p['e'].value = tuple(d); s.p['k'].value = 0
        for v, t, c, pl in L: t.use(0); s.p['cut'].value = c; s.p['plat'].value = pl; v.render()
        a = np.frombuffer(s.f.read(components=4, dtype='f4'), 'f4').reshape(s.h, s.w, 4)[::-1].reshape(s.h // s.ss, s.ss, s.w // s.ss, s.ss, 4).mean((1, 3)); return Image.fromarray((a[..., :3] * 255).clip(0, 255).astype(np.uint8)), m
def trouve(nom):
    q = sorted(glob.glob(f'{P}/*/*/{nom}/*.mhclo')); return q[0]
def pieces(r, s, cheveux=None, sourcil=None, cil='eyelashes01', tex=None, oeil=None, retouche=None):
    retouche = retouche or (lambda im, k, s: im)
    sourcil = sourcil or ('eyebrow002' if s == 'm' else 'eyebrow010'); o = R[s]; X = o['X'] * 10; L = [r.objet(o['V'], o['T'], o['F'], o['FT'], tex or img(glob.glob(TEX[s] + '/*.png')[0]), cut=-1)]
    for n, cut, k in ((sourcil, .3, 'sourcils'), (cil, .4, 'cils'), (cheveux, .45, 'cheveux')):
        if n: v, t, F, FT, m = mhclo(trouve(n), X); L.append(r.objet(v / 10, t, F, FT, retouche(img(texture(m)), k, s), cut=cut))
    e = glob.glob(P + '/makehuman_system_assets/eyes/high-poly/*.mhclo')[0]; v, t, F, FT, m = mhclo(e, X); mats = glob.glob(SA + 'eyes/materials/*' + ('brown' if s == 'm' else 'green') + '*.png'); L.append(r.objet(v / 10, t, F, FT, retouche(img(mats[0]), 'yeux', s), cut=.6, plat=.35)); return L
if __name__ == '__main__':
    r = T3(700, 700); I = []
    for s, hs in (('m', ('short02', 'short04', 'culturalibre_hair_05')), ('f', ('long01', 'ponytail01', 'toigo_curled_under_bob', 'rehmanpolanski_hair_bun_brown'))):
        V = R[s]['V'][np.unique(R[s]['F'])]; H = V[:, 1].max()
        for h in hs + ((None,) if s == 'm' else ()):
            L = pieces(r, s, h); I.append(r.rendu(L, (.45, .03, 1), (0, H * .925, .02), .15)[0])
    im = Image.new('RGB', (2800, 1400)); [im.paste(q, (k % 4 * 700, k // 4 * 700)) for k, q in enumerate(I)]; im.resize((1960, 980)).save('/tmp/tetes.png')
