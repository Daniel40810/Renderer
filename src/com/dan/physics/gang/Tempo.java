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
 * <li><b>Rad</b> (seit FG2, F327 A): {@link #RAD} m/s auf ebenem Weg [G], auf einem Grasweg mal {@link #RAD_GRASWEG};
 * abseits der Wege, im Wasser, seitwärts und rückwärts wird geschoben. Seit FG3 nach der Leistung, siehe unten.</li>
 * <li><b>Wind</b> (seit FG3, Werkbuch 196, F335 A): Die Kraft des Winds auf die Person ist ½ · ρ · c_w·A · v² mit v der
 * Luft gegen die Person längs ihres Wegs (Gegenwind plus Gehtempo). Gerechnet wird sie wie ein Hang von Kraft durch
 * Gewicht (so Penwarden 1973 für das Gehen gegen den Wind) und geht mit der Steigung in Toblers Funktion. c_w·A =
 * {@link #CWA_FUSS} m² aus rund 60 N bei 15 m/s Gegenwind und 1,5 m/s Gehtempo (Journal of Applied Physiology 2024,
 * Windkanal). Seitenwind bremst nicht [S].</li>
 * <li><b>Rad nach Leistung</b> (seit FG3): Leistung = (Rollen + Hang + Luft) · Tempo, mit {@link #MASSE_RAD} kg Rad,
 * Rollbeiwert {@link #ROLLEN} und c_w·A = {@link #CWA_RAD} m² aufrecht [G]. Die Person tritt mit der Leistung, die auf
 * ebenem Weg ohne Wind das Tempo des Rads gibt (82 W für 5,0 m/s); reicht das am Hang oder gegen den Wind nicht für
 * dieses Tempo, tritt sie stärker, bis {@link #LEISTUNG_MAX} W [G]. Schneller als {@link #RAD_MAX} m/s rollt sie nicht
 * [G]. Ist Fahren langsamer als Schieben, wird geschoben.</li>
 * <li><b>Sturm</b> (seit FG3, F336 A): ab {@link #STURM} m/s Wind am Kopf geht die Person gebückt, mit
 * {@link #STURM_TEMPO} des Tempos [G]; unter {@link #STURM_ENDE} m/s richtet sie sich wieder auf. 20 m/s als Böe nennen
 * Hunt, Poulton und Mumford (1976) als Grenze der Sicherheit.</li>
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
    /** Seit FG3: Dichte der Luft (kg/m³), Fallbeschleunigung (m/s²). */
    public static final double RHO = 1.225, G = 9.81;
    /** Seit FG3: c_w·A eines Menschen, der geht (m²), und auf dem Rad, aufrecht (m²) [G]. */
    public static final double CWA_FUSS = 0.36, CWA_RAD = 0.6;
    /** Seit FG3: Masse des Rads (kg) [G], Rollbeiwert [G], Masse der Person, wenn keine genannt ist (kg). */
    public static final double MASSE_RAD = 18, ROLLEN = 0.008, MASSE = 75;
    /** Seit FG3: so stark tritt die Person höchstens (W) [G]; schneller rollt das Rad nicht (m/s) [G]. */
    public static final double LEISTUNG_MAX = 150, RAD_MAX = 8.0;
    /** Seit FG3 (F336 A): ab diesem Wind am Kopf gebückt (m/s), darunter wieder aufrecht (m/s) [G]; Faktor auf das Tempo [G]. */
    public static final double STURM = 20, STURM_ENDE = 17, STURM_TEMPO = 0.5;

    private Tempo() { }

    /** Toblers Wanderfunktion: Tempo (m/s) bei der Steigung s in Gehrichtung (dh/dx, bergauf positiv). */
    public static double tobler(double s) { return 6 * Math.exp(-3.5 * Math.abs(s + 0.05)) / 3.6; }

    /** Tempo am Hang (m/s), gemütlich oder zügig. */
    public static double hang(double s, boolean zuegig) { return zuegig ? tobler(s) * ZUEGIG / EBEN : tobler(s); }

    /** Seit FG2: Tempo mit dem Rad auf einem Weg (m/s) bei der Steigung s; seit FG3 nach der Leistung, ohne Wind. */
    public static double rad(double s) { return rad(s, RAD); }

    /** Wie oben mit einem eigenen Tempo auf ebenem Weg (m/s). */
    public static double rad(double s, double eben) { return radFahrt(s, 0, eben, MASSE); }

    /** Seit FG3: Leistung (W), mit der das Rad auf ebenem Weg ohne Wind das Tempo eben (m/s) hält. */
    public static double leistung(double eben, double masse) {
        return (ROLLEN * (masse + MASSE_RAD) * G + 0.5 * RHO * CWA_RAD * eben * eben) * eben;
    }

    /**
     * Seit FG3: Tempo des Rads (m/s) nach der Leistung, bei der Steigung s und dem Wind längs des Wegs (m/s, Rückenwind
     * positiv): mit der Leistung für eben; reicht sie nicht für eben, mit bis zu {@link #LEISTUNG_MAX} W, aber nicht
     * schneller als eben; nie über {@link #RAD_MAX} (oder eben, wenn das größer ist).
     */
    public static double radFahrt(double s, double wind, double eben, double masse) {
        double m = masse + MASSE_RAD, a = (ROLLEN + s) * m * G, c = 0.5 * RHO * CWA_RAD, p0 = leistung(eben, masse);
        double v = loese(a, c, wind, p0);
        if (v < eben) v = Math.min(eben, loese(a, c, wind, Math.max(p0, LEISTUNG_MAX)));
        return Math.min(v, Math.max(RAD_MAX, eben));
    }

    /** Das Tempo v, bei dem (a + c · (v − wind) · |v − wind|) · v = p ist (Halbieren zwischen 0 und 40 m/s). */
    private static double loese(double a, double c, double wind, double p) {
        double lo = 0, hi = 40;
        for (int i = 0; i < 40; i++) {
            double v = 0.5 * (lo + hi), rel = v - wind;
            if ((a + c * rel * Math.abs(rel)) * v > p) hi = v;
            else lo = v;
        }
        return lo;
    }

    /** Seit FG3: die Kraft des Winds als Steigung: ½ · ρ · c_w·A · rel · |rel| durch das Gewicht; rel (m/s) ist die Luft gegen die Person. */
    public static double windSteigung(double rel, double masse) { return 0.5 * RHO * CWA_FUSS * rel * Math.abs(rel) / (masse * G); }

    /**
     * Seit FG3: Tempo zu Fuß (m/s) bei der Steigung s, dem Faktor f (Belag, Wasser, Richtung) und dem Wind längs des Wegs
     * (m/s, Rückenwind positiv). Das Tempo steht in seiner eigenen Gleichung (die Luft gegen die Person ist Tempo minus
     * Wind); acht Schritte genügen, sie zieht sich zusammen.
     */
    public static double imWind(double s, boolean zuegig, double f, double wind, double masse) {
        double v = hang(s, zuegig) * f;
        if (wind == 0) return v;
        for (int i = 0; i < 8; i++) v = hang(s + windSteigung(v - wind, masse), zuegig) * f;
        return v;
    }

    /** Seit FG2: Fährt das Rad hier (sonst wird es geschoben)? Auf einem Weg, vorwärts (Kosinus zum Blick über 0,9) und im Trockenen. */
    public static boolean radelt(Gangart art, Belag belag, double tiefe, double cos) {
        return art == Gangart.RAD && (belag == Belag.WEG || belag == Belag.GRASWEG) && !(tiefe > 0.05) && cos > 0.9;
    }

    /**
     * Seit FG3: Fährt das Rad bei dieser Steigung und diesem Wind (wie {@link #radelt}, und das Fahren ist nicht langsamer
     * als das Schieben)?
     */
    public static boolean faehrt(Gangart art, double s, Belag belag, double tiefe, double cos, double rad, double wind, double masse) {
        if (!radelt(art, belag, tiefe, cos)) return false;
        return radFahrt(s, wind, rad, masse) * (belag == Belag.GRASWEG ? RAD_GRASWEG : 1) >= imWind(s, false, belag.faktor * wasser(tiefe) * richtung(cos), wind, masse);
    }

    /**
     * Seit FG2: das Tempo (m/s) aus allem zusammen, für den {@link Geher} und die {@link Wegsuche}: Gangart, Steigung in
     * Gehrichtung, Belag, Wassertiefe (m), zügig, Kosinus des Winkels zwischen Gehrichtung und Blick.
     */
    public static double tempo(Gangart art, double s, Belag belag, double tiefe, boolean zuegig, double cos) { return tempo(art, s, belag, tiefe, zuegig, cos, RAD); }

    /** Wie oben mit einem eigenen Tempo des Rads auf ebenem Weg (m/s). */
    public static double tempo(Gangart art, double s, Belag belag, double tiefe, boolean zuegig, double cos, double rad) {
        return tempo(art, s, belag, tiefe, zuegig, cos, rad, 0, MASSE);
    }

    /** Seit FG3: wie oben, dazu der Wind längs des Wegs (m/s, Rückenwind positiv) und die Masse der Person (kg). */
    public static double tempo(Gangart art, double s, Belag belag, double tiefe, boolean zuegig, double cos, double rad, double wind, double masse) {
        double fuss = imWind(s, zuegig && art == Gangart.FUSS, belag.faktor * wasser(tiefe) * richtung(cos), wind, masse);
        if (radelt(art, belag, tiefe, cos)) {
            double r = radFahrt(s, wind, rad, masse) * (belag == Belag.GRASWEG ? RAD_GRASWEG : 1);
            if (r >= fuss) return r;                                         // sonst wird geschoben
        }
        return fuss;
    }

    /** Seit FG2: das größte Tempo einer Gangart (m/s), für die Schätzung der {@link Wegsuche}; ohne Wind. */
    public static double hoechstens(Gangart art) { return hoechstens(art, RAD); }

    public static double hoechstens(Gangart art, double rad) { return art == Gangart.RAD ? Math.max(Math.max(RAD_MAX, rad), tobler(-0.05)) : tobler(-0.05); }

    /** Faktor im Wasser der Tiefe d (m). */
    public static double wasser(double d) { return d > 0 ? Math.max(KRIECHEN, 1 - d / TIEFE_MAX) : 1; }

    /** Faktor nach dem Kosinus des Winkels zwischen Gehrichtung und Blick. */
    public static double richtung(double cos) { return SEITWAERTS + (1 - SEITWAERTS) * Math.max(0, Math.min(1, cos)); }

    /** Takt (Schritte je s) beim Tempo v (m/s). */
    public static double takt(double v) { return Math.max(1.2, Math.min(3.2, TAKT + TAKT_JE_TEMPO * (v - EBEN))); }
}
