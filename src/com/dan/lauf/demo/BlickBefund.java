package com.dan.lauf.demo;

import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Instant;
import java.util.Locale;

/**
 * Befund W6 (Wetter-Werkbuch 9): der steile Blick hinab dicht über dem Wasser. Seit Wetter W4 bekannt: ein Auge wenige
 * Meter über dem Wasser, Neigung −35° bis −50°, zeigte kein Gelände und kein Wasser (Prüfblicke an der Brandung vor dem
 * Japsand und über der Prielmündung). Dieser Lauf rechnet je Ort eine Tafel: Augenhöhe 1, 3, 10 und 50 m über dem Wasser
 * (ohne Wasser über dem Boden), Neigung −5° bis −89°; je Bild Leuchte, Streuung, NaN, Belichtung. An der kritischen Stelle
 * (3 m, −50°) dazu Varianten: ohne Brandung, ohne Spiegel, ohne Häuser und Bewuchs.
 * <p>
 * Befund W6a: Die zwei Prüfblicke aus W4 lagen über trockenem Sand (Japsand-Rand +1,29 m, Sand an der Prielmündung
 * +1,47 m; Hochwasser 1,24 m), und der war aus wenigen Metern glatt und einfarbig. Seit W6b je Ort mit Sand zwei
 * Prüfsteine: Nahstruktur des Sands an gegen aus (+3 m, −50°; +1 m, −89°): Streuung > 0,012, Mittel ± 5 %. Seit W6d dazu
 * die Windrippel quer zum Wind der Szene (West gegen Nord) und die Regel ihrer Richtung; seit W6f Länge und Lage ihrer
 * Streifen im Bild.
 * <pre>BlickBefund [--szenen …\Hooge.szenen] [--zeit 2026-10-30T15:00:00Z]</pre>
 * Ausgaben: docs/status/W6_Blick_&lt;Ort&gt;.png (Tafel), Text auf der Konsole.
 */
public final class BlickBefund {
    static final int B = 480, H = 270;
    static final double[] HOEHEN = {1, 3, 10, 50};
    static final double[] NEIGUNGEN = {-5, -20, -35, -50, -70, -89};

    record Ort(String name, double ost, double nord, double richtung) { }

