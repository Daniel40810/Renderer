package com.dan.lauf;

import com.dan.core.gitter.Gelaende;
import com.dan.core.gitter.Gitter;
import com.dan.core.szene.Naesse;
import com.dan.core.szene.Uferband;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/**
 * Das Feld der Nässe mit Gedächtnis um das Auge (seit S10c, Seegang Werkbuch 120, SF202 A): auf dem Gitter des
 * Uferfelds ({@link Uferfeld#N} Zellen zu {@link Uferfeld#DX} m) je Zelle die Werte, die {@code core/gpu/naesse.glsl} und
 * {@link Naesse} lesen.
 * <ul>
 * <li><b>Ruhewasser zurück:</b> zu jeder Zeit t − τ_k ({@link Naesse#LAG}) η aus den Ständen der Quelle des Szenarios
 * (Archiv oder live): die zwei Stände um die Zeit, je Gitter bilinear zwischen den nassen Zellmitten, das feinste Gitter
 * am Ort gilt; zwischen den Ständen linear, wo beide nass sind. Dann geflutet wie im Uferfeld ({@link Uferfeld#flut}):
 * η₀,k. Ohne Stand zu einer Zeit gilt sie nicht.</li>
 * <li><b>Überlaufhöhe:</b> Priority-Flood (Barnes u. a. 2014) vom Rand des Felds über das Gelände: die niedrigste Höhe,
 * über die das Wasser einer Senke abfließt.</li>
 * <li><b>Neigung:</b> wie im Uferfeld aus dem geglätteten Gelände.</li>
 * <li><b>Zeit:</b> im Hintergrund (ein Faden), wenn das Auge mehr als {@link #NEU_WEG} m von der Mitte ist, alle
 * {@link #NEU_S} s Uhrzeit, wenn die Szenenzeit seither um mehr als {@link #NEU_ZEIT} s weiter ist, nach einem Sprung
 * um mehr als {@link #SPRUNG_S} s und mit einer neuen Quelle; {@link #synchron} rechnet im Faden des Bilds. Die Stände
 * hält ein kleiner Speicher ({@link #STAENDE} Zeiten).</li>
 * </ul>
 * Aus mit {@code -Dlauf.naesse=aus} oder {@link #an} = false: dann legt das Bild nichts ab, und das Gelände zeichnet wie
 * vor S10c.
 */
public final class Naessefeld {
    public static final String VERSION = "0.1";
    /** Vorgabe für {@link #an}: {@code -Dlauf.naesse=aus}. */
    public static volatile boolean AN = !"aus".equalsIgnoreCase(System.getProperty("lauf.naesse", "an"));
    public static final int N = Uferfeld.N, RAND = 12, GLAETTEN = Uferfeld.GLAETTEN, STAENDE = 32;
    public static final double DX = Uferfeld.DX;
    public static final double NEU_WEG = 48, NEU_S = 2.0, NEU_ZEIT = 30, SPRUNG_S = 300;
    /** Seit S10d: so viele Blöcke des Höchststands hält der Speicher (seit A56 sieben Tage zu drei Stunden: 57). */
    public static final int BLOECKE = 64;

    /** Woher das Feld liest. */
    public interface Quelle {
        /** Höhe des Geländes (m NHN) am Ort; NaN außerhalb. */
        float hoehe(double ost, double nord);
        /** Gibt es zur Zeit zurück k einen Stand? */
        boolean hat(int k);
        /** η (m NHN) zur Zeit zurück k am Ort; NaN, wo trocken. */
        float eta(int k, double ost, double nord);

        /**
         * Seit S10d (Seegang Werkbuch 122, SF203 A): der höchste Spiegel (m NHN) am Ort in den Proben der letzten
         * {@link Naesse#TEEK_FENSTER} s; NaN, wo er in ihnen nie nass war (Vorgabe: keiner).
         */
        default float hoch(double ost, double nord) { return Float.NaN; }

