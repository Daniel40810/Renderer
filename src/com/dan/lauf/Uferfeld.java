package com.dan.lauf;

import com.dan.core.gitter.Gelaende;
import com.dan.core.szene.Seegangsnetz;
import com.dan.core.szene.Seegangsoptik;
import com.dan.core.szene.Spiegelbild;
import com.dan.core.szene.Uferband;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import java.util.stream.IntStream;


/**
 * Das Feld des Uferbands um das Auge (Seegang Werkbuch 119, S10b, SF200 A): je Zelle von {@link #DX} m in einem Quadrat
 * von {@link #N} Zellen die Werte, die {@code core/gpu/uferband.glsl} (Gelände und Wasser) und {@link Uferband} lesen.
 * <ul>
 * <li><b>Ruhewasser η₀ und Sperre:</b> η_Bild des Wassers je Zelle ({@link Spiegelbild}); nass, wo es über dem Gelände
 * steht. Von den nassen Zellen aus eine Flut nach der Höhe (vier Nachbarn, die niedrigste Sperre zuerst): Die Sperre
 * einer trockenen Zelle ist die niedrigste Höhe, über die das Wasser sie erreicht (ein Deich sperrt das Land dahinter),
 * ihr η₀ das der Zelle, von der die Flut kam. Bis {@link #Z_MAX} m über η₀ [G]. Seit L8b (B9) sperrt auch der Abstand
 * zum Wasser: Sperre ≥ η₀ + {@link #ABSTAND_ANTEIL} · Abstand · tan β – so bekommt flaches Watt, das das Wasser trocken
 * nennt, obwohl es unter dem gefüllten η₀ liegt, keinen Film, sondern nur Auflauf bis {@code Uferband.X_MAX}.</li>
 * <li><b>Neigung und Normale:</b> aus dem Gelände, über {@link #GLAETTEN} Zellen zu jeder Seite gemittelt [G]; die
 * Normale zeigt bergab (seewärts).</li>
 * <li><b>Hs und Tp:</b> aus den Netzen des Seegangs (Archiv oder Windsee) auf einem Raster von {@link #SEE_RASTER}
 * Zellen, trockene Stellen aus nassen Nachbarn gefüllt [G]; für die Ereignisse Hs mal √(0,2 + 0,8 cos θ) mit θ zwischen
 * der Laufrichtung und der landwärtigen Normale, 0 für Wellen, die vom Ufer weglaufen [G]; daneben Hs ohne Richtung (wie
 * weit das Band das Weißwasser der Statistik ersetzt, auch im Lee). Beide mal dem Rand (die äußersten Zellen weich auf
 * 0); ungültig: tan β = 0.</li>
 * <li><b>Laufrichtung d̂ für die Phase:</b> das Mittel der Richtungen mit Hs² gewogen; neu erst, wenn sie um mehr als
 * {@link #DREHUNG_GRAD}° abweicht [G] (sonst springt die Phase weit vom Auge).</li>
 * <li><b>Zeit:</b> im Hintergrund (ein Faden), wenn das Auge mehr als {@link #NEU_WEG} m von der Mitte ist, alle
 * {@link #NEU_S} s Uhrzeit, wenn die Szenenzeit seither um mehr als {@link #NEU_ZEIT} s weiter ist, oder nach einem
 * Sprung der Szenenzeit um mehr als {@link #SPRUNG_S} s, mit neuen Gittern und mit einem neuen Stand des Seegangs
 * ({@code Seegangsnetz.fassung}); {@link #synchron} rechnet im Faden des Bilds (Standbilder, Filme).</li>
 * </ul>
 * Auf die Karte bringt es {@code render.water.Uferbild} (je Bild der Kopf: Lage relativ zum Auge, Phasen der Klassen zur
 * Szenenzeit; der Puffer unter {@link #PUFFER}). Aus mit {@code -Dlauf.uferband=aus} oder {@link #an} = false: dann legt
 * das Bild nichts ab, und Gelände und Wasser zeichnen wie vor S10b.
 */
