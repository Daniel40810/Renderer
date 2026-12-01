package com.dan.lauf;

import com.dan.core.gitter.Gelaende;
import com.dan.core.szene.Bauten;
import com.dan.core.szene.Bruecken;
import com.dan.core.szene.Gestalt;
import com.dan.core.szene.Zonen;
import com.dan.physics.gang.Belag;
import com.dan.physics.gang.Grundrisse;
import com.dan.physics.gang.Umwelt;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Die Welt eines Fußgängers aus den Daten eines Gebiets (HalligHooge Werkbuch 192, FG1): füllt {@link Umwelt} für
 * {@code physics.gang.Geher}. Ohne Grafikkarte.
 * <ul>
 * <li><b>Boden:</b> das Gelände, auf einer Brücke das Deck, wenn es höher liegt (wie bei den Pferdebussen, K5).</li>
 * <li><b>Häuser:</b> die Grundrisse aus den Wänden von {@code bau/gebaeude.bin}: je Dreieck einer Wand die Kante am Boden
 * des Gebäudes (v ≤ {@link #WANDFUSS} m).</li>
 * <li><b>Gräben, Priele im Land und Fethinge</b> (F322 A) sind gesperrt, außer auf einem Deck. Wo ein Weg einen Graben
 * quert, trägt die Gestaltkarte den Belag des Wegs; dort geht es hinüber. Ihre Tiefe kennt das Gelände nicht
 * (Werkbuch 192, 2.3).</li>
 * <li><b>Anleger und Stege</b> (seit FG2, Werkbuch 194): die Oberseiten der Körper „Anleger“ und „Steg“ aus
 * {@code bau/koerper.bin} sind Boden, auch wo das Gelände keinen Wert hat (über dem Wasser). An ihrem Rand fällt der Boden
 * ab; darüber geht der Geher nicht ({@code Geher.KANTE}).</li>
 * <li><b>Belag:</b> aus der Gestaltkarte (Wege, Grasweg, Gras), außerhalb aus den Klassen der Rauheit (Watt, Sand).</li>
 * <li><b>Wasser</b> der Tide und Strom kommen von außen ({@link #wasserQuelle}, {@link #stromQuelle}); ohne sie ist die
 * Welt trocken.</li>
 * </ul>
 * Die Abfrage des Geländes gehört einem Faden: Eine Gehwelt nicht zwischen Fäden teilen; für einen zweiten Faden (die
 * Wegsuche) gibt {@link #fuerFaden} eine eigene über denselben Daten.
 */
public final class Gehwelt implements Umwelt {
    /** Bis zu dieser Höhe über dem Boden des Gebäudes (m) zählt die Kante einer Wand zum Grundriss. */
    public static final double WANDFUSS = 0.05;
    /** Namen der Rauheitsklassen 1 … 8 (Schritt rauheit der Aufbereitung). */
    private static final String[] KLASSE = {"", "Watt", "Sand", "Fenne", "Salzwiese", "Deich", "Warft", "Wasser", "Deckwerk"};

    private final Gelaende gel;
    private final Gelaende.Abfrage boden;
    /** Seit FG2: die Decks von Anlegern und Stegen (null: keine). */
    public final Koerperdecks decks;
    private Gestalt.Kachel kachel;
    public final Bruecken bruecken;
    public final Gestalt gestalt;
    public final Grundrisse haeuser;
    /** Rauheitsklasse am Ort (1 Watt, 2 Sand, 3 Fenne …), für Orte außerhalb der Gestaltkarte; null: dort gilt Watt. */
    public BiFunction<Double, Double, Integer> klasse;
    /** Wasser am Ort: {Spiegel m NHN oder NaN, Hs m}; null: kein Wasser. */
    public volatile BiFunction<Double, Double, double[]> wasserQuelle;
    /** Strom am Ort: {nach Ost, nach Nord} (m/s) oder null; null: kein Strom. */
    public volatile BiFunction<Double, Double, double[]> stromQuelle;

    /**
     * @param gel      das Gelände
     * @param bruecken die Decks der Brücken; null: keine
     * @param bauten   die Häuser ({@code Bauten.lies(gebiet/bau)}, ohne die Körper der Gestalt); null: keine
     * @param gestalt  die Gestaltkarte; null: nichts gesperrt, Belag nur aus den Klassen
     */
    public Gehwelt(Gelaende gel, Bruecken bruecken, Bauten bauten, Gestalt gestalt) { this(gel, bruecken, bauten, gestalt, null); }

    /**
     * Seit FG2: wie oben, dazu die Körper der Gestalt ({@code Bauten.lies(gebiet/bau, Bauten.KOERPER)}); ihre Anleger und
     * Stege sind begehbar. null: keine.
     */
    public Gehwelt(Gelaende gel, Bruecken bruecken, Bauten bauten, Gestalt gestalt, Bauten koerper) {
        this.gel = gel;
        this.boden = gel.abfrage();
        this.bruecken = bruecken;
        this.gestalt = gestalt;
        this.haeuser = new Grundrisse(bauten == null ? List.of() : waende(bauten));
        Koerperdecks d = koerper == null ? null : new Koerperdecks(koerper);
        this.decks = d == null || d.dreiecke == 0 ? null : d;
    }

    private Gehwelt(Gehwelt w) {
        gel = w.gel;
        boden = w.gel.abfrage();
        bruecken = w.bruecken;
        gestalt = w.gestalt;
        haeuser = w.haeuser;
        decks = w.decks;
        klasse = w.klasse;
    }

    /**
     * Seit FG2: dieselbe Welt für einen anderen Faden (eigene Abfrage des Geländes); Wasser und Strom sind zu setzen, sonst
     * ist sie trocken. Die Daten (Decks, Grundrisse, Gestaltkarte) werden geteilt, sie ändern sich nicht.
     */
    public Gehwelt fuerFaden() { return new Gehwelt(this); }

    /**
     * Seit FG2: die Oberseiten der Körper „Anleger“ und „Steg“ als begehbare Decks: je Dreieck mit einer Normalen nach oben
     * (ny über {@link #OBEN}) seine drei Ecken; gesucht über ein Gitter von {@link #GITTER} m.
     */
    public static final class Koerperdecks {
        public static final double OBEN = 0.9, GITTER = 4;
        /** Zahl der Dreiecke und der Körper (Anleger, Stege). */
        public final int dreiecke, anleger, stege;
        private final double[] p;
        private final boolean[] steg;
        private final java.util.HashMap<Long, int[]> gitter = new java.util.HashMap<>();

        Koerperdecks(Bauten b) {
            int f = Bauten.FLOATS, na = 0, ns = 0;
            List<double[]> l = new ArrayList<>();
            List<Boolean> st = new ArrayList<>();
            for (Bauten.Gebaeude g : b.gebaeude) {
                boolean a = g.name.startsWith("Anleger"), s = g.name.startsWith("Steg");
                if (!a && !s) continue;
                if (a) na++;
                else ns++;
                for (int d = g.erster; d + 2 < g.erster + g.scheitel; d += 3) {
                    if (!(b.scheitel[d * f + 5] > OBEN)) continue;
                    double[] t = new double[9];
                    for (int k = 0; k < 3; k++) {
                        int i = (d + k) * f;
                        t[3 * k] = b.e0 + b.scheitel[i];
                        t[3 * k + 1] = b.n0 - b.scheitel[i + 2];
                        t[3 * k + 2] = b.scheitel[i + 1];
                    }
                    l.add(t);
                    st.add(s);
                }
            }
            dreiecke = l.size();
            anleger = na;
            stege = ns;
            p = new double[9 * dreiecke];
            steg = new boolean[dreiecke];
            java.util.HashMap<Long, List<Integer>> hm = new java.util.HashMap<>();
            for (int t = 0; t < dreiecke; t++) {
                System.arraycopy(l.get(t), 0, p, 9 * t, 9);
                steg[t] = st.get(t);
                double[] q = l.get(t);
                int i0 = (int) Math.floor(Math.min(q[0], Math.min(q[3], q[6])) / GITTER), i1 = (int) Math.floor(Math.max(q[0], Math.max(q[3], q[6])) / GITTER);
                int j0 = (int) Math.floor(Math.min(q[1], Math.min(q[4], q[7])) / GITTER), j1 = (int) Math.floor(Math.max(q[1], Math.max(q[4], q[7])) / GITTER);
                for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) hm.computeIfAbsent(((long) j << 32) | (i & 0xFFFFFFFFL), k -> new ArrayList<>()).add(t);
            }
            for (var e : hm.entrySet()) gitter.put(e.getKey(), e.getValue().stream().mapToInt(Integer::intValue).toArray());
        }

        /** Das Dreieck des höchsten Decks am Ort; −1: keins. */
        private int bei(double ost, double nord, double[] hoehe) {
            int[] z = gitter.get(((long) (int) Math.floor(nord / GITTER) << 32) | ((int) Math.floor(ost / GITTER) & 0xFFFFFFFFL));
            if (z == null) return -1;
            int wer = -1;
            double best = Double.NEGATIVE_INFINITY;
            for (int t : z) {
                int o = 9 * t;
                double ax = p[o], ay = p[o + 1], bx = p[o + 3], by = p[o + 4], cx = p[o + 6], cy = p[o + 7];
                double d = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy);
                if (Math.abs(d) < 1e-12) continue;
                double u = ((by - cy) * (ost - cx) + (cx - bx) * (nord - cy)) / d, v = ((cy - ay) * (ost - cx) + (ax - cx) * (nord - cy)) / d, w = 1 - u - v;
                if (u < -1e-9 || v < -1e-9 || w < -1e-9) continue;
                double h = u * p[o + 2] + v * p[o + 5] + w * p[o + 8];
                if (h > best) { best = h; wer = t; }
            }
            if (wer >= 0 && hoehe != null) hoehe[0] = best;
            return wer;
        }

        /** Oberkante des Decks am Ort (m NHN); NaN, wo keins ist. */
        public double deck(double ost, double nord) {
            double[] h = new double[1];
            return bei(ost, nord, h) < 0 ? Double.NaN : h[0];
        }

        /** „Anleger“ oder „Steg“ am Ort; null, wo kein Deck ist. */
        public String name(double ost, double nord) {
            int t = bei(ost, nord, null);
            return t < 0 ? null : steg[t] ? "Steg" : "Anleger";
        }
    }

    /** Je Haus die Kanten seiner Wände am Boden: x0, y0, x1, y1 in UTM (Ost, Nord). */
    public static List<double[]> waende(Bauten b) {
        List<double[]> l = new ArrayList<>();
        int f = Bauten.FLOATS;
        for (Bauten.Gebaeude g : b.gebaeude) {
            List<Double> s = new ArrayList<>();
            for (int d = g.erster; d + 2 < g.erster + g.scheitel; d += 3) {
                if (Math.round(b.scheitel[d * f + 3]) != Bauten.WAND) continue;
                for (int k = 0; k < 3; k++) {
                    int i = (d + k) * f, j = (d + (k + 1) % 3) * f;
                    if (b.scheitel[i + 9] > WANDFUSS || b.scheitel[j + 9] > WANDFUSS) continue;
                    s.add(b.e0 + b.scheitel[i]);
                    s.add(b.n0 - b.scheitel[i + 2]);
                    s.add(b.e0 + b.scheitel[j]);
                    s.add(b.n0 - b.scheitel[j + 2]);
                }
            }
            double[] a = new double[s.size()];
            for (int i = 0; i < a.length; i++) a[i] = s.get(i);
            l.add(a);
        }
        return l;
    }

    @Override public double boden(double ost, double nord) {
        float h = boden.hoehe(ost, nord, 1);
        double d = bruecken != null ? bruecken.deck(ost, nord) : Double.NaN;
        double k = decks != null ? decks.deck(ost, nord) : Double.NaN;
        if (!Double.isNaN(k) && !(d > k)) d = k;
        double b = Float.isNaN(h) ? Double.isNaN(d) ? 0 : d : h;
        return Double.isNaN(d) ? b : Math.max(b, d);
    }

    /** Die Art der Gestaltkarte am Ort, Zonen der Salzwiese als ihre Art; 0 außerhalb. */
    public int art(double ost, double nord) {
        if (gestalt == null) return Gestalt.KEINE;
        // seit FG2: die Kachel des letzten Orts zuerst (die Wegsuche fragt Millionen Orte nebeneinander)
        Gestalt.Kachel k = kachel;
        double s = gestalt.zelle * gestalt.n;
        if (k == null || ost < k.ost() || ost >= k.ost() + s || nord < k.nord() || nord >= k.nord() + s) {
            k = gestalt.kachel(ost, nord);
            if (k == null) return Gestalt.KEINE;
            kachel = k;
        }
        int i = Math.max(0, Math.min(gestalt.n - 1, (int) Math.floor((ost - k.ost()) / gestalt.zelle)));
        int j = Math.max(0, Math.min(gestalt.n - 1, (int) Math.floor((k.nord() + s - nord) / gestalt.zelle)));
        return Zonen.ohneZone(k.daten()[2 * (j * gestalt.n + i)] & 0xFF);
    }

    /** Seit FG2: Liegt am Ort ein Deck (Brücke, Anleger, Steg)? */
    public boolean aufDeck(double ost, double nord) {
        return (bruecken != null && !Double.isNaN(bruecken.deck(ost, nord))) || (decks != null && decks.name(ost, nord) != null);
    }

    /** Seit FG2: „Anleger“ oder „Steg“, wenn der Ort auf einem solchen Deck liegt; sonst null. */
    public String koerperdeck(double ost, double nord) { return decks == null ? null : decks.name(ost, nord); }

    /** Gesperrt nach F322 A: Graben, Priel oder Fething der Gestaltkarte ohne Deck darüber. */
    public boolean gesperrt(double ost, double nord) { return gestalt != null && Gestalt.wasser(art(ost, nord)) && !aufDeck(ost, nord); }

    @Override public boolean begehbar(double ost, double nord, double r) {
        if (Float.isNaN(boden.hoehe(ost, nord, 1)) && (decks == null || decks.name(ost, nord) == null)) return false;
        if (!haeuser.frei(ost, nord, r)) return false;
        return !(gesperrt(ost, nord) || gesperrt(ost + r, nord) || gesperrt(ost - r, nord) || gesperrt(ost, nord + r) || gesperrt(ost, nord - r));
    }

    @Override public double[] wasser(double ost, double nord) {
        BiFunction<Double, Double, double[]> w = wasserQuelle;
        if (w == null) return null;
        double[] e = w.apply(ost, nord);
        if (e == null || Double.isNaN(e[0])) return null;
        double d = e[0] - boden(ost, nord) + 0.5 * (e.length > 1 && e[1] > 0 ? e[1] : 0);
        if (!(d > 0)) return null;
        BiFunction<Double, Double, double[]> s = stromQuelle;
        double[] uv = s == null ? null : s.apply(ost, nord);
        return new double[] {d, uv == null || Double.isNaN(uv[0]) ? 0 : uv[0], uv == null || Double.isNaN(uv[1]) ? 0 : uv[1]};
    }

    @Override public Belag belag(double ost, double nord) {
        if (aufDeck(ost, nord)) return Belag.WEG;
        int a = art(ost, nord);
        if (a == Gestalt.GRASWEG) return Belag.GRASWEG;
        if (Gestalt.weg(a)) return Belag.WEG;
        if (Gestalt.wasser(a)) return Belag.WATT;
        if (a != Gestalt.KEINE) return Belag.ABSEITS;
        int q = klasseAm(ost, nord);
        return q == 2 ? Belag.SAND : q == 1 || q == 7 ? Belag.WATT : Belag.ABSEITS;
    }

    private int klasseAm(double ost, double nord) {
        BiFunction<Double, Double, Integer> k = klasse;
        Integer q = k == null ? null : k.apply(ost, nord);
        return q == null ? 1 : q;
    }

    /** Der Untergrund am Ort in Worten: „Klinker“, „Fenne“, „Watt“, „Brücke“ … */
    public String untergrund(double ost, double nord) {
        String kd = koerperdeck(ost, nord);
        if (kd != null) return kd;
        if (bruecken != null && !Double.isNaN(bruecken.deck(ost, nord))) return "Brücke";
        int a = art(ost, nord);
        if (a != Gestalt.KEINE) return Gestalt.name(a);
        int q = klasseAm(ost, nord);
        return q >= 1 && q < KLASSE.length ? KLASSE[q] : "Watt";
    }
}
