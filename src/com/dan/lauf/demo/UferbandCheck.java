package com.dan.lauf.demo;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Uferband;
import com.dan.lauf.Archivquelle;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.lauf.Uferfeld;
import com.dan.physics.swash.Swash;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung von S10b (Seegang Werkbuch 119): das Uferband.
 * <ul>
 * <li>Teil 1 (ohne Gebiet): die Formeln – Höhen nach Rayleigh und R₂ (2 % der Ereignisse über Stockdon), Teilnahme
 * der Klassen, Stockdon/EurOtop stetig; die Zunge gegen den Löser physics.swash (Shen und Meyer: Auflauf, Dauer,
 * Spitze nach Ritter); das Auge ändert nichts (Phase in double zerlegt); Hülle und Glanz stetig in der Zeit; Brandung.</li>
 * <li>Teil 2 (ohne Gebiet): das Feld (lauf.Uferfeld) in einer Testwelt: ebener Strand, hoher und niedriger Deich mit
 * Polder dahinter, Lee; Neigung, Normale, Ruhewasser, Sperre, Dauer.</li>
 * <li>Teil 3 (Karte): uferband.glsl (über uferprobe.comp) gegen core.szene.Uferband im Feld der Testwelt.</li>
 * <li>Teil 4 (--szenen): im Bild, „Ruhiger Tag“ mit Wind aus West: aus gegen an bei Windstille bitgleich, Ufer im Luv
 * (flach und steil) und im Lee gesucht, Bilder (docs/status/S10b_*.png), Kosten in 1080p.</li>
 * </ul>
 * <pre>UferbandCheck [--teil 1,2,3,4] [--szenen …\Hooge.szenen] [--wind 8]</pre>
 * Attest docs/status/S10b_Uferband.md (nur mit allen Teilen).
 */