public final class Uferfeld {
    public static final String VERSION = "0.1";
    public static final String PUFFER = Uferband.PUFFER;
    /** Vorgabe für {@link #an}: {@code -Dlauf.uferband=aus}. */
    public static volatile boolean AN = !"aus".equalsIgnoreCase(System.getProperty("lauf.uferband", "an"));
    public static final int N = 320;
    public static final double DX = 2;
    public static final double Z_MAX = 2.5, H_UNTEN = 4, HS_MIN = 0.01;
    public static final int GLAETTEN = 4, SEE_RASTER = 4, SEE_FUELLEN = 8, RAND = 12;
    /** Anteil des Abstands zum Wasser, der als Höhe sperrt: η₀ + Anteil · Abstand · tan β [G] (seit L8b, B9). */
    public static final double ABSTAND_ANTEIL = 0.8;
    public static final double NEU_WEG = 48, NEU_S = 2.0, NEU_ZEIT = 5, SPRUNG_S = 30, DREHUNG_GRAD = 10;
    /** Seit S10d: Windschatten bis so weit gegen den Wind (m) und ab dieser Höhe des Hindernisses über η₀ (m) [G]. */
    public static final double SCHUTZ_WEIT = 200, SCHUTZ_H_MIN = 0.3;

    private static final ExecutorService FADEN = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Uferfeld");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** Woraus das Feld entsteht; {@link #hoehe} und {@link #eta} müssen aus mehreren Fäden gehen. */
    public interface Quelle {
        /** η_Bild (m NHN) oder NaN, wo kein Wasser ist. */
        float eta(double ost, double nord);

        /** Höhe des Geländes (m NHN) oder NaN. */
        float hoehe(double ost, double nord);

        /** {Hs, Tp, Richtung wohin Ost, Nord (nicht normiert)} oder null ohne Seegang. */
        double[] see(double ost, double nord);

        /** Seit S10d: der Wind U₁₀ {Ost, Nord} (m/s, wohin) für den Windschatten; null: keiner (Vorgabe). */
        default double[] wind() { return null; }

        /**
         * Seit S10d: je Zelle des Felds (Südwestecke x0, y0; Zelle dx; n je Seite) die Höhe der Häuser (First, m NHN), NaN
         * ohne; null: keine Häuser (Vorgabe).
         */
        default float[] haeuser(double x0, double y0, double dx, int n) { return null; }
    }

    /**
     * Seit S10d (Seegang Werkbuch 122, SF204 A): Windschatten hinter Warft, Deich und Haus. Je nasse Zelle (η₀ über dem
     * Gelände) der Wind am Wasser U/U₀: gegen den Wind bis {@link #SCHUTZ_WEIT} m jedes Hindernis der Höhe H über η₀ (ab
     * {@link #SCHUTZ_H_MIN} m; Gelände oder First) im Abstand x gibt 0,15 + 0,85 · glatt(2, 25, x/H) [G, nach Messungen hinter
     * festen Windschirmen: im Lee bis rund 25 H geschwächt], das kleinste zählt. Sonst 1. Abtastung je Zelle (nächste).
     */
    public static float[] schutz(float[] z, float[] eta0, float[] haus, int n, double dx, double uOst, double uNord, boolean parallel) {
        int nn = n * n;
        float[] o = new float[nn];
        Arrays.fill(o, 1f);
        double u = Math.hypot(uOst, uNord);
        if (u < 0.5) return o;
        double vo = -uOst / u, vn = -uNord / u;                                 // gegen den Wind: woher er kommt
        int schritte = (int) (SCHUTZ_WEIT / dx);
        reihe(n, parallel).forEach(j -> {
            for (int i = 0; i < n; i++) {
                int c = i + n * j;
                float e = eta0[c];
                if (Float.isNaN(e) || Float.isNaN(z[c]) || !(e > z[c])) continue;
                double m = 1;
                for (int k = 1; k <= schritte; k++) {
                    double sx = i + vo * k, sy = j + vn * k;
                    int ii = (int) Math.round(sx), jj = (int) Math.round(sy);
                    if (ii < 0 || jj < 0 || ii >= n || jj >= n) break;
                    int b = ii + n * jj;
                    float zo = z[b];
                    if (haus != null && !Float.isNaN(haus[b]) && (Float.isNaN(zo) || haus[b] > zo)) zo = haus[b];
                    if (Float.isNaN(zo)) continue;
                    double h = zo - e;
                    if (h < SCHUTZ_H_MIN) continue;
                    double x = k * dx, f = 0.15 + 0.85 * Uferband.smooth(2, 25, x / h);
                    if (f < m) m = f;
                }
                o[c] = (float) m;
            }
        });
        return o;
    }

