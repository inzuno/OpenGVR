package org.opengvr.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.Log;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Ce que le lanceur sait trouver sur le téléphone : PC et jeux de MoonlightGVR, applis Cardboard. */
public class Library {
    private static final String TAG = "OpenGVR";
    static final String[] MOONLIGHT_PACKAGES = {"org.opengvr.moonlight.debug", "org.opengvr.moonlight"};

    /** Paquets MoonlightGVR, la variante du même type que le lanceur (signée / test) en premier. */
    String[] moonlightPackages() {
        return org.opengvr.core.VrSettings.variants(context, "org.opengvr.moonlight");
    }

    public static class Computer {
        public String uuid, name;
    }

    public static class Game {
        public String computerUuid;
        public int appId;
        public String name;
        public boolean hdr;
        public Bitmap boxArt;
    }

    public static class VrApp {
        public String label;
        public ComponentName component;
        public Bitmap icon;
    }

    /** Photo ou vidéo du téléphone. */
    public static class Media {
        public Uri uri;
        public String name;
        public String folder;
        public boolean video;
        public int width, height;
        public long date;
        public long durationMs;
    }

    private final Context context;

    public Library(Context context) {
        this.context = context;
    }

    /** Paquet MoonlightGVR installé, ou null. */
    public String moonlightPackage() {
        PackageManager pm = context.getPackageManager();
        for (String p : moonlightPackages()) {
            try {
                pm.getPackageInfo(p, 0);
                return p;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        return null;
    }

    public List<Computer> computers() {
        List<Computer> list = new ArrayList<>();
        String pkg = moonlightPackage();
        if (pkg == null) {
            return list;
        }
        try (Cursor c = context.getContentResolver().query(
                Uri.parse("content://library." + pkg + "/computers"), null, null, null, null)) {
            while (c != null && c.moveToNext()) {
                Computer pc = new Computer();
                pc.uuid = c.getString(0);
                pc.name = c.getString(1);
                list.add(pc);
            }
        } catch (Exception e) {
            Log.w(TAG, "Bibliothèque MoonlightGVR inaccessible", e);
        }
        return list;
    }

    public List<Game> games(String computerUuid) {
        List<Game> list = new ArrayList<>();
        String pkg = moonlightPackage();
        if (pkg == null) {
            return list;
        }
        try (Cursor c = context.getContentResolver().query(
                Uri.parse("content://library." + pkg + "/apps/" + computerUuid), null, null, null, null)) {
            while (c != null && c.moveToNext()) {
                Game g = new Game();
                g.computerUuid = computerUuid;
                g.appId = c.getInt(0);
                g.name = c.getString(1);
                g.hdr = c.getInt(2) != 0;
                g.boxArt = loadBoxArt(pkg, computerUuid, g.appId);
                list.add(g);
            }
        } catch (Exception e) {
            Log.w(TAG, "Liste des jeux inaccessible", e);
        }
        return list;
    }

    private Bitmap loadBoxArt(String pkg, String uuid, int appId) {
        Uri uri = Uri.parse("content://poster." + pkg + "/boxart/" + uuid + "/" + appId);
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        }
    }

    /** Intent qui démarre directement le stream d'un jeu dans MoonlightGVR. */
    public Intent streamIntent(Game g) {
        String pkg = moonlightPackage();
        Intent i = new Intent();
        i.setComponent(new ComponentName(pkg, "com.limelight.ShortcutTrampoline"));
        i.putExtra("UUID", g.computerUuid);
        i.putExtra("AppId", Integer.toString(g.appId));
        i.putExtra("AppName", g.name);
        i.putExtra("HDR", g.hdr);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /** Toutes les applications installées qui ont une icône, triées par nom. */
    public List<VrApp> installedApps() {
        List<VrApp> list = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            if (ri.activityInfo == null || context.getPackageName().equals(ri.activityInfo.packageName)) {
                continue;
            }
            VrApp a = new VrApp();
            a.label = String.valueOf(ri.loadLabel(pm));
            a.component = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
            list.add(a);
        }
        java.util.Collections.sort(list, (x, y) -> x.label.compareToIgnoreCase(y.label));
        return list;
    }

    /** Icône d'une application (à appeler hors du thread principal). */
    public Bitmap appIcon(ComponentName c) {
        try {
            return drawableToBitmap(context.getPackageManager().getActivityIcon(c), 192);
        } catch (Exception e) {
            return null;
        }
    }

    /** Applications Cardboard installées (catégorie com.google.intent.category.CARDBOARD). */
    public List<VrApp> cardboardApps() {
        List<VrApp> list = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory("com.google.intent.category.CARDBOARD");
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            if (ri.activityInfo == null || context.getPackageName().equals(ri.activityInfo.packageName)) {
                continue;
            }
            VrApp a = new VrApp();
            a.label = String.valueOf(ri.loadLabel(pm));
            a.component = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
            a.icon = drawableToBitmap(ri.loadIcon(pm), 192);
            list.add(a);
        }
        return list;
    }

    /** Photos et vidéos du téléphone, les plus récentes d'abord. */
    public List<Media> media() {
        List<Media> list = new ArrayList<>();
        queryMedia(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, list);
        queryMedia(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, list);
        java.util.Collections.sort(list, (a, b) -> Long.compare(b.date, a.date));
        return list;
    }

    private void queryMedia(Uri base, boolean video, List<Media> out) {
        String[] cols = video
                ? new String[]{"_id", "_display_name", "bucket_display_name", "width", "height", "date_modified", "duration"}
                : new String[]{"_id", "_display_name", "bucket_display_name", "width", "height", "date_modified"};
        try (Cursor c = context.getContentResolver().query(base, cols, null, null, null)) {
            while (c != null && c.moveToNext()) {
                Media m = new Media();
                m.uri = android.content.ContentUris.withAppendedId(base, c.getLong(0));
                m.name = c.getString(1);
                m.folder = c.getString(2) != null ? c.getString(2) : "Autres";
                m.width = c.getInt(3);
                m.height = c.getInt(4);
                m.date = c.getLong(5);
                m.video = video;
                if (video) {
                    m.durationMs = c.getLong(6);
                }
                out.add(m);
            }
        } catch (Exception e) {
            Log.w(TAG, "Médias inaccessibles (permission ?)", e);
        }
    }

    /** Miniature d'une photo ou vidéo (peut être lent : à appeler hors du thread principal). */
    public Bitmap thumbnail(Media m) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                return context.getContentResolver().loadThumbnail(m.uri, new android.util.Size(384, 216), null);
            }
            long id = android.content.ContentUris.parseId(m.uri);
            return m.video
                    ? android.provider.MediaStore.Video.Thumbnails.getThumbnail(context.getContentResolver(), id,
                    android.provider.MediaStore.Video.Thumbnails.MINI_KIND, null)
                    : android.provider.MediaStore.Images.Thumbnails.getThumbnail(context.getContentResolver(), id,
                    android.provider.MediaStore.Images.Thumbnails.MINI_KIND, null);
        } catch (Exception e) {
            return null;
        }
    }

    static Bitmap drawableToBitmap(Drawable d, int size) {
        if (d == null) {
            return null;
        }
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, size, size);
        d.draw(c);
        return b;
    }
}
