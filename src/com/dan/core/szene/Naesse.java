package com.dan.core.szene;

/**
 * Nässe mit Gedächtnis (seit S10c, Seegang Werkbuch 120, SF202 A): wie nass, glänzend und mit Pfützen der Boden am Ufer
 * ist, ohne Zustand aus der Reihe des Ruhewassers, dieselben Formeln wie {@code core/gpu/naesse.glsl} (für den Prozessor
 * und die Prüfung {@code lauf.demo.NaesseCheck}). Das Feld dazu (Ruhewasser zu {@link #K} Zeiten zurück, Überlaufhöhe,
 * Neigung je Zelle um das Auge) rechnet {@code lauf.Naessefeld}.
 * <ul>
 * <li><b>Seit wann trocken.</b> Je Zelle η₀,k: das Ruhewasser zur Zeit t − τ_k (τ_k = {@link #LAG}), geflutet wie im
 * Uferfeld. Ein Ort der Höhe z ist trocken seit der jüngsten Zeit, zu der η₀ + R ≥ z war (R: Auflauf R₂ des Uferbands am
 * Ort, sonst 0); zwischen zwei Zeiten linear in η₀ ({@link #seitTrocken}). Liegt z über allen, sagt das Feld nichts (∞).</li>
 * <li><b>Grundwasser.</b> Der Austrittspunkt fällt höchstens mit v_e = K sin β tan β / n_e (Dracos; Turner 1993) [K, n_e:
 * G]; ohne Zustand z_aus = max_k (η₀,k − v_e τ_k) ({@link #austritt}). Zwischen dem Ruhewasser und z_aus tritt Wasser
 * aus (Sickerfläche: glänzt), darüber hält der Kapillarsaum {@link #H_KAP} den Sand gesättigt (dunkel, matt).</li>
 * <li><b>Trocknen.</b> Darüber nimmt die Sättigung mit exp(−t / T) ab; T = {@link #T_SAND} · E_ref / E mit der Verdunstung
 * E nach Penman (1948) aus Temperatur, Taupunkt, Wind und Strahlung ({@link #penman}); auf Gras {@link #T_GRAS}.
 * Schlick bleibt gesättigt und glänzt.</li>
 * <li><b>Albedo nass.</b> Lekner und Dorf (1988): ρ_w = (1 − R₁)(1 − a_w)(1 − p) / (1 − p (1 − a_w)) mit p = 0,475, R₁ =
 * 0,020 und a_w aus a_d = 1 − ρ (Gl. 10 und 11 mit n_r = 2) ({@link #albedoNass}).</li>
 * <li><b>Restwasser.</b> In Senken (Überlaufhöhe s über dem Gelände, Priority-Flood nach Barnes u. a. 2014) steht nach
 * dem Fallen eine Pfütze; ihr Spiegel sinkt mit dem Versickern ({@link #V_SAND}, {@link #V_SCHLICK} [G]).</li>
 * </ul>
 */
