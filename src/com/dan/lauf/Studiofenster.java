package com.dan.lauf;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.raum.Blick;
import com.dan.physics.boussinesq.gpu.Loeser;
import com.dan.render.wellenstudio.Ort;
import com.dan.render.wellenstudio.Vergleich;
import java.util.Locale;

/**
 * Das Wellenstudio als Fenster in der Anwendung (Werkbuch Wellenstudio 11 und 12, WH1–WH3; WSF29–WSF33 A): Wo man aufs
 * Wasser sieht, rechnet der Boussinesq-Löser ({@link Wellenstudio}, eingebettet) ein Rechteck am Ufer mit dem Boden der
 * Anwendung und der Lage des Szenarios zur Szenenzeit. Im Rechteck zeichnet das Studio Wasser, Walze, Lippe, Schaum und
 * Gischt; Gelände, Häuser, Himmel und Wetter kommen von der Anwendung, außerhalb läuft ihr Seegang weiter.
 * <ul>
 * <li><b>Lage</b> ({@link #vorBild}, im Faden der Bilder): wie der Auflauf ({@link Auflauf}) längs der Blickrichtung die erste
 * Wasserlinie (Auge an Land), die erste Uferlinie voraus (Auge im Wasser) oder hinter dem Auge; landwärts steht +ξ, die
 * Richtung aus dem Gefälle des Bodens ± {@link #GEFAELLE_M}, sonst aus dem Blick. Das Ufer liegt bei {@link #UFER_ANTEIL} der
 * Länge quer, mitten längs. Ohne Ufer im Blick (offenes Wasser) liegt das Rechteck mittig vor dem Auge, +ξ in die Richtung des
 * Seegangs, mit einem Schwamm am landseitigen Rand. Neu gesetzt wird, wenn der Ort im Blick das innere Feld verlässt
 * ({@link #INNEN}), höchstens alle {@link #NEU_S} s, nie wenn {@link #verankert}.</li>
 * <li><b>Lage des Szenarios</b> alle {@link #LAGE_S} s: Hs, Tp und Richtung des Seegangs (oder der Windsee) am seeseitigen
 * Rand, Wasserstand dort, Wind am Auge, Schwebstoff der Szene. {@link #eigeneWerte} nimmt die Regler statt des Szenarios;
 * der {@link #aufschlag} gilt immer. Ein neuer Wasserstand hebt das Wasser im Löser mit ({@link Loeser#wasserstandHeben}),
 * ein anderes Spektrum setzt am Rand neu an ({@link Wellenstudio#seegang}).</li>
 * <li><b>Zeit:</b> Der Löser rechnet in Echtzeit, auch wenn die Szene rafft oder steht ({@link #laufe}, je Bild höchstens
 * {@link Loeser#SCHRITTE_MAX} Schritte; was darüber liegt, fällt weg und zählt in {@link #verpasst}).</li>
 * <li><b>Bild:</b> drei Bildteile – {@link #ablage} vor dem Gelände (legt das Fenster für Gelände, Wasser und Brandung der
 * Anwendung ab: {@link Auflauf#BILD} im Aufbau des Auflaufs mit h = 0, also kein Wasser der Anwendung im Rechteck, dafür
 * nasser Sand und Spülsaum aus dem Löser; {@link #FENSTER} für die Brandung), {@link #wasser} nach dem Gelände, {@link #gischt}
 * nach dem Wasser der Anwendung (die Tropfen schreiben keine Tiefe).</li>
 * <li><b>Werte je Ort</b> (Walze, Schaumhalt, weiße Brandung) nach der Iribarren-Zahl am Ufer: flach wie der gerade Strand
 * des Studios, steil wie der steile [G].</li>
 * </ul>
 */
public final class Studiofenster implements AutoCloseable {
    public static final String VERSION = "0.2";
    /** Schlüssel der Ablage (wie der Auflauf; solange das Fenster steht, ruht der Auflauf). */
    public static final String BILD = Auflauf.BILD;
    /** Schlüssel des Rechtecks für die Brandung der Anwendung. */
    public static final String FENSTER = com.dan.render.brandung.Brandungsbild.FENSTER;
    /** Lage des Ufers quer im Rechteck (Anteil von L_x ab dem seeseitigen Rand) [G]. */
    public static final double UFER_ANTEIL = 0.7;
    /** Suche der Wasserlinie längs des Blicks (m): bis, Schritt; nass ab so viel Wasser (m) [G]. */
    public static final double SUCHE_BIS = 900, SUCHE_SCHRITT = 2, NASS_AB = 0.05;
    /** Gefälle des Bodens für die Richtung landwärts über ± so viel (m) [G]. */
    public static final double GEFAELLE_M = 8;
    /** Inneres Feld des Rechtecks (Anteil an jedem Rand), in dem der Ort im Blick liegen darf, ohne dass neu gesetzt wird [G]. */
    public static final double INNEN = 0.15;
    /** Neu setzen höchstens alle so viele Sekunden; Lage des Szenarios alle so viele; nach einem Fehlschlag erst nach so vielen [G]. */
    public static final double NEU_S = 10, LAGE_S = 2, WARTEN_S = 5;
    /** Am seeseitigen Rand mindestens so tief (m), sonst kein Rechteck [G]. */
    public static final double TIEFE_MIN = 0.3;
    /** Neuer Wasserstand im Löser ab so viel Änderung (m) [G]. */
    public static final double PEGEL_SCHRITT = 0.05;

    /** Größe des Rechtecks: Zellen quer (ξ), längs (ζ) und Zellgröße (m). */
    public enum Groesse {
        /** 512 × 512 m zu 1 m: Vorschau, der Brechbeginn liegt zu früh (WS2: γ_b 0,56). */
        WEIT("weit, 512 × 512 m zu 1 m", 512, 512, 1.0),
        /** 128 × 256 m zu 0,5 m: Brechbeginn richtig (WS2: γ_b 0,73 gegen 0,78). */
        FEIN("fein, 128 × 256 m zu 0,5 m", 256, 512, 0.5);

        public final String text;
        public final int nx, ny;
        public final double dx;

        Groesse(String text, int nx, int ny, double dx) {
            this.text = text;
            this.nx = nx;
            this.ny = ny;
            this.dx = dx;
        }
    }

