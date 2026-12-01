package com.dan.lauf;

import com.dan.core.gitter.Gelaende;
import com.dan.core.gitter.Kornfeld;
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
 * <li><b>Watt</b> (seit FG3, Werkbuch 196, F331 A): Mit dem Boden des Sediments ({@link #korn}, EasyGSH-DB) ist das Watt
 * nach seinem Schlickanteil Sandwatt, Mischwatt oder Schlick ({@link Belag#watt}); ohne ihn Watt wie bisher.</li>
 * <li><b>Lahnungen und Buhnen</b> (seit FG3, F333 A): Die Körper „Lahnung“ und „Pfähle“ aus {@code bau/koerper.bin}
 * sperren wie eine Wand ({@link #lahnungen}): Man geht um ihr Ende. „Steinbuhne“ ({@link #buhnen}) und das Deckwerk der
 * Gestaltkarte sind {@link Belag#STEIN}: übersteigbar, langsam. Die Person geht dabei auf der Höhe des Geländes; die
 * Schüttung der Buhne (0,6 m) hebt sie nicht.</li>
 * <li><b>Bewegliche Hindernisse</b> (seit FG3, F334 A): {@link #hindernisse}, je Bild von außen gesetzt (die Pferdebusse
 * mit ihren Pferden). Die Wegsuche kennt sie nicht.</li>
 * <li><b>Wind</b> (seit FG3, F335 A) kommt von außen ({@link #windQuelle}).</li>
 * </ul>
 * Die Abfrage des Geländes gehört einem Faden: Eine Gehwelt nicht zwischen Fäden teilen; für einen zweiten Faden (die
 * Wegsuche) gibt {@link #fuerFaden} eine eigene über denselben Daten.
 */
public final class Gehwelt implements Umwelt {
    /** Seit FG3: der Sprung des Bodens, über den kein Schritt geht (wie {@code Geher.KANTE}). */
    private static final double KANTE = com.dan.physics.gang.Geher.KANTE;
    /** Bis zu dieser Höhe über dem Boden des Gebäudes (m) zählt die Kante einer Wand zum Grundriss. */
    public static final double WANDFUSS = 0.05;
    /** Namen der Rauheitsklassen 1 … 8 (Schritt rauheit der Aufbereitung). */
    private static final String[] KLASSE = {"", "Watt", "Sand", "Fenne", "Salzwiese", "Deich", "Warft", "Wasser", "Deckwerk"};

    private final Gelaende gel;
    private final Gelaende.Abfrage boden;
    /** Seit FG2: die Decks von Anlegern und Stegen (null: keine). */
    public final Koerperdecks decks;
    private Gestalt.Kachel kachel;
    private long ohneI = Long.MIN_VALUE, ohneJ = Long.MIN_VALUE;
    public final Bruecken bruecken;
    public final Gestalt gestalt;
    public final Grundrisse haeuser;
    /** Rauheitsklasse am Ort (1 Watt, 2 Sand, 3 Fenne …), für Orte außerhalb der Gestaltkarte; null: dort gilt Watt. */
    public BiFunction<Double, Double, Integer> klasse;
    /** Wasser am Ort: {Spiegel m NHN oder NaN, Hs m}; null: kein Wasser. */
    public volatile BiFunction<Double, Double, double[]> wasserQuelle;
    /** Strom am Ort: {nach Ost, nach Nord} (m/s) oder null; null: kein Strom. */
    public volatile BiFunction<Double, Double, double[]> stromQuelle;
    /** Seit FG3: der Boden des Sediments für das Watt (null: Watt ohne Unterschied). */
    public volatile Kornfeld korn;
    /** Seit FG3: die Flächen der Lahnungen (mit ihren Pfählen) und der Steinbuhnen (null: keine). */
    public final Flaechen lahnungen, buhnen;
    /**
     * Seit FG3: bewegliche Hindernisse, je eines ein Zug von Punkten mit einem Halbmesser: {x0, y0, x1, y1, …, r} (m). Von
     * außen je Bild gesetzt; null: keine.
     */
    public volatile double[][] hindernisse;
    /** Seit FG3: der Wind in Kopfhöhe jetzt, mit der Böe: {nach Ost, nach Nord} (m/s); null: kein Wind. */
    public volatile java.util.function.Supplier<double[]> windQuelle;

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
        Flaechen l = koerper == null ? null : new Flaechen(koerper, "Lahnung", "Pfähle"), bu = koerper == null ? null : new Flaechen(koerper, "Steinbuhne");
        this.lahnungen = l == null || l.zellen == 0 ? null : l;
        this.buhnen = bu == null || bu.zellen == 0 ? null : bu;
    }

    private Gehwelt(Gehwelt w) {
        gel = w.gel;
        boden = w.gel.abfrage();
        bruecken = w.bruecken;
        gestalt = w.gestalt;
        haeuser = w.haeuser;
        decks = w.decks;
        klasse = w.klasse;
        korn = w.korn;
        lahnungen = w.lahnungen;
        buhnen = w.buhnen;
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

        /** Seit FG3: Liegt ein Deck in den Zellen des Suchgitters um den Kreis? (Rasch; für die Frage, ob eine Kante nahe ist.) */
        public boolean nah(double ost, double nord, double r) {
            int i0 = (int) Math.floor((ost - r) / GITTER), i1 = (int) Math.floor((ost + r) / GITTER), j0 = (int) Math.floor((nord - r) / GITTER), j1 = (int) Math.floor((nord + r) / GITTER);
            for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) if (gitter.containsKey(((long) j << 32) | (i & 0xFFFFFFFFL))) return true;
            return false;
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

    /**
     * Seit FG3: der Grundriss von Körpern (Lahnungen, Buhnen) als Raster von {@link #ZELLE} m: je Dreieck seine Fläche von
     * oben und seine Kanten. Gesucht über Blöcke von {@link #BLOCK} Zellen; wo kein Block liegt, kostet die Frage einen Griff.
     */
    public static final class Flaechen {
        public static final double ZELLE = 0.2;
        private static final int BLOCK = 64;
        /** Zahl der Körper und der belegten Zellen. */
        public final int koerper, zellen;
        private final java.util.HashMap<Long, long[]> bloecke = new java.util.HashMap<>();

        Flaechen(Bauten b, String... anfang) {
            int f = Bauten.FLOATS, nk = 0;
            for (Bauten.Gebaeude g : b.gebaeude) {
                boolean ja = false;
                for (String a : anfang) ja |= g.name.startsWith(a);
                if (!ja) continue;
                nk++;
                double[] x = new double[3], y = new double[3];
                for (int d = g.erster; d + 2 < g.erster + g.scheitel; d += 3) {
                    for (int k = 0; k < 3; k++) {
                        x[k] = b.e0 + b.scheitel[(d + k) * f];
                        y[k] = b.n0 - b.scheitel[(d + k) * f + 2];
                    }
                    // die Kanten, alle halbe Zelle
                    for (int k = 0; k < 3; k++) {
                        int m = (k + 1) % 3, n = Math.max(1, (int) Math.ceil(Math.hypot(x[m] - x[k], y[m] - y[k]) / (0.5 * ZELLE)));
                        for (int i = 0; i <= n; i++) setze((long) Math.floor((x[k] + (x[m] - x[k]) * i / n) / ZELLE), (long) Math.floor((y[k] + (y[m] - y[k]) * i / n) / ZELLE));
                    }
                    // die Fläche: Mitten der Zellen im Dreieck
                    double det = (y[1] - y[2]) * (x[0] - x[2]) + (x[2] - x[1]) * (y[0] - y[2]);
                    if (Math.abs(det) < 1e-9) continue;
                    long i0 = (long) Math.floor(Math.min(x[0], Math.min(x[1], x[2])) / ZELLE), i1 = (long) Math.floor(Math.max(x[0], Math.max(x[1], x[2])) / ZELLE);
                    long j0 = (long) Math.floor(Math.min(y[0], Math.min(y[1], y[2])) / ZELLE), j1 = (long) Math.floor(Math.max(y[0], Math.max(y[1], y[2])) / ZELLE);
                    for (long j = j0; j <= j1; j++)
                        for (long i = i0; i <= i1; i++) {
                            double px = (i + 0.5) * ZELLE, py = (j + 0.5) * ZELLE;
                            double u = ((y[1] - y[2]) * (px - x[2]) + (x[2] - x[1]) * (py - y[2])) / det, v = ((y[2] - y[0]) * (px - x[2]) + (x[0] - x[2]) * (py - y[2])) / det;
                            if (u >= 0 && v >= 0 && u + v <= 1) setze(i, j);
                        }
                }
            }
            koerper = nk;
            int z = 0;
            for (long[] bl : bloecke.values()) for (long w : bl) z += Long.bitCount(w);
            zellen = z;
        }

        private static long schluessel(long bi, long bj) { return (bj << 32) | (bi & 0xFFFFFFFFL); }

        private void setze(long i, long j) {
            long[] bl = bloecke.computeIfAbsent(schluessel(Math.floorDiv(i, BLOCK), Math.floorDiv(j, BLOCK)), k -> new long[BLOCK]);
            bl[(int) Math.floorMod(j, BLOCK)] |= 1L << Math.floorMod(i, BLOCK);
        }

        /** Liegt der Ort auf einer der Flächen? */
        public boolean bei(double ost, double nord) {
            long i = (long) Math.floor(ost / ZELLE), j = (long) Math.floor(nord / ZELLE);
            long[] bl = bloecke.get(schluessel(Math.floorDiv(i, BLOCK), Math.floorDiv(j, BLOCK)));
            return bl != null && (bl[(int) Math.floorMod(j, BLOCK)] >>> Math.floorMod(i, BLOCK) & 1) != 0;
        }

        /** Liegt eine der Flächen näher als r (m)? */
        public boolean nah(double ost, double nord, double r) {
            long i0 = (long) Math.floor((ost - r) / ZELLE), i1 = (long) Math.floor((ost + r) / ZELLE), j0 = (long) Math.floor((nord - r) / ZELLE), j1 = (long) Math.floor((nord + r) / ZELLE);
            long b0 = Math.floorDiv(i0, BLOCK), b1 = Math.floorDiv(i1, BLOCK), c0 = Math.floorDiv(j0, BLOCK), c1 = Math.floorDiv(j1, BLOCK);
            double r2 = r * r;
            for (long bj = c0; bj <= c1; bj++)
                for (long bi = b0; bi <= b1; bi++) {
                    long[] bl = bloecke.get(schluessel(bi, bj));
                    if (bl == null) continue;
                    for (long j = Math.max(j0, bj * BLOCK); j <= Math.min(j1, bj * BLOCK + BLOCK - 1); j++) {
                        long zeile = bl[(int) (j - bj * BLOCK)];
                        if (zeile == 0) continue;
                        double dy = Math.max(0, Math.max(j * ZELLE - nord, nord - (j + 1) * ZELLE));
                        for (long i = Math.max(i0, bi * BLOCK); i <= Math.min(i1, bi * BLOCK + BLOCK - 1); i++) {
                            if ((zeile >>> (i - bi * BLOCK) & 1) == 0) continue;
                            double dx = Math.max(0, Math.max(i * ZELLE - ost, ost - (i + 1) * ZELLE));
                            if (dx * dx + dy * dy < r2) return true;
                        }
                    }
                }
            return false;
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
            // seit FG3: auch das Feld ohne Kachel merken (im Watt fragt die Wegsuche Millionen Orte außerhalb der Karte)
            long fi = (long) Math.floor(ost / s), fj = (long) Math.floor(nord / s);
            if (fi == ohneI && fj == ohneJ) return Gestalt.KEINE;
            k = gestalt.kachel(ost, nord);
            if (k == null) {
                ohneI = fi;
                ohneJ = fj;
                return Gestalt.KEINE;
            }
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
        if (lahnungen != null && lahnungen.nah(ost, nord, r)) return false;                 // seit FG3
        if (!freiVonHindernissen(ost, nord, r)) return false;
        // seit FG3: ein großer Kreis (die Wegsuche fragt so, ob es eng ist) ist nicht frei, wenn die Kante eines Decks in ihm liegt
        if (r >= 0.7 && decks != null && decks.nah(ost, nord, r)) {
            double h = boden(ost, nord), q = 0.7071 * r;
            if (Math.abs(boden(ost + r, nord) - h) > KANTE || Math.abs(boden(ost - r, nord) - h) > KANTE || Math.abs(boden(ost, nord + r) - h) > KANTE || Math.abs(boden(ost, nord - r) - h) > KANTE
                    || Math.abs(boden(ost + q, nord + q) - h) > KANTE || Math.abs(boden(ost - q, nord + q) - h) > KANTE || Math.abs(boden(ost + q, nord - q) - h) > KANTE || Math.abs(boden(ost - q, nord - q) - h) > KANTE) return false;
        }
        if (r > 1.0 && gestalt != null && (art(ost, nord) != Gestalt.KEINE || art(ost + r, nord + r) != Gestalt.KEINE || art(ost - r, nord - r) != Gestalt.KEINE)) {
            // seit FG3: ein großer Kreis (die Wegsuche fragt mit bis zu 1,5 m, ob es eng ist) wird alle 0,5 m getastet
            for (double y = -r; y <= r + 1e-9; y += 0.5)
                for (double x = -r; x <= r + 1e-9; x += 0.5)
                    if (x * x + y * y <= r * r + 1e-9 && gesperrt(ost + x, nord + y)) return false;
        }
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

    /** Seit FG3 (F334 A): Ist der Kreis frei von den beweglichen Hindernissen ({@link #hindernisse})? */
    public boolean freiVonHindernissen(double ost, double nord, double r) {
        double[][] h = hindernisse;
        if (h == null) return true;
        for (double[] z : h) {
            if (z == null || z.length < 3) continue;
            double m = z[z.length - 1] + r, m2 = m * m;
            if (z.length == 3) {
                if ((ost - z[0]) * (ost - z[0]) + (nord - z[1]) * (nord - z[1]) < m2) return false;
                continue;
            }
            for (int i = 0; i + 3 < z.length - 1; i += 2) {
                double dx = z[i + 2] - z[i], dy = z[i + 3] - z[i + 1], l2 = dx * dx + dy * dy;
                double t = l2 > 0 ? Math.max(0, Math.min(1, ((ost - z[i]) * dx + (nord - z[i + 1]) * dy) / l2)) : 0;
                double px = z[i] + t * dx - ost, py = z[i + 1] + t * dy - nord;
                if (px * px + py * py < m2) return false;
            }
        }
        return true;
    }

    @Override public double[] wind(double ost, double nord) {
        java.util.function.Supplier<double[]> w = windQuelle;
        return w == null ? null : w.get();
    }

    /** Seit FG3: der Anteil des Schlicks im Boden am Ort (0 … 1); NaN ohne den Boden des Sediments. */
    public double schlick(double ost, double nord) {
        Kornfeld k = korn;
        if (k == null || ost < k.x0 || nord < k.y0 || ost > k.x0 + k.nx * k.zelle || nord > k.y0 + k.ny * k.zelle) return Double.NaN;
        return k.wert(Kornfeld.SCHLICK, ost, nord);
    }

    @Override public Belag belag(double ost, double nord) {
        if (aufDeck(ost, nord)) return Belag.WEG;
        int a = art(ost, nord);
        if (a == Gestalt.GRASWEG) return Belag.GRASWEG;
        if (Gestalt.weg(a)) return Belag.WEG;
        if (buhnen != null && buhnen.bei(ost, nord)) return Belag.STEIN;                     // seit FG3 (F333 A)
        if (Gestalt.wasser(a)) return Belag.WATT;
        if (a == Gestalt.DECKWERK) return Belag.STEIN;
        if (a != Gestalt.KEINE) return Belag.ABSEITS;
        int q = klasseAm(ost, nord);
        return q == 2 ? Belag.SAND : q == 8 ? Belag.STEIN : q == 1 || q == 7 ? Belag.watt(schlick(ost, nord)) : Belag.ABSEITS;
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
        if (!Gestalt.weg(a) && buhnen != null && buhnen.bei(ost, nord)) return "Steinbuhne";   // seit FG3
        if (a != Gestalt.KEINE) return Gestalt.name(a);
        int q = klasseAm(ost, nord);
        if (q == 1 || q == 7) {
            Belag b = Belag.watt(schlick(ost, nord));
            return b == Belag.SANDWATT ? "Sandwatt" : b == Belag.MISCHWATT ? "Mischwatt" : b == Belag.SCHLICK ? "Schlickwatt" : "Watt";
        }
        return q >= 1 && q < KLASSE.length ? KLASSE[q] : "Watt";
    }
}
