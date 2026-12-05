package com.dan.core.szene;

/**
 * Das Uferband (seit S10b, Seegang Werkbuch 119, SF198–SF205 A): Auflauf, Zunge, Brandung, Glanz und Nässe am Ufer als
 * geschlossenes Ereignismodell, dieselben Formeln wie {@code core/gpu/uferband.glsl} (für den Prozessor und die
 * Prüfung {@code lauf.demo.UferbandCheck}). Das Feld dazu (Ruhewasser, Sperre, Neigung, Normale, Hs, Tp je Zelle um das
 * Auge) rechnet {@code lauf.Uferfeld}.
 * <ul>
 * <li><b>Klassen.</b> Perioden T_c = {@link #T0} · {@link #Q}^c, c = 0 … {@link #KLASSEN} − 1 [G]. Ein Ort nimmt die
 * zwei Klassen um sein Tp (log. gemischt); je Ereignis und Glied entscheidet ein Würfel, ob es zur Klasse gehört
 * (Teilnahme, {@link #glied}: stetig in w, 0 bei w = 0 und 1 bei w = 1). Jede Klasse hat ihre feste Kreisfrequenz, also ist die Phase zu jeder Zeit geschlossen
 * und das Standbild gleich dem laufenden Bild.</li>
 * <li><b>Phase.</b> φ = ω t − k₀ d̂·P_L mit k₀ = ω²/g und der Laufrichtung d̂ draußen; P_L: der Ort, quer zur Linie
 * auf sie geschoben (Normale n̂ des Felds, Abstand z′/tan β). Längs eines geraden Ufers ist k sin θ nach Snellius
 * erhalten; so stimmt die Phase längs der Linie, ohne die Brechung zu rechnen. Das Ereignis n kommt an, wenn φ 2πn
 * überschreitet.</li>
 * <li><b>Höhe.</b> Je Ereignis und Glied (Länge {@link #SEG} L₀ längs, Achse d̂⊥) zwei Normalverteilte aus einem
 * Hash; zwischen zwei Gliedern normiert gemischt (bleiben normalverteilt); H = Hs/2 · |g| ist nach Rayleigh verteilt.</li>
 * <li><b>Auflauf.</b> R = {@link #C_R} R₂ √(H/Hs); R₂ nach Stockdon u. a. (2006), auf steilen Böschungen nach EurOtop
 * (2018, glatt), gemischt zwischen tan β 0,08 und 0,2 [G] ({@link #r2}). C_R = (ln 50 / 2)^(−1/4): Mit Rayleigh
 * überschreiten genau 2 % der Ereignisse R₂. Waagerecht höchstens {@link #X_MAX} m [G].</li>
 * <li><b>Zunge.</b> Shen und Meyer (1963): u₀ = √(2 g R), Dauer D = 2 u₀ / (g sin β), höchstens {@link #KAPPA} T [G];
 * die Front x_f als Parabel, aufwärts im Anteil {@link #P} der Dauer [G]. Dicke hinter der Front: die Spitze nach
 * Ritter im mitbeschleunigten System, h = s² / (9 g cos β t²) mit s = (x_f − x)/cos β, höchstens die Walze
 * {@link #H_BORE} H / (1 + t / (D/4)) [G].</li>
 * <li><b>Brandung.</b> Bricht bei h_b = H / γ_b (γ_b = 0,78 (1 − 0,15 U_auf/15) [G]); die Bore läuft mit √(g h) und
 * ist bei der Tiefe h₀ um 2 √h₀ / (√g tan β) vor der Linie; die Walze braucht 0,9 H / √(g h₀) [Svendsen 1984], dahinter
 * Schaum mit min(T, 3 s) Abklingen [G].</li>
 * </ul>
 */