        /** Seit A55 (Werkbuch 123): wie {@link #hoch}, aber nur über die letzte Tide ({@link Naesse#TIDE_FENSTER}). */
        default float hochTide(double ost, double nord) { return Float.NaN; }

        /** Seit A48 (Werkbuch 123): der Auflauf R₂ (m) am Ort aus dem Uferband; 0 ohne (Vorgabe). */
        default float auflauf(double ost, double nord) { return 0f; }
    }

    private static final ExecutorService FADEN = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Naessefeld");
        t.setDaemon(true);
        t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        return t;
    });

    /** Rechnet das Feld um (ost, nord) zur Szenenzeit zeit. */
    public static Naesse.Feld rechne(Quelle q, double ost, double nord, double zeit, int n, double dx, boolean parallel) {
        long t0 = System.nanoTime();
        double x0 = Math.floor(ost / dx) * dx - n / 2 * dx, y0 = Math.floor(nord / dx) * dx - n / 2 * dx;
        int nn = n * n, K = Naesse.K;
        float[] z = new float[nn];
        reihe(n, parallel).forEach(j -> {
            for (int i = 0; i < n; i++) z[i + n * j] = q.hoehe(x0 + (i + 0.5) * dx, y0 + (j + 0.5) * dx);
        });
        float[] ueber = ueberlauf(z, n);
        float[] zg = Uferfeld.glatt(z, n, GLAETTEN);
        boolean[] st = new boolean[K];
        float[][] e0 = new float[K][];
        IntStream ks = parallel ? IntStream.range(0, K).parallel() : IntStream.range(0, K);
        ks.forEach(k -> {
            st[k] = q.hat(k);
            if (!st[k]) return;
            float[] e = new float[nn];
            for (int j = 0; j < n; j++)
                for (int i = 0; i < n; i++) e[i + n * j] = q.eta(k, x0 + (i + 0.5) * dx, y0 + (j + 0.5) * dx);
            e0[k] = Uferfeld.flut(z, e, n)[1];
        });
        // seit S10d: der Höchststand der letzten Tiden, geflutet wie η₀ (Teek-Linie, Schlickfilm)
        float[] hr = new float[nn], hr2 = new float[nn], au = new float[nn];
        reihe(n, parallel).forEach(j -> {
            for (int i = 0; i < n; i++) {
                double o = x0 + (i + 0.5) * dx, no = y0 + (j + 0.5) * dx;
                hr[i + n * j] = q.hoch(o, no);
                hr2[i + n * j] = q.hochTide(o, no);                         // seit A55: die letzte Tide
                au[i + n * j] = q.auflauf(o, no);                           // seit A48: der Auflauf aus dem Uferband
            }
        });
        float[] hf = Uferfeld.flut(z, hr, n)[1], hf2 = Uferfeld.flut(z, hr2, n)[1];
        float[] w = new float[Naesse.WERTE * nn];
        int[] zahl = new int[2];
        reihe(n, parallel).forEach(j -> {
            int g = 0, na = 0;
            for (int i = 0; i < n; i++) {
                int c = i + n * j, o = Naesse.WERTE * c;
                boolean irgend = false;
                float ho = hf[c], ho2 = hf2[c];
                for (int k = 0; k < K; k++) {
                    float v = st[k] ? e0[k][c] : Float.NaN;
                    w[o + k] = Float.isNaN(v) ? Naesse.NIE : Naesse.halb(v);       // seit A48 in halber Genauigkeit (die Karte)
                    irgend |= !Float.isNaN(v);
                    if (!Float.isNaN(v) && (Float.isNaN(ho) || v > ho)) ho = v;
                    if (!Float.isNaN(v) && (Float.isNaN(ho2) || v > ho2)) ho2 = v;
                }
                w[o + Naesse.HOCH] = Float.isNaN(ho) ? Naesse.NIE : Naesse.halb(ho);
                w[o + Naesse.HOCH2] = Float.isNaN(ho2) ? Naesse.NIE : Naesse.halb(ho2);
                w[o + Naesse.AUFLAUF] = Naesse.halb(Math.max(0f, au[c]));
                irgend |= !Float.isNaN(ho);
                int il = Math.max(1, Math.min(n - 2, i)), jl = Math.max(1, Math.min(n - 2, j));
                double gx = (zg[il + 1 + n * jl] - zg[il - 1 + n * jl]) / (2 * dx), gy = (zg[il + n * (jl + 1)] - zg[il + n * (jl - 1)]) / (2 * dx);
                double tb = Math.max(Uferband.TANB_MIN, Math.min(Uferband.TANB_MAX, Math.hypot(gx, gy)));
                int rd = Math.min(Math.min(i, j), Math.min(n - 1 - i, n - 1 - j));
                double gilt = Math.max(0, Math.min(1, (rd - 2.0) / RAND));
                w[o + 13] = Float.isNaN(ueber[c]) ? Naesse.NIE : Naesse.halb(ueber[c]);
                w[o + 14] = Naesse.halb((float) tb);
                w[o + 15] = irgend && !Float.isNaN(z[c]) ? Naesse.halb((float) gilt) : 0;
                if (irgend) g++;
                if (st[0] && !Float.isNaN(e0[0][c]) && !Float.isNaN(z[c]) && e0[0][c] > z[c]) na++;
            }
            synchronized (zahl) { zahl[0] += g; zahl[1] += na; }
        });
        Naesse.Feld f = new Naesse.Feld(x0, y0, dx, n, w, ost, nord, zeit, st);
        f.gestartet = t0;
        f.ms = (System.nanoTime() - t0) / 1e6;
        f.gueltig = zahl[0];
        f.nass = zahl[1];
        return f;
    }

    /**
     * Überlaufhöhe je Zelle (m NHN): Priority-Flood (Barnes, Lehman und Mulla 2014) vom Rand des Felds und von Zellen ohne
     * Höhe aus; jede Zelle bekommt die niedrigste Höhe, über die ein Weg von ihr zum Rand führt (≥ ihre Höhe).
     */
    static float[] ueberlauf(float[] z, int n) {
        int nn = n * n;
        float[] s = new float[nn];
        java.util.Arrays.fill(s, Float.NaN);
        boolean[] fertig = new boolean[nn];
        Uferfeld.Haufen h = new Uferfeld.Haufen(nn);
        for (int c = 0; c < nn; c++) {
            int i = c % n, j = c / n;
            if (Float.isNaN(z[c])) { fertig[c] = true; continue; }
            boolean rand = i == 0 || j == 0 || i == n - 1 || j == n - 1;
            if (!rand)
                for (int d = 0; d < 4 && !rand; d++) {
                    int ii = i + (d == 0 ? 1 : d == 1 ? -1 : 0), jj = j + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    rand = Float.isNaN(z[ii + n * jj]);
                }
            if (rand) {
                s[c] = z[c];
                fertig[c] = true;
                h.rein(c, z[c]);
            }
        }
        while (h.n > 0) {
            float k = h.oben();
            int c = h.raus();
            int i = c % n, j = c / n;
            for (int d = 0; d < 4; d++) {
                int ii = i + (d == 0 ? 1 : d == 1 ? -1 : 0), jj = j + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (ii < 0 || jj < 0 || ii >= n || jj >= n) continue;
                int b = ii + n * jj;
                if (fertig[b]) continue;
                fertig[b] = true;
                s[b] = Math.max(z[b], k);
                h.rein(b, s[b]);
            }
        }
        return s;
    }

    /** Für die Prüfung: {@link #ueberlauf}. */
    public static float[] ueberlaufPruefen(float[] z, int n) { return ueberlauf(z, n); }

    private static IntStream reihe(int n, boolean parallel) { return parallel ? IntStream.range(0, n).parallel() : IntStream.range(0, n); }

    // ------------------------------------------------------------------ die Stände der Quelle

    /**
     * Die Zeiten zurück aus einer Quelle des Bilds ({@link Bild.Quelle}): je Zeit die zwei Stände darum, gelesen und in
     * einem kleinen Speicher gehalten (je Stand alle Gitter, die das Feld berühren).
     */
    public static final class Reihe implements Quelle {
        final Bild.Quelle quelle;
        final ThreadLocal<Gelaende.Abfrage> abfrage;
        final double jetzt;
        final double[] zeiten;
        final List<Gitter> gitter;
        final boolean[] beruehrt;
        final int[] ordnung;                 // Gitter, das feinste zuerst
        final double[] ta = new double[Naesse.K], tb = new double[Naesse.K], wt = new double[Naesse.K];
        final float[][][][] a = new float[Naesse.K][][][], b = new float[Naesse.K][][][];
        final Speicher speicher;
        /** Seit S10d: die Blöcke des Höchststands (Nummer, Zahl der Proben) und, gelesen, je Block je Gitter der höchste Spiegel. */
        final long[] bloecke;
        final int[] proben;
        /** Seit A55: Blöcke der letzten Tide. */
        final boolean[] tide;
        float[][][] hochB;
        /** Seit A48: das Uferband zur Zeit des Felds (Auflauf je Zelle); null ohne. */
        Uferband.Kopf ufer;
        double uferOst, uferNord;

        Reihe(Bild.Quelle q, Gelaende g, Speicher sp, double jetzt, double x0, double y0, double breite) {
            quelle = q;
            abfrage = ThreadLocal.withInitial(g::abfrage);
            this.jetzt = jetzt;
            speicher = sp;
            zeiten = q.zeiten();
            gitter = q.gitter();
            beruehrt = new boolean[gitter.size()];
            Integer[] o = new Integer[gitter.size()];
            for (int k = 0; k < o.length; k++) {
                Gitter gi = gitter.get(k);
                o[k] = k;
                beruehrt[k] = gi.lage == Gitter.Lage.UTM && gi.x0 < x0 + breite && gi.x0 + gi.nx * gi.dx > x0 && gi.y0 < y0 + breite && gi.y0 + gi.ny * gi.dy > y0;
            }
            java.util.Arrays.sort(o, (p, r) -> Double.compare(gitter.get(p).dx, gitter.get(r).dx));
            ordnung = new int[o.length];
            for (int k = 0; k < o.length; k++) ordnung[k] = o[k];
            // seit S10d: Proben zu festen Zeiten m · S, je B zu einem Block; der letzte Block bis zur jüngsten Probe ≤ jetzt,
            // der erste ganz (das Fenster ist also 25 bis 28 h lang, nur von jetzt abhängig)
            long mBis = (long) Math.floor(jetzt / Naesse.TEEK_SCHRITT), mVon = (long) Math.ceil((jetzt - Naesse.TEEK_FENSTER) / Naesse.TEEK_SCHRITT);
            long bVon = Math.floorDiv(mVon, Naesse.TEEK_BLOCK), bBis = Math.floorDiv(mBis, Naesse.TEEK_BLOCK);
            int nb = (int) Math.max(0, bBis - bVon + 1);
            bloecke = new long[nb];
            proben = new int[nb];
            tide = new boolean[nb];
            for (int i = 0; i < nb; i++) {
                bloecke[i] = bVon + i;
                proben[i] = bloecke[i] == bBis ? (int) (mBis - bBis * Naesse.TEEK_BLOCK + 1) : Naesse.TEEK_BLOCK;
                tide[i] = (bloecke[i] + 1) * Naesse.TEEK_BLOCK * Naesse.TEEK_SCHRITT > jetzt - Naesse.TIDE_FENSTER;
            }
            for (int k = 0; k < Naesse.K; k++) {
                double t = jetzt - Naesse.LAG[k];
                int i = java.util.Arrays.binarySearch(zeiten, t);
                int ia, ib;
                if (i >= 0) { ia = i; ib = i; }
                else {
                    ib = -i - 1;
                    ia = ib - 1;
                }
                if (zeiten.length == 0 || ia < 0 && t < zeiten[0] - 1 || ib >= zeiten.length && t > zeiten[zeiten.length - 1] + 1) { ta[k] = Double.NaN; continue; }
                ia = Math.max(0, Math.min(zeiten.length - 1, ia));
                ib = Math.max(0, Math.min(zeiten.length - 1, ib));
                ta[k] = zeiten[ia];
                tb[k] = zeiten[ib];
                wt[k] = tb[k] > ta[k] ? (t - ta[k]) / (tb[k] - ta[k]) : 0;
            }
        }

        /** Seit A48: das Uferband (sein Feld, zur Zeit der Rechnung) für den Auflauf je Zelle. */
        void uferSetzen(Supplier<Uferband.Feld> u, double ost, double nord) {
            Uferband.Feld f = u != null ? u.get() : null;
            if (f == null) return;
            ufer = f.kopf(ost, nord, 0, 0, 0);
            uferOst = ost;
            uferNord = nord;
        }

        /** Liest die Stände (im Faden des Felds); danach gilt {@link #hat}. Seit S10d auch die Blöcke des Höchststands. */
        void lesen() {
            for (int k = 0; k < Naesse.K; k++) {
                if (Double.isNaN(ta[k])) continue;
                a[k] = speicher.stand(quelle, ta[k], beruehrt);
                b[k] = tb[k] == ta[k] ? a[k] : speicher.stand(quelle, tb[k], beruehrt);
                if (a[k] == null || b[k] == null) ta[k] = Double.NaN;
            }
            hochB = new float[bloecke.length][][];
            for (int i = 0; i < bloecke.length; i++) hochB[i] = speicher.block(quelle, bloecke[i], proben[i], zeiten, beruehrt);
        }

        @Override public float hoch(double ost, double nord) { return hoch(ost, nord, false); }

        @Override public float hochTide(double ost, double nord) { return hoch(ost, nord, true); }

        float hoch(double ost, double nord, boolean nurTide) {
            if (hochB == null) return Float.NaN;
            for (int gi : ordnung) {
                if (!beruehrt[gi]) continue;
                Gitter g = gitter.get(gi);
                double x = (ost - g.x0) / g.dx - 0.5, y = (nord - g.y0) / g.dy - 0.5;
                if (x < -0.5 || y < -0.5 || x > g.nx - 0.5 || y > g.ny - 0.5) continue;
                float m = Float.NaN;
                for (int b = 0; b < hochB.length; b++) {
                    float[][] bl = hochB[b];
                    if (nurTide && !tide[b] || bl == null || bl[gi] == null || bl[gi].length == 0) continue;
                    float v = bilinearOhneNaN(g, bl[gi], x, y);
                    if (!Float.isNaN(v) && (Float.isNaN(m) || v > m)) m = v;
                }
                return m;
            }
            return Float.NaN;
        }

        @Override public float auflauf(double ost, double nord) {
            Uferband.Kopf k = ufer;
            if (k == null) return 0f;
            double[] o = Uferband.feld(k, ost - uferOst, nord - uferNord);
            if (o == null || o[3] < 0.005) return 0f;
            return (float) Uferband.r2(o[3], Uferband.G * o[6] * o[6] / Uferband.PI2, o[2]);
        }

        /** Wie {@link #bilinear}, aber NaN heißt trocken (der höchste Spiegel einer Zelle, die nie nass war). */
        static float bilinearOhneNaN(Gitter g, float[] f, double x, double y) {
            int i0 = (int) Math.floor(x), j0 = (int) Math.floor(y);
            double fx = x - i0, fy = y - j0, s = 0, sw = 0;
            for (int d = 0; d < 4; d++) {
                int i = i0 + (d & 1), j = j0 + (d >> 1);
                if (i < 0 || j < 0 || i >= g.nx || j >= g.ny) continue;
                float v = f[i + g.nx * j];
                if (Float.isNaN(v)) continue;
                double wv = ((d & 1) == 0 ? 1 - fx : fx) * ((d >> 1) == 0 ? 1 - fy : fy);
                s += wv * v;
                sw += wv;
            }
            return sw > 1e-9 ? (float) (s / sw) : Float.NaN;
        }

        @Override public float hoehe(double ost, double nord) {
            Gelaende.Abfrage a = abfrage.get();
            return a != null ? a.hoehe(ost, nord, DX) : Float.NaN;
        }

        @Override public boolean hat(int k) { return !Double.isNaN(ta[k]); }

        @Override public float eta(int k, double ost, double nord) {
            if (Double.isNaN(ta[k])) return Float.NaN;
            for (int gi : ordnung) {
                if (!beruehrt[gi]) continue;
                Gitter g = gitter.get(gi);
                double x = (ost - g.x0) / g.dx - 0.5, y = (nord - g.y0) / g.dy - 0.5;
                if (x < -0.5 || y < -0.5 || x > g.nx - 0.5 || y > g.ny - 0.5) continue;
                float ea = bilinear(g, a[k][gi], x, y), eb = bilinear(g, b[k][gi], x, y);
                double w = wt[k];
                if (!Float.isNaN(ea) && !Float.isNaN(eb)) return (float) (ea + w * (eb - ea));
                return w < 0.5 ? ea : eb;
            }
            return Float.NaN;
        }

        /** η bilinear zwischen den nassen Zellmitten (NaN: keine nass). f = {eta, nass (1/0)}. */
        static float bilinear(Gitter g, float[][] f, double x, double y) {
            if (f == null) return Float.NaN;
            int i0 = (int) Math.floor(x), j0 = (int) Math.floor(y);
            double fx = x - i0, fy = y - j0, s = 0, sw = 0;
            for (int d = 0; d < 4; d++) {
                int i = i0 + (d & 1), j = j0 + (d >> 1);
                if (i < 0 || j < 0 || i >= g.nx || j >= g.ny) continue;
                int c = i + g.nx * j;
                if (f[1][c] < 0.5f) continue;
                double wv = ((d & 1) == 0 ? 1 - fx : fx) * ((d >> 1) == 0 ? 1 - fy : fy);
                s += wv * f[0][c];
                sw += wv;
            }
            return sw > 1e-9 ? (float) (s / sw) : Float.NaN;
        }
    }

    /** Gelesene Stände (je Zeit je Gitter {η, nass}), die jüngst gebrauchten {@link #STAENDE}. */
    static final class Speicher {
        final Bild.Quelle quelle;
        final Map<Double, float[][][]> m = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Double, float[][][]> e) { return size() > STAENDE; }
        };
        /** Seit S10d: die Blöcke des Höchststands (Schlüssel Block · 16 + Proben), die jüngst gebrauchten {@link #BLOECKE}. */
        final Map<Long, float[][]> bl = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, float[][]> e) { return size() > BLOECKE; }
        };
        int gelesen, probenGelesen;

        Speicher(Bild.Quelle q) { quelle = q; }

        synchronized float[][][] stand(Bild.Quelle q, double ts, boolean[] beruehrt) {
            float[][][] s = m.get(ts);
            if (s != null) {
                boolean ok = true;
                for (int k = 0; k < beruehrt.length; k++) ok &= !beruehrt[k] || s[k] != null;
                if (ok) return s;
            }
            List<Gitter> gl = q.gitter();
            float[][][] neu = s != null ? s : new float[gl.size()][][];
            for (int k = 0; k < gl.size(); k++) {
                if (!beruehrt[k] || neu[k] != null) continue;
                int z = gl.get(k).zellen();
                float[] e = new float[z], h = new float[z], age = new float[z];
                if (!q.stand(ts, k, e, h, age)) return null;
                float[] nass = new float[z];
                for (int c = 0; c < z; c++) nass[c] = age[c] > 0 || age[c] == 0 && h[c] > 0 ? 1 : 0;
                neu[k] = new float[][] {e, nass};
                gelesen++;
            }
            m.put(ts, neu);
            return neu;
        }

        /**
         * Seit S10d: der höchste Spiegel je Zelle (NaN: nie nass) über die Proben m · S, m = Block · B … Block · B + proben − 1
         * (je der Stand der Quelle, der der Probe am nächsten liegt, höchstens S/2 davon), je Gitter, das das Feld berührt.
         * Die Proben gehen nicht in den Speicher der Stände.
         */
        synchronized float[][] block(Bild.Quelle q, long block, int proben, double[] zeiten, boolean[] beruehrt) {
            long key = block * 64 + proben;
            float[][] s = bl.get(key);
            List<Gitter> gl = q.gitter();
            if (s != null) {
                boolean ok = true;
                for (int k = 0; k < beruehrt.length; k++) ok &= !beruehrt[k] || s[k] != null;
                if (ok) return s;
            }
            float[][] neu = s != null ? s : new float[gl.size()][];
            for (int k = 0; k < gl.size(); k++) {
                if (!beruehrt[k] || neu[k] != null) continue;
                int z = gl.get(k).zellen();
                float[] mx = null;
                float[] e = new float[z], h = new float[z], age = new float[z];
                for (int p = 0; p < proben; p++) {
                    double ts = (block * Naesse.TEEK_BLOCK + p) * Naesse.TEEK_SCHRITT;
                    double tn = naechste(zeiten, ts);
                    if (Double.isNaN(tn) || Math.abs(tn - ts) > 0.5 * Naesse.TEEK_SCHRITT) continue;
                    if (!q.stand(tn, k, e, h, age)) continue;
                    probenGelesen++;
                    if (mx == null) { mx = new float[z]; java.util.Arrays.fill(mx, Float.NaN); }
                    for (int c = 0; c < z; c++) {
                        boolean nass = age[c] > 0 || age[c] == 0 && h[c] > 0;
                        if (nass && !Float.isNaN(e[c]) && (Float.isNaN(mx[c]) || e[c] > mx[c])) mx[c] = e[c];
                    }
                }
                neu[k] = mx != null ? mx : new float[0];                        // seit A56: ein Block ohne Probe hält nichts
            }
            bl.put(key, neu);
            return neu;
        }

        /** Die Zeit in zeiten, die t am nächsten liegt (NaN: keine). */
        static double naechste(double[] zeiten, double t) {
            if (zeiten.length == 0) return Double.NaN;
            int i = java.util.Arrays.binarySearch(zeiten, t);
            if (i >= 0) return zeiten[i];
            int b = -i - 1, a = b - 1;
            if (a < 0) return zeiten[0];
            if (b >= zeiten.length) return zeiten[zeiten.length - 1];
            return t - zeiten[a] <= zeiten[b] - t ? zeiten[a] : zeiten[b];
        }
    }

    // ------------------------------------------------------------------ Wart

    private final Gelaende gelaende;
    private final Supplier<Bild.Quelle> quelle;
    private final DoubleSupplier zeit;
    /** An (Vorgabe {@link #AN}); aus gibt {@link #feld} null, und das Bild zeichnet wie vor S10c. */
    public volatile boolean an = AN;
    /** Im Faden des Bilds rechnen (Standbilder, Filme). */
    public volatile boolean synchron;
    private volatile Naesse.Feld aktiv;
    private Future<Naesse.Feld> laufend;
    private Speicher speicher;
    /** Seit A48: das Feld des Uferbands, mit dem zuletzt gerechnet wurde. */
    private Uferband.Feld genutzterUfer;
    /** Zuletzt: Zahl der Rechnungen, Rechenzeit (ms), gelesene Stände. */
    public volatile int rechnungen;
    public volatile double dauer;

    /** Seit A48: das Feld des Uferbands (für den Auflauf je Zelle); null: ohne Auflauf. */
    public volatile Supplier<Uferband.Feld> ufer;

    /** Für die Bühne: Gelände, die Quelle des Szenarios und die Szenenzeit (in der Zeit der Quelle). */
    public Naessefeld(Gelaende gelaende, Supplier<Bild.Quelle> quelle, DoubleSupplier zeit) {
        this.gelaende = gelaende;
        this.quelle = quelle;
        this.zeit = zeit;
    }

    /** Das Feld, das zuletzt galt (null: keins). */
    public Naesse.Feld aktiv() { return aktiv; }

    /** Gelesene Stände bisher. */
    public int gelesen() { Speicher s = speicher; return s == null ? 0 : s.gelesen; }

    /** Seit S10d: gelesene Proben des Höchststands bisher. */
    public int probenGelesen() { Speicher s = speicher; return s == null ? 0 : s.probenGelesen; }

    /**
     * Je Bild (render.terrain.Naessebild, im Faden des Bilds): das Feld für das Auge (ost, nord); stößt eine neue Rechnung
     * an, wenn es Zeit ist, und gibt das zuletzt fertige. null: aus oder noch keins.
     */
    public synchronized Naesse.Feld feld(double ost, double nord) {
        if (!an || gelaende == null) return null;
        Bild.Quelle q = quelle.get();
        if (q == null) return null;
        double t = zeit.getAsDouble();
        if (speicher == null || speicher.quelle != q) {
            if (laufend != null) laufend.cancel(false);
            laufend = null;
            aktiv = null;
            speicher = new Speicher(q);
        }
        Naesse.Feld f = aktiv;
        boolean neu = f == null || Math.hypot(ost - f.ost, nord - f.nord) > NEU_WEG || Math.abs(t - f.zeit) > SPRUNG_S || t < f.zeit;
        // seit A48: kommt das Uferband erst nach dem Feld (erstes Bild) oder liegt es woanders, neu (der Auflauf je Zelle)
        Supplier<Uferband.Feld> uq0 = ufer;
        Uferband.Feld uj = uq0 != null ? uq0.get() : null;
        if (uj != null && (genutzterUfer == null || uj.x0 != genutzterUfer.x0 || uj.y0 != genutzterUfer.y0)) neu = true;
        Speicher sp = speicher;
        if (synchron) {
            if (neu || Math.abs(t - f.zeit) > NEU_ZEIT) {                    // Teilbilder eines Standbilds rechnen es nicht neu
                genutzterUfer = uj;
                Reihe r = new Reihe(q, gelaende, sp, t, Math.floor(ost / DX) * DX - N / 2 * DX, Math.floor(nord / DX) * DX - N / 2 * DX, N * DX);
                r.uferSetzen(() -> uj, ost, nord);
                r.lesen();
                nimm(rechne(r, ost, nord, t, N, DX, true));
            }
        } else {
            if (laufend != null && laufend.isDone()) {
                try {
                    nimm(laufend.get());
                } catch (Exception e) {
                    System.out.println("Naessefeld: " + e);
                }
                laufend = null;
            }
            f = aktiv;
            boolean alt = f != null && System.nanoTime() - f.gestartet > NEU_S * 1e9 && Math.abs(t - f.zeit) > NEU_ZEIT;
            if (laufend == null && (neu || alt)) {
                genutzterUfer = uj;
                laufend = FADEN.submit(() -> {
                    Reihe r = new Reihe(q, gelaende, sp, t, Math.floor(ost / DX) * DX - N / 2 * DX, Math.floor(nord / DX) * DX - N / 2 * DX, N * DX);
                    r.uferSetzen(() -> uj, ost, nord);
                    r.lesen();
                    return rechne(r, ost, nord, t, N, DX, false);
                });
            }
        }
        return aktiv;
    }

    private void nimm(Naesse.Feld f) {
        aktiv = f;
        rechnungen++;
        dauer = f.ms;
    }

    /** Vergisst das Feld (neues Szenario). */
    public synchronized void vergiss() {
        aktiv = null;
        genutzterUfer = null;
        if (laufend != null) laufend.cancel(false);
        laufend = null;
        speicher = null;
    }
}