public final class UferbandCheck {
    static int steine, verstoesse;
    static final List<String> zeilen = new ArrayList<>();
    static final double G = 9.81;

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", teile = "1,2,3,4";
        double wind = 8;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
            if (args[i].equals("--teil") && i + 1 < args.length) teile = args[++i];
            if (args[i].equals("--wind") && i + 1 < args.length) wind = Double.parseDouble(args[++i]);
        }
        long n0 = System.nanoTime();
        new File("docs/status").mkdirs();
        System.out.println("UferbandCheck – S10b, Uferband " + Uferband.VERSION + ", Uferfeld " + Uferfeld.VERSION);
        if (teile.contains("1")) teil1();
        if (teile.contains("2")) teil2();
        if (teile.contains("3")) teil3();
        if (teile.contains("4")) teil4(Szenen.lies(new File(datei)), wind);
        String schluss = String.format(Locale.GERMAN, "%d Prüfsteine, %s. Laufzeit %.0f s.", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.out.println();
        System.out.println(schluss);
        if (teile.equals("1,2,3,4")) {
            StringBuilder sb = new StringBuilder("# S10b Uferband – Attest\n\n").append(Instant.now()).append("\n\n```\n");
            for (String z : zeilen) sb.append(z).append('\n');
            sb.append("```\n\n").append(schluss).append('\n');
            java.nio.file.Files.writeString(new File("docs/status/S10b_Uferband.md").toPath(), sb.toString(), StandardCharsets.UTF_8);
        }
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ Teil 1: Formeln

    static void teil1() {
        kopf("Teil 1 – Formeln");
        // Rayleigh und R₂: reine Klasse (Tp genau T_5), alle Ereignisse eines Glieds und zwischen zwei Gliedern
        int c = 5;
        double T = Uferband.periode(c), l0 = G * T * T / (2 * Math.PI), hs = 0.5, tb = 0.05, r2 = Uferband.r2(hs, l0, tb);
        for (double fs : new double[] {0, 0.5}) {
            int n = 0, ueber = 0;
            double[] h = new double[40000];
            for (int j = 0; j < 4; j++)
                for (int m = 0; m < 10000; m++) {
                    double H = Uferband.hoehe(m, 1000 + 7 * j, fs, c, 1, hs);
                    h[n++] = H;
                    if (Uferband.C_R * r2 * Math.sqrt(H / hs) > r2) ueber++;
                }
            Arrays.sort(h);
            double s3 = 0, s2 = 0;
            for (int i = 0; i < n; i++) s2 += h[i] * h[i];
            for (int i = n - n / 3; i < n; i++) s3 += h[i];
            double h13 = s3 / (n / 3), hrms = Math.sqrt(s2 / n), anteil = (double) ueber / n;
            pruefe(Math.abs(h13 / hs - 1) <= 0.03 && Math.abs(hrms / hs - Math.sqrt(0.5)) <= 0.02, f("Höhen nach Rayleigh (Glied, Anteil %.1f): H₁/₃/Hs und H_rms/Hs", fs),
                    f("%.3f, %.3f (%d Ereignisse)", h13 / hs, hrms / hs, n), "1 ± 0,03; 0,707 ± 0,02");
            pruefe(Math.abs(anteil - 0.02) <= 0.003, f("Auflauf: Anteil der Ereignisse über R₂ (Anteil %.1f; R₂ = %.3f m bei Hs %.1f m, T %.2f s, 1:%.0f)", fs, r2, hs, T, 1 / tb),
                    f("%.2f %%", 100 * anteil), "2 ± 0,3 %");
        }
        // Teilnahme bei Gewicht 0,5: rund die Hälfte der Ereignisse
        double sa = 0;
        for (int m = 0; m < 20000; m++) sa += Uferband.glied(m, 42, 3, 0.5)[2];
        pruefe(Math.abs(sa / 20000 - 0.5) <= 0.02, "Klassen: mittlere Teilnahme bei Gewicht 0,5", f("%.3f", sa / 20000), "0,5 ± 0,02");
        // R₂: flach Stockdon genau, steil EurOtop, dazwischen stetig
        boolean gleich = true;
        for (double b : new double[] {0.005, 0.02, 0.05, 0.08}) gleich &= Uferband.r2(0.6, 25, b) == Uferband.stockdon(0.6, 25, b);
        double sprung = 0;
        for (double b = 0.001; b < 1.0; b += 0.001) sprung = Math.max(sprung, Math.abs(Uferband.r2(0.6, 25, b + 0.001) / Uferband.r2(0.6, 25, b) - 1));
        pruefe(gleich && sprung < 0.02, "R₂: bis tan β 0,08 Stockdon (2006) genau; größter Schritt je 0,001 in tan β", f("%s, %.2f %%; 1:3 %.2f m, 1:20 %.2f m, 1:50 %.2f m (Hs 0,6, L₀ 25 m)",
                gleich ? "genau" : "verschieden", 100 * sprung, Uferband.r2(0.6, 25, 1 / 3.0), Uferband.r2(0.6, 25, 0.05), Uferband.r2(0.6, 25, 0.02)), "genau; < 2 %");
        zunge();
        // Das Auge ändert nichts: dieselben Orte in der Welt mit zwei Augen
        Uferband.Feld fe = strand(0.04, false, 0, 0.6, 4.0, false);
        double[][] augen = {{fe.ost + 3.25, fe.nord - 7.5}, {fe.ost + 1234.5, fe.nord - 777.25}};
        double maxD = 0;
        int punkte = 0, abweich = 0;
        for (double t : new double[] {1000.0, 1000.37, 86400 * 365.25 * 40 + 12.3}) {
            Uferband.Kopf ka = fe.kopf(augen[0][0], augen[0][1], t, 5, 0), kb = fe.kopf(augen[1][0], augen[1][1], t, 5, 0);
            for (int i = 0; i < 400; i++) {
                double[] w = strandOrt(fe, i, 400);
                double[] a = Uferband.land(ka, w[0] - augen[0][0], w[1] - augen[0][1], w[2]);
                double[] b = Uferband.land(kb, w[0] - augen[1][0], w[1] - augen[1][1], w[2]);
                if (a == null && b == null) continue;
                punkte++;
                if (a == null || b == null) { abweich++; continue; }
                double d = 0;
                for (int k = 0; k < a.length; k++) d = Math.max(d, Math.abs(a[k] - b[k]));
                if (d > 1e-6) abweich++;
                maxD = Math.max(maxD, d);
            }
        }
        pruefe(punkte > 300 && abweich <= punkte / 200, "Zustandslos: zwei Augen (1,4 km auseinander) geben am selben Ort dasselbe (drei Zeiten)", f("%d von %d Orten anders (> 1e-6), größter Unterschied %.1e", abweich, punkte, maxD), "≤ 0,5 %");
        // Stetig in der Zeit: Hülle, Glanz, Nässe
        double dH = 0, dG = 0, bedeckt = 0, n = 0;
        for (int i = 0; i < 40; i++) {
            double[] w = strandOrt(fe, i * 10 + 5, 400);
            double[] alt = null;
            for (double t = 500; t < 620; t += 0.02) {
                Uferband.Kopf k = fe.kopf(fe.ost, fe.nord, t, 5, 0);
                double[] a = Uferband.land(k, w[0] - fe.ost, w[1] - fe.nord, w[2]);
                if (a == null) continue;
                n++;
                if (a[0] > 0) bedeckt++;
                if (alt != null) {
                    dH = Math.max(dH, Math.abs(a[6] - alt[6]));
                    if (a[0] == 0 && alt[0] == 0) dG = Math.max(dG, Math.abs(a[2] - alt[2]));   // bedeckt springt er auf 1 (Wasser kommt an)
                }
                alt = a;
            }
        }
        pruefe(dH <= 0.25 && dG <= 0.05 && bedeckt > 0, "Stetig je 0,02 s an 40 Orten über 120 s: Hülle (m), Glanz auf dem Trockenen", f("%.3f m, %.3f; bedeckt %.1f %% der Zeit", dH, dG, 100 * bedeckt / Math.max(1, n)), "≤ 0,25 m; ≤ 0,05");
        // Brandung: an der Linie ersetzt das Band die Statistik, draußen nicht; Walzen kommen je Periode
        Uferband.Kopf k = fe.kopf(fe.ost, fe.nord, 2000, 5, 0);
        double[] nah = strandOrtTiefe(fe, 0.15), weit = strandOrtTiefe(fe, 3.0);
        double gNah = 0, gWeit = 0, schaumZeit = 0, maxWeit = 0, m = 0;
        for (double t = 2000; t < 2120; t += 0.05) {
            Uferband.Kopf kt = fe.kopf(fe.ost, fe.nord, t, 5, 0);
            double[] a = Uferband.surf(kt, nah[0] - fe.ost, nah[1] - fe.nord, 0.15), b = Uferband.surf(kt, weit[0] - fe.ost, weit[1] - fe.nord, 3.0);
            m++;
            if (a != null) { gNah = Math.max(gNah, a[1]); if (a[0] > 0.5) schaumZeit++; }
            if (b != null) { gWeit = Math.max(gWeit, b[1]); maxWeit = Math.max(maxWeit, b[0]); }
        }
        pruefe(gNah > 0.9 && gWeit == 0 && maxWeit == 0 && schaumZeit > 0, "Brandung: Gewicht an der Linie (0,15 m) und in 3 m Tiefe; Schaum in 3 m",
                f("%.2f, %.2f; %.2f; frischer Schaum in 0,15 m %.0f %% der Zeit", gNah, gWeit, maxWeit, 100 * schaumZeit / m), "> 0,9, 0, 0");
        if (k == null) throw new IllegalStateException();
        // stetig über die Grenze zweier Klassen (L8b4: Kanten längs der Linien gleichen Tp): Tp knapp unter und über T_6
        double[] lk = landwaerts();
        double kd = 0;
        for (double w1 : new double[] {0, 0.02, 0.5, 0.999}) {
            double tg = Uferband.periode(5) * Math.pow(Uferband.Q, w1 == 0 ? 1 : w1);
            Uferband.Feld fu = strand(0.03, false, 0, 0.6, tg * (1 - 1e-6), false), fo = strand(0.03, false, 0, 0.6, tg * (1 + 1e-6), false);
            for (double t = 7000; t < 7030; t += 0.7) {
                Uferband.Kopf ku = fu.kopf(fu.ost, fu.nord, t, 5, 0), ko = fo.kopf(fo.ost, fo.nord, t, 5, 0);
                for (int i = 0; i < 200; i++) {
                    double laengs = i - 100, quer = -12 + 0.17 * (i % 120);
                    double o = O0 + quer * lk[0] - laengs * lk[1] - fu.ost, no = N0 + quer * lk[1] + laengs * lk[0] - fu.nord;
                    double[] a = quer > 0 ? Uferband.land(ku, o, no, ETA + quer * 0.03) : Uferband.surf(ku, o, no, -quer * 0.03);
                    double[] b = quer > 0 ? Uferband.land(ko, o, no, ETA + quer * 0.03) : Uferband.surf(ko, o, no, -quer * 0.03);
                    if (a == null || b == null) { if (a != b) kd = 1; continue; }
                    for (int q = 0; q < Math.min(a.length, 5); q++) kd = Math.max(kd, Math.abs(a[q] - b[q]));
                }
            }
        }
        pruefe(kd <= 0.01, "Stetig in Tp (knapp unter und über T₆ und T₅ · Q^w, w = 0,02 / 0,5 / 0,999): Zunge, Schaum, Glanz, Nässe, Walzen, Gewicht", f("größter Unterschied %.4f", kd), "≤ 0,01");
        // Brandung: das Fenster der Ereignisse schneidet nichts ab (L8b3: Keile mit scharfen Kanten, wo die Walze länger lief)
        Uferband.Feld fl = strand(0.01, false, 0, 0.6, 4.0, false);
        double[] l = landwaerts();
        double abw = 0, mit = 0, alle = 0;
        for (double h0 : new double[] {0.03, 0.08, 0.15, 0.3})
            for (double t = 3000; t < 3040; t += 1.3) {
                Uferband.Kopf kt = fl.kopf(fl.ost, fl.nord, t, 5, 0);
                for (double laengs = -100; laengs <= 100; laengs += 0.5) {
                    double quer = -h0 / 0.01, o = O0 + quer * l[0] - laengs * l[1], no = N0 + quer * l[1] + laengs * l[0];
                    double[] a = Uferband.surf(kt, o - fl.ost, no - fl.nord, h0), b = Uferband.surf(kt, o - fl.ost, no - fl.nord, h0, 20, 8);
                    double va = a == null ? 0 : a[0], vb = b == null ? 0 : b[0];
                    alle++;
                    if (va > 0) mit++;
                    abw = Math.max(abw, Math.abs(va - vb));
                }
            }
        pruefe(abw <= 1e-9 && mit > 0, "Brandung: das Fenster der Ereignisse (5 voraus, 2 zurück) gegen ein weites (20, 8), 1:100, Tiefe 3 … 30 cm",
                f("größter Unterschied %.1e; Schaum an %.0f %% der Orte", abw, 100 * mit / alle), "0");
    }

    /** Die Zunge des Uferbands gegen den Löser (Shen und Meyer 1963, wie SwashCheck Teil 6). */
    static void zunge() {
        double tanb = 0.05, h0 = 0.25, xd = 30, dx = 0.025, c0 = Math.sqrt(G * h0);
        Swash s = new Swash((int) Math.round(60 / dx), 1, dx, 0, 0, 0);
        s.hSpitze = 1e-4;
        s.grund((x, y) -> (x - xd) * tanb);
        s.rand(Swash.W, Swash.Rand.OFFEN);
        s.fuellen(0, (x, y) -> x < xd ? (x - xd) * tanb + h0 : -1e9);
        double xMax = 0, tMax = 0, tEnde = Double.NaN, tProfil = Double.NaN;
        double[] profil = null;
        double tStern = 2 * c0 / (G * tanb);
        double probe = 0.5 * tStern;
        while (s.zeit() < 3 * tStern) {
            s.schritt(0.01);
            double xf = front(s, 1e-3);
            if (xf > xMax) { xMax = xf; tMax = s.zeit(); }
            if (profil == null && s.zeit() >= probe) {
                tProfil = s.zeit();
                double xp = front(s, 1e-5);
                profil = new double[] {xp, hBei(s, xp - 1.0), hBei(s, xp - 2.0)};
            }
            if (xMax > xd + 0.5 && Double.isNaN(tEnde) && xf <= xd + 0.05 * (xMax - xd) && s.zeit() > tMax) tEnde = s.zeit();
            if (!Double.isNaN(tEnde)) break;
        }
        double R = (xMax - xd) * tanb, u0 = Math.sqrt(2 * G * R), cosb = 1 / Math.sqrt(1 + tanb * tanb), sinb = tanb * cosb;
        double dModell = 2 * u0 / (G * sinb), tMaxModell = Uferband.P * dModell;
        A("Zunge: Schicht %.2f m auf 1:%.0f, Löser %d Zellen zu %.3f m; Auflauf %.3f m bei %.2f s, Front zurück (5 %% über der Linie) bei %.2f s; u₀²/2g = %.3f m",
                h0, 1 / tanb, s.nx, dx, R, tMax, tEnde, 4 * c0 * c0 / (2 * G));
        pruefe(Math.abs(dModell / tEnde - 1) <= 0.15, "Zunge: Dauer D = 2 u₀ / (g sin β) aus dem Auflauf des Lösers gegen seine Dauer (Front zurück)", f("%.2f s gegen %.2f s (%+.1f %%)", dModell, tEnde, 100 * (dModell / tEnde - 1)), "± 15 %");
        pruefe(tMaxModell / tMax >= 0.7 && tMaxModell / tMax <= 1.0, "Zunge: Zeit des höchsten Stands p D gegen den Löser (p = 0,4 [G] statt 0,5: Rücklauf mit Reibung und Versickern länger)",
                f("%.2f s gegen %.2f s (%.2f)", tMaxModell, tMax, tMaxModell / tMax), "0,7 … 1,0");
        // die Spitze nach Ritter: √h fällt linear zur Spitze hin, mit 1 / (3 t √(g cos β)) (der Löser hängt mit seiner Front
        // hinter der Spitze zurück – Schwelle der Trockenheit, sein Auflauf ist 17 % kleiner als u₀²/2g –, darum die Neigung)
        double ritter = 1 / (3 * tProfil * Math.sqrt(G * cosb * cosb * cosb));
        double neig = (Math.sqrt(profil[2]) - Math.sqrt(profil[1])) / 1.0, versatz = Math.sqrt(profil[1]) / ritter - 1.0;
        pruefe(Math.abs(neig / ritter - 1) <= 0.2, f("Zunge: Spitze nach Ritter bei %.2f s – Neigung von √h zwischen 1 und 2 m hinter der Front des Lösers", tProfil),
                f("%.4f gegen %.4f /√m (%+.1f %%); die Spitze nach Ritter läge %.2f m vor der Front des Lösers (h ≥ 1e-5 m)", neig, ritter, 100 * (neig / ritter - 1), versatz), "± 20 %");
    }

    static double front(Swash s, double hMin) {
        double x = 0;
        for (int i = 0; i < s.nx; i++) if (s.tiefe(i, 0) >= hMin) x = s.x(i);
        return x;
    }

    static double hBei(Swash s, double x) {
        int i = (int) Math.max(0, Math.min(s.nx - 2, Math.floor(x / s.dx - 0.5)));
        double f = x / s.dx - 0.5 - i;
        return s.tiefe(i, 0) * (1 - f) + s.tiefe(i + 1, 0) * f;
    }

    // ------------------------------------------------------------------ Teil 2: Feld

    static final double O0 = 500000, N0 = 6000000, ETA = 0.5, DREH = Math.toRadians(20);

    /** Landwärts (Einheitsvektor) der Testwelt: nach Ost-Nordost. */
    static double[] landwaerts() { return new double[] {Math.cos(DREH), Math.sin(DREH)}; }

    /**
     * Testwelt: ebener Strand tan β, Linie (η = 0,5 m) bei s = 0 durch (O0, N0); mit Deich ein Deich ab s = 10 m
     * (Böschung 1:4, Krone 4 m breit, Binnenböschung 1:3) mit Krone {@code krone} m über η, dahinter Polder auf −1 m NHN.
     * Seegang Hs, Tp, landwärts (lee: seewärts).
     */
    static Uferfeld.Quelle welt(double tanb, boolean deich, double krone, double hs, double tp, boolean lee) {
        double[] l = landwaerts();
        return new Uferfeld.Quelle() {
            double s(double o, double n) { return (o - O0) * l[0] + (n - N0) * l[1]; }

            double z(double o, double n) {
                double s = s(o, n), z = ETA + s * tanb;
                if (!deich) return z;
                double fuss = 10, zf = ETA + fuss * tanb, kr = ETA + krone, s1 = fuss + (kr - zf) * 4, s2 = s1 + 4, s3 = s2 + (kr + 1) * 3;
                if (s < fuss) return z;
                if (s < s1) return zf + (s - fuss) / 4;
                if (s < s2) return kr;
                if (s < s3) return kr - (s - s2) / 3;
                return -1;
            }

            @Override public float eta(double o, double n) { return z(o, n) < ETA && s(o, n) < 20 ? (float) ETA : Float.NaN; }

            @Override public float hoehe(double o, double n) { return (float) z(o, n); }

            @Override public double[] see(double o, double n) { return new double[] {hs, tp, lee ? -l[0] : l[0], lee ? -l[1] : l[1]}; }
        };
    }

    static Uferband.Feld strand(double tanb, boolean deich, double krone, double hs, double tp, boolean lee) {
        double[] l = landwaerts();
        return Uferfeld.rechne(welt(tanb, deich, krone, hs, tp, lee), O0 + 40 * l[0], N0 + 40 * l[1], 0, Uferfeld.N, Uferfeld.DX, null);
    }

    /** Ein Ort der Testwelt (Ost, Nord, Höhe) über dem Wasser bis in den Bereich des Auflaufs, i von n längs und quer verteilt. */
    static double[] strandOrt(Uferband.Feld fe, int i, int n) {
        double[] l = landwaerts();
        double laengs = -120 + 240.0 * (i % 20) / 20 + 3.3 * (i / 20), quer = 0.05 + 18.0 * ((i * 7919) % n) / n;
        double o = O0 + quer * l[0] - laengs * l[1], no = N0 + quer * l[1] + laengs * l[0];
        return new double[] {o, no, ETA + quer * 0.04};
    }

    /** Ein Ort der Testwelt seewärts mit der Tiefe h₀ (Strand 1:25). */
    static double[] strandOrtTiefe(Uferband.Feld fe, double h0) {
        double[] l = landwaerts();
        double quer = -h0 / 0.04;
        return new double[] {O0 + quer * l[0], N0 + quer * l[1]};
    }

    static void teil2() {
        kopf("Teil 2 – das Feld in einer Testwelt");
        double tb = 0.04;
        long n0 = System.nanoTime();
        Uferband.Feld fe = strand(tb, false, 0, 0.6, 4.0, false);
        double msPar = (System.nanoTime() - n0) / 1e6;
        double[] l = landwaerts();
        List<Double> eTb = new ArrayList<>(), eWinkel = new ArrayList<>();
        int land = 0, etaFalsch = 0, hsFalsch = 0;
        for (int j = 0; j < fe.n; j++)
            for (int i = 0; i < fe.n; i++) {
                int b = Uferband.WERTE * (i + fe.n * j);
                if (fe.zellen[b + 2] <= 0) continue;
                boolean innen = Math.abs(fe.zellen[b + 7] - 0.6f) < 1e-4;       // nicht am Rand des Felds
                double o = fe.x0 + (i + 0.5) * fe.dx, no = fe.y0 + (j + 0.5) * fe.dx, s = (o - O0) * l[0] + (no - N0) * l[1];
                if (Math.abs(s) < 20 && innen) {
                    eTb.add(Math.abs(fe.zellen[b + 2] / tb - 1));
                    eWinkel.add(Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, -(fe.zellen[b + 4] * l[0] + fe.zellen[b + 5] * l[1]))))));
                }
                if (s > 0) {
                    land++;
                    if (Math.abs(fe.zellen[b] - ETA) > 1e-6) etaFalsch++;
                }
                if (innen && Math.abs(fe.zellen[b + 3] - 0.6) > 1e-3) hsFalsch++;
            }
        double mTb = median(eTb), mW = median(eWinkel);
        pruefe(mTb <= 0.03 && mW <= 2 && eTb.size() > 1000, "Strand 1:25: Neigung und Normale an der Linie (±20 m), Median der Abweichung", f("%.2f %%, %.2f° (%d Zellen)", 100 * mTb, mW, eTb.size()), "≤ 3 %, ≤ 2°");
        pruefe(land > 1000 && etaFalsch == 0 && hsFalsch == 0, "Strand: η₀ an Land gefüllt (0,5 m), Hs bei senkrechtem Einfall unverändert", f("%d Zellen an Land, %d mit anderem η₀, %d mit anderem Hs", land, etaFalsch, hsFalsch), "0, 0");
        n0 = System.nanoTime();
        double[] l2 = landwaerts();
        Uferfeld.rechne(welt(tb, false, 0, 0.6, 4.0, false), O0 + 40 * l2[0], N0 + 40 * l2[1], 0, Uferfeld.N, Uferfeld.DX, null, false);
        double msEin = (System.nanoTime() - n0) / 1e6;
        A("Dauer des Felds (%d × %d Zellen zu %.0f m, Testwelt ohne Kacheln): %.0f ms auf allen Kernen, %.0f ms in einem Faden; %d gültige Zellen",
                fe.n, fe.n, fe.dx, msPar, msEin, fe.gueltig);
        // Deich: hoch sperrt den Polder, niedrig nicht
        for (double krone : new double[] {2.8, 1.2}) {
            Uferband.Feld fd = strand(tb, true, krone, 0.6, 4.0, false);
            Uferfeld.Quelle w = welt(tb, true, krone, 0.6, 4.0, false);
            int polder = 0, polderGueltig = 0;
            double sperreMin = 1e9, sperreMax = -1e9;
            for (int j = 0; j < fd.n; j++)
                for (int i = 0; i < fd.n; i++) {
                    double o = fd.x0 + (i + 0.5) * fd.dx, no = fd.y0 + (j + 0.5) * fd.dx;
                    if ((o - O0) * l[0] + (no - N0) * l[1] < 40) continue;      // hinter dem Deich
                    polder++;
                    int b = Uferband.WERTE * (i + fd.n * j);
                    if (fd.zellen[b + 2] > 0) {
                        polderGueltig++;
                        sperreMin = Math.min(sperreMin, fd.zellen[b + 1] - ETA);
                        sperreMax = Math.max(sperreMax, fd.zellen[b + 1] - ETA);
                    }
                }
            if (krone > 2.5)
                pruefe(polder > 1000 && polderGueltig == 0, f("Deich mit Krone %.1f m über η: der Polder dahinter (−1 m NHN) ist gesperrt", krone), f("%d von %d Zellen gültig", polderGueltig, polder), "0");
            else {
                // erreicht nur, wer über die Krone läuft: mit Hs 0,6 m nie (R₂ auf 1:25 rund 0,3 m)
                Uferband.Kopf k = fd.kopf(fd.ost, fd.nord, 3000, 5, 0);
                int nass = 0, proben = 0;
                for (int i = 0; i < 200; i++) {
                    double o = O0 + 70 * l[0] - (i - 100) * l[1], no = N0 + 70 * l[1] + (i - 100) * l[0];
                    for (double t = 3000; t < 3060; t += 1.0) {
                        double[] a = Uferband.land(fd.kopf(fd.ost, fd.nord, t, 5, 0), o - fd.ost, no - fd.nord, w.hoehe(o, no));
                        proben++;
                        if (a != null && a[0] > 0) nass++;
                    }
                }
                pruefe(polderGueltig > 1000 && Math.abs(sperreMin - krone) <= 0.15 && nass == 0 && k != null,
                        f("Deich mit Krone %.1f m über η: Polder erreichbar über die Krone (Sperre − η₀), aber keine Welle läuft hinüber", krone),
                        f("%d Zellen, Sperre %.2f … %.2f m; %d von %d Proben nass", polderGueltig, sperreMin, sperreMax, nass, proben), "Krone ± 0,15 m; 0");
            }
        }
        // flaches Watt, das das Wasser trocken nennt, 10 cm unter η₀ (B9, L8b): kein Film weit hinter der Linie
        double[] l3 = landwaerts();
        Uferfeld.Quelle watt = new Uferfeld.Quelle() {
            double s(double o, double n) { return (o - O0) * l3[0] + (n - N0) * l3[1]; }

            @Override public float eta(double o, double n) { return s(o, n) < 0 ? (float) ETA : Float.NaN; }

            @Override public float hoehe(double o, double n) { return (float) (ETA - 0.1 - 0.04 * Math.max(0, -s(o, n))); }

            @Override public double[] see(double o, double n) { return new double[] {0.6, 4.0, l3[0], l3[1]}; }
        };
        Uferband.Feld fw = Uferfeld.rechne(watt, O0 + 40 * l3[0], N0 + 40 * l3[1], 0, Uferfeld.N, Uferfeld.DX, null);
        int[] nassBei = new int[3];
        double[] quer = {4, 60, 120};
        int proben = 0;
        for (double t = 4000; t < 4120; t += 0.5)
            for (int i = 0; i < 20; i++) {
                proben++;
                for (int q = 0; q < 3; q++) {
                    double o = O0 + quer[q] * l3[0] - (i * 5 - 50) * l3[1], no = N0 + quer[q] * l3[1] + (i * 5 - 50) * l3[0];
                    double[] a = Uferband.land(fw.kopf(fw.ost, fw.nord, t, 5, 0), o - fw.ost, no - fw.nord, ETA - 0.1);
                    if (a != null && a[0] > 0) nassBei[q]++;
                }
            }
        pruefe(nassBei[0] == 0 && nassBei[1] == 0 && nassBei[2] == 0, "Flaches Watt 10 cm unter η₀, das das Wasser trocken nennt: keine Zunge 4, 60 und 120 m hinter der Linie (unter dem Ruhewasser zeichnet das Band nichts)",
                f("nass in %d, %d, %d von %d Proben", nassBei[0], nassBei[1], nassBei[2], proben), "0, 0, 0");
        // dasselbe Watt 5 cm über η₀: die Sperre aus dem Abstand begrenzt die Zunge auf die Nähe der Linie
        Uferband.Feld fw2 = Uferfeld.rechne(new Uferfeld.Quelle() {
            double s(double o, double n) { return (o - O0) * l3[0] + (n - N0) * l3[1]; }

            @Override public float eta(double o, double n) { return s(o, n) < 0 ? (float) ETA : Float.NaN; }

            @Override public float hoehe(double o, double n) { return (float) (s(o, n) < 0 ? ETA - 0.1 + 0.04 * s(o, n) : ETA + 0.002 + 0.0005 * s(o, n)); }

            @Override public double[] see(double o, double n) { return new double[] {0.6, 4.0, l3[0], l3[1]}; }
        }, O0 + 40 * l3[0], N0 + 40 * l3[1], 0, Uferfeld.N, Uferfeld.DX, null);
        int[] nass2 = new int[3];
        for (double t = 4000; t < 4120; t += 0.5)
            for (int i = 0; i < 20; i++)
                for (int q = 0; q < 3; q++) {
                    double o = O0 + quer[q] * l3[0] - (i * 5 - 50) * l3[1], no = N0 + quer[q] * l3[1] + (i * 5 - 50) * l3[0];
                    double[] a = Uferband.land(fw2.kopf(fw2.ost, fw2.nord, t, 5, 0), o - fw2.ost, no - fw2.nord, ETA + 0.002 + 0.0005 * quer[q]);
                    if (a != null && a[0] > 0) nass2[q]++;
                }
        pruefe(nass2[0] > 0 && nass2[1] == 0 && nass2[2] == 0, "Watt knapp über η₀ (1:2000): Zunge 4 m hinter der Linie, keine 60 m und 120 m dahinter (Sperre aus dem Abstand)",
                f("nass in %d, %d, %d von %d Proben", nass2[0], nass2[1], nass2[2], proben), "> 0, 0, 0");
        // Lee: keine Ereignisse, aber das Band ersetzt die Statistik an der Linie (seit L8b2: Weißwasser an Lee-Ufern)
        Uferband.Feld lee = strand(tb, false, 0, 0.6, 4.0, true);
        int leeNass = 0, leeSchaum = 0;
        double leeGew = 0;
        for (double t = 5000; t < 5060; t += 0.5)
            for (int i = 0; i < 20; i++) {
                double laengs = i * 5 - 50;
                Uferband.Kopf kl = lee.kopf(lee.ost, lee.nord, t, 5, 0);
                double[] a = Uferband.land(kl, 1.0 * l[0] - laengs * l[1] + O0 - lee.ost, 1.0 * l[1] + laengs * l[0] + N0 - lee.nord, ETA + 0.04);
                double[] w = Uferband.surf(kl, -2.5 * l[0] - laengs * l[1] + O0 - lee.ost, -2.5 * l[1] + laengs * l[0] + N0 - lee.nord, 0.1);
                if (a != null && a[0] > 0) leeNass++;
                if (w != null && w[0] > 0) leeSchaum++;
                if (w != null) leeGew = Math.max(leeGew, w[1]);
            }
        pruefe(lee.gueltig > 0 && leeNass == 0 && leeSchaum == 0 && leeGew > 0.9, "Lee: Wellen laufen vom Ufer weg – keine Zunge, keine Walzen, aber das Band ersetzt die Statistik an der Linie",
                f("%d gültige Zellen; nass %d, Schaum %d; Gewicht in 0,1 m Tiefe %.2f", lee.gueltig, leeNass, leeSchaum, leeGew), "0, 0; > 0,9");
    }

    // ------------------------------------------------------------------ Teil 3: Karte gegen Prozessor

    static void teil3() throws Exception {
        kopf("Teil 3 – uferband.glsl gegen core.szene.Uferband (Testwelt, Karte)");
        Uferband.Feld fe = strand(0.04, false, 0, 0.6, 3.3, false);
        int n = 4096;
        double[] l = landwaerts();
        try (Geraet g = new Geraet()) {
            Konto k = g.konto("Uferprobe", 64L << 20);
            Kernel.Bindung P = Kernel.Bindung.PUFFER;
            try (Kernel kp = Kernel.lade(g, "/com/dan/lauf/demo/uferprobe.comp", 16, null, P, P, P);
                 Puffer feld = Puffer.speicher(g, k, "Probe Uferband", Uferband.KOPF + 4L * fe.zellen.length);
                 Puffer orte = Puffer.speicher(g, k, "Probe Uferband, Orte", 16L * n);
                 Puffer aus = Puffer.speicher(g, k, "Probe Uferband, Aus", 48L * n)) {
                int vergleiche = 0, gleich = 0, landDa = 0, wasserDa = 0;
                double maxD = 0;
                for (double t : new double[] {777.0, 778.3, 801.9, 1.7e9 + 0.21}) {
                    double ao = fe.ost + 11.7, an = fe.nord - 5.3;
                    Uferband.Kopf kj = fe.kopf(ao, an, t, 6, -2);
                    ByteBuffer bb = ByteBuffer.allocateDirect(Uferband.KOPF + 4 * fe.zellen.length).order(ByteOrder.nativeOrder());
                    Uferband.kopfSchreiben(bb, fe, kj, t, ao, an);
                    for (float v : fe.zellen) bb.putFloat(v);
                    bb.flip();
                    feld.schreibe(bb, 0);
                    // Java rechnet mit dem Kopf so, wie die Karte ihn liest (float)
                    Uferband.Kopf kf = fe.kopf(ao, an, t, 6, -2);
                    kf.lageOst = (float) kj.lageOst;
                    kf.lageNord = (float) kj.lageNord;
                    for (int c = 0; c < Uferband.KLASSEN; c++) { kf.phase[c] = (float) kj.phase[c]; kf.rest[c] = (float) kj.rest[c]; }
                    float[] o = new float[4 * n];
                    for (int i = 0; i < n; i++) {
                        boolean wasser = i % 4 == 3;
                        double laengs = -100 + 200.0 * ((i * 37) % n) / n, quer = wasser ? -0.02 - 40.0 * ((i * 911) % n) / n : 0.02 + 16.0 * ((i * 7919) % n) / n;
                        o[4 * i] = (float) (O0 + quer * l[0] - laengs * l[1] - ao);
                        o[4 * i + 1] = (float) (N0 + quer * l[1] + laengs * l[0] - an);
                        o[4 * i + 2] = (float) (wasser ? -quer * 0.04 : ETA + quer * 0.04);
                        o[4 * i + 3] = wasser ? 1 : 0;
                    }
                    orte.schreibe(o);
                    Ablauf a = new Ablauf(g, g.grafik);
                    ByteBuffer p = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
                    p.putInt(0, n);
                    a.rechne("Probe Uferband", kp, kp.satz(feld, orte, aus), p, Kernel.gruppen(n, 64), 1, 1,
                            Ablauf.und(Ablauf.liest(Ablauf.RECHNEN, feld, orte), Ablauf.schreibt(aus)));
                    g.grafik.einmal(c -> a.aufnehmen(c, null));
                    float[] r = aus.floats(12 * n);
                    for (int i = 0; i < n; i++) {
                        double[] j;
                        double[] kv;
                        if (o[4 * i + 3] < 0.5) {
                            j = Uferband.land(kf, o[4 * i], o[4 * i + 1], o[4 * i + 2]);
                            kv = new double[] {r[12 * i], r[12 * i + 1], r[12 * i + 2], r[12 * i + 3], r[12 * i + 4], r[12 * i + 5], r[12 * i + 6], r[12 * i + 7]};
                            boolean da = r[12 * i + 8] > 0.5;
                            if (da) landDa++;
                            if (j == null) j = new double[8];
                            else j = new double[] {j[0], j[1], j[2], j[3], j[4], j[5], j[6], j[7]};
                            if (!da) kv = new double[8];
                        } else {
                            double[] js = Uferband.surf(kf, o[4 * i], o[4 * i + 1], o[4 * i + 2]);
                            j = js == null ? new double[2] : js;
                            kv = new double[] {r[12 * i], r[12 * i + 1]};
                            if (kv[0] > 0) wasserDa++;
                        }
                        vergleiche++;
                        double d = 0;
                        for (int q = 0; q < j.length; q++) d = Math.max(d, Math.abs(j[q] - kv[q]) / Math.max(1, Math.abs(j[q])));
                        if (d <= 2e-3) gleich++;
                        else maxD = Math.max(maxD, d);
                    }
                }
                pruefe(gleich >= 0.995 * vergleiche && landDa > vergleiche / 4 && wasserDa > 0, "Karte gegen Prozessor: alle Größen an Land und im Wasser (4 Zeiten, 4096 Orte je Zeit)",
                        f("%d von %d gleich (≤ 2e-3), größter Unterschied der übrigen %.3f; %d Orte mit Band an Land, %d mit Schaum im Wasser", gleich, vergleiche, maxD, landDa, wasserDa), "≥ 99,5 %");
            }
        }
    }

    // ------------------------------------------------------------------ Teil 4: im Bild

    record Ufer(String name, double ost, double nord, double nO, double nN, double tanb, double hs) { }

    static void teil4(Szenen sz, double wind) throws Exception {
        kopf("Teil 4 – im Bild, „Ruhiger Tag“, Wind aus West " + f("%.0f m/s", wind));
        Szenario s = WindseeCheck.szenario(sz, "ruhig");
        double tHw;
        try (Archivquelle q = new Archivquelle(s.archiv.toPath())) {
            tHw = WindseeCheck.hochwasser(q, 468150, 6047660);
        }
        double[] w = {wind, 0};
        int B = 960, H = 540;
        WindseeCheck.Ansicht luvAlt = new WindseeCheck.Ansicht("Luv_Westspitze", 468292, 6047691, 2.0, 259, -6, 60);
        List<Ufer> ufer;
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(s);
            b.bild().windFest = new double[] {0, 0};
            Blick bs = WindseeCheck.blick(b, luvAlt, B, H);
            // aus gegen an bei Windstille (kein Seegang: das Band hat keine gültige Zelle)
            b.uferfeld().an = false;
            b.standbild(bs, tHw);
            double ev = b.belichtung().ev();
            float[] stillAus = WindseeCheck.fest(b, bs, tHw, ev);
            b.uferfeld().an = true;
            b.standbild(bs, tHw);
            float[] stillAn = WindseeCheck.fest(b, bs, tHw, ev);
            double dS = WindseeCheck.abstand(stillAus, stillAn);
            pruefe(dS == 0, "Uferband bei Windstille gleich Uferband aus (Luv, feste Belichtung)", f("größter Unterschied %.2e; Feld %s", dS, feldText(b.uferfeld())), "bitgleich");
            // an mit Wind: Ufer suchen
            b.bild().windFest = w;
            b.standbild(bs, tHw);
            ufer = suche(b, w);
            for (Ufer u : ufer) A("Ufer %s: %.0f / %.0f, Normale seewärts (%.2f, %.2f), tan β %.3f, Hs %.2f m", u.name, u.ost, u.nord, u.nO, u.nN, u.tanb, u.hs);
            pruefe(ufer.stream().anyMatch(u -> u.name.startsWith("Luv")), "Ufer im Luv gefunden (Wasser mit Hs > 0,1 m an Land, Normale gegen den Wind)", f("%d Ufer", ufer.size()), "≥ 1");
            // Bilder: je Ufer vier Augenblicke (0,6 s auseinander) und der Vergleich mit aus
            List<WindseeCheck.Ansicht> ans = new ArrayList<>();
            ans.add(luvAlt);
            for (Ufer u : ufer) ans.add(ansicht(u));
            for (Ufer u : ufer) if (u.name.equals("Luv_flach")) ans.add(oben(u));
            for (WindseeCheck.Ansicht a : ans) {
                Blick bl = WindseeCheck.blick(b, a, B, H);
                b.standbild(bl, tHw);
                double e = b.belichtung().ev();
                float[][] folge = new float[4][];
                for (int i = 0; i < 4; i++) folge[i] = WindseeCheck.fest(b, bl, tHw + 0.6 * i, e);
                Uferband.Feld fe = b.uferfeld().aktiv();
                b.uferfeld().an = false;
                float[] aus = WindseeCheck.fest(b, bl, tHw, e);
                b.uferfeld().an = true;
                vier(folge, B, H, "S10b_" + a.name() + ".png", f("%s – Uferband, vier Augenblicke im Abstand von 0,6 s; %s", a.name(), b.uhr().start.plusMillis(Math.round(tHw * 1000))));
                WindseeCheck.paar(folge[0], aus, B, H, "S10b_" + a.name() + "_aus.png", f("%s – links mit Uferband, rechts ohne (S10a)", a.name()));
                A("%s: Unterschied an/aus im Mittel %.4f; Feld %s", a.name(), WindseeCheck.mittelAbstand(folge[0], aus), fe == null ? "keins" : f("%d gültige Zellen, %.0f ms", fe.gueltig, fe.ms));
            }
            pruefe(b.uferfeld().aktiv() != null && b.uferfeld().aktiv().gueltig > 0, "Feld im Bild: gültige Zellen am Ufer", feldText(b.uferfeld()), "> 0");
        }
        double[] k = kosten(sz, s, tHw, w, ans0(ufer, luvAlt));
        pruefe(k[1] - k[0] <= 1.0, "Kosten des Uferbands je Bild in 1080p (ms)", f("an %.2f, aus %.2f, Unterschied %.2f", k[1], k[0], k[1] - k[0]), "≤ 1");
    }

    static WindseeCheck.Ansicht ans0(List<Ufer> u, WindseeCheck.Ansicht luv) {
        for (Ufer x : u) if (x.name.startsWith("Luv")) return ansicht(x);
        return luv;
    }

    static String feldText(Uferfeld u) {
        Uferband.Feld f = u.aktiv();
        return f == null ? "keins" : f("%d gültige Zellen, %.0f ms, %d Rechnungen", f.gueltig, f.ms, u.rechnungen);
    }

    /**
     * Blick auf ein Ufer: 8 m landwärts der Linie, 2 m über dem Boden, längs des Ufers mit 25° zur See hin, 12° nach unten;
     * von zwei Richtungen längs die, die weiter von Südwest (225°, Sonne am Nachmittag) weg schaut.
     */
    static WindseeCheck.Ansicht ansicht(Ufer u) {
        double o = u.ost - 8 * u.nO, n = u.nord - 8 * u.nN;
        double best = Double.NaN, bestAb = -1;
        for (int s = -1; s <= 1; s += 2) {
            double rw = Math.toRadians(s * (90 - 25)), dO = u.nO * Math.cos(rw) - u.nN * Math.sin(rw), dN = u.nO * Math.sin(rw) + u.nN * Math.cos(rw);
            double r = (Math.toDegrees(Math.atan2(dO, dN)) + 360) % 360, ab = Math.abs(((r - 225 + 540) % 360) - 180);
            if (ab > bestAb) { bestAb = ab; best = r; }
        }
        return new WindseeCheck.Ansicht(u.name, o, n, 2.0, best, -12, 60);
    }

    /** Von oben auf ein Ufer: 30 m landwärts, 25 m über dem Boden, zur See, 35° nach unten. */
    static WindseeCheck.Ansicht oben(Ufer u) {
        double r = (Math.toDegrees(Math.atan2(u.nO, u.nN)) + 360) % 360;
        return new WindseeCheck.Ansicht(u.name + "_oben", u.ost - 30 * u.nO, u.nord - 30 * u.nN, 25, r, -35, 60);
    }

    /**
     * Sucht Ufer im Umkreis von 4 km um Hooge (Raster 20 m): Wasser (η_Bild mit mehr als 5 cm über dem Boden) neben Land;
     * Neigung und Normale aus dem Gelände über ± 10 m. Luv: Normale gegen den Wind (Wind · n̂ &lt; −0,5 |Wind|), flach (tan β
     * 0,01 … 0,08) und steil (≥ 0,15), je das mit dem größten Hs; Lee: Normale mit dem Wind.
     */
    static List<Ufer> suche(Buehne b, double[] w) {
        double o0 = 466400, n0 = 6040300, d = 20;
        int nx = 400, ny = 400;
        float[] eta = new float[nx * ny], hs = new float[nx * ny];
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                double[] v = b.wasserUndSeegang(o0 + i * d, n0 + j * d);
                eta[i + nx * j] = (float) v[0];
                hs[i + nx * j] = (float) v[1];
            }
        Ufer[] best = new Ufer[3];
        double wl = Math.hypot(w[0], w[1]);
        for (int j = 1; j < ny - 1; j++)
            for (int i = 1; i < nx - 1; i++) {
                int c = i + nx * j;
                if (Float.isNaN(eta[c]) || hs[c] < 0.1) continue;
                boolean landDaneben = Float.isNaN(eta[c + 1]) || Float.isNaN(eta[c - 1]) || Float.isNaN(eta[c + nx]) || Float.isNaN(eta[c - nx]);
                if (!landDaneben) continue;
                double o = o0 + i * d, n = n0 + j * d;
                double gx = (b.gelaende.hoehe(o + 10, n, 1) - b.gelaende.hoehe(o - 10, n, 1)) / 20, gy = (b.gelaende.hoehe(o, n + 10, 1) - b.gelaende.hoehe(o, n - 10, 1)) / 20;
                double tb = Math.hypot(gx, gy);
                if (!(tb > 0.005)) continue;
                double nO = -gx / tb, nN = -gy / tb, wn = (w[0] * nO + w[1] * nN) / wl;
                // die Linie selbst: 1 m-Schritte landwärts, bis das Gelände über η steht
                double so = o, sn = n;
                for (int k = 0; k < 40 && b.gelaende.hoehe(so, sn, 1) < eta[c]; k++) { so -= nO; sn -= nN; }
                if (wn < -0.5) {
                    int q = tb <= 0.08 && tb >= 0.01 ? 0 : tb >= 0.15 ? 1 : -1;
                    if (q >= 0 && (best[q] == null || hs[c] > best[q].hs)) best[q] = new Ufer(q == 0 ? "Luv_flach" : "Luv_steil", so, sn, nO, nN, tb, hs[c]);
                } else if (wn > 0.5 && (best[2] == null || tb < best[2].tanb)) best[2] = new Ufer("Lee", so, sn, nO, nN, tb, hs[c]);
            }
        List<Ufer> l = new ArrayList<>();
        for (Ufer u : best) if (u != null) l.add(u);
        return l;
    }

    /** Dauer je Bild (ms) in 1920 × 1080 {aus, an}: eine Bühne, im Wechsel, sechs Runden nach zwei zum Anlaufen, Median. */
    static double[] kosten(Szenen sz, Szenario s, double t, double[] wind, WindseeCheck.Ansicht a) throws Exception {
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 1920, 1080)) {
            b.oeffne(s);
            b.bild().windFest = wind;
            Blick bl = WindseeCheck.blick(b, a, 1920, 1080);
            b.standbild(bl, t);
            b.standbild(bl, t);
            double[][] m = new double[2][6];
            for (int i = 0; i < 6; i++)
                for (int v = 0; v < 2; v++) {
                    b.uferfeld().an = v == 1;
                    long n0 = System.nanoTime();
                    b.standbild(bl, t + 0.1 * i);
                    m[v][i] = (System.nanoTime() - n0) / 1e6 / 12;
                }
            b.uferfeld().an = true;
            double[] r = new double[2];
            for (int v = 0; v < 2; v++) {
                Arrays.sort(m[v]);
                r[v] = 0.5 * (m[v][2] + m[v][3]);
            }
            A("Dauer je Bild in 1080p, %s (Median aus 6 Standbildern / 12, im Wechsel): aus %.2f ms (%.2f … %.2f), an %.2f ms (%.2f … %.2f)", a.name(), r[0], m[0][0], m[0][5], r[1], m[1][0], m[1][5]);
            return r;
        }
    }

    static void vier(float[][] p, int B, int H, String name, String titel) throws Exception {
        BufferedImage im = new BufferedImage(2 * B, 2 * H + 20, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        for (int i = 0; i < 4; i++) g.drawImage(WindseeCheck.bild(p[i], B, H), (i % 2) * B, 20 + (i / 2) * H, null);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g.drawString(titel, 4, 14);
        g.dispose();
        ImageIO.write(im, "png", new File("docs/status/" + name));
    }

    // ------------------------------------------------------------------ Hilfen

    static double median(List<Double> l) {
        if (l.isEmpty()) return Double.NaN;
        double[] a = l.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return a[a.length / 2];
    }

    static void kopf(String s) {
        System.out.println();
        System.out.println("== " + s);
        zeilen.add("== " + s);
    }

    static void A(String fmt, Object... a) {
        String z = f(fmt, a);
        System.out.println("  info   " + z);
        zeilen.add("info " + z);
    }

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        String z = (ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]";
        System.out.println(z);
        zeilen.add(z);
    }

    static String f(String fmt, Object... a) { return String.format(Locale.GERMAN, fmt, a); }
}
