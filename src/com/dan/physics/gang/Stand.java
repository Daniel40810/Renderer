package com.dan.physics.gang;

/**
 * Wann ein Mensch im strömenden Wasser den Stand verliert (HalligHooge Werkbuch 192, 5.2): nach Abt, Wittler, Taylor und
 * Love (1989, Human stability in a high flood hazard zone, Water Resources Bulletin 25) kippt er ab einem Produkt aus
 * Tiefe und Strömung von 0,0929 · (e^(0,001906 · L · M + 1,09))² m²/s, mit der Größe L (m) und der Masse M (kg). Das
 * Beispiel der Arbeit (62 in, 105 lb: 11,7 ft²/s = 1,09 m²/s) gibt die Formel mit 1,09 wieder.
 */
public final class Stand {
    private Stand() { }

    /** Produkt aus Tiefe und Strömung (m²/s), ab dem der Stand verloren geht. */
    public static double grenze(double groesse, double masse) {
        double e = Math.exp(0.001906 * groesse * masse + 1.09);
        return 0.0929 * e * e;
    }

    /** Produkt aus Tiefe (m) und Betrag des Stroms (m/s). */
    public static double produkt(double tiefe, double u, double v) { return Math.max(0, tiefe) * Math.hypot(u, v); }
}
