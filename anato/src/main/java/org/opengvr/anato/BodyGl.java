package org.opengvr.anato;

import static android.opengl.GLES30.*;

import org.opengvr.core.gl.GlUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** Rendu du corps : une seule paire de tampons, les réglages de chaque structure dans une petite texture. */
final class BodyGl {
    private static final int ROW = 256;          // structures par ligne de la texture (4 points chacune)
    private static final String VS = "#version 300 es\n" +
            "layout(location=0) in vec3 aP;layout(location=1) in highp uint aI;layout(location=2) in vec2 aN;layout(location=3) in float aZ;\n" +
            "uniform mat4 uVP;uniform highp sampler2D uPar;uniform highp int uPass;out vec3 vP,vN;flat out vec4 vC;flat out vec4 vA;flat out float vV;out float vZ;\n" +
            "void main(){vZ=aZ;int i=int(aI);ivec2 q=ivec2((i%256)*4,i/256);vec4 a=texelFetch(uPar,q,0),b=texelFetch(uPar,q+ivec2(1,0),0);vC=texelFetch(uPar,q+ivec2(2,0),0);vA=texelFetch(uPar,q+ivec2(3,0),0);" +
            "vP=a.xyz+aP*b.xyz;vec3 n=vec3(aN,1.-abs(aN.x)-abs(aN.y));if(n.z<0.)n.xy=(1.-abs(n.yx))*vec2(n.x>=0.?1.:-1.,n.y>=0.?1.:-1.);vN=normalize(n);" +
            "vV=uPass==1?b.w:a.w;gl_Position=vV<=0.?vec4(2.,2.,2.,1.):uVP*vec4(vP,1.);}\n";
    /** Sans aucun « discard » quand rien ne se fond et qu'aucune coupe n'est active : la carte graphique écarte alors ce qui est caché. */
    private static final String FS = "#version 300 es\n%s\nprecision highp float;\n" +
            "in vec3 vP,vN;flat in vec4 vC;flat in vec4 vA;flat in float vV;in float vZ;out vec4 o;uniform vec3 uEye,uKey,uFill;uniform vec4 uCut;uniform float uT,uDim;uniform highp int uPass;\n" +
            "uniform sampler2D uN;float vn(vec3 x){vec3 i=floor(x),f=x-i;f=f*f*(3.-2.*f);vec2 u=i.xy+vec2(37.,17.)*i.z+f.xy;vec2 r=textureLod(uN,(u+.5)/256.,0.).xy;return mix(r.x,r.y,f.z);}\n" +
            "void main(){\n#ifdef TROUS\nif(dot(uCut.xyz,vP)>uCut.w)discard;\n#endif\nvec3 V=normalize(uEye-vP);float d=length(uEye-vP);vec3 N=normalize(vN);bool back=!gl_FrontFacing;" +
            "\n#ifdef TROUS\nif(vV<1.&&uPass==0){float n=vn(vP*90.)*.65+vn(vP*260.)*.35;if(n>vV*1.1)discard;}\n#endif\n" +
            "if(uPass==2){float r=pow(1.-abs(dot(N,V)),1.5);float a=.16+.5*r;o=vec4(vec3(1.,.74,.25)*a,a);return;}vec3 b=vC.rgb*vC.rgb;int k=int(vA.w+.5);" +
            "if(uPass==1){float r=pow(1.-abs(dot(N,V)),2.2);float a=(.05+.5*r)*vV;o=vec4(sqrt(b)*a*1.1,a);return;}" +
            // Coupe : l'intérieur des volumes est montré en aplat, un peu plus clair
            "if(back&&dot(uCut.xyz,uCut.xyz)<.5){N=-N;back=false;}if(!back&&dot(N,V)<-.2)N=-N;if(back){float g=vn(vP*420.);vec3 c=b*(1.05+.25*g)+.03;c=mix(c,vec3(1.,.8,.3),vC.a*.45);o=vec4(sqrt(c),1.);return;}" +
            "float z=smoothstep(.35,.65,vZ);if(z>0.){vec3 s2=k==1?vec3(.70,.63,.53):k==2?vec3(.47,.60,.67):vec3(.80,.70,.52);b=mix(b,s2,z);if(z>.5&&(k==1||k==2))k=6;}float near=clamp(1.6-d*1.1,0.,1.);float gl=.35,sh=30.,wrap=.15;vec3 sss=vec3(0.);" +
            "if(k==1){vec3 ax=vA.xyz;vec3 q=vP-ax*dot(vP,ax);float f=vn(q*760.+ax*dot(vP,ax)*26.);float f2=vn(q*230.+ax*dot(vP,ax)*9.);b*=.74+.38*f2+.34*(f-.5)*(.4+.6*near);b=mix(b,b*vec3(1.35,1.2,1.15)+.02,smoothstep(.62,.9,f)*.4);gl=.34;sh=26.;wrap=.25;sss=vec3(.10,.012,.008);}" +
            "else if(k==2){float f=vn(vP*170.)*.6+vn(vP*620.)*.4;b*=.80+.34*f;b=mix(b,b*vec3(.86,.72,.55),smoothstep(.55,.85,vn(vP*42.))*.45);gl=.13;sh=14.;wrap=.12;}" +
            "else if(k==3){float f=vn(vP*900.);b*=.93+.1*vn(vP*36.)+.08*(f-.5)*near;gl=.16;sh=16.;wrap=.32;sss=vec3(.11,.03,.016);}" +
            "else if(k==4){float f=vn(vP*130.);b*=.86+.24*f;N=normalize(N+(vec3(vn(vP*380.),vn(vP*380.+7.),vn(vP*380.+13.))-.5)*.16*near);gl=.75;sh=60.;wrap=.22;sss=b*.12;}" +
            "else if(k==5){gl=.55;sh=44.;wrap=.2;b*=.9+.16*vn(vP*300.);}" +
            "else if(k==6){vec3 ax=vA.xyz;vec3 q=vP-ax*dot(vP,ax);b*=.86+.24*vn(q*640.+ax*dot(vP,ax)*30.);gl=.3;sh=24.;}" +
            "else if(k==7){float f=vn(vP*240.);b*=.8+.36*f;N=normalize(N+(vec3(f,vn(vP*240.+5.),vn(vP*240.+9.))-.5)*.35);gl=.45;sh=30.;wrap=.3;sss=vec3(.06,.04,.01);}" +
            "float nk=dot(N,uKey),nf=dot(N,uFill);float kd=max(0.,(nk+wrap)/(1.+wrap)),fd=max(0.,(nf+wrap)/(1.+wrap));" +
            "vec3 H=normalize(uKey+V);float sp=pow(max(dot(N,H),0.),sh)*gl;float fr=pow(1.-max(dot(N,V),0.),4.);" +
            "vec3 c=b*(vec3(1.18,1.12,1.03)*kd+vec3(.28,.33,.42)*fd+mix(vec3(.10,.085,.08),vec3(.17,.19,.23),N.y*.5+.5))+sss*(1.-abs(nk))*.8+vec3(1.,.97,.92)*sp*.42+vec3(.5,.6,.75)*fr*(.08+gl*.22);" +
            "c=mix(c,vec3(1.,.72,.2)*(.35+.9*kd)+vec3(.9,.7,.3)*fr,vC.a*(.42+.10*sin(uT*4.)));" +
            "c*=uDim;c=c/(1.+max(c.r,max(c.g,c.b))*.18);o=vec4(sqrt(max(c,0.)),1.);}\n";

