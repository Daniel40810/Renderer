package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.szene.Spiegelbild;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenen;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static com.dan.core.pruef.Attest.f;

/**
 * L8m (Seegang Werkbuch 128, SF212 A): messen, nicht bauen. Was kostet nach S10 welcher Teil? Seit der Abnahme von S9 (L7m)
 * sind die Bilder in Hoch 2 … 9 ms teurer (L8l, Befund B30); gewachsen sind die Durchgänge „Wasser, Netz“ und „Gelände“,
 * dazu die Gespanne. In beiden Durchgängen liegen mehrere Teile, die seit L7m kamen (B31).
 * <p>
 * Je Ansicht der Abnahme ({@link SeegangAbnahme#FAELLE}, Stufe Hoch, 1920 × 1080) derselbe Vorlauf wie dort (fester
 * Messbeginn), dann {@link #RUNDEN} Runden; in jeder Runde jede {@link Variante} nacheinander, die Reihenfolge je Runde um
 * eins gedreht: umschalten, {@link #WARM} Bilder laufen lassen, {@link #BILDER} Bilder messen (Mittel der Bildzeit der Karte
 * und je Durchgang). Alles in einer Bühne und einem Vorlauf: Die Streuung zwischen Läufen (B28, bis rund 2 ms) fällt heraus;
 * gewertet wird je Runde der Unterschied zu „alles an“ derselben Runde, über die Runden der Median.
 * <p>
 * Die Schalter gibt es schon (S10: {@code Uferfeld.an}, {@code Naessefeld.an}, {@code Gelaendebild.spurenAn},
 * {@code Wasserbild.truebSaum}, {@code Wasserbild.tiefeNetz}, {@link Spiegelbild#FRONT}, {@link Spiegelbild#LOCH}; Sand
 * {@code Gelaendebild.sandStruktur}); neu nur {@code Buehne.gespannAn} und {@code Buehne.regenRingeAn} (Vorgabe an). Die
 * Windsee (S10a) gilt nur ohne Seegang im Archiv – in den Szenarien der Abnahme ist sie nicht da.
 * <p>
 * Ausgaben: {@code docs/status/<aus>_Kosten.md} (Attest), {@code <aus>_Kosten.csv} (je Ansicht, Variante und Runde alle
 * Durchgänge, ms je Bild).
 * <pre>  KostenDiagnose --szenen ..\HalligHooge\src\szenen\Hooge.szenen [--aus L8m] [--nur westspitze]</pre>
 */
public final class KostenDiagnose {
    static final Attest A = new Attest("Seegang: Kosten nach S10 je Teil, im Wechsel in einer Bühne (SF212 A)", "L8m");
    static final int RUNDEN = 3, WARM = 30, BILDER = 60;
    /** Unterschiede je Durchgang ab diesem Betrag (ms je Bild) ins Attest. */
    static final double DURCHGANG_MIN = 0.08;
    static String aus = "L8m";
    /** Seit L8p: je Ansicht am Ende Standbilder mit der Reichweite 0 (ganz), 300 und 150 m ({@code --bilder-reichweite}). */
    static boolean BILDER_R;
    static double r0 = com.dan.core.szene.Uferband.REICHWEITE;

    enum Variante {
        ALLES("alles an"),
        OHNE_S10("ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch)"),
        OHNE_UFERBAND("ohne Uferband (S10b, mit ihm Windschatten, Trübungssaum, Loch)"),
        OHNE_NAESSE("ohne Nässe und Spuren (S10c, S10d im Gelände)"),
        OHNE_KLEIN("ohne Trübungssaum, Höhe im Netz, Front und Loch"),
        OHNE_SAND("ohne Nahstruktur des Sands (Wetter W6)"),
        OHNE_KUTSCHEN("ohne Kutschen"),
        OHNE_REGEN("ohne Ringe des Regens (Wetter W4)"),
        // seit L8n (Seegang Werkbuch 129, SF213 A): die Schritte K1–K6 – „alt“ ist der Weg vor dem Schritt
        ALT_K1("K1 alt: Kutschen ohne Schnitt nach Blick und Schattenkarte"),
        ALT_K2("K2 alt: Nässe fern wie vorher"),
        ALT_K3("K3 alt: Uferband je Frage gelesen"),
        ALT_K5("K5 alt: Körnung des Sands in allen vier Maßstäben"),
        OHNE_TIEFE("K4 Befund: ohne Höhe im Netz (A46)"),
        OHNE_S10_UEBERSETZT("K6: ohne S10, auch beim Übersetzen (Shader ohne den Code)"),
        // seit L8p (Seegang Werkbuch 131, SF216 A): Reichweite von S10 im Bild
        R300("S10 nur bis 300 m vom Auge"),
        R150("S10 nur bis 150 m vom Auge");

