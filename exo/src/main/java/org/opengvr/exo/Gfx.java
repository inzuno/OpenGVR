package org.opengvr.exo;

import static android.opengl.GLES30.*;

import org.opengvr.core.gl.GlUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;

/** Briques OpenGL ES 3 : programmes, maillages articulés, lots de rubans et de panneaux orientés. */
final class Gfx {
    private Gfx() {
    }

    static final class Prog {
        final int id;
        private final Map<String, Integer> loc = new HashMap<>();

        Prog(String vs, String fs) {
            id = GlUtil.program("#version 300 es\n" + vs, "#version 300 es\nprecision highp float;\n" + fs);
            int n = glGetUniformLocation(id, "uN");
            if (n >= 0) {
                glUseProgram(id);
                glUniform1i(n, NOISE_UNIT);
            }
        }

        Prog use() {
            glUseProgram(id);
            return this;
        }

        int u(String n) {
            Integer l = loc.get(n);
            if (l == null) {
                l = glGetUniformLocation(id, n);
                loc.put(n, l);
            }
            return l;
        }

        Prog f(String n, float a) {
            glUniform1f(u(n), a);
            return this;
        }

        Prog v3(String n, float a, float b, float c) {
            glUniform3f(u(n), a, b, c);
            return this;
        }

        Prog v3(String n, float[] v) {
            return v3(n, v[0], v[1], v[2]);
        }

        Prog v4(String n, float a, float b, float c, float d) {
            glUniform4f(u(n), a, b, c, d);
            return this;
        }

        Prog m4(String n, float[] m) {
            glUniformMatrix4fv(u(n), 1, false, m, 0);
            return this;
        }

        Prog v4s(String n, float[] v, int count) {
            glUniform4fv(u(n), count, v, 0);
            return this;
        }
    }

    /** Maillage sur la carte graphique ; triangles regroupés par os (et sol à part pour un décor). */
    static final class GpuMesh {
        final int vao, count;
        final int[] start, len;

