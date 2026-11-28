package com.dan.physics.gespann;

/**
 * Gangarten eines Vierbeiners nach der dynamischen Ähnlichkeit (HalligHooge Werkbuch 179, K1): Zwei Tiere ähnlicher Gestalt
 * gehen ähnlich, wenn ihre Froude-Zahl Fr = v² / (g h) gleich ist (h: Höhe des Hüftgelenks).
 * <ul>
 * <li><b>Gangwechsel</b> vom Schritt in den Trab bei Fr ≈ 0,5 [B: Alexander und Jayes 1983, Alexander 1989].</li>
 * <li><b>Schrittlänge</b> (ein voller Zyklus eines Beins) λ / h = 2,3 · Fr^0,3 [B: Alexander und Jayes 1983];
 * Takt f = v / λ.</li>
 * <li><b>Stützanteil</b> β (Anteil des Zyklus, in dem ein Huf steht): Schritt 0,70 − 0,25 √Fr (0,6 bei Fr = 0,16),
 * Trab 0,45 [G, nach Hildebrand 1965 und Alexander 1984].</li>
 * <li><b>Fußfolge</b>: Schritt im lateralen Viertakt (links hinten, links vorn, rechts hinten, rechts vorn, je ein Viertel
 * versetzt), Trab diagonal (links vorn mit rechts hinten, rechts vorn mit links hinten) [B: Hildebrand 1965].</li>
 * </ul>
 * Beine in der Reihenfolge von {@link Pferdekoerper#beine}: links vorn, rechts vorn, links hinten, rechts hinten.
 */
public final class Gang {
    public static final double G = 9.81;
    /** Froude-Zahl des Wechsels vom Schritt in den Trab [B]. */
    public static final double FR_TRAB = 0.5;
    /** Kleinste Schrittlänge durch h (beim Anfahren und Anhalten) [G]. */
    public static final double LAMBDA_MIN = 0.35;

    public enum Art {
        SCHRITT(new double[] {0.25, 0.75, 0.0, 0.5}, 0.12, 0.10),
        TRAB(new double[] {0.0, 0.5, 0.5, 0.0}, 0.20, 0.16);

        /** Aufsetzen je Bein als Anteil des Zyklus (links vorn, rechts vorn, links hinten, rechts hinten). */
        public final double[] versatz;
        /** Hub des Hufs im Schwung vorn und hinten (m) [G]. */
        public final double hubVorn, hubHinten;

        Art(double[] versatz, double hubVorn, double hubHinten) {
            this.versatz = versatz;
            this.hubVorn = hubVorn;
            this.hubHinten = hubHinten;
        }
    }

    private Gang() { }

    public static double froude(double v, double h) { return v * v / (G * h); }

    /** Gangart bei der Geschwindigkeit v (m/s) und Hüfthöhe h (m). */
    public static Art art(double v, double h) { return froude(v, h) < FR_TRAB ? Art.SCHRITT : Art.TRAB; }

    /** Schrittlänge λ (m) nach Alexander und Jayes, nicht unter LAMBDA_MIN · h. */
    public static double schrittlaenge(double v, double h) {
        double fr = froude(v, h);
        return h * Math.max(LAMBDA_MIN, 2.3 * Math.pow(fr, 0.3));
    }

    /** Takt f = v / λ (Zyklen je Sekunde). */
    public static double takt(double v, double h) { return Math.abs(v) / schrittlaenge(v, h); }

    /** Stützanteil β. */
    public static double stuetzanteil(Art a, double v, double h) {
        double fr = froude(v, h);
        return a == Art.SCHRITT ? Math.max(0.55, 0.70 - 0.25 * Math.sqrt(fr)) : 0.45;
    }
}
