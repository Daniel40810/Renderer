package com.dan.core.szene;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Seit K5 (Werkbuch HalligHooge 184): die Decks der Brücken eines Gebiets. Das DGM1 kennt keine Brücken: Unter einer
 * Brücke liegt im Gelände der Graben oder das Fething (Befund K5: auf der Runde der Pferdebusse 1,1 m und 1,6 m tief). Der
 * Schritt {@code gestalt} der Aufbereitung legt darum für jede Brücke über einer Senke ein Deck an ({@code gestalt/bruecken.txt})
 * und zeichnet es als Körper ({@code bau/koerper.bin}); wer auf dem Weg fährt, steht auf dem Deck ({@link #deck}).
 * <p>
 * Ein Deck ist eine Linie (UTM 32, m NHN je Punkt) mit einer Breite: vom oberen Rand der einen Rampe über die Knoten der
 * Brücke aus OSM bis zum oberen Rand der anderen; die Höhe gerade zwischen den beiden Rändern. Nur {@code java.*}.
 * <p>
 * Datei: je Brücke eine Zeile {@code bruecke <Name> <Breite m> <Dicke m> <Ost> <Nord> <Höhe> …}; {@code #} Bemerkung.
 */
public final class Bruecken {
    public static final String DATEI = "bruecken.txt";

    /** Ein Deck: Name (OSM), Breite und Dicke (m), Punkte Ost, Nord, Höhe der Oberkante (m NHN). */
    public record Deck(String name, double breite, double dicke, double[] ost, double[] nord, double[] hoehe) {
        /** Länge längs der Linie (m). */
        public double laenge() {
            double l = 0;
            for (int i = 0; i + 1 < ost.length; i++) l += Math.hypot(ost[i + 1] - ost[i], nord[i + 1] - nord[i]);
            return l;
        }
    }

    public final List<Deck> decks;
    private final double[][] grenzen;

    public Bruecken(List<Deck> decks) {
        this.decks = List.copyOf(decks);
        grenzen = new double[this.decks.size()][];
        for (int k = 0; k < grenzen.length; k++) {
            Deck d = this.decks.get(k);
            double r = d.breite / 2, x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
            for (int i = 0; i < d.ost.length; i++) {
                x0 = Math.min(x0, d.ost[i]); x1 = Math.max(x1, d.ost[i]);
                y0 = Math.min(y0, d.nord[i]); y1 = Math.max(y1, d.nord[i]);
            }
            grenzen[k] = new double[] {x0 - r, y0 - r, x1 + r, y1 + r};
        }
    }

    /**
     * Oberkante des Decks am Ort (m NHN): auf der Linie gerade zwischen den Punkten, quer eben; NaN, wo keine Brücke ist
     * (weiter als die halbe Breite von der Linie oder hinter ihren Enden). Liegen zwei Decks übereinander, das höhere.
     */
    public double deck(double ost, double nord) {
        double[] r = suche(ost, nord);
        return r == null ? Double.NaN : r[1];
    }

    /** Das Deck am Ort (das höhere, liegen zwei übereinander); null, wo keine Brücke ist. */
    public Deck bei(double ost, double nord) {
        double[] r = suche(ost, nord);
        return r == null ? null : decks.get((int) r[0]);
    }

    private double[] suche(double ost, double nord) {
        double best = Double.NaN;
        int wer = -1;
        for (int k = 0; k < decks.size(); k++) {
            double[] g = grenzen[k];
            if (ost < g[0] || ost > g[2] || nord < g[1] || nord > g[3]) continue;
            Deck d = decks.get(k);
            double r2 = d.breite * d.breite / 4, dmin = Double.MAX_VALUE, h = Double.NaN;
            for (int i = 0; i + 1 < d.ost.length; i++) {
                double dx = d.ost[i + 1] - d.ost[i], dy = d.nord[i + 1] - d.nord[i], l2 = dx * dx + dy * dy;
                if (l2 < 1e-12) continue;
                double t = ((ost - d.ost[i]) * dx + (nord - d.nord[i]) * dy) / l2;
                // hinter den Enden der ganzen Linie zählt es nicht; an inneren Ecken darf t ein wenig überstehen
                if ((i == 0 && t < 0) || (i + 2 == d.ost.length && t > 1)) continue;
                double tc = Math.max(0, Math.min(1, t));
                double ex = d.ost[i] + tc * dx - ost, ey = d.nord[i] + tc * dy - nord, q = ex * ex + ey * ey;
                if (q <= r2 && q < dmin) { dmin = q; h = d.hoehe[i] + tc * (d.hoehe[i + 1] - d.hoehe[i]); }
            }
            if (!Double.isNaN(h) && (Double.isNaN(best) || h > best)) { best = h; wer = k; }
        }
        return wer < 0 ? null : new double[] {wer, best};
    }

    /** Liest {@code ordner/bruecken.txt}; null, wenn es die Datei nicht gibt. */
    public static Bruecken lies(File ordner) throws IOException {
        File f = new File(ordner, DATEI);
        if (!f.isFile()) return null;
        List<Deck> l = new ArrayList<>();
        for (String z : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            z = z.strip();
            if (z.isEmpty() || z.startsWith("#")) continue;
            String[] t = z.split("\\s+");
            if (!t[0].equals("bruecke") || t.length < 4 + 6 || (t.length - 4) % 3 != 0) throw new IOException(f + ": Zeile nicht lesbar: " + z);
            int n = (t.length - 4) / 3;
            double[] x = new double[n], y = new double[n], h = new double[n];
            for (int i = 0; i < n; i++) {
                x[i] = Double.parseDouble(t[4 + 3 * i]);
                y[i] = Double.parseDouble(t[5 + 3 * i]);
                h[i] = Double.parseDouble(t[6 + 3 * i]);
            }
            l.add(new Deck(t[1], Double.parseDouble(t[2]), Double.parseDouble(t[3]), x, y, h));
        }
        return new Bruecken(l);
    }

    /** Schreibt {@code ordner/bruecken.txt} mit einem Kopf. */
    public void schreibe(File ordner, String kopf) throws IOException {
        StringBuilder b = new StringBuilder();
        for (String z : kopf.split("\n")) b.append("# ").append(z).append('\n');
        b.append("# bruecke <Name> <Breite m> <Dicke m> dann je Punkt <Ost> <Nord> <Oberkante m NHN> (UTM 32)\n");
        for (Deck d : decks) {
            b.append(String.format(Locale.ROOT, "bruecke %s %.2f %.2f", d.name.replace(' ', '_'), d.breite, d.dicke));
            for (int i = 0; i < d.ost.length; i++) b.append(String.format(Locale.ROOT, "  %.2f %.2f %.3f", d.ost[i], d.nord[i], d.hoehe[i]));
            b.append('\n');
        }
        Files.createDirectories(ordner.toPath());
        Files.writeString(new File(ordner, DATEI).toPath(), b.toString(), StandardCharsets.UTF_8);
    }
}