        final String name;

        Variante(String name) { this.name = name; }
    }

    /** Die Schalter wie beim Start (Vorgabe oder -D…): „alles an“. */
    static boolean uferAn0, naesseAn0, spuren0, saum0, tiefe0, front0, loch0, schnitt0 = com.dan.render.gespann.Gespannbild.SCHNITT, k30 = com.dan.core.szene.Uferband.K3;
    static double sand0;
    static int kosten0;
    /** Seit L8n: nur diese Varianten ({@code --varianten A,B,…}); null: alle. */
    static java.util.EnumSet<Variante> NUR;

    /** Zeilen der CSV. */
    static final List<String> CSV = new ArrayList<>();
    /** Je Ansicht und Variante der Median der Unterschiede zu „alles an“ (ms je Bild); dazu „alles an“ selbst. */
    static final Map<String, Map<Variante, Double>> UNTERSCHIED = new LinkedHashMap<>();
    static final Map<String, Double> ALLES_MS = new LinkedHashMap<>();

    public static void main(String[] args) {
        File szenen = null;
        int breite = 1920, hoehe = 1080;
        String nur = null;
        for (int i = 0; i < args.length; i++)
            switch (args[i]) {
                case "--szenen" -> szenen = new File(args[++i]);
                case "--groesse" -> { String[] g = args[++i].split("x"); breite = Integer.parseInt(g[0]); hoehe = Integer.parseInt(g[1]); }
                case "--aus" -> aus = args[++i];
                case "--nur" -> nur = args[++i];
                case "--bilder-reichweite" -> BILDER_R = true;
                case "--varianten" -> {
                    NUR = java.util.EnumSet.of(Variante.ALLES);
                    for (String v : args[++i].split(",")) NUR.add(Variante.valueOf(v.strip()));
                }
                default -> { }
            }
        System.out.println("KostenDiagnose – Kosten nach S10 je Teil (Seegang Werkbuch 128, SF212 A); Ausgaben " + aus);
        long t0 = System.nanoTime();
        try {
            if (szenen == null) throw new IllegalArgumentException("--szenen fehlt");
            alles(Szenen.lies(szenen), breite, hoehe, nur);
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.info("Dauer der Prüfung", f("%.1f s", (System.nanoTime() - t0) * 1e-9));
        try {
            Path p = Path.of("docs", "status", aus + "_Kosten.csv");
            Files.createDirectories(p.getParent());
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(p, StandardCharsets.UTF_8))) {
                w.println("Ansicht;Variante;Runde;Durchgang;ms");
                for (String z : CSV) w.println(z);
            }
        } catch (IOException e) {
            System.out.println("CSV: " + e);
        }
        Path pa = A.schreibe(Path.of("docs", "status", aus + "_Kosten.md"), "Kosten nach S10 je Teil (" + aus + ")");
        if (pa != null) System.out.println("\nAttest: " + pa);
        System.out.println();
        System.out.println(A.pruefsteine() + " Prüfsteine. " + A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    static void alles(Szenen sz, int breite, int hoehe, String nur) throws Exception {
        Buehne b = Buehne.ohneFenster(sz.gebiet(), breite, hoehe);
        A.info("Gerät", b.geraet().name + f(", %d × %d", breite, hoehe));
        A.info("Ablauf", f("je Ansicht Vorlauf wie in der Abnahme, dann %d Runden; je Runde jede Variante (Reihenfolge je Runde gedreht): %d Bilder laufen, %d Bilder messen", RUNDEN, WARM, BILDER));
        try {
            String offen = null;
            for (String[] fa : SeegangAbnahme.FAELLE) {
                if (nur != null && !fa[1].contains(nur) && !fa[0].contains(nur)) continue;
                A.teil(fa[0] + ", " + fa[1]);
                if (!fa[0].equals(offen)) {
                    SchwimmerCheck.pegel(b, sz);
                    b.oeffne(SchaumCheck.szenario(sz, fa[0]));
                    b.wasserbild().seegang = true;
                    offen = fa[0];
                    merke(b);
                }
                fall(b, sz, fa, breite, hoehe);
            }
        } finally {
            b.close();
        }
        zusammenfassen();
    }

    /** Die Schalter nach dem Öffnen eines Szenarios: so ist „alles an“. */
    static void merke(Buehne b) {
        uferAn0 = b.uferfeld() != null && b.uferfeld().an;
        naesseAn0 = b.naessefeld() != null && b.naessefeld().an;
        spuren0 = b.gelaendebild().spurenAn;
        saum0 = b.wasserbild().truebSaum;
        tiefe0 = b.wasserbild().tiefeNetz;
        front0 = Spiegelbild.FRONT;
        loch0 = Spiegelbild.LOCH;
        sand0 = b.gelaendebild().sandStruktur;
        kosten0 = b.gelaendebild().kosten;
        A.info("Schalter bei „alles an“", f("Uferband %s, Nässe %s, Spuren %s, Trübungssaum %s, Höhe im Netz %s, Front %s, Loch %s, Sand %.2f, Windsee im Bild %s",
                an(uferAn0), an(naesseAn0), an(spuren0), an(saum0), an(tiefe0), an(front0), an(loch0), sand0, an(b.bild() != null && b.bild().windsee() != null)));
    }

    static String an(boolean x) { return x ? "an" : "aus"; }

    static void setze(Buehne b, Variante v) {
        boolean s10 = v != Variante.OHNE_S10;
        if (b.uferfeld() != null) b.uferfeld().an = uferAn0 && s10 && v != Variante.OHNE_UFERBAND;
        if (b.naessefeld() != null) b.naessefeld().an = naesseAn0 && s10 && v != Variante.OHNE_NAESSE;
        b.gelaendebild().spurenAn = spuren0 && s10 && v != Variante.OHNE_NAESSE;
        boolean klein = s10 && v != Variante.OHNE_KLEIN;
        b.wasserbild().truebSaum = saum0 && klein;
        b.wasserbild().tiefeNetz = tiefe0 && klein;
        Spiegelbild.FRONT = front0 && klein;
        Spiegelbild.LOCH = loch0 && klein;
        b.gelaendebild().sandStruktur = v == Variante.OHNE_SAND ? 0 : sand0;
        b.gespannAn = v != Variante.OHNE_KUTSCHEN;
        b.regenRingeAn = v != Variante.OHNE_REGEN;
        // seit L8n: K1–K6
        boolean ue = v == Variante.OHNE_S10_UEBERSETZT;
        if (ue) {
            if (b.uferfeld() != null) b.uferfeld().an = false;
            if (b.naessefeld() != null) b.naessefeld().an = false;
            b.gelaendebild().spurenAn = false;
            b.wasserbild().truebSaum = false;
            b.wasserbild().tiefeNetz = false;
            Spiegelbild.FRONT = Spiegelbild.LOCH = false;
        }
        b.wasserbild().ohne10 = ue;
        b.gelaendebild().ohne10 = ue;
        if (v == Variante.OHNE_TIEFE) b.wasserbild().tiefeNetz = false;
        com.dan.render.gespann.Gespannbild.SCHNITT = schnitt0 && v != Variante.ALT_K1;
        com.dan.core.szene.Uferband.K3 = k30 && v != Variante.ALT_K3;
        com.dan.core.szene.Uferband.REICHWEITE = v == Variante.R300 ? 300 : v == Variante.R150 ? 150 : r0;
        int k = kosten0;
        if (v == Variante.ALT_K2) k &= ~com.dan.render.terrain.Gelaendebild.K2;
        if (v == Variante.ALT_K5) k &= ~com.dan.render.terrain.Gelaendebild.K5;
        b.gelaendebild().kosten = k;
    }

    /** Je Runde: Mittel der Bildzeit und Mittel je Durchgang. */
    record Runde(double mittel, Map<String, Double> durchgaenge) { }

    static void fall(Buehne b, Szenen sz, String[] fa, int breite, int hoehe) throws Exception {
        String name = fa[0] + ", " + fa[1];
        setze(b, Variante.ALLES);
        SeegangAbnahme.Fall c = SeegangAbnahme.einrichten(b, sz, fa, breite, hoehe, A);
        // Varianten, die hier etwas abschalten
        List<Variante> vs = new ArrayList<>(List.of(Variante.values()));
        if (b.gespannbild() == null) vs.remove(Variante.OHNE_KUTSCHEN);
        double[] wt = b.wetterTon();
        boolean regen = wt != null && (wt[0] > 0 || wt[1] > 0);
        if (!regen) vs.remove(Variante.OHNE_REGEN);
        if (NUR != null) vs.retainAll(NUR);
        if (!(com.dan.render.water.Wasserbild.OHNE10_LADEN && com.dan.render.terrain.Gelaendebild.OHNE10_LADEN)) vs.remove(Variante.OHNE_S10_UEBERSETZT);
        A.info("Varianten", f("%d (Kutschen %s, Regen %s)", vs.size(), b.gespannbild() != null ? "da" : "keine",
                wt == null ? "kein Wetter" : f("%.2f mm/h, Hagel %.2f", wt[0], wt[1])));
        Map<Variante, List<Runde>> je = new EnumMap<>(Variante.class);
        for (int r = 0; r < RUNDEN; r++) {
            for (int q = 0; q < vs.size(); q++) {
                Variante v = vs.get((q + r) % vs.size());
                setze(b, v);
                for (int j = 0; j < WARM; j++) c.bild(b);
                double sum = 0;
                Map<String, Double> d = new TreeMap<>();
                for (int j = 0; j < BILDER; j++) {
                    Buehne.Bildzeiten z = c.bild(b);
                    sum += z.karte()[0] / BILDER;
                    for (Map.Entry<String, Double> e : z.abschnitte().entrySet()) d.merge(e.getKey(), e.getValue() / BILDER, Double::sum);
                }
                je.computeIfAbsent(v, k -> new ArrayList<>()).add(new Runde(sum, d));
                CSV.add(String.join(";", name, v.name(), Integer.toString(r + 1), "Bild", String.format(Locale.ROOT, "%.4f", sum)));
                for (Map.Entry<String, Double> e : d.entrySet())
                    CSV.add(String.join(";", name, v.name(), Integer.toString(r + 1), e.getKey(), String.format(Locale.ROOT, "%.4f", e.getValue())));
                System.out.println(f("         %s Runde %d %s: %.2f ms", name, r + 1, v.name(), sum));
            }
        }
        setze(b, Variante.ALLES);
        if (BILDER_R) reichweiteBilder(b, c, fa);
        if (c.k != null) b.bordKamera(null);
        // Auswertung: je Runde Unterschied zur Runde „alles an“, Median über die Runden
        List<Runde> ra = je.get(Variante.ALLES);
        double[] alle = new double[ra.size()];
        for (int r = 0; r < alle.length; r++) alle[r] = ra.get(r).mittel();
        double alleMed = median(alle);
        ALLES_MS.put(name, alleMed);
        A.info("alles an", f("%.2f ms je Bild (%.1f Bilder/s); Runden %s", alleMed, 1000 / alleMed, SeegangAbnahme.liste(alle)));
        Map<Variante, Double> unt = new EnumMap<>(Variante.class);
        for (Variante v : vs) {
            if (v == Variante.ALLES) continue;
            List<Runde> rv = je.get(v);
            double[] dv = new double[rv.size()];
            for (int r = 0; r < dv.length; r++) dv[r] = ra.get(r).mittel() - rv.get(r).mittel();
            double dm = median(dv);
            unt.put(v, dm);
            // je Durchgang: Mittel über die Runden, alles an minus Variante
            Map<String, Double> dd = new TreeMap<>();
            for (int r = 0; r < rv.size(); r++) {
                for (Map.Entry<String, Double> e : ra.get(r).durchgaenge().entrySet()) dd.merge(e.getKey(), e.getValue() / rv.size(), Double::sum);
                for (Map.Entry<String, Double> e : rv.get(r).durchgaenge().entrySet()) dd.merge(e.getKey(), -e.getValue() / rv.size(), Double::sum);
            }
            List<Map.Entry<String, Double>> l = new ArrayList<>(dd.entrySet());
            l.sort((x, y) -> Double.compare(Math.abs(y.getValue()), Math.abs(x.getValue())));
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Double> e : l)
                if (Math.abs(e.getValue()) >= DURCHGANG_MIN) sb.append(f("%s%s %+.2f", sb.length() > 0 ? "; " : "", e.getKey(), e.getValue()));
            A.info(v.name, f("spart %.2f ms je Bild (Runden %s) → %.1f Bilder/s; Durchgänge: %s", dm, SeegangAbnahme.liste(dv), 1000 / (alleMed - dm),
                    sb.length() > 0 ? sb.toString() : "keiner über " + f("%.2f", DURCHGANG_MIN)));
        }
        UNTERSCHIED.put(name, unt);
    }

