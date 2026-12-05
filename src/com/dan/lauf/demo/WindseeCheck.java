package com.dan.lauf.demo;

import com.dan.core.gitter.Gitter;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Seegangsnetz;
import com.dan.lauf.Archivquelle;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.lauf.Windseefeld;
import com.dan.physics.waves.Windsee;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung von S10a (Seegang Werkbuch 118): die Windsee aus Wind, Fetch und Tiefe.
 * <ul>
 * <li>Teil 1 (ohne Gebiet): Prüfstein 1 – die Formel gegen ihre Grenzfälle (Young und Verhagen 1996: voll ausgereift
 * im Tiefen, JONSWAP für kurzen Fetch im Tiefen, Grenze bei begrenzter Tiefe), mss gegen das Integral, Schaumkrönchen.</li>
 * <li>Teil 2 (ohne Gebiet): Prüfstein 3 – Fetch in einer Testwelt (Becken mit Insel) gegen die Handrechnung (± 1 Zelle),
 * dazu ein feines Gitter im groben gegen ein großes feines.</li>
 * <li>Teil 3 (ohne Gebiet): das Feld über zwei Gitter (Windseefeld): Zusammenziehen, Füllen am Ufer, Dauer.</li>
 * <li>Teil 4 (--szenen): Prüfstein 2 – Windsee gegen {@code physics.waves} im Archiv „Ruhiger Tag mit Seegang“ (G3w):
 * Median von H_s(Windsee)/H_s(Archiv) in 0,5 … 2 [G].</li>
 * <li>Teil 5 (--szenen): im Bild, Szenario „Ruhiger Tag“ (ohne Seegang im Archiv) bei Hochwasser: Prüfstein 10 (aus:
 * keine Netze; Windsee bei Windstille gleich aus, bitgleich), Prüfstein 11 (Kosten in 1080p), Bilder Luv, Lee und von
 * oben mit und ohne Windsee (docs/status/S10a_*.png), Wechsel des Szenarios nimmt die Netze mit (B1).</li>
 * </ul>
 * <pre>WindseeCheck [--teil 1,2,3,4,5] [--szenen …\Hooge.szenen] [--wind 8]</pre>
 * Attest docs/status/S10a_Windsee.md (nur mit allen Teilen).
 */
