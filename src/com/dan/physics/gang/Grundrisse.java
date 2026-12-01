package com.dan.physics.gang;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Die Grundrisse von Häusern als Hindernis (HalligHooge Werkbuch 192, 5.3): je Haus die Strecken seiner Wände am Boden
 * (m, Ost und Nord). Ein Ort ist frei, wenn keine Wand näher liegt als der Halbmesser der Person und er in keinem Haus
 * liegt. Ob ein Ort in einem Haus liegt, zählt die Wände, die ein Strahl nach Osten kreuzt; das gilt nur für Häuser, deren
 * Wände einen geschlossenen Zug bilden ({@link #geschlossen}), bei den übrigen zählt allein der Abstand zur Wand.
 * <p>
 * Unveränderlich nach dem Bau, aus jedem Faden lesbar.
 */
public final class Grundrisse {
    /** Seitenlänge einer Zelle des Suchgitters (m). */
    private static final double ZELLE = 8;
    private final double[][] haus;          // je Haus x0, y0, x1, y1, …
    private final double[][] huelle;        // je Haus x0, y0, x1, y1
    private final boolean[] zu;
    private final Map<Long, int[]> gitter = new HashMap<>();
    /** Zahl der Häuser, der Wandstrecken und der Häuser mit geschlossenem Zug. */
    public final int haeuser, strecken, geschlossen;

    /**
     * @param wandJeHaus je Haus die Strecken x0, y0, x1, y1 hintereinander; doppelte Strecken (auch umgekehrt) und
     *                   Strecken unter 1 mm fallen weg
     */
    public Grundrisse(List<double[]> wandJeHaus) {
        List<double[]> hs = new ArrayList<>();
        int n = 0;
        for (double[] w : wandJeHaus) {
            Set<String> da = new HashSet<>();
            List<Double> l = new ArrayList<>();
            for (int i = 0; i + 3 < w.length; i += 4) {
                long ax = Math.round(w[i] * 1000), ay = Math.round(w[i + 1] * 1000), bx = Math.round(w[i + 2] * 1000), by = Math.round(w[i + 3] * 1000);
                if (ax == bx && ay == by) continue;
                boolean dreh = ax > bx || ax == bx && ay > by;
                String k = dreh ? bx + " " + by + " " + ax + " " + ay : ax + " " + ay + " " + bx + " " + by;
                if (!da.add(k)) continue;
                l.add(ax / 1000.0);
                l.add(ay / 1000.0);
                l.add(bx / 1000.0);
                l.add(by / 1000.0);
            }
            if (l.isEmpty()) continue;
            double[] s = new double[l.size()];
            for (int i = 0; i < s.length; i++) s[i] = l.get(i);
            hs.add(s);
            n += s.length / 4;
        }
        haus = hs.toArray(new double[0][]);
        huelle = new double[haus.length][];
        zu = new boolean[haus.length];
        int g = 0;
        for (int h = 0; h < haus.length; h++) {
            double[] s = haus[h], b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            Map<String, Integer> grad = new HashMap<>();
            for (int i = 0; i < s.length; i += 2) {
                b[0] = Math.min(b[0], s[i]);
                b[1] = Math.min(b[1], s[i + 1]);
                b[2] = Math.max(b[2], s[i]);
                b[3] = Math.max(b[3], s[i + 1]);
                grad.merge(Math.round(s[i] * 1000) + " " + Math.round(s[i + 1] * 1000), 1, Integer::sum);
            }
            huelle[h] = b;
            boolean gerade = true;
            for (int v : grad.values()) gerade &= v % 2 == 0;
            zu[h] = gerade;
            if (gerade) g++;
            for (long i = zelle(b[0] - 1); i <= zelle(b[2] + 1); i++)
                for (long j = zelle(b[1] - 1); j <= zelle(b[3] + 1); j++) {
                    long k = i * 0x100000000L + (j & 0xFFFFFFFFL);
                    int[] alt = gitter.get(k);
                    int[] neu = alt == null ? new int[1] : java.util.Arrays.copyOf(alt, alt.length + 1);
                    neu[neu.length - 1] = h;
                    gitter.put(k, neu);
                }
        }
        haeuser = haus.length;
        strecken = n;
        geschlossen = g;
    }

    private static long zelle(double v) { return (long) Math.floor(v / ZELLE); }

    /** Ist der Ort frei: keine Wand näher als r (höchstens 1 m) und in keinem Haus? */
    public boolean frei(double x, double y, double r) {
        int[] l = gitter.get(zelle(x) * 0x100000000L + (zelle(y) & 0xFFFFFFFFL));
        if (l == null) return true;
        double r2 = r * r;
        for (int h : l) {
            double[] b = huelle[h];
            if (x < b[0] - r || x > b[2] + r || y < b[1] - r || y > b[3] + r) continue;
            double[] s = haus[h];
            boolean innen = false;
            for (int i = 0; i < s.length; i += 4) {
                if (abstand2(x, y, s[i], s[i + 1], s[i + 2], s[i + 3]) < r2) return false;
                if (s[i + 1] > y != s[i + 3] > y && x < s[i] + (y - s[i + 1]) / (s[i + 3] - s[i + 1]) * (s[i + 2] - s[i])) innen = !innen;
            }
            if (innen && zu[h]) return false;
        }
        return true;
    }

    /** Abstand zur nächsten Wand (m) im Umkreis des Suchgitters; +∞, wenn kein Haus in der Nähe ist. */
    public double abstand(double x, double y) {
        int[] l = gitter.get(zelle(x) * 0x100000000L + (zelle(y) & 0xFFFFFFFFL));
        if (l == null) return Double.POSITIVE_INFINITY;
        double m = Double.POSITIVE_INFINITY;
        for (int h : l) {
            double[] s = haus[h];
            for (int i = 0; i < s.length; i += 4) m = Math.min(m, abstand2(x, y, s[i], s[i + 1], s[i + 2], s[i + 3]));
        }
        return Math.sqrt(m);
    }

    /** Die Hülle des Hauses h: x0, y0, x1, y1. */
    public double[] huelle(int h) { return huelle[h].clone(); }

    /** Bilden die Wände des Hauses h einen geschlossenen Zug? */
    public boolean geschlossen(int h) { return zu[h]; }

    static double abstand2(double x, double y, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
        double t = l2 > 0 ? Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l2)) : 0;
        double px = ax + t * dx - x, py = ay + t * dy - y;
        return px * px + py * py;
    }
}