    public static void main(String[] args) throws Exception {
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", zeit = "2026-10-30T15:00:00Z";
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
            if (args[i].equals("--zeit") && i + 1 < args.length) zeit = args[++i];
        }
        new File("docs/status").mkdirs();
        Szenen sz = Szenen.lies(new File(datei));
        Szenario s = null;
        for (Szenario x : sz.szenarien()) if (x.schluessel.equals("ruhig")) s = x;
        Ort[] orte = {
                new Ort("Brandung", 466300, 6047300, 265),          // wie ansicht.brandung (dort 8 m, −3°)
                new Ort("Prielmuendung", 466600, 6043700, 350),     // wie ansicht.prielmuendung (dort 500 m, −30°)
                new Ort("Westspitze", 468150, 6047660, 259),        // vor dem Deich der Westspitze
                new Ort("Rippel", 468990, 6045410, 250)};           // wie ansicht.rippel (Watt, dort 1,2 m über Boden)
        long n0 = System.nanoTime();
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(s);
            double t = (Instant.parse(zeit).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            System.out.printf(Locale.GERMAN, "BlickBefund – Szenario %s, %s, %d × %d%n", s.name, zeit, B, H);
            for (Ort o : orte) {
                double boden = b.gelaende.hoehe(o.ost, o.nord, 1);
                b.standbild(new Blick(o.ost, o.nord, Math.max(boden, 0) + 20, o.richtung, -20, 55).groesse(B, H), t);   // Wasser des Orts geladen
                double[] wa = b.wasserUndSeegang(o.ost, o.nord);
                double basis = Double.isNaN(wa[0]) ? boden : Math.max(boden, wa[0] + 0.5 * wa[1]);
                System.out.printf(Locale.GERMAN, "%n== %s: O %.0f, N %.0f, Boden %.2f m NHN, Wasser %s, Hs %.2f m, Bezug %.2f m NHN%n", o.name, o.ost, o.nord, boden,
                        Double.isNaN(wa[0]) ? "keines" : String.format(Locale.GERMAN, "%.2f m NHN", wa[0]), wa[1], basis);
                BufferedImage tafel = new BufferedImage(HOEHEN.length * B / 2, NEIGUNGEN.length * H / 2 + 20, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = tafel.createGraphics();
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
                for (int j = 0; j < NEIGUNGEN.length; j++)
                    for (int i = 0; i < HOEHEN.length; i++) {
                        Blick bl = new Blick(o.ost, o.nord, basis + HOEHEN[i], o.richtung, NEIGUNGEN[j], 55).groesse(B, H);
                        float[] p = b.standbild(bl, t);
                        double[] k = kennzahlen(p);
                        double ev = b.belichtung().ev();
                        System.out.printf(Locale.GERMAN, "  +%4.0f m  %4.0f°  Leuchte %.3f  Streuung %.3f  NaN %6d  dunkel %5.1f %%  EV %6.2f%n",
                                HOEHEN[i], NEIGUNGEN[j], k[0], k[1], (long) k[2], 100 * k[3], ev);
                        g.drawImage(bild(p).getScaledInstance(B / 2, H / 2, java.awt.Image.SCALE_SMOOTH), i * B / 2, 20 + j * H / 2, null);
                        g.setColor(Color.YELLOW);
                        g.drawString(String.format(Locale.GERMAN, "+%.0f m %.0f°", HOEHEN[i], NEIGUNGEN[j]), i * B / 2 + 4, 20 + j * H / 2 + 13);
                    }
                g.setColor(Color.WHITE);
                g.drawString(o.name + String.format(Locale.GERMAN, " – Bezug %.2f m NHN, Spalten Höhe darüber, Zeilen Neigung", basis), 4, 14);
                g.dispose();
                ImageIO.write(tafel, "png", new File("docs/status/W6_Blick_" + o.name + ".png"));
                // Varianten an der kritischen Stelle
                Blick bl = new Blick(o.ost, o.nord, basis + 3, o.richtung, -50, 55).groesse(B, H);
                String[] namen = {"alles", "ohne Brandung", "ohne Spiegel", "ohne Häuser und Bewuchs"};
                for (int v = 0; v < namen.length; v++) {
                    b.brandung(v != 1);
                    b.spiegeln(v != 2);
                    b.haeuser(v != 3);
                    b.bewuchs(v != 3);
                    float[] p = b.standbild(bl, t);
                    double[] k = kennzahlen(p);
                    System.out.printf(Locale.GERMAN, "  Variante +3 m −50° %-24s Leuchte %.3f  Streuung %.3f  NaN %6d  dunkel %5.1f %%  EV %6.2f%n",
                            namen[v], k[0], k[1], (long) k[2], 100 * k[3], b.belichtung().ev());
                    if (v == 0) ImageIO.write(bild(p), "png", new File("docs/status/W6_Blick_" + o.name + "_3m_50.png"));
                }
                b.brandung(true);
                b.spiegeln(true);
                b.haeuser(true);
                b.bewuchs(true);
                // seit W6b: die Nahstruktur des Sands, an und aus (+3 m, −50°; +1 m, −89°)
                for (double[] hn : new double[][] {{3, -50}, {1, -89}}) {
                    Blick bs = new Blick(o.ost, o.nord, basis + hn[0], o.richtung, hn[1], 55).groesse(B, H);
                    // seit W6c: mit fester Belichtung (der des Bilds ohne Struktur), sonst regelt jedes Bild für sich
                    var bel = b.belichtung();
                    double eMin = bel.evMin, eMax = bel.evMax;
                    b.gelaendebild().sandStruktur = 0;
                    double[] k0 = kennzahlen(b.standbild(bs, t));
                    double ev = bel.ev();
                    bel.evMin = bel.evMax = ev;
                    bel.setze(ev);
                    k0 = kennzahlen(b.standbild(bs, t));
                    b.gelaendebild().sandStruktur = 1;
                    bel.setze(ev);
                    float[] p1 = b.standbild(bs, t);
                    double[] k1 = kennzahlen(p1);
                    bel.evMin = eMin;
                    bel.evMax = eMax;
                    double q = k1[0] / k0[0];
                    boolean sand = Double.isNaN(wa[0]);                     // trockener Sand am Ort (Brandung, Prielmündung)
                    String was = String.format(Locale.GERMAN, "Sand +%.0f m %.0f°: Streuung %.3f (aus %.3f), Leuchte %.3f gegen %.3f (× %.3f)", hn[0], hn[1], k1[1], k0[1], k1[0], k0[0], q);
                    // Grenze seit W6c nach der Messung in Lauf W6b (zarte Fassung 0,009–0,010, ohne Struktur 0,000–0,003)
                    if (sand) pruefe(k1[1] > 0.012 && Math.abs(q - 1) < 0.05, "W6c: " + o.name + " – trockener Sand zeigt von nahem Struktur, das Mittel bleibt (feste Belichtung)", was, "Streuung > 0,012, × 1 ± 0,05");
                    else System.out.println("         " + o.name + " (Wasser am Ort): " + was);
                    if (hn[0] == 3) ImageIO.write(bild(p1), "png", new File("docs/status/W6_Sand_" + o.name + "_3m_50.png"));
                }
            }
        }
        // seit W6d: die Windrippel quer zum Wind der Szene – auf dem hohen, trockenen Japsand (der höchste Punkt im Raster;
        // am Hochwassersaum ist der Sand nass, dort gibt es zu Recht keine Windrippel), Wind aus West gegen aus Nord (8 m/s)
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(s);
            double t = (Instant.parse(zeit).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            double be = 0, bn = 0, bh = -99;
            for (double e = 465800; e <= 467400; e += 50)
                for (double nn = 6046400; nn <= 6047900; nn += 50) {
                    double hh = b.gelaende.hoehe(e, nn, 1);
                    if (hh > bh && hh < 10) { bh = hh; be = e; bn = nn; }
                }
            Blick bs = new Blick(be, bn, bh + 1, 0, -89, 55).groesse(B, H);
            b.standbild(bs, t);
            double[] wa = b.wasserUndSeegang(be, bn);
            System.out.printf(Locale.GERMAN, "%n== Japsand hoch: O %.0f, N %.0f, Boden %.2f m NHN, Wasser %s%n", be, bn, bh,
                    Double.isNaN(wa[0]) ? "keines" : String.format(Locale.GERMAN, "%.2f m NHN", wa[0]));
            var bel = b.belichtung();
            float[][] pw = new float[2][];
            double[] rr = new double[2], an = new double[2], pe = new double[2];
            double ev = Double.NaN;
            for (int w = 0; w < 2; w++) {
                b.bild().windAussen = w == 0 ? new double[] {8, 0} : new double[] {0, -8};
                b.standbild(bs, t - 60);                                    // Sprung zurück: die Rippel stehen gleich quer zum Wind
                if (w == 0) {
                    b.standbild(bs, t);
                    ev = bel.ev();
                    bel.evMin = bel.evMax = ev;
                }
                bel.setze(ev);
                pw[w] = b.standbild(bs, t);
                rr[w] = b.gelaendebild().rippelRichtung();
                an[w] = anisotropie(pw[w]);
                pe[w] = periode(pw[w], w == 0);
            }
            b.bild().windAussen = null;
            double d = 0;
            int n = pw[0].length / 4;
            for (int k = 0; k < n; k++) d += Math.abs(0.2126 * (pw[0][4 * k] - pw[1][4 * k]) + 0.7152 * (pw[0][4 * k + 1] - pw[1][4 * k + 1]) + 0.0722 * (pw[0][4 * k + 2] - pw[1][4 * k + 2]));
            d /= n;
            pruefe(Math.abs(Math.toDegrees(rr[0])) < 1 && Math.abs(Math.toDegrees(rr[1]) + 90) < 1 && d > 0.003,
                    "W6d: Japsand hoch – die Windrippel stehen quer zum Wind der Szene (Wind aus West, dann aus Nord, je 8 m/s; +1 m, senkrecht hinab, Norden oben)",
                    String.format(Locale.GERMAN, "Richtung %.1f° und %.1f°, mittlerer Abstand der Bilder %.4f; Verlauf quer/längs (|∂x| / |∂y|) %.2f und %.2f",
                            Math.toDegrees(rr[0]), Math.toDegrees(rr[1]), d, an[0], an[1]), "0°, −90°, > 0,003");
            // seit W6f: Länge und Lage der Streifen im Bild (Lauf W6e: Abstand der Bilder groß genug, aber die Rippel waren je
            // nach Ort zwei- bis zehnmal zu fein, im Nordwind kreuz und quer); 10 cm bei 1 m über dem Sand, senkrecht hinab
            double px = 2 * Math.tan(Math.toRadians(bs.bildwinkel) / 2) * 1.0 / H, soll = 0.1 / px;
            pruefe(an[0] > 2 && an[1] < 0.5 && Math.abs(pe[0] / soll - 1) < 0.2 && Math.abs(pe[1] / soll - 1) < 0.2,
                    "W6f: Japsand hoch – Streifen der Rippel im Bild (geglättet): bei Westwind senkrecht, bei Nordwind waagrecht, Länge 10 cm",
                    String.format(Locale.GERMAN, "Verlauf quer/längs (|∂x| / |∂y|) %.2f und %.2f; Periode %.1f und %.1f Bildpunkte (10 cm: %.1f)",
                            an[0], an[1], pe[0], pe[1], soll), "> 2 und < 0,5; je ± 20 %");
            ImageIO.write(bild(pw[0]), "png", new File("docs/status/W6_Rippel_Japsand_West.png"));
            ImageIO.write(bild(pw[1]), "png", new File("docs/status/W6_Rippel_Japsand_Nord.png"));
        }
        // seit W6d: die Regel der Rippelrichtung (rein gerechnet)
        double r0 = com.dan.render.terrain.Gelaendebild.rippelNach(Double.NaN, 8, 0, Double.NaN);
        double r1 = com.dan.render.terrain.Gelaendebild.rippelNach(r0, 0, 8, 600);
        double r2 = com.dan.render.terrain.Gelaendebild.rippelNach(r1, 3, 3, 3600);
        double r3 = com.dan.render.terrain.Gelaendebild.rippelNach(r2, 0, 8, 3 * 3600);
        pruefe(Math.abs(Math.toDegrees(r0)) < 0.1 && Math.abs(Math.toDegrees(r1) - 31.3) < 0.5 && r2 == r1 && Math.abs(Math.toDegrees(r3) - 90) < 0.1,
                "W6d: Regel der Windrippel (Schwelle 5 m/s, Zeitkonstante 1 h bei der Schwelle)",
                String.format(Locale.GERMAN, "Westwind 8 m/s nach Sprung %.1f°; 10 min Südwind 8 m/s %.1f°; 1 h 4,2 m/s %.1f°; 3 h Südwind %.1f°",
                        Math.toDegrees(r0), Math.toDegrees(r1), Math.toDegrees(r2), Math.toDegrees(r3)), "0°, 31,3°, unverändert, 90°");
        System.out.printf(Locale.GERMAN, "%nLaufzeit %.1f s%n", (System.nanoTime() - n0) / 1e9);
        System.out.println(steine + " Prüfsteine. " + (verstoesse == 0 ? "Alles in Ordnung." : verstoesse + " Verstöße."));
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    static int steine, verstoesse;

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        System.out.println((ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]");
    }

    /** Leuchte (Mittel), Streuung, NaN-Werte, Anteil fast schwarzer Bildpunkte. */
    static double[] kennzahlen(float[] p) {
        double s = 0, q = 0, nan = 0, dunkel = 0;
        int n = p.length / 4;
        for (int k = 0; k < n; k++) {
            float r = p[4 * k], gr = p[4 * k + 1], bl = p[4 * k + 2];
            if (Float.isNaN(r) || Float.isNaN(gr) || Float.isNaN(bl) || Float.isInfinite(r)) { nan++; continue; }
            double l = 0.2126 * r + 0.7152 * gr + 0.0722 * bl;
            s += l;
            q += l * l;
            if (l < 0.02) dunkel++;
        }
        double m = s / Math.max(1, n - nan);
        return new double[] {m, Math.sqrt(Math.max(0, q / Math.max(1, n - nan) - m * m)), nan, dunkel / n};
    }

    /**
     * Seit W6d: mittlerer Betrag des Verlaufs der Leuchte nach x gegen nach y (Streifen senkrecht: > 1). Seit W6f über das
     * mit 5 × 5 Bildpunkten geglättete Bild, damit die Körnung (8 mm bis 3 cm) die Rippel nicht überdeckt.
     */
    static double anisotropie(float[] p) {
        double[] b = glatt(p, 2);
        double gx = 0, gy = 0;
        for (int y = 1; y < H; y++)
            for (int x = 1; x < B; x++) {
                int k = y * B + x;
                gx += Math.abs(b[k] - b[k - 1]);
                gy += Math.abs(b[k] - b[k - B]);
            }
        return gx / Math.max(1e-12, gy);
    }

    /** Seit W6f: Leuchte, gemittelt über (2 r + 1)² Bildpunkte (am Rand gekürzt). */
    static double[] glatt(float[] p, int r) {
        double[] l = new double[B * H], b = new double[B * H];
        for (int k = 0; k < B * H; k++) l[k] = l(p, k);
        for (int y = 0; y < H; y++)
            for (int x = 0; x < B; x++) {
                double s = 0;
                int n = 0;
                for (int j = Math.max(0, y - r); j <= Math.min(H - 1, y + r); j++)
                    for (int i = Math.max(0, x - r); i <= Math.min(B - 1, x + r); i++) { s += l[j * B + i]; n++; }
                b[y * B + x] = s / n;
            }
        return b;
    }

    /**
     * Seit W6f: Periode der Streifen in Bildpunkten nach x (oder nach y) aus der Autokorrelation des leicht geglätteten
     * Bilds, je Zeile (Spalte) ohne ihr Mittel: das erste Maximum nach dem ersten Minimum (Versatz 4 … 80); NaN ohne.
     */
    static double periode(float[] p, boolean nachX) {
        double[] b = glatt(p, 1);
        int n = nachX ? B : H, m = nachX ? H : B, max = 80;
        double[] ac = new double[max + 2];
        double[] z = new double[n];
        for (int a = 0; a < m; a++) {
            double mi = 0;
            for (int i = 0; i < n; i++) { z[i] = nachX ? b[a * B + i] : b[i * B + a]; mi += z[i]; }
            mi /= n;
            for (int i = 0; i < n; i++) z[i] -= mi;
            for (int g = 0; g <= max + 1; g++)
                for (int i = 0; i + g < n; i++) ac[g] += z[i] * z[i + g];
        }
        int g = 4;
        while (g <= max && !(ac[g] < ac[g - 1] && ac[g] <= ac[g + 1])) g++;
        for (int h = g + 1; h <= max; h++)
            if (ac[h] >= ac[h - 1] && ac[h] >= ac[h + 1]) {
                double d = ac[h - 1] - 2 * ac[h] + ac[h + 1];                       // Scheitel der Parabel durch drei Werte
                return h + (d < 0 ? 0.5 * (ac[h - 1] - ac[h + 1]) / d : 0);
            }
        return Double.NaN;
    }

    static double l(float[] p, int k) { return 0.2126 * p[4 * k] + 0.7152 * p[4 * k + 1] + 0.0722 * p[4 * k + 2]; }

    static BufferedImage bild(float[] p) {
        BufferedImage im = new BufferedImage(B, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++)
            for (int x = 0; x < B; x++) {
                int k = 4 * (y * B + x);
                int r = c(p[k]), g = c(p[k + 1]), bl = c(p[k + 2]);
                if (Float.isNaN(p[k])) { r = 255; g = 0; bl = 255; }
                im.setRGB(x, y, (r << 16) | (g << 8) | bl);
            }
        return im;
    }

    static int c(float v) { return Float.isNaN(v) ? 0 : Math.max(0, Math.min(255, Math.round(v * 255))); }
}
