package com.dan.aufbereitung.bauwerke;

/**
 * Kopie aus Sylt v1.0 ({@code sylt.scene.Site}, seit Sylt 2 U9a): nur der Raum der Szene (Ursprung am Quermarkenfeuer),
 * die Orte der Türme und die Wasserlinie – was {@link Bauwerke} braucht. Ohne Breite und Länge.
 */
public final class Site {
    private Site() { }

    /** Ursprung der Szene von v1.0: das Quermarkenfeuer Rotes Kliff [G], UTM 32 N. */
    public static final double E0 = 457_600, N0 = 6_091_170;

    /** Was ein Ort auf der Bühne ist. */
    public enum Art { TURM, DUENE, ORT, STRAND, KLIFF }

    /** Ein benannter Ort [G] mit Lage in UTM 32 N und Höhe des Grunds über NHN (für die Bühne von Phase 1). */
    public record Ort(String name, double e, double n, double grund, Art art) {
        public double x() { return e - E0; }
        public double z() { return -(n - N0); }
    }

    /**
     * Die Orte aus dem Werkbuch (Abschnitt 2 und 7), seit Phase 2 am Gelände gemessen: die Türme als höchster Bewuchs im
     * bDOM nahe der Lage aus Wikipedia (Quermarkenfeuer 10 m, Kampener Leuchtturm 38 m über Grund), die Uwe-Düne als
     * höchster Punkt im DGM1 (50,8 m; die 52,5 m der Karten gelten mit Aussichtsplattform), Kliffkante und Strand aus
     * {@code daten/kliff/kante.csv} bei N 6 089 500, Haus Kliffende als größtes Dach auf der Wand an ihrem Nordende [aus DOP20
     * und bDOM; ob es das Haus ist, prüfen LOD2 und ein Foto]. Grund: Höhe im DGM1 (m NHN). Risgap und Kampen bleiben geschätzt [G].
     */
    public static final Ort QUERMARKE = new Ort("Quermarkenfeuer", 457_603, 6_091_174, 15.1, Art.TURM),
            LEUCHTTURM = new Ort("Kampener Leuchtturm", 457_770, 6_089_007, 27.4, Art.TURM),
            UWE_DUENE = new Ort("Uwe-Düne", 457_133, 6_089_904, 50.8, Art.DUENE),
            KLIFFKANTE = new Ort("Kliffkante", 456_751, 6_089_500, 27.0, Art.KLIFF),
            RISGAP = new Ort("Risgap (Wenningstedt)", 456_150, 6_088_150, 4.9, Art.ORT),
            KLIFFENDE = new Ort("Haus Kliffende", 457_290, 6_090_670, 16.5, Art.ORT),
            STRAND = new Ort("Strand am Kliff", 456_645, 6_089_500, 2.5, Art.STRAND),
            KAMPEN = new Ort("Kampen", 458_300, 6_090_400, 15.7, Art.ORT);
    public static final Ort[] ORTE = {QUERMARKE, LEUCHTTURM, UWE_DUENE, KLIFFKANTE, RISGAP, KLIFFENDE, STRAND, KAMPEN};

    /**
     * Die Wasserlinie (NHN 0) an der Westküste: je Nordwert der Ostwert, seit Phase 2 gemessen am Gelände aus DGM1 und BAW
     * ({@code daten/gelaende/wasserlinie.csv}, hier ausgedünnt). Dazwischen linear, außerhalb fortgesetzt. Die Bühne von
     * Phase 1 und die Ansichten richten sich danach.
     */
    public static final double[][] WASSERLINIE = {
            {6_080_000, 454_272}, {6_084_000, 454_774}, {6_086_000, 455_295}, {6_088_000, 455_972}, {6_089_000, 456_389}, {6_090_000, 456_793},
            {6_091_000, 457_231}, {6_092_500, 457_875}, {6_094_000, 458_511}, {6_097_000, 459_727}};

    /** Ostwert der Wasserlinie am Nordwert n (UTM). */
    public static double wasserlinieE(double n) {
        double[][] w = WASSERLINIE;
        if (n <= w[0][0]) return w[0][1] + (n - w[0][0]) * (w[1][1] - w[0][1]) / (w[1][0] - w[0][0]);
        for (int k = 1; k < w.length; k++)
            if (n <= w[k][0]) return w[k - 1][1] + (n - w[k - 1][0]) / (w[k][0] - w[k - 1][0]) * (w[k][1] - w[k - 1][1]);
        int m = w.length - 1;
        return w[m][1] + (n - w[m][0]) * (w[m][1] - w[m - 1][1]) / (w[m][0] - w[m - 1][0]);
    }

    /** Szenenpunkt (x, z) aus UTM 32 Nord (Ost- und Nordwert in m). */
    public static double[] fromUtm(double east, double north) { return new double[]{east - E0, -(north - N0)}; }
}
