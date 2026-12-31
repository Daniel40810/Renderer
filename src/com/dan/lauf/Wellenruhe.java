package com.dan.lauf;

import com.dan.core.raum.Blick;
import com.dan.render.water.Wassersicht;

/**
 * Seit Amrum L1: Wann dürfen die Wellen ruhen? Die Fläche des Seegangs kostet in jedem Bild Zeit (Clipmap, Schaum, Suchen, das Netz des
 * Wassers), dazu der Neubau daneben – auch, wenn die See hinter Dünen oder Wald liegt. Ist {@link #NACH_S} lang kein Wasser zu sehen
 * ({@link Wassersicht}), ruht sie; kommt Wasser ins Bild, rechnet sie weiter.
 * <p>
 * Als „kein Wasser“ zählt auch, was nur noch als einzelne Punkte zwischen Zweigen oder über einer Düne blinkt: höchstens
 * {@link #ANTEIL} des Bilds (1890 × 702: 132 Bildpunkte). Geweckt wird erst ab dem Doppelten, damit Zweige im Wind die Wellen nicht an-
 * und ausschalten. Zählt die Karte nicht genau, gilt jeder Bildpunkt.
 * <p>
 * Die Zählung kommt {@link Wassersicht#RING} Bilder später. Damit die See nach einem Wechsel der Ansicht nicht für einen Augenblick ohne
 * Wellen dasteht, weckt auch eine schnelle Bewegung: ein Sprung des Auges ({@link #SPRUNG_M} je Bild) oder eine Drehung ab
 * {@link #DREHUNG_JE_S}. Danach gilt wieder {@link #NACH_S}. Nur der Faden der Bilder ruft diese Klasse.
 */
public final class Wellenruhe {
    /** So lange (s auf der Uhr) ohne Wasser im Bild, dann ruhen die Wellen [G]: länger als ein Kamm hinter einer Kante braucht, um wiederzukommen. */
    public static final double NACH_S = 6;
    /** Bis zu diesem Anteil des Bilds gilt Wasser als nicht zu sehen [G]. */
    public static final double ANTEIL = 1 / 10_000.0;
    /** Ab so viel Drehung, Neigung oder Zoom (Grad je s) rechnen sie weiter, bis der Blick steht [G]. */
    public static final double DREHUNG_JE_S = 20;
    /** Ein Weg des Auges (m) von Bild zu Bild, der als Sprung gilt [G]. */
    public static final double SPRUNG_M = 25;

    /** Der Schalter ({@code seegang.ruht = unsichtbar} der Szenendatei); Vorgabe aus: die Wellen rechnen immer. */
    public volatile boolean an;
    /** Zuletzt: die gelesene Zahl der Bildpunkte mit Wasser ({@link Wassersicht#UNBEKANNT}: keine). */
    public volatile long punkte = Wassersicht.UNBEKANNT;
    /** Zur Auskunft: ruhende Bilder und wie oft die Wellen wieder anliefen. */
    public volatile long bilder, geweckt;

    private volatile boolean ruht;
    private long wachNs = Long.MIN_VALUE, vorNs;
    private Blick vor;

    /** Ruhen die Wellen in diesem Bild? */
    public boolean ruht() { return ruht; }

    /** Wecken: neues Szenario, Standbild, Film. */
    public void wecke() {
        ruht = false;
        wachNs = Long.MIN_VALUE;
        vor = null;
        punkte = Wassersicht.UNBEKANNT;
    }

    /**
     * Vor jedem Bild.
     *
     * @param jetztNs Uhr der Bildschleife (ns)
     * @param punkte  Bildpunkte mit Wasser ({@link Wassersicht#lies}); {@link Wassersicht#UNBEKANNT} zählt wie Wasser
     * @param grenze  bis zu so vielen Bildpunkten gilt das Wasser als nicht zu sehen ({@link #ANTEIL}; 0: jeder zählt)
     * @param darf    die Umstände erlauben es (eine Fläche steht, niemand sonst braucht sie)
     */
    public boolean bild(Blick b, long jetztNs, long punkte, long grenze, boolean darf) {
        this.punkte = punkte;
        boolean wasser = punkte < 0 || punkte > (ruht ? 2 * grenze : grenze);
        boolean wach = !an || !darf || wasser || vor == null || schnell(b, jetztNs);
        if (wach) wachNs = jetztNs;
        boolean r = !wach && (jetztNs - wachNs) * 1e-9 >= NACH_S;
        if (ruht && !r) geweckt++;
        ruht = r;
        if (r) bilder++;
        vor = b.kopie();
        vorNs = jetztNs;
        return r;
    }

    private boolean schnell(Blick b, long jetztNs) {
        double dt = Math.max(1e-3, (jetztNs - vorNs) * 1e-9);
        double grad = Math.max(Math.abs(Flaechenwart.winkel(b.richtung - vor.richtung)), Math.max(Math.abs(b.neigung - vor.neigung), Math.abs(b.bildwinkel - vor.bildwinkel)));
        return grad / dt > DREHUNG_JE_S || Math.hypot(Math.hypot(b.ost - vor.ost, b.nord - vor.nord), b.hoehe - vor.hoehe) > SPRUNG_M;
    }
}