public final class Uferband {
    public static final String VERSION = "0.1";
    public static final double G = 9.81, PI2 = 2 * Math.PI;
    public static final int KLASSEN = 12;
    public static final double T0 = 1.0, Q = 1.25, SEG = 1.5, C_R = Math.pow(Math.log(50) / 2, -0.25), P = 0.4, KAPPA = 5, X_MAX = 30, H_BORE = 0.4;
    public static final double TAU_ZUNGE = 1.5, TAU_SPITZE = 4, TAU_GLANZ = 4, TAU_SURF = 3, TANB_MIN = 0.003, TANB_MAX = 1.5, X_SURF = 400;
    public static final int LAND = 6, HUELLE = 8, VOR = 5;
    /**
     * Werte je Zelle im Feld: η₀, Sperre, tan β (≤ 0: ungültig), Hs (mit der Richtung zur Normale, mal Rand), n̂ Ost, n̂ Nord,
     * Tp, Hs ohne Richtung (mal Rand).
     */
    public static final int WERTE = 8;
    /**
     * Seit S10d (Seegang Werkbuch 122): hinter den Zellen (ab Index WERTE · n²) je Zelle der Windschatten U/U₀ (1 ohne);
     * {@code uferband.glsl} liest ihn als vier Werte je vec4 ({@code ufSchutz}).
     */
    public static final String SCHUTZ = "Windschatten";

    /** Seit S10d: der Windschatten am Ort wie {@code ufSchutz} (bilinear zwischen den Zellmitten); 1 außerhalb oder ohne. */
    public static double schutz(Kopf k, double qO, double qN) {
        int nn = k.nx * k.ny;
        if (k.zellen == null || k.zellen.length < WERTE * nn + nn) return 1;
        double ux = (qO - (float) k.lageOst) / k.zelle - 0.5, uy = (qN - (float) k.lageNord) / k.zelle - 0.5;
        if (ux < 0 || uy < 0 || ux >= k.nx - 1 || uy >= k.ny - 1) return 1;
        int cx = (int) Math.floor(ux), cy = (int) Math.floor(uy);
        double fx = ux - cx, fy = uy - cy, s = 0;
        for (int q = 0; q < 4; q++) {
            int i = cx + (q & 1), j = cy + (q >> 1);
            s += ((q & 1) == 0 ? 1 - fx : fx) * ((q >> 1) == 0 ? 1 - fy : fy) * k.zellen[WERTE * nn + j * k.nx + i];
        }
        return s;
    }
    /**
     * Seit L8h (Seegang Werkbuch 124): hinter dem Windschatten (ab Index (WERTE + 1) · n²) je Zelle der Spiegel, wo die Flut
     * des Felds die Zelle unter dem Spiegel erreicht (Sperre nicht über η₀, Gelände darunter), sonst {@link #KEIN_LOCH}.
     * Das Wasser zeigt ihn in trockenen Zellen von G3 neben nassen ({@code wasser.glsl}, Löcher hinter Bauwerkskanten des
     * Rasters, Befund Westspitze); {@code uferband.glsl} liest ihn als vier Werte je vec4 ({@code ufLoch}).
     */
    public static final float KEIN_LOCH = -1.0e30f, LOCH_EPS = 0.005f;

    /** Seit L8h: der Spiegel im Loch am Ort wie {@code ufLoch}: bilinear über die Zellen mit Spiegel, wenn sie mindestens die Hälfte tragen; NaN sonst. */
    public static double loch(Kopf k, double qO, double qN) {
        int nn = k.nx * k.ny;
        if (k.zellen == null || k.zellen.length < (WERTE + 2) * nn) return Double.NaN;
        double ux = (qO - (float) k.lageOst) / k.zelle - 0.5, uy = (qN - (float) k.lageNord) / k.zelle - 0.5;
        if (ux < 0 || uy < 0 || ux >= k.nx - 1 || uy >= k.ny - 1) return Double.NaN;
        int cx = (int) Math.floor(ux), cy = (int) Math.floor(uy);
        double fx = ux - cx, fy = uy - cy, s = 0, w = 0;
        for (int q = 0; q < 4; q++) {
            int i = cx + (q & 1), j = cy + (q >> 1);
            float v = k.zellen[(WERTE + 1) * nn + j * k.nx + i];
            if (v <= KEIN_LOCH / 2) continue;
            double g = ((q & 1) == 0 ? 1 - fx : fx) * ((q >> 1) == 0 ? 1 - fy : fy);
            s += g * v;
            w += g;
        }
        return w >= 0.5 ? s / w : Double.NaN;
    }

