package org.opengvr.blaster;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Sons du jeu, synthétisés au premier lancement (aucun fichier son fourni) et joués avec un
 * placement gauche/droite selon la position de la source.
 *
 * Voix de l'assistant : synthèse vocale d'Android (français, grave), enregistrée une fois par
 * phrase puis passée dans un effet « robot » (modulation en anneau, écho métallique, grain) ;
 * les phrases prêtes sont jouées comme des sons, donc placées à gauche/droite elles aussi.
 */
public class Audio implements TextToSpeech.OnInitListener {
    public static final int LASER = 0, BOOM = 1, HIT = 2, ALERT = 3, PING = 4, SHOT = 5, POWER = 6;
    private static final int RATE = 22050;

    private final SoundPool pool;
    private final int[] ids = new int[7];
    private TextToSpeech tts;
    private volatile boolean ttsReady;
    private long lastSpeech;
    private final File voiceDir;
    private final Map<String, Integer> voices = new HashMap<>();
    private final Map<String, Float> voiceLength = new HashMap<>();
    private final ArrayDeque<String> toSynthesize = new ArrayDeque<>();
    private volatile boolean synthesizing;

    /** Volumes (0..1) : guidage (directions, bip de repérage), effets (tirs...), annonces. */
    public volatile float volGuide = 1f, volEffects = 1f, volAnnounce = 1f;
    private final java.util.Set<String> guidePhrases = new java.util.HashSet<>();

    /** Phrases de guidage (« Contact à gauche »...) : réglées avec le volume de guidage. */
    public void setGuidePhrases(java.util.Collection<String> phrases) {
        guidePhrases.addAll(phrases);
    }

    public Audio(Context context) {
        pool = new SoundPool.Builder().setMaxStreams(10).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .build();
        File dir = new File(context.getCacheDir(), "sons");
        dir.mkdirs();
        ids[LASER] = load(dir, "laser", laser());
        ids[BOOM] = load(dir, "boom", boom());
        ids[HIT] = load(dir, "hit", hit());
        ids[ALERT] = load(dir, "alert", alert());
        ids[PING] = load(dir, "ping", ping());
        ids[SHOT] = load(dir, "shot", shot());
        ids[POWER] = load(dir, "power", power());
        voiceDir = new File(context.getFilesDir(), "voix_robot_v1");
        voiceDir.mkdirs();
        tts = new TextToSpeech(context.getApplicationContext(), this);
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            tts.setLanguage(Locale.FRENCH);
            // Voix grave et posée : base de la voix robot
            tts.setPitch(0.62f);
            tts.setSpeechRate(1.0f);
            tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                }

                @Override
                public void onDone(String id) {
                    if (id.startsWith("synth:")) {
                        finishSynthesis(id.substring(6));
                    }
                }

                @Override
                public void onError(String id) {
                    synthesizing = false;
                    nextSynthesis();
                }