public final class Naesse {
    public static final String VERSION = "0.1";
    /** Zeiten zurück (s), zu denen das Feld das Ruhewasser hält [G]: dicht am Jetzt, dann bis 6 h. */
    public static final double[] LAG = {0, 300, 600, 1200, 1800, 2700, 3600, 5400, 7200, 10800, 14400, 18000, 21600};
    public static final int K = LAG.length;
    /**
     * Werte je Zelle: η₀ zu den K = 13 Zeiten (−1e30: kein Wasser), Überlaufhöhe, tan β, Gewicht (0 am Rand und ohne Wasser);
     * seit S10d (Seegang Werkbuch 122) dazu der Höchststand {@link #TEEK_FENSTER} zurück (geflutet wie η₀; Teek-Linie,
     * Schlickfilm) und drei Plätze frei (ein fünftes vec4).
     */
    public static final int WERTE = 20;
    /**
     * Seit S10d: Platz des Höchststands in den Werten einer Zelle; seit A55 (Werkbuch 123) dahinter der Höchststand der
     * letzten Tide ({@link #HOCH2}) und der Auflauf R₂ am Ort ({@link #AUFLAUF}, aus dem Uferband zur Zeit des Felds).
     */
    public static final int HOCH = 16, HOCH2 = 17, AUFLAUF = 18;
    /**
     * Seit S10d (SF203 A): der Höchststand gilt über so viele Sekunden zurück [G]; die Proben liegen auf festen Zeiten im
     * Abstand {@link #TEEK_SCHRITT} (Vielfache davon in der Zeit der Quelle), je {@link #TEEK_BLOCK} zu einem Block. Seit A56
     * (Werkbuch 123) sieben Tage statt 25 h (die Linie liegt, bis höheres Wasser kommt [G]) und alle 10 min statt 30 min
     * (Fehler am Scheitel einer Tide rund 1 mm statt 1 cm). Der Höchststand der letzten Tide (A55) über {@link #TIDE_FENSTER}.
     */
    public static final double TEEK_FENSTER = 7 * 24 * 3600, TEEK_SCHRITT = 600, TIDE_FENSTER = 13 * 3600;
    public static final int TEEK_BLOCK = 18;
    /** Seit A55: eine zweite (jüngere) Linie, wo die letzte Tide so weit (m) unter dem Höchststand blieb [G]. */
    public static final double TEEK_STAFFEL = 0.15;

    // ------------------------------------------------------------------ Karte (seit A48, Werkbuch 123)

    /**
     * Seit A48: auf der Karte trägt eine Zelle ihre Werte in halber Genauigkeit, {@link #KARTE_JE} uint (drei uvec4, 24
     * halbe Zahlen): η₀ der 13 Zeiten, Überlauf, tan β, Gewicht, Höchststand, Höchststand der letzten Tide, Auflauf und
     * (seit L8e3) die Obergrenze der Masche ({@link #oben}).
     * Ohne Wert ({@link #NIE}) steht {@link #NIE_HALB}. Das Feld rundet seine Werte schon so ({@link #halb}), damit Java und
     * Karte dieselben Zahlen rechnen.
     */
    public static final int KARTE_JE = 12;
    public static final float NIE_HALB = -60000f;

    /** Auf halbe Genauigkeit gerundet ({@link #NIE} bleibt). */
    public static float halb(float v) {
        if (!(v > NIE / 2)) return NIE;
        return Float.float16ToFloat(Float.floatToFloat16(v));
    }

    /**
     * Seit L8e3 (A48): Rand über der Obergrenze (m), damit die halbe Genauigkeit sie nicht unter den wahren Wert rundet, und
     * der Abstand der Teek-Linie über hT + R in Einheiten von tan β (Unruhe + halbe Breite + Saum, wie {@link #teek}).
     */
    public static final double OBEN_RAND = 0.05, OBEN_TEEK = Naesse.TEEK_UNRUHE + 0.5 * Naesse.TEEK_BREITE + 0.25;

    /**
     * Seit L8e3 (A48): die Höhe (m NHN), über der in der Masche ab Zelle (x, y) (sie und die Zellen +x, +y, +xy) weder
     * Nässe noch Teek noch Schlickfilm liegen kann: max η₀ und max Höchststand + {@link #OBEN_TEEK} · tan β, dazu der größte
     * Auflauf. Die Karte trägt sie im freien Platz, das Gelände spart darüber das Lesen und Rechnen des Felds. {@link #NIE}
     * ohne Zelle mit Gewicht.
     */
    public static float oben(float[] zellen, int n, int x, int y) {
        double e = NIE, hT = NIE, tb = 0.01, r = 0;
        boolean je = false;
        for (int m = 0; m < 4; m++) {
            int cx = x + (m & 1), cy = y + (m >> 1);
            if (cx >= n || cy >= n) continue;
            int b = WERTE * (cy * n + cx);
            if (!(zellen[b + 15] > 0)) continue;
            je = true;
            for (int k = 0; k < K; k++) if (zellen[b + k] > NIE / 2) e = Math.max(e, zellen[b + k]);
            if (zellen[b + HOCH] > NIE / 2) hT = Math.max(hT, zellen[b + HOCH]);
            if (zellen[b + HOCH2] > NIE / 2) hT = Math.max(hT, zellen[b + HOCH2]);
            tb = Math.max(tb, zellen[b + 14]);
            r = Math.max(r, zellen[b + AUFLAUF]);
        }
        if (!je) return NIE;
        double z = Math.max(e, hT > NIE / 2 ? hT + OBEN_TEEK * tb : NIE);
        return z > NIE / 2 ? (float) (z + r + OBEN_RAND) : NIE;
    }

