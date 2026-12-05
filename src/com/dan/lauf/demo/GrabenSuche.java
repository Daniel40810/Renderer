package com.dan.lauf.demo;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.physics.boussinesq.Referenz;
import com.dan.physics.boussinesq.Wellenfeld;
import com.dan.physics.boussinesq.gpu.Loeser;
import com.dan.render.wellenstudio.Ort;

/**
 * Suche nach dem Graben in Wellen 2 (Werkbuch Wellenstudio 5, B22): Am Ende der Erzeugungszone fällt bei Hs 2,2 m, Tp 8 s,
 * s 25 auf der GPU mit 0,5 m ein Streifen in 4,9 m Wasser trocken. Teil 1: der Löser auf der Karte allein auf dem Strand des
 * Studios (768 × 512 zu 0,5 m), wie im Studio eingestellt, mit Abwandlungen (Hs, Spreizung, Gitter); alle 10 s die kleinste
 * Wassertiefe im Band ± 8 m um das Ende der Zone, ihr Ort und die Zahl trockener Zellen dort. Teil 2: Karte und Referenz
 * (CPU) im Gleichschritt auf 768 × 128 zu 0,5 m, alle 5 s die größte Abweichung und die kleinste Tiefe am Zonenende beider.
 * Teil 3 (seit WS3k): Arten der Relaxation (nur w; Stärke je Zeit; U, V halb) und eine breitere Zone. Teil 4 (WS3m): nur den
 * schwingenden Teil relaxieren, 300 s. Teil 5 (WS3n): Kreuzglieder aus oder begrenzt. Teil 6 (WS3o): Tiefe in der Dispersion
 * begrenzt. Teil 7 (WS3p): Shapiro-Filter 4. Ordnung. Teil 8 (WS3p): Dispersion bis 2,5 m mit voller Prüfung (ungültige Zellen,
 * größter Ausschlag). Teil 9 (WS3q): wie im Studio, das Ziel der Zone in derselben Dispersion. Aufruf: GrabenSuche [Ziffern
 * der Teile, etwa 87].
 */
public final class GrabenSuche {
    private GrabenSuche() {}

