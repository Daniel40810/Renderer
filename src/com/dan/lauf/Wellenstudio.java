package com.dan.lauf;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.core.raum.Blick;
import com.dan.core.gpu.Puffer;
import com.dan.physics.boussinesq.Wellenfeld;
import com.dan.physics.boussinesq.gpu.Loeser;
import com.dan.render.air.Himmel;
import com.dan.render.frame.Rahmen;
import com.dan.render.wellenstudio.Ansicht;
import com.dan.render.wellenstudio.Einzelwellen;
import com.dan.render.wellenstudio.Ort;
import com.dan.render.wellenstudio.Studiobild;
import com.dan.render.wellenstudio.Studiofeld;
import com.dan.render.wellenstudio.Vergleich;
import com.dan.render.wetter.Wetterbild;
import com.dan.render.wetter.Wetterwerte;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Der Motor des Wellenstudios (Wellenstudio WS1–WS3; in lauf, weil er physics.boussinesq und render.wellenstudio verdrahtet): ein {@link Ort}, der Boussinesq-{@link Loeser}, die Felder des
 * Bilds ({@link Studiofeld}), Gelände und Wasser ({@link Studiobild}), Himmel und Rahmen des Renderers. Ohne Fenster
 * rechnet er Standbilder ({@link #standbild}); mit Fenster nimmt die Anwendung {@link #bild} in die Fläche auf.
 * <p>
 * Die Lage stellt man über die öffentlichen Felder und {@link #seegang()} (neues Spektrum am Rand, ohne Neustart).
 */
public final class Wellenstudio implements AutoCloseable {
    public static final String VERSION = "0.1";

    public final Geraet g;
    public final Konto konto;
    public final Ort ort;
    public final Loeser loeser;
    public final Studiofeld feld;
    public final Studiobild bild;
    public final Himmel himmel;
    public final Rahmen rahmen;
    /** Das Referenzfoto über dem Bild (nur im Fenster). */
    public final Vergleich vergleich;
    /**
     * Seit WS4b (Werkbuch Wellenstudio 23, WSF12 A): das Wetterbild der Anwendung (render.wetter: Wolken, Dunst, Vorhänge) und
     * seine Werte, nur ohne Einbettung (eingebettet bringt die Anwendung ihr Wetter selbst mit). Die Wolken setzt {@link #lage}
     * aus {@link Ansicht#wolken()}; ohne Wolken ist es aus und der Himmel wie vorher.
     */
    public final Wetterbild wetter;
    public final Wetterwerte wetterwerte;
    private Bild ausgabe;
    private final List<Bildteil> teile;

    // ---- Lage
    /** Seegang am Rand: Hs (m), Tp (s), Richtung gegen die Normale zum Strand (Grad), Spreizung cos^(2s). */
    public volatile double hs = 1.5, tp = 7, richtung = 0, spreizung = 40;
    /** Wind U10 (m/s) und Richtung, aus der er kommt, gegen die Normale zur See (0: auflandig). */
    public volatile double wind = 12, windRichtung = 0;
    /** Ruhewasserspiegel (m NHN). */
    public volatile double wasserstand;
    /** Tag und Ortszeit für Sonne und Himmel. */
    public volatile LocalDate tag = LocalDate.of(2026, 10, 10);
    public volatile double stunde = 14;
    /** Samen der Phasen. */
    public volatile long samen = 7;

    public Wellenstudio(Geraet g, Ort ort, int breite, int hoehe) { this(g, g.konto("Wellenstudio", 2L << 30), ort, breite, hoehe, false); }

    /**
     * Seit WH1 (Werkbuch Wellenstudio 12): eingebettet in eine Anwendung ({@link Studiofenster}) – ohne eigenen Himmel, Rahmen
     * und Vergleich; das Bild zeichnet nur im Gitter, ohne Gelände ({@link Studiobild#eingebettet}). {@link #bild} und
     * {@link #standbild} gibt es dann nicht; die Anwendung nimmt {@link #bild} (den Bildteil) in ihren Rahmen und ruft je
     * Bild {@link #bildLage}.
     */
    public Wellenstudio(Geraet g, Konto konto, Ort ort) { this(g, konto, ort, 0, 0, true); }

    /** Eingebettet (seit WH1)? */
    public final boolean eingebettet;
    /** Größte Tiefe im Gitter für den Zeitschritt (m; seit WH1, NaN: die Tiefe am seeseitigen Rand wie bisher). */
    public volatile double tiefeMax = Double.NaN;

    private Wellenstudio(Geraet g, Konto konto, Ort ort, int breite, int hoehe, boolean eingebettet) {
        this.g = g;
        this.ort = ort;
        this.konto = konto;
        this.eingebettet = eingebettet;
        wasserstand = ort.wasserstand;
        loeser = new Loeser(g, konto, ort.nx, ort.ny, ort.dx, ort.dy, ort.periodischY, ort.z, wasserstand);
        loeser.schwammY = ort.periodischY ? 0 : 30;
        // seit WS3p (Graben B22): Tiefe in den Dispersionsgliedern höchstens 4 dx. Mit 0,5 m und voller Tiefe (bis 7 m) wuchs am
        // Ende der Zone ein Gitterfehler bis |w| ≈ 1e20 m (Wellen 2 ab 40 s, Wellen 1 ab 150 s); mit 2,5 m (5 dx) beide 300 s gut
        // (WS3p), mit 3 m nicht (WS3o). Mit passendem Ziel der Zone (seit WS3q) brach bei 2,5 m eine Zelle in der Brandung nach
        // 300 s (B28), mit 2,0 m (4 dx) hielt Wellen 2 420 s (WS3r). Preis: über 2 m laufen kurze Wellen zu schnell (Tp 7 in 7 m
        // rund 10 %, Tp 5 rund 20 %); in der Brandung genau
        loeser.dispTiefe = 4 * Math.min(ort.dx, ort.dy);
        feld = new Studiofeld(g, konto, loeser.zustand, loeser.nx, loeser.ny, loeser.dx, loeser.dy, loeser.periodischY);
        bild = new Studiobild(g, konto, feld);                                // seit WSF26 mit Kämmen und Form der Lippe
        bild.ort = ort;
        if (eingebettet) {
            bild.eingebettet = true;
            bild.gelaendeAn = false;
            bild.stufen = 7;
            loeser.schwammY = 30;
            himmel = null;
            rahmen = null;
            vergleich = null;
            wetterwerte = null;
            wetter = null;
            teile = List.of();
        } else {
            himmel = new Himmel(g, konto);
            rahmen = new Rahmen(g, konto, breite, hoehe);
            rahmen.belichtung.spitzlicht = true;                           // seit WS5a (WSF17 A): wie ein Fotograf
            vergleich = new Vergleich(g, konto);
            wetterwerte = new Wetterwerte();
            wetter = new Wetterbild(g, konto, wetterwerte);
            wetter.mittelBilder = 32;                                       // seit WS4e: im Standbild über alle Bilder gemittelt
            teile = List.of(bild, himmel, wetter);                        // seit WS4b: das Wetter nach dem Himmel
        }
        seegang();
    }

    /**
     * Die Lage einer Ansicht (Seegang, Wind, Tag, Stunde, Schwebstoff, seit WS5a Wasserstand) und ihr Licht (Sicht,
     * Belichtungskorrektur, Abzug; seit WS4a3), ohne die Kamera; danach {@link #seegang()}.
     */
    public void lage(Ansicht an) {
        hs = an.hs();
        tp = an.tp();
        spreizung = an.spreizung();
        tag = an.datum();
        wind = an.wind();
        stunde = an.stunde();
        bild.schwebstoff = an.schwebstoff();
        if (!eingebettet) {
            himmel.sichtKm = an.sichtKm();
            rahmen.belichtung.blenden = an.blenden();
            rahmen.saettigung = an.saettigung();
            rahmen.weiss = new double[] {an.wbRot(), 1, an.wbBlau()};          // seit WS4d (WSF24 A)
            double[] vf = an.verlauf();                                     // seit WS4h (WSF75 A): Verlaufsfilter der Kamera
            richtung = an.richtung();                                       // seit WS4i (WSF77 A): Laufrichtung des Seegangs
            feld.kappenRichtung = richtung;
            rahmen.verlaufBlenden = vf == null ? 0 : vf[0];
            if (vf != null) { rahmen.verlaufMitte = vf[1]; rahmen.verlaufBreite = vf[2]; }
            wolken(an.wolken());                                            // seit WS4b
        }
        if (wasserstand != an.wasserstand()) {                          // seit WS5a je Ansicht (Sturmflut)
            wasserstand = an.wasserstand();
            loeser.wasserstand(wasserstand);
        }
    }

    /** Neues Spektrum am Rand aus Hs, Tp, Richtung, Spreizung; Wasserstand und Wind ins Bild. */
    public void seegang() {
        double d = Math.max(1, ort.tiefeRand(wasserstand));
        // Wellenzahlen in der Dispersion des Lösers mit begrenzter Tiefe (seit WS3p), sonst passt das Ziel der Zone nicht zur
        // Welle, die der Löser trägt (Tp 7 in 7 m: 9 % zu kurz)
        Wellenfeld f = Wellenfeld.jonswap(hs, tp, richtung, spreizung, d, ort.periodischY ? ort.ny * ort.dy : 0, 20, spreizung > 0 ? 7 : 1, samen,
                loeser.dispTiefe);
        loeser.feld = f;
        double lam = 2 * Math.PI / Wellenfeld.wellenzahl(2 * Math.PI / tp, d, loeser.dispTiefe);
        // Zone 1,2 λ. WS3l nahm 1,8 λ, weil am Zonenende ein Streifen trocken fiel (B22); das verschob den Graben nur. Seit WS3m
        // relaxiert die Zone nur den schwingenden Teil (Loeser.mittelfrei), Mittelwasser und Rückströmung bleiben frei
        loeser.zone = Math.min(0.25 * ort.nx * ort.dx, Math.max(30, 1.2 * lam));
        loeser.anlauf = 2 * tp;
        bild.wellen = new Einzelwellen(f.a, f.omega, f.kx, f.ky, f.phi);
        bild.tiefeDraussen = d;
        lageInsBild();
    }

    private void lageInsBild() {
        double wr = Math.toRadians(windRichtung);
        bild.windXi = wind * Math.cos(wr);
        bild.windZeta = wind * Math.sin(wr);
        bild.wasserstand = wasserstand;
        // seit WS5b: alter Schaum hält bei viel Wind länger (Schaumstreifen, Sturm): 9 s bis 8 m/s, je m/s 1,2 s mehr (Wellen 2
        // mit 18 m/s: 21 s; WS5b mit 1,5 s je m/s: 24 s, die Brandung wurde ganz weiß; WS5d mit 1 s: kaum Decke) [G]
        feld.tauAlt = (9 + 1.2 * Math.max(0, wind - 8)) * ort.schaumHalt;   // seit WS5g je Ort
        feld.weissFaktor = ort.weissBrandung;                            // seit WS5h je Ort
        feld.walzeAb = ort.walzeAb;                                       // seit WS4d je Ort (WSF25 A)
        feld.walzeVoll = ort.walzeVoll;
        feld.brecher = ort.brecher;                                       // seit WSF26 je Ort (WSF43 A)
    }

    /** Schritt des Lösers (s), der für die tiefste Stelle stabil ist. */
    public double dt() {
        double tm = tiefeMax;
        return loeser.dtFuer(0.15, Math.max(1, Double.isNaN(tm) ? ort.tiefeRand(wasserstand) : tm) + 1.5 * hs, 3);
    }

    /** Nimmt den Lauf um so viel Modellzeit auf (Löser in Schritten, dann die Felder des Bilds); gibt die Schritte zurück. */
    public int laufe(Ablauf a, double sekunden) {
        double dt = dt();
        int k = (int) Math.max(1, Math.round(sekunden / dt));
        int r = k;
        double vorher = loeser.zeit;
        while (r > 0) {
            int m = Math.min(r, Loeser.SCHRITTE_MAX);
            loeser.schritte(a, m, dt);
            r -= m;
        }
        feld.schritt(a, loeser.zeit - vorher);
        return k;
    }

    /** Vorlauf ohne Bild: rechnet so viel Modellzeit und wartet. */
    public void vorlauf(double sekunden) {
        double ende = loeser.zeit + sekunden;
        while (loeser.zeit < ende - 1e-9) {
            Ablauf a = new Ablauf(g, g.grafik);
            // je Aufnahme höchstens SCHRITTE_MAX Schritte: Die Einzelwellen der Erzeugungszone liegen in einem Puffer
            laufe(a, Math.min(ende - loeser.zeit, Loeser.SCHRITTE_MAX * dt()));
            g.grafik.einmal(c -> a.aufnehmen(c, null));
        }
    }

    /** Zeitpunkt für Sonne und Himmel. */
    public Instant zeitpunkt() {
        int s = (int) Math.round(stunde * 3600);
        return tag.atTime(LocalTime.ofSecondOfDay(Math.max(0, Math.min(86399, s)))).atZone(ZoneId.of("Europe/Berlin")).toInstant();
    }

    /**
     * Seit WS4b: die Wolken einer Ansicht in die Werte des Wetterbilds. Wind wie die Ansicht, auflandig (er weht zum Land, in
     * Richtung {@link Ort#azimut}); Sicht wie der Himmel; die Wolken stehen (Zeit fest je Ansicht, kein Zug im Standbild).
     */
    public void wolken(Ansicht.Wolken wo) {
        Wetterwerte w = wetterwerte;
        if (w == null) return;
        w.an = wo != null && wo.an();
        sonneFrei = w.an && wo.sonneFrei();
        if (!w.an) return;
        w.bedeckung = wo.bedeckung();
        w.art = wo.art();
        w.hoch = wo.hoch();
        w.basis = wo.basis();
        w.obergrenze = wo.obergrenze();
        w.regen = wo.regen();
        double a = Math.toRadians(ort.azimut);
        w.windOst = wind * Math.sin(a);
        w.windNord = wind * Math.cos(a);
        w.sichtKm = himmel.sichtKm;
        w.nebel = 0;
        w.temperatur = 10;
        w.zugOst = w.zugNord = w.zugHochOst = w.zugHochNord = 0;
    }

    /** Seit WS4b: Werte des Wetters vor einem Bild (Zeit, Boden, Sonne) und die Regler des Himmels wie in der Anwendung (Buehne). */
    private void wetterLage() {
        Wetterwerte w = wetterwerte;
        if (w == null) return;
        if (!w.an || !wetter.an) {
            himmel.wolken = 0;
            himmel.wolkenDiffus = himmel.wolkenSonne = himmel.wolkenStreu = 1;
            return;
        }
        w.zeit = 0;                                                         // fest: die Wolken ziehen nicht (Standbild, jede Ansicht gleich)
        w.uhr = Double.NaN;
        w.boden = wasserstand;
        w.sichtHimmelKm = himmel.sichtKm;
        w.sinSonne = Math.sin(Math.toRadians(himmel.hoeheSonne()));
        double bed = w.bedeckt(), td = w.diffus();
        himmel.wolken = bed;
        himmel.wolkenDiffus = td;
        himmel.wolkenSonne = sonneFrei ? 1 : w.sonne();                     // seit WS4b2: die Sonne in einer Lücke
        himmel.wolkenStreu = 1 - bed * (1 - td);
    }

    /** Seit WS4b2: die Sonne scheint durch eine Lücke auf den Ort ({@link Ansicht.Wolken#sonneFrei}). */
    private volatile boolean sonneFrei;

    /** Modellzeit seit dem vorigen Bild (für die Gischt). */
    private double letzteZeit = Double.NaN;

    /**
     * Seit WH1: Lage und Zeit ins Bild, wie vor jedem Bild nötig (eingebettet ruft die Anwendung das; sonst {@link #bild}).
     */
    public void bildLage() {
        double dz = Double.isNaN(letzteZeit) ? 0 : loeser.zeit - letzteZeit;
        bild.dtGischt = dz > 0 && dz < 0.5 ? dz : 0;
        letzteZeit = loeser.zeit;
        lageInsBild();
        bild.modellzeit = loeser.zeit;
        bild.anlauf = loeser.anlauf > 0 ? Math.tanh(loeser.zeit / loeser.anlauf) : 1;
    }

    /** Nimmt ein Bild in den Ablauf auf (Ziel in der Größe des Rahmens). */
    public void bild(Ablauf a, Blick blick, Bild ziel, double dtBild) {
        if (eingebettet) throw new IllegalStateException("Wellenstudio eingebettet: die Anwendung zeichnet");
        bildLage();
        wetterLage();                                                       // seit WS4b
        rahmen.bild(a, teile, ziel == ausgabe ? List.of() : List.of(vergleich), blick, zeitpunkt(), ziel, dtBild);
    }

    /** Ein Standbild ohne Fenster (der Löser steht), mit angepasster Belichtung. */
    public BufferedImage standbild(Blick blick, int breite, int hoehe) {
        if (eingebettet) throw new IllegalStateException("Wellenstudio eingebettet: die Anwendung zeichnet");
        if (ausgabe == null || ausgabe.breite != breite || ausgabe.hoehe != hoehe) {
            g.ruhe();
            if (ausgabe != null) ausgabe.close();
            ausgabe = new Bild(g, konto, "Studio, Ausgabe", breite, hoehe, Bild.RGBA8S);
            rahmen.groesse(breite, hoehe);
        }
        Blick b = blick.kopie().groesse(breite, hoehe);
        // Gischt: der Löser steht, die Tropfen laufen 1,5 s aus dem Feld an
        bild.gischtLeeren();
        for (int i = 0; i < 45; i++) {
            Ablauf a = new Ablauf(g, g.grafik);
            bild.modellzeit = loeser.zeit;
            bild.gischtSchritt(a, 1.0 / 30);
            g.grafik.einmal(c -> a.aufnehmen(c, null));
        }
        letzteZeit = loeser.zeit;
        // Belichtung: je Bild sofort auf das Ziel aus der Messung von vor zwei Bildern. Seit WS4a4 bis sie steht (mindestens 6,
        // höchstens 30 Bilder): Beim ersten Standbild eines Laufs (Belichtung 0, Tageslicht über dem Rand des Histogramms)
        // pendelte sie nach 6 Bildern noch; Wellen 1 war in WS4a, WS4a2 und WS4a3 rund eine Blende zu hell (Befund B27)
        double ev1 = Double.NaN, ev2 = Double.NaN;
        // seit WS4e (WSF65 B): mit Wolken mindestens 16 Bilder – die Wolken mitteln sich über die Bilder (Wetterbild.mitteln)
        int mind = wetter != null && wetter.an && wetterwerte.an && wetter.mitteln ? 16 : 6;
        for (int i = 0; i < 30; i++) {
            rahmen.belichtung.sofort();
            Ablauf a = new Ablauf(g, g.grafik);
            bild(a, b, ausgabe, 0.5);
            g.grafik.einmal(c -> a.aufnehmen(c, null));
            double ev = rahmen.belichtung.ev();
            if (i >= mind - 1 && Math.abs(ev - ev1) < 0.02 && Math.abs(ev1 - ev2) < 0.02) break;
            ev2 = ev1;
            ev1 = ev;
        }
        float[] px = ausgabe.lies();
        BufferedImage img = new BufferedImage(breite, hoehe, BufferedImage.TYPE_INT_RGB);
        int n = px.length / (breite * hoehe);
        for (int y = 0; y < hoehe; y++)
            for (int x = 0; x < breite; x++) {
                int o = n * (y * breite + x);
                int rr = (int) Math.round(255 * Math.max(0, Math.min(1, px[o]))), gg = (int) Math.round(255 * Math.max(0, Math.min(1, px[o + 1]))),
                        bb = (int) Math.round(255 * Math.max(0, Math.min(1, px[o + 2])));
                img.setRGB(x, y, (rr << 16) | (gg << 8) | bb);
            }
        return img;
    }

    @Override public void close() {
        g.ruhe();
        if (ausgabe != null) ausgabe.close();
        if (vergleich != null) vergleich.close();
        if (rahmen != null) rahmen.close();
        if (wetter != null) wetter.close();
        if (himmel != null) himmel.close();
        bild.close();
        feld.close();
        loeser.close();
    }
}
