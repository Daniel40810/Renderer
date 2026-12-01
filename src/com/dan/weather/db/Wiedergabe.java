package com.dan.weather.db;

import com.dan.weather.Weather;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Eine Aufzeichnung als Quelle der Regie (seit Wetter W3, WF25 A): {@link Weather#startLive} mit dieser Quelle spielt die
 * Stände wieder ab, die Regie glättet wie beim Live-Wetter. Die Zeit der Regie wird um {@link #versatz} verschoben: Zur
 * Zeit t gilt der Stand der Aufzeichnung bei t + versatz. Zeitraffer macht die App (die Zeit der Regie läuft schneller).
 * Zwischen zwei Ständen linear (Richtung über den kürzeren Bogen), Wolkenart, Gewitter und Lage gelten vom letzten Stand an.
 */
public final class Wiedergabe implements Weather.Feed {
    private final double[] zeit;
    private final List<Stand> staende;
    private final String name;
    private final double schritt;
    /** Zeit der Aufzeichnung minus Zeit der Regie (s). */
    public volatile double versatz;

    public Wiedergabe(List<Stand> staende, String name, double schritt) {
        if (staende.isEmpty()) throw new IllegalArgumentException("Aufzeichnung ohne Stände");
        this.staende = List.copyOf(staende);
        this.name = name;
        this.schritt = schritt > 0 ? schritt : 300;
        zeit = new double[staende.size()];
        for (int i = 0; i < zeit.length; i++) zeit[i] = staende.get(i).zeit();
    }

    /** Beginnt bei der Zeit der Regie t mit dem ersten Stand (oder mit dem Stand bei der Zeit r der Aufzeichnung). */
    public Wiedergabe ab(double t, double r) {
        versatz = (Double.isNaN(r) ? zeit[0] : r) - t;
        return this;
    }

    public double beginn() { return zeit[0]; }

    public double ende() { return zeit[zeit.length - 1]; }

    public List<Stand> staende() { return staende; }

    /** Index des letzten Stands mit zeit ≤ r (−1 davor). */
    int bei(double r) {
        int lo = 0, hi = zeit.length - 1;
        if (r < zeit[0]) return -1;
        if (r >= zeit[hi]) return hi;
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (zeit[m] <= r) lo = m;
            else hi = m;
        }
        return lo;
    }

    @Override public double value(Weather.Var v, double t) {
        double r = t + versatz;
        int i = bei(r);
        if (i < 0) return staende.get(0).wert(v);
        if (i >= zeit.length - 1) return staende.get(zeit.length - 1).wert(v);
        Stand a = staende.get(i), b = staende.get(i + 1);
        double f = (r - zeit[i]) / Math.max(1e-9, zeit[i + 1] - zeit[i]);
        double x = a.wert(v), y = b.wert(v);
        if (Double.isNaN(x)) return y;
        if (Double.isNaN(y)) return x;
        return switch (v) {
            case CLOUD, THUNDER -> x;
            case DIRECTION -> {
                double d = ((y - x) % 360 + 540) % 360 - 180;
                yield ((x + f * d) % 360 + 360) % 360;
            }
            default -> x + f * (y - x);
        };
    }

    @Override public Weather.Phase phase(double t) {
        int i = bei(t + versatz);
        return staende.get(Math.max(0, i)).lage();
    }

    @Override public boolean covers(double t) {
        double r = t + versatz;
        return r >= zeit[0] - schritt && r <= zeit[zeit.length - 1] + schritt;
    }

    @Override public String text(double t) {
        double r = t + versatz;
        var f = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Berlin"));
        Stand s = staende.get(Math.max(0, bei(r)));
        return "Aufzeichnung " + name + " · " + f.format(Instant.ofEpochMilli(Math.round(r * 1000))) + (s.text().isEmpty() ? "" : " · " + s.text());
    }

    @Override public String name() { return "Aufzeichnung " + name; }

    @Override public double nextChange(double t) {
        double r = t + versatz;
        int i = Math.max(0, bei(r));
        Weather.Phase p = staende.get(i).lage();
        for (int k = i + 1; k < zeit.length; k++) if (staende.get(k).lage() != p) return zeit[k] - versatz;
        return Double.NaN;
    }

    @Override public double tendency(double t) { return value0(t, Stand::tendenz); }

    private double value0(double t, java.util.function.ToDoubleFunction<Stand> g) {
        double r = t + versatz;
        int i = bei(r);
        if (i < 0) return g.applyAsDouble(staende.get(0));
        if (i >= zeit.length - 1) return g.applyAsDouble(staende.get(zeit.length - 1));
        double f = (r - zeit[i]) / Math.max(1e-9, zeit[i + 1] - zeit[i]);
        double x = g.applyAsDouble(staende.get(i)), y = g.applyAsDouble(staende.get(i + 1));
        return Double.isNaN(x) ? y : Double.isNaN(y) ? x : x + f * (y - x);
    }

    /** Nässe der Aufzeichnung zur Zeit t (die Regie rechnet ihre eigene; für Vergleiche). */
    public double naesse(double t) { return value0(t, Stand::naesse); }
}