    /** Über alle Ansichten: je Variante die Ersparnis; die Summe der Teile gegen „ohne S10“. */
    static void zusammenfassen() {
        A.teil("Zusammen");
        for (Map.Entry<String, Map<Variante, Double>> e : UNTERSCHIED.entrySet()) {
            StringBuilder z = new StringBuilder(f("alles %.2f ms (%.1f B/s)", ALLES_MS.get(e.getKey()), 1000 / ALLES_MS.get(e.getKey())));
            for (Map.Entry<Variante, Double> u : e.getValue().entrySet()) z.append(f("; %s %.2f", kurz(u.getKey()), u.getValue()));
            Map<Variante, Double> m = e.getValue();
            if (m.containsKey(Variante.OHNE_S10)) {
                double teile = m.getOrDefault(Variante.OHNE_UFERBAND, 0.0) + m.getOrDefault(Variante.OHNE_NAESSE, 0.0) + m.getOrDefault(Variante.OHNE_KLEIN, 0.0);
                z.append(f("; Teile von S10 zusammen %.2f gegen S10 auf einmal %.2f", teile, m.get(Variante.OHNE_S10)));
            }
            A.info(e.getKey(), z.toString());
        }
        A.pruefe(!UNTERSCHIED.isEmpty(), "Kosten je Teil gemessen (Befund, keine Grenze)", UNTERSCHIED.size() + " Ansichten", "Befund");
    }

