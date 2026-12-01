package com.dan.lauf;

import com.dan.core.raum.Blick;
import com.dan.core.szene.Gestalt;
import com.dan.core.szene.Tonereignisse;
import com.dan.physics.gang.Belag;
import com.dan.physics.gang.Gangart;
import com.dan.physics.gang.Geher;
import com.dan.physics.gang.Wegsuche;

import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * Der Blick eines Fußgängers (HalligHooge Werkbuch 192, FG1; F317–F323): eine Kamera an der Stelle der Kamera an Bord.
 * Das Auge sitzt 1,70 m über dem Boden, wo der {@link Geher} steht; die Person selbst ist nicht zu sehen. Die Maus und die
 * Pfeiltasten drehen und neigen den Blick wie sonst ({@link Steuerung} im Modus zu Fuß), W A S D gehen gegen die
 * Blickrichtung, Umschalt geht zügig. Gegangen wird in echter Zeit, bei jedem Zeitraffer.
 * <p>
 * Gesetzt wird der Blick mit einem gewünschten Ort; beim ersten Bild sucht er den nächsten Ort im Umkreis von
 * {@link #UMKREIS} m [G], an dem man stehen kann. Gibt es keinen, ist er {@link #gescheitert}, und die Bühne nimmt ihn weg.
 * <p>
 * <b>Geführt gehen</b> (seit FG2, Werkbuch 194, F324–F326): {@link #gehezu} sucht in einem eigenen Faden den schnellsten Weg
 * ({@link Wegsuche}); die Bildschleife läuft weiter. Ist er da, geht die Person ihn von selbst: auf einen Punkt
 * {@link #VORAUS} m voraus auf der Linie zu. Der Blick folgt der Richtung des Wegs {@link #BLICK_VORAUS} m voraus, weich
 * mit {@link #BLICK_S} s; wer mit der Maus oder den Pfeiltasten schaut, schaut frei, und {@link #MAUS_S} s nach der letzten
 * Bewegung kehrt der Blick auf den Weg zurück. W A S D beenden das Führen. Steht die Person länger als {@link #FEST_S} s
 * an, wird neu gesucht, höchstens zweimal.
 * <p>
 * <b>Rad</b> (F327 A): {@link #gangart} schaltet zwischen Gehen und Fahrrad; ein geführter Weg wird dann neu gesucht.
 * <p>
 * <b>Watt, Wind, Ton</b> (seit FG3, Werkbuch 196, F331–F338): Der Wind der Welt wirkt auf den {@link Geher}; im Sturm
 * schwankt der Blick. Im trockenen Watt sagt {@link #trockenBis}, bis wann der Ort trocken bleibt ({@link Tideort}), und
 * {@link #WARNUNG} s vorher kommt eine Meldung. Kommt ein bewegliches Hindernis (ein Pferdebus) der Person zu nahe, weicht
 * sie zur Seite. Je Schritt meldet {@link #tonMelder} einen Tritt mit dem Boden.
 * <p>
 * {@link #weiter} ruft die Bildschleife; die Zahlen des Stands ({@link #tempo}, {@link #untergrund} …) liest jeder Faden.
 */
public final class Gehblick implements Kamera {
    public static final String VERSION = "0.3";
    /** Seit FG2: so weit voraus auf der Linie liegt der Punkt, auf den die Person zugeht (m) [G]; mit dem Rad 0,6 s Fahrt, mindestens dies. */
    public static final double VORAUS = 1.5;
    /** Seit FG2: näher am Ziel gilt es als erreicht (m). */
    public static final double ANKUNFT = 0.7;
    /** Seit FG2 (F326 A): der Blick folgt dem Weg so weit voraus (m) [G], mit diesem Verzug (s) [G]. */
    public static final double BLICK_VORAUS = 8, BLICK_S = 0.7;
    /** Seit FG2 (F326 A): so lange nach der letzten Bewegung der Maus bleibt der freie Blick (s); dann kehrt er mit diesem Verzug zurück (s) [G]. */
    public static final double MAUS_S = 1.5, ZURUECK_S = 0.5;
    /** Seit FG2: steht die Person beim Führen so lange an (s), wird neu gesucht [G]. */
    public static final double FEST_S = 2.5;
    /** Seit FG2: mit dem Rad vor einer Biegung über diesem Winkel (Grad) nur mit diesem Teil des Tempos [G]. */
    public static final double BIEGUNG = 40, BIEGUNG_TEMPO = 0.5;
    /** Umkreis (m), in dem beim Absetzen ein Ort zum Stehen gesucht wird [G]. */
    public static final double UMKREIS = 25;
    /** Seit FG3 (F337 A): so lange vor dem Wasser kommt die Warnung (s der Szene). */
    public static final double WARNUNG = 1800;
    /** Seit FG3 (F334 A): so weit weicht die Person einem beweglichen Hindernis höchstens aus (m). */
    public static final double AUSWEICHEN = 6;

    public final Gehwelt welt;
    public final Geher geher;
    private final Supplier<double[]> wunsch;
    private volatile double[] ziel;
    private double richtung = Double.NaN, neigung = Double.NaN, bildwinkel = Double.NaN;
    private volatile boolean gescheitert;
    /** Szenenzeit des letzten Bilds (s), für den Strom am Ort. */
    public volatile double zeit;

    /** Stand nach dem letzten Bild: Tempo (m/s), Tiefe (m), Strom (m/s), Produkt (m²/s), Ort (Ost, Nord), Weg (m). */
    public volatile double tempo, tiefe, strom, produkt, ost, nord, weg;
    /** Stand nach dem letzten Bild: Untergrund in Worten, Grund einer Sperre (null: frei). */
    public volatile String untergrund = "", sperre;
    /**
     * Ein fester Wunsch {vor, seit, schnell} statt der Tasten (null: die Tasten); die Richtung bleibt der Blick. Für
     * Prüfungen und für ein geführtes Gehen.
     */
    public volatile double[] vorgabe;
    /** Eine Meldung für die Oberfläche (ein Absetzen ohne Platz); wer sie zeigt, setzt sie auf null. */
    public volatile String meldung;
    /** Hat der Blick einen Ort gefunden und geht? */
    public volatile boolean steht;
    /** Mittlere Kosten von {@link #weiter} (ms), gleitend über rund 100 Bilder. */
    public volatile double kostenMs;

    // ---- seit FG2: geführt gehen
    /** Wasser für die Wegsuche in ihrem Faden: {Spiegel m NHN oder NaN, Hs m}; null: die Suche rechnet trocken. */
    public volatile BiFunction<Double, Double, double[]> wasserSuche;
    /** Wird geführt gegangen? Wird ein Weg gesucht? */
    public volatile boolean fuehrt, sucht;
    /** Beim Führen: Rest des Wegs (m) und seine Zeit (s); der Weg im Ganzen (null: keiner). */
    public volatile double rest, restzeit;
    public volatile Wegsuche.Weg route;
    /** Beim Führen: die Linie des Wegs {Ost[], Nord[]} (null: keine) und wie weit sie gegangen ist (m). */
    public volatile double[][] linie;
    public volatile double gegangen;
    /** Das Ziel des Führens {Ost, Nord} (null: keins). */
    public volatile double[] zielort;
    /** Stand nach dem letzten Bild: fährt das Rad (sonst geschoben oder zu Fuß)? Auf welchem Deck (null, „Anleger“, „Steg“)? */
    public volatile boolean radelt;
    public volatile String deck;
    /** Zahl der Suchen seit dem Absetzen und die Dauer der letzten (ms). */
    public volatile int suchen;
    public volatile double suchMs;
    // ---- seit FG3: Watt, Wind, Ton
    /** Meldet einen Tritt: Art ({@code Tonereignisse.TRITT + " " + Boden}), Ost, Nord, Höhe (m NHN), Stärke 0 … 1. */
    public interface Tonmelder {
        void tritt(String art, double ost, double nord, double hoehe, double staerke);
    }

    /** Wohin die Tritte gemeldet werden (null: nirgends). */
    public volatile Tonmelder tonMelder;
    /** Bis wann ein Ort trocken bleibt (null: keine Angabe); die Uhrzeit zu einer Zeit der Szene, „14:10“ (null: keine). */
    public volatile Tideort tide;
    public volatile java.util.function.DoubleFunction<String> uhrzeit;
    /** Stand nach dem letzten Bild: Wind am Kopf (m/s), sein Teil längs des Wegs (m/s, Rückenwind positiv), gebückt im Sturm? */
    public volatile double wind, windLaengs;
    public volatile boolean gebueckt;
    /** Stand nach dem letzten Bild: der Belag; so tief eingesunken (m); der Boden des letzten Tritts (Index in {@code Tonereignisse.TRITT_BODEN}; −1: keiner). */
    public volatile Belag belag = Belag.WEG;
    public volatile double sinkt;
    public volatile int trittBoden = -1;
    /** Zahl der Tritte seit dem Absetzen; wie oft die Person einem Hindernis ausgewichen ist. */
    public volatile long tritte;
    public volatile int ausgewichen;
    /**
     * Im trockenen Watt: bis wann der Ort trocken bleibt (s der Szene); NaN: keine Angabe (nicht im Watt, nass, noch nicht
     * gelesen); +∞: bis zum Ende der Daten.
     */
    public volatile double trockenBis = Double.NaN;
    /** Rollt das Rad, ohne dass getreten wird (für den Freilauf im Ton)? */
    public volatile boolean freilauf;
    private long letzterTritt = Long.MIN_VALUE;
    private boolean gewarnt, hochGemeldet;
    private volatile double[] gehziel;
    private volatile boolean gehEnde;
    private volatile Object[] ergebnis;
    private Wegsuche suche;
    private Gangart suchArt;
    private double[] wo, wn, ws;
    private int stueck, neuGesucht;
    private double fort, folge = Double.NaN, versatz, letzte = Double.NaN, mausRuhe, festS;

    /**
     * @param welt   die Welt (gehört von nun an dem Faden der Bildschleife)
     * @param wunsch je Bild {vor, seit, schnell}: −1 … 1, −1 … 1, über 1 heißt zügig (wie {@link Steuerung#wunsch})
     */
    public Gehblick(Gehwelt welt, Supplier<double[]> wunsch) {
        this.welt = welt;
        this.geher = new Geher(welt);
        this.wunsch = wunsch;
    }

    /**
     * Setzt die Person ab: am nächsten Ort um (ost, nord), an dem man stehen kann. Richtung, Neigung und Bildwinkel gelten
     * mit dem nächsten Bild; NaN lässt den Wert, wie er ist. Aus jedem Faden.
     */
    public void absetzen(double ost, double nord, double richtung, double neigung, double bildwinkel) {
        ziel = new double[] {ost, nord, richtung, neigung, bildwinkel};
    }

    /**
     * Seit FG2 (F324 A, F325 A): geht von selbst nach (ost, nord), auf dem schnellsten Weg über das begehbare Gelände. Die
     * Suche läuft in einem eigenen Faden; ihr Ergebnis sagt {@link #meldung}. Aus jedem Faden.
     */
    public void gehezu(double ost, double nord) {
        neuGesucht = 0;
        gehziel = new double[] {ost, nord};
    }

    /** Seit FG2: beendet das Führen und eine laufende Suche; die Person bleibt stehen. Aus jedem Faden. */
    public void gehezuEnde() { gehEnde = true; }

    /** Seit FG2 (F327 A): zu Fuß oder mit dem Rad; gilt mit dem nächsten Bild. Aus jedem Faden. */
    public void gangart(Gangart a) { geher.gangart = a; }

    public Gangart gangart() { return geher.gangart; }

    /** Gab es am gewünschten Ort keinen Platz zum Stehen? Dann gilt der Blick nicht mehr. */
    public boolean gescheitert() { return gescheitert; }

    @Override public Blick weiter(double dt, double szenenzeit, Blick jetzt) {
        long n0 = System.nanoTime();
        zeit = szenenzeit;
        double[] z = ziel;
        if (z != null) {
            ziel = null;
            double[] p = geher.platz(z[0], z[1], UMKREIS);
            if (p == null) {
                if (!steht) gescheitert = true;
                meldung = "Dort kann man nicht stehen (Haus, Graben oder zu tiefes Wasser im Umkreis von " + (int) UMKREIS + " m)";
            } else {
                fuehrungEnde();
                geher.setze(p[0], p[1]);
                letzterTritt = Long.MIN_VALUE;
                gewarnt = hochGemeldet = false;
                richtung = z[2];
                neigung = z[3];
                bildwinkel = z[4];
                steht = true;
                sperre = null;
            }
        }
        if (!steht) return null;
        double[] gz = gehziel;
        if (gz != null) {
            gehziel = null;
            sucheStarten(gz[0], gz[1]);
        }
        if (gehEnde) {
            gehEnde = false;
            fuehrungEnde();
        }
        Object[] e = ergebnis;
        if (e != null) {
            ergebnis = null;
            if (e[0] == suche) uebernimm((Wegsuche.Weg) e[1]);
        }
        if (fuehrt && geher.gangart != suchArt) sucheStarten(zielort[0], zielort[1]);   // die Gangart hat gewechselt: neu suchen
        double[] vg = vorgabe, w = vg != null ? vg : wunsch == null ? null : wunsch.get();
        // seit FG3 (F334 A): ein bewegliches Hindernis ist der Person zu nahe gekommen: zur Seite
        if (!welt.freiVonHindernissen(geher.ost, geher.nord, geher.halbmesser)) {
            double[] p = geher.platz(geher.ost, geher.nord, AUSWEICHEN);
            if (p != null) {
                geher.versetze(p[0], p[1]);
                ausgewichen++;
            }
        }
        Blick b = jetzt.kopie();
        if (!Double.isNaN(richtung)) b.richtung = (richtung % 360 + 360) % 360;
        if (!Double.isNaN(neigung)) b.neigung = neigung;
        if (!Double.isNaN(bildwinkel)) b.bildwinkel = bildwinkel;
        richtung = neigung = bildwinkel = Double.NaN;
        if ((fuehrt || sucht) && w != null && (Math.abs(w[0]) > 0.01 || Math.abs(w[1]) > 0.01)) {   // W A S D: selbst gehen
            fuehrungEnde();
            meldung = "Geführtes Gehen beendet";
        }
        if (fuehrt) fuehre(dt, b, w != null && w[2] > 1);
        else {
            letzte = Double.NaN;
            geher.schritt(dt, w == null ? 0 : w[0], w == null ? 0 : w[1], b.richtung, w != null && w[2] > 1);
        }
        radelt = geher.radelt;
        deck = welt.koerperdeck(geher.ost, geher.nord);
        b.ost = geher.augeOst;
        b.nord = geher.augeNord;
        b.hoehe = geher.augeHoehe;
        b.rollen = geher.kopf.rollen;                                       // seit FG3: im Sturm schwankt der Blick
        wind = geher.wind;
        windLaengs = geher.windLaengs;
        gebueckt = geher.gebueckt;
        belag = geher.belag;
        sinkt = geher.sinkt;
        freilauf = geher.radelt && geher.tempo > 1 && (geher.soll < geher.tempo - 0.1 || geher.tempo >= Math.max(com.dan.physics.gang.Tempo.RAD_MAX, geher.radTempo) - 0.02);
        tritt();
        tide(szenenzeit);
        tempo = geher.tempo;
        tiefe = geher.tiefe;
        strom = geher.strom;
        produkt = geher.produkt;
        ost = geher.ost;
        nord = geher.nord;
        weg = geher.weg;
        untergrund = welt.untergrund(geher.ost, geher.nord);
        sperre = geher.tempo < 0.05 ? geher.sperre : null;
        double ms = (System.nanoTime() - n0) / 1e6;
        kostenMs = kostenMs == 0 ? ms : kostenMs + (ms - kostenMs) * 0.01;
        return b;
    }

    // ------------------------------------------------------------------ seit FG3: Tritte, Tide

    /** Der Boden unter den Füßen für den Ton: Index in {@code Tonereignisse.TRITT_BODEN}. */
    public int boden() {
        if (geher.tiefe > 0.03) return Tonereignisse.WASSER;
        double o = geher.ost, n = geher.nord;
        String kd = welt.koerperdeck(o, n);
        if (kd != null) return kd.equals("Anleger") ? Tonereignisse.HART : Tonereignisse.HOLZ;
        if (welt.bruecken != null && !Double.isNaN(welt.bruecken.deck(o, n))) return Tonereignisse.HOLZ;
        int a = welt.art(o, n);
        if (a == Gestalt.ASPHALT || a == Gestalt.BETON) return Tonereignisse.HART;
        if (a == Gestalt.KLINKER) return Tonereignisse.KLINKER;
        if (a == Gestalt.SCHOTTER) return Tonereignisse.SCHOTTER;
        if (a == Gestalt.HOLZ) return Tonereignisse.HOLZ;
        return switch (geher.belag) {
            case STEIN -> Tonereignisse.STEIN;
            case SAND -> Tonereignisse.SAND;
            case WATT, SANDWATT -> Tonereignisse.WATT;
            case MISCHWATT, SCHLICK -> Tonereignisse.SCHLICK;
            default -> Tonereignisse.GRAS;
        };
    }

    /** Je Schritt ein Tritt: wenn die Phase des Kopfs über eine ganze Zahl geht (dort setzt der Fuß auf). */
    private void tritt() {
        long tr = (long) Math.floor(geher.kopf.phase);
        if (letzterTritt == Long.MIN_VALUE || geher.tempo < 0.2 || geher.radelt) {
            letzterTritt = tr;
            return;
        }
        if (tr == letzterTritt) return;
        letzterTritt = tr;
        tritte++;
        int bo = boden();
        trittBoden = bo;
        Tonmelder m = tonMelder;
        if (m == null) return;
        double st = bo == Tonereignisse.WASSER ? Math.max(0.2, Math.min(1, geher.tiefe / 0.4)) : Math.max(0.3, Math.min(1, 0.35 + 0.25 * geher.tempo));
        m.tritt(Tonereignisse.TRITT + " " + Tonereignisse.TRITT_BODEN[bo], geher.ost, geher.nord, geher.boden(), st);
    }

    /** Im trockenen Watt: bis wann der Ort trocken bleibt, die Warnung davor; im zu tiefen Wasser eine Meldung. */
    private void tide(double ts) {
        Tideort td = tide;
        double bis = Double.NaN;
        boolean watt = geher.belag.watt() || geher.belag == Belag.SAND;
        if (td != null && watt && geher.tiefe <= 0.02) {
            td.frage(geher.ost, geher.nord);
            bis = td.bis(geher.ost, geher.nord, ts, welt.boden(geher.ost, geher.nord));
        }
        trockenBis = bis;
        if (!Double.isNaN(bis) && !Double.isInfinite(bis)) {
            if (bis - ts <= WARNUNG && !gewarnt) {
                gewarnt = true;
                java.util.function.DoubleFunction<String> u = uhrzeit;
                meldung = "Das Wasser kommt: hier trocken bis " + (u != null ? u.apply(bis) : dauer(Math.max(0, bis - ts)) + " von jetzt");
            } else if (bis - ts > WARNUNG + 600) gewarnt = false;
        } else if (!watt || Double.isInfinite(bis)) gewarnt = false;
        // das Wasser ist über die Grenze gestiegen, wo die Person steht (F337 A): Sie bleibt stehen
        boolean hoch = geher.tiefe > com.dan.physics.gang.Tempo.TIEFE_MAX || geher.produkt > geher.grenze();
        if (hoch && !hochGemeldet) meldung = "Wasser zu hoch zum Gehen – Umschalt+Klick in die Karte setzt um";
        hochGemeldet = hoch;
    }

    // ------------------------------------------------------------------ seit FG2: geführt gehen

    private void sucheStarten(double o, double n) {
        Wegsuche alt = suche;
        if (alt != null) alt.abbruch = true;
        Gehwelt w = welt.fuerFaden();
        w.wasserQuelle = wasserSuche;
        suchArt = geher.gangart;
        Wegsuche neu = new Wegsuche(w, geher.halbmesser, geher.grenze(), suchArt);
        neu.radTempo = geher.radTempo;
        suche = neu;
        fuehrt = false;
        sucht = true;
        route = null;
        linie = null;
        zielort = new double[] {o, n};
        festS = 0;
        suchen++;
        meldung = "Weg wird gesucht …";
        double so = geher.ost, sn = geher.nord;
        Thread t = new Thread(() -> {
            Wegsuche.Weg r = null;
            try {
                r = neu.suche(so, sn, o, n);
            } catch (RuntimeException | OutOfMemoryError x) {
                neu.grund = x instanceof OutOfMemoryError ? "zu weit" : String.valueOf(x);
            }
            ergebnis = new Object[] {neu, r};
        }, "Wegsuche");
        t.setDaemon(true);
        t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        t.start();
    }

    private void uebernimm(Wegsuche.Weg r) {
        sucht = false;
        if (r == null) {
            String g = suche == null ? null : suche.grund;
            suche = null;
            if ("abgebrochen".equals(g)) return;
            zielort = null;
            meldung = "kein Platz am Ziel".equals(g) ? "Dort kann man nicht stehen (Haus, Graben oder zu tiefes Wasser im Umkreis von " + (int) Wegsuche.UMKREIS + " m)"
                    : "zu weit".equals(g) ? "Das Ziel ist zu weit für die Wegsuche" : "Kein Weg dorthin (Wasser oder Gräben dazwischen)";
            return;
        }
        suchMs = r.ms();
        wo = r.ost();
        wn = r.nord();
        ws = r.strecke();
        fort = 0;
        stueck = 0;
        festS = 0;
        route = r;
        linie = new double[][] {wo, wn};
        gegangen = 0;
        rest = r.laenge();
        restzeit = r.dauer();
        fuehrt = true;
        letzte = Double.NaN;
        meldung = String.format(java.util.Locale.GERMAN, "%s: %s, rund %s, %.0f %% auf Wegen", suchArt == Gangart.RAD ? "Weg mit dem Rad" : "Weg zu Fuß",
                strecke(r.laenge()), dauer(r.dauer()), 100 * r.aufWegen())
                + (r.fehlt() > 1 ? " – er endet " + strecke(r.fehlt()) + " vor dem Ziel (dahinter Gräben oder Wasser)" : "");
    }

    private void fuehrungEnde() {
        Wegsuche alt = suche;
        if (alt != null && sucht) alt.abbruch = true;
        suche = null;
        fuehrt = sucht = false;
        route = null;
        linie = null;
        zielort = null;
        wo = wn = ws = null;
        letzte = Double.NaN;
        festS = 0;
    }

    /** Der Punkt der Linie bei der Länge s (m ab dem Anfang). */
    private double[] punkt(double s) {
        int n = ws.length;
        if (s <= 0) return new double[] {wo[0], wn[0]};
        if (s >= ws[n - 1]) return new double[] {wo[n - 1], wn[n - 1]};
        int i = Math.max(0, Math.min(n - 2, stueck));
        while (i > 0 && ws[i] > s) i--;
        while (i < n - 2 && ws[i + 1] < s) i++;
        double l = ws[i + 1] - ws[i], t = l > 1e-9 ? (s - ws[i]) / l : 0;
        return new double[] {wo[i] + t * (wo[i + 1] - wo[i]), wn[i] + t * (wn[i + 1] - wn[i])};
    }

    private static double winkel(double a) { return ((a + 180) % 360 + 360) % 360 - 180; }

    /** Ein Bild geführt: Fortschritt auf der Linie, Schritt auf den Punkt voraus, Blick dem Weg nach. */
    private void fuehre(double dt, Blick b, boolean schnell) {
        int n = ws.length;
        double px = geher.ost, py = geher.nord, lang = ws[n - 1];
        // Fortschritt: der nächste Punkt der Linie im Fenster um den letzten Stand (nie zurück)
        double best = Double.MAX_VALUE, sBest = fort;
        for (int i = stueck; i < n - 1 && ws[i] <= fort + 8; i++) {
            double dx = wo[i + 1] - wo[i], dy = wn[i + 1] - wn[i], l2 = dx * dx + dy * dy;
            double t = l2 > 1e-12 ? Math.max(0, Math.min(1, ((px - wo[i]) * dx + (py - wn[i]) * dy) / l2)) : 0;
            double ex = wo[i] + t * dx - px, ey = wn[i] + t * dy - py, q = ex * ex + ey * ey;
            if (q < best - 1e-9) { best = q; sBest = ws[i] + t * Math.sqrt(l2); }
        }
        fort = Math.max(fort, sBest);
        while (stueck < n - 2 && ws[stueck + 1] <= fort) stueck++;
        double restweg = Math.max(0, lang - fort), dz = Math.hypot(wo[n - 1] - px, wn[n - 1] - py);
        Wegsuche.Weg r = route;
        rest = restweg;
        gegangen = fort;
        restzeit = r != null && r.laenge() > 0 ? r.dauer() * restweg / r.laenge() : 0;
        if (dz < ANKUNFT || (restweg < 0.05 && dz < 2)) {
            double l = r == null ? 0 : r.laenge();
            fuehrungEnde();
            meldung = "Angekommen (" + strecke(l) + ")";
            geher.schritt(dt, 0, 0, b.richtung, false);
            return;
        }
        double v = geher.tempo;
        boolean rad = geher.gangart == Gangart.RAD;
        double[] zp = punkt(fort + (rad ? Math.max(VORAUS, 0.6 * v) : VORAUS));
        double gr = Math.hypot(zp[0] - px, zp[1] - py) > 0.05 ? Math.toDegrees(Math.atan2(zp[0] - px, zp[1] - py)) : b.richtung;
        // am Ziel auslaufen; mit dem Rad vor einer Biegung langsamer
        double bw = v * v / (2 * (rad ? Geher.BREMSEN_RAD : Geher.BESCHLEUNIGUNG)), vor = Math.max(0.25, Math.min(1, restweg / (bw + 0.6)));
        if (rad) {
            double grenze = fort + bw + 3;
            for (int i = Math.max(1, stueck); i < n - 1 && ws[i] <= grenze; i++) {
                if (ws[i] < fort) continue;
                double a0 = Math.atan2(wo[i] - wo[i - 1], wn[i] - wn[i - 1]), a1 = Math.atan2(wo[i + 1] - wo[i], wn[i + 1] - wn[i]);
                if (Math.abs(winkel(Math.toDegrees(a1 - a0))) > BIEGUNG) { vor = Math.min(vor, BIEGUNG_TEMPO); break; }
            }
        }
        geher.schritt(dt, vor, 0, gr, schnell);
        // steht an: neu suchen, höchstens zweimal
        festS = geher.tempo < 0.1 ? festS + dt : 0;
        if (festS > FEST_S) {
            double[] z = zielort;
            String sp = geher.sperre;
            if (neuGesucht < 2 && z != null) {
                neuGesucht++;
                sucheStarten(z[0], z[1]);
            } else {
                fuehrungEnde();
                meldung = "Der Weg ist versperrt" + (sp != null ? " (" + sp + ")" : "");
            }
            return;
        }
        // der Blick (F326 A): dem Weg nach; wer mit der Maus schaut, schaut frei und kehrt nach MAUS_S zurück
        if (Double.isNaN(letzte)) {
            folge = b.richtung;
            versatz = 0;
            mausRuhe = MAUS_S;
        } else {
            double d = winkel(b.richtung - letzte);
            if (Math.abs(d) > 0.02) {
                versatz = winkel(versatz + d);
                mausRuhe = 0;
            } else mausRuhe += dt;
        }
        double[] bp = punkt(fort + BLICK_VORAUS);
        double zr = Math.hypot(bp[0] - geher.ost, bp[1] - geher.nord) > 1 ? Math.toDegrees(Math.atan2(bp[0] - geher.ost, bp[1] - geher.nord)) : folge;
        folge += winkel(zr - folge) * (1 - Math.exp(-dt / BLICK_S));
        if (mausRuhe >= MAUS_S) {
            versatz *= Math.exp(-dt / ZURUECK_S);
            if (Math.abs(versatz) < 0.05) versatz = 0;
        }
        b.richtung = ((folge + versatz) % 360 + 360) % 360;
        letzte = b.richtung;
    }

    /** „850 m“, „1,6 km“. */
    public static String strecke(double m) {
        return m < 995 ? String.format(java.util.Locale.GERMAN, "%.0f m", m) : String.format(java.util.Locale.GERMAN, "%.1f km", m / 1000);
    }

    /** „40 s“, „19 min“, „1 h 05 min“. */
    public static String dauer(double s) {
        if (s < 55) return String.format(java.util.Locale.GERMAN, "%.0f s", Math.max(1, s));
        long min = Math.round(s / 60);
        return min < 60 ? min + " min" : String.format(java.util.Locale.GERMAN, "%d h %02d min", min / 60, min % 60);
    }

    /**
     * Der Stand in einer Zeile: „1,4 m/s · Klinker“, wer das Rad schiebt „geschoben 0,8 m/s · Fenne“, im Wasser dazu Tiefe und
     * Strom, an einer Sperre ihr Grund, beim Führen der Rest des Wegs.
     */
    public String text() {
        if (!steht) return "";
        String vor = (gebueckt ? "gebückt " : "") + (geher.gangart == Gangart.RAD && !radelt && tempo >= 0.05 && tempo <= 2 ? "geschoben " : "");
        StringBuilder s = new StringBuilder(vor + String.format(java.util.Locale.GERMAN, "%.1f m/s · %s", tempo, untergrund));
        if (sinkt > 0.01) s.append(String.format(java.util.Locale.GERMAN, " (sinkt %.0f cm ein)", 100 * sinkt));
        // seit FG3: der Wind, wenn er zu spüren ist (ab 5 m/s), und woher er gegen den Weg steht
        double wi = wind, wl = windLaengs;
        if (wi >= 5) s.append(String.format(java.util.Locale.GERMAN, " · Wind am Kopf %.0f m/s%s", wi, tempo < 0.05 ? "" : wl < -0.5 * wi ? " von vorn" : wl > 0.5 * wi ? " im Rücken" : " von der Seite"));
        if (tiefe > 0.02) s.append(String.format(java.util.Locale.GERMAN, " · Wasser %.2f m, Strom %.1f m/s", tiefe, strom));
        double tb = trockenBis;
        java.util.function.DoubleFunction<String> u = uhrzeit;
        if (Double.isInfinite(tb)) s.append(" · bleibt trocken");
        else if (!Double.isNaN(tb)) s.append(" · hier trocken bis ").append(u != null ? u.apply(tb) : "in " + dauer(Math.max(0, tb - zeit)));
        String sp = sperre;
        if (sp != null && !fuehrt) s.append(" · ").append(sp);
        if (sucht) s.append(" · sucht den Weg");
        else if (fuehrt) s.append(" · noch ").append(strecke(rest)).append(", ").append(dauer(restzeit));
        return s.toString();
    }
}
