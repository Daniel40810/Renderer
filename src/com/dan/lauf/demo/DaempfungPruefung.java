package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.physics.boussinesq.Referenz;
import com.dan.physics.boussinesq.Wellenfeld;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.dan.core.pruef.Attest.f;

/**
 * Seit WSF60 (Werkbuch Wellenstudio 21/22): Dämpfung der Wellen in der {@link Referenz} (Prozessor, double), alte Rekonstruktion
 * (überall θ = 1,3) gegen die Mischung (4. Ordnung ohne Begrenzer, wo die Dispersion gilt). Prüfsteine D1–D4:
 * <ul>
 * <li>D1 eine kleine Welle (H 0,02 m, Tp 4,5 s, d 2 m, 19 Zellen je Wellenlänge): höchstens 0,5 % der Höhe je Wellenlänge;</li>
 * <li>D2 Seegang wie an der Hanswarft (JONSWAP Hs 0,35 m, Tp 4,5 s, d 2 m): höchstens 2 % je Wellenlänge;</li>
 * <li>D3 brechende Einzelwelle am Hang 1 : 19,85 (H/d 0,3, wie {@link BoussinesqPruefung}): Auflauf ± 3 % von alt, größte Höhe
 * höchstens 1,02 H;</li>
 * <li>D4 Seegang wie Wellen 2 auf Hang 1 : 30 ab 7 m (Hs 2,2 m, Tp 7 s), 300 s: stabil, Stau bei 0,7 m Tiefe ± 0,03 m von alt.</li>
 * </ul>
 * Dazu nur berichtet: Japsand-artig (Hs 0,44 m, Tp 9,6 s, d 0,8 m; WSF61) und Seegang auf Hang 1 : 50 ab 2 m. Alles 1D über
 * flachem Grund (bzw. Hang), Zone, Schwamm, Zeitschritt und Dispersionstiefe wie im Studio (Wellenstudio.dt, dispTiefe 4 dx).
 * Aufruf: {@code java … com.dan.lauf.demo.DaempfungPruefung [--aus <Ordner>]}.
 */
public final class DaempfungPruefung {
    static final Attest A = new Attest("Dämpfung des Boussinesq-Lösers (WSF60)", "Werkbuch Wellenstudio 22");