    static String kurz(Variante v) {
        return switch (v) {
            case ALLES -> "alles";
            case OHNE_S10 -> "S10";
            case OHNE_UFERBAND -> "Uferband";
            case OHNE_NAESSE -> "Nässe+Spuren";
            case OHNE_KLEIN -> "Saum/Netz/Front/Loch";
            case OHNE_SAND -> "Sand";
            case OHNE_KUTSCHEN -> "Kutschen";
            case OHNE_REGEN -> "Regenringe";
            case ALT_K1 -> "K1 alt";
            case ALT_K2 -> "K2 alt";
            case ALT_K3 -> "K3 alt";
            case ALT_K5 -> "K5 alt";
            case OHNE_TIEFE -> "Höhe im Netz";
            case OHNE_S10_UEBERSETZT -> "S10 übersetzt";
            case R300 -> "bis 300 m";
            case R150 -> "bis 150 m";
        };
    }

    /**
     * Seit L8p: das Standbild dieser Ansicht (Fläche des Seegangs steht) mit der Reichweite ganz, 300 m und 150 m; Bild
     * {@code <aus>_R_<Szenario>_<Ansicht>.png} (oben ganz | 300 m, unten 150 m | 10 × (ganz − 150 m) um Grau).
     */
    static void reichweiteBilder(Buehne b, SeegangAbnahme.Fall c, String[] fa) throws Exception {
        com.dan.core.raum.Blick bl = c.blickJetzt();
        double t = c.zt[0];
        b.standbild(bl, t);
        b.standbild(bl, t);
        double ev = b.belichtung().ev();
        double alt = com.dan.core.szene.Uferband.REICHWEITE;
        float[][] p = new float[3][];
        double[] r = {0, 300, 150};
        for (int i = 0; i < 3; i++) {
            com.dan.core.szene.Uferband.REICHWEITE = r[i];
            p[i] = WindseeCheck.fest(b, bl, t, ev);
        }
        com.dan.core.szene.Uferband.REICHWEITE = alt;
        double[] v3 = KostenCheck.vergleich(p[0], p[1]), v1 = KostenCheck.vergleich(p[0], p[2]);
        int n = bl.breite * bl.hoehe_px;
        A.info("Reichweite im Bild (Standbild, Fläche steht)", f("300 m: %.0f Bildpunkte anders (%.2f %%), %.0f deutlich; 150 m: %.0f anders (%.2f %%), %.0f deutlich",
                v3[0], 100 * v3[0] / n, v3[1], v1[0], 100 * v1[0] / n, v1[1]));
        float[] d = new float[p[0].length];
        for (int i = 0; i < d.length; i += 4)
            for (int k = 0; k < 3; k++) d[i + k] = 0.5f + 10f * (p[0][i + k] - p[2][i + k]);
        NaesseCheck.vier(new float[][] {p[0], p[1], p[2], d}, bl.breite, bl.hoehe_px, aus + "_R_" + fa[0] + "_" + fa[1] + ".png",
                fa[0] + ", " + fa[1] + ": oben links S10 ganz, oben rechts bis 300 m, unten links bis 150 m, unten rechts 10 × (ganz − 150 m) um Grau");
    }

    static double median(double[] a) {
        double[] c = a.clone();
        Arrays.sort(c);
        int n = c.length;
        return n % 2 == 1 ? c[n / 2] : (c[n / 2 - 1] + c[n / 2]) / 2;
    }
}
