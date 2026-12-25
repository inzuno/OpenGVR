package org.opengvr.anato;

import static android.opengl.GLES30.*;

import android.app.Activity;
import android.content.SharedPreferences;
import android.opengl.Matrix;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.AimSource;
import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.PassthroughLayer;
import org.opengvr.core.VrPermissions;
import org.opengvr.core.VrScene;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;
import org.opengvr.core.gl.GlUtil;
import org.opengvr.core.ui.UiPanel;

import java.util.HashSet;
import java.util.Set;

/** AnatoGVR dans le casque : le corps grandeur nature devant soi, couche par couche. */
public class AnatoVrActivity extends Activity implements VrScene, GearVrController.Listener, ControllerEvents.Handler, HeadsetPad.Listener {
    private static final float FLOOR = -1.6f, DIST = 1.75f;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private VrSettings settings;
    private GearVrController controller;
    private PassthroughLayer camera;
    private SharedPreferences prefs;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad pad = new HeadsetPad(this);
    private final AimSource aimSource = new AimSource();
    private final BodyGl gl = new BodyGl();
    private final VrPanels.Stages stages = new VrPanels.Stages();
    private final VrPanels.Sheet sheet = new VrPanels.Sheet();
    private Texts texts;
    private volatile Model model;
    private volatile boolean cam;
    private volatile int who;
    private volatile boolean real;
    private String race, dog;
    private int busy;
    // Placement du corps : point du corps amené devant les yeux, échelle, orientation
    private volatile float gx, gy = 0.88f, gz, gScale = 1, gYaw, gH = FLOOR + 0.88f;
    private float cx, cy = 0.88f, cz, scale = 1, yaw, hy = FLOOR + 0.88f;
    private volatile boolean flat;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // Essais à distance : s'afficher par-dessus l'écran verrouillé, sans le déverrouiller
        if (org.opengvr.core.DebugMode.on(this) && getIntent().getBooleanExtra("essai", false) && android.os.Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        VrPermissions.check(this);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        settings = VrSettings.load(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        camera = new PassthroughLayer(this);
        who = prefs.getInt("anato_corps", prefs.getBoolean("anato_femme", false) ? Body.WOMAN : Body.MAN);
        race = prefs.getString("anato_race", "Européen");
        dog = prefs.getString("anato_chien", AnatoActivity.DOG_FIRST);
        Model.coat = org.opengvr.core.DebugMode.on(this) && getIntent().getBooleanExtra("pelage", false) ? Model.SHOWN : prefs.getInt(Model.COAT, Model.CLEAR);
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("race")) {
            who = Body.CAT;
            race = getIntent().getStringExtra("race");
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("chien")) {
            who = Body.DOG;
            dog = getIntent().getStringExtra("chien");
        }
        stages.setPlacement(0.86f, 1.75f, 0.02f);
        stages.yawDeg = 35;
        sheet.setPlacement(1.06f, 1.75f, 0.02f);
        sheet.yawDeg = -37;
        sheet.setVisible(false);
        flat = org.opengvr.core.DebugMode.on(this) && getIntent().getBooleanExtra("flat", false);
        vrView = new VrView(this, this, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        load(who >= Body.CAT ? Model.first(who) : 1);      // au lancement : sous la peau
    }

    private void load(int stage) {
        int id = ++busy;
        int f = who;
        String r = breed();
        refresh();
        new Thread(() -> {
            try {
                if (texts == null) texts = new Texts(this);
                Model m = new Model(Body.load(this, f, texts.race(f, r)));
                m.stage = stage;
                ui.post(() -> {
                    if (id != busy) return;
                    boolean frame = model == null || model.body.who != f || model.body.animal();
                    model = m;
                    if (frame) whole();
                    if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("couche")) setStage(getIntent().getIntExtra("couche", 0));
                    if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("cherche")) {
                        java.util.List<Body.Part> l = texts.search(m.body, getIntent().getStringExtra("cherche"));
                        if (!l.isEmpty()) {
                            m.stage = m.stageFor(l.get(0));
                            select(l.get(0));
                            focus(l.get(0));
                        }
                    }
                    refresh();
                    if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("fiche")) after = getIntent().hasExtra("systeme") ? () -> showSystem(getIntent().getIntExtra("systeme", 0)) : this::showRace;
                    if (after != null) after.run();
                    after = null;
                });
            } catch (Throwable e) {
                android.util.Log.e("AnatoGVR", "Chargement", e);
            }
        }, "corps").start();
    }

    private Runnable after;

    private void showRace() {
        Race r = model.body.race;
        if (r == null) return;
        model.select(-1);
        sheet.page(r.name, (r.dog ? "Race de chien · " : "Race de chat · ") + r.weight, 0xFFFFC98A, r.text(), "Illustration : le modèle est déformé pour évoquer la race", "Race suivante ›");
        pageSystem = -1;
    }

    private void showSystem(int k) {
        Texts.Page g = texts.system(model.body, k);
        model.select(-1);
        sheet.page(g.title, model.body.who == Body.DOG ? "Chez le chien" : model.body.animal() ? "Chez le chat" : "Chez l'humain", Body.SYS_COLOR[k], g.text, "Fiche rédigée pour " + BuildConfig.APP + "", "Système suivant ›");
        pageSystem = k;
    }

    private int pageSystem = -1;

    private void nextRace() {
        java.util.List<Race> l = texts.races(who);
        String next = l.get((l.indexOf(texts.race(who, breed())) + 1) % l.size()).name;
        if (who == Body.DOG) dog = next;
        else race = next;
        prefs.edit().putString("anato_race", race).putString("anato_chien", dog).apply();
        after = this::showRace;
        load(Model.coat == Model.SHOWN ? 0 : model.stage);
    }

    private String breed() {
        return who == Body.DOG ? dog : race;
    }

    private void refresh() {
        stages.yawDeg = who >= Body.CAT ? 41 : 35;      // un animal est plus large que l'humain
        sheet.yawDeg = who >= Body.CAT ? -42 : -37;
        Model m = model;
        stages.set(m == null ? 0 : m.stage, who, breed(), real, m == null ? 0 : m.cutAxis, cam);
    }

    private void setStage(int s) {
        Model m = model;
        if (m == null) return;
        m.stage = Math.max(Model.first(m.body.who), Math.min(Model.LAST, s));
        m.touch();
        refresh();
    }

    private void select(Body.Part p) {
        model.select(p.index);
        sheet.show(p, texts, model.isolated != null);
    }

    private void focus(Body.Part p) {
        gx = (p.lo[0] + p.hi[0]) / 2;
        gy = (p.lo[1] + p.hi[1]) / 2;
        gz = (p.lo[2] + p.hi[2]) / 2;
        gScale = Math.max(1, Math.min(9, 0.75f / p.size()));
        if (model.body.animal()) {
            float end = model.body.who == Body.DOG ? 0.36f : 0.55f;
            gH = -0.1f;
            gYaw = -(float) Math.atan2(gx >= -0.01f ? 1 : -1, Math.max(0, gz - end) * 3 - Math.max(0, -gz - end) * 2);
            return;
        }
        gH = gScale > 1.3f ? -0.05f : FLOOR + gy;
        if (Math.hypot(gx, gz + 0.03) > 0.03) gYaw = -(float) Math.atan2(gx, gz + 0.03f);
    }

    private void whole() {
        Model m = model;
        if (m != null && m.body.animal()) {
            // L'animal, agrandi ou à sa taille, posé sur un socle
            gx = 0;
            gy = m.body.lo[1];
            gz = (m.body.lo[2] + m.body.hi[2]) / 2;
            gScale = real ? m.body.race.real / m.body.race.unit() : 0.66f;
            gH = real ? m.body.who == Body.DOG ? -0.95f : -0.42f : -0.62f;
            gYaw = -0.95f;
            return;
        }
        gx = gz = 0;
        gy = 0.88f;
        gScale = 1;
        gH = FLOOR + 0.88f;
    }

    private void press(UiPanel p, int b) {
        Model m = model;
        if (m == null || b == UiPanel.NONE) return;
        if (p == stages) {
            if (b < Model.STAGES.length) setStage(b);
            else if (b == VrPanels.Stages.SEX) {
                who = (who + 1) % 4;
                prefs.edit().putInt("anato_corps", who).apply();
                sheet.setVisible(false);
                load(who == Body.WOMAN ? m.stage : who >= Body.CAT ? Model.first(who) : 1);
            } else if (b == VrPanels.Stages.RACE) {
                if (pageSystem < 0 && sheet.isVisible() && m.selected < 0) nextRace();
                else showRace();
            } else if (b == VrPanels.Stages.CUT) {
                m.cutAxis = (m.cutAxis + 1) % 4;
                m.touch();
            } else if (b == VrPanels.Stages.CAMERA) {
                if (!cam && checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{android.Manifest.permission.CAMERA}, 7);
                cam = !cam;
            } else if (b == VrPanels.Stages.WHOLE) {
                m.showAll();
                if (m.body.animal()) real = !real;
                whole();
            } else finish();
            refresh();
            return;
        }
        if (b == VrPanels.Sheet.CLOSE) {
            close();
            return;
        }
        if (b == VrPanels.Sheet.MORE) {
            sheet.more();
            return;
        }
        if (b == VrPanels.Sheet.NEXT) {
            if (pageSystem >= 0) showSystem((pageSystem + 1) % Body.SYSTEMS);
            else nextRace();
            return;
        }
        if (m.selected < 0) return;
        Body.Part s = m.body.parts[m.selected];
        if (b == VrPanels.Sheet.FOCUS) focus(s);
        else if (b == VrPanels.Sheet.SYSTEM) showSystem(s.sys);
        else if (b == VrPanels.Sheet.HIDE) {
            m.hide(s.index);
            close();
        } else {
            if (m.isolated != null) m.isolate(null);
            else {
                Set<Integer> only = new HashSet<>();
                only.add(s.index);
                m.isolate(only);
                focus(s);
            }
            select(s);
        }
    }

    private void close() {
        sheet.setVisible(false);
        if (model != null) model.select(-1);
    }

    private void back(boolean hold) {
        if (!hold && sheet.isVisible()) close();
        else if (!hold && model != null && model.isolated != null) model.isolate(null);
        else finish();
    }

    // --- Pointeur ---

    private volatile UiPanel pointed;
    private volatile int pointedButton = UiPanel.NONE;
    private volatile boolean held;
    private volatile float turned;
    private float lastAim;
    private final float[] aim = {0, 0, -1}, origin = new float[3];
    private boolean hand;

    private void down() {
        held = pointed == null;
        turned = 0;
    }

    private void up() {
        UiPanel p = pointed;
        boolean was = held;
        held = false;
        if (p != null && !was) {
            press(p, pointedButton);
            return;
        }
        if (!was || turned > 0.07f) return;
        // Désigner : rayon ramené dans le repère du corps
        vrView.queueEvent(() -> {
            Model m = model;
            if (m == null) return;
            float[] o = toBody(origin, true), d = toBody(aim, false);
            float l = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            int hit = m.pick(o, new float[]{d[0] / l, d[1] / l, d[2] / l});
            ui.post(() -> {
                if (hit >= 0) select(m.body.parts[hit]);
                else close();
            });
        });
    }

    /** Du monde (yeux à l'origine) au corps. */
    private float[] toBody(float[] v, boolean point) {
        float x = v[0], y = v[1], z = v[2];
        if (point) {
            y -= hy;
            z += DIST;
        }
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw), a = (c * x - s * z) / scale, b = (s * x + c * z) / scale;
        y /= scale;
        return point ? new float[]{a + cx, y + cy, b + cz} : new float[]{a, y, b};
    }

    // --- Rendu ---

    private int pFloor, pBase;
    private long last;
    private final float[] head = new float[9], m4 = new float[16], vp = new float[16], tmp = new float[16], pv = new float[16];

    @Override
    public int samples() {
        return BodyGl.OLD ? 2 : 4;
    }

    @Override
    public float renderScale() {
        return BodyGl.OLD ? 0.8f : 1f;
    }

    @Override
    public void onGlInit() {
        gl.init();
        gl.shells = BodyGl.OLD ? 5 : 10;
        if (BodyGl.OLD) gl.tolerance = getIntent().getIntExtra("tol", 25) / 10f;   // deux images à calculer
        pFloor = GlUtil.program("#version 300 es\nuniform mat4 uVP;out vec3 vP;void main(){vec2 q=vec2(gl_VertexID%2==0?-1.:1.,gl_VertexID<2?-1.:1.)*7.;vP=vec3(q.x,-1.6,q.y);gl_Position=uVP*vec4(vP,1.);}\n",
                "#version 300 es\nprecision highp float;in vec3 vP;out vec4 o;void main(){float r=length(vP.xz-vec2(0.,-1.75));vec2 g=abs(fract(vP.xz*2.)-.5);vec2 w=fwidth(vP.xz*2.);float l=max(smoothstep(.5-w.x*1.2,.5,g.x),smoothstep(.5-w.y*1.2,.5,g.y));" +
                        "float d=smoothstep(6.,.5,r);float ring=smoothstep(.02,.0,abs(r-.62));vec3 c=vec3(.10,.13,.17)*d+vec3(.16,.24,.31)*l*d*.7+vec3(.3,.7,.9)*ring*.5;c*=1.-.45*smoothstep(.5,.1,r);o=vec4(c,1.);}\n");
        // Socle rond du chat : 48 côtés (deux triangles chacun) puis le dessus
        pBase = GlUtil.program("#version 300 es\nuniform mat4 uVP;uniform vec3 uB;out vec3 vP,vN;void main(){int i=gl_VertexID/6,k=gl_VertexID%6;bool top=i>=48;i%=48;float u=float(i+(k==1||k==2||k==4?1:0))*6.2831853/48.;" +
                        "float r=uB.x,y;if(top){r*=k==0||k==3||k==5?(k==0?0.:1.):1.;if(k>2)r=0.;y=0.;vN=vec3(0.,1.,0.);}else{y=(k==2||k==4||k==5)?-uB.y:0.;vN=vec3(sin(u),0.,cos(u));}vP=vec3(sin(u)*r,y,cos(u)*r);gl_Position=uVP*vec4(vP+vec3(0.,uB.z,-1.75),1.);}\n",
                "#version 300 es\nprecision highp float;in vec3 vP,vN;uniform vec3 uB;out vec4 o;void main(){float r=length(vP.xz)/uB.x;vec3 c=mix(vec3(.13,.17,.22),vec3(.20,.25,.31),max(0.,vN.y))*(vN.y>.5?1.-.35*smoothstep(.75,.0,r):.55+.45*vN.z);" +
                        "c+=vec3(.3,.7,.9)*.6*smoothstep(.03,.0,abs(r-.97))*vN.y;if(vN.y<.5)c+=vec3(.3,.7,.9)*.4*smoothstep(.015,.0,abs(vP.y+.03));o=vec4(c,1.);}\n");
        glBindVertexArray(0);
        camera.init(settings);
        stages.glInit();
        sheet.glInit();
    }

    @Override
    public void onFrame(float[] rot) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0.016f : Math.min(0.08f, (now - last) / 1e9f);
        last = now;
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
        if (camera.isEnabled() != cam) camera.setEnabled(cam);
        camera.update();
        camera.recordHead(rot);
        System.arraycopy(flat ? new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1} : rot, 0, head, 0, 9);
        ControllerState cs = controller.getState();
        hand = aimSource.useController(cs);
        if (hand) {
            cs.pointingDirection(aim);
            origin[0] = settings.leftHanded ? -0.2f : 0.2f;
            origin[1] = -0.35f;
            origin[2] = -0.2f;
        } else {
            aim[0] = -head[2];
            aim[1] = -head[5];
            aim[2] = -head[8];
            origin[0] = origin[1] = origin[2] = 0;
        }
        // Tenir la gâchette et balayer : le corps tourne
        float a = (float) Math.atan2(aim[0], -aim[2]), da = a - lastAim;
        if (da > Math.PI) da -= 2 * Math.PI;
        if (da < -Math.PI) da += 2 * Math.PI;
        lastAim = a;
        if (held) {
            turned += Math.abs(da);
            if (turned > 0.07f) gYaw = yaw = yaw + da * 3;
        }
        float k = 1 - (float) Math.exp(-dt * 6);
        cx += (gx - cx) * k;
        cy += (gy - cy) * k;
        cz += (gz - cz) * k;
        hy += (gH - hy) * k;
        yaw += (gYaw - yaw) * k;
        scale *= (float) Math.pow(gScale / scale, k);
        UiPanel best = null;
        int id = UiPanel.NONE;
        for (UiPanel p : new UiPanel[]{stages, sheet}) {
            p.glUpdate();
            float r = (float) Math.toRadians(p.yawDeg), c = (float) Math.cos(r), s = (float) Math.sin(r);
            float[] o = {c * origin[0] - s * origin[2], origin[1], s * origin[0] + c * origin[2]}, d = {c * aim[0] - s * aim[2], aim[1], s * aim[0] + c * aim[2]}, out = new float[3];
            Integer h = p.hit(o, d, out);
            if (h != null) {
                best = p;
                id = h;
            }
        }
        if (!held) {
            pointed = best;
            pointedButton = id;
        }
        gl.set(model);
        gl.update(dt);
        if (org.opengvr.core.DebugMode.active() && now / 3_000_000_000L != (now - (long) (dt * 1e9)) / 3_000_000_000L) android.util.Log.i("AnatoGVR", Math.round(vrView.getRenderer().fps) + " images/s, " + gl.triangles / 1000 + " k triangles, " + gl.calls() + " traces");
    }

    @Override
    public void drawEye(int eye, float[] view, float[] proj) {
        float[] v = view;
        if (flat) {
            Matrix.setIdentityM(tmp, 0);
            Matrix.translateM(tmp, 0, (eye == 0 ? 1 : -1) * 0.0315f, 0, 0);
            v = tmp.clone();
        }
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        if (cam) {
            glBindVertexArray(0);
            camera.drawStabilized(eye, v, proj);
        }
        Matrix.multiplyMM(vp, 0, proj, 0, v, 0);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(true);
        glDepthFunc(GL_LEQUAL);
        if (!cam) {
            glUseProgram(pFloor);
            glUniformMatrix4fv(glGetUniformLocation(pFloor, "uVP"), 1, false, vp, 0);
            glBindVertexArray(0);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        }
        Model now = model;
        if (now != null && now.body.animal() && gScale < 1.2f && Math.abs(cy - now.body.lo[1]) < 0.05f) {
            glUseProgram(pBase);
            glUniformMatrix4fv(glGetUniformLocation(pBase, "uVP"), 1, false, vp, 0);
            glUniform3f(glGetUniformLocation(pBase, "uB"), Math.min(0.85f, (now.body.hi[2] - now.body.lo[2]) * 0.52f * scale), 0.06f, hy - 0.002f);
            glBindVertexArray(0);
            glDrawArrays(GL_TRIANGLES, 0, 576);
        }
        Matrix.setIdentityM(m4, 0);
        Matrix.translateM(m4, 0, 0, hy, -DIST);
        Matrix.rotateM(m4, 0, (float) Math.toDegrees(yaw), 0, 1, 0);
        Matrix.scaleM(m4, 0, scale, scale, scale);
        Matrix.translateM(m4, 0, -cx, -cy, -cz);
        Matrix.multiplyMM(pv, 0, vp, 0, m4, 0);
        if (eye == 0) {
            int[] vpt = new int[4];
            glGetIntegerv(GL_VIEWPORT, vpt, 0);
            gl.cull(pv, toBody(new float[]{0, 0, 0}, true), vpt[3] / 2f * proj[5], 0.07f / scale);
        }
        gl.draw(pv, toBody(new float[]{0, 0, 0}, true), unit(toBody(new float[]{-0.45f, 0.6f, 0.66f}, false)), unit(toBody(new float[]{0.85f, 0, 0.5f}, false)));
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        for (UiPanel p : new UiPanel[]{stages, sheet}) {
            Matrix.rotateM(tmp, 0, v, 0, p.yawDeg, 0, 1, 0);
            p.draw(tmp, proj);
        }
        dot(proj, v);
        glDisable(GL_BLEND);
    }

    private static float[] unit(float[] v) {
        float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        v[0] /= l;
        v[1] /= l;
        v[2] /= l;
        return v;
    }

    private int pDot;

    /** Point de visée et, avec la manette, fin trait depuis la main. */
    private void dot(float[] proj, float[] v) {
        if (pDot == 0 || !glIsProgram(pDot)) {
            pDot = GlUtil.program("#version 300 es\nuniform mat4 uVP;uniform vec3 uO,uD;out vec2 vU;out float vK;void main(){vec3 s=normalize(cross(uD,vec3(0.,1.,0.)));vec3 u=cross(s,uD);" +
                            "if(gl_VertexID<4){vec2 q=vec2(gl_VertexID%2==0?-1.:1.,gl_VertexID<2?-1.:1.);vU=q;vK=0.;gl_Position=uVP*vec4(uO+uD*1.7+(s*q.x+u*q.y)*.012,1.);}" +
                            "else{int i=gl_VertexID-4;float a=i<2?.12:1.68;vU=vec2(i%2==0?-1.:1.,0.);vK=1.;gl_Position=uVP*vec4(uO+uD*a+u*.0016*vU.x+s*.0016*vU.x,1.);}}\n",
                    "#version 300 es\nprecision mediump float;in vec2 vU;in float vK;out vec4 o;void main(){float a=vK>.5?.35*(1.-abs(vU.x)):smoothstep(1.,.6,length(vU));o=vec4(.75,.93,1.,a);}\n");
        }
        glUseProgram(pDot);
        Matrix.multiplyMM(vp, 0, proj, 0, v, 0);
        glUniformMatrix4fv(glGetUniformLocation(pDot, "uVP"), 1, false, vp, 0);
        glUniform3f(glGetUniformLocation(pDot, "uO"), origin[0], origin[1], origin[2]);
        glUniform3f(glGetUniformLocation(pDot, "uD"), aim[0], aim[1], aim[2]);
        glDisable(GL_DEPTH_TEST);
        glEnable(GL_BLEND);
        glBindVertexArray(0);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        if (hand) glDrawArrays(GL_TRIANGLE_STRIP, 4, 4);
        glEnable(GL_DEPTH_TEST);
    }

    // --- Commandes ---

    private void swipe(int d) {
        ui.post(() -> {
            Model m = model;
            if (m == null) return;
            if (d == ControllerEvents.SWIPE_UP) setStage(m.stage - 1);
            else if (d == ControllerEvents.SWIPE_DOWN) setStage(m.stage + 1);
            else gYaw += (d == ControllerEvents.SWIPE_LEFT ? -1 : 1) * (float) Math.PI / 4;
        });
    }

    @Override
    public void onControllerState(ControllerState s) {
        events.feed(s);
    }

    @Override
    public void onControllerStatus(GearVrController.Status s, String m) {
    }

    @Override
    public void onButtonDown(int b) {
        if (b == GearVrController.BTN_TRIGGER || b == GearVrController.BTN_TOUCHPAD) ui.post(this::down);
    }

    @Override
    public void onButtonUp(int b, boolean hold) {
        ui.post(() -> {
            if (b == GearVrController.BTN_TRIGGER || b == GearVrController.BTN_TOUCHPAD) up();
            else if (b == GearVrController.BTN_BACK) {
                if (!hold) back(false);
            } else if (b == GearVrController.BTN_HOME) recenter();
        });
    }

    @Override
    public void onLongPress(int b) {
        if (b == GearVrController.BTN_BACK) ui.post(this::finish);
    }

    @Override
    public void onSwipe(int d) {
        swipe(d);
    }

    @Override
    public void onHeadsetTap() {
        ui.post(() -> {
            down();
            ui.postDelayed(this::up, 60);
        });
    }

    @Override
    public void onHeadsetSwipe(int d) {
        swipe(d);
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(this::recenter);
    }

    @Override
    public void onHeadsetBack(boolean hold) {
        ui.post(() -> back(hold));
    }

    @Override
    public void onHeadsetHome(boolean hold) {
        ui.post(this::recenter);
    }

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
    }

    @Override
    protected void onPause() {
        camera.setEnabled(false);
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        return pad.onMotionEvent(e) || super.dispatchGenericMotionEvent(e);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (!pad.onMotionEvent(e) && e.getActionMasked() == MotionEvent.ACTION_UP) onHeadsetTap();
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (pad.onKeyEvent(e)) return true;
        int c = e.getKeyCode();
        if (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_UP && c == KeyEvent.KEYCODE_BACK) back(e.getEventTime() - e.getDownTime() > 700);
        return true;
    }
}
