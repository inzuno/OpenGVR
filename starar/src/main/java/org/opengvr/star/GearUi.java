package org.opengvr.star;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Pages « Mon matériel » et « Aperçu du cadrage » de StarAR. */
final class GearUi {
    private static final float[] BARLOW = {0.5f, 1, 1.5f, 2, 2.5f, 3, 5};
    private static final String[] TITLES = {"Boîtiers photo (reflex ou hybride)", "Objectifs", "Télescopes et lunettes", "Oculaires"};
    private static final String[] ADD = {"＋ Ajouter un boîtier", "＋ Ajouter un objectif", "＋ Ajouter un télescope ou une lunette", "＋ Ajouter un oculaire"};

    final Gear gear;
    private final StarArActivity a;
    private FieldView frame;
    private LinearLayout preview;

    GearUi(StarArActivity a, Gear gear) {
        this.a = a;
        this.gear = gear;
    }

    // --- Cadre dans le ciel en direct ---

    void attachFrame(FrameLayout root) {
        frame = new FieldView(a);
        frame.setVisibility(View.GONE);
        root.addView(frame, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** Appelé régulièrement : suit le zoom. Rectangle pour un appareil photo, cercle pour un oculaire. */
    void updateFrame(boolean sky, float scaleX, float scaleY) {
        Gear.Setup s = sky ? gear.current() : null;
        frame.setVisibility(s == null ? View.GONE : View.VISIBLE);
        if (s == null) return;
        float[] f = gear.field(s);
        frame.set(f[0], f[1], s.eyepiece != null, scaleX, scaleY, caption(s), a.col(Color.rgb(255, 210, 90)));
    }

    private String caption(Gear.Setup s) {
        float[] f = gear.field(s);
        return s.name() + " · " + (s.eyepiece != null ? "×" + Math.round(gear.magnification(s)) + " · " + Gear.degrees(f[0])
                : Math.round(gear.focal(s)) + " mm (équiv. " + Math.round(gear.equivalent(s)) + ") · " + Gear.degrees(f[0]) + " × " + Gear.degrees(f[1]));
    }

    // --- Page « Mon matériel » ---

    void showGear() {
        a.openSettingsPage("Mon matériel");
        Gear.Setup s = gear.current();
        boolean any = !gear.setups().isEmpty();
        a.section("Cadre dans le ciel");
        if (any) {
            a.row("Montage affiché", s == null ? "aucun" : s.name(), this::showSetups);
            if (s != null) {
                note(gear.describe(s));
                addControls(a.settingsBox(), s, this::showGear, null);
            }
        } else {
            note("Ajoutez un boîtier et un objectif, un boîtier et un télescope, ou un télescope et un oculaire : "
                    + "StarAR calcule le champ couvert et le dessine à l'échelle dans le ciel "
                    + "(rectangle pour une photo, cercle pour un oculaire).");
        }
        for (int k = 0; k < 4; k++) {
            int kind = k;
            a.section(TITLES[k]);
            for (Gear.Item t : gear.of(k)) a.row(t.name, details(t), () -> edit(kind, t));
            a.row(ADD[k], null, () -> edit(kind, null));
        }
        a.section("");
        a.row("◀ Retour aux réglages", null, a::showOptions);
    }

    private static String n(float v) {
        return SkyGuide.fmt(v, Math.abs(v - Math.round(v)) < 0.05f ? 0 : 1);
    }

    private static String details(Gear.Item t) {
        switch (t.kind) {
            case Gear.CAMERA:
                return n(t.a) + " × " + n(t.b) + " mm";
            case Gear.LENS:
                return t.a == t.b ? n(t.a) + " mm" : n(t.a) + "–" + n(t.b) + " mm";
            case Gear.SCOPE:
                return "Ø " + n(t.a) + " · F " + n(t.b) + " mm";
            default:
                return n(t.a) + " mm · " + n(t.b) + "°";
        }
    }

    private void note(String t) {
        TextView v = new TextView(a);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        v.setTextColor(a.col(Color.rgb(190, 205, 230)));
        v.setPadding(a.dp(12), a.dp(4), a.dp(12), a.dp(4));
        a.settingsBox().addView(v);
    }

    private void showSetups() {
        a.openSettingsPage("Montage affiché");
        a.row((gear.chosen < 0 ? "●  " : "○  ") + "Aucun cadre", null, () -> choose(-1));
        List<Gear.Setup> l = gear.setups();
        for (int i = 0; i < l.size(); i++) {
            int k = i;
            a.row((i == gear.chosen ? "●  " : "○  ") + l.get(i).name() + "\n" + gear.describe(l.get(i)), null, () -> choose(k));
        }
        a.section("");
        a.row("◀ Retour à mon matériel", null, this::showGear);
    }

    private void choose(int i) {
        gear.chosen = i;
        gear.save();
        showGear();
    }

    /** Réglages du montage : focale du zoom, sens de l'appareil, lentille de Barlow. live : suivi pendant le glissement. */
    private void addControls(LinearLayout box, Gear.Setup s, Runnable rebuild, Runnable live) {
        LinearLayout line = new LinearLayout(a);
        line.setGravity(Gravity.CENTER_HORIZONTAL);
        if (s.camera != null) {
            line.addView(a.button(gear.upright ? "Cadre vertical" : "Cadre horizontal", v -> {
                gear.upright = !gear.upright;
                gear.save();
                rebuild.run();
            }));
        }
        if (s.scope != null) {
            line.addView(a.button(gear.barlow == 1 ? "Sans Barlow" : (gear.barlow < 1 ? "Réducteur ×" : "Barlow ×") + n(gear.barlow), v -> {
                int i = 0;
                while (i < BARLOW.length && BARLOW[i] <= gear.barlow + 0.01f) i++;
                gear.barlow = BARLOW[i % BARLOW.length];
                gear.save();
                rebuild.run();
            }));
        }
        if (s.lens != null && s.lens.b > s.lens.a) {
            a.addSlider(box, "Focale", " mm", s.lens.a, s.lens.b, gear.focal(s), 1, v -> {
                gear.focal = v;
                gear.save();
                if (live != null) live.run();
            });
        }
        box.addView(line);
    }

    // --- Ajout et modification ---

    private void edit(int kind, Gear.Item old) {
        if (kind != Gear.CAMERA) {
            form(kind, old, 0, 0);
            return;
        }
        a.openSettingsPage("Taille du capteur");
        for (int i = 0; i < Gear.SENSORS.length; i++) {
            boolean other = i >= Gear.SENSOR.length;
            float w = other ? 0 : Gear.SENSOR[i][0], h = other ? 0 : Gear.SENSOR[i][1];
            boolean cur = old != null && !other && Math.abs(old.a - w) < 0.05f && Math.abs(old.b - h) < 0.05f;
            a.row((cur ? "●  " : "○  ") + Gear.SENSORS[i], other ? null : n(w) + " × " + n(h) + " mm", () -> form(Gear.CAMERA, old, w, h));
        }
        a.section("");
        a.row("◀ Retour à mon matériel", null, this::showGear);
    }

    private EditText field(LinearLayout box, String title, String hint, String value, boolean number) {
        TextView t = new TextView(a);
        t.setText(title);
        t.setPadding(0, a.dp(8), 0, 0);
        EditText e = new EditText(a);
        e.setSingleLine(true);
        if (number) {
            e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            e.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
        }
        e.setHint(hint);
        e.setText(value);
        if (a.isNight()) {
            t.setTextColor(a.col(Color.WHITE));
            e.setTextColor(a.col(Color.WHITE));
            e.setHintTextColor(Color.rgb(90, 0, 0));
            e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(120, 0, 0)));
        }
        box.addView(t);
        box.addView(e);
        return e;
    }

