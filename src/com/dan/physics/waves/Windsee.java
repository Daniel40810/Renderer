package com.dan.physics.waves;

/**
 * Windsee aus Wind, Fetch und Tiefe (Seegang Werkbuch 118, S10a, SF199 A): der Seegang einer Szene ohne Spektrum
 * (live, Archive ohne {@code waves.*}) als stationäre, fetchbegrenzte See im flachen Wasser.
 * <ul>
 * <li><b>Wachstum</b> nach Young und Verhagen (1996), Lake George: mit ε = g² E / U⁴, ν = f_p U / g, δ = g d / U²,
 * χ = g F / U² gilt ε = 3,64 · 10⁻³ (tanh A₁ · tanh(B₁ / tanh A₁))^1,74 mit A₁ = 0,493 δ^0,75, B₁ = 3,13 · 10⁻³ χ^0,57 und
 * ν = 0,133 (tanh A₂ · tanh(B₂ / tanh A₂))^−0,37 mit A₂ = 0,331 δ^1,01, B₂ = 5,215 · 10⁻⁴ χ^0,73. Im tiefen Wasser
 * folgt daraus JONSWAP (ε = 1,6 · 10⁻⁷ χ, ν = 2,18 χ^−0,27) und voll ausgereift Pierson–Moskowitz (H_s = 0,24 U²/g); bei
 * begrenzter Tiefe ε = 1,06 · 10⁻³ δ^1,3 und ν = 0,20 δ^−0,375 ({@link #hsTp}, geprüft in {@code demo.WindseeCheck}).
 * Breugem und Holthuijsen (2007) fanden in denselben Daten für junge See im Tiefen rund 30 % höhere Wellen; das bleibt als
 * bekannte Abweichung.</li>
 * <li><b>Fetch</b> ({@link #fetch}): je Zelle die Strecke gegen den Wind bis zum ersten trockenen Ort, als Rückgriff Zelle
 * für Zelle (aufwind: F = F_oben + s), in Schritten von einer Spalte (oder Zeile) zur nächsten, oben linear zwischen den
 * zwei Nachbarn. Dazu das Integral der Tiefe längs des Wegs; seine mittlere Tiefe geht in die Formel, die Tiefe am Ort
 * begrenzt sie ({@link #hsTpOrt}). Wirksamer Fetch aus {@link #STRAHLEN} Strahlen um die Windrichtung, gewichtet mit cos² [G,
 * nach dem Gedanken des „effective fetch“ der Küsteningenieure].</li>
 * <li><b>Schaumkrönchen</b> ({@link #bedeckung}): Bedeckung W = √(W_Callaghan · W_Monahan) wie das Schaumfeld (S4a-2),
 * ab 3 m/s einsetzend, voll ab 4 m/s [G, Bft 3], mit dem Wellenalter gewichtet: Eine junge, steile See bricht mehr,
 * Faktor √(0,8 / (c_p / U₁₀)) in 0,5 … 2 [G]; unter 2 cm Wellenhöhe keine, voll ab 5 cm [G].</li>
 * <li><b>mss</b> ({@link #mss}): Neigungsvarianz eines JONSWAP (γ 3,3) bis zur Frequenz {@link #F_KRAEUSEL} (Wellenlänge
 * 1 m im Tiefen, dort beginnt die Kräuselung des Bilds), Wellenzahl wie im Tiefen.</li>
 * </ul>
 * Kennt nur {@code java.*}. Richtungen: Wind {@code (ux, uy)} wohin er weht, im Gitter (x Ost, y Nord).
 */