    /** Die Zellen für die Karte (je Zelle {@link #KARTE_JE} uint, je zwei halbe Zahlen, die erste in den unteren 16 Bit). */
    public static int[] packen(float[] zellen, int n) {
        int nn = n * n;
        int[] o = new int[KARTE_JE * nn];
        float[] h = new float[2 * KARTE_JE];
        for (int c = 0; c < nn; c++) {
            int b = WERTE * c;
            java.util.Arrays.fill(h, 0f);
            for (int k = 0; k < 19; k++) {
                float v = zellen[b + k];
                h[k] = v > NIE / 2 ? v : NIE_HALB;
            }
            float ob = oben(zellen, n, c % n, c / n);                       // seit L8e3: im freien Platz
            h[19] = ob > NIE / 2 ? (float) Math.min(ob, 60000) : NIE_HALB;
            for (int u = 0; u < KARTE_JE; u++)
                o[KARTE_JE * c + u] = (Float.floatToFloat16(h[2 * u]) & 0xffff) | (Float.floatToFloat16(h[2 * u + 1]) & 0xffff) << 16;
        }
        return o;
    }
    // Teek und Schlickfilm [G]: Breite des Bands waagerecht (m), Versatz und Unruhe längs (m), Schlickfilm auf Gras
    public static final double TEEK_BREITE = 0.7, TEEK_UNRUHE = 0.6, TEEK_UEBER = 0.1, SCHLICKFILM = 0.55, SCHLICKFILM_TIEFE = 0.25;
    public static final float NIE = -1.0e30f;
    /** Schlüssel des Puffers im Bildziel; Gelände liest ihn. */
    public static final String PUFFER = "Ufer/Naesse";
    /** Bytes des Kopfs: 9 vec4 (Lage, Zeit, Boden, Pfützen, vier für die Zeiten, Film und Glanz). */
    public static final int KOPF = 16 * 9;

    // Lekner und Dorf (1988)
    public static final double LD_P = 0.475, LD_R1 = 0.0204, LD_K = 1.08;
    // Boden [G]: Durchlässigkeit des feinen Sands (m/s), nutzbare Porosität, Kapillarsaum Sand und Schlick (m)
    public static final double K_SAND = 2e-4, N_E = 0.3, H_KAP = 0.25, H_KAP_SCHLICK = 1.0;
    // Trocknen [G]: Sand und Gras bei der Bezugsverdunstung E_REF (mm/Tag), Glanz auf Gras, frischer Film
    public static final double E_REF = 2.0, T_SAND = 3 * 3600, T_GRAS = 3600, T_GRAS_GLANZ = 900, T_FILM = 120;
    public static final double T_MIN = 1200, T_MAX = 24 * 3600, E_MIN = 0.2;
    // Pfützen [G]: so lange nach dem Fallen (s), Versickern (m/s)
    public static final double T_PFUETZE_SAND = 3600, T_PFUETZE_SCHLICK = 12 * 3600, V_SAND = 0.05 / 3600, V_SCHLICK = 0.002 / 3600;
    public static final double FILM = 0.003;
    /** Seit L8c5 (B20): bis so weit (m) unter dem Ruhewasser ein Film auf dem Grund, nach unten schwächer [G]. */
    public static final double FILM_UNTER = 0.05;

    private Naesse() { }

    // ------------------------------------------------------------------ Feld