    /** Das Feld ist {@link Uferband.Feld} (core.szene, damit render.water es hochladen kann). */

    // ------------------------------------------------------------------ Rechnung

    /**
     * Rechnet das Feld um (ost, nord) – auf {@link #DX} gerastert – aus der Quelle; {@code richtung}: die vorige
     * Laufrichtung (null: keine), bleibt, wenn die neue um weniger als {@link #DREHUNG_GRAD}° abweicht.
     */
    public static Uferband.Feld rechne(Quelle q, double ost, double nord, double zeit, int n, double dx, double[] richtung) { return rechne(q, ost, nord, zeit, n, dx, richtung, true); }

    /** Wie oben; {@code parallel}: die Abtastung auf alle Kerne (sonst in diesem Faden). */
    public static Uferband.Feld rechne(Quelle q, double ost, double nord, double zeit, int n, double dx, double[] richtung, boolean parallel) {
        long t0 = System.nanoTime();
        double x0 = Math.floor(ost / dx) * dx - n / 2 * dx, y0 = Math.floor(nord / dx) * dx - n / 2 * dx;
        int nn = n * n;
        float[] z = new float[nn], eta = new float[nn];
        reihe(n, parallel).forEach(j -> {
            for (int i = 0; i < n; i++) {
                double o = x0 + (i + 0.5) * dx, no = y0 + (j + 0.5) * dx;
                z[i + n * j] = q.hoehe(o, no);
                eta[i + n * j] = q.eta(o, no);
            }
        });
        // Flut nach der Höhe: Sperre und η₀
        float[][] fl = flut(z, eta, n);
        float[] sperre = fl[0], eta0 = fl[1];
        // Abstand zum Wasser (Fase 1 / √2, zwei Durchgänge): wo das Gelände tiefer liegt, als die Neigung bis zum Wasser
        // erwarten lässt (trockene Zellen des Wassers unter η₀, flaches Watt), sperrt er (seit L8b, B9)
        float[] ab = abstand(eta, z, n, (float) dx);
        // geglättetes Gelände, Neigung und Normale
        float[] zg = glatt(z, n, GLAETTEN);
        // Seegang auf dem Raster, trockene Stellen gefüllt
        int m = (n + SEE_RASTER - 1) / SEE_RASTER + 1;
        double[][] see = new double[m * m][];
        reihe(m, parallel).forEach(b -> {
            for (int a = 0; a < m; a++) {
                double[] v = q.see(x0 + a * SEE_RASTER * dx, y0 + b * SEE_RASTER * dx);
                see[a + m * b] = v != null && v[0] > 0 && v[1] > 0 ? v : null;
            }
        });
        for (int p = 0; p < SEE_FUELLEN; p++) {
            double[][] neu = see.clone();
            boolean fehlt = false;
            for (int b = 0; b < m; b++)
                for (int a = 0; a < m; a++) {
                    if (see[a + m * b] != null) continue;
                    double[] s = new double[4];
                    int k = 0;
                    for (int d = 0; d < 4; d++) {
                        int aa = a + (d == 0 ? 1 : d == 1 ? -1 : 0), bb = b + (d == 2 ? 1 : d == 3 ? -1 : 0);
                        if (aa < 0 || bb < 0 || aa >= m || bb >= m || see[aa + m * bb] == null) continue;
                        for (int v = 0; v < 4; v++) s[v] += see[aa + m * bb][v];
                        k++;
                    }
                    if (k > 0) {
                        for (int v = 0; v < 4; v++) s[v] /= k;
                        neu[a + m * b] = s;
                    } else fehlt = true;
                }
            System.arraycopy(neu, 0, see, 0, see.length);
            if (!fehlt) break;
        }
        // Laufrichtung d̂: mit Hs² gewogen
        double sx = 0, sy = 0;
        for (double[] v : see) {
            if (v == null) continue;
            double l = Math.hypot(v[2], v[3]);
            if (l < 1e-6) continue;
            sx += v[0] * v[0] * v[2] / l;
            sy += v[0] * v[0] * v[3] / l;
        }
        double dO, dN;
        double ls = Math.hypot(sx, sy);
        if (ls > 1e-12) { dO = sx / ls; dN = sy / ls; }
        else if (richtung != null) { dO = richtung[0]; dN = richtung[1]; }
        else { dO = 1; dN = 0; }
        if (richtung != null && dO * richtung[0] + dN * richtung[1] > Math.cos(Math.toRadians(DREHUNG_GRAD))) {
            dO = richtung[0];
            dN = richtung[1];
        }
        // die Zellen; seit S10d dahinter je Zelle der Windschatten U/U₀ (Uferband.SCHUTZ)
        float[] w = new float[Uferband.WERTE * nn + 2 * nn];               // seit L8h dahinter das Loch (Uferband.loch)
        double[] wi = q.wind();
        float[] sch = schutz(z, eta0, wi != null ? q.haeuser(x0, y0, dx, n) : null, n, dx, wi != null ? wi[0] : 0, wi != null ? wi[1] : 0, parallel);
        System.arraycopy(sch, 0, w, Uferband.WERTE * nn, nn);
        // seit L8h: der Spiegel, wo die Flut die Zelle unter ihm erreicht (ohne Gelände über dem Spiegel dazwischen)
        for (int c = 0; c < nn; c++)
            w[(Uferband.WERTE + 1) * nn + c] = !Float.isNaN(eta0[c]) && !Float.isNaN(z[c]) && z[c] < eta0[c] && sperre[c] <= eta0[c] + Uferband.LOCH_EPS ? eta0[c] : Uferband.KEIN_LOCH;
        int[] gueltig = new int[1];
        final double fdO = dO, fdN = dN;
        reihe(n, parallel).forEach(j -> {
            int g = 0;
            for (int i = 0; i < n; i++) {
                int c = i + n * j, o = Uferband.WERTE * c;
                if (Float.isNaN(eta0[c]) || Float.isNaN(z[c]) || z[c] - eta0[c] < -H_UNTEN) continue;
                int il = Math.max(1, Math.min(n - 2, i)), jl = Math.max(1, Math.min(n - 2, j));
                double gx = (zg[il + 1 + n * jl] - zg[il - 1 + n * jl]) / (2 * dx), gy = (zg[il + n * (jl + 1)] - zg[il + n * (jl - 1)]) / (2 * dx);
                double tb = Math.hypot(gx, gy);
                // Seegang bilinear vom Raster
                double ua = (i + 0.5) / SEE_RASTER, ub = (j + 0.5) / SEE_RASTER;
                double[] s = rasterWert(see, m, ua, ub);
                if (s == null) continue;
                double l = Math.hypot(s[2], s[3]);
                double vo = l > 0.05 ? s[2] / l : fdO, vn = l > 0.05 ? s[3] / l : fdN;
                double nO, nN;
                if (tb > 1e-6) {
                    nO = -gx / tb;
                    nN = -gy / tb;
                } else {                                                      // eben (Polder, Watt): Normale gegen die Wellen
                    tb = Uferband.TANB_MIN;
                    nO = -vo;
                    nN = -vn;
                }
                double cosT = -(vo * nO + vn * nN);
                double hs = cosT < -0.25 ? 0 : s[0] * Math.sqrt(Math.max(0, Math.min(1, 0.2 + 0.8 * cosT)));
                if (s[0] < HS_MIN) continue;
                int rd = Math.min(Math.min(i, j), Math.min(n - 1 - i, n - 1 - j));
                double gilt = Math.max(0, Math.min(1, (rd - 2.0) / RAND));
                if (gilt <= 0) continue;
                double tbz = Math.max(Uferband.TANB_MIN, Math.min(Uferband.TANB_MAX, tb));
                w[o] = eta0[c];
                w[o + 1] = (float) Math.max(sperre[c], eta0[c] + ABSTAND_ANTEIL * ab[c] * tbz);
                w[o + 2] = (float) tbz;
                w[o + 3] = (float) (hs * gilt);
                w[o + 4] = (float) nO;
                w[o + 5] = (float) nN;
                w[o + 6] = (float) s[1];
                w[o + 7] = (float) (s[0] * gilt);
                g++;
            }
            synchronized (gueltig) { gueltig[0] += g; }
        });
        Uferband.Feld f = new Uferband.Feld(x0, y0, dx, n, w, dO, dN, ost, nord, zeit);
        f.gestartet = t0;
        f.ms = (System.nanoTime() - t0) / 1e6;
        f.gueltig = gueltig[0];
        return f;
    }

