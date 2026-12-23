import moderngl, numpy as np
from PIL import Image
class R:
    """Aperçu hors écran : liste de (V, F, couleur) ou identifiants par pixel."""
    def __init__(s, w=900, h=1100):
        s.c = moderngl.create_context(standalone=True, backend='egl'); s.w, s.h = w, h
        s.p = s.c.program(vertex_shader='#version 330\nin vec3 p;uniform mat4 m;out vec3 q;void main(){q=p;gl_Position=m*vec4(p,1);}',
          fragment_shader='#version 330\nin vec3 q;out vec4 o;uniform vec3 c;uniform vec3 e;uniform float flat_;void main(){vec3 n=normalize(cross(dFdx(q),dFdy(q)));float l=.25+.75*abs(dot(n,normalize(e)));o=vec4(flat_>.5?c:c*l,1);}')
        s.f = s.c.framebuffer([s.c.renderbuffer((w, h), 4)], s.c.depth_renderbuffer((w, h)))
    def mesh(s, V, F):
        return s.c.vertex_array(s.p, [(s.c.buffer(V.astype('f4').tobytes()), '3f', 'p')], s.c.buffer(F.astype('i4').tobytes()))
    def view(s, items, d, ctr, half, flat=False, up=(0, 1, 0)):
        d = np.array(d, float); d /= np.linalg.norm(d); r = np.cross(up, d); r /= np.linalg.norm(r); u = np.cross(d, r); a = s.w / s.h
        m = np.eye(4); m[0, :3] = r / (half * a); m[1, :3] = u / half; m[2, :3] = -d / 3.0; m[:3, 3] = -m[:3, :3] @ np.array(ctr)
        s.f.use(); s.c.enable(moderngl.DEPTH_TEST); s.f.clear(0, 0, 0, 1) if flat else s.f.clear(.08, .09, .11, 1)
        s.p['m'].write(m.T.astype('f4').tobytes()); s.p['e'].value = tuple(d); s.p['flat_'].value = float(flat)
        for g, c in items:
            s.p['c'].value = tuple(c); g.render()
        return np.frombuffer(s.f.read(components=3), np.uint8).reshape(s.h, s.w, 3)[::-1]