        /** @param groups nombre d'os, ou -1 pour un décor : groupe 0 = sol (matières 3 et 6), 1 = le reste */
        GpuMesh(Mesh m, int groups) {
            int g = groups < 0 ? 2 : Math.max(1, groups);
            start = new int[g];
            len = new int[g];
            int[] key = new int[m.ni / 3];
            for (int t = 0; t < key.length; t++) {
                int o = m.idx[t * 3] * Mesh.STRIDE;
                float mat = m.v[o + 11];
                key[t] = groups < 0 ? (mat == 3 || mat == 6 ? 0 : 1) : Math.min(g - 1, (int) m.v[o + 10]);
                len[key[t]] += 3;
            }
            for (int i = 1; i < g; i++) start[i] = start[i - 1] + len[i - 1];
            int[] at = start.clone(), out = new int[m.ni];
            for (int t = 0; t < key.length; t++) for (int k = 0; k < 3; k++) out[at[key[t]]++] = m.idx[t * 3 + k];
            count = m.ni;
            int[] id = new int[3];
            glGenVertexArrays(1, id, 0);
            glGenBuffers(2, id, 1);
            vao = id[0];
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, id[1]);
            FloatBuffer fb = ByteBuffer.allocateDirect(m.n * Mesh.STRIDE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(m.v, 0, m.n * Mesh.STRIDE).position(0);
            glBufferData(GL_ARRAY_BUFFER, m.n * Mesh.STRIDE * 4, fb, GL_STATIC_DRAW);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, id[2]);
            IntBuffer ib = ByteBuffer.allocateDirect(m.ni * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
            ib.put(out).position(0);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, m.ni * 4, ib, GL_STATIC_DRAW);
            int[] size = {3, 3, 4, 2};
            int off = 0;
            for (int i = 0; i < 4; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, size[i], GL_FLOAT, false, Mesh.STRIDE * 4, off * 4);
                off += size[i];
            }
            glBindVertexArray(0);
        }

        void draw() {
            glBindVertexArray(vao);
            glDrawElements(GL_TRIANGLES, count, GL_UNSIGNED_INT, 0);
        }

        void draw(int group) {
            if (len[group] == 0) return;
            glBindVertexArray(vao);
            glDrawElements(GL_TRIANGLES, len[group], GL_UNSIGNED_INT, start[group] * 4);
        }
    }

    /**
     * Lot de rectangles libres : position (3), uv (2), couleur (4, alpha 0 = lumière ajoutée,
     * 1 = opaque), forme (1). Couleurs prémultipliées : lumière et matière dans le même lot.
     */
    static final class Batch {
        static final int S = 10;
        private float[] v;
        private int n, vao, vbo, ibo;
        private FloatBuffer buf;
        private final int max;

        Batch(int maxQuads) {
            max = maxQuads;
            v = new float[maxQuads * 4 * S];
        }

        void init() {
            int[] id = new int[3];
            glGenVertexArrays(1, id, 0);
            glGenBuffers(2, id, 1);
            vao = id[0];
            vbo = id[1];
            ibo = id[2];
            buf = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, v.length * 4, null, GL_DYNAMIC_DRAW);
            IntBuffer ib = ByteBuffer.allocateDirect(max * 24).order(ByteOrder.nativeOrder()).asIntBuffer();
            for (int i = 0; i < max; i++) ib.put(new int[]{i * 4, i * 4 + 1, i * 4 + 2, i * 4, i * 4 + 2, i * 4 + 3});
            ib.position(0);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, max * 24, ib, GL_STATIC_DRAW);
            int[] size = {3, 2, 4, 1};
            int off = 0;
            for (int i = 0; i < 4; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, size[i], GL_FLOAT, false, S * 4, off * 4);
                off += size[i];
            }
            glBindVertexArray(0);
        }

        void clear() {
            n = 0;
        }

        int quads() {
            return n / 4;
        }

        private void vert(float x, float y, float z, float u, float w, float r, float g, float b, float a, float k) {
            int o = n * S;
            v[o] = x;
            v[o + 1] = y;
            v[o + 2] = z;
            v[o + 3] = u;
            v[o + 4] = w;
            v[o + 5] = r;
            v[o + 6] = g;
            v[o + 7] = b;
            v[o + 8] = a;
            v[o + 9] = k;
            n++;
        }

        /** Quatre coins {x, y, z} dans l'ordre bas-gauche, bas-droite, haut-droite, haut-gauche ; uv = {u0, v0, u1, v1}. */
        void quad(float[] a, float[] b, float[] c, float[] d, float u0, float v0, float u1, float v1,
                  float r, float g, float bl, float al, float kind) {
            if (n + 4 > max * 4) return;
            vert(a[0], a[1], a[2], u0, v0, r, g, bl, al, kind);
            vert(b[0], b[1], b[2], u1, v0, r, g, bl, al, kind);
            vert(c[0], c[1], c[2], u1, v1, r, g, bl, al, kind);
            vert(d[0], d[1], d[2], u0, v1, r, g, bl, al, kind);
        }

        /** Panneau centré, axes x (demi-largeur) et y (demi-hauteur) donnés dans le monde. */
        void sprite(float x, float y, float z, float[] ax, float[] ay, float r, float g, float b, float al, float kind) {
            if (n + 4 > max * 4) return;
            vert(x - ax[0] - ay[0], y - ax[1] - ay[1], z - ax[2] - ay[2], -1, -1, r, g, b, al, kind);
            vert(x + ax[0] - ay[0], y + ax[1] - ay[1], z + ax[2] - ay[2], 1, -1, r, g, b, al, kind);
            vert(x + ax[0] + ay[0], y + ax[1] + ay[1], z + ax[2] + ay[2], 1, 1, r, g, b, al, kind);
            vert(x - ax[0] + ay[0], y - ax[1] + ay[1], z - ax[2] + ay[2], -1, 1, r, g, b, al, kind);
        }

        /** Ruban orienté vers l'œil (ex, ey, ez) ; u le long (0..longueur en m), v en travers (-1..1). */
        void beam(float x0, float y0, float z0, float x1, float y1, float z1, float ex, float ey, float ez, float w0, float w1,
                  float r, float g, float b, float al, float kind) {
            if (n + 4 > max * 4) return;
            float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, mx = (x0 + x1) / 2 - ex, my = (y0 + y1) / 2 - ey, mz = (z0 + z1) / 2 - ez;
            float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx, l = M4.len(sx, sy, sz);
            if (l < 1e-6f) return;
            sx /= l;
            sy /= l;
            sz /= l;
            float len = M4.len(dx, dy, dz);
            vert(x0 - sx * w0, y0 - sy * w0, z0 - sz * w0, 0, -1, r, g, b, al, kind);
            vert(x1 - sx * w1, y1 - sy * w1, z1 - sz * w1, len, -1, r, g, b, al, kind);
            vert(x1 + sx * w1, y1 + sy * w1, z1 + sz * w1, len, 1, r, g, b, al, kind);
            vert(x0 + sx * w0, y0 + sy * w0, z0 + sz * w0, 0, 1, r, g, b, al, kind);
        }

        void upload() {
            if (n == 0) return;
            buf.clear();
            buf.put(v, 0, n * S).position(0);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, v.length * 4, null, GL_DYNAMIC_DRAW);
            glBufferSubData(GL_ARRAY_BUFFER, 0, n * S * 4, buf);
        }

        void draw() {
            if (n == 0) return;
            glBindVertexArray(vao);
            glDrawElements(GL_TRIANGLES, n / 4 * 6, GL_UNSIGNED_INT, 0);
        }
    }

    // --- Programmes ---

    private static final String ATTR = "layout(location=0) in vec3 aP;layout(location=1) in vec3 aN;layout(location=2) in vec4 aC;layout(location=3) in vec2 aB;\n";

    /** Bruit doux à trois dimensions : une seule lecture de texture (deux tranches voisines dans R et V). */
    static final String NOISE3 = "uniform sampler2D uN;\n" +
            "float vn(vec3 x){vec3 i=floor(x),f=x-i;f=f*f*(3.-2.*f);vec2 u=i.xy+vec2(37.,17.)*i.z+f.xy;vec2 r=textureLod(uN,(u+.5)/256.,0.).xy;return mix(r.x,r.y,f.z);}\n";
    static final int NOISE_UNIT = 3;

    /** Crée la texture de bruit et l'attache pour de bon à son unité. */
    static void noiseTexture() {
        java.util.Random r = new java.util.Random(12);
        byte[] v = new byte[65536], px = new byte[131072];
        r.nextBytes(v);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) {
            px[(y * 256 + x) * 2] = v[y * 256 + x];
            px[(y * 256 + x) * 2 + 1] = v[((y + 17) & 255) * 256 + ((x + 37) & 255)];
        }
        ByteBuffer b = ByteBuffer.allocateDirect(px.length).order(ByteOrder.nativeOrder());
        b.put(px).position(0);
        int[] t = new int[1];
        glGenTextures(1, t, 0);
        glActiveTexture(GL_TEXTURE0 + NOISE_UNIT);
        glBindTexture(GL_TEXTURE_2D, t[0]);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RG8, 256, 256, 0, GL_RG, GL_UNSIGNED_BYTE, b);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glActiveTexture(GL_TEXTURE0);
    }

    /** Bruit et lumières communs. */
    private static final String COMMON =
            "uniform vec4 uL[4];uniform vec4 uLc[4];uniform vec3 uSun,uSunC,uTop,uLow,uFog;uniform vec4 uFogR;uniform vec3 uEye;uniform float uT;\n" +
            "float h1(vec3 p){p=fract(p*.3183099+.1);p*=17.;return fract(p.x*p.y*p.z*(p.x+p.y+p.z));}\n" +
            "float h2(vec2 p){vec3 q=fract(vec3(p.xyx)*.1031);q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);}\n" +
            NOISE3 +
            "vec3 env(vec3 r){vec3 c=mix(uLow,uTop,smoothstep(-.6,.7,r.y));" +
            "c+=uSunC*.55*smoothstep(.72,.98,dot(r,uSun));" +
            "c+=uTop*1.1*smoothstep(.06,.0,abs(r.y-.32))*step(.35,abs(sin(atan(r.x,r.z)*3.)));return c;}\n" +
            "vec3 lit(vec3 P,vec3 N,vec3 V,vec3 base,float gl,float shade){" +
            "float nv=max(dot(N,V),0.);float fr=pow(1.-nv,4.);float d=max(dot(N,uSun),0.);" +
            "vec3 H=normalize(uSun+V);float sp=pow(max(dot(N,H),0.),mix(8.,90.,gl))*mix(.15,1.5,gl);" +
            "vec3 amb=mix(uLow,uTop,N.y*.5+.5);" +
            "vec3 c=base*(amb+uSunC*d*shade)+uSunC*sp*shade*mix(vec3(.6),base,.3);" +
            "c+=env(reflect(-V,N))*(.08+.92*fr)*gl*mix(vec3(1.),base*1.6,.45);" +
            "for(int i=0;i<4;i++){if(uL[i].w<.02)break;vec3 q=uL[i].xyz-P;float r=dot(q,q);float a=uL[i].w/(1.+r*1.3);if(a<.004)continue;q/=sqrt(r+.0001);" +
            "c+=uLc[i].rgb*a*(base*max(dot(N,q),0.)*1.5+gl*.8*pow(max(dot(N,normalize(q+V)),0.),40.));}" +
            "return c;}\n";

    /** Robots, armes, casque : jusqu'à 20 os (3 lignes chacun). */
    static final String VS_ROBOT = ATTR +
            "uniform vec4 uB[60];uniform mat4 uVP;out vec3 vP,vN,vO;out vec4 vC;out float vM;\n" +
            "void main(){int b=int(aB.x+.5)*3;vec4 p=vec4(aP,1.);vec3 w=vec3(dot(uB[b],p),dot(uB[b+1],p),dot(uB[b+2],p));" +
            "vN=vec3(dot(uB[b].xyz,aN),dot(uB[b+1].xyz,aN),dot(uB[b+2].xyz,aN));vP=w;vO=aP;vC=aC;vM=aB.y;gl_Position=uVP*vec4(w,1.);}\n";
    static final String FS_ROBOT = COMMON +
            "in vec3 vP,vN,vO;in vec4 vC;in float vM;out vec4 o;" +
            "uniform vec4 uFx;uniform vec3 uTint;uniform vec4 uMisc;\n" +          // uFx : dissolution, éclair, émission, échelle des panneaux ; uMisc : charge, gel, bouclier, alpha
            "void main(){float gA=1.;if(uFx.x>.001){float n=vn(vO*13.)*.6+vn(vO*31.)*.4;float k=n-uFx.x*1.15+.08;if(k<0.)discard;gA=k;}" +
            "vec3 N=normalize(vN),V=normalize(uEye-vP);if(dot(N,V)<0.)N=-N;" +
            "vec3 base=vC.rgb*vC.rgb;" +
            // Panneaux : joints fins en quinconce, usure des arêtes, micro-rayures
            "if(vC.a<.02&&uFx.w>0.){vec3 a=abs(vO*0.+N);vec3 q=vO*uFx.w;vec2 g=a.y>a.x&&a.y>a.z?q.xz:a.x>a.z?q.zy:q.xy;" +
            "g.x+=step(.5,fract(g.y*.5))*.43;vec2 f=abs(fract(g)-.5);vec2 w=fwidth(g)*1.1+.0005;vec2 e=smoothstep(.485-w,.485+w,f);float ln=max(e.x,e.y)*clamp(.22/max(w.x,w.y)*.35,0.,1.);" +
            "base*=1.-.55*ln;base*=.86+.28*h2(floor(g)+7.);base*=.9+.2*vn(vO*60.);}" +
            "vec3 c=lit(vP,N,V,base,clamp(vM,0.,1.),1.);" +
            "float rim=pow(1.-max(dot(N,V),0.),3.);c+=uTint*rim*.22;" +
            "if(vC.a>.02){float pu=1.+uMisc.x*1.6;c=vC.rgb*vC.a*(.75+.25*sin(uT*5.+vO.y*9.))*uFx.z*pu+vC.rgb*.15;}" +
            "c+=vec3(1.,.9,.75)*uFx.y*(.16+.7*rim);" +
            "c+=uTint*uMisc.x*rim*1.3;" +
            "if(uMisc.z>0.)c+=vec3(.25,1.,.55)*uMisc.z*(rim*1.3+.35*smoothstep(.8,1.,sin(vP.y*38.-uT*7.)));" +
            "if(gA<.09)c+=uTint*(1.-gA/.09)*2.4+vec3(.35)*(1.-gA/.09);" +
            "float fd=clamp((length(uEye-vP)-uFogR.x)/(uFogR.y-uFogR.x),0.,1.);c=mix(c,uFog,fd*uFogR.z);" +
            "c=c/(1.+max(c.r,max(c.g,c.b))*.22);o=vec4(sqrt(max(c,0.))*uMisc.w,uMisc.w);}\n";

    /** Ombre portée plate : le maillage est écrasé sur le sol. */
    static final String VS_SHADOW = ATTR +
            "uniform vec4 uB[60];uniform mat4 uVP;uniform vec4 uS;\n" +      // direction de la lumière, hauteur du sol
            "void main(){int b=int(aB.x+.5)*3;vec4 p=vec4(aP,1.);vec3 w=vec3(dot(uB[b],p),dot(uB[b+1],p),dot(uB[b+2],p));" +
            "float k=max(0.,w.y-uS.w)/max(.25,uS.y);w-=uS.xyz*k;w.y=uS.w+.012;gl_Position=uVP*vec4(w,1.);}\n";
    static final String FS_SHADOW = "out vec4 o;void main(){o=vec4(0.,0.,0.,1.);}\n";

    /** Silhouette des écrans latéraux : le robot, posé à plat sur l'écran du casque. */
    static final String VS_SCREEN = ATTR +
            "uniform vec4 uB[60];uniform mat4 uVP;uniform vec3 uC,uU,uV;uniform vec4 uQ;uniform vec3 uPos,uSide;uniform vec4 uClip;out vec3 vN;out vec4 vC;out vec2 vS;\n" +
            "void main(){int b=int(aB.x+.5)*3;vec4 p=vec4(aP,1.);vec3 w=vec3(dot(uB[b],p),dot(uB[b+1],p),dot(uB[b+2],p))-uPos;" +
            "vec3 n=vec3(dot(uB[b].xyz,aN),dot(uB[b+1].xyz,aN),dot(uB[b+2].xyz,aN));vec3 fw=vec3(uSide.z,0.,-uSide.x);" +
            "vN=vec3(dot(n,uSide),n.y,dot(n,fw));vec2 s=uQ.xy+vec2(dot(w,uSide)*uQ.w,w.y)*uQ.z;vS=s;vC=aC;" +
            "vec3 nrm=normalize(cross(uU,uV));gl_Position=uVP*vec4(uC+uU*s.x+uV*s.y-nrm*(dot(w,fw)*.004-.006),1.);}\n";
    static final String FS_SCREEN = "in vec3 vN;in vec4 vC;in vec2 vS;out vec4 o;uniform vec3 uCol;uniform float uT,uHot;\n" +
            "void main(){if(abs(vS.x)>1.||abs(vS.y)>1.)discard;vec3 n=normalize(vN);float l=.35+.65*max(0.,dot(n,normalize(vec3(-.3,.6,-.8))));" +
            "float r=pow(1.-abs(n.z),2.);float s=.8+.2*step(.5,fract(vS.y*46.));" +
            "vec3 c=mix(uCol*(.35+.65*l)+uCol*r*.8,vC.rgb*1.5,step(.02,vC.a)*.6)*s;c=mix(c,vec3(1.,.25,.15),uHot*(.5+.5*sin(uT*18.)));o=vec4(c,1.);}\n";

    /** Décors : matière dans aB.y (voir Arenas). */
    static final String VS_ARENA = ATTR +
            "uniform mat4 uVP;uniform float uY;out vec3 vP,vN;out vec4 vC;out float vM;\n" +
            "void main(){vec3 p=aP;p.y+=uY;vP=p;vN=aN;vC=aC;vM=aB.y;gl_Position=uVP*vec4(p,1.);}\n";
    static final String FS_ARENA = COMMON +
            "in vec3 vP,vN;in vec4 vC;in float vM;out vec4 o;uniform float uY,uRefl;\n" +
            "float fb(vec3 p){return vn(p)*.55+vn(p*2.1)*.28+vn(p*4.3)*.17;}\n" +
            "void main(){vec3 N=normalize(vN),V=normalize(uEye-vP);vec3 base=vC.rgb*vC.rgb;float gl=clamp(vM,0.,1.),al=1.;vec3 em=vec3(0.);vec3 q=vP;q.y-=uY;float dist=length(uEye-vP);" +
            "if(vC.a>.02&&vM<1.5){if(vC.a>.5&&vC.a<.6){vec3 fN=normalize(cross(dFdx(vP),dFdy(vP)));float fc=abs(dot(fN,V));em=vC.rgb*(.12+.5*pow(1.-fc,1.5)+.25*max(0.,fN.y))+vec3(.5)*pow(max(0.,dot(reflect(-V,fN),uSun)),20.);N=fN;gl=1.;base*=.5;}else{em=vC.rgb*vC.a;base*=.3;}}" +
            "else if(vM<1.5){vec3 a=abs(N);vec2 g=(a.y>a.x&&a.y>a.z?q.xz:a.x>a.z?q.zy:q.xy)*1.7;g.x+=step(.5,fract(g.y*.5))*.37;vec2 f=abs(fract(g)-.5);vec2 w=fwidth(g)+.001;vec2 e=smoothstep(.485-w,.485+w,f)*clamp(.3/max(w.x,w.y)*.12,0.,1.);base*=1.-.5*max(e.x,e.y);base*=.8+.4*fb(q*3.);}" +
            "else if(vM<2.5){vec2 g=abs(N.y)>.5?vec2(0.):vec2(abs(N.x)>abs(N.z)?q.z:q.x,q.y)*vec2(.72,.52);vec2 id=floor(g),f=fract(g);float rnd=h2(id+floor(vC.b*255.)*3.1);" +
            "vec2 w=fwidth(g);float fade=clamp(1.-max(w.x,w.y)*1.4,0.,1.);float win=smoothstep(.14,.14+w.x+.01,f.x)*smoothstep(.86,.86-w.x-.01,f.x)*smoothstep(.2,.2+w.y+.01,f.y)*smoothstep(.8,.8-w.y-.01,f.y);" +
            "vec3 wc=mix(vec3(1.,.72,.4),vec3(.45,.75,1.),step(.62,h2(id.yx+9.)));float on=step(.62,rnd)*(.35+.65*h2(id*1.7));if(abs(N.y)>.5)on=0.;em=wc*on*mix(.22,win,fade)*.85;base*=.7;gl=.35*win;}" +
            "else if(vM<3.5){float n=fb(vec3(q.xz*.32,1.));float wet=smoothstep(.46,.6,n);vec2 g=q.xz*.5;vec2 f=abs(fract(g)-.5),w=fwidth(g)+.001;vec2 e=smoothstep(.49-w,.49+w,f);base*=(.75+.5*fb(q*6.))*(1.-.5*max(e.x,e.y))*(1.-.45*wet);" +
            "vec3 rp=vec3(q.xz*5.,uT*2.);vec2 cell=floor(q.xz*3.5);float ph=fract(uT*1.3+h2(cell));vec2 cp=fract(q.xz*3.5)-.5-(vec2(h2(cell+3.),h2(cell+5.))-.5)*.5;float rr=length(cp);float ring=sin((rr-ph*.45)*70.)*smoothstep(.06,.0,abs(rr-ph*.45))*(1.-ph)*wet*clamp(1.4-dist*.12,0.,1.);" +
            "N=normalize(N+vec3(cp.x,0.,cp.y)*ring*1.4+vec3(vn(rp)-.5,0.,vn(rp+9.)-.5)*.05*wet);gl=mix(.25,1.,wet);" +
            "vec3 R=reflect(-V,N);float az=atan(R.x,-R.z);float neon=smoothstep(.35,.0,abs(R.y-.18));em+=wet*neon*(vec3(1.,.2,.5)*pow(max(0.,cos(az*2.)),6.)+vec3(.15,.6,1.)*pow(max(0.,sin(az*2.)),6.))*.3;al=1.-uRefl*mix(.35,1.,wet);}" +
            "else if(vM<4.5){float s=fb(vec3(q.x*.35,q.y*1.1,q.z*.35));float st=sin(q.y*5.+s*7.)*.5+.5;vec3 r1=vec3(.42,.17,.08),r2=vec3(.66,.36,.2),r3=vec3(.3,.12,.09);base=mix(mix(r1,r2,st),r3,smoothstep(.55,.8,s));" +
            "float fl=smoothstep(.55,.9,N.y);base=mix(base,vec3(.6,.35,.2)*(.8+.4*fb(vec3(q.xz*3.,0.))),fl);base*=.7+.6*fb(q*4.);vec3 b=vec3(fb(q*3.+vec3(.1,0,0))-fb(q*3.),0.,fb(q*3.+vec3(0,0,.1))-fb(q*3.));N=normalize(N-b*3.*clamp(1.5-dist*.05,0.,1.));gl=.06;}" +
            "else if(vM<5.5){vec2 p=q.xz*.16;float n=fb(vec3(p+vec2(uT*.03,0.),uT*.05));float m=fb(vec3(p*2.3+n*1.7,uT*.04));float cr=smoothstep(.42,.62,m);em=mix(vec3(2.1,.62,.08),vec3(.09,.015,.01),cr)*(.75+.5*n);base=vec3(.02);gl=.1;}" +
            "else{float r=length(q.xz),a=atan(q.x,q.z);float seg=floor(r/1.55);float na=floor(6.+seg*8.);vec2 g=vec2(a/6.2831853*na+.5*mod(seg,2.),r/1.55);vec2 f=fract(g),w=vec2(fwidth(q.x)+fwidth(q.z))*.7*vec2(na/(6.28*max(r,.3)),1./1.55)+.0015;" +
            "vec2 e=smoothstep(vec2(.012)+w,vec2(.012),min(f,1.-f));float ln=max(e.x,e.y);float pn=h2(vec2(floor(g.x),seg));base*=(.72+.5*pn)*(1.-.75*ln)*(.8+.4*fb(q*5.));" +
            "float gr=step(.78,pn);if(gr>.5){vec2 h=fract(q.xz*14.)-.5;float ho=smoothstep(.36,.3,length(h));base*=1.-.6*ho*clamp(1.6-dist*.2,0.,1.);}" +
            "float ring=smoothstep(.05,.02,abs(r-3.1))+smoothstep(.05,.02,abs(r-9.3));em+=ring*vC.rgb*.0+ring*uTop*2.2;gl=.55+.3*pn;al=1.-uRefl*(.5+.5*pn);}" +
            "vec3 c;if(vM>4.5&&vM<5.5)c=em;else c=lit(vP,N,V,base,gl,1.)+em;" +
            "float fd=clamp((dist-uFogR.x)/(uFogR.y-uFogR.x),0.,1.);fd=1.-(1.-fd)*(1.-fd);c=mix(c,uFog,fd*uFogR.z);" +
            "c=c/(1.+max(c.r,max(c.g,c.b))*.22);o=vec4(sqrt(max(c,0.)),al);}\n";

    /** Ciel de chaque décor. */
    static final String VS_SKY = "uniform mat4 uVP;out vec3 vD;void main(){vec2 p=vec2(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.);vec4 a=uVP*vec4(p,1.,1.);vD=a.xyz/a.w;gl_Position=vec4(p,1.,1.);}\n";
    static final String FS_SKY = COMMON + "in vec3 vD;out vec4 o;uniform float uKind;\n" +
            "float fb(vec3 p){return vn(p)*.5+vn(p*2.1)*.27+vn(p*4.3)*.15+vn(p*8.7)*.08;}\n" +
            "float stars(vec3 d,float k){vec3 p=d*k;vec3 i=floor(p);vec3 f=fract(p)-.5;float r=h1(i);return step(.965,r)*smoothstep(.22,.0,length(f))*(.4+.6*fract(r*91.));}\n" +
            "void main(){vec3 d=normalize(vD);vec3 c;" +
            "if(uKind<.5){float n=fb(vec3(d.xz/(abs(d.y)+.16)*1.1+uT*.008,uT*.01));c=mix(vec3(.16,.07,.17),vec3(.018,.02,.05),smoothstep(-.05,.55,d.y));c+=vec3(.2,.08,.16)*smoothstep(.45,.85,n)*smoothstep(-.02,.3,d.y)*.7;c+=stars(d,70.)*vec3(.5,.55,.7)*smoothstep(.55,.3,n);" +
            "vec3 m=normalize(vec3(-.35,.5,-.8));float md=dot(d,m);c+=vec3(.6,.7,1.)*(smoothstep(.9965,.9972,md)*(.55+.4*fb(d*40.))+.12*pow(max(md,0.),60.));}" +
            "else if(uKind<1.5){c=vec3(.004,.006,.012)+stars(d,60.)*vec3(.9,.95,1.)+stars(d,110.)*vec3(.6,.7,1.)*.6;float n=fb(d*2.6);c+=vec3(.10,.05,.16)*smoothstep(.45,.8,n)+vec3(.02,.08,.12)*smoothstep(.5,.85,fb(d*3.+5.));" +
            // Géante annelée sous l'horizon, éclairée par l'étoile
            "vec3 pc=normalize(vec3(-.30,.06,-.95));float R=.40;float b=dot(d,pc);float s2=1.-b*b;if(b>0.){float r2=sin(R)*sin(R);if(s2<r2){vec3 t=(d-pc*b)/sin(R);float z=sqrt(max(0.,1.-s2/r2));vec3 n3=normalize(t-pc*z);vec3 ax=normalize(vec3(.25,.95,.1));float la=dot(n3,ax);float w=fb(n3*3.+vec3(0.,uT*.004,0.))*.5;" +
            "float bd=sin((la+w*.12)*26.)*.5+.5;vec3 a=mix(vec3(.62,.42,.3),vec3(.86,.75,.6),bd);a=mix(a,vec3(.4,.2,.2),smoothstep(.55,.9,fb(vec3(la*9.+w,n3.xz*2.))));float l=max(0.,dot(n3,uSun));c=a*a*(l*1.5+.012);c+=vec3(.5,.6,.9)*pow(1.-z,3.)*(.05+l);}" +
            "else c+=vec3(.35,.45,.7)*.16*exp(-(sqrt(s2)-sin(R))*26.);}" +
            "vec3 ax=normalize(vec3(.25,.95,.1));float dn=dot(d,ax);float t=dot(pc,ax)/dn;if(t>0.){vec3 h=d*t-pc;float rr=length(h)/sin(R);float bh=step(s2,sin(R)*sin(R))*step(1.,t)*step(0.,b);if(rr>1.35&&rr<2.4&&bh<.5){float g=vn(vec3(rr*34.,1.,1.))*.6+vn(vec3(rr*90.,3.,1.))*.4;g*=smoothstep(1.35,1.42,rr)*smoothstep(2.4,2.3,rr)*(1.-.85*smoothstep(.03,.0,abs(rr-1.98)));float sh=smoothstep(.75,1.05,length(cross(h/sin(R),uSun)))+step(0.,dot(h,uSun));c=mix(c,vec3(.78,.68,.55)*min(1.,sh)*.85,g*.8);}}" +
            "float sd=dot(d,uSun);c+=vec3(1.,.95,.85)*(smoothstep(.9992,.9996,sd)*3.+.5*pow(max(sd,0.),400.)+.08*pow(max(sd,0.),20.));}" +
            "else if(uKind<2.5){float sd=max(dot(d,uSun),0.);c=mix(vec3(.62,.3,.22),vec3(.13,.13,.32),smoothstep(-.02,.65,d.y));c+=vec3(1.,.5,.2)*(pow(sd,6.)*.35+pow(sd,60.)*.5)+vec3(1.,.85,.6)*smoothstep(.9975,.9985,sd)*2.;float n=fb(vec3(d.xz/(abs(d.y)+.12)*vec2(.6,1.5)+uT*.004,2.));c=mix(c,vec3(1.,.55,.4)*(.45+.6*pow(sd,3.)),smoothstep(.52,.85,n)*smoothstep(.0,.2,d.y)*.55);c+=stars(d,75.)*smoothstep(.45,.9,d.y);" +
            "for(int i=0;i<2;i++){vec3 m=i==0?normalize(vec3(-.6,.42,-.6)):normalize(vec3(-.35,.62,-.45));float R=i==0?.115:.04;float b=dot(d,m),s2=1.-b*b,r2=R*R;if(b>0.&&s2<r2){vec3 t=(d-m*b)/R;float z=sqrt(1.-s2/r2);vec3 n3=normalize(t-m*z);float l=max(0.,dot(n3,normalize(vec3(.75,.15,.1))));c=mix(c,c*.6+vec3(.95,.78,.7)*(.7+.5*fb(n3*6.))*l,.85);}}}" +
            "else{float n=fb(vec3(d.xz/(abs(d.y)+.2)*1.4+vec2(uT*.02,0.),uT*.03));c=mix(vec3(.34,.1,.03),vec3(.025,.015,.02),smoothstep(-.1,.6,d.y));c+=vec3(.35,.1,.02)*smoothstep(.45,.9,n)*smoothstep(.7,-.1,d.y);}" +
            "o=vec4(sqrt(max(c/(1.+max(c.r,max(c.g,c.b))*.22),0.)),1.);}\n";

    /** Particules, rayons, failles, boucliers (formes calculées) et, avec texture, l'affichage du casque. */
    static final String VS_FX = "layout(location=0) in vec3 aP;layout(location=1) in vec2 aU;layout(location=2) in vec4 aC;layout(location=3) in float aK;\n" +
            "uniform mat4 uVP;out vec2 vU;out vec4 vC;flat out float vK;void main(){vU=aU;vC=aC;vK=aK;gl_Position=uVP*vec4(aP,1.);}\n";
    static final int GLOW = 0, SPARK = 1, SMOKE = 2, RING = 3, BEAM = 4, RIFT = 5, BUBBLE = 6, BOLT = 7, FLARE = 8, DISC = 9, RAIN = 10, SCAN = 11;
    static final String FS_FX = "in vec2 vU;in vec4 vC;flat in float vK;out vec4 o;uniform float uT;uniform sampler2D uN;\n" +
            "float vn(vec2 x){vec2 i=floor(x),f=x-i;f=f*f*(3.-2.*f);return textureLod(uN,(i+f+.5)/256.,0.).x;}\n" +
            "void main(){int k=int(vK+.01);float fr=fract(vK);float r=length(vU);vec3 c=vC.rgb;float a=0.,w=1.;" +
            "if(k==0){w=max(0.,1.-r);w=w*w*(1.+2.*smoothstep(.35,.0,r));}" +
            "else if(k==1){float x=max(0.,1.-abs(vU.y)),y=max(0.,1.-abs(vU.x));w=x*x*y*2.2;}" +
            "else if(k==2){float n=vn(vU*2.3+fr*40.)*.6+vn(vU*5.+fr*70.)*.4;w=smoothstep(1.,.15,r+n*.45);a=vC.a*w;}" +
            "else if(k==3){w=smoothstep(.22,.0,abs(r-.78))*(.6+.4*vn(vec2(atan(vU.x,vU.y)*4.,uT*3.)));}" +
            "else if(k==4){float x=abs(vU.y);w=smoothstep(1.,.0,x);w=w*w*.6+smoothstep(.35,.1,x)*1.2;c=mix(c,vec3(1.),smoothstep(.3,.0,x)*.65*min(1.,max(c.r,max(c.g,c.b))));}" +
            "else if(k==5){float t=atan(vU.y,vU.x);float n=vn(vec2(t*2.+r*5.-uT*1.6,r*6.+uT*.8))*.6+vn(vec2(-t*4.+r*9.+uT*2.2,r*13.))*.4;n+=0.;float ed=.80+.1*vn(vec2(cos(t)*3.+uT,sin(t)*3.-uT*.7));float in1=smoothstep(ed,ed-.1,r);float rim=smoothstep(.16,.0,abs(r-ed));" +
            "vec3 dk=c*.05+c*pow(n,3.)*1.2*smoothstep(.0,.8,r);a=in1*.94*vC.a;c=dk*in1+c*rim*2.2+vec3(1.)*pow(rim,4.)*.7;w=vC.a;c+=vC.rgb*smoothstep(1.,.8,r)*.12;}" +
            "else if(k==6){float e=smoothstep(.72,.99,r)*step(r,1.);vec2 p=vU*7./max(.2,sqrt(max(.05,1.-r*r*.8)));vec2 q=vec2(p.x*1.1547,p.y+p.x*.57735);vec2 pi=floor(q),pf=fract(q);float v=mod(pi.x+pi.y,3.);float ca=step(1.,v),cb=step(2.,v);vec2 ma=step(pf.xy,pf.yx);float he=dot(ma,1.-pf.yx+ca*(pf.x+pf.y-1.)+cb*(pf.yx-2.*pf.xy));w=step(r,1.)*(e*1.2+smoothstep(.12,.0,he)*.5*(.3+r));}" +
            "else if(k==7){float x=vU.y+(vn(vec2(vU.x*5.+uT*37.,fr*50.))-.5)*1.3+(vn(vec2(vU.x*17.-uT*61.,3.))-.5)*.5;w=smoothstep(.16,.0,abs(x))*1.4+smoothstep(.7,.0,abs(x))*.3;c=mix(c,vec3(1.),smoothstep(.08,.0,abs(x)));}" +
            "else if(k==8){float t=atan(vU.y,vU.x);float s=.55+.45*vn(vec2(t*3.+fr*30.,fr*9.));w=pow(max(0.,1.-r/s),1.6)*2.2;c=mix(c,vec3(1.),smoothstep(.35,.0,r));}" +
            "else if(k==9){w=smoothstep(1.,.92,r);a=vC.a*w;}" +
            "else if(k==10){w=(1.-abs(vU.y))*.5;}" +
            "else{float g=max(smoothstep(.9,1.,abs(vU.x)),smoothstep(.9,1.,abs(vU.y)));w=g+.15*step(.5,fract(vU.y*20.-uT));}" +
            "o=vec4(c*w,a);}\n";

    static final String FS_HUD = "in vec2 vU;in vec4 vC;flat in float vK;out vec4 o;uniform sampler2D uTex;uniform float uA;\n" +
            "void main(){float t=texture(uTex,vU).a;float a=t*vC.a*uA;o=vec4(vC.rgb*a,a*(1.-vK));}\n";

    /** Casque précalculé, recopié à l'écran : uB = 0 parties pleines (elles cachent le monde), 1 bords fondus. */
    static final String VS_COPY = "out vec2 vU;void main(){vec2 p=vec2(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.);vU=p*.5+.5;gl_Position=vec4(p,.99,1.);}\n";
    static final String FS_COPY = "in vec2 vU;out vec4 o;uniform sampler2D uTex;uniform float uE;void main(){vec4 c=texture(uTex,vU);if(uE<.5?c.a<.995:(c.a>=.995||c.a<.004))discard;o=c;}\n";
}