    /** Was die Anwendung für die Lage gibt (alles im Faden der Bilder). */
    public interface Quellen {
        /** Boden (m NHN) am Ort; NaN ohne. */
        double boden(double ost, double nord);

        /** Wasserspiegel (m NHN) am Ort; NaN trocken oder ohne. */
        double spiegel(double ost, double nord);

        /** Seegang am Ort: Hs (m), Tp (s), Richtung wohin als Einheitsvektor (Ost, Nord); null ohne. */
        double[] seegang(double ost, double nord);

        /** Wind in 10 m (m/s nach Ost und Nord). */
        double[] wind();

        /**
         * Schwebstoff am Ort (g/m³; NaN ohne). Seit WH1d am Ort wie das Wasser der Anwendung (Netz des Sediments, sonst die
         * Szene); bis WH1c der Szene (WH1c: am Rand des Fensters war das Studio grüner als die Anwendung).
         */
        double schwebstoff(double ost, double nord);
    }

    // ---- Schalter und Regler (das Steuerhaus setzt sie, der Faden der Bilder liest sie)
    /** Studio an. */
    public volatile boolean an;
    /** Das Rechteck bleibt, wo es ist. */
    public volatile boolean verankert;
    public volatile Groesse groesse = Groesse.WEIT;
    /** Die Regler statt der Lage des Szenarios. */
    public volatile boolean eigeneWerte;
    /** Regler: Hs (m), Tp (s), Richtung gegen die Normale zum Ufer (Grad, + nach links längs), Spreizung s, Wind (m/s), aus
     *  Richtung gegen die Normale (Grad, 0 auflandig), Aufschlag auf den Wasserstand (m, gilt immer), Schwebstoff 0 … 1. */
    public volatile double hs = 1.5, tp = 7, richtung = 0, spreizung = 30, wind = 12, windRichtung = 0, aufschlag = 0, schwebstoff = 0.5;
    /** Schichten: Schaum (neuer Schaum), Walze, Lippe, Gischt, kurze Wellen. */
    public volatile boolean schaumAn = true, walzeAn = true, lippeAn = true, gischtAn = true, kurzAn = true;
    /** Wünsche: neu anlaufen (Ruhe), neu setzen (am jetzigen Blick). */
    public volatile boolean neuAnlaufen, neuSetzen;
    /** Referenzfoto über dem Bild (Wellen 1–5): Art (0 aus, 1 Schieber, 2 überblendet), Schieber/Deckung, Datei (null: keins). */
    public volatile int vergleichArt;
    public volatile double vergleichTeilung = 0.5;
    public volatile java.io.File vergleichFoto;

    // ---- Auskunft (für das Steuerhaus)
    /** Was das Fenster tut (eine Zeile). */
    public volatile String bericht = "aus";
    /** Lage des Szenarios zuletzt: Hs, Tp, Richtung (Grad gegen die Normale), Wind, Windrichtung, Wasserstand, Schwebstoff (0 … 1). */
    public volatile double[] szenario;
    /** Lage im Löser: Hs, Tp, Richtung, Spreizung, Wind, Wasserstand, Tiefe am Rand, größte Tiefe, Anteil brechend (0 … 1, NaN unbekannt). */
    public volatile double[] imLoeser;
    /** Mittel je Bild: Schritte, Rechenzeit des Lösers auf der Uhr des Prozessors beim Aufnehmen (ms); Modellzeit (s); verpasst (s). */
    public volatile double schritteJeBild, modellzeit, verpasst;
    /** Wie oft gesetzt (Zähler). */
    public volatile int gesetzt;

    private final Geraet g;
    private final Konto konto;
    private Wellenstudio st;
    private Vergleich vergleich;
    private java.io.File vergleichGeladen;
    private double setzOst = Double.NaN, setzNord = Double.NaN;
    private long gesetztNs, lageNs, pruefNs, versuchNs;
    private double offen;
    private boolean eigeneVorher;
    /** Seit WH1b: die Säule für den Schwebstoff optikC (g/m³): Reflexion je Kanal und Dämpfung (grün, 1/m). */
    private double optikC = Double.NaN, optikK = 1.6;
    private double[] optikR;
    /** Was die Ablage zuletzt abgelegt hat (nur das nimmt sie wieder weg). */
    private Object abgelegt;
    /** Seit WH4: auch am landwärtigen Rand Wasser (offenes Wasser oder Landunter): Schwamm und Übergang auch dort. */
    private volatile boolean offenFenster;
    /**
     * Seit WH4 (Werkbuch Wellenstudio 13): Bits für das Wasser der Bühne im Bild des Fensters ({@code Wasserbild}, swN.z in
     * render.water): 4 kein Weißwasser an der Front (das Studio legt seinen Schaum darüber), 8 Bänder wie die Schwämme
     * des Lösers, 2 auch landwärts (offenes Wasser).
     */
    public static final int ART_SCHAUM = 4, ART_BAENDER = 8, ART_OST = 2;
    private Bildziel zielZuletzt;

    public final Bildteil ablage = new Bildteil() {
        @Override public String name() { return "Studio, Ablage"; }

        @Override public void zeichnen(Ablauf a, Bildziel z) { ablegen(a, z); }

        @Override public void close() { }
    };
    public final Bildteil wasser = new Bildteil() {
        @Override public String name() { return "Studio, Wasser"; }

        @Override public void zeichnen(Ablauf a, Bildziel z) {
            Wellenstudio s = st;
            if (s != null) s.bild.zeichnenTeil(a, z, true, false);
        }

        @Override public void close() { }
    };
    public final Bildteil gischt = new Bildteil() {
        @Override public String name() { return "Studio, Gischt"; }

        @Override public void zeichnen(Ablauf a, Bildziel z) {
            Wellenstudio s = st;
            if (s != null) s.bild.zeichnenTeil(a, z, false, true);
        }

        @Override public void close() { }
    };

    public Studiofenster(Geraet g) {
        this.g = g;
        konto = g.konto("Wellenstudio", 2L << 30);
    }

    /** Steht ein Rechteck (der Löser rechnet)? */
    public boolean aktiv() { return st != null; }

    /** Der Motor (null ohne Rechteck; für Prüfungen). */
    public Wellenstudio studio() { return st; }

