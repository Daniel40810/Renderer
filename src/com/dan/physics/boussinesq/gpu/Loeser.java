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
                p.putInt(0, nx).putInt(4, ny).putInt(8, n).putInt(12, (periodischY ? 1 : 0) | (dispersion ? 2 : 0) | (kreuz == 1 ? 4 : 0) | (kreuz == 2 ? 8 : 0));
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