    /** Schlüssel des Puffers im Bildziel ({@code lauf.Uferfeld} legt ihn ab; Gelände und Wasser lesen ihn). */
    public static final String PUFFER = "Ufer/Band";
    /** Bytes des Kopfs im Puffer: 4 vec4, je Klasse ivec4 und vec4; danach je Zelle zwei vec4. */
    public static final int KOPF = 16 * (4 + 2 * KLASSEN);

    private Uferband() { }

    // ------------------------------------------------------------------ Kopf

    /**
     * Der Kopf eines Bilds: Lage des Felds relativ zum Auge, Richtung, Wind, je Klasse Ereignis und Glied am Auge. Das Feld
     * selbst ({@link #zellen}, {@link #nx}, {@link #ny}) teilt er mit dem Feld des Bilds.
     */
    public static final class Kopf {
        public final int[] n0 = new int[KLASSEN], j0 = new int[KLASSEN];
        public final double[] phase = new double[KLASSEN], rest = new double[KLASSEN];
        /** Südwestecke der Zelle (0, 0) relativ zum Auge (Ost, Nord in m) und Zelle (m). */
        public double lageOst, lageNord, zelle;
        /** Laufrichtung d̂ (Ost, Nord) und Wind U₁₀ (Ost, Nord, m/s, wohin). */
        public double dOst, dNord, uOst, uNord;
        public int nx, ny;
        public float[] zellen;
    }

    /**
     * Füllt den Kopf für das Auge (ost, nord; UTM) zur Zeit t (s) mit der Laufrichtung (dOst, dNord; normiert hier) und
     * dem Wind; die Südwestecke des Felds (x0, y0; UTM), seine Zelle und Größe.
     */
    public static Kopf kopf(Kopf k, double ost, double nord, double t, double dOst, double dNord, double uOst, double uNord,
                            double x0, double y0, double zelle, int nx, int ny, float[] zellen) {
        double l = Math.hypot(dOst, dNord);
        if (l < 1e-9) { dOst = 1; dNord = 0; l = 1; }
        k.dOst = dOst / l;
        k.dNord = dNord / l;
        k.uOst = uOst;
        k.uNord = uNord;
        for (int c = 0; c < KLASSEN; c++) {
            double T = periode(c), om = PI2 / T, k0 = om * om / G, ls = SEG * G * T * T / PI2;
            double ph = om * t - k0 * (k.dOst * ost + k.dNord * nord);
            double fl = Math.floor(ph / PI2);
            k.n0[c] = (int) (long) fl;
            k.phase[c] = ph - fl * PI2;
            double s = (-k.dNord * ost + k.dOst * nord) / ls, fj = Math.floor(s);
            k.j0[c] = (int) (long) fj;
            k.rest[c] = s - fj;
        }
        k.lageOst = x0 - ost;
        k.lageNord = y0 - nord;
        k.zelle = zelle;
        k.nx = nx;
        k.ny = ny;
        k.zellen = zellen;
        return k;
    }

    /** Ein gerechnetes Feld um das Auge ({@code lauf.Uferfeld}). */
    public static final class Feld {
        /** Südwestecke der Zelle (0, 0) (UTM), Zelle (m), Zellen je Seite. */
        public final double x0, y0, dx;
        public final int n;
        /** Je Zelle {@link #WERTE} Werte. */
        public final float[] zellen;
        /** Laufrichtung d̂ (Ost, Nord). */
        public final double dOst, dNord;
        /** Mitte (UTM), Szenenzeit des Spiegels. */
        public final double ost, nord, zeit;
        /** Uhr beim Start (ns), Rechenzeit (ms), gültige Zellen. */
        public long gestartet;
        public double ms;
        public int gueltig;

        public Feld(double x0, double y0, double dx, int n, float[] zellen, double dOst, double dNord, double ost, double nord, double zeit) {
            this.x0 = x0;
            this.y0 = y0;
            this.dx = dx;
            this.n = n;
            this.zellen = zellen;
            this.dOst = dOst;
            this.dNord = dNord;
            this.ost = ost;
            this.nord = nord;
            this.zeit = zeit;
        }

