package com.dan.lauf.demo;

import com.dan.render.frame.Filmkurve;
import com.dan.render.frame.film.Film;
import com.dan.render.wellenstudio.Ansicht;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Properties;

/**
 * Sucht den Weißabgleich (Verstärkung von Rot und Blau gegen Grün) mit dem kleinsten mittleren ΔE76 über die Farbfelder einer
 * Ansicht (seit WS4j, Werkbuch Wellenstudio 29, WSF81 A) – aus einem abgelegten HDR-Bild ({@link AbendlichtMessung#ablegen}:
 * Szene in cd/m², dazu die .txt mit dem Belichtungsfaktor) und dem Foto. Die Kette wie {@code ausgabe.frag} je Bildpunkt:
 * Szene × Belichtung × Verlaufsfilter der Ansicht × Weißabgleich → Filmkurve → Abzug (Sättigung der Ansicht) → sRGB auf 8 Bit;
 * je Feld das Mittel wie {@code StudioBilder.farbe}. Die Belichtung bleibt die des Bilds (sie misst vor dem Weißabgleich).
 * Erst ein grobes Gitter, dann fein um das beste.
 * <p>Aufruf: {@code Weissabgleich <HDR ohne .f32> <Foto> <Ansicht k> [rMin rMax bMin bMax]} (Vorgabe 0,8 … 2,0 und 1,0 … 2,8).
 */
public final class Weissabgleich {
    private Weissabgleich() { }

    public static void main(String[] a) throws Exception {
        String basis = a[0];
        BufferedImage foto = ImageIO.read(new File(a[1]));
        int k = Integer.parseInt(a[2]);
        double rMin = a.length > 3 ? Double.parseDouble(a[3]) : 0.8, rMax = a.length > 4 ? Double.parseDouble(a[4]) : 2.0;
        double bMin = a.length > 5 ? Double.parseDouble(a[5]) : 1.0, bMax = a.length > 6 ? Double.parseDouble(a[6]) : 2.8;
        Properties p = new Properties();
        try (var in = Files.newInputStream(new File(basis + ".txt").toPath())) { p.load(in); }
        int w = Integer.parseInt(p.getProperty("breite").trim()), h = Integer.parseInt(p.getProperty("hoehe").trim());
        double faktor = Double.parseDouble(p.getProperty("faktor").trim());
        ByteBuffer bb = ByteBuffer.wrap(Files.readAllBytes(new File(basis + ".f32").toPath())).order(ByteOrder.LITTLE_ENDIAN);
        float[] px = new float[3 * w * h];
        bb.asFloatBuffer().get(px);
        Ansicht an = Ansicht.ALLE.get(k);
        double sa = an.saettigung();
        double[] vf = an.verlauf();
        Filmkurve kurve = new Filmkurve(new Film());
        double[][] felder = StudioBilder.FELDER[k];
        String[] namen = StudioBilder.FELD_NAMEN[k];
        // je Feld die Bildpunkte (jeder dritte in beiden Richtungen), schon mal Belichtung und Verlaufsfilter
        double[][][] werte = new double[felder.length][][];
        double[][] fotoLab = new double[felder.length][];
        for (int f = 0; f < felder.length; f++) {
            double[] r = felder[f];
            int x0 = (int) (r[0] * w), y0 = (int) (r[1] * h), x1 = (int) (r[2] * w), y1 = (int) (r[3] * h);
            java.util.List<double[]> l = new java.util.ArrayList<>();
            for (int y = y0; y < y1; y += 3) {
                double d = vf == null ? 1 : verlauf(vf, (y + 0.5) / h);
                for (int x = x0; x < x1; x += 3) {
                    int o = 3 * (y * w + x);
                    l.add(new double[] {px[o] * faktor * d, px[o + 1] * faktor * d, px[o + 2] * faktor * d});
                }
            }
            werte[f] = l.toArray(new double[0][]);
            fotoLab[f] = StudioBilder.lab(StudioBilder.mittel(foto, r));
        }
        System.out.printf(Locale.GERMANY, "Weißabgleich für %s aus %s (Belichtung %.3e, Sättigung %.2f, Verlauf %s), %s Bildpunkte je Feld%n", an.name(), basis, faktor, sa,
                vf == null ? "keiner" : String.format(Locale.GERMANY, "%.1f/%.2f/%.2f", vf[0], vf[1], vf[2]),
                java.util.Arrays.stream(werte).map(v -> String.valueOf(v.length)).reduce((x, y) -> x + "/" + y).orElse(""));
        for (double[] wb : new double[][] {{1.45, 1.9}, {1.17, 1.94}, {an.wbRot(), an.wbBlau()}}) zeile("gesetzt/zuvor", wb[0], wb[1], werte, fotoLab, namen, kurve, sa);
        double[] best = suche(rMin, rMax, bMin, bMax, 0.05, werte, fotoLab, kurve, sa);
        best = suche(Math.max(0.3, best[0] - 0.06), best[0] + 0.06, Math.max(0.3, best[1] - 0.06), best[1] + 0.06, 0.01, werte, fotoLab, kurve, sa);
        zeile("bestes ΔE im Mittel", best[0], best[1], werte, fotoLab, namen, kurve, sa);
    }

