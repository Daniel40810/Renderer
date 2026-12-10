package com.dan.aufbereitung.bauwerke;

import java.util.function.DoubleBinaryOperator;

/**
 * Strandkörbe (Kopie aus Sylt v1.0, {@code sylt.scene.Strandkoerbe}, Phase 10, F20 A; seit Sylt 2 U9c gebacken): in Gruppen
 * an den Strandaufgängen auf dem trockenen oberen Strand, in Reihen parallel zur Wasserlinie [G: Kampen 48, Rotes Kliff 24,
 * Wenningstedt 60]. Gebacken mit einer festen Öffnung nach Südsüdost (Lee des Sommerwinds aus Nordnordwest) und ±20°
 * Streuung [G]; ob sie stehen (Saison, Sturmwarnung ab 17,2 m/s), schaltet die Bühne ({@code Hausbild.koerbeAn}).
 */
public final class Strandkoerbe {
    /** Gruppen: Nordwert (UTM) und Zahl der Körbe [G]. */
    public static final double[][] GRUPPEN = {{6_090_640, 48}, {6_089_640, 24}, {6_087_860, 60}};
    /** Öffnung beim Backen (Grad von Nord) [G]. */
    public static final double OEFFNUNG = 155;

    public final Netz netz = new Netz();
    public int zahl;

    /** h(x, z): Höhe des Geländes im Raum der Szene (x Ost − E0, z N0 − Nord). */
    public Strandkoerbe(DoubleBinaryOperator h) {
        java.util.Random r = new java.util.Random(1985);
        for (double[] g : GRUPPEN) {
            double nord = g[0], z0 = Site.N0 - nord, wl = Site.wasserlinieE(nord) - Site.E0;
            double fuss = wl + 60;
            for (double x = wl + 10; x < wl + 250; x += 1) if (h.applyAsDouble(x, z0) > 5.0) { fuss = x; break; }
            int n = (int) g[1], reihen = Math.max(1, Math.min(4, (int) ((fuss - wl - 30) / 4.2)));
            int jeReihe = (n + reihen - 1) / reihen;
            for (int i = 0; i < n; i++) {
                int reihe = i / jeReihe, spalte = i % jeReihe;
                double x = fuss - 5 - reihe * 4.2 + (r.nextDouble() - 0.5) * 0.6;
                double z = z0 + (spalte - jeReihe / 2.0) * 3.1 + (r.nextDouble() - 0.5) * 0.5 + (reihe % 2) * 1.5;
                double y = h.applyAsDouble(x, z);
                double streu = (r.nextDouble() - 0.5) * 40, zufall = r.nextDouble();
                bauen(netz, x, y, z, OEFFNUNG + streu, (int) (zufall * 511));
                zahl++;
            }
        }
    }

    /** Ein Korb (Breite 1,25 m, Tiefe 0,85 m, 1,6 m hoch), Öffnung nach {@code richtung}. */
    public static void bauen(Netz n, double x, double y, double z, double richtung, int kennzahl) {
        int korb = Netz.merkmal(Netz.KORB, false, kennzahl, y), segel = Netz.merkmal(Netz.SEGEL, false, kennzahl, y);
        double a = Math.toRadians(richtung), fx = Math.sin(a), fz = -Math.cos(a);
        // Sockel (Fußkasten), Sitz, Rückwand, Seiten, Haube
        n.quader(x, y - 0.05, z, 1.25, 0.85, 0.50, richtung, korb);
        n.quader(x - fx * 0.32, y + 0.45, z - fz * 0.32, 1.25, 0.18, 1.10, richtung, korb);
        for (double s : new double[]{-0.58, 0.58}) {
            double rx = -fz * s, rz = fx * s;
            n.quader(x + rx - fx * 0.05, y + 0.45, z + rz - fz * 0.05, 0.09, 0.62, 0.75, richtung, korb);
        }
        double[] h0 = {x - fx * 0.42 + fz * 0.66, y + 1.62, z - fz * 0.42 - fx * 0.66}, h1 = {x - fx * 0.42 - fz * 0.66, y + 1.62, z - fz * 0.42 + fx * 0.66};
        double[] h2 = {x + fx * 0.20 - fz * 0.66, y + 1.25, z + fz * 0.20 + fx * 0.66}, h3 = {x + fx * 0.20 + fz * 0.66, y + 1.25, z + fz * 0.20 - fx * 0.66};
        n.viereck(h0, h1, h2, h3, korb);
        // Stoff innen an der Rückwand (gestreift)
        double cx = x - fx * 0.225, cz = z - fz * 0.225;
        double[] s0 = {cx + fz * 0.56, y + 0.5, cz - fx * 0.56}, s1 = {cx - fz * 0.56, y + 0.5, cz + fx * 0.56};
        double[] s2 = {cx - fz * 0.56, y + 1.5, cz + fx * 0.56}, s3 = {cx + fz * 0.56, y + 1.5, cz - fx * 0.56};
        n.dreieck(s0, s1, s2, new double[]{fx, 0, fz}, segel);
        n.dreieck(s0, s2, s3, new double[]{fx, 0, fz}, segel);
    }
}
