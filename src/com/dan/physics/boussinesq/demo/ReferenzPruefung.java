package com.dan.physics.boussinesq.demo;

import com.dan.physics.boussinesq.Referenz;
import com.dan.physics.boussinesq.Wellenfeld;

/**
 * Prüfung der Referenz in 1D (Wellenstudio WS2): Auflauf einer Einzelwelle am ebenen Strand 1 : 19,85 gegen Synolakis
 * (1987), nicht brechend und brechend, und Ruhe über unebenem Boden (keine Bewegung aus dem Nichts).
 */
public final class ReferenzPruefung {
    public static void main(String[] args) {
        ruhe();
        double d = 4, dx = d / 4;
        auflauf(0.0185, d, dx);
        auflauf(0.30, d, dx);
        auflauf(0.0185, d, dx / 2);
        welle();
        brechen(1.0);
        brechen(0.5);
    }

    /**
     * Brechen einer regelmäßigen Welle (H = 1 m, T = 7 s) am Hang 1 : 30: Wo beginnt es (Stärke &gt; 0,5), wie hoch ist die
     * Welle dort gegen die Tiefe? Erwartet γ_b = H_b / d_b um 0,78 (McCowan), am flachen Hang bis rund 1,1 [G].
     */
    static void brechen(double dx) {
        double d0 = 4, T = 7, cot = 30;
        int nx = (int) Math.round(320 / dx), ny = 4;
        double[] z = new double[nx * ny];
        double xToe = 100;
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
            double x = (i + 0.5) * dx;
            z[j * nx + i] = x < xToe ? -d0 : -d0 + (x - xToe) / cot;
        }
        Referenz r = new Referenz(nx, ny, dx, dx, true, z, 0);
        r.feld = Wellenfeld.einzeln(1.0, T, 0, d0);   // Brechen
        r.zone = 50;
        r.anlauf = 2 * T;
        double dt = 0.02 * dx;
        while (r.zeit < 100) r.schritt(dt);
        double[] mx = new double[nx], mn = new double[nx], st = new double[nx];
        java.util.Arrays.fill(mx, -9);
        java.util.Arrays.fill(mn, 9);
        double t1 = r.zeit + 3 * T;
        while (r.zeit < t1) {
            r.schritt(dt);
            for (int i = 0; i < nx; i++) {
                mx[i] = Math.max(mx[i], r.w[i]);
                mn[i] = Math.min(mn[i], r.w[i]);
                st[i] = Math.max(st[i], r.staerke[i]);
            }
        }
        int ib = -1;
        for (int i = (int) (60 / dx); i < nx; i++) if (st[i] > 0.5 && -z[i] > 0.05) { ib = i; break; }
        if (ib < 0) { System.out.println("Brechen am Hang 1 : 30: keins gefunden  VERSTOSS"); return; }
        double hb = 0;
        for (int i = Math.max(0, ib - (int) (3 / dx)); i <= ib; i++) hb = Math.max(hb, mx[i] - mn[i]);
        double db = -z[ib], g = hb / db;
        System.out.printf("Brechen am Hang 1 : 30 (H = 1 m, T = 7 s), dx = %.2f m: Beginn bei x = %.0f m, d_b = %.2f m, H_b = %.2f m, γ_b = %.2f  %s%n", dx, ib * dx, db, hb, g,
                g > 0.6 && g < 1.2 ? "ok" : "VERSTOSS");
    }

    static void ruhe() {
        int nx = 200, ny = 4;
        double[] z = new double[nx * ny];
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) z[j * nx + i] = -3 + 2.5 * Math.sin(i * 0.11) + 0.00005 * i * i * Math.cos(i);
        Referenz r = new Referenz(nx, ny, 1, 1, true, z, 0);
        double dt = 0.02, m = 0;
        for (int k = 0; k < 2000; k++) r.schritt(dt);
        for (int c = 0; c < nx * ny; c++) m = Math.max(m, Math.max(Math.abs(r.P[c]), Math.abs(r.w[c] - Math.max(0, z[c]))));
        System.out.printf("Ruhe über unebenem Boden (40 s): größte Abweichung %.2e  %s%n", m, m < 1e-9 ? "ok" : "VERSTOSS");
    }

    /** Synolakis: R/d = 2,831 √cot β (H/d)^(5/4) (nicht brechend), R/d = 1,109 (H/d)^0,582 (brechend). */
    static void auflauf(double hd, double d, double dx) {
        double cot = 19.85, H = hd * d;
        double ks = Math.sqrt(3 * H / (4 * d * d * d)), cs = Math.sqrt(Referenz.G * (H + d));
        double xToe = 30 * d, xLand = xToe + cot * d;
        int nx = (int) Math.ceil((xLand + 0.6 * cot * d) / dx), ny = 4;
        double[] z = new double[nx * ny];
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
            double x = (i + 0.5) * dx;
            z[j * nx + i] = x < xToe ? -d : -d + (x - xToe) / cot;
        }
        Referenz r = new Referenz(nx, ny, dx, dx, true, z, 0);
        r.manning = 0;                                                     // Labor: glatter Hang
        double x0 = xToe - Math.log(2 * Math.sqrt(20)) / ks;             // Scheitel dort, wo η = H/20 am Fuß
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
            int c = j * nx + i;
            double x = (i + 0.5) * dx, ch = Math.cosh(ks * (x - x0)), eta = H / (ch * ch);
            if (z[c] < -0.5 * d) {
                r.w[c] = eta;
                r.P[c] = r.U[c] = -cs * eta;                               // läuft nach −x? nein: nach +x zum Strand
                r.P[c] = r.U[c] = cs * eta;
            }
        }
        double rmax = -1e9, tEnde = (xLand - x0) / cs + 40 * Math.sqrt(d / Referenz.G) + 3 * cot * Math.sqrt(d / Referenz.G);
        double br = 0;
        long t0 = System.nanoTime();
        int schritte = 0;
        while (r.zeit < tEnde) {
            double dt = Math.min(r.dtStabil(0.2), 0.03 * Math.sqrt(d / Referenz.G) * dx / (d / 4));
            r.schritt(dt);
            schritte++;
            for (int c = 0; c < nx; c++) {
                double h = r.w[c] - z[c];
                if (h > 0.002 && z[c] > rmax) rmax = z[c];
                br = Math.max(br, r.staerke[c]);
            }
        }
        double soll = hd < 0.04 ? 2.831 * Math.sqrt(cot) * Math.pow(hd, 1.25) : 1.109 * Math.pow(hd, 0.582);
        double ist = rmax / d;
        System.out.printf("Auflauf H/d = %.4f, dx = %.2f m: R/d = %.4f, Synolakis %.4f (%+.0f %%), Brechen %.2f, %d Schritte, %.1f s Rechnung  %s%n",
                hd, dx, ist, soll, 100 * (ist / soll - 1), br, schritte, (System.nanoTime() - t0) * 1e-9,
                Math.abs(ist / soll - 1) < (hd < 0.04 ? 0.15 : 0.25) ? "ok" : "VERSTOSS");
    }

    /** Periodische Welle über ebenem Grund: läuft sie mit der Geschwindigkeit des Modells und bleibt ihre Höhe? */
    static void welle() {
        double d = 4, T = 7, dx = 1;
        int nx = 600, ny = 4;
        double[] z = new double[nx * ny];
        java.util.Arrays.fill(z, -d);
        Referenz r = new Referenz(nx, ny, dx, dx, true, z, 0);
        r.feld = Wellenfeld.einzeln(0.3, T, 0, d);
        r.zone = 60;
        r.anlauf = 2 * T;
        r.schwammOst = 120;
        double dt = 0.02;
        while (r.zeit < 120) r.schritt(dt);
        // Höhe im Mittelteil über eine Periode
        double[] mx = new double[nx], mn = new double[nx];
        java.util.Arrays.fill(mx, -9);
        java.util.Arrays.fill(mn, 9);
        double t1 = r.zeit + T;
        while (r.zeit < t1) {
            r.schritt(dt);
            for (int i = 0; i < nx; i++) { mx[i] = Math.max(mx[i], r.w[i]); mn[i] = Math.min(mn[i], r.w[i]); }
        }
        double h1 = mx[150] - mn[150], h2 = mx[400] - mn[400];
        System.out.printf("Welle T = %.0f s über %.0f m: Höhe bei 150 m %.3f, bei 400 m %.3f (Soll 0,300)  %s%n", T, d, h1, h2,
                Math.abs(h1 - 0.3) < 0.03 && Math.abs(h2 - 0.3) < 0.03 ? "ok" : "VERSTOSS");
    }
}
