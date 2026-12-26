package org.opengvr.core;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.EditText;
import android.widget.FrameLayout;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * « Envoyer les journaux de débogage au développeur » (mode debug seulement, toujours à la demande) : journal Android
 * de l'appli, fichiers de mesure et plantages. Ni photo, ni réglage, ni position ; les adresses, codes et
 * coordonnées qui se trouveraient dans le texte sont masqués avant de quitter le téléphone.
 *
 * L'adresse d'envoi est fixée à la compilation (OPENGVR_JOURNAUX) ; sans elle, l'option n'apparaît pas. Une appli
 * sans accès au réseau (AnatoM) passe par le partage d'Android.
 */
public final class DebugReport {
    private static final String TAG = "DebugReport";
    private static final int MAX_FILES = 6 << 20, MAX_LOG = 1 << 20;
    static final String ZIP = "journaux";

    public static final String CONTENT = "Modèle du téléphone, version d'Android et de l'appli, journal technique de l'appli, "
            + "mesures des capteurs et plantages.\n\nNi position, ni photo, ni réglage : les adresses, codes et coordonnées sont masqués.";

    public interface Done {
        /** Thread d'affichage. @param message résultat, prêt à afficher */
        void on(boolean ok, String message);
    }

    private DebugReport() {
    }

    public static boolean available(Context c) {
        return DebugMode.on(c) && (!network(c) || !BuildConfig.JOURNAUX.isEmpty());
    }

    private static boolean network(Context c) {
        return c.getPackageManager().checkPermission(android.Manifest.permission.INTERNET, c.getPackageName())
                == PackageManager.PERMISSION_GRANTED;
    }

    // --- Ce qui est masqué ---

    private static final Pattern URLS = Pattern.compile("(?i)\\b(https?|wss?|content|file|rtsp\\w*)://[^\\s\"'<>]+");
    private static final Pattern MAILS = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
    private static final Pattern IPV4 = Pattern.compile("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b");
    private static final Pattern IPV6 = Pattern.compile("(?i)\\b(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{0,4}\\b|(?i)\\b(?:[0-9a-f]{2}:){5}[0-9a-f]{2}\\b");
    private static final Pattern HOSTS = Pattern.compile("(?i)\\b(host|hôte|server|serveur|ssid|name|nom)\\b([ =:]+)\"?[^\\s\",;]+\"?");
    private static final Pattern SECRETS = Pattern.compile(
            "(?i)\\b(\\w*(?:key|token|secret|salt|cert|challenge|pin|uuid|uniqueid|password|passwd|cookie|session|authorization)\\w*)(\\s*[=:]\\s*)\\S+");
    /** Longues suites hexadécimales : clés, certificats, identifiants. */
    private static final Pattern HEX = Pattern.compile("(?i)\\b[0-9a-f]{24,}\\b");
    /** Nombres à quatre décimales ou plus : pourraient être des coordonnées. */
    private static final Pattern PRECISE = Pattern.compile("(-?\\d{1,3}[.,]\\d)\\d{3,}");

    static String mask(String s) {
        s = URLS.matcher(s).replaceAll("[adresse]");
        s = MAILS.matcher(s).replaceAll("[courriel]");
        s = SECRETS.matcher(s).replaceAll("$1$2[masqué]");
        s = HOSTS.matcher(s).replaceAll("$1$2[masqué]");
        s = IPV6.matcher(s).replaceAll("[réseau]");
        s = IPV4.matcher(s).replaceAll("[réseau]");
        s = HEX.matcher(s).replaceAll("[masqué]");
        return PRECISE.matcher(s).replaceAll("$1…");
    }

    // --- Rassemblement ---

