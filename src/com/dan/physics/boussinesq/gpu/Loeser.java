package com.dan.physics.boussinesq.gpu;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Mittel;
import com.dan.core.gpu.Puffer;
import com.dan.physics.boussinesq.Referenz;
import com.dan.physics.boussinesq.Wellenfeld;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.system.MemoryUtil.memAlloc;
import static org.lwjgl.system.MemoryUtil.memFree;

/**
 * Der Boussinesq-Löser auf der Karte (Wellenstudio WS2): dieselbe Rechnung wie {@link Referenz}, in den Kernels
 * {@code bq_*.comp}. Ein Schritt sind acht Durchgänge (Dispersion an/aus, Flächen x und y, rechte Seiten, Zeit mit
 * Erzeugungszone und Schwamm, tridiagonal in x und y, nach dem Schritt). {@link #schritte} nimmt mehrere Schritte in
 * einen {@link Ablauf} auf; die Einzelwellen der Erzeugungszone je Schritt liegen dafür im geteilten Puffer {@code WK}.
 * <p>
 * Felder im Puffer {@link #zustand} (je {@code n} floats): Konstanten {@code F_*} wie in {@code bq_gemein.glsl}.
 */
public final class Loeser implements AutoCloseable {
    public static final String VERSION = "0.1";
    public static final int F_Z = 0, F_D = 1, F_DX = 2, F_DY = 3, F_W = 4, F_P = 5, F_Q = 6, F_U = 7, F_V = 8, F_ET = 9, F_BRA = 10,
            F_ST = 11, F_DISP = 12, F_MW = 28, F_MU = 29, F_MV = 30, NF = 31;
    /** Höchstens so viele Schritte je Aufnahme (Fächer der Einzelwellen). */
    public static final int SCHRITTE_MAX = 16;
    public static final int KOMP_MAX = 256;
    private static final String PFAD = "/com/dan/physics/boussinesq/gpu/";

    public final int nx, ny, n;
    public final double dx, dy;
    public final boolean periodischY;
    private final Geraet g;
    public final Puffer zustand, flaechenX, flaechenY;
    /** Einzelwellen je Aufnahme im Ring (mit Fenster laufen zwei Bilder zugleich; jedes liest seine). */
    private final Puffer[] wellen = new Puffer[RING];
    private final Kernel kDisp, kFlaeche, kRechts, kZeit, kTri, kTriX, kNach, kFilter;
    private final long[] sDisp = new long[RING], sFlaeche = new long[RING], sRechts = new long[RING], sZeit = new long[RING], sTri = new long[RING],
            sTriX = new long[RING], sNach = new long[RING], sFilter = new long[RING];
    private int ring;
    public static final int RING = 3;
    private final ByteBuffer wb;
    private final float[] z;

    /** Ruhewasserspiegel (m NHN), Manning n, Erzeugungszone (m), Anlauf (s), Schwamm (m). */
    public double s, manning = 0.02, zone = 0, anlauf = 20, schwammY = 30, schwammOst = 0;
    public volatile boolean dispersion = true;
    /** Suche B22 (seit WS3k): Art der Relaxation in der Erzeugungszone. 0 w, U, V (Vorgabe, wie Referenz); 1 nur w; 2 Stärke je
     *  Zeit wie bei dt 0,012 s (unabhängig vom Schritt); 3 w, U, V, aber U, V nur halb so stark. */
    public volatile int relaxArt = 0;
    /** Nur den schwingenden Teil relaxieren (seit WS3m, wie Referenz; gleitendes Mittel 30 s). */
    public volatile boolean mittelfrei = true;
    /** Suche B22 (seit WS3n): Kreuzglieder der Dispersion. 0 wie bisher; 1 Tiefe darin höchstens 5 dx; 2 aus. */
    public volatile int kreuz = 0;
    /** Größte Tiefe in den Dispersionsgliedern (m; 0 ohne Grenze; seit WS3o, Suche B22, wie Referenz). */
    public volatile double dispTiefe = 0;
    /** Shapiro-Filter 4. Ordnung auf w, U, V alle so viele Schritte (0 aus; seit WS3p, Suche B22, wie Referenz). */
    public volatile int filterAlle = 0;
    /**
     * Seit WSF58 (Werkbuch Wellenstudio 20, nur zur Messung): Brechen nach Kennedy wie bisher (0), ohne das Kriterium des Kamms
     * η &gt; 0,5 d (1) oder gar nicht (2). Flags 16 und 32 in bq_nach.comp.
     */
    public volatile int brechenArt = 0;
    /** Seit WSF58c (nur zur Messung): Begrenzer der Steigungen MC (θ = 2) statt θ = 1,3 (flags 64 in bq_gemein.glsl). */
    public volatile boolean begrenzerMC = false;
    /**
     * Seit WSF60 (Werkbuch Wellenstudio 21, WSF63 A): die alte Rekonstruktion überall (θ = 1,3) statt der Mischung (4. Ordnung ohne
     * Begrenzer, wo die Dispersion gilt; flags 128 in bq_gemein.glsl) – zum Vergleich und als Rückweg. Vorgabe aus
     * {@code -Dboussinesq.rek=alt}, wie {@link Referenz#rekAlt}.
     */
    public volatile boolean rekAlt = "alt".equals(System.getProperty("boussinesq.rek"));
    public volatile Wellenfeld feld;
    /** Modellzeit (s) und Zahl der Schritte. */
    public double zeit;
    public long schritte;