public final class Windsee {
    public static final String VERSION = "0.1";
    public static final double G = 9.81;
    /** Unter diesem Wind (m/s) keine Windsee [G; Katzenpfoten: Kräusel ab 1,5 m/s, Kahma und Donelan 1988]. */
    public static final double U_MIN = 1.5;
    /** Fetch, wo der Weg gegen den Wind das gröbste Gitter verlässt und dort Wasser ist (m) [G: offene See]. */
    public static final double F_RAND = 100_000;
    /** Strahlen um die Windrichtung (Grad) und ihre Gewichte cos² [G]. */
    public static final double[] STRAHLEN = {0, -20, 20, -40, 40};
    /** Kürzeste Periode, die gemeldet wird (s), damit ln f_p endlich bleibt [G]. */
    public static final double TP_MIN = 0.3;
    /**
     * Fetch (m), auf dem die Kräusel zu ihrer vollen Neigung wachsen: Faktor 1 − exp(−F / F_KRAEUSEL) [G]. Am Lee-Ufer bleibt
     * das Wasser so auf den ersten Metern glatt (dort ist auch der Wind am Wasser schwächer).
     */
    public static final double F_KRAEUSEL_M = 25;
    /** Obere Frequenz der Neigungsvarianz (Hz): Wellenlänge 1 m im Tiefen, √(g / (2π · 1 m)). */
    public static final double F_KRAEUSEL = Math.sqrt(G / (2 * Math.PI));

    private Windsee() { }

    // ------------------------------------------------------------------ Wachstum (Young und Verhagen 1996)

    /**
     * {H_s (m), T_p (s)} nach Young und Verhagen (1996) für Wind u (m/s in 10 m), Fetch (m) und Tiefe (m). Unter
     * {@link #U_MIN}, ohne Fetch oder ohne Tiefe {0, 0}.
     */
    public static double[] hsTp(double u, double fetch, double tiefe) {
        if (!(u >= U_MIN) || !(fetch > 0) || !(tiefe > 0)) return new double[] {0, 0};
        double u2 = u * u, delta = G * tiefe / u2, chi = G * fetch / u2;
        double a1 = 0.493 * Math.pow(delta, 0.75), b1 = 3.13e-3 * Math.pow(chi, 0.57);
        double t1 = Math.tanh(a1);
        double eps = 3.64e-3 * Math.pow(t1 * Math.tanh(b1 / t1), 1.74);
        double a2 = 0.331 * Math.pow(delta, 1.01), b2 = 5.215e-4 * Math.pow(chi, 0.73);
        double t2 = Math.tanh(a2);
        double nu = 0.133 * Math.pow(t2 * Math.tanh(b2 / t2), -0.37);
        double e = eps * u2 * u2 / (G * G);
        double hs = 4 * Math.sqrt(e), tp = u / (nu * G);
        if (!(hs > 0) || !Double.isFinite(tp)) return new double[] {0, 0};
        return new double[] {hs, Math.max(TP_MIN, tp)};
    }

    /**
     * Wie {@link #hsTp} mit der mittleren Tiefe längs des Fetchs, dazu begrenzt durch die voll ausgereifte See der Tiefe am
     * Ort (H_s und T_p je höchstens ihr Wert bei unbegrenztem Fetch und der Tiefe am Ort) [G].
     */
    public static double[] hsTpOrt(double u, double fetch, double tiefeMittel, double tiefeOrt) {
        double[] a = hsTp(u, fetch, tiefeMittel);
        if (a[0] == 0) return a;
        double[] lim = hsTpGrenze(u, tiefeOrt);
        if (lim[0] == 0) return new double[] {0, 0};
        return new double[] {Math.min(a[0], lim[0]), Math.max(TP_MIN, Math.min(a[1], lim[1]))};
    }

    /** Die voll ausgereifte See der Tiefe d (Fetch unbegrenzt): ε = 3,64 · 10⁻³ (tanh A₁)^1,74, ν = 0,133 (tanh A₂)^−0,37. */
    public static double[] hsTpGrenze(double u, double tiefe) {
        if (!(u >= U_MIN) || !(tiefe > 0)) return new double[] {0, 0};
        double u2 = u * u, delta = G * tiefe / u2;
        double eps = 3.64e-3 * Math.pow(Math.tanh(0.493 * Math.pow(delta, 0.75)), 1.74);
        double nu = 0.133 * Math.pow(Math.tanh(0.331 * Math.pow(delta, 1.01)), -0.37);
        return new double[] {4 * Math.sqrt(eps) * u2 / G, Math.max(TP_MIN, u / (nu * G))};
    }

    // ------------------------------------------------------------------ Schaumkrönchen

