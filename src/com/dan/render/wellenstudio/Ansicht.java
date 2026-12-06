package com.dan.render.wellenstudio;

import com.dan.core.raum.Blick;
import java.util.List;

/**
 * Eine Kamera-Voreinstellung des Studios (Wellenstudio WS1): wo man steht und wohin man sieht, passend zu einem
 * Referenzbild ({@code HalligHooge/docs/img/Wellen*.png}), dazu die Lage, die das Foto zeigt (Seegang, Wind, Stunde).
 * Lage und Winkel sind aus den Fotos geschätzt (Horizont im Bild, Brennweite) [G].
 *
 * @param name       Anzeige
 * @param referenz   Dateiname des Referenzbilds oder null
 * @param vorUfer    Lage des Auges zur Uferlinie (m; positiv landwärts, negativ im Wasser)
 * @param laengs     Lage längs der Küste (Anteil von L_y)
 * @param augenhoehe Augenhöhe über dem Boden (m)
 * @param seitlich   Blick gegen die Normale zur See (Grad; positiv nach links an der Küste entlang)
 * @param neigung    Neigung (Grad, über dem Horizont positiv)
 * @param bildwinkel senkrechter Bildwinkel (Grad). Wellen 1 und 2 seit WS3a Tele (10° und 14°, vorher 34° und 38°): Auf den
 *                   Fotos stehen die Brecherlinien fast gleich weit auseinander über das ganze Bild, unten Sand und Auflauf;
 *                   das geht nur mit langer Brennweite. Mit 34° lagen alle Linien zwischen 50 und 160 m in 2° unter der Kimm
 *                   (Messung WS3a: es bricht über die ganze Zone von 110 m bis zum Strand) [G]
 * @param datum Tag des Fotos, wie sein Licht aussieht (seit WS4a, WSF11 A): Wellen 1 und 4 Hochsommer (hohe Sonne, tiefblauer
 *              Himmel), Wellen 3 August, Wellen 2 Herbststurm, Wellen 5 Oktober (18:24 kurz vor Sonnenuntergang) [G]
 * @param spreizung Richtungsstreuung s (cos^2s) am Rand des Gebiets; am Strand sind die Kämme durch Refraktion lang, s um
 *                  40–60 (seit WS1d; vorher galt für alle s = 12, zu kurze Kämme) [G]
 * @param hs, tp     Seegang (m, s); wind (m/s, auflandig); stunde (Ortszeit MEZ) und Bedeckung 0..1
 * @param sichtKm   Sichtweite der Luft (km; seit WS4a3, WSF14 A). WS4a2 maß: klare Luft macht den Himmel dunkler, aber nicht
 *                  blauer; je Ansicht nach dem Wetter des Fotos: Hochsommer klar (80 km), Herbst und Abend 30 km. Nur diese
 *                  beiden Werte liegen gerechnet in ~/.hallighooge/luft; jeder andere rechnet beim ersten Mal rund 13 min [G]
 * @param blenden   Belichtungskorrektur (Blenden, seit WS4a3), wie der Fotograf sie wählt. Die Belichtung misst auf Wasser und
 *                  Gelände und legt ihr Mittel auf Mittelgrau. Ist das Wasser im Studio dunkler als im Foto (weniger Schaum),
 *                  wird der Himmel zu hell (Wellen 5) oder alles zu grau (Wellen 4). Gestellt in WS4a4 nach dem Himmel im
 *                  Farbvergleich von WS4a3 (ohne Abzug): Wellen 3 +1,4, Wellen 4 +0,8, Wellen 5 −2 [G]. Seit WS5a misst das Studio
 *                  wie ein Fotograf ({@code Belichtung.spitzlicht}); die Korrektur ist wieder 0 und wird neu gestellt
 * @param wasserstand Ruhewasserspiegel (m NHN, seit WS5a, WSF16 A): Wellen 2 als Sturmflut rund +1,5 m [G]; Wellen 1 seit WS5g
 *                  bei −0,5 m (Ebbe: über den Bänken bricht es öfter, mehrere Linien; WSF20 A) [G]; die Kamera steht
 *                  dann {@code vorUfer} von der Uferlinie bei diesem Wasserstand ({@link Ort#uferBei})
 * @param ort       {@link #GERADE} oder {@link #STEIL} (seit WS5c, B26): Wellen 3, 4 und 5 zeigen Brecher 10–20 m vor der
 *                  Kamera, das gibt nur ein steiler Strand ohne Bänke. Dazu ist ihr Bildaufbau nachgemessen (WS5c): Kimm im
 *                  Foto bei Wellen 3 auf 0,35, bei Wellen 5 auf 0,11 der Höhe (Neigung −5,6° und −12,6°); Wellen 3 blickt
 *                  20° nach Norden (sonst blendet die Sonne von vorn), Wellen 5 20° nach Süden zur Sonne. Wellen 3 und 5 stehen 10
 *                  und 8 m hinter der Wasserlinie: unten im Foto nasser Sand (WS5d; Wellen 3 seit WS5h 6 m, mit 10 m war das Feld
 *                  Wasser schon Strand). Wellen 5 seit WS5h um 18:30 (Sonne 0,6° über der Kimm wie im Foto, Azimut 257°), Blick
 *                  13° nach Süden, die Sonne in der Mitte [G]. Wellen 4 seit WS4c1 (WSF22 A) 0,5 statt 2 m hinter der
 *                  Wasserlinie: die Welle füllt das Tele mehr, wie im Foto [G]. Wellen 5 seit WS4c2 (WSF21 A) um 18:03: Im Foto steht
 *                  die Sonne über dem Bildrand (oben Mitte überstrahlt, keine Scheibe an der Kimm), also über 3,4°; mit 4,5° trägt
 *                  sie die Glitzerbahn bis vor die Kamera. Bei 1° (18:30) kamen durch den Dunst rund 40 lx an, eine Bahn gab es nicht
 *                  (WS4c1). Blick 20° nach Süden, die Bahn 0,54 der Breite wie im Foto [G]
 * @param saettigung Abzug (seit WS4a3): Sättigung nach der Kurve (1 neutral). Die Fotos sind bearbeitet (Polfilter,
 *                  Sättigung): Himmel 1° über der Kimm mit b* −29 gibt keine Luft her; die Szene bleibt physikalisch [G]
 * @param wbRot, wbBlau Weißabgleich (seit WS4d, WSF24 A): Verstärkung von Rot und Blau gegen Grün vor der Kurve, wie die
 *                  Kamera (1 neutral). Wellen 5 nach der Messung in WS4d1: Die Kette gab fürs Foto R ×1,81 / B ×2,13 (Himmel) und
 *                  R ×1,12 / B ×2,34 (Wasser), im Mittel R ×1,43 / B ×2,23; aus dem HDR-Bild nachgerechnet trifft R ×1,45 / B ×1,9
 *                  beide Felder am besten (ΔE 24 und 9 statt 30 und 23). Ein Abgleich für beide geht nicht ganz: Im Foto ist der
 *                  Himmel viel röter als das Wasser, in der Szene fast gleich [G]. Seit WS4i (WSF78 A) R ×1,17 / B ×1,94: das Mittel
 *                  (Logarithmus) über Himmel, Wasser und Weiß (Brecher) am Stand des Fotos mit Verlaufsfilter (WS4h2: Himmel R ×1,81 /
 *                  B ×2,13, Wasser R ×1,27 / B ×1,48, Brecher R ×0,69 / B ×2,31); mit 1,45 / 1,9 war das Weiß rosa (B113). Seit WS4j
 *                  (WSF81 A) R ×1,90 / B ×1,88: das kleinste mittlere ΔE76 über Himmel, Wasser und Brecher aus dem HDR-Bild am Stand des
 *                  Fotos ({@code lauf.demo.Weissabgleich}: Mittel 16,2 gegen 17,3 mit 1,45 / 1,9 und 19,5 mit 1,17 / 1,94); das Weiß ist
 *                  damit wieder röter (Brecher ΔE 20), Himmel und Wasser treffen besser (10 und 18)
 * @param wolken    Wolken der Ansicht (seit WS4b, Werkbuch Wellenstudio 23, WSF12 A): Wetterlage für das Wetterbild der Anwendung
 *                  (render.wetter) im Messwerkzeug. Wellen 1, 3, 4 und 5 zeigen heiteren Himmel ohne Wolken ({@link Wolken#KEINE});
 *                  Wellen 2 Herbststurm: über der Kimm eine dunkle Decke aus Haufen und Schichtwolken mit Lücken [G]. Seit WS4b2
 *                  Rückseitenwetter: Schauerwolken (Cumulonimbus, Bedeckung 0,55), die Sonne in einer Lücke, klare Luft (Sicht 80
 *                  statt 30 km): Im Foto steht die Brandung hell in der Sonne vor dunklen Wolken und tiefblauen Lücken (Lauf WS4b1:
 *                  mit der Sonne gedämpft wie unter der mittleren Decke war die Brandung gegen den Himmel dreimal zu dunkel) [G]
 */
