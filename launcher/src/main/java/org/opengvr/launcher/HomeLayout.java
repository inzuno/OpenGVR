package org.opengvr.launcher;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Organisation de l'accueil d'OpenGVR : ordre des tuiles, dossiers et tuiles masquées.
 * Chaque tuile a une clé stable (« pc:&lt;uuid&gt; », « app:&lt;composant&gt; », « media »...).
 * Les tuiles nouvelles (applis installées depuis, PC ajoutés...) sont ajoutées à la fin.
 * Enregistré en JSON dans les préférences (« home_layout »).
 */
public class HomeLayout {
    private static final String PREF = "home_layout";
    public static final String FOLDER_PREFIX = "folder:";

    public static class Folder {
        public String name;
        public final List<String> children = new ArrayList<>();
    }

    /** Ordre de l'accueil (clés de tuiles et de dossiers « folder:N »). */
    public final List<String> order = new ArrayList<>();
    public final Map<String, Folder> folders = new LinkedHashMap<>();
    public final List<String> hidden = new ArrayList<>();
    private int nextFolder = 1;

    public static HomeLayout load(SharedPreferences p) {
        HomeLayout l = new HomeLayout();
        try {
            JSONObject o = new JSONObject(p.getString(PREF, "{}"));
            JSONArray a = o.optJSONArray("order");
            for (int i = 0; a != null && i < a.length(); i++) {
                l.order.add(a.getString(i));
            }
            JSONObject f = o.optJSONObject("folders");
            if (f != null) {
                for (java.util.Iterator<String> it = f.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONObject fo = f.getJSONObject(k);
                    Folder folder = new Folder();
                    folder.name = fo.optString("name", "Dossier");
                    JSONArray c = fo.optJSONArray("children");
                    for (int i = 0; c != null && i < c.length(); i++) {
                        folder.children.add(c.getString(i));
                    }
                    l.folders.put(k, folder);
                }
            }
            JSONArray h = o.optJSONArray("hidden");
            for (int i = 0; h != null && i < h.length(); i++) {
                l.hidden.add(h.getString(i));
            }
            l.nextFolder = o.optInt("next_folder", l.folders.size() + 1);
        } catch (Exception ignored) {
        }
        return l;
    }

    public void save(SharedPreferences p) {
        try {
            JSONObject o = new JSONObject();
            o.put("order", new JSONArray(order));
            JSONObject f = new JSONObject();
            for (Map.Entry<String, Folder> e : folders.entrySet()) {
                JSONObject fo = new JSONObject();
                fo.put("name", e.getValue().name);
                fo.put("children", new JSONArray(e.getValue().children));
                f.put(e.getKey(), fo);
            }
            o.put("folders", f);
            o.put("hidden", new JSONArray(hidden));
            o.put("next_folder", nextFolder);
            p.edit().putString(PREF, o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Dossier contenant la clé, ou null si elle est sur l'accueil. */
    public String folderOf(String key) {
        for (Map.Entry<String, Folder> e : folders.entrySet()) {
            if (e.getValue().children.contains(key)) {
                return e.getKey();
            }
        }
        return null;
    }

    /**
     * Met l'organisation à jour avec les tuiles disponibles : retire ce qui n'existe plus,
     * ajoute les nouveautés à la fin de l'accueil.
     */
    public void sync(List<String> available) {
        order.removeIf(k -> !k.startsWith(FOLDER_PREFIX) && !available.contains(k));
        for (Folder f : folders.values()) {
            f.children.removeIf(k -> !available.contains(k));
        }
        order.removeIf(k -> k.startsWith(FOLDER_PREFIX) && !folders.containsKey(k));
        for (String k : folders.keySet()) {
            if (!order.contains(k)) {
                order.add(k);
            }
        }
        for (String k : available) {
            if (!order.contains(k) && folderOf(k) == null && !hidden.contains(k)) {
                order.add(k);
            }
        }
    }

    /** Liste (accueil ou dossier) contenant la clé. */
    public List<String> listOf(String key) {
        String f = folderOf(key);
        return f != null ? folders.get(f).children : order;
    }

    public void move(String key, int delta) {
        List<String> l = listOf(key);
        int i = l.indexOf(key);
        int j = Math.max(0, Math.min(l.size() - 1, i + delta));
        if (i >= 0 && i != j) {
            l.remove(i);
            l.add(j, key);
        }
    }

    public String newFolder() {
        String k = FOLDER_PREFIX + nextFolder;
        Folder f = new Folder();
        f.name = "Dossier " + nextFolder;
        nextFolder++;
        folders.put(k, f);
        order.add(k);
        return k;
    }

    public void putInFolder(String key, String folderKey) {
        listOf(key).remove(key);
        folders.get(folderKey).children.add(key);
    }

    public void takeOutOfFolder(String key) {
        String f = folderOf(key);
        if (f != null) {
            folders.get(f).children.remove(key);
            int at = order.indexOf(f);
            order.add(at + 1, key);
        }
    }

    /** Masque une tuile (elle reste disponible dans « Tuiles masquées »). */
    public void hide(String key) {
        listOf(key).remove(key);
        if (!hidden.contains(key)) {
            hidden.add(key);
        }
    }

    public void unhide(String key) {
        hidden.remove(key);
        if (!order.contains(key)) {
            order.add(key);
        }
    }

    /** Supprime un dossier : son contenu revient sur l'accueil à sa place. */
    public void deleteFolder(String folderKey) {
        Folder f = folders.remove(folderKey);
        int at = order.indexOf(folderKey);
        order.remove(folderKey);
        if (f != null) {
            order.addAll(Math.max(0, at), f.children);
        }
    }

    /** Renomme un dossier en passant au nom suivant d'une petite liste (pas de clavier ici). */
    public void cycleFolderName(String folderKey) {
        String[] names = {"Jeux", "Vidéos", "Applis", "Outils", "Favoris", "Réseau", "Famille", "Dossier"};
        Folder f = folders.get(folderKey);
        int i = 0;
        for (int k = 0; k < names.length; k++) {
            if (names[k].equals(f.name)) {
                i = k + 1;
            }
        }
        f.name = names[i % names.length];
    }
}
