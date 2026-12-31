package com.dan.lauf;

import java.io.File;
import java.time.Instant;

/**
 * Eine benannte Quelle für das Bild (Werkbuch HalligHooge Teil B, B.3; F70 A, F71 A): ein abgelegter Lauf
 * ({@link #archiv}) oder ein Lauf, der neben dem Bild rechnet ({@link #live()}), dazu womit die Bühne beginnt.
 * Gelesen aus einer Szenendatei ({@link Szenen}).
 */
public final class Szenario {
    public final String schluessel, name;
    /** Ordner eines abgelegten Laufs; null: live. */
    public final File archiv;
    /** Live: Start des Laufs (UTC), Stufen wie in {@link Lauf.Einstellung#stufen(String)}, G3 als Fenster (null: ganz). */
    public final Instant start;
    public final String stufen;
    public final int[] fenster3;
    /** Szenenzeit beim Öffnen (null: der erste Stand des Archivs bzw. der Start des Laufs). */
    public final Instant beginn;
    /** Zeitraffer beim Öffnen. */
    public final double zeitraffer;
    /** Schlüssel der ersten Ansicht (null: der Blick bleibt). */
    public final String ansicht;
    /** Schwebstoff der Szene (g/m³; seit P9b): gilt, wo kein Netz des Sediments die Trübung gibt; NaN: die Vorgabe der Optik. */
    public double schwebstoff = Double.NaN;
    /** Seit P9c, nur live: Der Lauf rechnet das Sediment mit (Trübung am Ort, Rippel, Boden mit Rückwirkung). */
    public boolean sediment;
    /** Seit S7b-2 (Seegang Werkbuch 88): die Schwimmer des Szenarios (leer: keine). */
    public java.util.List<Schwimmerangabe> schwimmer = java.util.List.of();
    /** Seit K3 (Werkbuch HalligHooge 181): die Pferdebusse ({@code kutschen.*} der Szenendatei); null: keine. */
    public Kutschenangabe kutschen;
    /**
     * Seit S7d4 (Seegang Werkbuch 92, SF121 A): Mitte der Körperfläche (UTM Ost, Nord) aus {@code seegang.koerper} der
     * Szenendatei oder {@code szenario.<name>.koerper}; null: aus den Plätzen der Schwimmer (Flotte.koerpermitte).
     */
    public double[] koerper;
    /**
     * Seit Wetter W4 (Wetter-Werkbuch 7, WF29 A): das Wetter der Szene ({@code szenario.<name>.wetter}): {@code live},
     * {@code aus}, {@code lage <Lage>} (freie Regie ab der Lage) oder der Name eines Regiebuchs (com.dan.weather.Scenario
     * oder der Ablage); null: die Vorgabe der Anwendung (live, WF28 A).
     */
    public String wetter;
    /**
     * Seit W4 (WF30 A): woher der Wind für Bild und Physik kommt: {@code szene} (die Regie folgt dem Wind des Archivs oder
     * des Laufs) oder {@code regie} (der Wind der Regie treibt Wasser, Seegang am Auge, Bewuchs, Kutschen und Ton); null:
     * Wetter live oder Szenen ohne Archiv {@code regie}, sonst {@code szene}.
     */
    public String wetterWind;
    /**
     * Seit Amrum E1: Belichtung nach dem Licht ({@code Belichtung.nachLicht}) aus {@code belichtung = licht} der Szenendatei oder
     * {@code szenario.<name>.belichtung}; Vorgabe {@code mittel} (wie bisher).
     */
    public boolean belichtungLicht;
    /** Seit Amrum E1: dabei die Albedo der gedachten Fläche ({@code belichtung.albedo}); NaN: die Vorgabe der Belichtung. */
    public double belichtungAlbedo = Double.NaN;
    /** Seit Amrum E1: Bewuchs sparsam zeichnen ({@code Bewuchsbild.sparsam}) aus {@code bewuchs.sparsam = an}; Vorgabe aus. */
    public boolean bewuchsSparsam;
    /** Seit Amrum K1: Schatten nur von Häusern, Wegen und Laternen, deren Schatten im Bild zu sehen sein kann ({@code Hausbild.schattenSparsam}) aus {@code haeuser.schatten = sparsam}; Vorgabe aus. */
    public boolean schattenSparsam;
    /** Seit Amrum L1: die Wellen ruhen, solange im Bild kein Wasser zu sehen ist ({@link Wellenruhe}) aus {@code seegang.ruht = unsichtbar}; Vorgabe aus. */
    public boolean wellenRuhen;
    /** Seit Amrum L1: der Schaum im Zeitraffer in einem Teilschritt je Bild ({@code Schaumfeld.sparsam}) aus {@code seegang.schaum = sparsam}; Vorgabe aus. */
    public boolean schaumSparsam;
    /** Seit Amrum I1: die Himmelsansicht im Zeitraffer seltener rechnen und überblenden ({@code Himmel.weich}) aus {@code himmel.uebergang = weich}; Vorgabe aus. */
    public boolean himmelWeich;
    /** Seit Amrum H1: feine Gehölze ({@code Bewuchsbild.fein}) aus {@code bewuchs.baeume = fein}; Vorgabe die bisherigen. */
    public boolean bewuchsFein;
    /** Seit Amrum F1: der bedeckte Himmel aus der Sonne nach der Luft ({@code Himmel.wolkenLuft}) aus {@code wolken.luft = an}; Vorgabe aus. */
    public boolean wolkenLuft;
    /** Seit Amrum F1: die Schwimmer erst setzen, wenn das Wasser da ist ({@code Flotte.startMitPegel}) aus {@code schwimmer.start = pegel}; Vorgabe {@code sofort}. */
    public boolean schwimmerMitPegel;

    public Szenario(String schluessel, String name, File archiv, Instant start, String stufen, int[] fenster3, Instant beginn, double zeitraffer, String ansicht) {
        this.schluessel = schluessel;
        this.name = name;
        this.archiv = archiv;
        this.start = start;
        this.stufen = stufen;
        this.fenster3 = fenster3;
        this.beginn = beginn;
        this.zeitraffer = zeitraffer;
        this.ansicht = ansicht;
    }

    public boolean live() { return archiv == null; }

    @Override public String toString() { return name; }
}