                @Override
                public void onStop(String id, boolean interrupted) {
                    if (id.startsWith("synth:")) {
                        synthesizing = false;
                        nextSynthesis();
                    }
                }
            });
            ttsReady = true;
            nextSynthesis();
        }
    }

    /** Prépare la voix robot de ces phrases (déjà prêtes : chargées tout de suite). */
    public synchronized void prepareVoice(Iterable<String> phrases) {
        for (String p : phrases) {
            File f = voiceFile(p);
            if (f.exists() && f.length() > 100) {
                if (!voices.containsKey(p)) {
                    voices.put(p, pool.load(f.getAbsolutePath(), 1));
                    voiceLength.put(p, (f.length() - 44) / 2f / RATE);
                }
            } else if (!toSynthesize.contains(p)) {
                toSynthesize.add(p);
            }
        }
        nextSynthesis();
    }

    private File voiceFile(String phrase) {
        return new File(voiceDir, Integer.toHexString(phrase.hashCode()) + ".wav");
    }

    private synchronized void nextSynthesis() {
        if (!ttsReady || synthesizing || toSynthesize.isEmpty()) {
            return;
        }
        String p = toSynthesize.poll();
        synthesizing = true;
        File raw = new File(voiceDir, "brut.wav");
        if (tts.synthesizeToFile(p, null, raw, "synth:" + p) != TextToSpeech.SUCCESS) {
            synthesizing = false;
        }
    }

    /** Applique l'effet robot à la phrase enregistrée et la charge comme son. */
    private void finishSynthesis(String phrase) {
        try {
            short[] pcm = readWav(new File(voiceDir, "brut.wav"));
            if (pcm != null && pcm.length > 0) {
                short[] robot = robotize(pcm, lastRate);
                File out = voiceFile(phrase);
                try (FileOutputStream o = new FileOutputStream(out)) {
                    o.write(wav(robot, lastRate));
                }
                synchronized (this) {
                    voices.put(phrase, pool.load(out.getAbsolutePath(), 1));
                    voiceLength.put(phrase, robot.length / (float) lastRate);
                }
            }
        } catch (Exception ignored) {
        }
        synthesizing = false;
        nextSynthesis();
    }

    private int lastRate = RATE;

    /** Lit un WAV PCM 16 bits (mono ou stéréo ramené en mono). */
    private short[] readWav(File f) throws Exception {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] b = new byte[(int) r.length()];
            r.readFully(b);
            int pos = 12, channels = 1;
            while (pos + 8 <= b.length) {
                String id = new String(b, pos, 4, "US-ASCII");
                int len = (b[pos + 4] & 255) | (b[pos + 5] & 255) << 8 | (b[pos + 6] & 255) << 16 | (b[pos + 7] & 255) << 24;
                if (id.equals("fmt ")) {
                    channels = (b[pos + 10] & 255) | (b[pos + 11] & 255) << 8;
                    lastRate = (b[pos + 12] & 255) | (b[pos + 13] & 255) << 8 | (b[pos + 14] & 255) << 16;
                } else if (id.equals("data")) {
                    int n = Math.min(len, b.length - pos - 8) / 2 / channels;
                    short[] s = new short[n];
                    for (int i = 0; i < n; i++) {
                        int o = pos + 8 + i * 2 * channels;
                        s[i] = (short) ((b[o] & 255) | (b[o + 1] << 8));
                    }
                    return s;
                }
                pos += 8 + len + (len & 1);
            }
        }
        return null;
    }

    /** Effet robot : modulation en anneau (timbre métallique), écho très court, léger grain. */
    private static short[] robotize(short[] in, int rate) {
        int d1 = (int) (rate * 0.009), d2 = (int) (rate * 0.023);
        float[] y = new float[in.length];
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            float x = in[i] / 32768f;
            double t = (double) i / rate;
            float ring = (float) (x * Math.sin(2 * Math.PI * 62 * t));
            float v = 0.5f * x + 0.75f * ring;
            if (i >= d1) v += 0.32f * y[i - d1];
            if (i >= d2) v += 0.18f * y[i - d2];
            y[i] = v;
            float crushed = Math.round(v * 40) / 40f;   // grain numérique
            out[i] = (short) (Math.max(-1f, Math.min(1f, crushed * 1.25f)) * 30000);
        }
        return out;
    }

    /**
     * Joue un son. pan : -1 (gauche) .. 1 (droite) ; behind : source derrière (son plus grave
     * et plus doux, pour l'entendre « dans le dos ») ; volume 0..1.
     */
    public void play(int sound, float pan, boolean behind, float volume) {
        volume *= sound == PING ? volGuide : volEffects;
        if (volume <= 0.001f) {
            return;
        }
        float l = volume * Math.min(1f, 1f - pan), r = volume * Math.min(1f, 1f + pan);
        if (behind) {
            l *= 0.75f;
            r *= 0.75f;
        }
        pool.play(ids[sound], l, r, 1, 0, behind ? 0.75f : 1f);
    }

    public void play(int sound) {
        play(sound, 0, false, 1f);
    }

    private long voiceBusyUntil;

    /**
     * Annonce de l'assistant (n'importe quel thread). minGapMs : délai minimal depuis la
     * dernière ; flush : passe avant une annonce en cours.
     */
    public void say(String text, float pan, long minGapMs, boolean flush) {
        long now = System.currentTimeMillis();
        if (now - lastSpeech < minGapMs || (!flush && now < voiceBusyUntil)) {
            return;
        }
        float vol = guidePhrases.contains(text) ? volGuide : volAnnounce;
        if (vol <= 0.001f) {
            return;
        }
        Integer id;
        Float len;
        synchronized (this) {
            id = voices.get(text);
            len = voiceLength.get(text);
        }
        if (id != null) {
            // Voix robot prête : jouée comme un son, placée à gauche/droite
            lastSpeech = now;
            voiceBusyUntil = now + (long) ((len != null ? len : 1.5f) * 1000);
            float l = Math.min(1f, 1f - pan) * vol, r = Math.min(1f, 1f + pan) * vol;
            pool.play(id, l, r, 2, 0, 1f);
            return;
        }
        if (!ttsReady) {
            return;
        }
        lastSpeech = now;
        Bundle b = new Bundle();
        b.putFloat(TextToSpeech.Engine.KEY_PARAM_PAN, Math.max(-1f, Math.min(1f, pan)));
        b.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, vol);
        // Jamais QUEUE_FLUSH : la file contient aussi l'enregistrement des phrases de la voix robot
        tts.speak(text, TextToSpeech.QUEUE_ADD, b, "blaster" + now);
    }

    public void release() {
        pool.release();
        if (tts != null) {
            tts.shutdown();
        }
    }

    // --- Synthèse des sons ---

    private int load(File dir, String name, short[] pcm) {
        File f = new File(dir, name + ".wav");
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(wav(pcm));
        } catch (Exception e) {
            return 0;
        }
        return pool.load(f.getAbsolutePath(), 1);
    }

    private static byte[] wav(short[] pcm) {
        return wav(pcm, RATE);
    }

    private static byte[] wav(short[] pcm, int rate) {
        int dataLen = pcm.length * 2;
        byte[] b = new byte[44 + dataLen];
        put(b, 0, "RIFF");
        le32(b, 4, 36 + dataLen);
        put(b, 8, "WAVEfmt ");
        le32(b, 16, 16);
        le16(b, 20, 1);
        le16(b, 22, 1);
        le32(b, 24, rate);
        le32(b, 28, rate * 2);
        le16(b, 32, 2);
        le16(b, 34, 16);
        put(b, 36, "data");
        le32(b, 40, dataLen);
        for (int i = 0; i < pcm.length; i++) {
            le16(b, 44 + i * 2, pcm[i]);
        }
        return b;
    }

    private static void put(byte[] b, int o, String s) {
        for (int i = 0; i < s.length(); i++) {
            b[o + i] = (byte) s.charAt(i);
        }
    }

    private static void le32(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
        b[o + 2] = (byte) (v >> 16);
        b[o + 3] = (byte) (v >> 24);
    }

    private static void le16(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
    }

    private static short[] make(float seconds, Wave w) {
        int n = (int) (seconds * RATE);
        short[] s = new short[n];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            float t = (float) i / n;
            double f = w.freq(t);
            phase += 2 * Math.PI * f / RATE;
            float v = w.sample(phase, t);
            s[i] = (short) (Math.max(-1f, Math.min(1f, v)) * 30000);
        }
        return s;
    }

    private interface Wave {
        double freq(float t);

        float sample(double phase, float t);
    }

    /** Laser : balayage descendant, onde carrée adoucie. */
    private static short[] laser() {
        return make(0.16f, new Wave() {
            public double freq(float t) {
                return 1800 - 1400 * t;
            }

            public float sample(double p, float t) {
                return (float) (Math.tanh(Math.sin(p) * 3) * 0.5 * (1 - t));
            }
        });
    }

    /** Explosion : bruit filtré qui s'éteint. */
    private static short[] boom() {
        Random r = new Random(1);
        float[] lp = {0};
        return make(0.7f, new Wave() {
            public double freq(float t) {
                return 60;
            }

            public float sample(double p, float t) {
                lp[0] += (r.nextFloat() * 2 - 1 - lp[0]) * (0.25f - 0.2f * t);
                return (float) ((lp[0] * 2.2 + Math.sin(p) * 0.4) * Math.pow(1 - t, 2));
            }
        });
    }

    /** Dégât reçu : choc grave. */
    private static short[] hit() {
        return make(0.35f, new Wave() {
            public double freq(float t) {
                return 140 - 90 * t;
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.9 * (1 - t));
            }
        });
    }

    /** Alerte (boss) : deux tons. */
    private static short[] alert() {
        return make(0.8f, new Wave() {
            public double freq(float t) {
                return (int) (t * 4) % 2 == 0 ? 660 : 440;
            }

            public float sample(double p, float t) {
                return (float) (Math.tanh(Math.sin(p) * 2) * 0.45);
            }
        });
    }

    /** Bip de repérage d'un drone. */
    private static short[] ping() {
        return make(0.09f, new Wave() {
            public double freq(float t) {
                return 1250;
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.6 * Math.sin(Math.PI * t));
            }
        });
    }

    /** Tir ennemi : petit « blop » montant. */
    private static short[] shot() {
        return make(0.18f, new Wave() {
            public double freq(float t) {
                return 300 + 500 * t;
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.5 * (1 - t));
            }
        });
    }

    /** Bonus : arpège montant. */
    private static short[] power() {
        return make(0.45f, new Wave() {
            public double freq(float t) {
                return 520 * Math.pow(1.5, (int) (t * 4));
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.5 * (1 - t * 0.5));
            }
        });
    }
}