    /** Ein Feld um das Auge: n × n Zellen zu dx (m), Südwestecke (x0, y0) in UTM, je Zelle {@link #WERTE} Werte. */
    public static final class Feld {
        public final double x0, y0, dx;
        public final int n;
        public final float[] zellen;
        /** Mitte (UTM), Szenenzeit (s) des Felds. */
        public final double ost, nord, zeit;
        /** Je Zeit zurück: gab es einen Stand (sonst gilt die Zeit nicht)? */
        public final boolean[] staende;
        public long gestartet;
        public double ms;
        public int gueltig, nass;

        public Feld(double x0, double y0, double dx, int n, float[] zellen, double ost, double nord, double zeit, boolean[] staende) {
            this.x0 = x0;
            this.y0 = y0;
            this.dx = dx;
            this.n = n;
            this.zellen = zellen;
            this.ost = ost;
            this.nord = nord;
            this.zeit = zeit;
            this.staende = staende;
        }
    }

    /** Was das Bild je Bild dazu braucht: Trocknungszeiten (s) aus dem Wetter. */
    public static final class Wetter {
        public double tSand = T_SAND, tGras = T_GRAS, e = E_REF;
    }

    /**
     * Schreibt den Kopf für das Auge (ost, nord) zur Szenenzeit t: Lage des Felds relativ zum Auge, Alter des Felds, die
     * Trocknungszeiten, die Konstanten des Bodens und die Zeiten zurück (eine ohne Stand: −1).
     */
    public static void kopfSchreiben(java.nio.ByteBuffer b, Feld f, double t, double ost, double nord, Wetter w) {
        b.putFloat((float) (f.x0 - ost)).putFloat((float) (f.y0 - nord)).putFloat((float) (1 / f.dx)).putFloat(f.n);
        b.putFloat((float) Math.max(0, t - f.zeit)).putFloat(1).putFloat((float) w.tSand).putFloat((float) w.tGras);
        b.putFloat((float) K_SAND).putFloat((float) N_E).putFloat((float) H_KAP).putFloat((float) H_KAP_SCHLICK);
        b.putFloat((float) T_PFUETZE_SAND).putFloat((float) T_PFUETZE_SCHLICK).putFloat((float) V_SAND).putFloat((float) V_SCHLICK);
        for (int k = 0; k < 16; k++) b.putFloat(k < K && f.staende[k] ? (float) LAG[k] : -1f);
        b.putFloat((float) T_FILM).putFloat((float) T_GRAS_GLANZ).putFloat((float) Uferband.REICHWEITE).putFloat(0);   // z seit L8p: Reichweite von S10
    }

    // ------------------------------------------------------------------ Formeln

    /** Albedo nass nach Lekner und Dorf (1988) zur Albedo trocken ρ (0 … 1). */
    public static double albedoNass(double rho) {
        double ad = 1 - Math.max(0, Math.min(1, rho));
        double aw0 = Math.min(1, LD_K * ad), aw = (1 - ad) * aw0 + ad * ad;
        return (1 - LD_R1) * (1 - aw) * (1 - LD_P) / (1 - LD_P * (1 - aw));
    }

    /**
     * Verdunstung nach Penman (1948), Form nach Shuttleworth (1993): E (mm/Tag) aus Temperatur T und Taupunkt Td (°C),
     * Wind in 10 m (m/s) und Strahlungsbilanz Rn (W/m²).
     */
    public static double penman(double t, double td, double u10, double rn) {
        double es = 0.6108 * Math.exp(17.27 * t / (t + 237.3)), ea = 0.6108 * Math.exp(17.27 * Math.min(td, t) / (Math.min(td, t) + 237.3));
        double delta = 4098 * es / ((t + 237.3) * (t + 237.3)), gamma = 0.0665, lambda = 2.45;
        double u2 = u10 * 0.748;                                              // log. Profil, z0 wie FAO 56
        double rnMJ = rn * 0.0864;
        return delta / (delta + gamma) * rnMJ / lambda + gamma / (delta + gamma) * 6.43 * (1 + 0.536 * u2) * (es - ea) / lambda;
    }

