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
 *                  Farbvergleich von WS4a3 (ohne Abzug): Wellen 3 +1,4, Wellen 4 +0,8, Wellen 5 −2 [G]
 * @param saettigung Abzug (seit WS4a3): Sättigung nach der Kurve (1 neutral). Die Fotos sind bearbeitet (Polfilter,
 *                  Sättigung): Himmel 1° über der Kimm mit b* −29 gibt keine Luft her; die Szene bleibt physikalisch [G]
 */
public record Ansicht(String name, String referenz, double vorUfer, double laengs, double augenhoehe, double seitlich, double neigung,
                      double bildwinkel, double hs, double tp, double wind, double stunde, double schwebstoff, double spreizung,
                      java.time.LocalDate datum, double sichtKm, double blenden, double saettigung) {

    public static final List<Ansicht> ALLE = List.of(
            new Ansicht("Wellen 1 – Brandung, mehrere Linien", "Wellen1.png", 8, 0.5, 2.0, 0, -3.6, 10, 1.6, 7, 12, 13.5, 0.55, 40, java.time.LocalDate.of(2026, 7, 20), 80, 0, 1.6),
            new Ansicht("Wellen 2 – Sturmflut, breite Brandung", "Wellen2.png", 6, 0.35, 1.7, 3, -1.2, 14, 2.2, 8, 18, 15.0, 0.6, 25, java.time.LocalDate.of(2026, 10, 10), 30, 0, 1.2),
            new Ansicht("Wellen 3 – grüne Kämme", "Wellen3.png", 4, 0.62, 1.7, -8, -3.5, 36, 1.4, 6.5, 11, 16.0, 0.5, 50, java.time.LocalDate.of(2026, 8, 15), 80, 1.4, 1.0),
            new Ansicht("Wellen 4 – Lippe (Tele)", "Wellen4.png", 1, 0.45, 1.6, 0, -2.0, 12, 1.5, 8, 10, 15.5, 0.45, 60, java.time.LocalDate.of(2026, 7, 20), 80, 0.8, 1.5),
            new Ansicht("Wellen 5 – Abendlicht", "Wellen5.png", 3, 0.55, 1.6, 0, -4.0, 32, 1.0, 7, 6, 18.4, 0.4, 50, java.time.LocalDate.of(2026, 10, 10), 30, -2.0, 1.3),
            new Ansicht("Überblick", null, 40, 0.5, 18, 0, -12, 60, 1.6, 7, 12, 14.0, 0.5, 40, java.time.LocalDate.of(2026, 7, 20), 30, 0, 1.0));

    /** Der Blick dieser Ansicht über einem Ort (UTM 32). */
    public Blick blick(Ort o) {
        double xi = o.ufer + vorUfer, zeta = laengs * o.ny * o.dy;
        double zb = o.boden(xi, zeta);
        double a = Math.toRadians(o.azimut);
        Blick b = new Blick();
        b.ost = o.ost0 + xi * Math.sin(a) - zeta * Math.cos(a);
        b.nord = o.nord0 + xi * Math.cos(a) + zeta * Math.sin(a);
        b.hoehe = Math.max(zb, o.wasserstand) + augenhoehe;
        b.richtung = ((o.azimut + 180 + seitlich) % 360 + 360) % 360;
        b.neigung = neigung;
        b.bildwinkel = bildwinkel;
        b.nah = 0.05;
        return b;
    }
}
