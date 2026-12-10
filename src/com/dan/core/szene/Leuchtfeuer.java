package com.dan.core.szene;

import com.dan.core.szene.feuer.Characteristic;
import com.dan.core.szene.feuer.LightColour;
import com.dan.core.szene.feuer.Range;
import com.dan.core.szene.feuer.SectorTable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Die Leuchtfeuer eines Gebiets (seit Sylt 2, U9b): Ort, Feuerhöhe, Kennung und Sektoren aus {@code bau/feuer.txt}, je Bild
 * als Lichter im Format von {@code render.schwimmer.Lichterbild} (je Sektor ein Licht, die Kennung schon eingerechnet).
 * Kennung, Sektoren, Farben und Tragweiten rechnen wie {@code com.dan.beacon} (Kopie in {@code core.szene.feuer}; die
 * Schicht kennt keine Element-Packages). Die Lichtstärke folgt aus der Nenntragweite (IALA E-200-2). Ob es Nacht ist,
 * entscheidet der Shader der Lichter (Sonne unter 2°).
 * <p>
 * {@code feuer.txt}, je Zeile ein Feuer, Felder mit „|“ getrennt:
 * {@code Name | Ost Nord Höhe (m UTM, m NHN, Mitte der Linse) | Kennung | Sektoren | an oder aus}, etwa
 * {@code Kampener Leuchtturm | 457770 6089007 62.0 | Iso WR 7s | W 120-105 20, R 105-120 16 | an}. Zeilen mit # sind
 * Kommentare.
 */
public final class Leuchtfeuer {
    public static final String VERSION = "0.1";
    public static final String DATEI = "feuer.txt";
    /** double je Licht wie {@code Lichterbild.JE}. */
    public static final int JE = 11;
    /** Das Licht rückt so weit zum Auge, damit das Glas der Laterne es nicht verdeckt (m) [G, wie v1.0: 2,5 m]. */
    public static final double VOR = 2.5;

    public record Feuer(String name, double ost, double nord, double hoehe, Characteristic kennung, SectorTable sektoren, boolean an) { }

    public final List<Feuer> feuer;
    /** Alle Feuer an oder aus (Schalter der Anwendung). */
    public volatile boolean an = true;

    public Leuchtfeuer(List<Feuer> feuer) { this.feuer = List.copyOf(feuer); }

    /** Aus {@code bau/feuer.txt} im Gebiet; null, wenn es keine gibt. */
    public static Leuchtfeuer lies(File gebiet) throws IOException {
        File f = new File(new File(gebiet, "bau"), DATEI);
        if (!f.isFile()) return null;
        List<Feuer> l = new ArrayList<>();
        for (String z : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            String s = z.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            String[] t = s.split("\\|");
            if (t.length < 4) throw new IOException(DATEI + ": „" + s + "“: Name | Ort | Kennung | Sektoren erwartet");
            String[] o = t[1].trim().split("\\s+");
            Characteristic k;
            try {
                k = Characteristic.parse(t[2].trim());
            } catch (Characteristic.ParseException e) {
                throw new IOException(DATEI + ": Kennung „" + t[2].trim() + "“: " + e.getMessage());
            }
            SectorTable st = SectorTable.parse(t[3].trim(), 10);
            boolean an = t.length < 5 || !t[4].trim().equalsIgnoreCase("aus");
            l.add(new Feuer(t[0].trim(), Double.parseDouble(o[0]), Double.parseDouble(o[1]), Double.parseDouble(o[2]), k, st, an));
        }
        return l.isEmpty() ? null : new Leuchtfeuer(l);
    }

    /** Schreibt die Feuer nach {@code bau/feuer.txt} (für die Aufbereitung). */
    public static void schreibe(File bauOrdner, List<String> zeilen) throws IOException {
        List<String> l = new ArrayList<>();
        l.add("# Leuchtfeuer: Name | Ost Nord Höhe (m UTM, m NHN, Mitte der Linse) | Kennung | Sektoren (Peilung von See, sm) | an/aus");
        l.addAll(zeilen);
        Files.write(new File(bauOrdner, DATEI).toPath(), l, StandardCharsets.UTF_8);
    }

    /**
     * Die Lichter zur Zeit t (s, beliebiger Nullpunkt; die Kennung wiederholt sich) für ein Auge bei (ost, nord, hoehe): je
     * Sektor eines brennenden Feuers {@link #JE} double – Ost, Nord, Höhe, Lichtstärke (cd, mit Kennung), Farbe R G B
     * (größter Kanal 1), Mitte des Sektors (Azimut vom Feuer zum Beobachter, rad), halbe Breite (rad), Höhe des Wassers
     * (NaN: kein Spiegelbild – die Feuer stehen an Land), frei.
     */
    public double[] lichter(double t, double ost, double nord, double hoehe) {
        if (!an) return null;
        List<double[]> l = new ArrayList<>();
        for (Feuer f : feuer) {
            if (!f.an()) continue;
            double pegel = f.kennung().level(t);
            if (pegel <= 0.001) continue;
            // zum Auge gerückt
            double dx = ost - f.ost(), dy = hoehe - f.hoehe(), dz = nord - f.nord(), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double k = d > 4 * VOR ? VOR / d : 0;
            double lo = f.ost() + dx * k, ln = f.nord() + dz * k, lh = f.hoehe() + dy * k;
            LightColour wechsel = f.kennung().alternating ? f.kennung().colourAt(t) : null;
            for (SectorTable.Sector s : f.sektoren().sectors()) {
                double[] c = (wechsel != null && f.sektoren().isAllRound() ? wechsel : s.colour()).rgb();
                double m = Math.max(c[0], Math.max(c[1], c[2]));
                double I = Range.intensityForNominal(s.rangeNm()) * pegel;
                double w = s.width(), mitte = Math.toRadians(s.from() + w / 2 + 180), halb = w >= 360 - 1e-9 ? Math.PI : Math.toRadians(w / 2);
                l.add(new double[] {lo, ln, lh, I, c[0] / m, c[1] / m, c[2] / m, mitte, halb, Double.NaN, 0});
            }
        }
        if (l.isEmpty()) return null;
        double[] r = new double[JE * l.size()];
        for (int i = 0; i < l.size(); i++) System.arraycopy(l.get(i), 0, r, JE * i, JE);
        return r;
    }

    /** „Kampener Leuchtturm Iso WR 7s (W 120–105° 20 sm · R …)“ je Feuer. */
    public String beschreibe() {
        StringBuilder b = new StringBuilder();
        for (Feuer f : feuer)
            b.append(String.format(Locale.GERMAN, "%s%s: %s, %.1f m NHN, %s%s", b.length() > 0 ? "; " : "", f.name(), f.kennung().text, f.hoehe(),
                    f.sektoren().describe(), f.an() ? "" : " (aus)"));
        return b.toString();
    }
}
