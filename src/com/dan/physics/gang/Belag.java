package com.dan.physics.gang;

/**
 * Worauf man geht, mit dem Faktor auf das Tempo (HalligHooge Werkbuch 192, 5.1). Auf Wegen 1,0; abseits 3/5 nach Tobler
 * (1993); Grasweg, Sand und Watt gestaltet [G].
 */
public enum Belag {
    WEG(1.0), GRASWEG(0.8), ABSEITS(0.6), SAND(0.6), WATT(0.5);

    /** Faktor auf das Tempo des Hangs. */
    public final double faktor;

    Belag(double faktor) { this.faktor = faktor; }
}
