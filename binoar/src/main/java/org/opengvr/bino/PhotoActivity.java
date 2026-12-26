package org.opengvr.bino;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Photos de BinoclAR : grille, puis photo avec les informations du paysage en superposition. */
public class PhotoActivity extends Activity implements PhotoView.Listener {
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, FULL = ViewGroup.LayoutParams.MATCH_PARENT;
    private float dp;
    private FrameLayout root;
    private GridView grid;
    private PhotoView photo;
    private LinearLayout bar;
    private TextView message;
    private LinearLayout low;
    private RangeBar range;
    private LinearLayout sliders;
    private Uri current;
    private byte[] jpeg;
    private PhotoData data;
    /** Vue avant le recalage, pour pouvoir l'annuler. */
    private float[] before;
    private float beforeTan;
    /** Photo importée en cours de calage : pas encore enregistrée ; panorama complet autour de sa position. */
    private boolean importing, askedPlace;
    private Panorama around;
    private Uri undo;
    private List<Uri> album = new java.util.ArrayList<>();
    private int position = -1, loading;
    /** Recalcul des noms d'une photo, ou null. */
    private BinoEngine engine;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        dp = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(6, 10, 22));
        root.setFitsSystemWindows(true);
        setContentView(root);
        Intent i = getIntent();
        Uri u = Intent.ACTION_SEND.equals(i.getAction()) ? (Uri) i.getParcelableExtra(Intent.EXTRA_STREAM) : i.getData();
        if (u != null) {
            open(u);
        } else {
            showGrid();
        }
    }

    private Button button(String text, Runnable r) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setSingleLine(true);
        b.setBackground(new SlantDrawable(Color.argb(190, 14, 24, 52), Color.rgb(120, 175, 255), 1.6f * dp));
        b.setStateListAnimator(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Math.round(44 * dp), 1);
        p.setMargins(Math.round(2 * dp), Math.round(3 * dp), Math.round(2 * dp), Math.round(3 * dp));
        b.setLayoutParams(p);
        return b;
    }

    private LinearLayout row(Button... buttons) {
        LinearLayout l = new LinearLayout(this);
        l.setBaselineAligned(false);
        for (Button b : buttons) {
            l.addView(b);
        }
        return l;
    }

    // --- Grille ---

    private void showGrid() {
        root.removeAllViews();
        photo = null;
        position = -1;
        loading++;   // une photo encore en lecture ne doit plus s'afficher
        stopEngine();
        List<Uri> all = PhotoStore.supported() ? PhotoStore.list(this) : new java.util.ArrayList<>();
        album = all;
        grid = new GridView(this);
        int cell = Math.round(118 * dp);
        grid.setColumnWidth(cell);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setVerticalSpacing(Math.round(4 * dp));
        grid.setHorizontalSpacing(Math.round(4 * dp));
        grid.setAdapter(new BaseAdapter() {
            @Override
            public int getCount() {
                return all.size();
            }

            @Override
            public Object getItem(int i) {
                return all.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View old, ViewGroup parent) {
                ImageView v = old instanceof ImageView ? (ImageView) old : new ImageView(PhotoActivity.this);
                v.setLayoutParams(new GridView.LayoutParams(FULL, cell));
                v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                v.setImageDrawable(null);
                Uri u = all.get(i);
                v.setTag(u);
                new Thread(() -> {
                    try {
                        Bitmap b = getContentResolver().loadThumbnail(u, new Size(cell, cell), null);
                        runOnUiThread(() -> {
                            if (u.equals(v.getTag())) {
                                v.setImageBitmap(b);
                            }
                        });
                    } catch (IOException | RuntimeException ignored) {
                        // vignette absente : case vide
                    }
                }).start();
                return v;
            }
        });
        grid.setOnItemClickListener((p, v, i, id) -> open(all.get(i)));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(6 * dp), Math.round(6 * dp), Math.round(6 * dp), 0);
        box.addView(row(button("◀ Caméra", this::finish), button("Importer une photo", this::pick)));
        if (all.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("Aucune photo pour l'instant.\nLe bouton rond de l'écran principal en prend une avec le nom des lieux dedans, et « Importer » les ajoute à une photo existante.");
            t.setTextColor(Color.rgb(200, 215, 240));
            t.setTextSize(16);
            t.setGravity(Gravity.CENTER);
            box.addView(t, new LinearLayout.LayoutParams(FULL, 0, 1));
        } else {
            box.addView(grid, new LinearLayout.LayoutParams(FULL, 0, 1));
        }
        root.addView(box);
    }

    @SuppressWarnings("deprecation")
    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, 3);
        } catch (ActivityNotFoundException e) {
            toast("Aucun sélecteur de fichiers");
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int code, int result, Intent i) {
        super.onActivityResult(code, result, i);
        if (code == 3 && result == RESULT_OK && i != null && i.getData() != null) {
            autoImport = true;
            open(i.getData());
        } else if (code == 4 && result == RESULT_OK) {
            afterDelete(null);
        }
    }

    /** Vrai après « Importer » : une photo sans informations passe directement au calage. */
    private boolean autoImport;

    // --- Photo ---

    private void open(Uri u) {
        int ticket = ++loading;
        stopEngine();
        new Thread(() -> {
            try {
                byte[] j = PhotoStore.read(this, u);
                PhotoData d = null;
                try {
                    d = PhotoData.read(j);
                } catch (IOException e) {
                    Log.w("Bino", "Photo", e);
                }
                Bitmap b = decode(j);
                PhotoData dd = d;
                runOnUiThread(() -> {
                    if (ticket == loading && !isDestroyed()) {
                        showPhoto(u, j, b, dd);
                        offerUndo();
                    }
                });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.w("Bino", "Photo", e);
                runOnUiThread(() -> {
                    if (ticket != loading || isDestroyed()) {
                        return;
                    }
                    toast("Photo illisible");
                    if (photo != null) {
                        photo.show(null, null);
                    }
                    if (photo == null && grid == null) {
                        showGrid();
                    }
                });
            }
        }).start();
    }

    /** Image à l'endroit, réduite si elle dépasse ce qu'un écran peut montrer en grossissant. */
    private static Bitmap decode(byte[] j) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(j, 0, j.length, o);
        if (o.outWidth <= 0) {
            throw new IOException("format inconnu");
        }
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 4096) {
            o.inSampleSize *= 2;
        }
        o.inJustDecodeBounds = false;
        Bitmap b = BitmapFactory.decodeByteArray(j, 0, j.length, o);
        int r = new ExifInterface(new ByteArrayInputStream(j)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        int deg = r == 6 ? 90 : r == 3 ? 180 : r == 8 ? 270 : 0;
        if (deg == 0) {
            return b;
        }
        Matrix m = new Matrix();
        m.postRotate(deg);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private void showPhoto(Uri u, byte[] j, Bitmap b, PhotoData d) {
        current = u;
        jpeg = j;
        data = d;
        position = album.indexOf(u);
        importing = false;
        around = null;
        boolean names = photo == null || photo.names, crests = photo == null || photo.crests;
        boolean hidden = photo != null && bar.getVisibility() != View.VISIBLE;
        root.removeAllViews();
        photo = new PhotoView(this, this);
        photo.names = names;
        photo.crests = crests;
        photo.show(b, d);
        root.addView(photo);
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp), 0);
        root.addView(bar, new FrameLayout.LayoutParams(FULL, WRAP, Gravity.TOP));
        bar.setVisibility(hidden ? View.GONE : View.VISIBLE);
        message = new TextView(this);
        message.setTextColor(Color.WHITE);
        message.setTextSize(14);
        message.setShadowLayer(6, 0, 0, Color.BLACK);
        message.setGravity(Gravity.CENTER);
        message.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), Math.round(14 * dp));
        message.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), Math.round(4 * dp));
        float from = range == null ? 0 : range.from(), to = range == null ? 1 : range.to();
        range = new RangeBar(this, (min, max, done) -> {
            photo.minDist = min;
            photo.maxDist = max;
            photo.invalidate();
        });
        range.set(from, to);
        photo.minDist = range.min();
        photo.maxDist = range.max();
        low = new LinearLayout(this);
        low.setOrientation(LinearLayout.VERTICAL);
        low.setGravity(Gravity.CENTER_HORIZONTAL);
        low.setPadding(0, 0, 0, Math.round(8 * dp));
        sliders = new LinearLayout(this);
        sliders.setOrientation(LinearLayout.VERTICAL);
        low.addView(message);
        low.addView(sliders, new LinearLayout.LayoutParams(FULL, WRAP));
        low.addView(range);
        root.addView(low, new FrameLayout.LayoutParams(FULL, WRAP, Gravity.BOTTOM));
        low.setVisibility(bar.getVisibility());
        buttons();
        if (autoImport && d == null) {
            addLandscape();
        }
        autoImport = false;
    }

    // --- Suppression ---

    private void delete() {
        Uri u = current;
        boolean bin = android.os.Build.VERSION.SDK_INT >= 30;
        new AlertDialog.Builder(this).setMessage(bin ? "Mettre cette photo à la corbeille ? Android l'efface pour de bon après 30 jours."
                        : "Supprimer définitivement cette photo ?").setNegativeButton("Annuler", null)
                .setPositiveButton(bin ? "Mettre à la corbeille" : "Supprimer", (x, w) -> {
                    try {
                        afterDelete(PhotoStore.trash(this, u) ? u : null);
                    } catch (SecurityException e) {
                        askSystemToDelete(u);   // photo d'une installation précédente : Android demande lui-même
                    } catch (RuntimeException e) {
                        Log.w("Bino", "Suppression", e);
                        toast("Suppression impossible");
                    }
                }).show();
    }

    @SuppressWarnings("deprecation")
    private void askSystemToDelete(Uri u) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                startIntentSenderForResult(android.provider.MediaStore.createTrashRequest(getContentResolver(),
                        java.util.Collections.singletonList(u), true).getIntentSender(), 4, null, 0, 0, 0);
                return;
            }
        } catch (android.content.IntentSender.SendIntentException | RuntimeException e) {
            Log.w("Bino", "Suppression", e);
        }
        toast("Cette photo appartient à une autre appli : supprimez-la depuis la galerie");
    }

    /** Passe à la photo voisine, ou à la grille ; propose d'annuler si la photo est récupérable. */
    private void afterDelete(Uri recoverable) {
        int at = position;
        album = PhotoStore.list(this);
        undo = recoverable;
        if (at < 0 || album.isEmpty()) {
            showGrid();
            offerUndo();
        } else {
            open(album.get(Math.min(at, album.size() - 1)));   // offerUndo() une fois affichée
        }
    }

    private void offerUndo() {
        Uri u = undo;
        undo = null;
        if (u == null) {
            return;
        }
        Button b = button("Photo à la corbeille · Annuler", () -> {
            PhotoStore.restore(this, u);
            album = PhotoStore.list(this);
            open(u);
        });
        b.setPadding(Math.round(26 * dp), 0, Math.round(26 * dp), 0);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(WRAP, Math.round(44 * dp), Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        p.bottomMargin = Math.round(120 * dp);
        root.addView(b, p);
        b.postDelayed(() -> {
            if (b.getParent() != null) {
                root.removeView(b);
            }
        }, 7000);
    }

    // --- Photo venue d'ailleurs : position lue dedans, puis calage sur le paysage ---

    private void addLandscape() {
        double[] at = gps(jpeg);
        if (at == null) {
            at = originalGps(current);
        }
        if (at != null) {
            startImport(at[0], at[1]);
            return;
        }
        String[] p = android.os.Build.VERSION.SDK_INT >= 33
                ? new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.ACCESS_MEDIA_LOCATION"}
                : new String[]{"android.permission.READ_EXTERNAL_STORAGE", "android.permission.ACCESS_MEDIA_LOCATION"};
        if (android.os.Build.VERSION.SDK_INT >= 29 && !askedPlace && checkSelfPermission(p[1]) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Android cache la position des photos aux applis qui n'y sont pas autorisées
            askedPlace = true;
            new AlertDialog.Builder(this).setTitle("Position de la photo")
                    .setMessage("Aucune position lisible. Android la masque peut-être : autorisez l'accès aux photos pour vérifier. "
                            + "BinoclAR ne lit que la photo choisie.")
                    .setPositiveButton("Autoriser", (d, w) -> requestPermissions(p, 11))
                    .setNegativeButton("Indiquer le lieu", (d, w) -> askWhere()).show();
            return;
        }
        askWhere();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == 11 && photo != null) {
            addLandscape();
        }
    }

    private static double[] gps(byte[] j) {
        try {
            return gps(new ExifInterface(new ByteArrayInputStream(j)));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static double[] gps(ExifInterface e) {
        float[] f = new float[2];
        // 0, 0 : position effacée par Android ou jamais obtenue
        return e.getLatLong(f) && (Math.abs(f[0]) > 1e-3 || Math.abs(f[1]) > 1e-3) ? new double[]{f[0], f[1]} : null;
    }

    /** Position dans le fichier d'origine, quand Android donne une copie où elle est masquée. */
    private double[] originalGps(Uri u) {
        if (android.os.Build.VERSION.SDK_INT < 29) {
            return null;
        }
        try {
            Uri m = "media".equals(u.getAuthority()) ? u : android.provider.MediaStore.getMediaUri(this, u);
            if (m == null) {
                return null;
            }
            try (java.io.InputStream in = getContentResolver().openInputStream(android.provider.MediaStore.setRequireOriginal(m))) {
                return in == null ? null : gps(new ExifInterface(in));
            }
        } catch (IOException | RuntimeException e) {
            Log.i("Bino", "Position d'origine non lisible : " + e);
            return null;
        }
    }

    private void askWhere() {
        if (isFinishing()) {
            return;
        }
        new AlertDialog.Builder(this).setTitle("Où a été prise cette photo ?")
                .setItems(new String[]{"Ici, là où je suis", "Chercher un lieu…"}, (d, w) -> {
                    if (w == 0) {
                        double[] h = here();
                        if (h == null) {
                            toast("Position du téléphone inconnue : ouvrez d'abord l'écran principal");
                        } else {
                            startImport(h[0], h[1]);
                        }
                    } else {
                        askTown();
                    }
                }).setNegativeButton("Annuler", null).show();
    }

    private double[] here() {
        android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
        android.location.Location best = null;
        try {
            for (String p : lm.getProviders(true)) {
                android.location.Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getAccuracy() < best.getAccuracy() && l.getTime() > best.getTime() - 600000
                        || l.getTime() > best.getTime() + 600000)) {
                    best = l;
                }
            }
        } catch (SecurityException e) {
            return null;
        }
        return best == null ? null : new double[]{best.getLatitude(), best.getLongitude()};
    }

    private void askTown() {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setHint("Adresse, village, sommet…");
        new AlertDialog.Builder(this).setTitle("Lieu de la photo").setView(e).setNegativeButton("Annuler", null)
                .setPositiveButton("Chercher", (d, w) -> {
                    String q = e.getText().toString().trim();
                    if (q.isEmpty()) {
                        return;
                    }
                    new Thread(() -> {
                        List<android.location.Address> l = null;
                        try {
                            l = new android.location.Geocoder(this, Locale.FRANCE).getFromLocationName(q, 5);
                        } catch (IOException | RuntimeException x) {
                            Log.w("Bino", "Géocodage", x);
                        }
                        List<android.location.Address> r = l;
                        runOnUiThread(() -> {
                            if (isFinishing() || r == null || r.isEmpty()) {
                                toast("Lieu introuvable");
                                return;
                            }
                            String[] n = new String[r.size()];
                            for (int i = 0; i < n.length; i++) {
                                n[i] = r.get(i).getAddressLine(0) != null ? r.get(i).getAddressLine(0) : q;
                            }
                            new AlertDialog.Builder(this).setItems(n, (x, i) -> startImport(r.get(i).getLatitude(), r.get(i).getLongitude())).show();
                        });
                    }).start();
                }).show();
    }

    private void startImport(double lat, double lon) {
        PhotoData d = new PhotoData();
        d.lat = lat;
        d.lon = lon;
        d.time = System.currentTimeMillis();
        d.tan = 0.76f;
        double az = Double.NaN;
        try {
            ExifInterface e = new ExifInterface(new ByteArrayInputStream(jpeg));
            String t = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
            if (t != null) {
                try {
                    d.time = new java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.ROOT).parse(t).getTime();
                } catch (java.text.ParseException ignored) {
                }
            }
            double f = e.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0);
            if (f > 5) {
                // Focale équivalente 24 × 36 : définie sur la diagonale (43,27 mm)
                int w = photo.imageWidth(), h = photo.imageHeight();
                d.tan = (float) (21.63 / f * Math.max(w, h) / Math.hypot(w, h));
            }
            az = e.getAttributeDouble(ExifInterface.TAG_GPS_IMG_DIRECTION, Double.NaN);
            if ("M".equals(e.getAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF)) && az == az) {
                az += new android.hardware.GeomagneticField((float) lat, (float) lon, 0, d.time).getDeclination();
            }
        } catch (IOException | RuntimeException e) {
            Log.w("Bino", "EXIF", e);
        }
        boolean known = az == az;
        d.orient(known ? az : 0, 0, 0);
        data = d;
        importing = true;
        around = null;
        photo.setData(d);
        photo.aligning = true;
        photo.names = photo.crests = true;
        buttons();
        message.setText("Calcul du paysage…");
        calculate(d, p -> {
            boolean first = around == null;
            around = p;
            d.fill(p, true);
            photo.invalidate();
            if (first) {
                buttons();
                if (!known) {
                    askLandmark();
                }
            }
        });
    }

    /** Quel lieu voit-on ? Il est amené au centre, il ne reste qu'à le glisser sur le vrai. */
    private void askLandmark() {
        if (around == null || isFinishing()) {
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * dp);
        box.setPadding(pad, 0, pad, 0);
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setHint("Nom d'un sommet, d'un village…");
        box.addView(e);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(FULL, Math.round(300 * dp)));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Quel lieu voyez-vous sur la photo ?").setView(box)
                .setNegativeButton("Je glisse moi-même", null).create();
        Runnable refresh = () -> {
            list.removeAllViews();
            String q = e.getText().toString();
            List<Place> l = Finder.plain(q).isEmpty() ? around.places : Finder.search(around, q, 60);
            int n = 0;
            for (Place p : l) {
                if (!p.visible || p.isLine() || n++ >= 25) {
                    continue;
                }
                TextView t = new TextView(this);
                t.setText(p.name + "\n" + p.what + " · " + p.details() + " · " + Geo.cardinal(p.az));
                t.setTextSize(16);
                t.setPadding(0, Math.round(8 * dp), 0, Math.round(8 * dp));
                t.setOnClickListener(v -> {
                    dlg.dismiss();
                    data.orient(p.az, p.el, data.angles()[2]);
                    photo.focus = p;
                    photo.invalidate();
                    message.setText(p.name + " est au centre : glissez-le sur le vrai, puis réglez l'inclinaison et le champ.");
                });
                list.addView(t);
            }
        };
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                refresh.run();
            }
        });
        refresh.run();
        dlg.show();
    }

    private void cancelAligning() {
        photo.focus = null;
        if (importing) {
            importing = false;
            around = null;
            stopEngine();
            data = null;
            photo.setData(null);
        } else {
            data.view = before;
            data.tan = beforeTan;
        }
        stopAligning();
    }

    /** Enregistre une copie dans les photos BinoclAR ; l'original n'est pas modifié. */
    private void saveImport() {
        if (around == null) {
            toast("Le paysage n'est pas encore calculé");
            return;
        }
        stopEngine();
        PhotoData d = data;
        d.fill(around, false);
        d.aligned = true;
        byte[] j = jpeg;
        Bitmap b = photo.bitmap();
        message.setText("Enregistrement…");
        new Thread(() -> {
            try {
                byte[] src = j;
                if ((j[0] & 255) != 0xFF || (j[1] & 255) != 0xD8) {
                    // HEIC, PNG… : converti en JPEG, seul format où ranger les informations
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    b.compress(Bitmap.CompressFormat.JPEG, 95, o);
                    src = o.toByteArray();
                }
                Uri u = PhotoStore.save(this, src, d);
                runOnUiThread(() -> {
                    toast("Photo ajoutée avec " + d.places.size() + " lieux ; l'originale n'a pas changé");
                    album = PhotoStore.list(this);
                    if (!isDestroyed()) {
                        open(u);
                    }
                });
            } catch (IOException | RuntimeException e) {
                Log.w("Bino", "Import", e);
                runOnUiThread(() -> toast("Enregistrement impossible"));
            }
        }).start();
    }

    private interface Ready {
        void on(Panorama p);
    }

    /** Calcule le paysage à la position de la photo ; rappelé une seconde fois quand les détails arrivent. */
    private void calculate(PhotoData d, Ready r) {
        stopEngine();
        engine = new BinoEngine(this, new BinoEngine.Listener() {
            @Override
            public void onPanorama(Panorama p) {
                runOnUiThread(() -> {
                    if (data == d && engine != null) {
                        r.on(p);
                    }
                });
            }

            @Override
            public void onStatus(String t) {
                runOnUiThread(() -> {
                    if (data == d && engine != null && t != null && t.startsWith("Relief")) {
                        message.setText(t);
                    }
                });
            }
        });
        engine.moveTo(d.lat, d.lon);
    }

    /** Curseur du calage, centré sur la valeur de départ. */
    private void slider(String name, float min, float max, float value, java.util.function.Consumer<Float> set) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(Math.round(14 * dp), 0, Math.round(14 * dp), 0);
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(Color.WHITE);
        t.setShadowLayer(6, 0, 0, Color.BLACK);
        l.addView(t, new LinearLayout.LayoutParams(Math.round(90 * dp), WRAP));
        android.widget.SeekBar b = new android.widget.SeekBar(this);
        b.setMax(1000);
        b.setProgress(Math.round((value - min) / (max - min) * 1000));
        b.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar s, int p, boolean user) {
                if (user) {
                    set.accept(min + (max - min) * p / 1000);
                    photo.invalidate();
                }
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar s) {
            }
        });
        l.addView(b, new LinearLayout.LayoutParams(0, Math.round(40 * dp), 1));
        sliders.addView(l);
    }

    private void buttons() {
        bar.removeAllViews();
        sliders.removeAllViews();
        boolean land = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(land ? Math.round(460 * dp) : FULL, WRAP);
        range.setLayoutParams(rp);
        range.setVisibility(data != null && photo.names && !photo.aligning ? View.VISIBLE : View.GONE);
        if (data == null) {
            Button b = button("◀ Photos", this::showGrid), add = button("Ajouter le paysage", this::addLandscape);
            bar.addView(position >= 0 ? row(b, add, trashButton()) : row(b, add));
            message.setText("Pas encore de noms dans cette photo : « Ajouter le paysage » les place d'après sa position.");
            return;
        }
        if (photo.aligning) {
            Button ok = button("Enregistrer", importing ? this::saveImport : this::saveAlignment), no = button("Annuler", this::cancelAligning);
            bar.addView(importing ? row(ok, button("Lieu…", this::askLandmark), no) : row(ok, no));
            PhotoData d = data;
            slider("Inclinaison", -15, 15, d.angles()[2], v -> {
                float[] a = d.angles();
                d.orient(a[0], a[1], v);
            });
            float t = importing ? d.tan : beforeTan;
            // Échelle : de la moitié au double du champ annoncé
            slider("Champ", -1, 1, (float) (Math.log(d.tan / t) / Math.log(2)), v -> d.tan = (float) (t * Math.pow(2, v)));
            message.setText("Glissez le décor jusqu'à ce que les crêtes tombent sur celles de la photo. Pincez pour grossir.");
            return;
        }
        Button names = button(photo.names ? "Noms ✓" : "Noms", () -> {
            photo.names = !photo.names;
            photo.invalidate();
            buttons();
        });
        Button crests = button(photo.crests ? "Crêtes ✓" : "Crêtes", () -> {
            photo.crests = !photo.crests;
            photo.invalidate();
            buttons();
        });
        Button filter = button("Filtrer", () -> new AlertDialog.Builder(this).setTitle("Noms affichés").setItems(Place.FILTER_NAMES, (d, i) -> {
            photo.kinds = Place.FILTERS[i];
            photo.names = true;
            photo.invalidate();
            buttons();
        }).show());
        Button back = button("◀ Photos", this::showGrid);
        Button align = button("Recaler", () -> {
            before = data.view.clone();
            beforeTan = data.tan;
            photo.aligning = true;
            buttons();
        });
        Button update = button("Actualiser", this::refreshNames), send = button("Partager", this::share);
        if (land) {
            bar.addView(row(back, names, filter, crests, align, update, send, trashButton()));
        } else {
            bar.addView(row(back, names, filter, crests));
            bar.addView(row(align, update, send, trashButton()));
        }
        float[] v = Align.mulT(data.view, new float[]{0, 0, -1});
        double az = (Math.toDegrees(Math.atan2(v[0], -v[2])) + 360) % 360;
        String count = position >= 0 ? (position + 1) + " / " + album.size() + " · " : "";
        message.setText(count + new java.text.SimpleDateFormat("d MMMM yyyy, HH:mm", Locale.FRANCE).format(new java.util.Date(data.time)) + " · vers " + Geo.cardinal(az) + " "
                + Math.round(az) % 360 + "°" + (data.lat == data.lat ? " · altitude " + Place.metres(data.eye) : "")
                + (data.places.isEmpty() ? "\nAucun nom dans cette photo : touchez Actualiser pour les retrouver" : ""));
    }

    /** Petit bouton corbeille (seulement pour les photos de l'album BinoclAR). */
    private Button trashButton() {
        Button b = button("", this::delete);
        android.text.SpannableString s = new android.text.SpannableString("\u00A0");
        s.setSpan(new android.text.style.ImageSpan(new LineIcon(LineIcon.forLabel("🗑"), Color.WHITE, Math.round(20 * dp))), 0, 1, 0);
        b.setText(s);
        b.setContentDescription("Supprimer");
        ((LinearLayout.LayoutParams) b.getLayoutParams()).weight = 0.6f;
        b.setVisibility(position >= 0 ? View.VISIBLE : View.GONE);
        return b;
    }

    private void stopAligning() {
        photo.aligning = false;
        photo.invalidate();
        buttons();
    }

    private void saveAlignment() {
        data.aligned = true;
        stopAligning();
        store("Recalage enregistré dans la photo");
    }

    /** Refait la liste des lieux d'après la position notée dans la photo (photo prise sans réseau, par exemple). */
    private void refreshNames() {
        if (data.lat != data.lat) {
            toast("Cette photo n'a pas de position");
            return;
        }
        stopEngine();
        message.setText("Calcul du paysage…");
        PhotoData d = data;
        calculate(d, p -> {
            if (photo.aligning) {
                return;
            }
            d.fill(p, false);
            photo.invalidate();
            buttons();
            store("Noms mis à jour : " + d.places.size() + " lieux dans cette direction");
        });
    }

    private void stopEngine() {
        if (engine != null) {
            engine.release();
            engine = null;
        }
    }

    @Override
    protected void onDestroy() {
        stopEngine();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (photo != null) {
            buttons();
        }
    }

    @Override
    public boolean onSwipe(int direction) {
        int next = position + direction;
        if (position < 0 || next < 0 || next >= album.size()) {
            return false;
        }
        open(album.get(next));
        return true;
    }

    @Override
    public void onEmptyTap() {
        int v = bar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE;
        bar.setVisibility(v);
        low.setVisibility(v);
    }

    /** Écrit les informations actuelles dans le fichier de la photo. */
    private void store(String success) {
        PhotoData d = data;
        byte[] j = jpeg;
        Uri u = current;
        new Thread(() -> {
            // Une écriture à la fois : la dernière demandée doit rester dans le fichier
            synchronized (PhotoActivity.class) {
            try {
                byte[] out = d.write(j);
                if (PhotoData.read(out) == null) {
                    throw new IOException("relecture impossible");
                }
                String done = success;
                try {
                    PhotoStore.overwrite(this, u, out);
                } catch (IOException | RuntimeException e) {
                    // Photo d'une autre appli : Android interdit de la modifier, on en garde une copie corrigée
                    PhotoStore.insert(this, out, "BINO_");
                    done = "Copie corrigée enregistrée dans vos photos BinoclAR";
                }
                String t = done;
                runOnUiThread(() -> toast(t));
            } catch (IOException | RuntimeException e) {
                Log.w("Bino", "Écriture dans la photo", e);
                runOnUiThread(() -> toast("Enregistrement impossible"));
            }
            }
        }).start();
    }

    /** Les messageries réduisent les images et effacent leurs informations : la photo part donc comme un fichier. */
    private void share() {
        new AlertDialog.Builder(this).setTitle("Partager").setItems(new String[]{
                "Photo complète (fichier)\nQualité d'origine, position et paysage, à rouvrir dans BinoclAR",
                "Photo avec les noms (fichier)\nHaute définition, noms dessinés, position",
                "Image simple avec les noms\nSans position ; la messagerie peut la réduire"}, (d, i) -> {
            if (i == 2) {
                sharePicture();
            } else {
                shareFile(i == 1);
            }
        }).show();
    }

    private void shareFile(boolean drawn) {
        toast("Préparation du fichier…");
        PhotoData d = data;
        byte[] j = jpeg;
        Bitmap b = drawn ? photo.flatten() : null;
        new Thread(() -> {
            try {
                byte[] out;
                if (drawn) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    b.compress(Bitmap.CompressFormat.JPEG, 96, o);
                    out = PhotoStore.tagged(this, o.toByteArray(), d, j);
                } else {
                    out = PhotoStore.tagged(this, j, d, null);
                }
                String name = "BinoclAR_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new java.util.Date(d.time))
                        + (drawn ? "_noms" : "") + ".jpg";
                Uri u = ShareProvider.put(this, name, out);
                Intent i = new Intent(Intent.ACTION_SEND).setType(ShareProvider.TYPE).putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(android.content.ClipData.newRawUri("", u));
                runOnUiThread(() -> startActivity(Intent.createChooser(i, "Partager le fichier")));
            } catch (IOException | RuntimeException e) {
                Log.w("Bino", "Partage", e);
                runOnUiThread(() -> toast("Partage impossible"));
            }
        }).start();
    }

    /** Image ordinaire, noms dessinés dedans, sans position ni autre donnée cachée. */
    private void sharePicture() {
        toast("Préparation de l'image…");
        Bitmap b = photo.flatten();
        new Thread(() -> {
            try {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 92, o);
                Uri u = PhotoStore.insert(this, o.toByteArray(), "NOMS_");
                Intent i = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(android.content.ClipData.newRawUri("", u));
                runOnUiThread(() -> startActivity(Intent.createChooser(i, "Partager la photo")));
            } catch (IOException | RuntimeException e) {
                Log.w("Bino", "Partage", e);
                runOnUiThread(() -> toast("Partage impossible"));
            }
        }).start();
    }

    @Override
    public void onPlace(Place p) {
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(p.name)
                .setMessage(android.text.TextUtils.join("\n", Finder.lines(p))).setPositiveButton("Fermer", null);
        String w = Finder.wiki(p);
        if (w != null) {
            b.setNeutralButton("Wikipédia", (d, x) -> view(w));
        }
        b.setNegativeButton("Carte", (d, x) -> view(String.format(Locale.ROOT, "geo:%.5f,%.5f?q=%.5f,%.5f(%s)", p.lat, p.lon, p.lat,
                p.lon, Uri.encode(p.name))));
        b.show();
    }

    private void view(String uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)));
        } catch (ActivityNotFoundException e) {
            toast("Aucune appli pour ouvrir ce lien");
        }
    }

    private void toast(String t) {
        Toast.makeText(this, t, Toast.LENGTH_LONG).show();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (photo != null && photo.aligning) {
            cancelAligning();
        } else if (photo != null) {
            if (bar.getVisibility() != View.VISIBLE) {
                onEmptyTap();
            }
            showGrid();
        } else {
            super.onBackPressed();
        }
    }
}