    /** Der Ort des Rechtecks (null ohne). */
    public Ort ort() {
        Wellenstudio s = st;
        return s == null ? null : s.ort;
    }

    /** Das Referenzfoto als Auflage, wenn es gezeigt werden soll; sonst null. */
    public Vergleich vergleich() {
        if (st == null || vergleichArt <= 0 || vergleich == null) return null;
        return vergleich;
    }

    // ------------------------------------------------------------------ je Bild

    /**
     * Vor dem Bild (Faden der Bilder): an oder aus, setzen, Lage des Szenarios, Zeit. {@code dtUhr}: Zeit der Uhr seit dem
     * vorigen Bild (s); {@code ziel}: das Bildziel des Rahmens (dort nimmt das Fenster beim Schließen seine Ablage weg).
     */
    public void vorBild(Blick b, double dtUhr, Quellen q, Bildziel ziel) {
        zielZuletzt = ziel;
        if (!an) {
            if (st != null) schliessen("aus");
            return;
        }
        long jetzt = System.nanoTime();
        Wellenstudio s = st;
        boolean setzen = neuSetzen || s != null && (s.ort.nx != groesse.nx || s.ort.dx != groesse.dx);
        if (s == null && (jetzt - versuchNs) * 1e-9 >= WARTEN_S) setzen = true;
        if (s != null && !setzen && !verankert && (jetzt - pruefNs) * 1e-9 >= 1) {
            pruefNs = jetzt;
            // seit WSF26j: derselbe Ort wie beim Setzen (ortImBlick). Bis WSF26i prüfte hier das Ufer selbst; lag es weiter als
            // UFER_WEIT voraus, lag das Rechteck aber um den Ort VORAUS m voraus, das Ufer also nie im inneren Feld – das Fenster
            // wurde alle NEU_S s neu gesetzt (Japsand: 37-mal in der Prüfung, die Modellzeit kam nie über 8 s)
            double[] u = ortImBlick(b, q);
            if (u != null && !innen(s.ort, u[0], u[1]) && (jetzt - gesetztNs) * 1e-9 >= NEU_S) setzen = true;
        }
        if (setzen) {
            neuSetzen = false;
            versuchNs = jetzt;
            try {
                setze(b, q);
            } catch (RuntimeException e) {
                schliessen("Fehler beim Setzen: " + e);
                e.printStackTrace();
            }
            s = st;
            if (s == null) return;
        }
        if (s == null) return;
        if (neuAnlaufen) {
            neuAnlaufen = false;
            g.ruhe();
            s.loeser.anfangVerbunden();
            s.feld.neu();
            s.bild.gischtLeeren();
            s.seegang();
            offen = 0;
        }
        if ((jetzt - lageNs) * 1e-9 >= LAGE_S || eigeneWerte != eigeneVorher) {
            lageNs = jetzt;
            eigeneVorher = eigeneWerte;
            lage(q, false);
        }
        kronenNachfuehren(s);                                                 // seit WSF56
        offen += Math.max(0, Math.min(0.1, dtUhr));
        vergleichLaden();
    }

    // ------------------------------------------------------------------ seit WSF56: Schaumkronen auf W nachführen

    /**
     * Seit WSF56 A (Werkbuch Wellenstudio 19): Die feste Eichung der Flecken (0,3 W, WH1g) trifft W nicht an jedem Ort (WSF26g:
     * Japsand 3,3 % gegen W 4,6 %, Westspitze 21 gegen 14 %). Nach dem Setzen misst das Fenster ab {@link #KRONEN_AB_S} s
     * Modellzeit alle {@link #KRONEN_SCHRITT_S} s in der Mitte (ohne Erzeugungszone + 10 m, ohne Seitenbänder + 40 m, bis 20 m vor
     * das Ufer, über 0,3 m tief) den Anteil der nassen Zellen mit frischem Schaum über 0,3 aus Schaumkronen und stellt
     * {@code Studiofeld.kappenFaktor} nach, bis er W auf ± {@link #KRONEN_TOL} trifft; zweimal getroffen heißt eingeschwungen,
     * dann prüft es alle {@link #KRONEN_HALTEN_S} s. Jede Messung liest das Feld vom Gerät (wartet auf die Grafik). Seit WSF26j
     * ab 5 s alle 1,5 s (WSF26h: 8 s, 2 s – im feinen Fenster läuft die Modellzeit langsamer, am Rand des Japsands reichten
     * 30 s nicht) und geglättet (Mittel aus dieser und der vorigen Messung; an der Hanswarft pendelte es fein 8-mal). [G]
     */
    public static final double KRONEN_AB_S = 5, KRONEN_SCHRITT_S = 1.5, KRONEN_HALTEN_S = 10, KRONEN_TOL = 0.2;
    /** Seit WSF56: Nachführen an (aus: die feste Eichung, Faktor 1). */
    public volatile boolean kronenAn = !"aus".equals(System.getProperty("studio.kronen"));
    /** Seit WSF56: zuletzt gemessener Anteil, Zahl der Messungen und der Änderungen, eingeschwungen, Zeit für das Lesen (ms). */
    public volatile double kronenGemessen = Double.NaN, kronenMs;
    public volatile int kronenMessungen, kronenSchritte;
    public volatile boolean kronenEingeschwungen;
    private Wellenstudio kronenFuer;
    private double kronenNaechste, kronenStand = Double.NaN, kronenGlatt = Double.NaN;
    private int kronenTreffer;
    private int[] kronenZellen;

    /** Seit WSF26i: Aufrufe des Nachführens und der Grund, aus dem es zuletzt nicht gemessen hat (zur Prüfung). */
    public volatile int kronenAufrufe;
    public volatile String kronenGrund = "–";