    /**
     * Flut nach der Höhe (vier Nachbarn, die niedrigste Sperre zuerst) von den nassen Zellen (η über dem Gelände) aus, bis
     * {@link #Z_MAX} über ihr η: {Sperre, η₀} je Zelle (trocken und nicht erreicht: ∞, NaN). Seit S10c auch für die
     * Zeiten zurück ({@code Naessefeld}).
     */
    static float[][] flut(float[] z, float[] eta, int n) {
        int nn = n * n;
        float[] sperre = new float[nn], eta0 = new float[nn];
        Arrays.fill(sperre, Float.POSITIVE_INFINITY);
        Arrays.fill(eta0, Float.NaN);
        Haufen h = new Haufen(nn);
        for (int c = 0; c < nn; c++)
            if (!Float.isNaN(eta[c]) && !Float.isNaN(z[c]) && eta[c] > z[c]) {
                sperre[c] = eta[c];
                eta0[c] = eta[c];
                h.rein(c, eta[c]);
            }
        while (h.n > 0) {
            float k = h.oben();
            int c = h.raus();
            if (k > sperre[c]) continue;
            int i = c % n, j = c / n;
            for (int d = 0; d < 4; d++) {
                int ii = i + (d == 0 ? 1 : d == 1 ? -1 : 0), jj = j + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (ii < 0 || jj < 0 || ii >= n || jj >= n) continue;
                int b = ii + n * jj;
                if (Float.isNaN(z[b])) continue;
                float s = Math.max(z[b], sperre[c]);
                if (s >= sperre[b] || s - eta0[c] > Z_MAX) continue;
                sperre[b] = s;
                eta0[b] = eta0[c];
                h.rein(b, s);
            }
        }
        return new float[][] {sperre, eta0};
    }