    private int prog, vao, tex;
    private final int[] progs = new int[2];
    private boolean fading;
    private final int[] buf = new int[2];
    private int uVP, uPar, uPass, uEye, uKey, uFill, uCut, uT, uDim;
    private Model model;
    private FloatBuffer par;
    private int rows;
    private boolean needPar;
    private final java.util.ArrayList<int[]> solid = new java.util.ArrayList<>(), clear = new java.util.ArrayList<>();
    float time, dim = 1;
    private int shownSelected = -2;

    void init() {
        progs[0] = GlUtil.program(VS, FS.replace("%s", ""));
        progs[1] = GlUtil.program(VS, FS.replace("%s", "#define TROUS"));
        noise();
        vao = 0;
        model = null;
    }

    private void use(int p) {
        prog = p;
        glUseProgram(p);
        uVP = glGetUniformLocation(prog, "uVP");
        uPar = glGetUniformLocation(prog, "uPar");
        uPass = glGetUniformLocation(prog, "uPass");
        uEye = glGetUniformLocation(prog, "uEye");
        uKey = glGetUniformLocation(prog, "uKey");
        uFill = glGetUniformLocation(prog, "uFill");
        uCut = glGetUniformLocation(prog, "uCut");
        uT = glGetUniformLocation(prog, "uT");
        uDim = glGetUniformLocation(prog, "uDim");
        glUniform1i(glGetUniformLocation(prog, "uN"), 3);
    }