    private void kronenNachfuehren(Wellenstudio s) {
        kronenAufrufe++;
        if (kronenFuer != s) {                                              // neu gesetzt: von vorn
            kronenFuer = s;
            kronenNaechste = KRONEN_AB_S;
            kronenTreffer = 0;
            kronenMessungen = 0;
            kronenSchritte = 0;
            kronenEingeschwungen = false;
            kronenGemessen = Double.NaN;
            kronenGlatt = Double.NaN;
            kronenMs = 0;
            kronenZellen = null;
        }
        double W = s.feld.kappe;
        if (!kronenAn) {
            s.feld.kappenFaktor = 1;
            kronenGrund = "aus";
            return;
        }
        if (W < 1e-3 || s.loeser.zeit < kronenNaechste) {
            kronenGrund = String.format(Locale.GERMAN, "W %.4f, Modellzeit %.1f s, nächste Messung %.1f s", W, s.loeser.zeit, kronenNaechste);
            return;
        }
        long t0 = System.nanoTime();
        if (kronenZellen == null || Math.abs(kronenStand - s.wasserstand) > 0.1) {
            kronenZellen = kronenMitte(s);
            kronenStand = s.wasserstand;
        }
        g.ruhe();
        float[] bf = s.feld.schaum();
        int n = 0, k = 0;
        for (int c : kronenZellen) {
            if (bf[4 * c + 2] < 1f) continue;                                 // nass: Nässe 1 … 2 (1 + Anteil aus Schaumkronen)
            n++;
            if (bf[4 * c] > 0.3f && bf[4 * c + 2] - 1f >= 0.5f) k++;
        }
        kronenMs += (System.nanoTime() - t0) * 1e-6;
        kronenMessungen++;
        if (n < 200) {
            kronenNaechste = s.loeser.zeit + KRONEN_SCHRITT_S;
            kronenGrund = String.format(Locale.GERMAN, "nur %d nasse Zellen in der Mitte (von %d)", n, kronenZellen.length);
            return;
        }
        double m0 = (double) k / n;
        double m = kronenGlatt = Double.isNaN(kronenGlatt) ? m0 : 0.5 * (m0 + kronenGlatt);   // seit WSF26j geglättet
        kronenGemessen = m;
        if (Math.abs(m / W - 1) <= KRONEN_TOL) kronenTreffer++;
        else {
            kronenTreffer = 0;
            double q = m > 0 ? Math.pow(W / m, 0.7) : 2;
            s.feld.kappenFaktor = Math.max(0.2, Math.min(5, s.feld.kappenFaktor * Math.max(0.5, Math.min(2, q))));
            kronenSchritte++;
            kronenGlatt = Double.NaN;                                         // nach einer Änderung neu mitteln
        }
        kronenEingeschwungen = kronenTreffer >= 2;
        kronenNaechste = s.loeser.zeit + (kronenEingeschwungen ? KRONEN_HALTEN_S : KRONEN_SCHRITT_S);
    }

    /** Seit WSF56: die Zellen der Mitte, in denen gemessen wird. */
    private int[] kronenMitte(Wellenstudio s) {
        Ort o = s.ort;
        double lx = o.nx * o.dx, ly = o.ny * o.dy, seite = o.periodischY ? -40 : s.loeser.schwammY;
        double x0 = s.loeser.zone + 10, x1 = offenFenster ? lx - s.loeser.schwammOst - 20 : Math.min(lx, o.ufer) - 20;
        int[] r = new int[o.nx * o.ny];
        int n = 0;
        for (int j = 0; j < o.ny; j++) {
            double ze = (j + 0.5) * o.dy;
            if (Math.min(ze, ly - ze) < seite + 40) continue;
            for (int i = 0; i < o.nx; i++) {
                double xi = (i + 0.5) * o.dx;
                if (xi < x0 || xi > x1) continue;
                if (!(o.boden(xi, ze) < s.wasserstand - 0.3)) continue;
                r[n++] = j * o.nx + i;
            }
        }
        return java.util.Arrays.copyOf(r, n);
    }

    /** Seit WSF56: Stand des Nachführens als Text. */
    public String kronenText() {
        Wellenstudio s = st;
        if (s == null) return "kein Fenster";
        return String.format(Locale.GERMAN, "W %.1f %%, gemessen %.1f %%, Faktor %.2f; %d Messungen, %d Änderungen, %s; Lesen zusammen %.0f ms (%.1f ms je Messung); %d Aufrufe, Modellzeit %.1f s, %d-mal gesetzt; zuletzt ohne Messung: %s",
                100 * s.feld.kappe, 100 * kronenGemessen, s.feld.kappenFaktor, kronenMessungen, kronenSchritte, kronenEingeschwungen ? "eingeschwungen" : "nicht eingeschwungen",
                kronenMs, kronenMs / Math.max(1, kronenMessungen), kronenAufrufe, s.loeser.zeit, gesetzt, kronenGrund);
    }

    /** In den Ablauf des Bilds, vor dem Rahmen: die Schritte des Lösers für die offene Zeit und die Felder des Bilds. */
    public void laufe(Ablauf a) {
        Wellenstudio s = st;
        if (s == null || offen <= 0) return;
        double dt = s.dt();
        int k = (int) Math.min(Loeser.SCHRITTE_MAX, Math.floor(offen / dt));
        if (k <= 0) return;
        s.laufe(a, k * dt);
        offen -= k * dt;
        if (offen > dt) {
            verpasst += offen - dt;
            offen = dt;
        }
        schritteJeBild += 0.05 * (k - schritteJeBild);
        modellzeit = s.loeser.zeit;
    }