public final class WindseeCheck {
    static int steine, verstoesse;
    static final List<String> zeilen = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", teile = "1,2,3,4,5";
        double wind = 8;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
            if (args[i].equals("--teil") && i + 1 < args.length) teile = args[++i];
            if (args[i].equals("--wind") && i + 1 < args.length) wind = Double.parseDouble(args[++i]);
        }
        long n0 = System.nanoTime();
        new File("docs/status").mkdirs();
        System.out.println("WindseeCheck – S10a, Windsee " + Windsee.VERSION + ", Windseefeld " + Windseefeld.VERSION);
        if (teile.contains("1")) teil1();
        if (teile.contains("2")) teil2();
        if (teile.contains("3")) teil3();
        if (teile.contains("4") || teile.contains("5")) {
            Szenen sz = Szenen.lies(new File(datei));
            if (teile.contains("4")) teil4(sz);
            if (teile.contains("5")) teil5(sz, wind);
        }
        String schluss = String.format(Locale.GERMAN, "%d Prüfsteine, %s. Laufzeit %.0f s.", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.out.println();
        System.out.println(schluss);
        if (teile.equals("1,2,3,4,5")) {
            StringBuilder sb = new StringBuilder("# S10a Windsee – Attest\n\n").append(Instant.now()).append("\n\n```\n");
            for (String z : zeilen) sb.append(z).append('\n');
            sb.append("```\n\n").append(schluss).append('\n');
            java.nio.file.Files.writeString(new File("docs/status/S10a_Windsee.md").toPath(), sb.toString(), StandardCharsets.UTF_8);
        }
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ Teil 1: Formel

    static void teil1() {
        kopf("Teil 1 – Formel (Prüfstein 1)");
        double g = Windsee.G;
        // voll ausgereift im Tiefen: H_s = 4 √(3,64 · 10⁻³) U²/g = 0,2413 U²/g, f_p = 0,133 g/U
        for (double u : new double[] {5, 10, 20}) {
            double[] r = Windsee.hsTp(u, 1e12, 1e6);
            double h = r[0] * g / (u * u), nu = u / (r[1] * g);
            pruefe(Math.abs(h / (4 * Math.sqrt(3.64e-3)) - 1) < 0.01 && Math.abs(nu / 0.133 - 1) < 0.01,
                    f("voll ausgereift im Tiefen, U = %.0f m/s: H_s g/U², ν", u), f("%.4f, %.4f", h, nu), "0,2413, 0,133 ± 1 %");
        }
        // kurzer Fetch im Tiefen: führende Ordnung ε = 3,64 · 10⁻³ (3,13 · 10⁻³)^1,74 χ^(0,57 · 1,74), ν = 0,133 (5,215 · 10⁻⁴)^−0,37 χ^(−0,73 · 0,37)
        // (± 2 %); gegen JONSWAP (ε = 1,6 · 10⁻⁷ χ, ν = 2,18 χ^−0,27) ± 10 %: Young und Verhagen runden die Exponenten (0,99 statt 1)
        for (double chi : new double[] {100, 1000}) {
            double u = 10, fetch = chi * u * u / g;
            double[] r = Windsee.hsTp(u, fetch, 1e6);
            double eps = Math.pow(r[0] / 4, 2) * g * g / Math.pow(u, 4), nu = u / (r[1] * g);
            double e1 = 3.64e-3 * Math.pow(3.13e-3 * Math.pow(chi, 0.57), 1.74), nu1 = 0.133 * Math.pow(5.215e-4 * Math.pow(chi, 0.73), -0.37);
            double e0 = 1.6e-7 * chi, nu0 = 2.18 * Math.pow(chi, -0.27);
            pruefe(Math.abs(eps / e1 - 1) < 0.02 && Math.abs(nu / nu1 - 1) < 0.02 && Math.abs(eps / e0 - 1) < 0.10 && Math.abs(nu / nu0 - 1) < 0.10,
                    f("kurzer Fetch im Tiefen, χ = %.0f: ε, ν gegen die führende Ordnung und gegen JONSWAP", chi),
                    f("ε %.3e (führend %.3e, JONSWAP %.3e), ν %.3f (%.3f, %.3f)", eps, e1, e0, nu, nu1, nu0), "± 2 %, JONSWAP ± 10 %");
        }
        // begrenzte Tiefe, Fetch unbegrenzt: ε = 1,06 · 10⁻³ δ^1,3, ν = 0,20 δ^−0,375
        for (double delta : new double[] {0.01, 0.05}) {
            double u = 10, d = delta * u * u / g;
            double[] r = Windsee.hsTp(u, 1e12, d), q = Windsee.hsTpGrenze(u, d);
            double eps = Math.pow(r[0] / 4, 2) * g * g / Math.pow(u, 4), nu = u / (r[1] * g);
            double e0 = 1.06e-3 * Math.pow(delta, 1.3), nu0 = 0.20 * Math.pow(delta, -0.375);
            pruefe(Math.abs(eps / e0 - 1) < 0.03 && Math.abs(nu / nu0 - 1) < 0.03 && Math.abs(q[0] / r[0] - 1) < 1e-6 && Math.abs(q[1] / r[1] - 1) < 1e-6,
                    f("begrenzte Tiefe, δ = %.2f: ε, ν gegen die Grenze; hsTpGrenze gleich", delta), f("%.3e gegen %.3e, %.3f gegen %.3f", eps, e0, nu, nu0), "± 3 %");
        }
        // monoton in U, Fetch, Tiefe
        boolean mono = true;
        double[] hs0 = null;
        for (double u = 2; u <= 20; u += 1)
            for (double fe = 50; fe <= 50000; fe *= 2)
                for (double d = 0.2; d <= 20; d *= 2) {
                    double a = Windsee.hsTp(u, fe, d)[0];
                    if (Windsee.hsTp(u + 1, fe, d)[0] < a || Windsee.hsTp(u, fe * 2, d)[0] < a || Windsee.hsTp(u, fe, d * 2)[0] < a) mono = false;
                }
        pruefe(mono, "H_s wächst mit Wind, Fetch und Tiefe", mono ? "ja" : "nein", "monoton");
        pruefe(Windsee.hsTp(1.4, 1000, 2)[0] == 0 && Windsee.hsTp(5, 0, 2)[0] == 0 && Windsee.hsTp(5, 100, 0)[0] == 0, "keine Windsee unter 1,5 m/s, ohne Fetch, ohne Tiefe", "0", "0");
        // mss gegen das Integral, unmittelbar gerechnet
        for (double[] ht : new double[][] {{0.17, 1.73}, {1.0, 5.0}, {0.05, 0.8}}) {
            double m = Windsee.mss(ht[0], ht[1]), m0 = mssDirekt(ht[0], ht[1]);
            pruefe(Math.abs(m / m0 - 1) < 0.01, f("mss gegen das Integral, H_s %.2f m, T_p %.2f s", ht[0], ht[1]), f("%.5f gegen %.5f", m, m0), "± 1 %");
        }
        // Schaumkrönchen
        double w2 = Windsee.bedeckung(2.9, 0.1, 1.5), w8 = Windsee.bedeckung(8, 0.17, 1.73), w8a = Windsee.bedeckung(8, 0.5, 5.0);
        double wz = Math.sqrt(4.82e-6 * Math.pow(8 + 1.98, 3) * 3.84e-6 * Math.pow(8, 3.41));
        pruefe(w2 == 0 && w8 > 0 && w8 > w8a, "Schaumkrönchen: keine unter 3 m/s; eine junge See bricht mehr als eine alte", f("W(2,9) %.4f %%, W(8, jung) %.3f %%, W(8, alt) %.3f %% (W_Z %.3f %%)", 100 * w2, 100 * w8, 100 * w8a, 100 * wz), "0, jung > alt > 0");
    }

    static double mssDirekt(double hs, double tp) {
        double fp = 1 / tp, fc = Windsee.F_KRAEUSEL, s = 0, n = 0;
        int k = 400_000;
        double lo = Math.log(0.01 * fp), hi = Math.log(500 * fp), d = (hi - lo) / k;
        for (int i = 0; i < k; i++) {
            double f = Math.exp(lo + (i + 0.5) * d), x = f / fp, sg = x <= 1 ? 0.07 : 0.09;
            double e = Math.pow(x, -5) * Math.exp(-1.25 * Math.pow(x, -4)) * Math.pow(3.3, Math.exp(-(x - 1) * (x - 1) / (2 * sg * sg))) * f * d;
            n += e;
            if (f <= fc) s += e * Math.pow(2 * Math.PI * f, 4) / (Windsee.G * Windsee.G);
        }
        return hs * hs / 16 * s / n;
    }

    // ------------------------------------------------------------------ Teil 2: Fetch

    static void teil2() {
        kopf("Teil 2 – Fetch in einer Testwelt (Prüfstein 3)");
        // Becken 4 km × 2 km, Zellen 20 m, Tiefe 2 m, ringsum 200 m Land; Insel 400 × 200 m in der Mitte
        int nx = 220, ny = 120;
        double dx = 20;
        float[] t = new float[nx * ny];
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                boolean land = i < 10 || i >= nx - 10 || j < 10 || j >= ny - 10;
                boolean insel = i >= 100 && i < 120 && j >= 55 && j < 65;
                t[i + nx * j] = land || insel ? 0f : 2f;
            }
        float[] f = new float[nx * ny], d = new float[nx * ny];
        // Wind von West: Fetch = Abstand vom Westufer (x = 200 m), hinter der Insel vom Ostrand der Insel (x = 2 400 m)
        Windsee.fetch(nx, ny, dx, dx, t, 1, 0, Windsee.OFFEN, f, d);
        double fehler = 0, fehlerLee = 0, tiefe = 0;
        for (int j = 12; j < ny - 12; j++)
            for (int i = 12; i < nx - 12; i++) {
                int c = i + nx * j;
                if (!(t[c] > 0)) continue;
                double x = (i + 0.5) * dx;
                boolean lee = j >= 55 && j < 65 && i >= 120;
                double soll = lee ? x - 2400 : x - 200;
                double e = Math.abs(f[c] - soll) / dx;
                if (lee) fehlerLee = Math.max(fehlerLee, e);
                else fehler = Math.max(fehler, e);
                tiefe = Math.max(tiefe, Math.abs(d[c] / f[c] - 2));
            }
        pruefe(fehler <= 1, "Wind von West: Fetch gegen den Abstand vom Westufer (Zellen)", f("größte Abweichung %.2f", fehler), "≤ 1");
        pruefe(fehlerLee <= 1, "Wind von West, im Lee der Insel: Fetch vom Ostrand der Insel (Zellen)", f("größte Abweichung %.2f", fehlerLee), "≤ 1");
        pruefe(tiefe < 1e-4, "gleiche Tiefe: mittlere Tiefe längs des Fetchs gleich 2 m", f("%.2e m", tiefe), "< 10⁻⁴");
        // Wind aus Südwest (nach Nordost): Abstand längs der Diagonale bis zum West- oder Südufer, Insel ausgenommen
        Windsee.fetch(nx, ny, dx, dx, t, 1, 1, Windsee.OFFEN, f, d);
        double fehlD = 0;
        int z = 0;
        for (int j = 12; j < ny - 12; j++)
            for (int i = 12; i < nx - 12; i++) {
                int c = i + nx * j;
                if (!(t[c] > 0)) continue;
                double x = (i + 0.5) * dx, y = (j + 0.5) * dx;
                double s = Math.min(x - 200, y - 200) * Math.sqrt(2);
                // Strahl gegen den Wind trifft die Insel? (Rechteck 2000–2400 × 1100–1300)
                double sIns = strahlInsel(x, y);
                if (sIns < s) continue;                                       // im Lee der Insel: ausgelassen
                fehlD = Math.max(fehlD, Math.abs(f[c] - s) / (dx * Math.sqrt(2)));
                z++;
            }
        pruefe(fehlD <= 1, "Wind aus Südwest: Fetch längs der Diagonale (Zellen der Diagonale, außerhalb des Lees der Insel)", f("größte Abweichung %.2f bei %d Zellen", fehlD, z), "≤ 1");
        // offene See am Rand: Fetch F_RAND + Weg
        float[] t2 = new float[50 * 20];
        Arrays.fill(t2, 3f);
        float[] f2 = new float[t2.length], d2 = new float[t2.length];
        Windsee.fetch(50, 20, 20, 20, t2, 1, 0, Windsee.OFFEN, f2, d2);
        pruefe(Math.abs(f2[49] - (Windsee.F_RAND + 50 * 20)) < 1 && Math.abs(d2[49] / f2[49] - 3) < 1e-4, "offene See am Westrand: Fetch F_RAND + Weg, Tiefe der Zelle",
                f("%.0f m", f2[49]), f("%.0f m", Windsee.F_RAND + 1000));
        // fein im groben gegen ein großes feines: dasselbe Becken in 10 m ganz, und nur der Ostteil in 10 m im groben (20 m)
        int fx = 200, fy = 200, gx = 440, gy = 240;
        double fdx = 10, ox = 2400, oy = 200;
        float[] tf = new float[fx * fy], tg = new float[gx * gy];
        for (int j = 0; j < gy; j++)
            for (int i = 0; i < gx; i++) {
                double x = (i + 0.5) * fdx, y = (j + 0.5) * fdx;
                boolean land = x < 200 || x >= 4200 || y < 200 || y >= 2200, insel = x >= 2000 && x < 2400 && y >= 1100 && y < 1300;
                tg[i + gx * j] = land || insel ? 0f : 2f;
            }
        for (int j = 0; j < fy; j++)
            for (int i = 0; i < fx; i++) tf[i + fx * j] = tg[(i + 240) + gx * (j + 20)];
        Windsee.Feld grob = new Windsee.Feld(nx, ny, dx, dx), fein = new Windsee.Feld(fx, fy, fdx, fdx), ganz = new Windsee.Feld(gx, gy, fdx, fdx);
        Windsee.Strahlen sg = Windsee.rechne(nx, ny, dx, dx, t, 8, 8, 2, null, 0, 0, 0, grob);
        Windsee.rechne(fx, fy, fdx, fdx, tf, 8, 8, 2, sg, ox, oy, 0, fein);
        Windsee.rechne(gx, gy, fdx, fdx, tg, 8, 8, 2, null, 0, 0, 0, ganz);
        double fm = 0, fu = 0;
        for (int j = 0; j < fy; j++)
            for (int i = 0; i < fx; i++) {
                double a = fein.hs[i + fx * j], b = ganz.hs[(i + 240) + gx * (j + 20)];
                if (!(b > 0.05)) continue;
                if (landNah(tg, gx, gy, i + 240, j + 20, 20)) fu = Math.max(fu, Math.abs(a / b - 1));
                else fm = Math.max(fm, Math.abs(a / b - 1));
            }
        pruefe(fm < 0.03, "feines Gitter (10 m) im groben (20 m) gegen das ganze Becken in 10 m, Wind aus WSW, ab 200 m vom Land: H_s", f("größte Abweichung %.2f %% (näher am Land %.1f %%)", 100 * fm, 100 * fu), "< 3 %");
        // wirksamer Fetch gegen genaue Strahlen (Schritte 0,5 m), an 300 Zellen des ganzen Beckens
        java.util.Random rnd = new java.util.Random(7);
        double th = Math.atan2(2, 8), ws = 0;
        List<Double> fern = new ArrayList<>();
        for (double a : Windsee.STRAHLEN) ws += Math.cos(Math.toRadians(a)) * Math.cos(Math.toRadians(a));
        List<Double> nah = new ArrayList<>();
        for (int zz = 0; zz < 600; zz++) {
            int i = rnd.nextInt(gx), j = rnd.nextInt(gy), c = i + gx * j;
            if (!(tg[c] > 0)) continue;
            double x = (i + 0.5) * fdx, y = (j + 0.5) * fdx, fs = 0;
            for (double a : Windsee.STRAHLEN) {
                double an = th + Math.toRadians(a), ux = Math.cos(an), uy = Math.sin(an), dd = 0;
                while (nassBecken(x - dd * ux, y - dd * uy) && dd < 1e5) dd += 0.5;
                fs += Math.cos(Math.toRadians(a)) * Math.cos(Math.toRadians(a)) * dd;
            }
            double soll = fs / ws, e = Math.abs(ganz.fetch[c] / soll - 1);
            if (landNah(tg, gx, gy, i, j, 20)) nah.add(e);
            else fern.add(e);
        }
        // Die Grenzen der Schatten (ein Strahl streift die Insel) verschmiert der Rückgriff über einige Zellen; darum das
        // 95-%-Quantil, nicht das Größte. Grenze 10 % nach der ersten Messung (8,1 %) gesetzt [G]: H_s ~ F^0,5 ändert sich halb so stark
        double[] fa = fern.stream().mapToDouble(Double::doubleValue).sorted().toArray(), na = nah.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        double f95 = fa[(int) (0.95 * (fa.length - 1))], n95 = na[(int) (0.95 * (na.length - 1))];
        pruefe(fa[fa.length / 2] < 0.01 && f95 < 0.10, "wirksamer Fetch gegen genaue Strahlen, ab 200 m vom Land (zufällige Zellen): Median, 95 %",
                f("%.1f %%, %.1f %% (größte %.1f %%, %d Zellen); näher am Land %.1f %%, %.1f %% (%d)", 100 * fa[fa.length / 2], 100 * f95, 100 * fa[fa.length - 1], fa.length,
                        100 * na[na.length / 2], 100 * n95, na.length), "< 1 %, < 10 %");
    }

    static boolean nassBecken(double x, double y) {
        boolean land = x < 200 || x >= 4200 || y < 200 || y >= 2200, insel = x >= 2000 && x < 2400 && y >= 1100 && y < 1300;
        return !(land || insel);
    }

    static boolean landNah(float[] t, int nx, int ny, int i, int j, int r) {
        for (int b = -r; b <= r; b++)
            for (int a = -r; a <= r; a++) {
                int ii = i + a, jj = j + b;
                if (ii < 0 || jj < 0 || ii >= nx || jj >= ny || !(t[ii + nx * jj] > 0)) return true;
            }
        return false;
    }

    /** Weg gegen einen Wind nach Nordost bis zur Insel (2000–2400 × 1100–1300), unendlich, wenn er sie nicht trifft. */
    static double strahlInsel(double x, double y) {
        for (double s = 0; s < 6000; s += 2) {
            double a = x - s / Math.sqrt(2), b = y - s / Math.sqrt(2);
            if (a >= 2000 && a < 2400 && b >= 1100 && b < 1300) return s;
            if (a < 0 || b < 0) break;
        }
        return Double.POSITIVE_INFINITY;
    }

    // ------------------------------------------------------------------ Teil 3: Feld über zwei Gitter

    static void teil3() {
        kopf("Teil 3 – das Feld über zwei Gitter (Windseefeld)");
        // G2 200 m über 40 × 30 km, G3 20 m wie Hooge (1 200 × 1 600), alles 2 m tief bis auf eine Insel
        Gitter g2 = Gitter.utm("G2", 32, 428000, 6011000, 200, 370, 430), g3 = Gitter.utm("G3", 32, 454000, 6025000, 20, 1200, 1600);
        float[] h2 = new float[g2.zellen()], h3 = new float[g3.zellen()];
        Arrays.fill(h2, 2f);
        for (int j = 0; j < g3.ny; j++)
            for (int i = 0; i < g3.nx; i++) {
                double x = g3.x0 + (i + 0.5) * g3.dx, y = g3.y0 + (j + 0.5) * g3.dy;
                boolean insel = Math.hypot(x - 470000, y - 6046500) < 1500;
                h3[i + g3.nx * j] = insel ? Float.NaN : (i % 2 == 0 && j % 2 == 0 ? 0.01f : 2f);   // jede vierte Teilzelle zu flach
            }
        Windseefeld w = Windseefeld.fuer(List.of(g2, g3));
        pruefe(w != null && w.netze.size() == 2 && w.gitter().get(1).dx == 40 && w.gitter().get(0).dx == 200, "Netze: G2 bleibt 200 m, G3 wird 40 m",
                w == null ? "keine" : w.gitter().toString(), "2 Netze, 200 m und 40 m");
        float[][] t = w.zusammen(new float[][] {h2, h3});
        int i40 = (int) ((473000 - 454000) / 40.0), j40 = (int) ((6046500 - 6025000) / 40.0);
        float tt = t[1][i40 + w.gitter().get(1).nx * j40];
        pruefe(Math.abs(tt - 2) < 1e-6, "Zusammenziehen: drei von vier Teilen nass, Tiefe ihr Mittel", f("%.3f m", tt), "2 m");
        long n0 = System.nanoTime();
        Windsee.Feld[] fe = w.felder(t, 8, 0);
        double ms = (System.nanoTime() - n0) / 1e6;
        System.out.printf(Locale.GERMAN, "  info   Dauer der Felder (G2 + G3 zu 40 m, %d + %d Zellen): %.0f ms%n", g2.zellen(), w.gitter().get(1).zellen(), ms);
        zeilen.add(f("info Dauer der Felder G2 + G3 (40 m): %.0f ms (Arbeitsumgebung, 2 Kerne)", ms));
        // an der Westküste der Insel (Luv) gegen die Ostküste (Lee); trockene Zellen am Ufer gefüllt
        Gitter n3 = w.gitter().get(1);
        double hLuv = wert(fe[1].hs, n3, 470000 - 1600, 6046500), hLee = wert(fe[1].hs, n3, 470000 + 1560, 6046500), hInnen = wert(fe[1].hs, n3, 470000, 6046500);
        double hFern = wert(fe[1].hs, n3, 470000 + 6000, 6046500);
        pruefe(hLuv > 3 * hLee && hFern > hLee, "Luv (West) gegen Lee (Ost) der Insel bei Westwind 8 m/s: H_s (m)", f("Luv %.3f, Lee %.3f, 6 km im Lee %.3f", hLuv, hLee, hFern), "Luv > 3 · Lee, wächst im Lee");
        pruefe(hInnen == 0, "Mitte der Insel (weiter als zwei Zellen vom Ufer) bleibt ohne Windsee", f("%.3f m", hInnen), "0");
        double hRand = wert(fe[1].hs, n3, 470000 - 1490, 6046500);
        pruefe(hRand > 0.5 * hLuv, "trockene Zelle am Ufer gefüllt (das Bild mittelt dort nicht zur Null)", f("%.3f gegen %.3f m", hRand, hLuv), "> halb so hoch");
        // Kräusel: am Lee-Ufer (erste nasse Zelle östlich der Insel) gedämpft, im Luv voll; im Netz die Länge der Richtung
        double kLee = wert(fe[1].kraeusel, n3, 470000 + 1505, 6046500), kLuv = wert(fe[1].kraeusel, n3, 470000 - 1600, 6046500);
        pruefe(kLee < 0.8 && kLuv > 0.99 && Math.abs(Windsee.kraeusel(25) - (1 - Math.exp(-1))) < 1e-12, "Faktor der Kräusel: Lee-Ufer gedämpft, Luv voll; 1 − exp(−F/25 m)",
                f("Lee %.2f, Luv %.3f", kLee, kLuv), "Lee < 0,8, Luv > 0,99");
        Seegangsnetz sn = w.netze.get(1);
        w.zu(0, 0, 8, 0);                                                         // ohne Stand: nichts
        float[] hs1 = {0.2f, 0.2f}, tp1 = {1.5f, 1.5f}, dir1 = {270f, 270f}, z1 = {0f, 0f}, k1 = {0.25f, 1f};
        Seegangsnetz klein = new Seegangsnetz(Gitter.utm("klein", 32, 0, 0, 40, 2, 1));
        klein.stand(0, hs1, tp1, dir1, z1, z1, k1);
        double l0 = Math.hypot(klein.werte[0][2 * 2], klein.werte[0][3 * 2]), l1 = Math.hypot(klein.werte[0][2 * 2 + 1], klein.werte[0][3 * 2 + 1]);
        pruefe(sn.kraeuselImVektor && Math.abs(l0 - 0.25) < 1e-6 && Math.abs(l1 - 1) < 1e-6, "Seegangsnetz: die Länge der Richtung trägt den Faktor (Netze der Windsee gekennzeichnet)",
                f("%.3f, %.3f", l0, l1), "0,25, 1");
    }

    static double wert(float[] a, Gitter g, double ost, double nord) {
        int i = (int) ((ost - g.x0) / g.dx), j = (int) ((nord - g.y0) / g.dy);
        return a[i + g.nx * j];
    }

    // ------------------------------------------------------------------ Teil 4: gegen physics.waves im Archiv

    static void teil4(Szenen sz) throws Exception {
        kopf("Teil 4 – Windsee gegen physics.waves im Archiv „Ruhiger Tag mit Seegang“ (Prüfstein 2)");
        Szenario s = szenario(sz, "ruhigsee");
        try (Archivquelle q = new Archivquelle(s.archiv.toPath())) {
            List<Gitter> alle = q.gitter(), utm = new ArrayList<>();
            List<Integer> idx = new ArrayList<>();
            for (int k = 0; k < alle.size(); k++) if (alle.get(k).lage == Gitter.Lage.UTM) { utm.add(alle.get(k)); idx.add(k); }
            Windseefeld w = Windseefeld.fuer(utm);
            List<Gitter> sg = q.seegangGitter();
            int fein = sg.size() - 1;
            Gitter g3w = sg.get(fein), wg = q.windGitter();
            double[] zs = q.zeiten(), zw = q.seegangZeiten();
            List<Double> alleQ = new ArrayList<>(), alleT = new ArrayList<>();
            for (int stunde : new int[] {9, 12, 15}) {
                double ts = zeit(q, zs, "2026-10-30T" + (stunde < 10 ? "0" : "") + stunde + ":00:00Z"), tw = naechste(zw, ts);
                float[][] h = new float[utm.size()][];
                for (int k = 0; k < utm.size(); k++) {
                    Gitter g = utm.get(k);
                    float[] eta = new float[g.zellen()], age = new float[g.zellen()];
                    h[k] = new float[g.zellen()];
                    q.stand(ts, idx.get(k), eta, h[k], age);
                }
                float[] u = new float[wg.zellen()], v = new float[wg.zellen()];
                q.wind(ts, u, v);
                double[] uv = {bilinear(wg, u, 470500, 6046500), bilinear(wg, v, 470500, 6046500)};
                Windsee.Feld[] fe = w.felder(w.zusammen(h), uv[0], uv[1]);
                Gitter n3 = w.gitter().get(w.gitter().size() - 1);
                float[][] fa = new float[5][g3w.zellen()];
                q.seegang(tw, fein, fa);
                // die Tiefe aus dem Wasser von G3 an der Mitte der Zelle von G3w
                Gitter g3 = utm.get(utm.size() - 1);
                for (Gitter g : utm) if (g.dx == 20) g3 = g;
                float[] h3 = h[utm.indexOf(g3)];
                List<Double> qs = new ArrayList<>(), qt = new ArrayList<>();
                for (int j = 0; j < g3w.ny; j++)
                    for (int i = 0; i < g3w.nx; i++) {
                        int c = i + g3w.nx * j;
                        double x = g3w.x0 + (i + 0.5) * g3w.dx, y = g3w.y0 + (j + 0.5) * g3w.dy;
                        double tiefe = bilinear(g3, h3, x, y), ha = fa[0][c];
                        if (!(tiefe >= 0.5) || !(ha >= 0.05)) continue;
                        double hw = bilinear(n3, fe[fe.length - 1].hs, x, y), tw2 = bilinear(n3, fe[fe.length - 1].tp, x, y);
                        if (!(hw > 0)) continue;
                        qs.add(hw / ha);
                        if (fa[1][c] > 0) qt.add(tw2 / fa[1][c]);
                    }
                double[] m = quantile(qs), mt = quantile(qt);
                alleQ.addAll(qs);
                alleT.addAll(qt);
                String txt = f("%02d UTC: Wind %.1f m/s aus %.0f°, %d Zellen; H_s Windsee/Archiv Median %.2f (25 %% %.2f, 75 %% %.2f); T_p Median %.2f",
                        stunde, Math.hypot(uv[0], uv[1]), (Math.toDegrees(Math.atan2(-uv[0], -uv[1])) + 360) % 360, qs.size(), m[1], m[0], m[2], mt[1]);
                System.out.println("  info   " + txt);
                zeilen.add("info " + txt);
            }
            double[] m = quantile(alleQ);
            pruefe(m[1] >= 0.5 && m[1] <= 2, "Prüfstein 2: Median H_s(Windsee)/H_s(physics.waves) über G3w, Tiefe ≥ 0,5 m, H_s ≥ 5 cm, 9/12/15 UTC",
                    f("%.2f (25 %% %.2f, 75 %% %.2f; %d Werte); T_p %.2f", m[1], m[0], m[2], alleQ.size(), quantile(alleT)[1]), "0,5 … 2");
        }
    }

    // ------------------------------------------------------------------ Teil 5: im Bild

    record Ansicht(String name, double ost, double nord, double ueber, double richtung, double neigung, double winkel) { }

    static void teil5(Szenen sz, double wind) throws Exception {
        kopf("Teil 5 – im Bild, „Ruhiger Tag“ ohne Seegang im Archiv (Prüfsteine 10, 11; Bilder)");
        Szenario s = szenario(sz, "ruhig"), sSee = szenario(sz, "ruhigsee");
        double tHw;
        try (Archivquelle q = new Archivquelle(s.archiv.toPath())) {
            tHw = hochwasser(q, 468150, 6047660);
            System.out.printf(Locale.GERMAN, "  info   Hochwasser an der Westspitze: %s%n", Instant.ofEpochMilli(Math.round(q.start.toEpochMilli() + tHw * 1000)));
        }
        Ansicht[] ans = {
                new Ansicht("Luv_Westspitze", 468292, 6047691, 2.0, 259, -6, 60),
                new Ansicht("Lee_Vorland", 472440, 6046360, 2.0, 80, -6, 60),
                new Ansicht("Oben", 470400, 6044300, 300, 20, -20, 60)};
        double[] w = {wind, 0};                                                  // aus West
        int B = 960, H = 540;
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            // aus: keine Netze (Prüfstein 10)
            Windseefeld.AN = false;
            b.oeffne(s);
            b.bild().windFest = w;
            double t = tHw;
            pruefe(b.bild().windsee() == null && b.wasserbild().seeNetze().isEmpty(), "Prüfstein 10: Windsee aus – kein Netz des Seegangs im Bild", f("%d Netze", b.wasserbild().seeNetze().size()), "0");
            float[][] aus = new float[ans.length][];
            double[] ev = new double[ans.length];
            for (int a = 0; a < ans.length; a++) {
                Blick bl = blick(b, ans[a], B, H);
                b.standbild(bl, t);
                ev[a] = b.belichtung().ev();
                aus[a] = fest(b, bl, t, ev[a]);
            }
            // Windstille: mit Windsee gleich aus? (P8b: ohne Seegang ist Stufe 2 das Bild der Stufe 1)
            b.bild().windFest = new double[] {0, 0};
            Blick bs = blick(b, ans[0], B, H);
            b.standbild(bs, t);
            double evS = b.belichtung().ev();
            float[] stillAus = fest(b, bs, t, evS);
            Windseefeld.AN = true;
            b.oeffne(s);
            b.bild().windFest = new double[] {0, 0};
            b.standbild(bs, t);
            float[] stillAn = fest(b, bs, t, evS);
            double dS = abstand(stillAus, stillAn);
            pruefe(dS == 0, "Prüfstein 10: Windsee bei Windstille gleich Windsee aus (Luv, feste Belichtung)", f("größter Unterschied %.2e", dS), "bitgleich");
            // an
            b.bild().windFest = w;
            pruefe(b.bild().windsee() != null && b.wasserbild().seeNetze().size() == 2, "Windsee an: zwei Netze im Bild (G2, G3)", f("%d Netze", b.wasserbild().seeNetze().size()), "2");
            for (int a = 0; a < ans.length; a++) {
                Blick bl = blick(b, ans[a], B, H);
                float[] an = fest(b, bl, t, ev[a]);
                double[] ws = b.wasserUndSeegang(ans[a].ost + 150 * Math.sin(Math.toRadians(ans[a].richtung)), ans[a].nord + 150 * Math.cos(Math.toRadians(ans[a].richtung)));
                String txt = f("%s: 150 m voraus Wasser %s, H_s %.3f m; Unterschied an/aus im Mittel %.4f", ans[a].name,
                        Double.isNaN(ws[0]) ? "keines" : f("%.2f m NHN", ws[0]), ws[1], mittelAbstand(an, aus[a]));
                System.out.println("  info   " + txt);
                zeilen.add("info " + txt);
                paar(an, aus[a], B, H, "S10a_" + ans[a].name + ".png", f("%s – links mit Windsee (West %.0f m/s), rechts ohne; %s", ans[a].name, wind, b.uhr().start.plusMillis(Math.round(t * 1000))));
            }
            Windseefeld wf = b.bild().windsee();
            String d = f("%.2f s je Rechnung (G2 + G3 zu 40 m, %d Rechnungen)", wf.dauer, wf.rechnungen);
            System.out.println("  info   Dauer der Windsee: " + d);
            zeilen.add("info Dauer der Windsee: " + d);
            // Luv gegen Lee im Feld
            Windsee.Feld[] fe = wf.letzte;
            Gitter n3 = wf.gitter().get(wf.gitter().size() - 1);
            double hLuv = bilinear(n3, fe[fe.length - 1].hs, 468000, 6047700), hLee = bilinear(n3, fe[fe.length - 1].hs, 472700, 6046500);
            pruefe(hLuv > hLee, "Luv vor der Westspitze höher als Lee vor dem Vorland im Osten (H_s, m)", f("Luv %.3f, Lee %.3f", hLuv, hLee), "Luv > Lee");
            // keine Brecher aus P13c (25-m-Blöcke) in Szenen mit Windsee (Befund L8a: Platten auf dem Wasser)
            b.standbild(blick(b, ans[0], B, H), t);
            var bb = b.brandungsbild();
            pruefe(bb == null || (bb.letzteScheitel == 0 && bb.letzteErwartet), "Szenen mit Windsee: keine Brecher aus P13c (Luv; bis S10b)", bb == null ? "keine Kanten" : f("%d Scheitel", bb.letzteScheitel), "0");
            // Kosten in 1080p (Prüfstein 11)
        }
        double[] k = kosten(sz, s, tHw, w, ans[0]), ko = kosten(sz, s, tHw, w, ans[2]);
        pruefe(k[1] - k[0] <= 1.0, "Prüfstein 11: Kosten der Windsee je Bild in 1080p, Luv (ms)", f("an %.2f, aus %.2f, Unterschied %.2f; von oben %.2f", k[1], k[0], k[1] - k[0], ko[1] - ko[0]), "≤ 1");
        // Wechsel des Szenarios: Netze der Windsee weg, die des Archivs da (B1)
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 320, 180)) {
            b.oeffne(s);
            int n1 = b.wasserbild().seeNetze().size();
            b.oeffne(sSee);
            List<Seegangsnetz> l = b.wasserbild().seeNetze();
            boolean nurArchiv = l.stream().noneMatch(x -> x.gitter.name.startsWith("Windsee"));
            b.oeffne(szenario(sz, "sturm"));
            int n3 = b.wasserbild().seeNetze().size();
            pruefe(n1 == 2 && nurArchiv && !l.isEmpty() && n3 == 2 && b.bild().windsee() != null, "B1: Wechsel ruhig → ruhigsee → sturm nimmt die Netze des vorigen mit",
                    f("%d, %s, %d", n1, l.stream().map(x -> x.gitter.name).toList(), n3), "2, nur Archiv, 2");
        }
    }

    /**
     * Dauer eines Bilds (ms) in 1920 × 1080, {aus, an}: eine Bühne mit Windsee; im Wechsel Seegang im Bild aus (Stufe 1, wie
     * ohne Windsee) und an, je ein Standbild (12 Bilder), sechs Runden nach zwei zum Anlaufen; der Median je Art. Seit L8a2:
     * zwei Bühnen nacheinander maßen die Schwankung der Karte mit (L8a −0,8 ms, L8a2 +5,4 ms).
     */
    static double[] kosten(Szenen sz, Szenario s, double t, double[] wind, Ansicht a) throws Exception {
        double[] r = new double[2];
        Windseefeld.AN = true;
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 1920, 1080)) {
            b.oeffne(s);
            b.bild().windFest = wind;
            Blick bl = blick(b, a, 1920, 1080);
            b.standbild(bl, t);
            b.standbild(bl, t);
            // drei Arten: Seegang aus (wie ohne Windsee), an, an ohne Höhe der langen Wellen (Brandung aus: nur Normale, P8b)
            double[][] m = new double[3][6];
            double[] r3 = new double[3];
            for (int i = 0; i < 6; i++)
                for (int v = 0; v < 3; v++) {
                    b.wasserbild().seegang = v >= 1;
                    b.brandung(v != 2);
                    long n0 = System.nanoTime();
                    b.standbild(bl, t);
                    m[v][i] = (System.nanoTime() - n0) / 1e6 / 12;
                }
            b.wasserbild().seegang = true;
            b.brandung(true);
            for (int v = 0; v < 3; v++) {
                Arrays.sort(m[v]);
                r3[v] = 0.5 * (m[v][2] + m[v][3]);
            }
            r[0] = r3[0];
            r[1] = r3[1];
            String txt = f("Dauer je Bild in 1080p, %s (Median aus 6 Standbildern / 12, im Wechsel): aus %.2f ms (%.2f … %.2f), an %.2f ms (%.2f … %.2f), an ohne Höhe %.2f ms (%.2f … %.2f)",
                    a.name, r3[0], m[0][0], m[0][5], r3[1], m[1][0], m[1][5], r3[2], m[2][0], m[2][5]);
            System.out.println("  info   " + txt);
            zeilen.add("info " + txt);
            // Bild an gegen an ohne Höhe (feste Belichtung), zur Sichtprüfung
            b.standbild(bl, t);
            double ev = b.belichtung().ev();
            float[] mit = fest(b, bl, t, ev);
            b.brandung(false);
            float[] ohne = fest(b, bl, t, ev);
            b.brandung(true);
            paar(verkleinert(mit, 1920, 1080), verkleinert(ohne, 1920, 1080), 960, 540, "S10a_Hoehe_" + a.name + ".png", a.name + " – links mit Höhe der langen Wellen, rechts nur Normale (Brandung aus)");
        }
        return r;
    }

    static Blick blick(Buehne b, Ansicht a, int B, int H) {
        double boden = b.gelaende.hoehe(a.ost, a.nord, 1);
        double z = a.ueber >= 100 ? a.ueber : Math.max(boden, 0) + a.ueber;
        return new Blick(a.ost, a.nord, z, a.richtung, a.neigung, a.winkel).groesse(B, H);
    }

    /** Ein Standbild mit fester Belichtung ev. */
    static float[] fest(Buehne b, Blick bl, double t, double ev) {
        var bel = b.belichtung();
        double eMin = bel.evMin, eMax = bel.evMax;
        bel.evMin = bel.evMax = ev;
        bel.setze(ev);
        float[] p = b.standbild(bl, t);
        bel.evMin = eMin;
        bel.evMax = eMax;
        return p;
    }

    static double hochwasser(Archivquelle q, double ost, double nord) throws Exception {
        List<Gitter> g = q.gitter();
        int k3 = -1;
        for (int k = 0; k < g.size(); k++) if (g.get(k).lage == Gitter.Lage.UTM && g.get(k).dx == 20) k3 = k;
        Gitter g3 = g.get(k3);
        double[] zs = q.zeiten();
        double best = -1e9, tb = zs[0];
        float[] eta = new float[g3.zellen()], h = new float[g3.zellen()], age = new float[g3.zellen()];
        for (double ts : zs) {
            double stunde = (q.start.toEpochMilli() / 1000.0 + ts) % 86400 / 3600;
            if (stunde < 8 || stunde > 16) continue;                       // bei Tag
            q.stand(ts, k3, eta, h, age);
            double e = bilinear(g3, eta, ost, nord);
            if (e > best) { best = e; tb = ts; }
        }
        return tb;
    }

    // ------------------------------------------------------------------ Hilfen

    static Szenario szenario(Szenen sz, String k) {
        for (Szenario x : sz.szenarien()) if (x.schluessel.equals(k)) return x;
        throw new IllegalArgumentException("kein Szenario " + k);
    }

    static double zeit(Archivquelle q, double[] zs, String iso) {
        double t = (Instant.parse(iso).toEpochMilli() - q.start.toEpochMilli()) / 1000.0;
        return naechste(zs, t);
    }

    static double naechste(double[] zs, double t) {
        double b = zs[0];
        for (double z : zs) if (Math.abs(z - t) < Math.abs(b - t)) b = z;
        return b;
    }

    static double bilinear(Gitter g, float[] a, double ost, double nord) {
        double x = (ost - g.x0) / g.dx - 0.5, y = (nord - g.y0) / g.dy - 0.5;
        x = Math.max(0, Math.min(g.nx - 1, x));
        y = Math.max(0, Math.min(g.ny - 1, y));
        int i = Math.max(0, Math.min(g.nx - 2, (int) x)), j = Math.max(0, Math.min(g.ny - 2, (int) y));
        double fx = x - i, fy = y - j;
        double v00 = a[i + g.nx * j], v10 = a[i + 1 + g.nx * j], v01 = a[i + g.nx * (j + 1)], v11 = a[i + 1 + g.nx * (j + 1)];
        if (Double.isNaN(v00) || Double.isNaN(v10) || Double.isNaN(v01) || Double.isNaN(v11)) return a[(int) Math.round(x) + g.nx * (int) Math.round(y)];
        return (1 - fy) * ((1 - fx) * v00 + fx * v10) + fy * ((1 - fx) * v01 + fx * v11);
    }

    static double[] quantile(List<Double> l) {
        if (l.isEmpty()) return new double[] {Double.NaN, Double.NaN, Double.NaN};
        double[] a = l.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return new double[] {a[a.length / 4], a[a.length / 2], a[3 * a.length / 4]};
    }

    static double abstand(float[] a, float[] b) {
        double m = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            double d = Math.abs(a[i] - b[i]);
            if (d > m) m = d;
        }
        return a.length == b.length ? m : Double.POSITIVE_INFINITY;
    }

    static double mittelAbstand(float[] a, float[] b) {
        double s = 0;
        int n = 0;
        for (int i = 0; i < a.length; i += 4) {
            double d = Math.abs(a[i] - b[i]) + Math.abs(a[i + 1] - b[i + 1]) + Math.abs(a[i + 2] - b[i + 2]);
            if (Double.isNaN(d)) continue;
            s += d / 3;
            n++;
        }
        return s / Math.max(1, n);
    }

    static void paar(float[] links, float[] rechts, int B, int H, String name, String titel) throws Exception {
        BufferedImage im = new BufferedImage(2 * B, H + 20, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.drawImage(bild(links, B, H), 0, 20, null);
        g.drawImage(bild(rechts, B, H), B, 20, null);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g.drawString(titel, 4, 14);
        g.dispose();
        ImageIO.write(im, "png", new File("docs/status/" + name));
    }

    /** Halbiert ein Bild (Mittel aus 2 × 2). */
    static float[] verkleinert(float[] p, int B, int H) {
        int b = B / 2, h = H / 2;
        float[] q = new float[4 * b * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < b; x++)
                for (int c = 0; c < 4; c++)
                    q[4 * (y * b + x) + c] = 0.25f * (p[4 * ((2 * y) * B + 2 * x) + c] + p[4 * ((2 * y) * B + 2 * x + 1) + c] + p[4 * ((2 * y + 1) * B + 2 * x) + c] + p[4 * ((2 * y + 1) * B + 2 * x + 1) + c]);
        return q;
    }

    static BufferedImage bild(float[] p, int B, int H) {
        BufferedImage im = new BufferedImage(B, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++)
            for (int x = 0; x < B; x++) {
                int k = 4 * (y * B + x);
                int r = BlickBefund.c(p[k]), g = BlickBefund.c(p[k + 1]), bl = BlickBefund.c(p[k + 2]);
                if (Float.isNaN(p[k])) { r = 255; g = 0; bl = 255; }
                im.setRGB(x, y, (r << 16) | (g << 8) | bl);
            }
        return im;
    }

    static void kopf(String s) {
        System.out.println();
        System.out.println("== " + s);
        zeilen.add("== " + s);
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
