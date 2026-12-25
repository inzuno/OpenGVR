package org.opengvr.bino;

import android.util.Log;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;

/**
 * Journal des capteurs, dans les versions de test seulement : sert à régler le calcul du cap sur de vraies
 * mesures. Un seul fichier, dans les données privées de l'appli, remplacé à chaque lancement ; 15 minutes au plus.
 */
final class SensorLog implements org.opengvr.core.SteadyTracker.Log {
    private PrintStream out;
    private final long end = System.currentTimeMillis() + 15 * 60000;

    SensorLog(File dir) {
        try {
            out = new PrintStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(new File(dir, "capteurs.gz"))), 1 << 16));
        } catch (IOException e) {
            Log.w("Bino", "Journal", e);
        }
    }

    @Override
    public synchronized void sensor(int type, long t, float[] v) {
        if (out == null) {
            return;
        }
        StringBuilder b = new StringBuilder(80).append(type).append(' ').append(t / 1000);
        for (int i = 0; i < Math.min(v.length, 6); i++) {
            b.append(' ').append(v[i]);
        }
        out.println(b);
        if (System.currentTimeMillis() > end) {
            close();
        }
    }

    /** Événement (recalage, cap affiché…), à l'horloge des capteurs. */
    synchronized void note(String format, Object... args) {
        if (out != null) {
            out.println("# " + android.os.SystemClock.elapsedRealtimeNanos() / 1000 + " " + String.format(Locale.ROOT, format, args));
        }
    }

    synchronized void close() {
        if (out != null) {
            out.close();
            out = null;
        }
    }
}