    /** Journal Android de cette appli (elle ne peut lire que le sien), masqué. */
    private static String logcat() {
        StringBuilder b = new StringBuilder();
        try {
            Process p = new ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "4000").redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String l;
                while ((l = r.readLine()) != null && b.length() < MAX_LOG) {
                    b.append(mask(l)).append('\n');
                }
            }
            p.destroy();
        } catch (IOException e) {
            b.append("Journal illisible : ").append(e.getClass().getSimpleName());
        }
        return b.toString();
    }

    private static String version(Context c, String pkg) {
        try {
            PackageInfo i = c.getPackageManager().getPackageInfo(pkg, 0);
            return i.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** Écrit les journaux de cette appli dans l'archive, sous le dossier prefix. */
    private static void own(Context c, ZipOutputStream z, String prefix) throws IOException {
        entry(z, prefix + "infos.txt", (c.getPackageName() + " " + version(c, c.getPackageName()) + "\n" + Build.MANUFACTURER + " "
                + Build.MODEL + ", Android " + Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ")\n").getBytes(StandardCharsets.UTF_8));
        entry(z, prefix + "journal.txt", logcat().getBytes(StandardCharsets.UTF_8));
        long left = MAX_FILES;
        for (String dir : new String[]{"journaux", "tests"}) {
            File d = c.getExternalFilesDir(dir);
            File[] l = d == null ? null : d.listFiles();
            if (l == null) {
                continue;
            }
            Arrays.sort(l, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));   // les plus récents d'abord
            for (File f : l) {
                if (!f.isFile() || f.length() > left) {
                    continue;
                }
                left -= f.length();
                byte[] data = read(new FileInputStream(f));
                entry(z, prefix + dir + "/" + f.getName(), f.getName().endsWith(".txt")
                        ? mask(new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8) : data);
            }
        }
    }

    private static void entry(ZipOutputStream z, String name, byte[] data) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(data);
        z.closeEntry();
    }

    private static byte[] read(InputStream in) throws IOException {
        try (InputStream i = in) {
            return copy(i);
        }
    }

    private static byte[] copy(InputStream i) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = i.read(b)) > 0) {
            o.write(b, 0, n);
        }
        return o.toByteArray();
    }

    /** Archive de cette appli seule, pour le lanceur (voir OpticsProvider.openFile). */
    static File forLauncher(Context c) throws IOException {
        File f = new File(c.getCacheDir(), "journaux.zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            own(c, z, "");
        }
        return f;
    }

    /** Autres applis OpenGVR du casque : même clé de signature, elles acceptent de donner leurs journaux au lanceur. */
    public static List<String> companions(Context c) {
        List<String> l = new ArrayList<>();
        if (!c.getPackageName().startsWith("org.opengvr.launcher")) {
            return l;
        }
        for (PackageInfo p : c.getPackageManager().getInstalledPackages(PackageManager.GET_PROVIDERS)) {
            if (!p.packageName.startsWith("org.opengvr.") || p.packageName.equals(c.getPackageName()) || p.providers == null
                    || c.getPackageManager().checkSignatures(c.getPackageName(), p.packageName) != PackageManager.SIGNATURE_MATCH) {
                continue;
            }
            for (ProviderInfo i : p.providers) {
                if ((p.packageName + ".optics").equals(i.authority)) {
                    l.add(p.packageName);
                }
            }
        }
        return l;
    }

    private static byte[] build(Context c, String note) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            own(c, z, "");
            if (!note.isEmpty()) {
                entry(z, "message.txt", note.getBytes(StandardCharsets.UTF_8));
            }
            for (String p : companions(c)) {
                if (o.size() > 7 << 20) {
                    break;
                }
                try (InputStream in = c.getContentResolver().openInputStream(Uri.parse("content://" + p + ".optics/" + ZIP));
                     ZipInputStream i = new ZipInputStream(in)) {
                    ZipEntry e;
                    while ((e = i.getNextEntry()) != null) {
                        entry(z, p + "/" + e.getName(), copy(i));
                    }
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "Journaux de " + p, e);   // version ancienne de l'appli : sans journaux
                }
            }
        }
        return o.toByteArray();
    }

    // --- Envoi ---

    /** Rassemble et envoie, en arrière-plan. */
    public static void send(Context context, String note, Done done) {
        Context c = context.getApplicationContext();
        Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = false;
            String m;
            try {
                m = "Journaux envoyés, merci. Code : " + post(c, build(c, note), note);
                ok = true;
            } catch (Refused e) {
                m = e.getMessage();
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Envoi", e);
                m = "Envoi impossible : pas de réseau, ou serveur injoignable";
            }
            boolean r = ok;
            String t = m;
            ui.post(() -> done.on(r, t));
        }, "Journaux").start();
    }

    private static final class Refused extends IOException {
        Refused(String m) {
            super(m);
        }
    }

    private static String post(Context c, byte[] zip, String note) throws IOException {
        CharSequence label = c.getPackageManager().getApplicationLabel(c.getApplicationInfo());
        String q = "?appli=" + enc(label.toString()) + "&version=" + enc(version(c, c.getPackageName())) + "&modele=" + enc(Build.MODEL)
                + "&android=" + enc(Build.VERSION.RELEASE) + "&note=" + enc(note);
        HttpURLConnection h = (HttpURLConnection) new URL(BuildConfig.JOURNAUX + q).openConnection();
        try {
            h.setConnectTimeout(10000);
            h.setReadTimeout(60000);
            h.setDoOutput(true);
            h.setRequestProperty("User-Agent", "OpenGVR");
            h.setRequestProperty("Content-Type", "application/zip");
            h.setFixedLengthStreamingMode(zip.length);
            try (OutputStream o = h.getOutputStream()) {
                o.write(zip);
            }
            int code = h.getResponseCode();
            InputStream in = code == 200 ? h.getInputStream() : h.getErrorStream();
            org.json.JSONObject j;
            try {
                j = new org.json.JSONObject(in == null ? "" : new String(read(in), StandardCharsets.UTF_8));
            } catch (org.json.JSONException e) {
                throw new IOException("réponse " + code);
            }
            if (code != 200) {
                throw new Refused(j.optString("erreur", "Envoi refusé (" + code + ")"));
            }
            return j.optString("code");
        } finally {
            h.disconnect();
        }
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    /** Applis du téléphone : dit ce qui part, propose un mot d'explication, puis envoie (ou partage, sans réseau). */
    public static void ask(Activity a, Done done) {
        EditText e = new EditText(a);
        e.setHint("Que s'est-il passé ? (facultatif)");
        e.setMaxLines(4);
        // Téléphone couché : sans cela le clavier prend tout l'écran, et son bouton « OK » passe pour l'envoi
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        android.content.SharedPreferences draft = a.getSharedPreferences("journaux", Context.MODE_PRIVATE);
        e.setText(draft.getString("message", ""));   // commentaire d'un envoi qui n'a pas abouti
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
        FrameLayout f = new FrameLayout(a);
        int p = Math.round(20 * a.getResources().getDisplayMetrics().density);
        f.setPadding(p, p / 2, p, 0);
        f.addView(e);
        boolean net = network(a);
        new AlertDialog.Builder(a).setTitle("Envoyer les journaux au développeur ?").setMessage(CONTENT).setView(f)
                .setCancelable(false)   // un toucher à côté effacerait le commentaire
                .setNegativeButton("Annuler", null).setPositiveButton(net ? "Envoyer" : "Partager…", (d, w) -> {
                    String note = e.getText().toString().trim();
                    if (net) {
                        done.on(true, "Envoi des journaux…");
                        draft.edit().putString("message", note).apply();
                        send(a, note, (ok, m) -> {
                            if (ok) {
                                draft.edit().clear().apply();
                            }
                            String text = ok || note.isEmpty() ? m : m + "\n\nVotre commentaire est gardé : recommencez l'envoi plus tard.";
                            done.on(ok, m);
                            if (!a.isFinishing() && !a.isDestroyed()) {
                                new AlertDialog.Builder(a).setTitle(ok ? "Envoi réussi" : "Envoi raté").setMessage(text)
                                        .setPositiveButton("OK", null).show();
                            }
                        });
                    } else {
                        share(a, note, done);
                    }
                }).show();
    }

    /** Appli sans accès au réseau : l'archive va dans Téléchargements, puis dans l'appli de son choix. */
    private static void share(Activity a, String note, Done done) {
        if (Build.VERSION.SDK_INT < 29) {
            done.on(false, "Le partage des journaux demande Android 10 ou plus récent");
            return;
        }
        Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                byte[] zip = build(a, note);
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, "journaux_" + a.getPackageName() + "_" + System.currentTimeMillis() / 1000 + ".zip");
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
                Uri u = a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) {
                    throw new IOException("Téléchargements indisponible");
                }
                try (OutputStream o = a.getContentResolver().openOutputStream(u)) {
                    o.write(zip);
                }
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(android.content.ClipData.newRawUri("", u));
                ui.post(() -> a.startActivity(Intent.createChooser(i, "Envoyer les journaux")));
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Partage", e);
                ui.post(() -> done.on(false, "Partage impossible"));
            }
        }, "Journaux").start();
    }

    // --- Plantages ---

    private static boolean watching;

    /** En mode debug, note le détail d'un plantage dans un fichier, sans changer ce que fait Android ensuite. */
    static synchronized void watchCrashes(Context context) {
        if (watching) {
            return;
        }
        watching = true;
        Context c = context.getApplicationContext();
        Thread.UncaughtExceptionHandler next = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter w = new StringWriter();
                e.printStackTrace(new java.io.PrintWriter(w));
                try (OutputStream o = new FileOutputStream(DebugMode.newLog(c, "plantage", ".txt", 5))) {
                    o.write(String.format(Locale.ROOT, "%s %s, thread %s\n%s", c.getPackageName(), version(c, c.getPackageName()),
                            t.getName(), w).getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
            }
            if (next != null) {
                next.uncaughtException(t, e);
            }
        });
    }
}
