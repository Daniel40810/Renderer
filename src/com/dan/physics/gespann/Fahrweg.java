package com.dan.physics.gespann;

/**
 * Ein Weg als Linienzug in der Welt (HalligHooge Werkbuch 179, K2): Punkte (x Ost, y Nord, m), Bogenlänge und Richtung an
 * jeder Stelle. Die Ecken werden mit einem Kreisbogen vom Halbmesser {@link #rund} ausgerundet [G: Wege auf Hooge biegen
 * eng, ein Gespann braucht rund 6 m], damit die Deichsel nicht springt.
 */
public final class Fahrweg {
    public final double[] x, y, s;
    public final double laenge;
    public final boolean ring;

    /** Halbmesser der Ausrundung an den Ecken (m) [G]. */
    public static final double RUND = 6;

    /** Weg durch die Punkte {x0, y0, x1, y1, …}; ring: geschlossen. */
    public Fahrweg(double[] punkte, boolean ring) { this(punkte, ring, RUND, 0); }

    /**
     * Seit K3 (Werkbuch 181): wie {@link #Fahrweg(double[], boolean)} mit dem Halbmesser rund der Ausrundung (0: keine) und
     * danach versetzt um {@code rechts} m nach rechts (in Fahrrichtung; Rechtsverkehr: Hin- und Rückweg auf derselben Achse
     * laufen nebeneinander) [G].
     */
    public Fahrweg(double[] punkte, boolean ring, double rund, double rechts) {
        this.ring = ring;
        double[] p = rund > 0 ? ausrunden(punkte, ring, rund) : punkte.clone();
        if (rechts != 0) p = versetzen(p, ring, rechts);
        int n = p.length / 2 + (ring ? 1 : 0);
        x = new double[n];
        y = new double[n];
        s = new double[n];
        for (int i = 0; i < n; i++) {
            int j = (i % (p.length / 2)) * 2;
            x[i] = p[j];
            y[i] = p[j + 1];
            if (i > 0) s[i] = s[i - 1] + Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]);
        }
        laenge = s[n - 1];
    }

    /** Ort und Richtung an der Bogenlänge t: {x, y, Kurs (rad, von Nord im Uhrzeigersinn)}. */
    public double[] bei(double t) {
        if (ring) t = ((t % laenge) + laenge) % laenge; else t = Math.max(0, Math.min(laenge, t));
        int lo = 0, hi = s.length - 1;
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (s[m] <= t) lo = m; else hi = m;
        }
        double d = s[hi] - s[lo], u = d > 0 ? (t - s[lo]) / d : 0;
        double dx = x[hi] - x[lo], dy = y[hi] - y[lo];
        return new double[] {x[lo] + dx * u, y[lo] + dy * u, Math.atan2(dx, dy)};
    }

    /**
     * Seit K3: die Stelle (Bogenlänge) auf dem Weg zwischen von und bis, die (px, py) am nächsten liegt; {Bogenlänge, Abstand}.
     */
    public double[] naechstes(double px, double py, double von, double bis) {
        double best = Double.POSITIVE_INFINITY, sb = von;
        for (int i = 0; i + 1 < s.length; i++) {
            if (s[i + 1] < von || s[i] > bis) continue;
            double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], l2 = dx * dx + dy * dy;
            double u = l2 > 0 ? Math.max(0, Math.min(1, ((px - x[i]) * dx + (py - y[i]) * dy) / l2)) : 0;
            double d = Math.hypot(x[i] + u * dx - px, y[i] + u * dy - py);
            double si = s[i] + u * (s[i + 1] - s[i]);
            if (d < best && si >= von && si <= bis) { best = d; sb = si; }
        }
        return new double[] {sb, best};
    }

    /**
     * Seit K3: Punkte um d m nach rechts versetzt (Normale der mittleren Richtung, Gehrung höchstens zweifach); Punkte, an
     * denen der versetzte Zug rückwärts liefe (Innenseite enger als d), fallen weg.
     */
    static double[] versetzen(double[] p, boolean ring, double d) {
        int n = p.length / 2;
        java.util.List<double[]> aus = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            int a = i > 0 ? i - 1 : ring ? n - 1 : i, b = i < n - 1 ? i + 1 : ring ? 0 : i;
            double ex = 0, ey = 0;
            if (a != i) { double ux = p[2 * i] - p[2 * a], uy = p[2 * i + 1] - p[2 * a + 1], l = Math.hypot(ux, uy); if (l > 1e-9) { ex += ux / l; ey += uy / l; } }
            if (b != i) { double ux = p[2 * b] - p[2 * i], uy = p[2 * b + 1] - p[2 * i + 1], l = Math.hypot(ux, uy); if (l > 1e-9) { ex += ux / l; ey += uy / l; } }
            double le = Math.hypot(ex, ey);
            if (le < 1e-9) continue;
            ex /= le; ey /= le;
            double f = 1;
            if (a != i && b != i) {                                   // Gehrung: 1 / cos(halber Knick)
                double ux = p[2 * i] - p[2 * a], uy = p[2 * i + 1] - p[2 * a + 1], l = Math.hypot(ux, uy);
                if (l > 1e-9) f = Math.min(2, 1 / Math.max(0.5, (ux * ex + uy * ey) / l));
            }
            double[] q = {p[2 * i] + ey * d * f, p[2 * i + 1] - ex * d * f};
            if (!aus.isEmpty()) {
                double[] v = aus.get(aus.size() - 1);
                double rx = q[0] - v[0], ry = q[1] - v[1];
                if (rx * ex + ry * ey <= 1e-6) continue;              // liefe rückwärts
            }
            aus.add(q);
        }
        double[] r = new double[2 * aus.size()];
        for (int i = 0; i < aus.size(); i++) { r[2 * i] = aus.get(i)[0]; r[2 * i + 1] = aus.get(i)[1]; }
        return r;
    }

    /**
     * Ecken als Kreisbögen (je Bogen Punkte im Abstand von höchstens 0,5 m). Seit K3 (Werkbuch 181): Jede Ecke will den
     * Abstand r / tan(w/2) der Tangentenpunkte; reicht ein Stück nicht für die Wünsche seiner beiden Ecken, teilen sie es nach
     * ihren Wünschen (vorher je Ecke höchstens 45 % des kürzeren Stücks: an Kreuzungen mit kurzen Stücken wurde der Bogen
     * unnötig eng).
     */
    static double[] ausrunden(double[] p, boolean ring, double r) {
        int n = p.length / 2;
        double[] wunsch = new double[n], innen = new double[n];
        for (int i = 0; i < n; i++) {
            innen[i] = Double.NaN;
            if (!ring && (i == 0 || i == n - 1)) continue;
            int a = (i - 1 + n) % n, b = (i + 1) % n;
            double ax = p[2 * a] - p[2 * i], ay = p[2 * a + 1] - p[2 * i + 1], bx = p[2 * b] - p[2 * i], by = p[2 * b + 1] - p[2 * i + 1];
            double la = Math.hypot(ax, ay), lb = Math.hypot(bx, by);
            if (la < 1e-9 || lb < 1e-9) continue;
            double cos = (ax * bx + ay * by) / (la * lb), w = Math.acos(Math.max(-1, Math.min(1, cos)));
            if (Math.PI - w < Math.toRadians(3)) continue;                                        // fast gerade
            innen[i] = w;
            wunsch[i] = r / Math.tan(w / 2);
        }
        // je Stück (i, i+1): reichen seine Länge nicht für beide Wünsche, teilen sie es im Verhältnis der Wünsche
        double[] t = wunsch.clone();
        for (int i = 0; i < n; i++) {
            int b = (i + 1) % n;
            if (!ring && i == n - 1) break;
            double l = Math.hypot(p[2 * b] - p[2 * i], p[2 * b + 1] - p[2 * i + 1]), sum = wunsch[i] + wunsch[b];
            if (sum > 0.98 * l && sum > 0) {
                double f = 0.98 * l / sum;
                t[i] = Math.min(t[i], wunsch[i] * f);
                t[b] = Math.min(t[b], wunsch[b] * f);
            }
        }
        java.util.List<double[]> aus = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            double px = p[2 * i], py = p[2 * i + 1];
            if (Double.isNaN(innen[i]) || t[i] < 1e-6) { aus.add(new double[] {px, py}); continue; }
            int a = (i - 1 + n) % n, b = (i + 1) % n;
            double ax = p[2 * a] - px, ay = p[2 * a + 1] - py, bx = p[2 * b] - px, by = p[2 * b + 1] - py;
            double la = Math.hypot(ax, ay), lb = Math.hypot(bx, by);
            ax /= la; ay /= la; bx /= lb; by /= lb;
            double w = innen[i], tt = t[i], rr = tt * Math.tan(w / 2);
            double[] t1 = {px + ax * tt, py + ay * tt}, t2 = {px + bx * tt, py + by * tt};
            double hx = ax + bx, hy = ay + by, hl = Math.hypot(hx, hy);
            double d = rr / Math.sin(w / 2);
            double cx = px + hx / hl * d, cy = py + hy / hl * d;
            double w1 = Math.atan2(t1[1] - cy, t1[0] - cx), w2 = Math.atan2(t2[1] - cy, t2[0] - cx);
            double dw = Math.IEEEremainder(w2 - w1, 2 * Math.PI);
            int k = Math.max(2, (int) Math.ceil(Math.abs(dw) * rr / 0.5));
            for (int j = 0; j <= k; j++) {
                double ww = w1 + dw * j / k;
                aus.add(new double[] {cx + rr * Math.cos(ww), cy + rr * Math.sin(ww)});
            }
        }
        double[] r2 = new double[2 * aus.size()];
        for (int i = 0; i < aus.size(); i++) { r2[2 * i] = aus.get(i)[0]; r2[2 * i + 1] = aus.get(i)[1]; }
        return r2;
    }
}