    private void ablegen(Ablauf a, Bildziel z) {
        Wellenstudio s = st;
        if (s == null) {
            wegnehmen(z);
            return;
        }
        Ort o = s.ort;
        s.bildLage();
        // Schichten
        s.feld.quelle = schaumAn ? 1.0 : 0.0;
        if (!walzeAn) {
            s.feld.walzeAb = 2;
            s.feld.walzeVoll = 3;
            s.feld.weissFaktor = 0;
        }
        s.bild.lippeAn = lippeAn;
        s.bild.gischtAn = gischtAn;
        s.bild.faktorKurz = kurzAn ? 1.0 : 0.0;
        Puffer p = s.feld.swashBild(g, konto, a, s.wasserstand, s.loeser.zeit);
        double A = Math.toRadians(o.azimut), exO = Math.sin(A), exN = Math.cos(A), eyO = -Math.cos(A), eyN = Math.sin(A);
        z.puffer.put(BILD, p);
        // seit WH4 (WSF34 A, WSF35 A): das Bild trägt das Wasser über dem Grund (ws_swash.comp), das Wasser der Bühne zeichnet
        // die Fläche des Lösers mit seiner Optik; Wert 12 die Art (Übergänge wie die Schwämme, im offenen Wasser auch landwärts)
        boolean of = offenFenster;
        s.bild.bandSeite = s.loeser.schwammY;
        s.bild.bandOst = of ? s.loeser.schwammOst : 0;
        // seit WSF26 (L7): die Lippe blendet am Rand aus wie die Auflage (ws_kamm.comp)
        s.feld.bandSee = Math.max(0.5, s.bild.band);
        s.feld.bandSeite = Math.max(0.5, s.bild.bandSeite);
        s.feld.bandOst = Math.max(0, s.bild.bandOst);
        // seit WSF52 (Werkbuch Wellenstudio 18): Wert 13 die Breite der Erzeugungszone; über ihr bleibt der Schaum der App stehen
        z.werte.put(BILD, new double[] {o.ost0, o.nord0, exO, exN, eyO, eyN, o.dx, o.nx, o.ny, s.wasserstand, s.loeser.zeit, 0.01,
                ART_SCHAUM | ART_BAENDER | (of ? ART_OST : 0), s.loeser.zone});
        z.werte.put(FENSTER, new double[] {o.ost0, o.nord0, exO, exN, eyO, eyN, o.nx * o.dx, o.ny * o.dy});
        abgelegt = p;
    }

    /** Nimmt die eigene Ablage aus dem Bildziel (ein fremdes Bild des Auflaufs bleibt). */
    private void wegnehmen(Bildziel z) {
        if (z == null) return;
        if (abgelegt != null && z.puffer.get(BILD) == abgelegt) {
            z.puffer.remove(BILD);
            z.werte.remove(BILD);
        }
        z.werte.remove(FENSTER);
        abgelegt = null;
    }

    // ------------------------------------------------------------------ Lage

    /** Liegt der Ort (UTM) im inneren Feld des Rechtecks? */
    static boolean innen(Ort o, double ost, double nord) {
        double A = Math.toRadians(o.azimut), dO = ost - o.ost0, dN = nord - o.nord0;
        double xi = dO * Math.sin(A) + dN * Math.cos(A), ze = -dO * Math.cos(A) + dN * Math.sin(A);
        double lx = o.nx * o.dx, ly = o.ny * o.dy;
        return xi >= INNEN * lx && xi <= (1 - INNEN) * lx && ze >= INNEN * ly && ze <= (1 - INNEN) * ly;
    }

    private static boolean nass(Quellen q, double o, double n) {
        double sp = q.spiegel(o, n), bo = q.boden(o, n);
        return !Double.isNaN(sp) && (Double.isNaN(bo) || sp - bo > NASS_AB);
    }

    /**
     * Ort und Richtung des Ufers im Blick: {Ost, Nord, Azimut landwärts (Grad), Art}; Art 0 Wasserlinie voraus (Auge an
     * Land), 1 Ufer voraus (Auge im Wasser), 2 Ufer hinter dem Auge, 3 offenes Wasser (kein Ufer); null ohne Wasser im Blick.
     */
    static double[] uferImBlick(Blick b, Quellen q) {
        double r = Math.toRadians(b.richtung), dO = Math.sin(r), dN = Math.cos(r);
        boolean imWasser = nass(q, b.ost, b.nord);
        double sO = Double.NaN, sN = Double.NaN, az = Double.NaN;
        int art = -1;
        if (!imWasser) {
            for (double s = SUCHE_SCHRITT; s <= SUCHE_BIS; s += SUCHE_SCHRITT)
                if (nass(q, b.ost + s * dO, b.nord + s * dN)) {
                    double s0 = s - 0.5 * SUCHE_SCHRITT;
                    sO = b.ost + s0 * dO;
                    sN = b.nord + s0 * dN;
                    az = b.richtung + 180;
                    art = 0;
                    break;
                }
            if (art < 0) return null;
        } else {
            for (double s = SUCHE_SCHRITT; s <= SUCHE_BIS && art < 0; s += SUCHE_SCHRITT)
                if (!nass(q, b.ost + s * dO, b.nord + s * dN)) {
                    double s0 = s - 0.5 * SUCHE_SCHRITT;
                    sO = b.ost + s0 * dO;
                    sN = b.nord + s0 * dN;
                    az = b.richtung;
                    art = 1;
                }
            for (double s = SUCHE_SCHRITT; s <= 0.5 * SUCHE_BIS && art < 0; s += SUCHE_SCHRITT)
                if (!nass(q, b.ost - s * dO, b.nord - s * dN)) {
                    double s0 = s - 0.5 * SUCHE_SCHRITT;
                    sO = b.ost - s0 * dO;
                    sN = b.nord - s0 * dN;
                    az = b.richtung + 180;
                    art = 2;
                }
            if (art < 0) {
                // offenes Wasser: mitten vor dem Auge, +ξ in die Richtung des Seegangs (ohne: in die Richtung des Blicks)
                sO = b.ost + 150 * dO;
                sN = b.nord + 150 * dN;
                double[] se = q.seegang(sO, sN);
                az = se != null && se[0] > 0.05 && Math.hypot(se[2], se[3]) > 1e-6 ? Math.toDegrees(Math.atan2(se[2], se[3])) : b.richtung;
                return new double[] {sO, sN, norm(az), 3};
            }
        }
        // die Richtung landwärts aus dem Gefälle des Bodens, wenn es deutlich ist und nicht gegen die Suche zeigt
        double hO = (q.boden(sO + GEFAELLE_M, sN) - q.boden(sO - GEFAELLE_M, sN)) / (2 * GEFAELLE_M);
        double hN = (q.boden(sO, sN + GEFAELLE_M) - q.boden(sO, sN - GEFAELLE_M)) / (2 * GEFAELLE_M);
        if (!Double.isNaN(hO) && !Double.isNaN(hN) && Math.hypot(hO, hN) > 0.002) {
            double ag = Math.toDegrees(Math.atan2(hO, hN));
            if (Math.abs(Math.IEEEremainder(ag - az, 360)) < 75) az = ag;
        }
        return new double[] {sO, sN, norm(az), art};
    }

    private static double norm(double a) { return ((a % 360) + 360) % 360; }