    private static float number(EditText e) {
        try {
            return Float.parseFloat(e.getText().toString().trim().replace(',', '.'));
        } catch (NumberFormatException x) {
            return 0;
        }
    }

    private void form(int kind, Gear.Item old, float w, float h) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(22), a.dp(6), a.dp(22), 0);
        String va = old == null ? "" : dot(old.a), vb = old == null ? "" : dot(old.b);
        String[] ex = {"ex. Sony A6500", "ex. Tamron 18-300", "ex. Newton 200/1000", "ex. Plössl 25 mm"};
        EditText name = field(box, "Nom (facultatif)", ex[kind], old == null ? "" : old.name, false), ea = null, eb = null;
        if (kind == Gear.CAMERA && w == 0) {
            ea = field(box, "Largeur du capteur (mm)", "23.5", va, true);
            eb = field(box, "Hauteur du capteur (mm)", "15.6", vb, true);
        } else if (kind == Gear.LENS) {
            ea = field(box, "Focale la plus courte (mm)", "18", va, true);
            eb = field(box, "Focale la plus longue (mm, vide si fixe)", "300", vb, true);
        } else if (kind == Gear.SCOPE) {
            ea = field(box, "Diamètre (mm)", "200", va, true);
            eb = field(box, "Distance focale (mm)", "1000", vb, true);
        } else if (kind == Gear.EYEPIECE) {
            ea = field(box, "Focale de l'oculaire (mm)", "25", va, true);
            eb = field(box, "Champ apparent (degrés, 52 si inconnu)", "52", vb, true);
        }
        EditText fa = ea, fb = eb;
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(box);
        AlertDialog.Builder b = a.dialog().setTitle((old == null ? "Ajouter : " : "Modifier : ") + Gear.KIND[kind]).setView(sv)
                .setPositiveButton("Enregistrer", null).setNegativeButton("Annuler", null);
        if (old != null) b.setNeutralButton("Supprimer", (d, x) -> {
            Gear.Setup before = gear.current();
            gear.items.remove(old);
            gear.keep(before);
            gear.save();
            showGear();
        });
        AlertDialog d = b.show();
        a.styleDialog(d);
        d.setOnDismissListener(x -> a.fullScreen());   // le clavier fait revenir les barres du système
        // Le bouton vérifie les valeurs avant de fermer
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            float x = fa == null ? w : number(fa), y = fb == null ? h : number(fb);
            if (kind == Gear.LENS && y == 0) y = x;
            if (kind == Gear.EYEPIECE && y == 0) y = 52;
            if (kind == Gear.LENS && y < x) {
                float z = x;
                x = y;
                y = z;
            }
            boolean okA = x >= 1 && x <= 20000, okB = y >= 1 && y <= 50000 && (kind != Gear.EYEPIECE || y <= 130);
            if (!okA && fa != null) fa.setError("Valeur à saisir");
            if (!okB && fb != null) fb.setError("Valeur à vérifier");
            if (!okA || !okB) return;
            Gear.Setup before = gear.current();
            Gear.Item t = old == null ? new Gear.Item() : old;
            t.kind = kind;
            t.a = x;
            t.b = y;
            t.name = name.getText().toString().trim();
            if (t.name.isEmpty()) {
                t.name = kind == Gear.CAMERA ? "Boîtier " + n(x) + " × " + n(y) : kind == Gear.LENS ? "Objectif " + details(t)
                        : kind == Gear.SCOPE ? "Télescope " + n(x) + "/" + n(y) : "Oculaire " + n(x) + " mm";
            }
            if (old == null) gear.items.add(t);
            gear.keep(before);
            gear.save();
            d.dismiss();
            showGear();
        });
    }

    private static String dot(float v) {
        return v == Math.round(v) ? String.valueOf(Math.round(v)) : String.valueOf(v);
    }

    // --- Aperçu du cadrage ---

    private String title;
    private float[] dir;
    private float size;
    private int shown;

    /** size : grand axe apparent de l'astre en degrés, 0 si inconnu ou ponctuel. */
    void showPreview(String title, float[] dir, float size) {
        if (gear.setups().isEmpty()) {
            showGear();
            return;
        }
        this.title = title;
        this.dir = dir;
        this.size = size;
        shown = Math.max(0, gear.chosen);
        build();
    }

    boolean closePreview() {
        if (preview == null) return false;
        ((FrameLayout) preview.getParent()).removeView(preview);
        preview = null;
        return true;
    }

    private void build() {
        closePreview();
        List<Gear.Setup> l = gear.setups();
        shown = (shown + l.size()) % l.size();
        Gear.Setup s = l.get(shown);
        boolean port = a.portrait();
        preview = new LinearLayout(a);
        preview.setOrientation(port ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        preview.setBackgroundColor(a.isNight() ? Color.BLACK : Color.rgb(8, 13, 30));
        preview.setClickable(true);
        PreviewView view = new PreviewView(a);
        view.night = a.isNight();
        view.center(dir, a.zenith(), a.ephemeris());
        LinearLayout side = new LinearLayout(a);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = text(20, Color.rgb(150, 195, 255));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setText(a.nt(title));
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(a.button("✕", v -> closePreview()));
        side.addView(head);
        TextView info = text(14, Color.rgb(225, 230, 240));
        Runnable update = () -> {
            float[] f = gear.field(s);
            view.field(f[0], f[1], s.eyepiece != null);
            info.setText(s.name() + "\n" + gear.describe(s) + verdict(f));
        };
        side.addView(info);
        addControls(side, s, this::build, update);
        if (l.size() > 1) {
            LinearLayout nav = new LinearLayout(a);
            nav.setGravity(Gravity.CENTER_HORIZONTAL);
            nav.addView(a.button("‹ Montage", v -> {
                shown--;
                build();
            }));
            nav.addView(a.button("Montage ›", v -> {
                shown++;
                build();
            }));
            side.addView(nav);
        }
        Button live = a.button("Afficher ce cadre dans le ciel", v -> {
            gear.chosen = shown;
            gear.save();
            closePreview();
        });
        ((LinearLayout.LayoutParams) live.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;
        side.addView(live);
        TextView help = text(12, Color.rgb(150, 165, 190));
        help.setText("Tailles réelles, haut de l'image vers le zénith. Glisser pour décaler. Les télescopes retournent souvent l'image.");
        side.addView(help);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(side);
        if (port) {
            preview.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
            preview.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        } else {
            preview.addView(view, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.3f));
            preview.addView(sv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
        a.root().addView(preview, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        update.run();
    }

    void rotated() {
        if (preview != null) build();
    }

    private TextView text(float sp, int color) {
        TextView t = new TextView(a);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(a.col(color));
        t.setPadding(0, a.dp(3), 0, a.dp(3));
        return t;
    }

    private String verdict(float[] f) {
        if (size <= 0) return "";
        float min = Math.min(f[0], f[1]), max = Math.max(f[0], f[1]);
        String s = "\nTaille de l'astre : " + Gear.degrees(size) + " · ";
        if (size > max) return s + "dépasse du champ";
        if (size > min) return s + "ne tient que dans la longueur du cadre";
        float pc = 100 * size / min;
        return s + "tient dans le champ (" + (pc < 1 ? "moins de 1" : String.valueOf(Math.round(pc))) + " % " + (f[0] == f[1] ? "du diamètre)" : "du petit côté)");
    }
}