    /** Bedeckung mit Schaum (Anteil 0 … 1) bei Wind u (m/s), Wellenhöhe hs (m) und Periode tp (s); siehe Kopf. */
    public static double bedeckung(double u, double hs, double tp) {
        if (!(u > 3) || !(hs > 0.02) || !(tp > 0)) return 0;
        double wc = 4.82e-6 * Math.pow(u + 1.98, 3), wm = 3.84e-6 * Math.pow(u, 3.41);
        double w = Math.sqrt(wc * wm) * glatt((u - 3) / 1.0) * glatt((hs - 0.02) / 0.03);
        double cp = G * tp / (2 * Math.PI);
        double alter = Math.max(0.5, Math.min(2.0, Math.sqrt(0.8 / Math.max(1e-3, cp / u))));
        return Math.min(1, w * alter);
    }

    private static double glatt(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    // ------------------------------------------------------------------ mss eines JONSWAP

    private static final int MSS_N = 256;
    private static final double MSS_LN_VON = Math.log(0.05), MSS_LN_BIS = Math.log(400);
    /** ∫₀^r x⁴ Ŝ(x) dx über ln r, Ŝ der JONSWAP (γ 3,3) in x = f/f_p mit ∫Ŝ = 1. */
    private static final double[] MSS_I = mssTafel();

    private static double jonswap(double x) {
        if (x <= 0) return 0;
        double s = x <= 1 ? 0.07 : 0.09, r = Math.exp(-(x - 1) * (x - 1) / (2 * s * s));
        return Math.pow(x, -5) * Math.exp(-1.25 * Math.pow(x, -4)) * Math.pow(3.3, r);
    }

    private static double[] mssTafel() {
        // Normierung und Integral in feinen Schritten über ln x
        int n = 200_000;
        double lo = Math.log(0.05), hi = Math.log(400), d = (hi - lo) / n;
        double norm = 0;
        double[] kum = new double[n + 1];
        double s4 = 0;
        for (int i = 0; i < n; i++) {
            double x = Math.exp(lo + (i + 0.5) * d), sx = jonswap(x) * x * d;   // dx = x d(ln x)
            norm += sx;
            s4 += sx * x * x * x * x;
            kum[i + 1] = s4;
        }
        double[] t = new double[MSS_N];
        for (int k = 0; k < MSS_N; k++) {
            double lr = MSS_LN_VON + (MSS_LN_BIS - MSS_LN_VON) * k / (MSS_N - 1);
            int i = (int) Math.round((lr - lo) / d);
            t[k] = kum[Math.max(0, Math.min(n, i))] / norm;
        }
        return t;
    }

    /** ∫₀^r x⁴ Ŝ(x) dx (r = f_c / f_p). */
    public static double mssIntegral(double r) {
        if (!(r > 0)) return 0;
        double u = (Math.log(r) - MSS_LN_VON) / (MSS_LN_BIS - MSS_LN_VON) * (MSS_N - 1);
        if (u <= 0) return MSS_I[0] * Math.pow(r / Math.exp(MSS_LN_VON), 5);   // ganz unter der Spitze: wächst wie die Flanke
        if (u >= MSS_N - 1) return MSS_I[MSS_N - 1] + Math.log(r) - MSS_LN_BIS;   // Schwanz f⁻⁵: x⁴ Ŝ ~ 1/x, also + ln
        int i = (int) u;
        double f = u - i;
        return MSS_I[i] + f * (MSS_I[i + 1] - MSS_I[i]);
    }

    /** Neigungsvarianz bis {@link #F_KRAEUSEL}: (2π)⁴ / g² · m₀ · f_p⁴ · I(f_c / f_p), m₀ = H_s²/16. */
    public static double mss(double hs, double tp) {
        if (!(hs > 0) || !(tp > 0)) return 0;
        double fp = 1 / tp, w = 2 * Math.PI;
        return w * w * w * w / (G * G) * hs * hs / 16 * fp * fp * fp * fp * mssIntegral(F_KRAEUSEL / fp);
    }

    // ------------------------------------------------------------------ Fetch

    /** Was der Weg gegen den Wind außerhalb des Gitters findet. */
    public interface Rand {
        /**
         * Fetch (m) und Integral der Tiefe (m²) an einem Ort außerhalb des Gitters (x, y in m ab der Südwestecke des
         * Gitters) in {@code fd[0..1]}; {@code fd[2]} = 1, wenn dort Wasser ist, sonst 0.
         */
        void am(double x, double y, double[] fd);
    }

    /** Offene See am Rand: Fetch {@link #F_RAND}, mittlere Tiefe die der Zelle (das Integral rechnet der Aufrufer). */
    public static final Rand OFFEN = (x, y, fd) -> {
        fd[0] = F_RAND;
        fd[1] = Double.NaN;
        fd[2] = 1;
    };

    /**
     * Fetch und Integral der Tiefe für eine Windrichtung. Nass ist eine Zelle mit {@code tiefe[c] > 0} (NaN: trocken).
     *
     * @param ux, uy Richtung, wohin der Wind weht (muss nicht normiert sein)
     * @param f      Ausgabe: Fetch (m), 0 trocken
     * @param d      Ausgabe: ∫ Tiefe ds längs des Wegs (m²)
     */
    public static void fetch(int nx, int ny, double dx, double dy, float[] tiefe, double ux, double uy, Rand rand, float[] f, float[] d) {
        double n = Math.hypot(ux, uy);
        if (!(n > 0)) {
            for (int c = 0; c < nx * ny; c++) {
                boolean nass = tiefe[c] > 0;
                f[c] = nass ? (float) F_RAND : 0;
                d[c] = nass ? (float) (F_RAND * tiefe[c]) : 0;
            }
            return;
        }
        ux /= n;
        uy /= n;
        double[] fd = new double[3];
        if (Math.abs(ux) * dy >= Math.abs(uy) * dx) {
            // Spalte für Spalte: der Weg gegen den Wind trifft die vorige Spalte
            int si = ux > 0 ? 1 : -1;
            double s = dx / Math.abs(ux), sj = -uy * s / dy;           // Weg (m) und Versatz in Zeilen
            for (int k = 0; k < nx; k++) {
                int i = si > 0 ? k : nx - 1 - k, ip = i - si;
                for (int j = 0; j < ny; j++) {
                    int c = i + nx * j;
                    float t = tiefe[c];
                    if (!(t > 0)) {
                        f[c] = 0;
                        d[c] = 0;
                        continue;
                    }
                    double yj = j + sj;
                    oben(nx, ny, dx, dy, tiefe, f, d, true, ip, yj, i, j, -ux * s, -uy * s, rand, fd);
                    schreibe(c, t, s, fd, f, d);
                }
            }
        } else {
            int sj = uy > 0 ? 1 : -1;
            double s = dy / Math.abs(uy), si = -ux * s / dx;
            for (int k = 0; k < ny; k++) {
                int j = sj > 0 ? k : ny - 1 - k, jp = j - sj;
                for (int i = 0; i < nx; i++) {
                    int c = i + nx * j;
                    float t = tiefe[c];
                    if (!(t > 0)) {
                        f[c] = 0;
                        d[c] = 0;
                        continue;
                    }
                    double xi = i + si;
                    oben(nx, ny, dx, dy, tiefe, f, d, false, jp, xi, i, j, -ux * s, -uy * s, rand, fd);
                    schreibe(c, t, s, fd, f, d);
                }
            }
        }
    }

    /** F = F_oben + s, wobei ein halb trockener Nachbar oben nur den halben Schritt gibt (die Küste liegt dazwischen) [G]. */
    private static void schreibe(int c, float t, double s, double[] fd, float[] f, float[] d) {
        double w = fd[2];
        double sw = s * (0.5 + 0.5 * w);
        double dIn = Double.isNaN(fd[1]) ? fd[0] * t : fd[1];
        f[c] = (float) (fd[0] + sw);
        d[c] = (float) (dIn + sw * t);
    }

    /**
     * Fetch, Tiefenintegral und Nässe oben am Weg gegen den Wind: in der Spalte (oder Zeile) {@code q}, an der Stelle
     * {@code p} (Zellen, quer), linear zwischen zwei Zellen. Liegt die Stelle außerhalb der äußersten Zellmitte, gilt
     * dort der Wert von {@code rand} (am Ort des Wegs), linear zur äußersten Zelle; außerhalb des Gitters ganz {@code rand}.
     * So läuft ein Weg, der schräg auf den Rand des Gitters trifft, nicht längs der Randzeile weiter (Befund beim Bau).
     */
    private static void oben(int nx, int ny, double dx, double dy, float[] tiefe, float[] f, float[] d, boolean spalte, int q, double p,
                             int i, int j, double wx, double wy, Rand rand, double[] fd) {
        int quer = spalte ? ny : nx, laengs = spalte ? nx : ny;
        double x = (i + 0.5) * dx + wx, y = (j + 0.5) * dy + wy;
        if (q < 0 || q >= laengs || p <= -1 || p >= quer) {
            rand.am(x, y, fd);
            return;
        }
        if (p < 0 || p > quer - 1) {
            int pe = p < 0 ? 0 : quer - 1;
            double a = p < 0 ? -p : p - (quer - 1);                      // Anteil des Rands
            int c = spalte ? q + nx * pe : pe + nx * q;
            rand.am(x, y, fd);
            double fr = fd[0], dr = Double.isNaN(fd[1]) ? fd[0] * Math.max(0, tiefe[c]) : fd[1], wr = fd[2];
            double we = tiefe[c] > 0 ? 1 : 0;
            fd[0] = a * fr + (1 - a) * f[c];
            fd[1] = a * dr + (1 - a) * d[c];
            fd[2] = a * wr + (1 - a) * we;
            return;
        }
        int p0 = Math.min((int) Math.floor(p), Math.max(0, quer - 2)), p1 = Math.min(p0 + 1, quer - 1);
        double a = p - p0;
        int c0 = spalte ? q + nx * p0 : p0 + nx * q, c1 = spalte ? q + nx * p1 : p1 + nx * q;
        double w0 = tiefe[c0] > 0 ? 1 : 0, w1 = tiefe[c1] > 0 ? 1 : 0;
        fd[0] = (1 - a) * f[c0] + a * f[c1];
        fd[1] = (1 - a) * d[c0] + a * d[c1];
        fd[2] = (1 - a) * w0 + a * w1;
    }

    /**
     * Rand des gröbsten Gitters: Die Welt draußen setzt die Randzelle fort, an der der Weg das Gitter verlässt – nass ist
     * offene See ({@link #F_RAND}), trocken ist Land (Fetch 0).
     */
    public static Rand kante(int nx, int ny, double dx, double dy, float[] tiefe) {
        return (x, y, fd) -> {
            int i = (int) Math.max(0, Math.min(nx - 1, Math.floor(x / dx))), j = (int) Math.max(0, Math.min(ny - 1, Math.floor(y / dy)));
            boolean nass = tiefe[i + nx * j] > 0;
            fd[0] = nass ? F_RAND : 0;
            fd[1] = nass ? Double.NaN : 0;
            fd[2] = nass ? 1 : 0;
        };
    }

    // ------------------------------------------------------------------ das Feld

    /** Faktor der Kräusel nach dem Fetch genau gegen den Wind (0 … 1), siehe {@link #F_KRAEUSEL_M}. */
    public static double kraeusel(double fetch) { return fetch > 0 ? 1 - Math.exp(-fetch / F_KRAEUSEL_M) : 0; }

    /** Ergebnis je Zelle: H_s (m), T_p (s), wirksamer Fetch (m), mittlere Tiefe längs des Fetchs (m), Bedeckung, mss, Faktor der Kräusel. */
    public static final class Feld {
        public final int nx, ny;
        public final double dx, dy;
        public final float[] hs, tp, fetch, tiefeMittel, bedeckung, mss, kraeusel;

        public Feld(int nx, int ny, double dx, double dy) {
            this.nx = nx;
            this.ny = ny;
            this.dx = dx;
            this.dy = dy;
            int n = nx * ny;
            hs = new float[n];
            tp = new float[n];
            fetch = new float[n];
            tiefeMittel = new float[n];
            bedeckung = new float[n];
            mss = new float[n];
            kraeusel = new float[n];
        }
    }

    /** Fetch und Tiefenintegral eines Gitters je Strahl ({@link #STRAHLEN}), für den Rand des nächstfeineren. */
    public static final class Strahlen {
        public final int nx, ny;
        public final double dx, dy;
        public final float[][] f, d;
        public final float[] tiefe;

        Strahlen(int nx, int ny, double dx, double dy, float[] tiefe) {
            this.nx = nx;
            this.ny = ny;
            this.dx = dx;
            this.dy = dy;
            this.tiefe = tiefe;
            f = new float[STRAHLEN.length][nx * ny];
            d = new float[STRAHLEN.length][nx * ny];
        }

        /**
         * Rand für ein feineres Gitter, dessen Südwestecke (ox, oy) m von der Südwestecke dieses liegt: Strahl k, bilinear
         * zwischen den Zellmitten; außerhalb dieses Gitters wie {@link #kante}.
         */
        public Rand rand(int k, double ox, double oy) {
            return (x, y, fd) -> {
                double u = (x + ox) / dx - 0.5, v = (y + oy) / dy - 0.5;
                if (u < -0.5 || v < -0.5 || u > nx - 0.5 || v > ny - 0.5) {
                    kante(nx, ny, dx, dy, tiefe).am(x + ox, y + oy, fd);
                    return;
                }
                u = Math.max(0, Math.min(nx - 1, u));
                v = Math.max(0, Math.min(ny - 1, v));
                int i0 = Math.min((int) u, Math.max(0, nx - 2)), j0 = Math.min((int) v, Math.max(0, ny - 2));
                int i1 = Math.min(i0 + 1, nx - 1), j1 = Math.min(j0 + 1, ny - 1);
                double a = u - i0, b = v - j0;
                int c00 = i0 + nx * j0, c10 = i1 + nx * j0, c01 = i0 + nx * j1, c11 = i1 + nx * j1;
                double w00 = (1 - a) * (1 - b), w10 = a * (1 - b), w01 = (1 - a) * b, w11 = a * b;
                float[] ff = f[k], dd = d[k];
                fd[0] = w00 * ff[c00] + w10 * ff[c10] + w01 * ff[c01] + w11 * ff[c11];
                fd[1] = w00 * dd[c00] + w10 * dd[c10] + w01 * dd[c01] + w11 * dd[c11];
                fd[2] = w00 * (tiefe[c00] > 0 ? 1 : 0) + w10 * (tiefe[c10] > 0 ? 1 : 0) + w01 * (tiefe[c01] > 0 ? 1 : 0) + w11 * (tiefe[c11] > 0 ? 1 : 0);
            };
        }
    }

    /**
     * Rechnet ein Gitter: Fetch je Strahl (mit dem Rand aus dem gröberen Gitter oder offener See), wirksamer Fetch und
     * mittlere Tiefe (cos²-Mittel der Strahlen), H_s und T_p am Ort, Bedeckung, mss; trockene Zellen bekommen in
     * {@code fuellen} Durchgängen das Mittel nasser Nachbarn (damit das Bild am Ufer nicht zur Null hin mittelt) [G].
     *
     * @param grob   die Strahlen des nächstgröberen Gitters (null: {@link #kante})
     * @param ox, oy Lage der Südwestecke dieses Gitters in dem gröberen (m)
     * @return die Strahlen dieses Gitters (für das nächstfeinere)
     */
    public static Strahlen rechne(int nx, int ny, double dx, double dy, float[] tiefe, double u10, double windOst, double windNord,
                                  Strahlen grob, double ox, double oy, int fuellen, Feld aus) {
        Strahlen st = new Strahlen(nx, ny, dx, dy, tiefe);
        double u = Math.hypot(windOst, windNord);
        double th = Math.atan2(windNord, windOst);
        double[] w = new double[STRAHLEN.length];
        double ws = 0;
        for (int k = 0; k < STRAHLEN.length; k++) {
            double a = Math.toRadians(STRAHLEN[k]);
            w[k] = Math.cos(a) * Math.cos(a);
            ws += w[k];
            Rand r = grob == null ? kante(nx, ny, dx, dy, tiefe) : grob.rand(k, ox, oy);
            fetch(nx, ny, dx, dy, tiefe, Math.cos(th + a), Math.sin(th + a), r, st.f[k], st.d[k]);
        }
        final double wsum = ws;
        // je Zeile unabhängig: über die Kerne verteilt (die Rechnung je Zelle hängt nicht von der Reihenfolge ab)
        java.util.stream.IntStream.range(0, ny).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                int c = i + nx * j;
                float t = tiefe[c];
                if (!(t > 0)) {
                    aus.hs[c] = aus.tp[c] = aus.fetch[c] = aus.tiefeMittel[c] = aus.bedeckung[c] = aus.mss[c] = aus.kraeusel[c] = 0;
                    continue;
                }
                double fs = 0, ds = 0;
                for (int k = 0; k < STRAHLEN.length; k++) {
                    fs += w[k] * st.f[k][c];
                    ds += w[k] * st.d[k][c];
                }
                double fe = fs / wsum, dm = fs > 0 ? ds / fs : t;
                double[] ht = hsTpOrt(u10, fe, dm, t);
                aus.fetch[c] = (float) fe;
                aus.tiefeMittel[c] = (float) dm;
                aus.hs[c] = (float) ht[0];
                aus.tp[c] = (float) ht[1];
                aus.bedeckung[c] = (float) bedeckung(u10, ht[0], ht[1]);
                aus.mss[c] = (float) mss(ht[0], ht[1]);
                aus.kraeusel[c] = (float) kraeusel(st.f[0][c]);              // der Weg genau gegen den Wind
            }
        });
        if (fuellen > 0) fuelle(nx, ny, tiefe, fuellen, aus.hs, aus.tp, aus.bedeckung, aus.mss, aus.kraeusel);
        return st;
    }

    /**
     * Trockene Zellen (Tiefe ≤ 0) bekommen in {@code durchgaenge} Durchgängen das Mittel ihrer gefüllten Nachbarn (acht);
     * H_s, T_p, Bedeckung und mss zusammen, aus derselben Nachbarschaft.
     */
    public static void fuelle(int nx, int ny, float[] tiefe, int durchgaenge, float[]... felder) {
        int n = nx * ny;
        boolean[] voll = new boolean[n];
        for (int c = 0; c < n; c++) voll[c] = tiefe[c] > 0 && felder[0][c] > 0;
        int[] neu = new int[n];
        for (int d = 0; d < durchgaenge; d++) {
            int m = 0;
            for (int j = 0; j < ny; j++)
                for (int i = 0; i < nx; i++) {
                    int c = i + nx * j;
                    if (voll[c] || tiefe[c] > 0) continue;
                    boolean nb = false;
                    for (int b = -1; b <= 1 && !nb; b++)
                        for (int a = -1; a <= 1; a++) {
                            int ii = i + a, jj = j + b;
                            if ((a | b) == 0 || ii < 0 || jj < 0 || ii >= nx || jj >= ny) continue;
                            if (voll[ii + nx * jj]) {
                                nb = true;
                                break;
                            }
                        }
                    if (nb) neu[m++] = c;
                }
            if (m == 0) break;
            // erst alle Werte, dann erst „voll“ setzen (ein Durchgang breitet sich um eine Zelle aus)
            float[][] wert = new float[felder.length][m];
            for (int q = 0; q < m; q++) {
                int c = neu[q], i = c % nx, j = c / nx, z = 0;
                double[] s = new double[felder.length];
                for (int b = -1; b <= 1; b++)
                    for (int a = -1; a <= 1; a++) {
                        int ii = i + a, jj = j + b;
                        if ((a | b) == 0 || ii < 0 || jj < 0 || ii >= nx || jj >= ny || !voll[ii + nx * jj]) continue;
                        for (int k = 0; k < felder.length; k++) s[k] += felder[k][ii + nx * jj];
                        z++;
                    }
                for (int k = 0; k < felder.length; k++) wert[k][q] = (float) (s[k] / z);
            }
            for (int q = 0; q < m; q++) {
                for (int k = 0; k < felder.length; k++) felder[k][neu[q]] = wert[k][q];
                voll[neu[q]] = true;
            }
        }
    }
}