    /** Abstand (m) jeder Zelle zur nächsten nassen (η über dem Gelände), Fase 1 und √2 je Zelle; ohne nasse Zelle ∞. */
    static float[] abstand(float[] eta, float[] z, int n, float dx) {
        float[] d = new float[n * n];
        float inf = Float.POSITIVE_INFINITY, dd = (float) (Math.sqrt(2) * dx);
        for (int c = 0; c < n * n; c++) d[c] = !Float.isNaN(eta[c]) && !Float.isNaN(z[c]) && eta[c] > z[c] ? 0 : inf;
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                int c = i + n * j;
                float v = d[c];
                if (i > 0) v = Math.min(v, d[c - 1] + dx);
                if (j > 0) {
                    v = Math.min(v, d[c - n] + dx);
                    if (i > 0) v = Math.min(v, d[c - n - 1] + dd);
                    if (i < n - 1) v = Math.min(v, d[c - n + 1] + dd);
                }
                d[c] = v;
            }
        for (int j = n - 1; j >= 0; j--)
            for (int i = n - 1; i >= 0; i--) {
                int c = i + n * j;
                float v = d[c];
                if (i < n - 1) v = Math.min(v, d[c + 1] + dx);
                if (j < n - 1) {
                    v = Math.min(v, d[c + n] + dx);
                    if (i < n - 1) v = Math.min(v, d[c + n + 1] + dd);
                    if (i > 0) v = Math.min(v, d[c + n - 1] + dd);
                }
                d[c] = v;
            }
        return d;
    }

    private static IntStream reihe(int n, boolean parallel) { return parallel ? IntStream.range(0, n).parallel() : IntStream.range(0, n); }

    /** Bilinear im Raster (a, b in Rasterzellen); null, wenn eine Ecke fehlt. */
    private static double[] rasterWert(double[][] r, int m, double a, double b) {
        int a0 = (int) Math.max(0, Math.min(m - 2, Math.floor(a))), b0 = (int) Math.max(0, Math.min(m - 2, Math.floor(b)));
        double fa = Math.max(0, Math.min(1, a - a0)), fb = Math.max(0, Math.min(1, b - b0));
        double[] v00 = r[a0 + m * b0], v10 = r[a0 + 1 + m * b0], v01 = r[a0 + m * (b0 + 1)], v11 = r[a0 + 1 + m * (b0 + 1)];
        if (v00 == null || v10 == null || v01 == null || v11 == null) {
            // die nächste vorhandene Ecke
            double[][] e = {v00, v10, v01, v11};
            double[] wq = {(1 - fa) * (1 - fb), fa * (1 - fb), (1 - fa) * fb, fa * fb};
            int best = -1;
            for (int k = 0; k < 4; k++) if (e[k] != null && (best < 0 || wq[k] > wq[best])) best = k;
            return best < 0 ? null : e[best];
        }
        double[] s = new double[4];
        for (int v = 0; v < 4; v++) s[v] = (v00[v] * (1 - fa) + v10[v] * fa) * (1 - fb) + (v01[v] * (1 - fa) + v11[v] * fa) * fb;
        return s;
    }

    /**
     * Mittel über (2r+1)² Zellen; am Rand ein kleineres Fenster, das um die Zelle mittig bleibt (eine ebene Fläche bleibt
     * eben, ihre Neigung genau), über NaN nur die vorhandenen.
     */
    static float[] glatt(float[] z, int n, int r) {
        float[] a = new float[n * n], b = new float[n * n];
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                int rr = Math.min(r, Math.min(i, n - 1 - i));
                double s = 0;
                int k = 0;
                for (int d = -rr; d <= rr; d++) {
                    float v = z[i + d + n * j];
                    if (Float.isNaN(v)) continue;
                    s += v;
                    k++;
                }
                a[i + n * j] = k > 0 ? (float) (s / k) : Float.NaN;
            }
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                int rr = Math.min(r, Math.min(j, n - 1 - j));
                double s = 0;
                int k = 0;
                for (int d = -rr; d <= rr; d++) {
                    float v = a[i + n * (j + d)];
                    if (Float.isNaN(v)) continue;
                    s += v;
                    k++;
                }
                b[i + n * j] = k > 0 ? (float) (s / k) : z[i + n * j];
            }
        return b;
    }

    /** Ein Haufen nach dem kleinsten Schlüssel (float), wächst. */
    static final class Haufen {
        int[] id;
        float[] key;
        int n;

        Haufen(int platz) {
            id = new int[Math.max(16, platz)];
            key = new float[id.length];
        }

        void rein(int c, float k) {
            if (n == id.length) {
                id = Arrays.copyOf(id, 2 * n);
                key = Arrays.copyOf(key, 2 * n);
            }
            int p = n++;
            while (p > 0) {
                int o = (p - 1) >> 1;
                if (key[o] <= k) break;
                id[p] = id[o];
                key[p] = key[o];
                p = o;
            }
            id[p] = c;
            key[p] = k;
        }

        float oben() { return key[0]; }

        int raus() {
            int r = id[0];
            int c = id[--n];
            float k = key[n];
            int p = 0;
            while (true) {
                int a = 2 * p + 1;
                if (a >= n) break;
                if (a + 1 < n && key[a + 1] < key[a]) a++;
                if (key[a] >= k) break;
                id[p] = id[a];
                key[p] = key[a];
                p = a;
            }
            if (n > 0) {
                id[p] = c;
                key[p] = k;
            }
            return r;
        }
    }

    // ------------------------------------------------------------------ Wart

    private final Gelaende gelaende;
    private final Supplier<Spiegelbild> spiegel;
    private final Supplier<List<Seegangsnetz>> netze;
    private final ThreadLocal<Gelaende.Abfrage> abfrage;
    /** An (Vorgabe {@link #AN}); aus gibt {@link #feld} null, und das Bild zeichnet wie vor S10b. */
    public volatile boolean an = AN;
    /** Im Faden des Bilds rechnen (Standbilder, Filme). */
    public volatile boolean synchron;
    private volatile Uferband.Feld aktiv;
    private Future<Uferband.Feld> laufend;
    private double[] richtung;
    private Spiegelbild genutzt;
    private long genutzteFassung = Long.MIN_VALUE;
    /** Zuletzt: Zahl der Rechnungen, Rechenzeit (ms). */
    public volatile int rechnungen;
    public volatile double dauer;
    /** Seit S10d: woher der Wind U₁₀ {Ost, Nord} (m/s) für den Windschatten kommt (die Bühne: der des Wassers); null: keiner. */
    public volatile java.util.function.Supplier<double[]> windQuelle;
    /** Seit S10d: die Häuser für den Windschatten (null: keine). */
    public volatile com.dan.core.szene.Bauten bauten;
    private double[] genutzterWind;

    public Uferfeld(Gelaende gelaende, Supplier<Spiegelbild> spiegel, Supplier<List<Seegangsnetz>> netze) {
        this.gelaende = gelaende;
        this.spiegel = spiegel;
        this.netze = netze;
        this.abfrage = ThreadLocal.withInitial(() -> gelaende != null ? gelaende.abfrage() : null);
    }

    /** Das Feld, das zuletzt galt (null: keins). */
    public Uferband.Feld aktiv() { return aktiv; }

    /** Seit S10d: hat der Wind seit dem Feld um mehr als {@link #DREHUNG_GRAD}° gedreht, ist er auf- oder abgeflaut (unter 0,5 m/s)? */
    static boolean windGedreht(double[] a, double[] b) {
        boolean wa = a != null && Math.hypot(a[0], a[1]) >= 0.5, wb = b != null && Math.hypot(b[0], b[1]) >= 0.5;
        if (wa != wb) return true;
        if (!wa) return false;
        double c = (a[0] * b[0] + a[1] * b[1]) / (Math.hypot(a[0], a[1]) * Math.hypot(b[0], b[1]));
        return c < Math.cos(Math.toRadians(DREHUNG_GRAD));
    }

    /** Die Quelle aus einem Spiegel und den Netzen des Seegangs zur Zeit t. */
    Quelle quelle(Spiegelbild sb, List<Seegangsnetz> see, double t) {
        java.util.function.Supplier<double[]> wq = windQuelle;
        double[] wi = wq != null ? wq.get() : null;
        com.dan.core.szene.Bauten ba = bauten;
        genutzterWind = wi;
        return new Quelle() {
            @Override public float eta(double o, double no) {
                float f = sb.etaBildUtm(o, no, null);
                return f <= -1e29f ? Float.NaN : f;
            }

            @Override public float hoehe(double o, double no) {
                Gelaende.Abfrage a = abfrage.get();
                return a != null ? a.hoehe(o, no, DX) : Float.NaN;
            }

            @Override public double[] see(double o, double no) {
                if (see.isEmpty()) return null;
                double[] v = Seegangsoptik.werte(see, t, o, no);
                return v == null ? null : new double[] {v[0], v[1], v[2], v[3]};
            }

            @Override public double[] wind() { return wi; }

            @Override public float[] haeuser(double x0, double y0, double dx, int n) { return hausRaster(ba, x0, y0, dx, n); }
        };
    }

    /** Seit S10d: die Häuser als Raster (je Zelle der höchste First über ihrer Hülle, NaN ohne); null ohne Häuser. */
    public static float[] hausRaster(com.dan.core.szene.Bauten b, double x0, double y0, double dx, int n) {
        if (b == null || b.gebaeude.isEmpty()) return null;
        float[] r = new float[n * n];
        Arrays.fill(r, Float.NaN);
        for (com.dan.core.szene.Bauten.Gebaeude g : b.gebaeude) {
            float[] hu = g.huelle;
            if (!(hu[2] > hu[0]) || !(g.first > -1e6f)) continue;
            double o0 = b.e0 + hu[0], o1 = b.e0 + hu[2], n0 = b.n0 - hu[3], n1 = b.n0 - hu[1];
            int i0 = (int) Math.ceil((o0 - x0) / dx - 0.5), i1 = (int) Math.floor((o1 - x0) / dx - 0.5);
            int j0 = (int) Math.ceil((n0 - y0) / dx - 0.5), j1 = (int) Math.floor((n1 - y0) / dx - 0.5);
            for (int j = Math.max(0, j0); j <= Math.min(n - 1, j1); j++)
                for (int i = Math.max(0, i0); i <= Math.min(n - 1, i1); i++) {
                    int c = i + n * j;
                    if (Float.isNaN(r[c]) || g.first > r[c]) r[c] = g.first;
                }
        }
        return r;
    }

    /**
     * Je Bild (render.water.Uferbild, im Faden des Bilds): das Feld für das Auge (ost, nord); stößt eine neue Rechnung an,
     * wenn es Zeit ist, und gibt das zuletzt fertige. null: aus oder noch keins.
     */
    public synchronized Uferband.Feld feld(double ost, double nord) {
        if (!an || gelaende == null) return null;
        Spiegelbild sb = spiegel.get();
        Uferband.Feld f = aktiv;
        if (sb != null) {
            List<Seegangsnetz> see = netze.get();
            long fa = fassung(see);
            boolean neu = f == null || Math.hypot(ost - f.ost, nord - f.nord) > NEU_WEG || Math.abs(sb.zeit - f.zeit) > SPRUNG_S || andereNetze(sb, genutzt)
                    || fa != genutzteFassung || windGedreht(windQuelle != null ? windQuelle.get() : null, genutzterWind);
            if (synchron) {
                if (neu) {
                    f = rechne(quelle(sb, see, sb.zeit), ost, nord, sb.zeit, N, DX, richtung, true);
                    genutzt = sb;
                    genutzteFassung = fa;
                    nimm(f);
                }
            } else {
                if (laufend != null && laufend.isDone()) {
                    try {
                        nimm(laufend.get());
                    } catch (Exception e) {
                        System.out.println("Uferfeld: " + e);
                    }
                    laufend = null;
                }
                f = aktiv;
                boolean alt = f != null && System.nanoTime() - f.gestartet > NEU_S * 1e9 && Math.abs(sb.zeit - f.zeit) > NEU_ZEIT;
                if (laufend == null && (neu || alt)) {
                    Quelle q = quelle(sb, see, sb.zeit);
                    genutzteFassung = fa;
                    double t = sb.zeit;
                    double[] r = richtung;
                    genutzt = sb;
                    laufend = FADEN.submit(() -> rechne(q, ost, nord, t, N, DX, r, false));
                }
            }
        }
        return aktiv;
    }

    private void nimm(Uferband.Feld f) {
        aktiv = f;
        richtung = new double[] {f.dOst, f.dNord};
        rechnungen++;
        dauer = f.ms;
    }

    /** Die Netze und ihre Stände in einer Zahl (neue Netze oder ein neuer Stand ändern sie). */
    private static long fassung(List<Seegangsnetz> see) {
        long f = see.size();
        for (Seegangsnetz s : see) f = 31 * f + System.identityHashCode(s) * 1_000_003L + s.fassung;
        return f;
    }

    /** Gehören die zwei Spiegel zu verschiedenen Gittern (neues Szenario)? */
    private static boolean andereNetze(Spiegelbild a, Spiegelbild b) {
        if (a == null || b == null) return b != a;
        if (a.netze.length != b.netze.length) return true;
        for (int i = 0; i < a.netze.length; i++) if (a.netze[i] != b.netze[i]) return true;
        return false;
    }

    /** Vergisst das Feld (neues Szenario). */
    public synchronized void vergiss() {
        aktiv = null;
        if (laufend != null) laufend.cancel(false);
        laufend = null;
        genutzt = null;
        genutzteFassung = Long.MIN_VALUE;
        richtung = null;
    }
}