        /** Der Kopf für ein Auge zur Szenenzeit t mit Wind (uOst, uNord). */
        public Kopf kopf(double augeOst, double augeNord, double t, double uOst, double uNord) {
            return Uferband.kopf(new Kopf(), augeOst, augeNord, t, dOst, dNord, uOst, uNord, x0, y0, dx, n, n, zellen);
        }
    }

    /**
     * Der Kopf im Puffer ({@link #KOPF} Bytes, std430 wie {@code uferband.glsl}): nx, ny, gesetzt, 0; Lage, Zelle,
     * 1/Zelle; d̂, Wind; Zeit und Auge modulo 4096; je Klasse n₀, j₀ und Phase, Rest.
     */
    /**
     * Seit K3 der Kosten (Seegang Werkbuch 129, SF213 A): die Shader merken sich je Bildpunkt den letzten Ort, an dem sie das
     * Feld gelesen haben, und seine Werte (ufN.w Bit 0 im Kopf). Aus: {@code -Dkosten.k3=aus} (zum Messen).
     */
    public static volatile boolean K3 = !"aus".equalsIgnoreCase(System.getProperty("kosten.k3", "an"));

    /**
     * Seit L8p (Seegang Werkbuch 131, SF216 A): Reichweite von S10 im Bild (m vom Auge, waagerecht); 0: das ganze Feld wie
     * bisher. Darüber liefern Uferband und Nässe im Shader nichts (dort wie vor S10), zwischen 0,8 R und R blenden sie aus
     * (Uferband: Hs am Ort, Windschatten; Nässe: Sättigung, Glanz, Pfütze, Teek, Schlickfilm). Das Loch hinter den
     * Bauwerkskanten gilt weiter überall. Im Kopf des Uferbands (ufMehr.w) und der Nässe (naMehr.z). {@code -Dkosten.reichweite=300}.
     */
    public static volatile double REICHWEITE = reichweite(System.getProperty("kosten.reichweite", "0"));