    static double verlauf(double[] vf, double y) {
        double t = Math.max(0, Math.min(1, (y - vf[1]) / Math.max(1e-6, vf[2])));
        return Math.pow(2, -vf[0] * (1 - t * t * (3 - 2 * t)));
    }

    static double[] suche(double r0, double r1, double b0, double b1, double schritt, double[][][] werte, double[][] fotoLab, Filmkurve kurve, double sa) {
        double bestE = Double.MAX_VALUE, bR = r0, bB = b0;
        for (double r = r0; r <= r1 + 1e-9; r += schritt)
            for (double b = b0; b <= b1 + 1e-9; b += schritt) {
                double[] de = abstaende(r, b, werte, fotoLab, kurve, sa);
                double m = 0;
                for (double d : de) m += d;
                m /= de.length;
                if (m < bestE) { bestE = m; bR = r; bB = b; }
            }
        return new double[] {bR, bB};
    }

    static double[] abstaende(double r, double b, double[][][] werte, double[][] fotoLab, Filmkurve kurve, double sa) {
        double[] de = new double[werte.length];
        for (int f = 0; f < werte.length; f++) {
            double[] s = new double[3];
            for (double[] v : werte[f]) {
                double[] o = kurve.anwenden(v[0] * r, v[1], v[2] * b);
                double y = 0.2126 * o[0] + 0.7152 * o[1] + 0.0722 * o[2];
                for (int c = 0; c < 3; c++) s[c] += Math.round(255 * srgb(Math.max(0, y + sa * (o[c] - y))));
            }
            for (int c = 0; c < 3; c++) s[c] /= werte[f].length;
            double[] l = StudioBilder.lab(s);
            de[f] = Math.sqrt(Math.pow(l[0] - fotoLab[f][0], 2) + Math.pow(l[1] - fotoLab[f][1], 2) + Math.pow(l[2] - fotoLab[f][2], 2));
        }
        return de;
    }

    static void zeile(String was, double r, double b, double[][][] werte, double[][] fotoLab, String[] namen, Filmkurve kurve, double sa) {
        double[] de = abstaende(r, b, werte, fotoLab, kurve, sa);
        StringBuilder sb = new StringBuilder(String.format(Locale.GERMANY, "  %-20s R ×%.2f, B ×%.2f:", was, r, b));
        double m = 0;
        for (int f = 0; f < de.length; f++) { sb.append(String.format(Locale.GERMANY, " %s ΔE %.1f;", namen[f], de[f])); m += de[f]; }
        sb.append(String.format(Locale.GERMANY, " Mittel %.1f", m / de.length));
        System.out.println(sb);
    }

    static double srgb(double v) { v = Math.max(0, Math.min(1, v)); return v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1 / 2.4) - 0.055; }
}