public record Ansicht(String name, String referenz, double vorUfer, double laengs, double augenhoehe, double seitlich, double neigung,
                      double bildwinkel, double hs, double tp, double wind, double stunde, double schwebstoff, double spreizung,
                      java.time.LocalDate datum, double sichtKm, double blenden, double saettigung, double wasserstand, String ort,
                      double wbRot, double wbBlau, Wolken wolken) {

    /**
     * Wolken einer Ansicht (seit WS4b): Bedeckung 0 … 1, Art wie {@code Wetterwerte.art} (0 Cumulus, 1 Stratocumulus, 2 Stratus,
     * 3 Nimbostratus, 4 Cumulonimbus), hohe Wolken 0 … 1, Basis und Obergrenze (m), Regen (mm/h); seit WS4b2 {@code sonneFrei}: die
     * Sonne scheint durch eine Lücke auf den Ort (der Himmel schwächt sie nicht um die mittlere Durchlässigkeit der Decke). Alle
     * Werte gesetzt [G].
     */
    public record Wolken(double bedeckung, int art, double hoch, double basis, double obergrenze, double regen, boolean sonneFrei) {
        public static final Wolken KEINE = new Wolken(0, 0, 0, 1200, 2400, 0, false);
        public boolean an() { return bedeckung > 0 || hoch > 0; }
    }

    /** Orte der Ansichten (seit WS5c): der gerade Strand mit zwei Sandbänken, der steile Strand mit Shorebreak. */
    public static final String GERADE = "gerade", STEIL = "steil";

    /**
     * Verlaufsfilter der Kamera (seit WS4h, Werkbuch Wellenstudio 27, WSF75 A): {Blenden, Mitte, Breite} wie
     * {@code Rahmen.verlaufBlenden} usw., oder null. Wellen 5: Im Foto liegen Himmel und Wasser 2,5 Blenden näher beieinander als
     * in der Szene (WS4g1, Befund B110) – wie mit einem Grauverlauf über der Kimm (Kimm im Foto auf 0,11 der Höhe), weich bis
     * 0,36. Die Szene bleibt physikalisch [G].
     */
    /**
     * Laufrichtung des Seegangs (seit WS4i, Werkbuch Wellenstudio 28, WSF77 A), Grad gegen +ξ, positiv längs +ζ (im Bild nach
     * rechts). Wellen 4: −8° – die Welle bricht längs des Kamms nacheinander, rechts zuerst wie im Foto (WS4h2: grüne Front unter
     * dem Schleier, Lippe rollt ein; 15° gab ein weißes Feld). Sonst 0 (senkrecht zur Küste) [G].
     */
    public double richtung() {
        return "Wellen4.png".equals(referenz) ? -8 : 0;
    }

    public double[] verlauf() {
        return "Wellen5.png".equals(referenz) ? new double[] {2.5, 0.11, 0.25} : null;
    }

    /** Der Ort dieser Ansicht auf einem Gitter (seit WS5c); Lage wie der gerade Strand des Studios. */
    public Ort ortBauen(int nx, int ny, double dx) {
        return STEIL.equals(ort) ? Ort.steil(nx, ny, dx, 0.0, 7.0, 465_400, 6_048_800, 90) : Ort.gerade(nx, ny, dx, 0.0, 7.0, 465_400, 6_048_800, 90);
    }


    public static final List<Ansicht> ALLE = List.of(
            new Ansicht("Wellen 1 – Brandung, mehrere Linien", "Wellen1.png", 8, 0.5, 2.0, 0, -3.6, 10, 1.6, 7, 12, 13.5, 0.55, 40, java.time.LocalDate.of(2026, 7, 20), 80, 0, 1.6, -0.5, GERADE, 1, 1, Wolken.KEINE),
            new Ansicht("Wellen 2 – Sturmflut, breite Brandung", "Wellen2.png", 6, 0.35, 1.7, 3, -1.2, 14, 2.2, 8, 18, 15.0, 0.6, 25, java.time.LocalDate.of(2026, 10, 10), 80, 0, 1.2, 1.5, GERADE, 1, 1, new Wolken(0.55, 4, 0.2, 800, 6800, 0, true)),
            new Ansicht("Wellen 3 – grüne Kämme", "Wellen3.png", 6, 0.62, 1.7, 20, -5.6, 36, 1.4, 6.5, 11, 16.0, 0.5, 50, java.time.LocalDate.of(2026, 8, 15), 80, 1.0, 1.0, 0, STEIL, 1, 1, Wolken.KEINE),
            new Ansicht("Wellen 4 – Lippe (Tele)", "Wellen4.png", 0.5, 0.45, 1.3, 0, -2.2, 12, 1.5, 8, 10, 15.5, 0.45, 60, java.time.LocalDate.of(2026, 7, 20), 80, 0, 1.5, 0, STEIL, 1, 1, Wolken.KEINE),
            new Ansicht("Wellen 5 – Abendlicht", "Wellen5.png", 8, 0.55, 1.6, -20, -12.6, 32, 1.0, 7, 6, 18.05, 0.4, 50, java.time.LocalDate.of(2026, 10, 10), 30, 0, 1.3, 0, STEIL, 1.90, 1.88, Wolken.KEINE),
            new Ansicht("Überblick", null, 40, 0.5, 18, 0, -12, 60, 1.6, 7, 12, 14.0, 0.5, 40, java.time.LocalDate.of(2026, 7, 20), 30, 0, 1.0, 0, GERADE, 1, 1, Wolken.KEINE));

    /**
     * Dieselbe Ansicht von einem anderen Stand (seit WS4e, Werkbuch Wellenstudio 24, WSF66 B): Lage zur Uferlinie
     * ({@code vorUfer}, m, positiv landwärts) und längs der Küste ({@code laengs}); alles andere bleibt.
     */
    public Ansicht mitStand(double vorUfer, double laengs) {
        return new Ansicht(name, referenz, vorUfer, laengs, augenhoehe, seitlich, neigung, bildwinkel, hs, tp, wind, stunde, schwebstoff, spreizung,
                datum, sichtKm, blenden, saettigung, wasserstand, ort, wbRot, wbBlau, wolken);
    }

    /** Der Blick dieser Ansicht über einem Ort (UTM 32), beim Wasserstand der Ansicht. */
    public Blick blick(Ort o) { return blick(o, wasserstand); }

    /** Der Blick bei einem Wasserstand (seit WS5a): {@code vorUfer} von der Uferlinie bei diesem Wasserstand. */
    public Blick blick(Ort o, double ws) {
        double zeta = laengs * o.ny * o.dy, xi = o.uferBei(ws, zeta) + vorUfer;
        double zb = o.boden(xi, zeta);
        double a = Math.toRadians(o.azimut);
        Blick b = new Blick();
        b.ost = o.ost0 + xi * Math.sin(a) - zeta * Math.cos(a);
        b.nord = o.nord0 + xi * Math.cos(a) + zeta * Math.sin(a);
        b.hoehe = Math.max(zb, ws) + augenhoehe;
        b.richtung = ((o.azimut + 180 + seitlich) % 360 + 360) % 360;
        b.neigung = neigung;
        b.bildwinkel = bildwinkel;
        b.nah = 0.05;
        return b;
    }
}
