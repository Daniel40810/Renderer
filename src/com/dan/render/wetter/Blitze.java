package com.dan.render.wetter;

import java.util.ArrayList;
import java.util.List;

/**
 * Die Blitze (seit Wetter W2): aus Zeit, Gewitterstärke und Saat bestimmt, ohne Zustand – dasselbe Bild zur selben Zeit
 * zeigt denselben Blitz. Die Zeit ist in Fächer von {@link #FACH} s geteilt; in jedem fällt mit der Wahrscheinlichkeit
 * der Stärke ein Blitz [G]: Stärke 1 ein halber je Minute (meist in der Wolke, fern), 2 anderthalb, 3 drei, 4 sechs.
 * Ein Blitz hat zwei bis vier Hauptentladungen im Abstand von 40 bis 120 ms, je mit einem Abfall von 30 ms, danach einen
 * Nachstrom (150 ms) [G]; Lichtstärke im Höchstwert 2 · 10⁸ cd zur Erde, 5 · 10⁷ cd in der Wolke [G].
 */
public final class Blitze {
    public static final double FACH = 1.5;
    static final double[] JE_MINUTE = {0, 0.5, 1.5, 3, 6};
    static final double I_ERDE = 2e8, I_WOLKE = 5e7;

    /** Ein Blitz: Beginn (s), Fußpunkt (m Ost, Nord relativ zur Mitte), Abstand (m), Art (0 Erde, 1 Wolke), Saat, Entladungen. */
    public record Blitz(double t0, double ost, double nord, double abstand, int art, long saat, double[] schlaege, double spitze) {
        /** Lichtstärke zur Zeit t (cd). */
        public double staerke(double t) {
            double s = 0, letzt = schlaege[schlaege.length - 1];
            for (double ts : schlaege) if (t >= ts) s += Math.exp(-(t - ts) / 0.03) * (ts == schlaege[0] ? 1 : 0.7);
            if (t >= letzt) s += 0.15 * Math.exp(-(t - letzt) / 0.15);
            return t < t0 ? 0 : spitze * Math.min(1.6, s);
        }
    }

    private Blitze() { }

    /** Der Blitz, der zur Zeit t leuchtet (Stärke über 1 % der Spitze), oder null. */
    public static Blitz bei(double t, int stufe, long saat) {
        if (stufe <= 0) return null;
        long k = (long) Math.floor(t / FACH);
        for (long j = k; j >= k - 1; j--) {
            Blitz b = im(j, stufe, saat);
            if (b != null && t >= b.t0 && b.staerke(t) > 0.01 * b.spitze) return b;
        }
        return null;
    }

    /** Der Blitz im Fach k oder null. */
    public static Blitz im(long k, int stufe, long saat) {
        int s = Math.max(0, Math.min(4, stufe));
        double p = JE_MINUTE[s] / 60 * FACH;
        long h = Wolkenkarte.hash((int) k, (int) (k >>> 32), saat + 977);
        if (z(h, 0) >= p) return null;
        double t0 = k * FACH + z(h, 1) * (FACH - 0.6);
        double erde = s >= 3 ? 0.6 : s == 2 ? 0.4 : 0.2;
        int art = z(h, 2) < erde ? 0 : 1;
        double rMin = new double[] {0, 8000, 4000, 2000, 1000}[s], rMax = new double[] {0, 25000, 16000, 12000, 8000}[s];
        double r = rMin + (rMax - rMin) * Math.pow(z(h, 3), 0.7), phi = 2 * Math.PI * z(h, 4);
        int n = 2 + (int) (z(h, 5) * 3);
        double[] sch = new double[n];
        sch[0] = t0;
        for (int i = 1; i < n; i++) sch[i] = sch[i - 1] + 0.04 + 0.08 * z(h, 6 + i);
        return new Blitz(t0, r * Math.sin(phi), r * Math.cos(phi), r, art, h, sch, art == 0 ? I_ERDE : I_WOLKE);
    }

    /** Eine Zahl 0 … 1 aus dem Hash h, Nummer i. */
    static double z(long h, int i) {
        long x = Wolkenkarte.hash(i, (int) h, h >>> 32);
        return ((x >>> 11) & ((1L << 53) - 1)) / (double) (1L << 53);
    }

    /**
     * Die Bahn eines Blitzes zur Erde als Strecken: je Strecke Anfang (x, y, z), Ende (x, y, z), Breite (m), Anteil des
     * Lichts (0 … 1); Raum Ost, oben, Nord in m relativ zum Fußpunkt auf dem Boden. Von der Wolkenbasis (Höhe h) zum
     * Boden, Mittelpunktverschiebung über sieben Stufen [G], dazu drei Äste. Leer für Blitze in der Wolke.
     */
    public static List<double[]> bahn(Blitz b, double h) {
        List<double[]> l = new ArrayList<>();
        if (b.art != 0) return l;
        java.util.Random rnd = new java.util.Random(b.saat);
        double[] oben = {(rnd.nextDouble() - 0.5) * 600, h, (rnd.nextDouble() - 0.5) * 600}, unten = {0, 0, 0};
        List<double[]> haupt = new ArrayList<>();
        haupt.add(oben);
        haupt.add(unten);
        teilen(haupt, 7, 0.22, rnd);
        for (int i = 0; i + 1 < haupt.size(); i++) l.add(strecke(haupt.get(i), haupt.get(i + 1), 2.0, 1.0));
        for (int a = 0; a < 3; a++) {
            int von = 8 + rnd.nextInt(Math.max(1, haupt.size() / 2));
            double[] p = haupt.get(Math.min(haupt.size() - 1, von));
            double len = 600 + 900 * rnd.nextDouble(), ang = rnd.nextDouble() * 2 * Math.PI;
            double[] q = {p[0] + len * 0.6 * Math.cos(ang), Math.max(h * 0.15, p[1] - len * 0.8), p[2] + len * 0.6 * Math.sin(ang)};
            List<double[]> ast = new ArrayList<>();
            ast.add(p);
            ast.add(q);
            teilen(ast, 5, 0.25, rnd);
            for (int i = 0; i + 1 < ast.size(); i++) l.add(strecke(ast.get(i), ast.get(i + 1), 1.2, 0.35 * (1 - i / (double) ast.size())));
        }
        return l;
    }

    private static double[] strecke(double[] a, double[] b, double breite, double licht) {
        return new double[] {a[0], a[1], a[2], b[0], b[1], b[2], breite, licht};
    }

    /** Mittelpunktverschiebung: n Stufen, Ausschlag f mal Länge der Strecke quer. */
    private static void teilen(List<double[]> p, int n, double f, java.util.Random rnd) {
        for (int s = 0; s < n; s++) {
            List<double[]> q = new ArrayList<>();
            for (int i = 0; i + 1 < p.size(); i++) {
                double[] a = p.get(i), b = p.get(i + 1);
                double len = Math.sqrt(sq(b[0] - a[0]) + sq(b[1] - a[1]) + sq(b[2] - a[2]));
                double[] m = {(a[0] + b[0]) / 2 + (rnd.nextDouble() - 0.5) * 2 * f * len, (a[1] + b[1]) / 2 + (rnd.nextDouble() - 0.5) * f * len * 0.5,
                        (a[2] + b[2]) / 2 + (rnd.nextDouble() - 0.5) * 2 * f * len};
                q.add(a);
                q.add(m);
            }
            q.add(p.get(p.size() - 1));
            p.clear();
            p.addAll(q);
        }
    }

    private static double sq(double x) { return x * x; }
}
