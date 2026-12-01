package com.dan.weather.live;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Die Liste fester Orte als Textdatei (Wetter W1, WF15 A), eine Zeile je Ort:
 * <pre>
 * # Kommentar
 * Hallig Hooge | 54.5710 | 8.5480 | Hanswarft, Nordfriesland
 * </pre>
 * Breite und Länge in Grad (Punkt oder Komma). Die Datei liegt im Ordner des Live-Wetters ({@code orte.txt}); fehlt
 * sie, schreibt {@link #laden} die Vorgabe hinein. Die Lagen der Vorgabe sind auf rund 100 m genau.
 */
public final class Orte {
    public static final String DATEI = "orte.txt";

    private Orte() { }

    /** Die Vorgabe: Hooge zuerst, dann Orte der übrigen Projekte. */
    public static List<Ort> vorgabe() {
        return List.of(Ort.HOOGE,
                new Ort("Helgoland", 54.1821, 7.8854, "Düne und Hauptinsel"),
                new Ort("Westerhever", 54.3722, 8.6417, "Leuchtturm, Eiderstedt"),
                new Ort("Timmendorfer Strand", 53.9946, 10.7795, "Ostsee, Lübecker Bucht"),
                new Ort("Haithabu", 54.4905, 9.5653, "Haddebyer Noor, Schleswig"),
                new Ort("Brocken", 51.7992, 10.6157, "Harz, Gipfel 1141 m"),
                new Ort("Edersee", 51.1827, 9.0590, "Sperrmauer der Edertalsperre"),
                new Ort("Heidelberg", 49.4106, 8.7153, "Heidelberger Schloss"));
    }

    /** Die Orte aus ordner/orte.txt; fehlt die Datei, wird die Vorgabe geschrieben und zurückgegeben. */
    public static List<Ort> laden(File ordner) throws IOException {
        File f = new File(ordner, DATEI);
        if (!f.isFile()) {
            schreib(f, vorgabe());
            return vorgabe();
        }
        List<Ort> l = lies(Files.readString(f.toPath(), StandardCharsets.UTF_8));
        return l.isEmpty() ? vorgabe() : l;
    }

    /** Liest Orte aus Text; falsche Zeilen sind Fehler mit Zeilennummer. */
    public static List<Ort> lies(String text) {
        List<Ort> l = new ArrayList<>();
        int no = 0;
        for (String raw : text.split("\\R")) {
            no++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|", -1);
            if (f.length < 3) throw new IllegalArgumentException("orte.txt, Zeile " + no + ": Name | Breite | Länge erwartet");
            try {
                l.add(new Ort(f[0], zahl(f[1]), zahl(f[2]), f.length > 3 ? f[3] : ""));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("orte.txt, Zeile " + no + ": " + e.getMessage());
            }
        }
        return l;
    }

    /** Als Text (wie die Datei). */
    public static String text(List<Ort> orte) {
        StringBuilder b = new StringBuilder();
        b.append("# Orte fuer das Live-Wetter (com.dan.weather.live): Name | Breite | Laenge | Hinweis\n");
        b.append("# Breite und Laenge in Grad (WGS84). Neue Orte findet die Suche im Fenster; hier von Hand ergaenzen.\n");
        for (Ort o : orte) b.append(String.format(Locale.ROOT, "%s | %.4f | %.4f | %s%n", o.name(), o.breite(), o.laenge(), o.hinweis()));
        return b.toString();
    }

    /** Schreibt die Orte in die Datei (legt den Ordner an). */
    public static void schreib(File f, List<Ort> orte) throws IOException {
        File d = f.getAbsoluteFile().getParentFile();
        if (d != null) d.mkdirs();
        Files.writeString(f.toPath(), text(orte), StandardCharsets.UTF_8);
    }

    private static double zahl(String s) {
        try { return Double.parseDouble(s.strip().replace(',', '.')); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("keine Zahl: „" + s.strip() + "“"); }
    }
}