    /**
     * Seit WH1b: wo im Rechteck der Ort liegt (Anteil von L_x ab dem seeseitigen Rand), in der Folge der Versuche. Mit dem
     * Seegang zuerst so, dass der seeseitige Rand dort liegt, wo der Seegang noch nicht gebrochen ist: von Ort aus gegen die
     * Laufrichtung bis 0,85 L_x die Stelle, ab der Hs mindestens {@link #HS_ANTEIL} seines Größten auf dem Weg hat (WH1b: am
     * Japsand hatte der Seegang über dem Sand nur noch 0,33 m, die Brandung lag weiter draußen am Rand des Sands) [G].
     */
    static double[] anteile(Quellen q, double o, double n, double az, Groesse gr, boolean offen, boolean mitSeegang) {
        double[] vorgabe = offen ? new double[] {0.5, 0.7} : new double[] {UFER_ANTEIL, 0.8, 0.9};
        if (!mitSeegang) return vorgabe;
        double lx = gr.nx * gr.dx, a = Math.toRadians(az), dO = Math.sin(a), dN = Math.cos(a);
        int m = (int) (0.85 * lx / 10);
        double[] hs = new double[m + 1];
        double groesst = 0;
        for (int k = 0; k <= m; k++) {
            double[] se = q.seegang(o - 10 * k * dO, n - 10 * k * dN);
            hs[k] = se != null ? se[0] : 0;
            groesst = Math.max(groesst, hs[k]);
        }
        if (groesst < 0.05 || hs[0] >= HS_ANTEIL * groesst) return vorgabe;
        int k0 = m;
        for (int k = 0; k <= m; k++) if (hs[k] >= HS_ANTEIL * groesst) { k0 = k; break; }
        double an = Math.max(offen ? 0.5 : UFER_ANTEIL, Math.min(0.85, (10 * k0 + 30) / lx));
        double[] r = new double[vorgabe.length + 1];
        r[0] = an;
        System.arraycopy(vorgabe, 0, r, 1, vorgabe.length);
        return r;
    }

    /** Seit WH1b: der seeseitige Rand liegt, wo Hs mindestens diesen Anteil seines Größten auf dem Weg hat [G]. */
    public static final double HS_ANTEIL = 0.8;

    /** Ein Ufer zählt nur bis so weit vom Auge (m); sonst das Rechteck um den Ort so weit voraus (m) [G]. */
    public static final double UFER_WEIT = 300, VORAUS = 120;

    /** Azimut (Grad), in den der Seegang am Ort läuft; ohne Seegang der Wind (wohin er weht); NaN ohne beides. */
    static double wellenRichtung(Quellen q, double o, double n) {
        double[] se = q.seegang(o, n);
        if (se != null && se[0] > 0.05 && Math.hypot(se[2], se[3]) > 1e-6) return norm(Math.toDegrees(Math.atan2(se[2], se[3])));
        double[] w = q.wind();
        if (w != null && Math.hypot(w[0], w[1]) > 1) return norm(Math.toDegrees(Math.atan2(w[0], w[1])));
        return Double.NaN;
    }

    /** Baut das Rechteck am Ufer im Blick (Faden der Bilder; die Karte ruht dabei). */
    /**
     * Seit WSF26j: der Ort im Blick, um den das Rechteck liegt – das Ufer im Blick ({@link #uferImBlick}); liegt es weiter als
     * {@link #UFER_WEIT} voraus oder hinter dem Auge, der Ort {@link #VORAUS} m voraus (Art 3, offenes Wasser). Setzen und
     * Prüfen nehmen denselben Ort.
     */
    static double[] ortImBlick(Blick b, Quellen q) {
        double[] u = uferImBlick(b, q);
        return u == null ? null : vorausWennWeit(u, b);
    }

    /** Das Ufer u, oder der Ort {@link #VORAUS} m voraus, wenn es weiter als {@link #UFER_WEIT} voraus oder hinter dem Auge liegt. */
    static double[] vorausWennWeit(double[] u, Blick b) {
        // seit WH1b: ein Ufer weiter als UFER_WEIT voraus oder hinter dem Auge zählt nicht – dann liegt das Rechteck um das, was
        // man vor sich sieht (WH1: am Japsand lag es 770 m voraus hinter einer Sandbank, das Auge außerhalb)
        if ((u[3] == 1 || u[3] == 2) && Math.hypot(u[0] - b.ost, u[1] - b.nord) > UFER_WEIT) {
            double r = Math.toRadians(b.richtung);
            u = new double[] {b.ost + VORAUS * Math.sin(r), b.nord + VORAUS * Math.cos(r), u[2], 3};
        }
        return u;
    }

