package org.opengvr.core;

/**
 * Cap du décor (filtre de Kalman). Le gyroscope est précis sur quelques secondes mais dérive (jusqu'à 6° par
 * minute mesurés sur un Galaxy S24+) ; la boussole ne dérive pas mais se trompe, différemment selon la
 * direction visée. On estime ensemble :
 *   θ, rotation du décor par rapport au suivi de tête, et r, sa dérive (°/s) ;
 *   C + A·sin(cap) + B·cos(cap), l'erreur de la boussole (comme la courbe de déviation d'un compas de marine).
 * Chaque amer visé donne θ exactement à cet instant. Deux amers espacés dans le temps fixent la dérive, des
 * amers dans des directions différentes fixent la courbe : la boussole corrigée retient ensuite le gyroscope.
 */
public final class Heading {
    private static final int N = 5;
    /**
     * Dispersion d'une mesure (degrés, 5 par seconde) : boussole filtrée par le téléphone (erreurs liées entre
     * elles, peu écoutée), magnétomètre brut ramené à l'horizontale, amer visé.
     */
    public static final double COMPASS = 11, MAGNET = 8;
    private static final double LANDMARK = 0.2;
    /** Téléphone tenu immobile : mouvement restant de la main (degrés par seconde, sur une seconde). */
    private static final double STILL = 0.3;
    private static final double Q_ANGLE = 0.03, Q_CURVE = 0.02;
    /** Variation de la dérive : lente avec le gyroscope brut (SteadyTracker), par à-coups avec celui du système. */
    public volatile double driftNoise = 0.003;
    /**
     * Dans le casque : champ magnétique très perturbé (24 µT au lieu de 47 dans un Gear VR), la boussole varie de 6°
     * téléphone immobile alors que le suivi de tête bouge de moins de 0,5° par minute. Elle ne sert qu'à démarrer :
     * dès le premier amer, le cap ne suit plus que le suivi de tête, recalé par les amers suivants.
     */
    private boolean headset;

    private final double[] x = new double[N];
    private double[][] p = new double[N][N];
    private long time, started, lastCompass, lastLandmark;
    private int landmarks;
    private boolean known;

    public Heading() {
        reset();
    }

    public synchronized void inHeadset() {
        headset = true;
        driftNoise = 0.0003;
        restart();
    }

    public synchronized boolean isInHeadset() {
        return headset;
    }

    /** Dérive mesurée par un double tour. */
    public synchronized void setDrift(double degPerSecond) {
        x[1] = degPerSecond;
        for (int i = 0; i < N; i++) {
            p[1][i] = p[i][1] = 0;
        }
        p[1][1] = 0.01 * 0.01;
    }

    /** Oublie tout : cap, dérive et erreur de la boussole. */
    public synchronized void reset() {
        java.util.Arrays.fill(x, 0);
        p = new double[N][N];
        for (int i = 2; i < N; i++) {
            p[i][i] = 64;
        }
        restart();
    }

    /** Le suivi de tête repart de zéro : la courbe de la boussole reste valable, un peu moins sûre. */
    public synchronized void restart() {
        known = false;
        landmarks = 0;
        lastLandmark = 0;
        started = 0;
        x[0] = x[1] = 0;
        for (int i = 0; i < N; i++) {
            p[0][i] = p[i][0] = p[1][i] = p[i][1] = 0;
        }
        p[0][0] = 1e4;
        p[1][1] = headset ? 0.005 * 0.005 : 0.08 * 0.08;
        for (int i = 2; i < N; i++) {
            p[i][i] = Math.min(64, p[i][i] + 4);
        }
    }

    /** Téléphone tourné (portrait, paysage) : la dérive peut changer, l'angle reste. */
    public synchronized void turned() {
        p[1][1] += 0.04 * 0.04;
        for (int i = 2; i < N; i++) {
            p[i][i] += 9;   // l'aimantation du téléphone agit autrement dans l'autre sens
        }
    }

    public synchronized boolean known() {
        return known;
    }