    public static void main(String[] args) throws Exception {
        String teil = args.length > 0 ? args[0] : "12";
        try (Geraet g = new Geraet()) {
            Konto konto = g.konto("GrabenSuche", 2L << 30);
            if (teil.contains("1")) {
                allein(g, konto, "Wellen 2 wie im Studio", 768, 512, 0.5, 2.2, 8, 25, 120);
                allein(g, konto, "Wellen 2 ohne Spreizung (s = 0)", 768, 512, 0.5, 2.2, 8, 0, 120);
                allein(g, konto, "Wellen 2 mit Hs 1,6 m", 768, 512, 0.5, 1.6, 8, 25, 120);
                allein(g, konto, "Wellen 2 mit 1 m Gitter (384 × 256)", 384, 256, 1.0, 2.2, 8, 25, 120);
                allein(g, konto, "Wellen 2 schmal (768 × 128)", 768, 128, 0.5, 2.2, 8, 25, 120);
            }
            if (teil.contains("2")) gleichschritt(g, konto, 768, 128, 0.5, 2.2, 8, 25, 90);
            if (teil.contains("B")) {   // seit WS3s: wie im Studio (4 dx, Ziel passend), Wellen 1 über 300 s
                dispT = 2.0;
                allein(g, konto, "Wellen 1, Dispersion bis 2,0 m, Ziel passend, 300 s", 768, 512, 0.5, 1.6, 7, 40, 300);
                dispT = 0;
            }
            if (teil.contains("A")) {   // seit WS3r: in WS3q brach Wellen 2 mit passendem Ziel kurz vor 300 s; 420 s, drei Fassungen
                dispT = 2.5;
                allein(g, konto, "Wellen 2, Dispersion bis 2,5 m, Ziel passend, 420 s", 768, 512, 0.5, 2.2, 8, 25, 420);
                zielPassend = false;
                allein(g, konto, "Wellen 2, Dispersion bis 2,5 m, Ziel wie WS3p, 420 s", 768, 512, 0.5, 2.2, 8, 25, 420);
                zielPassend = true;
                dispT = 2.0;
                allein(g, konto, "Wellen 2, Dispersion bis 2,0 m, Ziel passend, 420 s", 768, 512, 0.5, 2.2, 8, 25, 420);
                dispT = 0;
            }
            if (teil.contains("9")) {   // seit WS3q: wie im Studio, Dispersion bis 5 dx und das Ziel der Zone in derselben Dispersion
                dispT = 2.5;
                allein(g, konto, "Wellen 2, Dispersion bis 2,5 m, Ziel passend, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                allein(g, konto, "Wellen 1, Dispersion bis 2,5 m, Ziel passend, 300 s", 768, 512, 0.5, 1.6, 7, 40, 300);
                dispT = 0;
            }
            if (teil.contains("8")) {   // seit WS3p: Dispersion bis 2,5 m (in WS3o hielt Wellen 2 damit 300 s), mit voller Prüfung
                dispT = 2.5;
                allein(g, konto, "Wellen 2, Dispersion bis 2,5 m, mittelfrei, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                allein(g, konto, "Wellen 1, Dispersion bis 2,5 m, mittelfrei, 300 s", 768, 512, 0.5, 1.6, 7, 40, 300);
                mittelfrei = false;
                allein(g, konto, "Wellen 2, Dispersion bis 2,5 m, Relaxation wie früher, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                mittelfrei = true;
                dispT = 0;
            }
            if (teil.contains("7")) {   // seit WS3p: Shapiro-Filter 4. Ordnung alle 25 Schritte gegen Gitterrauschen
                filter = 25;
                allein(g, konto, "Wellen 2, Filter, mittelfrei, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                allein(g, konto, "Wellen 1, Filter, mittelfrei, 300 s", 768, 512, 0.5, 1.6, 7, 40, 300);
                filter = 10;
                allein(g, konto, "Wellen 2, Filter alle 10 Schritte, mittelfrei, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                filter = 0;
            }
            if (teil.contains("6")) {   // seit WS3o: Tiefe in der Dispersion begrenzt (explizite d³-Glieder wachsen mit (d/dx)³)
                dispT = 3.0;
                allein(g, konto, "Wellen 2, Dispersion bis 3 m Tiefe, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                allein(g, konto, "Wellen 1, Dispersion bis 3 m Tiefe, 300 s", 768, 512, 0.5, 1.6, 7, 40, 300);
                dispT = 2.5;
                allein(g, konto, "Wellen 2, Dispersion bis 2,5 m Tiefe, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                dispT = 0;
            }
            if (teil.contains("5")) {   // seit WS3n: Kreuzglieder der Dispersion (Kopplung wächst mit (d/dx)²)
                alleinK(g, konto, "Wellen 2, Kreuzglieder aus, 300 s", 2, 300);
                alleinK(g, konto, "Wellen 2, Kreuzglieder mit Tiefe ≤ 5 dx, 300 s", 1, 300);
                kreuz = 1;
                allein(g, konto, "Wellen 1 (Hs 1,6, Tp 7, s 40), Kreuzglieder mit Tiefe ≤ 5 dx, 300 s", 768, 512, 0.5, 1.6, 7, 40, 300);
                kreuz = 0;
            }
            if (teil.contains("4")) {   // seit WS3m: nur der schwingende Teil relaxiert, Zone 1,2 λ, 300 s
                allein(g, konto, "Wellen 2 wie im Studio, mittelfrei, 300 s", 768, 512, 0.5, 2.2, 8, 25, 300);
                allein(g, konto, "Wellen 2 schmal, mittelfrei, 300 s", 768, 128, 0.5, 2.2, 8, 25, 300);
                allein(g, konto, "Wellen 1 (Hs 1,6, Tp 7, s 40), mittelfrei, 300 s", 768, 512, 0.5, 1.6, 7, 40, 300);
            }
            if (teil.contains("3")) {   // seit WS3k: Arten der Relaxation, Zone breiter
                allein(g, konto, "Wellen 2, Relaxation nur w", 768, 512, 0.5, 2.2, 8, 25, 120, 1, 1.0);
                allein(g, konto, "Wellen 2, Relaxation je Zeit wie dt 0,012 s", 768, 512, 0.5, 2.2, 8, 25, 120, 2, 1.0);
                allein(g, konto, "Wellen 2, U und V halb", 768, 512, 0.5, 2.2, 8, 25, 120, 3, 1.0);
                allein(g, konto, "Wellen 2, Zone 1,5-fach", 768, 512, 0.5, 2.2, 8, 25, 120, 0, 1.5);
            }
        }
    }

    static Wellenfeld feld(Ort o, double hs, double tp, double s) {
        double d = Math.max(1, o.tiefeRand(0));
        return Wellenfeld.jonswap(hs, tp, 0, s, d, o.ny * o.dy, 20, s > 0 ? 7 : 1, 1, zielPassend ? dispT : 0);   // seit WS3q mit dispT
    }

    static double zone(Ort o, double tp) {
        double d = Math.max(1, o.tiefeRand(0));
        double lam = 2 * Math.PI / Wellenfeld.wellenzahl(2 * Math.PI / tp, d, zielPassend ? dispT : 0);
        return Math.min(0.25 * o.nx * o.dx, Math.max(30, 1.2 * lam));
    }

    /** Kleinste Tiefe im Band ± 8 m um x0, ihr x, Zahl trockener Zellen im Band. */
    static double[] band(float[] w, float[] z, int nx, int ny, double dx, double x0) {
        double min = 1e9, xm = 0;
        int trocken = 0;
        for (int i = 0; i < nx; i++) {
            double x = (i + 0.5) * dx;
            if (x < x0 - 8 || x > x0 + 8) continue;
            for (int j = 0; j < ny; j++) {
                int c = j * nx + i;
                double h = w[c] - z[c];
                if (h < min) { min = h; xm = x; }
                if (h < 1e-3) trocken++;
            }
        }
        // seit WS3p: im ganzen Gitter ungültige Zellen und der größte Ausschlag |w| der nassen Zellen (ob die Lösung hält)
        int nan = 0;
        double amax = 0, xa = 0, ya = 0;
        for (int c = 0; c < w.length; c++) {
            if (!Float.isFinite(w[c])) { nan++; continue; }
            if (w[c] - z[c] > 0.05 && Math.abs(w[c]) > amax) { amax = Math.abs(w[c]); xa = (c % nx + 0.5) * dx; ya = (c / nx + 0.5) * dx; }
        }
        return new double[] {min, xm, trocken, nan, amax, xa, ya};
    }

    static int kreuz = 0;
    static double dispT = 0;
    static int filter = 0;
    /** Ziel der Zone in der Dispersion mit dispT (seit WS3q); false wie WS3p (dazu relaxArt 4 auf der Karte). */
    static boolean zielPassend = true;
    static boolean mittelfrei = true;

    static void alleinK(Geraet g, Konto konto, String name, int k, double dauer) {
        kreuz = k;
        allein(g, konto, name, 768, 512, 0.5, 2.2, 8, 25, dauer);
        kreuz = 0;
    }

    static void allein(Geraet g, Konto konto, String name, int nx, int ny, double dx, double hs, double tp, double s, double dauer) {
        allein(g, konto, name, nx, ny, dx, hs, tp, s, dauer, 0, 1.0);
    }

    static void allein(Geraet g, Konto konto, String name, int nx, int ny, double dx, double hs, double tp, double s, double dauer, int art, double zf) {
        Ort o = Ort.gerade(nx, ny, dx, 0.0, 7.0, 465_400, 6_048_800, 90);
        try (Loeser l = new Loeser(g, konto, nx, ny, dx, dx, true, o.z, 0)) {
            l.schwammY = 0;
            l.feld = feld(o, hs, tp, s);
            l.zone = Math.min(0.25 * nx * dx * zf, zone(o, tp) * zf);
            l.anlauf = 2 * tp;
            l.relaxArt = zielPassend ? art : 4;
            l.kreuz = kreuz;
            l.dispTiefe = dispT;
            l.filterAlle = filter;
            l.mittelfrei = mittelfrei;
            double dt = l.dtFuer(0.15, Math.max(1, o.tiefeRand(0)) + 1.5 * hs, 3);
            long t0 = System.nanoTime();
            StringBuilder zeile = new StringBuilder();
            double naechste = dauer > 150 ? 30 : 10;
            while (l.zeit < dauer - 1e-9) {
                Ablauf ab = new Ablauf(g);
                l.schritte(ab, Loeser.SCHRITTE_MAX, dt);
                g.rechnen.einmal(c -> ab.aufnehmen(c, null));
                if (l.zeit >= naechste - 1e-9) {
                    naechste += dauer > 150 ? 30 : 10;
                    double[] b = band(l.feld(Loeser.F_W), l.feld(Loeser.F_Z), nx, ny, dx, l.zone);
                    zeile.append(String.format(java.util.Locale.GERMANY, " %.0fs:%.2f@%.1f/%d|NaN %d|max %.1f@%.0f,%.0f", l.zeit, b[0], b[1], (int) b[2],
                            (int) b[3], b[4], b[5], b[6]));
                }
            }
            System.out.printf("%s: Zone %.1f m, dt %.4f s, %d Komponenten, %.0f s Rechnung. Kleinste Tiefe am Zonenende (Zeit: Tiefe@x/trocken|ungültige Zellen|größter Ausschlag m@x,y):%s%n",
                    name, l.zone, dt, l.feld.a.length, (System.nanoTime() - t0) * 1e-9, zeile);
        }
    }

    static void gleichschritt(Geraet g, Konto konto, int nx, int ny, double dx, double hs, double tp, double s, double dauer) {
        Ort o = Ort.gerade(nx, ny, dx, 0.0, 7.0, 465_400, 6_048_800, 90);
        double[] z = new double[nx * ny];
        for (int c = 0; c < z.length; c++) z[c] = o.z[c];
        Wellenfeld f = feld(o, hs, tp, s);
        Referenz r = new Referenz(nx, ny, dx, dx, true, z, 0);
        r.feld = f;
        r.zone = zone(o, tp);
        r.anlauf = 2 * tp;
        r.schwammY = 0;
        try (Loeser l = new Loeser(g, konto, nx, ny, dx, dx, true, o.z, 0)) {
            l.schwammY = 0;
            l.feld = f;
            l.zone = r.zone;
            l.anlauf = r.anlauf;
            double dt = l.dtFuer(0.15, Math.max(1, o.tiefeRand(0)) + 1.5 * hs, 3);
            long t0 = System.nanoTime();
            System.out.printf("Gleichschritt Karte gegen Referenz, %d × %d zu %.1f m, Hs %.1f, Tp %.0f, s %.0f, Zone %.1f m, dt %.4f s, %d Komponenten (schräg %d)%n",
                    nx, ny, dx, hs, tp, s, r.zone, dt, f.a.length, java.util.Arrays.stream(f.ky).filter(k -> Math.abs(k) > 1e-9).count());
            float[] zf = o.z;
            double naechste = 5;
            int k = 0;
            while (l.zeit < dauer - 1e-9) {
                Ablauf ab = new Ablauf(g);
                l.schritte(ab, Loeser.SCHRITTE_MAX, dt);
                g.rechnen.einmal(c -> ab.aufnehmen(c, null));
                for (int q = 0; q < Loeser.SCHRITTE_MAX; q++) r.schritt(dt);
                k += Loeser.SCHRITTE_MAX;
                if (l.zeit >= naechste - 1e-9) {
                    naechste += 5;
                    float[] w = l.feld(Loeser.F_W);
                    float[] wr = new float[w.length];
                    double m = 0;
                    int cm = 0;
                    for (int c = 0; c < w.length; c++) {
                        wr[c] = (float) r.w[c];
                        double dd = Math.abs(w[c] - r.w[c]);
                        if (dd > m || Double.isNaN(dd)) { m = dd; cm = c; }
                    }
                    double[] bk = band(w, zf, nx, ny, dx, l.zone), br = band(wr, zf, nx, ny, dx, r.zone);
                    System.out.printf(java.util.Locale.GERMANY, "  t %5.1f s (%d Schritte, %.0f s): Abweichung %.4f m bei x %.1f m; Zonenende Karte %.2f m@%.1f/%d, Referenz %.2f m@%.1f/%d%n",
                            l.zeit, k, (System.nanoTime() - t0) * 1e-9, m, (cm % nx + 0.5) * dx, bk[0], bk[1], (int) bk[2], br[0], br[1], (int) br[2]);
                }
            }
        }
    }
}
