package com.dan.physics.boussinesq;

/**
 * Der Boussinesq-Löser auf dem Prozessor (Wellenstudio WS2): Referenz für die Kernels und für Prüfungen in 1D. Dieselbe
 * Rechnung wie die Kernels ({@code bq_*.comp}), in double.
 * <p>
 * Gleichungen: erweiterte Boussinesq-Gleichungen nach Madsen und Sørensen (1992), B = 1/15, in der Form von Celeris
 * (Tavakkol und Lynett 2017): U_t + F(U)_x + G(U)_y + S = 0 mit U = (w, P, Q), w Wasserspiegel (m NHN), P, Q die
 * tiefenintegrierten Flüsse. Eigene Umsetzung nach den veröffentlichten Gleichungen; kein Code übernommen.
 * <ul>
 * <li><b>Hyperbolischer Teil</b> (finite Volumen): Rekonstruktion von w, h, P, Q, seit WSF60 gemischt (Werkbuch Wellenstudio 21):
 * wo die Dispersion gilt, MUSCL 4. Ordnung nach Yamamoto und Daiguji (κ = 1/3) ohne Begrenzer aus fünf Zellen, sonst (Brechen,
 * flach, trocken, Rand) wie bisher verallgemeinertes minmod (θ = 1,3); {@link #rekAlt} überall θ = 1,3. Hydrostatische
 * Rekonstruktion an den Flächen (Audusse u. a. 2004) für nass/trocken und Ruhe, Fluss nach Kurganov und Petrova
 * (zentral-aufwind).</li>
 * <li><b>Dispersion</b> (finite Differenzen, zentral): U = P − (B + 1/3) d² P_xx − d d_x P_x / 3 je Zeile implizit
 * (tridiagonal), die übrigen Glieder explizit; d die Ruhewassertiefe. Aus, wo d &lt; {@link #D_DISP}, am trockenen Rand und
 * wo eine Welle bricht (dort bleiben die Flachwassergleichungen, deren Stoß die Energie des Brechers nimmt).</li>
 * <li><b>Zeit</b>: Adams-Bashforth 3. Ordnung (Prädiktor von Celeris), die ersten Schritte Euler und AB2.</li>
 * <li><b>Brechen</b> nach Kennedy u. a. (2000): Beginn bei η_t &gt; 0,65 √(g h), Ende unter 0,15 √(g h); dazu η/h &gt;
 * 0,8. Die Stärke des Brechens ist das Feld für Schaum und Gischt.</li>
 * <li><b>Rand</b>: Erzeugungszone im Westen (Relaxation auf das {@link Wellenfeld}, nimmt rücklaufende Wellen auf),
 * in y periodisch oder Wand mit Schwamm.</li>
 * <li><b>Reibung</b> nach Manning, halb implizit.</li>
 * </ul>
 */
public final class Referenz {
    public static final double G = 9.81, B = 1.0 / 15.0, THETA = 1.3;
    /** Trocken unter (m). */
    public static final double H_TROCKEN = 1e-3;
    /** Dispersion erst ab dieser Ruhewassertiefe (m) und dieser Wassertiefe [G]. */
    public static final double D_DISP = 0.15;
    /** Desingularisierung der Geschwindigkeit: ε = h_ε⁴. */
    public static final double EPS = Math.pow(0.01, 4);
    /**
     * Brechen nach Kennedy: Beginn, Ende (je √(g h)), Haltezeit (s); dazu der Kamm über BR_ETA der Ruhewassertiefe (seit
     * WS2b: vorher η/h &gt; 0,8 mit der Gesamttiefe h – das trat nie ein, Befund Wellenstudio B4).
     */
    public static final double BR_AN = 0.65, BR_AUS = 0.15, BR_HALT = 1.0, BR_ETA = 0.5;
    /**
     * Schwelle des Brechens je √(g h) für die Zellgröße dx (seit WS2b): Kennedy u. a. (2000) setzen 0,65 bei feinem Gitter.
     * Auf 1 m steilt die Front über nur zwei Zellen auf; η_t erreicht dann höchstens rund 0,4 √(g h), auch wo die Welle
     * schon Höhe verliert (Befund Wellenstudio B5, Hang 1 : 30). Darum 0,65 (0,25 / dx)^0,55, zwischen 0,3 und 0,65 [G].
     */
    public static double brechenAn(double dx) { return Math.max(0.3, Math.min(0.65, 0.65 * Math.pow(0.25 / dx, 0.55))); }

    /** Größtes Gefälle der Ruhewassertiefe in den Gliedern der Dispersion. */
    public static final double GEF_MAX = 0.3;