    /** Strahlungsbilanz (W/m²) aus der Sonnenhöhe (sin) und der Bedeckung N (0 … 1): Kasten und Czeplak (1980), Albedo 0,25 [G]. */
    public static double strahlung(double sinSonne, double bedeckung) {
        double rs = 1367 * 0.7 * Math.max(0, sinSonne) * (1 - 0.75 * Math.pow(Math.max(0, Math.min(1, bedeckung)), 3.4));
        return 0.75 * rs - 50 * (1 - 0.7 * Math.max(0, Math.min(1, bedeckung)));
    }

    /** Trocknungszeiten aus dem Wetter (T, Td in °C; Td NaN: 80 % Feuchte), Wind (m/s), Sonne (sin), Bedeckung. */
    public static Wetter wetter(double t, double td, double u10, double sinSonne, double bedeckung) {
        Wetter w = new Wetter();
        if (Double.isNaN(td)) td = t - (100 - 80) / 5.0;                    // Faustformel: 5 % Feuchte je K
        double e = penman(t, td, u10, strahlung(sinSonne, bedeckung));
        w.e = e;
        double f = E_REF / Math.max(E_MIN, e);
        w.tSand = Math.max(T_MIN, Math.min(T_MAX, T_SAND * f));
        w.tGras = Math.max(T_MIN / 2, Math.min(T_MAX, T_GRAS * f));
        return w;
    }

    /** Sinkgeschwindigkeit des Austrittspunkts (m/s) auf der Neigung tan β. */
    public static double ve(double tanb) {
        double sb = tanb / Math.sqrt(1 + tanb * tanb);
        return K_SAND * sb * tanb / N_E;
    }

    /**
     * Seit wann (s, ab der Zeit des Felds) der Ort der Höhe z trocken ist: aus η₀ zu den Zeiten zurück (eta[k], {@link #NIE}
     * ohne Wasser; lag[k] < 0: ohne Stand) und dem Auflauf R. 0: jetzt nass; ∞: in den Zeiten des Felds nie erreicht.
     */
    public static double seitTrocken(float[] eta, double[] lag, double z, double r) {
        int vor = -1;
        for (int k = 0; k < eta.length; k++) {
            if (lag[k] < 0) continue;
            if (eta[k] > NIE / 2 && eta[k] + r >= z) {
                if (vor < 0) return lag[k];
                double a = eta[vor] + r, b = eta[k] + r;
                if (eta[vor] <= NIE / 2 || b <= a) return lag[k];
                double s = Math.max(0, Math.min(1, (z - a) / (b - a)));
                return lag[vor] + s * (lag[k] - lag[vor]);
            }
            vor = k;
        }
        return Double.POSITIVE_INFINITY;
    }

