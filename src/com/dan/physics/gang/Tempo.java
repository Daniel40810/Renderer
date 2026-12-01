package com.dan.physics.gang;

/**
 * Das Tempo eines Fußgängers (HalligHooge Werkbuch 192, 5.1 und 5.2): Hang nach Toblers Wanderfunktion, Belag
 * ({@link Belag}), Wasser und Richtung gegen den Blick. Alles Zahlen, ohne Zustand.
 * <ul>
 * <li><b>Hang:</b> W = 6 · exp(−3,5 · |S + 0,05|) km/h mit S der Steigung in Gehrichtung (Tobler 1993, aus den Daten von
 * Imhof): eben 5,04 km/h = 1,40 m/s, am schnellsten bei 5 % bergab (6 km/h).</li>
 * <li><b>Zügig:</b> {@link #ZUEGIG} m/s auf ebenem Weg [G], am Hang im selben Verhältnis.</li>
 * <li><b>Wasser:</b> 1 − d / {@link #TIEFE_MAX} [G], aber nie unter {@link #KRIECHEN} [G]: Wer im tiefen Wasser steht,
 * kommt langsam wieder heraus (die Richtungen sperrt der {@link Geher}).</li>
 * <li><b>Richtung:</b> seitwärts und rückwärts {@link #SEITWAERTS} des Tempos [G], dazwischen mit dem Kosinus.</li>
 * <li><b>Takt:</b> 2,0 Schritte je Sekunde bei 1,40 m/s (Hirasaki u. a. 1999; MacDougall und Moore 2005), mit dem Tempo
 * 0,56 Schritte je Sekunde je m/s mehr oder weniger (Gerade durch 1,5 Hz bei 0,6 m/s und 2,4 Hz bei 2,2 m/s, die Werte
 * vom Laufband bei MacDougall und Moore).</li>
 * <li><b>Rad</b> (seit FG2, F327 A): {@link #RAD} m/s auf ebenem Weg [G], am Hang im selben Verhältnis wie das Gehen, auf
 * einem Grasweg mal {@link #RAD_GRASWEG}; abseits der Wege, im Wasser, seitwärts und rückwärts wird geschoben.</li>
 * </ul>
 */
public final class Tempo {
    /** Tempo auf ebenem Weg (m/s): Tobler bei S = 0. */
    public static final double EBEN = tobler(0);
    /** Zügig auf ebenem Weg (m/s) [G]. */
    public static final double ZUEGIG = 3.0;
    /** Tiefe, ab der es nicht weiter hineingeht (m): Hüfte [G]. */
    public static final double TIEFE_MAX = 0.9;
    /** Kleinster Faktor im Wasser [G]. */
    public static final double KRIECHEN = 0.15;
    /** Faktor seitwärts und rückwärts [G]. */
    public static final double SEITWAERTS = 0.6;
    /** Takt bei {@link #EBEN} (Schritte je s) und seine Änderung mit dem Tempo (Schritte je s je m/s). */
    public static final double TAKT = 2.0, TAKT_JE_TEMPO = 0.5625;
    /** Seit FG2 (F327 A): mit dem Rad auf ebenem Weg (m/s) [G]; Faktor auf einem Grasweg [G]. */
    public static final double RAD = 5.0, RAD_GRASWEG = 0.6;

    private Tempo() { }

    /** Toblers Wanderfunktion: Tempo (m/s) bei der Steigung s in Gehrichtung (dh/dx, bergauf positiv). */
    public static double tobler(double s) { return 6 * Math.exp(-3.5 * Math.abs(s + 0.05)) / 3.6; }

    /** Tempo am Hang (m/s), gemütlich oder zügig. */
    public static double hang(double s, boolean zuegig) { return zuegig ? tobler(s) * ZUEGIG / EBEN : tobler(s); }

    /** Seit FG2: Tempo mit dem Rad auf einem Weg (m/s): wie der Hang das Gehen ändert, so das Fahren [G]. */
    public static double rad(double s) { return rad(s, RAD); }

    /** Wie oben mit einem eigenen Tempo auf ebenem Weg (m/s). */
    public static double rad(double s, double eben) { return tobler(s) * eben / EBEN; }

    /** Seit FG2: Fährt das Rad hier (sonst wird es geschoben)? Auf einem Weg, vorwärts (Kosinus zum Blick über 0,9) und im Trockenen. */
    public static boolean radelt(Gangart art, Belag belag, double tiefe, double cos) {
        return art == Gangart.RAD && (belag == Belag.WEG || belag == Belag.GRASWEG) && !(tiefe > 0.05) && cos > 0.9;
    }

    /**
     * Seit FG2: das Tempo (m/s) aus allem zusammen, für den {@link Geher} und die {@link Wegsuche}: Gangart, Steigung in
     * Gehrichtung, Belag, Wassertiefe (m), zügig, Kosinus des Winkels zwischen Gehrichtung und Blick.
     */
    public static double tempo(Gangart art, double s, Belag belag, double tiefe, boolean zuegig, double cos) { return tempo(art, s, belag, tiefe, zuegig, cos, RAD); }

    /** Wie oben mit einem eigenen Tempo des Rads auf ebenem Weg (m/s). */
    public static double tempo(Gangart art, double s, Belag belag, double tiefe, boolean zuegig, double cos, double rad) {
        if (radelt(art, belag, tiefe, cos)) return rad(s, rad) * (belag == Belag.GRASWEG ? RAD_GRASWEG : 1);
        return hang(s, zuegig && art == Gangart.FUSS) * belag.faktor * wasser(tiefe) * richtung(cos);
    }

    /** Seit FG2: das größte Tempo einer Gangart (m/s), für die Schätzung der {@link Wegsuche}: 5 % bergab auf einem Weg. */
    public static double hoechstens(Gangart art) { return hoechstens(art, RAD); }

    public static double hoechstens(Gangart art, double rad) { return art == Gangart.RAD ? Math.max(rad(-0.05, rad), tobler(-0.05)) : tobler(-0.05); }

    /** Faktor im Wasser der Tiefe d (m). */
    public static double wasser(double d) { return d > 0 ? Math.max(KRIECHEN, 1 - d / TIEFE_MAX) : 1; }

    /** Faktor nach dem Kosinus des Winkels zwischen Gehrichtung und Blick. */
    public static double richtung(double cos) { return SEITWAERTS + (1 - SEITWAERTS) * Math.max(0, Math.min(1, cos)); }

    /** Takt (Schritte je s) beim Tempo v (m/s). */
    public static double takt(double v) { return Math.max(1.2, Math.min(3.2, TAKT + TAKT_JE_TEMPO * (v - EBEN))); }
}
