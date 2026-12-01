package com.dan.physics.gang;

/**
 * Worauf man geht, mit dem Faktor auf das Tempo (HalligHooge Werkbuch 192, 5.1). Auf Wegen 1,0; abseits 3/5 nach Tobler
 * (1993); Grasweg, Sand und Watt gestaltet [G].
 * <p>
 * Seit FG3 (Werkbuch 196, F331 A, F333 A): das Watt nach seinem Boden. {@link #SANDWATT} trägt (Faktor 0,8 [G]),
 * {@link #MISCHWATT} ab 10 % Schlick (0,6 [G]) und {@link #SCHLICK} ab 50 % (0,35 [G]) geben nach: Die Person sinkt um
 * {@link #sinkt} m ein [G]. {@link #STEIN} sind Steinbuhnen und Deckwerk: übersteigbar, langsam (0,3 [G]). {@link #WATT}
 * bleibt für das Bett der Gräben und Priele im Land und für Orte ohne Angabe zum Boden. Die Messungen zum Gehen auf Sand
 * (Lejeune, Willems, Heglund 1998: 2,1- bis 2,7-fache Energie auf losem Sand) geben den Aufwand, nicht das Tempo; die
 * Faktoren hier sind gestaltet.
 */
public enum Belag {
    WEG(1.0, 0), GRASWEG(0.8, 0), ABSEITS(0.6, 0), SAND(0.6, 0), WATT(0.5, 0),
    SANDWATT(0.8, 0), MISCHWATT(0.6, 0.05), SCHLICK(0.35, 0.20), STEIN(0.3, 0);

    /** Seit FG3: Anteil des Schlicks (feiner als 63 µm), ab dem das Watt Mischwatt und ab dem es Schlickwatt ist. */
    public static final double MISCH_AB = 0.10, SCHLICK_AB = 0.50;

    /** Faktor auf das Tempo des Hangs. */
    public final double faktor;
    /** Seit FG3: so tief sinkt die Person ein (m) [G]. */
    public final double sinkt;

    Belag(double faktor, double sinkt) {
        this.faktor = faktor;
        this.sinkt = sinkt;
    }

    /** Seit FG3: das Watt nach dem Anteil des Schlicks (0 … 1); NaN: ohne Angabe {@link #WATT}. */
    public static Belag watt(double schlick) {
        return Double.isNaN(schlick) ? WATT : schlick >= SCHLICK_AB ? SCHLICK : schlick >= MISCH_AB ? MISCHWATT : SANDWATT;
    }

    /** Seit FG3: Watt in einer seiner Arten? */
    public boolean watt() { return this == WATT || this == SANDWATT || this == MISCHWATT || this == SCHLICK; }
}