    /** Rotation du décor à cet instant (degrés). */
    public synchronized double angle(long now) {
        predict(now);
        return Turn.wrap(x[0]);
    }

    /** Incertitude du cap (degrés, une fois sur trois dépassée). */
    public synchronized double sigma() {
        return known ? Math.sqrt(p[0][0]) : 180;
    }

    /** Dérive du gyroscope compensée (degrés par minute). */
    public synchronized double drift() {
        return x[1] * 60;
    }

    /** Incertitude sur la dérive (degrés par seconde). */
    public synchronized double driftDoubt() {
        return Math.sqrt(p[1][1]);
    }

    /** Erreur d'échelle du suivi de tête (0,01 = il manque 1 % de la rotation), mesurée par Turn ; propre au téléphone. */
    private double scale;

    public synchronized void setScale(double s) {
        scale = Math.max(-Turn.MAX_SCALE, Math.min(Turn.MAX_SCALE, s));
    }

    public synchronized double scale() {
        return scale;
    }

    /** Le suivi de tête a tourné de d degrés. */
    public synchronized void turn(double d) {
        x[0] += scale * d;
    }

    /** Amer validé après un tour : l'écart vient de l'échelle, pas de la dérive. @param drift °/s, ou NaN */
    public synchronized void afterTurn(long now, double angle, double drift) {
        predict(now);
        known = true;
        x[0] = angle;
        for (int i = 0; i < N; i++) {
            p[0][i] = p[i][0] = 0;
        }
        p[0][0] = LANDMARK * LANDMARK;
        if (drift == drift) {
            setDrift(drift);
        }
        landmarks++;
        lastLandmark = now;
    }

    /** Plus grande erreur de la boussole sur le tour d'horizon (degrés). */
    public synchronized double compassError() {
        return Math.abs(x[2]) + Math.hypot(x[3], x[4]);
    }

    public synchronized int landmarks() {
        return landmarks;
    }

    private void predict(long now) {
        if (time == 0 || now <= time) {
            time = Math.max(time, now);
            return;
        }
        double dt = (now - time) / 1000.0;
        time = now;
        x[0] += x[1] * dt;
        // P = F·P·Fᵀ + Q, F ne relie que θ à r
        for (int i = 0; i < N; i++) {
            p[0][i] += dt * p[1][i];
        }
        for (int i = 0; i < N; i++) {
            p[i][0] += dt * p[i][1];
        }
        p[0][0] += Q_ANGLE * Q_ANGLE * dt;
        p[1][1] = Math.min(0.1 * 0.1, p[1][1] + driftNoise * driftNoise * dt);
        for (int i = 2; i < N; i++) {
            p[i][i] += Q_CURVE * Q_CURVE * dt;
        }
    }

    /**
     * Mesure de la boussole.
     * @param offset rotation du décor d'après la boussole (cap mesuré, déclinaison comprise, moins cap du suivi)
     * @param az     cap mesuré (degrés)
     * @param sigma  dispersion de la mesure : COMPASS ou MAGNET
     */
    public synchronized void compass(long now, double offset, double az, double sigma) {
        if (known && now - lastCompass < 200 || headset && landmarks > 0) {
            return;
        }
        predict(now);
        lastCompass = now;
        double a = Math.toRadians(az);
        double[] h = {1, 0, 1, Math.sin(a), Math.cos(a)};
        if (started == 0) {
            started = now;
        }
        if (landmarks == 0 && now - started < 2500) {
            // La boussole se stabilise : on la suit telle quelle, moins l'erreur déjà connue
            x[0] = offset - x[2] - x[3] * h[3] - x[4] * h[4];
            for (int i = 0; i < N; i++) {
                p[0][i] = p[i][0] = 0;
            }
            p[0][0] = 36;
            for (int i = 2; i < N; i++) {
                double s = 0;
                for (int j = 2; j < N; j++) {
                    s += p[i][j] * h[j];
                }
                p[0][i] = p[i][0] = -s;   // se tromper sur la courbe, c'est se tromper d'autant sur le cap
                p[0][0] += s * h[i];
            }
            known = true;
            return;
        }
        double e = innovation(h, offset);
        // Champ magnétique perturbé (voiture, portail…) : mesure peu écoutée
        double r = sigma * (Math.abs(e) > 15 && landmarks > 0 ? Math.abs(e) / 4 : 1);
        update(h, e, r * r);
    }