    /** Austrittspunkt des Grundwassers (m NHN) ohne Zustand: max_k (η₀,k − v_e τ_k); alter: Alter des Felds (s). */
    public static double austritt(float[] eta, double[] lag, double alter, double ve) {
        double m = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < eta.length; k++) {
            if (lag[k] < 0 || eta[k] <= NIE / 2) continue;
            m = Math.max(m, eta[k] - ve * (lag[k] + alter));
        }
        return m;
    }

    /** Wie {@link #austritt}, aber mit einem Zeitschritt (für die Prüfung): z_aus(t) = max(η(t), z_aus(t − dt) − v_e dt). */
    public static double austrittSchritt(double[] t, double[] eta, double ve) {
        double z = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < t.length; i++) {
            if (i > 0) z -= ve * (t[i] - t[i - 1]);
            if (!Double.isNaN(eta[i])) z = Math.max(z, eta[i]);
        }
        return z;
    }

    /**
     * Der Ort (wie {@code naesse.glsl}, naesseWerte): Höhe z, Anteil Watt (Sand oder Schlick) und Schlick, Auflauf R, Alter
     * des Felds, η₀ zu den Zeiten, Überlaufhöhe s, tan β; Trocknungszeiten. Ergebnis {Sättigung, Glanz, Pfütze (Tiefe des
     * Films 0 … 1), seit trocken (s)}.
     */
    public static double[] ort(double z, double watt, double schlick, double r, double alter, float[] eta, double[] lagK, double s, double tanb, Wetter w) {
        double[] lag = new double[lagK.length];
        for (int k = 0; k < lag.length; k++) lag[k] = lagK[k] < 0 ? -1 : lagK[k] + alter;
        double td = seitTrocken(eta, lag, z, r);
        double eta0 = eta[0] > NIE / 2 ? eta[0] : Double.NEGATIVE_INFINITY;
        if (Double.isInfinite(td)) return new double[] {0, 0, 0, td};
        if (z < eta0) return new double[] {1, 0, Math.max(0, Math.min(1, 1 - (eta0 - z) / FILM_UNTER)), td};   // unter dem Ruhewasser: nass, Film bis FILM_UNTER
        // Sand: Sickerfläche, Kapillarsaum, Trocknen
        double zAus = austritt(eta, lagK, alter, ve(tanb));
        double hk = H_KAP + (H_KAP_SCHLICK - H_KAP) * schlick;
        double kap = z < zAus + hk ? 1 : 0;
        double sick = 0;
        if (z < zAus && zAus > eta0) sick = 1 - smooth(0.5, 1.0, (z - eta0) / (zAus - eta0));
        double sat = Math.max(kap, Math.exp(-td / w.tSand));
        double glanzS = Math.max(sick, Math.exp(-td / T_FILM));
        // Schlick bleibt gesättigt und glänzt (solange das Feld ihn nass kennt)
        sat = Math.max(sat, schlick);
        glanzS = Math.max(glanzS, 0.7 * schlick);
        // Gras
        double satG = Math.exp(-td / w.tGras), glanzG = Math.exp(-td / T_GRAS_GLANZ);
        double S = watt * sat + (1 - watt) * satG, G = watt * glanzS + (1 - watt) * glanzG;
        // Pfütze
        double pf = 0;
        double tp = T_PFUETZE_SAND + (T_PFUETZE_SCHLICK - T_PFUETZE_SAND) * schlick, vv = V_SAND + (V_SCHLICK - V_SAND) * schlick;
        if (s > z + FILM && s > eta0 && td < tp) {
            double spiegel = s - vv * td;
            pf = smooth(0.0, 0.01, spiegel - z);
        }
        return new double[] {S, G, pf, td};
    }

    /**
     * Das Feld am Ort (qOst, qNord relativ zum Auge (augeOst, augeNord)) wie {@code naFeld} in naesse.glsl, mit der Lage, wie
     * der Kopf sie in float trägt: η₀ der Zeiten in e (über die Zellen, die die Zeit kennen, neu gewichtet), dazu {Überlauf,
     * tan β, 0, Gewicht} in rest. false außerhalb.
     */
    public static boolean feldAm(Feld f, double qOst, double qNord, double augeOst, double augeNord, float[] e, double[] rest) {
        return feldAm(f, qOst, qNord, augeOst, augeNord, e, rest, null);
    }

    /**
     * Wie oben; seit S10d dazu in hoch[0] der Höchststand (über die Zellen, die ihn kennen, neu gewichtet; {@link #NIE} ohne),
     * seit A55 in hoch[1] der der letzten Tide und in hoch[2] der Auflauf (über die Zellen mit Gewicht).
     */
    public static boolean feldAm(Feld f, double qOst, double qNord, double augeOst, double augeNord, float[] e, double[] rest, double[] hoch) {
        java.util.Arrays.fill(e, NIE);
        java.util.Arrays.fill(rest, 0);
        if (hoch != null) java.util.Arrays.fill(hoch, NIE);
        double sh = 0, wh = 0, sh2 = 0, wh2 = 0, sr = 0;
        float lo = (float) (f.x0 - augeOst), ln = (float) (f.y0 - augeNord), inv = (float) (1 / f.dx);
        double ux = (qOst - lo) * inv - 0.5, uy = (qNord - ln) * inv - 0.5;
        int n = f.n;
        if (ux < 0 || uy < 0 || ux >= n - 1 || uy >= n - 1) return false;
        int cx = (int) Math.floor(ux), cy = (int) Math.floor(uy);
        double fx = ux - cx, fy = uy - cy;
        double[] se = new double[K], sw = new double[K];
        double rw = 0;
        for (int m = 0; m < 4; m++) {
            int ix = cx + (m & 1), iy = cy + (m >> 1), o = WERTE * (iy * n + ix);
            if (f.zellen[o + 15] <= 0) continue;
            double w = ((m & 1) == 0 ? 1 - fx : fx) * ((m >> 1) == 0 ? 1 - fy : fy);
            for (int k = 0; k < K; k++) {
                float v = f.zellen[o + k];
                if (v > NIE / 2) { se[k] += w * v; sw[k] += w; }
            }
            rest[0] += w * f.zellen[o + 13];
            rest[1] += w * f.zellen[o + 14];
            rest[3] += w * f.zellen[o + 15];
            rw += w;
            float hv = f.zellen[o + HOCH], hv2 = f.zellen[o + HOCH2];
            if (hv > NIE / 2) { sh += w * hv; wh += w; }
            if (hv2 > NIE / 2) { sh2 += w * hv2; wh2 += w; }
            sr += w * f.zellen[o + AUFLAUF];
        }
        if (rw <= 1e-6) return false;
        if (hoch != null && wh > 1e-6) hoch[0] = sh / wh;
        if (hoch != null && hoch.length > 1 && wh2 > 1e-6) hoch[1] = sh2 / wh2;
        if (hoch != null && hoch.length > 2) hoch[2] = sr / rw;
        for (int k = 0; k < K; k++) e[k] = sw[k] > 1e-6 ? (float) (se[k] / sw[k]) : NIE;
        for (int r = 0; r < 4; r++) rest[r] /= rw;
        return true;
    }

    /**
     * Seit S10d (SF203 A): die Teek-Linie am Ort – Höhe z, Höchststand hT (m NHN), Auflauf R, tan β, Lage längs als Rauschen
     * u ∈ [0, 1) (wie im Shader aus dem Ort): die Linie liegt bei z_T = hT + R, waagerecht um ± {@link #TEEK_UNRUHE} versetzt;
     * Dichte 1 auf dem Band der Breite {@link #TEEK_BREITE} (weich an den Rändern), seewärts eine dünne Streu. 0, wo der
     * Höchststand nicht über dem Ruhewasser jetzt eta0 + {@link #TEEK_UEBER} liegt.
     */
    public static double teek(double z, double hT, double r, double tanb, double eta0, double u) {
        if (!(hT > NIE / 2) || hT < eta0 + TEEK_UEBER) return 0;
        double tb = Math.max(0.01, tanb), d = (z - hT - r) / tb + TEEK_UNRUHE * (2 * u - 1);
        double band = smooth(-0.5 * TEEK_BREITE - 0.25, -0.5 * TEEK_BREITE, d) * (1 - smooth(0.5 * TEEK_BREITE, 0.5 * TEEK_BREITE + 0.25, d));
        double streu = 0.15 * smooth(-3.0, -0.5 * TEEK_BREITE, d) * (1 - smooth(-0.5 * TEEK_BREITE, 0, d));
        return Math.max(band, streu);
    }

    /** Seit S10d: Anteil des Schlickfilms auf Gras, das bis hT überflutet war (Höhe z, Anteil Watt watt). */
    public static double schlickfilm(double z, double hT, double eta0, double watt) {
        if (!(hT > NIE / 2) || z <= eta0) return 0;
        return SCHLICKFILM * (1 - watt) * smooth(0.02, SCHLICKFILM_TIEFE, hT - z);
    }

    public static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }
}