    public Loeser(Geraet g, Konto konto, int nx, int ny, double dx, double dy, boolean periodischY, float[] z, double s) {
        this.g = g;
        this.nx = nx;
        this.ny = ny;
        this.n = nx * ny;
        this.dx = dx;
        this.dy = dy;
        this.periodischY = periodischY;
        this.z = z.clone();
        this.s = s;
        zustand = Puffer.speicher(g, konto, "Boussinesq, Zustand", 4L * NF * n);
        flaechenX = Puffer.speicher(g, konto, "Boussinesq, Flächen x", 4L * 4 * (nx + 1) * ny);
        flaechenY = Puffer.speicher(g, konto, "Boussinesq, Flächen y", 4L * 4 * nx * (ny + 1));
        for (int r = 0; r < RING; r++) wellen[r] = Puffer.geteilt(g, konto, "Boussinesq, Einzelwellen " + r, 32L * KOMP_MAX * SCHRITTE_MAX);
        wb = ByteBuffer.allocateDirect(32 * KOMP_MAX * 2 * SCHRITTE_MAX).order(ByteOrder.nativeOrder());
        Kernel.Bindung P = Kernel.Bindung.PUFFER;
        kDisp = Kernel.lade(g, PFAD + "bq_disp.comp", 128, null, P, P, P, P);
        kFlaeche = Kernel.lade(g, PFAD + "bq_flaeche.comp", 128, null, P, P, P, P);
        kRechts = Kernel.lade(g, PFAD + "bq_rechts.comp", 128, null, P, P, P, P);
        kZeit = Kernel.lade(g, PFAD + "bq_zeit.comp", 128, null, P, P, P, P);
        kTri = Kernel.lade(g, PFAD + "bq_tri.comp", 128, null, P, P, P, P);
        kTriX = Kernel.lade(g, PFAD + "bq_trix.comp", 128, null, P, P, P, P);
        if (nx > 1024) throw new IllegalArgumentException("Loeser: höchstens 1024 Zellen je Zeile (bq_trix.comp)");
        kNach = Kernel.lade(g, PFAD + "bq_nach.comp", 128, null, P, P, P, P);
        kFilter = Kernel.lade(g, PFAD + "bq_filter.comp", 128, null, P, P, P, P);
        for (int r = 0; r < RING; r++) {
            sDisp[r] = kDisp.satz(zustand, flaechenX, flaechenY, wellen[r]);
            sFlaeche[r] = kFlaeche.satz(zustand, flaechenX, flaechenY, wellen[r]);
            sRechts[r] = kRechts.satz(zustand, flaechenX, flaechenY, wellen[r]);
            sZeit[r] = kZeit.satz(zustand, flaechenX, flaechenY, wellen[r]);
            sTri[r] = kTri.satz(zustand, flaechenX, flaechenY, wellen[r]);
            sTriX[r] = kTriX.satz(zustand, flaechenX, flaechenY, wellen[r]);
            sNach[r] = kNach.satz(zustand, flaechenX, flaechenY, wellen[r]);
            sFilter[r] = kFilter.satz(zustand, flaechenX, flaechenY, wellen[r]);
        }
        anfang();
    }