    /**
     * Le téléphone est tenu immobile : ce que le suivi de tête voit encore tourner est sa dérive.
     * @param rate vitesse du cap du suivi de tête, mesurée sur une seconde (degrés par seconde)
     */
    public synchronized void still(long now, double rate) {
        if (!known) {
            return;
        }
        predict(now);
        double e = -rate - x[1];
        if (Math.abs(e) < 0.6) {
            update(new double[]{0, 1, 0, 0, 0}, e, STILL * STILL);
        }
    }

    /** Amer visé : la rotation du décor est connue à cet instant. */
    public synchronized void landmark(long now, double angle) {
        predict(now);
        if (!known) {
            p[0][0] = 1e4;
            known = true;
        }
        if (headset && landmarks == 0) {
            x[1] = 0;   // dérive soufflée par la boussole avant le recalage : sans valeur
            for (int i = 0; i < N; i++) {
                p[1][i] = p[i][1] = 0;
            }
            p[1][1] = 0.005 * 0.005;
        }
        update(new double[]{1, 0, 0, 0, 0}, innovation(new double[]{1, 0, 0, 0, 0}, angle), LANDMARK * LANDMARK);
        // Le décor doit tomber exactement sur l'amer que l'on vient de valider
        x[0] = angle;
        landmarks++;
        lastLandmark = now;
    }

    public synchronized long sinceLandmark(long now) {
        return lastLandmark == 0 ? -1 : now - lastLandmark;
    }

    private double innovation(double[] h, double measured) {
        double s = 0;
        for (int i = 0; i < N; i++) {
            s += h[i] * x[i];
        }
        return Turn.wrap(measured - s);
    }

    private void update(double[] h, double e, double r) {
        double[] ph = new double[N];
        double s = r;
        for (int i = 0; i < N; i++) {
            for (int j = 0; j < N; j++) {
                ph[i] += p[i][j] * h[j];
            }
            s += h[i] * ph[i];
        }
        for (int i = 0; i < N; i++) {
            x[i] += ph[i] / s * e;
        }
        double[][] n = new double[N][N];
        for (int i = 0; i < N; i++) {
            for (int j = 0; j < N; j++) {
                n[i][j] = p[i][j] - ph[i] * ph[j] / s;
            }
        }
        // Symétrie forcée : évite l'accumulation d'erreurs d'arrondi
        for (int i = 0; i < N; i++) {
            for (int j = 0; j < N; j++) {
                p[i][j] = (n[i][j] + n[j][i]) / 2;
            }
        }
    }

    /** Courbe de la boussole, pour la retrouver au prochain lancement. */
    public synchronized String save() {
        StringBuilder b = new StringBuilder();
        for (int i = 2; i < N; i++) {
            b.append(x[i]).append(' ');
        }
        for (int i = 2; i < N; i++) {
            for (int j = 2; j < N; j++) {
                b.append(p[i][j]).append(' ');
            }
        }
        return b.toString().trim();
    }

    /** @param doubt incertitude ajoutée (degrés) : la courbe change avec le temps et l'endroit */
    public synchronized void load(String s, double doubt) {
        String[] v = s.split(" ");
        if (v.length != 12) {
            return;
        }
        reset();
        for (int i = 2; i < N; i++) {
            x[i] = Double.parseDouble(v[i - 2]);
            for (int j = 2; j < N; j++) {
                p[i][j] = Double.parseDouble(v[3 + (i - 2) * 3 + j - 2]);
            }
            p[i][i] += doubt * doubt;
        }
    }
}