    public static void main(String[] args) throws Exception {
        Path aus = Path.of("docs", "status", "wellenstudio");
        for (int i = 0; i < args.length; i++) if (args[i].equals("--aus")) aus = Path.of(args[++i]);
        Files.createDirectories(aus);
        long t0 = System.nanoTime();
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(2, Math.min(12, Runtime.getRuntime().availableProcessors())));
        try {
            Future<Ergebnis> d1a = ex.submit(() -> flach(true, true, 0.02, 4.5, 2)), d1n = ex.submit(() -> flach(false, true, 0.02, 4.5, 2));
            Future<Ergebnis> d2a = ex.submit(() -> flach(true, false, 0.35, 4.5, 2)), d2n = ex.submit(() -> flach(false, false, 0.35, 4.5, 2));
            Future<Ergebnis> jaa = ex.submit(() -> flach(true, false, 0.44, 9.6, 0.8)), jan = ex.submit(() -> flach(false, false, 0.44, 9.6, 0.8));
            Future<Ergebnis> d3a = ex.submit(() -> soli(true)), d3n = ex.submit(() -> soli(false));
            Future<Ergebnis> d4a = ex.submit(() -> hang(true, 7, 30, 2.2, 7)), d4n = ex.submit(() -> hang(false, 7, 30, 2.2, 7));
            Future<Ergebnis> h5a = ex.submit(() -> hang(true, 2, 50, 0.35, 4.5)), h5n = ex.submit(() -> hang(false, 2, 50, 0.35, 4.5));

            A.teil("D1: eine kleine Welle, H 0,02 m, Tp 4,5 s, d 2 m");
            Ergebnis a = d1a.get(), n = d1n.get();
            A.info("alt (θ 1,3)", a.text);
            A.info("neu (Mischung)", n.text);
            A.pruefe(n.ok && n.jeLam <= 0.005, "D1 Dämpfung je Wellenlänge, neu", f("%.2f %% (alt %.2f %%)", 100 * n.jeLam, 100 * a.jeLam), "≤ 0,5 %");

            A.teil("D2: Seegang wie an der Hanswarft, Hs 0,35 m, Tp 4,5 s, d 2 m");
            a = d2a.get(); n = d2n.get();
            A.info("alt (θ 1,3)", a.text);
            A.info("neu (Mischung)", n.text);
            A.pruefe(n.ok && n.jeLam <= 0.02, "D2 Dämpfung je Wellenlänge, neu", f("%.2f %% (alt %.2f %%)", 100 * n.jeLam, 100 * a.jeLam), "≤ 2 %");

            A.teil("Japsand-artig (nur berichtet, WSF61): Hs 0,44 m, Tp 9,6 s, d 0,8 m");
            a = jaa.get(); n = jan.get();
            A.info("alt (θ 1,3)", a.text);
            A.info("neu (Mischung)", n.text);

            A.teil("D3: brechende Einzelwelle am Hang 1 : 19,85, H/d 0,3");
            a = d3a.get(); n = d3n.get();
            A.info("alt (θ 1,3)", a.text);
            A.info("neu (Mischung)", n.text);
            A.pruefe(n.ok && Math.abs(n.auflauf / a.auflauf - 1) <= 0.03, "D3 Auflauf, neu gegen alt", f("%.3f gegen %.3f m (%+.1f %%)", n.auflauf, a.auflauf, 100 * (n.auflauf / a.auflauf - 1)), "± 3 %");
            A.pruefe(n.ok && n.hoehe <= 1.02 * 1.2, "D3 größte Höhe, neu", f("%.3f m (alt %.3f m)", n.hoehe, a.hoehe), "≤ 1,02 H = 1,224 m");

            A.teil("D4: Seegang wie Wellen 2 auf Hang 1 : 30 ab 7 m, Hs 2,2 m, Tp 7 s, 300 s");
            a = d4a.get(); n = d4n.get();
            A.info("alt (θ 1,3)", a.text);
            A.info("neu (Mischung)", n.text);
            A.pruefe(n.ok, "D4 stabil über 300 s, neu", n.ok ? "ja" : n.text, "ja");
            A.pruefe(n.ok && a.ok && Math.abs(n.stau - a.stau) <= 0.03, "D4 Stau bei 0,7 m Tiefe, neu gegen alt", f("%+.3f gegen %+.3f m", n.stau, a.stau), "± 0,03 m");

            A.teil("Seegang auf Hang 1 : 50 ab 2 m (nur berichtet), Hs 0,35 m, Tp 4,5 s");
            A.info("alt (θ 1,3)", h5a.get().text);
            A.info("neu (Mischung)", h5n.get().text);
        } catch (Throwable e) {
            A.fehler(e);
        } finally {
            ex.shutdownNow();
        }
        A.info("Dauer der Prüfung", f("%.1f s", (System.nanoTime() - t0) * 1e-9));
        Path pa = A.schreibe(aus.resolve("WSF60_Daempfung.md"), "Dämpfung des Boussinesq-Lösers (WSF60)");
        if (pa != null) System.out.println("\nAttest: " + pa.toAbsolutePath());
        System.out.println(A.pruefsteine() + " Prüfsteine. " + A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    record Ergebnis(boolean ok, String text, double jeLam, double auflauf, double hoehe, double stau) { }

    static double dt(double dx, double d, double hs) { return 0.15 * dx / (Math.sqrt(9.81 * (d + 1.5 * hs)) + 3); }

    /** Flacher Grund 500 m, Zone wie im Studio, Schwamm im Osten 60 m; 300 s, Hs aus 140–300 s je Streifen 32 m, Anpassung 48–368 m. */
    static Ergebnis flach(boolean alt, boolean ein, double hs, double tp, double d) {
        double L = 500, schwamm = 60, dx = 1, dauer = 300, t0 = 140;
        int nx = (int) Math.round(L / dx);
        double[] z = new double[nx];
        java.util.Arrays.fill(z, -d);
        Referenz r = new Referenz(nx, 1, dx, dx, true, z, 0);
        r.rekAlt = alt;
        r.dispTiefe = 4 * dx;
        r.schwammOst = schwamm;
        r.feld = ein ? Wellenfeld.einzeln(hs, tp, 0, d) : Wellenfeld.jonswap(hs, tp, 0, 0, d, 0, 20, 1, 7, r.dispTiefe);
        double lam = 2 * Math.PI / Wellenfeld.wellenzahl(2 * Math.PI / tp, d, r.dispTiefe);
        r.zone = Math.min(0.25 * L, Math.max(30, 1.2 * lam));
        r.anlauf = 2 * tp;
        double h = dt(dx, d, hs);
        double[] s1 = new double[nx], s2 = new double[nx];
        long m = 0;
        while (r.zeit < dauer - 1e-9) {
            r.schritt(h);
            if (!Double.isFinite(r.w[nx / 2]) || Math.abs(r.w[nx / 2]) > 50) return new Ergebnis(false, f("INSTABIL bei %.1f s", r.zeit), 1, 0, 0, 0);
            if (r.zeit >= t0) {
                for (int i = 0; i < nx; i++) { s1[i] += r.w[i]; s2[i] += r.w[i] * r.w[i]; }
                m++;
            }
        }
        List<double[]> pk = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        for (double xm = 48; xm <= 368; xm += 32) {
            double sum = 0;
            int k = 0;
            for (int i = 0; i < nx; i++) {
                double x = (i + 0.5) * dx;
                if (x >= xm - 16 && x < xm + 16) { double mu = s1[i] / m; sum += 4 * Math.sqrt(Math.max(0, s2[i] / m - mu * mu)); k++; }
            }
            pk.add(new double[] {xm, sum / k});
            sb.append(f(" %.0f m %.3f", xm, sum / k));
        }
        double sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (double[] p : pk) { double y = Math.log(p[1]); sx += p[0]; sy += y; sxx += p[0] * p[0]; sxy += p[0] * y; }
        int n = pk.size();
        double al = -(n * sxy - sx * sy) / (n * sxx - sx * sx), jeLam = 1 - Math.exp(-al * lam);
        return new Ergebnis(true, f("λ %.1f m (%.0f Zellen), Zone %.0f m, dt %.4f s: %.2f %% je Wellenlänge | Hs%s", lam, lam / dx, r.zone, h, 100 * jeLam, sb),
                jeLam, 0, 0, 0);
    }

    /** Brechende Einzelwelle am Hang wie BoussinesqPruefung.vergleich1d, 1200 Schritte zu 0,019 s, ohne Reibung. */
    static Ergebnis soli(boolean alt) {
        double d = 4, dx = 1, cot = 19.85, H = 0.3 * d;
        double ks = Math.sqrt(3 * H / (4 * d * d * d)), cs = Math.sqrt(Referenz.G * (H + d));
        double xToe = 30 * d, xLand = xToe + cot * d;
        int nx = (int) Math.ceil((xLand + 0.6 * cot * d) / dx);
        double[] z = new double[nx];
        for (int i = 0; i < nx; i++) { double x = (i + 0.5) * dx; z[i] = x < xToe ? -d : -d + (x - xToe) / cot; }
        Referenz r = new Referenz(nx, 1, dx, dx, true, z, 0);
        r.manning = 0;
        r.rekAlt = alt;
        double x0 = xToe - Math.log(2 * Math.sqrt(20)) / ks;
        for (int i = 0; i < nx; i++) {
            double x = (i + 0.5) * dx, ch = Math.cosh(ks * (x - x0)), eta = H / (ch * ch);
            if (z[i] < -0.5 * d) { r.w[i] = eta; r.P[i] = r.U[i] = cs * eta; }
        }
        double auflauf = -99, hoehe = 0;
        for (int k = 0; k < 1200; k++) {
            r.schritt(0.019);
            for (int i = 0; i < nx; i++) {
                if (!Double.isFinite(r.w[i])) return new Ergebnis(false, f("INSTABIL bei %.1f s", r.zeit), 0, 0, 0, 0);
                if (r.w[i] - z[i] > 0.01) auflauf = Math.max(auflauf, z[i]);
                hoehe = Math.max(hoehe, r.w[i] - Math.max(0, z[i]));
            }
        }
        return new Ergebnis(true, f("Auflauf bis z %+.3f m (%.3f d), größte Höhe %.3f m", auflauf, auflauf / d, hoehe), 0, auflauf, hoehe, 0);
    }

    /** JONSWAP über d0, Hang 1 : cot bis +2 m; 300 s, Hs und Mittelwasser aus 135–300 s an Tiefen d0, 0,25 d0, 0,1 d0. */
    static Ergebnis hang(boolean alt, double d0, double cot, double hs, double tp) {
        double dx = 1, dauer = 300, t0 = 135;
        double lam = 2 * Math.PI / Wellenfeld.wellenzahl(2 * Math.PI / tp, d0, 4 * dx);
        double zone = Math.max(30, 1.2 * lam), xToe = zone + 100, xLand = xToe + cot * (d0 + 2);
        int nx = (int) Math.ceil(xLand / dx);
        double[] z = new double[nx];
        for (int i = 0; i < nx; i++) { double x = (i + 0.5) * dx; z[i] = x < xToe ? -d0 : -d0 + (x - xToe) / cot; }
        Referenz r = new Referenz(nx, 1, dx, dx, true, z, 0);
        r.rekAlt = alt;
        r.dispTiefe = 4 * dx;
        r.feld = Wellenfeld.jonswap(hs, tp, 0, 0, d0, 0, 20, 1, 7, r.dispTiefe);
        r.zone = zone;
        r.anlauf = 2 * tp;
        double h = dt(dx, d0, hs);
        double[] s1 = new double[nx], s2 = new double[nx];
        long m = 0;
        double auflauf = -99, hoehe = 0;
        while (r.zeit < dauer - 1e-9) {
            r.schritt(h);
            for (int i = 0; i < nx; i++) {
                if (!Double.isFinite(r.w[i]) || Math.abs(r.w[i]) > 20)
                    return new Ergebnis(false, f("INSTABIL bei %.1f s, x = %.0f m", r.zeit, (i + 0.5) * dx), 0, 0, 0, 0);
            }
            if (r.zeit >= t0) {
                for (int i = 0; i < nx; i++) {
                    s1[i] += r.w[i];
                    s2[i] += r.w[i] * r.w[i];
                    if (r.w[i] - z[i] > 0.01) auflauf = Math.max(auflauf, z[i]);
                    hoehe = Math.max(hoehe, r.w[i] - Math.max(0, z[i]));
                }
                m++;
            }
        }
        StringBuilder sb = new StringBuilder();
        double stau = 0;
        double[] tiefen = {d0, 0.5 * d0, 0.25 * d0, 0.1 * d0};
        for (double t : tiefen) {
            int i = -1;
            for (int k = 0; k < nx; k++) if (-z[k] <= t) { i = k; break; }
            if (t == d0) i = (int) ((zone + 50) / dx);
            double mu = s1[i] / m, hsi = 4 * Math.sqrt(Math.max(0, s2[i] / m - mu * mu));
            sb.append(f(" | %.2f m tief: Hs %.3f, Mittelwasser %+.3f", -z[i], hsi, mu));
            if (t == 0.1 * d0) stau = mu;
        }
        return new Ergebnis(true, f("Auflauf bis z %+.2f m, größte Höhe über Grund bzw. Spiegel %.2f m%s", auflauf, hoehe, sb), 0, auflauf, hoehe, stau);
    }
}
