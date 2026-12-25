package org.opengvr.bino;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Téléchargements : le service d'origine d'abord, la copie de secours s'il ne répond pas. Après plusieurs échecs
 * de suite, le secours passe devant pendant dix minutes, pour ne pas attendre à chaque fichier.
 */
final class Net {
    static final String AGENT = "OpenGVR-Bino";
    /** Adresse de la copie de secours, fixée à la compilation (BINO_SECOURS) ; vide : pas de secours. */
    static final String BACKUP = BuildConfig.SECOURS;
    /** Essais : fait comme si les services d'origine étaient fermés. */
    static volatile boolean outage;

    /** Un service d'origine et son état. */
    static final class Source {
        private int failures;
        private long downUntil;

        private synchronized boolean down() {
            return System.currentTimeMillis() < downUntil;
        }

        private synchronized void result(boolean ok) {
            failures = ok ? 0 : failures + 1;
            if (ok) {
                downUntil = 0;
            } else if (failures >= 4) {
                downUntil = System.currentTimeMillis() + 600_000;
            }
        }
    }

    interface Check {
        /** Contenu utilisable, ou null si la réponse n'est pas ce qu'on attend. */
        byte[] accept(byte[] data) throws IOException;
    }

    private Net() {
    }

    private static volatile long offlineUntil;
    private static final java.util.concurrent.atomic.AtomicInteger LOST = new java.util.concurrent.atomic.AtomicInteger();

    /** Nouvel essai demandé : on oublie les échecs passés. */
    static void retry() {
        offlineUntil = 0;
        LOST.set(0);
    }

    /**
     * @param path  chemin dans la copie de secours
     * @param from  contrôle (et conversion) de la réponse du service d'origine
     * @param saved contrôle du fichier de secours
     * @return contenu, ou null si aucun des deux ne répond
     */
    static byte[] get(Source source, String url, Check from, String path, Check saved) {
        if (System.currentTimeMillis() < offlineUntil) {
            return null;   // rien ne répond depuis un moment : pas de réseau, inutile d'attendre à chaque fichier
        }
        boolean backupFirst = source.down() && !BACKUP.isEmpty();
        byte[] d = backupFirst ? null : origin(source, url, from);
        if (d == null && !BACKUP.isEmpty()) {
            d = checked(BACKUP + path, saved);
        }
        if (d == null && backupFirst) {
            d = origin(source, url, from);
        }
        if (d != null) {
            LOST.set(0);
        } else if (LOST.incrementAndGet() >= 16) {
            LOST.set(0);
            offlineUntil = System.currentTimeMillis() + 20_000;
        }
        return d;
    }

    private static byte[] origin(Source s, String url, Check c) {
        byte[] d = outage ? null : checked(url, c);
        s.result(d != null);
        return d;
    }

    private static byte[] checked(String url, Check c) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                byte[] d = read(url, 15000);
                return d == null ? null : c.accept(d);
            } catch (IOException | RuntimeException ignored) {
                // coupure passagère : un second essai
            }
        }
        return null;
    }

    /** Contenu d'une adresse, ou null si le serveur répond autre chose que 200 (fichier absent…). */
    static byte[] read(String url, int timeout) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestProperty("User-Agent", AGENT);
            c.setConnectTimeout(8000);
            c.setReadTimeout(timeout);
            return c.getResponseCode() == 200 ? all(c.getInputStream()) : null;
        } finally {
            c.disconnect();
        }
    }

    static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) {
            o.write(b, 0, n);
        }
        return o.toByteArray();
    }
}
