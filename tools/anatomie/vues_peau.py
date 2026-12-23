# Vues orthographiques des corps (guides pour la génération d'images) et caméras. -> build/vues/
import pickle, os, sys, json, numpy as np, moderngl
from PIL import Image
S = os.path.expanduser('~/dev/anatomie-src'); O = S + '/build/vues'; os.makedirs(O, exist_ok=True)
D = pickle.load(open(S + '/build/peau_uv.pkl', 'rb')) if os.path.exists(S + '/build/peau_uv.pkl') else {}
for s in D:   # repère de l'application : pieds à y = 0, centré
    V = D[s]['V']; V -= [-.007 if s == 'f' else 0, V[:, 1].min(), -.05 if s == 'f' else 0]
def habit(V, s):
    # Zones couvertes : short, et haut de sport pour la femme
    H = V[:, 1].max(); t = V[:, 1] / H; c = np.abs(V[:, 0]) < .19 + .02 * (s == 'f'); sh = (t > .44) & (t < .585) & c
    return sh | ((t > .675) & (t < .80) & (np.abs(V[:, 0]) < .168)) if s == 'f' else sh
class Vue:
    def __init__(s, w=1024, h=1024, ss=2):
        s.w, s.h, s.ss = w * ss, h * ss, ss; s.c = moderngl.create_context(standalone=True, backend='egl')
        s.p = s.c.program(vertex_shader='#version 330\nin vec3 p;in vec3 n;in float k;uniform mat4 m;out vec3 q,N;out float K;void main(){q=p;N=n;K=k;gl_Position=m*vec4(p,1);}',
          fragment_shader='''#version 330
in vec3 q,N;in float K;out vec4 o;uniform vec3 e,peau;uniform int mode;
void main(){vec3 n=normalize(N);if(dot(n,e)<0.)n=-n;if(mode==1){o=vec4(q,1.);return;}
vec3 a=normalize(e+vec3(0,.55,0)+.55*cross(vec3(0,1,0),e)),b=normalize(e*.6-cross(vec3(0,1,0),e)+vec3(0,.1,0));
float l=.30+.62*max(dot(n,a),0.)+.24*max(dot(n,b),0.)+.10*(n.y*.5+.5);vec3 c=mix(peau,vec3(.30,.32,.36),smoothstep(.45,.55,K));o=vec4(pow(clamp(c*l,0.,1.),vec3(.4545)),1.);}''')
        t = s.c.texture((s.w, s.h), 4, dtype='f4'); s.f = s.c.framebuffer([t], s.c.depth_renderbuffer((s.w, s.h)))
    def mesh(s, V, N, F, K): return s.c.vertex_array(s.p, [(s.c.buffer(np.hstack([V, N, K[:, None]]).astype('f4').tobytes()), '3f 3f 1f', 'p', 'n', 'k')], s.c.buffer(F.astype('i4').tobytes()))
    def cam(s, d, ctr, half):
        d = np.array(d, float); d /= np.linalg.norm(d); r = np.cross((0, 1, 0), d); r /= np.linalg.norm(r); u = np.cross(d, r); m = np.eye(4); m[0, :3] = r / (half * s.w / s.h); m[1, :3] = u / half; m[2, :3] = -d / 3; m[:3, 3] = -m[:3, :3] @ np.array(ctr, float); return m, d
    def rendu(s, g, d, ctr, half, peau=(.66, .42, .31), mode=0, fond=(.62, .62, .62)):
        m, d = s.cam(d, ctr, half); s.f.use(); s.c.enable(moderngl.DEPTH_TEST); s.f.clear(*fond, 0.); s.p['m'].write(m.T.astype('f4').tobytes()); s.p['e'].value = tuple(d); s.p['mode'].value = mode
        if 'peau' in s.p: s.p['peau'].value = tuple(peau)
        g.render(); a = np.frombuffer(s.f.read(components=4, dtype='f4'), 'f4').reshape(s.h, s.w, 4)[::-1]
        if mode: return a[::s.ss, ::s.ss], m, d
        a = a.reshape(s.h // s.ss, s.ss, s.w // s.ss, s.ss, 4).mean((1, 3)); return Image.fromarray((a[..., :3] * 255).clip(0, 255).astype(np.uint8)), m, d
def vues(s):
    H = D[s]['V'][:, 1].max(); V = D[s]['V']; hd = V[V[:, 1] > H * .88]; c = [(hd[:, 0].min() + hd[:, 0].max()) / 2, H * .925, (hd[:, 2].min() + hd[:, 2].max()) / 2]
    a = np.radians; W = {}
    for n, g in (('face', 0), ('troisq_g', 45), ('troisq_d', -45), ('prof_g', 90), ('prof_d', -90), ('dos', 180)): W['tete_' + n] = ((np.sin(a(g)), 0, np.cos(a(g))), c, H * .098)
    for n, g in (('face', 0), ('dos', 180), ('g', 90), ('d', -90)): W['corps_' + n] = ((np.sin(a(g)), 0, np.cos(a(g))), (0, H / 2, 0), H * .53)
    return W
if __name__ == '__main__':
    r = Vue()
    for s in 'mf':
        d = D[s]; g = r.mesh(d['V'], d['N'], d['F'], habit(d['V'], s).astype(float))
        for n, (dr, c, h) in vues(s).items(): r.rendu(g, dr, c, h)[0].save(f'{O}/{s}_{n}.png')
    sh = Image.new('RGB', (2000, 800))
    for i, s in enumerate('mf'):
        for j, n in enumerate(('tete_face', 'tete_troisq_g', 'tete_prof_g', 'corps_face', 'corps_dos')): sh.paste(Image.open(f'{O}/{s}_{n}.png').resize((400, 400)), (j * 400, i * 400))
    sh.save('/tmp/vues.png')