    private void setze(Blick b, Quellen q) {
        double[] u = uferImBlick(b, q);
        if (u == null) {
            schliessen("kein Wasser im Blick (bis " + (int) SUCHE_BIS + " m)");
            return;
        }
        Groesse gr = groesse;
        double ws = q.spiegel(u[0], u[1]);
        if (Double.isNaN(ws)) {
            // am Ufer trocken: der Spiegel ein Stück seewärts
            double A = Math.toRadians(u[2]);
            for (double d = 5; d <= 60 && Double.isNaN(ws); d += 5) ws = q.spiegel(u[0] - d * Math.sin(A), u[1] - d * Math.cos(A));
        }
        if (Double.isNaN(ws)) {
            schliessen("kein Wasserstand am Ufer");
            return;
        }
        ws += aufschlag;
        u = vorausWennWeit(u, b);                                           // seit WSF26j wie ortImBlick (Wasserstand am Ufer wie bisher)
        boolean offenesWasser = u[3] == 3;
        // seit WH1b: +ξ in die Richtung, in die der Seegang am Ort läuft (ohne Seegang: mit dem Wind), so liegt die
        // Erzeugungszone immer auf der Seite, von der die Wellen kommen; erst wenn dort kein Wasser ist, wie bis WH1 nach
        // dem Ufer (WH1: am Japsand lag die Zone im Lee, Hs am Rand 0)
        double azSee = wellenRichtung(q, u[0], u[1]);
        double[] azWahl = Double.isNaN(azSee) ? new double[] {u[2]} : new double[] {azSee, u[2]};
        Ort o = null;
        String richtungsArt = "";
        for (int w = 0; w < azWahl.length && o == null; w++)
            for (double an : anteile(q, u[0], u[1], azWahl[w], gr, offenesWasser, w == 0 && !Double.isNaN(azSee))) {
                Ort k = Ort.ausHoehe("Fenster", q::boden, u[0], u[1], azWahl[w], gr.nx, gr.ny, gr.dx, ws, an);
                if (k.tiefeRand(ws) >= TIEFE_MIN) {
                    o = k;
                    richtungsArt = w == 0 && !Double.isNaN(azSee) ? "mit dem Seegang" : "zum Ufer";
                    break;
                }
            }
        if (o == null) {
            schliessen(String.format(Locale.GERMAN, "am seeseitigen Rand kein Wasser (unter %.1f m) bei Wasserstand %.2f m NHN", TIEFE_MIN, ws));
            return;
        }
        g.ruhe();
        if (st != null) st.close();
        st = null;
        // seit WH4: auch landwärts Wasser (Landunter: hinter der Warft ist wieder Wasser), wenn mehr als 30 % der letzten Spalte
        // unter dem Spiegel liegen – dann dort Schwamm und Übergang wie im offenen Wasser (WH4: an der Hanswarft sprang der
        // Rand landwärts in Augenhöhe um ΔE 8,8)
        int nassOst = 0, proben = 32;
        for (int k = 0; k < proben; k++) if (o.boden((o.nx - 0.5) * o.dx, (k + 0.5) * o.ny * o.dy / proben) < ws - 0.1) nassOst++;
        boolean ostNass = offenesWasser || nassOst > 0.3 * proben;
        Wellenstudio s = new Wellenstudio(g, konto, o);
        s.loeser.schwammOst = ostNass ? 40 : 0;
        offenFenster = ostNass;
        s.wasserstand = ws;
        s.loeser.anfangVerbunden();                                         // nur mit der See verbundene Senken voll
        s.tiefeMax = Math.max(1, o.tiefeMax(ws));
        st = s;
        setzOst = b.ost;
        setzNord = b.nord;
        gesetztNs = System.nanoTime();
        gesetzt++;
        offen = 0;
        verpasst = 0;
        lage(q, true);
        // seit WH4: der Seegang von Anfang an im ganzen Rechteck, ohne Anlauf der Zone (WH4 vorher: nach 47 s an der Westspitze
        // Hs 1,2 m am seeseitigen Rand und 0 ab 330 m – die Wellen brauchten eine bis zwei Minuten, um das Fenster zu füllen)
        s.loeser.anlauf = 0;
        s.loeser.anfangWellen();
        String[] arten = {"Wasserlinie voraus", "Ufer voraus", "Ufer hinter dem Auge", "offenes Wasser"};
        bericht = String.format(Locale.GERMAN, "%s, %s; Ort (%.0f, %.0f), +ξ %.0f° (%s), Auge %.0f m davon; Wasserstand %.2f m NHN, am Rand %.1f m tief, größte Tiefe %.1f m",
                gr.text, arten[(int) u[3]], u[0], u[1], o.azimut, richtungsArt, Math.hypot(u[0] - b.ost, u[1] - b.nord), ws, o.tiefeRand(ws), s.tiefeMax);
    }

