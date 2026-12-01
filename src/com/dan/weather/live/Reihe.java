package com.dan.weather.live;

import java.util.Arrays;

/**
 * Eine Zeitreihe (Wetter W1): Zeiten in s seit 1970, aufsteigend, und Werte (NaN = fehlt). Zwischen zwei Zeiten
 * linear; fehlt ein Nachbar, gilt der andere. Über die Enden hinaus gilt der Endwert noch {@link #rand} Sekunden lang,
 * danach NaN.
 */
public final class Reihe {
    final double[] t, v;
    /** So weit über die Enden hinaus gilt der Endwert (s). */
    final double rand;

    public Reihe(double[] t, double[] v, double rand) {
        if (t.length != v.length) throw new IllegalArgumentException("Zeiten und Werte ungleich lang: " + t.length + " / " + v.length);
        this.t = t;
        this.v = v;
        this.rand = rand;
    }

    /** Leere Reihe. */
    public static Reihe leer() { return new Reihe(new double[0], new double[0], 0); }

    public int size() { return t.length; }

    public boolean isEmpty() { return t.length == 0; }

    /** Erste und letzte Zeit (NaN ohne Werte). */
    public double t0() { return t.length == 0 ? Double.NaN : t[0]; }

    public double t1() { return t.length == 0 ? Double.NaN : t[t.length - 1]; }

    /** Deckt die Reihe die Zeit x ab (mit Rand)? */
    public boolean covers(double x) { return t.length > 0 && x >= t[0] - rand && x <= t[t.length - 1] + rand; }

    /** Zeit und Wert Nummer k. */
    public double time(int k) { return t[k]; }

    public double value(int k) { return v[k]; }

    /** Linear zur Zeit x. */
    public double at(double x) {
        int k = index(x);
        if (k == -2) return Double.NaN;
        if (k < 0) return x < t[0] ? first() : last();
        double a = v[k], b = v[k + 1];
        if (Double.isNaN(a)) return b;
        if (Double.isNaN(b)) return a;
        double f = (x - t[k]) / (t[k + 1] - t[k]);
        return a + (b - a) * f;
    }

    /** Wie {@link #at}, aber für Winkel in Grad (über den kürzeren Weg). */
    public double angleAt(double x) {
        int k = index(x);
        if (k == -2) return Double.NaN;
        if (k < 0) return x < t[0] ? first() : last();
        double a = v[k], b = v[k + 1];
        if (Double.isNaN(a)) return b;
        if (Double.isNaN(b)) return a;
        double f = (x - t[k]) / (t[k + 1] - t[k]);
        double d = ((b - a) % 360 + 540) % 360 - 180;
        double r = (a + d * f) % 360;
        return r < 0 ? r + 360 : r;
    }

    /** Wert des nächsten Zeitpunkts (für Codes und Texte, die man nicht mittelt). */
    public double nearest(double x) {
        int k = index(x);
        if (k == -2) return Double.NaN;
        if (k < 0) return x < t[0] ? first() : last();
        return x - t[k] < t[k + 1] - x ? (Double.isNaN(v[k]) ? v[k + 1] : v[k]) : (Double.isNaN(v[k + 1]) ? v[k] : v[k + 1]);
    }

    /** Neue Reihe mit allen Zeiten um dt verschoben und allen Werten mal f. */
    public Reihe shift(double dt, double f) {
        double[] tt = t.clone(), vv = v.clone();
        for (int k = 0; k < tt.length; k++) { tt[k] += dt; vv[k] *= f; }
        return new Reihe(tt, vv, rand);
    }

    /** Mittel der Werte (ohne NaN) oder NaN. */
    public double mean() {
        double s = 0;
        int n = 0;
        for (double x : v) if (!Double.isNaN(x)) { s += x; n++; }
        return n == 0 ? Double.NaN : s / n;
    }

    private double first() { for (double x : v) if (!Double.isNaN(x)) return x; return Double.NaN; }

    private double last() { for (int k = v.length - 1; k >= 0; k--) if (!Double.isNaN(v[k])) return v[k]; return Double.NaN; }

    /** k mit t[k] ≤ x < t[k+1]; −1 vor dem Anfang oder hinter dem Ende (innerhalb des Rands); −2 außerhalb. */
    private int index(double x) {
        int n = t.length;
        if (n == 0 || Double.isNaN(x)) return -2;
        if (x < t[0]) return x >= t[0] - rand ? -1 : -2;
        if (x >= t[n - 1]) return x <= t[n - 1] + rand ? -1 : -2;
        int k = Arrays.binarySearch(t, x);
        if (k >= 0) return Math.min(k, n - 2);
        return -k - 2;
    }
}