    public final int nx, ny;
    public final double dx, dy;
    public final boolean periodischY;
    /** Boden z (m NHN), Ruhewasserspiegel s (m NHN). */
    public final double[] z;
    public double s;
    /** Zustand. */
    public final double[] w, P, Q, U, V;
    /** Gleitende Mittel der Abweichung vom Ziel in der Erzeugungszone (w, U, V; seit WS3m, B22). */
    private final double[] mw, mu, mv;
    /** Nur den schwingenden Teil relaxieren (seit WS3m, Vorgabe): Mittelwasser und Rückströmung bleiben in der Zone frei. */
    public boolean mittelfrei = true;
    /** Größte Tiefe in den Dispersionsgliedern (m; 0 ohne Grenze; seit WS3o, Suche B22), darüber flach. */
    public double dispTiefe = 0;
    /** Shapiro-Filter 4. Ordnung auf w, U, V alle so viele Schritte (0 aus; seit WS3p, Suche B22). */
    public int filterAlle = 0;
    /** Zeit des gleitenden Mittels (s). */
    public double mittelZeit = 30;
    /** Brechen: Alter seit Beginn (s, groß = keins), Stärke 0..1. */
    public final double[] brAlter, staerke;
    /** Zuletzt η_t. */
    public final double[] etaT;
    private final double[][] E = new double[3][], F = new double[3][], Gg = new double[3][], Fs = new double[3][], Gs = new double[3][];
    private final double[] d, ddx, ddy;
    private final boolean[] disp;
    private int schritte;
    public double zeit;
    /** Manning n (s/m^(1/3)). */
    public double manning = 0.02;
    /**
     * Seit WSF60 (Werkbuch Wellenstudio 21, WSF63 A): die alte Rekonstruktion überall (θ = 1,3, zweite Ordnung) statt der Mischung –
     * zum Vergleich und als Rückweg. Vorgabe aus {@code -Dboussinesq.rek=alt}.
     */
    public boolean rekAlt = "alt".equals(System.getProperty("boussinesq.rek"));
    /** Dispersion an (Vorgabe) oder aus (Flachwassergleichungen, zur Prüfung). */
    public boolean dispersionAn = true;
    /** Erzeugungszone: Breite (m) ab x = 0, Wellenfeld, Anlauf (s), Tiefe für das Ziel. */
    public double zone = 0, anlauf = 10;
    public Wellenfeld feld;
    /** Schwamm an den Rändern in y (m), wenn nicht periodisch; im Osten (m). */
    public double schwammY = 30, schwammOst = 0;

    public Referenz(int nx, int ny, double dx, double dy, boolean periodischY, double[] z, double s) {
        this.nx = nx;
        this.ny = ny;
        this.dx = dx;
        this.dy = dy;
        this.periodischY = periodischY;
        this.z = z.clone();
        this.s = s;
        int n = nx * ny;
        w = new double[n];
        P = new double[n];
        Q = new double[n];
        U = new double[n];
        mw = new double[n];
        mu = new double[n];
        mv = new double[n];
        V = new double[n];
        brAlter = new double[n];
        staerke = new double[n];
        etaT = new double[n];
        for (int k = 0; k < 3; k++) {
            E[k] = new double[n];
            F[k] = new double[n];
            Gg[k] = new double[n];
            Fs[k] = new double[n];
            Gs[k] = new double[n];
        }
        d = new double[n];
        ddx = new double[n];
        ddy = new double[n];
        disp = new boolean[n];
        for (int c = 0; c < n; c++) {
            w[c] = Math.max(s, z[c]);
            brAlter[c] = 1e9;
        }
        ruhetiefe();
    }