    /** Texture de bruit (deux tranches voisines dans R et V), attachée pour de bon à l'unité 3. */
    private static void noise() {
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
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, t[0]);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RG8, 256, 256, 0, GL_RG, GL_UNSIGNED_BYTE, b);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glActiveTexture(GL_TEXTURE0);
    }

    void set(Model m) {
        if (m == model) return;
        int[] id = new int[1];
        if (vao != 0) {
            glDeleteVertexArrays(1, new int[]{vao}, 0);
            glDeleteBuffers(2, buf, 0);
            glDeleteTextures(1, new int[]{tex}, 0);
            vao = 0;
        }
        model = m;
        if (m == null) return;
        Body b = m.body;
        glGenVertexArrays(1, id, 0);
        vao = id[0];
        glGenBuffers(2, buf, 0);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buf[0]);
        b.vertices.position(0);
        glBufferData(GL_ARRAY_BUFFER, b.nv * Body.STRIDE, b.vertices, GL_STATIC_DRAW);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buf[1]);
        b.indices.position(0);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, b.ni * 4, b.indices, GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_UNSIGNED_SHORT, true, Body.STRIDE, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribIPointer(1, 1, GL_UNSIGNED_SHORT, Body.STRIDE, 6);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 2, GL_BYTE, true, Body.STRIDE, 8);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 1, GL_UNSIGNED_BYTE, true, Body.STRIDE, 10);
        glBindVertexArray(0);
        rows = (b.parts.length + ROW - 1) / ROW;
        par = ByteBuffer.allocateDirect(rows * ROW * 4 * 16).order(ByteOrder.nativeOrder()).asFloatBuffer();
        glGenTextures(1, id, 0);
        tex = id[0];
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, ROW * 4, rows, 0, GL_RGBA, GL_FLOAT, null);
        needPar = true;
    }

    /** Une fois par image. */
    void update(float dt) {
        if (model == null) return;
        time = (time + dt) % 600;
        boolean moved = model.update(dt);
        if (!moved && !needPar && shownSelected == model.selected) return;
        needPar = false;
        shownSelected = model.selected;
        for (Body.Part p : model.body.parts) {
            int o = p.index * 16;
            for (int k = 0; k < 3; k++) {
                par.put(o + k, p.lo[k]);
                par.put(o + 4 + k, p.hi[k] - p.lo[k]);
                par.put(o + 8 + k, p.rgb[k]);
                par.put(o + 12 + k, p.axis[k]);
            }
            par.put(o + 3, model.vis[p.index]);
            par.put(o + 7, model.ghost[p.index]);
            par.put(o + 11, p.index == model.selected ? 1 : 0);
            par.put(o + 15, p.kind);
        }
        par.position(0);
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, ROW * 4, rows, GL_RGBA, GL_FLOAT, par);
        fading = false;
        for (float v : model.vis) fading |= v > 0 && v < 1;
    }

    /** Téléphones d'avant 2021 : on passe plus tôt aux maillages allégés. */
    static final boolean OLD = android.os.Build.VERSION.SDK_INT < 31;
    int triangles;

    int calls() {
        return solid.size() + clear.size();
    }

    /** Écart toléré à l'écran (pixels) avant de passer à un maillage plus fin. */
    float tolerance = OLD ? 1.3f : 0.6f;

    /**
     * Choisit ce qui sera tracé : hors de l'image, rien ; petit ou loin, la version allégée dont l'écart
     * ne se voit pas. scale : pixels pour un objet d'un mètre à un mètre ; margin : écart entre les yeux.
     */
    void cull(float[] vp, float[] eye, float scale, float margin) {
        if (model == null) return;
        float[][] pl = new float[4][4];
        for (int k = 0; k < 4; k++) {
            float s = (k & 1) == 0 ? 1 : -1, l = 0;
            for (int i = 0; i < 4; i++) pl[k][i] = vp[i * 4 + 3] + s * vp[i * 4 + k / 2];
            for (int i = 0; i < 3; i++) l += pl[k][i] * pl[k][i];
            l = (float) Math.sqrt(l);
            for (int i = 0; i < 4; i++) pl[k][i] /= l;
        }
        triangles = 0;
        runs(solid, model.vis, pl, eye, scale, margin);
        runs(clear, model.ghost, pl, eye, scale, margin);
    }

    private void runs(java.util.ArrayList<int[]> out, float[] v, float[][] pl, float[] eye, float scale, float margin) {
        out.clear();
        // Une liste par niveau : les structures voisines d'un même niveau se suivent et se tracent d'un coup
        int[][] cur = new int[3][];
        for (Body.Part p : model.body.parts) {
            if (v[p.index] <= 0) continue;
            float x = (p.lo[0] + p.hi[0]) / 2, y = (p.lo[1] + p.hi[1]) / 2, z = (p.lo[2] + p.hi[2]) / 2;
            float dx = p.hi[0] - x, dy = p.hi[1] - y, dz = p.hi[2] - z, r = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + margin;
            boolean in = true;
            for (float[] q : pl) in &= q[0] * x + q[1] * y + q[2] * z + q[3] > -r;
            if (!in) continue;
            x -= eye[0];
            y -= eye[1];
            z -= eye[2];
            float px = scale / Math.max(0.02f, (float) Math.sqrt(x * x + y * y + z * z) - r);
            if (r * 2 * px < 1.5f + tolerance) continue;
            int level = 0;
            for (int k = 0; k < p.lodError.length; k++) if (p.lodError[k] * px < tolerance) level = k + 1;
            int i0 = level == 0 ? p.i0 : p.lodStart[level - 1], n = 3 * (level == 0 ? p.tn : p.lodCount[level - 1]);
            triangles += n / 3;
            int[] c = cur[level];
            if (c != null && c[0] + c[1] == i0) c[1] += n;
            else out.add(cur[level] = new int[]{i0, n});
        }
    }

    /** vp et eye dans le repère du corps ; key, fill : directions des deux lumières. */
    void draw(float[] vp, float[] eye, float[] key, float[] fill) {
        if (model == null || vao == 0) return;
        use(progs[fading || model.cutAxis != 0 ? 1 : 0]);
        glUniformMatrix4fv(uVP, 1, false, vp, 0);
        glUniform3f(uEye, eye[0], eye[1], eye[2]);
        glUniform3f(uKey, key[0], key[1], key[2]);
        glUniform3f(uFill, fill[0], fill[1], fill[2]);
        float[] c = model.plane();
        if (c == null) glUniform4f(uCut, 0, 0, 0, 1);
        else glUniform4f(uCut, c[0], c[1], c[2], c[3]);
        glUniform1f(uT, time);
        glUniform1f(uDim, dim);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, tex);
        glUniform1i(uPar, 0);
        glBindVertexArray(vao);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glCullFace(GL_BACK);
        glUniform1i(uPass, 0);
        for (int[] r : solid) glDrawElements(GL_TRIANGLES, r[1], GL_UNSIGNED_INT, r[0] * 4);
        // La structure choisie se devine à travers ce qui la cache
        int sel = model.selected;
        if (sel >= 0 && model.vis[sel] > 0.5f && model.isolated == null) {
            Body.Part p = model.body.parts[sel];
            glEnable(GL_BLEND);
            glEnable(GL_CULL_FACE);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            glDepthFunc(GL_GREATER);
            glUniform1i(uPass, 2);
            glDrawElements(GL_TRIANGLES, p.tn * 3, GL_UNSIGNED_INT, p.i0 * 4);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(true);
            glDisable(GL_BLEND);
        }
        if (!clear.isEmpty()) {
            glEnable(GL_BLEND);
            glEnable(GL_CULL_FACE);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            glUniform1i(uPass, 1);
            for (int[] r : clear) glDrawElements(GL_TRIANGLES, r[1], GL_UNSIGNED_INT, r[0] * 4);
            glDepthMask(true);
            glDisable(GL_BLEND);
        }
        glDisable(GL_CULL_FACE);
        glBindVertexArray(0);
    }

}
