package com.dan.lauf;

import com.dan.core.gitter.Gebiet;
import com.dan.core.gitter.Gelaende;
import com.dan.core.gitter.Gitter;
import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Flaeche;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Stoppuhr;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Spiegel;
import com.dan.core.zeit.Uhr;
import com.dan.render.air.Himmel;
import com.dan.render.air.Kimmung;
import com.dan.render.frame.Rahmen;
import com.dan.render.reference.Schranke;
import com.dan.render.bau.Hausbild;
import com.dan.render.terrain.Gelaendebild;
import com.dan.render.water.Wasserbild;

import java.awt.Canvas;
import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Die Bühne (Werkbuch HalligHooge Teil B, B.3; F70 A): alles, was ein Projekt braucht, um ein Gebiet mit Gelände,
 * Wasser und Himmel über einem Lauf zu zeigen – Gerät, Fläche auf einer AWT-Leinwand, Rahmen, Bildmodule,
 * {@link Bild}, Uhr und die Bildschleife. Aus {@code lauf.demo.BildDemo} herausgezogen; nichts hier ist an ein
 * Gebiet gebunden. Ein Projekt liefert das Fenster, eine Szenendatei ({@link Szenen}) und die Bedienung.
 * <pre>
 * try (Buehne b = Buehne.oeffnen(szenen.gebiet(), leinwand)) {   // die Leinwand muss schon sichtbar sein
 *     b.pegel("Hooge", 470410, 6048090, 300);
 *     b.szenario(szenen.szenario("sturm"));                       // Archiv oder live
 *     b.ansicht(szenen.ansicht("westspitze"));
 *     b.laufen();                                                 // Bildschleife, bis beenden() gerufen wird
 * }
 * </pre>
 * <b>Fäden.</b> {@link #oeffnen}, {@link #laufen} und {@link #close} gehören in einen Faden (nicht den der
 * Oberfläche). Alles andere darf die Oberfläche jederzeit rufen: Wünsche ({@link #szenario}, {@link #ansicht},
 * {@link #zeit}, {@link #zeitraffer}, {@link #rueckwaerts}, {@link #pause}) gelten ab dem nächsten Bild,
 * {@link #zustand} und {@link #pegelreihe} geben den Stand des letzten Bilds.
 * <p>
 * <b>Zeit.</b> Aus dem Archiv läuft die Szenenzeit mit jedem Zeitraffer vor und zurück und springt; an den Enden
 * bleibt sie stehen. Live begrenzt die Physik den Zeitraffer, rückwärts und Springen gibt es nicht.
 * <p>
 * <b>Ohne Fenster</b> ({@link #ohneFenster}) zeichnet die Bühne Standbilder in ein Bild auf der Karte, auf demselben
 * Weg wie {@code BildCheck}: für Prüfungen.
 * <p>
 * <b>Seit W2</b> (Werkbuch HalligHooge 113): {@link Laden} meldet die Schritte beim Öffnen; {@link #einblendung()} gibt
 * die Einblendungen ({@code render.overlay}), die nach dem Messblick über das Bild gelegt werden – im Fenster und in
 * {@link #bildzeiten}, nie im Foto und nie im Standbild (außer mit {@link #standbild(Blick, double, boolean)}).
 */
public final class Buehne implements AutoCloseable {
    /** Der Stand nach einem Bild; ein neues Objekt je Bild, nie geändert. */
    public static final class Zustand {
        /** Das Szenario (null: noch keins). */
        public Szenario szenario;
        public boolean live, pause, rueckwaerts;
        /** Woher die Stände kommen, kurz. */
        public String herkunft = "";
        /** Szenenzeit: s seit dem Start der Quelle und als UTC (null ohne Quelle). */
        public double t;
        public Instant jetzt;
        /** Start der Quelle (UTC) und der Bereich der Stände (s seit Start); live wächst das Ende mit der Physik. */
        public Instant start;
        public double tAnfang, tEnde;
        /** Zeitraffer: gewollt, gehalten, und was die Physik schafft (NaN aus dem Archiv). */
        public double gewollt, gehalten, erreichbar = Double.NaN;
        public double bilderJeS;
        /** Wind am Auge (m/s) und Wasserstand am Pegel (m NHN; NaN: trocken oder kein Pegel). */
        public double wind, pegel = Double.NaN;
        /** Seit W2: Wind am Auge als Vektor (m/s, nach Ost und Nord: wohin er weht). */
        public double windU, windV;
        /** Der Blick dieses Bilds. */
        public Blick blick;
        public long bilder;
        /** Letzter Fehler beim Wechsel des Szenarios oder aus dem Lauf (null: keiner). */
        public String fehler;
        /**
         * Seit W5c: wie lange die Uhr schon auf Stände wartet (s; 0: sie wartet nicht), wie lange sie zuletzt gewartet hat
         * und wie oft seit dem Öffnen des Szenarios.
         */
        public double datenWarten, datenGewartet;
        /** Seit D1 (Werkbuch HalligHooge 162): wie lange die Uhr seit dem Öffnen des Szenarios zusammen auf Stände gewartet hat (s). */
        public double datenGewartetSumme;
        public int datenWarteZahl;

        /** Eine Zeile für die Einblendung: Zeit in der Zone, Pegel, Wind, Zeitraffer, Bilder/s, Herkunft. */
        public String text(ZoneId zone, String pegelName) {
            if (fehler != null) return "Fehler – " + fehler;
            if (jetzt == null) return "Kein Szenario";
            String p = pegelName == null ? "" : " · Pegel " + pegelName + " " + (Double.isNaN(pegel) ? "trocken" : String.format(Locale.GERMAN, "%+.2f m NHN", pegel));
            String r = live ? String.format(Locale.GERMAN, "Zeitraffer %.0f (gewollt %.0f, die Physik schafft %.0f)", gehalten, gewollt, erreichbar)
                    : String.format(Locale.GERMAN, "Zeitraffer %.0f%s", gehalten, pause ? " (angehalten)" : "");
            return String.format(Locale.GERMAN, "%s%s · Wind %.1f m/s · %s · %.1f Bilder/s · %s", ZEIT.withZone(zone).format(jetzt), p, wind, r, bilderJeS, herkunft);
        }
    }

    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss zzz", Locale.GERMAN);

    public final File ordner;
    public final Gebiet gebiet;
    public final Gelaende gelaende;
    /** Seit K5: die Decks der Brücken ({@code gestalt/bruecken.txt}); null ohne. Pferdebusse fahren über sie, nicht durch den Graben. */
    public final com.dan.core.szene.Bruecken bruecken;
    public final Steuerung steuerung = new Steuerung();
    /** Name des Geräts und Treiber, für die Einblendung. */
    public final String geraet;

    private final List<AutoCloseable> teile = new ArrayList<>();
    private final Geraet g;
    private final Konto konto;
    private final Flaeche flaeche;
    private final Rahmen rahmen;
    private final Himmel himmel;
    /** Seit P10b: die Kimmung, letzter Teil des Bilds; ohne Luft in der Quelle lässt sie das Bild, wie es ist. */
    public final Kimmung kimmung;
    private final Gelaendebild gelaendebild;
    private final Wasserbild wasser;
    /** Seit P12a: die Häuser (null: das Gebiet hat keine, {@code bau/gebaeude.bin}); an oder aus mit {@link #haeuser(boolean)}. */
    private final Hausbild haeuser;
    /** Seit P12c: der Bewuchs (Gehölze aus {@code bau/gehoelz.bin}, Halme am Auge); null ohne Gehölze. */
    private final com.dan.render.bewuchs.Bewuchsbild bewuchs;
    /** Seit P13c: die Brandung an den Böschungen (null: das Gebiet hat keine Kanten, {@code brandung/kanten.txt}). */
    private final com.dan.render.brandung.Brandungsbild brandung;
    /** Seit S10b: das Feld des Uferbands und sein Bildteil (legt den Puffer ab); aus mit {@code -Dlauf.uferband=aus}. */
    private Uferfeld uferfeld;
    private com.dan.render.water.Uferbild uferbild;
    private Naessefeld naessefeld;
    private com.dan.render.terrain.Naessebild naessebild;
    private final Stoppuhr stoppuhr;
    /** Ohne Fenster: das Ziel der Standbilder. */
    private com.dan.core.gpu.Bild ausgabe;
    private final int breite, hoehe;
    /** Das feinste Gitter in UTM des Gebiets: für Länge und Breite eines Orts. */
    private final Gitter utm;

    private Szenario szenario;
    private Lauf lauf;
    private Archivquelle archiv;
    private Bild bild;
    private Uhr uhr;
    private double tAnfang, tEnde;
    private volatile Pegelreihe reihe;

    private volatile Szenario neuesSzenario;
    private volatile Ansicht neueAnsicht;
    private volatile double sprung = Double.NaN, raffer = 100;
    private volatile boolean rueckwaerts, pause, ende, wechselt;
    private volatile Zustand zustand = new Zustand();
    private volatile String fehler;

    private String pegelName;
    private double pegelOst = Double.NaN, pegelNord, pegelUmkreis;

    /** Seit P11b: das Foto (null: keins), der Wunsch nach einem und die Schranke des Geländes (einmal je Mitte gebaut). */
    private volatile Foto foto;
    private volatile Fotowunsch fotoWunsch;
    private Schranke schranke;

    /** Seit P11c2: der Messblick (null, bis er zum ersten Mal gebraucht wird), seine Quelle und ob er an ist. */
    private com.dan.render.analysis.Messblick messblick;
    private volatile Messquelle messquelle;
    private volatile boolean messblickAn, schnittAn;

    /**
     * Seit W2: meldet die Schritte beim Öffnen der Bühne, der Reihe nach, mit dem Anteil der Arbeit, der danach getan ist
     * (0 … 1, steigend; der letzte Schritt meldet 1). Gerufen im Faden, der öffnet.
     */
    public interface Laden {
        void schritt(String name, double anteil);

        Laden STILL = (n, a) -> { };
    }

    /** Die Schritte beim Öffnen und ihr Anteil an der Arbeit [G] (aus Lauf W1: Gelände und Bewuchs sind die großen). */
    static final String[] SCHRITTE = {"Gebiet", "Gerät", "Fläche", "Rahmen", "Himmel", "Gelände", "Häuser", "Bewuchs", "Wasser", "Brandung", "Kimmung", "Fertig"};
    static final double[] ANTEILE = {0.02, 0.10, 0.16, 0.20, 0.24, 0.55, 0.62, 0.80, 0.86, 0.92, 1.0};

    /** Seit W2: die Einblendungen (null, bis sie zum ersten Mal gebraucht werden). */
    private com.dan.render.overlay.Einblendung einblendung;

    /** Ein Wunsch nach einem Foto: Titel, Größe (Bildpunkte), Ordner der Ablage, Zeitgrenze (s). */
    private record Fotowunsch(String titel, int breite, int hoehe, File ablage, double zeitgrenze) { }

    private Buehne(File gb, Canvas leinwand, int w, int h, Laden laden) throws Exception {
        if (laden == null) laden = Laden.STILL;
        laden.schritt(SCHRITTE[0], 0);
        ordner = gb;
        gebiet = Gebiet.lies(gb);
        gelaende = Gelaende.ordner(new File(gb, "gelaende"));
        bruecken = com.dan.core.szene.Bruecken.lies(new File(gb, "gestalt"));
        Gitter fein = null;
        for (Gebiet.Eintrag e : gebiet.kette()) if (e.gitter().lage == Gitter.Lage.UTM && (fein == null || e.gitter().dx < fein.dx)) fein = e.gitter();
        utm = fein;
        try {
            laden.schritt(SCHRITTE[1], ANTEILE[0]);
            if (leinwand != null) {
                Geraet.Optionen o = new Geraet.Optionen();
                o.flaeche = true;
                o.strahlen = false;
                g = halte(new Geraet(o));
                laden.schritt(SCHRITTE[2], ANTEILE[1]);
                flaeche = halte(new Flaeche(g, leinwand, true));
                konto = g.konto("Buehne", 3L << 30);
                // die Fläche hat erst eine Größe, wenn das Fenster steht
                for (int i = 0; i < 50 && (flaeche.breite() == 0 || flaeche.hoehe() == 0); i++) {
                    Thread.sleep(100);
                    flaeche.neuBauen();
                    leeresBild();
                }
                breite = Math.max(16, flaeche.breite());
                hoehe = Math.max(16, flaeche.hoehe());
            } else {
                g = halte(new Geraet());
                laden.schritt(SCHRITTE[2], ANTEILE[1]);
                flaeche = null;
                konto = g.konto("Buehne", 3L << 30);
                breite = w;
                hoehe = h;
            }
            geraet = g.name + " (" + g.treiber + ")";
            laden.schritt(SCHRITTE[3], ANTEILE[2]);
            rahmen = halte(new Rahmen(g, konto, breite, hoehe));
            laden.schritt(SCHRITTE[4], ANTEILE[3]);
            himmel = halte(new Himmel(g, konto));
            laden.schritt(SCHRITTE[5], ANTEILE[4]);
            gelaendebild = halte(Gelaendebild.aus(g, konto, gb));
            laden.schritt(SCHRITTE[6], ANTEILE[5]);
            Hausbild hb = Hausbild.aus(g, konto, gb);
            haeuser = hb != null ? halte(hb) : null;
            if (haeuser != null) {
                haeuser.kruemmung = gelaendebild.hoehe.curvatureRadius;
                haeuser.an = !"aus".equals(System.getProperty("lauf.haeuser"));
            }
            // seit P12b: die Gestalt (Karte im Gelände, Körper in render.bau); aus mit -Dlauf.gestalt=aus
            if ("aus".equals(System.getProperty("lauf.gestalt"))) gestalt(false);
            // seit P12c: der Bewuchs (Gehölze, Halme); aus mit -Dlauf.bewuchs=aus
            laden.schritt(SCHRITTE[7], ANTEILE[6]);
            com.dan.render.bewuchs.Bewuchsbild bw = com.dan.render.bewuchs.Bewuchsbild.aus(g, konto, gb);
            bewuchs = bw != null ? halte(bw) : null;
            if (bewuchs != null) {
                bewuchs.kruemmung = gelaendebild.hoehe.curvatureRadius;
                bewuchs.halme(gelaendebild.gelaende, gelaendebild.gestalt(), gelaendebild.material.boden);
            }
            laden.schritt(SCHRITTE[8], ANTEILE[7]);
            wasser = halte(new Wasserbild(g, konto));
            // seit S10b (Seegang Werkbuch 119): das Uferband – Feld um das Auge aus dem Spiegel, dem Gelände und dem Seegang
            Wasserbild wu = wasser;
            uferfeld = new Uferfeld(gelaende, wu::spiegelbild, () -> wu.seegang ? wu.seeNetze() : java.util.List.of());
            Uferfeld uf = uferfeld;
            // seit S10d: Wind und Häuser für den Windschatten
            uf.windQuelle = () -> new double[] {wu.u10, wu.v10};
            try {
                File bauO = new File(gb, "bau");
                if (new File(bauO, com.dan.core.szene.Bauten.DATEI).isFile()) uf.bauten = com.dan.core.szene.Bauten.lies(bauO);
            } catch (java.io.IOException e) {
                System.out.println("Uferfeld: keine Häuser für den Windschatten: " + e);
            }
            uferbild = halte(new com.dan.render.water.Uferbild(g, konto, uf::feld, () -> wu.zeit, () -> new double[] {wu.u10, wu.v10}));
            // seit S10c (Seegang Werkbuch 120): die Nässe mit Gedächtnis – das Feld aus den Ständen der Quelle des Szenarios,
            // auf die Karte vor das Gelände
            naessefeld = new Naessefeld(gelaende, () -> { Bild bi = bild; return bi != null ? bi.quelle : null; }, () -> wu.zeit);
            Naessefeld nf = naessefeld;
            nf.ufer = uf::aktiv;                                                // seit A48: der Auflauf je Zelle aus dem Uferband
            naessebild = halte(new com.dan.render.terrain.Naessebild(g, konto, nf::feld, () -> wu.zeit, this::naesseWetter));
            laden.schritt(SCHRITTE[9], ANTEILE[8]);
            // seit P13c: die Brandung (Brecher, Auflauf, Gischt) an den Kanten; aus mit -Dlauf.brandung=aus
            com.dan.render.brandung.Brandungsbild br = com.dan.render.brandung.Brandungsbild.aus(g, konto, gb);
            brandung = br != null ? halte(br) : null;
            if (brandung != null) brandung.brandung.ton = tonEreignisse;             // seit S8c: Brecher und Überlauf klingen
            if (brandung != null) {
                brandung.kruemmung = gelaendebild.hoehe.curvatureRadius;
                Wasserbild wb = wasser;
                com.dan.core.szene.Brandung.Wasser ww = new com.dan.core.szene.Brandung.Wasser() {
                    @Override public float eta(double ost, double nord) {
                        com.dan.core.szene.Spiegelbild sb = wb.spiegelbild();
                        if (sb == null) return com.dan.core.szene.Brandung.KEIN;
                        float e = sb.etaBildUtm(ost, nord, null);
                        return Float.isNaN(e) || e < -1e29f ? com.dan.core.szene.Brandung.KEIN : e;
                    }
                    @Override public double[] seegang(double ost, double nord) {
                        return wb.seegang && wb.brandung ? com.dan.core.szene.Seegangsoptik.werte(wb.seeNetze(), wb.zeit, ost, nord) : null;
                    }
                };
                brandung.quelle = new com.dan.render.brandung.Brandungsbild.Quelle() {
                    @Override public double zeit() { return wb.zeit; }
                    @Override public com.dan.core.szene.Brandung.Wasser wasser() { return ww; }
                    @Override public double[] wind() { return new double[] {wb.u10, wb.v10}; }
                };
                // seit S9f (SF197 A): bis die erste Fläche steht, gilt ihr künftiger Bereich für die Brandung als Netz
                brandung.netzErwartet = this::brandungNetzErwartet;
            }
            // seit Sylt 2 U9b: die Leuchtfeuer des Gebiets (bau/feuer.txt) als Lichter; aus mit -Dlauf.feuer=aus
            try {
                leuchtfeuer = "aus".equals(System.getProperty("lauf.feuer")) ? null : com.dan.core.szene.Leuchtfeuer.lies(gb);
            } catch (java.io.IOException e) {
                System.out.println("Leuchtfeuer: nicht lesbar: " + e.getMessage());
            }
            // seit Sylt 2 U9d: Möwen im Aufwind an der Kante (bau/moewen.txt) als Schwimmer; aus mit -Dlauf.moewen=aus
            try {
                moewen = "aus".equals(System.getProperty("lauf.moewen")) ? null : com.dan.core.szene.Moewen.lies(gb);
            } catch (java.io.IOException | RuntimeException e) {
                System.out.println("Möwen: nicht lesbar: " + e.getMessage());
            }
            if (moewen != null) {
                moewenbild = halte(new com.dan.render.schwimmer.Schwimmerbild(g, konto, moewen.netz(), com.dan.core.szene.Moewen.material(), moewen.zahl()));
                moewenbild.kruemmung = gelaendebild.hoehe.curvatureRadius;
                System.out.println("Möwen: " + moewen.zahl());
            }
            if (leuchtfeuer != null) {
                feuerbild = halte(new com.dan.render.schwimmer.Lichterbild(g, konto));
                feuerbild.kruemmung = gelaendebild.hoehe.curvatureRadius;
                feuerbild.hof = 0.0001;                                       // [G] ein Feuer ist 10⁵ cd stark: der Hof der Bootslichter wäre eine Scheibe
                System.out.println("Leuchtfeuer: " + leuchtfeuer.beschreibe());
            }
            // seit S3c-5 (SF29 A): die Steuerung hält das Auge über dem Wasser
            steuerung.wasser = (o, n) -> wasserUndSeegang(o, n);
            laden.schritt(SCHRITTE[10], ANTEILE[9]);
            kimmung = halte(new Kimmung(g, konto));
            // seit W2: 48 Abschnitte (die Einblendungen bringen zwei mit)
            stoppuhr = leinwand != null ? halte(new Stoppuhr(g, g.grafik, 64)) : null;
        } catch (Throwable e) {
            schliesseTeile();
            throw e;
        }
        laden.schritt(SCHRITTE[11], 1.0);
    }

    private <T extends AutoCloseable> T halte(T t) {
        teile.add(t);
        return t;
    }

    /** Öffnet die Bühne auf einer Leinwand, die schon in einem sichtbaren Fenster liegt. */
    public static Buehne oeffnen(File gebiet, Canvas leinwand) throws Exception { return oeffnen(gebiet, leinwand, null); }

    /** Wie {@link #oeffnen(File, Canvas)}; seit W2 mit den Schritten an {@code laden} (null: still). */
    public static Buehne oeffnen(File gebiet, Canvas leinwand, Laden laden) throws Exception {
        if (leinwand == null) throw new IllegalArgumentException("Buehne: ohne Leinwand ohneFenster() benutzen");
        return new Buehne(gebiet, leinwand, 0, 0, laden);
    }

    /** Öffnet die Bühne ohne Fenster, für Standbilder ({@link #standbild}). */
    public static Buehne ohneFenster(File gebiet, int breite, int hoehe) throws Exception { return ohneFenster(gebiet, breite, hoehe, null); }

    /** Wie {@link #ohneFenster(File, int, int)}; seit W2 mit den Schritten an {@code laden} (null: still). */
    public static Buehne ohneFenster(File gebiet, int breite, int hoehe, Laden laden) throws Exception {
        Buehne b = new Buehne(gebiet, null, breite, hoehe, laden);
        try {
            b.ausgabe = b.halte(new com.dan.core.gpu.Bild(b.g, b.konto, "Ausgabe", breite, hoehe, com.dan.core.gpu.Bild.RGBA8S));
        } catch (Throwable e) {
            b.schliesseTeile();
            throw e;
        }
        return b;
    }

    /** Der Ort des Pegels (UTM) und der Umkreis, in dem die tiefste Zelle gilt; gilt ab dem nächsten Szenario. */
    public synchronized void pegel(String name, double ost, double nord, double umkreis) {
        pegelName = name;
        pegelOst = ost;
        pegelNord = nord;
        pegelUmkreis = umkreis;
    }

    // ------------------------------------------------------------------ Wünsche von außen

    /** Wechselt das Szenario mit dem nächsten Bild (das Bild steht, solange der Wechsel dauert). */
    public void szenario(Szenario s) {
        wechselt = true;
        neuesSzenario = s;
    }

    /** Steht ein Wechsel des Szenarios an oder läuft er gerade? Solange steht das Bild. */
    public boolean wechselt() { return wechselt; }

    /** Setzt den Blick mit dem nächsten Bild auf eine Ansicht. */
    public void ansicht(Ansicht a) { neueAnsicht = a; }

    /** Springt zur Szenenzeit t (s seit dem Start der Quelle); nur aus dem Archiv. */
    public void zeit(double t) { sprung = t; }

    /** Zeitraffer als Betrag; die Richtung setzt {@link #rueckwaerts}. */
    public void zeitraffer(double r) { raffer = Math.abs(r); }

    /** Die Zeit läuft zurück; nur aus dem Archiv. */
    public void rueckwaerts(boolean r) { rueckwaerts = r; }

    public void pause(boolean p) { pause = p; }

    private volatile boolean ruhen;

    /**
     * Seit W4 (F200 A): Die Bildschleife zeichnet nicht, solange {@code r} gilt (Karte frei für eine Ausgabe); das Bild im
     * Fenster bleibt stehen, die Szenenzeit auch.
     */
    public void ruhen(boolean r) { ruhen = r; }

    public boolean ruht() { return ruhen; }

    /** Beendet {@link #laufen} nach dem laufenden Bild. */
    public void beenden() { ende = true; }

    /** Der Stand des letzten Bilds. */
    public Zustand zustand() { return zustand; }

    /** Die Pegelreihe des Szenarios (null: kein Pegel gesetzt oder noch kein Szenario). Live wächst sie. */
    public Pegelreihe pegelreihe() { return reihe; }

    public int breite() { return flaeche != null ? flaeche.breite() : breite; }

    public int hoehe() { return flaeche != null ? flaeche.hoehe() : hoehe; }

    // ------------------------------------------------------------------ Szenario

    private void quelleWeg() {
        Flaechenwart fw = flaechenwart;
        if (fw != null) fw.szenario(null, null);                           // seit S3d: die Fläche des Seegangs weg
        flotteWeg();                                                        // seit S7b-2: die Schwimmer weg
        kliffWeg();                                                         // seit Sylt 2 U8c: die Kliffgeschichte weg
        kutschenWeg();                                                      // seit K3: die Pferdebusse weg
        Foto f = foto;
        if (f != null) f.abbrechen();
        Lauf l = lauf;
        Archivquelle a = archiv;
        lauf = null;
        archiv = null;
        bild = null;
        messquelle = null;
        kimmung.ohneLuft();
        reihe = null;
        szenario = null;
        try {
            if (l != null) l.takt.anhalten();
        } catch (RuntimeException e) {
            fehler = "Lauf: " + e.getMessage();
        }
        g.ruhe();
        for (Spiegel s : wasser.netze()) wasser.weg(s.gitter.name);
        wasser.seegangWeg();                                                // seit S10a (B1): auch die Netze des Seegangs
        if (uferfeld != null) uferfeld.vergiss();                           // seit S10b
        if (naessefeld != null) naessefeld.vergiss();                       // seit S10c
        try {
            if (l != null) l.close();
            if (a != null) a.close();
        } catch (Exception e) {
            fehler = "Schließen der Quelle: " + e;
        }
    }

    /** Wechselt die Quelle jetzt, in diesem Faden. Nur rufen, wenn die Bildschleife nicht läuft (ohne Fenster). */
    public void oeffne(Szenario s) throws Exception {
        quelleWeg();
        Bild.Quelle q;
        if (!s.live()) {
            archiv = new Archivquelle(s.archiv.toPath());
            q = archiv;
            uhr = new Uhr(archiv.start);
            tGezeigt = Double.NaN;
            wartetSeitNs = 0;
            datenWarteZahl = 0;
            datenGewartetSumme = 0;
            double[] z = archiv.zeiten();
            tAnfang = z[0];
            tEnde = z[z.length - 1];
            uhr.setze(s.beginn != null ? Math.max(tAnfang, Math.min(tEnde, uhr.t(s.beginn))) : tAnfang);
        } else {
            Lauf.Einstellung e = new Lauf.Einstellung();
            e.gebiet = ordner;
            e.start = s.start;
            e.stufen(s.stufen);
            e.karte = true;
            e.fenster3 = s.fenster3;
            e.bild = true;
            if (s.sediment) {                                                // live mit Sediment (P9c): ab dem Ende des Anlaufs der Tide
                e.sediment = Lauf.Einstellung.Sediment.KARTE;
                e.sedimentAb = e.anlauf;
            }
            e.name = "Bühne " + s.name;
            lauf = Lauf.bauen(e);
            reglerAn(lauf);
            q = lauf.bild;
            uhr = new Uhr(s.start);
            tGezeigt = Double.NaN;
            wartetSeitNs = 0;
            tAnfang = tEnde = 0;
        }
        wasser.optik.schwebstoff = Double.isNaN(s.schwebstoff) ? new com.dan.core.szene.Wasseroptik().schwebstoff : s.schwebstoff;
        bild = new Bild(q, gebiet, wasser, gelaendebild);
        // seit S10a: ohne Fenster (Prüfungen, Filme, Standbilder) rechnet die Windsee im Faden des Bilds – wiederholbar
        if (ausgabe != null && bild.windsee() != null) bild.windsee().synchron = true;
        if (uferfeld != null) uferfeld.synchron = ausgabe != null;          // seit S10b: ebenso das Feld des Uferbands
        if (naessefeld != null) naessefeld.synchron = ausgabe != null;      // seit S10c: und das der Nässe
        bild.start = uhr.start;                                            // seit S8b: die Böe aus ERA5 für die Katzenpfoten
        messquelle = new Messquelle(q, s.live() ? null : s.archiv);
        schnittAn = false;
        if (messblick != null) {
            messblick.zuruecksetzen();
            messblick.schnitt(null);
        }
        bild.kimmung = kimmung;
        bild.himmel = himmel;                         // seit P10d: Albedo der Luft aus dem Anteil des Wassers
        String pn;
        double po, pno, pu;
        synchronized (this) {
            pn = pegelName;
            po = pegelOst;
            pno = pegelNord;
            pu = pegelUmkreis;
        }
        if (!Double.isNaN(po)) reihe = Pegelreihe.aus(q, uhr.start, gebiet, pn, po, pno, pu);
        raffer = Math.abs(s.zeitraffer);
        rueckwaerts = false;
        pause = false;
        sprung = Double.NaN;
        szenario = s;
        // seit Amrum E1: Belichtung nach dem Licht, sparsamer Bewuchs (beide aus, wenn die Szenendatei nichts sagt)
        rahmen.belichtung.nachLicht = s.belichtungLicht;
        rahmen.belichtung.lichtAlbedo = Double.isNaN(s.belichtungAlbedo) ? new com.dan.render.frame.Belichtung().lichtAlbedo : s.belichtungAlbedo;
        himmel.wolkenLuft = s.wolkenLuft || "an".equals(System.getProperty("lauf.wolken.luft"));   // seit Amrum F1
        if (haeuser != null) haeuser.schattenSparsam = s.schattenSparsam || "sparsam".equals(System.getProperty("lauf.haeuser.schatten"));   // seit Amrum K1
        himmel.weich = s.himmelWeich || "weich".equals(System.getProperty("lauf.himmel.uebergang"));   // seit Amrum I1
        wellenruhe.an = s.wellenRuhen || "unsichtbar".equals(System.getProperty("lauf.seegang.ruht"));  // seit Amrum L1
        wellenWach();
        wart().schaumSparsam = s.schaumSparsam || "sparsam".equals(System.getProperty("lauf.seegang.schaum"));   // seit Amrum L1
        if (bewuchs != null) {
            bewuchs.sparsam = s.bewuchsSparsam || "an".equals(System.getProperty("lauf.bewuchs.sparsam"));
            boolean fein = s.bewuchsFein || "fein".equals(System.getProperty("lauf.bewuchs.baeume"));      // seit Amrum H1; erst bauen, dann zeigen
            if (fein) bewuchs.feinVorbereiten(bewuchs.tagFuer(s.beginn != null ? s.beginn : uhr.start));
            bewuchs.fein = fein;
        }
        if (wetterDerSzene) wetterAusSzene(s);                               // seit Wetter W4 (WF29 A)
        // seit S3d: die neue Fläche des Seegangs in der Anwendung (nur aus einem Archiv; die Bildschleife baut sie)
        wart().szenario(s.live() ? null : s.archiv.toPath(), bild.seegangAusQuelle(), raffer);   // seit S3d-2 mit dem Zeitraffer (SF39 A); seit S10a ohne die Windsee
        flotteNeu(s);                                                       // seit S7b-2: die Schwimmer des Szenarios
        kliffNeu(s);                                                        // seit Sylt 2 U8c: die Kliffgeschichte des Archivs
        kutschenNeu(s);                                                     // seit K3: die Pferdebusse (nach den Fähren)
        if (lauf != null) lauf.takt.laufen(uhr);
    }

    // ------------------------------------------------------------------ Regler im Live-Lauf (seit Steuerhaus Y2, Werkbuch HalligHooge 153)

    private volatile double[] reglerZiel = {1, 0, 0, 0};

    /**
     * Seit Y2: die Ziele der Regler für den Live-Lauf – Faktor auf den Wind aus ERA5, Drehung (Grad, im Uhrzeigersinn),
     * Aufschlag und Anstieg des Meeresspiegels (m). Die beiden letzten wirken zusammen als Wasserstand am Rand der
     * innersten Stufe ({@code HydroModul.aufschlagZiel}; der Rand von G0 liegt im Atlantik). Antrieb und hydro fahren
     * die Ziele in der Modellzeit an. Sie gelten auch für den nächsten Live-Lauf. true: ein Live-Lauf nimmt sie jetzt.
     */
    public boolean regler(double windFaktor, double windDrehung, double aufschlag, double meeresspiegel) {
        reglerZiel = new double[] {windFaktor, windDrehung, aufschlag, meeresspiegel};
        Lauf l = lauf;
        if (l == null) return false;
        reglerAn(l);
        return true;
    }

    private void reglerAn(Lauf l) {
        double[] z = reglerZiel;
        if (l.antrieb != null) {
            l.antrieb.windFaktorZiel = z[0];
            l.antrieb.windDrehungZiel = z[1];
        }
        l.hydro.aufschlagZiel = z[2] + z[3];
    }

    /** Seit Y2: die wirksamen Werte im Live-Lauf {Windfaktor, Drehung (°), Wasserstand am Rand (m)}; null ohne Live-Lauf. */
    public double[] reglerIst() {
        Lauf l = lauf;
        if (l == null) return null;
        return new double[] {l.antrieb != null ? l.antrieb.windFaktor() : 1, l.antrieb != null ? l.antrieb.windDrehung() : 0, l.hydro.aufschlag()};
    }

    // ------------------------------------------------------------------ Bildschleife

    private void leeresBild() {
        flaeche.bild(null, 0, (c, ziel) -> new Ablauf(g, g.grafik).zeichne("löschen", new com.dan.core.gpu.Bild[] {ziel}, new float[][] {{0, 0, 0, 1}}, null, null, null, x -> { })
                .aufnehmen(c, null));
    }

    /** Die Bildschleife: läuft in diesem Faden, bis {@link #beenden} gerufen wird. */
    public void laufen() throws Exception {
        if (flaeche == null) throw new IllegalStateException("Buehne ohne Fenster: standbild() benutzen");
        gelaendebild.start();
        long letzt = System.nanoTime(), fpsT = letzt, bilder = 0;
        int fpsN = 0;
        double fps = 0;
        try {
            while (!ende) {
                Szenario ns = neuesSzenario;
                if (ns != null) {
                    neuesSzenario = null;
                    fehler = null;
                    try {
                        oeffne(ns);
                    } catch (Throwable e) {
                        quelleWeg();
                        fehler = ns.name + ": " + e;
                    }
                    wechselt = neuesSzenario != null;
                    letzt = System.nanoTime();
                }
                if (ruhen) {
                    // seit W4: eine Ausgabe rechnet auf derselben Karte; das Fenster zeichnet nicht (die Zeit steht)
                    Thread.sleep(50);
                    letzt = System.nanoTime();
                    continue;
                }
                long n = System.nanoTime();
                double dt = Math.min(0.25, (n - letzt) / 1e9);
                letzt = n;
                Ansicht na = neueAnsicht;
                if (na != null) {
                    neueAnsicht = null;
                    steuerung.setze(na, gelaende, utm, uhr != null ? uhr.jetzt() : Instant.now());
                    bord(na);                                                   // seit S7c: an Bord eines Schwimmers
                }
                steuerung.zuFuss(bordKam instanceof Gehblick);                 // seit FG1: zu Fuß dreht die Steuerung nur
                steuerung.bewegen(dt, gelaende);
                Blick bk0 = steuerung.blick();
                Zustand z = new Zustand();
                z.blick = bk0;
                z.fehler = fehler;
                if (bild == null) {
                    // noch kein Szenario (oder der Wechsel schlug fehl): die Fläche lebt weiter, das Bild bleibt schwarz
                    leeresBild();
                    Thread.sleep(30);
                    zustand = z;
                    continue;
                }
                // während eines Fotos steht die Zeit, Sprünge gelten nicht: das Foto rechnet über den Ständen seines Bilds
                Foto fa = foto;
                boolean fotoAktiv = fa != null && !fa.fertig();
                if (fotoAktiv) sprung = Double.NaN;
                double gewollt = pause || fotoAktiv ? 0 : raffer, ts;
                if (lauf != null) {
                    lauf.takt.ziel = gewollt;
                    ts = lauf.takt.fuehre(uhr, dt);
                    tEnde = Math.max(tEnde, lauf.takt.zeit());
                } else {
                    double sp = sprung;
                    if (!Double.isNaN(sp)) {
                        sprung = Double.NaN;
                        uhr.setze(Math.max(tAnfang, Math.min(tEnde, sp)));
                        wart().zeitsprung();                                   // seit S3d: die Fläche des Seegangs neu
                        wetterSprung = true;                                   // seit Wetter W6a: das Wetter rechnet nach
                    }
                    uhr.zeitraffer = rueckwaerts ? -gewollt : gewollt;
                    double tVor = uhr.sekunden();
                    ts = uhr.vor(dt);
                    if (ts < tAnfang || ts > tEnde) uhr.setze(ts = Math.max(tAnfang, Math.min(tEnde, ts)));
                    // seit W5c (Werkbuch HalligHooge 131, F221 A): die Stände liest ein eigener Faden voraus; sind die zu
                    // ts nicht da (eine Platte wacht auf), hält die Uhr an und das Bild zeichnet weiter die letzte Zeit
                    Bild.Quelle q = bild.quelle;
                    q.vorlesen(ts, uhr.zeitraffer, VORLESEN_S);
                    if (!Double.isNaN(tGezeigt) && !q.bereit(ts)) {
                        if (wartetSeitNs == 0) wartetSeitNs = n;
                        uhr.setze(tVor);
                        ts = tGezeigt;
                    } else {
                        if (wartetSeitNs != 0) {
                            datenGewartet = (n - wartetSeitNs) / 1e9;
                            datenGewartetSumme += datenGewartet;
                            datenWarteZahl++;
                            wartetSeitNs = 0;
                        }
                        tGezeigt = ts;
                    }
                }
                // seit S7c: die Schwimmer vor der Kamera (eine Bordkamera sitzt am Rumpf, wie er in diesem Bild gezeichnet wird)
                flotteBild(ts, lauf != null ? gewollt : uhr.zeitraffer, dt);   // seit S7b-2: die Schwimmer
                kliffBild(ts, lauf != null ? gewollt : uhr.zeitraffer, System.nanoTime() * 1e-9);   // seit Sylt 2 U8c
                kutschenBild(ts, lauf != null ? gewollt : uhr.zeitraffer, dt);  // seit K3: die Pferdebusse (vor der Kamera: Kutschblick)
                // seit W3: eine Kamera-Quelle bestimmt den Blick dieses Bilds; die Steuerung folgt ihr
                final Blick bk = kameraBlick(bk0, dt, ts);
                z.blick = bk;
                long gc0 = gcMs();
                com.dan.core.archiv.Archiv.messung();
                long nZu = System.nanoTime();
                bild.zu(ts, bk.ost, bk.nord);
                long nAuf = System.nanoTime();
                zuLesen = com.dan.core.archiv.Archiv.messung();
                bild.blick(bk, (double) breite() / Math.max(1, hoehe()));
                windAnBewuchs(ts);
                Instant jetzt = uhr.bei(ts);
                final double dtf = dt;
                final List<com.dan.core.gpu.Auflage> auf = auflagen(ts, true);
                // seit S3d-3: der gewollte Zeitraffer (rückwärts negativ, angehalten 0); wartet die Uhr auf Stände, bleibt er
                wart().zeitraffer(lauf != null ? Double.NaN : uhr.zeitraffer);
                if (brandung != null) brandung.kammgischt = wart().kammgischt();   // seit S5b-2: Gischt aus den Walzen
                if (brandung != null) brandung.fuesse = wart().fusswellen();       // seit S5b-4: Kämme am Fuß der Kanten
                long nWart = System.nanoTime();
                wellenruheVorBild(bk, n);                                       // seit Amrum L1: ist Wasser zu sehen?
                wart().vorBild(bk, ts, n);                                      // seit S3d: Bau, Anlass, Überblenden
                studioVorBild(bk, ts, dt);                                      // seit WH1: das Fenster des Wellenstudios
                uferTon(bk, ts, lauf != null ? gewollt : uhr.zeitraffer);        // seit S10d: der Ton am Ufer
                long nKarte = System.nanoTime();
                flaeche.bild(null, 0, (c, ziel) -> {
                    // Das Bildziel folgt der Swapchain, wie sie für dieses Bild gebaut ist (die Fläche baut beim Holen
                    // neu, wenn sich das Fenster geändert hat); vorher ruht die Karte, die alten Ziele sind frei
                    if (rahmen.ziel().breite != ziel.breite || rahmen.ziel().hoehe != ziel.hoehe) {
                        g.ruhe();
                        rahmen.groesse(ziel.breite, ziel.hoehe);
                    }
                    stoppuhr.runde(c);
                    Ablauf a = new Ablauf(g, g.grafik);
                    Studiofenster sfl = studiofenster;
                    if (sfl != null) sfl.laufe(a);                                // seit WH1: die Schritte des Lösers
                    rahmen.bild(a, bildteile(jetzt, bk), auf, bk, jetzt, ziel, dtf);
                    a.aufnehmen(c, stoppuhr);
                });
                stoppuhr.sammle(false);
                wart().nachBild();
                long nFertig = System.nanoTime();
                if (nFertig - n >= LANG * 1e9) gcBild = gcMs() - gc0;
                langesBild(n, nZu, nAuf, nKarte, nFertig, ts);
                if (BILDPROTOKOLL_MS > 0) bildProtokoll(n, nZu, nAuf, nWart, nKarte, nFertig, gc0);   // seit Sylt U5b-2
                if (Flaechenwart.PROTOKOLL) netzProtokoll(bk, nFertig);              // seit Sylt U5b-2
                bildzeitMerken(nFertig, (nFertig - n) / 1e6f);
                bilder++;
                fpsN++;
                if (n - fpsT > 500_000_000L) {
                    fps = fpsN / ((n - fpsT) / 1e9);
                    fpsN = 0;
                    fpsT = n;
                }
                Pegelreihe pr = reihe;
                if (pr != null && lauf != null) pr.ergaenze(lauf.bild);
                z.szenario = szenario;
                z.live = lauf != null;
                z.pause = pause;
                z.rueckwaerts = rueckwaerts && lauf == null;
                z.herkunft = bild.quelle.herkunft();
                z.t = ts;
                z.jetzt = jetzt;
                z.start = uhr.start;
                z.tAnfang = tAnfang;
                z.tEnde = tEnde;
                z.gewollt = gewollt;
                z.gehalten = uhr.zeitraffer;
                z.erreichbar = lauf != null ? lauf.takt.erreichbar() : Double.NaN;
                z.bilderJeS = fps;
                z.datenWarten = wartetSeitNs == 0 ? 0 : (n - wartetSeitNs) / 1e9;
                z.datenGewartet = datenGewartet;
                z.datenWarteZahl = datenWarteZahl;
                z.datenGewartetSumme = datenGewartetSumme;
                z.wind = Math.hypot(bild.windU, bild.windV);
                z.windU = bild.windU;
                z.windV = bild.windV;
                if (pr != null) {
                    float e = wasser.etaBild((float) (pr.gitter.x(pr.zelle % pr.gitter.nx) - bk.ost), (float) (bk.nord - pr.gitter.y(pr.zelle / pr.gitter.nx)), null);
                    z.pegel = e;
                }
                z.bilder = bilder;
                zustand = z;
                Fotowunsch fw = fotoWunsch;
                if (fw != null && pause) {
                    // die Zeit steht, das Bild zu dieser Zeit ist gezeichnet: die Referenz über denselben Ständen bauen
                    fotoWunsch = null;
                    try {
                        Foto f = baueFoto(bk, jetzt, fw.titel(), fw.breite(), fw.hoehe());
                        f.zeitgrenze = fw.zeitgrenze();
                        foto = f;
                        Thread t = new Thread(() -> {
                            f.rechne();
                            try {
                                if (f.ende() != Foto.Ende.ABGEBROCHEN && f.ende() != Foto.Ende.FEHLER) f.lege(fw.ablage());
                            } catch (Exception e) {
                                fehler = "Foto ablegen: " + e;
                            }
                        }, "Foto");
                        t.setDaemon(true);
                        t.start();
                    } catch (Throwable e) {
                        fehler = "Foto: " + e;
                    }
                }
                if (lauf != null && !lauf.takt.laeuft()) {
                    // ein Fehler in einem Modul hat den Takt angehalten: die Quelle geht weg, die Bühne läuft weiter
                    quelleWeg();
                    if (fehler == null) fehler = "Der Lauf hat angehalten.";
                }
            }
        } finally {
            gelaendebild.stop();
        }
    }

    // ------------------------------------------------------------------ Foto (P11b)

    /**
     * Wünscht ein Foto der Ansicht, wie sie gerade steht (F109 A): Die Zeit hält an; mit dem nächsten Bild baut die Bühne
     * die Referenz über denselben Ständen und rechnet das Foto in einem eigenen Faden; am Ende legt sie es in
     * {@code ablage} ab. Ein laufendes Foto bricht dabei ab. Den Stand gibt {@link #foto()}.
     */
    public void foto(String titel, int breite, int hoehe, File ablage) { foto(titel, breite, hoehe, ablage, Foto.ZEITGRENZE); }

    /** Wie {@link #foto(String, int, int, File)} mit eigener Zeitgrenze (s; seit F114 B in der Anwendung wählbar). */
    public void foto(String titel, int breite, int hoehe, File ablage, double zeitgrenze) {
        Foto f = foto;
        if (f != null && !f.fertig()) f.abbrechen();
        pause = true;
        fotoWunsch = new Fotowunsch(titel, Math.max(16, breite), Math.max(16, hoehe), ablage, zeitgrenze > 0 ? zeitgrenze : Foto.ZEITGRENZE);
    }

    /** Das laufende oder letzte Foto (null: keins). */
    public Foto foto() { return foto; }

    /** Bricht ein laufendes Foto ab (es wird nicht abgelegt). */
    public void fotoAbbrechen() {
        fotoWunsch = null;
        Foto f = foto;
        if (f != null) f.abbrechen();
    }

    /** Ohne Fenster: ein Foto zur Szenenzeit t – erst das Standbild (Belichtung, Kimmung), dann die Referenz. Rechnen: {@link Foto#rechne}. */
    public Foto foto(Blick blick, double t, String titel, int breite, int hoehe) {
        standbild(blick, t);
        return baueFoto(blick.kopie().groesse(this.breite, this.hoehe), uhr.start.plusMillis(Math.round(t * 1000)), titel, breite, hoehe);
    }

    private Foto baueFoto(Blick b, Instant jetzt, String titel, int fb, int fh) {
        // die Schranke deckt rund 262 km um ihre Mitte; neu erst, wenn das Auge mehr als 50 km [G] davon weg ist
        if (schranke == null || Math.hypot(b.ost - schranke.ost0 - Schranke.N * Schranke.BASIS / 2, b.nord - schranke.nord0 - Schranke.N * Schranke.BASIS / 2) > 50_000)
            schranke = new Schranke(gelaende, b.ost, b.nord);
        // seit P12c3: mit Gestalt, Häusern, Körpern und Gehölzen, wie sie im Bild an sind
        com.dan.render.reference.Referenz r = Foto.referenz(gelaendebild, wasser, himmel, kimmung, bild, b, jetzt, schranke, haeuser,
                bewuchs != null && bewuchs.an ? bewuchs : null);
        return new Foto(r, b, fb, fh, jetzt, titel, rahmen);
    }

    // ------------------------------------------------------------------ ohne Fenster

    /**
     * Ein Standbild zur Szenenzeit t (s seit dem Start der Quelle) auf dem Weg von {@code BildCheck}: zwölfmal
     * gezeichnet, jede Messung der Belichtung gilt sofort. Gibt RGBA je Bildpunkt (0 … 1), zeilenweise von oben.
     */
    public float[] standbild(Blick blick, double t) {
        if (ausgabe == null) throw new IllegalStateException("Buehne mit Fenster: laufen() benutzen");
        if (bild == null) throw new IllegalStateException("Buehne: erst oeffne(Szenario)");
        Blick b = blick.kopie().groesse(breite, hoehe);
        Instant zeit = uhr.start.plusMillis(Math.round(t * 1000));
        // ein Standbild hat keine laufende Zeit: Die Streifen des Sandfegens (P10c) stehen bei 0, sonst wäre es nicht wiederholbar
        double flugZeit = gelaendebild.flugZeit;
        gelaendebild.flugZeit = 0;
        double windZeit = bewuchs != null ? bewuchs.windZeit : Double.NaN;
        if (bewuchs != null) { bewuchs.windZeit = 0; bewuchs.laubSofort = true; }
        boolean wellenSofort = bild.wellenSofort;
        bild.wellenSofort = true;                                                // seit S6d-1: die Wellenrippel gleich, nicht nebenher
        boolean himmelWeich = himmel.weich;
        himmel.weich = false;                                                   // seit Amrum I1: ein Standbild rechnet den Himmel des Augenblicks
        wellenWach();                                                           // seit Amrum L1: und die Wellen, ob zu sehen oder nicht
        wetterImStandbild = true;                                               // seit Wetter W4: Tropfen und Blitze auf der Szenenzeit
        try {
            if (messblickAn && messblick != null) {
                // ein Standbild hat keine laufende Zeit: die Partikel neu und über eine Spur vorlaufen lassen (im Feld zur Zeit t)
                messblick.zuruecksetzen();
                messblick.vorlauf(messblick.spurDauer, 4 * (com.dan.render.analysis.Messblick.K - 1));
            }
            Flotte fl = flotte;                                                   // seit S7b-3: die Schwimmer, wie sie stehen
            com.dan.render.schwimmer.Schwimmerbild sbi = schwimmerbild;
            if (fl != null && sbi != null) { sbi.teile(fl.teile()); sbi.lagen(fl.lagen()); }   // seit T1 die Teile
            com.dan.render.schwimmer.Lichterbild lbi = lichterbild;            // seit S7e1
            if (fl != null && lbi != null) lbi.lichter(fl.lichter(t, fl.lagen()));
            com.dan.render.schwimmer.Gischtbild gbi = gischtbild;              // seit S8a
            if (fl != null && gbi != null) gbi.buendel(fl.gischt.buendel(t));
            kutschenStand(t);                                                   // seit K3: die Pferdebusse nach dem Plan
            for (int i = 0; i < 12; i++) {
                rahmen.belichtung.sofort();
                bild.zu(t, b.ost, b.nord);
                bild.blick(b, (double) breite / Math.max(1, hoehe));
                windAnBewuchs(t);
                List<com.dan.core.gpu.Auflage> auf = auflagen(t, mitEinblendung);
                Ablauf a = new Ablauf(g, g.grafik);
                rahmen.bild(a, bildteile(zeit, b), auf, b, zeit, ausgabe, 0.5);
                g.grafik.einmal(c -> a.aufnehmen(c, null));
                if (i == 0 && messblickAn && auf.contains(messblick)) messblick.linienAbwarten();       // die Isolinien rechnen in einem eigenen Faden
            }
        } finally {
            gelaendebild.flugZeit = flugZeit;
            if (bewuchs != null) { bewuchs.windZeit = windZeit; bewuchs.laubSofort = false; }
            himmel.weich = himmelWeich;
            bild.wellenSofort = wellenSofort;
            wetterImStandbild = false;
        }
        return ausgabe.lies();
    }

    // ------------------------------------------------------------------ Messblick (P11c2)

    /** Der Messblick (beim ersten Aufruf angelegt); seine Ebenen stellt der Aufrufer, an und aus {@link #messblick(boolean)}. */
    public synchronized com.dan.render.analysis.Messblick messblick() {
        if (messblick == null) messblick = halte(new com.dan.render.analysis.Messblick(g));
        return messblick;
    }

    /**
     * Seit P11c3: der Ort im Bild (fx, fy in 0 … 1 von links oben) auf der ersten Fläche längs des Sehstrahls – Gelände
     * oder, im Gitter des Messblicks, Wasser: {Ost, Nord, Höhe}; null, wenn der Strahl in 50 km [G] nichts trifft.
     */
    public double[] ort(double fx, double fy) {
        Buehne.Zustand z = zustand;
        if (z.blick == null) return null;
        return ort(z.blick, fx, fy);
    }

    /** Seit W2: wie {@link #ort(double, double)} mit einem gegebenen Blick (ohne Fenster, für den Maßstab und Prüfungen). */
    public double[] ort(Blick blick, double fx, double fy) {
        Blick b = blick.kopie().groesse(breite(), hoehe());
        double[] d = b.strahl(fx * b.breite, fy * b.hoehe_px);
        double ost = b.ost, nord = b.nord, h = b.hoehe;
        // d relativ zum Auge: x nach Ost, y nach oben, z nach Süd
        double sAlt = 0;
        for (double sd = 0.5; sd < 50_000; sd += Math.max(0.5, 0.004 * sd)) {
            if (flaeche(ost + d[0] * sd, nord - d[2] * sd, sd) >= h + d[1] * sd) {
                double lo = sAlt, hi = sd;
                for (int i = 0; i < 40; i++) {
                    double m = 0.5 * (lo + hi);
                    if (flaeche(ost + d[0] * m, nord - d[2] * m, m) >= h + d[1] * m) hi = m;
                    else lo = m;
                }
                return new double[] {ost + d[0] * hi, nord - d[2] * hi, h + d[1] * hi};
            }
            sAlt = sd;
        }
        return null;
    }

    /** Höhe der ersten Fläche am Ort: Gelände oder Wasser (aus dem Messblick), was höher ist. */
    private double flaeche(double ost, double nord, double abstand) {
        double g = gelaende.hoehe(ost, nord, Math.max(1, 0.002 * abstand));
        Messquelle mq = messquelle;
        double w = mq == null ? Double.NaN : mq.wasser(ost, nord);
        if (Double.isNaN(g)) g = Double.NEGATIVE_INFINITY;
        return Double.isNaN(w) ? g : Math.max(g, w);
    }

    /** Seit P11c3: Höhe des Geländes am Ort (m NHN; Schritt 1 m), für das Profil eines Schnitts. */
    public double gelaendeHoehe(double ost, double nord) { return gelaende.hoehe(ost, nord, 1); }

    /** Seit X5: Abstände (m) und Richtungen, in denen {@link #tonWerte} nach Wasser sucht [G]. */
    private static final double[] TON_RINGE = {0, 12, 25, 50, 100, 200, 400};
    private static final int TON_RICHTUNGEN = 12;

    /**
     * Seit X5 (Werkbuch HalligHooge 151): Werte für den Ton am Ort des Auges, schnell genug für jeden Takt der Oberfläche
     * und jedes Bild eines Films: {Wasserstand am Ort (m NHN; NaN: trocken), Boden (m NHN), Abstand zum nächsten
     * Wasser (m; bis 400, sonst +∞), Hs dort (m; NaN ohne Seegang), Höhe der Sonne (Grad), Richtung zum Wasser (Grad,
     * von Nord; NaN: keins)}. Wasser heißt: mehr als 5 cm über dem Boden. Aus jedem Faden; Fehler geben NaN.
     */
    public double[] tonWerte(double ost, double nord, Instant zeit) {
        double[] r = {Double.NaN, Double.NaN, Double.POSITIVE_INFINITY, Double.NaN, Double.NaN, Double.NaN};
        try {
            r[1] = gelaende.hoehe(ost, nord, 1);
            r[0] = wasserAm(ost, nord);
            if (!Double.isNaN(r[0])) {
                r[2] = 0;
                r[5] = Double.NaN;
            } else {
                suche:
                for (int k = 1; k < TON_RINGE.length; k++)
                    for (int j = 0; j < TON_RICHTUNGEN; j++) {
                        double a = 2 * Math.PI * j / TON_RICHTUNGEN, o = ost + TON_RINGE[k] * Math.sin(a), n = nord + TON_RINGE[k] * Math.cos(a);
                        if (!Double.isNaN(wasserAm(o, n))) {
                            r[2] = TON_RINGE[k];
                            r[5] = Math.toDegrees(a);
                            break suche;
                        }
                    }
            }
            if (wasser != null && wasser.seegang && wasser.brandung && !Double.isInfinite(r[2])) {
                double a = Double.isNaN(r[5]) ? 0 : Math.toRadians(r[5]);
                double[] w = com.dan.core.szene.Seegangsoptik.werte(wasser.seeNetze(), wasser.zeit, ost + r[2] * Math.sin(a), nord + r[2] * Math.cos(a));
                if (w != null) r[3] = w[0];
            }
            if (zeit != null && utm != null) {
                double[] ll = utm.grad(ost, nord);
                r[4] = com.dan.core.astro.Gestirne.bei(zeit).sonne(ll[0], ll[1]).hoeheGrad();
            }
        } catch (RuntimeException x) {
            // ohne Werte: der Ton bleibt, wie er war
        }
        return r;
    }

    /** Wasserstand am Ort (m NHN), wenn dort mehr als 5 cm Wasser über dem Boden stehen; sonst NaN. */
    private double wasserAm(double ost, double nord) {
        Messquelle mq = messquelle;
        double w = Double.NaN;
        if (mq != null) w = mq.wasser(ost, nord);
        else if (wasser != null && wasser.spiegelbild() != null) {
            float e = wasser.spiegelbild().etaBildUtm(ost, nord, null);
            w = Float.isNaN(e) || e < -1e29f ? Double.NaN : e;
        }
        if (Double.isNaN(w)) return Double.NaN;
        double g = gelaende.hoehe(ost, nord, 1);
        return Double.isNaN(g) || w - g > 0.05 ? w : Double.NaN;
    }

    /**
     * Seit P11c3: ein Schnitt von a nach b (UTM) auf dem Gitter des Messblicks; er wird im Bild weiß gezeichnet (auch bei
     * ausgeschaltetem Messblick). Null, wenn das Szenario kein Gitter für den Messblick hat.
     */
    public Schnitt schnitt(double[] a, double[] b) {
        Messquelle mq = messquelle;
        if (mq == null || mq.gitter == null) return null;
        com.dan.render.analysis.Querschnitt s = com.dan.render.analysis.Querschnitt.von(mq.gitter, a[0], a[1], b[0], b[1]);
        int n = (int) Math.max(2, Math.ceil(s.laenge / 5)) + 1;              // je 5 m ein Punkt [G]
        float[] v = new float[8 * (n - 1)];
        double[] alt = null;
        for (int k = 0; k < n; k++) {
            double f = (double) k / (n - 1), o = s.ostA + f * (s.ostB - s.ostA), no = s.nordA + f * (s.nordB - s.nordA);
            double hh = flaeche(o, no, 1) + 0.5;
            double[] p = {o - mq.gitter.x0, no - mq.gitter.y0, Double.isInfinite(hh) ? 0 : hh};
            if (alt != null) {
                int q = 8 * (k - 1);
                v[q] = (float) alt[0];
                v[q + 1] = (float) alt[1];
                v[q + 2] = (float) alt[2];
                v[q + 4] = (float) p[0];
                v[q + 5] = (float) p[1];
                v[q + 6] = (float) p[2];
            }
            alt = p;
        }
        messblick().schnitt(v);
        schnittAn = true;
        return new Schnitt(s);
    }

    /** Seit P11c3: das Profil des Schnitts zur Zeit des letzten Bilds (null ohne Stand). */
    public Schnitt.Profil schnittProfil(Schnitt s) {
        Messquelle mq = messquelle;
        return mq == null ? null : Schnitt.Profil.aus(mq.profil(s.q, this::gelaendeHoehe));
    }

    /** Seit P11c3: die Reihe Q(t) durch den Schnitt über alle Stände ({Zeiten, Q in m³/s}); liest das Archiv, kann Sekunden dauern. */
    public double[][] schnittReihe(Schnitt s) {
        Messquelle mq = messquelle;
        return mq == null ? null : mq.durchfluss(s.q);
    }

    /** Seit P11c3: die Ebenen des Messblicks (Art der Linien: 0 Wasserstand, 1 Tiefe, 2 Trübung); an oder aus nach der Wahl. */
    public void messblickEbenen(boolean partikel, boolean lic, boolean linien, int art) {
        boolean an = partikel || lic || linien;
        if (an) {
            com.dan.render.analysis.Messblick m = messblick();
            m.partikel = partikel;
            m.lic = lic;
            m.linien = linien;
            m.art = com.dan.render.analysis.Messblick.Linienart.values()[Math.max(0, Math.min(2, art))];
        }
        messblick(an);
    }

    /** Seit P11c3: Stand der Validierungsschicht – null ohne sie, sonst „n Fehler“ und die erste Meldung (für Prüfungen). */
    public String validierung() {
        if (!g.validierung) return null;
        return g.validierungsFehler + " Fehler (" + g.schicht + ")" + (g.validierungsFehler > 0 && !g.meldungen.isEmpty() ? ": " + g.meldungen.get(0) : "");
    }

    /** Seit P11c3: Zahl der Fehler der Validierungsschicht (−1 ohne sie). */
    public int validierungsFehler() { return g.validierung ? g.validierungsFehler : -1; }

    /** Seit P11c3: ein Hinweis des Messblicks zur Zeit t (null: keiner), etwa „schwingt ein“ (F118 A). */
    public String messHinweis(double t) {
        Messquelle mq = messquelle;
        return mq == null ? null : mq.hinweis(t);
    }

    /** Seit P11c3: hat der Messblick im laufenden Szenario ein Gitter und Strömung? */
    public String messGitter() {
        Messquelle mq = messquelle;
        return mq == null || mq.gitter == null ? null : mq.gitter + (mq.stroemung ? ", Strömung aus dem Nachlauf" : ", ohne Strömung");
    }

    /** Seit P11c3: nimmt den Schnitt aus dem Bild. */
    public void schnittWeg() {
        schnittAn = false;
        if (messblick != null) messblick.schnitt(null);
    }

    /**
     * Seit P12a: die Teile des Bilds in ihrer Folge. Die Häuser stehen vor dem Gelände: Sie legen beim Zeichnen ihren
     * Schatten ab, den Gelände und Wasser lesen (render.bau).
     */
    /**
     * Seit Amrum E1: wie viel Sonne im Mittel vor dem Auge ankommt, gegen das Mittel unter den Wolken: 15 Stellen im Bild von 10
     * bis 700 m, die nahen schwerer (sie füllen das Bild), aus der Höhe weiter weg [G]. So belichtet die Kamera im Schatten einer Wolke länger, wie das Auge.
     */
    private double sonneVorn(Blick b) {
        com.dan.render.wetter.Wetterbild wb = wetterbild;
        double[] l = himmel.richtungSonne();
        if (wb == null || l == null || b == null) return 1;
        double summe = 0, gewicht = 0, weit = 1 + Math.max(0, b.hoehe) / 50, halb = Math.toRadians(b.bildwinkel) * 0.6;
        double[] ab = {10, 40, 120, 300, 700}, g = {3, 3, 2, 1, 1};
        for (int i = 0; i < ab.length; i++)
            for (int k = -1; k <= 1; k++) {
                double a = Math.toRadians(b.richtung) + k * halb, d = ab[i] * weit;
                summe += g[i] * wb.sonneAn(b.ost + d * Math.sin(a), b.nord + d * Math.cos(a), 5, l);
                gewicht += g[i];
            }
        return summe / gewicht;
    }

    private List<com.dan.core.gpu.Bildteil> bildteile(Instant zeit, Blick blick) {
        wetterStand(zeit, blick);                                           // seit Wetter W2: das Wetter zur Zeit des Bilds
        if (rahmen.belichtung.nachLicht) rahmen.belichtung.lichtLux = himmel.beleuchtung(sonneVorn(blick));   // seit Amrum E1: das Licht des vorigen Bilds
        // seit P12c: der Bewuchs nach den Häusern (zeichnet sich in ihre Karte des Schattens) und vor dem Gelände
        List<com.dan.core.gpu.Bildteil> l = new ArrayList<>();
        if (haeuser != null) haeuser.koerbeAn = koerbeStehen(zeit);         // seit Sylt 2 U9c: Saison und Sturmwarnung
        if (haeuser != null) l.add(haeuser);
        if (bewuchs != null) l.add(bewuchs);
        // seit Sylt 2 U9d: die Möwen wie die Schwimmer; ihre Bahn läuft in Echtzeit (nicht im Zeitraffer)
        com.dan.render.schwimmer.Schwimmerbild mb = moewenbild;
        com.dan.core.szene.Moewen mw = moewen;
        if (mb != null && mw != null) {
            double sonne = 30;
            try {
                if (zeit != null && utm != null) {
                    double[] ll = utm.grad(blick.ost, blick.nord);
                    sonne = com.dan.core.astro.Gestirne.bei(zeit).sonne(ll[0], ll[1]).hoeheGrad();
                }
            } catch (RuntimeException e) { /* ohne Sonne: Tag */ }
            Bild bi = bild;
            mb.lagen(mw.lagen(feuerZeit(), sonne, bi != null ? Math.hypot(bi.windU, bi.windV) : 0));
            l.add(mb);
        }
        // seit S7b-3: die Schwimmer nach Häusern und Bewuchs (zeichnen sich in die Karte des Schattens), vor dem Wasser
        com.dan.render.schwimmer.Schwimmerbild sb = schwimmerbild;
        if (sb != null) l.add(sb);
        // seit Sylt 2 U8c: die fallenden Stücke des Kliffs wie die Schwimmer (nur, solange ein Abbruch spielt)
        com.dan.render.schwimmer.Schwimmerbild kb = kliffbild;
        Kliffspiel ks = kliffspiel;
        if (kb != null && ks != null && ks.spielt()) {
            kb.lagen(ks.lagen(kliffJetzt));
            l.add(kb);
        }
        // seit K3 (Werkbuch HalligHooge 181): die Pferdebusse wie die Schwimmer (zeichnen sich in die Karte des Schattens)
        com.dan.render.gespann.Gespannbild gsb = gespannbild;
        if (gsb != null && gespannAn) l.add(gsb);                            // seit L8m: abschaltbar zum Messen
        // seit P13c: die Brandung nach dem Wasser (dessen Tiefe verdeckt die Brecher unter der Fläche), vor dem Himmel
        if (uferbild != null && UFER) l.add(uferbild);                              // seit S10b: legt das Uferband für Gelände und Wasser ab
        if (naessebild != null && NAESSE) l.add(naessebild);                          // seit S10c: legt die Nässe für das Gelände ab
        // seit WH1: das Fenster des Wellenstudios legt sein Bild für Gelände, Wasser und Brandung ab (nimmt es auch wieder weg)
        Studiofenster sf = studiofenster;
        if (sf != null) l.add(sf.ablage);
        l.add(gelaendebild);
        if (seegangTeil != null) l.add(seegangTeil);                        // seit S3c: die Clipmap des Seegangs vor dem Wasser
        l.add(wasser);
        if (brandung != null) l.add(brandung);
        // seit WH4 (WSF34 A): das Wasser im Fenster zeichnet das Wasser der Bühne aus dem Bild des Studios; das Studio legt
        // danach Lippe, Durchscheinen, Schaum und Walze darüber (WH1–WH1g: sein eigenes Wasser nach dem Gelände), dann die Gischt
        if (sf != null && sf.aktiv()) l.add(sf.wasser);
        if (sf != null && sf.aktiv()) l.add(sf.gischt);                     // seit WH1: die Gischt des Studios nach dem Wasser
        l.addAll(List.of(himmel, kimmung));
        // seit Wetter W2: Wolken, Nebel und ferne Vorhänge über das fertige Bild (vor den Lichtern), dann die Bahn des Blitzes
        if (wetterbild != null) l.add(wetterbild);
        if (blitzbild != null) l.add(blitzbild);
        // seit S7e1: die Lichter der Schwimmer nach dem Himmel (er schreibt jeden Bildpunkt ohne Tiefe neu)
        com.dan.render.schwimmer.Lichterbild lb = lichterbild;
        if (lb != null) {
            lb.sicht = 1000 * sichtMitWetter();
            l.add(lb);
        }
        // seit Sylt 2 U9b: die Leuchtfeuer wie die Lichter der Schwimmer; die Kennung läuft in Echtzeit (nicht im Zeitraffer)
        com.dan.render.schwimmer.Lichterbild fb = feuerbild;
        com.dan.core.szene.Leuchtfeuer lf = leuchtfeuer;
        if (fb != null && lf != null) {
            fb.sicht = 1000 * sichtMitWetter();
            fb.lichter(lf.lichter(feuerZeit(), blick.ost, blick.nord, blick.hoehe));
            l.add(fb);
        }
        // seit S8a (Seegang Werkbuch 104): die Gischt am Bug nach den Lichtern (testet die Tiefe, schreibt keine)
        com.dan.render.schwimmer.Gischtbild gb = gischtbild;
        if (gb != null) {
            gb.sicht = 1000 * sichtMitWetter();
            l.add(gb);
        }
        // seit Wetter W2: Tropfen, Flocken, Hagel und Spritzer nah am Auge, nach der Gischt
        if (niederschlagbild != null) l.add(niederschlagbild);
        // seit S8d (Seegang Werkbuch 104, SF160 A): im Schwimmerblick das Wasser von unten unter der Linie auf der Linse
        Kamera ka = bordKam;
        if (ka instanceof Schwimmerblick sbl && unterwasserAn) {
            if (unterwasser == null) unterwasser = halte(new com.dan.render.water.Unterwasser(g, konto, wasser.optik, wasser.lichtPuffer()));
            unterwasser.setze(sbl.tiefe, sbl.jeRechts, sbl.jeOben, sbl.normale(), sbl.grundTiefe(), sbl.zeit, Linsenglas.BREITE, Linsenglas.HOEHE);
            l.add(unterwasser);
        }
        // seit S8a: die Tropfen auf der Linse einer Bordkamera, als letzter Teil (bricht das fertige Bild); seit S8d auch im
        // Schwimmerblick, solange die Scheibe nicht ganz unter Wasser liegt
        Linsenglas lg = ka instanceof Bordkamera bk ? bk.linse : ka instanceof Schwimmerblick sbl && !sbl.ganzUnter() ? sbl.linse : null;
        if (lg != null && linseAn) {
            if (linsenbild == null) linsenbild = halte(new com.dan.render.frame.Linse(g, konto));
            Object[] lt = lg.fuerBild();
            linsenbild.breite = Linsenglas.BREITE;
            linsenbild.hoehe = Linsenglas.HOEHE;
            linsenbild.tropfen((float[]) lt[0], (Integer) lt[1], (Double) lt[2]);
            if (ka instanceof Schwimmerblick sw) linsenbild.wasser(sw.tiefe, sw.jeRechts, sw.jeOben);   // seit L6b2
            else linsenbild.wasser(Double.NaN, 0, 0);
            l.add(linsenbild);
        }
        return l;
    }

    /** Seit P12c3: die Tiefe des letzten Standbilds (umgekehrtes Z: nah / Abstand längs der Blickachse; 0 Himmel). */
    public float[] tiefe() { return rahmen.ziel().tiefe.lies(); }

    /** Seit P12a: die Belichtung des Rahmens (für Prüfungen mit fester Belichtung). */
    public com.dan.render.frame.Belichtung belichtung() { return rahmen.belichtung; }

    /** Seit P12a: Hat das Gebiet Häuser? */
    public boolean hatHaeuser() { return haeuser != null; }

    /** Seit P12a: Häuser an oder aus; aus ist das Bild wie ohne Häuser (Gelände und Wasser ohne ihren Schatten). */
    public void haeuser(boolean an) { if (haeuser != null) haeuser.an = an; }

    public boolean haeuserAn() { return haeuser != null && haeuser.an; }

    /** Seit P12c: der Wind aus dem Bild an den Bewuchs (Gehölze und Halme biegen sich); seit W6d auch an die Windrippel im Sand (t: Szenenzeit, s). */
    private void windAnBewuchs(double t) {
        if (bewuchs != null && bild != null) {
            bewuchs.windU = bild.windU;
            bewuchs.windV = bild.windV;
        }
        Gelaendebild gb = gelaendebild;
        if (gb != null && bild != null) gb.wind(bild.windU, bild.windV, t);
    }

    /** Seit P12c: Hat das Gebiet Bewuchs ({@code bau/gehoelz.bin})? */
    public boolean hatBewuchs() { return bewuchs != null; }

    /** Seit P12c: Bewuchs an oder aus (Gehölze und Halme); aus ist das Bild wie in P12b. */
    public void bewuchs(boolean an) { if (bewuchs != null) bewuchs.an = an; }

    public boolean bewuchsAn() { return bewuchs != null && bewuchs.an; }

    /** Seit P13b: das Bildmodul des Geländes (für Prüfungen). */
    public Gelaendebild gelaendebild() { return gelaendebild; }

    /** Seit P13b: Hat das Gebiet Zonen der Salzwiese ({@code vegetation/zonen})? */
    /** Seit P13c: Hat das Gebiet Kanten der Brandung? */
    public boolean hatBrandung() { return brandung != null; }

    /**
     * Seit P13c: Brandung an oder aus – im Wasser die langen Wellen mit Höhe, Weißwasser und Schaumköpfe, an den Kanten
     * Brecher, Auflauf und Gischt. Aus: das Bild wie bis P13b.
     */
    public void brandung(boolean an) {
        wasser.brandung = an;
        if (brandung != null) brandung.an = an;
    }

    public boolean brandungAn() { return wasser.brandung; }

    /**
     * Seit P13d (A36): Streulicht des Nachthimmels an oder aus – das Licht des Nachthimmels, das die Luft auf dem Weg
     * zur Kimm schluckt, kommt als gleichmäßige Himmelshelligkeit zurück. Aus: das Bild wie bis P13c (bitgleich); bei Tag
     * (Sonne über −3°) ohne Wirkung.
     */
    public void nachtStreu(boolean an) { himmel.nachtStreu = an ? com.dan.render.air.Himmel.NACHT_STREU : 0; }

    public boolean nachtStreuAn() { return himmel.nachtStreu > 0; }

    /** Seit S6b-2: der Spiegel des Wassers am Ort (UTM, m NHN) im zuletzt gezeigten Stand, ohne Schwelle über dem Boden; NaN ohne Wert. */
    public double spiegel(double ost, double nord) {
        try {
            Wasserbild w = wasser;
            com.dan.core.szene.Spiegelbild sb = w != null ? w.spiegelbild() : null;
            if (sb == null) return Double.NaN;
            float f = sb.etaBildUtm(ost, nord, null);
            return Float.isNaN(f) || f <= -1e29f ? Double.NaN : f;
        } catch (RuntimeException x) {
            return Double.NaN;
        }
    }

    /** Seit S10b: das Feld des Uferbands (null: keins). */
    public Uferfeld uferfeld() { return uferfeld; }

    /** Seit L8i (Befund B33): das Bildteil des Uferbands (sein Puffer auf der Karte); null ohne. */
    public com.dan.render.water.Uferbild uferbild() { return uferbild; }

    /** Seit S10c: das Feld der Nässe (null: keins). */
    public Naessefeld naessefeld() { return naessefeld; }

    /** Seit S10c: die Trocknungszeiten aus dem Wetter (null ohne Wetter: die Bezugswerte in core.szene.Naesse). */
    private com.dan.core.szene.Naesse.Wetter naesseWetter() {
        Wetterlage wl = wetterlage;
        if (wl == null || !wl.werte.an) return null;
        com.dan.render.wetter.Wetterwerte w = wl.werte;
        return com.dan.core.szene.Naesse.wetter(w.temperatur, w.taupunkt, Math.hypot(w.windOst, w.windNord), w.sinSonne, w.bedeckung);
    }

    /** Seit S6b-2: der Auflauf am Blick (null: keiner). */
    public Auflauf auflauf() { return wart().auflauf; }

    /**
     * Seit S3c-5 (SF29 A): Wasser am Ort (UTM) im zuletzt gezeigten Stand: {η_Bild des Wassers (m NHN; NaN, wo nicht mehr
     * als 5 cm Wasser über dem Boden stehen), Hs (m; 0 ohne Seegang)}. Für die Mindesthöhe des Auges über dem Wasser
     * ({@link Ansicht#hebe}) und die Prüfung der Nähte. Seit S3c-6 (B51, Seegang Werkbuch 21/22) aus dem Spiegelbild des
     * Wassers selbst: Die Messquelle ({@code wasserAm}) hat ihre Stände nur bei eingeschaltetem Messblick.
     */
    public double[] wasserUndSeegang(double ost, double nord) {
        double e = Double.NaN, hs = 0;
        try {
            Wasserbild w = wasser;
            com.dan.core.szene.Spiegelbild sb = w != null ? w.spiegelbild() : null;
            if (sb != null) {
                float f = sb.etaBildUtm(ost, nord, null);
                if (!Float.isNaN(f) && f > -1e29f) {
                    double g = gelaende != null ? gelaende.hoehe(ost, nord, 1) : Double.NaN;
                    if (Double.isNaN(g) || f - g > 0.05) e = f;
                }
            }
            if (!Double.isNaN(e) && w.seegang) {
                double[] sw = com.dan.core.szene.Seegangsoptik.werte(w.seeNetze(), w.zeit, ost, nord);
                if (sw != null && sw[0] > 0) hs = sw[0];
            }
        } catch (RuntimeException x) {
            // ohne Werte: das Auge bleibt, wo es ist
        }
        return new double[] {e, hs};
    }

    /** Seit P13c: der Bildteil der Brandung (null ohne Kanten), für Prüfungen. */
    public com.dan.render.brandung.Brandungsbild brandungsbild() { return brandung; }

    /**
     * Seit S9f (Seegang Werkbuch 115, SF197 A): halbe Weite (m) des Bereichs um das Auge, in dem das Netz zeichnen wird, wie
     * {@code Seegangbild.netzWerte}: (n/2 − 2) Stellen der äußersten Stufe (1984 m).
     */
    public static final double NETZ_ERWARTET_M = (Seegangsflaeche.N / 2 - 2) * Seegangsflaeche.D0 * Math.pow(2, Seegangsflaeche.STUFEN - 1);

    /** Seit S9f: {@link #NETZ_ERWARTET_M}, solange die erste Fläche des Seegangs im Bau ist (Seegang an), sonst NaN. */
    private double brandungNetzErwartet() {
        Bild bi = bild;
        if (bi != null && bi.windsee() != null) return BRANDUNG_OHNE_BRECHER_M;
        Flaechenwart fw = flaechenwart;
        return fw != null && wasser.seegang && (fw.ersteFlaecheKommt() || fw.ruht()) ? NETZ_ERWARTET_M : Double.NaN;   // seit Amrum L1: auch, solange sie ruht
    }

    /**
     * Seit S10a (Seegang Werkbuch 118, Befund L8a): Szenen mit Windsee haben kein Netz des Seegangs. Die Brecher aus P13c
     * (Blöcke von 25 m längs der Kanten) zeigten sich dort als Platten auf dem Wasser; bis zum Uferband (S10b) bleiben sie
     * weg, als läge überall das Netz (m, halbe Weite um das Auge). Die Gischt bleibt.
     */
    public static final double BRANDUNG_OHNE_BRECHER_M = 1e6;

    /** Seit P13c: Gerät und Konto der Bühne (für Proben auf der Karte). */
    public Geraet geraet() { return g; }

    public Konto konto() { return konto; }

    /** Seit P13c: das Wasser (für Prüfungen der Brandung im Wasser). */
    public Wasserbild wasserbild() { return wasser; }

    /**
     * Seit A32 (Werkbuch HalligHooge 186): spiegelt das Wasser die Szene (an) oder nur den Himmel (aus)? So setzt die
     * Anwendung die Stufe der Qualität, ohne {@code render.water} zu kennen (Importregel des Steuerhauses).
     */
    public void spiegeln(boolean an) {
        Wasserbild w = wasser;
        if (w != null) w.spiegeln = an;
    }
    /** Seit S9d-1 (Seegang Werkbuch 109): der Himmel, für Prüfungen (wie oft die Ansicht neu war). */
    public Himmel himmel() { return himmel; }

    private volatile com.dan.core.gpu.Bildteil seegangTeil;
    /** Seit S7b-2 (Seegang Werkbuch 88): die Schwimmer des Szenarios und ihr Bild (null: keine). */
    private volatile Flotte flotte;
    private volatile com.dan.render.schwimmer.Schwimmerbild schwimmerbild;
    /** Seit S7e1: die Lichter der Schwimmer (null ohne Flotte). */
    private volatile com.dan.render.schwimmer.Lichterbild lichterbild;
    /** Seit S8a: das Bild durch die Tropfen auf der Linse (beim ersten Gebrauch angelegt); aus mit {@code -Dlauf.linse=aus}. */
    private com.dan.render.frame.Linse linsenbild;
    public volatile boolean linseAn = !"aus".equalsIgnoreCase(System.getProperty("lauf.linse"));

    /** Seit S8d: das Wasser von unten im Schwimmerblick (beim ersten Gebrauch angelegt); aus mit {@code -Dlauf.unterwasser=aus}. */
    private com.dan.render.water.Unterwasser unterwasser;
    public volatile boolean unterwasserAn = !"aus".equalsIgnoreCase(System.getProperty("lauf.unterwasser"));

    /** Seit S8d: das Wasser von unten (null, solange kein Schwimmerblick war), für Prüfungen. */
    public com.dan.render.water.Unterwasser unterwasser() { return unterwasser; }

    /** Seit S8a: das Bild der Linse (null, solange keine Bordkamera Tropfen hatte), für Prüfungen. */
    public com.dan.render.frame.Linse linsenbild() { return linsenbild; }

    /**
     * Seit S8c (Seegang Werkbuch 104, SF159 A): was in der Szene einmal klingt – Brecher und Überlauf (aus der Brandung),
     * Bugschlag und Typhon (aus der Flotte). Das Steuerhaus holt sie ({@code Tonereignisse.seit}).
     */
    public final com.dan.core.szene.Tonereignisse tonEreignisse = new com.dan.core.szene.Tonereignisse();

    /** Seit S8c: ein Ereignis für den Ton (wie {@code core.szene.Tonereignisse.Ereignis}, für das Steuerhaus ohne den Kern). */
    public record Ton(long nr, String art, double ost, double nord, double hoehe, double staerke, double t) { }

    /** Seit S8c: die Ereignisse für den Ton mit Nummer über seit. */
    public List<Ton> toene(long seit) {
        List<Ton> l = new ArrayList<>();
        for (com.dan.core.szene.Tonereignisse.Ereignis e : tonEreignisse.seit(seit)) l.add(new Ton(e.nr(), e.art(), e.ost(), e.nord(), e.hoehe(), e.staerke(), e.t()));
        return l;
    }

    /** Seit S8c: die Maschinen der Schiffe in Fahrt (wie {@link Flotte#maschinen}); leer ohne Flotte. */
    public double[] maschinen() {
        Flotte f = flotte;
        return f == null ? new double[0] : f.maschinen();
    }

    // ------------------------------------------------------------------ Wetter (seit Wetter W2)

    private volatile Wetterlage wetterlage;
    private volatile com.dan.render.wetter.Wetterbild wetterbild;
    private volatile com.dan.render.wetter.Niederschlagbild niederschlagbild;
    private volatile com.dan.render.wetter.Blitzbild blitzbild;
    /** Seit Wetter W2b: die Sicht für Lichter und Gischt (km): mit Wetter die kleinere aus Himmel und Wetter. */
    private double sichtMitWetter() {
        Wetterlage wl = wetterlage;
        return wl != null && wl.werte.an ? Math.min(himmel.sichtKm, wl.werte.sichtGesamt()) : himmel.sichtKm;
    }

    /**
     * Seit Wetter W2 (Wetter-Werkbuch 5): die Wetterlage dieser Bühne, beim ersten Aufruf angelegt (aus, bis man ein Szenario,
     * die freie Regie oder Live-Wetter wählt). Wolken, Nebel, Niederschlag und Blitze zeichnet render.wetter; Himmel,
     * Gelände und Bewuchs bekommen ihren Teil über die Werte.
     */
    public synchronized Wetterlage wetter() {
        if (wetterlage == null) {
            Wetterlage wl = halte(new Wetterlage());
            com.dan.render.wetter.Wetterbild wb = halte(new com.dan.render.wetter.Wetterbild(g, konto, wl.werte));
            com.dan.render.wetter.Niederschlagbild nb = halte(new com.dan.render.wetter.Niederschlagbild(g, konto, wl.werte));
            com.dan.render.wetter.Blitzbild bb = halte(new com.dan.render.wetter.Blitzbild(g, konto, wl.werte));
            nb.kruemmung = gelaendebild.hoehe.curvatureRadius;
            bb.kruemmung = gelaendebild.hoehe.curvatureRadius;
            wetterbild = wb;
            niederschlagbild = nb;
            blitzbild = bb;
            wetterlage = wl;
        }
        return wetterlage;
    }

    /** Seit Wetter W4: die Wetterlage, wenn es sie schon gibt (null sonst); legt nichts an (für die Oberfläche). */
    public Wetterlage wetterOffen() { return wetterlage; }

    /** Seit Wetter W2: Ist das Wetter an (Szenario, freie Regie oder live)? */
    public boolean wetterAn() { Wetterlage wl = wetterlage; return wl != null && wl.art() != Wetterlage.Art.AUS; }

    // ------------------------------------------------------------------ Wetter in der Anwendung (seit Wetter W4, Werkbuch 7)

    /** Seit W4: Vorgabe des Wetters einer Szene ohne Zeile {@code wetter} (WF28 A: live); {@code -Dlauf.wetter=…}. */
    public static final String WETTER_VORGABE = "live";
    private volatile boolean wetterDerSzene;
    private volatile boolean windRegie;
    private volatile boolean windRegieVorher;
    private double wetterUhr, wetterUhrSzene = Double.NaN;
    /** Seit W4: im Standbild gilt für Tropfen und Blitze die Szenenzeit (wie in W2, wiederholbar), nicht die Uhr des Bilds. */
    private volatile boolean wetterImStandbild;

    /**
     * Seit W4 (WF29 A): Folgt das Wetter der Szene? Dann setzt jedes Öffnen eines Szenarios dessen Wetter
     * ({@link Szenario#wetter}, ohne Zeile die Vorgabe). Die Anwendung schaltet es ein; Wetterbühne und Prüfungen lassen es aus.
     */
    public void wetterDerSzene(boolean an) {
        wetterDerSzene = an;
        Szenario s = szenario;
        if (an && s != null) wetterAusSzene(s);
    }

    public boolean wetterDerSzene() { return wetterDerSzene; }

    /**
     * Seit Wetter W5a: das Wetter vom Beginn der Szene ({@code beginn}) bis zur Szenenzeit t (s seit dem Anfang des
     * Archivs, wie die Uhr) laufen lassen, damit ein Standbild oder ein
     * Film mitten in der Szene das Wetter dieser Zeit zeigt, mit gewachsener Schneedecke ({@link Wetterlage#vorlauf}).
     */
    public void wetterVorlauf(double t) {
        Wetterlage wl = wetterlage;
        Uhr u = uhr;
        if (wl == null || u == null) return;
        double tb = u.start.toEpochMilli() / 1000.0 + t, t0 = wetterVorlaufVon(wl);
        if (tb > t0) wl.vorlauf(t0, tb);
        wetterUhrSzene = Double.NaN;
    }

    /**
     * Seit W6a: ab wann der Vorlauf rechnet – wo die Regie zuletzt begann (ein Regiebuch, das man mitten in der Szene wählt,
     * beginnt dort), sonst der Beginn der Szene.
     */
    private double wetterVorlaufVon(Wetterlage wl) {
        double b = wl.beginn();
        return Double.isNaN(b) ? wetterBeginn() : b;
    }

    private volatile boolean wetterSprung;
    private volatile long wetterNachrechnenNs;

    /** Seit W6a: wie lange die Zeit nach einem Sprung in der App ruhen muss, bis das Wetter nachrechnet (ms). */
    public static final long WETTER_NACHRECHNEN_MS = 300;
    private volatile double wetterVorlaufMs = Double.NaN;

    /** Seit W6a: wie lange der letzte Vorlauf nach einem Sprung rechnete (ms; NaN: noch keiner). Für die Prüfung. */
    public double wetterVorlaufMs() { return wetterVorlaufMs; }

    /**
     * Seit W5a (Befund Lauf WetterW5a): der Beginn der Szene (s seit 1970) – dort beginnt ihr Wetter, wie in der App mit
     * dem ersten Bild. Die Uhr der Bühne zählt dagegen ab dem Anfang des Archivs.
     */
    private double wetterBeginn() {
        Uhr u = uhr;
        Szenario s = szenario;
        double tb = s != null && s.beginn != null ? Math.max(tAnfang, Math.min(tEnde, u.t(s.beginn))) : tAnfang;
        return u.start.toEpochMilli() / 1000.0 + tb;
    }

    private volatile boolean wetterFilm;

    /**
     * Seit Wetter W5a: die Bühne einer Aufnahme (Film, Postkarte, Vergleich). Dann gilt das Wetter der Szene ohne Live (ein
     * Film ist aus dem Archiv; das Wetter von heute gehört nicht zu seiner Zeit – stattdessen aus), und springt die Zeit
     * (Schnitt, Szenario, Beginn nach dem Anfang der Szene), läuft das Wetter vom Beginn der Szene vor ({@link #wetterVorlauf}).
     */
    public void wetterFilm(boolean an) { wetterFilm = an; }

    public boolean wetterFilm() { return wetterFilm; }

    /**
     * Seit W4 (WF30 A): Treibt der Wind der Regie das Bild (Wasser, Seegang am Auge, Bewuchs, Kutschen, Schwimmer, Ton)?
     * Sonst folgt die Regie dem Wind der Szene (Archiv oder Lauf).
     */
    public void windRegie(boolean an) { windRegie = an; }

    public boolean windRegie() { return windRegie; }

    /** Seit W4: der Text des Wetters einer Szene, wie er gilt (mit der Vorgabe). */
    public static String wetterText(Szenario s) {
        String w = s == null || s.wetter == null || s.wetter.isBlank() ? System.getProperty("lauf.wetter", WETTER_VORGABE) : s.wetter.strip();
        return w;
    }

    /** Seit W4: setzt das Wetter der Szene s und die Quelle des Winds. Unbekannte Regiebücher: freie Regie, mit Meldung. */
    public void wetterAusSzene(Szenario s) {
        String w = wetterText(s);
        // seit W5a: in einer Aufnahme kein Live-Wetter (ein Film ist aus dem Archiv; das Wetter von heute gehört nicht zu seiner Zeit)
        String wk = w.toLowerCase(Locale.ROOT);
        if (wetterFilm && (wk.equals("live") || wk.startsWith("live "))) {
            System.out.println("Bühne: Aufnahme „" + (s == null ? "–" : s.name) + "“ – Live-Wetter gehört nicht zur Zeit des Archivs: ohne Wetter");
            w = "aus";
        }
        Wetterlage wl = wetter();
        wl.schneedecke(0);                                                  // seit W5a: eine neue Szene beginnt ohne Schnee
        wetterUhrSzene = Double.NaN;
        boolean regie;
        try {
            regie = setzeWetter(wl, w);
        } catch (RuntimeException e) {
            System.out.println("Bühne: Wetter der Szene „" + w + "“: " + e.getMessage() + " – freie Regie");
            wl.frei(com.dan.weather.Weather.Phase.KLAR);
            regie = false;
        }
        if (s != null && s.wetterWind != null) regie = s.wetterWind.strip().equalsIgnoreCase("regie");
        windRegie = regie;
    }

    /**
     * Seit W4: setzt ein Wetter aus seinem Text ({@code live}, {@code aus}, {@code lage <Lage>}, Name eines Regiebuchs der
     * Regie oder der Ablage). Gibt zurück, ob dazu der Wind der Regie das Bild treibt (live: ja, sonst nein).
     */
    public static boolean setzeWetter(Wetterlage wl, String w) {
        String t = w.strip(), k = t.toLowerCase(Locale.ROOT);
        if (k.equals("aus")) {
            wl.aus();
            return false;
        }
        if (k.equals("live") || k.startsWith("live ")) {
            String ort = t.length() > 4 ? t.substring(5).strip() : "";
            com.dan.weather.live.Ort o = com.dan.weather.live.Ort.HOOGE;
            if (!ort.isEmpty()) {
                try {
                    for (com.dan.weather.live.Ort x : com.dan.weather.live.Orte.laden(wl.ordner)) if (x.name().equalsIgnoreCase(ort)) o = x;
                } catch (Exception ignore) { }
            }
            wl.live(o);
            return true;
        }
        if (k.startsWith("datei ")) {                                       // ein Regiebuch als Datei (Szenen löst den Pfad auf)
            try {
                java.nio.file.Path p = java.nio.file.Path.of(t.substring(6).strip());
                com.dan.weather.Scenario sc = com.dan.weather.db.Dateiablage.szenarioAus(java.nio.file.Files.readString(p)).szenario();
                wl.szenario(sc);
                return false;
            } catch (java.io.IOException e) {
                throw new IllegalArgumentException("Regiebuch " + t.substring(6).strip() + ": " + e.getMessage());
            }
        }
        if (k.startsWith("lage ")) {
            String n = t.substring(5).strip();
            for (com.dan.weather.Weather.Phase p : com.dan.weather.Weather.Phase.values())
                if (p.name().equalsIgnoreCase(n) || p.label.equalsIgnoreCase(n)) {
                    wl.frei(p);
                    return false;
                }
            throw new IllegalArgumentException("unbekannte Lage " + n);
        }
        for (com.dan.weather.Scenario sc : com.dan.weather.Scenario.all())
            if (sc.name().equalsIgnoreCase(t)) {
                wl.szenario(sc);
                return false;
            }
        try {
            for (var b : wl.ablage().szenarien())
                if (b.name().equalsIgnoreCase(t)) {
                    wl.szenario(b.szenario());
                    return false;
                }
        } catch (Exception ignore) { }
        throw new IllegalArgumentException("kein Regiebuch „" + t + "“");
    }

    /** Seit W4: kurzer Text des Wetters für die Statuszeile (leer ohne Wetter). */
    public String wetterKurz() {
        Wetterlage wl = wetterlage;
        return wl == null ? "" : wl.kurz();
    }

    /**
     * Seit W4 (WF31 A): was der Ton vom Wetter braucht: Regen (mm/h), Hagel (0 … 1), Schnee (cm/h), Gewitter (0 … 4) und die
     * Uhr des Bilds (s); null ohne Wetter.
     */
    public double[] wetterTon() {
        Wetterlage wl = wetterlage;
        if (wl == null || !wl.werte.an) return null;
        com.dan.render.wetter.Wetterwerte w = wl.werte;
        return new double[] {w.regen, w.hagel, w.schnee, w.gewitter, w.bildzeit()};
    }

    /**
     * Seit W4 (WF31 A): die Blitze mit Beginn in (von, bis] auf der Uhr des Bilds: je Beginn (s), Abstand (m), Art (0 zur
     * Erde, 1 in der Wolke). Für den Donner; dieselben wie im Bild (render.wetter.Blitze, ohne Zustand).
     */
    public List<double[]> blitzeZwischen(double von, double bis) {
        List<double[]> l = new ArrayList<>();
        Wetterlage wl = wetterlage;
        if (wl == null || !wl.werte.an || wl.werte.gewitter <= 0 || !(bis > von) || bis - von > 120) return l;
        com.dan.render.wetter.Wetterwerte w = wl.werte;
        double f = com.dan.render.wetter.Blitze.FACH;
        for (long k = (long) Math.floor(von / f) - 1; k <= (long) Math.floor(bis / f); k++) {
            com.dan.render.wetter.Blitze.Blitz b = com.dan.render.wetter.Blitze.im(k, w.gewitter, w.saat);
            if (b != null && b.t0() > von && b.t0() <= bis) l.add(new double[] {b.t0(), b.abstand(), b.art()});
        }
        return l;
    }

    /** Seit Wetter W2: die Bildteile des Wetters (null, bis {@link #wetter()} sie anlegt), für Prüfungen. */
    public com.dan.render.wetter.Wetterbild wetterbild() { return wetterbild; }

    public com.dan.render.wetter.Niederschlagbild niederschlagbild() { return niederschlagbild; }

    public com.dan.render.wetter.Blitzbild blitzbild() { return blitzbild; }

    /**
     * Seit Wetter W2: der Stand des Wetters für ein Bild zur Zeit zeit mit dem Blick b: die Werte für render.wetter, dazu
     * Himmel (Bedeckung, Licht unter der Decke; seit W2b nicht mehr die Sicht) und Wind im Bewuchs. Ohne Wetter stellt es
     * zurück, was es verstellt hat.
     */
    private void wetterStand(Instant zeit, Blick b) {
        Wetterlage wl = wetterlage;
        if (wl == null) return;
        double tS = zeit.toEpochMilli() / 1000.0;
        // seit Wetter W4: die Uhr des Bilds geht mit der Szene, um den Zeitraffer langsamer (Tropfen und Blitze in wirklicher Zeit)
        double dS = Double.isNaN(wetterUhrSzene) ? 0 : tS - wetterUhrSzene;
        // seit W5a: nach einem Sprung der Zeit läuft das Wetter vom Beginn der Regie vor (die Schneedecke wächst nur Schritt
        // für Schritt); auch, wenn das erste Bild nach dem Anfang der Szene liegt. In einer Aufnahme sofort (der Film hängt
        // nur von seiner Folge ab), seit W6a auch in der App – dort, sobald die Zeit 0,3 s ruht (wer am Schieber zieht,
        // springt bei jedem Bild; ein Vorlauf über zwei Tage rechnet 10 bis 35 ms)
        Uhr uw = uhr;
        if (uw != null) {
            double t0 = wetterVorlaufVon(wl);
            boolean zeitSprung = wetterSprung || (Double.isNaN(wetterUhrSzene) ? tS - t0 > 900 : Math.abs(dS) > 900);
            wetterSprung = false;
            boolean jetzt = false;
            if (zeitSprung) {
                if (wetterFilm) jetzt = true;
                else wetterNachrechnenNs = System.nanoTime() + WETTER_NACHRECHNEN_MS * 1_000_000L;
            } else if (wetterNachrechnenNs != 0 && System.nanoTime() >= wetterNachrechnenNs) {
                wetterNachrechnenNs = 0;
                jetzt = true;
            }
            if (jetzt && tS > t0) {
                long n0 = System.nanoTime();
                wetterVorlauf(tS - uw.start.toEpochMilli() / 1000.0);
                wetterVorlaufMs = (System.nanoTime() - n0) / 1e6;
                dS = 0;
            }
        }
        wetterUhrSzene = tS;
        if (dS > 0 && dS < 6 * 3600) wetterUhr += dS / Math.max(1, raffer);
        // seit W4 (WF30 A): eine Quelle des Winds. Szene: die Regie folgt dem Wind der Daten; Regie: ihr Wind treibt das Bild
        Bild bi = bild;
        boolean regie = windRegie && wl.art() != Wetterlage.Art.AUS;
        if (regie != windRegieVorher || wl.art() == Wetterlage.Art.AUS) {
            wl.regie.release(com.dan.weather.Weather.Var.WIND);
            wl.regie.release(com.dan.weather.Weather.Var.DIRECTION);
            if (bi != null) bi.windAussen = null;
            windRegieVorher = regie;
        }
        if (!regie && wl.art() != Wetterlage.Art.AUS && wl.art() != Wetterlage.Art.FEST && bi != null && !Double.isNaN(bi.windDatenU)) {
            double u = bi.windDatenU, v = bi.windDatenV, s = Math.hypot(u, v);
            wl.regie.set(com.dan.weather.Weather.Var.WIND, s);
            if (s > 0.2) wl.regie.set(com.dan.weather.Weather.Var.DIRECTION, (Math.toDegrees(Math.atan2(-u, -v)) + 360) % 360);
        }
        // seit W5a: die Böen nach der Uhr des Bilds (ein Film hängt nur von seiner Folge ab, nicht von der Uhr des Rechners)
        wl.stand(tS, dS > 0 && dS < 6 * 3600 ? dS / Math.max(1, raffer) : 0);
        com.dan.render.wetter.Wetterwerte w = wl.werte;
        w.uhr = wetterImStandbild ? Double.NaN : wetterUhr;
        w.raffer = Math.max(1, raffer);
        if (regie && bi != null && w.an) bi.windAussen = new double[] {w.windOst, w.windNord};
        Wasserbild wb = wasser;
        if (wb != null) {
            wb.regen = w.an && regenRingeAn ? w.regen + 4 * w.hagel : 0;     // Hagel spritzt wie kräftiger Regen [G]; seit L8m abschaltbar
            wb.regenUhr = wetterImStandbild ? tS : wetterUhr;
        }
        if (!w.an) {
            himmel.wolken = 0;
            himmel.wolkenDiffus = himmel.wolkenSonne = himmel.wolkenStreu = 1;
            if (bewuchs != null) bewuchs.boeig = 0.3;
            return;
        }
        if (b != null) {
            float h = gelaende.hoehe(b.ost, b.nord, 1.0);
            w.boden = Float.isNaN(h) ? 0 : h;
        }
        // seit W2b: die Sicht des Himmels bleibt (jede neue rechnet die Streuordnungen, rund 100 s); Dunst und Nebel darunter
        // legt render.wetter über das Bild
        w.sichtHimmelKm = himmel.sichtKm;
        w.sinSonne = Math.sin(Math.toRadians(himmel.hoeheSonne()));
        double bed = w.bedeckt(), td = w.diffus();
        himmel.wolken = bed;
        himmel.wolkenDiffus = td;
        himmel.wolkenSonne = w.sonne();
        himmel.wolkenStreu = 1 - bed * (1 - td);
        if (bewuchs != null) {
            double boe = Math.max(1, w.boe);
            bewuchs.windU = w.windOst;
            bewuchs.windV = w.windNord;
            bewuchs.boeig = Math.max(0.15, Math.min(0.8, 0.2 + 0.5 * (boe - 1)));
        }
        Gelaendebild gb = gelaendebild;                                     // seit W6d: die Windrippel wie der Bewuchs
        Uhr ur = uhr;
        if (gb != null && ur != null) gb.wind(w.windOst, w.windNord, zeit.toEpochMilli() / 1000.0 - ur.start.toEpochMilli() / 1000.0);
    }

    /** Seit S8a: die Gischt am Bug (null ohne Flotte). */
    private volatile com.dan.render.schwimmer.Gischtbild gischtbild;

    /** Seit S8a: das Bild der Gischt (null ohne Flotte), für Prüfungen. */
    public com.dan.render.schwimmer.Gischtbild gischtbild() { return gischtbild; }

    /** Seit S7e1: das Bild der Lichter (null ohne Flotte), für Prüfungen. */
    public com.dan.render.schwimmer.Lichterbild lichterbild() { return lichterbild; }

    /** Seit S7b-2: die Flotte des Szenarios (null: keine). */
    public Flotte flotte() { return flotte; }

    /** Seit S7b-3: das Bild der Schwimmer (null: keine). */
    public com.dan.render.schwimmer.Schwimmerbild schwimmerbild() { return schwimmerbild; }

    /** Seit S7b-2: die Schwimmer eines Szenarios neu (die alten weg); -Dlauf.schwimmer=aus: keine. */
    private void flotteNeu(Szenario s) {
        flotteWeg();
        if (s == null || s.schwimmer.isEmpty() || "aus".equalsIgnoreCase(System.getProperty("lauf.schwimmer", "an"))) return;
        com.dan.core.gitter.Gelaende.Abfrage ga = gelaende != null ? gelaende.abfrage() : null;   // nur im Faden der Flotte
        Flotte f = new Flotte(s.schwimmer, (o, n) -> {
            if (ga == null) return Double.NaN;
            float h = ga.hoehe(o, n, 1);
            return Float.isNaN(h) ? Double.NaN : h;
        });
        float[][] nz = f.netze();
        com.dan.physics.auftrieb.Schiffbau.Netz at = f.atlas();               // seit T1 (Werkbuch HalligHooge 189): Texturen
        com.dan.render.schwimmer.Schwimmerbild b = at == null ? new com.dan.render.schwimmer.Schwimmerbild(g, konto, nz[0], nz[1], f.schwimmer.size())
                : new com.dan.render.schwimmer.Schwimmerbild(g, konto, nz[0], nz[1], f.schwimmer.size(), at.atlas, at.atlasBreite, at.atlasHoehe);
        b.kruemmung = gelaendebild.hoehe.curvatureRadius;
        f.startMitPegel = s.schwimmerMitPegel;                              // seit Amrum F1
        f.startMs = uhr != null ? uhr.start.toEpochMilli() : Double.NaN;     // seit S7d: der Fahrplan
        hwStand = -1;
        hochwasserFuer(f);                                                  // seit S7d2: Fahrplan nach der Tide
        stromort = bild != null ? Stromort.fuer(bild.quelle) : null;        // seit S7b-4: der Strom am Ort (A25)
        // seit S7e1 (Seegang Werkbuch 99, SF148 A): die Lichter der Schwimmer, als letzter Teil des Bilds
        com.dan.render.schwimmer.Lichterbild lb = new com.dan.render.schwimmer.Lichterbild(g, konto);
        lb.kruemmung = b.kruemmung;
        com.dan.render.schwimmer.Gischtbild gb = new com.dan.render.schwimmer.Gischtbild(g, konto);   // seit S8a
        gb.kruemmung = b.kruemmung;
        f.ton = tonEreignisse;                                              // seit S8c
        flotte = f;
        schwimmerbild = b;
        lichterbild = lb;
        gischtbild = gb;
        wart().wasserpunkte(f.wasserpunkte, f.kielwasser);                 // seit S7d mit dem Kielwasser
        wart().koerpermitte(s.koerper != null ? s.koerper : f.koerpermitte());   // seit S7d4 (SF121 A): die Körperfläche
        if (bordAnsicht != null) bordKamera(bordAnsicht);                   // seit S7c: an Bord bleiben (neue Flotte)
    }

    /** Seit Sylt 2 U9b: die Leuchtfeuer des Gebiets (null: keine) und ihr Bildteil. */
    private volatile com.dan.core.szene.Leuchtfeuer leuchtfeuer;
    private volatile com.dan.render.schwimmer.Lichterbild feuerbild;

    /** Seit Sylt 2 U5b: Uferband und Nässe abschaltbar (Gegenproben), {@code -Dlauf.ufer=aus}, {@code -Dlauf.naesse=aus}. */
    static final boolean UFER = !"aus".equals(System.getProperty("lauf.ufer")), NAESSE = !"aus".equals(System.getProperty("lauf.naesse"));

    /** Seit U9d: die Möwen (null: keine) und ihr Bildteil. */
    private volatile com.dan.core.szene.Moewen moewen;
    private volatile com.dan.render.schwimmer.Schwimmerbild moewenbild;

    // ------------------------------------------------------------------ seit Sylt 2 U8c: die Kliffgeschichte

    private volatile Kliffspiel kliffspiel;
    private volatile com.dan.render.schwimmer.Schwimmerbild kliffbild;
    private double kliffTVor = Double.NaN, kliffTakt = Double.NEGATIVE_INFINITY;
    private volatile double kliffJetzt;
    private boolean kliffWandGeaendert;
    private int kliffKlang = -1;
    /** Schalter: die Kliffgeschichte abspielen ({@code -Dlauf.kliffspiel=aus}: nicht). */
    /** Seit U8c (Lauf U8i), zur Probe: welche Teile der Kliffgeschichte das Bild nimmt (gelaende, wand). */
    static final String KLIFF_TEILE = System.getProperty("lauf.kliffspiel.teile", "gelaende,wand");
    public static final boolean KLIFFSPIEL = !"aus".equalsIgnoreCase(System.getProperty("lauf.kliffspiel", "an"));

    /** Die Kliffgeschichte des Szenarios lesen (aus {@code <Archiv>/kliff/}); ohne sie wie bisher. */
    private void kliffNeu(Szenario s) {
        kliffWeg();
        if (!KLIFFSPIEL || s.live() || s.archiv == null) return;
        Kliffspiel k = Kliffspiel.lies(s.archiv);
        if (k == null) return;
        if (k.koerper > 0) {
            com.dan.render.schwimmer.Schwimmerbild b = new com.dan.render.schwimmer.Schwimmerbild(g, konto, k.netz, Kliffspiel.material(), k.koerper);
            b.kruemmung = gelaendebild.hoehe.curvatureRadius;
            kliffbild = b;
        }
        kliffspiel = k;
        kliffTVor = Double.NaN;
        kliffTakt = Double.NEGATIVE_INFINITY;
        System.out.println(k.bericht);
    }

    /** Die Kliffgeschichte weg: Gelände und Wand wie gemessen (die Bildschleife ruht, siehe quelleWeg). */
    private void kliffWeg() {
        if (kliffspiel != null || kliffWandGeaendert) gelaendebild.korrektur(null);
        if (kliffWandGeaendert && haeuser != null) {
            int[] gr = haeuser.gruppe("Kliff");
            if (gr != null) haeuser.scheitelErsetzen(gr[0], java.util.Arrays.copyOfRange(haeuser.bauten.scheitel, gr[0] * 12, (gr[0] + gr[1]) * 12));
            kliffWandGeaendert = false;
        }
        kliffspiel = null;
        com.dan.render.schwimmer.Schwimmerbild b = kliffbild;
        kliffbild = null;
        if (b != null) {
            g.ruhe();                                                       // wie flotteWeg: erst die Karte ruhen lassen
            b.close();
        }
    }

    /**
     * Je Bild: die Uhr der Szene steht bei ts (Zeitraffer zr), die Uhr der Wand (s) bei jetztS. Startet einen Abbruch,
     * über dessen Zeit die Szene lief; höchstens alle {@link Kliffspiel#TAKT_S} s neue Änderung für Gelände und Wand.
     */
    private void kliffBild(double ts, double zr, double jetztS) {
        Kliffspiel k = kliffspiel;
        if (k == null) return;
        kliffJetzt = jetztS;
        k.uhr(kliffTVor, ts, zr, jetztS);
        kliffTVor = ts;
        int sn = k.spieltNummer();                  // seit U10: der Abbruch klingt (Steuerhaus: Ereignisklang „Abbruch“)
        if (sn >= 0 && sn != kliffKlang) {
            kliffKlang = sn;
            double[] o = k.spieltOrt();
            // Stärke: Volumen auf 0 … 1 (1 000 m³ = 1); der Klang (soundscape.Coast ABBRUCH) nimmt das Volumen daraus zurück
            if (o != null) tonEreignisse.melde("Abbruch", o[0], o[1], o[2], Math.max(0.001, Math.min(1, o[3] / 1000)), ts);
        }
        if (jetztS - kliffTakt < Kliffspiel.TAKT_S && jetztS >= kliffTakt) return;
        kliffTakt = jetztS;
        boolean r = k.rasterBis(ts), kv = k.kehleBis(ts);
        if (r && KLIFF_TEILE.contains("gelaende")) gelaendebild.korrektur(k.korrektur());
        if ((r || kv) && haeuser != null && KLIFF_TEILE.contains("wand")) {
            int[] gr = haeuser.gruppe("Kliff");
            if (gr != null) {
                haeuser.scheitelErsetzen(gr[0], k.wand(haeuser.bauten.scheitel, gr[0], gr[1], haeuser.bauten.e0, haeuser.bauten.n0));
                kliffWandGeaendert = true;
            }
        }
    }

    /** Seit Sylt 2 U8c: die Kliffgeschichte des Szenarios (null: keine). */
    public Kliffspiel kliffspiel() { return kliffspiel; }

    /** Seit U9d: die Möwen (null: das Gebiet hat keine, {@code bau/moewen.txt}); {@code an} schaltet sie. */
    public com.dan.core.szene.Moewen moewen() { return moewen; }

    /** Seit U9b: die Leuchtfeuer (null: das Gebiet hat keine, {@code bau/feuer.txt}); {@code an} schaltet sie. */
    public com.dan.core.szene.Leuchtfeuer leuchtfeuer() { return leuchtfeuer; }

    /**
     * Seit Sylt 2 U9c: stehen die Strandkörbe? Saison 1. Mai bis 30. September (wie Sylt v1.0, F20 A; die halbe Saison im
     * April und Oktober zeigt keine), weggeräumt ab Windstärke 8 (17,2 m/s, Sturmwarnung) [G]. {@code -Dlauf.koerbe=an|aus}
     * hält sie fest.
     */
    private boolean koerbeStehen(Instant zeit) {
        String p = System.getProperty("lauf.koerbe");
        if (p != null) return !"aus".equalsIgnoreCase(p);
        if (zeit == null) return true;
        int m = zeit.atZone(java.time.ZoneOffset.UTC).getMonthValue();
        if (m < 5 || m > 9) return false;
        Bild bi = bild;
        return bi == null || Math.hypot(bi.windU, bi.windV) < 17.2;
    }

    /** Seit U9b: Zeit der Kennung (s): Echtzeit, oder fest mit {@code -Dlauf.feuer.phase=s} (Standbilder). */
    private static double feuerZeit() {
        String p = System.getProperty("lauf.feuer.phase");
        if (p != null) try { return Double.parseDouble(p); } catch (NumberFormatException e) { /* Echtzeit */ }
        return System.nanoTime() * 1e-9;
    }

    private volatile Stromort stromort;
    private volatile Ansicht bordAnsicht;
    private int hwStand = -1;

    /** Seit S7d2: die Hochwasser der Pegelreihe an die Flotte (Fähren nach der Tide); neu, wenn die Reihe gewachsen ist (live). */
    private void hochwasserFuer(Flotte f) {
        Pegelreihe pr = reihe;
        Uhr u = uhr;
        if (f == null || pr == null || u == null) return;
        int n = pr.laenge();
        if (n == hwStand) return;
        hwStand = n;
        java.util.List<Double> h = new java.util.ArrayList<>();
        for (Pegelreihe.Marke m : pr.marken()) if (m.art() == Pegelreihe.Art.HOCHWASSER) h.add(pr.start.toEpochMilli() + 1000 * m.t());
        double[] ms = new double[h.size()];
        for (int i = 0; i < ms.length; i++) ms[i] = h.get(i);
        f.hochwasser(ms);
    }

    /** Seit S7b-4: Strom am Ort {nach Ost, nach Nord} (m/s) zur Zeit ts, wie ihn die Schwimmer bekommen; null: keiner. */
    public double[] stromAm(double ts, double ost, double nord) {
        Stromort so = stromort;
        return so != null ? so.am(ts, ost, nord) : null;
    }

    /**
     * Seit S7c (Seegang Werkbuch 89): eine Ansicht an Bord ({@link Ansicht#bord}) setzt eine {@link Bordkamera} auf den
     * Schwimmer dieses Namens; eine Ansicht an Land nimmt sie wieder weg. Ohne Flotte oder Schwimmer: keine (mit Fehler).
     */
    public Bordkamera bord(Ansicht a) { return bordKamera(a) instanceof Bordkamera bk ? bk : null; }

    /**
     * Seit S8d (Seegang Werkbuch 104): wie {@link #bord}, aber für jede Art: am Kopf eines Schwimmers (Art {@code kopf}) ein
     * {@link Schwimmerblick}, sonst eine {@link Bordkamera}. Null ohne Ansicht an Bord oder ohne den Schwimmer.
     */
    public Kamera bordKamera(Ansicht a) {
        mitfahrt = null;                                                    // seit FG2: eine Ansicht beendet die Mitfahrt
        if (a != null && a.gang) {                                          // seit FG1: zu Fuß ab dem Ort der Ansicht
            zuFuss(a.ost, a.nord, Double.isNaN(a.richtung) ? Double.NaN : a.richtung, a.neigung, a.bildwinkel);
            return bordKam;
        }
        if (a != null && a.kutsche != null) {                               // seit K3: auf dem Bock eines Pferdebusses
            bordAnsicht = a;
            Kutschen k = kutschen;
            if (k == null) { fehler = "Kutschblick: keine Pferdebusse im Szenario"; bordKam = null; return null; }
            int nr;
            try { nr = Integer.parseInt(a.kutsche.strip()) - 1; } catch (NumberFormatException e) { nr = -1; }
            if (nr < 0 || nr >= k.gespanne.length) { fehler = "Kutschblick: Gespann „" + a.kutsche + "“ fehlt"; bordKam = null; return null; }
            Kutschblick kb = new Kutschblick(k, nr);
            kb.richtung = Double.isNaN(a.richtung) ? 0 : a.richtung;
            kb.neigung = a.neigung;
            kb.bildwinkel = a.bildwinkel;
            bordKam = kb;
            return kb;
        }
        if (a == null || a.bord == null) {
            bordAnsicht = null;
            bordKam = null;
            return null;
        }
        bordAnsicht = a;
        Flotte f = flotte;
        if (f == null) { fehler = "Bordkamera: keine Schwimmer im Szenario"; return null; }
        for (int i = 0; i < f.schwimmer.size(); i++)
            if (f.schwimmer.get(i).angabe.name.equals(a.bord)) {
                if ("kopf".equals(f.schwimmer.get(i).angabe.art)) {            // seit S8d: der Schwimmerblick
                    Schwimmerblick sb = new Schwimmerblick(f, i);
                    sb.richtung = Double.isNaN(a.richtung) ? 0 : a.richtung;
                    sb.neigung = a.neigung;
                    sb.bildwinkel = a.bildwinkel;
                    bordKam = sb;
                    return sb;
                }
                Bordkamera bk = new Bordkamera(f, i, a.bordAuge);
                bk.richtung = Double.isNaN(a.richtung) ? 0 : a.richtung;
                bk.neigung = a.neigung;
                bk.bildwinkel = a.bildwinkel;
                bordKam = bk;
                return bk;
            }
        fehler = "Bordkamera: Schwimmer „" + a.bord + "“ fehlt";
        return null;
    }

    // ------------------------------------------------------------------ seit FG1: zu Fuß

    private Gehwelt gehwelt;
    private volatile String gangMeldung;
    private volatile double gangAuge = 1.70, gangGroesse = 1.80, gangMasse = 75;
    private volatile boolean gangKopf = true;

    /**
     * Seit FG1 (Werkbuch HalligHooge 192): die Welt des Fußgängers aus dem Gebiet (Gelände, Decks, Häuser, Gestaltkarte,
     * Klassen), mit dem Wasser und dem Strom dieser Bühne. Beim ersten Mal gebaut.
     */
    private synchronized Gehwelt gehwelt() throws java.io.IOException {
        if (gehwelt == null) {
            File bau = new File(ordner, "bau");
            // seit FG2: dazu die Körper der Gestalt; ihre Anleger und Stege sind begehbar
            Gehwelt w = new Gehwelt(gelaende, bruecken, com.dan.core.szene.Bauten.lies(bau), gelaendebild != null ? gelaendebild.gestalt() : null,
                    com.dan.core.szene.Bauten.lies(bau, com.dan.core.szene.Bauten.KOERPER));
            com.dan.core.szene.Boden bo = gelaendebild != null && gelaendebild.material != null ? gelaendebild.material.boden : null;
            if (bo != null) w.klasse = (o, n) -> bo.klasse(o, n, true);
            w.wasserQuelle = this::wasserUndSeegang;
            w.stromQuelle = (o, n) -> {
                Gehblick g = gehblick();
                return g == null ? null : stromAm(g.zeit, o, n);
            };
            // seit FG3 (Werkbuch 196): der Boden des Sediments für das Watt, der Wind am Kopf
            if (com.dan.core.gitter.Kornfeld.vorhanden(ordner)) w.korn = com.dan.core.gitter.Kornfeld.lies(ordner);
            w.windQuelle = this::gangWind;
            gehwelt = w;
        }
        return gehwelt;
    }

    /**
     * Seit FG1 (F323 A): setzt den Blick zu Fuß ab, am nächsten Ort um (ost, nord), an dem man stehen kann
     * ({@link Gehblick#UMKREIS}); Richtung, Neigung und Bildwinkel als erster Blick (NaN: wie jetzt). Wer schon zu Fuß ist,
     * wird versetzt. Gibt es keinen Platz, bleibt alles, wie es war, und {@link #gangMeldung} sagt es. Aus jedem Faden; der
     * Blick gilt ab dem nächsten Bild. Falsch nur, wenn die Welt nicht gebaut werden konnte ({@link #fehler}).
     */
    public boolean zuFuss(double ost, double nord, double richtung, double neigung, double bildwinkel) {
        try {
            Gehblick g = gehblick();
            if (g == null) {
                g = new Gehblick(gehwelt(), steuerung::wunsch);
                g.geher.auge = gangAuge;
                g.geher.groesse = gangGroesse;
                g.geher.masse = gangMasse;
                g.geher.kopf.an = gangKopf;
                g.geher.augeRad = gangAugeRad;                              // seit FG2: Rad und Wasser für die Wegsuche
                g.geher.radTempo = gangRadTempo;
                g.gangart(gangRad ? com.dan.physics.gang.Gangart.RAD : com.dan.physics.gang.Gangart.FUSS);
                g.wasserSuche = this::wasserSpiegel;
                // seit FG3: Tritte für den Ton, die Tide am Ort, die Uhrzeit dazu
                g.tonMelder = (art, o, n, h, st) -> { if (gangTonAn) tonEreignisse.melde(art, o, n, h, st, gangTonZeit); };
                g.tide = new Tideort(() -> { Bild bi = bild; return bi == null ? null : bi.quelle; }, () -> { Uhr u = uhr; return u == null ? java.time.Instant.EPOCH : u.start; });
                g.uhrzeit = ts -> {
                    Uhr u = uhr;
                    return u == null ? "" : java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(gangZone).format(u.start.plusMillis(Math.round(ts * 1000)));
                };
            }
            g.absetzen(ost, nord, richtung, neigung, bildwinkel);
            bordAnsicht = null;
            mitfahrt = null;
            bordKam = g;
            return true;
        } catch (Exception e) {
            fehler = "Zu Fuß: " + e.getMessage();
            return false;
        }
    }

    // ---- seit FG3 (Werkbuch 196): Wind, Hindernisse, Ton, Tide

    /**
     * Die Art eines Tritts in {@link #toene} ist {@code TRITT + " " + Boden} mit einem Boden aus {@link #trittBoeden} (wie
     * {@code core.szene.Tonereignisse}; hier für das Steuerhaus, das {@code core.szene} nicht einbindet).
     */
    public static final String TRITT = com.dan.core.szene.Tonereignisse.TRITT;
    /** Seit S10d: die Arten des Tons am Ufer (wie {@code core.szene.Tonereignisse}; für das Steuerhaus). */
    public static final String SCHWAPPEN = com.dan.core.szene.Tonereignisse.SCHWAPPEN, KLATSCHEN = com.dan.core.szene.Tonereignisse.KLATSCHEN,
            GLUCKSEN = com.dan.core.szene.Tonereignisse.GLUCKSEN;

    /** Die Böden der Tritte in der Folge der Stimmen des Tons. */
    public static String[] trittBoeden() { return com.dan.core.szene.Tonereignisse.TRITT_BODEN.clone(); }

    /** Der Wind in Kopfhöhe durch den Wind in 10 m [S]: logarithmisches Profil, 1,7 m über einer Rauheit von 1 cm. */
    public static final double GANG_WIND_KOPF = Math.log(1.7 / 0.01) / Math.log(10 / 0.01);
    /** Halbmesser um die Achse eines Pferdebusses und seiner Pferde, der gesperrt ist (m) [G]: die halbe Breite des Wagens. */
    public static final double GANG_BUS = 1.05;
    private volatile java.time.ZoneId gangZone = java.time.ZoneId.of("Europe/Berlin");
    private volatile double[] gangWindVorgabe;
    private volatile double gangTonZeit;
    private volatile boolean gangWindAn = true, gangTonAn = true;

    /** Seit FG3 (F335 A): Wirkt der Wind auf den Fußgänger (Vorgabe: ja)? */
    public void gangWind(boolean an) { gangWindAn = an; }

    public boolean gangWindAn() { return gangWindAn; }

    /** Seit FG3 (F338 A): Klingen die Tritte und das Rad (Vorgabe: ja)? */
    public void gangTon(boolean an) { gangTonAn = an; }

    public boolean gangTonAn() { return gangTonAn; }

    /** Seit FG3: die Zone für Uhrzeiten in der Zeile des Gehens („hier trocken bis 14:10“). */
    public void gangZone(java.time.ZoneId zone) { if (zone != null) gangZone = zone; }

    /** Seit FG3: ein fester Wind am Kopf {nach Ost, nach Nord} (m/s) statt des Winds der Szene, für Prüfungen; null: der der Szene. */
    public void gangWindVorgabe(double[] uv) { gangWindVorgabe = uv == null ? null : uv.clone(); }

    /**
     * Seit FG3 (F335 A): der Wind am Kopf des Fußgängers jetzt {nach Ost, nach Nord} (m/s): der Wind des Wetters mit seiner
     * Böe des Augenblicks, ohne Wetter der Wind der Daten; von 10 m auf Kopfhöhe mit {@link #GANG_WIND_KOPF}. Null ohne Wind.
     */
    public double[] gangWind() {
        if (!gangWindAn) return null;
        double[] vg = gangWindVorgabe;
        if (vg != null) return vg;
        Wetterlage wl = wetterlage;
        Bild bi = bild;
        double u, v, boe = 1;
        if (wl != null && wl.werte.an) {
            u = wl.werte.windOst;
            v = wl.werte.windNord;
            boe = Math.max(1, wl.werte.boe);
        } else if (bi != null) {
            u = bi.windU;
            v = bi.windV;
        } else return null;
        if (Double.isNaN(u) || Double.isNaN(v)) return null;
        double f = GANG_WIND_KOPF * boe;
        return new double[] {u * f, v * f};
    }

    /**
     * Seit FG3 (F334 A): die Pferdebusse mit ihren Pferden als Hindernisse für den Fußgänger: je sichtbarem Gespann der Zug
     * vom Heck über den Drehzapfen bis vor die Deichsel, mit {@link #GANG_BUS} m Halbmesser. Null ohne Kutschen.
     */
    public double[][] gangHindernisse() {
        Kutschen k = kutschen;
        if (k == null) return null;
        java.util.List<double[]> l = new java.util.ArrayList<>();
        for (int i = 0; i < k.gespanne.length; i++) {
            if (!k.sichtbar(i)) continue;
            com.dan.physics.gespann.Gespann g = k.gespanne[i];
            double hx = g.hinten[0], hy = g.hinten[1], vx = g.vorn[0], vy = g.vorn[1], sx = g.spitze[0], sy = g.spitze[1];
            double a = Math.hypot(vx - hx, vy - hy), b = Math.hypot(sx - vx, sy - vy);
            if (!(a > 0.1) || Double.isNaN(sx + sy + hx + hy)) continue;
            double heck = 0.5 * (g.bauart.kastenLaenge() - g.bauart.radstand());
            l.add(new double[] {hx - (vx - hx) / a * heck, hy - (vy - hy) / a * heck, vx, vy, b > 0.1 ? sx + (sx - vx) / b * 0.8 : sx, b > 0.1 ? sy + (sy - vy) / b * 0.8 : sy, GANG_BUS});
        }
        return l.toArray(new double[0][]);
    }

    /**
     * Seit FG3 (F338 A): das Fahrrad für den Ton {Ost, Nord, Höhe (m NHN), Fahrt (m/s), Belag (0 Asphalt, 1 Pflaster, 2 weich),
     * Freilauf (1/0)}; null, wenn niemand fährt.
     */
    public double[] gangRadTon() {
        Gehblick g = gehblick();
        if (g == null || !gangTonAn || !g.radelt || g.tempo < 0.3) return null;
        int a = g.welt.art(g.ost, g.nord);
        int belag = a == com.dan.core.szene.Gestalt.KLINKER ? Kutschen.PFLASTER : a == com.dan.core.szene.Gestalt.GRASWEG || a == com.dan.core.szene.Gestalt.SCHOTTER ? Kutschen.WEICH : Kutschen.ASPHALT;
        return new double[] {g.ost, g.nord, g.geher.boden() + 0.3, g.tempo, belag, g.freilauf ? 1 : 0};
    }

    /** Seit FG1: beendet das Gehen; der Blick bleibt, wo er ist, und die Steuerung fliegt wieder. */
    public void zuFussEnde() {
        if (bordKam instanceof Gehblick) bordKam = null;
    }

    /** Seit FG1: der Blick zu Fuß (null: nicht zu Fuß). */
    public Gehblick gehblick() { return bordKam instanceof Gehblick g ? g : null; }

    /** Seit FG1: eine Meldung des Gehens für die Oberfläche (etwa ein Absetzen ohne Platz); danach ist sie weg. */
    public String gangMeldung() {
        String m = gangMeldung;
        gangMeldung = null;
        return m;
    }

    /** Seit FG1: die Person: Auge über dem Boden (m), Größe (m), Masse (kg); gilt sofort. */
    public void gangPerson(double auge, double groesse, double masse) {
        gangAuge = auge;
        gangGroesse = groesse;
        gangMasse = masse;
        Gehblick g = gehblick();
        if (g != null) {
            g.geher.auge = auge;
            g.geher.groesse = groesse;
            g.geher.masse = masse;
        }
    }

    /** Seit FG1 (F319 B): die Kopfbewegung beim Gehen an oder aus; gilt sofort. */
    public void gangKopf(boolean an) {
        gangKopf = an;
        Gehblick g = gehblick();
        if (g != null) g.geher.kopf.an = an;
    }

    public boolean gangKopf() { return gangKopf; }

    // ------------------------------------------------------------------ seit FG2: geführt gehen, Rad, mitfahren

    private volatile boolean gangRad;
    private volatile double gangAugeRad = 1.90, gangRadTempo = com.dan.physics.gang.Tempo.RAD, bockNah = 8, schiffNah = 15;
    private volatile Mitfahrt mitfahrt;
    private volatile double[] einstieg;

    /**
     * Seit FG2 (Werkbuch HalligHooge 194, F328 A, F329 A): eine Mitfahrt, die zu Fuß in Reichweite ist oder gerade läuft:
     * Art („kutsche“ oder „schiff“), Nummer (Gespann 1 …, Schwimmer 0 …), Name für die Oberfläche, Halt oder Anleger.
     */
    public record Mitfahrt(String art, int nummer, String name, String wo) { }

    /** Seit FG2: Wasser am Ort für die Wegsuche in ihrem Faden: {Spiegel m NHN, 0}; null: trocken. Liest nur den letzten Stand. */
    private double[] wasserSpiegel(double ost, double nord) {
        try {
            Wasserbild w = wasser;
            com.dan.core.szene.Spiegelbild sb = w != null ? w.spiegelbild() : null;
            if (sb == null) return null;
            float f = sb.etaBildUtm(ost, nord, null);
            return Float.isNaN(f) || f < -1e29f ? null : new double[] {f, 0};
        } catch (RuntimeException x) {
            return null;
        }
    }

    /**
     * Seit FG2 (F324 A, F325 A): zu Fuß von selbst nach (ost, nord) gehen, auf dem schnellsten Weg über das begehbare
     * Gelände; die Suche läuft in einem eigenen Faden, ihr Ergebnis sagt {@link #gangMeldung}. Falsch, wer nicht zu Fuß ist.
     */
    public boolean gehezu(double ost, double nord) {
        Gehblick g = gehblick();
        if (g == null) return false;
        g.gehezu(ost, nord);
        return true;
    }

    /** Seit FG2 (F327 A): mit dem Rad oder zu Fuß; gilt sofort und für das nächste Absetzen. */
    public void gangRad(boolean rad) {
        gangRad = rad;
        Gehblick g = gehblick();
        if (g != null) g.gangart(rad ? com.dan.physics.gang.Gangart.RAD : com.dan.physics.gang.Gangart.FUSS);
    }

    public boolean gangRad() { return gangRad; }

    /** Seit FG2: das Rad: Tempo auf ebenem Weg (m/s) und Auge über dem Boden (m); gilt sofort. */
    public void gangRadWerte(double tempo, double auge) {
        gangRadTempo = tempo;
        gangAugeRad = auge;
        Gehblick g = gehblick();
        if (g != null) {
            g.geher.radTempo = tempo;
            g.geher.augeRad = auge;
        }
    }

    /** Seit FG2: Reichweiten zum Mitfahren (m): bis zum Bock eines stehenden Pferdebusses, bis zur Rampe eines Schiffs am Anleger. */
    public void gangReichweiten(double bock, double schiff) {
        bockNah = bock;
        schiffNah = schiff;
    }

    /** Näher als so viele Meter an seinem Liegeplatz gilt ein Schiff als dort liegend [G]. */
    private static final double LIEGEPLATZ = 25;

    /**
     * Liegt das Schiff i am Anleger? Es zählt, was im Bild zu sehen ist, nicht allein der Plan (Läufe FG2 bis FG2c): Es ist im
     * Gebiet, steht näher als {@link #LIEGEPLATZ} m an seinem Liegeplatz, und es liegt fest an den Leinen oder sein Lotse
     * meldet die Phase LIEGT. (Am 30.10. lag die Fähre um 13:11 fest am Anleger, seit dem Niedrigwasser, und der Plan nannte
     * bis 13:30 die Phase WEG.) Ohne Lotsen liegt ein Schiff mit {@code fest = anleger} immer.
     */
    private static boolean liegt(Flotte f, int i) {
        Flotte.Schwimmer s = f.schwimmer.get(i);
        if (s.weg) return false;
        double[] l = f.lagen();
        if (16 * i + 13 >= l.length || !(Math.hypot(l[16 * i + 12] - s.angabe.ost, l[16 * i + 13] - s.angabe.nord) <= LIEGEPLATZ)) return false;
        String ph = s.phase();
        if (ph == null) return "anleger".equals(s.angabe.fest);
        return s.fest || ph.startsWith("LIEGT");
    }

    /**
     * Seit FG2 (F328 A, F329 A): was zu Fuß gerade zum Mitfahren in Reichweite ist: ein Pferdebus, der an einem Halt steht
     * und dessen Bock näher als die Reichweite liegt, oder – wer auf einem Anleger steht – eine Fähre oder der
     * Adler-Express, die dort liegen und deren Rampe näher als die Reichweite ist. Null: nichts, oder nicht zu Fuß.
     */
    public Mitfahrt gangReichweite() {
        Gehblick g = gehblick();
        if (g == null || !g.steht) return null;
        double o = g.ost, n = g.nord;
        Kutschen k = kutschen;
        if (k != null)
            for (int i = 0; i < k.gespanne.length; i++) {
                if (!k.sichtbar(i) || !k.steht(i)) continue;
                double[] a = k.gespanne[i].kutschblick();
                if (Math.hypot(a[0] - o, a[1] - n) <= bockNah) return new Mitfahrt("kutsche", i + 1, "Pferdebus " + (i + 1), k.halt(i));
            }
        Flotte f = flotte;
        if (f != null && "Anleger".equals(g.deck))
            for (int i = 0; i < f.schwimmer.size(); i++) {
                Flotte.Schwimmer s = f.schwimmer.get(i);
                String art = s.angabe.art;
                if (!"faehre".equals(art) && !"adlerExpress".equals(art)) continue;
                double[] z = s.angabe.festZahlen;
                if (!"anleger".equals(s.angabe.fest) || z == null || z.length < 2 || !liegt(f, i)) continue;
                if (Math.hypot(z[0] - o, z[1] - n) <= schiffNah)
                    return new Mitfahrt("schiff", i, s.angabe.titel != null && !s.angabe.titel.isBlank() ? s.angabe.titel : s.angabe.name, "Anleger");
            }
        return null;
    }

    /** Seit FG2: die laufende Mitfahrt (über {@link #einsteigen}); null: keine. */
    public Mitfahrt mitfahrt() { return mitfahrt; }

    /**
     * Seit FG2 (F328 A, F329 A): steigt auf den Bock oder geht an Bord dessen, was in Reichweite ist ({@link #gangReichweite}).
     * Null, wenn es gelang; sonst der Grund in Worten. Der Ort des Einstiegs bleibt gemerkt.
     */
    public String einsteigen() {
        Gehblick g = gehblick();
        Mitfahrt m = gangReichweite();
        if (g == null || m == null) return "Nichts zum Mitfahren in Reichweite";
        double[] e = {g.ost, g.nord};
        Ansicht a = new Ansicht("mitfahrt", m.name(), g.ost, g.nord, 0, true, 0, "kutsche".equals(m.art()) ? -4 : -3, 60);
        if ("kutsche".equals(m.art())) a.kutsche = String.valueOf(m.nummer());
        else a.bord = flotte.schwimmer.get(m.nummer()).angabe.name;
        fehler = null;
        Kamera k = bordKamera(a);
        if (k == null || k instanceof Gehblick) return fehler != null ? fehler : "Mitfahren geht hier nicht";
        einstieg = e;
        mitfahrt = m;
        return null;
    }

    /**
     * Seit FG2 (F328 A, F329 A): steigt ab oder geht von Bord, wieder zu Fuß. Vom Bock nur im Stand; man steht dann rechts
     * neben dem Wagen. Vom Schiff nur, wenn es am Anleger liegt; man steht dann, wo man an Bord ging. {@code zurueck}: vom
     * Schiff auch unterwegs, zurück an den Ort des Einstiegs (F329 A: Esc). Null, wenn es gelang; sonst der Grund in Worten.
     */
    public String aussteigen(boolean zurueck) {
        Mitfahrt m = mitfahrt;
        if (m == null) return "Keine Mitfahrt";
        double[] e = einstieg;
        if ("kutsche".equals(m.art())) {
            Kutschen k = kutschen;
            int i = m.nummer() - 1;
            if (k == null || i < 0 || i >= k.gespanne.length) {
                if (e != null) zuFuss(e[0], e[1], Double.NaN, -3, 60);
                return null;
            }
            if (!k.steht(i)) {
                String h = k.halt(i);
                return "Der Pferdebus fährt – absteigen erst am Halt" + (h != null ? " " + h : "") + " (oder eine Ansicht wählen)";
            }
            double[] a = k.gespanne[i].kutschblick();
            zuFuss(a[0] + 2.2 * Math.cos(a[3]), a[1] - 2.2 * Math.sin(a[3]), (Math.toDegrees(a[3]) % 360 + 360) % 360, -3, 60);
            return null;
        }
        Flotte f = flotte;
        boolean da = f != null && m.nummer() < f.schwimmer.size() && liegt(f, m.nummer());
        if (!da && !zurueck) return "Unterwegs geht es nicht von Bord – Esc setzt dich auf den Anleger zurück";
        if (e != null) zuFuss(e[0], e[1], Double.NaN, -3, 60);
        else bordKamera(null);
        return null;
    }

    // ------------------------------------------------------------------ seit K3: die Pferdebusse

    private volatile Kutschen kutschen;
    private volatile com.dan.render.gespann.Gespannbild gespannbild;
    /**
     * Seit L8m (Seegang Werkbuch 128, SF212 A): zum Messen der Kosten – aus: die Gespanne werden nicht gezeichnet (sie fahren
     * weiter), die Ringe des Regens auf dem Wasser fehlen. Vorgabe an; die Anwendung schaltet sie nicht.
     */
    public volatile boolean gespannAn = true, regenRingeAn = true;
    private com.dan.core.gitter.Gelaende.Abfrage kutschenBoden;

    /** Seit K3 (Werkbuch HalligHooge 181): die Pferdebusse des Szenarios (null: keine). */
    public Kutschen kutschen() { return kutschen; }

    /** Seit K3: das Bild der Gespanne (null: keine). */
    public com.dan.render.gespann.Gespannbild gespannbild() { return gespannbild; }

    /** Seit K3: die Pferdebusse eines Szenarios neu; -Dlauf.kutschen=aus: keine. Ohne die Datei der Strecken: keine (mit Fehler). */
    private void kutschenNeu(Szenario s) {
        kutschenWeg();
        if (s == null || s.kutschen == null || "aus".equalsIgnoreCase(System.getProperty("lauf.kutschen", "an"))) return;
        try {
            Kutschen k = new Kutschen(s.kutschen);
            com.dan.physics.gespann.Gespannbau.Netz pf = com.dan.physics.gespann.Gespannbau.pferd(k.koerper, 3, true);
            com.dan.physics.gespann.Gespannbau.Netz wl = com.dan.physics.gespann.Gespannbau.wagen(com.dan.physics.gespann.Gespann.Bauart.lang());
            com.dan.physics.gespann.Gespannbau.Netz wk = com.dan.physics.gespann.Gespannbau.wagen(com.dan.physics.gespann.Gespann.Bauart.kurz());
            com.dan.render.gespann.Gespannbild gb = new com.dan.render.gespann.Gespannbild(g, konto, java.util.List.of(
                    new com.dan.render.gespann.Gespannbild.Teil("Pferd", pf.scheitel, pf.material, pf.knochen),
                    new com.dan.render.gespann.Gespannbild.Teil("Pferdebus lang", wl.scheitel, wl.material, wl.knochen),
                    new com.dan.render.gespann.Gespannbild.Teil("Pferdebus kurz", wk.scheitel, wk.material, wk.knochen)));
            gb.kruemmung = gelaendebild.hoehe.curvatureRadius;
            kutschenBoden = gelaende != null ? gelaende.abfrage() : null;
            kutschen = k;
            gespannbild = gb;
            if (bordAnsicht != null && bordAnsicht.kutsche != null) bordKamera(bordAnsicht);
        } catch (Exception e) {
            fehler = "Kutschen: " + e.getMessage();
            System.out.println("Kutschen: " + e);
        }
    }

    private void kutschenWeg() {
        com.dan.render.gespann.Gespannbild gb = gespannbild;
        kutschen = null;
        gespannbild = null;
        if (gb != null) {
            g.ruhe();
            gb.close();
        }
    }

    /** Seit K3: die Welt der Pferdebusse (Wasser und Boden aus dem Bild, Fähren aus der Flotte). */
    private Kutschen.Umwelt kutschenUmwelt() {
        Flotte f = flotte;
        Kutschen k = kutschen;
        com.dan.core.gitter.Gelaende.Abfrage ga = kutschenBoden;
        com.dan.core.szene.Bruecken br = bruecken;
        return new Kutschen.Umwelt() {
            @Override public boolean nass(double ost, double nord) { return !Double.isNaN(wasserUndSeegang(ost, nord)[0]); }

            @Override public double boden(double ost, double nord) {
                if (ga == null) return 0;
                float h = ga.hoehe(ost, nord, 1);
                double b = Float.isNaN(h) ? 0 : h;
                // seit K5: auf einer Brücke das Deck, nicht der Graben darunter (das DGM1 kennt keine Brücken)
                double d = br != null ? br.deck(ost, nord) : Double.NaN;
                return Double.isNaN(d) ? b : Math.max(b, d);
            }

            @Override public java.util.List<double[]> umlaeufe(double von, double bis) {
                java.util.List<double[]> l = new java.util.ArrayList<>();
                if (f == null || k == null) return l;
                for (int i = 0; i < f.schwimmer.size(); i++) {
                    Flotte.Schwimmer s = f.schwimmer.get(i);
                    if (!k.angabe.faehren.isEmpty() && !k.angabe.faehren.contains(s.angabe.name)) continue;
                    for (double[] u : s.umlaeufe(von, bis)) l.add(new double[] {u[0], u[1], i});
                }
                l.sort((a, b) -> Double.compare(a[0], b[0]));
                return l;
            }

            @Override public boolean faehreDa(int i) { return f != null && i < f.schwimmer.size() && f.schwimmer.get(i).liegtNachPlan(); }

            @Override public boolean wetterGut(int i) { return f != null && i < f.schwimmer.size() && f.schwimmer.get(i).wetterGut(); }
        };
    }

    /** Seit K3: je Bild die Pferdebusse (Schritt oder Plan) und ihre Figuren ans Bild. Prüfungen dürfen es ebenso rufen. */
    public void kutschenBild(double ts, double zeitraffer, double dtUhr) {
        Kutschen k = kutschen;
        com.dan.render.gespann.Gespannbild gb = gespannbild;
        Uhr u = uhr;
        if (k == null || gb == null || u == null) return;
        try {
            k.bild(u.start.toEpochMilli() + 1000 * ts, ts, zeitraffer, dtUhr, kutschenUmwelt());
            kutschenFiguren(k, gb, ts);
            // seit K4 (F302 A): jeder Tritt als Ereignis für den Ton, mit dem Belag in der Art („Huf Asphalt“ …)
            for (double[] x : k.tritte()) tonEreignisse.melde("Huf " + Kutschen.BELAG[(int) x[3]], x[0], x[1], x[2], x[4], ts);
        } catch (RuntimeException e) {
            fehler = "Kutschen: " + e;
        }
    }

    /** Seit S10d (Seegang Werkbuch 122): der Ton am Ufer – Schwappen, Klatschen, Glucksen aus dem Uferband nah am Auge. */
    public final Uferton uferton = new Uferton();
    /** Seit S10d: Ton am Ufer an ({@code -Dlauf.uferton=aus}). */
    public volatile boolean uferTonAn = !"aus".equalsIgnoreCase(System.getProperty("lauf.uferton", "an"));

    /** Seit S10d: je Bild der Ton am Ufer (Prüfungen dürfen es ebenso rufen). */
    public void uferTon(Blick bk, double ts, double zeitraffer) {
        Uferfeld uf = uferfeld;
        Wasserbild wb = wasser;
        if (!uferTonAn || uf == null || wb == null || bk == null) return;
        try {
            uferton.bild(uf.aktiv(), bk.ost, bk.nord, wb.zeit, zeitraffer, new double[] {wb.u10, wb.v10}, tonEreignisse);
        } catch (RuntimeException e) {
            fehler = "Uferton: " + e;
        }
    }

    /** Seit K3: für ein Standbild die Pferdebusse nach dem Plan zur Zeit t. */
    public void kutschenStand(double t) {
        Kutschen k = kutschen;
        com.dan.render.gespann.Gespannbild gb = gespannbild;
        Uhr u = uhr;
        if (k == null || gb == null || u == null) return;
        try {
            // seit K4 (F303 A): laufen die Kutschen gerade Schritt für Schritt, nimmt das Standbild sie, wie sie fahren
            if (!k.laeuft(t)) k.stand(u.start.toEpochMilli() + 1000 * t, kutschenUmwelt());
            kutschenFiguren(k, gb, t);
        } catch (RuntimeException e) {
            fehler = "Kutschen: " + e;
        }
    }

    /**
     * Seit K4 (F303 A): die Stellen der Pferdebusse für die Ausgabe ({@code --gespanne "s1 s2 s3"}, „-“: nicht im Bild);
     * null ohne Kutschen.
     */
    public String kutschenStellen() {
        Kutschen k = kutschen;
        if (k == null) return null;
        StringBuilder b = new StringBuilder();
        for (double x : k.stellen()) b.append(b.isEmpty() ? "" : " ").append(Double.isNaN(x) ? "-" : String.format(java.util.Locale.ROOT, "%.3f", x));
        return b.toString();
    }

    /** Seit K4: die Pferdebusse an die Stellen aus {@link #kutschenStellen} zur Zeit t (Ausgabe vor dem Standbild). */
    public void kutschenSetze(double t, String stellen) {
        Kutschen k = kutschen;
        Uhr u = uhr;
        if (k == null || u == null || stellen == null || stellen.isBlank()) return;
        String[] w = stellen.strip().split("\\s+");
        double[] s = new double[w.length];
        for (int i = 0; i < w.length; i++) s[i] = w[i].equals("-") ? Double.NaN : Double.parseDouble(w[i]);
        k.setze(u.start.toEpochMilli() + 1000 * t, t, s, kutschenUmwelt());
    }

    /** Seit K4 (F302 A): die rollenden Wagen {Ost, Nord, Höhe, Fahrt, Belag, Gespann} je Wagen (wie {@link #maschinen}); leer ohne. */
    public double[] rollen() {
        Kutschen k = kutschen;
        return k == null ? new double[0] : k.rollen();
    }

    /**
     * Seit K4 (Rundgang „Mit dem Pferdebus“): die Abfahrt von Gespann nr (1 …) nach dem Plan vom ersten Halt dieses Namens,
     * als Szenenzeit (s); NaN ohne Kutschen oder Halt.
     */
    public double kutscheAb(int nr, String halt) {
        Kutschen k = kutschen;
        Uhr u = uhr;
        if (k == null || u == null) return Double.NaN;
        double now = u.start.toEpochMilli() + 1000 * u.sekunden();
        double ms = k.abfahrt(nr - 1, halt, now, kutschenUmwelt());
        return Double.isNaN(ms) ? Double.NaN : (ms - u.start.toEpochMilli()) / 1000;
    }

    /** Seit K4: Steht Gespann nr (1 …) an einem Halt dieses Namens? */
    public boolean kutscheSteht(int nr, String halt) {
        Kutschen k = kutschen;
        return k != null && k.stehtAn(nr - 1, halt);
    }

    /** Seit K4: Abstand der Deichselspitze von Gespann nr (1 …) zum Ort (m); NaN, wenn es nicht im Bild ist. */
    public double kutscheAbstand(int nr, double ost, double nord) {
        Kutschen k = kutschen;
        if (k == null || nr < 1 || nr > k.gespanne.length || !k.sichtbar(nr - 1)) return Double.NaN;
        double[] sp = k.gespanne[nr - 1].spitze;
        return Math.hypot(sp[0] - ost, sp[1] - nord);
    }

    private void kutschenFiguren(Kutschen k, com.dan.render.gespann.Gespannbild gb, double ts) {
        Bild bi = bild;
        gb.windOst = bi != null ? bi.windU : 0;
        gb.windNord = bi != null ? bi.windV : 0;
        gb.zeit = ts;
        Object[] f = k.figuren(new int[] {gb.knochen(0), gb.knochen(1), gb.knochen(2)});
        if (f == null) gb.figuren(null, null, null, null);
        else gb.figuren((int[]) f[0], (double[]) f[1], (double[]) f[2], (float[]) f[3]);
    }

    private void flotteWeg() {
        Flotte f = flotte;
        com.dan.render.schwimmer.Schwimmerbild b = schwimmerbild;
        com.dan.render.schwimmer.Lichterbild lb = lichterbild;
        com.dan.render.schwimmer.Gischtbild gb = gischtbild;
        flotte = null;
        schwimmerbild = null;
        lichterbild = null;
        gischtbild = null;
        Stromort so = stromort;
        stromort = null;
        if (so != null) so.close();
        Flaechenwart fw = flaechenwart;
        if (fw != null) { fw.wasserpunkte(null, null); fw.koerpermitte(null); }   // seit S7d4 auch die Körperfläche
        if (f != null) f.close();
        if (b != null || lb != null || gb != null) {
            g.ruhe();
            if (b != null) b.close();
            if (lb != null) lb.close();
            if (gb != null) gb.close();
        }
    }

    /**
     * Seit S7b-2: je Bild die Schwimmer – Lagen für das Bild, Anfrage an die Karte, ein Schritt im eigenen Faden bis ts.
     * zeitraffer wie die Uhr (0 angehalten, rückwärts negativ), dtUhr: Zeit der Uhr seit dem letzten Bild (s). Die
     * Bildschleife ruft es; Prüfungen dürfen es ebenso.
     */
    public void flotteBild(double ts, double zeitraffer, double dtUhr) {
        Flotte f = flotte;
        com.dan.render.schwimmer.Schwimmerbild b = schwimmerbild;
        if (f == null || b == null) return;
        Bild bi = bild;
        double wu = bi != null ? bi.windU : 0, wv = bi != null ? bi.windV : 0;
        Stromort so = stromort;
        hochwasserFuer(f);                                                  // seit S7d2 (live wächst die Reihe)
        double[] lg = f.vorBild(ts, zeitraffer, dtUhr, new Flotte.Umwelt() {
            @Override public double pegel(double ost, double nord) { return spiegel(ost, nord); }

            @Override public double[] wind() { return new double[] {wu, wv}; }

            @Override public double[] strom(double ost, double nord) { return so != null ? so.am(ts, ost, nord) : null; }

            @Override public double hs(double ost, double nord) { return wasserUndSeegang(ost, nord)[1]; }   // seit S7e2: für die Enten

            @Override public double[] auge() { return bi != null && !Double.isNaN(bi.augeOst) ? new double[] {bi.augeOst, bi.augeNord} : null; }   // seit S8b
        });
        b.teile(f.teile());                                                    // seit T1: Bäume und Netz nur beim Fischen
        b.lagen(lg);
        com.dan.render.schwimmer.Lichterbild lb = lichterbild;                 // seit S7e1: die Lichter zu denselben Lagen
        if (lb != null) lb.lichter(f.lichter(ts, lg));
        com.dan.render.schwimmer.Gischtbild gb = gischtbild;                   // seit S8a: die Gischt zur Zeit des Bilds
        if (gb != null) gb.buendel(f.gischt.buendel(ts));
    }
    private volatile Flaechenwart flaechenwart;

    private final Wellenruhe wellenruhe = new Wellenruhe();

    /** Seit Amrum L1: wann die Wellen ruhen (Schalter und Auskunft). */
    public Wellenruhe wellenruhe() { return wellenruhe; }

    /**
     * Seit Amrum L1: vor {@link Flaechenwart#vorBild}, im Faden der Bilder – ruhen die Wellen in diesem Bild ({@link Wellenruhe})? Nie,
     * solange die erste Fläche fehlt, ein Auflauf rechnet, das Wellenstudio ein Fenster hat oder die Kamera an Bord ist.
     */
    public boolean wellenruheVorBild(Blick b, long jetztNs) {
        Flaechenwart fw = wart();
        boolean an = wellenruhe.an;
        wasser.sichtZaehlen = an;
        if (!an) {
            if (fw.ruht()) wellenWach();
            return false;
        }
        Auflauf au = fw.auflauf;
        Kamera ka = bordKam;
        boolean darf = fw.bereit() && (au == null || !au.rechnet()) && !studioAktiv() && (ka == null || ka instanceof Gehblick);
        long grenze = wasser.sichtGenau() ? (long) (Wellenruhe.ANTEIL * breite() * hoehe()) : 0;
        boolean r = wellenruhe.bild(b, jetztNs, wasser.sichtLies(), grenze, darf);
        fw.ruht(r);
        return r;
    }

    /** Seit Amrum L1: die Wellen rechnen im nächsten Bild auf jeden Fall. */
    private void wellenWach() {
        wellenruhe.wecke();
        Flaechenwart fw = wart();
        fw.ruht(false);
        Seegangsflaeche f = fw.flaeche();
        if (f != null) f.bild.ruht = false;
    }

    /** Seit S3d: der Wart der neuen Fläche des Seegangs in der Anwendung (für Prüfungen auch von außen zu führen). */
    public synchronized Flaechenwart wart() {
        if (flaechenwart == null) {
            flaechenwart = new Flaechenwart(g, g.konto("Seegangsfläche", 1L << 30), ordner, this::seegang);
            // seit S6b-2 (Seegang Werkbuch 67): der Auflauf am Blick; -Dlauf.auflauf=aus: keiner
            if (!"aus".equalsIgnoreCase(System.getProperty("lauf.auflauf", "an"))) {
                com.dan.core.gitter.Gelaende.Abfrage ga = gelaende != null ? gelaende.abfrage() : null;   // nur im Faden der Bilder (Auflauf.setze)
                flaechenwart.auflauf = new Auflauf(g, g.konto("Auflauf", 512L << 20), (o, n) -> ga != null ? ga.hoehe(o, n, Auflauf.DX) : Double.NaN, this::spiegel);
                // seit S6c-3 (Seegang Werkbuch 80, SF89 A): der Boden aus Gestalt und Korn des Gebiets; -Dlauf.boden=sand: wie bis S6c-1b
                if (!"sand".equalsIgnoreCase(System.getProperty("lauf.boden", "klassen"))) {
                    try {
                        flaechenwart.auflauf.boden = Bodenkarte.aus(ordner, gelaendebild != null ? gelaendebild.gestalt() : null);
                    } catch (java.io.IOException e) {
                        System.out.println("Auflauf: Boden aus den Klassen nicht lesbar, Sand: " + e.getMessage());
                    }
                }
            }
        }
        return flaechenwart;
    }

    // ------------------------------------------------------------------ Wellenstudio (seit WH1, Werkbuch Wellenstudio 12)

    private volatile Studiofenster studiofenster;
    private com.dan.core.gitter.Gelaende.Abfrage studioBoden;
    /** Szenenzeit des Bilds, für das das Studio seine Lage nimmt (s). */
    private double studioZeit;

    /**
     * Seit WH1 (Werkbuch Wellenstudio 12, WSF29–WSF33 A): das Fenster des Wellenstudios in der Anwendung; beim ersten Aufruf
     * angelegt (aus, bis {@link Studiofenster#an}). Das Steuerhaus stellt es über seine Felder.
     */
    public synchronized Studiofenster studio() {
        if (studiofenster == null) studiofenster = new Studiofenster(g);
        return studiofenster;
    }

    /** Seit WH1: ist ein Fenster des Wellenstudios angelegt und steht sein Rechteck? */
    public boolean studioAktiv() {
        Studiofenster sf = studiofenster;
        return sf != null && sf.aktiv();
    }

    /** Seit WH1: die Lage für das Fenster aus Gelände, Wasser, Seegang, Wind und Schwebstoff der Bühne (Faden der Bilder). */
    private final Studiofenster.Quellen studioQuellen = new Studiofenster.Quellen() {
        @Override public double boden(double ost, double nord) {
            if (studioBoden == null && gelaende != null) studioBoden = gelaende.abfrage();
            com.dan.core.gitter.Gelaende.Abfrage ga = studioBoden;
            if (ga == null) return Double.NaN;
            float h = ga.hoehe(ost, nord, 0.5);
            return Float.isNaN(h) ? Double.NaN : h;
        }

        @Override public double spiegel(double ost, double nord) { return Buehne.this.spiegel(ost, nord); }

        @Override public double[] seegang(double ost, double nord) {
            java.util.List<com.dan.core.szene.Seegangsnetz> l = seegangsnetze();
            double t = studioZeit;
            for (int i = l.size() - 1; i >= 0; i--) {                         // das feinste zuerst
                double[] w = l.get(i).wert(ost, nord, t);
                if (w != null) {
                    double d = Math.hypot(w[2], w[3]);
                    return new double[] {w[0], w[1], d > 0 ? w[2] / d : 0, d > 0 ? w[3] / d : 0};
                }
            }
            return null;
        }

        @Override public double[] wind() { return new double[] {wasser.u10, wasser.v10}; }

        // seit WH1d: wie truebungOrt im Wasser der Anwendung (Netz des Sediments, zum Rand hin und außerhalb die Szene); der
        // Trübungssaum des Uferbands (S10d) fehlt noch
        @Override public double schwebstoff(double ost, double nord) {
            double szene = wasser.optik.schwebstoff;
            Bild bi = bild;
            com.dan.core.szene.Bodennetz bn = bi != null ? bi.boden() : null;
            return bn != null ? bn.truebungAm(ost, nord, studioZeit, szene, com.dan.core.szene.Bodennetz.RAND_ZELLEN) : szene;
        }
    };

    /** Seit WH1: vor dem Bild (Faden der Bilder) – das Fenster des Wellenstudios setzen, Lage, Zeit; der Auflauf ruht solange. */
    private void studioVorBild(Blick bk, double ts, double dtUhr) {
        Studiofenster sf = studiofenster;
        if (sf == null) return;
        studioZeit = ts;
        sf.vorBild(bk, dtUhr, studioQuellen, rahmen.ziel());
        Flaechenwart fw = flaechenwart;
        Auflauf au = fw != null ? fw.auflauf : null;
        if (au != null) au.pause = sf.aktiv();
    }

    /**
     * Seit WH1, ohne Fenster (Prüfungen): ein Schritt des Studios wie in der Bildschleife – setzen, Lage, dann die Schritte
     * des Lösers für {@code dtUhr} in einem eigenen Ablauf (abgeschickt und abgewartet). Gibt die Zeit auf der Uhr des
     * Prozessors für die Schritte (ms).
     */
    public double studioSchritt(Blick blick, double t, double dtUhr) {
        Studiofenster sf = studio();
        Blick b = blick.kopie().groesse(breite, hoehe);
        if (bild != null) bild.zu(t, b.ost, b.nord);
        studioVorBild(b, t, dtUhr);
        long n0 = System.nanoTime();
        Ablauf a = new Ablauf(g, g.grafik);
        sf.laufe(a);
        g.grafik.einmal(c -> a.aufnehmen(c, null));
        return (System.nanoTime() - n0) / 1e6;
    }

    /**
     * Seit S3d (SF37 A): die neue Fläche des Seegangs in der Anwendung an oder aus (Qualität „Seegang“ und Schalter im
     * Steuerhaus); aus zeichnet das Wasser wie vor S3c. Gilt nur in der Bildschleife ({@link #laufen}); Standbilder setzen
     * ihre Fläche selbst ({@link #seegang}).
     */
    public void seegangFlaeche(boolean an) { wart().an(an); }

    public boolean seegangFlaecheAn() { return wart().an(); }

    /** Seit S3d: hat das Szenario Seegang aus einem Archiv (die neue Fläche ist möglich)? */
    public boolean hatSeegangFlaeche() { return wart().moeglich(); }

    /**
     * Seit S3c (Seegang Werkbuch): die Clipmap des Seegangs ({@code render.seegang.Seegangbild}) als Teil des Bilds vor
     * dem Wasser; null nimmt sie weg. Das Wasser zeichnet dann dort ein Netz mit ihrer Verschiebung.
     */
    public void seegang(com.dan.core.gpu.Bildteil t) {
        seegangTeil = t;
        // die Ablage bleibt im Bildziel von Bild zu Bild: ohne Teil darf das Wasser sie nicht mehr finden
        if (t == null && rahmen != null) {
            rahmen.ziel().puffer.remove(com.dan.render.seegang.Seegangbild.NETZ);
            rahmen.ziel().werte.remove(com.dan.render.seegang.Seegangbild.NETZ);
            rahmen.ziel().puffer.remove(Auflauf.BILD);                          // seit S6c-2: ohne Fläche kein Auflauf im Bild
            rahmen.ziel().werte.remove(Auflauf.BILD);
        }
    }

    /** Seit S3c: die Netze des Seegangs aus dem Archiv (grob zuerst, wie lauf.Bild), leer ohne Szenario oder ohne Seegang. */
    public java.util.List<com.dan.core.szene.Seegangsnetz> seegangsnetze() { return bild != null ? bild.seegang() : java.util.List.of(); }

    public boolean hatSalzwiese() { return gelaendebild.hatZonen; }

    /** Seit P13b (F152 A): Zonen der Salzwiese im Bild an oder aus (Muster des Geländes und Halme); aus ist das Bild wie in P12c. */
    public void salzwiese(boolean an) {
        gelaendebild.zonenAn = an;
        if (bewuchs != null) bewuchs.zonenAn = an;
    }

    public boolean salzwieseAn() { return gelaendebild.hatZonen && gelaendebild.zonenAn; }

    /** Seit P12c: das Bildmodul des Bewuchses (für Prüfungen; null ohne). */
    public com.dan.render.bewuchs.Bewuchsbild bewuchsbild() { return bewuchs; }

    /** Seit P12b: Hat das Gebiet eine Gestalt (Karte {@code gestalt/} oder Körper {@code bau/koerper.bin})? */
    public boolean hatGestalt() { return gelaendebild.gestalt() != null || haeuser != null && haeuser.hatKoerper(); }

    /**
     * Seit P12b: Gestalt an oder aus – die Karte im Gelände (Wasser in Gräben und Fethingen, Wege, Deckwerk, Gras) und
     * die Körper (Lahnungen, Buhnen, Anleger). Aus ist das Bild wie in P12a.
     */
    public void gestalt(boolean an) {
        gelaendebild.gestaltAn = an;
        if (haeuser != null) haeuser.koerperAn = an;
    }

    public boolean gestaltAn() { return gelaendebild.gestaltAn && (gelaendebild.gestalt() != null || haeuser != null && haeuser.koerperAn && haeuser.hatKoerper()); }

    /** Seit P12a: das Bildmodul der Häuser (für Prüfungen; null ohne Häuser). */
    public Hausbild hausbild() { return haeuser; }

    /** Messblick an oder aus; aus ist das Bild bitgleich zu dem ohne Messblick. */
    public void messblick(boolean an) {
        if (an) messblick();
        messblickAn = an;
    }

    public boolean messblickAn() { return messblickAn; }

    /** Die Quelle des Messblicks im laufenden Szenario (null: keins); sagt, ob es Strömung und Trübung gibt. */
    public Messquelle messquelle() { return messquelle; }

    /**
     * Die Auflagen des nächsten Bilds zur Szenenzeit t: der Messblick, wenn er an ist und Felder hat; seit W2 danach die
     * Einblendungen, wenn {@code mitEinblendung} und etwas zu zeigen ist (ohne beides bleibt das Bild bitgleich).
     */
    private List<com.dan.core.gpu.Auflage> auflagen(double t, boolean mitEinblendung) {
        Messquelle mq = messquelle;
        com.dan.render.overlay.Einblendung eb = einblendung;
        boolean mitE = mitEinblendung && eb != null && !eb.leer();
        boolean mitM = (messblickAn || schnittAn) && messblick != null && mq != null && mq.zu(t, messblick);
        Studiofenster sf = studiofenster;
        com.dan.render.wellenstudio.Vergleich vg = sf != null ? sf.vergleich() : null;   // seit WH1: das Referenzfoto
        if (!mitM && !mitE && vg == null) return List.of();
        List<com.dan.core.gpu.Auflage> l = new ArrayList<>(3);
        if (vg != null) l.add(vg);
        if (mitM) l.add(messblick);
        if (mitE) l.add(eb);
        return l;
    }

    // ------------------------------------------------------------------ Filmbild (W4)

    private double filmZeit, filmOffen;
    private long filmBilder;
    /**
     * Seit S8e2 (Seegang Werkbuch 104, Befund L6c2: im Video fehlten Seegang, Brandung und Schiffe): die Uhr des Wartes der
     * Seegangsfläche im Film (ns, Filmzeit statt Uhr des Rechners), und ob nach einem Schnitt (Szenario, Ansicht, Sprung)
     * die Fläche erst stehen muss.
     */
    private long filmUhrNs;
    private boolean filmVorlauf;
    /** Seit S8e2: so viele Schritte des Wartes höchstens im Vorlauf nach einem Schnitt [G] (bei 24 je s rund 2 min Filmuhr). */
    public static final int FILM_VORLAUF_MAX = 3000;
    /** Seit S8e2: Auskunft – Schritte und Sekunden (Rechner) des letzten Vorlaufs, Zahl der Vorläufe. */
    public volatile int filmVorlaufSchritte, filmVorlaeufe;
    public volatile double filmVorlaufS;
    /** Seit W4: Liegen die Einblendungen (und der Messblick) auf den Filmbildern? Vorgabe ja (F189 A: im Video wählbar). */
    public volatile boolean filmMitEinblendung = true;

    /**
     * Seit W4 (Werkbuch HalligHooge 121, F200–F205 A): ein Bild wie in der Bildschleife, aber ohne Fenster und mit festem
     * Takt {@code dt} (echte Sekunden des Films). Wie im Fenster: Szenario wechseln, Ansicht, Uhr mit Zeitraffer und Sprung,
     * Kamera, Stände, Auflagen, Rahmen. Wind der Halme und Flugsand laufen auf der Filmzeit, nicht auf der Uhr des Rechners;
     * das Gelände lädt in diesem Faden. Zwei gleiche Folgen geben darum dieselben Bilder (Prüfstein 1).
     * <p>
     * {@code zeichnen = false} rückt nur Uhr und Kamera vor (der Verschluss ist zu); das nächste gezeichnete Bild bekommt
     * die ganze Zeit seit dem letzten als Takt des Rahmens. Nur aus dem Archiv (F205 A): live wirft.
     *
     * @return der Zustand dieses Bilds; die Bildpunkte gibt {@link #filmBytes()}
     */
    public Zustand filmbild(double dt, boolean zeichnen) {
        if (ausgabe == null) throw new IllegalStateException("Buehne mit Fenster: laufen() benutzen");
        Szenario ns = neuesSzenario;
        if (ns != null) {
            neuesSzenario = null;
            fehler = null;
            try {
                oeffne(ns);
            } catch (Throwable e) {
                quelleWeg();
                fehler = ns.name + ": " + e;
            }
            wechselt = neuesSzenario != null;
            filmVorlauf = true;                                                // seit S8e2
        }
        if (bild == null) throw new IllegalStateException("Buehne: kein Szenario" + (fehler != null ? " (" + fehler + ")" : ""));
        if (lauf != null) throw new IllegalStateException("Buehne: Filmbilder nur aus dem Archiv, nicht live (" + szenario.name + ")");
        Ansicht na = neueAnsicht;
        if (na != null) {
            neueAnsicht = null;
            steuerung.setze(na, gelaende, utm, uhr.jetzt());
            bord(na);                                                           // seit S7c
            filmVorlauf = true;                                                // seit S8e2
        }
        Blick bk0 = steuerung.blick().kopie().groesse(breite, hoehe);
        double sp = sprung;
        if (!Double.isNaN(sp)) {
            sprung = Double.NaN;
            uhr.setze(Math.max(tAnfang, Math.min(tEnde, sp)));
            wart().zeitsprung();                                               // seit S8e2: wie im Fenster
            filmVorlauf = true;
            wetterSprung = true;                                               // seit Wetter W6a
        }
        double gewollt = pause ? 0 : raffer;
        uhr.zeitraffer = rueckwaerts ? -gewollt : gewollt;
        double ts = uhr.vor(dt);
        if (ts < tAnfang || ts > tEnde) uhr.setze(ts = Math.max(tAnfang, Math.min(tEnde, ts)));
        filmZeit += dt;
        filmOffen += dt;
        filmUhrNs += Math.round(dt * 1e9);
        // seit S8e2 (Befund L6c2): die Schwimmer vor der Kamera, wie in der Bildschleife (eine Bordkamera sitzt am Rumpf)
        flotteBild(ts, uhr.zeitraffer, dt);
        kliffBild(ts, uhr.zeitraffer, filmZeit);                            // seit Sylt 2 U8c: im Film nach der Uhr des Films
        kutschenBild(ts, uhr.zeitraffer, dt);                               // seit K3
        Blick bk = kameraBlick(bk0, dt, ts);
        bk.groesse(breite, hoehe);
        uferTon(bk, ts, uhr.zeitraffer);                                    // seit S10d: der Ton am Ufer
        Instant jetzt = uhr.bei(ts);
        Zustand z = new Zustand();
        z.blick = bk;
        z.fehler = fehler;
        if (zeichnen) {
            bild.zu(ts, bk.ost, bk.nord);
            bild.blick(bk, (double) breite / Math.max(1, hoehe));
            windAnBewuchs(ts);
            gelaendebild.flugZeit = filmZeit;
            if (bewuchs != null) { bewuchs.windZeit = filmZeit; bewuchs.laubSofort = true; }
            List<com.dan.core.gpu.Auflage> auf = auflagen(ts, filmMitEinblendung);
            // seit S8e2 (Befund L6c2): die Seegangsfläche wie in der Bildschleife, auf der Filmuhr; nach einem Schnitt erst,
            // wenn sie für diesen Blick steht (die Szenenzeit steht so lange, im Film ist das ein langes Bild)
            Flaechenwart fw = wart();
            fw.zeitraffer(uhr.zeitraffer);
            wellenWach();                                                       // seit Amrum L1: im Film rechnen sie immer
            if (filmVorlauf) filmFlaecheVorlauf(fw, bk, ts);
            if (brandung != null) brandung.kammgischt = fw.kammgischt();
            if (brandung != null) brandung.fuesse = fw.fusswellen();
            fw.vorBild(bk, ts, filmUhrNs);
            Ablauf a = new Ablauf(g, g.grafik);
            rahmen.bild(a, bildteile(jetzt, bk), auf, bk, jetzt, ausgabe, Math.max(1e-4, filmOffen));
            g.grafik.einmal(c -> a.aufnehmen(c, null));
            fw.nachBild();
            filmOffen = 0;
            filmBilder++;
        }
        z.szenario = szenario;
        z.live = false;
        z.pause = pause;
        z.rueckwaerts = rueckwaerts;
        z.herkunft = bild.quelle.herkunft();
        z.t = ts;
        z.jetzt = jetzt;
        z.start = uhr.start;
        z.tAnfang = tAnfang;
        z.tEnde = tEnde;
        z.gewollt = gewollt;
        z.gehalten = uhr.zeitraffer;
        z.bilderJeS = dt > 0 ? 1 / dt : 0;
        z.wind = Math.hypot(bild.windU, bild.windV);
        z.windU = bild.windU;
        z.windV = bild.windV;
        Pegelreihe pr = reihe;
        if (pr != null) z.pegel = wasser.etaBild((float) (pr.gitter.x(pr.zelle % pr.gitter.nx) - bk.ost), (float) (bk.nord - pr.gitter.y(pr.zelle / pr.gitter.nx)), null);
        z.bilder = filmBilder;
        zustand = z;
        return z;
    }

    /**
     * Seit S8e2: nach einem Schnitt im Film den Wart führen, bis die Seegangsfläche für diesen Blick steht (gebaut, eingeblendet,
     * kein Bau mehr), höchstens {@link #FILM_VORLAUF_MAX} Schritte. Die Szenenzeit steht; die Filmuhr des Wartes läuft je
     * Schritt 1/24 s weiter (Ruhe, Überblenden). Je Schritt darf der Bau ein Stück rechnen; der Faden wartet, bis er es hat.
     */
    private void filmFlaecheVorlauf(Flaechenwart fw, Blick bk, double ts) {
        filmVorlauf = false;
        if (!fw.an() || !fw.moeglich()) return;
        long t0 = System.nanoTime();
        int i = 0;
        for (; i < FILM_VORLAUF_MAX; i++) {
            if (i > 2 && fw.steht(bk, ts)) break;
            fw.vorBild(bk, ts, filmUhrNs);
            filmUhrNs += 1_000_000_000L / 24;
            fw.nachBild();
            fw.warteStueck(200);
        }
        filmVorlaufSchritte = i;
        filmVorlaufS = (System.nanoTime() - t0) / 1e9;
        filmVorlaeufe++;
    }

    /** Seit W4: Filmzeit (s) seit dem Öffnen der Bühne, Summe der {@code dt} von {@link #filmbild}. */
    public double filmZeit() { return filmZeit; }

    /** Seit W4: die Bildpunkte des letzten gezeichneten Bilds, RGBA8 sRGB, zeilenweise von oben (wartet). */
    /** Seit S7c: das zuletzt gezeichnete Bild ohne Fenster ({@link #bildzeiten}, {@link #standbild}): RGBA (0 … 1), von oben. */
    public float[] letztesBild() {
        if (ausgabe == null) throw new IllegalStateException("Buehne mit Fenster");
        return ausgabe.lies();
    }

    public byte[] filmBytes() {
        if (ausgabe == null) throw new IllegalStateException("Buehne mit Fenster");
        java.nio.ByteBuffer r = ausgabe.roh();
        byte[] b = new byte[r.remaining()];
        r.get(b);
        return b;
    }

    /** Seit W4: belegter Speicher auf der Karte jetzt und höchstens (Bytes), aus dem Konto. */
    public long[] speicher() { return new long[] {konto.belegt(), konto.spitze()}; }

    // ------------------------------------------------------------------ Analyse (W5)

    /**
     * Seit W5 (Werkbuch HalligHooge 126, F209 A): eine Sonde an einem Ort über alle Stände der Quelle des offenen
     * Szenarios; seit W5b aus dem Archiv über eine eigene Quelle, so wartet die Bildschleife nicht.
     */
    public Sonde sonde(String name, double ost, double nord) {
        Bild bi = bild;
        Szenario s = szenario;
        if (bi == null || uhr == null) throw new IllegalStateException("Buehne: kein Szenario");
        // seit W5b (F216 A): aus dem Archiv über eine eigene Quelle; die laufende (Sperre, gehaltene Sätze) gehört dem Bild
        if (s != null && s.archiv != null) {
            try {
                return Sonde.ausArchiv(s, gebiet, name, ost, nord);
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("Sonde: " + e.getMessage(), e);
            }
        }
        return Sonde.aus(bi.quelle, uhr.start, gebiet, name, ost, nord);
    }

    private final float[] bildMs = new float[4096];
    private final long[] bildNs = new long[4096];
    private int bildK;

    /** Seit W5: merkt die Dauer eines Bilds der Bildschleife (ms) für {@link #bildzeitVerlauf} (öffentlich für Prüfungen). */
    public void bildzeitMerken(long jetztNs, float ms) {
        synchronized (bildMs) {
            int k = bildK++ & 4095;
            bildMs[k] = ms;
            bildNs[k] = jetztNs;
        }
    }

    /** Seit W5: die Dauern der Bilder der letzten {@code sekunden} (ms, älteste zuerst). */
    public float[] bildzeitVerlauf(double sekunden) {
        synchronized (bildMs) {
            long grenze = System.nanoTime() - (long) (sekunden * 1e9);
            int n = Math.min(bildK, 4096), m = 0;
            float[] r = new float[n];
            for (int i = bildK - n; i < bildK; i++) {
                int k = i & 4095;
                if (bildNs[k] >= grenze) r[m++] = bildMs[k];
            }
            return java.util.Arrays.copyOf(r, m);
        }
    }

    /** Seit W5: das gleitende Mittel jedes Abschnitts der Stoppuhr im Fenster (ms), teuerste zuerst; leer ohne Fenster. */
    public java.util.LinkedHashMap<String, Double> fensterAbschnitte() {
        java.util.LinkedHashMap<String, Double> r = new java.util.LinkedHashMap<>();
        if (stoppuhr == null) return r;
        List<String> ab = stoppuhr.abschnitte();
        ab.sort((x, y) -> Double.compare(stoppuhr.ms(y), stoppuhr.ms(x)));
        for (String a : ab) r.put(a, stoppuhr.ms(a));
        return r;
    }

    // ------------------------------------------------------------------ lange Bilder (W3b)

    /** Seit W3b (Werkbuch HalligHooge 118, A47): ab dieser Dauer (s) meldet die Bildschleife ein Bild als lang. */
    public static final double LANG = 0.5;
    private volatile String langesBild;
    private volatile double langesBildS;

    /**
     * Seit Sylt U5b-2 (Sylt Werkbuch 2, Einbrüche der Bildrate): Bilder ab dieser Dauer (ms) meldet die Bildschleife in der
     * Ausgabe mit ihren Teilen, dem Stand des Flächenwarts und den längsten Abschnitten der Stoppuhr
     * ({@code -Dlauf.bildprotokoll=ms}; 0, die Vorgabe: aus), höchstens {@link #BILDPROTOKOLL_JE_S} Zeilen je Sekunde.
     */
    public static final double BILDPROTOKOLL_MS = Double.parseDouble(System.getProperty("lauf.bildprotokoll", "0"));
    public static final int BILDPROTOKOLL_JE_S = 3;
    private long protokollSekunde;
    private int protokollZeilen, protokollMehr;

    /**
     * Seit Sylt U5b-2 ({@code -Dseegang.protokoll=an}): 20 s nach dem Einsetzen einer Fläche einmal die Höhen der Karte
     * ({@link Flaechenwart#hoehen}) und daneben die Scheitel des Netzes, wie {@code netz.comp} sie zuletzt gerechnet hat: je
     * Stufe 4σ, Kamm und Tal der Welle am Scheitel (m, nach Auflauf und Tiefe), der mittlere Faktor der Tiefe und der Anteil
     * nasser Scheitel. Zeigt, ob die Wellen der Fläche im Netz ankommen.
     */
    private int netzZaehlBild;

    private void netzProtokoll(Blick b, long n) {
        // drei Bilder nach den Höhen: die Zähler je Bildpunkt (Wasserbild.zaehlung) – zeichnet das Netz oder der alte Weg?
        if (netzZaehlBild > 0 && --netzZaehlBild == 0 && wasser != null) {
            try {
                long[] r = wasser.zaehlung();
                wasser.zaehlen = false;
                if (r != null) System.out.println(String.format(Locale.GERMAN, "Seegangsfläche: Zähler eines Bilds: Netz %d Bildpunkte bis zur Optik (%d Aufrufe in netz.frag, %d mit Fuß, %d Bildpunkte mit B47); alter Weg %d Bildpunkte bis zur Optik (%d Aufrufe, %d im Netz nach der Suche verworfen)",
                        r[0], r[4], r[5], r[8], r[11], r[10], r[9]));
            } catch (RuntimeException e) { System.out.println("Seegangsfläche: Zähler nicht lesbar: " + e); }
        }
        String s = wart().hoehen(b, n);
        if (s == null) return;
        if (wasser != null) { wasser.zaehlen = true; netzZaehlBild = 3; }
        System.out.println("Seegangsfläche: " + s);
        try {
            com.dan.core.gpu.Puffer sc = wasser != null ? wasser.scheitel() : null;
            int st = Seegangsflaeche.STUFEN, nn = Seegangsflaeche.N;
            if (sc == null || sc.groesse < 32L * st * nn * nn) { System.out.println("Seegangsfläche: Netz: keine Scheitel"); return; }
            float[] f = sc.floats(8 * st * nn * nn);
            StringBuilder sb = new StringBuilder("Seegangsfläche: Scheitel des Netzes; je Stufe 4σ Welle (Kamm, Tal) in m, Faktor der Tiefe, Anteil nass:");
            for (int l = 0; l < st; l++) {
                double su = 0, q = 0, mx = -1e9, mn = 1e9, tief = 0, hy = 0, hq = 0;
                int nass = 0;
                for (int i = 0; i < nn * nn; i++) {
                    int o = 8 * (l * nn * nn + i);
                    double e = f[o + 6], w = f[o + 7], qt = Math.floor(0.5 * w + 1e-3);
                    su += e; q += e * e; mx = Math.max(mx, e); mn = Math.min(mn, e);
                    hy += f[o + 1]; hq += (double) f[o + 1] * f[o + 1];
                    tief += qt / 1000;
                    if (w - 2 * qt > 0.75) nass++;
                }
                double m = su / (nn * nn);
                double my = hy / (nn * nn);
                sb.append(String.format(Locale.GERMAN, "  %d: %.2f (%+.2f, %+.2f) %.2f %.0f %%, Höhe zum Auge %.2f ± %.2f", l, 4 * Math.sqrt(Math.max(0, q / (nn * nn) - m * m)), mx, mn, tief / (nn * nn), 100.0 * nass / (nn * nn),
                        my, Math.sqrt(Math.max(0, hq / (nn * nn) - my * my))));
            }
            System.out.println(sb);
        } catch (RuntimeException e) { System.out.println("Seegangsfläche: Netz nicht lesbar: " + e); }
    }

    private void bildProtokoll(long n, long nZu, long nAuf, long nWart, long nKarte, long nEnde, long gc0) {
        double ms = (nEnde - n) / 1e6;
        if (ms < BILDPROTOKOLL_MS) return;
        long sek = nEnde / 1_000_000_000L;
        if (sek != protokollSekunde) {
            if (protokollMehr > 0) System.out.println("Bühne:  … und " + protokollMehr + " weitere lange Bilder in derselben Sekunde");
            protokollSekunde = sek;
            protokollZeilen = 0;
            protokollMehr = 0;
        }
        if (protokollZeilen >= BILDPROTOKOLL_JE_S) { protokollMehr++; return; }
        protokollZeilen++;
        StringBuilder sb = new StringBuilder(String.format(java.util.Locale.GERMAN,
                "Bühne:  [%7.1f s] Bild %.0f ms: vorher %.0f, zu %.0f (%s), Auflagen %.0f, Wart %.0f, Karte %.0f, Speicherbereinigung %d ms",
                java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime() / 1e3, ms, (nZu - n) / 1e6, (nAuf - nZu) / 1e6,
                bild != null ? Bild.teileText(bild.zuTeile) : "–", (nWart - nAuf) / 1e6, (nKarte - nWart) / 1e6, (nEnde - nKarte) / 1e6, gcMs() - gc0));
        Flaechenwart fw = flaechenwart;
        if (fw != null) sb.append("; Wart: ").append(fw.stand());
        Auflauf au = fw != null ? fw.auflauf : null;
        if (au != null && nKarte - nWart > 20_000_000L)
            sb.append("; Auflauf: ").append(au.aktiv() ? String.format(java.util.Locale.GERMAN, "aktiv, Spiegel am Rand %+.2f m NHN, Ruhewasser %+.2f m NHN", au.wasserstand(), au.lage()[4]) : au.bericht);
        if (stoppuhr != null) {
            List<String> ab = stoppuhr.abschnitte();
            double summe = 0;
            for (String a : ab) summe += stoppuhr.letzte(a);
            ab.sort((x, y) -> Double.compare(stoppuhr.letzte(y), stoppuhr.letzte(x)));
            sb.append(String.format(java.util.Locale.GERMAN, "; Stoppuhr der Karte zuletzt %.0f ms: ", summe));
            for (int i = 0; i < Math.min(6, ab.size()); i++)
                sb.append(i > 0 ? ", " : "").append(ab.get(i)).append(String.format(java.util.Locale.GERMAN, " %.1f", stoppuhr.letzte(ab.get(i))));
        }
        System.out.println(sb);
    }
    private int gpuNach = -1;
    private String langText;

    /**
     * Ein Bild, das länger als {@link #LANG} dauerte, mit seinen Teilen: vorher (Szenario, Steuerung, Uhr, Kamera), zu (die
     * Stände des Bilds, aufgeteilt nach {@link Bild#ZU_TEILE}), Auflagen und Karte (Aufnehmen und Abschicken, Warten auf
     * die Fläche); vier Bilder später dazu die längsten Abschnitte der Stoppuhr. Steht auch in der Ausgabe. null: keins.
     */
    public String langesBild() { return langesBild; }

    /** Dauer (s) des längsten Bilds der Bildschleife bisher. */
    public double laengstesBild() { return langesBildS; }

    private volatile com.dan.core.archiv.Archiv.Messung zuLesen;
    /** Seit W5c: so viele Sekunden Echtzeit liest der Vorleser voraus (beim Zeitraffer des Bilds). */
    public static final double VORLESEN_S = 60;
    private double tGezeigt = Double.NaN, datenGewartet, datenGewartetSumme;
    private long wartetSeitNs;
    private int datenWarteZahl;
    private long gcBild;
    private static final List<java.lang.management.GarbageCollectorMXBean> GC = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans();

    /** Seit W5b: Zeit der anhaltenden Speicherbereinigungen seit Start (ms). */
    static long gcMs() {
        long s = 0;
        // ohne „G1 Concurrent GC“: dessen Zeit läuft neben den Fäden und hält kein Bild an
        for (java.lang.management.GarbageCollectorMXBean b : GC) if (!b.getName().contains("Concurrent")) s += Math.max(0, b.getCollectionTime());
        return s;
    }

    private void langesBild(long n, long nZu, long nAuf, long nKarte, long nEnde, double ts) {
        if (gpuNach >= 0 && --gpuNach < 0) {
            List<String> ab = stoppuhr.abschnitte();
            ab.sort((x, y) -> Double.compare(stoppuhr.letzte(y), stoppuhr.letzte(x)));
            StringBuilder sb = new StringBuilder(langText).append("; Karte danach: ");
            for (int i = 0; i < Math.min(4, ab.size()); i++)
                sb.append(i > 0 ? ", " : "").append(ab.get(i)).append(String.format(java.util.Locale.GERMAN, " %.2f ms", stoppuhr.letzte(ab.get(i))));
            langesBild = sb.toString();
            System.out.println("Bühne:   " + langesBild);
        }
        double ganz = (nEnde - n) / 1e9;
        langesBildS = Math.max(langesBildS, ganz);
        if (ganz < LANG) return;
        langText = String.format(java.util.Locale.GERMAN, "langes Bild %.2f s bei %s: vorher %.3f s, zu %.3f s (%s), Auflagen %.3f s, Karte %.3f s",
                ganz, uhr != null ? uhr.bei(ts) : "?", (nZu - n) / 1e9, (nAuf - nZu) / 1e9, Bild.teileText(bild.zuTeile), (nKarte - nAuf) / 1e9, (nEnde - nKarte) / 1e9);
        // seit W5b (A47, F220 A): woran zu hing – Lesen aus den Dateien, Warten auf die Sperren, Speicherbereinigung
        com.dan.core.archiv.Archiv.Messung m = zuLesen;
        if (m != null && (nAuf - nZu) >= 0.1e9) langText += "; in zu: " + m;
        langText += String.format(java.util.Locale.GERMAN, "; Speicherbereinigung im Bild %.2f s", gcBild / 1e3);
        langesBild = langText;
        System.out.println("Bühne: " + langText);
        gpuNach = Stoppuhr.RUNDEN;
    }

    /** Seit W3b: die Teile des längsten {@code zu} seit dem letzten Aufruf als Text (für Prüfungen ohne Fenster); setzt zurück. */
    public String zuMessung() {
        if (bild == null) return "kein Bild";
        double[] g = bild.zuGroesst.clone();
        bild.zuGroesstWeg();
        return String.format(java.util.Locale.GERMAN, "%.3f s: %s", g[6], Bild.teileText(g));
    }

    /** Seit W3b: Zeit des Abschnitts der Stoppuhr im Fenster im letzten gelesenen Bild (ms); NaN ohne Fenster oder Abschnitt. */
    public double fensterAbschnitt(String name) {
        if (stoppuhr == null || !stoppuhr.abschnitte().contains(name)) return Double.NaN;
        return stoppuhr.letzte(name);
    }

    // ------------------------------------------------------------------ Kamera (W3)

    private volatile Kamera kamera;
    /**
     * Seit S8e (Befund L6c: im Video blieb die Regie mit der Ansicht an Bord stehen – die Bordkamera ersetzte den Regisseur,
     * der selbst die Kamera der Bühne ist): Bordkamera und Schwimmerblick sitzen in einem eigenen Platz hinter der Kamera.
     * Erst gilt der Blick der Kamera (Regisseur, Fahrt), dann setzt die Kamera an Bord ihn an den Rumpf.
     */
    private volatile Kamera bordKam;

    /** Seit S8e: die Kamera an Bord (Bordkamera oder Schwimmerblick; null: keine). */
    public Kamera bordKamera() { return bordKam; }

    /**
     * Seit W3 (Werkbuch HalligHooge 116, F192 A): eine Quelle für den Blick, die die Bildschleife je Bild fragt; null:
     * Maus und Tasten wie bisher. Ohne Quelle ist das Bild unverändert.
     */
    public void kamera(Kamera k) { kamera = k; }

    public Kamera kamera() { return kamera; }

    private Blick kameraBlick(Blick jetzt, double dt, double ts) {
        Kamera k = kamera, bk = bordKam;
        if (k == null && bk == null) return jetzt;
        Blick b = null;
        try {
            if (k != null) b = k.weiter(dt, ts, jetzt.kopie());
        } catch (RuntimeException e) {
            kamera = null;
            fehler = "Kamera: " + e;
        }
        try {                                                               // seit S8e: an Bord nach der Kamera
            if (bk != null) {
                if (bk instanceof Gehblick gb) {                             // seit FG3: Pferdebusse als Hindernis, die Zeit für die Tritte
                    gb.welt.hindernisse = gangHindernisse();
                    gangTonZeit = ts;
                }
                Blick c = bk.weiter(dt, ts, (b != null ? b : jetzt).kopie());
                if (c != null) b = c;
                if (bk instanceof Gehblick gb) {                             // seit FG1: Meldung holen; ohne Platz zum Stehen weg
                    String m = gb.meldung;
                    if (m != null) {
                        gb.meldung = null;
                        gangMeldung = m;
                    }
                    if (gb.gescheitert() && bordKam == bk) bordKam = null;
                }
                Mitfahrt mf = mitfahrt;                                      // seit FG2: das Schiff verlässt das Gebiet: zurück
                Flotte fl = flotte;
                if (mf != null && "schiff".equals(mf.art()) && fl != null && mf.nummer() < fl.schwimmer.size() && fl.schwimmer.get(mf.nummer()).weg) {
                    aussteigen(true);
                    gangMeldung = mf.name() + " hat das Gebiet verlassen – zurück auf dem Anleger";
                }
                Kutschen kk = kutschen;                                      // … oder der Pferdebus ist im Stall
                if (mf != null && "kutsche".equals(mf.art()) && (kk == null || mf.nummer() > kk.gespanne.length || !kk.sichtbar(mf.nummer() - 1))) {
                    double[] e = einstieg;
                    if (e != null) zuFuss(e[0], e[1], Double.NaN, -3, 60);
                    else bordKamera(null);
                    gangMeldung = mf.name() + " ist im Stall – zurück am Einstieg";
                }
            }
        } catch (RuntimeException e) {
            bordKam = null;
            fehler = "Kamera an Bord: " + e;
        }
        if (b == null) return jetzt;
        steuerung.setze(b.ost, b.nord, b.hoehe, b.richtung, b.neigung, b.bildwinkel);
        Blick r = b.kopie();
        r.breite = jetzt.breite;
        r.hoehe_px = jetzt.hoehe_px;
        return r;
    }

    // ------------------------------------------------------------------ Einblendungen (W2)

    /**
     * Seit W2: die Einblendungen (beim ersten Aufruf angelegt, mit der Krümmung des Geländes). Kacheln dazu und weg darf
     * jeder Faden; gezeichnet wird im Fenster und in {@link #bildzeiten}, nie im Foto oder Standbild.
     */
    public synchronized com.dan.render.overlay.Einblendung einblendung() {
        if (einblendung == null) {
            einblendung = halte(new com.dan.render.overlay.Einblendung(g, konto));
            einblendung.kruemmung = gelaendebild.hoehe.curvatureRadius;
        }
        return einblendung;
    }

    /**
     * Seit W2, für Prüfungen: ein Standbild wie {@link #standbild(Blick, double)}, mit {@code mitEinblendung} samt den
     * Einblendungen.
     */
    public float[] standbild(Blick blick, double t, boolean mitEinblendung) {
        this.mitEinblendung = mitEinblendung;
        try {
            return standbild(blick, t);
        } finally {
            this.mitEinblendung = false;
        }
    }

    private volatile boolean mitEinblendung;

    /**
     * Seit W2: der Wasserstand des letzten Bilds auf einem Raster nx × ny über dem Rechteck (UTM; Mitten der Zellen,
     * Zeilen von Süd nach Nord): η (m NHN), NaN, wo trocken oder außerhalb der Netze. Für die Minikarte (F188 A).
     */
    public float[] wasserRaster(double ost0, double nord0, double ost1, double nord1, int nx, int ny) {
        float[] r = new float[nx * ny];
        com.dan.core.szene.Spiegelbild sb = wasser.spiegelbild();
        if (sb == null) {
            java.util.Arrays.fill(r, Float.NaN);
            return r;
        }
        double dx = (ost1 - ost0) / nx, dy = (nord1 - nord0) / ny;
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                float e = sb.etaBildUtm(ost0 + (i + 0.5) * dx, nord0 + (j + 0.5) * dy, null);
                r[i + nx * j] = e < -1e29f ? Float.NaN : e;
            }
        return r;
    }

    /**
     * Seit W2: Anteil der Zellen mit Wasser (Tiefe über 5 cm, wie im Bild) im Gitter der Nässe im Rechteck (UTM);
     * NaN ohne Szenario oder Zelle. Bezug für die Minikarte (Prüfstein 6).
     */
    public double nassAnteil(double ost0, double nord0, double ost1, double nord1) {
        Bild bi = bild;
        return bi == null ? Double.NaN : bi.nassAnteil(ost0, nord0, ost1, nord1);
    }

    /** Seit W2: das Rechteck des Gitters der Nässe (Ost, Nord, Ost, Nord; null ohne Szenario). */
    public double[] nassGebiet() {
        Bild bi = bild;
        Gitter gi = bi == null ? null : bi.nassGitter();
        return gi == null ? null : new double[] {gi.x0, gi.y0, gi.x0 + gi.nx * gi.dx, gi.y0 + gi.ny * gi.dy};
    }

    /** Seit W2, für die Legende: Geschwindigkeit am Ende der Farbleiter des Messblicks (m/s; NaN ohne Messblick). */
    public double messLeiter() {
        com.dan.render.analysis.Messblick m = messblick;
        return m == null ? Double.NaN : m.vLeiter;
    }

    /** Seit W2, für die Legende: Art der Isolinien (0 Wasserstand, 1 Tiefe, 2 Trübung; −1 ohne Messblick) und ihre Stufen. */
    public int messArt() {
        com.dan.render.analysis.Messblick m = messblick;
        return m == null ? -1 : m.art.ordinal();
    }

    /** Die Stufen der Isolinien (Kopie; null ohne). */
    public double[] messStufen() {
        com.dan.render.analysis.Messblick m = messblick;
        double[] s = m == null ? null : m.stufen;
        return s == null ? null : s.clone();
    }

    /** Zeiten von n Bildern: je Bild die Uhr des Prozessors (abgeschickt und abgewartet) und die Summe der Abschnitte des Messblicks auf der Karte (ms), je sortiert; dazu die Mittel je Abschnitt des Messblicks und (seit P12a) der Häuser. */
    public record Bildzeiten(double[] wand, double[] messblick, double[] karte, java.util.Map<String, Double> abschnitte) { }

    /**
     * Ohne Fenster, zur Prüfung der Kosten: zeichnet n Bilder zur Zeit t, jedes einzeln abgeschickt und abgewartet, mit
     * Zeitstempeln der Karte je Durchgang. {@code karte} ist die Summe aller Durchgänge je Bild: so lange braucht die Karte
     * für ein Bild, wenn der Prozessor sie nicht warten lässt (in der Anwendung sind zwei Bilder zugleich unterwegs).
     */
    public Bildzeiten bildzeiten(Blick blick, double t, int n) { return bildzeiten(blick, t, n, false); }

    /**
     * Seit S9b (Seegang Werkbuch 107): die Zeit je Bild für die Belichtung in {@link #bildzeiten} (s); 0 hält die Belichtung
     * fest (Vergleich zweier Bilder, Prüfstein 45/46). Vorgabe 1/60 wie bisher.
     */
    public volatile double bildzeitenDt = 1.0 / 60;

    /** Wie {@link #bildzeiten(Blick, double, int)}; mit {@code alle} (seit P13d) das Mittel jedes Abschnitts in {@code abschnitte}. */
    public Bildzeiten bildzeiten(Blick blick, double t, int n, boolean alle) {
        if (ausgabe == null) throw new IllegalStateException("Buehne mit Fenster: laufen() benutzen");
        Blick b = blick.kopie().groesse(breite, hoehe);
        Instant zeit = uhr.start.plusMillis(Math.round(t * 1000));
        double[] ms = new double[n], mb = new double[n], ka = new double[n];
        java.util.Map<String, Double> summe = new java.util.TreeMap<>();
        for (int i = 0; i < n; i++)
            try (Stoppuhr su = new Stoppuhr(g, g.grafik, 64)) {         // je Bild eine eigene: nur dessen Abschnitte zählen
                bild.zu(t, b.ost, b.nord);
                bild.blick(b, (double) breite / Math.max(1, hoehe));
                windAnBewuchs(t);
                List<com.dan.core.gpu.Auflage> auf = auflagen(t, true);
                long n0 = System.nanoTime();
                Ablauf a = new Ablauf(g, g.grafik);
                rahmen.bild(a, bildteile(zeit, b), auf, b, zeit, ausgabe, bildzeitenDt);
                g.grafik.einmal(c -> {
                    su.runde(c);
                    a.aufnehmen(c, su);
                });
                ms[i] = (System.nanoTime() - n0) / 1e6;
                su.sammle(true);
                for (String name : su.abschnitte()) ka[i] += su.letzte(name);
                for (String name : su.abschnitte())
                    if (name.startsWith("Messblick")) {
                        double x = su.letzte(name);
                        mb[i] += x;
                        summe.merge(name, x / n, Double::sum);
                    } else if (alle || name.startsWith("Häuser") || name.startsWith("Gelände") || name.startsWith("Bewuchs"))   // seit P12a, P12b, P12c; alle seit P13d
                        summe.merge(name, su.letzte(name) / n, Double::sum);
            }
        java.util.Arrays.sort(ms);
        java.util.Arrays.sort(mb);
        java.util.Arrays.sort(ka);
        return new Bildzeiten(ms, mb, ka, summe);
    }

    /** Die Stände im Bild (null: kein Szenario); seit P10b für die Prüfung der Kimmung. */
    public Bild bild() { return bild; }

    /** Wasserstand im Bild an einem Ort (m NHN; NaN: trocken), mit dem Blick b als Bezug. */
    public float wasserstand(Blick b, double ost, double nord) { return wasser.etaBild((float) (ost - b.ost), (float) (b.nord - nord), null); }

    /** Das feinste Gitter in UTM des Gebiets: für Länge und Breite eines Orts ({@link Ansicht#setze}). */
    public Gitter utm() { return utm; }

    /** Die Uhr der Quelle (null: kein Szenario); die Bühne führt sie. */
    public Uhr uhr() { return uhr; }

    // ------------------------------------------------------------------ Schluss

    private void schliesseTeile() {
        for (int i = teile.size() - 1; i >= 0; i--) {
            try {
                teile.get(i).close();
            } catch (Exception e) {
                System.err.println("Buehne: " + e);
            }
        }
        teile.clear();
    }

    @Override public void close() {
        ende = true;
        Foto f = foto;
        if (f != null) f.abbrechen();
        Flaechenwart fw = flaechenwart;
        if (fw != null) fw.close();
        Studiofenster sf = studiofenster;                                   // seit WH1
        if (sf != null) sf.close();
        if (g != null) {
            quelleWeg();
            g.ruhe();
        }
        schliesseTeile();
    }
}
