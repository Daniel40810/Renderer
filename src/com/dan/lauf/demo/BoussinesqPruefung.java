package com.dan.lauf.demo;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.physics.boussinesq.Referenz;
import com.dan.physics.boussinesq.Wellenfeld;
import com.dan.physics.boussinesq.gpu.Loeser;

/**
 * Prüfung des Lösers auf der Karte gegen die Referenz (Wellenstudio WS2): Einzelwelle am Hang (brechend) und
 * Seegang über einem Strand in 2D, dazu die Zeit je Schritt auf 512 × 512 Zellen.
 */
public final class BoussinesqPruefung {
    public static void main(String[] args) {
        try (Geraet g = new Geraet()) {
            Konto konto = g.konto("Boussinesq", 1L << 30);
            vergleich1d(g, konto);
            vergleich2d(g, konto);
            leistung(g, konto, args.length > 0 ? Integer.parseInt(args[0]) : 512);
        }
    }

    static void vergleich1d(Geraet g, Konto konto) {
        double d = 4, dx = 1, cot = 19.85, H = 0.3 * d;
        double ks = Math.sqrt(3 * H / (4 * d * d * d)), cs = Math.sqrt(Referenz.G * (H + d));
        double xToe = 30 * d, xLand = xToe + cot * d;
        int nx = (int) Math.ceil((xLand + 0.6 * cot * d) / dx), ny = 4;
        float[] zf = new float[nx * ny];
        double[] z = new double[nx * ny];
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
            double x = (i + 0.5) * dx;
            z[j * nx + i] = x < xToe ? -d : -d + (x - xToe) / cot;
            zf[j * nx + i] = (float) z[j * nx + i];
        }
        Referenz r = new Referenz(nx, ny, dx, dx, true, z, 0);
        r.manning = 0;
        double x0 = xToe - Math.log(2 * Math.sqrt(20)) / ks;
        float[] w0 = new float[nx * ny], p0 = new float[nx * ny];
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
            int c = j * nx + i;
            double x = (i + 0.5) * dx, ch = Math.cosh(ks * (x - x0)), eta = H / (ch * ch);
            if (z[c] < -0.5 * d) {
                r.w[c] = eta;
                r.P[c] = r.U[c] = cs * eta;
                w0[c] = (float) eta;
                p0[c] = (float) (cs * eta);
            }
            if (!(z[c] < -0.5 * d)) w0[c] = (float) Math.max(0, z[c]);
        }
        try (Loeser l = new Loeser(g, konto, nx, ny, dx, dx, true, zf, 0)) {
            l.manning = 0;
            float[] a = l.zustand.floats(Loeser.NF * l.n);
            int n = l.n;
            for (int c = 0; c < n; c++) {
                a[Loeser.F_W * n + c] = w0[c];
                a[Loeser.F_P * n + c] = p0[c];
                a[Loeser.F_U * n + c] = p0[c];
            }
            l.zustand.schreibe(a);
            double dt = 0.019;
            int schritte = 1200;
            long t0 = System.nanoTime();
            for (int k = 0; k < schritte; k += 8) {
                Ablauf ab = new Ablauf(g);
                l.schritte(ab, 8, dt);
                g.rechnen.einmal(c -> ab.aufnehmen(c, null));
            }
            double ms = (System.nanoTime() - t0) * 1e-6;
            for (int k = 0; k < schritte; k++) r.schritt(dt);
            float[] w = l.feld(Loeser.F_W);
            double m = 0, rm = 0;
            int im = 0;
            for (int c = 0; c < nx; c++) {
                double e = Math.abs(w[c] - r.w[c]);
                if (e > m) { m = e; im = c; }
                rm = Math.max(rm, Math.abs(r.w[c] - Math.max(0, z[c])));
            }
            System.out.printf("1D brechende Einzelwelle, %d Schritte (%.1f s Modellzeit): größte Abweichung Karte gegen Referenz %.4f m bei x = %d m (Welle bis %.2f m), %.1f ms  %s%n",
                    schritte, schritte * dt, m, im, rm, ms, m < 0.02 * rm + 0.005 ? "ok" : "VERSTOSS");
        }
    }

    static void vergleich2d(Geraet g, Konto konto) {
        int nx = 160, ny = 64;
        double dx = 1;
        float[] zf = new float[nx * ny];
        double[] z = new double[nx * ny];
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
            double x = i + 0.5, y = j + 0.5;
            double zz = -4 + Math.max(0, x - 50) / 22 + 0.4 * Math.sin(y / ny * 2 * Math.PI) * Math.exp(-Math.pow((x - 100) / 15, 2));
            z[j * nx + i] = zz;
            zf[j * nx + i] = (float) zz;
        }
        Wellenfeld f = Wellenfeld.jonswap(1.0, 6, 15, 10, 4, ny * dx, 8, 5, 7);
        Referenz r = new Referenz(nx, ny, dx, dx, true, z, 0);
        r.feld = f;
        r.zone = 30;
        r.anlauf = 10;
        try (Loeser l = new Loeser(g, konto, nx, ny, dx, dx, true, zf, 0)) {
            l.feld = f;
            l.zone = 30;
            l.anlauf = 10;
            double dt = 0.02;
            int schritte = 1500;
            for (int k = 0; k < schritte; k += 10) {
                Ablauf ab = new Ablauf(g);
                l.schritte(ab, 10, dt);
                g.rechnen.einmal(c -> ab.aufnehmen(c, null));
            }
            for (int k = 0; k < schritte; k++) r.schritt(dt);
            float[] w = l.feld(Loeser.F_W), st = l.feld(Loeser.F_ST);
            double m = 0, rm = 0, sb = 0, sr = 0;
            for (int c = 0; c < nx * ny; c++) {
                m = Math.max(m, Math.abs(w[c] - r.w[c]));
                rm = Math.max(rm, Math.abs(r.w[c] - Math.max(0, z[c])));
                sb += st[c];
                sr += r.staerke[c];
            }
            System.out.printf("2D Seegang Hs 1 m über Strand, %d Schritte: größte Abweichung %.4f m (Wasserspiegel bis %.2f m), Brechen Summe Karte %.1f, Referenz %.1f  %s%n",
                    schritte, m, rm, sb, sr, m < 0.05 * rm + 0.01 ? "ok" : "VERSTOSS (nach 30 s läuft float auseinander?)");
        }
    }

    static void leistung(Geraet g, Konto konto, int nn) {
        int nx = nn, ny = nn;
        float[] z = new float[nx * ny];
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) z[j * nx + i] = (float) (-5 + Math.max(0, i - 0.4 * nx) / 40.0);
        try (Loeser l = new Loeser(g, konto, nx, ny, 1, 1, true, z, 0)) {
            l.feld = Wellenfeld.jonswap(1.5, 7, 10, 10, 5, ny, 16, 7, 3);
            l.zone = 50;
            int k = 8;
            for (int w = 0; w < 2; w++) {
                long t0 = System.nanoTime();
                Ablauf ab = new Ablauf(g);
                l.schritte(ab, k, 0.02);
                g.rechnen.einmal(c -> ab.aufnehmen(c, null));
                double ms = (System.nanoTime() - t0) * 1e-6;
                if (w == 1) System.out.printf("Leistung %d × %d: %.2f ms je Schritt (%s)%n", nx, ny, ms / k, g.toString());
            }
        }
    }
}