    static double reichweite(String s) {
        try {
            return Math.max(0, Double.parseDouble(s.strip()));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    public static void kopfSchreiben(java.nio.ByteBuffer b, Feld f, Kopf k, double t, double augeOst, double augeNord) {
        b.putInt(f.n).putInt(f.n).putInt(1).putInt(K3 ? 1 : 0);
        b.putFloat((float) k.lageOst).putFloat((float) k.lageNord).putFloat((float) f.dx).putFloat((float) (1 / f.dx));
        b.putFloat((float) k.dOst).putFloat((float) k.dNord).putFloat((float) k.uOst).putFloat((float) k.uNord);
        b.putFloat((float) (t - 4096 * Math.floor(t / 4096))).putFloat((float) (augeOst - 4096 * Math.floor(augeOst / 4096)))
                .putFloat((float) (augeNord - 4096 * Math.floor(augeNord / 4096))).putFloat((float) REICHWEITE);   // w seit L8p
        for (int c = 0; c < KLASSEN; c++) b.putInt(k.n0[c]).putInt(k.j0[c]).putInt(0).putInt(0);
        for (int c = 0; c < KLASSEN; c++) b.putFloat((float) k.phase[c]).putFloat((float) k.rest[c]).putFloat(0).putFloat(0);
    }

    // ------------------------------------------------------------------ Formeln

    public static double periode(int c) { return T0 * Math.pow(Q, c); }

    /** Erste Klasse um Tp und das Gewicht der zweiten in {@code w1[0]}. */
    public static int klassen(double tp, double[] w1) {
        double u = Math.log(Math.max(tp, T0) / T0) / Math.log(Q);
        int c0 = (int) Math.max(0, Math.min(KLASSEN - 2, Math.floor(u)));
        w1[0] = Math.max(0, Math.min(1, u - c0));
        return c0;
    }

    /** R₂ (m) für Hs (m), L₀ (m), tan β (Stockdon u. a. 2006; steil EurOtop 2018). */
    public static double r2(double hs, double l0, double tanb) {
        double hl = hs * l0;
        double st = 1.1 * (0.35 * tanb * Math.sqrt(hl) + 0.5 * Math.sqrt(hl * (0.563 * tanb * tanb + 0.004)));
        double xi = tanb / Math.sqrt(Math.max(hs, 1e-4) * 1.21 / l0);
        double eu = 1.65 * xi;
        if (xi > 1.0) eu = Math.min(eu, 4.0 - 1.5 / Math.sqrt(xi));
        return mix(st, hs * eu, smooth(0.08, 0.2, tanb));
    }

    /** R₂ nach Stockdon u. a. (2006), Gl. 19, allein (für die Prüfung). */
    public static double stockdon(double hs, double l0, double tanb) {
        double hl = hs * l0;
        return 1.1 * (0.35 * tanb * Math.sqrt(hl) + 0.5 * Math.sqrt(hl * (0.563 * tanb * tanb + 0.004)));
    }

    public static int hash(int a, int b, int c) {
        int h = a * 0x8da6b343 ^ b * 0xd8163841 ^ c * 0xcb1ab31f;
        h ^= h >>> 16;
        h *= 0x7feb352d;
        h ^= h >>> 15;
        h *= 0x846ca68b;
        h ^= h >>> 16;
        return h;
    }

    public static double u(int h) { return ((h >>> 8) + 0.5) / 16777216.0; }

    /** {g₁, g₂, Teilnahme} des Ereignisses m der Klasse c am Glied j bei Gewicht w der Klasse. */
    public static double[] glied(int m, int j, int c, double w) {
        int uc = 4 * c;
        double r = Math.sqrt(-2 * Math.log(u(hash(m, j, uc)))), th = PI2 * u(hash(m, j, uc + 1));
        double u3 = 0.025 + 0.95 * u(hash(m, j, uc + 2)), a = smooth(u3 - 0.025, u3 + 0.025, w);
        return new double[] {r * Math.cos(th), r * Math.sin(th), a};
    }

    /** Höhe H (m) des Ereignisses m an der Längslage (Glied j, Anteil fs). */
    public static double hoehe(int m, int j, double fs, int c, double w, double hs) {
        double[] a = glied(m, j, c, w), b = glied(m, j + 1, c, w);
        double s = fs * fs * (3 - 2 * fs), nrm = 1 / Math.sqrt((1 - s) * (1 - s) + s * s);
        double gx = (a[0] * (1 - s) + b[0] * s) * nrm, gy = (a[1] * (1 - s) + b[1] * s) * nrm;
        return 0.5 * hs * Math.hypot(gx, gy) * mix(a[2], b[2], s);
    }

    /** Phase und Längslage der Klasse c an der Linie (Ost, Nord relativ zum Auge): {n, τ, j, fs}. */
    public static double[] phase(Kopf k, int c, double plO, double plN) {
        double T = periode(c), om = PI2 / T, k0 = om * om / G, ls = SEG * G * T * T / PI2;
        double ph = k.phase[c] - k0 * (k.dOst * plO + k.dNord * plN);
        double fl = Math.floor(ph / PI2);
        double us = k.rest[c] + (-k.dNord * plO + k.dOst * plN) / ls, fj = Math.floor(us);
        return new double[] {k.n0[c] + (int) fl, (ph - fl * PI2) / om, k.j0[c] + (int) fj, us - fj};
    }

    // ------------------------------------------------------------------ Feld

    /**
     * Werte des Felds am Ort (Ost, Nord relativ zum Auge) wie {@code ufFeld}: {η₀, Sperre, tan β, Hs, n̂ O, n̂ N, Tp, Hs
     * ohne Richtung}; null ohne. Hs und Hs ohne Richtung ungewichtet über die gültigen Ecken (fallen zum Rand ab).
     */
    public static double[] feld(Kopf k, double qO, double qN) {
        if (k.zellen == null) return null;
        double ux = (qO - k.lageOst) / k.zelle - 0.5, uy = (qN - k.lageNord) / k.zelle - 0.5;
        if (ux < 0 || uy < 0 || ux >= k.nx - 1 || uy >= k.ny - 1) return null;
        int cx = (int) Math.floor(ux), cy = (int) Math.floor(uy);
        double fx = ux - cx, fy = uy - cy;
        double[] s = new double[WERTE];
        double sw = 0;
        for (int q = 0; q < 4; q++) {
            int i = cx + (q & 1), j = cy + (q >> 1), b = WERTE * (j * k.nx + i);
            if (k.zellen[b + 2] <= 0) continue;
            double w = ((q & 1) == 0 ? 1 - fx : fx) * ((q >> 1) == 0 ? 1 - fy : fy);
            for (int v = 0; v < WERTE; v++) s[v] += w * k.zellen[b + v];
            sw += w;
        }
        if (sw <= 1e-6) return null;
        double hs = s[3], hr = s[7];
        for (int v = 0; v < WERTE; v++) s[v] /= sw;
        double ln = Math.hypot(s[4], s[5]);
        s[2] = clamp(s[2], TANB_MIN, TANB_MAX);
        s[3] = hs;
        s[4] = ln > 1e-6 ? s[4] / ln : 0;
        s[5] = ln > 1e-6 ? s[5] / ln : 0;
        s[7] = hr;
        return s;
    }

    // ------------------------------------------------------------------ Land und Brandung

    /**
     * Das Uferband an Land am Ort (Ost, Nord relativ zum Auge) mit der Höhe z (m NHN), wie {@code ufLand}: {Wasser der
     * Zunge (m), Schaum, Glanz, Spitzen, Nässe, Lage zur Hülle (m), Hülle (m), Lage zur Linie x (m)}; null ohne Uferband.
     */
    public static double[] land(Kopf k, double qO, double qN, double z) {
        double[] o = feld(k, qO, qN);
        if (o == null) return null;
        double hs = o[3];
        if (hs < 0.005) return null;
        double tb = o[2], zr = z - o[0], zc = Math.max(zr, o[1] - o[0]), x = zc / tb;
        double[] w1a = new double[1];
        int c0 = klassen(o[6], w1a);
        double w1 = w1a[0];
        double t1 = periode(c0 + 1), l1 = G * t1 * t1 / PI2;
        double rmax = Math.min(1.44 * r2(hs, l1, tb), X_MAX * tb);
        if (zc > rmax + 0.02) return null;
        double cosb = 1 / Math.sqrt(1 + tb * tb), sinb = tb * cosb;
        if (zr < 0) return null;                                                // unter dem Ruhewasser: dort zeichnet das Wasser
        double sh = clamp(zr / tb, -X_MAX, X_MAX), plO = qO + sh * o[4], plN = qN + sh * o[5];
        double wasser = 0, schaum = 0, glanz = 0, spitze = 0, huelle = 0;
        for (int kk = 0; kk < 2; kk++) {
            int c = c0 + kk;
            double w = kk == 0 ? 1 - w1 : w1;
            if (w < 0.001) continue;
            double T = periode(c), l0 = G * T * T / PI2, rr = r2(hs, l0, tb);
            double[] ph = phase(k, c, plO, plN);
            int n = (int) ph[0], j = (int) ph[2];
            double tau = ph[1], fs = ph[3], aus = 1 - tau / T;
            for (int e = 0; e < HUELLE; e++) {
                int m = n - e;
                double H = hoehe(m, j, fs, c, w, hs);
                double X = Math.min(C_R * rr * Math.sqrt(H / hs) / tb, X_MAX);
                if (X <= 1e-3) continue;
                if (e >= LAND) {
                    huelle = Math.max(huelle, X * (e == HUELLE - 1 ? aus : 1));
                    continue;
                }
                double te = tau + e * T, u0 = Math.sqrt(2 * G * X * tb), D = Math.min(2 * u0 / (G * sinb), KAPPA * T), uu = te / D;
                double xf = uu >= 1 ? 0 : front(X, uu);
                huelle = Math.max(huelle, uu < P ? xf : X);
                if (uu < 1) {
                    if (x < xf) {
                        double d = xf - x, tt = Math.max(te, 0.05), hcap = H_BORE * H / (1 + te / (0.25 * D));
                        wasser = Math.max(wasser, Math.min(hcap, d * d / (9 * G * cosb * cosb * cosb * tt * tt)));
                        double fr = (1 - smooth(0, 0.6, d)) * (uu < P ? 1 : 0.35);
                        double koerper = x >= 0 ? 0.7 * Math.exp(-te / TAU_ZUNGE) * Math.exp(-d / 3.0) : 0;
                        schaum = Math.max(schaum, Math.max(fr, koerper));
                        continue;
                    }
                    if (uu <= P || x >= X) continue;
                } else if (x >= X) continue;
                double tl = D * (P + (1 - P) * Math.sqrt(Math.max(0, 1 - x / X)));
                double alter = Math.max(0, te - tl), f = e == LAND - 1 ? aus : 1;
                glanz = Math.max(glanz, f * Math.exp(-alter / TAU_GLANZ));
                spitze = Math.max(spitze, f * Math.exp(-alter / TAU_SPITZE));
            }
        }
        return new double[] {wasser, schaum, wasser > 0 ? 1 : glanz, wasser > 0 ? 0 : spitze, 1 - smooth(-0.3, 0.3, x - huelle), x - huelle, huelle, x};
    }

    /** Lage der Front (m waagerecht über der Linie) beim Anteil uu der Dauer, für den weitesten Lauf X. */
    public static double front(double X, double uu) {
        if (uu < P) { double a = (P - uu) / P; return X * (1 - a * a); }
        double a = (uu - P) / (1 - P);
        return X * (1 - a * a);
    }

    /** Die Brandung im Wasser am Ort mit der Tiefe h₀ (m), wie {@code ufSurf}: {Schaum der Walzen, Gewicht}; null ohne Uferband. */
    public static double[] surf(Kopf k, double qO, double qN, double h0) { return surf(k, qO, qN, h0, VOR, 2); }

    /** Wie oben mit einem anderen Fenster der Ereignisse (für die Prüfung: ein weiteres Fenster ändert nichts). */
    public static double[] surf(Kopf k, double qO, double qN, double h0, int vor, int nach) {
        double[] o = feld(k, qO, qN);
        if (o == null) return null;
        double hs = o[3], hr = o[7];
        if (hr < 0.005) return null;
        double tb = o[2], uOn = -(k.uOst * o[4] + k.uNord * o[5]);
        double gam = 0.78 * (1 - 0.15 * clamp(uOn / 15, -1, 1));
        double[] w1a = new double[1];
        int c0 = klassen(o[6], w1a);
        double w1 = w1a[0];
        double reach = 0.5 * (VOR - 1) * periode(c0) * Math.pow(Q, w1) * Math.sqrt(G) * tb, hl = Math.min(1.5 * hr / gam, reach * reach);
        double gewicht = 1 - smooth(0.7 * hl, hl, h0);
        if (hs < 0.005 || h0 > 2.9 * hs / gam) return new double[] {0, gewicht};
        double sh = clamp(h0 / tb, 0, X_SURF), plO = qO - sh * o[4], plN = qN - sh * o[5];
        double tx = -2 * Math.sqrt(Math.max(h0, 0)) / (Math.sqrt(G) * tb), weiss = 0;
        for (int kk = 0; kk < 2; kk++) {
            int c = c0 + kk;
            double w = kk == 0 ? 1 - w1 : w1;
            if (w < 0.001) continue;
            double T = periode(c), ts = clamp(T, 1, TAU_SURF), reichw = smooth(-(VOR - 1) * T, -(VOR - 2) * T, tx);
            if (reichw <= 0) continue;
            double[] ph = phase(k, c, plO, plN);
            int n = (int) ph[0], j = (int) ph[2];
            double tau = ph[1], fs = ph[3];
            for (int e = -vor; e <= nach; e++) {
                double te = tau + e * T, dt = te - tx;
                if (dt < 0 || dt > 3 * ts) continue;
                double H = hoehe(n - e, j, fs, c, w, hs), hb = H / gam;
                if (h0 >= hb) continue;
                double ein = 1 - smooth(0.6 * hb, hb, h0), troll = 0.9 * H / Math.sqrt(G * Math.max(h0, 0.01));
                double f = dt < troll ? 1 : Math.exp(-(dt - troll) / ts) * (1 - smooth(2 * ts, 3 * ts, dt));
                weiss = Math.max(weiss, ein * f * reichw);
            }
        }
        return new double[] {weiss, gewicht};
    }

    // ------------------------------------------------------------------ Hilfen

    static double mix(double a, double b, double s) { return a + (b - a) * s; }

    static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    /** smoothstep wie GLSL (auch mit a &gt; b). */
    public static double smooth(double a, double b, double v) {
        double t = clamp((v - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