    /** Ruhewassertiefe und ihr Gefälle neu (nach einer Änderung von s). */
    public void ruhetiefe() {
        for (int c = 0; c < nx * ny; c++) d[c] = Math.max(0, s - z[c]);
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                // MS92 gilt für milde Hänge: Gefälle begrenzt [G], sonst verliert die Matrix ihre Diagonaldominanz
                ddx[c] = Math.max(-GEF_MAX, Math.min(GEF_MAX, (d[id(i + 1, j)] - d[id(i - 1, j)]) / (2 * dx)));
                ddy[c] = Math.max(-GEF_MAX, Math.min(GEF_MAX, (d[id(i, j + 1)] - d[id(i, j - 1)]) / (2 * dy)));
            }
    }

    /** Index mit Rand: in x geklemmt, in y periodisch oder geklemmt. */
    int id(int i, int j) {
        i = i < 0 ? 0 : i >= nx ? nx - 1 : i;
        if (periodischY) j = ((j % ny) + ny) % ny;
        else j = j < 0 ? 0 : j >= ny ? ny - 1 : j;
        return j * nx + i;
    }

    static double minmod3(double a, double b, double c) {
        if (a > 0 && b > 0 && c > 0) return Math.min(a, Math.min(b, c));
        if (a < 0 && b < 0 && c < 0) return Math.max(a, Math.max(b, c));
        return 0;
    }

    static double steigung(double l, double m, double r) { return minmod3(THETA * (m - l), 0.5 * (r - l), THETA * (r - m)); }

    static double geschw(double h, double q) {
        double h4 = h * h * h * h;
        return h < H_TROCKEN ? 0 : Math.sqrt(2) * h * q / Math.sqrt(h4 + Math.max(h4, EPS));
    }

    /**
     * Fluss über eine Fläche (Kurganov-Petrova mit hydrostatischer Rekonstruktion). Eingang: links (wL, hL, pL, qL),
     * rechts; p der Fluss normal zur Fläche, q tangential. Ausgang f: Masse, Normalimpuls für die linke Zelle, für die
     * rechte Zelle, Tangentialimpuls.
     */
    static void flaeche(double wL, double hL, double pL, double qL, double wR, double hR, double pR, double qR, double[] f) {
        double zL = wL - hL, zR = wR - hR, zs = Math.max(zL, zR);
        double hl = Math.max(0, wL - zs), hr = Math.max(0, wR - zs);
        double uL = geschw(hL, pL), vL = geschw(hL, qL), uR = geschw(hR, pR), vR = geschw(hR, qR);
        double cL = Math.sqrt(G * hl), cR = Math.sqrt(G * hr);
        double ap = Math.max(Math.max(uL + cL, uR + cR), 0), am = Math.min(Math.min(uL - cL, uR - cR), 0);
        double pl = hl * uL, pr = hr * uR, ql = hl * vL, qr = hr * vR;
        double m, p, t;
        if (ap - am < 1e-10) { m = 0; p = 0.5 * G * hl * hl; t = 0; }
        else {
            double fl0 = pl, fl1 = pl * uL + 0.5 * G * hl * hl, fl2 = pl * vL;
            double fr0 = pr, fr1 = pr * uR + 0.5 * G * hr * hr, fr2 = pr * vR;
            double ab = ap * am, nn = ap - am;
            m = (ap * fl0 - am * fr0 + ab * (hr - hl)) / nn;
            p = (ap * fl1 - am * fr1 + ab * (pr - pl)) / nn;
            t = (ap * fl2 - am * fr2 + ab * (qr - ql)) / nn;
        }
        f[0] = m;
        f[1] = p + 0.5 * G * (hL * hL - hl * hl);
        f[2] = p + 0.5 * G * (hR * hR - hr * hr);
        f[3] = t;
    }

    /** Ein Schritt um dt. */
    public void schritt(double dt) {
        int n = nx * ny;
        double[] e0 = E[0], f0 = F[0], g0 = Gg[0], fs0 = Fs[0], gs0 = Gs[0];
        // ---- Dispersion an oder aus (vorher: Brechen, Trocken)
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                boolean an = dispersionAn && d[c] >= D_DISP && (w[c] - z[c]) >= D_DISP;
                for (int k = -2; k <= 2 && an; k++) {
                    int a = id(i + k, j), b = id(i, j + k);
                    if (w[a] - z[a] < D_DISP || w[b] - z[b] < D_DISP || brAlter[a] < BR_HALT || brAlter[b] < BR_HALT) an = false;
                }
                if (i < 2 || i >= nx - 2) an = false;
                if (!periodischY && (j < 2 || j >= ny - 2)) an = false;
                disp[c] = an;
            }
        // ---- rechte Seiten
        double[] f = new double[4];
        double[] hxM = new double[n], hxPl = new double[n], hxPr = new double[n], hxT = new double[n];   // Fläche i+1/2
        for (int j = 0; j < ny; j++)
            for (int i = -1; i < nx; i++) {
                int cl = id(i, j), cr = id(i + 1, j);
                double wl, hl, pl, ql, wr, hr, pr, qr;
                if (i < 0) {                                           // Wand im Westen: gespiegelt
                    wr = rekW(i + 1, j, -1); hr = rekH(i + 1, j, -1); pr = rekP(i + 1, j, -1); qr = rekQ(i + 1, j, -1);
                    wl = wr; hl = hr; pl = -pr; ql = qr;
                } else if (i == nx - 1) {                              // Wand im Osten
                    wl = rekW(i, j, 1); hl = rekH(i, j, 1); pl = rekP(i, j, 1); ql = rekQ(i, j, 1);
                    wr = wl; hr = hl; pr = -pl; qr = ql;
                } else {
                    wl = rekW(i, j, 1); hl = rekH(i, j, 1); pl = rekP(i, j, 1); ql = rekQ(i, j, 1);
                    wr = rekW(i + 1, j, -1); hr = rekH(i + 1, j, -1); pr = rekP(i + 1, j, -1); qr = rekQ(i + 1, j, -1);
                }
                flaeche(wl, hl, pl, ql, wr, hr, pr, qr, f);
                if (i >= 0) { hxM[cl] = f[0]; hxPl[cl] = f[1]; hxT[cl] = f[3]; }
                if (i < nx - 1) hxPr[cr] = f[2];
                if (i < 0) { westM[j] = f[0]; westP[j] = f[2]; westT[j] = f[3]; }
            }
        double[] hyM = new double[n], hyQl = new double[n], hyQr = new double[n], hyT = new double[n];   // Fläche j+1/2
        for (int j = periodischY ? 0 : -1; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                double wl, hl, pl, ql, wr, hr, pr, qr;
                if (j < 0) {
                    wr = rekWy(i, 0, -1); hr = rekHy(i, 0, -1); pr = rekQy(i, 0, -1); qr = rekPy(i, 0, -1);
                    wl = wr; hl = hr; pl = -pr; ql = qr;
                } else if (j == ny - 1 && !periodischY) {
                    wl = rekWy(i, j, 1); hl = rekHy(i, j, 1); pl = rekQy(i, j, 1); ql = rekPy(i, j, 1);
                    wr = wl; hr = hl; pr = -pl; qr = ql;
                } else {
                    wl = rekWy(i, j, 1); hl = rekHy(i, j, 1); pl = rekQy(i, j, 1); ql = rekPy(i, j, 1);
                    wr = rekWy(i, j + 1, -1); hr = rekHy(i, j + 1, -1); pr = rekQy(i, j + 1, -1); qr = rekPy(i, j + 1, -1);
                }
                flaeche(wl, hl, pl, ql, wr, hr, pr, qr, f);
                if (j >= 0) { int c = j * nx + i; hyM[c] = f[0]; hyQl[c] = f[1]; hyT[c] = f[3]; }
                int cu = id(i, j + 1);
                if (j < ny - 1 || periodischY) hyQr[cu] = f[2];
                if (j < 0) { suedM[i] = f[0]; suedQ[i] = f[2]; suedT[i] = f[3]; }
            }
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                // Flüsse an den vier Flächen
                double mW = i == 0 ? westM[j] : hxM[id(i - 1, j)], pW = i == 0 ? westP[j] : hxPr[c], tW = i == 0 ? westT[j] : hxT[id(i - 1, j)];
                double mE = hxM[c], pE = hxPl[c], tE = hxT[c];
                boolean sRand = !periodischY && j == 0;
                double mS = sRand ? suedM[i] : hyM[id(i, j - 1)], qS = sRand ? suedQ[i] : hyQr[c], tS = sRand ? suedT[i] : hyT[id(i, j - 1)];
                double mN = hyM[c], qN = hyQl[c], tN = hyT[c];
                // Gefälle des Bodens, ausgeglichen (Rekonstruktion an den Flächen)
                double hE = rekH(i, j, 1), hW = rekH(i, j, -1), zE = rekW(i, j, 1) - hE, zW = rekW(i, j, -1) - hW;
                double hN = rekHy(i, j, 1), hS = rekHy(i, j, -1), zN = rekWy(i, j, 1) - hN, zS = rekWy(i, j, -1) - hS;
                double sx = -G * 0.5 * (hE + hW) * (zE - zW) / dx, sy = -G * 0.5 * (hN + hS) * (zN - zS) / dy;
                e0[c] = -(mE - mW) / dx - (mN - mS) / dy;
                f0[c] = -(pE - pW) / dx - (tN - tS) / dy + sx;
                g0[c] = -(tE - tW) / dx - (qN - qS) / dy + sy;
                fs0[c] = 0;
                gs0[c] = 0;
                if (disp[c]) {
                    boolean flach = dispTiefe > 0 && d[c] > dispTiefe;
                    double dd = flach ? dispTiefe : d[c], dX = flach ? 0 : ddx[c], dY = flach ? 0 : ddy[c];
                    double[] et = new double[25];
                    for (int b = -2; b <= 2; b++) for (int a = -2; a <= 2; a++) et[(b + 2) * 5 + a + 2] = w[id(i + a, j + b)] - s;
                    double exx = (et[13] - 2 * et[12] + et[11]) / (dx * dx), eyy = (et[17] - 2 * et[12] + et[7]) / (dy * dy);
                    double exy = (et[18] - et[16] - et[8] + et[6]) / (4 * dx * dy);
                    double exxx = (et[14] - 2 * et[13] + 2 * et[11] - et[10]) / (2 * dx * dx * dx);
                    double eyyy = (et[22] - 2 * et[17] + 2 * et[7] - et[2]) / (2 * dy * dy * dy);
                    double exyy = (et[18] - 2 * et[13] + et[8] - et[16] + 2 * et[11] - et[6]) / (2 * dx * dy * dy);
                    double exxy = (et[18] - 2 * et[17] + et[16] - et[8] + 2 * et[7] - et[6]) / (2 * dx * dx * dy);
                    double bg = B * G * dd;
                    f0[c] += B * G * dd * dd * dd * (exxx + exyy) + dd * dX * (2 * bg * exx + bg * eyy) + dd * dY * bg * exy;
                    g0[c] += B * G * dd * dd * dd * (eyyy + exxy) + dd * dY * (2 * bg * eyy + bg * exx) + dd * dX * bg * exy;
                    double qxy = (Q[id(i + 1, j + 1)] - Q[id(i + 1, j - 1)] - Q[id(i - 1, j + 1)] + Q[id(i - 1, j - 1)]) / (4 * dx * dy);
                    double pxy = (P[id(i + 1, j + 1)] - P[id(i + 1, j - 1)] - P[id(i - 1, j + 1)] + P[id(i - 1, j - 1)]) / (4 * dx * dy);
                    double qx = (Q[id(i + 1, j)] - Q[id(i - 1, j)]) / (2 * dx), qy = (Q[id(i, j + 1)] - Q[id(i, j - 1)]) / (2 * dy);
                    double px = (P[id(i + 1, j)] - P[id(i - 1, j)]) / (2 * dx), py = (P[id(i, j + 1)] - P[id(i, j - 1)]) / (2 * dy);
                    fs0[c] = (B + 1.0 / 3) * dd * dd * qxy + dd / 6 * (dX * qy + dY * qx);
                    gs0[c] = (B + 1.0 / 3) * dd * dd * pxy + dd / 6 * (dY * px + dX * py);
                    // Reibung explizit, wo die Dispersion gilt (dort ist die Tiefe groß genug)
                    double h = w[c] - z[c], fr = G * manning * manning / Math.cbrt(h), sp = Math.hypot(P[c], Q[c]) / (h * h);
                    f0[c] -= fr * P[c] * sp;
                    g0[c] -= fr * Q[c] * sp;
                }
            }
        // ---- Adams-Bashforth 3
        double a0, a1, a2;
        if (schritte == 0) { a0 = 1; a1 = 0; a2 = 0; }
        else if (schritte == 1) { a0 = 1.5; a1 = -0.5; a2 = 0; }
        else { a0 = 23.0 / 12; a1 = -16.0 / 12; a2 = 5.0 / 12; }
        // F* (Kreuzglieder der Zeitableitung): Celeris extrapoliert (F*^{n+1} − F*^n) ≈ 2F*^n − 3F*^{n−1} + F*^{n−2}. Das
        // wächst bei d/dx ≥ 2 an kurzen schrägen Wellen auf (P und Q treiben einander über die Kreuzglieder; Befund
        // Wellenstudio B2). Hier verzögert um einen Schritt: F*^n − F*^{n−1}, stabil, solange die Kopplung unter 1 bleibt.
        double b0 = schritte == 0 ? 0 : 1, b1 = schritte == 0 ? 0 : -1, b2 = 0;
        for (int c = 0; c < n; c++) {
            etaT[c] = e0[c];
            w[c] += dt * (a0 * e0[c] + a1 * E[1][c] + a2 * E[2][c]);
            U[c] += dt * (a0 * f0[c] + a1 * F[1][c] + a2 * F[2][c]) + b0 * fs0[c] + b1 * Fs[1][c] + b2 * Fs[2][c];
            V[c] += dt * (a0 * g0[c] + a1 * Gg[1][c] + a2 * Gg[2][c]) + b0 * gs0[c] + b1 * Gs[1][c] + b2 * Gs[2][c];
        }
        // Verlauf weiterschieben
        rotiere(E); rotiere(F); rotiere(Gg); rotiere(Fs); rotiere(Gs);
        schritte++;
        zeit += dt;
        // ---- Erzeugungszone und Schwamm (auf w, U, V)
        rand(dt);
        // ---- P und Q aus U und V (tridiagonal)
        loese(dt);
        // ---- trocken, Reibung (halb implizit, wo keine Dispersion), Brechen
        double brAn = brechenAn(dx), brAus = BR_AUS / BR_AN * brAn;
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                if (w[c] < z[c]) w[c] = z[c];
                double h = w[c] - z[c];
                if (h < H_TROCKEN) { P[c] = Q[c] = U[c] = V[c] = 0; }
                else if (!disp[c]) {
                    double fr = G * manning * manning / Math.cbrt(Math.max(h, 0.01)), sp = Math.hypot(P[c], Q[c]) / (h * h);
                    double k = 1 / (1 + dt * fr * sp);
                    P[c] *= k;
                    Q[c] *= k;
                    U[c] = P[c];
                    V[c] = Q[c];
                }
                // Brechen
                double sq = Math.sqrt(G * Math.max(h, 0.01)), et = etaT[c] / sq, eta = w[c] - s;
                // Kamm über BR_ETA der Ruhewassertiefe d (bei H_b ≈ 0,78 d steht der Kamm rund 0,5 d hoch), und er steigt
                // nicht in den ersten 2 m am Rand (seit WS3a: dort gab die Relaxation 53 % „Brechen“). Seit WS3f nur dort und nicht
                // in der ganzen Erzeugungszone: ohne Brechen darin lief Wellen 2 (Hs 2,2 m) am Ende der Zone aus dem Ruder
                boolean an = h > 0.05 && (i + 0.5) * dx > 2.0 && (et > brAn || (d[c] > 0.05 && eta > BR_ETA * d[c] && et > brAus));
                if (an) brAlter[c] = Math.min(brAlter[c], 0);
                else if (brAlter[c] < 1e8) brAlter[c] = et > brAus ? brAlter[c] + dt : 1e9;
                double st = brAlter[c] < 1e8 ? Math.min(1, Math.max(0, (et - brAus) / (brAn - brAus))) : 0;
                staerke[c] = Math.max(st, staerke[c] * Math.exp(-dt / 0.5));
            }
        if (filterAlle > 0 && schritte % filterAlle == 0) filter();      // seit WS3p (Suche B22), wie bq_filter.comp
    }

    private final double[] westM = new double[4096], westP = new double[4096], westT = new double[4096];
    private final double[] suedM = new double[4096], suedQ = new double[4096], suedT = new double[4096];

    private static void rotiere(double[][] a) {
        double[] t = a[2];
        a[2] = a[1];
        a[1] = a[0];
        a[0] = t;
    }

    /**
     * Wert am Rand der Zelle aus fünf Werten (m2, m1, c0, p1, p2 längs der Achse; sg = +1 Rand dahinter, −1 davor). Seit WSF60
     * (Werkbuch Wellenstudio 21, WSF62 A): wo die Dispersion gilt ({@code glatt}), MUSCL 4. Ordnung nach Yamamoto und Daiguji
     * (κ = 1/3, κ₂ = 1) ohne Begrenzer: Δ* = Δ − Δ³/6 an den Flächen, Rand dahinter c0 + Δ*₋/6 + Δ*₊/3, davor c0 − Δ*₋/3 − Δ*₊/6.
     * Sonst wie bisher θ = 1,3. Der Begrenzer kappte an jedem Kamm und Tal die Steigung, und die Sprünge der zweiten Ordnung an
     * den Flächen dämpfte der Fluss wie Stöße: an der Hanswarft 5,8 % der Höhe je Wellenlänge, gemischt 0,5 % (Referenz in 1D).
     */
    static double rek5(double m2, double m1, double c0, double p1, double p2, int sg, boolean glatt) {
        if (!glatt) return c0 + 0.5 * sg * steigung(m1, c0, p1);
        double dmm = m1 - m2, dm = c0 - m1, dp = p1 - c0, dpp = p2 - p1;
        double sm = dm - (dp - 2 * dm + dmm) / 6, sp = dp - (dpp - 2 * dp + dm) / 6;
        return sg > 0 ? c0 + (sm + 2 * sp) / 6 : c0 - (2 * sm + sp) / 6;
    }

    /** Rekonstruktion von f (oder h = w − z) am Rand der Zelle (i, j) in x (ax 0) oder y (ax 1). */
    private double rek(double[] f, boolean h, int i, int j, int ax, int sg) {
        int di = ax == 0 ? 1 : 0, dj = 1 - di;
        double[] v = rekWerte;
        for (int k = -2; k <= 2; k++) {
            int c = id(i + k * di, j + k * dj);
            v[k + 2] = h ? w[c] - z[c] : f[c];
        }
        double r = rek5(v[0], v[1], v[2], v[3], v[4], sg, !rekAlt && disp[id(i, j)]);
        return h ? Math.max(0, r) : r;
    }
    private final double[] rekWerte = new double[5];

    // Rekonstruktion in x am Rand der Zelle (s = +1 Osten, −1 Westen)
    private double rekW(int i, int j, int sg) { return rek(w, false, i, j, 0, sg); }
    private double rekH(int i, int j, int sg) { return rek(null, true, i, j, 0, sg); }
    private double rekP(int i, int j, int sg) { return rek(P, false, i, j, 0, sg); }
    private double rekQ(int i, int j, int sg) { return rek(Q, false, i, j, 0, sg); }
    // in y
    private double rekWy(int i, int j, int sg) { return rek(w, false, i, j, 1, sg); }
    private double rekHy(int i, int j, int sg) { return rek(null, true, i, j, 1, sg); }
    private double rekPy(int i, int j, int sg) { return rek(P, false, i, j, 1, sg); }
    private double rekQy(int i, int j, int sg) { return rek(Q, false, i, j, 1, sg); }

    /** Erzeugungszone (Relaxation auf das Ziel) und Schwamm. */
    /** Shapiro-Filter 4. Ordnung (f ← f − δ⁴f / 16) in x, dann in y, auf w, U, V, P, Q; nur wo die fünf Zellen nass sind (h > 0,1 m). */
    private void filter() {
        double[][] fe = {w, U, V, P, Q};
        double[][] t = new double[5][nx * ny];
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                boolean ok = i >= 2 && i < nx - 2;
                for (int k = -2; k <= 2 && ok; k++) ok = w[id(i + k, j)] - z[id(i + k, j)] > 0.1;
                for (int q = 0; q < 5; q++) {
                    double[] f = fe[q];
                    t[q][c] = ok ? f[c] - (f[id(i - 2, j)] - 4 * f[id(i - 1, j)] + 6 * f[c] - 4 * f[id(i + 1, j)] + f[id(i + 2, j)]) / 16 : f[c];
                }
            }
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                boolean ok = periodischY || (j >= 2 && j < ny - 2);
                for (int k = -2; k <= 2 && ok; k++) ok = t[0][id(i, j + k)] - z[id(i, j + k)] > 0.1;
                for (int q = 0; q < 5; q++) {
                    double[] f = t[q];
                    fe[q][c] = ok ? f[c] - (f[id(i, j - 2)] - 4 * f[id(i, j - 1)] + 6 * f[c] - 4 * f[id(i, j + 1)] + f[id(i, j + 2)]) / 16 : f[c];
                }
            }
    }

    private void rand(double dt) {
        double[] ziel = new double[3];
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                double x = (i + 0.5) * dx, y = (j + 0.5) * dy;
                if (feld != null && x < zone) {
                    double gam = 0.5 * (1 + Math.cos(Math.PI * x / zone));
                    // Dispersionsfaktor des Flussziels mit der Tiefe am Ort (seit WS3j): mit der Tiefe am Rand (5,8 m statt 4,6 m
                    // am Zonenende) war das Ziel für U, V bis 25 % zu groß; bei 0,5 m und schrägen Wellen lief Wellen 2 (Hs 2,2 m)
                    // am Ende der Zone nach 25 s aus dem Ruder (Werkbuch Wellenstudio 5, B22)
                    // Tiefe wie in den Dispersionsgliedern höchstens dispTiefe (seit WS3p)
                    double dz = Math.max(0.5, s - z[c]);
                    feld.ziel(x, y, zeit, dispTiefe > 0 ? Math.min(dz, dispTiefe) : dz, anlauf, ziel);
                    double wz = s + ziel[0];
                    // seit WS3m nur der schwingende Teil: gleitendes Mittel (mittelZeit) der Abweichung vom Ziel je Zelle; das Ziel ist
                    // Ziel + Mittel, so bleiben Mittelwasser und Rückströmung frei. Vorher zog die Zone den Spiegel auf das Mittel 0 und
                    // schluckte die Rückströmung, am Zonenende fiel ein Streifen trocken (Werkbuch Wellenstudio 6, B22)
                    if (mittelfrei) {
                        double al = Math.min(1, dt / mittelZeit);
                        mw[c] += al * ((w[c] - wz) - mw[c]);
                        mu[c] += al * ((U[c] - ziel[1]) - mu[c]);
                        mv[c] += al * ((V[c] - ziel[2]) - mv[c]);
                    }
                    w[c] += gam * (wz + mw[c] - w[c]);
                    U[c] += gam * (ziel[1] + mu[c] - U[c]);
                    V[c] += gam * (ziel[2] + mv[c] - V[c]);
                }
                double sig = 0;
                if (!periodischY && schwammY > 0) {
                    double dd = Math.min(y, ny * dy - y);
                    if (dd < schwammY) sig = Math.max(sig, 3 * Math.pow((schwammY - dd) / schwammY, 2));
                }
                if (schwammOst > 0) {
                    double dd = nx * dx - x;
                    if (dd < schwammOst) sig = Math.max(sig, 3 * Math.pow((schwammOst - dd) / schwammOst, 2));
                }
                if (sig > 0) {
                    double k = Math.exp(-sig * dt);
                    if (w[c] > Math.max(s, z[c])) w[c] = Math.max(s, z[c]) + (w[c] - Math.max(s, z[c])) * k;
                    U[c] *= k;
                    V[c] *= k;
                }
            }
    }

    /** P aus U je Zeile, Q aus V je Spalte (Thomas). */
    private void loese(double dt) {
        double[] cc = new double[Math.max(nx, ny)], dd = new double[Math.max(nx, ny)];
        double k1f = (B + 1.0 / 3);
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                double a = 0, b = 1, cr = 0;
                if (disp[c]) {
                    double dc = dispTiefe > 0 ? Math.min(d[c], dispTiefe) : d[c], gc = dispTiefe > 0 && d[c] > dispTiefe ? 0 : ddx[c];
                    double k1 = k1f * dc * dc / (dx * dx), k2 = dc * gc / (6 * dx);
                    a = -k1 + k2;
                    b = 1 + 2 * k1;
                    cr = -k1 - k2;
                }
                double r = U[c];
                if (i == 0) { cc[i] = cr / b; dd[i] = r / b; }
                else {
                    double m = b - a * cc[i - 1];
                    cc[i] = cr / m;
                    dd[i] = (r - a * dd[i - 1]) / m;
                }
            }
            for (int i = nx - 1; i >= 0; i--) {
                int c = j * nx + i;
                P[c] = i == nx - 1 ? dd[i] : dd[i] - cc[i] * P[c + 1];
            }
        }
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < ny; j++) {
                int c = j * nx + i;
                double a = 0, b = 1, cr = 0;
                if (disp[c]) {
                    double dc = dispTiefe > 0 ? Math.min(d[c], dispTiefe) : d[c], gc = dispTiefe > 0 && d[c] > dispTiefe ? 0 : ddy[c];
                    double k1 = k1f * dc * dc / (dy * dy), k2 = dc * gc / (6 * dy);
                    a = -k1 + k2;
                    b = 1 + 2 * k1;
                    cr = -k1 - k2;
                }
                double r = V[c];
                if (j == 0) { cc[j] = cr / b; dd[j] = r / b; }
                else {
                    double m = b - a * cc[j - 1];
                    cc[j] = cr / m;
                    dd[j] = (r - a * dd[j - 1]) / m;
                }
            }
            for (int j = ny - 1; j >= 0; j--) {
                int c = j * nx + i;
                Q[c] = j == ny - 1 ? dd[j] : dd[j] - cc[j] * Q[c + nx];
            }
        }
    }

    /** Größter stabiler Zeitschritt (Courant c, Vorgabe 0,25) aus der tiefsten Stelle und der Strömung. */
    public double dtStabil(double courant) {
        double m = 0;
        for (int c = 0; c < nx * ny; c++) {
            double h = Math.max(0, w[c] - z[c]);
            if (h < H_TROCKEN) continue;
            double u = Math.abs(P[c]) / h, v = Math.abs(Q[c]) / h, cc = Math.sqrt(G * h);
            m = Math.max(m, Math.max((u + cc) / dx, (v + cc) / dy));
        }
        return m > 0 ? courant / m : 0.05;
    }

    /** Masse (m³) über dem Ruhewasser im Gebiet ohne Erzeugungszone. */
    public double masse() {
        double m = 0;
        for (int c = 0; c < nx * ny; c++) m += Math.max(0, w[c] - z[c]) * dx * dy;
        return m;
    }

    public boolean dispersion(int c) { return disp[c]; }
}
