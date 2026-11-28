package com.dan.lauf;

import com.dan.physics.gespann.Fahrweg;
import com.dan.physics.gespann.Gespann;
import com.dan.physics.gespann.Gespannbau;
import com.dan.physics.gespann.Pferd;
import com.dan.physics.gespann.Pferdekoerper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Die Pferdebusse auf Hooge (K3, Werkbuch HalligHooge 181; F293–F299 A): drei Gespanne fahren zu jeder ankommenden Fähre
 * eine Runde über die Warften, auf den Strecken, die das Steuerhaus mit {@code --kutschen} gerechnet hat
 * ({@link Kutschenangabe#datei}).
 * <ul>
 * <li><b>Tag</b> (F295 A): In der Saison fahren die Gespanne, die eine Fahrt haben, morgens aus der Remise am Kutscherhaus zum
 * Kutschenplatz am Anleger (dort warten sie in der Wendeschleife, je {@link #ABSTAND} m hintereinander), {@link Kutschenangabe#abfahrt}
 * s nach der Ankunft der Fähre beginnt die Runde, nach der letzten Fahrt geht es heim. Sonst stehen sie im Stall und sind nicht
 * im Bild; sichtbar sind sie {@link #ANSPANNEN} s vor der Abfahrt aus der Remise bis {@link #ABSPANNEN} s nach der Ankunft dort.</li>
 * <li><b>Fahrten</b> (F293 A): Kommen zwei Fähren so, dass sich ihre Runden überschneiden, teilen sich die freien Gespanne
 * auf (die niedrigen Nummern zur früheren Fähre). Eine Runde, die nicht bis {@link Kutschenangabe#zurueck} s vor der Abfahrt der
 * Fähre zurück wäre, entfällt. In einer Fahrt fahren die Gespanne {@link #STAFFEL} s nacheinander.</li>
 * <li><b>Halte</b> (F294 A): an den Warften mit Halt (aus der Datei), jedes Gespann um seinen Platz ({@link #ABSTAND} m je Nummer) davor.</li>
 * <li><b>Wasser</b> (F289 A, F296 A): Vor der Abfahrt prüft der Kutscher die ganze Strecke alle {@link #WASSER_SCHRITT} m;
 * steht Wasser darauf (mehr als 5 cm), entfällt die Runde, die Anfahrt wartet, die Heimfahrt wartet. Unterwegs schaut er alle
 * {@link #WASSER_TAKT} s {@link #WASSER_VORAUS} m voraus und hält {@link #VOR_WASSER} m vor dem ersten nassen Stück, bis es frei ist.</li>
 * <li><b>Zeitraffer</b> (F297 A): bis {@link #RAFFER_SCHRITT}-fach fahren die Gespanne Schritt für Schritt nach der Physik
 * aus K1/K2 (Zug, Schleppe, Gang); darüber und rückwärts stehen sie, wo der Plan sie hat ({@link Gespann#folge}, die Beine im
 * Takt von {@link #V_PLAN}). Unterwegs gilt dann die Regel für Wasser nicht, vor der Abfahrt schon.</li>
 * </ul>
 * Die Achsen der Strecken versetzt {@link Fahrweg} um {@link #RECHTS} m nach rechts (Hin und Zurück nebeneinander).
 */
public final class Kutschen {
    public static final String VERSION = "0.2";
    /** Abstand der Plätze hintereinander (m), Fahrt (Sollwert des Gespanns) und Fahrt des Plans (m/s) [G]. */
    public static final double ABSTAND = 16, V_FAHRT = 1.6, V_PLAN = 1.45;
    /** Versatz nach rechts (m) und Ausrundung der Ecken (m) [G]. */
    public static final double RECHTS = 1.2, RUND = Fahrweg.RUND;
    /** Bis zu diesem Zeitraffer Schritt für Schritt (F297 A). */
    public static final double RAFFER_SCHRITT = 4;
    /** Stelle in der Remise auf der Anfahrt (m; der Wagen braucht Deichsel und Radstand dahinter). */
    public static final double REMISE_S = 10;
    /** Abstand der Gespanne einer Fahrt (s); Anspannen und Abspannen sichtbar (s) [G]. */
    public static final double STAFFEL = 180, ANSPANNEN = 120, ABSPANNEN = 120;
    /** Ankunft am Anleger vor der ersten Fähre (s) [G]. */
    public static final double VOR_FAEHRE = 1200;
    /** Nach der letzten Runde bis zur Heimfahrt (s) [G]. */
    public static final double NACH_RUNDE = 600;
    /** Wasser: Takt (s der Szene), Blick voraus (m), Abstand der Proben (m), Halt davor (m) [G]. */
    public static final double WASSER_TAKT = 5, WASSER_VORAUS = 60, WASSER_SCHRITT = 5, VOR_WASSER = 8;
    /** Warten, wenn eine Abfahrt nicht geht (s) [G]. */
    public static final double WARTEN = 600;
    /** Kleinster Schritt der Physik (s), Sprung der Zeit, ab dem neu aufgestellt wird (s der Szene). */
    public static final double SCHRITT_MAX = 1 / 30.0, SPRUNG_S = 2;

    /** Die Welt für die Gespanne. */
    public interface Umwelt {
        /** Steht Wasser auf dem Boden (mehr als 5 cm)? */
        boolean nass(double ost, double nord);

        /** Höhe des Bodens (m NHN). */
        double boden(double ost, double nord);

        /** Umläufe der Fähren mit der Ankunft zwischen von und bis (ms, UTC): {Ankunft, Abfahrt, Nummer der Fähre}. */
        List<double[]> umlaeufe(double von, double bis);

        /** Liegt die Fähre jetzt nach Fahrplan am Anleger, bei gutem Wetter? */
        boolean faehreDa(int faehre);

        /** Ist das Wetter für die Fähre gut (sie kommt)? */
        boolean wetterGut(int faehre);
    }

    public record Halt(String name, double ost, double nord, double dauer) { }

    public record Strecke(String name, double[] achse, List<Halt> halte, double laenge, double wege, int schleifen, double[] belag) {
        /** Seit K4: der Belag an der Stelle s der Achse (0 Asphalt, 1 Pflaster, 2 weich; aus OSM, {@code --kutschen}). */
        public int belagBei(double s) {
            int b = ASPHALT;
            for (int i = 0; i + 1 < belag.length; i += 2) if (belag[i] <= s) b = (int) belag[i + 1];
            return b;
        }
    }

    /** Seit K4: Beläge (wie {@code soundscape.Hufe}). */
    public static final int ASPHALT = 0, PFLASTER = 1, WEICH = 2;
    /** Seit K4: Namen der Beläge für den Ton ({@code Buehne.toene}: „Huf Asphalt“ …). */
    public static final String[] BELAG = {"Asphalt", "Pflaster", "weich"};

    /** Arten der Halte im Plan. */
    static final int REMISE = 0, ANLEGER = 1, HALT = 2, HEIM = 3;

    /** Ein Halt im Plan eines Gespanns: Stelle (m), Abfahrt (ms; unendlich am Ende), Art, Fahrt (Index, −1), Name. */
    static final class Stopp {
        double s, ab;
        final int art, tour;
        final String name;
        /** Seit der Absage einer Runde: von hier springt das Gespann auf den nächsten Halt (gleicher Ort). */
        boolean sprung;
        /** Die Abfahrt ist entschieden (Wetter, Wasser, Fähre). */
        boolean entschieden;
        /** Seit K4: an einem Halt der Platz in der Reihe (0 vorn) und die Ankunft nach dem Plan (ms). */
        int reihe;
        double ankunft = Double.NaN;

        Stopp(double s, double ab, int art, int tour, String name) {
            this.s = s;
            this.ab = ab;
            this.art = art;
            this.tour = tour;
            this.name = name;
        }
    }

    /** Der Plan eines Gespanns an einem Tag. */
    static final class Plan {
        final Fahrweg weg;
        final List<Stopp> stopps = new ArrayList<>();
        double[] an, abEff;
        /** Seit K4: Belag je Meter des Wegs (0 Asphalt, 1 Pflaster, 2 weich). */
        byte[] belag;
        /** Seit K3: Höhe des Wegs je Meter (m NHN), über ±{@link #GLAETTEN} m gemittelt (null: Boden der Umwelt). */
        float[] hoehe;
        /** Höchste Fahrt je Meter des Wegs (m/s): in engen Bögen langsamer, davor gebremst. */
        final float[] vMax;

        Plan(Fahrweg weg) {
            this.weg = weg;
            vMax = fahrten(weg);
        }

        /** Ankunft und tatsächliche Abfahrt nach dem Plan (V_PLAN, Sprünge sofort). */
        void rechne() {
            int n = stopps.size();
            an = new double[n];
            abEff = new double[n];
            for (int i = 0; i < n; i++) {
                Stopp s = stopps.get(i);
                if (i == 0) an[i] = s.ab;
                else {
                    Stopp v = stopps.get(i - 1);
                    an[i] = abEff[i - 1] + (v.sprung ? 0 : 1000 * Math.max(0, s.s - v.s) / V_PLAN);
                }
                abEff[i] = Math.max(s.ab, an[i]);
            }
        }

        double ende() { return an[an.length - 1]; }
    }

    /** Ein Tag: Datum, Fahrten {Ankunft, Abfahrt, Fähre}, Gruppen je Fahrt, Pläne je Gespann (null: im Stall). */
    final class Tag {
        final LocalDate datum;
        final List<double[]> touren;
        final List<List<Integer>> gruppen = new ArrayList<>();
        final Plan[] plaene;
        final Boolean[] tourOk;
        final String signatur;
        final List<String> notizen = new ArrayList<>();

        Tag(LocalDate d, List<double[]> touren, String signatur) {
            datum = d;
            this.touren = touren;
            plaene = new Plan[gespanne.length];
            tourOk = new Boolean[touren.size()];
            this.signatur = signatur;
        }
    }

    public final Kutschenangabe angabe;
    public final Strecke anfahrt, runde, heimfahrt;
    public final Pferdekoerper koerper;
    public final Gespann[] gespanne;
    public final Gespannbau.Fell[][] felle;
    public final long[] startwerte;
    /** Dauer einer Runde nach dem Plan (s). */
    public final double rundeDauer;

    private volatile Tag tag;
    private final boolean[] steht, sichtbar, wartetWasser, warPlan;
    private final int[] halt;
    private final double[] ankunftIst, wasserT, wasserHalt;
    private double tLetzt = Double.NaN;
    /** Seit dem letzten Bild: Schritte nach der Physik (true) oder nach dem Plan. */
    public volatile boolean schrittweise;
    /** Größter Schlupf eines Hufs in der Stütze (m), seit {@link #messungNeu}. */
    public double schlupfMax;
    /** Wo der größte Schlupf auftrat: {ms, Gespann, Stelle (m), Fahrt (m/s)}. */
    public double[] schlupfBei;
    /** Meldungen (Absagen, Warten am Wasser), für Prüfungen und das Protokoll. */
    public final List<String> protokoll = java.util.Collections.synchronizedList(new ArrayList<>());
    /** Seit K4: die Tritte seit dem letzten Abholen {Ost, Nord, Höhe, Belag, Stärke}; nur Schritt für Schritt (bis 4-fach). */
    private final List<double[]> tritte = new ArrayList<>();
    /** Seit K4: Tritte melden (in der Physik, nicht nach dem Plan und nicht im Standbild). */
    private boolean hufAn;
    /** Seit K4: gezählte Tritte (für Prüfungen). */
    public long trittZahl;
    /** Seit K4: höchstens so viele Tritte warten auf das Abholen (ohne Ton bleibt die Liste sonst voll) [G]. */
    public static final int TRITTE_MAX = 256;

    public Kutschen(Kutschenangabe a) throws IOException {
        angabe = a;
        Map<String, String> w = lies(a.datei);
        anfahrt = strecke(w, "anfahrt");
        runde = strecke(w, "runde");
        heimfahrt = strecke(w, "heimfahrt");
        koerper = Pferdekoerper.lade();
        int n = a.gespanne.size();
        gespanne = new Gespann[n];
        felle = new Gespannbau.Fell[n][2];
        startwerte = new long[n];
        Fahrweg w0 = new Fahrweg(anfahrt.achse(), false, RUND, RECHTS);
        for (int k = 0; k < n; k++) {
            String[] g = a.gespanne.get(k);
            Gespann.Bauart ba = "kurz".equalsIgnoreCase(g[0]) ? Gespann.Bauart.kurz() : Gespann.Bauart.lang();
            startwerte[k] = 101 + 17L * k;
            gespanne[k] = new Gespann(koerper, ba, w0, REMISE_S, startwerte[k]);
            final int kk = k;                                               // seit K4: jeder Tritt für den Ton
            for (Pferd pf : gespanne[k].pferde) pf.huftritt = (bein, x, y, z) -> tritt(kk, x, y, z);
            gespanne[k].vSoll = V_FAHRT;
            felle[k][0] = fell(g[1]);
            felle[k][1] = fell(g[2]);
        }
        double d = runde.laenge() / V_PLAN;
        for (Halt h : runde.halte()) d += h.dauer();
        rundeDauer = d;
        steht = new boolean[n];
        sichtbar = new boolean[n];
        wartetWasser = new boolean[n];
        warPlan = new boolean[n];
        halt = new int[n];
        ankunftIst = new double[n];
        wasserT = new double[n];
        wasserHalt = new double[n];
        java.util.Arrays.fill(wasserT, Double.NaN);
        java.util.Arrays.fill(wasserHalt, Double.NaN);
    }

    static Gespannbau.Fell fell(String n) {
        return switch (n.toLowerCase(Locale.ROOT)) {
            case "fuchs" -> Gespannbau.Fell.fuchs();
            case "rotschimmel" -> Gespannbau.Fell.rotschimmel();
            case "brauner" -> Gespannbau.Fell.brauner();
            case "hellfuchs" -> Gespannbau.Fell.hellfuchs();
            default -> throw new IllegalArgumentException("Kutschen: Fell „" + n + "“ unbekannt (fuchs, rotschimmel, brauner, hellfuchs)");
        };
    }

    /** Liest die Datei der Strecken (Schlüssel = Wert; eine Zeile, die mit \ endet, geht weiter). */
    static Map<String, String> lies(java.io.File f) throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        StringBuilder z = new StringBuilder();
        for (String zeile : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            String t = zeile.strip();
            if (z.isEmpty() && (t.isEmpty() || t.startsWith("#"))) continue;
            if (t.endsWith("\\")) { z.append(t, 0, t.length() - 1).append(' '); continue; }
            z.append(t);
            String l = z.toString();
            z.setLength(0);
            int e = l.indexOf('=');
            if (e < 0) throw new IOException(f + ": Zeile ohne = – " + l);
            m.put(l.substring(0, e).strip(), l.substring(e + 1).strip());
        }
        return m;
    }

    static Strecke strecke(Map<String, String> w, String n) throws IOException {
        String k = "strecke." + n + ".";
        String a = w.get(k + "achse");
        if (a == null) throw new IOException("Kutschen: " + k + "achse fehlt – mit --kutschen rechnen");
        String[] t = a.split("\\s+");
        double[] p = new double[t.length];
        for (int i = 0; i < t.length; i++) p[i] = Double.parseDouble(t[i]);
        List<Halt> h = new ArrayList<>();
        for (int i = 1; w.containsKey(k + "halt." + i); i++) {
            String[] f = w.get(k + "halt." + i).split("\\|");
            String[] o = f[2].strip().split("\\s+");
            h.add(new Halt(f[0].strip(), Double.parseDouble(o[0]), Double.parseDouble(o[1]), Double.parseDouble(f[1].strip())));
        }
        double[] be = new double[0];
        String bz = w.get(k + "belag");                                    // seit K4
        if (bz != null && !bz.isBlank()) {
            List<Double> l = new ArrayList<>();
            for (String x : bz.split(";")) {
                String[] y = x.strip().split("\\s+");
                l.add(Double.parseDouble(y[0]));
                l.add(Double.parseDouble(y[1]));
            }
            be = new double[l.size()];
            for (int i = 0; i < be.length; i++) be[i] = l.get(i);
        }
        return new Strecke(n, p, h, Double.parseDouble(w.getOrDefault(k + "laenge", "0")), Double.parseDouble(w.getOrDefault(k + "wege", "0")),
                Integer.parseInt(w.getOrDefault(k + "schleifen", "0")), be);
    }

    // ------------------------------------------------------------------ der Tag

    /** Beginn des Tags (ms, UTC) in der Ortszeit. */
    double tagBeginn(LocalDate d) { return d.atStartOfDay(angabe.zone).toInstant().toEpochMilli(); }

    LocalDate datum(double ms) { return Instant.ofEpochMilli((long) ms).atZone(angabe.zone).toLocalDate(); }

    /** Der Tag zur Zeit ms (neu, wenn das Datum oder die Fahrten sich ändern). */
    Tag tag(double ms, Umwelt u) {
        LocalDate d = datum(ms);
        Tag t = tag;
        List<double[]> tu = angabe.inSaison(d) ? u.umlaeufe(tagBeginn(d), tagBeginn(d.plusDays(1))) : List.of();
        StringBuilder sg = new StringBuilder(d.toString());
        for (double[] x : tu) sg.append(';').append((long) x[0]).append('/').append((long) x[1]).append('/').append((int) x[2]);
        String sig = sg.toString();
        if (t != null && t.signatur.equals(sig)) return t;
        t = baue(d, tu, sig, u);
        tag = t;
        java.util.Arrays.fill(warPlan, true);                              // neu aufstellen
        return t;
    }

    /** Der Plan eines Tags: Fahrten verteilen, je Gespann der Weg (Anfahrt, Runden, Heimfahrt) und die Halte. */
    Tag baue(LocalDate d, List<double[]> touren, String sig, Umwelt u) {
        Tag t = new Tag(d, touren, sig);
        int n = gespanne.length;
        double[] frei = new double[n];
        java.util.Arrays.fill(frei, Double.NEGATIVE_INFINITY);
        List<List<Integer>> je = new ArrayList<>();                         // Fahrten je Gespann
        for (int k = 0; k < n; k++) je.add(new ArrayList<>());
        double dauerMs = 1000 * rundeDauer;
        for (int i = 0; i < touren.size(); i++) {
            double[] tu = touren.get(i);
            double ab = tu[0] + 1000 * angabe.abfahrt, frist = tu[1] - 1000 * angabe.zurueck;
            List<Integer> g = new ArrayList<>();
            t.gruppen.add(g);
            if (ab + dauerMs > frist) {
                t.notizen.add(String.format(Locale.GERMAN, "Fahrt %d (Fähre %d an %s): entfällt, die Runde wäre erst %.0f min nach der Frist zurück",
                        i, (int) tu[2], uhr(tu[0]), (ab + dauerMs - frist) / 60e3));
                t.tourOk[i] = false;
                continue;
            }
            List<Integer> freie = new ArrayList<>();
            for (int k = 0; k < n; k++) if (frei[k] <= ab) freie.add(k);
            int spaeter = 0;
            for (int j = i + 1; j < touren.size(); j++) {
                double abj = touren.get(j)[0] + 1000 * angabe.abfahrt;
                if (abj < ab + dauerMs && abj + dauerMs <= touren.get(j)[1] - 1000 * angabe.zurueck) spaeter++;
            }
            int nimm = freie.isEmpty() ? 0 : Math.max(1, (int) Math.ceil(freie.size() / (1.0 + spaeter)));
            for (int c = 0; c < nimm; c++) {
                int k = freie.get(c);
                g.add(k);
                je.get(k).add(i);
                frei[k] = ab + 1000 * STAFFEL * c + dauerMs + 1000 * NACH_RUNDE;
            }
            if (g.isEmpty()) {
                t.notizen.add(String.format(Locale.GERMAN, "Fahrt %d (an %s): kein Gespann frei", i, uhr(tu[0])));
                t.tourOk[i] = false;
            }
        }
        for (int k = 0; k < n; k++) t.plaene[k] = je.get(k).isEmpty() ? null : plan(k, je.get(k), t, u);
        return t;
    }

    /** Der Plan eines Gespanns mit seinen Fahrten (Indizes in t.touren). */
    Plan plan(int k, List<Integer> fahrten, Tag t, Umwelt u) {
        int m = fahrten.size();
        // der Weg: Anfahrt, m Runden, Heimfahrt (die Stücke treffen sich am Kutschenplatz)
        List<double[]> stuecke = new ArrayList<>();
        stuecke.add(anfahrt.achse());
        for (int i = 0; i < m; i++) stuecke.add(runde.achse());
        stuecke.add(heimfahrt.achse());
        int z = 0;
        for (double[] s : stuecke) z += s.length;
        double[] p = new double[z];
        int o = 0;
        for (double[] s : stuecke) {
            int von = o == 0 ? 0 : 2;                                       // der erste Punkt ist der letzte des Stücks davor
            System.arraycopy(s, von, p, o, s.length - von);
            o += s.length - von;
        }
        Fahrweg w = new Fahrweg(java.util.Arrays.copyOf(p, o), false, RUND, RECHTS);
        Plan pl = new Plan(w);
        pl.hoehe = wegprofil(w, u);
        // die Grenzen der Stücke auf dem versetzten Weg: jeweils die letzte Stelle am Platz im erwarteten Fenster
        double[] platz = {runde.achse()[0], runde.achse()[1]};
        double[] grenze = new double[m + 1];
        double sv = 0;
        for (int i = 0; i <= m; i++) {
            double l = i == 0 ? anfahrt.laenge() : runde.laenge();
            grenze[i] = letzte(w, platz, sv + 0.9 * l, sv + 1.05 * l + 40);
            sv = grenze[i];
        }
        // seit K4: der Belag je Meter, je Stück nach dem Anteil seiner Länge auf die Achse übertragen
        int nm = (int) Math.ceil(w.laenge) + 1;
        pl.belag = new byte[nm];
        for (int j = 0; j < nm; j++) {
            int st = 0;
            while (st <= m && j > grenze[st]) st++;
            double a0 = st == 0 ? 0 : grenze[st - 1], a1 = st <= m ? grenze[st] : w.laenge;
            Strecke sk = st == 0 ? anfahrt : st <= m ? runde : heimfahrt;
            double f = a1 > a0 ? Math.max(0, Math.min(1, (j - a0) / (a1 - a0))) : 0;
            pl.belag[j] = (byte) sk.belagBei(f * sk.laenge());
        }
        double ab0 = t.touren.get(fahrten.get(0))[0] - 1000 * VOR_FAEHRE - 1000 * (grenze[0] - REMISE_S) / V_PLAN + 1000 * STAFFEL * k;
        pl.stopps.add(new Stopp(REMISE_S, ab0, REMISE, -1, "Remise"));
        for (int i = 0; i < m; i++) {
            int tu = fahrten.get(i);
            List<Integer> g = t.gruppen.get(tu);
            int c = g.indexOf(k);
            double ab = t.touren.get(tu)[0] + 1000 * angabe.abfahrt + 1000 * STAFFEL * c;
            pl.stopps.add(new Stopp(platzReihe(pl, grenze[i], k, false), ab, ANLEGER, tu, "Anleger"));
            double zeit = ab, s0 = grenze[i];
            for (Halt h : runde.halte()) {
                double sh = erste(w, new double[] {h.ost(), h.nord()}, s0, grenze[i + 1]);
                zeit += 1000 * (sh - s0) / V_PLAN + 1000 * h.dauer();
                double an = zeit - 1000 * h.dauer();
                int r = reihe(t, k, h.name(), an, zeit);                      // seit K4: nur, wer zur selben Zeit dort steht
                Stopp hs = new Stopp(platzReihe(pl, sh, r, true), zeit, HALT, tu, h.name());
                hs.reihe = r;
                hs.ankunft = an;
                pl.stopps.add(hs);
                s0 = sh;
            }
        }
        double heimAb = pl.stopps.get(pl.stopps.size() - 1).ab + 1000 * (grenze[m] - pl.stopps.get(pl.stopps.size() - 1).s) / V_PLAN + 1000 * NACH_RUNDE;
        pl.stopps.add(new Stopp(platzReihe(pl, grenze[m], k, false), heimAb, ANLEGER, -1, "Anleger"));
        pl.stopps.add(new Stopp(w.laenge, Double.POSITIVE_INFINITY, HEIM, -1, "Remise"));
        pl.rechne();
        return pl;
    }

    /**
     * Seit K3: in engen Bögen fährt der Kutscher langsamer, damit die Hufe in der Stütze nicht rutschen (GespanneCheck: bei
     * 1,6 m/s und 4,2 m Halbmesser 12 cm): höchstens {@link #KURVE_A} · (r − {@link #KURVE_R0}) m/s, nicht unter
     * {@link #KURVE_MIN} [G nach der Messung]; davor bremst er mit {@link Gespann#BREMSEN}.
     */
    static float[] fahrten(Fahrweg w) {
        int n = (int) Math.ceil(w.laenge) + 1;
        float[] v = new float[n];
        for (int i = 0; i < n; i++) {
            double r = radius(w.bei(i - 2), w.bei(i), w.bei(i + 2));
            v[i] = (float) Math.max(KURVE_MIN, Math.min(V_FAHRT, KURVE_A * (r - KURVE_R0)));
        }
        // die engste Stelle zählt, bis auch die Hinterbeine sie hinter sich haben (5 m hinter der Deichselspitze), und
        // 12 m voraus (Bremsweg und Vorderbeine)
        float[] u = v.clone();
        for (int i = 0; i < n; i++) for (int j = Math.max(0, i - 5); j < Math.min(n, i + 12); j++) u[i] = Math.min(u[i], v[j]);
        for (int i = n - 2; i >= 0; i--) u[i] = (float) Math.min(u[i], Math.sqrt(u[i + 1] * u[i + 1] + 2 * Gespann.BREMSEN));
        return u;
    }

    /** Fahrt in Bögen: Anstieg (1/s), Halbmesser ohne Fahrt (m), kleinste Fahrt (m/s) [G nach der Messung]. */
    public static final double KURVE_A = 0.32, KURVE_R0 = 0.85, KURVE_MIN = 0.6;

    static double radius(double[] a, double[] b, double[] c) {
        double ab = Math.hypot(a[0] - b[0], a[1] - b[1]), bc = Math.hypot(b[0] - c[0], b[1] - c[1]), ca = Math.hypot(c[0] - a[0], c[1] - a[1]);
        double fl = Math.abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2;
        return fl < 1e-9 ? Double.POSITIVE_INFINITY : ab * bc * ca / (4 * fl);
    }

    /**
     * Seit K3: der Platz von Gespann k vor einem Halt bei sh – {@link #ABSTAND} m je Nummer hinter dem Platz davor (vor),
     * mit gerade nicht in einem Bogen (Halbmesser unter {@link #GERADE_R} m auf der Länge des Gespanns und 12 m davor): in
     * einem Bogen schnitte der stehende Wagen die Spur des Gegenverkehrs, und dessen Wagen schneidet den Bogen vor ihm. Seit
     * K4 (F305 A) auch nicht auf einer Rampe: Längsneigung unter dem Wagen höchstens {@link #EBEN} Grad. Sonst weiter
     * zurück, höchstens {@link #SUCHE} m; ist dort nichts eben, der flachste Platz.
     */
    static double platz(Plan pl, double sh, int k, double vor, boolean gerade) {
        Fahrweg w = pl.weg;
        double s0 = k == 0 ? sh : Math.min(sh - ABSTAND * k, vor - ABSTAND);
        double best = s0, nBest = Double.POSITIVE_INFINITY;
        for (double s = s0; s > s0 - SUCHE && s > 15; s -= 1) {
            boolean ok = true;
            for (double x = s - 12; x <= s + 12 && ok && gerade && k > 0; x += 1) ok = radius(w.bei(x - 2), w.bei(x), w.bei(x + 2)) >= GERADE_R;
            if (!ok) continue;
            if (eben(pl, s)) return s;
            double n = steigung(pl, s);                                    // seit K4: sonst der flachste Platz (Lauf K4)
            if (n < nBest - 1e-9) { nBest = n; best = s; }
        }
        return best;
    }

    /** Seit K4: so weit sucht {@link #platz} zurück (m); 40 m reichten nicht für den dritten Platz an der Hanswarft (Lauf K4) [G]. */
    static final double SUCHE = 80;

    /**
     * Seit K4: Längsneigung (tan) unter dem Wagen eines Gespanns mit der Deichselspitze bei s, wie im Plan (Werkbuch 182):
     * Höhe des Wegs an der Vorderachse (Deichsel dahinter) gegen die Hinterachse, für den langen und den kurzen Bus; die
     * größere. Vorher die steilste Stelle unter dem ganzen Gespann mit den Pferden (je 4 m), strenger als geplant (Lauf K4b).
     */
    static double steigung(Plan pl, double s) {
        float[] h = pl.hoehe;
        if (h == null) return 0;
        double vorn = s - DEICHSEL, a = hoehe(h, vorn);
        double m = 0;
        for (double r : RADSTAND) m = Math.max(m, Math.abs(a - hoehe(h, vorn - r)) / r);
        return m;
    }

    /** Seit K4: Deichsel und Radstände der Busse (m), aus {@code Gespann.Bauart.lang()} und {@code kurz()}. */
    static final double DEICHSEL = Gespann.Bauart.lang().deichsel();
    static final double[] RADSTAND = {Gespann.Bauart.lang().radstand(), Gespann.Bauart.kurz().radstand()};

    /**
     * Seit K4: der erste freie Platz in der Reihe am Halt name, an dem Gespann k von an bis ab (ms) steht. Belegt sind die
     * Plätze der Gespanne mit kleinerer Nummer, die dort zur selben Zeit stehen (± {@link #REIHE_PUFFER} s). Vorher galt die
     * Nummer des Gespanns: Gespann 3 auf der zweiten Runde stand an der Kirchwarft als Dritter auf der Rampe, obwohl die
     * beiden anderen längst weg waren (Lauf K4).
     */
    static int reihe(Tag t, int k, String name, double an, double ab) {
        java.util.Set<Integer> belegt = new java.util.HashSet<>();
        for (int j = 0; j < k; j++) {
            Plan q = t.plaene[j];
            if (q == null) continue;
            for (Stopp x : q.stopps)
                if (x.art == HALT && x.name.equals(name) && !Double.isNaN(x.ankunft)
                        && x.ankunft - 1000 * REIHE_PUFFER < ab + 1000 * REIHE_PUFFER && an - 1000 * REIHE_PUFFER < x.ab + 1000 * REIHE_PUFFER)
                    belegt.add(x.reihe);
        }
        int r = 0;
        while (belegt.contains(r)) r++;
        return r;
    }

    /** Seit K4: Spielraum, mit dem zwei Gespanne zur selben Zeit an einem Halt stehen (s) [G]. */
    static final double REIHE_PUFFER = 180;

    /** Seit K4: der Platz von Gespann k in der Reihe vor sh (die Plätze 0 … k−1 davor wie {@link #platz}). */
    static double platzReihe(Plan pl, double sh, int k, boolean gerade) {
        double vor = Double.POSITIVE_INFINITY;
        for (int kk = 0; kk <= k; kk++) vor = platz(pl, sh, kk, vor, gerade);
        return vor;
    }

    /** Seit K4: Steht der Wagen eines Gespanns mit der Deichselspitze bei s eben (Längsneigung ≤ {@link #EBEN}°)? */
    static boolean eben(Plan pl, double s) {
        float[] h = pl.hoehe;
        return steigung(pl, s) <= Math.tan(Math.toRadians(EBEN));
    }

    static double hoehe(float[] h, double s) {
        double f = Math.max(0, Math.min(h.length - 1.001, s));
        int i = (int) f;
        return h[i] + (f - i) * (h[i + 1] - h[i]);
    }

    /** Seit K4 (F305 A): größte Längsneigung unter einem stehenden Gespann (Grad) [G]. */
    public static final double EBEN = 3;

    /** Ein Gespann steht nicht in Bögen enger als dieser Halbmesser (m) [G]. */
    public static final double GERADE_R = 25;

    /** Mittel der Höhe des Wegs über ± so viele Meter [G]. */
    public static final double GLAETTEN = 3;

    /**
     * Seit K3: die Höhe des Wegs je Meter aus dem Boden der Umwelt (Gelände), über ±{@link #GLAETTEN} m gemittelt. Räder und
     * Hufe stehen auf dem Weg, nicht auf der Böschung daneben: Der Boden eines Gespanns ist die Höhe des Wegs an der nächsten
     * Stelle (sonst kippte der Wagen am Rand eines Damms, Befund Lauf K3).
     */
    static float[] wegprofil(Fahrweg w, Umwelt u) {
        int n = (int) Math.ceil(w.laenge) + 1;
        double[] roh = new double[n];
        for (int i = 0; i < n; i++) {
            double[] q = w.bei(i);
            roh[i] = u.boden(q[0], q[1]);
        }
        float[] h = new float[n];
        int r = (int) GLAETTEN;
        for (int i = 0; i < n; i++) {
            double sum = 0;
            int z = 0;
            for (int j = Math.max(0, i - r); j <= Math.min(n - 1, i + r); j++) if (!Double.isNaN(roh[j])) { sum += roh[j]; z++; }
            h[i] = z > 0 ? (float) (sum / z) : 0f;
        }
        return h;
    }

    /** Der Boden für Gespann g auf dem Weg p: die Höhe des Wegs an der nächsten Stelle (gesucht um die Deichselspitze). */
    static Pferd.Boden wegBoden(Plan p, Gespann g) {
        if (p.hoehe == null) return (x, y) -> 0;
        return (x, y) -> {
            Fahrweg w = p.weg;
            double von = g.s - 25, bis = g.s + 8;
            int i0 = java.util.Arrays.binarySearch(w.s, von);
            if (i0 < 0) i0 = -i0 - 2;
            i0 = Math.max(0, i0);
            double best = Double.POSITIVE_INFINITY, sb = g.s;
            for (int i = i0; i + 1 < w.s.length && w.s[i] <= bis; i++) {
                double dx = w.x[i + 1] - w.x[i], dy = w.y[i + 1] - w.y[i], l2 = dx * dx + dy * dy;
                double uu = l2 > 0 ? Math.max(0, Math.min(1, ((x - w.x[i]) * dx + (y - w.y[i]) * dy) / l2)) : 0;
                double ex = w.x[i] + uu * dx - x, ey = w.y[i] + uu * dy - y, d = ex * ex + ey * ey;
                if (d < best) { best = d; sb = w.s[i] + uu * (w.s[i + 1] - w.s[i]); }
            }
            float[] h = p.hoehe;
            double f = Math.max(0, Math.min(h.length - 1.001, sb));
            int i = (int) f;
            return h[i] + (f - i) * (h[i + 1] - h[i]);
        };
    }

    /** Die größte Stelle zwischen von und bis, die näher als 1,6 m an p liegt (sonst die nächste). */
    static double letzte(Fahrweg w, double[] p, double von, double bis) {
        double best = Double.NaN;
        for (int i = 0; i < w.s.length; i++) {
            if (w.s[i] < von || w.s[i] > bis) continue;
            if (Math.hypot(w.x[i] - p[0], w.y[i] - p[1]) < RECHTS + 0.4) best = w.s[i];
        }
        return Double.isNaN(best) ? w.naechstes(p[0], p[1], von, bis)[0] : best;
    }

    /** Die kleinste Stelle zwischen von und bis, die näher als 1,6 m an p liegt (sonst die nächste). */
    public static double erste(Fahrweg w, double[] p, double von, double bis) {
        for (int i = 0; i < w.s.length; i++) {
            if (w.s[i] < von || w.s[i] > bis) continue;
            if (Math.hypot(w.x[i] - p[0], w.y[i] - p[1]) < RECHTS + 0.4) return w.s[i];
        }
        return w.naechstes(p[0], p[1], von, bis)[0];
    }

    static String uhr(double ms) { return Instant.ofEpochMilli((long) ms).toString().substring(11, 16) + " UTC"; }

    // ------------------------------------------------------------------ seit K4: Ton

    /** Ein Tritt von Gespann k: mit dem Belag an seiner Stelle, Stärke nach der Fahrt [G]. */
    private void tritt(int k, double x, double y, double z) {
        if (!hufAn) return;
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        Gespann g = gespanne[k];
        int b = p != null && p.belag != null ? p.belag[(int) Math.max(0, Math.min(p.belag.length - 1, g.s))] : ASPHALT;
        trittZahl++;
        synchronized (tritte) {
            if (tritte.size() < TRITTE_MAX) tritte.add(new double[] {x, y, z, b, 0.6 + 0.4 * Math.min(1, g.v / V_FAHRT)});
        }
    }

    /** Seit K4: die Tritte seit dem letzten Aufruf {Ost, Nord, Höhe, Belag, Stärke} (und leert die Liste). */
    public List<double[]> tritte() {
        synchronized (tritte) {
            List<double[]> l = new ArrayList<>(tritte);
            tritte.clear();
            return l;
        }
    }

    /**
     * Seit K4: die rollenden Wagen {Ost, Nord, Höhe, Fahrt (m/s), Belag, Gespann} je sichtbarem Gespann in Fahrt, nur Schritt
     * für Schritt (nach dem Plan rollt kein Ton).
     */
    public synchronized double[] rollen() {
        List<double[]> l = new ArrayList<>();
        Tag t = tag;
        for (int k = 0; k < gespanne.length; k++) {
            Gespann g = gespanne[k];
            if (!sichtbar[k] || !schrittweise || g.v < 0.05 || t == null || t.plaene[k] == null) continue;
            Plan p = t.plaene[k];
            int b = p.belag != null ? p.belag[(int) Math.max(0, Math.min(p.belag.length - 1, g.s - 6))] : ASPHALT;
            double x = 0.5 * (g.vorn[0] + g.hinten[0]), y = 0.5 * (g.vorn[1] + g.hinten[1]);
            l.add(new double[] {x, y, wegBoden(p, g).hoehe(x, y) + 0.4, g.v, b, k});
        }
        double[] r = new double[6 * l.size()];
        for (int i = 0; i < l.size(); i++) System.arraycopy(l.get(i), 0, r, 6 * i, 6);
        return r;
    }

    /** Seit K4 (F305 A): größte Längsneigung (Grad, über je 4 m) unter Gespann k, stünde seine Deichselspitze bei s; NaN im Stall. */
    public double neigung(int k, double s) {
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        if (p == null || p.hoehe == null) return Double.NaN;
        return Math.toDegrees(Math.atan(steigung(p, s)));
    }

    /**
     * Seit K5: die Höhe des Wegs (m NHN, wie Räder und Hufe sie spüren) für Gespann k an der Stelle s seines Wegs und der Ort
     * dazu: {Ost, Nord, Höhe}; null im Stall.
     */
    public double[] wegHoehe(int k, double s) {
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        if (p == null || p.hoehe == null) return null;
        double[] q = p.weg.bei(s);
        return new double[] {q[0], q[1], hoehe(p.hoehe, s)};
    }

    /** Seit K5: Länge des Wegs von Gespann k heute (m); 0 im Stall. */
    public double weglaenge(int k) {
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        return p == null ? 0 : p.weg.laenge;
    }

    /** Seit K4: der Belag unter Gespann k (Deichselspitze); −1 im Stall. */
    public int belag(int k) {
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        return p == null || p.belag == null ? -1 : p.belag[(int) Math.max(0, Math.min(p.belag.length - 1, gespanne[k].s))];
    }

    // ------------------------------------------------------------------ seit K4: für den Rundgang

    /**
     * Seit K4: die Abfahrt von Gespann k nach dem Plan vom ersten Halt dieses Namens (ms, UTC; „Kutschenplatz“ heißt
     * „Anleger“), am Tag der Zeit ms; NaN, wenn es dort heute nicht hält.
     */
    public synchronized double abfahrt(int k, String halt, double ms, Umwelt u) {
        Tag t = tag(ms, u);
        Plan p = k >= 0 && k < gespanne.length ? t.plaene[k] : null;
        if (p == null) return Double.NaN;
        for (int i = 0; i + 1 < p.stopps.size(); i++) if (passt(p.stopps.get(i).name, halt)) return p.abEff[i];
        return Double.NaN;
    }

    /** Seit K4: Steht Gespann k an einem Halt dieses Namens? */
    public boolean stehtAn(int k, String halt) {
        String h = halt(k);
        return k >= 0 && k < gespanne.length && sichtbar[k] && steht[k] && h != null && passt(h, halt);
    }

    static boolean passt(String name, String halt) {
        String a = name.toLowerCase(Locale.GERMAN), b = halt.strip().toLowerCase(Locale.GERMAN);
        if (b.equals("kutschenplatz")) b = "anleger";
        return a.equals(b) || a.startsWith(b);
    }

    // ------------------------------------------------------------------ Entscheidungen

    /**
     * Darf das Gespann k vom Halt i abfahren (zur Zeit ms)? Entscheidet einmal je Halt: die Runde (Fähre da, Strecke trocken)
     * für die ganze Gruppe; die Anfahrt (Wetter für die Fähre, Strecke trocken) und die Heimfahrt (trocken) warten sonst.
     * spaet: die Abfahrt liegt schon länger zurück (Sprung, Plan) – dann zählt nur das Wetter der Fähre, nicht ob sie liegt.
     */
    boolean darf(int k, int i, double ms, boolean spaet, Tag t, Umwelt u) {
        Plan p = t.plaene[k];
        Stopp s = p.stopps.get(i);
        if (s.entschieden) return true;
        if (i + 1 >= p.stopps.size()) return false;
        Stopp n = p.stopps.get(i + 1);
        if (s.art == ANLEGER && s.tour >= 0) {                               // Beginn einer Runde
            int tu = s.tour;
            if (t.tourOk[tu] == null) {
                int f = (int) t.touren.get(tu)[2];
                boolean da = spaet ? u.wetterGut(f) : u.faehreDa(f);
                double nassBei = nassAuf(p.weg, s.s + ABSTAND * k, naechsteAnleger(p, i) + ABSTAND * k, u);
                t.tourOk[tu] = da && Double.isNaN(nassBei);
                String g = !da ? "die Fähre ist nicht da" : String.format(Locale.GERMAN, "Wasser auf der Runde bei %.0f m", nassBei - s.s - ABSTAND * k);
                protokoll.add(String.format(Locale.GERMAN, "%s %s: Runde %d %s", t.datum, uhr(ms), tu, t.tourOk[tu] ? "fährt" : "entfällt – " + g));
            }
            s.entschieden = true;
            if (!t.tourOk[tu]) absagen(p, i);
            return true;
        }
        if (s.art == REMISE || (s.art == ANLEGER && s.tour < 0)) {          // Anfahrt oder Heimfahrt
            boolean wetter = true;
            if (s.art == REMISE) {
                int f = -1;
                for (Stopp x : p.stopps) if (x.tour >= 0) { f = (int) t.touren.get(x.tour)[2]; break; }
                wetter = f < 0 || u.wetterGut(f);
            }
            double nassBei = nassAuf(p.weg, s.s, n.s + (s.art == REMISE ? ABSTAND * k : 0), u);
            if (wetter && Double.isNaN(nassBei)) { s.entschieden = true; return true; }
            String g = !wetter ? "Wetter (die Fähre kommt nicht)" : String.format(Locale.GERMAN, "Wasser auf dem Weg bei %.0f m", nassBei - s.s);
            // warten; die Anfahrt höchstens bis zur ersten Runde, dann bleibt das Gespann im Stall
            double neu = ms + 1000 * WARTEN;
            if (s.art == REMISE && i + 1 < p.stopps.size() && neu > p.abEff[i + 1]) {
                protokoll.add(String.format(Locale.GERMAN, "%s %s: Gespann %d bleibt im Stall – %s", t.datum, uhr(ms), k + 1, g));
                t.plaene[k] = null;
                return false;
            }
            protokoll.add(String.format(Locale.GERMAN, "%s %s: Gespann %d wartet (%s) – %s", t.datum, uhr(ms), k + 1, s.art == REMISE ? "Anfahrt" : "Heimfahrt", g));
            s.ab = neu;
            p.rechne();
            return false;
        }
        s.entschieden = true;                                                // Halte an den Warften
        return true;
    }

    /** Die Stelle des nächsten Anlegers nach Halt i (Ende der Runde). */
    static double naechsteAnleger(Plan p, int i) {
        for (int j = i + 1; j < p.stopps.size(); j++) if (p.stopps.get(j).art == ANLEGER) return p.stopps.get(j).s;
        return p.weg.laenge;
    }

    /** Eine Runde absagen: die Halte darin fallen weg, vom Anleger springt das Gespann ans Ende der Runde (derselbe Ort). */
    static void absagen(Plan p, int i) {
        Stopp s = p.stopps.get(i);
        while (i + 1 < p.stopps.size() && p.stopps.get(i + 1).art == HALT && p.stopps.get(i + 1).tour == s.tour) p.stopps.remove(i + 1);
        s.sprung = true;
        p.rechne();
    }

    /** Die erste nasse Stelle zwischen von und bis (Proben alle WASSER_SCHRITT m); NaN: trocken. */
    static double nassAuf(Fahrweg w, double von, double bis, Umwelt u) {
        for (double s = Math.max(0, von); s <= bis; s += WASSER_SCHRITT) {
            double[] q = w.bei(s);
            if (u.nass(q[0], q[1])) return s;
        }
        return Double.NaN;
    }

    // ------------------------------------------------------------------ je Bild

    /**
     * Ein Bild weiter zur Zeit ms (UTC), Szenenzeit ts (s), Zeitraffer und echte Sekunden seit dem letzten Bild. Bis
     * {@link #RAFFER_SCHRITT}-fach nach der Physik, sonst nach dem Plan.
     */
    public synchronized void bild(double ms, double ts, double zeitraffer, double dtUhr, Umwelt u) {
        Tag t = tag(ms, u);
        boolean plan = zeitraffer < 0 || Math.abs(zeitraffer) > RAFFER_SCHRITT;
        double dtS = Double.isNaN(tLetzt) ? Double.NaN : ts - tLetzt;
        boolean sprung = Double.isNaN(dtS) || dtS < 0 || dtS > SPRUNG_S;
        schrittweise = !plan;
        hufAn = !plan;                                                      // seit K4: Ton nur in der Physik
        for (int k = 0; k < gespanne.length; k++) {
            Plan p = t.plaene[k];
            if (p == null) { sichtbar[k] = false; continue; }
            // Abfahrten, die der Plan überschritten hat, entscheiden (nach dem Plan, oder nach einem Sprung)
            if (plan || sprung || warPlan[k]) entscheideBis(k, ms, t, u, true);
            p = t.plaene[k];
            if (p == null) { sichtbar[k] = false; continue; }
            Gespann g = gespanne[k];
            if (g.weg != p.weg) { g.weg = p.weg; g.setze(REMISE_S); }
            Pferd.Boden boden = wegBoden(p, g);
            if (plan) {
                double[] st = stand(p, ms);
                sichtbar[k] = st[1] > 0;
                if (sichtbar[k]) g.folge(st[0], V_PLAN, Math.max(1e-3, dtUhr), boden);
                halt[k] = (int) st[2];
                steht[k] = st[3] > 0;
                warPlan[k] = true;
                continue;
            }
            if (sprung || warPlan[k]) {                                      // aus dem Plan in die Physik
                double[] st = stand(p, ms);
                // seit K4: steht es schon an dem Halt, an dem es nach dem Plan steht, bleibt es, wie es hielt (Sprung an eine
                // Abfahrt im Rundgang: das Auge auf dem Bock bleibt; Lauf K4: 0,86 m)
                boolean bleibt = steht[k] && st[3] > 0 && halt[k] == (int) st[2] && Math.abs(g.s - st[0]) < 2;
                sichtbar[k] = st[1] > 0;
                halt[k] = (int) st[2];
                steht[k] = st[3] > 0;
                if (!bleibt && (Math.abs(g.s - st[0]) > 0.5 || sprung)) g.setze(st[0]);
                g.halt = p.stopps.get(halt[k]).s;
                if (!bleibt) ankunftIst[k] = ms;
                wasserT[k] = Double.NaN;
                warPlan[k] = false;
                if (sichtbar[k]) g.schritt(1e-3, boden);
                continue;
            }
            if (dtS <= 0) continue;
            int n = (int) Math.ceil(dtS / SCHRITT_MAX);
            double h = dtS / n;
            for (int j = 0; j < n; j++) schritt(k, ms - 1000 * dtS + 1000 * h * (j + 1), ts - dtS + h * (j + 1), h, t, u, wegBoden(t.plaene[k] != null ? t.plaene[k] : p, g));
        }
        tLetzt = ts;
    }

    /** Ein Schritt der Physik für Gespann k. */
    private void schritt(int k, double ms, double ts, double dt, Tag t, Umwelt u, Pferd.Boden boden) {
        Plan p = t.plaene[k];
        if (p == null) { sichtbar[k] = false; return; }
        Gespann g = gespanne[k];
        int i = halt[k];
        Stopp s = p.stopps.get(i);
        if (steht[k]) {
            boolean letzt = i == p.stopps.size() - 1;
            if (i == 0 && !s.entschieden && ms >= s.ab - 1000 * ANSPANNEN) {  // anspannen nur, wenn die Anfahrt geht
                darf(k, 0, ms, false, t, u);
                p = t.plaene[k];
                if (p == null) { sichtbar[k] = false; return; }
            }
            sichtbar[k] = !(i == 0 && (!s.entschieden || ms < s.ab - 1000 * ANSPANNEN)) && !(letzt && ms > ankunftIst[k] + 1000 * ABSPANNEN);
            double abfahrt = s.art == HALT ? Math.max(s.ab, ankunftIst[k] + 60e3) : s.ab;
            if (i == 0 && !s.entschieden) abfahrt = Double.POSITIVE_INFINITY;
            if (!letzt && ms >= abfahrt && darf(k, i, ms, false, t, u)) {
                p = t.plaene[k];
                if (p == null) { sichtbar[k] = false; return; }
                if (s.sprung) {                                              // Runde abgesagt: ans Ende (derselbe Ort)
                    g.s = p.stopps.get(i + 1).s;
                    halt[k] = i + 1;
                    ankunftIst[k] = ms;
                    return;
                }
                steht[k] = false;
                halt[k] = i + 1;
                wasserT[k] = Double.NaN;
            }
        }
        if (!sichtbar[k]) return;
        Stopp ziel = p.stopps.get(halt[k]);
        double hs = ziel.s;
        if (!steht[k]) {                                                     // Wasser voraus?
            if (Double.isNaN(wasserT[k]) || ts - wasserT[k] >= WASSER_TAKT) {
                wasserT[k] = ts;
                double w = nassAuf(p.weg, g.s + 2, Math.min(hs, g.s + WASSER_VORAUS), u);
                boolean vorher = wartetWasser[k];
                wartetWasser[k] = !Double.isNaN(w);
                wasserHalt[k] = wartetWasser[k] ? Math.max(g.s, w - VOR_WASSER) : Double.NaN;
                if (wartetWasser[k] != vorher)
                    protokoll.add(String.format(Locale.GERMAN, "%s %s: Gespann %d %s", t.datum, uhr(ms), k + 1,
                            wartetWasser[k] ? String.format(Locale.GERMAN, "hält vor Wasser auf dem Weg (%.0f m voraus)", w - g.s) : "fährt weiter, der Weg ist frei"));
            }
            if (wartetWasser[k]) hs = Math.min(hs, wasserHalt[k]);
        }
        g.halt = hs;
        g.vSoll = p.vMax[(int) Math.max(0, Math.min(p.vMax.length - 1, g.s + 1))];   // seit K3: langsamer in Bögen
        g.schritt(dt, boden);
        for (Pferd pf : g.pferde)
            if (pf.schlupf > schlupfMax) {
                schlupfMax = pf.schlupf;
                schlupfBei = new double[] {ms, k, g.s, g.v};
            }
        if (!steht[k] && !wartetWasser[k] && g.s >= ziel.s - 0.05 && g.v < 0.05) {
            steht[k] = true;
            ankunftIst[k] = ms;
        }
    }

    /** Entscheidet alle Abfahrten des Gespanns k bis ms (nach dem Plan). */
    private void entscheideBis(int k, double ms, Tag t, Umwelt u, boolean spaet) {
        for (int guard = 0; guard < 200; guard++) {
            Plan p = t.plaene[k];
            if (p == null) return;
            int i = -1;
            for (int j = 0; j + 1 < p.stopps.size(); j++)
                if (!p.stopps.get(j).entschieden && p.abEff[j] - (j == 0 ? 1000 * ANSPANNEN : 0) <= ms) { i = j; break; }
            if (i < 0) return;
            boolean ok = darf(k, i, ms, spaet || ms - p.abEff[i] > 60e3, t, u);
            if (!ok && t.plaene[k] != null && t.plaene[k].stopps.get(i).ab > ms) return;   // wartet
            if (!ok) return;
        }
    }

    /**
     * Wo der Plan das Gespann zur Zeit ms hat: {Stelle (m), sichtbar (1/0), Halt (Index: wo es steht oder wohin es fährt),
     * steht (1/0)}.
     */
    static double[] stand(Plan p, double ms) {
        int n = p.stopps.size();
        if (ms < p.stopps.get(0).ab - 1000 * ANSPANNEN || !p.stopps.get(0).entschieden) return new double[] {p.stopps.get(0).s, 0, 0, 1};
        for (int i = 0; i < n; i++) {
            Stopp s = p.stopps.get(i);
            if (i == n - 1) return new double[] {s.s, ms > p.an[i] + 1000 * ABSPANNEN ? 0 : 1, i, 1};
            if (ms < p.abEff[i]) return new double[] {s.s, 1, i, 1};                 // steht (angekommen oder vor der ersten Abfahrt)
            if (ms < p.an[i + 1]) {
                if (s.sprung) return new double[] {p.stopps.get(i + 1).s, 1, i + 1, 1};
                double sv = s.s + V_PLAN * (ms - p.abEff[i]) / 1000;
                return new double[] {Math.min(sv, p.stopps.get(i + 1).s), 1, i + 1, 0};
            }
        }
        return new double[] {p.stopps.get(n - 1).s, 0, n - 1, 1};
    }

    /** Für ein Standbild: alle Gespanne nach dem Plan zur Zeit ms, die letzten 3 m im Gang (Beine in einer Stellung des Schritts). */
    public synchronized void stand(double ms, Umwelt u) {
        Tag t = tag(ms, u);
        hufAn = false;
        for (int k = 0; k < gespanne.length; k++) {
            entscheideBis(k, ms, t, u, true);
            Plan p = t.plaene[k];
            if (p == null) { sichtbar[k] = false; continue; }
            double[] st = stand(p, ms);
            sichtbar[k] = st[1] > 0;
            halt[k] = (int) st[2];
            steht[k] = st[3] > 0;
            warPlan[k] = true;
            if (!sichtbar[k]) continue;
            Gespann g = gespanne[k];
            g.weg = p.weg;
            Pferd.Boden boden = wegBoden(p, g);
            if (steht[k]) { g.setze(st[0]); g.folge(st[0], V_PLAN, 0.5, boden); continue; }
            g.setze(Math.max(REMISE_S, st[0] - 3));
            for (int j = 1; j <= 12; j++) g.folge(Math.max(REMISE_S, st[0] - 3) + j * (st[0] - Math.max(REMISE_S, st[0] - 3)) / 12, V_PLAN, 0.1, boden);
        }
        tLetzt = Double.NaN;
    }

    /**
     * Seit K4 (F303 A): für die Ausgabe (Postkarte, Standbild in einem eigenen Lauf): die Gespanne an den Stellen sIst
     * (Deichselspitze auf dem Weg des Tags; NaN: nicht im Bild), wie sie in der App gerade fuhren; danach nimmt ein Standbild
     * sie so ({@link #laeuft}).
     */
    public synchronized void setze(double ms, double ts, double[] sIst, Umwelt u) {
        Tag t = tag(ms, u);
        hufAn = false;
        for (int k = 0; k < gespanne.length; k++) {
            Plan p = t.plaene[k];
            double s0 = k < sIst.length ? sIst[k] : Double.NaN;
            if (p == null || Double.isNaN(s0)) { sichtbar[k] = false; continue; }
            Gespann g = gespanne[k];
            g.weg = p.weg;
            Pferd.Boden boden = wegBoden(p, g);
            double a = Math.max(REMISE_S, s0 - 3);
            g.setze(a);
            for (int j = 1; j <= 12; j++) g.folge(a + j * (s0 - a) / 12, V_PLAN, 0.1, boden);
            sichtbar[k] = true;
            steht[k] = false;
            warPlan[k] = true;
        }
        schrittweise = true;
        tLetzt = ts;
    }

    /** Seit K4: die Stellen der Gespanne (Deichselspitze, m; NaN: nicht im Bild), für {@link #setze(double, double, double[], Umwelt)}. */
    public synchronized double[] stellen() {
        double[] r = new double[gespanne.length];
        for (int k = 0; k < r.length; k++) r[k] = sichtbar[k] ? gespanne[k].s : Double.NaN;
        return r;
    }

    // ------------------------------------------------------------------ Auskunft

    /**
     * Seit K4 (F303 A): Rechnen die Kutschen gerade Schritt für Schritt bei der Szenenzeit ts (letztes Bild höchstens 2 s
     * davor oder danach)? Dann nimmt ein Standbild sie, wie sie fahren, statt sie nach dem Plan neu aufzustellen.
     */
    public synchronized boolean laeuft(double ts) { return schrittweise && !Double.isNaN(tLetzt) && Math.abs(ts - tLetzt) <= 2; }

    /** Ist Gespann k im Bild? */
    public boolean sichtbar(int k) { return sichtbar[k]; }

    /** Steht Gespann k (an einem Halt)? */
    public boolean steht(int k) { return steht[k]; }

    /** Wartet Gespann k vor Wasser? */
    public boolean wartetWasser(int k) { return wartetWasser[k]; }

    /** Name des Halts, an dem Gespann k steht oder zu dem es fährt (null: im Stall). */
    public String halt(int k) {
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        return p == null ? null : p.stopps.get(Math.min(halt[k], p.stopps.size() - 1)).name;
    }

    /** Der Fahrweg von Gespann k heute (null: im Stall). */
    public Fahrweg weg(int k) {
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        return p == null ? null : p.weg;
    }

    /** Die Fahrten des Tags: je Fahrt {Ankunft, Abfahrt, Fähre, Zahl der Gespanne, ok (1/0/−1 offen)}. */
    public List<double[]> fahrten() {
        Tag t = tag;
        List<double[]> l = new ArrayList<>();
        if (t == null) return l;
        for (int i = 0; i < t.touren.size(); i++) {
            double[] x = t.touren.get(i);
            l.add(new double[] {x[0], x[1], x[2], t.gruppen.get(i).size(), t.tourOk[i] == null ? -1 : t.tourOk[i] ? 1 : 0});
        }
        return l;
    }

    /** Notizen zum Plan des Tags (entfallene Fahrten). */
    public List<String> notizen() { Tag t = tag; return t == null ? List.of() : t.notizen; }

    /**
     * Die geplanten Halte von Gespann k heute: je Halt {Stelle (m), Abfahrt nach Plan (ms), Ankunft nach Plan (ms), Art,
     * Fahrt}; leer im Stall.
     */
    public List<double[]> halte(int k) {
        Tag t = tag;
        Plan p = t != null ? t.plaene[k] : null;
        List<double[]> l = new ArrayList<>();
        if (p == null) return l;
        for (int i = 0; i < p.stopps.size(); i++) {
            Stopp s = p.stopps.get(i);
            l.add(new double[] {s.s, p.abEff[i], p.an[i], s.art, s.tour});
        }
        return l;
    }

    public void messungNeu() {
        schlupfMax = 0;
        for (Gespann g : gespanne) for (Pferd p : g.pferde) p.messungNeu();
    }

    /**
     * Die Figuren für das Bild ({@code render.gespann.Gespannbild.figuren}): Teile 0 Pferd, 1 Wagen lang, 2 Wagen kurz; je
     * sichtbarem Gespann zwei Pferde und der Wagen. kn: Knochen je Teil. Gibt {teil (int[]), lagen, knochen, farben} oder null
     * ohne sichtbares Gespann.
     */
    public synchronized Object[] figuren(int[] kn) {
        int z = 0;
        for (boolean s : sichtbar) if (s) z++;
        if (z == 0) return null;
        int[] teil = new int[3 * z];
        double[] lagen = new double[16 * 3 * z];
        int nk = 0;
        for (int k = 0; k < gespanne.length; k++) if (sichtbar[k]) nk += 2 * kn[0] + kn[gespanne[k].bauart.hinterachsen() == 2 ? 1 : 2];
        double[] knochen = new double[12 * nk];
        float[] farben = new float[12 * 3 * z];
        int f = 0, o = 0;
        for (int k = 0; k < gespanne.length; k++) {
            if (!sichtbar[k]) continue;
            Gespann g = gespanne[k];
            for (int i = 0; i < 2; i++) {
                teil[f] = 0;
                g.pferde[i].lage(lagen, 16 * f);
                g.abbildungenPferd(i, knochen, o);
                o += 12 * kn[0];
                Gespannbau.Fell fe = felle[k][i];
                float[] c = {(float) fe.r(), (float) fe.g(), (float) fe.b(), (float) fe.schimmel(), (float) fe.hr(), (float) fe.hg(), (float) fe.hb(),
                        (float) fe.behang(), 1, startwerte[k] + i, 0, 0};
                System.arraycopy(c, 0, farben, 12 * f, 12);
                f++;
            }
            int tw = g.bauart.hinterachsen() == 2 ? 1 : 2;
            teil[f] = tw;
            g.lageKasten(lagen, 16 * f);
            g.abbildungenWagen(knochen, o);
            o += 12 * kn[tw];
            f++;
        }
        return new Object[] {teil, lagen, knochen, farben};
    }
}