    /**
     * Die Lage des Szenarios am seeseitigen Rand (oder die Regler) in den Löser. {@code neu}: gleich nach dem Setzen (das
     * Spektrum wird in jedem Fall gesetzt).
     */
    private void lage(Quellen q, boolean neu) {
        Wellenstudio s = st;
        if (s == null) return;
        Ort o = s.ort;
        double A = Math.toRadians(o.azimut), exO = Math.sin(A), exN = Math.cos(A), eyO = -Math.cos(A), eyN = Math.sin(A);
        double lx = o.nx * o.dx, ly = o.ny * o.dy;
        double[] rand = o.welt(Math.min(20, 0.1 * lx), 0.5 * ly), ufer = o.welt(o.ufer, 0.5 * ly);
        // ---- aus dem Szenario
        double sp = q.spiegel(rand[0], rand[1]);
        if (Double.isNaN(sp)) sp = q.spiegel(ufer[0], ufer[1]);
        if (Double.isNaN(sp)) sp = s.wasserstand - aufschlag;
        double[] se = q.seegang(rand[0], rand[1]);
        double hs0 = 0, tp0 = 4, ri0 = 0;
        if (se != null && se[0] > 0.01) {
            hs0 = se[0];
            tp0 = se[1] > 0.5 ? se[1] : 4;
            double dO = se[2], dN = se[3];
            if (Math.hypot(dO, dN) > 1e-6) ri0 = Math.toDegrees(Math.atan2(dO * eyO + dN * eyN, dO * exO + dN * exN));
        }
        // schräg zum Ufer: höchstens ± 60°; was vom Ufer weg läuft, kommt nicht an [G]
        double f = Math.abs(ri0) <= 60 ? 1 : Math.max(0, Math.cos(Math.toRadians(ri0))) / 0.5;
        ri0 = Math.max(-60, Math.min(60, ri0));
        hs0 *= Math.min(1, f);
        double[] w = q.wind();
        double wX = w[0] * exO + w[1] * exN, wZ = w[0] * eyO + w[1] * eyN;
        double wind0 = Math.hypot(wX, wZ), wr0 = Math.toDegrees(Math.atan2(wZ, wX));
        // seit WH1d: der Schwebstoff am Ort, gemittelt (geometrisch) über den seeseitigen Rand, die Mitte und das Ufer
        double c = Double.NaN, lnSumme = 0;
        int nc = 0;
        for (double[] p : new double[][] {rand, o.welt(0.5 * lx, 0.5 * ly), ufer}) {
            double ci = q.schwebstoff(p[0], p[1]);
            if (Double.isFinite(ci) && ci > 0) {
                lnSumme += Math.log(ci);
                nc++;
            }
        }
        if (nc > 0) c = Math.exp(lnSumme / nc);
        double sb0 = Double.isNaN(c) ? 0.5 : Math.max(0, Math.min(1, Math.log(Math.max(1, c)) / Math.log(100)));   // 1 g/m³ → 0, 100 → 1 [G]
        szenario = new double[] {hs0, tp0, ri0, wind0, wr0, sp, sb0};

        // ---- was gilt
        boolean ei = eigeneWerte;
        double hsN = ei ? hs : hs0, tpN = ei ? tp : tp0, riN = ei ? richtung : ri0, spN = ei ? spreizung : 30;
        double windN = ei ? wind : wind0, wrN = ei ? windRichtung : wr0, sbN = ei ? schwebstoff : sb0;
        double wsN = sp + aufschlag;
        s.wind = windN;
        s.windRichtung = wrN;
        s.bild.schwebstoff = sbN;
        // seit WH1b: die Säule wie das Wasser der Anwendung (Reflexion je Kanal, Dämpfung) aus dem Schwebstoff – der Szene oder
        // des Reglers (0 … 1 für 1 … 100 g/m³, wie die Umrechnung oben)
        double cN = ei ? Math.pow(100, schwebstoff) : (Double.isNaN(c) ? 30 : c);
        if (!(Math.abs(Math.log(cN / optikC)) < 0.03)) {                     // seit WH1d: erst ab 3 % neu (der Ort ändert sich laufend)
            optikC = cN;
            com.dan.core.szene.Wasseroptik wo = new com.dan.core.szene.Wasseroptik();
            wo.schwebstoff = cN;
            optikR = com.dan.core.szene.Wasseralbedo.saeule(com.dan.core.szene.Saeule.lade(), wo);
            optikK = wo.daempfung()[1];
        }
        s.bild.rinf = optikR;
        s.bild.kWasser = optikK;
        // seit WH1b: Schaumkronen aus dem Wind (Monahan und O'Muircheartaigh 1980, Anteil der Fläche W = 3,84e-6 U^3,41) [S]
        s.feld.kappe = windN > 3 ? Math.min(0.3, 3.84e-6 * Math.pow(windN, 3.41)) : 0;
        if (Math.abs(wsN - s.wasserstand) >= PEGEL_SCHRITT) {
            g.ruhe();
            s.loeser.wasserstandHeben(wsN);
            s.wasserstand = wsN;
            s.tiefeMax = Math.max(1, o.tiefeMax(wsN));
        }
        boolean spektrum = neu || Math.abs(hsN - s.hs) > 0.1 * Math.max(0.2, s.hs) || Math.abs(tpN - s.tp) > 0.1 * s.tp
                || Math.abs(riN - s.richtung) > 8 || Math.abs(spN - s.spreizung) > 5;
        if (spektrum) {
            s.hs = hsN;
            s.tp = Math.max(1, tpN);
            s.richtung = riN;
            s.spreizung = spN;
            s.seegang();
        }
        // Werte je Ort nach der Iribarren-Zahl am Ufer (Gefälle über 25 m seewärts der Uferlinie) [G]
        double zU = o.boden(o.ufer, 0.5 * ly), zS = o.boden(Math.max(0, o.ufer - 25), 0.5 * ly);
        double tanB = Math.max(0.002, (zU - zS) / 25);
        double l0 = 9.81 * s.tp * s.tp / (2 * Math.PI), ir = tanB / Math.sqrt(Math.max(0.05, s.hs) / l0);
        double st01 = Math.max(0, Math.min(1, (ir - 0.3) / 0.7));
        st01 = st01 * st01 * (3 - 2 * st01);
        o.walzeAb = 0.45 + 0.35 * st01;
        o.walzeVoll = 0.7 + 0.25 * st01;
        o.schaumHalt = 1 - 0.5 * st01;
        o.weissBrandung = 1 - st01;
        // seit WSF26 (WSF43 A): Brechertyp nach Battjes aus derselben Iribarren-Zahl; nur der Sturzbrecher wirft eine Lippe
        o.brecher = com.dan.core.szene.Brecherform.typ(ir);
        s.feld.brecher = o.brecher;
        s.feld.hsKappe = Math.max(0.1, s.hs);
        s.feld.wasserstand = s.wasserstand;
        s.feld.kappenRichtung = s.richtung;
        s.feld.zoneRand = s.loeser.zone;                                       // seit WH1c: in der Erzeugungszone bricht nichts
        // seit WH1d: Lebensdauer einer Schaumkrone; seit WH1f 0,4 Tp, 1,5 … 3 s (sie bricht auf der Windsee, nicht auf der Dünung;
        // WH1e am Japsand mit 0,8 · 9,6 s zogen die Flecken lange Spuren) [G]
        s.feld.tauKappe = Math.max(1.5, Math.min(3, 0.4 * s.tp));
        s.feld.kappenTempo = Math.min(9.81 * s.tp / (2 * Math.PI), Math.sqrt(9.81 * Math.max(0.5, o.tiefeRand(s.wasserstand))));
        imLoeser = new double[] {s.hs, s.tp, s.richtung, s.spreizung, s.wind, s.wasserstand, o.tiefeRand(s.wasserstand), s.tiefeMax, tanB, ir, s.feld.kappe};
    }

    // ------------------------------------------------------------------ Referenzfoto

    private void vergleichLaden() {
        java.io.File f = vergleichFoto;
        int va = vergleichArt;
        if (va <= 0) return;
        if (vergleich == null) vergleich = new Vergleich(g, konto);
        vergleich.art = Vergleich.Art.values()[Math.min(2, va)];
        vergleich.teilung = vergleichTeilung;
        vergleich.deckung = vergleichTeilung;
        if (f != null && !f.equals(vergleichGeladen)) {
            vergleichGeladen = f;
            try {
                vergleich.foto(javax.imageio.ImageIO.read(f));
            } catch (Exception e) {
                vergleich.foto(null);
                bericht = "Referenzfoto nicht lesbar: " + f + " (" + e + ")";
            }
        }
    }

    // ------------------------------------------------------------------ Schluss

    private void schliessen(String warum) {
        g.ruhe();
        wegnehmen(zielZuletzt);
        if (st != null) st.close();
        st = null;
        offen = 0;
        bericht = warum;
        imLoeser = null;
    }

    @Override public void close() {
        an = false;
        g.ruhe();
        wegnehmen(zielZuletzt);
        if (st != null) st.close();
        st = null;
        if (vergleich != null) vergleich.close();
        vergleich = null;
    }
}
