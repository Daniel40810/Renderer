package com.dan.physics.kliff;

/**
 * Auflauf am Fuß des Kliffs (seit Sylt 2 U8a, F75): R2 % nach Stockdon u. a. (2006) aus Hs und Tp draußen und der Neigung
 * des Strands vor dem Fuß. Für dissipative Strände (Iribarren-Zahl ξ unter 0,3) die eigene Formel 0,043 √(H₀L₀) [G: wie
 * dort]. Kein eigenes Brandungsmodell.
 */
public final class Auflauf {
    private Auflauf() { }

    /** Neigung des Strands, mindestens und höchstens [G]. */
    public static final double BETA_MIN = 0.01, BETA_MAX = 0.2;

    /** R2 % (m) aus Hs (m), Tp (s) und Neigung β. 0 ohne Seegang. */
    public static double r2(double hs, double tp, double beta) {
        if (!(hs > 0.01) || !(tp > 0.5)) return 0;
        beta = Math.max(BETA_MIN, Math.min(BETA_MAX, beta));
        double l0 = 9.81 * tp * tp / (2 * Math.PI), hl = Math.sqrt(hs * l0);
        double xi = beta / Math.sqrt(hs / l0);
        if (xi < 0.3) return 0.043 * hl;
        return 1.1 * (0.35 * beta * hl + Math.sqrt(hs * l0 * (0.563 * beta * beta + 0.004)) / 2);
    }

    /**
     * Neigung des Strands vor dem Fuß aus dem Gelände: von der Höhe des Fußes seewärts bis 2 m tiefer, höchstens 80 m
     * weit [G]. h: Höhe am örtlichen Ort (x, z); seewärts ist −x.
     */
    public static double neigung(Kliffabbruch.Hoehe h, double xFuss, double z, double hFuss) {
        for (double d = 2; d <= 80; d += 1) {
            double y = h.roh(xFuss - d, z);
            if (Double.isNaN(y)) break;
            if (y <= hFuss - 2) return Math.max(BETA_MIN, Math.min(BETA_MAX, (hFuss - y) / d));
        }
        double y = h.roh(xFuss - 80, z);
        return Double.isNaN(y) ? 0.03 : Math.max(BETA_MIN, Math.min(BETA_MAX, (hFuss - y) / 80));
    }
}