    /** Alles in Ruhe: w = max(s, z), Flüsse 0, Verlauf leer, kein Brechen. */
    public void anfang() {
        float[] a = new float[NF * n];
        double[] d = new double[n];
        for (int c = 0; c < n; c++) {
            a[F_Z * n + c] = z[c];
            d[c] = Math.max(0, s - z[c]);
            a[F_D * n + c] = (float) d[c];
            a[F_W * n + c] = (float) Math.max(s, z[c]);
            a[F_BRA * n + c] = 1e9f;
        }
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                a[F_DX * n + c] = (float) Math.max(-Referenz.GEF_MAX, Math.min(Referenz.GEF_MAX, (d[id(i + 1, j)] - d[id(i - 1, j)]) / (2 * dx)));
                a[F_DY * n + c] = (float) Math.max(-Referenz.GEF_MAX, Math.min(Referenz.GEF_MAX, (d[id(i, j + 1)] - d[id(i, j - 1)]) / (2 * dy)));
            }
        zustand.schreibe(a);
        flaechenX.nullen();
        flaechenY.nullen();
        zeit = 0;
        schritte = 0;
    }

    /**
     * Seit WH1 (Werkbuch Wellenstudio 12): wie {@link #anfang}, aber voll ist nur, was unter dem Spiegel liegt und mit dem
     * seeseitigen Rand (i = 0) verbunden ist (4 Nachbarn), wie beim Auflauf (Seegang Werkbuch 74, F4). Senken hinter einem
     * Deich oder einer Warft bleiben trocken. Für echtes Gelände; der gedachte Strand braucht das nicht.
     */
    public void anfangVerbunden() {
        anfang();
        boolean[] v = new boolean[n];
        int[] q = new int[n];
        int kopf = 0, ende = 0;
        for (int j = 0; j < ny; j++) {
            int c = j * nx;
            if (z[c] < s) { v[c] = true; q[ende++] = c; }
        }
        while (kopf < ende) {
            int c = q[kopf++], i = c % nx, j = c / nx;
            int[] nb = {i > 0 ? c - 1 : -1, i < nx - 1 ? c + 1 : -1, j > 0 ? c - nx : periodischY ? c + (ny - 1) * nx : -1, j < ny - 1 ? c + nx : periodischY ? c - (ny - 1) * nx : -1};
            for (int m : nb) if (m >= 0 && !v[m] && z[m] < s) { v[m] = true; q[ende++] = m; }
        }
        float[] a = zustand.floats(NF * n);
        for (int c = 0; c < n; c++) if (!v[c]) a[F_W * n + c] = z[c];
        zustand.schreibe(a);
    }

    /**
     * Seit WH4 (Werkbuch Wellenstudio 13): der Seegang von Anfang an im ganzen Gitter statt nur in der Erzeugungszone – nach
     * linearer Theorie die Einzelwellen von {@link #feld} zur Zeit des Lösers: in nassen Zellen w = s + η, Fluss P, Q = c η k/|k|
     * und U, V wie das Ziel der Zone (mit dem Dispersionsfaktor der Tiefe am Ort, bq_zeit.comp). Die Höhe ist je Zelle so
     * begrenzt, dass Hs höchstens die Hälfte der Tiefe ist, und läuft unter 0,4 m Tiefe aus [G]; Wellenzahlen der Tiefe am
     * Rand (kein Shoaling, keine Brechung; das holt der Löser nach). Ohne das brauchten die Wellen eine bis zwei Minuten, bis
     * sie das Fenster einer Anwendung füllten (WH4 an der Westspitze nach 47 s: Hs 1,2 m am Rand, ab 330 m 0). Nach
     * {@link #anfang} oder {@link #anfangVerbunden}, vor dem ersten Schritt; die Karte muss ruhen.
     */
    public void anfangWellen() {
        Wellenfeld f = feld;
        if (f == null || f.n == 0) return;
        int nc = Math.min(f.n, KOMP_MAX);
        float[] a = zustand.floats(NF * n);
        double hs = Math.max(0.05, f.hs), b13 = 1.0 / 15 + 1.0 / 3;
        double[] cx = new double[nc], cy = new double[nc];
        for (int q = 0; q < nc; q++) {
            double kk = Math.max(1e-6, Math.hypot(f.kx[q], f.ky[q])), c = f.omega[q] / kk;
            cx[q] = c * f.kx[q] / kk;
            cy[q] = c * f.ky[q] / kk;
        }
        for (int j = 0; j < ny; j++) {
            double y = (j + 0.5) * dy;
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                double zc = a[F_Z * n + c], d = a[F_W * n + c] - zc;
                if (d <= 1e-3) continue;
                double fa = Math.min(1, 0.5 * d / hs), t = Math.max(0, Math.min(1, (d - 0.05) / 0.35));
                fa *= t * t * (3 - 2 * t);
                if (fa <= 0) continue;
                double x = (i + 0.5) * dx, dl = Math.max(0.5, s - zc);
                if (dispTiefe > 0) dl = Math.min(dl, dispTiefe);
                double c1 = b13 * dl * dl, e = 0, pu = 0, pv = 0, p0 = 0, q0 = 0;
                for (int q = 0; q < nc; q++) {
                    double cs = f.a[q] * Math.cos(f.kx[q] * x + f.ky[q] * y + f.phi[q] - f.omega[q] * zeit);
                    e += cs;
                    p0 += cx[q] * cs;
                    q0 += cy[q] * cs;
                    pu += cx[q] * (1 + c1 * f.kx[q] * f.kx[q]) * cs;
                    pv += cy[q] * (1 + c1 * f.ky[q] * f.ky[q]) * cs;
                }
                double w = Math.max(zc + 0.01, a[F_W * n + c] + fa * e);
                a[F_W * n + c] = (float) w;
                a[F_P * n + c] = (float) (fa * p0);
                a[F_Q * n + c] = (float) (fa * q0);
                a[F_U * n + c] = (float) (fa * pu);
                a[F_V * n + c] = (float) (fa * pv);
            }
        }
        zustand.schreibe(a);
    }

    /** Neuer Ruhewasserspiegel ohne Neustart: d und Gefälle neu, das Wasser bleibt, wo es ist (bis zum nächsten Anfang). */
    public void wasserstand(double s) {
        this.s = s;
        float[] a = zustand.floats(NF * n);
        double[] d = new double[n];
        for (int c = 0; c < n; c++) {
            d[c] = Math.max(0, s - z[c]);
            a[F_D * n + c] = (float) d[c];
        }
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                a[F_DX * n + c] = (float) Math.max(-Referenz.GEF_MAX, Math.min(Referenz.GEF_MAX, (d[id(i + 1, j)] - d[id(i - 1, j)]) / (2 * dx)));
                a[F_DY * n + c] = (float) Math.max(-Referenz.GEF_MAX, Math.min(Referenz.GEF_MAX, (d[id(i, j + 1)] - d[id(i, j - 1)]) / (2 * dy)));
            }
        zustand.schreibe(a);
    }

    /**
     * Seit WH1 (Werkbuch Wellenstudio 12): neuer Ruhewasserspiegel, und das Wasser geht mit – für die Tide in einer Anwendung.
     * Nasse Zellen heben oder senken den Spiegel um die Änderung (fällt er unter den Grund, bleibt die Zelle trocken liegen,
     * ohne Fluss); trockene Zellen unter dem neuen Spiegel füllen sich ruhend, wo eine nasse daneben liegt (sonst blieben
     * Senken im Land voll). Wellen und Flüsse bleiben. Liest und schreibt den Zustand: die Karte muss ruhen.
     */
    public void wasserstandHeben(double sNeu) {
        double ds = sNeu - s;
        this.s = sNeu;
        float[] a = zustand.floats(NF * n);
        boolean[] nass = new boolean[n];
        for (int c = 0; c < n; c++) nass[c] = a[F_W * n + c] - a[F_Z * n + c] > 1e-3;
        double[] d = new double[n];
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                float zc = a[F_Z * n + c];
                if (nass[c]) {
                    double w = a[F_W * n + c] + ds;
                    if (w <= zc + 1e-3) {
                        a[F_W * n + c] = zc;
                        a[F_P * n + c] = 0;
                        a[F_Q * n + c] = 0;
                    } else a[F_W * n + c] = (float) w;
                } else if (sNeu > zc + 1e-3 && (nass[id(i - 1, j)] || nass[id(i + 1, j)] || nass[id(i, j - 1)] || nass[id(i, j + 1)])) {
                    a[F_W * n + c] = (float) sNeu;
                    a[F_P * n + c] = 0;
                    a[F_Q * n + c] = 0;
                    a[F_MW * n + c] = 0;                                    // Mittel der Abweichung vom Ziel (relativ zu s)
                }
                d[c] = Math.max(0, sNeu - zc);
                a[F_D * n + c] = (float) d[c];
            }
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                a[F_DX * n + c] = (float) Math.max(-Referenz.GEF_MAX, Math.min(Referenz.GEF_MAX, (d[id(i + 1, j)] - d[id(i - 1, j)]) / (2 * dx)));
                a[F_DY * n + c] = (float) Math.max(-Referenz.GEF_MAX, Math.min(Referenz.GEF_MAX, (d[id(i, j + 1)] - d[id(i, j - 1)]) / (2 * dy)));
            }
        zustand.schreibe(a);
    }

    private int id(int i, int j) {
        i = Math.max(0, Math.min(nx - 1, i));
        j = periodischY ? ((j % ny) + ny) % ny : Math.max(0, Math.min(ny - 1, j));
        return j * nx + i;
    }

    /** Größter Schritt für Courant c aus der größten Tiefe dmax (m) und einer angenommenen Strömung (m/s). */
    public double dtFuer(double courant, double dmax, double strom) { return courant * Math.min(dx, dy) / (Math.sqrt(Referenz.G * dmax) + strom); }

    /**
     * Nimmt k Schritte um dt in den Ablauf auf (k ≤ {@link #SCHRITTE_MAX}). Schreibt vorher die Einzelwellen dieser
     * Schritte in den geteilten Puffer: Der vorige Ablauf, der ihn las, muss fertig sein.
     */
    public void schritte(Ablauf a, int k, double dt) {
        if (k > SCHRITTE_MAX) throw new IllegalArgumentException("Loeser: höchstens " + SCHRITTE_MAX + " Schritte je Aufnahme");
        Wellenfeld f = feld;
        int nc = f == null ? 0 : Math.min(f.n, KOMP_MAX);
        wb.clear();
        for (int st = 0; st < k; st++) {
            double t = zeit + (st + 1) * dt, ramp = anlauf > 0 ? Math.tanh(t / anlauf) : 1;
            int basis = st * 2 * KOMP_MAX;
            for (int q = 0; q < nc; q++) {
                double kk = Math.hypot(f.kx[q], f.ky[q]), al = (f.phi[q] - f.omega[q] * t) % (2 * Math.PI);
                int o = 16 * (basis + 2 * q);                               // zwei vec4 je Einzelwelle
                wb.putFloat(o, (float) (f.a[q] * ramp)).putFloat(o + 4, (float) f.kx[q]).putFloat(o + 8, (float) f.ky[q]).putFloat(o + 12, (float) Math.cos(al));
                // Fluss ohne Dispersionsfaktor; den rechnet bq_zeit.comp mit der Tiefe am Ort (seit WS3j, wie Referenz)
                wb.putFloat(o + 16, (float) Math.sin(al)).putFloat(o + 20, (float) (f.omega[q] / kk * f.kx[q] / kk))
                        .putFloat(o + 24, (float) (f.omega[q] / kk * f.ky[q] / kk)).putFloat(o + 28, 0);
            }
        }
        int r = ring++ % RING;
        Puffer wl = wellen[r];
        if (nc > 0) {
            wb.position(0).limit(16 * k * 2 * KOMP_MAX);
            wl.schreibe(wb, 0);
            wb.clear();
        }
        Mittel[] alle = {zustand, flaechenX, flaechenY};
        Mittel[] lesen = {zustand, flaechenX, flaechenY, wl};
        ByteBuffer p = memAlloc(128).order(ByteOrder.nativeOrder());
        try {
            for (int st = 0; st < k; st++) {
                long nr = schritte;
                double a0, a1, a2;
                if (nr == 0) { a0 = 1; a1 = 0; a2 = 0; }
                else if (nr == 1) { a0 = 1.5; a1 = -0.5; a2 = 0; }
                else { a0 = 23.0 / 12; a1 = -16.0 / 12; a2 = 5.0 / 12; }
                int e0 = (int) (nr % 3), e1 = (int) ((nr + 2) % 3), e2 = (int) ((nr + 1) % 3);
                int fs0 = (int) (nr % 2), fs1 = (int) ((nr + 1) % 2);
                double b0 = nr == 0 ? 0 : 1, b1 = nr == 0 ? 0 : -1;
                double t1 = zeit + dt;
                p.clear();
                p.putInt(0, nx).putInt(4, ny).putInt(8, n).putInt(12, (periodischY ? 1 : 0) | (dispersion ? 2 : 0) | (kreuz == 1 ? 4 : 0) | (kreuz == 2 ? 8 : 0)
                        | (brechenArt == 1 ? 16 : 0) | (brechenArt == 2 ? 32 : 0) | (begrenzerMC ? 64 : 0) | (rekAlt ? 128 : 0));
                p.putFloat(16, (float) dx).putFloat(20, (float) dy).putFloat(24, (float) dt).putFloat(28, (float) s);
                p.putFloat(32, (float) a0).putFloat(36, (float) a1).putFloat(40, (float) a2).putFloat(44, (float) b0);
                p.putFloat(48, (float) b1).putFloat(52, (float) manning).putFloat(56, (float) zone).putFloat(60, (float) dispTiefe);
                p.putInt(64, e0).putInt(68, e1).putInt(72, e2).putInt(76, 0);
                p.putInt(80, fs0).putInt(84, fs1).putInt(88, nc).putInt(92, st * 2 * KOMP_MAX);
                p.putFloat(96, (float) schwammY).putFloat(100, (float) schwammOst).putFloat(104, (float) t1).putFloat(108, f == null ? 0f : (float) f.tiefe);
                p.putFloat(112, 0f).putFloat(116, 0f).putFloat(120, (float) relaxArt).putFloat(124, mittelfrei ? 1f : 0f);
                a.rechne("Boussinesq, Dispersion an", kDisp, sDisp[r], p, Kernel.gruppen(n, 64), 1, 1, lesen, alle);
                p.putInt(76, 0);
                a.rechne("Boussinesq, Flächen x", kFlaeche, sFlaeche[r], p, Kernel.gruppen((nx + 1) * ny, 64), 1, 1, lesen, alle);
                p.putInt(76, 1);
                a.rechne("Boussinesq, Flächen y", kFlaeche, sFlaeche[r], p, Kernel.gruppen(nx * (ny + 1), 64), 1, 1, lesen, alle);
                a.rechne("Boussinesq, rechte Seiten", kRechts, sRechts[r], p, Kernel.gruppen(n, 64), 1, 1, lesen, alle);
                a.rechne("Boussinesq, Zeit", kZeit, sZeit[r], p, Kernel.gruppen(n, 64), 1, 1, lesen, alle);
                p.putInt(76, 0);
                a.rechne("Boussinesq, tridiagonal x", kTriX, sTriX[r], p, ny, 1, 1, lesen, alle);   // seit WS2b eine Gruppe je Zeile
                p.putInt(76, 1);
                a.rechne("Boussinesq, tridiagonal y", kTri, sTri[r], p, Kernel.gruppen(nx, 64), 1, 1, lesen, alle);
                a.rechne("Boussinesq, nach dem Schritt", kNach, sNach[r], p, Kernel.gruppen(n, 64), 1, 1, lesen, alle);
                schritte++;
                if (filterAlle > 0 && schritte % filterAlle == 0) {          // seit WS3p (Suche B22)
                    p.putInt(76, 0);
                    a.rechne("Boussinesq, Filter x", kFilter, sFilter[r], p, Kernel.gruppen(n, 64), 1, 1, lesen, alle);
                    p.putInt(76, 1);
                    a.rechne("Boussinesq, Filter y", kFilter, sFilter[r], p, Kernel.gruppen(n, 64), 1, 1, lesen, alle);
                }
                zeit = t1;
            }
        } finally {
            memFree(p);
        }
    }

    /** Liest ein Feld (wartet). */
    public float[] feld(int f) {
        ByteBuffer b = memAlloc(4 * n).order(ByteOrder.nativeOrder());
        try {
            zustand.lies(b, 4L * f * n);
            float[] r = new float[n];
            b.asFloatBuffer().get(r);
            return r;
        } finally {
            memFree(b);
        }
    }

    @Override public void close() {
        kDisp.close();
        kFlaeche.close();
        kRechts.close();
        kZeit.close();
        kTri.close();
        kTriX.close();
        kNach.close();
        kFilter.close();
        zustand.close();
        flaechenX.close();
        flaechenY.close();
        for (Puffer w : wellen) w.close();
    }
}
